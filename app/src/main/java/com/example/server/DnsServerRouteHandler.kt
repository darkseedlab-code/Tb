package com.example.server

import com.example.util.LocalDnsServerManager
import com.example.util.VercelDnsProjectGenerator
import java.util.Base64

/**
 * Modular HTTP route handler for:
 * - RFC 8484 DNS-over-HTTPS (DoH) Wire Format & JSON DNS API (`/dns-query`, `/resolve`)
 * - Built-in Local UDP DNS Server management (`/dns-server/start|stop|status|record|block|upstream|logs|test`)
 * - Ready-to-deploy Vercel Live DoH Server ZIP exporter (`/dns-server/vercel/zip`)
 */
object DnsServerRouteHandler {

    private val TEXT_ROUTES = setOf(
        "/dns-query", "/resolve",
        "/dns-server/start", "/dns-server/stop", "/dns-server/status",
        "/dns-server/record/add", "/dns-server/record/list", "/dns-server/record/del",
        "/dns-server/block/add", "/dns-server/block/list", "/dns-server/block/del",
        "/dns-server/upstream",
        "/dns-server/logs", "/dns-server/logs/clear", "/dns-server/cache/clear",
        "/dns-server/test"
    )

    private val BINARY_ROUTES = setOf(
        "/dns-server/vercel/zip"
    )

    fun isBinaryRoute(path: String, method: String = "GET", queryParams: Map<String, String> = emptyMap()): Boolean {
        if (path in BINARY_ROUTES) return true
        if (path == "/dns-query") {
            if (method.equals("POST", ignoreCase = true) && !queryParams.containsKey("name")) return true
            if (!queryParams["dns"].isNullOrBlank()) return true
        }
        return false
    }

    fun canHandleText(path: String): Boolean = path in TEXT_ROUTES

    fun isSupportedPath(path: String): Boolean = path in TEXT_ROUTES || path in BINARY_ROUTES

    suspend fun handleBinaryRoute(
        path: String,
        method: String,
        queryParams: Map<String, String>,
        rawBodyBytes: ByteArray?
    ): BinaryRouteReply {
        if (path == "/dns-server/vercel/zip") {
            val bundle = VercelDnsProjectGenerator.generateZipBundle()
            return BinaryRouteReply(
                statusCode = 200,
                contentType = "application/zip",
                bytes = bundle.zipBytes,
                extraHeaders = mapOf(
                    "Content-Disposition" to "attachment; filename=\"${bundle.filename}\"",
                    "X-Files-Count" to bundle.files.size.toString()
                ),
                summary = "Exported Vercel Live DoH Project ZIP (${bundle.zipBytes.size / 1024}KB)"
            )
        }

        // RFC 8484 Wire Format DoH (/dns-query)
        val wireQuery: ByteArray? = when {
            method.equals("POST", ignoreCase = true) && rawBodyBytes != null && rawBodyBytes.size >= 12 -> rawBodyBytes
            !queryParams["dns"].isNullOrBlank() -> try {
                val b64 = queryParams["dns"]!!
                Base64.getUrlDecoder().decode(b64)
            } catch (_: Exception) {
                null
            }
            else -> null
        }

        if (wireQuery == null || wireQuery.size < 12) {
            val err = """{"status":"error","message":"Invalid RFC 8484 DNS wire message"}"""
            return BinaryRouteReply(
                statusCode = 400,
                contentType = "application/json; charset=utf-8",
                bytes = err.toByteArray(Charsets.UTF_8),
                summary = "DoH wire 400",
                isSuccess = false
            )
        }

        val respBytes = LocalDnsServerManager.handleWireDnsQuery(wireQuery, "doh-wire")
        if (respBytes == null) {
            val err = """{"status":"error","message":"Failed to process DNS wire packet"}"""
            return BinaryRouteReply(
                statusCode = 400,
                contentType = "application/json; charset=utf-8",
                bytes = err.toByteArray(Charsets.UTF_8),
                summary = "DoH wire error",
                isSuccess = false
            )
        }
        return BinaryRouteReply(
            statusCode = 200,
            contentType = "application/dns-message",
            bytes = respBytes,
            summary = "DoH Wire (${respBytes.size}B)"
        )
    }

