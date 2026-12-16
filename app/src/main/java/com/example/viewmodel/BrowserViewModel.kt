package com.example.viewmodel

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebView
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.model.Bookmark
import com.example.model.BrowserTab
import com.example.model.CommandLogItem
import com.example.model.HistoryItem
import com.example.model.ServerStatus
import com.example.server.BrowserController
import com.example.server.ServerManager
import com.example.server.TermuxHttpServer
import com.example.service.TermuxBroadcastReceiver
import com.example.util.AdBlocker
import com.example.util.CaptchaBypasser
import com.example.util.CommandLogger
import com.example.util.DomInspector
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.lang.ref.WeakReference
import java.util.UUID

class BrowserViewModel(application: Application) : AndroidViewModel(application), BrowserController {

    private val defaultTab = BrowserTab(
        id = UUID.randomUUID().toString(),
        title = "Google",
        url = "https://www.google.com",
        canGoBack = false,
        canGoForward = false,
        progress = 0,
        isLoading = false
    )

    private val _tabs = MutableStateFlow(listOf(defaultTab))
    val tabs: StateFlow<List<BrowserTab>> = _tabs.asStateFlow()

    private val _activeTabId = MutableStateFlow(defaultTab.id)
    val activeTabId: StateFlow<String> = _activeTabId.asStateFlow()

    val serverStatus: StateFlow<ServerStatus> = ServerManager.serverStatus

    val commandLogs: StateFlow<List<CommandLogItem>> = CommandLogger.logs

    private val _bookmarks = MutableStateFlow(
        listOf(
            Bookmark("Termux Wiki", "https://wiki.termux.com", "💻"),
            Bookmark("GitHub", "https://github.com", "🐙"),
            Bookmark("DuckDuckGo", "https://duckduckgo.com", "🦆"),
            Bookmark("Hacker News", "https://news.ycombinator.com", "📰"),
            Bookmark("MDN Web", "https://developer.mozilla.org", "📚"),
            Bookmark("Google", "https://www.google.com", "🔍")
        )
    )
    val bookmarks: StateFlow<List<Bookmark>> = _bookmarks.asStateFlow()

    private val _history = MutableStateFlow<List<HistoryItem>>(emptyList())
    val history: StateFlow<List<HistoryItem>> = _history.asStateFlow()

    // Sheet / Dialog UI visibility states
    private val _isCommandCenterOpen = MutableStateFlow(false)
    val isCommandCenterOpen: StateFlow<Boolean> = _isCommandCenterOpen.asStateFlow()

    private val _isTabsSheetOpen = MutableStateFlow(false)
    val isTabsSheetOpen: StateFlow<Boolean> = _isTabsSheetOpen.asStateFlow()

    private val _isSourceViewerOpen = MutableStateFlow(false)
    val isSourceViewerOpen: StateFlow<Boolean> = _isSourceViewerOpen.asStateFlow()

    private val _currentSourceContent = MutableStateFlow("")
    val currentSourceContent: StateFlow<String> = _currentSourceContent.asStateFlow()

    private val _isBookmarksOpen = MutableStateFlow(false)
    val isBookmarksOpen: StateFlow<Boolean> = _isBookmarksOpen.asStateFlow()

    // Ad blocker state
    private val _isAdBlockEnabled = MutableStateFlow(true)
    val isAdBlockEnabled: StateFlow<Boolean> = _isAdBlockEnabled.asStateFlow()

    // Fast Mode: Disables image auto-loading & maximizes speed
    private val _isFastMode = MutableStateFlow(false)
    val isFastMode: StateFlow<Boolean> = _isFastMode.asStateFlow()

    // On-screen floating HUD overlay state
    private val _isOverlayVisible = MutableStateFlow(true)
    val isOverlayVisible: StateFlow<Boolean> = _isOverlayVisible.asStateFlow()

    private val _isOverlayExpanded = MutableStateFlow(false)
    val isOverlayExpanded: StateFlow<Boolean> = _isOverlayExpanded.asStateFlow()

    // Completers for background load waiting
    private val pendingLoadCompleters = mutableMapOf<String, CompletableDeferred<Boolean>>()

