package com.example.util

import android.net.Uri
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

object AdBlocker {

    private val _blockedCount = MutableStateFlow(0L)
    val blockedCount = _blockedCount.asStateFlow()

    private val AD_HOSTS = setOf(
        "doubleclick.net",
        "googleadservices.com",
        "googlesyndication.com",
        "pagead2.googlesyndication.com",
        "adservice.google.com",
        "adservice.google.co.in",
        "amazon-adsystem.com",
        "adnxs.com",
        "criteo.com",
        "criteo.net",
        "rubiconproject.com",
        "taboola.com",
        "outbrain.com",
        "popads.net",
        "popcash.net",
        "adcolony.com",
        "unityads.unity3d.com",
        "applovin.com",
        "vungle.com",
        "chartboost.com",
        "inmobi.com",
        "flurry.com",
        "scorecardresearch.com",
        "quantserve.com",
        "advertising.com",
        "adroll.com",
        "smartadserver.com",
        "pubmatic.com",
        "casalemedia.com",
        "openx.net",
        "moatads.com",
        "bidswitch.net",
        "admob.com",
        "admob.co.in",
        "zergnet.com",
        "revcontent.com",
        "trafficjunky.com",
        "exoclick.com",
        "propellerads.com",
        "mgid.com",
        "adtrue.com",
        "adpushup.com"
    )

    private val AD_KEYWORDS = listOf(
        "/pagead/",
        "/ads/",
        "/ads.js",
        "/ad_banner",
        "/advertisement",
        "/adservice",
        "popup.js",
        "popunder.js",
        "banner_ads"
    )

    fun isAd(uri: Uri?): Boolean {
        if (uri == null) return false
        val host = uri.host?.lowercase() ?: return false
        val fullUrl = uri.toString().lowercase()

        for (adHost in AD_HOSTS) {
            if (host == adHost || host.endsWith(".$adHost")) {
                _blockedCount.update { it + 1 }
                return true
            }
        }

        for (kw in AD_KEYWORDS) {
            if (fullUrl.contains(kw)) {
                _blockedCount.update { it + 1 }
                return true
            }
        }

        return false
    }

    fun resetCount() {
        _blockedCount.value = 0L
    }

    // Injected CSS and JS to remove ad placeholders and banners from web pages
    val COSMETIC_AD_BLOCK_JS = """
        (function() {
            var style = document.getElementById('termux-adblock-style');
            if (!style) {
                style = document.createElement('style');
                style.id = 'termux-adblock-style';
                style.textContent = `
                    .ad, .ads, .ad-banner, .advertisement, ins.adsbygoogle,
                    [id^="google_ads"], [id*="banner-ad"], [class*="sponsored"],
                    .ad-container, #ad-wrapper, .popup-overlay, [class*="ad_wrapper"],
                    iframe[src*="doubleclick"], iframe[src*="googleadservices"] {
                        display: none !important;
                        visibility: hidden !important;
                        height: 0 !important;
                        width: 0 !important;
                        pointer-events: none !important;
                    }
                `;
                (document.head || document.documentElement).appendChild(style);
            }
            // Remove DOM ad nodes
            var adElements = document.querySelectorAll('ins.adsbygoogle, [id^="google_ads"], .ad-banner');
            adElements.forEach(function(el) { el.remove(); });
        })();
    """.trimIndent()
}
