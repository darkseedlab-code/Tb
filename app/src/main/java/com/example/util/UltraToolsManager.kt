package com.example.util

import com.example.server.BrowserController
import java.util.concurrent.ConcurrentHashMap

/**
 * Ultra-Pro v5.0 Browser DOM, QA, Accessibility, SEO, Visual Control, Storage,
 * Bookmark Vault, JS Snippet Library & Automation Macro Engine.
 */
object UltraToolsManager {

    data class BookmarkEntry(
        val name: String,
        val url: String,
        val createdAtMs: Long = System.currentTimeMillis()
    )

    data class SnippetEntry(
        val name: String,
        val code: String,
        val createdAtMs: Long = System.currentTimeMillis()
    )

    data class MacroEntry(
        val name: String,
        val steps: List<String>,
        val createdAtMs: Long = System.currentTimeMillis()
    )

    private val bookmarks = ConcurrentHashMap<String, BookmarkEntry>()
    private val snippets = ConcurrentHashMap<String, SnippetEntry>()
    private val macros = ConcurrentHashMap<String, MacroEntry>()

    private fun esc(s: String): String = ProToolsManager.escapeJsString(s)

    private fun cleanName(raw: String): String =
        raw.trim().replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "default" }

    // =========================================================================
    // A. DEEP DOM, CONTENT, ACCESSIBILITY & SEO EXTRACTORS (20 tools)
    // =========================================================================

    fun buildHeadingsJs(full: Boolean = false): String {
        val lim = if (full) 5000 else 200
        return """
        (function(){
            var list = [];
            document.querySelectorAll('h1,h2,h3,h4,h5,h6').forEach(function(el, idx){
                if (list.length >= $lim) return;
                list.push({ index: idx+1, level: parseInt(el.tagName.substring(1),10), tag: el.tagName.toLowerCase(), id: el.id || '', text: (el.innerText || el.textContent || '').trim().replace(/\s+/g,' ').substring(0, ${if (full) 2000 else 180}) });
            });
            return JSON.stringify({ status:'ok', url: location.href, count: list.length, headings: list });
        })();
    """.trimIndent()
    }

    fun buildScriptsJs(): String = """
        (function(){
            var list = [];
            document.querySelectorAll('script').forEach(function(s, i){
                if (list.length >= 200) return;
                list.push({
                    index: i+1,
                    src: s.src || '',
                    type: s.type || 'text/javascript',
                    async: !!s.async,
                    defer: !!s.defer,
                    integrity: s.integrity || '',
                    inlineChars: s.src ? 0 : (s.textContent || '').length
                });
            });
            return JSON.stringify({ status:'ok', url: location.href, count: list.length, scripts: list });
        })();
    """.trimIndent()

    fun buildStylesJs(): String = """
        (function(){
            var links = [];
            document.querySelectorAll('link[rel~="stylesheet"]').forEach(function(l, i){
                links.push({ index: i+1, href: l.href || '', media: l.media || 'all', disabled: !!l.disabled });
            });
            var inlineCount = document.querySelectorAll('style').length;
            var inlineChars = 0;
            document.querySelectorAll('style').forEach(function(st){ inlineChars += (st.textContent || '').length; });
            return JSON.stringify({ status:'ok', url: location.href, stylesheetCount: links.length, inlineStyleBlocks: inlineCount, inlineStyleChars: inlineChars, stylesheets: links });
        })();
    """.trimIndent()

    fun buildIframesJs(): String = """
        (function(){
            var list = [];
            document.querySelectorAll('iframe').forEach(function(f, i){
                var r = f.getBoundingClientRect();
                list.push({
                    index: i+1, src: f.src || '', id: f.id || '', name: f.name || '',
                    title: f.title || '', sandbox: f.getAttribute('sandbox') || '',
                    allow: f.getAttribute('allow') || '', width: Math.round(r.width), height: Math.round(r.height)
                });
            });
            return JSON.stringify({ status:'ok', url: location.href, count: list.length, iframes: list });
        })();
    """.trimIndent()

    fun buildVideosJs(): String = """
        (function(){
            var media = [];
            document.querySelectorAll('video, audio').forEach(function(m, i){
                var srcs = [];
                if (m.currentSrc) srcs.push(m.currentSrc);
                if (m.src && srcs.indexOf(m.src) === -1) srcs.push(m.src);
                m.querySelectorAll('source').forEach(function(s){ if (s.src && srcs.indexOf(s.src) === -1) srcs.push(s.src); });
                media.push({ index: i+1, tag: m.tagName.toLowerCase(), sources: srcs, duration: isFinite(m.duration) ? Math.round(m.duration) : 0, paused: !!m.paused, muted: !!m.muted, poster: m.poster || '' });
            });
            return JSON.stringify({ status:'ok', url: location.href, count: media.length, media: media });
        })();
    """.trimIndent()

    fun buildSvgsJs(): String = """
        (function(){
            var list = [];
            document.querySelectorAll('svg').forEach(function(s, i){
                if (list.length >= 150) return;
                var r = s.getBoundingClientRect();
                list.push({ index: i+1, id: s.id || '', viewBox: s.getAttribute('viewBox') || '', width: Math.round(r.width), height: Math.round(r.height), paths: s.querySelectorAll('path,circle,rect,polygon,line').length });
            });
            return JSON.stringify({ status:'ok', url: location.href, count: list.length, svgs: list });
        })();
    """.trimIndent()

    fun buildFontsJs(): String = """
        (function(){
            var list = [];
            if (document.fonts && document.fonts.forEach) {
                document.fonts.forEach(function(f){
                    list.push({ family: f.family, weight: f.weight, style: f.style, status: f.status });
                });
            }
            var bodyFont = '';
            try { bodyFont = getComputedStyle(document.body).fontFamily || ''; } catch(e){}
            return JSON.stringify({ status:'ok', url: location.href, bodyFont: bodyFont, count: list.length, fonts: list.slice(0, 120) });
        })();
    """.trimIndent()

    fun buildCommentsJs(): String = """
        (function(){
            var list = [];
            try {
                var w = document.createTreeWalker(document, NodeFilter.SHOW_COMMENT, null, false);
                var n;
                while ((n = w.nextNode()) && list.length < 150) {
                    var t = (n.nodeValue || '').trim();
                    if (t) list.push(t.substring(0, 300));
                }
            } catch(e){}
            return JSON.stringify({ status:'ok', url: location.href, count: list.length, comments: list });
        })();
    """.trimIndent()

    fun buildHiddenJs(): String = """
        (function(){
            var inputs = [];
            document.querySelectorAll('input[type="hidden"]').forEach(function(el, i){
                inputs.push({ index: i+1, name: el.name || '', id: el.id || '', value: (el.value || '').substring(0, 180) });
            });
            var hiddenNodes = 0;
            document.querySelectorAll('[hidden], [aria-hidden="true"]').forEach(function(){ hiddenNodes++; });
            return JSON.stringify({ status:'ok', url: location.href, hiddenInputCount: inputs.length, hiddenAttrNodes: hiddenNodes, hiddenInputs: inputs.slice(0, 100) });
        })();
    """.trimIndent()

    fun buildAriaJs(): String = """
        (function(){
            var list = [];
            document.querySelectorAll('[role], [aria-label], [aria-labelledby], main, nav, header, footer, aside').forEach(function(el){
                if (list.length >= 150) return;
                list.push({
                    tag: el.tagName.toLowerCase(),
                    role: el.getAttribute('role') || '',
                    ariaLabel: el.getAttribute('aria-label') || '',
                    id: el.id || '',
                    text: (el.innerText || '').trim().replace(/\s+/g,' ').substring(0, 80)
                });
            });
            return JSON.stringify({ status:'ok', url: location.href, count: list.length, landmarks: list });
        })();
    """.trimIndent()

    fun buildA11yAuditJs(): String = """
        (function(){
            var issues = [];
            var imgsNoAlt = 0;
            document.querySelectorAll('img').forEach(function(i){ if (!i.hasAttribute('alt') || !i.getAttribute('alt').trim()) imgsNoAlt++; });
            if (imgsNoAlt > 0) issues.push({ severity:'WARN', rule:'img-alt', count: imgsNoAlt, msg: imgsNoAlt + ' image(s) missing alt text' });
            var unlabeledInputs = 0;
            document.querySelectorAll('input:not([type="hidden"]):not([type="submit"]):not([type="button"]), select, textarea').forEach(function(el){
                var hasLabel = !!(el.getAttribute('aria-label') || el.getAttribute('aria-labelledby') || el.placeholder || (el.id && document.querySelector('label[for="' + el.id + '"]')) || el.closest('label'));
                if (!hasLabel) unlabeledInputs++;
            });
            if (unlabeledInputs > 0) issues.push({ severity:'HIGH', rule:'input-label', count: unlabeledInputs, msg: unlabeledInputs + ' form field(s) missing accessible label' });
            var emptyButtons = 0;
            document.querySelectorAll('button, a[href]').forEach(function(el){
                var txt = ((el.innerText || '') + (el.getAttribute('aria-label') || '') + (el.getAttribute('title') || '')).trim();
                var hasImgAlt = !!(el.querySelector('img[alt]:not([alt=""])'));
                if (!txt && !hasImgAlt) emptyButtons++;
            });
            if (emptyButtons > 0) issues.push({ severity:'WARN', rule:'empty-interactive', count: emptyButtons, msg: emptyButtons + ' link/button(s) have no accessible name' });
            var lang = document.documentElement.lang || '';
            if (!lang) issues.push({ severity:'WARN', rule:'html-lang', count: 1, msg: '<html> tag missing lang attribute' });
            var h1Count = document.querySelectorAll('h1').length;
            if (h1Count === 0) issues.push({ severity:'INFO', rule:'h1-present', count: 1, msg: 'Page has no <h1> heading' });
            var posTab = document.querySelectorAll('[tabindex]:not([tabindex="0"]):not([tabindex="-1"])').length;
            if (posTab > 0) issues.push({ severity:'WARN', rule:'positive-tabindex', count: posTab, msg: posTab + ' element(s) use positive tabindex' });
            var score = Math.max(0, 100 - (unlabeledInputs * 8) - (imgsNoAlt * 3) - (emptyButtons * 3) - (lang ? 0 : 8) - (h1Count === 0 ? 5 : 0));
            return JSON.stringify({ status:'ok', url: location.href, score: score, lang: lang, h1Count: h1Count, issueCount: issues.length, issues: issues });
        })();
    """.trimIndent()

    fun buildSeoAuditJs(): String = """
        (function(){
            var title = (document.title || '').trim();
            var descEl = document.querySelector('meta[name="description"]');
            var desc = descEl ? (descEl.getAttribute('content') || '').trim() : '';
            var canonical = (document.querySelector('link[rel="canonical"]') || {}).href || '';
            var viewport = (document.querySelector('meta[name="viewport"]') || {}).content || '';
            var robots = (document.querySelector('meta[name="robots"]') || {}).content || '';
            var ogTitle = (document.querySelector('meta[property="og:title"]') || {}).content || '';
            var ogImage = (document.querySelector('meta[property="og:image"]') || {}).content || '';
            var h1s = document.querySelectorAll('h1').length;
            var ldJson = document.querySelectorAll('script[type="application/ld+json"]').length;
            var checks = [];
            var score = 100;
            if (!title) { checks.push('FAIL: Missing <title>'); score -= 20; }
            else if (title.length < 15 || title.length > 65) { checks.push('WARN: Title length ' + title.length + ' (ideal 15-65)'); score -= 8; }
            else checks.push('PASS: Title length (' + title.length + ' chars)');
            if (!desc) { checks.push('FAIL: Missing meta description'); score -= 15; }
            else if (desc.length < 50 || desc.length > 165) { checks.push('WARN: Description length ' + desc.length + ' (ideal 50-165)'); score -= 6; }
            else checks.push('PASS: Meta description (' + desc.length + ' chars)');
            if (!canonical) { checks.push('WARN: Missing canonical link'); score -= 8; } else checks.push('PASS: Canonical present');
            if (!viewport) { checks.push('WARN: Missing mobile viewport meta'); score -= 10; } else checks.push('PASS: Mobile viewport set');
            if (h1s !== 1) { checks.push('WARN: H1 count is ' + h1s + ' (ideal 1)'); score -= 7; } else checks.push('PASS: Single H1 heading');
            if (!ogTitle || !ogImage) { checks.push('INFO: Incomplete OpenGraph tags'); score -= 5; } else checks.push('PASS: OpenGraph ready');
            return JSON.stringify({
                status:'ok', url: location.href, score: Math.max(0, score),
                title: title, description: desc, canonical: canonical, viewport: viewport,
                robots: robots, h1Count: h1s, ldJsonCount: ldJson, checks: checks
            });
        })();
    """.trimIndent()

    fun buildWordCountJs(): String = """
        (function(){
            var txt = (document.body && document.body.innerText ? document.body.innerText : '').trim();
            var words = txt ? txt.split(/\s+/).filter(Boolean) : [];
            var sentences = txt ? txt.split(/[.!?]+/).filter(function(s){ return s.trim().length > 0; }).length : 0;
            var freq = {};
            words.forEach(function(w){
                var k = w.toLowerCase().replace(/[^a-z0-9]/g,'');
                if (k.length >= 4) freq[k] = (freq[k] || 0) + 1;
            });
            var top = Object.keys(freq).sort(function(a,b){ return freq[b]-freq[a]; }).slice(0,15).map(function(k){ return { word:k, count:freq[k] }; });
            return JSON.stringify({
                status:'ok', url: location.href, words: words.length, chars: txt.length,
                sentences: sentences, readingTimeMin: Math.max(1, Math.ceil(words.length / 220)), topKeywords: top
            });
        })();
    """.trimIndent()

    fun buildRssAndManifestJs(): String = """
        (function(){
            var feeds = [];
            document.querySelectorAll('link[type*="rss"], link[type*="atom"], link[type="application/feed+json"]').forEach(function(l){
                feeds.push({ title: l.title || '', type: l.type || '', href: l.href || '' });
            });
            var man = document.querySelector('link[rel="manifest"]');
            var theme = document.querySelector('meta[name="theme-color"]');
            return JSON.stringify({
                status:'ok', url: location.href,
                feedCount: feeds.length, feeds: feeds,
                manifestHref: man ? (man.href || '') : '',
                themeColor: theme ? (theme.content || '') : '',
                hasServiceWorkerApi: ('serviceWorker' in navigator)
            });
        })();
    """.trimIndent()

    fun buildGlobalsJs(): String = """
        (function(){
            var std = new Set(['window','self','document','name','location','customElements','history','navigation','locationbar','menubar','personalbar','scrollbars','statusbar','toolbar','status','closed','frames','length','top','opener','parent','frameElement','navigator','origin','external','screen','innerWidth','innerHeight','scrollX','pageXOffset','scrollY','pageYOffset','visualViewport','screenX','screenY','outerWidth','outerHeight','devicePixelRatio','clientInformation','screenLeft','screenTop','styleMedia','onsearch','trustedTypes','performance','onappinstalled','onbeforeinstallprompt','crypto','indexedDB','sessionStorage','localStorage','caches','cookieStore','scheduler','chrome','alert','confirm','prompt','fetch','setTimeout','setInterval','clearTimeout','clearInterval','atob','btoa','console']);
            var custom = [];
            try {
                Object.keys(window).forEach(function(k){
                    if (!std.has(k) && !k.startsWith('on') && !k.startsWith('webkit') && !k.startsWith('__tb')) {
                        custom.push({ name: k, type: typeof window[k] });
                    }
                });
            } catch(e){}
            return JSON.stringify({ status:'ok', url: location.href, count: custom.length, globals: custom.slice(0, 150) });
        })();
    """.trimIndent()

    fun buildCookiesJsInfo(): String = """
        (function(){
            var raw = document.cookie || '';
            var items = raw ? raw.split(';').map(function(p){
                var idx = p.indexOf('=');
                return idx > -1 ? { name: p.slice(0,idx).trim(), valueLen: p.slice(idx+1).trim().length } : null;
            }).filter(Boolean) : [];
            return JSON.stringify({ status:'ok', url: location.href, count: items.length, totalBytes: raw.length, cookies: items });
        })();
    """.trimIndent()

    // =========================================================================
    // B. ADVANCED BROWSER INTERACTION, VISUAL QA & DOM MANIPULATION (22 tools)
    // =========================================================================

    fun buildClickTextJs(text: String): String {
        val t = esc(text.lowercase())
        return """
            (function(){
                var needle = '$t';
                var els = document.querySelectorAll('a, button, [role="button"], input[type="submit"], input[type="button"], summary, label');
                for (var i=0; i<els.length; i++){
                    var el = els[i];
                    var label = ((el.innerText || el.textContent || el.value || el.getAttribute('aria-label') || '')).trim().toLowerCase();
                    if (label.indexOf(needle) !== -1) {
                        el.scrollIntoView({ behavior:'instant', block:'center' });
                        el.click();
                        return JSON.stringify({ status:'ok', clicked:true, tag: el.tagName.toLowerCase(), text: label.substring(0,80) });
                    }
                }
                return JSON.stringify({ status:'error', clicked:false, message:'No clickable element matching text' });
            })();
        """.trimIndent()
    }

    fun buildClickAllJs(selector: String, maxClicks: Int = 20): String {
        val s = esc(selector)
        val cap = maxClicks.coerceIn(1, 50)
        return """
            (function(){
                var els = document.querySelectorAll('$s');
                var n = Math.min(els.length, $cap);
                for (var i=0; i<n; i++){ try { els[i].click(); } catch(e){} }
                return JSON.stringify({ status:'ok', matched: els.length, clicked: n });
            })();
        """.trimIndent()
    }

    fun buildClearInputJs(selector: String): String {
        val s = esc(selector)
        return """
            (function(){
                var el = document.querySelector('$s');
                if (!el) return JSON.stringify({ status:'error', message:'Element not found' });
                el.focus();
                el.value = '';
                el.dispatchEvent(new Event('input', { bubbles:true }));
                el.dispatchEvent(new Event('change', { bubbles:true }));
                return JSON.stringify({ status:'ok', cleared:true, selector:'$s' });
            })();
        """.trimIndent()
    }

    fun buildFocusBlurJs(selector: String, focus: Boolean): String {
        val s = esc(selector)
        return """
            (function(){
                var el = '$s' ? document.querySelector('$s') : document.activeElement;
                if (!el) return JSON.stringify({ status:'error', message:'Element not found' });
                if ($focus) el.focus(); else el.blur();
                return JSON.stringify({ status:'ok', action: $focus ? 'focus' : 'blur', tag: el.tagName.toLowerCase() });
            })();
        """.trimIndent()
    }

    fun buildCheckJs(selector: String, checked: Boolean): String {
        val s = esc(selector)
        return """
            (function(){
                var el = document.querySelector('$s');
                if (!el) return JSON.stringify({ status:'error', message:'Checkbox/radio not found' });
                el.checked = $checked;
                el.dispatchEvent(new Event('input', { bubbles:true }));
                el.dispatchEvent(new Event('change', { bubbles:true }));
                return JSON.stringify({ status:'ok', selector:'$s', checked: !!el.checked });
            })();
        """.trimIndent()
    }

    fun buildMouseEventJs(selector: String, eventName: String): String {
        val s = esc(selector)
        val ev = esc(eventName)
        return """
            (function(){
                var el = document.querySelector('$s');
                if (!el) return JSON.stringify({ status:'error', message:'Element not found' });
                el.scrollIntoView({ behavior:'instant', block:'center' });
                el.dispatchEvent(new MouseEvent('$ev', { bubbles:true, cancelable:true, view:window }));
                return JSON.stringify({ status:'ok', event:'$ev', tag: el.tagName.toLowerCase() });
            })();
        """.trimIndent()
    }

    fun buildScrollPercentJs(percent: Int): String {
        val p = percent.coerceIn(0, 100)
        return """
            (function(){
                var maxY = Math.max(0, (document.documentElement.scrollHeight || document.body.scrollHeight) - window.innerHeight);
                var y = Math.round((maxY * $p) / 100);
                window.scrollTo(0, y);
                return JSON.stringify({ status:'ok', percent: $p, scrollY: y, maxY: maxY });
            })();
        """.trimIndent()
    }

    fun buildScrollPosJs(): String = """
        (function(){
            var docH = Math.max(document.documentElement.scrollHeight || 0, document.body ? document.body.scrollHeight : 0);
            var maxY = Math.max(1, docH - window.innerHeight);
            var pct = Math.min(100, Math.round((window.scrollY / maxY) * 100));
            return JSON.stringify({ status:'ok', scrollX: Math.round(window.scrollX), scrollY: Math.round(window.scrollY), viewportW: window.innerWidth, viewportH: window.innerHeight, docHeight: docH, percent: pct });
        })();
    """.trimIndent()

    fun buildZoomJs(level: String): String {
        val z = if (level.equals("reset", true)) "1" else (level.toDoubleOrNull()?.coerceIn(0.25, 3.0)?.toString() ?: "1")
        return """
            (function(){
                document.documentElement.style.zoom = '$z';
                return JSON.stringify({ status:'ok', zoom: '$z' });
            })();
        """.trimIndent()
    }

    fun buildDarkModeJs(enable: Boolean): String = """
        (function(){
            var id = '__tb_darkmode_style';
            var old = document.getElementById(id);
            if (!$enable) { if (old) old.remove(); return JSON.stringify({ status:'ok', darkMode:false }); }
            if (!old) {
                var s = document.createElement('style');
                s.id = id;
                s.textContent = 'html { filter: invert(0.92) hue-rotate(180deg) !important; background: #111 !important; } img, video, picture, canvas, iframe { filter: invert(1) hue-rotate(180deg) !important; }';
                (document.head || document.documentElement).appendChild(s);
            }
            return JSON.stringify({ status:'ok', darkMode:true });
        })();
    """.trimIndent()

    fun buildReaderModeJs(enable: Boolean): String = """
        (function(){
            var id = '__tb_reader_style';
            var old = document.getElementById(id);
            if (!$enable) { if (old) old.remove(); return JSON.stringify({ status:'ok', readerMode:false }); }
            if (!old) {
                var s = document.createElement('style');
                s.id = id;
                s.textContent = 'nav, aside, footer, header, [role="banner"], [role="navigation"], .ad, .ads, .sidebar { display:none !important; } body { max-width: 720px !important; margin: 24px auto !important; padding: 16px !important; font-size: 18px !important; line-height: 1.7 !important; background:#faf9f6 !important; color:#1f1f1f !important; }';
                (document.head || document.documentElement).appendChild(s);
            }
            return JSON.stringify({ status:'ok', readerMode:true });
        })();
    """.trimIndent()

    fun buildOutlineDebugJs(enable: Boolean): String = """
        (function(){
            var id = '__tb_outline_style';
            var old = document.getElementById(id);
            if (!$enable) { if (old) old.remove(); return JSON.stringify({ status:'ok', outline:false }); }
            if (!old) {
                var s = document.createElement('style');
                s.id = id;
                s.textContent = '* { outline: 1px solid rgba(0, 200, 255, 0.35) !important; } div, section, article, main { outline: 1px solid rgba(255, 100, 0, 0.45) !important; }';
                (document.head || document.documentElement).appendChild(s);
            }
            return JSON.stringify({ status:'ok', outline:true });
        })();
    """.trimIndent()

    fun buildVisibilityJs(selector: String, action: String): String {
        val s = esc(selector)
        return """
            (function(){
                var els = document.querySelectorAll('$s');
                els.forEach(function(el){
                    if ('$action' === 'hide') el.style.display = 'none';
                    else if ('$action' === 'show') el.style.display = '';
                    else if ('$action' === 'remove') el.remove();
                });
                return JSON.stringify({ status:'ok', action:'$action', selector:'$s', affected: els.length });
            })();
        """.trimIndent()
    }

    fun buildDomMutateJs(selector: String, mode: String, keyOrAttr: String, value: String): String {
        val s = esc(selector)
        val k = esc(keyOrAttr)
        val v = esc(value)
        return """
            (function(){
                var el = document.querySelector('$s');
                if (!el) return JSON.stringify({ status:'error', message:'Element not found' });
                if ('$mode' === 'attr') el.setAttribute('$k', '$v');
                else if ('$mode' === 'text') el.textContent = '$v';
                else if ('$mode' === 'html') el.innerHTML = '$v';
                return JSON.stringify({ status:'ok', mode:'$mode', selector:'$s' });
            })();
        """.trimIndent()
    }

    fun buildInjectJsUrlJs(scriptUrl: String): String {
        val u = esc(scriptUrl)
        return """
            (function(){
                var s = document.createElement('script');
                s.src = '$u';
                s.async = true;
                (document.head || document.documentElement).appendChild(s);
                return JSON.stringify({ status:'ok', injected:'$u' });
            })();
        """.trimIndent()
    }

    fun buildPageIdentityJs(): String = """
        (function(){
            return JSON.stringify({
                status:'ok',
                title: document.title || '',
                url: location.href || '',
                origin: location.origin || '',
                protocol: location.protocol || '',
                readyState: document.readyState || '',
                characterSet: document.characterSet || '',
                viewportW: window.innerWidth,
                viewportH: window.innerHeight,
                screenW: screen.width,
                screenH: screen.height,
                dpr: window.devicePixelRatio || 1,
                userAgent: navigator.userAgent || '',
                language: navigator.language || '',
                onLine: !!navigator.onLine,
                cookieEnabled: !!navigator.cookieEnabled,
                hardwareConcurrency: navigator.hardwareConcurrency || 0
            });
        })();
    """.trimIndent()

    // =========================================================================
    // C. STORAGE CRUD, WEB VITALS, COLORS, XPATH, MARKDOWN & BROKEN IMGS
    // =========================================================================

    fun buildWebStorageOpJs(kind: String, op: String, key: String = "", value: String = ""): String {
        val store = if (kind == "session") "sessionStorage" else "localStorage"
        val k = esc(key)
        val v = esc(value)
        return """
            (function(){
                try {
                    var st = window.$store;
                    if ('$op' === 'get') {
                        if ('$k') return JSON.stringify({ status:'ok', storage:'$store', key:'$k', value: st.getItem('$k') });
                        var all = {};
                        for (var i=0; i<st.length; i++){ var kk = st.key(i); all[kk] = st.getItem(kk); }
                        return JSON.stringify({ status:'ok', storage:'$store', count: st.length, entries: all });
                    } else if ('$op' === 'set') {
                        st.setItem('$k', '$v');
                        return JSON.stringify({ status:'ok', storage:'$store', set:'$k', length: st.length });
                    } else if ('$op' === 'del') {
                        st.removeItem('$k');
                        return JSON.stringify({ status:'ok', storage:'$store', deleted:'$k', length: st.length });
                    } else if ('$op' === 'clear') {
                        st.clear();
                        return JSON.stringify({ status:'ok', storage:'$store', cleared:true });
                    }
                } catch(e) { return JSON.stringify({ status:'error', message: String(e) }); }
            })();
        """.trimIndent()
    }

    fun buildIndexedDbAndCachesAsyncJs(mode: String): String = when (mode) {
        "indexeddb" -> """
            var dbs = [];
            if (indexedDB && indexedDB.databases) {
                var list = await indexedDB.databases();
                dbs = list.map(function(d){ return { name: d.name || '', version: d.version || 0 }; });
            }
            return { status:'ok', count: dbs.length, databases: dbs };
        """.trimIndent()
        "caches" -> """
            var names = (typeof caches !== 'undefined') ? await caches.keys() : [];
            var out = [];
            for (var i=0; i<names.length && i<20; i++){
                var c = await caches.open(names[i]);
                var reqs = await c.keys();
                out.push({ name: names[i], entries: reqs.length, sample: reqs.slice(0,10).map(function(r){ return r.url; }) });
            }
            return { status:'ok', count: out.length, caches: out };
        """.trimIndent()
        else -> """
            var regs = [];
            if (navigator.serviceWorker && navigator.serviceWorker.getRegistrations) {
                var list = await navigator.serviceWorker.getRegistrations();
                regs = list.map(function(r){ return { scope: r.scope, active: r.active ? r.active.scriptURL : '', waiting: r.waiting ? r.waiting.scriptURL : '' }; });
            }
            return { status:'ok', count: regs.length, registrations: regs };
        """.trimIndent()
    }

    fun buildResourcesJs(typeFilter: String = "", limit: Int = 100): String {
        val f = esc(typeFilter.lowercase())
        val lim = limit.coerceIn(1, 5000)
        return """
            (function(){
                var entries = (performance && performance.getEntriesByType) ? performance.getEntriesByType('resource') : [];
                var out = [];
                for (var i=0; i<entries.length; i++){
                    var e = entries[i];
                    if ('$f' && (e.initiatorType || '').toLowerCase().indexOf('$f') === -1 && (e.name || '').toLowerCase().indexOf('$f') === -1) continue;
                    out.push({
                        name: e.name, type: e.initiatorType || '',
                        durationMs: Math.round(e.duration || 0),
                        transferSize: e.transferSize || 0,
                        protocol: e.nextHopProtocol || ''
                    });
                    if (out.length >= $lim) break;
                }
                return JSON.stringify({ status:'ok', total: entries.length, matched: out.length, resources: out });
            })();
        """.trimIndent()
    }

    fun buildVitalsJs(): String = """
        (function(){
            var nav = (performance.getEntriesByType('navigation') || [])[0] || {};
            var paints = {};
            (performance.getEntriesByType('paint') || []).forEach(function(p){ paints[p.name] = Math.round(p.startTime); });
            var res = performance.getEntriesByType('resource') || [];
            var totalBytes = 0;
            res.forEach(function(r){ totalBytes += (r.transferSize || 0); });
            var mem = performance.memory ? { usedMB: Math.round(performance.memory.usedJSHeapSize/1048576), totalMB: Math.round(performance.memory.totalJSHeapSize/1048576) } : null;
            return JSON.stringify({
                status:'ok', url: location.href,
                ttfbMs: Math.round((nav.responseStart || 0) - (nav.requestStart || 0)),
                domContentLoadedMs: Math.round(nav.domContentLoadedEventEnd || 0),
                loadEventMs: Math.round(nav.loadEventEnd || 0),
                firstPaintMs: paints['first-paint'] || 0,
                firstContentfulPaintMs: paints['first-contentful-paint'] || 0,
                resourceCount: res.length,
                totalTransferKB: Math.round(totalBytes / 1024),
                domNodes: document.querySelectorAll('*').length,
                memory: mem
            });
        })();
    """.trimIndent()

    fun buildColorsPaletteJs(): String = """
        (function(){
            var counts = {};
            var els = document.querySelectorAll('body, header, nav, main, h1, h2, p, a, button, div, section');
            for (var i=0; i<els.length && i<250; i++){
                var cs = getComputedStyle(els[i]);
                [cs.color, cs.backgroundColor].forEach(function(c){
                    if (c && c !== 'rgba(0, 0, 0, 0)' && c !== 'transparent') counts[c] = (counts[c] || 0) + 1;
                });
            }
            var sorted = Object.keys(counts).sort(function(a,b){ return counts[b]-counts[a]; }).slice(0, 25).map(function(c){ return { color:c, count:counts[c] }; });
            return JSON.stringify({ status:'ok', url: location.href, colors: sorted });
        })();
    """.trimIndent()

    fun buildComputedStyleJs(selector: String, prop: String = ""): String {
        val s = esc(selector)
        val p = esc(prop)
        return """
            (function(){
                var el = document.querySelector('$s');
                if (!el) return JSON.stringify({ status:'error', message:'Element not found' });
                var cs = getComputedStyle(el);
                if ('$p') return JSON.stringify({ status:'ok', selector:'$s', property:'$p', value: cs.getPropertyValue('$p') });
                var keys = ['display','position','width','height','color','background-color','font-family','font-size','font-weight','margin','padding','z-index','opacity','visibility','overflow'];
                var map = {};
                keys.forEach(function(k){ map[k] = cs.getPropertyValue(k); });
                return JSON.stringify({ status:'ok', selector:'$s', styles: map });
            })();
        """.trimIndent()
    }

    fun buildXPathJs(expr: String, limit: Int = 50): String {
        val x = esc(expr)
        val lim = limit.coerceIn(1, 200)
        return """
            (function(){
                try {
                    var snap = document.evaluate('$x', document, null, XPathResult.ORDERED_NODE_SNAPSHOT_TYPE, null);
                    var items = [];
                    for (var i=0; i<snap.snapshotLength && i<$lim; i++){
                        var n = snap.snapshotItem(i);
                        items.push({ index: i+1, nodeName: n.nodeName, text: (n.textContent || '').trim().replace(/\s+/g,' ').substring(0,200) });
                    }
                    return JSON.stringify({ status:'ok', xpath:'$x', total: snap.snapshotLength, items: items });
                } catch(e) { return JSON.stringify({ status:'error', message: String(e) }); }
            })();
        """.trimIndent()
    }

    fun buildSelectorCountOrExistsJs(selector: String): String {
        val s = esc(selector)
        return """
            (function(){
                var els = document.querySelectorAll('$s');
                var visible = false;
                if (els.length > 0) {
                    var r = els[0].getBoundingClientRect();
                    visible = r.width > 0 && r.height > 0;
                }
                return JSON.stringify({ status:'ok', selector:'$s', exists: els.length > 0, count: els.length, firstVisible: visible });
            })();
        """.trimIndent()
    }

    fun buildTextFindJs(query: String, limit: Int = 40): String {
        val q = esc(query.lowercase())
        val lim = limit.coerceIn(1, 100)
        return """
            (function(){
                var out = [];
                var els = document.querySelectorAll('h1,h2,h3,h4,p,a,button,li,td,span,div');
                for (var i=0; i<els.length && out.length<$lim; i++){
                    var el = els[i];
                    if (el.children.length > 3) continue;
                    var t = (el.innerText || '').trim().replace(/\s+/g,' ');
                    if (t && t.toLowerCase().indexOf('$q') !== -1) {
                        out.push({ tag: el.tagName.toLowerCase(), id: el.id || '', snippet: t.substring(0, 180) });
                    }
                }
                return JSON.stringify({ status:'ok', query:'$q', count: out.length, matches: out });
            })();
        """.trimIndent()
    }

    fun buildMarkdownExportJs(full: Boolean = false): String {
        val maxLines = if (full) 50000 else 1000
        return """
        (function(){
            var root = document.querySelector('main, article, [role="main"]') || document.body;
            var lines = [];
            if (document.title) lines.push('# ' + document.title.trim(), '');
            lines.push('> Source: ' + location.href, '');
            if (root) {
                root.querySelectorAll('h1,h2,h3,h4,p,li,pre,blockquote').forEach(function(el){
                    if (lines.length > $maxLines) return;
                    var t = (el.innerText || '').trim().replace(/\s+/g,' ');
                    if (!t) return;
                    var tag = el.tagName.toLowerCase();
                    if (tag === 'h1') lines.push('# ' + t, '');
                    else if (tag === 'h2') lines.push('## ' + t, '');
                    else if (tag === 'h3') lines.push('### ' + t, '');
                    else if (tag === 'h4') lines.push('#### ' + t, '');
                    else if (tag === 'li') lines.push('- ' + t);
                    else if (tag === 'blockquote') lines.push('> ' + t, '');
                    else if (tag === 'pre') lines.push('```', el.innerText.trim(), '```', '');
                    else lines.push(t, '');
                });
            }
            return lines.join('\n');
        })();
    """.trimIndent()
    }

    fun buildJsonLdJs(): String = """
        (function(){
            var blocks = [];
            document.querySelectorAll('script[type="application/ld+json"]').forEach(function(s, i){
                var raw = (s.textContent || '').trim();
                try { blocks.push({ index: i+1, data: JSON.parse(raw) }); }
                catch(e) { blocks.push({ index: i+1, raw: raw.substring(0, 1000) }); }
            });
            return JSON.stringify({ status:'ok', url: location.href, count: blocks.length, blocks: blocks });
        })();
    """.trimIndent()

    fun buildBrokenImagesJs(): String = """
        (function(){
            var broken = [];
            var total = 0;
            document.querySelectorAll('img').forEach(function(img, i){
                total++;
                if (!img.complete || img.naturalWidth === 0) {
                    broken.push({ index: i+1, src: img.src || img.getAttribute('src') || '(empty)', alt: img.alt || '' });
                }
            });
            return JSON.stringify({ status:'ok', url: location.href, totalImages: total, brokenCount: broken.length, broken: broken });
        })();
    """.trimIndent()

    fun buildFormsFillJs(fieldsJson: String): String {
        val raw = fieldsJson.trim().ifBlank { "{}" }
        val safeEsc = esc(raw)
        return """
            (function(){
                var map = {};
                try {
                    map = JSON.parse('$safeEsc');
                } catch(e) {
                    '$safeEsc'.split(',').forEach(function(pair){
                        var kv = pair.split('=');
                        if (kv.length >= 2) map[kv[0].trim()] = kv.slice(1).join('=').trim();
                    });
                }
                var filled = [];
                Object.keys(map).forEach(function(sel){
                    var el = null;
                    try { el = document.querySelector(sel); } catch(e){}
                    if (!el) el = document.querySelector('[name="' + sel + '"]') || document.getElementById(sel);
                    if (el) {
                        el.focus();
                        el.value = String(map[sel]);
                        el.dispatchEvent(new Event('input', { bubbles:true }));
                        el.dispatchEvent(new Event('change', { bubbles:true }));
                        filled.push(sel);
                    }
                });
                return JSON.stringify({ status:'ok', requested: Object.keys(map).length, filledCount: filled.length, filled: filled });
            })();
        """.trimIndent()
    }

    // =========================================================================
    // D. BOOKMARKS, JS SNIPPETS & AUTOMATION MACROS VAULT
    // =========================================================================

    fun addBookmark(name: String, url: String): BookmarkEntry {
        val key = cleanName(name)
        val entry = BookmarkEntry(key, ProToolsManager.normalizeUrl(url))
        bookmarks[key] = entry
        return entry
    }

    fun getBookmark(name: String): BookmarkEntry? = bookmarks[cleanName(name)]
    fun listBookmarks(): List<BookmarkEntry> = bookmarks.values.sortedByDescending { it.createdAtMs }
    fun deleteBookmark(name: String): Boolean {
        val key = cleanName(name)
        if (key == "all") { val h = bookmarks.isNotEmpty(); bookmarks.clear(); return h }
        return bookmarks.remove(key) != null
    }

    fun addSnippet(name: String, code: String): SnippetEntry {
        val key = cleanName(name)
        val entry = SnippetEntry(key, code)
        snippets[key] = entry
        return entry
    }

    fun getSnippet(name: String): SnippetEntry? = snippets[cleanName(name)]
    fun listSnippets(): List<SnippetEntry> = snippets.values.sortedByDescending { it.createdAtMs }
    fun deleteSnippet(name: String): Boolean {
        val key = cleanName(name)
        if (key == "all") { val h = snippets.isNotEmpty(); snippets.clear(); return h }
        return snippets.remove(key) != null
    }

    fun saveMacro(name: String, steps: List<String>): MacroEntry {
        val key = cleanName(name)
        val cleaned = steps.map { it.trim() }.filter { it.isNotEmpty() }
        val entry = MacroEntry(key, cleaned)
        macros[key] = entry
        return entry
    }

    fun getMacro(name: String): MacroEntry? = macros[cleanName(name)]
    fun listMacros(): List<MacroEntry> = macros.values.sortedByDescending { it.createdAtMs }
    fun deleteMacro(name: String): Boolean {
        val key = cleanName(name)
        if (key == "all") { val h = macros.isNotEmpty(); macros.clear(); return h }
        return macros.remove(key) != null
    }

    suspend fun runMacro(controller: BrowserController, name: String): List<String> {
        val macro = getMacro(name) ?: return listOf("ERROR: Macro '$name' not found")
        val log = mutableListOf<String>()
        for ((idx, step) in macro.steps.withIndex()) {
            val parts = step.split(" ", limit = 2)
            val action = parts[0].lowercase()
            val arg = parts.getOrNull(1)?.trim().orEmpty()
            val msg = when (action) {
                "open" -> { controller.openUrl(arg, waitForLoad = true); "open $arg" }
                "click" -> { val ok = controller.clickElement(arg); "click $arg -> $ok" }
                "click-text" -> { controller.executeJs(buildClickTextJs(arg)); "click-text $arg" }
                "type" -> {
                    val tp = arg.split(" ", limit = 2)
                    val ok = controller.fillInput(tp.getOrNull(0).orEmpty(), tp.getOrNull(1).orEmpty())
                    "type ${tp.getOrNull(0)} -> $ok"
                }
                "scroll" -> {
                    val y = when (arg.lowercase()) { "up" -> -600; "top" -> -999999; "bottom" -> 999999; else -> arg.toIntOrNull() ?: 600 }
                    controller.scroll(0, y); "scroll $arg"
                }
                "wait" -> {
                    val r = ProToolsManager.waitForSelector(controller, arg, 8)
                    "wait $arg -> ${r.found}"
                }
                "sleep" -> {
                    kotlinx.coroutines.delay((arg.toLongOrNull() ?: 500L).coerceIn(50L, 10_000L))
                    "sleep ${arg}ms"
                }
                "eval" -> { val r = controller.executeJs(arg); "eval -> ${r.take(80)}" }
                "reload" -> { controller.reload(waitForLoad = true); "reload" }
                else -> "unknown step: $step"
            }
            log.add("[${idx + 1}] $msg")
        }
        return log
    }
}
