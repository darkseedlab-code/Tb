package com.example.server

import com.example.util.SiteZipExporter
import com.example.util.SubdomainAndSecAuditEngine
import com.example.util.WebSecurityAuditor
import org.json.JSONArray
import org.json.JSONObject

data class BinaryRouteReply(
    val statusCode: Int = 200,
    val contentType: String = "application/zip",
    val bytes: ByteArray,
    val extraHeaders: Map<String, String> = emptyMap(),
    val summary: String,
    val isSuccess: Boolean = true
)

/**
 * Modular HTTP route handler for:
 * - /export/zip (Full website/domain source code + assets ZIP archive)
 * - /audit, /headers, /ssl, /tls, /tech, /storage, /jwt, /endpoints
 * - v6.0 Passive OSINT & Defensive Web Security Assessment Suite:
 *   /subdomains, /subdomains/live, /subdomains/takeover,
 *   /sec/dns-mail, /sec/spf-dmarc, /sec/caa, /sec/waf, /sec/wayback,
 *   /sec/clickjack, /sec/hsts, /sec/methods, /sec/security-txt,
 *   /sec/mixed-content, /sec/sri, /sec/form-audit, /sec/secret-scan, /sec/report
 */
object SecurityToolsRouteHandler {

    private val TEXT_ROUTES = setOf(
        "/audit", "/audit.json",
        "/headers", "/headers.json",
        "/ssl", "/tls",
        "/tech",
        "/storage", "/jwt",
        "/endpoints",
        "/subdomains", "/subdomains.json",
        "/subdomains/live",
        "/subdomains/takeover",
        "/sec/dns-mail", "/sec/spf-dmarc", "/sec/caa",
        "/sec/waf", "/sec/wayback",
        "/sec/clickjack", "/sec/hsts", "/sec/methods", "/sec/security-txt",
        "/sec/mixed-content", "/sec/sri", "/sec/form-audit", "/sec/secret-scan",
        "/sec/report"
    )

    fun canHandleText(path: String): Boolean {
        val clean = path.removePrefix("/headless")
        return clean in TEXT_ROUTES
    }

    fun isZipExportPath(path: String): Boolean {
        return path == "/export/zip" || path == "/zip" || path == "/mirror/zip" || path == "/headless/export/zip"
    }

    suspend fun handleZipExport(
        controller: BrowserController,
        queryParams: Map<String, String>,
        payload: String?
    ): BinaryRouteReply {
        return try {
            val requestedUrl = queryParams["url"] ?: extractField(payload, "url")
            val includeExternal = queryParams["external"]?.toBooleanStrictOrNull()
                ?: extractField(payload, "external")?.toBooleanStrictOrNull()
                ?: false
            val maxFiles = queryParams["maxFiles"]?.toIntOrNull()
                ?: extractField(payload, "maxFiles")?.toIntOrNull()
                ?: 60

            val result = SiteZipExporter.exportSiteToZip(
                controller = controller,
                requestedUrl = requestedUrl,
                includeExternal = includeExternal,
                maxFiles = maxFiles
            )

            BinaryRouteReply(
                statusCode = 200,
                contentType = "application/zip",
                bytes = result.zipBytes,
                extraHeaders = mapOf(
                    "Content-Disposition" to "attachment; filename=\"${result.filename}\"",
                    "X-Export-Filename" to result.filename,
                    "X-Files-Archived" to result.filesArchived.toString(),
                    "X-Target-Url" to result.targetUrl
                ),
                summary = "Exported ZIP: ${result.filename} (${result.filesArchived} files, ${result.totalBytes / 1024}KB)"
            )
        } catch (e: Exception) {
            val errJson = """{"status":"error","message":"ZIP export failed: ${e.message?.replace("\"", "'")}"}"""
            BinaryRouteReply(
                statusCode = 500,
                contentType = "application/json; charset=utf-8",
                bytes = errJson.toByteArray(Charsets.UTF_8),
                summary = "ZIP export error: ${e.message}",
                isSuccess = false
            )
        }
    }