    // Reference to current active WebView
    private val webViewReferences = mutableMapOf<String, WeakReference<WebView>>()

    init {
        // Start the Termux HTTP server via ServerManager on default port 8765
        ServerManager.start(getApplication(), 8765)
        ServerManager.registerUiController(this)

        // Bind BroadcastReceiver listener
        TermuxBroadcastReceiver.logDispatcher = { logItem ->
            CommandLogger.record(logItem)
        }
        TermuxBroadcastReceiver.onBroadcastReceived = { intent ->
            handleBroadcastIntent(intent)
        }
    }

    override fun onCleared() {
        super.onCleared()
        // Unregister UI controller so ServerManager delegates to HeadlessWebEngine in background
        ServerManager.unregisterUiController(this)
        TermuxBroadcastReceiver.onBroadcastReceived = null
        TermuxBroadcastReceiver.logDispatcher = null
    }

    fun startServer(port: Int = 8765) {
        ServerManager.start(getApplication(), port)
    }

    fun stopServer() {
        ServerManager.stop()
    }

    fun toggleCommandCenter(open: Boolean? = null) {
        _isCommandCenterOpen.value = open ?: !_isCommandCenterOpen.value
    }

    fun toggleTabsSheet(open: Boolean? = null) {
        _isTabsSheetOpen.value = open ?: !_isTabsSheetOpen.value
    }

    fun toggleSourceViewer(open: Boolean? = null) {
        if (open == true) {
            viewModelScope.launch {
                val src = getPageSource()
                _currentSourceContent.value = src
                _isSourceViewerOpen.value = true
            }
        } else {
            _isSourceViewerOpen.value = open ?: !_isSourceViewerOpen.value
        }
    }

    fun toggleBookmarks(open: Boolean? = null) {
        _isBookmarksOpen.value = open ?: !_isBookmarksOpen.value
    }

    fun handleRenderProcessGone(tabId: String) {
        viewModelScope.launch {
            unregisterWebView(tabId)
            val tab = _tabs.value.find { it.id == tabId }
            val currentUrl = tab?.url ?: "https://www.google.com"
            updateTabState(tabId, isLoading = false, progress = 0)
            openUrl(currentUrl, tabId)
        }
    }

    fun launchOpenUrl(url: String) {
        viewModelScope.launch { openUrl(url) }
    }

    fun launchReload() {
        viewModelScope.launch { reload() }
    }

    fun launchStop() {
        viewModelScope.launch { stopLoading() }
    }

    fun launchGoBack() {
        viewModelScope.launch { goBack() }
    }

    fun launchGoForward() {
        viewModelScope.launch { goForward() }
    }

    fun launchCreateTab(url: String? = null) {
        viewModelScope.launch { createTab(url) }
    }

    fun launchCloseTab(tabId: String) {
        viewModelScope.launch { closeTab(tabId) }
    }

    fun launchSwitchTab(tabId: String) {
        viewModelScope.launch { switchTab(tabId) }
    }

    fun launchSetDesktopMode(enabled: Boolean) {
        viewModelScope.launch { setDesktopMode(enabled) }
    }

    fun clearLogs() {
        CommandLogger.clear()
    }

    fun registerWebView(tabId: String, webView: WebView) {
        webViewReferences[tabId] = WeakReference(webView)
    }

    fun unregisterWebView(tabId: String) {
        webViewReferences.remove(tabId)
    }

    private fun getActiveWebView(): WebView? {
        val currentId = _activeTabId.value
        return webViewReferences[currentId]?.get()
    }

    fun updateTabState(
        tabId: String,
        title: String? = null,
        url: String? = null,
        canGoBack: Boolean? = null,
        canGoForward: Boolean? = null,
        progress: Int? = null,
        isLoading: Boolean? = null,
        favicon: String? = null
    ) {
        if (isLoading == false || (progress != null && progress >= 100)) {
            pendingLoadCompleters.remove(tabId)?.complete(true)
        }
        _tabs.update { list ->
            list.map { tab ->
                if (tab.id == tabId) {
                    val updated = tab.copy(
                        title = title ?: tab.title,
                        url = url ?: tab.url,
                        canGoBack = canGoBack ?: tab.canGoBack,
                        canGoForward = canGoForward ?: tab.canGoForward,
                        progress = progress ?: tab.progress,
                        isLoading = isLoading ?: tab.isLoading,
                        favicon = favicon ?: tab.favicon
                    )
                    if (url != null && url != tab.url && !url.startsWith("about:")) {
                        addHistory(updated.title, url)
                    }
                    updated
                } else {
                    tab
                }
            }
        }
    }

