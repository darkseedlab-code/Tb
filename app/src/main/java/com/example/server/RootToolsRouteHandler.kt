package com.example.server

import com.example.util.LocalDnsServerManager
import com.example.util.RootToolsManager

/**
 * Modular HTTP route handler for Rooted Android Device Admin & Diagnostics Toolkit (`/root/...`).
 */
object RootToolsRouteHandler {

    private val ROUTES = setOf(
        "/root/status",
        "/root/sysinfo",
        "/root/props",
        "/root/ps",
        "/root/netstat",
        "/root/routes",
        "/root/arp",
        "/root/iptables",
        "/root/dns-redirect",
        "/root/hosts",
        "/root/pkgs",
        "/root/pkg-info",
        "/root/logcat",
        "/root/dmesg",
        "/root/battery",
        "/root/settings",
        "/root/exec"
    )

    fun canHandle(path: String): Boolean = path in ROUTES

    suspend fun handle(
        path: String,
        queryParams: Map<String, String>,
        payload: String?
    ): RouteReply {
        val wantJson = queryParams["out_fmt"]?.equals("json", ignoreCase = true) == true ||
            queryParams["format"]?.equals("json", ignoreCase = true) == true
        val fullMode = queryParams["full"]?.equals("true", ignoreCase = true) == true

        return when (path) {
            "/root/status" -> {
                val rep = RootToolsManager.getRootStatus()
                if (wantJson) {
                    RouteReply(200, "application/json; charset=utf-8", rep.jsonOutput, "Root status JSON (${rep.isRooted})")
                } else {
                    RouteReply(200, "text/plain; charset=utf-8", rep.formattedText, "Root status (${rep.isRooted})")
                }
            }

            "/root/sysinfo" -> {
                val out = RootToolsManager.getSystemInfo()
                RouteReply(200, "text/plain; charset=utf-8", out, "Root sysinfo")
            }

            "/root/props" -> {
                val out = RootToolsManager.getProps(queryParams["filter"].orEmpty(), fullMode)
                RouteReply(200, "text/plain; charset=utf-8", out, "Root props")
            }

            "/root/ps" -> {
                val out = RootToolsManager.getProcesses(queryParams["filter"].orEmpty(), fullMode)
                RouteReply(200, "text/plain; charset=utf-8", out, "Root processes")
            }

            "/root/netstat" -> {
                val out = RootToolsManager.getNetstat(fullMode)
                RouteReply(200, "text/plain; charset=utf-8", out, "Root netstat")
            }

            "/root/routes" -> {
                val out = RootToolsManager.getRoutes()
                RouteReply(200, "text/plain; charset=utf-8", out, "Root routes")
            }

            "/root/arp" -> {
                val out = RootToolsManager.getArpNeighbors()
                RouteReply(200, "text/plain; charset=utf-8", out, "Root ARP")
            }

            "/root/iptables" -> {
                val table = queryParams["table"]?.ifBlank { null } ?: "filter"
                val out = RootToolsManager.getIptables(table)
                RouteReply(200, "text/plain; charset=utf-8", out, "Root iptables ($table)")
            }

            "/root/dns-redirect" -> {
                val action = queryParams["action"]?.ifBlank { null } ?: "status"
                val port = queryParams["port"]?.toIntOrNull() ?: LocalDnsServerManager.getPort()
                val out = RootToolsManager.manageLocalDnsRedirect(action, port)
                RouteReply(200, "text/plain; charset=utf-8", out, "Root DNS redirect ($action :$port)")
            }

            "/root/hosts" -> {
                val action = queryParams["action"]?.ifBlank { null } ?: "list"
                val domain = queryParams["domain"].orEmpty()
                val ip = queryParams["ip"]?.ifBlank { null } ?: "127.0.0.1"
                val out = RootToolsManager.manageHosts(action, domain, ip)
                RouteReply(200, "text/plain; charset=utf-8", out, "Root hosts ($action)")
            }

            "/root/pkgs" -> {
                val filter = queryParams["filter"].orEmpty()
                val thirdParty = queryParams["thirdParty"]?.toBooleanStrictOrNull() ?: false
                val out = RootToolsManager.getPackages(filter, thirdParty, fullMode)
                RouteReply(200, "text/plain; charset=utf-8", out, "Root packages")
            }

            "/root/pkg-info" -> {
                val pkg = queryParams["pkg"] ?: queryParams["package"] ?: ""
                val out = RootToolsManager.getPackageInfo(pkg)
                RouteReply(200, "text/plain; charset=utf-8", out, "Root pkg-info $pkg")
            }

            "/root/logcat" -> {
                val lines = if (fullMode) 400 else (queryParams["lines"]?.toIntOrNull() ?: 80)
                val filter = queryParams["filter"].orEmpty()
                val out = RootToolsManager.getLogcat(lines, filter)
                RouteReply(200, "text/plain; charset=utf-8", out, "Root logcat ($lines)")
            }

            "/root/dmesg" -> {
                val lines = if (fullMode) 300 else (queryParams["lines"]?.toIntOrNull() ?: 60)
                val out = RootToolsManager.getDmesg(lines)
                RouteReply(200, "text/plain; charset=utf-8", out, "Root dmesg ($lines)")
            }

            "/root/battery" -> {
                val out = RootToolsManager.getBatteryAndThermal()
                RouteReply(200, "text/plain; charset=utf-8", out, "Root battery & thermal")
            }

            "/root/settings" -> {
                val ns = queryParams["ns"]?.ifBlank { null } ?: "global"
                val key = queryParams["key"].orEmpty()
                val out = RootToolsManager.getAndroidSettings(ns, key, fullMode)
                RouteReply(200, "text/plain; charset=utf-8", out, "Root settings ($ns)")
            }

            "/root/exec" -> {
                val cmd = payload?.takeIf { it.isNotBlank() } ?: queryParams["cmd"].orEmpty()
                val timeoutMs = queryParams["timeout"]?.toLongOrNull() ?: 12_000L
                val res = RootToolsManager.runSafeRootShell(cmd, timeoutMs)
                val statusCode = if (res.exitCode == 403) 403 else 200
                if (wantJson) {
                    val json = """{"status":${if (res.isSuccess) "\"ok\"" else "\"error\""},"exitCode":${res.exitCode},"durationMs":${res.durationMs},"stdout":${jStr(res.stdout)},"stderr":${jStr(res.stderr)}}"""
                    RouteReply(statusCode, "application/json; charset=utf-8", json, "Root exec (exit=${res.exitCode})", res.isSuccess)
                } else {
                    val text = buildString {
                        appendLine("==================================================")
                        appendLine("  # su -c (exit=${res.exitCode}, ${res.durationMs}ms)")
                        appendLine("==================================================")
                        appendLine(res.combinedOutput.ifBlank { "(empty output)" })
                        appendLine("==================================================")
                    }
                    RouteReply(statusCode, "text/plain; charset=utf-8", text, "Root exec (exit=${res.exitCode})", res.isSuccess)
                }
            }

            else -> RouteReply(404, "application/json; charset=utf-8", """{"status":"error","message":"Unknown root route"}""", "404 $path", false)
        }
    }

    private fun jStr(v: String): String {
        val esc = v.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "")
        return "\"$esc\""
    }
}
