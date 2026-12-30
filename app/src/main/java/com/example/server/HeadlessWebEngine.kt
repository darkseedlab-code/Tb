package com.example.server

import android.content.ComponentCallbacks2
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.http.SslError
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import com.example.model.CommandLogItem
import com.example.util.AdBlocker
import com.example.util.CaptchaBypasser
import com.example.util.CommandLogger
import com.example.util.DomInspector
import com.example.util.ProToolsManager
import com.example.util.ProxifyBridgeManager
import com.example.util.ResponseInterceptorManager
import com.example.util.WebViewConfigHelper
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream

/**
 * Headless WebEngine that executes automated browsing commands in the background
 * without requiring the Activity UI to be opened or in the foreground.
 */
class HeadlessWebEngine(private val context: Context) : BrowserController {

    companion object {
        const val VIRTUAL_WIDTH = 720
        const val VIRTUAL_HEIGHT = 1520
    }

    private var webView: WebView? = null

    var currentUrl: String = "about:blank"
        private set
    var currentTitle: String = ""
        private set
    var isLoading: Boolean = false
        private set
    var progress: Int = 0
        private set
    var isFastMode: Boolean = false
        private set
    var isAdBlock: Boolean = true
        private set
    var isDesktopMode: Boolean = false
        private set

    private var loadDeferred: CompletableDeferred<Boolean>? = null

    private suspend fun ensureWebView(): WebView = withContext(Dispatchers.Main) {
        webView?.let { return@withContext it }

        val wv = WebView(context.applicationContext).apply {
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                databaseEnabled = true
                useWideViewPort = true
                loadWithOverviewMode = true
                loadsImagesAutomatically = !isFastMode
                blockNetworkImage = isFastMode
                // Speed and rendering optimizations (disable offscreenPreRaster in headless to save GPU RAM)
                offscreenPreRaster = false
                builtInZoomControls = false
                displayZoomControls = false
                mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                allowFileAccess = true
                allowContentAccess = true
                javaScriptCanOpenWindowsAutomatically = true
                cacheMode = WebSettings.LOAD_DEFAULT

                userAgentString = if (isDesktopMode) {
                    WebViewConfigHelper.DESKTOP_USER_AGENT
                } else {
                    WebViewConfigHelper.buildCleanMobileUserAgent(userAgentString)
                }
            }

            WebViewConfigHelper.configureCookies(this)

            // Set virtual viewport size for headless rendering (responsive mobile CSS & screenshots: 720x1520)
            measure(
                View.MeasureSpec.makeMeasureSpec(VIRTUAL_WIDTH, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(VIRTUAL_HEIGHT, View.MeasureSpec.EXACTLY)
            )
            layout(0, 0, VIRTUAL_WIDTH, VIRTUAL_HEIGHT)

            // Register Burp-style JS Fetch/XHR Response Interceptor Bridge for headless mode
            addJavascriptInterface(ResponseInterceptorManager.TermuxProxyJsBridge(), "TermuxProxyBridge")

            webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                    val isGoogleAuth = WebViewConfigHelper.isGoogleAuthOrAccountUrl(request?.url?.toString())
                    if (!isGoogleAuth && isAdBlock && request != null) {
                        if (AdBlocker.isAd(request.url)) {
                            return WebResourceResponse("text/plain", "UTF-8", java.io.ByteArrayInputStream(ByteArray(0)))
                        }
                    }
                    if (!isGoogleAuth) {
                        val intercepted = ResponseInterceptorManager.interceptWebViewRequest(request)
                        if (intercepted != null) {
                            return intercepted
                        }
                    }
                    return super.shouldInterceptRequest(view, request)
                }

                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                    super.onPageStarted(view, url, favicon)
                    if (!WebViewConfigHelper.isGoogleAuthOrAccountUrl(url) && ResponseInterceptorManager.shouldRunJsHook()) {
                        view?.evaluateJavascript(ResponseInterceptorManager.FETCH_XHR_HOOK_JS, null)
                    }
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    if (!WebViewConfigHelper.isGoogleAuthOrAccountUrl(url) && ResponseInterceptorManager.shouldRunJsHook()) {
                        view?.evaluateJavascript(ResponseInterceptorManager.FETCH_XHR_HOOK_JS, null)
                    }
                    WebViewConfigHelper.flushCookies()
                    this@HeadlessWebEngine.isLoading = false
                    this@HeadlessWebEngine.progress = 100
                    if (!url.isNullOrBlank()) {
                        this@HeadlessWebEngine.currentUrl = url
                    }
                    loadDeferred?.complete(true)
                }