    private fun addHistory(title: String, url: String) {
        _history.update { current ->
            (listOf(HistoryItem(title, url)) + current).take(100)
        }
    }

    fun addBookmark(title: String, url: String) {
        _bookmarks.update {
            it + Bookmark(title, url, "⭐")
        }
    }

    fun removeBookmark(url: String) {
        _bookmarks.update { list -> list.filterNot { it.url == url } }
    }

    fun clearHistory() {
        _history.value = emptyList()
    }

    // --- BrowserController Implementations ---

    override suspend fun openUrl(url: String, tabId: String?, waitForLoad: Boolean): Boolean = withContext(Dispatchers.Main) {
        val formattedUrl = formatInputUrl(url)
        val targetId = tabId ?: _activeTabId.value
        val webView = webViewReferences[targetId]?.get() ?: getActiveWebView()

        val completer = if (waitForLoad) CompletableDeferred<Boolean>() else null
        if (completer != null) {
            pendingLoadCompleters[targetId] = completer
        }

        updateTabState(targetId, url = formattedUrl, isLoading = true, progress = 10)
        if (webView != null) {
            webView.resumeTimers()
            webView.setNetworkAvailable(true)
            webView.loadUrl(formattedUrl)
        }

        if (completer != null) {
            withTimeoutOrNull(15000) { completer.await() } ?: true
        } else {
            true
        }
    }

    override suspend fun goBack(tabId: String?): Boolean = withContext(Dispatchers.Main) {
        val targetId = tabId ?: _activeTabId.value
        val webView = webViewReferences[targetId]?.get() ?: getActiveWebView()
        if (webView?.canGoBack() == true) {
            webView.goBack()
            true
        } else false
    }

    override suspend fun goForward(tabId: String?): Boolean = withContext(Dispatchers.Main) {
        val targetId = tabId ?: _activeTabId.value
        val webView = webViewReferences[targetId]?.get() ?: getActiveWebView()
        if (webView?.canGoForward() == true) {
            webView.goForward()
            true
        } else false
    }

    override suspend fun reload(tabId: String?, waitForLoad: Boolean): Boolean = withContext(Dispatchers.Main) {
        val targetId = tabId ?: _activeTabId.value
        val webView = webViewReferences[targetId]?.get() ?: getActiveWebView()

        val completer = if (waitForLoad) CompletableDeferred<Boolean>() else null
        if (completer != null) {
            pendingLoadCompleters[targetId] = completer
        }

        updateTabState(targetId, isLoading = true, progress = 10)
        if (webView != null) {
            webView.resumeTimers()
            webView.setNetworkAvailable(true)
            webView.reload()
        }

        if (completer != null) {
            withTimeoutOrNull(15000) { completer.await() } ?: true
        } else {
            true
        }
    }

    override suspend fun stopLoading(tabId: String?): Boolean = withContext(Dispatchers.Main) {
        val targetId = tabId ?: _activeTabId.value
        val webView = webViewReferences[targetId]?.get() ?: getActiveWebView()
        webView?.stopLoading()
        updateTabState(targetId, isLoading = false)
        true
    }

    override suspend fun executeJs(script: String, tabId: String?): String = withContext(Dispatchers.Main) {
        val targetId = tabId ?: _activeTabId.value
        val webView = webViewReferences[targetId]?.get() ?: getActiveWebView()
            ?: return@withContext "{\"error\": \"WebView not available\"}"

        val deferred = CompletableDeferred<String>()
        webView.evaluateJavascript(script) { result ->
            deferred.complete(result ?: "null")
        }
        deferred.await()
    }

