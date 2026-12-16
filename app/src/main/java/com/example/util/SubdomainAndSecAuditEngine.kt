package com.example.util

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URI
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

/**
 * Passive OSINT Reconnaissance & Defensive Web Security Assessment Engine (v6.0).
 *
 * All tools are strictly passive OSINT / defensive configuration auditing & hardening utilities:
 * - Passive Subdomain Discovery (Certificate Transparency crt.sh + HackerTarget + DNS + HTTP probe)
 * - Passive Dangling CNAME / Subdomain Takeover Risk Auditor (DoH CNAME + NXDOMAIN check)
 * - DNS & Email Security Posture Audit (SPF, DMARC, CAA, MX, NS via DNS-over-HTTPS)
 * - Passive Wayback Machine Historical URL & Asset Inventory (CDX API)
 * - Passive WAF / CDN Fingerprinter (HTTP response headers & cookie names)
 * - Clickjacking, HSTS, HTTP Methods & RFC 9116 security.txt Auditors
 * - Live DOM Auditors (Mixed Content, Subresource Integrity, Form CSRF/Tabnabbing, Secret Leak Audit)
 * - Executive Website Security Assessment Scorecard (A+ to F) with remediation guidance
 */
object SubdomainAndSecAuditEngine {

    private const val UA = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 TermuxBrowser/6.0"

    data class SubdomainEntry(
        val host: String,
        val ips: List<String> = emptyList(),
        val resolved: Boolean = false,
        val httpStatus: Int? = null,
        val serverHeader: String? = null,
        val pageTitle: String? = null
    )

    data class SubdomainReport(
        val rootDomain: String,
        val sourcesUsed: List<String>,
        val entries: List<SubdomainEntry>,
        val totalDiscovered: Int,
        val resolvedCount: Int,
        val formattedText: String,
        val jsonOutput: String
    )

    data class DohAnswer(
        val name: String,
        val type: Int,
        val ttl: Int,
        val data: String
    )

    data class DohResponse(
        val status: Int,
        val answers: List<DohAnswer>
    )

    data class EmailSecurityAssessment(
        val domain: String,
        val spfRecord: String?,
        val spfStatus: String,
        val dmarcRecord: String?,
        val dmarcStatus: String,
        val caaRecords: List<String>,
        val mxRecords: List<String>,
        val score: Int,
        val grade: String,
        val recommendations: List<String>,
        val formattedText: String,
        val jsonOutput: String
    )

    data class CnameRiskResult(
        val host: String,
        val cnameChain: List<String>,
        val dnsStatus: Int,
        val matchedProvider: String?,
        val riskLevel: String,
        val advisory: String
    )

    data class WafDetectionResult(
        val url: String,
        val statusCode: Int,
        val detectedProviders: List<String>,
        val evidence: List<String>,
        val formattedText: String,
        val jsonOutput: String
    )

    private val CLOUD_CNAME_PROVIDERS = listOf(
        "github.io" to "GitHub Pages",
        "herokuapp.com" to "Heroku",
        "herokudns.com" to "Heroku",
        "s3.amazonaws.com" to "AWS S3",
        "s3-website" to "AWS S3 Website",
        "azurewebsites.net" to "Azure App Service",
        "cloudapp.net" to "Azure CloudApp",
        "trafficmanager.net" to "Azure Traffic Manager",
        "pantheonsite.io" to "Pantheon",
        "fastly.net" to "Fastly",
        "ghost.io" to "Ghost",
        "myshopify.com" to "Shopify",
        "surge.sh" to "Surge.sh",
        "bitbucket.io" to "Bitbucket",
        "zendesk.com" to "Zendesk",
        "unbouncepages.com" to "Unbounce",
        "readme.io" to "ReadMe",
        "netlify.app" to "Netlify",
        "vercel-dns.com" to "Vercel",
        "wordpress.com" to "WordPress.com",
        "cargo.site" to "Cargo",
        "readthedocs.io" to "ReadTheDocs"
    )

    // =========================================================================
    // Pure-JVM Parsing, Normalization & Evaluation Helpers
    // =========================================================================

    fun normalizeDomain(raw: String): String {
        val trimmed = raw.trim().lowercase(Locale.US)
        if (trimmed.isEmpty()) return ""
        val withoutScheme = if (trimmed.contains("://")) {
            try {
                URI(trimmed).host?.lowercase(Locale.US) ?: trimmed.substringAfter("://").substringBefore("/")
            } catch (_: Exception) {
                trimmed.substringAfter("://").substringBefore("/")
            }
        } else {
            trimmed.substringBefore("/").substringBefore("?").substringBefore("#")
        }
        val withoutPort = withoutScheme.substringBefore(":").trimEnd('.')
        return withoutPort.replace(Regex("[^a-z0-9.-]"), "")
    }

    fun extractRootDomain(host: String): String {
        val clean = normalizeDomain(host).removePrefix("www.")
        val parts = clean.split(".").filter { it.isNotBlank() }
        if (parts.size <= 2) return clean
        val secondLevelTlds = setOf("co", "com", "org", "net", "gov", "edu", "ac")
        return if (parts.size >= 3 && parts[parts.size - 1].length == 2 && parts[parts.size - 2] in secondLevelTlds) {
            parts.takeLast(3).joinToString(".")
        } else {
            parts.takeLast(2).joinToString(".")
        }
    }

