package com.example.server

import android.util.Log
import com.example.model.CommandLogItem
import com.example.model.ServerStatus
import com.example.util.BugHuntCommandsRepository
import com.example.util.CommandLogger
import com.example.util.OutputFormatTransformer
import com.example.util.SiteVirtualFsManager
import com.example.util.WebsiteStructureExtractor
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asContextElement
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder

class TermuxHttpServer(
    private val controller: BrowserController,
    private val headlessController: BrowserController? = null,
    private val onLog: (CommandLogItem) -> Unit = {},
    private val onStatusChange: (ServerStatus) -> Unit = {}
) {
    private val errorHandler = CoroutineExceptionHandler { _, throwable ->
        Log.e("TermuxHttpServer", "Uncaught server coroutine error (isolated by SupervisorJob)", throwable)
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + errorHandler)
    private val clientSemaphore = Semaphore(24)
    private var serverJob: Job? = null
    private var serverSocket: ServerSocket? = null
    private var currentPort: Int = 8765
    private var totalRequests: Long = 0
    private val activeOutFmt = ThreadLocal<String?>()

    private fun getTargetController(isHeadless: Boolean): BrowserController {
        return if (isHeadless && headlessController != null) headlessController else controller
    }

    fun start(port: Int = 8765) {
        stop()
        currentPort = port
        serverJob = scope.launch {
            try {
                val socket = ServerSocket().apply {
                    reuseAddress = true
                    bind(java.net.InetSocketAddress(port))
                }
                serverSocket = socket
                val wifiIp = getWifiIpAddress()
                Log.d("TermuxHttpServer", "Server listening on port $port, wifi: $wifiIp")
                onStatusChange(
                    ServerStatus(
                        isRunning = true,
                        port = port,
                        localAddress = "127.0.0.1",
                        wifiAddress = wifiIp,
                        totalRequestsReceived = totalRequests
                    )
                )

                while (isActive && !socket.isClosed) {
                    try {
                        val client = socket.accept()
                        try { client.tcpNoDelay = true } catch (_: Exception) {}
                        launch {
                            clientSemaphore.withPermit {
                                handleClientSocket(client)
                            }
                        }
                    } catch (e: Throwable) {
                        if (socket.isClosed) break
                        Log.e("TermuxHttpServer", "Error accepting connection", e)
                        kotlinx.coroutines.delay(50)
                    }
                }
            } catch (e: Exception) {
                Log.e("TermuxHttpServer", "Could not start server on port $port", e)
                onStatusChange(
                    ServerStatus(
                        isRunning = false,
                        port = port,
                        errorMessage = e.message ?: "Failed to bind port"
                    )
                )
            }
        }
    }

    fun isRunning(): Boolean = serverSocket != null && serverSocket?.isClosed == false

    fun stop() {
        serverJob?.cancel()
        serverJob = null
        try {
            serverSocket?.close()
        } catch (_: Exception) {}
        serverSocket = null
        onStatusChange(
            ServerStatus(
                isRunning = false,
                port = currentPort,
                totalRequestsReceived = totalRequests
            )
        )
    }

    private suspend fun handleClientSocket(socket: Socket) = withContext(Dispatchers.IO) {
        val startTime = System.currentTimeMillis()
        var method = "GET"
        var path = "/"
        var queryString = ""
        var payload: String? = null
        var payloadBytes: ByteArray? = null
        var responseStatusCode = 200
        var responseSummary = "OK"
        var isSuccess = true

        try {
            socket.soTimeout = 25000
            val input = BufferedInputStream(socket.getInputStream())
            val output: OutputStream = socket.getOutputStream()

            fun readHeaderLine(stream: BufferedInputStream): String? {
                val lineBytes = ByteArrayOutputStream()
                var b = stream.read()
                if (b == -1) return null
                while (b != -1) {
                    if (b == '\n'.code) break
                    if (b != '\r'.code) lineBytes.write(b)
                    b = stream.read()
                }
                return lineBytes.toString("UTF-8")
            }

            val requestLine = readHeaderLine(input) ?: return@withContext
            val parts = requestLine.split(" ")
            if (parts.size >= 2) {
                method = parts[0].uppercase()
                val fullPath = parts[1]
                val qIndex = fullPath.indexOf('?')
                if (qIndex != -1) {
                    path = fullPath.substring(0, qIndex)
                    queryString = fullPath.substring(qIndex + 1)
                } else {
                    path = fullPath
                }
            }

            var contentLength = 0
            var geminiApiKeyHeader: String? = null
            var geminiApiKeysHeader: String? = null
            var agentProviderHeader: String? = null
            var ifNoneMatchHeader: String? = null
            var headerLine: String?
            while (readHeaderLine(input).also { headerLine = it } != null) {
                if (headerLine.isNullOrEmpty()) break
                val lower = headerLine!!.lowercase()
                if (lower.startsWith("content-length:")) {
                    contentLength = headerLine!!.substring(15).trim().toIntOrNull() ?: 0
                } else if (lower.startsWith("x-gemini-api-key:")) {
                    geminiApiKeyHeader = headerLine!!.substring(17).trim()
                } else if (lower.startsWith("x-gemini-api-keys:")) {
                    geminiApiKeysHeader = headerLine!!.substring(18).trim()
                } else if (lower.startsWith("x-agent-provider:")) {
                    agentProviderHeader = headerLine!!.substring(17).trim()
                } else if (lower.startsWith("if-none-match:")) {
                    ifNoneMatchHeader = headerLine!!.substring(14).trim()
                }
            }

            if (contentLength > 0) {
                val cappedLen = contentLength.coerceAtMost(5 * 1024 * 1024)
                val bodyBytes = ByteArray(cappedLen)
                var read = 0
                while (read < cappedLen) {
                    val count = input.read(bodyBytes, read, cappedLen - read)
                    if (count == -1) break
                    read += count
                }
                payloadBytes = if (read == cappedLen) bodyBytes else bodyBytes.copyOf(read)
                payload = String(bodyBytes, 0, read, Charsets.UTF_8)
            }

            totalRequests++
            val queryParams = parseQueryParams(queryString)
            val requestedOutFmt = queryParams["out_fmt"] ?: queryParams["output"] ?: queryParams["format"]
            activeOutFmt.set(requestedOutFmt)
            withContext(activeOutFmt.asContextElement(requestedOutFmt)) {

            // Route handler
            when {
                method == "OPTIONS" -> {
                    sendCorsResponse(output, 204, "No Content")
                    responseStatusCode = 204
                    responseSummary = "CORS Preflight"
                }

                path == "/" || path == "/status" || path == "/headless/status" -> {
                    val isHeadlessReq = path.startsWith("/headless")
                    val target = getTargetController(isHeadlessReq)
                    val state = target.getBrowserState().toMutableMap()
                    val proxState = com.example.util.ProxifyBridgeManager.state.value
                    state["mode"] = if (target == headlessController) "headless" else "ui"
                    state["cliVersion"] = CLI_VERSION
                    state["proxifyRouted"] = proxState.isBrowserRouted
                    state["proxifyTarget"] = if (proxState.isBrowserRouted) proxState.proxyAddress else "direct"
                    state["proxifyScope"] = proxState.scopeLabel
                    val json = JSONObject(state).toString(2)
                    sendJsonResponse(output, 200, json)
                    responseSummary = "${if (target == headlessController) "[Headless] " else ""}State (${state["url"]})"
                }

                path == "/version" -> {
                    val resp = JSONObject().apply {
                        put("status", "ok")
                        put("cliVersion", CLI_VERSION)
                        put(
                            "features",
                            JSONArray(
                                listOf(
                                    "ultra-pro-max-v6",
                                    "255-plus-commands",
                                    "proxify-live-bridge",
                                    "kali-nethunter-ultra-suite",
                                    "kali-nethunter-chroot-bridge",
                                    "rooted-device-toolkit",
                                    "local-udp-doh-dns-server",
                                    "vercel-live-doh-generator",
                                    "v6-subdomain-finder",
                                    "v6-security-assessment-suite",
                                    "universal-log-full-output",
                                    "all-output-formats",
                                    "a11y-seo-auditors",
                                    "visual-qa-tools",
                                    "bookmarks-snippets-macros",
                                    "dev-crypto-network-suite",
                                    "async-eval",
                                    "browser-context-fetch",
                                    "session-vault",
                                    "deep-extractors",
                                    "live-monitors",
                                    "smart-waits",
                                    "network-toolkit",
                                    "explore-v3",
                                    "vfs-stat",
                                    "vfs-grep",
                                    "inline-dom-fs",
                                    "headless-fastmode",
                                    "self-update"
                                )
                            )
                        )
                    }
                    sendJsonResponse(output, 200, resp.toString())
                    responseSummary = "Version $CLI_VERSION"
                }

                path == "/open" || path == "/headless/open" -> {
                    val isHeadlessReq = path.startsWith("/headless") ||
                        queryParams["headless"]?.toBooleanStrictOrNull() == true ||
                        extractJsonField(payload, "headless")?.toBooleanStrictOrNull() == true
                    val target = getTargetController(isHeadlessReq)

                    val urlToOpen = queryParams["url"] ?: extractJsonField(payload, "url") ?: "https://www.google.com"
                    val wait = queryParams["wait"]?.toBooleanStrictOrNull()
                        ?: extractJsonField(payload, "wait")?.toBooleanStrictOrNull()
                        ?: true

                    val fastFlag = queryParams["fast-mode"]?.toBooleanStrictOrNull()
                        ?: queryParams["fastMode"]?.toBooleanStrictOrNull()
                        ?: queryParams["fast"]?.toBooleanStrictOrNull()
                        ?: extractJsonField(payload, "fast-mode")?.toBooleanStrictOrNull()
                        ?: extractJsonField(payload, "fastMode")?.toBooleanStrictOrNull()
                        ?: extractJsonField(payload, "fast")?.toBooleanStrictOrNull()

                    if (fastFlag != null) {
                        target.setFastMode(fastFlag)
                    }

                    val success = target.openUrl(urlToOpen, waitForLoad = wait)
                    val state = target.getBrowserState()
                    val resp = JSONObject().apply {
                        put("status", if (success) "ok" else "error")
                        put("mode", if (target == headlessController) "headless" else "ui")
                        put("url", state["url"] ?: urlToOpen)
                        put("title", state["title"])
                        put("progress", state["progress"])
                        put("loading", state["loading"])
                        put("fastMode", target.isFastModeEnabled())
                        put("hardwareAccelerated", true)
                        put("wideViewport", true)
                        put("viewport", if (target == headlessController || isHeadlessReq) "720x1520" else "device")
                        put("imagesLoaded", !target.isFastModeEnabled())
                        put("message", if (target == headlessController) "Loaded in background headless engine (720x1520): $urlToOpen" else "Loaded: $urlToOpen")
                    }
                    sendJsonResponse(output, if (success) 200 else 400, resp.toString())
                    responseSummary = "${if (target == headlessController) "[Headless] " else ""}Open: $urlToOpen" + (if (target.isFastModeEnabled()) " [FastMode]" else "")
                    isSuccess = success
                }

                path == "/eval" || path == "/js" || path == "/headless/eval" || path == "/headless/js" -> {
                    val isHeadlessReq = path.startsWith("/headless")
                    val target = getTargetController(isHeadlessReq)
                    val script = queryParams["script"]
                        ?: extractJsonField(payload, "script")
                        ?: payload
                        ?: "document.title"
                    val result = target.executeJs(script)
                    val resp = JSONObject().apply {
                        put("status", "ok")
                        put("mode", if (target == headlessController) "headless" else "ui")
                        put("script", script)
                        put("result", result)
                    }
                    sendJsonResponse(output, 200, resp.toString())
                    responseSummary = "${if (target == headlessController) "[Headless] " else ""}Eval: ${result.take(40)}"
                }

                path == "/source" || path == "/html" || path == "/headless/source" || path == "/headless/html" -> {
                    val isHeadlessReq = path.startsWith("/headless")
                    val target = getTargetController(isHeadlessReq)
                    val html = target.getPageSource()
                    sendStringResponse(output, 200, "text/html; charset=utf-8", html)
                    responseSummary = "${if (target == headlessController) "[Headless] " else ""}HTML Source (${html.length} chars)"
                }

                path == "/text" || path == "/headless/text" -> {
                    val isHeadlessReq = path.startsWith("/headless")
                    val target = getTargetController(isHeadlessReq)
                    val text = target.getPageText()
                    sendStringResponse(output, 200, "text/plain; charset=utf-8", text)
                    responseSummary = "${if (target == headlessController) "[Headless] " else ""}Text (${text.length} chars)"
                }

                path == "/click" || path == "/headless/click" -> {
                    val isHeadlessReq = path.startsWith("/headless")
                    val target = getTargetController(isHeadlessReq)
                    val selector = queryParams["selector"] ?: extractJsonField(payload, "selector") ?: "button"
                    val success = target.clickElement(selector)
                    val resp = JSONObject().apply {
                        put("status", if (success) "ok" else "error")
                        put("mode", if (target == headlessController) "headless" else "ui")
                        put("selector", selector)
                        put("message", if (success) "Element clicked" else "Failed to click element")
                    }
                    sendJsonResponse(output, if (success) 200 else 400, resp.toString())
                    responseSummary = "${if (target == headlessController) "[Headless] " else ""}Click: $selector"
                    isSuccess = success
                }

                path == "/type" || path == "/fill" || path == "/headless/type" || path == "/headless/fill" -> {
                    val isHeadlessReq = path.startsWith("/headless")
                    val target = getTargetController(isHeadlessReq)
                    val selector = queryParams["selector"] ?: extractJsonField(payload, "selector") ?: "input"
                    val text = queryParams["text"] ?: extractJsonField(payload, "text") ?: ""
                    val success = target.fillInput(selector, text)
                    val resp = JSONObject().apply {
                        put("status", if (success) "ok" else "error")
                        put("mode", if (target == headlessController) "headless" else "ui")
                        put("selector", selector)
                        put("text", text)
                        put("message", if (success) "Input typed" else "Element not found")
                    }
                    sendJsonResponse(output, if (success) 200 else 400, resp.toString())
                    responseSummary = "${if (target == headlessController) "[Headless] " else ""}Type: $selector -> $text"
                    isSuccess = success
                }

                path == "/element" || path == "/dom/element" || path == "/headless/element" || path == "/headless/dom/element" -> {
                    val isHeadlessReq = path.startsWith("/headless") ||
                        queryParams["headless"]?.toBooleanStrictOrNull() == true ||
                        extractJsonField(payload, "headless")?.toBooleanStrictOrNull() == true
                    val target = getTargetController(isHeadlessReq)
                    val selector = queryParams["selector"] ?: extractJsonField(payload, "selector") ?: "body"
                    val attr = queryParams["attr"] ?: queryParams["attribute"]
                        ?: extractJsonField(payload, "attr") ?: extractJsonField(payload, "attribute")

                    val rawResult = target.getElement(selector, attr)
                    val resultJson = com.example.util.DomInspector.cleanJsonResult(rawResult)
                    val statusCode = if (resultJson.contains("\"found\":false") || resultJson.contains("\"found\": false")) 404 else 200
                    sendJsonResponse(output, statusCode, resultJson)
                    responseSummary = "${if (target == headlessController) "[Headless] " else ""}Element: $selector" + (if (attr != null) " [$attr]" else "")
                }

                path == "/elements" || path == "/dom/elements" || path == "/headless/elements" || path == "/headless/dom/elements" -> {
                    val isHeadlessReq = path.startsWith("/headless") ||
                        queryParams["headless"]?.toBooleanStrictOrNull() == true ||
                        extractJsonField(payload, "headless")?.toBooleanStrictOrNull() == true
                    val target = getTargetController(isHeadlessReq)
                    val selector = queryParams["selector"] ?: extractJsonField(payload, "selector") ?: "a"
                    val limit = queryParams["limit"]?.toIntOrNull() ?: extractJsonInt(payload, "limit") ?: 50

                    val rawResult = target.getElements(selector, limit)
                    val resultJson = com.example.util.DomInspector.cleanJsonResult(rawResult)
                    sendJsonResponse(output, 200, resultJson)
                    responseSummary = "${if (target == headlessController) "[Headless] " else ""}Elements: $selector (limit $limit)"
                }

                path == "/dom" || path == "/dom/summary" || path == "/headless/dom" || path == "/headless/dom/summary" -> {
                    val isHeadlessReq = path.startsWith("/headless") ||
                        queryParams["headless"]?.toBooleanStrictOrNull() == true ||
                        extractJsonField(payload, "headless")?.toBooleanStrictOrNull() == true
                    val target = getTargetController(isHeadlessReq)

                    val selector = queryParams["selector"] ?: extractJsonField(payload, "selector")
                    val format = queryParams["format"] ?: extractJsonField(payload, "format")

                    if (format == "html" || format == "source") {
                        val html = target.getPageSource()
                        sendStringResponse(output, 200, "text/html; charset=UTF-8", html)
                        responseSummary = "${if (target == headlessController) "[Headless] " else ""}DOM HTML Source"
                    } else if (!selector.isNullOrBlank()) {
                        val attr = queryParams["attr"] ?: queryParams["attribute"]
                            ?: extractJsonField(payload, "attr") ?: extractJsonField(payload, "attribute")
                        val rawResult = target.getElement(selector, attr)
                        val resultJson = com.example.util.DomInspector.cleanJsonResult(rawResult)
                        val statusCode = if (resultJson.contains("\"found\":false") || resultJson.contains("\"found\": false")) 404 else 200
                        sendJsonResponse(output, statusCode, resultJson)
                        responseSummary = "${if (target == headlessController) "[Headless] " else ""}DOM Element: $selector"
                    } else {
                        val summaryScript = com.example.util.DomInspector.buildGetDomSummaryJs()
                        val rawResult = target.executeJs(summaryScript)
                        val resultJson = com.example.util.DomInspector.cleanJsonResult(rawResult)
                        sendJsonResponse(output, 200, resultJson)
                        responseSummary = "${if (target == headlessController) "[Headless] " else ""}DOM Summary"
                    }
                }

                path == "/scroll" || path == "/headless/scroll" -> {
                    val isHeadlessReq = path.startsWith("/headless") ||
                        queryParams["headless"]?.toBooleanStrictOrNull() == true ||
                        extractJsonField(payload, "headless")?.toBooleanStrictOrNull() == true
                    val target = getTargetController(isHeadlessReq)

                    val dirParam = queryParams["dir"] ?: queryParams["direction"] ?: extractJsonField(payload, "direction") ?: extractJsonField(payload, "dir")
                    val y = when (dirParam?.lowercase()) {
                        "down" -> 600
                        "up" -> -600
                        "top" -> -999999
                        "bottom" -> 999999
                        else -> queryParams["y"]?.toIntOrNull() ?: extractJsonInt(payload, "y") ?: 500
                    }
                    val x = queryParams["x"]?.toIntOrNull() ?: extractJsonInt(payload, "x") ?: 0
                    val success = target.scroll(x, y)
                    val resp = JSONObject().apply {
                        put("status", if (success) "ok" else "error")
                        put("mode", if (target == headlessController) "headless" else "ui")
                        put("direction", dirParam ?: if (y > 0) "down" else "up")
                        put("x", x)
                        put("y", y)
                        put("message", if (target == headlessController) "Scrolled headless background page" else "Scrolled page")
                    }
                    sendJsonResponse(output, 200, resp.toString())
                    responseSummary = "${if (target == headlessController) "[Headless] " else ""}Scroll (${dirParam ?: "y=$y"})"
                    isSuccess = success
                }

                path == "/back" || path == "/headless/back" -> {
                    val isHeadlessReq = path.startsWith("/headless")
                    val target = getTargetController(isHeadlessReq)
                    target.goBack()
                    sendJsonResponse(output, 200, """{"status":"ok","action":"back"}""")
                    responseSummary = "${if (target == headlessController) "[Headless] " else ""}Navigated Back"
                }

                path == "/forward" || path == "/headless/forward" -> {
                    val isHeadlessReq = path.startsWith("/headless")
                    val target = getTargetController(isHeadlessReq)
                    target.goForward()
                    sendJsonResponse(output, 200, """{"status":"ok","action":"forward"}""")
                    responseSummary = "${if (target == headlessController) "[Headless] " else ""}Navigated Forward"
                }

                path == "/reload" || path == "/headless/reload" -> {
                    val isHeadlessReq = path.startsWith("/headless")
                    val target = getTargetController(isHeadlessReq)
                    val wait = queryParams["wait"]?.toBooleanStrictOrNull()
                        ?: extractJsonField(payload, "wait")?.toBooleanStrictOrNull()
                        ?: true
                    target.reload(waitForLoad = wait)
                    val state = target.getBrowserState()
                    val resp = JSONObject().apply {
                        put("status", "ok")
                        put("mode", if (target == headlessController) "headless" else "ui")
                        put("action", "reload")
                        put("url", state["url"])
                        put("title", state["title"])
                        put("progress", state["progress"])
                        put("loading", state["loading"])
                    }
                    sendJsonResponse(output, 200, resp.toString())
                    responseSummary = "${if (target == headlessController) "[Headless] " else ""}Page Reloaded in bg (${state["url"]})"
                }

                path == "/stop" || path == "/headless/stop" -> {
                    val isHeadlessReq = path.startsWith("/headless")
                    val target = getTargetController(isHeadlessReq)
                    target.stopLoading()
                    sendJsonResponse(output, 200, """{"status":"ok","action":"stop"}""")
                    responseSummary = "${if (target == headlessController) "[Headless] " else ""}Loading Stopped"
                }

                path == "/bypass" || path == "/captcha" || path == "/headless/bypass" -> {
                    val isHeadlessReq = path.startsWith("/headless")
                    val target = getTargetController(isHeadlessReq)
                    val res = target.bypassCaptcha()
                    val resp = JSONObject().apply {
                        put("status", "ok")
                        put("mode", if (target == headlessController) "headless" else "ui")
                        put("captcha", res)
                        put("message", "Captcha solver executed")
                    }
                    sendJsonResponse(output, 200, resp.toString())
                    responseSummary = "${if (target == headlessController) "[Headless] " else ""}Captcha bypass triggered"
                }

                path == "/adblock" -> {
                    val enabled = queryParams["enabled"]?.toBooleanStrictOrNull()
                        ?: extractJsonField(payload, "enabled")?.toBooleanStrictOrNull()
                    if (enabled != null) {
                        controller.setAdBlock(enabled)
                    }
                    val isNow = controller.isAdBlockEnabled()
                    val state = controller.getBrowserState()
                    val resp = JSONObject().apply {
                        put("status", "ok")
                        put("adBlockEnabled", isNow)
                        put("blockedAdsCount", state["blockedAdsCount"])
                    }
                    sendJsonResponse(output, 200, resp.toString())
                    responseSummary = "AdBlock: $isNow (blocked: ${state["blockedAdsCount"]})"
                }

                path == "/fastmode" || path == "/fast-mode" || path == "/speed" ||
                path == "/headless/fast" || path == "/headless/fastmode" || path == "/headless/fast-mode" || path == "/headless/speed" -> {
                    val isHeadlessReq = path.startsWith("/headless") ||
                        queryParams["headless"]?.toBooleanStrictOrNull() == true ||
                        extractJsonField(payload, "headless")?.toBooleanStrictOrNull() == true
                    val target = getTargetController(isHeadlessReq)

                    val flag = queryParams["enabled"]?.toBooleanStrictOrNull()
                        ?: queryParams["enable"]?.toBooleanStrictOrNull()
                        ?: queryParams["fast"]?.toBooleanStrictOrNull()
                        ?: queryParams["fast-mode"]?.toBooleanStrictOrNull()
                        ?: extractJsonField(payload, "enabled")?.toBooleanStrictOrNull()
                        ?: extractJsonField(payload, "enable")?.toBooleanStrictOrNull()
                        ?: extractJsonField(payload, "fast")?.toBooleanStrictOrNull()
                        ?: extractJsonField(payload, "fast-mode")?.toBooleanStrictOrNull()

                    val current = if (flag != null) {
                        target.setFastMode(flag)
                    } else {
                        target.isFastModeEnabled()
                    }

                    val resp = JSONObject().apply {
                        put("status", "ok")
                        put("mode", if (target == headlessController) "headless" else "ui")
                        put("fastMode", current)
                        put("imagesAutoLoading", !current)
                        put("hardwareAccelerated", true)
                        put("wideViewport", true)
                        put("message", if (current) "Fast mode enabled: Hardware acceleration ON, wide viewport ON, image auto-loading DISABLED for ultra speed" else "Fast mode disabled: Normal image loading restored")
                    }
                    sendJsonResponse(output, 200, resp.toString())
                    responseSummary = "${if (target == headlessController) "[Headless] " else ""}FastMode: $current (Images: ${if (current) "OFF" else "ON"})"
                }

                path == "/logs" -> {
                    val limit = queryParams["limit"]?.toIntOrNull() ?: 100
                    val format = queryParams["format"]?.lowercase() ?: "json"
                    if (format == "text" || format == "plain") {
                        sendStringResponse(output, 200, "text/plain; charset=utf-8", CommandLogger.exportLogsAsText())
                    } else {
                        sendJsonResponse(output, 200, CommandLogger.exportLogsAsJson(limit))
                    }
                    responseSummary = "Served logs ($limit limit)"
                }

                path == "/logs/clear" -> {
                    CommandLogger.clear()
                    controller.clearCommandLogs()
                    sendJsonResponse(output, 200, """{"status":"ok","message":"Command logs cleared"}""")
                    responseSummary = "Logs cleared"
                }

                path == "/overlay" || path == "/hud" -> {
                    val show = queryParams["show"]?.toBooleanStrictOrNull()
                        ?: extractJsonField(payload, "show")?.toBooleanStrictOrNull()
                    val isVisible = controller.toggleOverlay(show)
                    sendJsonResponse(output, 200, """{"status":"ok","overlayVisible":$isVisible}""")
                    responseSummary = "Overlay visible: $isVisible"
                }

                path == "/screenshot" || path == "/screenshot.png" || path == "/headless/screenshot" -> {
                    val isHeadlessReq = path.startsWith("/headless")
                    val target = getTargetController(isHeadlessReq)
                    val bytes = target.takeScreenshot()
                    if (bytes != null) {
                        sendBytesResponse(output, 200, "image/png", bytes)
                        responseSummary = "${if (target == headlessController) "[Headless] " else ""}Screenshot PNG (${bytes.size} bytes)"
                    } else {
                        sendJsonResponse(output, 500, """{"status":"error","message":"Screenshot failed"}""")
                        responseStatusCode = 500
                        responseSummary = "${if (target == headlessController) "[Headless] " else ""}Screenshot failed"
                        isSuccess = false
                    }
                }

                path == "/tabs" -> {
                    val state = controller.getBrowserState()
                    val tabs = state["tabs"] ?: JSONArray()
                    val resp = JSONObject().apply {
                        put("status", "ok")
                        put("tabs", tabs)
                        put("activeTabId", state["activeTabId"])
                    }
                    sendJsonResponse(output, 200, resp.toString(2))
                    responseSummary = "Tabs list"
                }

                path == "/tabs/new" -> {
                    val url = queryParams["url"] ?: extractJsonField(payload, "url")
                    val newId = controller.createTab(url)
                    val resp = JSONObject().apply {
                        put("status", "ok")
                        put("id", newId)
                        put("url", url ?: "https://www.google.com")
                    }
                    sendJsonResponse(output, 200, resp.toString())
                    responseSummary = "New tab: $newId"
                }

                path == "/tabs/switch" -> {
                    val id = queryParams["id"] ?: extractJsonField(payload, "id") ?: ""
                    val success = controller.switchTab(id)
                    val resp = JSONObject().apply {
                        put("status", if (success) "ok" else "error")
                        put("id", id)
                    }
                    sendJsonResponse(output, if (success) 200 else 404, resp.toString())
                    responseSummary = "Switch tab: $id"
                    isSuccess = success
                }

                path == "/tabs/close" -> {
                    val id = queryParams["id"] ?: extractJsonField(payload, "id") ?: ""
                    val success = controller.closeTab(id)
                    val resp = JSONObject().apply {
                        put("status", if (success) "ok" else "error")
                        put("id", id)
                    }
                    sendJsonResponse(output, if (success) 200 else 404, resp.toString())
                    responseSummary = "Close tab: $id"
                    isSuccess = success
                }

                path == "/cookies" || path == "/cookies/list" || path == "/cookies.txt" ||
                path == "/headless/cookies" || path == "/headless/cookies/list" || path == "/headless/cookies.txt" -> {
                    val isHeadlessReq = path.startsWith("/headless") ||
                        queryParams["headless"]?.toBooleanStrictOrNull() == true ||
                        extractJsonField(payload, "headless")?.toBooleanStrictOrNull() == true
                    val target = getTargetController(isHeadlessReq)

                    if (method == "POST") {
                        val targetUrl = queryParams["url"]
                            ?: extractJsonField(payload, "url")
                            ?: (target.getBrowserState()["url"] as? String)
                            ?: "https://www.google.com"

                        var setSuccess = false
                        var addedCount = 0

                        val jsonCookiesArray = try {
                            if (!payload.isNullOrBlank()) {
                                val obj = JSONObject(payload)
                                if (obj.has("cookies")) obj.getJSONArray("cookies") else null
                            } else null
                        } catch (_: Exception) { null }

                        if (jsonCookiesArray != null) {
                            for (i in 0 until jsonCookiesArray.length()) {
                                val cItem = jsonCookiesArray.get(i)
                                val cString = when (cItem) {
                                    is JSONObject -> {
                                        val n = cItem.optString("name", "")
                                        val v = cItem.optString("value", "")
                                        val p = cItem.optString("path", "/")
                                        val d = cItem.optString("domain", "")
                                        val domainPart = if (d.isNotEmpty()) "; Domain=$d" else ""
                                        "$n=$v; Path=$p$domainPart"
                                    }
                                    is String -> cItem
                                    else -> cItem.toString()
                                }
                                if (cString.isNotBlank()) {
                                    target.setCookie(targetUrl, cString)
                                    addedCount++
                                }
                            }
                            setSuccess = addedCount > 0
                        } else {
                            val rawCookie = queryParams["cookie"]
                                ?: extractJsonField(payload, "cookie")

                            val cookieToSet = if (!rawCookie.isNullOrBlank()) {
                                rawCookie
                            } else {
                                val name = queryParams["name"] ?: extractJsonField(payload, "name")
                                val value = queryParams["value"] ?: extractJsonField(payload, "value") ?: ""
                                val pathPart = queryParams["path"] ?: extractJsonField(payload, "path") ?: "/"
                                val domain = queryParams["domain"] ?: extractJsonField(payload, "domain")
                                if (!name.isNullOrBlank()) {
                                    val domainPart = if (!domain.isNullOrBlank()) "; Domain=$domain" else ""
                                    "$name=$value; Path=$pathPart$domainPart"
                                } else null
                            }

                            if (!cookieToSet.isNullOrBlank()) {
                                setSuccess = target.setCookie(targetUrl, cookieToSet)
                                addedCount = 1
                            }
                        }

                        val resp = JSONObject().apply {
                            put("status", if (setSuccess) "ok" else "error")
                            put("url", targetUrl)
                            put("count", addedCount)
                            put("message", if (setSuccess) "Cookie(s) set successfully" else "Missing cookie data or failed to set")
                        }
                        sendJsonResponse(output, if (setSuccess) 200 else 400, resp.toString(2))
                        responseSummary = "Set Cookie ($targetUrl): ${if (setSuccess) "OK" else "FAILED"}"
                        isSuccess = setSuccess
                    } else if (method == "DELETE") {
                        val success = target.clearCookies()
                        val resp = JSONObject().apply {
                            put("status", if (success) "ok" else "error")
                            put("message", if (success) "All cookies cleared" else "Failed to clear cookies")
                        }
                        sendJsonResponse(output, if (success) 200 else 500, resp.toString())
                        responseSummary = "Cookies cleared"
                        isSuccess = success
                    } else {
                        val targetUrl = queryParams["url"]
                            ?: (target.getBrowserState()["url"] as? String)
                            ?: "https://www.google.com"

                        val rawCookies = target.getCookies(targetUrl)
                        val netscapeText = com.example.util.CookieFormatter.toNetscapeFormat(targetUrl, rawCookies)

                        val format = queryParams["format"] ?: extractJsonField(payload, "format")
                        if (path.endsWith(".txt") || format == "txt" || format == "netscape") {
                            sendStringResponse(output, 200, "text/plain; charset=UTF-8", netscapeText)
                            responseSummary = "${if (target == headlessController) "[Headless] " else ""}Exported cookies.txt for $targetUrl"
                        } else {
                            val cookiesArray = JSONArray()
                            if (rawCookies.isNotBlank()) {
                                val parts = rawCookies.split(";")
                                for (part in parts) {
                                    val trimmed = part.trim()
                                    val eq = trimmed.indexOf('=')
                                    if (eq > 0) {
                                        val cName = trimmed.substring(0, eq).trim()
                                        val cVal = trimmed.substring(eq + 1).trim()
                                        cookiesArray.put(JSONObject().apply {
                                            put("name", cName)
                                            put("value", cVal)
                                        })
                                    }
                                }
                            }

                            val resp = JSONObject().apply {
                                put("status", "ok")
                                put("url", targetUrl)
                                put("count", cookiesArray.length())
                                put("raw", rawCookies)
                                put("netscape", netscapeText)
                                put("cookies", cookiesArray)
                            }
                            sendJsonResponse(output, 200, resp.toString(2))
                            responseSummary = "${if (target == headlessController) "[Headless] " else ""}Listed ${cookiesArray.length()} cookies for $targetUrl"
                        }
                    }
                }

                path == "/cookies/set" || path == "/cookies/add" -> {
                    val targetUrl = queryParams["url"]
                        ?: extractJsonField(payload, "url")
                        ?: (controller.getBrowserState()["url"] as? String)
                        ?: "https://www.google.com"

                    val rawCookie = queryParams["cookie"]
                        ?: extractJsonField(payload, "cookie")

                    val cookieToSet = if (!rawCookie.isNullOrBlank()) {
                        rawCookie
                    } else {
                        val name = queryParams["name"] ?: extractJsonField(payload, "name")
                        val value = queryParams["value"] ?: extractJsonField(payload, "value") ?: ""
                        val pathPart = queryParams["path"] ?: extractJsonField(payload, "path") ?: "/"
                        val domain = queryParams["domain"] ?: extractJsonField(payload, "domain")
                        if (!name.isNullOrBlank()) {
                            val domainPart = if (!domain.isNullOrBlank()) "; Domain=$domain" else ""
                            "$name=$value; Path=$pathPart$domainPart"
                        } else null
                    }

                    val success = if (!cookieToSet.isNullOrBlank()) {
                        controller.setCookie(targetUrl, cookieToSet)
                    } else false

                    val resp = JSONObject().apply {
                        put("status", if (success) "ok" else "error")
                        put("url", targetUrl)
                        put("cookie", cookieToSet)
                        put("message", if (success) "Cookie set successfully" else "Failed to set cookie or missing name/value")
                    }
                    sendJsonResponse(output, if (success) 200 else 400, resp.toString(2))
                    responseSummary = "Set Cookie ($targetUrl)"
                    isSuccess = success
                }

                path == "/cookies/clear" || path == "/headless/cookies/clear" -> {
                    val target = getTargetController(path.startsWith("/headless"))
                    val success = target.clearCookies()
                    val resp = JSONObject().apply {
                        put("status", if (success) "ok" else "error")
                        put("message", "All cookies cleared")
                    }
                    sendJsonResponse(output, 200, resp.toString())
                    responseSummary = "Cookies cleared"
                }

                path == "/desktop" -> {
                    val enabled = queryParams["enabled"]?.toBooleanStrictOrNull()
                        ?: extractJsonField(payload, "enabled")?.toBooleanStrictOrNull()
                        ?: true
                    controller.setDesktopMode(enabled)
                    val resp = JSONObject().apply {
                        put("status", "ok")
                        put("desktopMode", enabled)
                    }
                    sendJsonResponse(output, 200, resp.toString())
                    responseSummary = "Desktop mode: $enabled"
                }

                path == "/cli.sh" || path == "/install.sh" -> {
                    val script = TermuxCliScriptGenerator.generateTermuxBashCliScript(currentPort)
                    sendStringResponse(output, 200, "text/x-shellscript; charset=utf-8", script)
                    responseSummary = "Served cli.sh v$CLI_VERSION"
                }

                path == "/pkg" || path == "/pkg/" || path == "/pkg/index.json" || path == "/pkg/${TermuxPkgGenerator.PUBLIC_INDEX_FILE}" || path == "/${TermuxPkgGenerator.PUBLIC_INDEX_FILE}" -> {
                    val bundle = TermuxPkgGenerator.buildPublicBundle(port = currentPort)
                    if (!ifNoneMatchHeader.isNullOrBlank() && ifNoneMatchHeader!!.trim() == bundle.indexEtag) {
                        sendBytesResponse(
                            output,
                            304,
                            "application/json; charset=utf-8",
                            ByteArray(0),
                            mapOf("ETag" to bundle.indexEtag, "Cache-Control" to "public, max-age=60")
                        )
                        responseStatusCode = 304
                        responseSummary = "pkg index 304 Not Modified"
                    } else {
                        sendBytesResponse(
                            output,
                            200,
                            "application/json; charset=utf-8",
                            bundle.indexJson.toByteArray(Charsets.UTF_8),
                            mapOf("ETag" to bundle.indexEtag, "Cache-Control" to "public, max-age=60")
                        )
                        responseSummary = "Served public-index.json (${bundle.cli.compressedSizeBytes} B cli gzip)"
                    }
                }

                path == "/pkg/${TermuxPkgGenerator.CLI_PKG_FILE}" -> {
                    val cli = TermuxPkgGenerator.buildCliPackage(port = currentPort)
                    sendBytesResponse(
                        output,
                        200,
                        "application/gzip",
                        cli.gzipBytes,
                        mapOf(
                            "Content-Disposition" to "attachment; filename=\"${cli.fileName}\"",
                            "X-Pkg-Sha256" to cli.sha256,
                            "ETag" to "\"${cli.sha256.substring(0, 16)}\""
                        )
                    )
                    responseSummary = "Served ${cli.fileName} (${cli.compressedSizeBytes} B)"
                }

                path == "/pkg/${TermuxPkgGenerator.DOCS_PKG_FILE}" -> {
                    val docs = TermuxPkgGenerator.buildDocsPackage()
                    sendBytesResponse(
                        output,
                        200,
                        "application/gzip",
                        docs.gzipBytes,
                        mapOf(
                            "Content-Disposition" to "attachment; filename=\"${docs.fileName}\"",
                            "X-Pkg-Sha256" to docs.sha256,
                            "ETag" to "\"${docs.sha256.substring(0, 16)}\""
                        )
                    )
                    responseSummary = "Served ${docs.fileName} (${docs.compressedSizeBytes} B)"
                }

                path == "/pkg/install.sh" || path == "/pkg/${TermuxPkgGenerator.INSTALL_SCRIPT_FILE}" -> {
                    val script = TermuxPkgGenerator.generatePublicInstallScript()
                    sendStringResponse(output, 200, "text/x-shellscript; charset=utf-8", script)
                    responseSummary = "Served public package installer"
                }

                path == "/test.sh" -> {
                    val script = TermuxCliScriptGenerator.generateTestScript(currentPort)
                    sendStringResponse(output, 200, "text/x-shellscript; charset=utf-8", script)
                    responseSummary = "Served test.sh v$CLI_VERSION"
                }

                path == "/python.py" -> {
                    val script = TermuxCliScriptGenerator.generateTermuxPythonScript(currentPort)
                    sendStringResponse(output, 200, "text/x-python; charset=utf-8", script)
                    responseSummary = "Served python.py v$CLI_VERSION"
                }

                path == "/bughunt" || path == "/bughunt.txt" -> {
                    val query = queryParams["q"] ?: ""
                    val letter = queryParams["letter"]?.firstOrNull()?.uppercaseChar()
                    val target = queryParams["target"] ?: "example.com"
                    val filtered = BugHuntCommandsRepository.filterCommands(query, "All", letter)
                    val text = buildString {
                        appendLine("=================================================================")
                        appendLine("  🎯 A to Z Bug Hunting & Web Recon Cheatsheet (Total: ${filtered.size})")
                        appendLine("  Target: $target")
                        appendLine("=================================================================")
                        filtered.forEach { cmd ->
                            appendLine("[${cmd.letter}] ${cmd.tool} (${cmd.category})")
                            appendLine("  Desc:  ${cmd.description}")
                            appendLine("  Hindi: ${cmd.hindiDesc}")
                            appendLine("  Run:   ${cmd.render(target)}")
                            appendLine("")
                        }
                    }
                    sendStringResponse(output, 200, "text/plain; charset=utf-8", text)
                    responseSummary = "Served ${filtered.size} bug hunting commands"
                }

                path == "/bughunt.json" -> {
                    val query = queryParams["q"] ?: ""
                    val letter = queryParams["letter"]?.firstOrNull()?.uppercaseChar()
                    val target = queryParams["target"] ?: "example.com"
                    val filtered = BugHuntCommandsRepository.filterCommands(query, "All", letter)
                    val arr = JSONArray()
                    filtered.forEach { cmd ->
                        arr.put(JSONObject().apply {
                            put("letter", cmd.letter.toString())
                            put("tool", cmd.tool)
                            put("category", cmd.category)
                            put("description", cmd.description)
                            put("hindiDesc", cmd.hindiDesc)
                            put("command", cmd.render(target))
                            put("isTbrowserNative", cmd.isTbrowserNative)
                        })
                    }
                    val resp = JSONObject().apply {
                        put("status", "ok")
                        put("target", target)
                        put("count", filtered.size)
                        put("commands", arr)
                    }
                    sendJsonResponse(output, 200, resp.toString())
                    responseSummary = "Served ${filtered.size} bug hunting commands (JSON)"
                }

                path == "/structure" || path == "/structure.txt" || path == "/structure.json" ||
                path == "/headless/structure" || path == "/headless/structure.txt" || path == "/headless/structure.json" -> {
                    val requestedUrl = queryParams["url"]
                        ?: extractJsonField(payload, "url")
                    val format = queryParams["format"] ?: if (path.endsWith(".json")) "json" else "tree"
                    val isHeadless = path.startsWith("/headless") || queryParams["headless"]?.toBooleanStrictOrNull() == true
                    val targetController = getTargetController(isHeadless)

                    if (!requestedUrl.isNullOrBlank()) {
                        targetController.openUrl(requestedUrl, waitForLoad = true)
                    }

                    val extractionJs = WebsiteStructureExtractor.buildExtractionJs()
                    val rawResult = targetController.executeJs(extractionJs)
                    val result = WebsiteStructureExtractor.parseAndBuildTree(rawResult)

                    try {
                        val renderedHtml = targetController.getPageSource()
                        SiteVirtualFsManager.buildSnapshot(
                            targetUrl = result.targetUrl,
                            host = result.host,
                            title = result.title,
                            renderedHtml = renderedHtml,
                            files = result.files,
                            externalFiles = result.externalFiles
                        )
                    } catch (_: Exception) {}

                    when (format.lowercase()) {
                        "json" -> {
                            val resp = JSONObject().apply {
                                put("status", "ok")
                                put("targetUrl", result.targetUrl)
                                put("host", result.host)
                                put("title", result.title)
                                put("totalFiles", result.totalFiles)
                                put("totalExternal", result.totalExternal)
                                put("breakdown", JSONObject(result.categoriesSummary as Map<*, *>))
                                put("asciiTree", result.asciiTree)
                                val filesArr = JSONArray()
                                result.files.forEach { f ->
                                    filesArr.put(JSONObject().apply {
                                        put("pathname", f.pathname)
                                        put("filename", f.filename)
                                        put("category", f.category)
                                        put("extension", f.extension)
                                        put("url", f.url)
                                    })
                                }
                                put("files", filesArr)
                            }
                            sendJsonResponse(output, 200, resp.toString(2))
                            responseSummary = "Site Structure JSON (${result.totalFiles} files)"
                        }
                        "flat" -> {
                            val flatList = result.files.joinToString("\n") { it.pathname }
                            sendStringResponse(output, 200, "text/plain; charset=utf-8", flatList)
                            responseSummary = "Site Structure Flat (${result.totalFiles} paths)"
                        }
                        else -> {
                            sendStringResponse(output, 200, "text/plain; charset=utf-8", result.asciiTree)
                            responseSummary = "Site Structure Tree (${result.totalFiles} files)"
                        }
                    }
                }

                InterceptRouteHandler.canHandle(path) -> {
                    val reply = InterceptRouteHandler.handle(method, path, queryParams, payload)
                    sendStringResponse(output, reply.statusCode, reply.contentType, reply.body)
                    responseStatusCode = reply.statusCode
                    responseSummary = reply.summary
                    isSuccess = reply.isSuccess
                }

                SecurityToolsRouteHandler.isZipExportPath(path) -> {
                    val isHeadlessReq = path.startsWith("/headless") ||
                        queryParams["headless"]?.toBooleanStrictOrNull() == true
                    val target = getTargetController(isHeadlessReq)
                    val reply = SecurityToolsRouteHandler.handleZipExport(target, queryParams, payload)
                    sendBytesResponse(output, reply.statusCode, reply.contentType, reply.bytes, reply.extraHeaders)
                    responseStatusCode = reply.statusCode
                    responseSummary = reply.summary
                    isSuccess = reply.isSuccess
                }

                SecurityToolsRouteHandler.canHandleText(path) -> {
                    val isHeadlessReq = path.startsWith("/headless") ||
                        queryParams["headless"]?.toBooleanStrictOrNull() == true
                    val target = getTargetController(isHeadlessReq)
                    val reply = SecurityToolsRouteHandler.handleTextRoute(target, path, queryParams, payload)
                    sendStringResponse(output, reply.statusCode, reply.contentType, reply.body)
                    responseStatusCode = reply.statusCode
                    responseSummary = reply.summary
                    isSuccess = reply.isSuccess
                }

                SiteFsRouteHandler.isBinaryRoute(path) -> {
                    val isHeadlessReq = path.startsWith("/headless") ||
                        queryParams["headless"]?.toBooleanStrictOrNull() == true
                    val target = getTargetController(isHeadlessReq)
                    val reply = SiteFsRouteHandler.handleBinaryRoute(target, path, queryParams, payload)
                    sendBytesResponse(output, reply.statusCode, reply.contentType, reply.bytes, reply.extraHeaders)
                    responseStatusCode = reply.statusCode
                    responseSummary = reply.summary
                    isSuccess = reply.isSuccess
                }

                SiteFsRouteHandler.canHandleText(path) -> {
                    val isHeadlessReq = path.startsWith("/headless") ||
                        queryParams["headless"]?.toBooleanStrictOrNull() == true
                    val target = getTargetController(isHeadlessReq)
                    val reply = SiteFsRouteHandler.handleTextRoute(target, path, queryParams, payload)
                    sendStringResponse(output, reply.statusCode, reply.contentType, reply.body)
                    responseStatusCode = reply.statusCode
                    responseSummary = reply.summary
                    isSuccess = reply.isSuccess
                }

                ProToolsRouteHandler.canHandle(path) -> {
                    val isHeadlessReq = path.startsWith("/headless") ||
                        queryParams["headless"]?.toBooleanStrictOrNull() == true
                    val target = getTargetController(isHeadlessReq)
                    val reply = ProToolsRouteHandler.handle(
                        controller = target,
                        path = path,
                        queryParams = queryParams,
                        payload = payload,
                        cliVersion = CLI_VERSION,
                        port = currentPort
                    )
                    sendStringResponse(output, reply.statusCode, reply.contentType, reply.body)
                    responseStatusCode = reply.statusCode
                    responseSummary = reply.summary
                    isSuccess = reply.isSuccess
                }

                UltraToolsRouteHandler.canHandle(path) -> {
                    val isHeadlessReq = path.startsWith("/headless") ||
                        queryParams["headless"]?.toBooleanStrictOrNull() == true
                    val target = getTargetController(isHeadlessReq)
                    val reply = UltraToolsRouteHandler.handle(
                        controller = target,
                        path = path,
                        queryParams = queryParams,
                        payload = payload
                    )
                    sendStringResponse(output, reply.statusCode, reply.contentType, reply.body)
                    responseStatusCode = reply.statusCode
                    responseSummary = reply.summary
                    isSuccess = reply.isSuccess
                }

                DnsServerRouteHandler.isBinaryRoute(path, method, queryParams) -> {
                    val reply = DnsServerRouteHandler.handleBinaryRoute(path, method, queryParams, payloadBytes)
                    sendBytesResponse(output, reply.statusCode, reply.contentType, reply.bytes, reply.extraHeaders)
                    responseStatusCode = reply.statusCode
                    responseSummary = reply.summary
                    isSuccess = reply.isSuccess
                }

                DnsServerRouteHandler.canHandleText(path) -> {
                    val reply = DnsServerRouteHandler.handleTextRoute(path, queryParams)
                    sendStringResponse(output, reply.statusCode, reply.contentType, reply.body)
                    responseStatusCode = reply.statusCode
                    responseSummary = reply.summary
                    isSuccess = reply.isSuccess
                }

                RootToolsRouteHandler.canHandle(path) -> {
                    val reply = RootToolsRouteHandler.handle(path, queryParams, payload)
                    sendStringResponse(output, reply.statusCode, reply.contentType, reply.body)
                    responseStatusCode = reply.statusCode
                    responseSummary = reply.summary
                    isSuccess = reply.isSuccess
                }

                NetHunterRouteHandler.canHandle(path) -> {
                    val reply = NetHunterRouteHandler.handle(
                        path = path,
                        queryParams = queryParams,
                        payload = payload,
                        serverPort = currentPort,
                        cookieExporter = { reqUrl ->
                            val target = getTargetController(false)
                            val targetUrl = reqUrl
                                ?: (target.getBrowserState()["url"] as? String)?.takeIf { it.startsWith("http") }
                                ?: "https://www.google.com"
                            val rawCookies = target.getCookies(targetUrl)
                            targetUrl to com.example.util.CookieFormatter.toNetscapeFormat(targetUrl, rawCookies)
                        }
                    )
                    sendStringResponse(output, reply.statusCode, reply.contentType, reply.body)
                    responseStatusCode = reply.statusCode
                    responseSummary = reply.summary
                    isSuccess = reply.isSuccess
                }

                AgentRouteHandler.canHandle(path) -> {
                    val combinedGeminiKeys = listOfNotNull(geminiApiKeysHeader, geminiApiKeyHeader)
                        .filter { it.isNotBlank() }
                        .joinToString(",")
                        .ifBlank { null }
                    val reply = AgentRouteHandler.handle(
                        path = path,
                        queryParams = queryParams,
                        payload = payload,
                        headerApiKey = null,
                        headerGeminiKey = combinedGeminiKeys,
                        headerProvider = agentProviderHeader
                    )
                    sendStringResponse(output, reply.statusCode, reply.contentType, reply.body)
                    responseStatusCode = reply.statusCode
                    responseSummary = reply.summary
                    isSuccess = reply.isSuccess
                }

                path == "/help" -> {
                    val help = generateHelpJson(currentPort)
                    sendJsonResponse(output, 200, help)
                    responseSummary = "API Help"
                }

                else -> {
                    val resp = JSONObject().apply {
                        put("status", "error")
                        put("message", "Endpoint not found: $path")
                        put("help", "/help")
                    }
                    sendJsonResponse(output, 404, resp.toString())
                    responseStatusCode = 404
                    responseSummary = "404 Not Found ($path)"
                    isSuccess = false
                }
            }
            }
        } catch (e: Throwable) {
            Log.e("TermuxHttpServer", "Error processing request", e)
            responseStatusCode = 500
            responseSummary = "Error: ${e.message}"
            isSuccess = false
            try {
                val errJson = JSONObject().apply {
                    put("status", "error")
                    put("message", e.message ?: "Internal server error")
                }.toString()
                sendJsonResponse(socket.getOutputStream(), 500, errJson)
            } catch (_: Exception) {}
        } finally {
            val duration = System.currentTimeMillis() - startTime
            val clientIp = try { socket.inetAddress?.hostAddress } catch (_: Exception) { null }
            val logItem = CommandLogger.record(
                method = method,
                endpoint = path,
                payload = payload,
                statusCode = responseStatusCode,
                responseSummary = responseSummary,
                durationMs = duration,
                isSuccess = isSuccess,
                clientIp = clientIp,
                errorMessage = if (!isSuccess) responseSummary else null
            )
            onLog(logItem)
            try {
                activeOutFmt.remove()
                socket.close()
            } catch (_: Exception) {}
        }
    }

    private fun parseQueryParams(queryString: String): Map<String, String> {
        if (queryString.isEmpty()) return emptyMap()
        val result = mutableMapOf<String, String>()
        for (param in queryString.split("&")) {
            val pair = param.split("=", limit = 2)
            if (pair.isNotEmpty()) {
                val key = URLDecoder.decode(pair[0], "UTF-8")
                val value = if (pair.size > 1) URLDecoder.decode(pair[1], "UTF-8") else ""
                result[key] = value
            }
        }
        return result
    }

    private fun extractJsonField(jsonStr: String?, field: String): String? {
        if (jsonStr.isNullOrBlank()) return null
        return try {
            val obj = JSONObject(jsonStr)
            if (obj.has(field)) obj.getString(field) else null
        } catch (_: Exception) {
            null
        }
    }

    private fun extractJsonInt(jsonStr: String?, field: String): Int? {
        if (jsonStr.isNullOrBlank()) return null
        return try {
            val obj = JSONObject(jsonStr)
            if (obj.has(field)) obj.getInt(field) else null
        } catch (_: Exception) {
            null
        }
    }

    private fun sendJsonResponse(out: OutputStream, code: Int, json: String) {
        val fmt = activeOutFmt.get()
        val (finalCt, finalBody) = OutputFormatTransformer.transform("application/json; charset=utf-8", json, fmt)
        val bytes = finalBody.toByteArray(Charsets.UTF_8)
        val header = "HTTP/1.1 $code ${getStatusMessage(code)}\r\n" +
            "Content-Type: $finalCt\r\n" +
            "Content-Length: ${bytes.size}\r\n" +
            "Access-Control-Allow-Origin: *\r\n" +
            "Access-Control-Allow-Methods: GET, POST, DELETE, OPTIONS\r\n" +
            "Access-Control-Allow-Headers: Content-Type, Authorization\r\n" +
            "Connection: close\r\n\r\n"
        out.write(header.toByteArray(Charsets.UTF_8))
        out.write(bytes)
        out.flush()
    }

    private fun sendStringResponse(out: OutputStream, code: Int, contentType: String, content: String) {
        val fmt = activeOutFmt.get()
        val isScriptRoute = contentType.contains("shellscript") || contentType.contains("python")
        val (finalCt, finalBody) = if (isScriptRoute) {
            contentType to content
        } else {
            OutputFormatTransformer.transform(contentType, content, fmt)
        }
        val bytes = finalBody.toByteArray(Charsets.UTF_8)
        val header = "HTTP/1.1 $code ${getStatusMessage(code)}\r\n" +
            "Content-Type: $finalCt\r\n" +
            "Content-Length: ${bytes.size}\r\n" +
            "Access-Control-Allow-Origin: *\r\n" +
            "Connection: close\r\n\r\n"
        out.write(header.toByteArray(Charsets.UTF_8))
        out.write(bytes)
        out.flush()
    }

    private fun sendBytesResponse(
        out: OutputStream,
        code: Int,
        contentType: String,
        bytes: ByteArray,
        extraHeaders: Map<String, String> = emptyMap()
    ) {
        val extra = buildString {
            extraHeaders.forEach { (k, v) -> append("$k: $v\r\n") }
        }
        val header = "HTTP/1.1 $code ${getStatusMessage(code)}\r\n" +
            "Content-Type: $contentType\r\n" +
            "Content-Length: ${bytes.size}\r\n" +
            "Access-Control-Allow-Origin: *\r\n" +
            extra +
            "Connection: close\r\n\r\n"
        out.write(header.toByteArray(Charsets.UTF_8))
        out.write(bytes)
        out.flush()
    }

    private fun sendCorsResponse(out: OutputStream, code: Int, msg: String) {
        val header = "HTTP/1.1 $code $msg\r\n" +
            "Access-Control-Allow-Origin: *\r\n" +
            "Access-Control-Allow-Methods: GET, POST, DELETE, OPTIONS\r\n" +
            "Access-Control-Allow-Headers: Content-Type, Authorization\r\n" +
            "Content-Length: 0\r\n" +
            "Connection: close\r\n\r\n"
        out.write(header.toByteArray(Charsets.UTF_8))
        out.flush()
    }

    private fun getStatusMessage(code: Int): String = when (code) {
        200 -> "OK"
        204 -> "No Content"
        304 -> "Not Modified"
        400 -> "Bad Request"
        404 -> "Not Found"
        408 -> "Request Timeout"
        500 -> "Internal Server Error"
        502 -> "Bad Gateway"
        else -> "OK"
    }

    private fun getWifiIpAddress(): String? {
        try {
            val interfaces = NetworkInterface.getNetworkInterfaces()
            while (interfaces.hasMoreElements()) {
                val iface = interfaces.nextElement()
                if (iface.isLoopback || !iface.isUp) continue
                val addresses = iface.inetAddresses
                while (addresses.hasMoreElements()) {
                    val addr = addresses.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        return addr.hostAddress
                    }
                }
            }
        } catch (_: Exception) {}
        return null
    }

    companion object {
        const val CLI_VERSION = TermuxCliScriptGenerator.CLI_VERSION

        private val CORE_ROUTES = setOf(
            "/", "/status", "/headless/status", "/version", "/help",
            "/open", "/headless/open",
            "/eval", "/js", "/headless/eval", "/headless/js",
            "/source", "/html", "/headless/source", "/headless/html",
            "/text", "/headless/text",
            "/click", "/headless/click",
            "/type", "/fill", "/headless/type", "/headless/fill",
            "/element", "/dom/element", "/headless/element", "/headless/dom/element",
            "/elements", "/dom/elements", "/headless/elements", "/headless/dom/elements",
            "/dom", "/dom/summary", "/headless/dom", "/headless/dom/summary",
            "/scroll", "/headless/scroll",
            "/back", "/headless/back",
            "/forward", "/headless/forward",
            "/reload", "/headless/reload",
            "/stop", "/headless/stop",
            "/bypass", "/captcha", "/headless/bypass",
            "/adblock",
            "/fastmode", "/fast-mode", "/speed",
            "/headless/fast", "/headless/fastmode", "/headless/fast-mode", "/headless/speed",
            "/logs", "/logs/clear",
            "/overlay", "/hud",
            "/screenshot", "/screenshot.png", "/headless/screenshot",
            "/tabs", "/tabs/new", "/tabs/switch", "/tabs/close",
            "/cookies", "/cookies/list", "/cookies.txt",
            "/headless/cookies", "/headless/cookies/list", "/headless/cookies.txt",
            "/cookies/set", "/cookies/add", "/cookies/clear", "/headless/cookies/clear",
            "/desktop",
            "/cli.sh", "/install.sh", "/test.sh", "/python.py",
            "/pkg", "/pkg/", "/pkg/index.json", "/pkg/${TermuxPkgGenerator.PUBLIC_INDEX_FILE}", "/${TermuxPkgGenerator.PUBLIC_INDEX_FILE}",
            "/pkg/${TermuxPkgGenerator.CLI_PKG_FILE}",
            "/pkg/${TermuxPkgGenerator.DOCS_PKG_FILE}",
            "/pkg/install.sh", "/pkg/${TermuxPkgGenerator.INSTALL_SCRIPT_FILE}",
            "/bughunt", "/bughunt.txt", "/bughunt.json",
            "/structure", "/structure.txt", "/structure.json",
            "/headless/structure", "/headless/structure.txt", "/headless/structure.json"
        )

        fun isRouteSupported(path: String): Boolean {
            return path in CORE_ROUTES ||
                InterceptRouteHandler.canHandle(path) ||
                SecurityToolsRouteHandler.isZipExportPath(path) ||
                SecurityToolsRouteHandler.canHandleText(path) ||
                SiteFsRouteHandler.isBinaryRoute(path) ||
                SiteFsRouteHandler.canHandleText(path) ||
                ProToolsRouteHandler.canHandle(path) ||
                UltraToolsRouteHandler.canHandle(path) ||
                DnsServerRouteHandler.isSupportedPath(path) ||
                RootToolsRouteHandler.canHandle(path) ||
                NetHunterRouteHandler.canHandle(path) ||
                AgentRouteHandler.canHandle(path)
        }
    }

    private fun generateHelpJson(port: Int): String {
        return JSONObject().apply {
            put("name", "Termux Browser API")
            put("version", CLI_VERSION)
            put("port", port)
            put("endpoints", JSONArray().apply {
                put(JSONObject().apply { put("path", "/status"); put("method", "GET"); put("desc", "Browser status & tabs") })
                put(JSONObject().apply { put("path", "/version"); put("method", "GET"); put("desc", "CLI version & feature flags") })
                put(JSONObject().apply { put("path", "/doctor"); put("method", "GET"); put("desc", "Full Termux Browser diagnostics report") })
                put(JSONObject().apply { put("path", "/open"); put("method", "POST/GET"); put("desc", "Open URL or query ?url=...") })
                put(JSONObject().apply { put("path", "/eval"); put("method", "POST"); put("desc", "Execute JavaScript") })
                put(JSONObject().apply { put("path", "/eval/async"); put("method", "POST"); put("desc", "Execute async JS/Promises & await resolved result") })
                put(JSONObject().apply { put("path", "/browser-req"); put("method", "POST"); put("desc", "Execute window.fetch() inside browser context") })
                put(JSONObject().apply { put("path", "/source"); put("method", "GET"); put("desc", "HTML outerHTML of current page") })
                put(JSONObject().apply { put("path", "/text"); put("method", "GET"); put("desc", "Text content of current page") })
                put(JSONObject().apply { put("path", "/click"); put("method", "POST"); put("desc", "Click CSS selector") })
                put(JSONObject().apply { put("path", "/type"); put("method", "POST"); put("desc", "Type text into selector") })
                put(JSONObject().apply { put("path", "/select"); put("method", "POST"); put("desc", "Select dropdown option; also /hover, /press, /submit, /scroll-to, /highlight, /inject-css") })
                put(JSONObject().apply { put("path", "/wait"); put("method", "GET/POST"); put("desc", "Wait for CSS selector, text (/wait/text), or URL (/wait/url)") })
                put(JSONObject().apply { put("path", "/dom"); put("method", "GET/POST"); put("desc", "Structured DOM summary or node via ?selector=...") })
                put(JSONObject().apply { put("path", "/element"); put("method", "GET/POST"); put("desc", "Element attributes, text, HTML & bounding box") })
                put(JSONObject().apply { put("path", "/elements"); put("method", "GET/POST"); put("desc", "Elements matching CSS selector") })
                put(JSONObject().apply { put("path", "/scroll"); put("method", "POST"); put("desc", "Scroll page by direction or pixels") })
                put(JSONObject().apply { put("path", "/screenshot"); put("method", "GET"); put("desc", "Download PNG screenshot") })
                put(JSONObject().apply { put("path", "/headless/open"); put("method", "POST"); put("desc", "Background headless page load (+ /headless/... variants)") })
                put(JSONObject().apply { put("path", "/headless/fastmode"); put("method", "POST"); put("desc", "Toggle background headless fast mode") })
                put(JSONObject().apply { put("path", "/cookies"); put("method", "GET/POST/DELETE"); put("desc", "List, add, or clear cookies") })
                put(JSONObject().apply { put("path", "/cookies.txt"); put("method", "GET"); put("desc", "Export Netscape cookies.txt") })
                put(JSONObject().apply { put("path", "/session/save"); put("method", "GET/POST"); put("desc", "Save named cookies + storage session profile") })
                put(JSONObject().apply { put("path", "/session/load"); put("method", "GET/POST"); put("desc", "Restore saved session profile & reload") })
                put(JSONObject().apply { put("path", "/session/list"); put("method", "GET"); put("desc", "List saved session profiles") })
                put(JSONObject().apply { put("path", "/session/delete"); put("method", "GET/POST"); put("desc", "Delete saved session profile") })
                put(JSONObject().apply { put("path", "/extract/links"); put("method", "GET"); put("desc", "Extract internal/external links") })
                put(JSONObject().apply { put("path", "/extract/images"); put("method", "GET"); put("desc", "Extract page images & dimensions") })
                put(JSONObject().apply { put("path", "/extract/forms"); put("method", "GET"); put("desc", "Extract forms & input fields") })
                put(JSONObject().apply { put("path", "/extract/meta"); put("method", "GET"); put("desc", "Extract SEO, OpenGraph & JSON-LD metadata") })
                put(JSONObject().apply { put("path", "/extract/tables"); put("method", "GET"); put("desc", "Extract HTML tables as text, JSON or CSV") })
                put(JSONObject().apply { put("path", "/extract/contacts"); put("method", "GET"); put("desc", "Extract emails, phones & social links") })
                put(JSONObject().apply { put("path", "/extract/perf"); put("method", "GET"); put("desc", "Navigation Timing, TTFB & slowest assets") })
                put(JSONObject().apply { put("path", "/console/on"); put("method", "GET/POST"); put("desc", "Hook browser console.log/warn/error (+ /list, /clear)") })
                put(JSONObject().apply { put("path", "/domwatch/on"); put("method", "GET/POST"); put("desc", "Attach MutationObserver (+ /events, /clear)") })
                put(JSONObject().apply { put("path", "/wswatch/on"); put("method", "GET/POST"); put("desc", "Attach WebSocket monitor (+ /events, /clear)") })
                put(JSONObject().apply { put("path", "/net/dns"); put("method", "GET"); put("desc", "DNS lookup (+ /net/ping, /net/redirect, /net/rdap, /net/robots, /net/diff)") })
                put(JSONObject().apply { put("path", "/util/codec"); put("method", "GET/POST"); put("desc", "Base64, URL, Hex, SHA-256/SHA-1/MD5 & JWT decoder") })
                put(JSONObject().apply { put("path", "/fs/load"); put("method", "GET"); put("desc", "Live Virtual Site Filesystem (/fs/ls, stat, cat, grep, raw, tree, find, download)") })
                put(JSONObject().apply { put("path", "/structure"); put("method", "GET/POST"); put("desc", "Extract full site directory & file tree") })
                put(JSONObject().apply { put("path", "/export/zip"); put("method", "GET"); put("desc", "Export full website source code + assets ZIP") })
                put(JSONObject().apply { put("path", "/audit"); put("method", "GET"); put("desc", "Security headers, SSL/TLS, tech stack, storage, JWT & endpoints") })
                put(JSONObject().apply { put("path", "/subdomains"); put("method", "GET"); put("desc", "Passive Subdomain Finder (CT crt.sh + OSINT + DNS + /live + /takeover)") })
                put(JSONObject().apply { put("path", "/sec/report"); put("method", "GET"); put("desc", "Defensive Website Security Assessment Suite (/dns-mail, /waf, /wayback, /hsts, /clickjack, /sri, /form-audit, /secret-scan)") })
                put(JSONObject().apply { put("path", "/dns-query"); put("method", "GET/POST"); put("desc", "Local RFC 8484 Wire & JSON DNS-over-HTTPS (DoH) endpoint") })
                put(JSONObject().apply { put("path", "/dns-server/start"); put("method", "GET"); put("desc", "Local UDP DNS Server (:5353) start/stop/status/record/block/logs/test") })
                put(JSONObject().apply { put("path", "/dns-server/vercel/zip"); put("method", "GET"); put("desc", "Export ready-to-deploy Vercel Live DoH Server project (.zip)") })
                put(JSONObject().apply { put("path", "/root/status"); put("method", "GET"); put("desc", "Rooted device admin & diagnostics (/root/sysinfo, /netstat, /iptables, /dns-redirect, /hosts, /logcat, /dmesg, /exec)") })
                put(JSONObject().apply { put("path", "/nh/status"); put("method", "GET"); put("desc", "Kali NetHunter Chroot Ultra Suite (27 endpoints: /nh/boot, /mount, /umount, /install-cli, /dns-sync, /sysinfo, /ps, /ports, /users, /env, /tools, /update, /install, /apt-search, /apt-remove, /apt-clean, /repos, /service, /kex, /ssh, /venv, /share, /sync-cookies, /backup, /set-path, /exec)") })
                put(JSONObject().apply { put("path", "/agent/chat"); put("method", "POST"); put("desc", "Gemini-only AI Browser Agent with multi-key rotation & persistent tmp history (/agent/status, /history, /sessions, /clear, /command)") })
                put(JSONObject().apply { put("path", "/intercept/on"); put("method", "POST"); put("desc", "Live response interceptor, auto-rewrite rules, traffic history & repeater") })
                put(JSONObject().apply { put("path", "/bughunt"); put("method", "GET"); put("desc", "A-Z Web Recon & Security Cheatsheet") })
                put(JSONObject().apply { put("path", "/cli.sh"); put("method", "GET"); put("desc", "Termux bash CLI installer (v$CLI_VERSION)") })
                put(JSONObject().apply { put("path", "/test.sh"); put("method", "GET"); put("desc", "Automated 30-step diagnostics test suite") })
                put(JSONObject().apply { put("path", "/python.py"); put("method", "GET"); put("desc", "Python automation SDK (v$CLI_VERSION)") })
            })
        }.toString(2)
    }
}
