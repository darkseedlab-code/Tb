package com.example.util

import com.example.server.BrowserController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.InetAddress
import java.net.URI
import java.security.cert.X509Certificate
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Passive & Defensive Web Security Assessment & Recon Engine.
 * Provides HTTP Security Headers grading, TLS/SSL Certificate inspection,
 * Technology Stack fingerprinting, Client-Side Storage & JWT decoding,
 * and JS/Form/Endpoint discovery.
 */
object WebSecurityAuditor {

    private val okHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    data class HeaderCheck(
        val name: String,
        val present: Boolean,
        val value: String?,
        val severity: String,
        val recommendation: String
    )

    data class HeaderAuditResult(
        val score: Int,
        val grade: String,
        val checks: List<HeaderCheck>,
        val infoLeaks: Map<String, String>,
        val corsOrigin: String?
    )

    data class DecodedJwt(
        val source: String,
        val key: String,
        val headerJson: String,
        val payloadJson: String,
        val isExpired: Boolean?,
        val rawPreview: String
    )

    data class SslInspectionResult(
        val url: String,
        val isHttps: Boolean,
        val tlsVersion: String,
        val cipherSuite: String,
        val subject: String,
        val issuer: String,
        val validFrom: String,
        val validUntil: String,
        val daysRemaining: Long,
        val sans: List<String>,
        val error: String? = null
    )

    data class FullAuditReport(
        val url: String,
        val host: String,
        val statusCode: Int,
        val ipAddresses: List<String>,
        val headersMap: Map<String, String>,
        val headerAudit: HeaderAuditResult,
        val ssl: SslInspectionResult,
        val technologies: List<String>,
        val robotsPresent: Boolean,
        val securityTxtPresent: Boolean,
        val formattedText: String
    )

    /**
     * Pure JVM-safe HTTP Security Header evaluator (0–100 score, A+ to F grade).
     */
    fun evaluateSecurityHeaders(headers: Map<String, String>): HeaderAuditResult {
        val lowerMap = headers.entries.associate { it.key.lowercase() to it.value }

        val spec = listOf(
            Triple("Strict-Transport-Security", "HIGH", "Enable HSTS (max-age=31536000; includeSubDomains)"),
            Triple("Content-Security-Policy", "HIGH", "Define strict Content-Security-Policy to mitigate XSS"),
            Triple("X-Frame-Options", "MEDIUM", "Set X-Frame-Options: DENY or SAMEORIGIN against clickjacking"),
            Triple("X-Content-Type-Options", "MEDIUM", "Set X-Content-Type-Options: nosniff"),
            Triple("Referrer-Policy", "LOW", "Set Referrer-Policy: strict-origin-when-cross-origin"),
            Triple("Permissions-Policy", "LOW", "Restrict browser features via Permissions-Policy"),
            Triple("Cross-Origin-Opener-Policy", "LOW", "Set Cross-Origin-Opener-Policy: same-origin"),
            Triple("Cross-Origin-Resource-Policy", "LOW", "Set Cross-Origin-Resource-Policy: same-origin")
        )

        val weights = mapOf(
            "strict-transport-security" to 20,
            "content-security-policy" to 25,
            "x-frame-options" to 15,
            "x-content-type-options" to 10,
            "referrer-policy" to 10,
            "permissions-policy" to 8,
            "cross-origin-opener-policy" to 6,
            "cross-origin-resource-policy" to 6
        )

        var score = 0
        val checks = spec.map { (name, severity, rec) ->
            val key = name.lowercase()
            val value = lowerMap[key]
            val present = !value.isNullOrBlank()
            if (present) {
                score += weights[key] ?: 5
            }
            HeaderCheck(name, present, value, severity, rec)
        }

        val leakKeys = listOf("server", "x-powered-by", "x-aspnet-version", "x-generator", "via")
        val leaks = linkedMapOf<String, String>()
        for (lk in leakKeys) {
            lowerMap[lk]?.takeIf { it.isNotBlank() }?.let { leaks[lk] = it }
        }
        if (leaks.containsKey("x-powered-by") || leaks.containsKey("x-aspnet-version")) {
            score = (score - 5).coerceAtLeast(0)
        }

        val corsOrigin = lowerMap["access-control-allow-origin"]
        if (corsOrigin == "*") {
            score = (score - 5).coerceAtLeast(0)
        }

        val grade = when {
            score >= 90 -> "A+"
            score >= 80 -> "A"
            score >= 65 -> "B"
            score >= 50 -> "C"
            score >= 30 -> "D"
            else -> "F"
        }

        return HeaderAuditResult(
            score = score.coerceIn(0, 100),
            grade = grade,
            checks = checks,
            infoLeaks = leaks,
            corsOrigin = corsOrigin
        )
    }

