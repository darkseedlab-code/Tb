package com.example.server

import com.example.util.NetHunterChrootManager
import com.example.util.NetHunterExtendedTools
import com.example.util.ProxifyBridgeManager

/**
 * Modular HTTP route handler for Kali NetHunter Chroot Ultra Suite & Proxify Bridge (`/nh/...`, 39 routes).
 */
object NetHunterRouteHandler {

    private val ROUTES = setOf(
        "/nh/status",
        "/nh/scan",
        "/nh/boot",
        "/nh/mount",
        "/nh/umount",
        "/nh/install-cli",
        "/nh/dns-sync",
        "/nh/tools",
        "/nh/sysinfo",
        "/nh/ps",
        "/nh/ports",
        "/nh/users",
        "/nh/env",
        "/nh/update",
        "/nh/install",
        "/nh/apt-search",
        "/nh/apt-remove",
        "/nh/apt-clean",
        "/nh/repos",
        "/nh/service",
        "/nh/kex",
        "/nh/ssh",
        "/nh/venv",
        "/nh/share",
        "/nh/sync-cookies",
        "/nh/backup",
        "/nh/set-path",
        "/nh/exec",
        "/nh/proxify/status",
        "/nh/proxify/start",
        "/nh/proxify/stop",
        "/nh/proxify/route",
        "/nh/proxify/target",
        "/nh/proxify/capture",
        "/nh/proxify/logs",
        "/nh/proxify/search",
        "/nh/proxify/domains",
        "/nh/proxify/export",
        "/nh/proxify/clear",
        "/nh/proxify/ca"
    )

    fun canHandle(path: String): Boolean = path in ROUTES