    override suspend fun getPageSource(tabId: String?): String = withContext(Dispatchers.Main) {
        val script = "(function() { return document.documentElement.outerHTML; })()"
        val raw = executeJs(script, tabId)
        cleanJsString(raw)
    }

    override suspend fun getPageText(tabId: String?): String = withContext(Dispatchers.Main) {
        val script = "(function() { return document.body ? document.body.innerText : ''; })()"
        val raw = executeJs(script, tabId)
        cleanJsString(raw)
    }

    override suspend fun clickElement(selector: String, tabId: String?): Boolean = withContext(Dispatchers.Main) {
        val escaped = selector.replace("'", "\\'")
        val script = """
            (function() {
                var el = document.querySelector('$escaped');
                if (el) {
                    try { el.scrollIntoView({behavior: 'smooth', block: 'center'}); } catch(e){}
                    el.click();
                    return 'true';
                }
                return 'false';
            })()
        """.trimIndent()
        val result = executeJs(script, tabId)
        result.contains("true")
    }

    override suspend fun fillInput(selector: String, text: String, tabId: String?): Boolean = withContext(Dispatchers.Main) {
        val escapedSel = selector.replace("'", "\\'")
        val escapedText = text.replace("'", "\\'").replace("\n", "\\n")
        val script = """
            (function() {
                var el = document.querySelector('$escapedSel');
                if (el) {
                    el.focus();
                    el.value = '$escapedText';
                    el.dispatchEvent(new Event('input', { bubbles: true }));
                    el.dispatchEvent(new Event('change', { bubbles: true }));
                    return 'true';
                }
                return 'false';
            })()
        """.trimIndent()
        val result = executeJs(script, tabId)
        result.contains("true")
    }

    override suspend fun scroll(x: Int, y: Int, tabId: String?): Boolean = withContext(Dispatchers.Main) {
        val script = when {
            y >= 900000 -> "(function() { window.scrollTo({left: $x, top: document.body.scrollHeight, behavior: 'instant'}); return 'true'; })()"
            y <= -900000 -> "(function() { window.scrollTo({left: $x, top: 0, behavior: 'instant'}); return 'true'; })()"
            else -> "(function() { window.scrollBy({left: $x, top: $y, behavior: 'smooth'}); return 'true'; })()"
        }
        val result = executeJs(script, tabId)
        result.contains("true")
    }

    override suspend fun takeScreenshot(tabId: String?): ByteArray? = withContext(Dispatchers.Main) {
        val targetId = tabId ?: _activeTabId.value
        val webView = webViewReferences[targetId]?.get() ?: getActiveWebView() ?: return@withContext null

        val w = webView.width.coerceAtLeast(1)
        val h = webView.height.coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        webView.draw(canvas)

        val stream = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
        bitmap.recycle()
        stream.toByteArray()
    }

    override suspend fun getCookies(url: String?): String = withContext(Dispatchers.IO) {
        val currentUrl = url ?: _tabs.value.find { it.id == _activeTabId.value }?.url ?: "https://www.google.com"
        val normalized = if (currentUrl.startsWith("http://", ignoreCase = true) || currentUrl.startsWith("https://", ignoreCase = true)) {
            currentUrl
        } else {
            "https://$currentUrl"
        }
        var cookies = CookieManager.getInstance().getCookie(normalized) ?: ""
        if (cookies.isBlank()) {
            val uri = try { java.net.URI(normalized) } catch (_: Exception) { null }
            val host = uri?.host ?: ""
            if (host.startsWith("www.")) {
                cookies = CookieManager.getInstance().getCookie(normalized.replace("www.", "")) ?: ""
            } else if (host.isNotEmpty()) {
                cookies = CookieManager.getInstance().getCookie(normalized.replace(host, "www.$host")) ?: ""
            }
        }
        cookies
    }

    override suspend fun setCookie(url: String, cookieValue: String): Boolean = withContext(Dispatchers.Main) {
        val currentUrl = if (url.startsWith("http://") || url.startsWith("https://")) {
            url
        } else {
            "https://$url"
        }
        val cookieManager = CookieManager.getInstance()
        cookieManager.setAcceptCookie(true)
        val deferred = CompletableDeferred<Boolean>()
        cookieManager.setCookie(currentUrl, cookieValue) { success ->
            cookieManager.flush()
            deferred.complete(success)
        }
        deferred.await()
    }