    /**
     * Pure JVM-safe Base64URL JWT decoder (inspects header & payload without mutating anything).
     */
    fun decodeJwtToken(token: String, source: String = "unknown", key: String = "token"): DecodedJwt? {
        val trimmed = token.trim().removePrefix("Bearer ").trim()
        val parts = trimmed.split(".")
        if (parts.size != 3) return null
        if (!parts[0].startsWith("eyJ") || !parts[1].startsWith("eyJ")) return null

        return try {
            val headerStr = decodeBase64Url(parts[0])
            val payloadStr = decodeBase64Url(parts[1])
            if (!headerStr.trimStart().startsWith("{") || !payloadStr.trimStart().startsWith("{")) {
                return null
            }
            val expRegex = Regex("\"exp\"\\s*:\\s*(\\d+)")
            val expSec = expRegex.find(payloadStr)?.groupValues?.getOrNull(1)?.toLongOrNull()
            val isExpired = expSec?.let { (System.currentTimeMillis() / 1000L) > it }

            DecodedJwt(
                source = source,
                key = key,
                headerJson = headerStr,
                payloadJson = payloadStr,
                isExpired = isExpired,
                rawPreview = if (trimmed.length > 42) "${trimmed.take(20)}...${trimmed.takeLast(14)}" else trimmed
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun decodeBase64Url(input: String): String {
        val normalized = input.replace('-', '+').replace('_', '/')
        val padLen = (4 - normalized.length % 4) % 4
        val padded = normalized + "=".repeat(padLen)
        val decodedBytes = java.util.Base64.getDecoder().decode(padded)
        return String(decodedBytes, Charsets.UTF_8)
    }

    fun normalizeTargetUrl(raw: String): String {
        val t = raw.trim()
        return if (t.startsWith("http://") || t.startsWith("https://")) t else "https://$t"
    }

    /**
     * Runs a complete passive security audit on the target URL:
     * DNS resolution, HTTP Security Headers Grade, TLS/SSL Cert, Tech Stack, robots.txt & security.txt.
     */
    suspend fun runFullAudit(targetUrl: String, htmlSnippet: String = ""): FullAuditReport = withContext(Dispatchers.IO) {
        val url = normalizeTargetUrl(targetUrl)
        val host = try { URI(url).host ?: url } catch (_: Exception) { url }

        val ips = try {
            InetAddress.getAllByName(host).mapNotNull { it.hostAddress }.distinct()
        } catch (_: Exception) {
            emptyList()
        }

        var statusCode = 0
        val headersMap = linkedMapOf<String, String>()
        var bodySample = htmlSnippet
        var sslResult = SslInspectionResult(
            url = url,
            isHttps = url.startsWith("https://"),
            tlsVersion = "N/A",
            cipherSuite = "N/A",
            subject = "N/A",
            issuer = "N/A",
            validFrom = "N/A",
            validUntil = "N/A",
            daysRemaining = 0,
            sans = emptyList()
        )

        try {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/124.0.0.0 Mobile Safari/537.36")
                .build()

            okHttpClient.newCall(req).execute().use { resp ->
                statusCode = resp.code
                for (i in 0 until resp.headers.size) {
                    val k = resp.headers.name(i)
                    val v = resp.headers.value(i)
                    headersMap[k] = if (headersMap.containsKey(k)) "${headersMap[k]}; $v" else v
                }

                // Extract TLS handshake & X509 certificate details
                val handshake = resp.handshake
                if (handshake != null) {
                    val leaf = handshake.peerCertificates.firstOrNull() as? X509Certificate
                    val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
                    val validFrom = leaf?.notBefore?.let { sdf.format(it) } ?: "Unknown"
                    val validUntil = leaf?.notAfter?.let { sdf.format(it) } ?: "Unknown"
                    val daysLeft = leaf?.notAfter?.let {
                        TimeUnit.MILLISECONDS.toDays(it.time - System.currentTimeMillis())
                    } ?: 0L
                    val sans = try {
                        leaf?.subjectAlternativeNames?.mapNotNull { it.getOrNull(1)?.toString() }?.distinct()?.take(15)
                            ?: emptyList()
                    } catch (_: Exception) {
                        emptyList()
                    }

                    sslResult = SslInspectionResult(
                        url = url,
                        isHttps = true,
                        tlsVersion = handshake.tlsVersion.javaName,
                        cipherSuite = handshake.cipherSuite.javaName,
                        subject = leaf?.subjectX500Principal?.name ?: "Unknown",
                        issuer = leaf?.issuerX500Principal?.name ?: "Unknown",
                        validFrom = validFrom,
                        validUntil = validUntil,
                        daysRemaining = daysLeft,
                        sans = sans
                    )
                }

                if (bodySample.isBlank()) {
                    bodySample = resp.body?.string()?.take(60_000) ?: ""
                }
            }
        } catch (e: Exception) {
            sslResult = sslResult.copy(error = e.message ?: "Connection failed")
        }

        val headerAudit = evaluateSecurityHeaders(headersMap)
        val techs = detectTechnologies(headersMap, bodySample)

        val origin = try {
            val u = URI(url)
            "${u.scheme ?: "https"}://${u.authority}"
        } catch (_: Exception) {
            url.trimEnd('/')
        }
        val robotsPresent = headExists("$origin/robots.txt")
        val securityTxtPresent = headExists("$origin/.well-known/security.txt")

        val text = formatFullAuditText(
            url = url,
            host = host,
            statusCode = statusCode,
            ips = ips,
            headerAudit = headerAudit,
            ssl = sslResult,
            techs = techs,
            robotsPresent = robotsPresent,
            securityTxtPresent = securityTxtPresent
        )

        FullAuditReport(
            url = url,
            host = host,
            statusCode = statusCode,
            ipAddresses = ips,
            headersMap = headersMap,
            headerAudit = headerAudit,
            ssl = sslResult,
            technologies = techs,
            robotsPresent = robotsPresent,
            securityTxtPresent = securityTxtPresent,
            formattedText = text
        )
    }

    fun detectTechnologies(headers: Map<String, String>, html: String): List<String> {
        val found = linkedSetOf<String>()
        val lowerHeaders = headers.entries.associate { it.key.lowercase() to it.value.lowercase() }
        val lowerHtml = html.lowercase()

        lowerHeaders["server"]?.let { s ->
            when {
                s.contains("cloudflare") -> found.add("Cloudflare CDN/WAF")
                s.contains("nginx") -> found.add("Nginx")
                s.contains("apache") -> found.add("Apache HTTP Server")
                s.contains("vercel") -> found.add("Vercel")
                s.contains("netlify") -> found.add("Netlify")
                s.contains("gws") || s.contains("sffe") -> found.add("Google Web Server")
                s.contains("cloudfront") -> found.add("AWS CloudFront")
                s.contains("iis") -> found.add("Microsoft IIS")
                else -> found.add("Server: ${headers.entries.firstOrNull { it.key.equals("server", true) }?.value}")
            }
        }
        if (lowerHeaders.containsKey("cf-ray")) found.add("Cloudflare")
        if (lowerHeaders.containsKey("x-vercel-id")) found.add("Vercel")
        if (lowerHeaders.containsKey("x-amz-cf-id")) found.add("AWS CloudFront")
        lowerHeaders["x-powered-by"]?.let { found.add("Powered-By: $it") }

        if (lowerHtml.contains("__next_data__") || lowerHtml.contains("/_next/static")) found.add("Next.js")
        if (lowerHtml.contains("__nuxt__") || lowerHtml.contains("/_nuxt/")) found.add("Nuxt.js")
        if (lowerHtml.contains("data-reactroot") || lowerHtml.contains("react-dom") || lowerHtml.contains("__react")) found.add("React")
        if (lowerHtml.contains("data-v-") || lowerHtml.contains("vue.js") || lowerHtml.contains("vue.min.js")) found.add("Vue.js")
        if (lowerHtml.contains("ng-version") || lowerHtml.contains("angular")) found.add("Angular")
        if (lowerHtml.contains("svelte")) found.add("Svelte")
        if (lowerHtml.contains("wp-content/") || lowerHtml.contains("wp-includes/")) found.add("WordPress")
        if (lowerHtml.contains("cdn.shopify.com") || lowerHtml.contains("shopify.theme")) found.add("Shopify")
        if (lowerHtml.contains("jquery")) found.add("jQuery")
        if (lowerHtml.contains("bootstrap")) found.add("Bootstrap")
        if (lowerHtml.contains("tailwindcss") || lowerHtml.contains("tw-")) found.add("Tailwind CSS")
        if (lowerHtml.contains("googletagmanager") || lowerHtml.contains("gtag(")) found.add("Google Analytics / GTM")
        if (lowerHtml.contains("recaptcha") || lowerHtml.contains("grecaptcha")) found.add("Google reCAPTCHA")
        if (lowerHtml.contains("turnstile")) found.add("Cloudflare Turnstile")

        return found.toList()
    }

    /**
     * Inspects live browser localStorage, sessionStorage, document.cookie, and auto-decodes any JWTs.
     */
    suspend fun inspectStorageAndJwt(controller: BrowserController): Pair<JSONObject, String> {
        val js = """
            (function() {
                try {
                    var ls = {};
                    try {
                        for (var i = 0; i < localStorage.length; i++) {
                            var k = localStorage.key(i);
                            ls[k] = (localStorage.getItem(k) || '').substring(0, 2000);
                        }
                    } catch(e) {}
                    var ss = {};
                    try {
                        for (var j = 0; j < sessionStorage.length; j++) {
                            var sk = sessionStorage.key(j);
                            ss[sk] = (sessionStorage.getItem(sk) || '').substring(0, 2000);
                        }
                    } catch(e) {}
                    return JSON.stringify({
                        status: 'ok',
                        url: window.location.href,
                        localStorage: ls,
                        sessionStorage: ss,
                        cookies: document.cookie || ''
                    });
                } catch(err) {
                    return JSON.stringify({ status: 'error', error: err.message });
                }
            })();
        """.trimIndent()

        val raw = controller.executeJs(js)
        val cleaned = DomInspector.cleanJsonResult(raw)
        val json = try { JSONObject(cleaned) } catch (_: Exception) {
            JSONObject().apply { put("status", "error"); put("raw", cleaned) }
        }

        val jwts = mutableListOf<DecodedJwt>()
        val lsObj = json.optJSONObject("localStorage") ?: JSONObject()
        val ssObj = json.optJSONObject("sessionStorage") ?: JSONObject()

        fun scanJsonObj(obj: JSONObject, sourceName: String) {
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val v = obj.optString(k, "")
                decodeJwtToken(v, sourceName, k)?.let { jwts.add(it) }
            }
        }
        scanJsonObj(lsObj, "localStorage")
        scanJsonObj(ssObj, "sessionStorage")

        val cookieRaw = json.optString("cookies", "")
        cookieRaw.split(";").forEach { part ->
            val eq = part.indexOf('=')
            if (eq > 0) {
                val k = part.substring(0, eq).trim()
                val v = part.substring(eq + 1).trim()
                decodeJwtToken(v, "cookie", k)?.let { jwts.add(it) }
            }
        }

        val jwtArr = JSONArray()
        jwts.forEach { jwt ->
            jwtArr.put(JSONObject().apply {
                put("source", jwt.source)
                put("key", jwt.key)
                put("expired", jwt.isExpired ?: JSONObject.NULL)
                put("header", jwt.headerJson)
                put("payload", jwt.payloadJson)
            })
        }
        json.put("jwtCount", jwts.size)
        json.put("decodedJwts", jwtArr)

        val formatted = buildString {
            appendLine("==================================================")
            appendLine("  🔑 Storage & JWT Inspector")
            appendLine("  URL: ${json.optString("url", "active page")}")
            appendLine("==================================================")
            appendLine("📦 localStorage (${lsObj.length()} keys):")
            if (lsObj.length() == 0) appendLine("  (empty)")
            val lsKeys = lsObj.keys()
            while (lsKeys.hasNext()) {
                val k = lsKeys.next()
                appendLine("  • $k = ${lsObj.optString(k).take(120)}")
            }
            appendLine("")
            appendLine("📦 sessionStorage (${ssObj.length()} keys):")
            if (ssObj.length() == 0) appendLine("  (empty)")
            val ssKeys = ssObj.keys()
            while (ssKeys.hasNext()) {
                val k = ssKeys.next()
                appendLine("  • $k = ${ssObj.optString(k).take(120)}")
            }
            appendLine("")
            appendLine("🪙 Decoded JWT Tokens (${jwts.size} found):")
            if (jwts.isEmpty()) {
                appendLine("  (No JWT tokens detected in storage or JS-readable cookies)")
            } else {
                jwts.forEachIndexed { idx, jwt ->
                    val expTag = when (jwt.isExpired) {
                        true -> " [EXPIRED]"
                        false -> " [ACTIVE]"
                        null -> ""
                    }
                    appendLine("  #${idx + 1} [${jwt.source}] ${jwt.key}$expTag")
                    appendLine("     Header : ${jwt.headerJson}")
                    appendLine("     Payload: ${jwt.payloadJson}")
                }
            }
            appendLine("==================================================")
        }

        return Pair(json, formatted)
    }

    /**
     * Extracts all script files, inline API endpoints, forms, hidden inputs, and source maps from the active page.
     */
    suspend fun inspectEndpointsAndForms(controller: BrowserController): Pair<JSONObject, String> {
        val js = """
            (function() {
                try {
                    var scripts = [];
                    document.querySelectorAll('script[src]').forEach(function(s) {
                        if (s.src) scripts.push(s.src);
                    });
                    var forms = [];
                    document.querySelectorAll('form').forEach(function(f, idx) {
                        var inputs = [];
                        f.querySelectorAll('input, textarea, select').forEach(function(inp) {
                            inputs.push((inp.name || inp.id || 'unnamed') + ':' + (inp.type || inp.tagName.toLowerCase()));
                        });
                        forms.push({
                            index: idx + 1,
                            method: (f.method || 'GET').toUpperCase(),
                            action: f.action || window.location.href,
                            inputs: inputs.slice(0, 20)
                        });
                    });
                    var apiSet = {};
                    var html = document.documentElement.innerHTML;
                    var apiRegex = /["'](\/(?:api|v[0-9]+|graphql|auth|oauth|admin|internal|rest|rpc|wp-json)[a-zA-Z0-9_\/\-.?=&#%]*)["']/g;
                    var m;
                    var count = 0;
                    while ((m = apiRegex.exec(html)) !== null && count < 120) {
                        apiSet[m[1]] = true;
                        count++;
                    }
                    var sourceMaps = [];
                    var smRegex = /sourceMappingURL=([^\s'"*]+)/g;
                    while ((m = smRegex.exec(html)) !== null && sourceMaps.length < 30) {
                        sourceMaps.push(m[1]);
                    }
                    return JSON.stringify({
                        status: 'ok',
                        url: window.location.href,
                        scripts: scripts.slice(0, 80),
                        apiEndpoints: Object.keys(apiSet),
                        forms: forms.slice(0, 30),
                        sourceMaps: sourceMaps
                    });
                } catch(err) {
                    return JSON.stringify({ status: 'error', error: err.message });
                }
            })();
        """.trimIndent()

        val raw = controller.executeJs(js)
        val cleaned = DomInspector.cleanJsonResult(raw)
        val json = try { JSONObject(cleaned) } catch (_: Exception) {
            JSONObject().apply { put("status", "error"); put("raw", cleaned) }
        }

        val scripts = json.optJSONArray("scripts") ?: JSONArray()
        val apis = json.optJSONArray("apiEndpoints") ?: JSONArray()
        val forms = json.optJSONArray("forms") ?: JSONArray()
        val maps = json.optJSONArray("sourceMaps") ?: JSONArray()

        val formatted = buildString {
            appendLine("==================================================")
            appendLine("  📜 JS Files, Forms & API Endpoint Recon")
            appendLine("  URL: ${json.optString("url", "active page")}")
            appendLine("==================================================")
            appendLine("⚡ Discovered API-like Paths (${apis.length()}):")
            if (apis.length() == 0) appendLine("  (none detected in rendered HTML)")
            for (i in 0 until apis.length()) appendLine("  • ${apis.optString(i)}")
            appendLine("")
            appendLine("📝 Forms & Inputs (${forms.length()}):")
            if (forms.length() == 0) appendLine("  (no forms on page)")
            for (i in 0 until forms.length()) {
                val f = forms.optJSONObject(i) ?: continue
                val inpArr = f.optJSONArray("inputs") ?: JSONArray()
                val inpList = (0 until inpArr.length()).map { inpArr.optString(it) }.joinToString(", ")
                appendLine("  #${f.optInt("index")} [${f.optString("method")}] ${f.optString("action")}")
                if (inpList.isNotBlank()) appendLine("     Fields: $inpList")
            }
            appendLine("")
            appendLine("📜 External / Bundled Scripts (${scripts.length()}):")
            for (i in 0 until scripts.length().coerceAtMost(35)) appendLine("  • ${scripts.optString(i)}")
            if (maps.length() > 0) {
                appendLine("")
                appendLine("🗺️ Source Maps Referenced (${maps.length()}):")
                for (i in 0 until maps.length()) appendLine("  • ${maps.optString(i)}")
            }
            appendLine("==================================================")
        }

        return Pair(json, formatted)
    }

    private fun headExists(url: String): Boolean {
        return try {
            val req = Request.Builder().url(url).head().build()
            okHttpClient.newCall(req).execute().use { it.code in 200..299 }
        } catch (_: Exception) {
            false
        }
    }

    private fun formatFullAuditText(
        url: String,
        host: String,
        statusCode: Int,
        ips: List<String>,
        headerAudit: HeaderAuditResult,
        ssl: SslInspectionResult,
        techs: List<String>,
        robotsPresent: Boolean,
        securityTxtPresent: Boolean
    ): String = buildString {
        appendLine("==================================================")
        appendLine("  🛡️ Passive Security & Recon Audit Report")
        appendLine("==================================================")
        appendLine("  Target   : $url (HTTP $statusCode)")
        appendLine("  Host/IPs : $host -> ${ips.joinToString(", ").ifBlank { "unresolved" }}")
        appendLine("  Grade    : ${headerAudit.grade} (${headerAudit.score}/100)")
        appendLine("  Files    : robots.txt=${if (robotsPresent) "FOUND" else "no"} | security.txt=${if (securityTxtPresent) "FOUND" else "no"}")
        appendLine("--------------------------------------------------")
        appendLine("  🔐 TLS / SSL Certificate:")
        if (ssl.error != null) {
            appendLine("     Error: ${ssl.error}")
        } else if (!ssl.isHttps) {
            appendLine("     [!] Target is plain HTTP (no TLS encryption)")
        } else {
            appendLine("     Protocol : ${ssl.tlsVersion} (${ssl.cipherSuite})")
            appendLine("     Subject  : ${ssl.subject}")
            appendLine("     Issuer   : ${ssl.issuer}")
            appendLine("     Validity : ${ssl.validFrom} -> ${ssl.validUntil} (${ssl.daysRemaining} days left)")
            if (ssl.sans.isNotEmpty()) {
                appendLine("     SANs     : ${ssl.sans.joinToString(", ")}")
            }
        }
        appendLine("--------------------------------------------------")
        appendLine("  📋 Security Headers Audit:")
        for (chk in headerAudit.checks) {
            val mark = if (chk.present) "✅" else "❌ [${chk.severity}]"
            val detail = if (chk.present) chk.value?.take(70) ?: "" else chk.recommendation
            appendLine("     $mark ${chk.name}: $detail")
        }
        if (headerAudit.infoLeaks.isNotEmpty()) {
            appendLine("  ⚠️ Info Disclosure Headers:")
            headerAudit.infoLeaks.forEach { (k, v) -> appendLine("     • $k: $v") }
        }
        if (headerAudit.corsOrigin != null) {
            appendLine("  🌐 CORS Allow-Origin: ${headerAudit.corsOrigin}")
        }
        appendLine("--------------------------------------------------")
        appendLine("  🧬 Detected Technologies (${techs.size}):")
        appendLine("     ${techs.joinToString(" | ").ifBlank { "None fingerprinted" }}")
        appendLine("==================================================")
    }
}