    suspend fun handleTextRoute(
        path: String,
        queryParams: Map<String, String>
    ): RouteReply {
        val wantJson = queryParams["out_fmt"]?.equals("json", ignoreCase = true) == true ||
            queryParams["format"]?.equals("json", ignoreCase = true) == true
        val fullMode = queryParams["full"]?.equals("true", ignoreCase = true) == true

        return when (path) {
            "/dns-query", "/resolve" -> {
                val name = queryParams["name"] ?: queryParams["domain"] ?: ""
                val type = queryParams["type"] ?: "A"
                val json = LocalDnsServerManager.handleJsonDnsQuery(name, type, "doh-json")
                RouteReply(200, "application/dns-json; charset=utf-8", json, "DoH JSON $name ($type)")
            }

            "/dns-server/start" -> {
                val port = queryParams["port"]?.toIntOrNull() ?: LocalDnsServerManager.getPort()
                val upstream = queryParams["upstream"]
                val st = LocalDnsServerManager.start(port, upstream)
                if (wantJson) {
                    RouteReply(200, "application/json; charset=utf-8", LocalDnsServerManager.formatStatusJson(), "DNS Server Start JSON")
                } else {
                    RouteReply(200, "text/plain; charset=utf-8", LocalDnsServerManager.formatStatusText(), "DNS Server started :${st.port}", st.isRunning)
                }
            }

            "/dns-server/stop" -> {
                LocalDnsServerManager.stop()
                if (wantJson) {
                    RouteReply(200, "application/json; charset=utf-8", LocalDnsServerManager.formatStatusJson(), "DNS Server Stop JSON")
                } else {
                    RouteReply(200, "text/plain; charset=utf-8", LocalDnsServerManager.formatStatusText(), "DNS Server stopped")
                }
            }

            "/dns-server/status" -> {
                if (wantJson) {
                    RouteReply(200, "application/json; charset=utf-8", LocalDnsServerManager.formatStatusJson(), "DNS Server Status JSON")
                } else {
                    RouteReply(200, "text/plain; charset=utf-8", LocalDnsServerManager.formatStatusText(), "DNS Server Status")
                }
            }

            "/dns-server/upstream" -> {
                val up = queryParams["host"] ?: queryParams["upstream"] ?: ""
                val active = if (up.isNotBlank()) LocalDnsServerManager.setUpstream(up) else LocalDnsServerManager.getUpstream()
                val json = """{"status":"ok","upstream":"$active"}"""
                if (wantJson) {
                    RouteReply(200, "application/json; charset=utf-8", json, "DNS Upstream $active")
                } else {
                    RouteReply(200, "text/plain; charset=utf-8", "Active Upstream DNS Server: $active:53", "DNS Upstream $active")
                }
            }

            "/dns-server/record/add" -> {
                val host = queryParams["host"].orEmpty()
                val type = queryParams["type"] ?: "A"
                val value = queryParams["value"].orEmpty()
                val ttl = queryParams["ttl"]?.toIntOrNull() ?: 300
                if (host.isBlank() || value.isBlank()) {
                    return RouteReply(400, "text/plain; charset=utf-8", "Usage: tbrowser dns-record add <host> <A|AAAA|CNAME|TXT> <value> [ttl]", "DNS record missing args", false)
                }
                val rec = LocalDnsServerManager.addRecord(host, type, value, ttl)
                RouteReply(200, "text/plain; charset=utf-8", "✅ Added DNS Record: ${rec.host}  ${rec.type}  ->  ${rec.value} (TTL ${rec.ttl}s)", "DNS record added ${rec.host}")
            }

            "/dns-server/record/list" -> {
                val list = LocalDnsServerManager.listRecords()
                if (wantJson) {
                    val arr = list.joinToString(",") { r ->
                        """{"host":"${r.host}","type":"${r.type}","value":"${r.value.replace("\"", "\\\"")}","ttl":${r.ttl}}"""
                    }
                    RouteReply(200, "application/json; charset=utf-8", """{"status":"ok","count":${list.size},"records":[$arr]}""", "DNS records JSON (${list.size})")
                } else {
                    val text = buildString {
                        appendLine("==================================================")
                        appendLine("  📋 Custom Local DNS Records (${list.size})")
                        appendLine("==================================================")
                        if (list.isEmpty()) {
                            appendLine("  (No custom records. Add with: tbrowser dns-record add myapp.local A 127.0.0.1)")
                        } else {
                            list.forEach { r -> appendLine("  • ${r.host}  [${r.type}]  ->  ${r.value}  (TTL ${r.ttl}s)") }
                        }
                        appendLine("==================================================")
                    }
                    RouteReply(200, "text/plain; charset=utf-8", text, "DNS records (${list.size})")
                }
            }

            "/dns-server/record/del" -> {
                val host = queryParams["host"].orEmpty()
                val type = queryParams["type"]
                if (host.isBlank()) {
                    return RouteReply(400, "text/plain; charset=utf-8", "Usage: tbrowser dns-record del <host|all> [type]", "DNS record del missing args", false)
                }
                val ok = LocalDnsServerManager.removeRecord(host, type)
                RouteReply(200, "text/plain; charset=utf-8", if (ok) "✅ Deleted DNS record(s) for '$host'" else "No record found for '$host'", "DNS record del $host")
            }

            "/dns-server/block/add" -> {
                val domain = queryParams["domain"].orEmpty()
                if (domain.isBlank()) {
                    return RouteReply(400, "text/plain; charset=utf-8", "Usage: tbrowser dns-block add <domain>", "DNS block missing domain", false)
                }
                val clean = LocalDnsServerManager.addBlockedDomain(domain)
                RouteReply(200, "text/plain; charset=utf-8", "🚫 Blocked domain (+ subdomains): $clean -> 0.0.0.0", "DNS blocked $clean")
            }

            "/dns-server/block/list" -> {
                val list = LocalDnsServerManager.listBlockedDomains()
                if (wantJson) {
                    val arr = list.joinToString(",") { "\"$it\"" }
                    RouteReply(200, "application/json; charset=utf-8", """{"status":"ok","count":${list.size},"blocked":[$arr]}""", "DNS blocklist JSON")
                } else {
                    val text = buildString {
                        appendLine("==================================================")
                        appendLine("  🚫 Local DNS Blocklist (${list.size})")
                        appendLine("==================================================")
                        if (list.isEmpty()) {
                            appendLine("  (Blocklist is empty. Add with: tbrowser dns-block add ads.example.com)")
                        } else {
                            list.forEach { d -> appendLine("  • $d  ->  0.0.0.0") }
                        }
                        appendLine("==================================================")
                    }
                    RouteReply(200, "text/plain; charset=utf-8", text, "DNS blocklist (${list.size})")
                }
            }

            "/dns-server/block/del" -> {
                val domain = queryParams["domain"].orEmpty()
                if (domain.isBlank()) {
                    return RouteReply(400, "text/plain; charset=utf-8", "Usage: tbrowser dns-block del <domain|all>", "DNS unblock missing domain", false)
                }
                val ok = LocalDnsServerManager.removeBlockedDomain(domain)
                RouteReply(200, "text/plain; charset=utf-8", if (ok) "✅ Unblocked '$domain'" else "Domain '$domain' not in blocklist", "DNS unblock $domain")
            }

            "/dns-server/logs" -> {
                val limit = if (fullMode) 200 else (queryParams["limit"]?.toIntOrNull() ?: 40)
                val logs = LocalDnsServerManager.getLogs(limit)
                val text = buildString {
                    appendLine("==================================================")
                    appendLine("  📜 Local DNS Live Query Logs (${logs.size})")
                    appendLine("==================================================")
                    if (logs.isEmpty()) {
                        appendLine("  (No DNS queries logged yet)")
                    } else {
                        logs.forEach { l ->
                            appendLine("  [${l.timestamp}] ${l.domain} (${l.type}) -> ${l.action} | ${l.answerSummary} (${l.latencyMs}ms)")
                        }
                    }
                    appendLine("==================================================")
                }
                RouteReply(200, "text/plain; charset=utf-8", text, "DNS logs (${logs.size})")
            }

            "/dns-server/logs/clear" -> {
                LocalDnsServerManager.clearLogs()
                RouteReply(200, "text/plain; charset=utf-8", "✅ Cleared DNS query logs.", "DNS logs cleared")
            }

            "/dns-server/cache/clear" -> {
                LocalDnsServerManager.clearCache()
                RouteReply(200, "text/plain; charset=utf-8", "✅ Cleared DNS response cache.", "DNS cache cleared")
            }

            "/dns-server/test" -> {
                val domain = queryParams["domain"]?.ifBlank { null } ?: "tbrowser.local"
                val type = queryParams["type"]?.ifBlank { null } ?: "A"
                val out = LocalDnsServerManager.testLocalUdpQuery(domain, type)
                RouteReply(200, "text/plain; charset=utf-8", out, "DNS self-test $domain")
            }

            else -> RouteReply(404, "application/json; charset=utf-8", """{"status":"error","message":"Unknown DNS server route"}""", "404 $path", false)
        }
    }
}