    suspend fun handleTextRoute(
        controller: BrowserController,
        path: String,
        queryParams: Map<String, String>,
        payload: String?
    ): RouteReply {
        val cleanPath = path.removePrefix("/headless")
        val wantJson = cleanPath.endsWith(".json") ||
            queryParams["out_fmt"]?.equals("json", ignoreCase = true) == true ||
            queryParams["format"]?.equals("json", ignoreCase = true) == true
        val fullMode = queryParams["full"]?.equals("true", ignoreCase = true) == true
        val requestedUrl = queryParams["url"] ?: queryParams["domain"] ?: queryParams["host"] ?: extractField(payload, "url")

        suspend fun resolveActiveUrl(): String {
            if (!requestedUrl.isNullOrBlank()) return WebSecurityAuditor.normalizeTargetUrl(requestedUrl)
            val active = controller.getBrowserState()["url"] as? String
            return active?.takeIf { it.startsWith("http") } ?: "https://example.com"
        }

        suspend fun resolveActiveDomain(): String {
            if (!requestedUrl.isNullOrBlank()) return SubdomainAndSecAuditEngine.normalizeDomain(requestedUrl)
            val active = controller.getBrowserState()["url"] as? String
            return SubdomainAndSecAuditEngine.normalizeDomain(active ?: "example.com").ifBlank { "example.com" }
        }

        return when (cleanPath) {
            "/audit", "/audit.json" -> {
                val targetUrl = resolveActiveUrl()
                val htmlSample = if (requestedUrl.isNullOrBlank()) {
                    try { controller.getPageSource().take(60_000) } catch (_: Exception) { "" }
                } else ""
                val report = WebSecurityAuditor.runFullAudit(targetUrl, htmlSample)
                if (wantJson) {
                    val json = JSONObject().apply {
                        put("status", "ok")
                        put("url", report.url)
                        put("host", report.host)
                        put("httpStatus", report.statusCode)
                        put("ipAddresses", JSONArray(report.ipAddresses))
                        put("grade", report.headerAudit.grade)
                        put("score", report.headerAudit.score)
                        put("robotsPresent", report.robotsPresent)
                        put("securityTxtPresent", report.securityTxtPresent)
                        put("technologies", JSONArray(report.technologies))
                        put("tls", JSONObject().apply {
                            put("isHttps", report.ssl.isHttps)
                            put("version", report.ssl.tlsVersion)
                            put("cipher", report.ssl.cipherSuite)
                            put("subject", report.ssl.subject)
                            put("issuer", report.ssl.issuer)
                            put("validFrom", report.ssl.validFrom)
                            put("validUntil", report.ssl.validUntil)
                            put("daysRemaining", report.ssl.daysRemaining)
                            put("sans", JSONArray(report.ssl.sans))
                        })
                        val checksArr = JSONArray()
                        report.headerAudit.checks.forEach { c ->
                            checksArr.put(JSONObject().apply {
                                put("name", c.name)
                                put("present", c.present)
                                put("value", c.value ?: JSONObject.NULL)
                                put("severity", c.severity)
                                put("recommendation", c.recommendation)
                            })
                        }
                        put("headerChecks", checksArr)
                        put("infoLeaks", JSONObject(report.headerAudit.infoLeaks as Map<*, *>))
                    }
                    RouteReply(200, "application/json; charset=utf-8", json.toString(2), "Audit JSON ${report.host} (${report.headerAudit.grade})")
                } else {
                    RouteReply(200, "text/plain; charset=utf-8", report.formattedText, "Audit ${report.host} (${report.headerAudit.grade})")
                }
            }

            "/headers", "/headers.json" -> {
                val targetUrl = resolveActiveUrl()
                val report = WebSecurityAuditor.runFullAudit(targetUrl)
                if (wantJson) {
                    val json = JSONObject().apply {
                        put("status", "ok")
                        put("url", report.url)
                        put("httpStatus", report.statusCode)
                        put("grade", report.headerAudit.grade)
                        put("score", report.headerAudit.score)
                        put("headers", JSONObject(report.headersMap as Map<*, *>))
                        put("infoLeaks", JSONObject(report.headerAudit.infoLeaks as Map<*, *>))
                    }
                    RouteReply(200, "application/json; charset=utf-8", json.toString(2), "Headers JSON ${report.host}")
                } else {
                    val text = buildString {
                        appendLine("==================================================")
                        appendLine("  📋 HTTP Headers & Security Grade: ${report.headerAudit.grade} (${report.headerAudit.score}/100)")
                        appendLine("  URL: ${report.url} (HTTP ${report.statusCode})")
                        appendLine("==================================================")
                        appendLine("Raw Response Headers:")
                        report.headersMap.forEach { (k, v) -> appendLine("  $k: $v") }
                        appendLine("--------------------------------------------------")
                        appendLine("Security Header Checks:")
                        report.headerAudit.checks.forEach { c ->
                            val icon = if (c.present) "✅" else "❌ [${c.severity}]"
                            appendLine("  $icon ${c.name}: ${c.value ?: c.recommendation}")
                        }
                        appendLine("==================================================")
                    }
                    RouteReply(200, "text/plain; charset=utf-8", text, "Headers ${report.host} (${report.headerAudit.grade})")
                }
            }

            "/ssl", "/tls" -> {
                val targetUrl = resolveActiveUrl()
                val report = WebSecurityAuditor.runFullAudit(targetUrl)
                val ssl = report.ssl
                if (wantJson) {
                    val json = JSONObject().apply {
                        put("status", if (ssl.error == null) "ok" else "error")
                        put("url", ssl.url)
                        put("isHttps", ssl.isHttps)
                        put("tlsVersion", ssl.tlsVersion)
                        put("cipherSuite", ssl.cipherSuite)
                        put("subject", ssl.subject)
                        put("issuer", ssl.issuer)
                        put("validFrom", ssl.validFrom)
                        put("validUntil", ssl.validUntil)
                        put("daysRemaining", ssl.daysRemaining)
                        put("sans", JSONArray(ssl.sans))
                        if (ssl.error != null) put("error", ssl.error)
                    }
                    RouteReply(200, "application/json; charset=utf-8", json.toString(2), "TLS JSON ${report.host}")
                } else {
                    val text = buildString {
                        appendLine("==================================================")
                        appendLine("  🔐 SSL / TLS Certificate Inspector")
                        appendLine("  Target: ${ssl.url}")
                        appendLine("==================================================")
                        if (ssl.error != null) {
                            appendLine("  Error: ${ssl.error}")
                        } else if (!ssl.isHttps) {
                            appendLine("  [!] Plain HTTP connection — no TLS certificate present.")
                        } else {
                            appendLine("  Protocol   : ${ssl.tlsVersion}")
                            appendLine("  Cipher     : ${ssl.cipherSuite}")
                            appendLine("  Subject    : ${ssl.subject}")
                            appendLine("  Issuer     : ${ssl.issuer}")
                            appendLine("  Valid From : ${ssl.validFrom}")
                            appendLine("  Valid Until: ${ssl.validUntil} (${ssl.daysRemaining} days left)")
                            if (ssl.sans.isNotEmpty()) {
                                appendLine("  SANs (${ssl.sans.size}):")
                                ssl.sans.forEach { appendLine("    • $it") }
                            }
                        }
                        appendLine("==================================================")
                    }
                    RouteReply(200, "text/plain; charset=utf-8", text, "TLS ${report.host}")
                }
            }

            "/tech" -> {
                val targetUrl = resolveActiveUrl()
                val htmlSample = if (requestedUrl.isNullOrBlank()) {
                    try { controller.getPageSource().take(60_000) } catch (_: Exception) { "" }
                } else ""
                val report = WebSecurityAuditor.runFullAudit(targetUrl, htmlSample)
                if (wantJson) {
                    val json = JSONObject().apply {
                        put("status", "ok")
                        put("url", report.url)
                        put("technologies", JSONArray(report.technologies))
                        put("server", report.headersMap.entries.firstOrNull { it.key.equals("server", true) }?.value ?: "")
                    }
                    RouteReply(200, "application/json; charset=utf-8", json.toString(2), "Tech JSON (${report.technologies.size})")
                } else {
                    val text = buildString {
                        appendLine("🧬 Detected Tech Stack for ${report.url}:")
                        if (report.technologies.isEmpty()) {
                            appendLine("  (No common frameworks/CDNs fingerprinted)")
                        } else {
                            report.technologies.forEach { appendLine("  • $it") }
                        }
                    }
                    RouteReply(200, "text/plain; charset=utf-8", text, "Tech (${report.technologies.size})")
                }
            }

            "/storage", "/jwt" -> {
                if (!requestedUrl.isNullOrBlank()) {
                    controller.openUrl(WebSecurityAuditor.normalizeTargetUrl(requestedUrl), waitForLoad = true)
                }
                val (json, formatted) = WebSecurityAuditor.inspectStorageAndJwt(controller)
                if (wantJson) {
                    RouteReply(200, "application/json; charset=utf-8", json.toString(2), "Storage/JWT JSON")
                } else {
                    RouteReply(200, "text/plain; charset=utf-8", formatted, "Storage/JWT (${json.optInt("jwtCount")} JWTs)")
                }
            }

            "/endpoints" -> {
                if (!requestedUrl.isNullOrBlank()) {
                    controller.openUrl(WebSecurityAuditor.normalizeTargetUrl(requestedUrl), waitForLoad = true)
                }
                val (json, formatted) = WebSecurityAuditor.inspectEndpointsAndForms(controller)
                if (wantJson) {
                    RouteReply(200, "application/json; charset=utf-8", json.toString(2), "Endpoints JSON")
                } else {
                    RouteReply(200, "text/plain; charset=utf-8", formatted, "Endpoints extracted")
                }
            }

            "/subdomains", "/subdomains.json" -> {
                val domain = resolveActiveDomain()
                val resolveDns = queryParams["resolve"]?.toBooleanStrictOrNull() ?: true
                val probeHttp = queryParams["live"]?.toBooleanStrictOrNull() ?: false
                val report = SubdomainAndSecAuditEngine.findSubdomains(domain, resolveDns, probeHttp, fullMode)
                if (wantJson) {
                    RouteReply(200, "application/json; charset=utf-8", report.jsonOutput, "Subdomains JSON ${report.rootDomain} (${report.totalDiscovered})")
                } else {
                    RouteReply(200, "text/plain; charset=utf-8", report.formattedText, "Subdomains ${report.rootDomain} (${report.totalDiscovered}, ${report.resolvedCount} live)")
                }
            }

            "/subdomains/live" -> {
                val domain = resolveActiveDomain()
                val report = SubdomainAndSecAuditEngine.findSubdomains(domain, resolveDns = true, probeHttp = true, full = fullMode)
                if (wantJson) {
                    RouteReply(200, "application/json; charset=utf-8", report.jsonOutput, "Subdomains Live JSON ${report.rootDomain}")
                } else {
                    RouteReply(200, "text/plain; charset=utf-8", report.formattedText, "Subdomains Live ${report.rootDomain} (${report.resolvedCount} live)")
                }
            }

            "/subdomains/takeover" -> {
                val host = resolveActiveDomain()
                val (text, json) = SubdomainAndSecAuditEngine.auditSubdomainTakeoverRisk(host)
                if (wantJson) {
                    RouteReply(200, "application/json; charset=utf-8", json, "CNAME Risk JSON $host")
                } else {
                    RouteReply(200, "text/plain; charset=utf-8", text, "CNAME Risk Audit $host")
                }
            }

            "/sec/dns-mail", "/sec/spf-dmarc" -> {
                val domain = resolveActiveDomain()
                val audit = SubdomainAndSecAuditEngine.auditDnsAndEmailSecurity(domain)
                if (wantJson) {
                    RouteReply(200, "application/json; charset=utf-8", audit.jsonOutput, "DNS/Mail Sec JSON ${audit.domain} (${audit.grade})")
                } else {
                    RouteReply(200, "text/plain; charset=utf-8", audit.formattedText, "DNS/Mail Sec ${audit.domain} (${audit.grade})")
                }
            }

            "/sec/caa" -> {
                val domain = SubdomainAndSecAuditEngine.extractRootDomain(resolveActiveDomain())
                val caa = SubdomainAndSecAuditEngine.queryDoh(domain, "CAA")
                val records = caa.answers.map { it.data }
                if (wantJson) {
                    val json = JSONObject().apply {
                        put("status", "ok")
                        put("domain", domain)
                        put("count", records.size)
                        put("caaRecords", JSONArray(records))
                    }
                    RouteReply(200, "application/json; charset=utf-8", json.toString(2), "CAA JSON $domain")
                } else {
                    val text = buildString {
                        appendLine("==================================================")
                        appendLine("  📜 DNS CAA Certificate Restriction Audit: $domain")
                        appendLine("==================================================")
                        if (records.isEmpty()) {
                            appendLine("  Status: ⚠️ No CAA records configured (any CA may issue certificates).")
                            appendLine("  Fix   : Add DNS record `0 issue \"letsencrypt.org\"` (or your CA).")
                        } else {
                            appendLine("  Status: ✅ ${records.size} CAA record(s) found:")
                            records.forEach { appendLine("    • $it") }
                        }
                        appendLine("==================================================")
                    }
                    RouteReply(200, "text/plain; charset=utf-8", text, "CAA $domain (${records.size})")
                }
            }

            "/sec/waf" -> {
                val targetUrl = resolveActiveUrl()
                val res = SubdomainAndSecAuditEngine.detectWafAndCdn(targetUrl)
                if (wantJson) {
                    RouteReply(200, "application/json; charset=utf-8", res.jsonOutput, "WAF JSON ${res.detectedProviders.size}")
                } else {
                    RouteReply(200, "text/plain; charset=utf-8", res.formattedText, "WAF (${res.detectedProviders.joinToString().ifBlank { "none" }})")
                }
            }

            "/sec/wayback" -> {
                val domain = resolveActiveDomain()
                val filter = queryParams["filter"].orEmpty()
                val (text, json) = SubdomainAndSecAuditEngine.fetchWaybackUrls(domain, filter, fullMode)
                if (wantJson) {
                    RouteReply(200, "application/json; charset=utf-8", json, "Wayback JSON $domain")
                } else {
                    RouteReply(200, "text/plain; charset=utf-8", text, "Wayback $domain")
                }
            }

            "/sec/clickjack" -> {
                val targetUrl = resolveActiveUrl()
                val text = SubdomainAndSecAuditEngine.auditClickjackingLive(targetUrl)
                RouteReply(200, "text/plain; charset=utf-8", text, "Clickjack Audit $targetUrl")
            }

            "/sec/hsts" -> {
                val targetUrl = resolveActiveUrl()
                val text = SubdomainAndSecAuditEngine.auditHstsLive(targetUrl)
                RouteReply(200, "text/plain; charset=utf-8", text, "HSTS Audit $targetUrl")
            }

            "/sec/methods" -> {
                val targetUrl = resolveActiveUrl()
                val text = SubdomainAndSecAuditEngine.auditHttpMethodsLive(targetUrl)
                RouteReply(200, "text/plain; charset=utf-8", text, "HTTP Methods Audit $targetUrl")
            }

            "/sec/security-txt" -> {
                val targetUrl = resolveActiveUrl()
                val text = SubdomainAndSecAuditEngine.auditSecurityTxtLive(targetUrl)
                RouteReply(200, "text/plain; charset=utf-8", text, "security.txt Audit $targetUrl")
            }

            "/sec/mixed-content", "/sec/sri", "/sec/form-audit", "/sec/secret-scan" -> {
                if (!requestedUrl.isNullOrBlank()) {
                    controller.openUrl(WebSecurityAuditor.normalizeTargetUrl(requestedUrl), waitForLoad = true)
                }
                val js = when (cleanPath) {
                    "/sec/mixed-content" -> SubdomainAndSecAuditEngine.buildMixedContentAuditJs()
                    "/sec/sri" -> SubdomainAndSecAuditEngine.buildSriAuditJs()
                    "/sec/form-audit" -> SubdomainAndSecAuditEngine.buildFormSecurityAuditJs()
                    else -> SubdomainAndSecAuditEngine.buildClientSecretAuditJs()
                }
                val raw = unquoteJsJson(controller.executeJs(js))
                if (wantJson) {
                    RouteReply(200, "application/json; charset=utf-8", raw, "DOM Sec JSON $cleanPath")
                } else {
                    val pretty = formatDomSecurityResult(cleanPath, raw)
                    RouteReply(200, "text/plain; charset=utf-8", pretty, "DOM Sec $cleanPath")
                }
            }

            "/sec/report" -> {
                val targetUrl = resolveActiveUrl()
                val htmlSample = if (requestedUrl.isNullOrBlank()) {
                    try { controller.getPageSource().take(60_000) } catch (_: Exception) { "" }
                } else ""
                val (text, json) = SubdomainAndSecAuditEngine.runComprehensiveSecurityReport(targetUrl, htmlSample)
                if (wantJson) {
                    RouteReply(200, "application/json; charset=utf-8", json, "Sec Report JSON")
                } else {
                    RouteReply(200, "text/plain; charset=utf-8", text, "Sec Report $targetUrl")
                }
            }

            else -> RouteReply(404, "application/json; charset=utf-8", """{"status":"error","message":"Unknown security tool route"}""", "404 $path", false)
        }
    }