    suspend fun handle(
        path: String,
        queryParams: Map<String, String>,
        payload: String?,
        serverPort: Int = 8765,
        cookieExporter: (suspend (requestedUrl: String?) -> Pair<String, String>)? = null
    ): RouteReply {
        val wantJson = queryParams["out_fmt"]?.equals("json", ignoreCase = true) == true ||
            queryParams["format"]?.equals("json", ignoreCase = true) == true

        return when (path) {
            "/nh/status" -> {
                val rep = NetHunterChrootManager.getChrootStatus()
                if (wantJson) {
                    RouteReply(200, "application/json; charset=utf-8", rep.jsonOutput, "NetHunter chroot status JSON")
                } else {
                    RouteReply(200, "text/plain; charset=utf-8", rep.formattedText, "NetHunter chroot status (${rep.chrootExists})")
                }
            }

            "/nh/scan" -> {
                val out = NetHunterChrootManager.scanChrootDiagnostics()
                RouteReply(200, "text/plain; charset=utf-8", out, "NetHunter chroot deep scan")
            }

            "/nh/boot" -> {
                val ns1 = queryParams["ns1"]?.ifBlank { null } ?: "1.1.1.1"
                val ns2 = queryParams["ns2"]?.ifBlank { null } ?: "8.8.8.8"
                val out = NetHunterExtendedTools.bootChrootFull(serverPort, ns1, ns2)
                RouteReply(200, "text/plain; charset=utf-8", out, "NetHunter full bootstrap")
            }

            "/nh/mount" -> {
                val out = NetHunterChrootManager.mountChroot()
                RouteReply(200, "text/plain; charset=utf-8", out, "NetHunter chroot mount")
            }

            "/nh/umount" -> {
                val out = NetHunterChrootManager.umountChroot()
                RouteReply(200, "text/plain; charset=utf-8", out, "NetHunter chroot umount")
            }

            "/nh/install-cli" -> {
                val out = NetHunterChrootManager.installCliIntoChroot(serverPort)
                RouteReply(200, "text/plain; charset=utf-8", out, "NetHunter install tbrowser CLI")
            }

            "/nh/dns-sync" -> {
                val ns1 = queryParams["ns1"]?.ifBlank { null } ?: "1.1.1.1"
                val ns2 = queryParams["ns2"]?.ifBlank { null } ?: "8.8.8.8"
                val out = NetHunterChrootManager.syncChrootDns(ns1, ns2)
                RouteReply(200, "text/plain; charset=utf-8", out, "NetHunter DNS sync ($ns1)")
            }

            "/nh/tools" -> {
                val out = NetHunterChrootManager.listChrootTools()
                RouteReply(200, "text/plain; charset=utf-8", out, "NetHunter tools check")
            }

            "/nh/sysinfo" -> {
                val out = NetHunterExtendedTools.getChrootSysInfo()
                RouteReply(200, "text/plain; charset=utf-8", out, "NetHunter system info")
            }

            "/nh/ps" -> {
                val filter = queryParams["filter"].orEmpty()
                val out = NetHunterExtendedTools.getChrootProcesses(filter)
                RouteReply(200, "text/plain; charset=utf-8", out, "NetHunter processes")
            }

            "/nh/ports" -> {
                val out = NetHunterExtendedTools.getChrootPorts()
                RouteReply(200, "text/plain; charset=utf-8", out, "NetHunter listening ports")
            }

            "/nh/users" -> {
                val out = NetHunterExtendedTools.getChrootUsers()
                RouteReply(200, "text/plain; charset=utf-8", out, "NetHunter users")
            }

            "/nh/env" -> {
                val out = NetHunterExtendedTools.getChrootEnv()
                RouteReply(200, "text/plain; charset=utf-8", out, "NetHunter runtime env")
            }

            "/nh/update" -> {
                val out = NetHunterChrootManager.updateChrootPackages()
                RouteReply(200, "text/plain; charset=utf-8", out, "NetHunter APT update/upgrade")
            }

            "/nh/install" -> {
                val pkg = queryParams["pkg"] ?: queryParams["packages"] ?: payload.orEmpty()
                val out = NetHunterChrootManager.installChrootPackage(pkg)
                RouteReply(200, "text/plain; charset=utf-8", out, "NetHunter APT install ($pkg)")
            }

            "/nh/apt-search" -> {
                val q = queryParams["q"] ?: queryParams["query"] ?: payload.orEmpty()
                val out = NetHunterExtendedTools.aptSearch(q)
                RouteReply(200, "text/plain; charset=utf-8", out, "NetHunter APT search ($q)")
            }

            "/nh/apt-remove" -> {
                val pkg = queryParams["pkg"] ?: queryParams["packages"] ?: payload.orEmpty()
                val out = NetHunterExtendedTools.aptRemove(pkg)
                RouteReply(200, "text/plain; charset=utf-8", out, "NetHunter APT remove ($pkg)")
            }

            "/nh/apt-clean" -> {
                val out = NetHunterExtendedTools.aptClean()
                RouteReply(200, "text/plain; charset=utf-8", out, "NetHunter APT clean")
            }

            "/nh/repos" -> {
                val action = queryParams["action"]?.ifBlank { null } ?: "list"
                val out = NetHunterExtendedTools.manageAptRepos(action)
                RouteReply(200, "text/plain; charset=utf-8", out, "NetHunter APT repos ($action)")
            }

            "/nh/service" -> {
                val action = queryParams["action"]?.ifBlank { null } ?: "list"
                val service = queryParams["service"].orEmpty()
                val out = NetHunterChrootManager.manageChrootService(action, service)
                RouteReply(200, "text/plain; charset=utf-8", out, "NetHunter service ($service $action)")
            }

            "/nh/kex" -> {
                val action = queryParams["action"]?.ifBlank { null } ?: "status"
                val out = NetHunterExtendedTools.manageKex(action)
                RouteReply(200, "text/plain; charset=utf-8", out, "NetHunter KeX ($action)")
            }

            "/nh/ssh" -> {
                val action = queryParams["action"]?.ifBlank { null } ?: "status"
                val out = NetHunterExtendedTools.manageSsh(action)
                RouteReply(200, "text/plain; charset=utf-8", out, "NetHunter SSH ($action)")
            }

            "/nh/venv" -> {
                val action = queryParams["action"]?.ifBlank { null } ?: "list"
                val name = queryParams["name"]?.ifBlank { null } ?: "work"
                val pkgs = queryParams["pkg"] ?: queryParams["packages"] ?: payload.orEmpty()
                val out = NetHunterExtendedTools.managePythonVenv(action, name, pkgs)
                RouteReply(200, "text/plain; charset=utf-8", out, "NetHunter Python venv ($action $name)")
            }

            "/nh/share" -> {
                val action = queryParams["action"]?.ifBlank { null } ?: "ls"
                val file = queryParams["file"].orEmpty()
                val out = NetHunterExtendedTools.manageSharedStorage(action, file)
                RouteReply(200, "text/plain; charset=utf-8", out, "NetHunter shared storage ($action)")
            }

            "/nh/sync-cookies" -> {
                val reqUrl = queryParams["url"]?.ifBlank { null }
                val (resolvedUrl, netscapeText) = if (cookieExporter != null) {
                    cookieExporter.invoke(reqUrl)
                } else {
                    (reqUrl ?: "https://example.com") to "# Netscape HTTP Cookie File\n"
                }
                val out = NetHunterExtendedTools.syncBrowserCookiesToChroot(resolvedUrl, netscapeText)
                RouteReply(200, "text/plain; charset=utf-8", out, "NetHunter sync cookies ($resolvedUrl)")
            }

            "/nh/backup" -> {
                val dest = queryParams["dest"]?.ifBlank { null } ?: "/sdcard/TermuxBrowser/nh_backups"
                val out = NetHunterExtendedTools.backupChrootConfig(dest)
                RouteReply(200, "text/plain; charset=utf-8", out, "NetHunter config backup")
            }

            "/nh/set-path" -> {
                val p = queryParams["path"].orEmpty()
                val ok = NetHunterChrootManager.setCustomChrootPath(p)
                if (ok) {
                    val active = NetHunterChrootManager.getCustomChrootPath() ?: "auto-detect"
                    RouteReply(200, "text/plain; charset=utf-8", "✅ Kali NetHunter chroot path set to: $active", "NetHunter path=$active")
                } else {
                    RouteReply(400, "text/plain; charset=utf-8", "❌ Invalid chroot path: '$p' (must start with / and contain no '..')", "NetHunter invalid path", false)
                }
            }

            "/nh/exec" -> {
                val cmd = payload?.takeIf { it.isNotBlank() } ?: queryParams["cmd"].orEmpty()
                val timeoutMs = queryParams["timeout"]?.toLongOrNull() ?: 15_000L
                val res = NetHunterChrootManager.runSafeChrootCommand(cmd, timeoutMs)
                val statusCode = when (res.exitCode) {
                    403 -> 403
                    404 -> 404
                    else -> 200
                }
                if (wantJson) {
                    val json = """{"status":${if (res.isSuccess) "\"ok\"" else "\"error\""},"exitCode":${res.exitCode},"durationMs":${res.durationMs},"stdout":${jStr(res.stdout)},"stderr":${jStr(res.stderr)}}"""
                    RouteReply(statusCode, "application/json; charset=utf-8", json, "NetHunter exec (exit=${res.exitCode})", res.isSuccess)
                } else {
                    val text = buildString {
                        appendLine("==================================================")
                        appendLine("  🐉 kali-chroot (exit=${res.exitCode}, ${res.durationMs}ms)")
                        appendLine("==================================================")
                        appendLine(res.combinedOutput.ifBlank { "(empty output)" })
                        appendLine("==================================================")
                    }
                    RouteReply(statusCode, "text/plain; charset=utf-8", text, "NetHunter exec (exit=${res.exitCode})", res.isSuccess)
                }
            }

            "/nh/proxify/status" -> {
                val rep = ProxifyBridgeManager.getStatus()
                if (wantJson) {
                    RouteReply(200, "application/json; charset=utf-8", rep.jsonOutput, "Proxify status JSON")
                } else {
                    RouteReply(200, "text/plain; charset=utf-8", rep.formattedText, "Proxify status (routed=${rep.state.isBrowserRouted})")
                }
            }

            "/nh/proxify/start" -> {
                val addr = queryParams["addr"]?.ifBlank { null } ?: ProxifyBridgeManager.DEFAULT_HTTP_ADDR
                val upstream = queryParams["upstream"] ?: ProxifyBridgeManager.DEFAULT_UPSTREAM
                val logDir = queryParams["log_dir"]?.ifBlank { null } ?: ProxifyBridgeManager.DEFAULT_LOG_DIR
                val target = queryParams["domain"] ?: queryParams["target"] ?: ""
                val useTiny = queryParams["tinyproxy"]?.equals("false", ignoreCase = true) != true
                val autoRoute = queryParams["route"]?.equals("false", ignoreCase = true) != true
                val out = ProxifyBridgeManager.startStack(
                    httpAddr = addr,
                    upstream = upstream,
                    logDir = logDir,
                    useTinyproxy = useTiny,
                    autoRouteBrowser = autoRoute,
                    targetDomain = target
                )
                RouteReply(200, "text/plain; charset=utf-8", out, "Proxify start ($addr, target=${target.ifBlank { "all" }})")
            }

            "/nh/proxify/capture" -> {
                val rawTarget = queryParams["target"] ?: queryParams["domain"] ?: queryParams["url"] ?: payload.orEmpty()
                val domain = ProxifyBridgeManager.normalizeTargetDomain(rawTarget)
                if (domain == null || domain.isBlank()) {
                    RouteReply(400, "text/plain; charset=utf-8", "❌ Provide a valid website domain or URL (example: example.com or https://example.com)", "Proxify capture invalid target", false)
                } else {
                    val addr = queryParams["addr"]?.ifBlank { null } ?: ProxifyBridgeManager.DEFAULT_HTTP_ADDR
                    val upstream = queryParams["upstream"] ?: ProxifyBridgeManager.DEFAULT_UPSTREAM
                    val logDir = queryParams["log_dir"]?.ifBlank { null } ?: ProxifyBridgeManager.DEFAULT_LOG_DIR
                    val useTiny = queryParams["tinyproxy"]?.equals("false", ignoreCase = true) != true
                    val out = ProxifyBridgeManager.startStack(
                        httpAddr = addr,
                        upstream = upstream,
                        logDir = logDir,
                        useTinyproxy = useTiny,
                        autoRouteBrowser = true,
                        targetDomain = domain
                    )
                    RouteReply(200, "text/plain; charset=utf-8", out, "Proxify scoped capture ($domain)")
                }
            }

            "/nh/proxify/stop" -> {
                val disableRoute = queryParams["keep_route"]?.equals("true", ignoreCase = true) != true
                val out = ProxifyBridgeManager.stopStack(disableBrowserProxy = disableRoute)
                RouteReply(200, "text/plain; charset=utf-8", out, "Proxify stop")
            }

            "/nh/proxify/route" -> {
                val action = queryParams["action"]?.trim()?.lowercase()?.ifBlank { "status" } ?: "status"
                when (action) {
                    "on", "enable", "true" -> {
                        val rawAddr = queryParams["addr"]?.ifBlank { null } ?: ProxifyBridgeManager.DEFAULT_HTTP_ADDR
                        val rawDomain = queryParams["domain"] ?: queryParams["target"] ?: ProxifyBridgeManager.state.value.targetDomain
                        val parsed = ProxifyBridgeManager.parseHostPort(rawAddr)
                        val cleanDomain = ProxifyBridgeManager.normalizeTargetDomain(rawDomain)
                        if (parsed == null) {
                            RouteReply(400, "text/plain; charset=utf-8", "❌ Invalid proxy address: '$rawAddr'", "Proxify invalid addr", false)
                        } else if (cleanDomain == null) {
                            RouteReply(400, "text/plain; charset=utf-8", "❌ Invalid target domain: '$rawDomain'", "Proxify invalid domain", false)
                        } else {
                            val scopedDir = ProxifyBridgeManager.resolveScopedLogDir(ProxifyBridgeManager.DEFAULT_LOG_DIR, cleanDomain)
                            val (ok, msg) = ProxifyBridgeManager.enableBrowserProxy(
                                host = parsed.first,
                                port = parsed.second,
                                logDir = scopedDir,
                                targetDomain = cleanDomain
                            )
                            RouteReply(if (ok) 200 else 500, "text/plain; charset=utf-8", msg, "Proxify route ON (${parsed.first}:${parsed.second})", ok)
                        }
                    }
                    "off", "disable", "false" -> {
                        val (ok, msg) = ProxifyBridgeManager.disableBrowserProxy()
                        RouteReply(200, "text/plain; charset=utf-8", msg, "Proxify route OFF", ok)
                    }
                    else -> {
                        val st = ProxifyBridgeManager.state.value
                        val msg = "tbrowser Proxy Route: ${if (st.isBrowserRouted) "✅ ON -> ${st.proxyAddress} (${st.scopeLabel})" else "⚪ OFF (direct)"}"
                        RouteReply(200, "text/plain; charset=utf-8", msg, "Proxify route status")
                    }
                }
            }

            "/nh/proxify/target" -> {
                val rawDomain = queryParams["domain"] ?: queryParams["target"] ?: payload
                val addr = queryParams["addr"]
                val (ok, msg) = ProxifyBridgeManager.setTargetDomainScope(rawDomain, addr)
                RouteReply(if (ok) 200 else 400, "text/plain; charset=utf-8", msg, "Proxify target scope", ok)
            }

            "/nh/proxify/logs" -> {
                val file = queryParams["file"]?.trim().orEmpty()
                val domain = queryParams["domain"]?.trim().orEmpty()
                val baseDir = queryParams["log_dir"]?.ifBlank { null }
                val logDir = if (baseDir != null) {
                    baseDir
                } else if (domain.isNotEmpty()) {
                    val norm = ProxifyBridgeManager.normalizeTargetDomain(domain) ?: ""
                    ProxifyBridgeManager.resolveScopedLogDir(ProxifyBridgeManager.DEFAULT_LOG_DIR, norm)
                } else {
                    ProxifyBridgeManager.state.value.logDir
                }
                val out = if (file.isNotEmpty()) {
                    ProxifyBridgeManager.readSavedFile(file, logDir)
                } else {
                    val lines = queryParams["lines"]?.toIntOrNull() ?: 80
                    val filter = queryParams["filter"].orEmpty()
                    ProxifyBridgeManager.readLogs(lines, filter, logDir)
                }
                RouteReply(200, "text/plain; charset=utf-8", out, "Proxify logs")
            }

            "/nh/proxify/search" -> {
                val q = queryParams["q"] ?: queryParams["query"] ?: payload.orEmpty()
                val domain = queryParams["domain"]?.trim().orEmpty()
                val baseDir = queryParams["log_dir"]?.ifBlank { null } ?: ProxifyBridgeManager.DEFAULT_LOG_DIR
                val out = ProxifyBridgeManager.searchCapturedTraffic(q, domain, baseDir)
                RouteReply(200, "text/plain; charset=utf-8", out, "Proxify search ($q)")
            }

            "/nh/proxify/domains" -> {
                val baseDir = queryParams["log_dir"]?.ifBlank { null } ?: ProxifyBridgeManager.DEFAULT_LOG_DIR
                val out = ProxifyBridgeManager.listCapturedDomains(baseDir)
                RouteReply(200, "text/plain; charset=utf-8", out, "Proxify captured domains")
            }

            "/nh/proxify/export" -> {
                val domain = queryParams["domain"]?.trim().orEmpty()
                val dest = queryParams["dest"]?.ifBlank { null } ?: "/sdcard/TermuxBrowser/proxify_exports"
                val baseDir = queryParams["log_dir"]?.ifBlank { null } ?: ProxifyBridgeManager.DEFAULT_LOG_DIR
                val out = ProxifyBridgeManager.exportCapturedTraffic(domain, dest, baseDir)
                RouteReply(200, "text/plain; charset=utf-8", out, "Proxify export ($domain)")
            }

            "/nh/proxify/clear" -> {
                val domain = queryParams["domain"]?.trim().orEmpty()
                val explicitDir = queryParams["log_dir"]?.ifBlank { null }
                val logDir = when {
                    explicitDir != null -> explicitDir
                    domain.isNotEmpty() -> {
                        val norm = ProxifyBridgeManager.normalizeTargetDomain(domain) ?: ""
                        ProxifyBridgeManager.resolveScopedLogDir(ProxifyBridgeManager.DEFAULT_LOG_DIR, norm)
                    }
                    else -> ProxifyBridgeManager.state.value.logDir
                }
                val out = ProxifyBridgeManager.clearLogs(logDir)
                val ok = out.startsWith("✅")
                RouteReply(if (ok) 200 else 400, "text/plain; charset=utf-8", out, "Proxify clear logs", ok)
            }

            "/nh/proxify/ca" -> {
                val out = ProxifyBridgeManager.exportCaCertificate()
                val ok = out.startsWith("✅")
                RouteReply(if (ok) 200 else 500, "text/plain; charset=utf-8", out, "Proxify export CA", ok)
            }

            else -> RouteReply(404, "application/json; charset=utf-8", """{"status":"error","message":"Unknown NetHunter route"}""", "404 $path", false)
        }
    }

    private fun jStr(v: String): String {
        val esc = v.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "")
        return "\"$esc\""
    }
}
