package com.example.util

import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.webkit.ProxyConfig
import androidx.webkit.ProxyController
import androidx.webkit.WebViewFeature
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ProxySelector
import java.net.Socket
import java.net.SocketAddress
import java.net.URI
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit

/**
 * Manages live HTTP/HTTPS proxy routing from Termux Browser (UI WebView, Headless WebView,
 * and OkHttp tools) into ProjectDiscovery Proxify + Tinyproxy running inside Kali NetHunter Chroot
 * (or locally on 127.0.0.1:8080), including per-website target domain scoping (WebView Reverse Bypass),
 * per-domain capture folders, keyword search across captured req/resp dumps, and archive export.
 */
object ProxifyBridgeManager {

    private const val TAG = "ProxifyBridge"

    const val DEFAULT_HOST = "127.0.0.1"
    const val DEFAULT_PORT = 8080
    const val DEFAULT_HTTP_ADDR = "127.0.0.1:8080"
    const val DEFAULT_UPSTREAM = "http://127.0.0.1:8888"
    const val DEFAULT_LOG_DIR = "/root/proxify_logs"
    const val DEFAULT_LIVE_LOG = "/root/proxify_live.log"

    data class ProxifyState(
        val isBrowserRouted: Boolean = false,
        val proxyHost: String = DEFAULT_HOST,
        val proxyPort: Int = DEFAULT_PORT,
        val upstreamUrl: String = DEFAULT_UPSTREAM,
        val logDir: String = DEFAULT_LOG_DIR,
        val targetDomain: String = "",
        val reverseBypassActive: Boolean = false,
        val lastMessage: String = "Direct internet (Proxify routing OFF)"
    ) {
        val proxyAddress: String get() = "$proxyHost:$proxyPort"
        val scopeLabel: String get() = if (targetDomain.isBlank()) "ALL websites" else "$targetDomain (+ *.$targetDomain)"
    }

    data class ProxifyStatusReport(
        val state: ProxifyState,
        val proxifyPortOpen: Boolean,
        val tinyproxyPortOpen: Boolean,
        val proxifyPid: String,
        val tinyproxyPid: String,
        val savedRequestCount: Int,
        val logDirSize: String,
        val recentLiveLines: String,
        val formattedText: String,
        val jsonOutput: String
    )

    fun interface WebViewProxyApplier {
        fun apply(enabled: Boolean, host: String, port: Int, targetDomain: String): Triple<Boolean, Boolean, String>
    }

    fun interface TcpProbe {
        fun isPortOpen(host: String, port: Int, timeoutMs: Int): Boolean
    }

    private val _state = MutableStateFlow(ProxifyState())
    val state: StateFlow<ProxifyState> = _state.asStateFlow()

    @Volatile
    var webViewProxyApplier: WebViewProxyApplier = WebViewProxyApplier { enabled, host, port, targetDomain ->
        applyAndroidWebViewProxyOverride(enabled, host, port, targetDomain)
    }

    @Volatile
    var tcpProbe: TcpProbe = TcpProbe { host, port, timeoutMs ->
        try {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(host, port), timeoutMs)
                true
            }
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Dynamic OkHttp ProxySelector so intercepted/repeater HTTP traffic also flows through
     * Proxify when browser routing is active, honoring targetDomain scope and always bypassing loopback.
     */
    val okHttpProxySelector: ProxySelector = object : ProxySelector() {
        override fun select(uri: URI?): List<Proxy> {
            val st = _state.value
            if (!st.isBrowserRouted) return listOf(Proxy.NO_PROXY)
            val targetHost = uri?.host?.lowercase().orEmpty()
            if (targetHost.isEmpty() || targetHost == "127.0.0.1" || targetHost == "localhost" || targetHost == "::1") {
                return listOf(Proxy.NO_PROXY)
            }
            if (st.targetDomain.isNotBlank() && !matchesTargetDomain(targetHost, st.targetDomain)) {
                return listOf(Proxy.NO_PROXY)
            }
            return listOf(Proxy(Proxy.Type.HTTP, InetSocketAddress(st.proxyHost, st.proxyPort)))
        }

        override fun connectFailed(uri: URI?, sa: SocketAddress?, ioe: IOException?) {
            Log.w(TAG, "Proxify proxy connection failed for $uri via $sa: ${ioe?.message}")
        }
    }

    fun isBrowserProxyActive(): Boolean = _state.value.isBrowserRouted

    // --- Strict Input Validators & Domain Normalization ---

