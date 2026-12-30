package com.example.ui.components

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.net.http.SslError
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.model.BrowserTab
import com.example.util.AdBlocker
import com.example.util.CaptchaBypasser
import com.example.util.ResponseInterceptorManager
import com.example.util.WebViewConfigHelper
import com.example.viewmodel.BrowserViewModel
import java.io.ByteArrayInputStream

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun BrowserWebView(
    tab: BrowserTab,
    viewModel: BrowserViewModel,
    renderEpoch: Int = 0,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isFastMode by viewModel.isFastMode.collectAsStateWithLifecycle()

    val webViewResult = remember(tab.id, renderEpoch) {
        var lastReportedProgress = -1
        try {
            val created = WebView(context).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )

                // Dark canvas background to prevent white flickering
                setBackgroundColor(0xFF0F172A.toInt())

                try {
                    settings.apply {
                        javaScriptEnabled = true
                        domStorageEnabled = true
                        databaseEnabled = true

                        // Wide viewport and overview mode optimizations
                        useWideViewPort = true
                        loadWithOverviewMode = true

                        // Disable image auto-loading if fast-mode is enabled
                        loadsImagesAutomatically = !viewModel.isFastMode.value
                        blockNetworkImage = viewModel.isFastMode.value

                        // Safe defaults across all Android GPUs & architectures (avoids native Chromium SIGSEGV on launch)
                        offscreenPreRaster = false
                        builtInZoomControls = true
                        displayZoomControls = false
                        mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                        allowFileAccess = true
                        allowContentAccess = true
                        javaScriptCanOpenWindowsAutomatically = true
                        setSupportMultipleWindows(false)
                        mediaPlaybackRequiresUserGesture = false
                        cacheMode = WebSettings.LOAD_DEFAULT

                        // Clean Chrome UA (removes '; wv' / 'Version/4.0') so Google & YouTube Sign-In succeed
                        userAgentString = if (tab.isDesktopMode) {
                            WebViewConfigHelper.DESKTOP_USER_AGENT
                        } else {
                            WebViewConfigHelper.buildCleanMobileUserAgent(userAgentString)
                        }
                    }
                } catch (e: Throwable) {
                    Log.w("BrowserWebView", "Non-fatal WebSettings init error", e)
                }

                // Enable first-party & third-party cookies (required for accounts.google.com -> youtube.com login)
                WebViewConfigHelper.configureCookies(this)

                // Register Burp-style JS Fetch/XHR Response Interceptor Bridge
                try {
                    addJavascriptInterface(ResponseInterceptorManager.TermuxProxyJsBridge(), "TermuxProxyBridge")
                } catch (e: Throwable) {
                    Log.w("BrowserWebView", "Failed to attach TermuxProxyBridge", e)
                }

                webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                    // Throttle intermediate progress updates to reduce Compose recomposition churn
                    if (newProgress == 0 || newProgress == 100 || kotlin.math.abs(newProgress - lastReportedProgress) >= 5) {
                        lastReportedProgress = newProgress
                        viewModel.updateTabState(
                            tabId = tab.id,
                            progress = newProgress,
                            isLoading = newProgress < 100
                        )
                    }
                }

                override fun onReceivedTitle(view: WebView?, title: String?) {
                    if (!title.isNullOrBlank()) {
                        viewModel.updateTabState(tabId = tab.id, title = title)
                    }
                }

                override fun onReceivedIcon(view: WebView?, icon: Bitmap?) {
                    // Favicon updated
                }

                override fun onJsAlert(view: WebView?, url: String?, message: String?, result: JsResult?): Boolean {
                    Log.d("BrowserWebView", "JS Alert from $url: $message")
                    result?.confirm()
                    return true
                }

                override fun onJsConfirm(view: WebView?, url: String?, message: String?, result: JsResult?): Boolean {
                    Log.d("BrowserWebView", "JS Confirm from $url: $message")
                    result?.confirm()
                    return true
                }

                override fun onJsPrompt(view: WebView?, url: String?, message: String?, defaultValue: String?, result: JsPromptResult?): Boolean {
                    Log.d("BrowserWebView", "JS Prompt from $url: $message")
                    result?.confirm(defaultValue ?: "")
                    return true
                }

                override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean {
                    if (consoleMessage != null) {
                        Log.d(
                            "BrowserWebView",
                            "console.${consoleMessage.messageLevel().name} (${consoleMessage.sourceId()}:${consoleMessage.lineNumber()}): ${consoleMessage.message().take(120)}"
                        )
                    }
                    return super.onConsoleMessage(consoleMessage)
                }
            }

            webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                    val reqUrl = request?.url?.toString()
                    val isGoogleAuth = WebViewConfigHelper.isGoogleAuthOrAccountUrl(reqUrl)

                    if (!isGoogleAuth && viewModel.isAdBlockEnabled.value && request != null) {
                        if (AdBlocker.isAd(request.url)) {
                            return WebResourceResponse(
                                "text/plain",
                                "UTF-8",
                                ByteArrayInputStream(ByteArray(0))
                            )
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
                    val isGoogleAuth = WebViewConfigHelper.isGoogleAuthOrAccountUrl(url)
                    if (!isGoogleAuth) {
                        // Avoid tampering with Google BotGuard / accounts.google.com auth scripts
                        view?.evaluateJavascript(CaptchaBypasser.STEALTH_JS, null)
                        if (ResponseInterceptorManager.shouldRunJsHook()) {
                            view?.evaluateJavascript(ResponseInterceptorManager.FETCH_XHR_HOOK_JS, null)
                        }
                    }

                    viewModel.updateTabState(
                        tabId = tab.id,
                        url = url,
                        isLoading = true,
                        progress = 10,
                        canGoBack = view?.canGoBack() ?: false,
                        canGoForward = view?.canGoForward() ?: false
                    )
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    val isGoogleAuth = WebViewConfigHelper.isGoogleAuthOrAccountUrl(url)
                    if (!isGoogleAuth) {
                        view?.evaluateJavascript(CaptchaBypasser.STEALTH_JS, null)
                        if (ResponseInterceptorManager.shouldRunJsHook()) {
                            view?.evaluateJavascript(ResponseInterceptorManager.FETCH_XHR_HOOK_JS, null)
                        }
                        if (viewModel.isAdBlockEnabled.value) {
                            view?.evaluateJavascript(AdBlocker.COSMETIC_AD_BLOCK_JS, null)
                        }
                        view?.evaluateJavascript(CaptchaBypasser.AUTO_SOLVE_JS, null)
                    }

                    // Persist Google / YouTube login cookies immediately across redirects & restarts
                    WebViewConfigHelper.flushCookies()

                    viewModel.updateTabState(
                        tabId = tab.id,
                        url = url,
                        title = view?.title,
                        isLoading = false,
                        progress = 100,
                        canGoBack = view?.canGoBack() ?: false,
                        canGoForward = view?.canGoForward() ?: false
                    )
                }

                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                    val urlStr = request?.url?.toString() ?: return false
                    if (urlStr.startsWith("http://", ignoreCase = true) ||
                        urlStr.startsWith("https://", ignoreCase = true) ||
                        urlStr.startsWith("about:", ignoreCase = true)
                    ) {
                        return false
                    }
                    // Keep YouTube / Google intent:// redirects inside WebView via fallback URL
                    val fallback = WebViewConfigHelper.extractFallbackHttpUrlFromIntent(urlStr)
                    if (fallback != null) {
                        view?.loadUrl(fallback)
                        return true
                    }
                    return true
                }

                override fun onReceivedSslError(view: WebView?, handler: SslErrorHandler?, error: SslError?) {
                    // Safe proceed for dev/emulator environments
                    handler?.proceed()
                }

                override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
                    super.onReceivedError(view, request, error)
                    if (request?.isForMainFrame == true) {
                        viewModel.updateTabState(tab.id, isLoading = false)
                    }
                }

                override fun onReceivedHttpError(view: WebView?, request: WebResourceRequest?, errorResponse: WebResourceResponse?) {
                    super.onReceivedHttpError(view, request, errorResponse)
                }

                // CRITICAL FOR EMULATOR & MESA RENDERNODE FAILURES:
                // Returning true prevents Android from crashing the entire app if Mesa render process exits!
                override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
                    val didCrash = detail?.didCrash() ?: false
                    Log.w("BrowserWebView", "WebView render process exited (didCrash=$didCrash). Recovering safely...")
                    try {
                        (view?.parent as? ViewGroup)?.removeView(view)
                        view?.destroy()
                    } catch (e: Exception) {
                        Log.e("BrowserWebView", "Error cleaning up crashed WebView", e)
                    }
                    viewModel.handleRenderProcessGone(tab.id)
                    return true // Handled! Prevents app crash
                }
            }

            try {
                loadUrl(tab.url)
            } catch (e: Throwable) {
                Log.e("BrowserWebView", "Initial loadUrl failed", e)
            }
        }
            created to null
        } catch (e: Throwable) {
            Log.e("BrowserWebView", "WebView initialization failed", e)
            null to (e.message ?: e.javaClass.simpleName)
        }
    }

    val webView = webViewResult.first
    val webViewError = webViewResult.second

    if (webView == null) {
        Column(
            modifier = modifier
                .fillMaxSize()
                .background(Color(0xFF0F172A))
                .padding(24.dp)
                .testTag("browser_webview_fallback"),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = "WebView Engine Unavailable",
                color = Color.White,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = webViewError ?: "Android System WebView could not initialize.",
                color = Color(0xFFCBD5E1),
                fontSize = 12.sp,
                textAlign = TextAlign.Center,
                fontFamily = FontFamily.Monospace
            )
            Spacer(modifier = Modifier.height(16.dp))
            Button(
                onClick = { viewModel.handleRenderProcessGone(tab.id) },
                modifier = Modifier.testTag("webview_retry_button")
            ) {
                Text("Retry WebView")
            }
        }
        return
    }

    DisposableEffect(tab.id, renderEpoch) {
        viewModel.registerWebView(tab.id, webView)
        onDispose {
            viewModel.unregisterWebView(tab.id, webView)
            try {
                webView.stopLoading()
                (webView.parent as? ViewGroup)?.removeView(webView)
                webView.removeJavascriptInterface("TermuxProxyBridge")
                webView.webChromeClient = null
                webView.webViewClient = WebViewClient()
                webView.onPause()
                webView.destroy()
            } catch (e: Throwable) {
                Log.w("BrowserWebView", "Error destroying WebView on dispose", e)
            }
        }
    }

    LaunchedEffect(webView, isFastMode) {
        try {
            webView.settings.loadsImagesAutomatically = !isFastMode
            webView.settings.blockNetworkImage = isFastMode
        } catch (_: Throwable) {}
    }

    AndroidView(
        factory = { webView },
        modifier = modifier
            .fillMaxSize()
            .testTag("browser_webview_${tab.id}")
    )
}