    override suspend fun clearCookies(): Boolean = withContext(Dispatchers.Main) {
        val cookieManager = CookieManager.getInstance()
        val deferred = CompletableDeferred<Boolean>()
        cookieManager.removeAllCookies { success ->
            cookieManager.flush()
            deferred.complete(success)
        }
        deferred.await()
    }

    override suspend fun createTab(url: String?): String = withContext(Dispatchers.Main) {
        val newTab = BrowserTab(
            id = UUID.randomUUID().toString(),
            title = "New Tab",
            url = formatInputUrl(url ?: "https://www.google.com"),
            isLoading = true
        )
        _tabs.update { it + newTab }
        _activeTabId.value = newTab.id
        newTab.id
    }

    override suspend fun switchTab(tabId: String): Boolean = withContext(Dispatchers.Main) {
        val exists = _tabs.value.any { it.id == tabId }
        if (exists) {
            _activeTabId.value = tabId
            true
        } else false
    }

    override suspend fun closeTab(tabId: String): Boolean = withContext(Dispatchers.Main) {
        val currentList = _tabs.value
        if (currentList.size <= 1) {
            // Reset the last tab instead of leaving no tabs
            val resetTab = BrowserTab(
                id = UUID.randomUUID().toString(),
                title = "New Tab",
                url = "https://www.google.com"
            )
            _tabs.value = listOf(resetTab)
            _activeTabId.value = resetTab.id
            return@withContext true
        }

        val remaining = currentList.filterNot { it.id == tabId }
        _tabs.value = remaining

        if (_activeTabId.value == tabId) {
            _activeTabId.value = remaining.last().id
        }
        unregisterWebView(tabId)
        true
    }

    override suspend fun setDesktopMode(enabled: Boolean, tabId: String?): Boolean = withContext(Dispatchers.Main) {
        val targetId = tabId ?: _activeTabId.value
        _tabs.update { list ->
            list.map { if (it.id == targetId) it.copy(isDesktopMode = enabled) else it }
        }
        val webView = webViewReferences[targetId]?.get() ?: getActiveWebView()
        if (webView != null) {
            val defaultUa = try {
                android.webkit.WebSettings.getDefaultUserAgent(getApplication())
            } catch (_: Throwable) {
                null
            }
            com.example.util.WebViewConfigHelper.applyUserAgent(webView, enabled, defaultUa)
            webView.reload()
        }
        true
    }

    override fun getBrowserState(): Map<String, Any?> {
        val active = _tabs.value.find { it.id == _activeTabId.value } ?: defaultTab
        val tabsJson = JSONArray()
        for (tab in _tabs.value) {
            tabsJson.put(JSONObject().apply {
                put("id", tab.id)
                put("title", tab.title)
                put("url", tab.url)
                put("active", tab.id == active.id)
                put("loading", tab.isLoading)
                put("desktopMode", tab.isDesktopMode)
            })
        }

        return mapOf(
            "status" to "ok",
            "activeTabId" to active.id,
            "url" to active.url,
            "title" to active.title,
            "progress" to active.progress,
            "loading" to active.isLoading,
            "canGoBack" to active.canGoBack,
            "canGoForward" to active.canGoForward,
            "desktopMode" to active.isDesktopMode,
            "adBlockEnabled" to _isAdBlockEnabled.value,
            "blockedAdsCount" to AdBlocker.blockedCount.value,
            "fastMode" to _isFastMode.value,
            "tabsCount" to _tabs.value.size,
            "tabs" to tabsJson,
            "serverPort" to serverStatus.value.port
        )
    }

    override suspend fun bypassCaptcha(tabId: String?): String = withContext(Dispatchers.Main) {
        val targetId = tabId ?: _activeTabId.value
        executeJs(CaptchaBypasser.MANUAL_BYPASS_JS, targetId)
    }

    override suspend fun setAdBlock(enabled: Boolean): Boolean {
        _isAdBlockEnabled.value = enabled
        return enabled
    }

