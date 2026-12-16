package com.example.util

object CaptchaBypasser {

    // Anti-bot stealth script to prevent Cloudflare, Amazon, Google from flagging WebView as a bot
    val STEALTH_JS = """
        (function() {
            try {
                // Delete webdriver indicator
                delete Object.getPrototypeOf(navigator).webdriver;
                Object.defineProperty(navigator, 'webdriver', { get: () => undefined });
                
                // Emulate Chrome runtime
                window.chrome = {
                    app: { isInstalled: false },
                    webstore: { onInstallStageChanged: {}, onDownloadProgress: {} },
                    runtime: { PlatformOs: { ANDROID: 'android' } }
                };

                // Spoof plugins & languages
                Object.defineProperty(navigator, 'plugins', {
                    get: () => [1, 2, 3, 4, 5]
                });
                Object.defineProperty(navigator, 'languages', {
                    get: () => ['en-US', 'en', 'hi']
                });
            } catch (e) {}
        })();
    """.trimIndent()

    // Automatic solver script for Turnstile & reCAPTCHA checkboxes
    val AUTO_SOLVE_JS = """
        (function() {
            if (window._captchaSolverInstalled) return;
            window._captchaSolverInstalled = true;

            function triggerClick(el) {
                if (!el) return false;
                var evtDown = new MouseEvent('mousedown', { bubbles: true, cancelable: true, view: window });
                var evtUp = new MouseEvent('mouseup', { bubbles: true, cancelable: true, view: window });
                var evtClick = new MouseEvent('click', { bubbles: true, cancelable: true, view: window });
                el.dispatchEvent(evtDown);
                el.dispatchEvent(evtUp);
                el.dispatchEvent(evtClick);
                return true;
            }

            function trySolveTurnstile() {
                // 1. Cloudflare Turnstile Box
                var turnstileFrames = document.querySelectorAll('iframe[src*="challenges.cloudflare.com"], iframe[src*="turnstile"]');
                turnstileFrames.forEach(function(frame) {
                    try {
                        var doc = frame.contentDocument || frame.contentWindow.document;
                        if (doc) {
                            var cb = doc.querySelector('input[type="checkbox"], #cf-stage, .ctp-checkbox-label');
                            if (cb) triggerClick(cb);
                        }
                    } catch(e) {}
                });

                var directCb = document.querySelector('.cf-turnstile input[type="checkbox"], #cf-turnstile-wrapper');
                if (directCb) triggerClick(directCb);
            }

            function trySolveRecaptcha() {
                // 2. Google reCAPTCHA
                var recaptchaFrames = document.querySelectorAll('iframe[src*="recaptcha/api2/anchor"]');
                recaptchaFrames.forEach(function(frame) {
                    try {
                        var doc = frame.contentDocument || frame.contentWindow.document;
                        if (doc) {
                            var cb = doc.querySelector('#recaptcha-anchor, .recaptcha-checkbox');
                            if (cb && !cb.getAttribute('aria-checked')) triggerClick(cb);
                        }
                    } catch(e) {}
                });
            }

            // Periodic check every 1 second for 15 seconds
            var count = 0;
            var timer = setInterval(function() {
                count++;
                trySolveTurnstile();
                trySolveRecaptcha();
                if (count > 15) clearInterval(timer);
            }, 1000);
        })();
    """.trimIndent()

    val MANUAL_BYPASS_JS = """
        (function() {
            var found = 'none';
            function triggerClick(el) {
                if (!el) return false;
                var evt = new MouseEvent('click', { bubbles: true, cancelable: true, view: window });
                el.dispatchEvent(evt);
                return true;
            }

            // Cloudflare
            var cf = document.querySelector('.cf-turnstile input, #cf-stage, iframe[src*="cloudflare"]');
            if (cf) {
                triggerClick(cf);
                found = 'cloudflare';
            }

            // Recaptcha
            var rc = document.querySelector('.g-recaptcha, iframe[src*="recaptcha"]');
            if (rc) {
                triggerClick(rc);
                found = 'recaptcha';
            }

            return JSON.stringify({ status: 'ok', detected: found });
        })();
    """.trimIndent()
}