    fun parseCrtShJson(rawJson: String, rootDomain: String): List<String> {
        val root = normalizeDomain(rootDomain)
        if (rawJson.isBlank() || root.isBlank()) return emptyList()
        val found = linkedSetOf<String>()
        val fieldRegex = Regex(""""(?:name_value|common_name)"\s*:\s*"([^"]+)"""")
        fieldRegex.findAll(rawJson).forEach { m ->
            val rawVal = m.groupValues[1]
                .replace("\\n", "\n")
                .replace("\\r", "")
                .replace("\\u002a", "*")
            rawVal.lines().forEach { line ->
                val candidate = line.trim()
                    .lowercase(Locale.US)
                    .removePrefix("*.")
                    .trimEnd('.')
                if (isValidSubdomainForRoot(candidate, root)) {
                    found.add(candidate)
                }
            }
        }
        return found.sorted()
    }

    fun parseHackerTargetHostSearch(rawText: String, rootDomain: String): Map<String, String> {
        val root = normalizeDomain(rootDomain)
        if (rawText.isBlank() || root.isBlank()) return emptyMap()
        if (rawText.startsWith("error", ignoreCase = true) || rawText.contains("API count exceeded", ignoreCase = true)) {
            return emptyMap()
        }
        val result = linkedMapOf<String, String>()
        rawText.lines().forEach { line ->
            val parts = line.trim().split(",")
            if (parts.isNotEmpty()) {
                val host = parts[0].trim().lowercase(Locale.US).removePrefix("*.")
                val ip = parts.getOrNull(1)?.trim().orEmpty()
                if (isValidSubdomainForRoot(host, root)) {
                    result[host] = ip
                }
            }
        }
        return result
    }

    private fun isValidSubdomainForRoot(host: String, root: String): Boolean {
        if (host.isBlank() || host.length > 253 || host.contains(" ") || host.contains("@")) return false
        if (!host.matches(Regex("^[a-z0-9]([a-z0-9-]*[a-z0-9])?(\\.[a-z0-9]([a-z0-9-]*[a-z0-9])?)+$"))) return false
        return host == root || host.endsWith(".$root")
    }

    fun parseDohJson(rawJson: String): DohResponse {
        val status = Regex(""""Status"\s*:\s*(\d+)""").find(rawJson)?.groupValues?.get(1)?.toIntOrNull() ?: -1
        val answers = mutableListOf<DohAnswer>()
        val answerSection = Regex(""""Answer"\s*:\s*\[(.*?)]""", setOf(RegexOption.DOT_MATCHES_ALL))
            .find(rawJson)?.groupValues?.get(1).orEmpty()
        if (answerSection.isNotBlank()) {
            val objRegex = Regex("""\{([^{}]*)\}""")
            objRegex.findAll(answerSection).forEach { m ->
                val block = m.groupValues[1]
                val name = Regex(""""name"\s*:\s*"([^"]*)"""").find(block)?.groupValues?.get(1).orEmpty().trimEnd('.')
                val type = Regex(""""type"\s*:\s*(\d+)""").find(block)?.groupValues?.get(1)?.toIntOrNull() ?: 0
                val ttl = Regex(""""TTL"\s*:\s*(\d+)""").find(block)?.groupValues?.get(1)?.toIntOrNull() ?: 0
                val data = Regex(""""data"\s*:\s*"((?:[^"\\]|\\.)*)"""").find(block)?.groupValues?.get(1)
                    ?.replace("\\\"", "\"")
                    ?.trim()
                    ?.removeSurrounding("\"")
                    .orEmpty()
                if (data.isNotBlank()) {
                    answers.add(DohAnswer(name, type, ttl, data))
                }
            }
        }
        return DohResponse(status, answers)
    }

    fun evaluateEmailSecurity(
        domain: String,
        txtRecords: List<String>,
        dmarcRecords: List<String>,
        caaRecords: List<String>,
        mxRecords: List<String>
    ): EmailSecurityAssessment {
        val spf = txtRecords.firstOrNull { it.lowercase(Locale.US).contains("v=spf1") }
        val dmarc = dmarcRecords.firstOrNull { it.lowercase(Locale.US).contains("v=dmarc1") }
            ?: txtRecords.firstOrNull { it.lowercase(Locale.US).contains("v=dmarc1") }

        var score = 0
        val recs = mutableListOf<String>()

        val spfStatus = when {
            spf == null -> {
                recs.add("Add a TXT SPF record (e.g., \"v=spf1 include:_spf.yourmail.com -all\") to prevent email spoofing.")
                "MISSING (High Risk)"
            }
            spf.contains("-all") -> {
                score += 35
                "STRONG (-all hard fail)"
            }
            spf.contains("~all") -> {
                score += 25
                recs.add("Consider tightening SPF from softfail (~all) to hardfail (-all) once all mail senders are verified.")
                "MODERATE (~all soft fail)"
            }
            spf.contains("+all") -> {
                recs.add("CRITICAL: SPF uses +all which allows ANY server to spoof your domain. Change to -all immediately.")
                "WEAK (+all allows all senders)"
            }
            else -> {
                score += 15
                recs.add("Clarify SPF default mechanism with ~all or -all.")
                "PARTIAL (neutral/custom)"
            }
        }

        val dmarcLower = dmarc?.lowercase(Locale.US).orEmpty()
        val dmarcStatus = when {
            dmarc == null -> {
                recs.add("Publish a _dmarc.$domain TXT record (start with \"v=DMARC1; p=quarantine; rua=mailto:dmarc@$domain\").")
                "MISSING (High Risk)"
            }
            dmarcLower.contains("p=reject") -> {
                score += 40
                "STRONG (p=reject)"
            }
            dmarcLower.contains("p=quarantine") -> {
                score += 30
                recs.add("Move DMARC policy from p=quarantine to p=reject after verifying legitimate mail flows.")
                "MODERATE (p=quarantine)"
            }
            dmarcLower.contains("p=none") -> {
                score += 15
                recs.add("DMARC is in monitor-only mode (p=none). Upgrade to p=quarantine or p=reject to block spoofing.")
                "MONITOR ONLY (p=none)"
            }
            else -> {
                score += 10
                "CUSTOM"
            }
        }
        if (dmarc != null && !dmarcLower.contains("rua=")) {
            recs.add("Add an aggregate report address (rua=mailto:...) to your DMARC record for visibility.")
        }

        if (caaRecords.isNotEmpty()) {
            score += 15
        } else {
            recs.add("Add DNS CAA records (e.g., 0 issue \"letsencrypt.org\") to restrict which CAs can issue SSL certs.")
        }

        if (mxRecords.isNotEmpty()) {
            score += 10
        } else {
            score += 10 // Non-mail domain gets neutral credit when SPF/DMARC still evaluated
        }

        val finalScore = score.coerceIn(0, 100)
        val grade = when {
            finalScore >= 90 -> "A+"
            finalScore >= 80 -> "A"
            finalScore >= 70 -> "B"
            finalScore >= 55 -> "C"
            finalScore >= 35 -> "D"
            else -> "F"
        }

        val text = buildString {
            appendLine("==================================================")
            appendLine("  📧 DNS & Email Security Audit: $domain")
            appendLine("  Score: $finalScore/100  |  Grade: $grade")
            appendLine("==================================================")
            appendLine("  SPF   : $spfStatus")
            if (spf != null) appendLine("          $spf")
            appendLine("  DMARC : $dmarcStatus")
            if (dmarc != null) appendLine("          $dmarc")
            appendLine("  CAA   : ${if (caaRecords.isEmpty()) "MISSING" else "${caaRecords.size} record(s)"}")
            caaRecords.forEach { appendLine("          • $it") }
            appendLine("  MX    : ${if (mxRecords.isEmpty()) "(none)" else "${mxRecords.size} mail server(s)"}")
            mxRecords.forEach { appendLine("          • $it") }
            if (recs.isNotEmpty()) {
                appendLine("--------------------------------------------------")
                appendLine("  Hardening Recommendations:")
                recs.forEachIndexed { idx, r -> appendLine("  ${idx + 1}. $r") }
            }
            appendLine("==================================================")
        }

        val json = buildString {
            append("{")
            append("\"status\":\"ok\",")
            append("\"domain\":${jStr(domain)},")
            append("\"score\":$finalScore,")
            append("\"grade\":${jStr(grade)},")
            append("\"spfStatus\":${jStr(spfStatus)},")
            append("\"spfRecord\":${if (spf == null) "null" else jStr(spf)},")
            append("\"dmarcStatus\":${jStr(dmarcStatus)},")
            append("\"dmarcRecord\":${if (dmarc == null) "null" else jStr(dmarc)},")
            append("\"caaRecords\":${jArr(caaRecords)},")
            append("\"mxRecords\":${jArr(mxRecords)},")
            append("\"recommendations\":${jArr(recs)}")
            append("}")
        }

        return EmailSecurityAssessment(
            domain = domain,
            spfRecord = spf,
            spfStatus = spfStatus,
            dmarcRecord = dmarc,
            dmarcStatus = dmarcStatus,
            caaRecords = caaRecords,
            mxRecords = mxRecords,
            score = finalScore,
            grade = grade,
            recommendations = recs,
            formattedText = text,
            jsonOutput = json
        )
    }

    fun evaluateCnameTakeoverRisk(host: String, cnameTargets: List<String>, dnsStatus: Int): CnameRiskResult {
        val lowerTargets = cnameTargets.map { it.lowercase(Locale.US).trimEnd('.') }
        val matched = lowerTargets.firstNotNullOfOrNull { target ->
            CLOUD_CNAME_PROVIDERS.firstOrNull { (suffix, _) ->
                target == suffix || target.endsWith(".$suffix")
            }?.second
        }
        return when {
            cnameTargets.isEmpty() -> CnameRiskResult(
                host = host,
                cnameChain = emptyList(),
                dnsStatus = dnsStatus,
                matchedProvider = null,
                riskLevel = "INFO",
                advisory = "No CNAME record found for $host (A/AAAA or NXDOMAIN directly)."
            )
            matched != null && (dnsStatus == 3 || dnsStatus == 2) -> CnameRiskResult(
                host = host,
                cnameChain = cnameTargets,
                dnsStatus = dnsStatus,
                matchedProvider = matched,
                riskLevel = "HIGH",
                advisory = "POTENTIAL DANGLING CNAME ($matched): CNAME points to ${cnameTargets.last()} but DNS returned status $dnsStatus (NXDOMAIN/SERVFAIL). Remediation: remove stale DNS CNAME or re-provision the target service."
            )
            matched != null -> CnameRiskResult(
                host = host,
                cnameChain = cnameTargets,
                dnsStatus = dnsStatus,
                matchedProvider = matched,
                riskLevel = "LOW",
                advisory = "CNAME delegates to $matched (${cnameTargets.last()}) and currently resolves (DNS status $dnsStatus). Verify custom domain binding remains claimed."
            )
            dnsStatus == 3 -> CnameRiskResult(
                host = host,
                cnameChain = cnameTargets,
                dnsStatus = dnsStatus,
                matchedProvider = null,
                riskLevel = "MEDIUM",
                advisory = "CNAME points to unresolved target ${cnameTargets.last()} (NXDOMAIN). Clean up unused DNS entries."
            )
            else -> CnameRiskResult(
                host = host,
                cnameChain = cnameTargets,
                dnsStatus = dnsStatus,
                matchedProvider = null,
                riskLevel = "OK",
                advisory = "CNAME chain resolves normally: ${cnameTargets.joinToString(" -> ")}"
            )
        }
    }

    fun fingerprintWafFromHeaders(
        url: String,
        statusCode: Int,
        headers: Map<String, String>,
        setCookies: List<String> = emptyList()
    ): WafDetectionResult {
        val h = headers.entries.associate { it.key.lowercase(Locale.US) to it.value }
        val cookieJoined = setCookies.joinToString("; ").lowercase(Locale.US)
        val server = h["server"].orEmpty().lowercase(Locale.US)
        val via = h["via"].orEmpty().lowercase(Locale.US)
        val poweredBy = h["x-powered-by"].orEmpty().lowercase(Locale.US)

        val providers = linkedSetOf<String>()
        val evidence = mutableListOf<String>()

        fun add(name: String, proof: String) {
            providers.add(name)
            evidence.add("$name <- $proof")
        }

        if (h.containsKey("cf-ray") || h.containsKey("cf-cache-status") || server.contains("cloudflare") || cookieJoined.contains("__cf_bm")) {
            add("Cloudflare WAF/CDN", "cf-ray=${h["cf-ray"] ?: "present"}, server=${h["server"] ?: "-"}")
        }
        if (h.containsKey("x-amz-cf-id") || h.containsKey("x-amz-cf-pop") || via.contains("cloudfront")) {
            add("AWS CloudFront", "x-amz-cf-id / via header")
        }
        if (h.containsKey("x-amzn-requestid") && h.containsKey("x-amzn-errortype")) {
            add("AWS WAF / API Gateway", "x-amzn headers")
        }
        if (server.contains("akamaighost") || h.containsKey("x-akamai-transformed") || h.containsKey("akamai-grn")) {
            add("Akamai Kona / Edge CDN", "Akamai response header")
        }
        if (h.containsKey("x-served-by") && h["x-served-by"]!!.contains("cache-", true) || h.containsKey("x-fastly-request-id")) {
            add("Fastly CDN / Signal Sciences", "x-served-by / x-fastly-request-id")
        }
        if (h.containsKey("x-iinfo") || h["x-cdn"].orEmpty().contains("imperva", true) || cookieJoined.contains("incap_ses") || cookieJoined.contains("visid_incap")) {
            add("Imperva / Incapsula WAF", "x-iinfo / incap cookie")
        }
        if (h.containsKey("x-sucuri-id") || server.contains("sucuri")) {
            add("Sucuri CloudProxy WAF", "x-sucuri-id / server")
        }
        if (h.containsKey("x-azure-ref") || h.containsKey("x-fd-healthprobe")) {
            add("Azure Front Door / WAF", "x-azure-ref")
        }
        if (h.containsKey("x-vercel-id") || server.contains("vercel")) {
            add("Vercel Edge Network", "x-vercel-id")
        }
        if (h.containsKey("x-nf-request-id") || server.contains("netlify")) {
            add("Netlify Edge", "x-nf-request-id")
        }
        if (server == "gws" || server == "esf" || server.contains("google frontend") || h.containsKey("x-cloud-trace-context")) {
            add("Google Frontend / Cloud Armor", "server=$server")
        }
        if (cookieJoined.contains("bigipserver") || server.contains("big-ip") || server.contains("f5")) {
            add("F5 BIG-IP ASM/LTM", "BIGipServer cookie / server")
        }
        if (server.contains("ddos-guard")) {
            add("DDoS-Guard", "server=ddos-guard")
        }
        if (server.contains("mod_security") || poweredBy.contains("mod_security")) {
            add("ModSecurity WAF", "ModSecurity banner")
        }

        val text = buildString {
            appendLine("==================================================")
            appendLine("  🛡️ Passive WAF / CDN Fingerprint")
            appendLine("  URL: $url (HTTP $statusCode)")
            appendLine("==================================================")
            if (providers.isEmpty()) {
                appendLine("  Result : No well-known WAF/CDN signature detected in passive headers.")
                appendLine("  Server : ${h["server"] ?: "(hidden)"}")
            } else {
                appendLine("  Detected (${providers.size}): ${providers.joinToString(", ")}")
                evidence.forEach { appendLine("    • $it") }
            }
            appendLine("==================================================")
        }

        val json = """{"status":"ok","url":${jStr(url)},"httpStatus":$statusCode,"detected":${jArr(providers.toList())},"evidence":${jArr(evidence)}}"""
        return WafDetectionResult(url, statusCode, providers.toList(), evidence, text, json)
    }

    fun parseWaybackLines(rawText: String, filter: String = "", limit: Int = 100): List<String> {
        if (rawText.isBlank()) return emptyList()
        val f = filter.trim().lowercase(Locale.US)
        return rawText.lines()
            .asSequence()
            .map { it.trim() }
            .filter { it.startsWith("http://") || it.startsWith("https://") }
            .filter { f.isEmpty() || it.lowercase(Locale.US).contains(f) }
            .distinct()
            .take(limit.coerceIn(1, 2000))
            .toList()
    }

    fun evaluateClickjacking(url: String, headers: Map<String, String>): String {
        val h = headers.entries.associate { it.key.lowercase(Locale.US) to it.value }
        val xfo = h["x-frame-options"]
        val csp = h["content-security-policy"]
        val frameAncestors = csp?.split(";")
            ?.map { it.trim() }
            ?.firstOrNull { it.lowercase(Locale.US).startsWith("frame-ancestors") }

        val protected = !xfo.isNullOrBlank() || !frameAncestors.isNullOrBlank()
        return buildString {
            appendLine("==================================================")
            appendLine("  🖼️ Clickjacking / Framing Protection Audit")
            appendLine("  URL: $url")
            appendLine("==================================================")
            appendLine("  Status              : ${if (protected) "✅ PROTECTED" else "❌ VULNERABLE TO FRAMING"}")
            appendLine("  X-Frame-Options     : ${xfo ?: "Missing"}")
            appendLine("  CSP frame-ancestors : ${frameAncestors ?: "Missing"}")
            if (!protected) {
                appendLine("  Fix Recommendation  : Add `Content-Security-Policy: frame-ancestors 'none'` and `X-Frame-Options: DENY`.")
            }
            appendLine("==================================================")
        }
    }

    fun evaluateHsts(url: String, headers: Map<String, String>, httpRedirectsToHttps: Boolean? = null): String {
        val h = headers.entries.associate { it.key.lowercase(Locale.US) to it.value }
        val hsts = h["strict-transport-security"]
        val maxAge = Regex("""max-age=(\d+)""", RegexOption.IGNORE_CASE).find(hsts.orEmpty())?.groupValues?.get(1)?.toLongOrNull() ?: 0L
        val hasSub = hsts?.contains("includeSubDomains", ignoreCase = true) == true
        val hasPreload = hsts?.contains("preload", ignoreCase = true) == true

        val verdict = when {
            hsts.isNullOrBlank() -> "❌ MISSING"
            maxAge >= 31_536_000L && hasSub && hasPreload -> "✅ EXCELLENT (Preload Ready)"
            maxAge >= 31_536_000L && hasSub -> "✅ STRONG (1+ year + includeSubDomains)"
            maxAge >= 15_768_000L -> "⚠️ MODERATE (Consider 1yr + includeSubDomains)"
            else -> "⚠️ WEAK (max-age too short: $maxAge s)"
        }
        return buildString {
            appendLine("==================================================")
            appendLine("  🔒 HSTS & HTTPS Enforcement Audit")
            appendLine("  URL: $url")
            appendLine("==================================================")
            appendLine("  Verdict           : $verdict")
            appendLine("  Header Value      : ${hsts ?: "Missing"}")
            appendLine("  max-age           : $maxAge seconds")
            appendLine("  includeSubDomains : $hasSub")
            appendLine("  preload           : $hasPreload")
            if (httpRedirectsToHttps != null) {
                appendLine("  HTTP -> HTTPS     : ${if (httpRedirectsToHttps) "✅ Redirects to HTTPS" else "⚠️ No automatic HTTPS redirect"}")
            }
            if (hsts.isNullOrBlank() || maxAge < 31_536_000L) {
                appendLine("  Fix Recommendation: Strict-Transport-Security: max-age=31536000; includeSubDomains; preload")
            }
            appendLine("==================================================")
        }
    }

    fun evaluateHttpMethods(url: String, statusCode: Int, allowHeader: String?, corsMethods: String?): String {
        val raw = (allowHeader ?: corsMethods).orEmpty()
        val methods = raw.split(",").map { it.trim().uppercase(Locale.US) }.filter { it.isNotBlank() }.distinct()
        val risky = methods.filter { it in setOf("TRACE", "TRACK", "PUT", "DELETE", "CONNECT", "PROPFIND") }
        return buildString {
            appendLine("==================================================")
            appendLine("  ⚙️ HTTP Methods Posture Audit (Passive OPTIONS)")
            appendLine("  URL: $url (OPTIONS HTTP $statusCode)")
            appendLine("==================================================")
            appendLine("  Allow Header      : ${allowHeader ?: "(not advertised)"}")
            if (!corsMethods.isNullOrBlank()) appendLine("  CORS Allow-Methods: $corsMethods")
            if (risky.isNotEmpty()) {
                appendLine("  ⚠️ Review Needed  : ${risky.joinToString(", ")}")
                appendLine("  Recommendation    : Disable unnecessary methods like TRACE/TRACK at the web server or reverse proxy.")
            } else {
                appendLine("  ✅ Status         : No legacy risky methods (TRACE/PUT/DELETE) advertised on root OPTIONS.")
            }
            appendLine("==================================================")
        }
    }

    fun evaluateSecurityTxt(url: String, statusCode: Int, body: String): String {
        val found = statusCode in 200..299 && body.contains("Contact:", ignoreCase = true)
        val fields = linkedMapOf<String, MutableList<String>>()
        if (found) {
            body.lines().forEach { line ->
                val t = line.trim()
                if (t.isNotEmpty() && !t.startsWith("#") && t.contains(":")) {
                    val k = t.substringBefore(":").trim()
                    val v = t.substringAfter(":").trim()
                    fields.getOrPut(k) { mutableListOf() }.add(v)
                }
            }
        }
        return buildString {
            appendLine("==================================================")
            appendLine("  📄 RFC 9116 security.txt Audit")
            appendLine("  URL: $url (HTTP $statusCode)")
            appendLine("==================================================")
            if (!found) {
                appendLine("  Status: ❌ Missing or invalid /.well-known/security.txt")
                appendLine("  Recommendation: Publish /.well-known/security.txt with Contact: and Expires: fields.")
            } else {
                appendLine("  Status: ✅ Valid RFC 9116 security.txt found")
                fields.forEach { (k, vals) ->
                    vals.forEach { v -> appendLine("  $k: $v") }
                }
                if (fields.keys.none { it.equals("Expires", true) }) {
                    appendLine("  ⚠️ Missing mandatory RFC 9116 'Expires:' field.")
                }
            }
            appendLine("==================================================")
        }
    }

    fun maskSecretPreview(secret: String): String {
        val s = secret.trim()
        if (s.length <= 8) return "****"
        return "${s.take(4)}****${s.takeLast(4)} (len=${s.length})"
    }

    // =========================================================================
    // Live Network / OSINT Operations (Passive Read-Only)
    // =========================================================================

    suspend fun findSubdomains(
        domainInput: String,
        resolveDns: Boolean = true,
        probeHttp: Boolean = false,
        full: Boolean = false
    ): SubdomainReport = withContext(Dispatchers.IO) {
        val root = extractRootDomain(domainInput)
        if (root.isBlank() || !root.contains(".")) {
            val err = "Invalid domain: '$domainInput'. Example: tbrowser subdomains example.com"
            return@withContext SubdomainReport(root, emptyList(), emptyList(), 0, 0, err, """{"status":"error","message":${jStr(err)}}""")
        }

        val sources = mutableListOf<String>()
        val discovered = linkedSetOf<String>()
        val passiveIpHints = mutableMapOf<String, String>()

        // 1. Passive Certificate Transparency logs via crt.sh
        val crtUrl = "https://crt.sh/?q=${URLEncoder.encode("%.$root", "UTF-8")}&output=json"
        val crtBody = httpGetText(crtUrl, timeoutMs = 12_000)
        if (crtBody != null && crtBody.contains("name_value")) {
            val fromCrt = parseCrtShJson(crtBody, root)
            if (fromCrt.isNotEmpty()) {
                sources.add("crt.sh (CT logs: ${fromCrt.size})")
                discovered.addAll(fromCrt)
            }
        }

        // 2. Passive OSINT Hostsearch via HackerTarget
        val htUrl = "https://api.hackertarget.com/hostsearch/?q=${URLEncoder.encode(root, "UTF-8")}"
        val htBody = httpGetText(htUrl, timeoutMs = 10_000)
        if (htBody != null) {
            val fromHt = parseHackerTargetHostSearch(htBody, root)
            if (fromHt.isNotEmpty()) {
                sources.add("hackertarget (OSINT: ${fromHt.size})")
                discovered.addAll(fromHt.keys)
                passiveIpHints.putAll(fromHt)
            }
        }

        // Always include the root domain itself if nothing else returned
        discovered.add(root)
        val sortedHosts = discovered.sorted()

        val resolveCap = if (full) 150 else 50
        val probeCap = if (full) 45 else 20

        val entries = if (resolveDns || probeHttp) {
            coroutineScope {
                val toCheck = sortedHosts.take(resolveCap)
                val checked = toCheck.chunked(12).flatMap { batch ->
                    batch.map { host ->
                        async(Dispatchers.IO) {
                            val ips = try {
                                InetAddress.getAllByName(host).mapNotNull { it.hostAddress }.distinct()
                            } catch (_: Exception) {
                                emptyList()
                            }
                            val resolved = ips.isNotEmpty()
                            if (probeHttp && resolved) {
                                val probe = passiveHttpProbe("https://$host") ?: passiveHttpProbe("http://$host")
                                SubdomainEntry(
                                    host = host,
                                    ips = ips,
                                    resolved = true,
                                    httpStatus = probe?.first,
                                    serverHeader = probe?.second,
                                    pageTitle = probe?.third
                                )
                            } else {
                                SubdomainEntry(
                                    host = host,
                                    ips = if (ips.isNotEmpty()) ips else listOfNotNull(passiveIpHints[host]?.takeIf { it.isNotBlank() }),
                                    resolved = resolved
                                )
                            }
                        }
                    }.awaitAll()
                }
                val remaining = sortedHosts.drop(resolveCap).map { host ->
                    val hint = passiveIpHints[host]?.takeIf { it.isNotBlank() }
                    SubdomainEntry(host = host, ips = listOfNotNull(hint), resolved = false)
                }
                if (probeHttp) {
                    // Already probed resolved ones up to resolveCap; keep within reasonable bounds
                    (checked.take(probeCap) + checked.drop(probeCap) + remaining)
                } else {
                    checked + remaining
                }
            }
        } else {
            sortedHosts.map { host ->
                val hint = passiveIpHints[host]?.takeIf { it.isNotBlank() }
                SubdomainEntry(host = host, ips = listOfNotNull(hint), resolved = hint != null)
            }
        }

        val resolvedCount = entries.count { it.resolved }
        val displayList = if (full) entries else entries.take(100)

        val formatted = buildString {
            appendLine("============================================================")
            appendLine("  🌐 Passive Subdomain Finder: $root")
            appendLine("  Sources   : ${if (sources.isEmpty()) "DNS direct (CT/OSINT rate-limited)" else sources.joinToString(" + ")}")
            appendLine("  Discovered: ${entries.size} unique host(s)  |  Live DNS Resolved: $resolvedCount")
            appendLine("============================================================")
            val liveEntries = displayList.filter { it.resolved }
            val passiveOnly = displayList.filterNot { it.resolved }
            if (liveEntries.isNotEmpty()) {
                appendLine("  [LIVE RESOLVED SUBDOMAINS (${liveEntries.size})]")
                liveEntries.forEach { e ->
                    val ipStr = e.ips.take(2).joinToString(",")
                    val httpStr = e.httpStatus?.let { " [HTTP $it]" }.orEmpty()
                    val srvStr = e.serverHeader?.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
                    val titleStr = e.pageTitle?.takeIf { it.isNotBlank() }?.let { " — ${it.take(45)}" }.orEmpty()
                    appendLine("  ✅ ${e.host}  ->  $ipStr$httpStr$srvStr$titleStr")
                }
            }
            if (passiveOnly.isNotEmpty()) {
                appendLine("------------------------------------------------------------")
                appendLine("  [PASSIVE / HISTORICAL CT SUBDOMAINS (${passiveOnly.size})]")
                passiveOnly.forEach { e ->
                    val hint = if (e.ips.isNotEmpty()) " (hint: ${e.ips.first()})" else ""
                    appendLine("  • ${e.host}$hint")
                }
            }
            if (!full && entries.size > displayList.size) {
                appendLine("  ... +${entries.size - displayList.size} more (re-run with --log for complete list)")
            }
            appendLine("============================================================")
        }

        val json = buildString {
            append("{")
            append("\"status\":\"ok\",")
            append("\"rootDomain\":${jStr(root)},")
            append("\"sources\":${jArr(sources)},")
            append("\"totalDiscovered\":${entries.size},")
            append("\"resolvedCount\":$resolvedCount,")
            append("\"subdomains\":[")
            displayList.forEachIndexed { idx, e ->
                if (idx > 0) append(",")
                append("{")
                append("\"host\":${jStr(e.host)},")
                append("\"resolved\":${e.resolved},")
                append("\"ips\":${jArr(e.ips)},")
                append("\"httpStatus\":${e.httpStatus ?: "null"},")
                append("\"server\":${if (e.serverHeader == null) "null" else jStr(e.serverHeader)},")
                append("\"title\":${if (e.pageTitle == null) "null" else jStr(e.pageTitle)}")
                append("}")
            }
            append("]}")
        }

        SubdomainReport(root, sources, entries, entries.size, resolvedCount, formatted, json)
    }

    suspend fun queryDoh(name: String, type: String): DohResponse = withContext(Dispatchers.IO) {
        val url = "https://dns.google/resolve?name=${URLEncoder.encode(name, "UTF-8")}&type=${URLEncoder.encode(type, "UTF-8")}"
        val raw = httpGetText(url, timeoutMs = 8_000) ?: return@withContext DohResponse(-1, emptyList())
        parseDohJson(raw)
    }

    suspend fun auditDnsAndEmailSecurity(domainInput: String): EmailSecurityAssessment = withContext(Dispatchers.IO) {
        val domain = extractRootDomain(domainInput)
        val (txt, dmarc, caa, mx) = coroutineScope {
            val t1 = async { queryDoh(domain, "TXT").answers.map { it.data } }
            val t2 = async { queryDoh("_dmarc.$domain", "TXT").answers.map { it.data } }
            val t3 = async { queryDoh(domain, "CAA").answers.map { it.data } }
            val t4 = async { queryDoh(domain, "MX").answers.map { it.data } }
            Quad(t1.await(), t2.await(), t3.await(), t4.await())
        }
        evaluateEmailSecurity(domain, txt, dmarc, caa, mx)
    }

    suspend fun auditSubdomainTakeoverRisk(hostInput: String): Pair<String, String> = withContext(Dispatchers.IO) {
        val host = normalizeDomain(hostInput)
        val cnameResp = queryDoh(host, "CNAME")
        val cnames = cnameResp.answers.filter { it.type == 5 }.map { it.data.trimEnd('.') }
        val finalDnsStatus = if (cnames.isNotEmpty()) {
            queryDoh(cnames.last(), "A").status
        } else {
            cnameResp.status
        }
        val res = evaluateCnameTakeoverRisk(host, cnames, finalDnsStatus)
        val text = buildString {
            appendLine("==================================================")
            appendLine("  🔎 Passive CNAME / Subdomain Takeover Risk Audit")
            appendLine("  Host: ${res.host}")
            appendLine("==================================================")
            appendLine("  Risk Level      : ${res.riskLevel}")
            appendLine("  CNAME Chain     : ${if (res.cnameChain.isEmpty()) "(none)" else res.cnameChain.joinToString(" -> ")}")
            appendLine("  DNS Status Code : ${res.dnsStatus} (0=NOERROR, 2=SERVFAIL, 3=NXDOMAIN)")
            if (res.matchedProvider != null) appendLine("  Cloud Provider  : ${res.matchedProvider}")
            appendLine("  Assessment      : ${res.advisory}")
            appendLine("==================================================")
        }
        val json = """{"status":"ok","host":${jStr(res.host)},"riskLevel":${jStr(res.riskLevel)},"dnsStatus":${res.dnsStatus},"matchedProvider":${if (res.matchedProvider == null) "null" else jStr(res.matchedProvider)},"cnameChain":${jArr(res.cnameChain)},"advisory":${jStr(res.advisory)}}"""
        text to json
    }

    suspend fun fetchWaybackUrls(domainInput: String, filter: String = "", full: Boolean = false): Pair<String, String> = withContext(Dispatchers.IO) {
        val domain = extractRootDomain(domainInput)
        val limit = if (full) 500 else 80
        val url = "https://web.archive.org/cdx/search/cdx?url=${URLEncoder.encode("*.$domain/*", "UTF-8")}&output=txt&fl=original&collapse=urlkey&limit=$limit"
        val raw = httpGetText(url, timeoutMs = 15_000).orEmpty()
        val urls = parseWaybackLines(raw, filter, limit)
        val text = buildString {
            appendLine("==================================================")
            appendLine("  🕰️ Wayback Machine Passive URL Archive: $domain")
            if (filter.isNotBlank()) appendLine("  Filter: $filter")
            appendLine("  Found : ${urls.size} archived URL(s)")
            appendLine("==================================================")
            if (urls.isEmpty()) {
                appendLine("  (No archived URLs returned or Wayback CDX rate-limited)")
            } else {
                urls.forEachIndexed { idx, u -> appendLine("  ${idx + 1}. $u") }
            }
            appendLine("==================================================")
        }
        val json = """{"status":"ok","domain":${jStr(domain)},"filter":${jStr(filter)},"count":${urls.size},"urls":${jArr(urls)}}"""
        text to json
    }

    suspend fun detectWafAndCdn(urlInput: String): WafDetectionResult = withContext(Dispatchers.IO) {
        val target = WebSecurityAuditor.normalizeTargetUrl(urlInput)
        val (code, headers, cookies) = fetchHeadersAndCookies(target)
        fingerprintWafFromHeaders(target, code, headers, cookies)
    }

    suspend fun auditClickjackingLive(urlInput: String): String = withContext(Dispatchers.IO) {
        val target = WebSecurityAuditor.normalizeTargetUrl(urlInput)
        val (_, headers, _) = fetchHeadersAndCookies(target)
        evaluateClickjacking(target, headers)
    }

    suspend fun auditHstsLive(urlInput: String): String = withContext(Dispatchers.IO) {
        val target = WebSecurityAuditor.normalizeTargetUrl(urlInput)
        val (_, headers, _) = fetchHeadersAndCookies(target)
        val httpUrl = target.replaceFirst("https://", "http://")
        val redirectsToHttps = try {
            val conn = (URL(httpUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 5000
                readTimeout = 5000
                setRequestProperty("User-Agent", UA)
            }
            val code = conn.responseCode
            val loc = conn.getHeaderField("Location").orEmpty()
            conn.disconnect()
            code in 300..399 && loc.startsWith("https://", ignoreCase = true)
        } catch (_: Exception) {
            null
        }
        evaluateHsts(target, headers, redirectsToHttps)
    }

    suspend fun auditHttpMethodsLive(urlInput: String): String = withContext(Dispatchers.IO) {
        val target = WebSecurityAuditor.normalizeTargetUrl(urlInput)
        try {
            val conn = (URL(target).openConnection() as HttpURLConnection).apply {
                requestMethod = "OPTIONS"
                connectTimeout = 7000
                readTimeout = 7000
                setRequestProperty("User-Agent", UA)
            }
            val code = conn.responseCode
            val allow = conn.getHeaderField("Allow")
            val cors = conn.getHeaderField("Access-Control-Allow-Methods")
            conn.disconnect()
            evaluateHttpMethods(target, code, allow, cors)
        } catch (e: Exception) {
            "HTTP OPTIONS audit failed for $target: ${e.message}"
        }
    }

    suspend fun auditSecurityTxtLive(urlInput: String): String = withContext(Dispatchers.IO) {
        val target = WebSecurityAuditor.normalizeTargetUrl(urlInput)
        val origin = try {
            val u = URI(target)
            "${u.scheme}://${u.authority}"
        } catch (_: Exception) {
            target.trimEnd('/')
        }
        val secUrl = "$origin/.well-known/security.txt"
        try {
            val conn = (URL(secUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 7000
                readTimeout = 7000
                setRequestProperty("User-Agent", UA)
            }
            val code = conn.responseCode
            val body = try {
                val s = if (code in 200..399) conn.inputStream else conn.errorStream
                s?.bufferedReader()?.readText()?.take(8000).orEmpty()
            } catch (_: Exception) { "" }
            conn.disconnect()
            evaluateSecurityTxt(secUrl, code, body)
        } catch (e: Exception) {
            "security.txt check failed for $secUrl: ${e.message}"
        }
    }

    suspend fun runComprehensiveSecurityReport(urlInput: String, htmlSample: String = ""): Pair<String, String> = withContext(Dispatchers.IO) {
        val target = WebSecurityAuditor.normalizeTargetUrl(urlInput)
        val domain = extractRootDomain(target)
        val (baseAudit, emailSec, waf) = coroutineScope {
            val a = async { WebSecurityAuditor.runFullAudit(target, htmlSample) }
            val b = async { auditDnsAndEmailSecurity(domain) }
            val c = async { detectWafAndCdn(target) }
            Triple(a.await(), b.await(), c.await())
        }
        val combinedScore = ((baseAudit.headerAudit.score * 0.65) + (emailSec.score * 0.35)).toInt().coerceIn(0, 100)
        val grade = when {
            combinedScore >= 90 -> "A+"
            combinedScore >= 80 -> "A"
            combinedScore >= 70 -> "B"
            combinedScore >= 55 -> "C"
            combinedScore >= 35 -> "D"
            else -> "F"
        }

        val text = buildString {
            appendLine("============================================================")
            appendLine("  🛡️ EXECUTIVE WEBSITE SECURITY ASSESSMENT REPORT (v6.0)")
            appendLine("  Target : ${baseAudit.url}")
            appendLine("  Domain : $domain  |  HTTP ${baseAudit.statusCode}")
            appendLine("  OVERALL POSTURE: $grade ($combinedScore/100)")
            appendLine("============================================================")
            appendLine("  [1] HTTP Security Headers : ${baseAudit.headerAudit.grade} (${baseAudit.headerAudit.score}/100)")
            baseAudit.headerAudit.checks.filterNot { it.present }.forEach { c ->
                appendLine("      ❌ [${c.severity}] Missing ${c.name} -> ${c.recommendation}")
            }
            appendLine("  [2] TLS / SSL Certificate : ${if (baseAudit.ssl.isHttps) "${baseAudit.ssl.tlsVersion} (${baseAudit.ssl.daysRemaining}d left)" else "No HTTPS"}")
            appendLine("  [3] WAF / CDN Detection   : ${if (waf.detectedProviders.isEmpty()) "None fingerprinted" else waf.detectedProviders.joinToString(", ")}")
            appendLine("  [4] DNS & Email Security  : ${emailSec.grade} (${emailSec.score}/100) | SPF=${emailSec.spfStatus} | DMARC=${emailSec.dmarcStatus}")
            appendLine("  [5] Tech Stack            : ${if (baseAudit.technologies.isEmpty()) "Minimal/Hidden" else baseAudit.technologies.joinToString(", ")}")
            appendLine("  [6] Policy Files          : robots.txt=${if (baseAudit.robotsPresent) "Yes" else "No"} | security.txt=${if (baseAudit.securityTxtPresent) "Yes" else "No"}")
            if (emailSec.recommendations.isNotEmpty()) {
                appendLine("------------------------------------------------------------")
                appendLine("  Top Defensive Remediation Priorities:")
                emailSec.recommendations.take(4).forEachIndexed { i, r -> appendLine("  ${i + 1}. $r") }
            }
            appendLine("============================================================")
        }

        val json = """{"status":"ok","url":${jStr(baseAudit.url)},"domain":${jStr(domain)},"overallScore":$combinedScore,"overallGrade":${jStr(grade)},"headerScore":${baseAudit.headerAudit.score},"headerGrade":${jStr(baseAudit.headerAudit.grade)},"emailScore":${emailSec.score},"emailGrade":${jStr(emailSec.grade)},"waf":${jArr(waf.detectedProviders)},"technologies":${jArr(baseAudit.technologies)},"robotsPresent":${baseAudit.robotsPresent},"securityTxtPresent":${baseAudit.securityTxtPresent}}"""
        text to json
    }

    // =========================================================================
    // Live DOM Defensive Security Audit JavaScript Builders
    // =========================================================================

    fun buildMixedContentAuditJs(): String = """
        (function(){
          var isHttps = location.protocol === 'https:';
          var findings = [];
          var checks = [
            ['script[src]', 'src', 'HIGH'],
            ['iframe[src]', 'src', 'HIGH'],
            ['link[rel="stylesheet"][href]', 'href', 'HIGH'],
            ['form[action]', 'action', 'MEDIUM'],
            ['img[src]', 'src', 'LOW'],
            ['video[src],audio[src],source[src]', 'src', 'LOW']
          ];
          checks.forEach(function(c){
            document.querySelectorAll(c[0]).forEach(function(el){
              var v = el.getAttribute(c[1]) || '';
              if (v.toLowerCase().indexOf('http://') === 0) {
                findings.push({tag: el.tagName.toLowerCase(), attr: c[1], url: v, severity: c[2]});
              }
            });
          });
          return JSON.stringify({url: location.href, isHttps: isHttps, count: findings.length, findings: findings.slice(0, 100)});
        })();
    """.trimIndent()

    fun buildSriAuditJs(): String = """
        (function(){
          var origin = location.origin;
          var missing = [];
          var protectedCount = 0;
          document.querySelectorAll('script[src], link[rel="stylesheet"][href]').forEach(function(el){
            var raw = el.getAttribute('src') || el.getAttribute('href') || '';
            try {
              var u = new URL(raw, location.href);
              if (u.origin !== origin && (u.protocol === 'http:' || u.protocol === 'https:')) {
                var integ = el.getAttribute('integrity');
                if (integ && integ.trim().length > 0) {
                  protectedCount++;
                } else {
                  missing.push({tag: el.tagName.toLowerCase(), url: u.href, crossorigin: el.getAttribute('crossorigin') || 'none'});
                }
              }
            } catch(e){}
          });
          return JSON.stringify({url: location.href, protectedExternal: protectedCount, missingSriCount: missing.length, missingSri: missing.slice(0, 100)});
        })();
    """.trimIndent()

    fun buildFormSecurityAuditJs(): String = """
        (function(){
          var forms = [];
          document.querySelectorAll('form').forEach(function(f, idx){
            var action = f.getAttribute('action') || location.href;
            var method = (f.getAttribute('method') || 'GET').toUpperCase();
            var hasCsrf = false;
            var hasPassword = false;
            var pwAutocompleteUnsafe = false;
            f.querySelectorAll('input').forEach(function(inp){
              var n = ((inp.name || '') + ' ' + (inp.id || '')).toLowerCase();
              var t = (inp.type || '').toLowerCase();
              if (t === 'hidden' && /(csrf|xsrf|token|nonce|authenticity)/.test(n)) hasCsrf = true;
              if (t === 'password') {
                hasPassword = true;
                var ac = (inp.getAttribute('autocomplete') || '').toLowerCase();
                if (ac === 'on') pwAutocompleteUnsafe = true;
              }
            });
            var issues = [];
            if (action.toLowerCase().indexOf('http://') === 0) issues.push('Insecure HTTP form action');
            if (method === 'POST' && !hasCsrf) issues.push('No obvious hidden anti-CSRF token field detected');
            if (pwAutocompleteUnsafe) issues.push('Password input explicitly sets autocomplete=on');
            forms.push({index: idx, method: method, action: action, hasPassword: hasPassword, hasCsrfHint: hasCsrf, issues: issues});
          });
          var tabnabbingLinks = 0;
          document.querySelectorAll('a[target="_blank"]').forEach(function(a){
            var rel = (a.getAttribute('rel') || '').toLowerCase();
            if (rel.indexOf('noopener') === -1) tabnabbingLinks++;
          });
          return JSON.stringify({url: location.href, formCount: forms.length, unsafeTargetBlankLinks: tabnabbingLinks, forms: forms.slice(0, 50)});
        })();
    """.trimIndent()

    fun buildClientSecretAuditJs(): String = """
        (function(){
          var patterns = [
            {name: 'AWS Access Key ID', re: /AKIA[0-9A-Z]{16}/g},
            {name: 'Google API Key', re: /AIza[0-9A-Za-z\-_]{35}/g},
            {name: 'GitHub Personal Token', re: /ghp_[0-9A-Za-z]{36}/g},
            {name: 'Slack Token', re: /xox[baprs]-[0-9A-Za-z\-]{10,48}/g},
            {name: 'Stripe Live Key', re: /(?:sk|rk)_live_[0-9a-zA-Z]{20,}/g},
            {name: 'Private Key Header', re: /-----BEGIN (?:RSA |EC |OPENSSH )?PRIVATE KEY-----/g}
          ];
          var corpus = '';
          document.querySelectorAll('script:not([src])').forEach(function(s){ corpus += '\n' + (s.textContent || ''); });
          corpus += '\n' + (document.documentElement ? document.documentElement.innerHTML.slice(0, 120000) : '');
          var findings = [];
          var seen = {};
          patterns.forEach(function(p){
            var m;
            while ((m = p.re.exec(corpus)) !== null) {
              var raw = m[0];
              var masked = raw.length > 8 ? (raw.slice(0,4) + '****' + raw.slice(-4)) : '****';
              var key = p.name + ':' + masked;
              if (!seen[key]) {
                seen[key] = true;
                findings.push({type: p.name, preview: masked, length: raw.length});
              }
            }
          });
          return JSON.stringify({url: location.href, scannedChars: corpus.length, findingsCount: findings.length, findings: findings});
        })();
    """.trimIndent()

    // =========================================================================
    // Internal HTTP & Pure-Kotlin JSON Utilities
    // =========================================================================

    private fun httpGetText(urlStr: String, timeoutMs: Int = 10_000): String? {
        return try {
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                setRequestProperty("User-Agent", UA)
                setRequestProperty("Accept", "application/json, text/plain, */*")
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else null
            val text = stream?.use { BufferedReader(InputStreamReader(it)).readText() }
            conn.disconnect()
            text
        } catch (_: Exception) {
            null
        }
    }

    private fun fetchHeadersAndCookies(urlStr: String): Triple<Int, Map<String, String>, List<String>> {
        return try {
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = true
                connectTimeout = 8000
                readTimeout = 8000
                setRequestProperty("User-Agent", UA)
            }
            val code = conn.responseCode
            val headers = linkedMapOf<String, String>()
            val cookies = mutableListOf<String>()
            conn.headerFields.forEach { (k, vals) ->
                if (k != null && !vals.isNullOrEmpty()) {
                    if (k.equals("Set-Cookie", ignoreCase = true)) {
                        cookies.addAll(vals)
                    } else {
                        headers[k] = vals.joinToString("; ")
                    }
                }
            }
            conn.disconnect()
            Triple(code, headers, cookies)
        } catch (_: Exception) {
            Triple(0, emptyMap(), emptyList())
        }
    }

    private fun passiveHttpProbe(urlStr: String): Triple<Int, String?, String?>? {
        return try {
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = true
                connectTimeout = 3500
                readTimeout = 3500
                setRequestProperty("User-Agent", UA)
            }
            val code = conn.responseCode
            val server = conn.getHeaderField("Server")
            val bodyHead = try {
                val s = if (code in 200..399) conn.inputStream else conn.errorStream
                s?.bufferedReader()?.readText()?.take(4096).orEmpty()
            } catch (_: Exception) { "" }
            conn.disconnect()
            val title = Regex("<title[^>]*>(.*?)</title>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
                .find(bodyHead)?.groupValues?.get(1)?.replace(Regex("\\s+"), " ")?.trim()
            Triple(code, server, title)
        } catch (_: Exception) {
            null
        }
    }

    private fun jStr(value: String): String {
        val sb = StringBuilder(value.length + 2)
        sb.append('"')
        for (ch in value) {
            when (ch) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> if (ch.code < 0x20) sb.append(String.format(Locale.US, "\\u%04x", ch.code)) else sb.append(ch)
            }
        }
        sb.append('"')
        return sb.toString()
    }

    private fun jArr(items: List<String>): String = items.joinToString(prefix = "[", postfix = "]", separator = ",") { jStr(it) }

    private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)
}