    override fun isAdBlockEnabled(): Boolean {
        return _isAdBlockEnabled.value
    }

    fun toggleAdBlock() {
        _isAdBlockEnabled.value = !_isAdBlockEnabled.value
    }

    override suspend fun setFastMode(enabled: Boolean): Boolean = withContext(Dispatchers.Main) {
        _isFastMode.value = enabled
        // Immediately apply to all registered active WebViews
        webViewReferences.values.mapNotNull { it.get() }.forEach { wv ->
            wv.settings.loadsImagesAutomatically = !enabled
            wv.settings.blockNetworkImage = enabled
        }
        enabled
    }

    override fun isFastModeEnabled(): Boolean = _isFastMode.value

    fun toggleFastMode() {
        viewModelScope.launch { setFastMode(!_isFastMode.value) }
    }

    fun launchBypassCaptcha() {
        viewModelScope.launch { bypassCaptcha() }
    }

    fun setOverlayExpanded(expanded: Boolean) {
        _isOverlayExpanded.value = expanded
    }

    override fun toggleOverlay(show: Boolean?): Boolean {
        _isOverlayVisible.value = show ?: !_isOverlayVisible.value
        return _isOverlayVisible.value
    }

    override fun getLogs(): List<CommandLogItem> = CommandLogger.getLogs()

    override fun clearCommandLogs() {
        CommandLogger.clear()
    }

    private fun handleBroadcastIntent(intent: android.content.Intent) {
        val cmd = intent.getStringExtra("cmd") ?: intent.getStringExtra("action") ?: "open"
        viewModelScope.launch {
            when (cmd) {
                "open" -> {
                    val url = intent.getStringExtra("url") ?: "https://www.google.com"
                    openUrl(url)
                }
                "js", "eval" -> {
                    val script = intent.getStringExtra("script") ?: intent.getStringExtra("js") ?: "document.title"
                    executeJs(script)
                }
                "reload" -> reload()
                "back" -> goBack()
                "forward" -> goForward()
                "stop" -> stopLoading()
                "click" -> {
                    val selector = intent.getStringExtra("selector") ?: "button"
                    clickElement(selector)
                }
                "type", "fill" -> {
                    val selector = intent.getStringExtra("selector") ?: "input"
                    val text = intent.getStringExtra("text") ?: ""
                    fillInput(selector, text)
                }
                "scroll" -> {
                    val y = intent.getIntExtra("y", 500)
                    scroll(0, y)
                }
                "fastmode" -> {
                    val enabled = intent.getBooleanExtra("enabled", !_isFastMode.value)
                    setFastMode(enabled)
                }
            }
        }
    }

    override suspend fun getElement(selector: String, attribute: String?, tabId: String?): String = withContext(Dispatchers.Main) {
        val script = DomInspector.buildGetElementJs(selector, attribute)
        DomInspector.cleanJsonResult(executeJs(script, tabId))
    }

    override suspend fun getElements(selector: String, limit: Int, tabId: String?): String = withContext(Dispatchers.Main) {
        val script = DomInspector.buildGetElementsJs(selector, limit)
        DomInspector.cleanJsonResult(executeJs(script, tabId))
    }

    private fun formatInputUrl(input: String): String {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return "https://www.google.com"
        if (trimmed.startsWith("http://") || trimmed.startsWith("https://") || trimmed.startsWith("file://") || trimmed.startsWith("about:")) {
            return trimmed
        }
        // If it looks like a valid domain
        if (trimmed.contains(".") && !trimmed.contains(" ") && trimmed.length > 3) {
            return "https://$trimmed"
        }
        // Otherwise do a Google search
        return "https://www.google.com/search?q=" + Uri.encode(trimmed)
    }

    private fun cleanJsString(raw: String): String {
        var str = raw.trim()
        if (str.startsWith("\"") && str.endsWith("\"") && str.length >= 2) {
            str = str.substring(1, str.length - 1)
            // Unescape common JSON escapes
            str = str.replace("\\\"", "\"")
                .replace("\\n", "\n")
                .replace("\\r", "\r")
                .replace("\\t", "\t")
                .replace("\\\\", "\\")
        }
        return str
    }
}