    private fun unquoteJsJson(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.startsWith("\"") && trimmed.endsWith("\"")) {
            return try {
                JSONObject("""{"v":$trimmed}""").getString("v")
            } catch (_: Exception) {
                trimmed
            }
        }
        return trimmed.ifBlank { "{}" }
    }

    private fun formatDomSecurityResult(route: String, rawJson: String): String {
        return try {
            val obj = JSONObject(rawJson)
            val url = obj.optString("url", "(active page)")
            when (route) {
                "/sec/mixed-content" -> buildString {
                    val count = obj.optInt("count", 0)
                    appendLine("==================================================")
                    appendLine("  ⚠️ Mixed Content Audit: $url")
                    appendLine("  HTTPS Page: ${obj.optBoolean("isHttps")}  |  Insecure HTTP Refs: $count")
                    appendLine("==================================================")
                    val arr = obj.optJSONArray("findings") ?: JSONArray()
                    if (arr.length() == 0) {
                        appendLine("  ✅ No insecure http:// subresources detected on this page.")
                    } else {
                        for (i in 0 until arr.length()) {
                            val item = arr.getJSONObject(i)
                            appendLine("  [${item.optString("severity")}] <${item.optString("tag")} ${item.optString("attr")}=\"${item.optString("url")}\">")
                        }
                    }
                    appendLine("==================================================")
                }
                "/sec/sri" -> buildString {
                    val missing = obj.optJSONArray("missingSri") ?: JSONArray()
                    appendLine("==================================================")
                    appendLine("  🔏 Subresource Integrity (SRI) Audit: $url")
                    appendLine("  Protected External: ${obj.optInt("protectedExternal")}  |  Missing SRI: ${missing.length()}")
                    appendLine("==================================================")
                    if (missing.length() == 0) {
                        appendLine("  ✅ All external scripts & stylesheets have SRI integrity attributes (or none loaded).")
                    } else {
                        for (i in 0 until missing.length()) {
                            val item = missing.getJSONObject(i)
                            appendLine("  ⚠️ <${item.optString("tag")}> ${item.optString("url")} (crossorigin=${item.optString("crossorigin")})")
                        }
                        appendLine("  Fix: Add integrity=\"sha384-...\" crossorigin=\"anonymous\" on third-party assets.")
                    }
                    appendLine("==================================================")
                }
                "/sec/form-audit" -> buildString {
                    val forms = obj.optJSONArray("forms") ?: JSONArray()
                    val tabLinks = obj.optInt("unsafeTargetBlankLinks", 0)
                    appendLine("==================================================")
                    appendLine("  📝 Form Security, CSRF & Tabnabbing Audit: $url")
                    appendLine("  Forms Found: ${forms.length()}  |  Unsafe target=_blank Links: $tabLinks")
                    appendLine("==================================================")
                    if (forms.length() == 0) {
                        appendLine("  (No HTML <form> elements found on current page)")
                    } else {
                        for (i in 0 until forms.length()) {
                            val f = forms.getJSONObject(i)
                            val issues = f.optJSONArray("issues") ?: JSONArray()
                            val icon = if (issues.length() == 0) "✅" else "⚠️"
                            appendLine("  $icon Form #${f.optInt("index") + 1} [${f.optString("method")}] -> ${f.optString("action")}")
                            for (j in 0 until issues.length()) {
                                appendLine("      • ${issues.getString(j)}")
                            }
                        }
                    }
                    if (tabLinks > 0) {
                        appendLine("  ⚠️ $tabLinks link(s) use target=\"_blank\" without rel=\"noopener noreferrer\".")
                    }
                    appendLine("==================================================")
                }
                else -> buildString {
                    val findings = obj.optJSONArray("findings") ?: JSONArray()
                    appendLine("==================================================")
                    appendLine("  🔑 Passive Client-Side Secret / Key Leak Audit: $url")
                    appendLine("  Scanned: ${obj.optInt("scannedChars")} chars  |  Potential Matches: ${findings.length()}")
                    appendLine("==================================================")
                    if (findings.length() == 0) {
                        appendLine("  ✅ No common cloud/API secret key patterns found in rendered DOM/inline scripts.")
                    } else {
                        for (i in 0 until findings.length()) {
                            val item = findings.getJSONObject(i)
                            appendLine("  ⚠️ [${item.optString("type")}] ${item.optString("preview")}")
                        }
                        appendLine("  Recommendation: Move sensitive API credentials to backend services & rotate exposed keys.")
                    }
                    appendLine("==================================================")
                }
            }
        } catch (_: Exception) {
            rawJson
        }
    }

    private fun extractField(jsonStr: String?, field: String): String? {
        if (jsonStr.isNullOrBlank()) return null
        return try {
            val obj = JSONObject(jsonStr)
            if (obj.has(field) && !obj.isNull(field)) obj.getString(field) else null
        } catch (_: Exception) {
            null
        }
    }
}
