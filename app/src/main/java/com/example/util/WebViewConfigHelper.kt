package com.example.util

import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebView
import java.net.URI
import java.net.URLDecoder

/**
 * Shared WebView configuration helpers ensuring Google / YouTube Sign-In,
 * third-party session cookies, clean Chrome User-Agent strings (without `; wv`),
 * and safe `intent://` fallback handling work reliably across UI & headless engines.
 */
object WebViewConfigHelper {

    const val FALLBACK_MOBILE_UA =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

    const val DESKTOP_USER_AGENT =
        "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    private val GOOGLE_AUTH_HOSTS = setOf(
        "accounts.google.com",
        "accounts.youtube.com",
        "myaccount.google.com",
        "gds.google.com",
        "ogs.google.com",
        "consent.google.com",
        "consent.youtube.com",
        "apis.google.com",
        "signin.google.com",
        "ssl.gstatic.com",
        "www.gstatic.com"
    )

    /**
     * Converts Android WebView's default User-Agent into a clean Chrome Mobile UA
     * by removing `; wv` and `Version/X.X` markers that cause Google / YouTube
     * Sign-In to reject or loop WebView logins.
     */
    fun buildCleanMobileUserAgent(defaultUa: String?): String {
        if (defaultUa.isNullOrBlank()) return FALLBACK_MOBILE_UA
        val cleaned = defaultUa
            .replace(Regex(";\\s*wv(?=\\))", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\bVersion/\\d+(?:\\.\\d+)*\\s*", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\s{2,}"), " ")
            .trim()
        return cleaned.ifBlank { FALLBACK_MOBILE_UA }
    }

    /**
     * Applies the appropriate clean mobile or desktop User-Agent to a WebView.
     */
    fun applyUserAgent(webView: WebView, desktopMode: Boolean, defaultUa: String? = null) {
        webView.settings.userAgentString = if (desktopMode) {
            DESKTOP_USER_AGENT
        } else {
            buildCleanMobileUserAgent(defaultUa ?: webView.settings.userAgentString)
        }
    }

    /**
     * Enables first-party and third-party cookies for cross-domain auth flows
     * such as `accounts.google.com` -> `accounts.youtube.com/accounts/SetSID` -> `m.youtube.com`.
     */
    fun configureCookies(webView: WebView) {
        try {
            val cm = CookieManager.getInstance()
            cm.setAcceptCookie(true)
            cm.setAcceptThirdPartyCookies(webView, true)
        } catch (_: Throwable) {}
    }

    fun flushCookies() {
        try {
            CookieManager.getInstance().flush()
        } catch (_: Throwable) {}
    }

    /**
     * Returns true if the URL belongs to Google/YouTube authentication or account endpoints
     * where script tampering, ad blocking, or auto-clickers must be skipped so login succeeds cleanly.
     */
    fun isGoogleAuthOrAccountUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val host = try {
            URI(url).host?.lowercase()
        } catch (_: Exception) {
            try {
                Uri.parse(url).host?.lowercase()
            } catch (_: Throwable) {
                null
            }
        } ?: return false

        return GOOGLE_AUTH_HOSTS.any { authHost ->
            host == authHost || host.endsWith(".$authHost")
        }
    }

    /**
     * Resolves an Android `intent://` URL into its HTTP/HTTPS fallback URL so WebView
     * stays inside the browser instead of failing with ERR_UNKNOWN_URL_SCHEME.
     */
    fun extractFallbackHttpUrlFromIntent(uriString: String): String? {
        if (!uriString.startsWith("intent://", ignoreCase = true)) return null

        val fallbackRegex = Regex("S\\.browser_fallback_url=([^;]+)")
        val fallbackEncoded = fallbackRegex.find(uriString)?.groupValues?.getOrNull(1)
        if (!fallbackEncoded.isNullOrBlank()) {
            return try {
                val decoded = URLDecoder.decode(fallbackEncoded, "UTF-8")
                if (decoded.startsWith("http://") || decoded.startsWith("https://")) decoded else null
            } catch (_: Exception) {
                null
            }
        }

        val schemeMatch = Regex("scheme=([a-zA-Z0-9+.-]+)").find(uriString)?.groupValues?.getOrNull(1)
        if (schemeMatch.equals("https", ignoreCase = true) || schemeMatch.equals("http", ignoreCase = true)) {
            val hostAndPath = uriString.substringAfter("intent://").substringBefore("#Intent")
            if (hostAndPath.isNotBlank()) {
                return "${schemeMatch!!.lowercase()}://$hostAndPath"
            }
        }
        return null
    }
}
