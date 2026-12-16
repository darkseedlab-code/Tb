package com.example.util

import com.example.server.BrowserController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.InetAddress
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.Base64
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Ultra-Pro v4.0 Browser Automation, Inspection, Session Vault, and Network Diagnostics Engine.
 * Provides real Android/Kotlin/WebView implementations for:
 * - Async Promise JS evaluation (`async-eval`)
 * - In-browser `window.fetch` requester (`req`)
 * - Multi-Session profile vault (`session save/load/list/del`)
 * - Deep DOM extractors (`links`, `images`, `forms`, `meta`, `tables`, `contacts`, `perf`)
 * - Live monitors (`console`, `dom-watch`, `ws-watch`)
 * - Automation helpers (`wait`, `wait-text`, `wait-url`, `scroll-to`, `select`, `hover`, `press`, `submit`, `highlight`, `css`)
 * - Network & dev utilities (`dns`, `ping`, `redirect`, `rdap`, `robots`, `diff`, `encode`)
 */
object ProToolsManager {

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    private val noRedirectClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
    }

    data class SavedSessionProfile(
        val name: String,
        val url: String,
        val host: String,
        val rawCookies: String,
        val localStorageJson: String,
        val sessionStorageJson: String,
        val savedAtMs: Long
    )

    data class AsyncEvalResult(
        val ok: Boolean,
        val value: String,
        val error: String? = null,
        val elapsedMs: Long = 0L,
        val timedOut: Boolean = false
    )

    data class WaitResult(
        val found: Boolean,
        val target: String,
        val elapsedMs: Long,
        val detail: String = ""
    )

    data class DnsReport(
        val host: String,
        val canonicalHost: String,
        val ipv4: List<String>,
        val ipv6: List<String>,
        val latencyMs: Long,
        val error: String? = null
    )

    data class PingSample(
        val seq: Int,
        val statusCode: Int,
        val latencyMs: Long,
        val ok: Boolean,
        val error: String? = null
    )

    data class PingReport(
        val url: String,
        val host: String,
        val resolvedIp: String,
        val samples: List<PingSample>,
        val minMs: Long,
        val avgMs: Long,
        val maxMs: Long,
        val successCount: Int
    )

    data class RedirectHop(
        val hop: Int,
        val url: String,
        val statusCode: Int,
        val location: String?,
        val latencyMs: Long
    )

    data class DiffReport(
        val urlA: String,
        val urlB: String,
        val statusA: Int,
        val statusB: Int,
        val bytesA: Int,
        val bytesB: Int,
        val addedLines: List<String>,
        val removedLines: List<String>,
        val headerDiffs: List<String>,
        val error: String? = null
    )

    data class CodecResult(
        val ok: Boolean,
        val mode: String,
        val output: String,
        val error: String? = null
    )

    private val sessionVault = ConcurrentHashMap<String, SavedSessionProfile>()

    // -------------------------------------------------------------------------
    // 1. ASYNC PROMISE JS EVALUATOR
    // -------------------------------------------------------------------------

    fun buildAsyncEvalStartJs(token: String, script: String): String {
        val trimmed = script.trim()
        val body = if (trimmed.contains("return ") || trimmed.contains(";")) {
            trimmed
        } else {
            "return ($trimmed);"
        }
        return """
            (function() {
                window.__tbAsync = window.__tbAsync || {};
                window.__tbAsync['$token'] = { done: false, ok: false, value: '', error: null };
                (async function() {
                    try {
                        var __res = await (async function() {
                            $body
                        })();
                        var __serialized = '';
                        if (__res === undefined) __serialized = 'undefined';
                        else if (__res === null) __serialized = 'null';
                        else if (typeof __res === 'string') __serialized = __res;
                        else {
                            try { __serialized = JSON.stringify(__res, null, 2); }
                            catch(e) { __serialized = String(__res); }
                        }
                        window.__tbAsync['$token'] = { done: true, ok: true, value: __serialized, error: null };
                    } catch (err) {
                        window.__tbAsync['$token'] = { done: true, ok: false, value: '', error: String(err && err.stack ? err.stack : err) };
                    }
                })();
                return 'STARTED';
            })();
        """.trimIndent()
    }

    fun buildAsyncEvalPollJs(token: String): String {
        return """
            (function() {
                var st = window.__tbAsync && window.__tbAsync['$token'];
                if (!st) return JSON.stringify({ done: true, ok: false, error: 'Async slot lost (page navigated?)' });
                if (!st.done) return JSON.stringify({ done: false });
                try { delete window.__tbAsync['$token']; } catch(e) {}
                return JSON.stringify(st);
            })();
        """.trimIndent()
    }

    suspend fun executeAsyncJs(
        controller: BrowserController,
        script: String,
        timeoutMs: Long = 15_000L
    ): AsyncEvalResult {
        val startMs = System.currentTimeMillis()
        val token = "tb_" + UUID.randomUUID().toString().replace("-", "").take(12)
        controller.executeJs(buildAsyncEvalStartJs(token, script))

        val deadline = startMs + timeoutMs.coerceIn(1000L, 60_000L)
        while (System.currentTimeMillis() < deadline) {
            delay(120)
            val raw = DomInspector.cleanJsonResult(controller.executeJs(buildAsyncEvalPollJs(token)))
            if (raw.contains("\"done\":true") || raw.contains("\"done\": true")) {
                val elapsed = System.currentTimeMillis() - startMs
                return parseAsyncPollResult(raw, elapsed)
            }
        }
        return AsyncEvalResult(
            ok = false,
            value = "",
            error = "Async evaluation timed out after ${timeoutMs}ms",
            elapsedMs = System.currentTimeMillis() - startMs,
            timedOut = true
        )
    }

    private fun parseAsyncPollResult(raw: String, elapsed: Long): AsyncEvalResult {
        return try {
            val obj = org.json.JSONObject(raw)
            AsyncEvalResult(
                ok = obj.optBoolean("ok", false),
                value = obj.optString("value", ""),
                error = if (obj.isNull("error")) null else obj.optString("error", ""),
                elapsedMs = elapsed
            )
        } catch (_: Exception) {
            AsyncEvalResult(ok = true, value = raw, elapsedMs = elapsed)
        }
    }

    // -------------------------------------------------------------------------
    // 2. BROWSER-CONTEXT FETCH REQUESTER (inherits browser TLS, cookies, JS)
    // -------------------------------------------------------------------------

    fun buildBrowserFetchScript(
        method: String,
        url: String,
        headersJson: String = "{}",
        body: String? = null
    ): String {
        val safeMethod = method.uppercase().replace("'", "")
        val safeUrl = escapeJsString(url)
        val safeHeaders = headersJson.ifBlank { "{}" }
        val bodyExpr = if (body != null && safeMethod !in setOf("GET", "HEAD")) {
            "'${escapeJsString(body)}'"
        } else {
            "undefined"
        }
        return """
            var __t0 = Date.now();
            var __opts = {
                method: '$safeMethod',
                credentials: 'include',
                headers: $safeHeaders
            };
            var __bodyVal = $bodyExpr;
            if (__bodyVal !== undefined) __opts.body = __bodyVal;
            var __resp = await fetch('$safeUrl', __opts);
            var __txt = await __resp.text();
            var __hdrs = {};
            try { __resp.headers.forEach(function(v, k) { __hdrs[k] = v; }); } catch(e) {}
            return {
                url: __resp.url || '$safeUrl',
                method: '$safeMethod',
                status: __resp.status,
                statusText: __resp.statusText || '',
                ok: __resp.ok,
                durationMs: Date.now() - __t0,
                headers: __hdrs,
                bodyLength: __txt.length,
                body: __txt.substring(0, 120000)
            };
        """.trimIndent()
    }

    // -------------------------------------------------------------------------
    // 3. MULTI-SESSION & PROFILE VAULT
    // -------------------------------------------------------------------------

    suspend fun saveSession(controller: BrowserController, rawName: String): SavedSessionProfile {
        val name = sanitizeProfileName(rawName)
        val state = controller.getBrowserState()
        val url = (state["url"] as? String)?.takeIf { it.startsWith("http") } ?: "https://example.com"
        val host = extractHost(url)
        val cookies = controller.getCookies(url)
        val lsRaw = DomInspector.cleanJsonResult(
            controller.executeJs(
                "(function(){try{var o={};for(var i=0;i<localStorage.length;i++){var k=localStorage.key(i);o[k]=localStorage.getItem(k);}return JSON.stringify(o);}catch(e){return '{}';}})();"
            )
        )
        val ssRaw = DomInspector.cleanJsonResult(
            controller.executeJs(
                "(function(){try{var o={};for(var i=0;i<sessionStorage.length;i++){var k=sessionStorage.key(i);o[k]=sessionStorage.getItem(k);}return JSON.stringify(o);}catch(e){return '{}';}})();"
            )
        )
        val profile = SavedSessionProfile(
            name = name,
            url = url,
            host = host,
            rawCookies = cookies,
            localStorageJson = lsRaw.ifBlank { "{}" },
            sessionStorageJson = ssRaw.ifBlank { "{}" },
            savedAtMs = System.currentTimeMillis()
        )
        sessionVault[name] = profile
        return profile
    }

    fun putSessionProfile(profile: SavedSessionProfile) {
        sessionVault[sanitizeProfileName(profile.name)] = profile
    }

    suspend fun loadSession(controller: BrowserController, rawName: String, reloadPage: Boolean = true): SavedSessionProfile? {
        val name = sanitizeProfileName(rawName)
        val profile = sessionVault[name] ?: return null
        controller.clearCookies()
        if (profile.rawCookies.isNotBlank()) {
            for (part in profile.rawCookies.split(";")) {
                val trimmed = part.trim()
                if (trimmed.contains("=")) {
                    controller.setCookie(profile.url, "$trimmed; Path=/")
                }
            }
        }
        val currentUrl = (controller.getBrowserState()["url"] as? String).orEmpty()
        if (!currentUrl.startsWith("http") || extractHost(currentUrl) != profile.host) {
            controller.openUrl(profile.url, waitForLoad = true)
        }
        val restoreStorageJs = """
            (function() {
                try {
                    localStorage.clear();
                    var ls = ${profile.localStorageJson.ifBlank { "{}" }};
                    Object.keys(ls).forEach(function(k) { localStorage.setItem(k, String(ls[k])); });
                } catch(e) {}
                try {
                    sessionStorage.clear();
                    var ss = ${profile.sessionStorageJson.ifBlank { "{}" }};
                    Object.keys(ss).forEach(function(k) { sessionStorage.setItem(k, String(ss[k])); });
                } catch(e) {}
                return 'OK';
            })();
        """.trimIndent()
        controller.executeJs(restoreStorageJs)
        if (reloadPage) {
            controller.reload(waitForLoad = true)
        }
        return profile
    }

    fun listSessions(): List<SavedSessionProfile> {
        return sessionVault.values.sortedByDescending { it.savedAtMs }
    }

    fun deleteSession(rawName: String): Boolean {
        val name = sanitizeProfileName(rawName)
        if (name == "all") {
            val had = sessionVault.isNotEmpty()
            sessionVault.clear()
            return had
        }
        return sessionVault.remove(name) != null
    }

    fun clearAllSessions() {
        sessionVault.clear()
    }

    fun sanitizeProfileName(raw: String): String {
        return raw.trim().replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "default" }
    }

    // -------------------------------------------------------------------------
    // 4. DEEP PAGE EXTRACTORS (JS BUILDERS)
    // -------------------------------------------------------------------------

    fun buildLinksJs(filter: String = "", limit: Int = 200): String {
        val f = escapeJsString(filter.lowercase())
        return """
            (function() {
                var host = location.hostname;
                var filter = '$f';
                var seen = {};
                var out = [];
                document.querySelectorAll('a[href]').forEach(function(a) {
                    if (out.length >= $limit) return;
                    var href = a.href || '';
                    if (!href || seen[href]) return;
                    var text = (a.innerText || a.textContent || '').replace(/\s+/g, ' ').trim().substring(0, 120);
                    if (filter && href.toLowerCase().indexOf(filter) === -1 && text.toLowerCase().indexOf(filter) === -1) return;
                    seen[href] = true;
                    var isExt = false;
                    try { isExt = new URL(href).hostname !== host; } catch(e) {}
                    out.push({ text: text, href: href, external: isExt, rel: a.rel || '', target: a.target || '' });
                });
                return JSON.stringify({ status: 'ok', url: location.href, count: out.length, links: out });
            })();
        """.trimIndent()
    }

    fun buildImagesJs(limit: Int = 150): String {
        return """
            (function() {
                var seen = {};
                var out = [];
                document.querySelectorAll('img').forEach(function(img) {
                    if (out.length >= $limit) return;
                    var src = img.currentSrc || img.src || img.getAttribute('data-src') || '';
                    if (!src || seen[src]) return;
                    seen[src] = true;
                    out.push({
                        src: src,
                        alt: (img.alt || '').trim().substring(0, 100),
                        width: img.naturalWidth || img.width || 0,
                        height: img.naturalHeight || img.height || 0
                    });
                });
                return JSON.stringify({ status: 'ok', url: location.href, count: out.length, images: out });
            })();
        """.trimIndent()
    }

    fun buildFormsJs(): String {
        return """
            (function() {
                var forms = [];
                document.querySelectorAll('form').forEach(function(f, idx) {
                    var fields = [];
                    f.querySelectorAll('input, select, textarea, button').forEach(function(el) {
                        fields.push({
                            tag: el.tagName.toLowerCase(),
                            type: el.type || '',
                            name: el.name || '',
                            id: el.id || '',
                            placeholder: el.placeholder || '',
                            required: !!el.required,
                            valuePreview: el.type === 'password' ? '***' : String(el.value || '').substring(0, 60)
                        });
                    });
                    forms.push({
                        index: idx,
                        id: f.id || '',
                        method: (f.method || 'GET').toUpperCase(),
                        action: f.action || location.href,
                        fieldCount: fields.length,
                        fields: fields
                    });
                });
                return JSON.stringify({ status: 'ok', url: location.href, count: forms.length, forms: forms });
            })();
        """.trimIndent()
    }

    fun buildMetaJs(): String {
        return """
            (function() {
                var metas = [];
                document.querySelectorAll('meta').forEach(function(m) {
                    var key = m.getAttribute('name') || m.getAttribute('property') || m.getAttribute('http-equiv') || (m.getAttribute('charset') ? 'charset' : '');
                    var val = m.getAttribute('content') || m.getAttribute('charset') || '';
                    if (key) metas.push({ key: key, value: val.substring(0, 300) });
                });
                var canonical = (document.querySelector('link[rel=canonical]') || {}).href || '';
                var icon = (document.querySelector('link[rel*=icon]') || {}).href || '';
                var ldJsonCount = document.querySelectorAll('script[type="application/ld+json"]').length;
                return JSON.stringify({
                    status: 'ok',
                    url: location.href,
                    title: document.title || '',
                    lang: document.documentElement.lang || '',
                    canonical: canonical,
                    icon: icon,
                    ldJsonCount: ldJsonCount,
                    metas: metas
                });
            })();
        """.trimIndent()
    }

    fun buildTablesJs(tableIndex: Int = -1): String {
        return """
            (function() {
                var allTables = Array.prototype.slice.call(document.querySelectorAll('table'));
                var selected = $tableIndex >= 0 ? (allTables[$tableIndex] ? [allTables[$tableIndex]] : []) : allTables.slice(0, 10);
                var result = selected.map(function(tbl, i) {
                    var rows = [];
                    tbl.querySelectorAll('tr').forEach(function(tr) {
                        if (rows.length >= 100) return;
                        var cells = [];
                        tr.querySelectorAll('th, td').forEach(function(c) {
                            cells.push((c.innerText || c.textContent || '').replace(/\s+/g, ' ').trim().substring(0, 120));
                        });
                        if (cells.length > 0) rows.push(cells);
                    });
                    return { index: $tableIndex >= 0 ? $tableIndex : i, rowCount: rows.length, rows: rows };
                });
                return JSON.stringify({ status: 'ok', url: location.href, totalTables: allTables.length, tables: result });
            })();
        """.trimIndent()
    }

    fun buildContactsJs(): String {
        return """
            (function() {
                var text = (document.body && document.body.innerText) ? document.body.innerText : '';
                var html = document.documentElement ? document.documentElement.innerHTML : '';
                var emailRe = /[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\.[a-zA-Z]{2,}/g;
                var phoneRe = /(?:\+?\d{1,3}[\s.-]?)?(?:\(\d{2,4}\)|\d{2,4})[\s.-]?\d{3,4}[\s.-]?\d{3,4}/g;
                var emails = Array.from(new Set((text + ' ' + html).match(emailRe) || [])).slice(0, 80);
                var phones = Array.from(new Set(text.match(phoneRe) || [])).filter(function(p){ return p.replace(/\D/g,'').length >= 10; }).slice(0, 40);
                var socials = [];
                var socialDomains = ['github.com','twitter.com','x.com','instagram.com','linkedin.com','youtube.com','t.me','discord.gg','facebook.com'];
                var seenS = {};
                document.querySelectorAll('a[href]').forEach(function(a) {
                    var h = a.href || '';
                    if (seenS[h]) return;
                    for (var i=0;i<socialDomains.length;i++) {
                        if (h.toLowerCase().indexOf(socialDomains[i]) !== -1) {
                            seenS[h] = true;
                            socials.push(h);
                            break;
                        }
                    }
                });
                return JSON.stringify({ status: 'ok', url: location.href, emails: emails, phones: phones, socials: socials.slice(0, 60) });
            })();
        """.trimIndent()
    }

    fun buildPerfJs(): String {
        return """
            (function() {
                var nav = (performance.getEntriesByType && performance.getEntriesByType('navigation')[0]) || null;
                var res = (performance.getEntriesByType && performance.getEntriesByType('resource')) || [];
                var totalTransfer = 0;
                var slowest = [];
                res.forEach(function(r) {
                    totalTransfer += (r.transferSize || 0);
                    slowest.push({ name: String(r.name || '').substring(0, 120), type: r.initiatorType || '', ms: Math.round(r.duration || 0), bytes: r.transferSize || 0 });
                });
                slowest.sort(function(a, b) { return b.ms - a.ms; });
                return JSON.stringify({
                    status: 'ok',
                    url: location.href,
                    dnsMs: nav ? Math.round(nav.domainLookupEnd - nav.domainLookupStart) : 0,
                    tcpMs: nav ? Math.round(nav.connectEnd - nav.connectStart) : 0,
                    ttfbMs: nav ? Math.round(nav.responseStart - nav.requestStart) : 0,
                    domInteractiveMs: nav ? Math.round(nav.domInteractive) : 0,
                    domCompleteMs: nav ? Math.round(nav.domComplete) : 0,
                    loadEventMs: nav ? Math.round(nav.loadEventEnd) : 0,
                    resourceCount: res.length,
                    totalTransferBytes: totalTransfer,
                    domNodes: document.querySelectorAll('*').length,
                    slowestResources: slowest.slice(0, 10)
                });
            })();
        """.trimIndent()
    }

    // -------------------------------------------------------------------------
    // 5. LIVE CONSOLE, DOM MUTATION & WEBSOCKET MONITORS
    // -------------------------------------------------------------------------

    fun buildConsoleHookJs(): String {
        return """
            (function() {
                if (window.__tbConsoleHooked) return JSON.stringify({ status: 'ok', hooked: true, count: (window.__tbConsoleLogs || []).length });
                window.__tbConsoleLogs = [];
                window.__tbConsoleHooked = true;
                ['log','info','warn','error','debug'].forEach(function(level) {
                    var orig = console[level];
                    console[level] = function() {
                        try {
                            var msg = Array.prototype.slice.call(arguments).map(function(a) {
                                if (typeof a === 'object') { try { return JSON.stringify(a); } catch(e) { return String(a); } }
                                return String(a);
                            }).join(' ');
                            window.__tbConsoleLogs.push({ ts: Date.now(), level: level, message: msg.substring(0, 500) });
                            if (window.__tbConsoleLogs.length > 200) window.__tbConsoleLogs.shift();
                        } catch(e) {}
                        return orig && orig.apply(console, arguments);
                    };
                });
                window.addEventListener('error', function(ev) {
                    window.__tbConsoleLogs.push({ ts: Date.now(), level: 'uncaught', message: String(ev.message || ev.error || 'Error') + ' @ ' + (ev.filename || '') + ':' + (ev.lineno || 0) });
                });
                window.addEventListener('unhandledrejection', function(ev) {
                    window.__tbConsoleLogs.push({ ts: Date.now(), level: 'rejection', message: String(ev.reason || 'Unhandled Promise Rejection') });
                });
                return JSON.stringify({ status: 'ok', hooked: true, count: window.__tbConsoleLogs.length });
            })();
        """.trimIndent()
    }

    fun buildConsoleReadJs(clearAfter: Boolean = false): String {
        return """
            (function() {
                var logs = window.__tbConsoleLogs || [];
                var copy = logs.slice();
                if ($clearAfter) window.__tbConsoleLogs = [];
                return JSON.stringify({ status: 'ok', hooked: !!window.__tbConsoleHooked, count: copy.length, logs: copy });
            })();
        """.trimIndent()
    }

    fun buildDomWatchHookJs(): String {
        return """
            (function() {
                if (window.__tbDomWatchActive) return JSON.stringify({ status: 'ok', active: true, count: (window.__tbDomEvents || []).length });
                window.__tbDomEvents = [];
                window.__tbDomWatchActive = true;
                function rec(type, detail) {
                    window.__tbDomEvents.push({ ts: Date.now(), type: type, detail: String(detail || '').substring(0, 300) });
                    if (window.__tbDomEvents.length > 200) window.__tbDomEvents.shift();
                }
                try {
                    var origWrite = document.write;
                    document.write = function(html) {
                        rec('document.write', html);
                        return origWrite.apply(document, arguments);
                    };
                } catch(e) {}
                try {
                    var obs = new MutationObserver(function(muts) {
                        muts.forEach(function(m) {
                            if (m.type === 'childList' && m.addedNodes.length > 0) {
                                m.addedNodes.forEach(function(n) {
                                    if (n.nodeType === 1) {
                                        var tag = n.tagName ? n.tagName.toLowerCase() : 'node';
                                        if (tag === 'script' || tag === 'iframe' || tag === 'form' || tag === 'img') {
                                            rec('dom.add:' + tag, (n.outerHTML || '').substring(0, 200));
                                        }
                                    }
                                });
                            } else if (m.type === 'attributes') {
                                rec('dom.attr:' + m.attributeName, (m.target.tagName || '') + '#' + (m.target.id || ''));
                            }
                        });
                    });
                    obs.observe(document.documentElement || document.body, { childList: true, subtree: true, attributes: true, attributeFilter: ['src', 'href', 'action'] });
                    window.__tbDomObserver = obs;
                } catch(e) {}
                return JSON.stringify({ status: 'ok', active: true, count: window.__tbDomEvents.length });
            })();
        """.trimIndent()
    }

    fun buildDomWatchReadJs(clearAfter: Boolean = false): String {
        return """
            (function() {
                var evs = window.__tbDomEvents || [];
                var copy = evs.slice();
                if ($clearAfter) window.__tbDomEvents = [];
                return JSON.stringify({ status: 'ok', active: !!window.__tbDomWatchActive, count: copy.length, events: copy });
            })();
        """.trimIndent()
    }

    fun buildWsWatchHookJs(): String {
        return """
            (function() {
                if (window.__tbWsHooked) return JSON.stringify({ status: 'ok', hooked: true, count: (window.__tbWsEvents || []).length });
                window.__tbWsEvents = [];
                window.__tbWsHooked = true;
                var OrigWS = window.WebSocket;
                if (OrigWS) {
                    window.WebSocket = function(url, protocols) {
                        var ws = protocols !== undefined ? new OrigWS(url, protocols) : new OrigWS(url);
                        function pushEv(dir, data) {
                            window.__tbWsEvents.push({ ts: Date.now(), url: String(url), dir: dir, data: String(data || '').substring(0, 400) });
                            if (window.__tbWsEvents.length > 200) window.__tbWsEvents.shift();
                        }
                        pushEv('CONNECT', '');
                        var origSend = ws.send;
                        ws.send = function(data) {
                            pushEv('SEND', data);
                            return origSend.apply(ws, arguments);
                        };
                        ws.addEventListener('message', function(ev) { pushEv('RECV', ev.data); });
                        ws.addEventListener('close', function(ev) { pushEv('CLOSE', 'code=' + ev.code); });
                        return ws;
                    };
                    window.WebSocket.prototype = OrigWS.prototype;
                    window.WebSocket.CONNECTING = OrigWS.CONNECTING;
                    window.WebSocket.OPEN = OrigWS.OPEN;
                    window.WebSocket.CLOSING = OrigWS.CLOSING;
                    window.WebSocket.CLOSED = OrigWS.CLOSED;
                }
                return JSON.stringify({ status: 'ok', hooked: true, count: window.__tbWsEvents.length });
            })();
        """.trimIndent()
    }

    fun buildWsWatchReadJs(clearAfter: Boolean = false): String {
        return """
            (function() {
                var evs = window.__tbWsEvents || [];
                var copy = evs.slice();
                if ($clearAfter) window.__tbWsEvents = [];
                return JSON.stringify({ status: 'ok', hooked: !!window.__tbWsHooked, count: copy.length, events: copy });
            })();
        """.trimIndent()
    }

    // -------------------------------------------------------------------------
    // 6. BROWSER AUTOMATION POWER HELPERS
    // -------------------------------------------------------------------------

    suspend fun waitForSelector(controller: BrowserController, selector: String, timeoutSec: Int = 10): WaitResult {
        val start = System.currentTimeMillis()
        val deadline = start + (timeoutSec.coerceIn(1, 60) * 1000L)
        val esc = escapeJsString(selector)
        while (System.currentTimeMillis() <= deadline) {
            val res = controller.executeJs("(function(){return document.querySelector('$esc') ? 'FOUND' : 'NO';})();")
            if (res.contains("FOUND")) {
                return WaitResult(true, selector, System.currentTimeMillis() - start, "Element appeared")
            }
            delay(250)
        }
        return WaitResult(false, selector, System.currentTimeMillis() - start, "Timed out waiting for selector")
    }

    suspend fun waitForText(controller: BrowserController, text: String, timeoutSec: Int = 10): WaitResult {
        val start = System.currentTimeMillis()
        val deadline = start + (timeoutSec.coerceIn(1, 60) * 1000L)
        val esc = escapeJsString(text.lowercase())
        while (System.currentTimeMillis() <= deadline) {
            val res = controller.executeJs("(function(){var t=(document.body&&document.body.innerText||'').toLowerCase();return t.indexOf('$esc')!==-1?'FOUND':'NO';})();")
            if (res.contains("FOUND")) {
                return WaitResult(true, text, System.currentTimeMillis() - start, "Text appeared on page")
            }
            delay(250)
        }
        return WaitResult(false, text, System.currentTimeMillis() - start, "Timed out waiting for text")
    }

    suspend fun waitForUrl(controller: BrowserController, substring: String, timeoutSec: Int = 10): WaitResult {
        val start = System.currentTimeMillis()
        val deadline = start + (timeoutSec.coerceIn(1, 60) * 1000L)
        val needle = substring.lowercase()
        while (System.currentTimeMillis() <= deadline) {
            val url = (controller.getBrowserState()["url"] as? String).orEmpty()
            if (url.lowercase().contains(needle)) {
                return WaitResult(true, substring, System.currentTimeMillis() - start, url)
            }
            delay(250)
        }
        return WaitResult(false, substring, System.currentTimeMillis() - start, "Timed out waiting for URL match")
    }

    fun buildScrollToJs(selector: String): String {
        val esc = escapeJsString(selector)
        return """
            (function(){
                var el = document.querySelector('$esc');
                if (!el) return JSON.stringify({found:false});
                el.scrollIntoView({behavior:'smooth', block:'center'});
                return JSON.stringify({found:true, tag:el.tagName});
            })();
        """.trimIndent()
    }

    private val PICK_VISIBLE_HELPER_JS = """
        function __tbPick(sel) {
            var nodes = Array.prototype.slice.call(document.querySelectorAll(sel));
            if (!nodes.length) return null;
            for (var i = 0; i < nodes.length; i++) {
                var n = nodes[i];
                if (n.getAttribute && n.getAttribute('aria-hidden') === 'true') continue;
                if (n.closest && n.closest('[aria-hidden="true"]')) continue;
                if (n.disabled) continue;
                if (n.tabIndex === -1 && nodes.length > 1) continue;
                var cs = window.getComputedStyle(n);
                if (cs && (cs.display === 'none' || cs.visibility === 'hidden' || cs.opacity === '0')) continue;
                var r = n.getBoundingClientRect ? n.getBoundingClientRect() : {width: 1, height: 1};
                if (r.width > 0 && r.height > 0) return n;
            }
            return nodes[0];
        }
    """.trimIndent()

    fun buildSmartClickJs(selector: String): String {
        val escSel = escapeJsString(selector)
        return """
            (function(){
                $PICK_VISIBLE_HELPER_JS
                var el = __tbPick('$escSel');
                if (!el) return 'false';
                try { el.scrollIntoView({behavior:'smooth', block:'center', inline:'center'}); } catch(e){}
                try { el.focus(); } catch(e){}
                el.click();
                return 'true';
            })();
        """.trimIndent()
    }

    fun buildSmartFillInputJs(selector: String, text: String): String {
        val escSel = escapeJsString(selector)
        val escText = escapeJsString(text)
        return """
            (function(){
                $PICK_VISIBLE_HELPER_JS
                var el = __tbPick('$escSel');
                if (!el) return 'false';
                try { el.scrollIntoView({block:'center', inline:'center'}); } catch(e){}
                try { el.focus(); } catch(e){}
                var val = '$escText';
                if (el.isContentEditable) {
                    el.textContent = val;
                } else {
                    var lastVal = el.value;
                    var proto = el.tagName === 'TEXTAREA'
                        ? window.HTMLTextAreaElement.prototype
                        : (el.tagName === 'INPUT' ? window.HTMLInputElement.prototype : null);
                    var desc = proto ? Object.getOwnPropertyDescriptor(proto, 'value') : null;
                    if (desc && desc.set) {
                        desc.set.call(el, val);
                    } else {
                        el.value = val;
                    }
                    if (el._valueTracker) {
                        try { el._valueTracker.setValue(lastVal === val ? '' : lastVal); } catch(e){}
                    }
                }
                try {
                    el.dispatchEvent(new InputEvent('input', {bubbles:true, cancelable:true, inputType:'insertText', data:val}));
                } catch(e) {
                    el.dispatchEvent(new Event('input', {bubbles:true}));
                }
                el.dispatchEvent(new Event('change', {bubbles:true}));
                return 'true';
            })();
        """.trimIndent()
    }

    fun buildSelectJs(selector: String, value: String): String {
        val escSel = escapeJsString(selector)
        val escVal = escapeJsString(value)
        return """
            (function(){
                $PICK_VISIBLE_HELPER_JS
                var el = __tbPick('$escSel');
                if (!el) return JSON.stringify({ok:false, error:'Element not found'});
                var proto = el.tagName === 'SELECT' ? window.HTMLSelectElement.prototype : null;
                var desc = proto ? Object.getOwnPropertyDescriptor(proto, 'value') : null;
                if (desc && desc.set) desc.set.call(el, '$escVal'); else el.value = '$escVal';
                el.dispatchEvent(new Event('input', {bubbles:true}));
                el.dispatchEvent(new Event('change', {bubbles:true}));
                return JSON.stringify({ok:true, value:el.value});
            })();
        """.trimIndent()
    }

    fun buildHoverJs(selector: String): String {
        val escSel = escapeJsString(selector)
        return """
            (function(){
                $PICK_VISIBLE_HELPER_JS
                var el = __tbPick('$escSel');
                if (!el) return JSON.stringify({ok:false, error:'Element not found'});
                ['pointerover','mouseover','mouseenter'].forEach(function(ev){
                    el.dispatchEvent(new MouseEvent(ev, {bubbles:true, cancelable:true}));
                });
                return JSON.stringify({ok:true, tag:el.tagName});
            })();
        """.trimIndent()
    }

    fun buildPressKeyJs(key: String, selector: String? = null): String {
        val escKey = escapeJsString(key)
        val targetBlock = if (!selector.isNullOrBlank()) {
            """
                $PICK_VISIBLE_HELPER_JS
                var el = __tbPick('${escapeJsString(selector)}') || document.activeElement || document.body;
            """.trimIndent()
        } else {
            "var el = document.activeElement || document.body;"
        }
        return """
            (function(){
                $targetBlock
                if (!el) return JSON.stringify({ok:false, error:'No active element'});
                try { el.focus(); } catch(e){}
                var kc = '$escKey' === 'Enter' ? 13 : ('$escKey' === 'Escape' ? 27 : ('$escKey' === 'Tab' ? 9 : 0));
                ['keydown','keypress','keyup'].forEach(function(t){
                    el.dispatchEvent(new KeyboardEvent(t, {
                        key:'$escKey',
                        code:'$escKey',
                        keyCode: kc,
                        which: kc,
                        bubbles:true,
                        cancelable:true
                    }));
                });
                if ('$escKey' === 'Enter' && el.form && typeof el.form.requestSubmit === 'function') {
                    try { el.form.requestSubmit(); } catch(e) {}
                }
                return JSON.stringify({ok:true, key:'$escKey', tag:el.tagName});
            })();
        """.trimIndent()
    }

    fun buildSubmitJs(selector: String? = null): String {
        val sel = if (!selector.isNullOrBlank()) escapeJsString(selector) else "form"
        return """
            (function(){
                var el = document.querySelector('$sel');
                if (!el) return JSON.stringify({ok:false, error:'Form not found'});
                var form = el.tagName === 'FORM' ? el : el.closest('form');
                if (!form) return JSON.stringify({ok:false, error:'No parent form'});
                if (typeof form.requestSubmit === 'function') form.requestSubmit();
                else form.submit();
                return JSON.stringify({ok:true, action:form.action || ''});
            })();
        """.trimIndent()
    }

    fun buildHighlightJs(selector: String, color: String = "#00FF88"): String {
        val escSel = escapeJsString(selector)
        val escColor = escapeJsString(color)
        return """
            (function(){
                var els = document.querySelectorAll('$escSel');
                els.forEach(function(el){
                    el.style.outline = '3px solid $escColor';
                    el.style.outlineOffset = '2px';
                    el.style.boxShadow = '0 0 12px $escColor';
                });
                if (els[0]) els[0].scrollIntoView({behavior:'smooth', block:'center'});
                return JSON.stringify({ok:true, count:els.length});
            })();
        """.trimIndent()
    }

    fun buildInjectCssJs(css: String): String {
        val escCss = escapeJsString(css)
        return """
            (function(){
                var st = document.createElement('style');
                st.setAttribute('data-tbrowser-css', '1');
                st.textContent = '$escCss';
                (document.head || document.documentElement).appendChild(st);
                return JSON.stringify({ok:true, length:${css.length}});
            })();
        """.trimIndent()
    }

    // -------------------------------------------------------------------------
    // 7. NETWORK & DEVELOPER DIAGNOSTICS (Real OkHttp / JVM InetAddress)
    // -------------------------------------------------------------------------

    suspend fun resolveDns(rawHost: String): DnsReport = withContext(Dispatchers.IO) {
        val host = extractHost(rawHost)
        val t0 = System.currentTimeMillis()
        try {
            val addrs = InetAddress.getAllByName(host)
            val v4 = addrs.filter { it.address.size == 4 }.mapNotNull { it.hostAddress }.distinct()
            val v6 = addrs.filter { it.address.size == 16 }.mapNotNull { it.hostAddress }.distinct()
            val canonical = addrs.firstOrNull()?.canonicalHostName ?: host
            DnsReport(
                host = host,
                canonicalHost = canonical,
                ipv4 = v4,
                ipv6 = v6,
                latencyMs = System.currentTimeMillis() - t0
            )
        } catch (e: Exception) {
            DnsReport(host, host, emptyList(), emptyList(), System.currentTimeMillis() - t0, e.message ?: "DNS resolution failed")
        }
    }

    suspend fun probeLatency(rawTarget: String, count: Int = 3): PingReport = withContext(Dispatchers.IO) {
        val url = normalizeUrl(rawTarget)
        val host = extractHost(url)
        val resolvedIp = try { InetAddress.getByName(host).hostAddress ?: "" } catch (_: Exception) { "" }
        val samples = mutableListOf<PingSample>()
        val n = count.coerceIn(1, 10)
        for (i in 1..n) {
            val t0 = System.currentTimeMillis()
            try {
                val req = Request.Builder().url(url).head().header("User-Agent", WebViewConfigHelper.FALLBACK_MOBILE_UA).build()
                httpClient.newCall(req).execute().use { resp ->
                    samples.add(PingSample(i, resp.code, System.currentTimeMillis() - t0, true))
                }
            } catch (e: Exception) {
                samples.add(PingSample(i, 0, System.currentTimeMillis() - t0, false, e.message))
            }
            if (i < n) delay(150)
        }
        val okLatencies = samples.filter { it.ok }.map { it.latencyMs }
        PingReport(
            url = url,
            host = host,
            resolvedIp = resolvedIp,
            samples = samples,
            minMs = okLatencies.minOrNull() ?: 0L,
            avgMs = if (okLatencies.isNotEmpty()) okLatencies.average().toLong() else 0L,
            maxMs = okLatencies.maxOrNull() ?: 0L,
            successCount = okLatencies.size
        )
    }

    suspend fun traceRedirects(rawUrl: String, maxHops: Int = 12): List<RedirectHop> = withContext(Dispatchers.IO) {
        val hops = mutableListOf<RedirectHop>()
        var current = normalizeUrl(rawUrl)
        val limit = maxHops.coerceIn(1, 20)
        for (i in 1..limit) {
            val t0 = System.currentTimeMillis()
            try {
                val req = Request.Builder().url(current).get().header("User-Agent", WebViewConfigHelper.FALLBACK_MOBILE_UA).build()
                noRedirectClient.newCall(req).execute().use { resp ->
                    val loc = resp.header("Location")
                    hops.add(RedirectHop(i, current, resp.code, loc, System.currentTimeMillis() - t0))
                    if (resp.code in 300..399 && !loc.isNullOrBlank()) {
                        current = URI(current).resolve(loc).toString()
                    } else {
                        return@withContext hops
                    }
                }
            } catch (e: Exception) {
                hops.add(RedirectHop(i, current, 0, "ERROR: ${e.message}", System.currentTimeMillis() - t0))
                return@withContext hops
            }
        }
        hops
    }

    suspend fun queryRdap(rawDomain: String): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val host = extractHost(rawDomain).removePrefix("www.")
        val url = "https://rdap.org/domain/$host"
        try {
            val req = Request.Builder().url(url).header("Accept", "application/rdap+json, application/json").build()
            httpClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                Pair(resp.isSuccessful, body.ifBlank { "HTTP ${resp.code}" })
            }
        } catch (e: Exception) {
            Pair(false, e.message ?: "RDAP query failed")
        }
    }

    suspend fun fetchRobotsAndSitemap(rawUrl: String): Pair<String, String> = withContext(Dispatchers.IO) {
        val origin = extractOrigin(normalizeUrl(rawUrl))
        val robots = fetchTextSafe("$origin/robots.txt")
        val sitemap = fetchTextSafe("$origin/sitemap.xml")
        Pair(robots, sitemap)
    }

    suspend fun diffUrls(rawA: String, rawB: String): DiffReport = withContext(Dispatchers.IO) {
        val urlA = normalizeUrl(rawA)
        val urlB = normalizeUrl(rawB)
        try {
            val (codeA, hdrA, bodyA) = fetchFullSafe(urlA)
            val (codeB, hdrB, bodyB) = fetchFullSafe(urlB)

            val setA = bodyA.lines().map { it.trim() }.filter { it.isNotEmpty() }.toSet()
            val setB = bodyB.lines().map { it.trim() }.filter { it.isNotEmpty() }.toSet()
            val added = (setB - setA).take(60)
            val removed = (setA - setB).take(60)

            val allHdrKeys = (hdrA.keys + hdrB.keys).sorted()
            val hdrDiffs = mutableListOf<String>()
            for (k in allHdrKeys) {
                val va = hdrA[k]
                val vb = hdrB[k]
                if (va != vb) {
                    hdrDiffs.add("$k: [${va ?: "(missing)"}] -> [${vb ?: "(missing)"}]")
                }
            }
            DiffReport(
                urlA = urlA,
                urlB = urlB,
                statusA = codeA,
                statusB = codeB,
                bytesA = bodyA.toByteArray(Charsets.UTF_8).size,
                bytesB = bodyB.toByteArray(Charsets.UTF_8).size,
                addedLines = added,
                removedLines = removed,
                headerDiffs = hdrDiffs
            )
        } catch (e: Exception) {
            DiffReport(urlA, urlB, 0, 0, 0, 0, emptyList(), emptyList(), emptyList(), e.message ?: "Diff failed")
        }
    }

    // -------------------------------------------------------------------------
    // 8. PURE-JVM CODEC / HASH / JWT UTILITY
    // -------------------------------------------------------------------------

    fun runCodec(mode: String, input: String): CodecResult {
        val m = mode.trim().lowercase(Locale.US)
        return try {
            val out = when (m) {
                "b64", "base64", "b64e" -> Base64.getEncoder().encodeToString(input.toByteArray(Charsets.UTF_8))
                "b64d", "base64d", "unbase64" -> {
                    val padded = input.trim().replace('-', '+').replace('_', '/').let { s ->
                        val rem = s.length % 4
                        if (rem == 0) s else s + "=".repeat(4 - rem)
                    }
                    String(Base64.getDecoder().decode(padded), Charsets.UTF_8)
                }
                "url", "urle", "urlencode" -> URLEncoder.encode(input, "UTF-8")
                "urld", "urldecode" -> URLDecoder.decode(input, "UTF-8")
                "hex", "hexe" -> input.toByteArray(Charsets.UTF_8).joinToString("") { "%02x".format(it) }
                "hexd", "unhex" -> {
                    val clean = input.replace(Regex("\\s+"), "")
                    require(clean.length % 2 == 0) { "Hex string must have even length" }
                    val bytes = ByteArray(clean.length / 2) { i ->
                        clean.substring(i * 2, i * 2 + 2).toInt(16).toByte()
                    }
                    String(bytes, Charsets.UTF_8)
                }
                "sha256" -> digestHex("SHA-256", input)
                "sha1" -> digestHex("SHA-1", input)
                "md5" -> digestHex("MD5", input)
                "jwt" -> {
                    val parts = input.trim().split(".")
                    require(parts.size >= 2) { "Invalid JWT format (expected header.payload.signature)" }
                    val hdr = runCodec("b64d", parts[0]).output
                    val pay = runCodec("b64d", parts[1]).output
                    "Header :\n$hdr\nPayload:\n$pay\nSigLen : ${parts.getOrNull(2)?.length ?: 0}"
                }
                else -> return CodecResult(false, m, "", "Unknown mode '$m'. Supported: b64, b64d, url, urld, hex, hexd, sha256, sha1, md5, jwt")
            }
            CodecResult(true, m, out)
        } catch (e: Exception) {
            CodecResult(false, m, "", e.message ?: "Codec error")
        }
    }

    private fun digestHex(algo: String, text: String): String {
        val md = MessageDigest.getInstance(algo)
        return md.digest(text.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
    }

    private fun fetchTextSafe(url: String): String {
        return try {
            val req = Request.Builder().url(url).header("User-Agent", WebViewConfigHelper.FALLBACK_MOBILE_UA).build()
            httpClient.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) resp.body?.string()?.take(30_000).orEmpty()
                else "(HTTP ${resp.code} - not available)"
            }
        } catch (e: Exception) {
            "(Error: ${e.message})"
        }
    }

    private fun fetchFullSafe(url: String): Triple<Int, Map<String, String>, String> {
        val req = Request.Builder().url(url).header("User-Agent", WebViewConfigHelper.FALLBACK_MOBILE_UA).build()
        httpClient.newCall(req).execute().use { resp ->
            val hdrs = linkedMapOf<String, String>()
            for (i in 0 until resp.headers.size) {
                hdrs[resp.headers.name(i).lowercase()] = resp.headers.value(i)
            }
            return Triple(resp.code, hdrs, resp.body?.string()?.take(120_000).orEmpty())
        }
    }

    fun normalizeUrl(raw: String): String {
        val t = raw.trim()
        return if (t.startsWith("http://") || t.startsWith("https://")) t else "https://$t"
    }

    fun extractHost(raw: String): String {
        return try {
            val norm = if (raw.contains("://")) raw else "https://$raw"
            URI(norm).host ?: raw.substringBefore("/").substringBefore(":")
        } catch (_: Exception) {
            raw.substringBefore("/").substringBefore(":")
        }
    }

    private fun extractOrigin(url: String): String {
        return try {
            val u = URI(url)
            "${u.scheme ?: "https"}://${u.authority ?: u.host ?: "example.com"}"
        } catch (_: Exception) {
            url.trimEnd('/')
        }
    }

    fun escapeJsString(input: String): String {
        return input
            .replace("\\", "\\\\")
            .replace("'", "\\'")
            .replace("\"", "\\\"")
            .replace("\n", "\\n")
            .replace("\r", "\\r")
    }
}
