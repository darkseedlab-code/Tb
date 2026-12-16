package com.example.server

import com.example.util.DomInspector
import com.example.util.ProToolsManager
import com.example.util.UltraNetDevToolsManager
import com.example.util.UltraToolsManager
import org.json.JSONArray
import org.json.JSONObject

/**
 * Modular HTTP Route Handler for Ultra-Pro v5.0 (110+ additional browser, web-audit,
 * visual QA, storage CRUD, bookmark/snippet/macro, network & developer tools).
 * Supports both direct paths (e.g. `/headings`, `/a11y`, `/cidr`) and `/headless/...` variants.
 */
object UltraToolsRouteHandler {

    private val ROUTES = setOf(
        // A. Deep DOM, Accessibility & SEO Extractors (20)
        "/headings", "/scripts", "/styles", "/iframes", "/videos", "/svgs", "/fonts",
        "/comments", "/hidden", "/aria", "/a11y", "/seo", "/wordcount",
        "/emails", "/phones", "/socials", "/rss", "/manifest", "/globals", "/cookies-js",
        // B. Browser Manipulation, Visual QA & Interaction (25)
        "/click-text", "/click-all", "/clear-input", "/focus", "/blur", "/check",
        "/doubleclick", "/rightclick", "/scroll-percent", "/scroll-pos", "/zoom",
        "/darkmode", "/reader", "/outline", "/hide", "/show", "/remove",
        "/set-attr", "/set-text", "/set-html", "/inject-js-url",
        "/title", "/url", "/viewport", "/ua",
        // C. Storage CRUD, Vitals, Colors, XPath, Markdown, JSON-LD, Broken Imgs, Forms Fill (22)
        "/ls/get", "/ls/set", "/ls/del", "/ls/clear",
        "/ss/get", "/ss/set", "/ss/del", "/ss/clear",
        "/indexeddb", "/caches", "/sw", "/resources", "/vitals",
        "/colors", "/computed", "/xpath", "/selector-count", "/exists",
        "/text-find", "/markdown", "/jsonld", "/microdata", "/broken-imgs", "/forms-fill",
        // D. Bookmarks, Snippets & Macros (12)
        "/bookmark/add", "/bookmark/list", "/bookmark/open", "/bookmark/del",
        "/snippet/add", "/snippet/list", "/snippet/run", "/snippet/del",
        "/macro/add", "/macro/list", "/macro/run", "/macro/del",
        // E. Network, HTTP, TLS, Favicon, CSP, Cookie & Cache Auditors (19)
        "/net/head", "/net/options", "/net/cors", "/net/get", "/net/post",
        "/net/port", "/net/ports", "/net/dns-all", "/net/rdns", "/net/ip-info",
        "/net/tls-ciphers", "/net/sitemap", "/net/robots-check", "/net/well-known",
        "/net/favicon-hash", "/net/csp", "/net/cookie-audit", "/net/cache-audit",
        "/net/url-parse", "/net/watch-url",
        // F. Developer, Crypto, Encoding, JSON, Regex, Time, CIDR, Cron, Chmod, Diff & Text (27)
        "/dev/uuid", "/dev/rand", "/dev/hash", "/dev/hmac",
        "/dev/b32", "/dev/b32d", "/dev/rot13", "/dev/html-enc", "/dev/html-dec",
        "/dev/unicode-esc", "/dev/unicode-unesc",
        "/dev/json-pretty", "/dev/json-minify", "/dev/json-keys", "/dev/json-get",
        "/dev/regex-test", "/dev/regex-extract",
        "/dev/time-now", "/dev/time-conv", "/dev/cidr",
        "/dev/http-code", "/dev/mime", "/dev/chmod", "/dev/cron",
        "/dev/diff-text", "/dev/case", "/dev/slugify",
        "/dev/stats-text", "/dev/entropy", "/dev/qr"
    )

    private fun normalize(path: String): String =
        if (path.startsWith("/headless/")) path.removePrefix("/headless") else path

    fun canHandle(path: String): Boolean = normalize(path) in ROUTES