    fun normalizeTargetDomain(raw: String?): String? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty() ||
            trimmed.equals("all", ignoreCase = true) ||
            trimmed.equals("*", ignoreCase = true) ||
            trimmed.equals("none", ignoreCase = true) ||
            trimmed.equals("clear", ignoreCase = true)
        ) {
            return ""
        }
        val stripped = trimmed
            .removePrefix("https://")
            .removePrefix("http://")
            .substringBefore("/")
            .substringBefore("?")
            .substringBefore("#")
            .substringBefore(":")
            .removePrefix("*.")
            .removePrefix(".")
            .lowercase()
        if (stripped.isEmpty() || stripped.length > 253) return null
        if (!Regex("^[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?(\\.[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?)*$").matches(stripped)) {
            return null
        }
        return stripped
    }

    fun matchesTargetDomain(host: String?, targetDomain: String): Boolean {
        if (targetDomain.isBlank()) return true
        val h = host?.trim()?.lowercase()?.substringBefore(":") ?: return false
        val t = targetDomain.trim().lowercase()
        return h == t || h.endsWith(".$t")
    }

    fun resolveScopedLogDir(baseLogDir: String, targetDomain: String): String {
        val base = baseLogDir.trim().trimEnd('/').ifBlank { DEFAULT_LOG_DIR }
        if (targetDomain.isBlank()) return base
        val suffix = "/$targetDomain"
        return if (base.endsWith(suffix, ignoreCase = true)) base else "$base$suffix"
    }

    fun parseHostPort(raw: String?): Pair<String, Int>? {
        val clean = raw?.trim()
            ?.removePrefix("http://")
            ?.removePrefix("https://")
            ?.substringBefore("/")
            .orEmpty()
        if (clean.isEmpty()) return DEFAULT_HOST to DEFAULT_PORT
        val idx = clean.lastIndexOf(':')
        if (idx <= 0 || idx >= clean.length - 1) return null
        val host = clean.substring(0, idx)
        val port = clean.substring(idx + 1).toIntOrNull() ?: return null
        if (port !in 1..65535) return null
        if (!Regex("^[A-Za-z0-9.-]+$").matches(host)) return null
        return host to port
    }

    fun isValidUpstreamUrl(raw: String): Boolean {
        if (raw.isBlank() || raw.equals("none", ignoreCase = true) || raw.equals("direct", ignoreCase = true)) {
            return true
        }
        return Regex("^(http|https|socks5)://[A-Za-z0-9._:@-]+(:[0-9]{1,5})?/?$").matches(raw.trim())
    }

    fun isValidLogDir(dir: String): Boolean {
        val d = dir.trim()
        if (!d.startsWith("/") || d.contains("..") || d.length > 180) return false
        return Regex("^/[A-Za-z0-9._/-]+$").matches(d)
    }

    fun isSafeClearDir(dir: String): Boolean {
        val d = dir.trim().trimEnd('/')
        if (!isValidLogDir(d)) return false
        val allowedPrefixes = listOf("/root/", "/tmp/", "/var/log/", "/sdcard/")
        return allowedPrefixes.any { d.startsWith(it) && d.length > it.length + 1 }
    }

    fun isValidSavedFileName(name: String): Boolean {
        val f = name.trim()
        if (f.isEmpty() || f.length > 180 || f.contains("..") || f.startsWith("/")) return false
        return Regex("^[A-Za-z0-9._/:-]+$").matches(f)
    }

    // --- Android WebView ProxyController Routing (with Reverse-Bypass Domain Scoping!) ---

    fun enableBrowserProxy(
        host: String = _state.value.proxyHost,
        port: Int = _state.value.proxyPort,
        upstreamUrl: String = _state.value.upstreamUrl,
        logDir: String = _state.value.logDir,
        targetDomain: String = _state.value.targetDomain
    ): Pair<Boolean, String> {
        val parsed = parseHostPort("$host:$port")
            ?: return false to "❌ Invalid proxy host:port '$host:$port'"
        val cleanDomain = normalizeTargetDomain(targetDomain)
            ?: return false to "❌ Invalid target domain: '$targetDomain' (example: example.com or all)"
        val (safeHost, safePort) = parsed
        val (ok, revBypass, detail) = webViewProxyApplier.apply(true, safeHost, safePort, cleanDomain)
        if (ok) {
            val scopeMsg = if (cleanDomain.isBlank()) "ALL traffic" else "ONLY $cleanDomain (+ *.$cleanDomain)"
            _state.value = ProxifyState(
                isBrowserRouted = true,
                proxyHost = safeHost,
                proxyPort = safePort,
                upstreamUrl = upstreamUrl,
                logDir = logDir,
                targetDomain = cleanDomain,
                reverseBypassActive = revBypass,
                lastMessage = "Routed ($scopeMsg) -> $safeHost:$safePort"
            )
            return true to "✅ tbrowser traffic ($scopeMsg) routed to $safeHost:$safePort ($detail)"
        }
        return false to "❌ Could not enable WebView proxy override: $detail"
    }

    fun setTargetDomainScope(
        rawDomain: String?,
        addrOverride: String? = null
    ): Pair<Boolean, String> {
        val cleanDomain = normalizeTargetDomain(rawDomain)
            ?: return false to "❌ Invalid domain/URL: '${rawDomain.orEmpty()}' (use e.g. example.com or all)"
        val cur = _state.value
        val parsed = if (!addrOverride.isNullOrBlank()) {
            parseHostPort(addrOverride) ?: return false to "❌ Invalid proxy address: '$addrOverride'"
        } else {
            cur.proxyHost to cur.proxyPort
        }
        val scopedDir = resolveScopedLogDir(DEFAULT_LOG_DIR, cleanDomain)
        return if (cur.isBrowserRouted || !addrOverride.isNullOrBlank()) {
            enableBrowserProxy(
                host = parsed.first,
                port = parsed.second,
                upstreamUrl = cur.upstreamUrl,
                logDir = scopedDir,
                targetDomain = cleanDomain
            )
        } else {
            _state.value = cur.copy(
                targetDomain = cleanDomain,
                logDir = scopedDir,
                lastMessage = if (cleanDomain.isBlank()) "Target scope cleared (ALL traffic)" else "Target scope set: $cleanDomain (turn Route ON to capture)"
            )
            true to "✅ Proxify target scope set to: ${if (cleanDomain.isBlank()) "ALL websites" else "$cleanDomain (+ *.$cleanDomain)"} | Save Dir: $scopedDir"
        }
    }

    fun disableBrowserProxy(): Pair<Boolean, String> {
        val cur = _state.value
        val (ok, _, detail) = webViewProxyApplier.apply(false, cur.proxyHost, cur.proxyPort, "")
        _state.value = cur.copy(
            isBrowserRouted = false,
            reverseBypassActive = false,
            lastMessage = "Direct internet (Proxify routing OFF)"
        )
        return if (ok) {
            true to "✅ tbrowser proxy routing disabled — back to direct internet ($detail)"
        } else {
            false to "⚠️ Proxy state reset to OFF ($detail)"
        }
    }

    private fun applyAndroidWebViewProxyOverride(
        enabled: Boolean,
        host: String,
        port: Int,
        targetDomain: String
    ): Triple<Boolean, Boolean, String> {
        return try {
            if (!WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)) {
                return Triple(false, false, "Android WebView PROXY_OVERRIDE feature not supported on this WebView version")
            }
            val mainHandler = Handler(Looper.getMainLooper())
            val mainExecutor = Executor { runnable ->
                if (Looper.myLooper() == Looper.getMainLooper()) {
                    runnable.run()
                } else {
                    mainHandler.post(runnable)
                }
            }
            val latch = CountDownLatch(1)
            var usedReverseBypass = false
            if (enabled) {
                val builder = ProxyConfig.Builder().addProxyRule("$host:$port")
                if (targetDomain.isNotBlank() &&
                    WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE_REVERSE_BYPASS)
                ) {
                    // Reverse bypass: ONLY targetDomain & *.targetDomain go through Proxify;
                    // all other websites and localhost/127.0.0.1 bypass Proxify completely!
                    builder
                        .addBypassRule(targetDomain)
                        .addBypassRule("*.$targetDomain")
                        .setReverseBypassEnabled(true)
                    usedReverseBypass = true
                } else {
                    builder
                        .addBypassRule("127.0.0.1")
                        .addBypassRule("localhost")
                        .addBypassRule("[::1]")
                        .addBypassRule("<local>")
                }
                val config = builder.build()
                mainHandler.post {
                    try {
                        ProxyController.getInstance().setProxyOverride(config, mainExecutor) {
                            latch.countDown()
                        }
                    } catch (e: Throwable) {
                        Log.e(TAG, "setProxyOverride threw", e)
                        latch.countDown()
                    }
                }
            } else {
                mainHandler.post {
                    try {
                        ProxyController.getInstance().clearProxyOverride(mainExecutor) {
                            latch.countDown()
                        }
                    } catch (e: Throwable) {
                        Log.e(TAG, "clearProxyOverride threw", e)
                        latch.countDown()
                    }
                }
            }
            val completed = latch.await(3, TimeUnit.SECONDS)
            val modeDesc = when {
                !enabled -> "WebView ProxyController cleared"
                usedReverseBypass -> "WebView Reverse-Bypass active (ONLY $targetDomain & *.$targetDomain proxied)"
                targetDomain.isNotBlank() -> "WebView ProxyController active (log-filtered for $targetDomain)"
                else -> "WebView ProxyController applied (bypass: 127.0.0.1, localhost)"
            }
            Triple(true, usedReverseBypass, if (completed) modeDesc else "$modeDesc (scheduled)")
        } catch (t: Throwable) {
            Log.e(TAG, "ProxyController failure", t)
            Triple(false, false, t.message ?: t.javaClass.simpleName)
        }
    }

    // --- Kali NetHunter Chroot Tinyproxy + Proxify Stack Management ---

    fun buildChrootStartScript(
        httpAddr: String,
        upstream: String,
        logDir: String,
        useTinyproxy: Boolean
    ): String {
        val qAddr = NetHunterChrootManager.shellSingleQuote(httpAddr)
        val qLogDir = NetHunterChrootManager.shellSingleQuote(logDir)
        val qLive = NetHunterChrootManager.shellSingleQuote(DEFAULT_LIVE_LOG)
        val upstreamFlag = if (upstream.isNotBlank() &&
            !upstream.equals("none", ignoreCase = true) &&
            !upstream.equals("direct", ignoreCase = true)
        ) {
            "-hp ${NetHunterChrootManager.shellSingleQuote(upstream)}"
        } else {
            ""
        }

        return buildString {
            append("export PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin:/root/go/bin; ")
            append("pkill -9 tinyproxy 2>/dev/null || true; ")
            append("pkill -9 proxify 2>/dev/null || true; ")
            append("mkdir -p $qLogDir; ")
            append(": > $qLive; ")
            if (useTinyproxy) {
                append("if command -v tinyproxy >/dev/null 2>&1; then ")
                append("[ -f /etc/tinyproxy/tinyproxy.conf ] && sed -i 's/^User .*/User root/; s/^Group .*/Group root/' /etc/tinyproxy/tinyproxy.conf; ")
                append("nohup tinyproxy -d >/root/tinyproxy.log 2>&1 </dev/null & ")
                append("sleep 0.6; ")
                append("else echo 'WARN: tinyproxy not found in chroot'; fi; ")
            }
            append("PROXIFY_BIN=$(command -v proxify 2>/dev/null || ([ -x /root/go/bin/proxify ] && echo /root/go/bin/proxify) || ([ -x /usr/local/bin/proxify ] && echo /usr/local/bin/proxify) || echo ''); ")
            append("if [ -z \"\$PROXIFY_BIN\" ]; then echo 'ERROR: proxify binary not found in Kali chroot (install with: go install github.com/projectdiscovery/proxify/cmd/proxify@latest)'; exit 127; fi; ")
            append("nohup \"\$PROXIFY_BIN\" -http-addr $qAddr $upstreamFlag -o $qLogDir -v >$qLive 2>&1 </dev/null & ")
            append("sleep 1.2; ")
            append("echo \"TINYPROXY_PID=$(pgrep -f tinyproxy | tr '\\n' ' ')\"; ")
            append("echo \"PROXIFY_PID=$(pgrep -f proxify | tr '\\n' ' ')\"; ")
            append("head -n 25 $qLive 2>/dev/null")
        }
    }

    private suspend fun execInChroot(innerCommand: String, timeoutMs: Long = 15_000L): RootToolsManager.ExecResult {
        val path = NetHunterChrootManager.detectChrootPath()
            ?: return RootToolsManager.ExecResult(404, "", "Chroot not detected via app root", 0L, false)
        return RootToolsManager.commandRunner.exec(
            NetHunterChrootManager.buildChrootExecCommand(path, innerCommand),
            asRoot = true,
            timeoutMs = timeoutMs
        )
    }

    suspend fun startStack(
        httpAddr: String = DEFAULT_HTTP_ADDR,
        upstream: String = DEFAULT_UPSTREAM,
        logDir: String = DEFAULT_LOG_DIR,
        useTinyproxy: Boolean = true,
        autoRouteBrowser: Boolean = true,
        targetDomain: String = ""
    ): String = withContext(Dispatchers.IO) {
        val parsed = parseHostPort(httpAddr)
            ?: return@withContext "❌ Invalid httpAddr: '$httpAddr' (example: 127.0.0.1:8080)"
        if (!isValidUpstreamUrl(upstream)) {
            return@withContext "❌ Invalid upstream proxy URL: '$upstream' (example: http://127.0.0.1:8888 or none)"
        }
        val cleanDomain = normalizeTargetDomain(targetDomain)
            ?: return@withContext "❌ Invalid target domain: '$targetDomain' (example: example.com or all)"
        val effectiveLogDir = resolveScopedLogDir(logDir, cleanDomain)
        if (!isValidLogDir(effectiveLogDir)) {
            return@withContext "❌ Invalid log directory: '$effectiveLogDir' (example: /root/proxify_logs)"
        }

        val (host, port) = parsed
        val cleanAddr = "$host:$port"
        val cleanUpstream = if (upstream.equals("none", true) || upstream.equals("direct", true)) "" else upstream.trim()

        val chroot = NetHunterChrootManager.detectChrootPath()
        val chrootSection = if (chroot == null) {
            "Chroot not detected via app root (if running Proxify manually or via Termux su, CLI fallback handles chroot start)."
        } else {
            NetHunterChrootManager.mountChroot()
            val script = buildChrootStartScript(cleanAddr, cleanUpstream, effectiveLogDir, useTinyproxy && cleanUpstream.isNotEmpty())
            val res = execInChroot(script, timeoutMs = 15_000L)
            res.combinedOutput.ifBlank { "exit=${res.exitCode}" }
        }

        var listening = false
        for (attempt in 1..6) {
            if (tcpProbe.isPortOpen(host, port, 400)) {
                listening = true
                break
            }
            delay(350)
        }

        val routeNote = if (autoRouteBrowser) {
            if (listening) {
                enableBrowserProxy(host, port, cleanUpstream.ifEmpty { "direct" }, effectiveLogDir, cleanDomain).second
            } else {
                "⚠️ Proxify port $cleanAddr did not respond yet — browser proxy routing NOT forced so internet stays working. Once Proxify is up, run: tbrowser proxify on $cleanAddr ${cleanDomain.ifBlank { "all" }}"
            }
        } else {
            "Browser routing unchanged (autoRoute=false)"
        }

        buildString {
            appendLine("============================================================")
            appendLine("  🕸️ Proxify + Tinyproxy Kali NetHunter Bridge")
            appendLine("============================================================")
            appendLine("  HTTP Proxy    : $cleanAddr (${if (listening) "✅ LISTENING" else "⏳ NOT YET LISTENING"})")
            appendLine("  Target Scope  : ${if (cleanDomain.isBlank()) "🌐 ALL websites" else "🎯 ONLY $cleanDomain (+ *.$cleanDomain)"}")
            appendLine("  Upstream      : ${cleanUpstream.ifEmpty { "(direct - no upstream)" }}")
            appendLine("  Save Logs Dir : $effectiveLogDir")
            appendLine("  Live Log File : $DEFAULT_LIVE_LOG")
            appendLine("  Browser Route : $routeNote")
            appendLine("------------------------------------------------------------")
            appendLine(chrootSection)
            appendLine("============================================================")
            appendLine("  Live Stream   : tbrowser proxify live${if (cleanDomain.isNotBlank()) " $cleanDomain" else ""}")
            appendLine("  Search Dumps  : tbrowser proxify search <keyword>${if (cleanDomain.isNotBlank()) " $cleanDomain" else ""}")
            appendLine("  View Logs     : tbrowser proxify logs")
            appendLine("  Stop All      : tbrowser proxify stop")
            appendLine("============================================================")
        }
    }

    suspend fun stopStack(disableBrowserProxy: Boolean = true): String = withContext(Dispatchers.IO) {
        val routeMsg = if (disableBrowserProxy) {
            disableBrowserProxy().second
        } else {
            "Browser proxy routing left untouched"
        }

        val chroot = NetHunterChrootManager.detectChrootPath()
        val killOut = if (chroot != null) {
            val res = execInChroot(
                "pkill -9 proxify 2>/dev/null; pkill -9 tinyproxy 2>/dev/null; echo 'STOPPED_PROXIFY_STACK'",
                timeoutMs = 8_000L
            )
            res.combinedOutput.ifBlank { "Stopped in chroot" }
        } else {
            "Chroot not detected via app root (CLI Termux su fallback will kill chroot processes if running)"
        }

        buildString {
            appendLine("============================================================")
            appendLine("  🛑 Proxify + Tinyproxy Stopped")
            appendLine("============================================================")
            appendLine("  Browser Route : $routeMsg")
            appendLine("  Kali Chroot   : $killOut")
            appendLine("============================================================")
        }
    }

    suspend fun getStatus(): ProxifyStatusReport = withContext(Dispatchers.IO) {
        val st = _state.value
        val proxifyOpen = tcpProbe.isPortOpen(st.proxyHost, st.proxyPort, 400)
        val tinyOpen = tcpProbe.isPortOpen("127.0.0.1", 8888, 300)

        var proxifyPid = ""
        var tinyPid = ""
        var savedCount = 0
        var dirSize = "0B"
        var liveTail = ""

        val chroot = NetHunterChrootManager.detectChrootPath()
        if (chroot != null) {
            val qLogDir = NetHunterChrootManager.shellSingleQuote(st.logDir)
            val qLive = NetHunterChrootManager.shellSingleQuote(DEFAULT_LIVE_LOG)
            val probeCmd = """
                echo "PPID=$(pgrep -f '[p]roxify' | tr '\n' ' ')"
                echo "TPID=$(pgrep -f '[t]inyproxy' | tr '\n' ' ')"
                if [ -d $qLogDir ]; then
                  echo "COUNT=$(find $qLogDir -type f 2>/dev/null | wc -l | tr -d ' ')"
                  echo "SIZE=$(du -sh $qLogDir 2>/dev/null | awk '{print $1}')"
                else
                  echo "COUNT=0"
                  echo "SIZE=0B"
                fi
                echo "---LIVE---"
                tail -n 10 $qLive 2>/dev/null || true
            """.trimIndent()
            val res = execInChroot(probeCmd, timeoutMs = 8_000L)
            val out = res.stdout
            val split = out.split("---LIVE---", limit = 2)
            for (line in split[0].lines()) {
                when {
                    line.startsWith("PPID=") -> proxifyPid = line.removePrefix("PPID=").trim()
                    line.startsWith("TPID=") -> tinyPid = line.removePrefix("TPID=").trim()
                    line.startsWith("COUNT=") -> savedCount = line.removePrefix("COUNT=").trim().toIntOrNull() ?: 0
                    line.startsWith("SIZE=") -> dirSize = line.removePrefix("SIZE=").trim().ifBlank { "0B" }
                }
            }
            liveTail = split.getOrNull(1)?.trim().orEmpty()
        }

        val formatted = buildString {
            appendLine("============================================================")
            appendLine("  🕸️ tbrowser <-> Kali NetHunter Proxify Status")
            appendLine("============================================================")
            appendLine("  tbrowser Route : ${if (st.isBrowserRouted) "✅ ON -> ${st.proxyAddress}" else "⚪ OFF (direct internet)"}")
            appendLine("  Target Scope   : ${if (st.targetDomain.isBlank()) "🌐 ALL websites" else "🎯 ONLY ${st.targetDomain} (+ *.${st.targetDomain})"}${if (st.reverseBypassActive) " [Reverse-Bypass]" else ""}")
            appendLine("  Proxify Port   : ${st.proxyAddress} (${if (proxifyOpen) "✅ LISTENING" else "❌ CLOSED"})${if (proxifyPid.isNotBlank()) " [PID: $proxifyPid]" else ""}")
            appendLine("  Tinyproxy Port : 127.0.0.1:8888 (${if (tinyOpen) "✅ LISTENING" else "⚪ CLOSED"})${if (tinyPid.isNotBlank()) " [PID: $tinyPid]" else ""}")
            appendLine("  Upstream URL   : ${st.upstreamUrl}")
            appendLine("  NH Save Dir    : ${st.logDir} ($savedCount files, $dirSize)")
            appendLine("  Live Log File  : $DEFAULT_LIVE_LOG")
            if (liveTail.isNotBlank()) {
                appendLine("------------------------------------------------------------")
                appendLine("  Recent Live Traffic:")
                appendLine(liveTail)
            }
            appendLine("============================================================")
        }

        val json = """{"browserRouted":${st.isBrowserRouted},"proxyAddress":"${jEsc(st.proxyAddress)}","targetDomain":"${jEsc(st.targetDomain)}","reverseBypassActive":${st.reverseBypassActive},"proxifyListening":$proxifyOpen,"tinyproxyListening":$tinyOpen,"proxifyPid":"${jEsc(proxifyPid)}","tinyproxyPid":"${jEsc(tinyPid)}","upstreamUrl":"${jEsc(st.upstreamUrl)}","logDir":"${jEsc(st.logDir)}","savedCount":$savedCount,"logDirSize":"${jEsc(dirSize)}"}"""

        ProxifyStatusReport(
            state = st,
            proxifyPortOpen = proxifyOpen,
            tinyproxyPortOpen = tinyOpen,
            proxifyPid = proxifyPid,
            tinyproxyPid = tinyPid,
            savedRequestCount = savedCount,
            logDirSize = dirSize,
            recentLiveLines = liveTail,
            formattedText = formatted,
            jsonOutput = json
        )
    }

    suspend fun readLogs(
        lines: Int = 80,
        filter: String = "",
        logDir: String = _state.value.logDir
    ): String = withContext(Dispatchers.IO) {
        if (!isValidLogDir(logDir)) return@withContext "❌ Invalid log directory: '$logDir'"
        val safeLines = lines.coerceIn(1, 500)
        val effectiveFilter = filter.trim().ifBlank { _state.value.targetDomain }
        val qLogDir = NetHunterChrootManager.shellSingleQuote(logDir)
        val qLive = NetHunterChrootManager.shellSingleQuote(DEFAULT_LIVE_LOG)
        val filterPipe = if (effectiveFilter.isNotBlank()) {
            " | grep -iaF -- ${NetHunterChrootManager.shellSingleQuote(effectiveFilter)}"
        } else {
            ""
        }

        val cmd = """
            echo "=== Live Proxify Stream ($DEFAULT_LIVE_LOG, last $safeLines lines${if (effectiveFilter.isNotBlank()) ", filter=$effectiveFilter" else ""}) ==="
            if [ -f $qLive ]; then
              tail -n $safeLines $qLive$filterPipe || true
            else
              echo "(no live log yet — start with: tbrowser proxify capture <domain>)"
            fi
            echo ""
            echo "=== Saved Traffic Files in $logDir (latest 30) ==="
            if [ -d $qLogDir ]; then
              find $qLogDir -maxdepth 2 -type f -printf '%TY-%Tm-%Td %TH:%TM %sB %P\n' 2>/dev/null | sort -r | head -n 30 || ls -lt $qLogDir 2>/dev/null | head -n 31
            else
              echo "(directory $logDir does not exist yet)"
            fi
        """.trimIndent()

        val res = execInChroot(cmd, timeoutMs = 10_000L)
        if (res.exitCode == 404) {
            return@withContext "❌ Kali NetHunter chroot not detected via app root. Use 'tbrowser proxify logs' from Termux for automatic su fallback."
        }
        res.combinedOutput.ifBlank { "(no proxify logs yet)" }
    }

    suspend fun searchCapturedTraffic(
        query: String,
        domain: String = "",
        baseLogDir: String = DEFAULT_LOG_DIR
    ): String = withContext(Dispatchers.IO) {
        val q = query.trim()
        if (q.isEmpty()) return@withContext "❌ Usage: tbrowser proxify search <keyword> [domain]"
        val cleanDomain = normalizeTargetDomain(domain)
            ?: return@withContext "❌ Invalid domain filter: '$domain'"
        val searchDir = resolveScopedLogDir(baseLogDir, cleanDomain)
        if (!isValidLogDir(searchDir)) return@withContext "❌ Invalid search directory: '$searchDir'"

        val qDir = NetHunterChrootManager.shellSingleQuote(searchDir)
        val qPat = NetHunterChrootManager.shellSingleQuote(q)
        val cmd = """
            if [ ! -d $qDir ]; then
              echo "Directory not found: $searchDir"
              exit 0
            fi
            echo "=== Searching '$q' in $searchDir (max 80 matches) ==="
            grep -rnIFa -m 3 -- $qPat $qDir 2>/dev/null | head -n 80 || echo "(no matches found)"
        """.trimIndent()
        val res = execInChroot(cmd, timeoutMs = 12_000L)
        if (res.exitCode == 404) {
            return@withContext "❌ Kali NetHunter chroot not detected via app root."
        }
        res.combinedOutput.ifBlank { "(no matches found)" }
    }

    suspend fun listCapturedDomains(baseLogDir: String = DEFAULT_LOG_DIR): String = withContext(Dispatchers.IO) {
        if (!isValidLogDir(baseLogDir)) return@withContext "❌ Invalid log directory: '$baseLogDir'"
        val qDir = NetHunterChrootManager.shellSingleQuote(baseLogDir)
        val cmd = """
            echo "=== Captured Target Websites in $baseLogDir ==="
            if [ ! -d $qDir ]; then
              echo "(no captures yet — run: tbrowser proxify capture <domain>)"
              exit 0
            fi
            echo "Root dir total: $(find $qDir -type f 2>/dev/null | wc -l | tr -d ' ') files ($(du -sh $qDir 2>/dev/null | awk '{print $1}'))"
            for d in $qDir/*; do
              if [ -d "${'$'}d" ]; then
                cnt=$(find "${'$'}d" -type f 2>/dev/null | wc -l | tr -d ' ')
                sz=$(du -sh "${'$'}d" 2>/dev/null | awk '{print $1}')
                echo "  🎯 $(basename "${'$'}d")  ->  ${'$'}cnt files (${'$'}sz)  [${'$'}d]"
              fi
            done
        """.trimIndent()
        val res = execInChroot(cmd, timeoutMs = 8_000L)
        if (res.exitCode == 404) {
            return@withContext "❌ Kali NetHunter chroot not detected via app root."
        }
        res.combinedOutput.ifBlank { "(no captured websites yet)" }
    }

    suspend fun exportCapturedTraffic(
        domain: String = "",
        destDir: String = "/sdcard/TermuxBrowser/proxify_exports",
        baseLogDir: String = DEFAULT_LOG_DIR
    ): String = withContext(Dispatchers.IO) {
        val cleanDomain = normalizeTargetDomain(domain)
            ?: return@withContext "❌ Invalid domain: '$domain'"
        if (!isValidLogDir(destDir)) return@withContext "❌ Invalid destination directory: '$destDir'"
        val srcDir = resolveScopedLogDir(baseLogDir, cleanDomain)
        if (!isValidLogDir(srcDir)) return@withContext "❌ Invalid source directory: '$srcDir'"

        val label = cleanDomain.ifBlank { "all" }.replace('.', '_')
        val qSrc = NetHunterChrootManager.shellSingleQuote(srcDir)
        val qDest = NetHunterChrootManager.shellSingleQuote(destDir)
        val cmd = """
            if [ ! -d $qSrc ]; then
              echo "❌ No saved traffic directory found at $srcDir"
              exit 1
            fi
            mkdir -p $qDest
            TS=$(date +%Y%m%d_%H%M%S)
            OUT="$destDir/proxify_${label}_${'$'}TS.tar.gz"
            tar -czf "${'$'}OUT" -C "$(dirname $qSrc)" "$(basename $qSrc)" 2>&1 && \
            echo "✅ Exported $(find $qSrc -type f | wc -l | tr -d ' ') captured files -> ${'$'}OUT ($(du -sh "${'$'}OUT" | awk '{print $1}'))"
        """.trimIndent()
        val res = execInChroot(cmd, timeoutMs = 15_000L)
        if (res.exitCode == 404) {
            return@withContext "❌ Kali NetHunter chroot not detected via app root."
        }
        res.combinedOutput.ifBlank { "Export finished (exit=${res.exitCode})" }
    }

    suspend fun readSavedFile(fileName: String, logDir: String = _state.value.logDir): String = withContext(Dispatchers.IO) {
        if (!isValidLogDir(logDir)) return@withContext "❌ Invalid log directory: '$logDir'"
        if (!isValidSavedFileName(fileName)) return@withContext "❌ Invalid saved file name: '$fileName'"
        val target = "${logDir.trimEnd('/')}/${fileName.trim()}"
        val qTarget = NetHunterChrootManager.shellSingleQuote(target)
        val res = execInChroot(
            "if [ -f $qTarget ]; then head -c 65536 $qTarget; else echo 'File not found: $target'; fi",
            timeoutMs = 8_000L
        )
        res.combinedOutput.ifBlank { "(empty file)" }
    }

    suspend fun clearLogs(logDir: String = _state.value.logDir): String = withContext(Dispatchers.IO) {
        if (!isSafeClearDir(logDir)) {
            return@withContext "❌ Refused to clear unsafe path '$logDir' (must be a subdirectory under /root/, /tmp/, /var/log/, or /sdcard/)"
        }
        val qLogDir = NetHunterChrootManager.shellSingleQuote(logDir.trimEnd('/'))
        val qLive = NetHunterChrootManager.shellSingleQuote(DEFAULT_LIVE_LOG)
        val res = execInChroot(
            "rm -rf $qLogDir/* 2>/dev/null; : > $qLive 2>/dev/null; echo '✅ Cleared Proxify logs in $logDir and $DEFAULT_LIVE_LOG'",
            timeoutMs = 8_000L
        )
        res.combinedOutput.ifBlank { "✅ Cleared Proxify logs" }
    }

    suspend fun exportCaCertificate(): String = withContext(Dispatchers.IO) {
        val chroot = NetHunterChrootManager.detectChrootPath()
            ?: return@withContext "❌ Kali NetHunter chroot not detected via app root. Run 'tbrowser proxify ca' from Termux or Kali shell for su/local export."
        val cmd = """
            CA_SRC=""
            for c in /root/.config/proxify/cacert.pem /root/.proxify/cacert.pem; do
              if [ -f "${'$'}c" ]; then CA_SRC="${'$'}c"; break; fi
            done
            if [ -z "${'$'}CA_SRC" ]; then
              echo "❌ Proxify CA cert not found yet at /root/.config/proxify/cacert.pem"
              echo "   Start Proxify once first (tbrowser proxify capture example.com) so it generates cacert.pem."
              exit 1
            fi
            mkdir -p /sdcard/Download 2>/dev/null || true
            cp -f "${'$'}CA_SRC" /sdcard/Download/proxify_ca.crt
            HASH=""
            if command -v openssl >/dev/null 2>&1; then
              HASH=$(openssl x509 -inform PEM -subject_hash_old -in "${'$'}CA_SRC" 2>/dev/null | head -n 1)
            fi
            echo "✅ Exported Proxify CA -> /sdcard/Download/proxify_ca.crt"
            [ -n "${'$'}HASH" ] && echo "   OpenSSL subject_hash_old: ${'$'}HASH.0"
            echo "   Install in Android Settings -> Security -> Encryption & credentials -> Install a certificate -> CA certificate -> select Downloads/proxify_ca.crt"
        """.trimIndent()
        val res = execInChroot(cmd, timeoutMs = 8_000L)
        res.combinedOutput.ifBlank { "CA export finished (exit=${res.exitCode})" }
    }

    private fun jEsc(v: String): String =
        v.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "")
}