                override fun onReceivedSslError(view: WebView?, handler: SslErrorHandler?, error: SslError?) {
                    if (ProxifyBridgeManager.isBrowserProxyActive()) {
                        handler?.proceed()
                    } else {
                        handler?.cancel()
                    }
                }

                override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
                    super.onReceivedError(view, request, error)
                    if (request?.isForMainFrame == true) {
                        this@HeadlessWebEngine.isLoading = false
                        loadDeferred?.complete(false)
                    }
                }

                override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
                    val didCrash = detail?.didCrash() ?: false
                    Log.w("HeadlessWebEngine", "Headless WebView render process exited (didCrash=$didCrash). Releasing safely...")
                    this@HeadlessWebEngine.isLoading = false
                    loadDeferred?.complete(false)
                    loadDeferred = null
                    destroyWebViewInstance(view)
                    if (this@HeadlessWebEngine.webView === view) {
                        this@HeadlessWebEngine.webView = null
                    }
                    return true
                }
            }

            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                    this@HeadlessWebEngine.progress = newProgress
                    this@HeadlessWebEngine.isLoading = newProgress < 100
                }

                override fun onReceivedTitle(view: WebView?, title: String?) {
                    if (!title.isNullOrBlank()) {
                        this@HeadlessWebEngine.currentTitle = title
                    }
                }
            }
        }

        webView = wv
        wv
    }

    private fun destroyWebViewInstance(wv: WebView?) {
        if (wv == null) return
        try {
            wv.stopLoading()
            wv.removeJavascriptInterface("TermuxProxyBridge")
            wv.clearHistory()
            wv.onPause()
            wv.destroy()
        } catch (e: Throwable) {
            Log.w("HeadlessWebEngine", "Safe destroy WebView error", e)
        }
    }

    fun releaseWebView() {
        val action = Runnable {
            loadDeferred?.complete(false)
            loadDeferred = null
            isLoading = false
            val wv = webView
            webView = null
            destroyWebViewInstance(wv)
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            action.run()
        } else {
            Handler(Looper.getMainLooper()).post(action)
        }
    }

    fun trimMemory(level: Int) {
        val action = Runnable {
            try {
                if (level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) {
                    webView?.clearCache(false)
                    webView?.freeMemory()
                }
                if (level >= ComponentCallbacks2.TRIM_MEMORY_MODERATE && !isLoading) {
                    releaseWebView()
                }
            } catch (e: Throwable) {
                Log.w("HeadlessWebEngine", "trimMemory error", e)
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            action.run()
        } else {
            Handler(Looper.getMainLooper()).post(action)
        }
    }

    override suspend fun openUrl(url: String, tabId: String?, waitForLoad: Boolean): Boolean {
        return withContext(Dispatchers.Main) {
            val wv = try { ensureWebView() } catch (e: Throwable) {
                Log.e("HeadlessWebEngine", "Unable to initialize headless WebView", e)
                return@withContext false
            }
            val formatted = when {
                url.startsWith("http://") || url.startsWith("https://") ||
                url.startsWith("file://") || url.startsWith("about:") -> url
                url.contains(".") && !url.contains(" ") -> "https://$url"
                else -> "https://www.google.com/search?q=" + java.net.URLEncoder.encode(url, "UTF-8")
            }

            currentUrl = formatted
            isLoading = true
            progress = 0

            loadDeferred?.complete(false)
            val deferred = CompletableDeferred<Boolean>()
            loadDeferred = deferred

            try {
                wv.loadUrl(formatted)
            } catch (e: Throwable) {
                Log.e("HeadlessWebEngine", "loadUrl failed", e)
                isLoading = false
                deferred.complete(false)
                return@withContext false
            }

            if (waitForLoad) {
                withTimeoutOrNull(15000) {
                    deferred.await()
                } ?: true
            } else {
                true
            }
        }
    }

    override suspend fun scroll(x: Int, y: Int, tabId: String?): Boolean {
        val script = when {
            y >= 900000 -> "window.scrollTo({top: document.body.scrollHeight, behavior: 'instant'}); true;"
            y <= -900000 -> "window.scrollTo({top: 0, behavior: 'instant'}); true;"
            else -> "window.scrollBy({left: $x, top: $y, behavior: 'instant'}); true;"
        }
        executeJs(script)
        return true
    }

    override suspend fun clickElement(selector: String, tabId: String?): Boolean {
        val script = ProToolsManager.buildSmartClickJs(selector)
        val result = executeJs(script)
        return result.contains("true")
    }

    override suspend fun fillInput(selector: String, text: String, tabId: String?): Boolean {
        val script = ProToolsManager.buildSmartFillInputJs(selector, text)
        val result = executeJs(script)
        return result.contains("true")
    }

    override suspend fun executeJs(script: String, tabId: String?): String {
        return withContext(Dispatchers.Main) {
            val wv = try { ensureWebView() } catch (e: Throwable) {
                return@withContext "{\"error\": \"WebView unavailable: ${e.message}\"}"
            }
            val deferred = CompletableDeferred<String>()
            try {
                wv.evaluateJavascript(script) { res ->
                    val clean = if (res != null && res.startsWith("\"") && res.endsWith("\"") && res.length >= 2) {
                        res.substring(1, res.length - 1)
                            .replace("\\\"", "\"")
                            .replace("\\n", "\n")
                            .replace("\\t", "\t")
                            .replace("\\\\", "\\")
                    } else {
                        res ?: "null"
                    }
                    deferred.complete(clean)
                }
            } catch (e: Throwable) {
                Log.e("HeadlessWebEngine", "evaluateJavascript failed", e)
                return@withContext "{\"error\": \"${e.message}\"}"
            }
            withTimeoutOrNull(10000) { deferred.await() } ?: "timeout"
        }
    }

    override suspend fun getPageSource(tabId: String?): String {
        return executeJs("document.documentElement ? document.documentElement.outerHTML : ''")
    }

    override suspend fun getPageText(tabId: String?): String {
        return executeJs("document.body ? document.body.innerText : ''")
    }

    override suspend fun takeScreenshot(tabId: String?): ByteArray? {
        return withContext(Dispatchers.Main) {
            val wv = try { ensureWebView() } catch (_: Throwable) { return@withContext null }
            var bitmap: Bitmap? = null
            try {
                val width = (if (wv.width > 0) wv.width else VIRTUAL_WIDTH).coerceIn(1, 1080)
                val height = (if (wv.height > 0) wv.height else VIRTUAL_HEIGHT).coerceIn(1, 2280)
                bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bitmap)
                wv.draw(canvas)
                val stream = ByteArrayOutputStream()
                bitmap.compress(Bitmap.CompressFormat.PNG, 85, stream)
                stream.toByteArray()
            } catch (e: Throwable) {
                Log.e("HeadlessWebEngine", "Screenshot capture failed", e)
                null
            } finally {
                try { bitmap?.recycle() } catch (_: Throwable) {}
            }
        }
    }

    override suspend fun getCookies(url: String?): String {
        val target = url ?: currentUrl
        val normalized = if (target.startsWith("http://", ignoreCase = true) || target.startsWith("https://", ignoreCase = true)) {
            target
        } else {
            "https://$target"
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
        return cookies
    }

    override suspend fun setCookie(url: String, cookieValue: String): Boolean {
        val normalized = if (url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true)) {
            url
        } else {
            "https://$url"
        }
        CookieManager.getInstance().setCookie(normalized, cookieValue)
        CookieManager.getInstance().flush()
        return true
    }

    override suspend fun clearCookies(): Boolean = try {
        val deferred = CompletableDeferred<Boolean>()
        CookieManager.getInstance().removeAllCookies { success ->
            try { CookieManager.getInstance().flush() } catch (_: Throwable) {}
            deferred.complete(success)
        }
        withTimeoutOrNull(3000) { deferred.await() } ?: true
    } catch (e: Throwable) {
        Log.w("HeadlessWebEngine", "clearCookies failed", e)
        false
    }

    override suspend fun goBack(tabId: String?): Boolean = withContext(Dispatchers.Main) {
        val wv = webView ?: return@withContext false
        if (wv.canGoBack()) {
            wv.goBack()
            true
        } else false
    }

    override suspend fun goForward(tabId: String?): Boolean = withContext(Dispatchers.Main) {
        val wv = webView ?: return@withContext false
        if (wv.canGoForward()) {
            wv.goForward()
            true
        } else false
    }

    override suspend fun reload(tabId: String?, waitForLoad: Boolean): Boolean {
        return openUrl(currentUrl, tabId, waitForLoad)
    }

    override suspend fun stopLoading(tabId: String?): Boolean = withContext(Dispatchers.Main) {
        webView?.stopLoading()
        isLoading = false
        true
    }

    override suspend fun createTab(url: String?): String {
        if (!url.isNullOrBlank()) {
            openUrl(url)
        }
        return "headless-main"
    }

    override suspend fun switchTab(tabId: String): Boolean = true

    override suspend fun closeTab(tabId: String): Boolean = true

    override suspend fun setDesktopMode(enabled: Boolean, tabId: String?): Boolean {
        isDesktopMode = enabled
        withContext(Dispatchers.Main) {
            webView?.let { wv ->
                val defaultUa = try {
                    WebSettings.getDefaultUserAgent(context)
                } catch (_: Throwable) {
                    null
                }
                WebViewConfigHelper.applyUserAgent(wv, enabled, defaultUa)
            }
        }
        return true
    }

    override suspend fun bypassCaptcha(tabId: String?): String {
        return executeJs(CaptchaBypasser.MANUAL_BYPASS_JS)
    }

    override suspend fun setAdBlock(enabled: Boolean): Boolean {
        isAdBlock = enabled
        return true
    }

    override fun isAdBlockEnabled(): Boolean = isAdBlock

    override suspend fun setFastMode(enabled: Boolean): Boolean {
        isFastMode = enabled
        withContext(Dispatchers.Main) {
            webView?.settings?.apply {
                loadsImagesAutomatically = !enabled
                blockNetworkImage = enabled
            }
        }
        return true
    }

    override fun isFastModeEnabled(): Boolean = isFastMode

    override fun getLogs(): List<CommandLogItem> = CommandLogger.getLogs()

    override fun clearCommandLogs() {
        CommandLogger.clear()
    }

    override fun toggleOverlay(show: Boolean?): Boolean = false

    override suspend fun getElement(selector: String, attribute: String?, tabId: String?): String {
        val script = DomInspector.buildGetElementJs(selector, attribute)
        return DomInspector.cleanJsonResult(executeJs(script, tabId))
    }

    override suspend fun getElements(selector: String, limit: Int, tabId: String?): String {
        val script = DomInspector.buildGetElementsJs(selector, limit)
        return DomInspector.cleanJsonResult(executeJs(script, tabId))
    }

    override fun getBrowserState(): Map<String, Any?> {
        return mapOf(
            "mode" to "headless",
            "url" to currentUrl,
            "title" to currentTitle,
            "progress" to progress,
            "loading" to isLoading,
            "fastMode" to isFastMode,
            "adblock" to isAdBlock,
            "desktopMode" to isDesktopMode,
            "viewport" to "${VIRTUAL_WIDTH}x${VIRTUAL_HEIGHT}",
            "width" to VIRTUAL_WIDTH,
            "height" to VIRTUAL_HEIGHT
        )
    }
}