    suspend fun handle(
        controller: BrowserController,
        path: String,
        queryParams: Map<String, String>,
        payload: String?
    ): RouteReply {
        val norm = normalize(path)
        val wantJson = queryParams["format"]?.equals("json", ignoreCase = true) == true

        fun p(key: String, default: String = ""): String =
            queryParams[key] ?: extractField(payload, key) ?: default

        fun rawOrParam(key: String): String =
            queryParams[key]
                ?: extractField(payload, key)
                ?: payload?.takeIf { !it.trimStart().startsWith("{") }
                ?: ""

        fun jsonReply(jsResult: String, summary: String): RouteReply {
            val cleaned = DomInspector.cleanJsonResult(jsResult)
            return RouteReply(200, "application/json; charset=utf-8", cleaned, summary)
        }

        fun textReply(text: String, summary: String, code: Int = 200): RouteReply =
            RouteReply(code, "text/plain; charset=utf-8", text, summary, code in 200..299)

        val isFull = queryParams["full"]?.equals("true", ignoreCase = true) == true ||
            queryParams["log"]?.equals("true", ignoreCase = true) == true

        return try {
            when (norm) {
                // ===== A. Deep DOM, Accessibility & SEO =====
                "/headings" -> jsonReply(controller.executeJs(UltraToolsManager.buildHeadingsJs(isFull)), "Headings")
                "/scripts" -> jsonReply(controller.executeJs(UltraToolsManager.buildScriptsJs()), "Scripts")
                "/styles" -> jsonReply(controller.executeJs(UltraToolsManager.buildStylesJs()), "Stylesheets")
                "/iframes" -> jsonReply(controller.executeJs(UltraToolsManager.buildIframesJs()), "Iframes")
                "/videos" -> jsonReply(controller.executeJs(UltraToolsManager.buildVideosJs()), "Videos/Audio")
                "/svgs" -> jsonReply(controller.executeJs(UltraToolsManager.buildSvgsJs()), "SVGs")
                "/fonts" -> jsonReply(controller.executeJs(UltraToolsManager.buildFontsJs()), "WebFonts")
                "/comments" -> jsonReply(controller.executeJs(UltraToolsManager.buildCommentsJs()), "HTML Comments")
                "/hidden" -> jsonReply(controller.executeJs(UltraToolsManager.buildHiddenJs()), "Hidden Inputs")
                "/aria" -> jsonReply(controller.executeJs(UltraToolsManager.buildAriaJs()), "ARIA Landmarks")
                "/a11y" -> jsonReply(controller.executeJs(UltraToolsManager.buildA11yAuditJs()), "A11y Audit")
                "/seo" -> jsonReply(controller.executeJs(UltraToolsManager.buildSeoAuditJs()), "SEO Audit")
                "/wordcount" -> jsonReply(controller.executeJs(UltraToolsManager.buildWordCountJs()), "WordCount")
                "/emails", "/phones", "/socials" -> {
                    val raw = DomInspector.cleanJsonResult(controller.executeJs(ProToolsManager.buildContactsJs()))
                    if (wantJson) {
                        RouteReply(200, "application/json; charset=utf-8", raw, "Extract $norm")
                    } else {
                        val obj = safeJson(raw)
                        val key = norm.removePrefix("/")
                        val arr = obj.optJSONArray(key) ?: JSONArray()
                        val txt = buildString {
                            appendLine("📌 Extracted ${key.uppercase()} (${arr.length()}):")
                            for (i in 0 until arr.length()) appendLine("  [${i + 1}] ${arr.optString(i)}")
                        }
                        textReply(txt, "Extract $key (${arr.length()})")
                    }
                }
                "/rss", "/manifest" -> jsonReply(controller.executeJs(UltraToolsManager.buildRssAndManifestJs()), "RSS/Manifest")
                "/globals" -> jsonReply(controller.executeJs(UltraToolsManager.buildGlobalsJs()), "Window Globals")
                "/cookies-js" -> jsonReply(controller.executeJs(UltraToolsManager.buildCookiesJsInfo()), "Document Cookies")

                // ===== B. Browser Interaction & Visual QA =====
                "/click-text" -> jsonReply(controller.executeJs(UltraToolsManager.buildClickTextJs(p("text"))), "Click text")
                "/click-all" -> jsonReply(controller.executeJs(UltraToolsManager.buildClickAllJs(p("selector", "button"), p("limit", "20").toIntOrNull() ?: 20)), "Click all")
                "/clear-input" -> jsonReply(controller.executeJs(UltraToolsManager.buildClearInputJs(p("selector", "input"))), "Clear input")
                "/focus" -> jsonReply(controller.executeJs(UltraToolsManager.buildFocusBlurJs(p("selector", "input"), true)), "Focus")
                "/blur" -> jsonReply(controller.executeJs(UltraToolsManager.buildFocusBlurJs(p("selector", ""), false)), "Blur")
                "/check" -> {
                    val checked = p("checked", "true").let { it != "false" && it != "off" }
                    jsonReply(controller.executeJs(UltraToolsManager.buildCheckJs(p("selector", "input[type=checkbox]"), checked)), "Check")
                }
                "/doubleclick" -> jsonReply(controller.executeJs(UltraToolsManager.buildMouseEventJs(p("selector", "body"), "dblclick")), "DoubleClick")
                "/rightclick" -> jsonReply(controller.executeJs(UltraToolsManager.buildMouseEventJs(p("selector", "body"), "contextmenu")), "RightClick")
                "/scroll-percent" -> jsonReply(controller.executeJs(UltraToolsManager.buildScrollPercentJs(p("percent", "50").toIntOrNull() ?: 50)), "Scroll percent")
                "/scroll-pos" -> jsonReply(controller.executeJs(UltraToolsManager.buildScrollPosJs()), "Scroll position")
                "/zoom" -> jsonReply(controller.executeJs(UltraToolsManager.buildZoomJs(p("level", "1"))), "Zoom")
                "/darkmode" -> {
                    val on = p("enabled", "true").let { it != "false" && it != "off" }
                    jsonReply(controller.executeJs(UltraToolsManager.buildDarkModeJs(on)), "Dark mode $on")
                }
                "/reader" -> {
                    val on = p("enabled", "true").let { it != "false" && it != "off" }
                    jsonReply(controller.executeJs(UltraToolsManager.buildReaderModeJs(on)), "Reader mode $on")
                }
                "/outline" -> {
                    val on = p("enabled", "true").let { it != "false" && it != "off" }
                    jsonReply(controller.executeJs(UltraToolsManager.buildOutlineDebugJs(on)), "Outline debug $on")
                }
                "/hide" -> jsonReply(controller.executeJs(UltraToolsManager.buildVisibilityJs(p("selector", ".ad"), "hide")), "Hide elements")
                "/show" -> jsonReply(controller.executeJs(UltraToolsManager.buildVisibilityJs(p("selector", ".ad"), "show")), "Show elements")
                "/remove" -> jsonReply(controller.executeJs(UltraToolsManager.buildVisibilityJs(p("selector", ".modal"), "remove")), "Remove elements")
                "/set-attr" -> jsonReply(controller.executeJs(UltraToolsManager.buildDomMutateJs(p("selector", "body"), "attr", p("attr", "data-test"), p("value", ""))), "Set attr")
                "/set-text" -> jsonReply(controller.executeJs(UltraToolsManager.buildDomMutateJs(p("selector", "h1"), "text", "", p("text", ""))), "Set text")
                "/set-html" -> jsonReply(controller.executeJs(UltraToolsManager.buildDomMutateJs(p("selector", "body"), "html", "", rawOrParam("html"))), "Set HTML")
                "/inject-js-url" -> jsonReply(controller.executeJs(UltraToolsManager.buildInjectJsUrlJs(p("url", ""))), "Inject JS URL")
                "/title", "/url", "/viewport", "/ua" -> {
                    val raw = DomInspector.cleanJsonResult(controller.executeJs(UltraToolsManager.buildPageIdentityJs()))
                    if (wantJson) {
                        RouteReply(200, "application/json; charset=utf-8", raw, "Identity $norm")
                    } else {
                        val obj = safeJson(raw)
                        val out = when (norm) {
                            "/title" -> obj.optString("title")
                            "/url" -> obj.optString("url")
                            "/ua" -> obj.optString("userAgent")
                            else -> "Viewport: ${obj.optInt("viewportW")}x${obj.optInt("viewportH")} (Screen: ${obj.optInt("screenW")}x${obj.optInt("screenH")}, DPR=${obj.optDouble("dpr", 1.0)})"
                        }
                        textReply(out, "Identity $norm")
                    }
                }

                // ===== C. Storage CRUD, Vitals, Colors, XPath, Markdown =====
                "/ls/get" -> jsonReply(controller.executeJs(UltraToolsManager.buildWebStorageOpJs("local", "get", p("key"))), "localStorage get")
                "/ls/set" -> jsonReply(controller.executeJs(UltraToolsManager.buildWebStorageOpJs("local", "set", p("key"), p("value"))), "localStorage set")
                "/ls/del" -> jsonReply(controller.executeJs(UltraToolsManager.buildWebStorageOpJs("local", "del", p("key"))), "localStorage del")
                "/ls/clear" -> jsonReply(controller.executeJs(UltraToolsManager.buildWebStorageOpJs("local", "clear")), "localStorage clear")
                "/ss/get" -> jsonReply(controller.executeJs(UltraToolsManager.buildWebStorageOpJs("session", "get", p("key"))), "sessionStorage get")
                "/ss/set" -> jsonReply(controller.executeJs(UltraToolsManager.buildWebStorageOpJs("session", "set", p("key"), p("value"))), "sessionStorage set")
                "/ss/del" -> jsonReply(controller.executeJs(UltraToolsManager.buildWebStorageOpJs("session", "del", p("key"))), "sessionStorage del")
                "/ss/clear" -> jsonReply(controller.executeJs(UltraToolsManager.buildWebStorageOpJs("session", "clear")), "sessionStorage clear")
                "/indexeddb", "/caches", "/sw" -> {
                    val mode = norm.removePrefix("/")
                    val res = ProToolsManager.executeAsyncJs(controller, UltraToolsManager.buildIndexedDbAndCachesAsyncJs(mode), 8000L)
                    RouteReply(if (res.ok) 200 else 500, "application/json; charset=utf-8", res.value.ifBlank { """{"status":"error","error":"${res.error}"}""" }, "Inspect $mode", res.ok)
                }
                "/resources" -> {
                    val lim = if (isFull) 5000 else (p("limit", "100").toIntOrNull() ?: 100)
                    jsonReply(controller.executeJs(UltraToolsManager.buildResourcesJs(p("type"), lim)), "Resources")
                }
                "/vitals" -> jsonReply(controller.executeJs(UltraToolsManager.buildVitalsJs()), "Web Vitals")
                "/colors" -> jsonReply(controller.executeJs(UltraToolsManager.buildColorsPaletteJs()), "Color Palette")
                "/computed" -> jsonReply(controller.executeJs(UltraToolsManager.buildComputedStyleJs(p("selector", "body"), p("prop"))), "Computed Style")
                "/xpath" -> {
                    val lim = if (isFull) 5000 else (p("limit", "50").toIntOrNull() ?: 50)
                    jsonReply(controller.executeJs(UltraToolsManager.buildXPathJs(p("expr", "//h1"), lim)), "XPath query")
                }
                "/selector-count", "/exists" -> jsonReply(controller.executeJs(UltraToolsManager.buildSelectorCountOrExistsJs(p("selector", "a"))), "Selector check")
                "/text-find" -> {
                    val lim = if (isFull) 5000 else (p("limit", "40").toIntOrNull() ?: 40)
                    jsonReply(controller.executeJs(UltraToolsManager.buildTextFindJs(p("q", ""), lim)), "Text find")
                }
                "/markdown" -> {
                    val md = DomInspector.cleanJsonResult(controller.executeJs(UltraToolsManager.buildMarkdownExportJs(isFull)))
                    textReply(md, "Markdown export")
                }
                "/jsonld", "/microdata" -> jsonReply(controller.executeJs(UltraToolsManager.buildJsonLdJs()), "JSON-LD")
                "/broken-imgs" -> jsonReply(controller.executeJs(UltraToolsManager.buildBrokenImagesJs()), "Broken images")
                "/forms-fill" -> jsonReply(controller.executeJs(UltraToolsManager.buildFormsFillJs(payload ?: p("data", "{}"))), "Forms fill")

                // ===== D. Bookmarks, Snippets & Macros =====
                "/bookmark/add" -> {
                    val url = p("url").ifBlank { (controller.getBrowserState()["url"] as? String) ?: "https://example.com" }
                    val b = UltraToolsManager.addBookmark(p("name", "home"), url)
                    textReply("[✓] Saved bookmark '${b.name}' -> ${b.url}", "Bookmark add ${b.name}")
                }
                "/bookmark/list" -> {
                    val list = UltraToolsManager.listBookmarks()
                    val txt = if (list.isEmpty()) "🔖 No bookmarks yet (use: tbrowser bookmark add <name> [url])"
                    else "🔖 Bookmarks (${list.size}):\n" + list.joinToString("\n") { "  • ${it.name} -> ${it.url}" }
                    textReply(txt, "Bookmark list (${list.size})")
                }
                "/bookmark/open" -> {
                    val b = UltraToolsManager.getBookmark(p("name"))
                        ?: return textReply("[!] Bookmark not found: ${p("name")}", "Bookmark missing", 404)
                    controller.openUrl(b.url, waitForLoad = true)
                    textReply("[✓] Opened bookmark '${b.name}' -> ${b.url}", "Bookmark open ${b.name}")
                }
                "/bookmark/del" -> {
                    val ok = UltraToolsManager.deleteBookmark(p("name"))
                    textReply(if (ok) "[✓] Deleted bookmark '${p("name")}'" else "[!] Bookmark not found", "Bookmark del", if (ok) 200 else 404)
                }
                "/snippet/add" -> {
                    val code = rawOrParam("code")
                    val s = UltraToolsManager.addSnippet(p("name", "snip1"), code)
                    textReply("[✓] Saved JS snippet '${s.name}' (${s.code.length} chars)", "Snippet add ${s.name}")
                }
                "/snippet/list" -> {
                    val list = UltraToolsManager.listSnippets()
                    val txt = if (list.isEmpty()) "📜 No JS snippets yet (use: tbrowser snippet add <name> <js>)"
                    else "📜 Saved JS Snippets (${list.size}):\n" + list.joinToString("\n") { "  • ${it.name}: ${it.code.take(70)}" }
                    textReply(txt, "Snippet list (${list.size})")
                }
                "/snippet/run" -> {
                    val s = UltraToolsManager.getSnippet(p("name"))
                        ?: return textReply("[!] Snippet not found: ${p("name")}", "Snippet missing", 404)
                    val res = controller.executeJs(s.code)
                    textReply(res, "Snippet run ${s.name}")
                }
                "/snippet/del" -> {
                    val ok = UltraToolsManager.deleteSnippet(p("name"))
                    textReply(if (ok) "[✓] Deleted snippet '${p("name")}'" else "[!] Snippet not found", "Snippet del", if (ok) 200 else 404)
                }
                "/macro/add" -> {
                    val rawSteps = rawOrParam("steps")
                    val steps = rawSteps.split(";").map { it.trim() }.filter { it.isNotEmpty() }
                    val m = UltraToolsManager.saveMacro(p("name", "m1"), steps)
                    textReply("[✓] Saved macro '${m.name}' (${m.steps.size} steps)", "Macro add ${m.name}")
                }
                "/macro/list" -> {
                    val list = UltraToolsManager.listMacros()
                    val txt = if (list.isEmpty()) "🤖 No macros yet (use: tbrowser macro add <name> 'open https://...; scroll down')"
                    else "🤖 Saved Macros (${list.size}):\n" + list.joinToString("\n") { "  • ${it.name} (${it.steps.size} steps): ${it.steps.joinToString(" ; ")}" }
                    textReply(txt, "Macro list (${list.size})")
                }
                "/macro/run" -> {
                    val logs = UltraToolsManager.runMacro(controller, p("name"))
                    textReply("🤖 Macro '${p("name")}' output:\n" + logs.joinToString("\n"), "Macro run ${p("name")}")
                }
                "/macro/del" -> {
                    val ok = UltraToolsManager.deleteMacro(p("name"))
                    textReply(if (ok) "[✓] Deleted macro '${p("name")}'" else "[!] Macro not found", "Macro del", if (ok) 200 else 404)
                }

                // ===== E. Network, HTTP, TLS, Favicon, CSP, Cookie & Cache Auditors =====
                "/net/head" -> textReply(UltraNetDevToolsManager.httpHead(p("url", "https://example.com")), "HTTP HEAD")
                "/net/options" -> textReply(UltraNetDevToolsManager.httpOptions(p("url", "https://example.com")), "HTTP OPTIONS")
                "/net/cors" -> textReply(UltraNetDevToolsManager.corsCheck(p("url", "https://example.com"), p("origin", "https://example.org")), "CORS check")
                "/net/get" -> textReply(UltraNetDevToolsManager.httpSimple("GET", p("url", "https://example.com"), null, isFull), "HTTP GET")
                "/net/post" -> textReply(UltraNetDevToolsManager.httpSimple("POST", p("url", "https://example.com"), rawOrParam("body"), isFull), "HTTP POST")
                "/net/port" -> {
                    val host = p("host", "example.com")
                    val port = p("port", "443").toIntOrNull() ?: 443
                    val (open, ms) = UltraNetDevToolsManager.checkTcpPort(host, port, p("timeout", "2000").toIntOrNull() ?: 2000)
                    textReply("🔌 TCP $host:$port -> ${if (open) "OPEN (${ms}ms)" else "CLOSED/FILTERED (${ms}ms)"}", "TCP check $host:$port")
                }
                "/net/ports" -> textReply(UltraNetDevToolsManager.scanCommonPorts(p("host", "example.com")), "Common ports")
                "/net/dns-all" -> textReply(UltraNetDevToolsManager.dnsAll(p("host", "example.com")), "DNS all")
                "/net/rdns" -> textReply(UltraNetDevToolsManager.reverseDns(p("ip", "1.1.1.1")), "Reverse DNS")
                "/net/ip-info" -> textReply(UltraNetDevToolsManager.localNetworkInfo(), "Local IP info")
                "/net/tls-ciphers" -> textReply(UltraNetDevToolsManager.tlsCiphers(p("host", "example.com"), p("port", "443").toIntOrNull() ?: 443), "TLS ciphers")
                "/net/sitemap" -> textReply(UltraNetDevToolsManager.parseSitemap(p("url", "https://example.com"), isFull), "Sitemap parser")
                "/net/robots-check" -> textReply(UltraNetDevToolsManager.checkRobotsRule(p("url", "https://example.com"), p("path", "/")), "Robots check")
                "/net/well-known" -> textReply(UltraNetDevToolsManager.probeWellKnown(p("url", "https://example.com")), "Well-Known probe")
                "/net/favicon-hash" -> textReply(UltraNetDevToolsManager.faviconHash(p("url", "https://example.com")), "Favicon hash")
                "/net/csp" -> textReply(UltraNetDevToolsManager.fetchAndAuditCsp(p("url", "https://example.com")), "CSP audit")
                "/net/cookie-audit" -> textReply(UltraNetDevToolsManager.fetchAndAuditCookies(p("url", "https://example.com")), "Cookie audit")
                "/net/cache-audit" -> textReply(UltraNetDevToolsManager.fetchCacheAudit(p("url", "https://example.com")), "Cache audit")
                "/net/url-parse" -> textReply(UltraNetDevToolsManager.parseUrlDetails(p("url", "https://example.com")), "URL parse")
                "/net/watch-url" -> textReply(UltraNetDevToolsManager.watchUrlChange(p("url", "https://example.com")), "Watch URL")

                // ===== F. Developer, Crypto, JSON, Regex, Time, CIDR, Cron, Chmod & Text =====
                "/dev/uuid" -> textReply(UltraNetDevToolsManager.generateUuids(p("count", "1").toIntOrNull() ?: 1), "UUID")
                "/dev/rand" -> textReply(UltraNetDevToolsManager.generateRandom(p("type", "hex"), p("len", "32").toIntOrNull() ?: 32), "Random token")
                "/dev/hash" -> textReply(UltraNetDevToolsManager.hashAll(rawOrParam("data"), p("algo", "all")), "Hash")
                "/dev/hmac" -> textReply(UltraNetDevToolsManager.hmacHex(p("secret", "key"), rawOrParam("data"), p("algo", "sha256")), "HMAC")
                "/dev/b32" -> textReply(UltraNetDevToolsManager.base32Encode(rawOrParam("data")), "Base32 encode")
                "/dev/b32d" -> textReply(UltraNetDevToolsManager.base32Decode(rawOrParam("data")), "Base32 decode")
                "/dev/rot13" -> textReply(UltraNetDevToolsManager.rot13(rawOrParam("data")), "ROT13")
                "/dev/html-enc" -> textReply(UltraNetDevToolsManager.htmlEncode(rawOrParam("data")), "HTML encode")
                "/dev/html-dec" -> textReply(UltraNetDevToolsManager.htmlDecode(rawOrParam("data")), "HTML decode")
                "/dev/unicode-esc" -> textReply(UltraNetDevToolsManager.unicodeEscape(rawOrParam("data")), "Unicode escape")
                "/dev/unicode-unesc" -> textReply(UltraNetDevToolsManager.unicodeUnescape(rawOrParam("data")), "Unicode unescape")
                "/dev/json-pretty" -> textReply(UltraNetDevToolsManager.jsonTool("pretty", rawOrParam("data")), "JSON pretty")
                "/dev/json-minify" -> textReply(UltraNetDevToolsManager.jsonTool("minify", rawOrParam("data")), "JSON minify")
                "/dev/json-keys" -> textReply(UltraNetDevToolsManager.jsonTool("keys", rawOrParam("data")), "JSON keys")
                "/dev/json-get" -> textReply(UltraNetDevToolsManager.jsonTool("get", rawOrParam("data"), p("path")), "JSON get")
                "/dev/regex-test" -> textReply(UltraNetDevToolsManager.regexTest(p("pattern", ".*"), rawOrParam("data"), isFull), "Regex test")
                "/dev/regex-extract" -> {
                    val sourceText = rawOrParam("data").ifBlank { controller.getPageText() }
                    textReply(UltraNetDevToolsManager.regexTest(p("pattern", "\\w+"), sourceText, isFull), "Regex extract")
                }
                "/dev/time-now" -> textReply(UltraNetDevToolsManager.timeNow(), "Time now")
                "/dev/time-conv" -> textReply(UltraNetDevToolsManager.timeConvert(p("value", "0")), "Time convert")
                "/dev/cidr" -> textReply(UltraNetDevToolsManager.calculateCidr(p("cidr", "192.168.1.0/24")), "CIDR calc")
                "/dev/http-code" -> textReply(UltraNetDevToolsManager.explainHttpCode(p("code", "200").toIntOrNull() ?: 200), "HTTP code")
                "/dev/mime" -> textReply(UltraNetDevToolsManager.lookupMime(p("q", "json")), "MIME lookup")
                "/dev/chmod" -> textReply(UltraNetDevToolsManager.chmodCalc(p("value", "755")), "Chmod calc")
                "/dev/cron" -> textReply(UltraNetDevToolsManager.explainCron(p("expr", "*/15 * * * *")), "Cron explain")
                "/dev/diff-text" -> textReply(UltraNetDevToolsManager.diffText(p("a", ""), p("b", "")), "Text diff")
                "/dev/case" -> textReply(UltraNetDevToolsManager.convertCase(p("mode", "snake"), rawOrParam("data")), "Case convert")
                "/dev/slugify" -> textReply(UltraNetDevToolsManager.slugify(rawOrParam("data")), "Slugify")
                "/dev/stats-text" -> textReply(UltraNetDevToolsManager.textStats(rawOrParam("data")), "Text stats")
                "/dev/entropy" -> {
                    val d = rawOrParam("data")
                    val ent = UltraNetDevToolsManager.shannonEntropy(d)
                    textReply("Entropy: %.4f bits/char (len=${d.length})".format(java.util.Locale.US, ent), "Entropy")
                }
                "/dev/qr" -> textReply(UltraNetDevToolsManager.renderTerminalBadgeQr(rawOrParam("data").ifBlank { "https://example.com" }), "Visual matrix")

                else -> RouteReply(404, "application/json; charset=utf-8", """{"status":"error","message":"Not found: $path"}""", "404 $path", false)
            }
        } catch (e: Exception) {
            RouteReply(400, "text/plain; charset=utf-8", "[!] Error in $norm: ${e.message}", "Error $norm", false)
        }
    }

    private fun extractField(payload: String?, field: String): String? {
        if (payload.isNullOrBlank()) return null
        return try {
            val obj = JSONObject(payload)
            if (obj.has(field) && !obj.isNull(field)) obj.getString(field) else null
        } catch (_: Exception) {
            null
        }
    }

    private fun safeJson(raw: String): JSONObject = try { JSONObject(raw) } catch (_: Exception) { JSONObject() }
}
