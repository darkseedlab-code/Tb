package com.example

import com.example.model.CommandLogItem
import com.example.util.CommandLogger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ExampleUnitTest {

    @Before
    fun setup() {
        CommandLogger.clear()
    }

    @Test
    fun addition_isCorrect() {
        assertEquals(4, 2 + 2)
    }

    @Test
    fun commandLogger_recordsAndRetrievesLogs() {
        CommandLogger.record(
            method = "POST",
            endpoint = "/open",
            payload = "{\"url\":\"https://github.com\"}",
            statusCode = 200,
            responseSummary = "Loaded: https://github.com",
            durationMs = 45,
            isSuccess = true,
            clientIp = "127.0.0.1"
        )

        val logs = CommandLogger.getLogs()
        assertEquals(1, logs.size)
        val item = logs[0]
        assertEquals("POST", item.method)
        assertEquals("/open", item.endpoint)
        assertEquals(200, item.statusCode)
        assertTrue(item.isSuccess)
        assertEquals("127.0.0.1", item.clientIp)
    }

    @Test
    fun commandLogger_generatesAccurateCurl() {
        val item = CommandLogItem(
            method = "POST",
            endpoint = "/click",
            payload = "{\"selector\":\"button.submit\"}",
            statusCode = 200
        )
        val curl = CommandLogger.generateCurlCommand(item, 8765)
        assertTrue(curl.contains("curl -s -X POST"))
        assertTrue(curl.contains("http://127.0.0.1:8765/click"))
        assertTrue(curl.contains("button.submit"))
    }

    @Test
    fun commandLogger_clearsLogsSuccessfully() {
        CommandLogger.record("GET", "/status")
        assertEquals(1, CommandLogger.getLogs().size)

        CommandLogger.clear()
        assertEquals(0, CommandLogger.getLogs().size)
    }

    @Test
    fun commandLogger_exportsValidText() {
        CommandLogger.record(
            method = "GET",
            endpoint = "/text",
            statusCode = 200,
            responseSummary = "Hello World",
            durationMs = 12
        )

        val text = CommandLogger.exportLogsAsText()
        assertTrue(text.contains("GET /text"))
        assertTrue(text.contains("Hello World"))
    }

    @Test
    fun headlessCommand_recordedProperly() {
        CommandLogger.record(
            method = "POST",
            endpoint = "/headless/open",
            payload = "{\"url\":\"https://example.com\"}",
            statusCode = 200,
            responseSummary = "[Headless] Open: https://example.com",
            durationMs = 120,
            isSuccess = true
        )

        val logs = CommandLogger.getLogs()
        assertEquals(1, logs.size)
        assertEquals("/headless/open", logs[0].endpoint)
        assertTrue(logs[0].responseSummary.contains("[Headless]"))
    }

    @Test
    fun headlessVirtualLayout_is720x1520() {
        assertEquals(720, com.example.server.HeadlessWebEngine.VIRTUAL_WIDTH)
        assertEquals(1520, com.example.server.HeadlessWebEngine.VIRTUAL_HEIGHT)
    }

    @Test
    fun domInspector_buildsValidGetElementJs() {
        val js = com.example.util.DomInspector.buildGetElementJs("button.submit", "disabled")
        assertTrue(js.contains("document.querySelector('button.submit')"))
        assertTrue(js.contains("reqAttr = 'disabled'"))
        assertTrue(js.contains("outerHTML"))
        assertTrue(js.contains("getBoundingClientRect"))
    }

    @Test
    fun domInspector_buildsValidGetElementsJs() {
        val js = com.example.util.DomInspector.buildGetElementsJs("a.nav", 15)
        assertTrue(js.contains("document.querySelectorAll('a.nav')"))
        assertTrue(js.contains("15"))
    }

    @Test
    fun domInspector_buildsValidDomSummaryJs() {
        val js = com.example.util.DomInspector.buildGetDomSummaryJs()
        assertTrue(js.contains("document.title"))
        assertTrue(js.contains("readyState"))
        assertTrue(js.contains("headings"))
        assertTrue(js.contains("inputs"))
        assertTrue(js.contains("buttons"))
    }

    @Test
    fun domInspector_cleanJsonResult_unwrapsQuotedJson() {
        val quoted = "\"{\\\"found\\\":true,\\\"tagName\\\":\\\"button\\\"}\""
        val cleaned = com.example.util.DomInspector.cleanJsonResult(quoted)
        assertEquals("{\"found\":true,\"tagName\":\"button\"}", cleaned)

        val direct = "{\"found\":true}"
        val directCleaned = com.example.util.DomInspector.cleanJsonResult(direct)
        assertEquals("{\"found\":true}", directCleaned)
    }

    @Test
    fun cookieFormatter_generatesValidNetscapeCookieFile() {
        val raw = "session-id=261-2207103-7200860; i18n-prefs=INR; lc-acbin=en_IN; csm-hit=s-W375G72S8"
        val netscape = com.example.util.CookieFormatter.toNetscapeFormat("https://www.amazon.in", raw)

        assertTrue(netscape.startsWith("# Netscape HTTP Cookie File"))
        assertTrue(netscape.contains("\tsession-id\t261-2207103-7200860"))
        assertTrue(netscape.contains("\ti18n-prefs\tINR"))
        assertTrue(netscape.contains("\tlc-acbin\ten_IN"))
        assertTrue(netscape.contains("\tcsm-hit\ts-W375G72S8"))

        // Check columns separation by tab
        val lines = netscape.lines().filter { !it.startsWith("#") && it.isNotBlank() }
        assertEquals(4, lines.size)
        for (line in lines) {
            val cols = line.split("\t")
            assertEquals(7, cols.size) // domain, flag, path, secure, expiry, name, val
            assertEquals("/", cols[2])
            assertTrue(cols[4].toLong() > 1700000000L) // Unix timestamp
        }
    }

    @Test
    fun bugHuntRepository_hasOver50CommandsCoveringAtoZ() {
        val total = com.example.util.BugHuntCommandsRepository.commands.size
        assertTrue("Total commands should be 50+, was $total", total >= 50)
        
        // Verify every letter A through Z is present
        val letters = com.example.util.BugHuntCommandsRepository.commands.map { it.letter }.toSet()
        for (char in 'A'..'Z') {
            assertTrue("Letter $char should have at least one bug hunting command", letters.contains(char))
        }
    }

    @Test
    fun bugHuntRepository_filtersAndRendersCorrectly() {
        val nmapResults = com.example.util.BugHuntCommandsRepository.filterCommands("nmap", "All", null)
        assertTrue(nmapResults.isNotEmpty())

        val subfinderResults = com.example.util.BugHuntCommandsRepository.filterCommands("", "Subdomain Recon", 'S')
        assertTrue(subfinderResults.any { it.tool == "Subfinder" })

        val cmd = subfinderResults.first { it.tool == "Subfinder" }
        val rendered = cmd.render("mycompany.com")
        assertEquals("subfinder -d mycompany.com -silent -all -recursive -o subfinder_subs.txt", rendered)
    }

    @Test
    fun websiteStructureExtractor_buildsValidExtractionJs() {
        val js = com.example.util.WebsiteStructureExtractor.buildExtractionJs()
        assertTrue(js.contains("script[src]"))
        assertTrue(js.contains("link[rel*=stylesheet]"))
        assertTrue(js.contains("img[src]"))
        assertTrue(js.contains("a[href]"))
        assertTrue(js.contains("form[action]"))
        assertTrue(js.contains("robots.txt"))
        assertTrue(js.contains("favicon.ico"))
        assertTrue(js.contains("sitemap.xml"))
    }

    @Test
    fun responseInterceptor_appliesMatchReplaceAndStatusHeaderRules() {
        val mgr = com.example.util.ResponseInterceptorManager
        mgr.setInterceptEnabled(false)
        mgr.clearRules()
        mgr.clearTrafficHistory()

        mgr.addRule(
            com.example.model.InterceptRule(
                name = "Test API Rewrite",
                urlPattern = "*api/v1/user*",
                matchText = "\"isPro\":false",
                replaceText = "\"isPro\":true",
                overrideStatusCode = 200,
                overrideHeaders = mapOf("X-Modified-By" to "TermuxBrowser")
            )
        )

        assertTrue(mgr.matchesUrlPattern("https://shop.example.com/api/v1/user?id=5", "*api/v1/user*"))
        assertFalse(mgr.matchesUrlPattern("https://shop.example.com/home", "*api/v1/user*"))

        val result = mgr.applyRulesToResponse(
            url = "https://shop.example.com/api/v1/user",
            initialStatusCode = 403,
            initialHeaders = mapOf("Content-Type" to "application/json"),
            initialBody = """{"user":"nitin","isPro":false}"""
        )

        assertTrue(result.wasModified)
        assertEquals(200, result.statusCode)
        assertEquals("""{"user":"nitin","isPro":true}""", result.body)
        assertEquals("TermuxBrowser", result.headers["X-Modified-By"])

        mgr.clearRules()
    }

    @Test
    fun responseInterceptor_livePauseModifyAndSendWorksAcrossThreads() {
        val mgr = com.example.util.ResponseInterceptorManager
        mgr.clearRules()
        mgr.clearTrafficHistory()
        mgr.setScopeFilter("example.com")
        mgr.setInterceptTextOnly(true)
        mgr.setInterceptEnabled(true)

        var processedResult: com.example.util.ResponseInterceptorManager.ProcessedResponse? = null
        val worker = Thread {
            processedResult = mgr.processLiveResponse(
                url = "https://example.com/api/status",
                method = "GET",
                requestHeaders = emptyMap(),
                statusCode = 403,
                reasonPhrase = "Forbidden",
                mimeType = "application/json",
                encoding = "UTF-8",
                responseHeaders = mapOf("Content-Type" to "application/json"),
                responseBody = """{"allowed":false}""",
                isBinary = false,
                source = "http",
                startTimeMs = System.currentTimeMillis(),
                timeoutSec = 5
            )
        }
        worker.start()

        // Wait briefly for the worker thread to enqueue the paused response
        var pending: com.example.model.PendingIntercept? = null
        for (i in 0 until 30) {
            pending = mgr.getPendingById(null)
            if (pending != null) break
            Thread.sleep(50)
        }
        assertNotNull("Expected a paused response in the live queue", pending)

        // Simulate Termux CLI editing and forwarding the live response
        mgr.resolvePending(
            id = pending!!.id,
            action = com.example.model.InterceptAction.MODIFY,
            modifiedStatusCode = 200,
            modifiedHeaders = mapOf("X-Termux-Live" to "patched"),
            modifiedBody = """{"allowed":true}"""
        )

        worker.join(3000)
        assertNotNull(processedResult)
        assertTrue(processedResult!!.wasModified)
        assertFalse(processedResult!!.wasDropped)
        assertEquals(200, processedResult!!.statusCode)
        assertEquals("""{"allowed":true}""", processedResult!!.body)
        assertEquals("patched", processedResult!!.headers["X-Termux-Live"])

        mgr.setInterceptEnabled(false)
        mgr.setScopeFilter("")
        mgr.clearTrafficHistory()
    }

    @Test
    fun siteZipExporter_sanitizesPathsAndCreatesValidZipArchive() {
        val safePath = com.example.util.SiteZipExporter.sanitizeZipEntryPath("../../etc/passwd?v=1#top")
        assertFalse(safePath.contains(".."))
        assertEquals("etc/passwd", safePath)

        val entries = linkedMapOf(
            "example.com/index.html" to "<html><body>Hello</body></html>".toByteArray(),
            "example.com/js/app.js" to "console.log('ok');".toByteArray(),
            "example.com/css/style.css" to "body { color: #fff; }".toByteArray()
        )
        val zipBytes = com.example.util.SiteZipExporter.createZipArchive(entries)
        assertTrue("ZIP archive should be non-empty", zipBytes.size > 40)

        val extractedNames = mutableListOf<String>()
        java.util.zip.ZipInputStream(java.io.ByteArrayInputStream(zipBytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                extractedNames.add(entry.name)
                entry = zis.nextEntry
            }
        }
        assertEquals(3, extractedNames.size)
        assertTrue(extractedNames.contains("example.com/index.html"))
        assertTrue(extractedNames.contains("example.com/js/app.js"))
        assertTrue(extractedNames.contains("example.com/css/style.css"))
    }

    @Test
    fun webSecurityAuditor_gradesHeadersAndDecodesJwt() {
        val strongHeaders = mapOf(
            "Strict-Transport-Security" to "max-age=31536000; includeSubDomains",
            "Content-Security-Policy" to "default-src 'self'",
            "X-Frame-Options" to "DENY",
            "X-Content-Type-Options" to "nosniff",
            "Referrer-Policy" to "strict-origin-when-cross-origin",
            "Permissions-Policy" to "camera=()",
            "Cross-Origin-Opener-Policy" to "same-origin",
            "Cross-Origin-Resource-Policy" to "same-origin"
        )
        val strongAudit = com.example.util.WebSecurityAuditor.evaluateSecurityHeaders(strongHeaders)
        assertEquals(100, strongAudit.score)
        assertEquals("A+", strongAudit.grade)

        val weakAudit = com.example.util.WebSecurityAuditor.evaluateSecurityHeaders(
            mapOf("X-Powered-By" to "PHP/7.4", "Access-Control-Allow-Origin" to "*")
        )
        assertEquals("F", weakAudit.grade)
        assertTrue(weakAudit.infoLeaks.containsKey("x-powered-by"))

        // Standard Base64URL JWT sample: {"alg":"HS256","typ":"JWT"}.{"sub":"123","role":"tester","exp":9999999999}.sig
        val sampleJwt = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJzdWIiOiIxMjMiLCJyb2xlIjoidGVzdGVyIiwiZXhwIjo5OTk5OTk5OTk5fQ.signature"
        val decoded = com.example.util.WebSecurityAuditor.decodeJwtToken(sampleJwt, "localStorage", "auth_token")
        assertNotNull(decoded)
        assertTrue(decoded!!.headerJson.contains("HS256"))
        assertTrue(decoded.payloadJson.contains("\"role\":\"tester\""))
        assertEquals(false, decoded.isExpired)
    }

    @Test
    fun webViewConfigHelper_cleansUserAgentAndDetectsGoogleAuthAndIntents() {
        val rawWvUa = "Mozilla/5.0 (Linux; Android 14; SM-S918B Build/UP1A.231005.007; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/131.0.6778.135 Mobile Safari/537.36"
        val cleanUa = com.example.util.WebViewConfigHelper.buildCleanMobileUserAgent(rawWvUa)
        assertFalse("Cleaned UA must not contain '; wv'", cleanUa.contains("; wv"))
        assertFalse("Cleaned UA must not contain 'Version/4.0'", cleanUa.contains("Version/4.0"))
        assertTrue("Cleaned UA must retain Chrome token", cleanUa.contains("Chrome/131.0.6778.135"))

        assertTrue(com.example.util.WebViewConfigHelper.isGoogleAuthOrAccountUrl("https://accounts.google.com/ServiceLogin?service=youtube"))
        assertTrue(com.example.util.WebViewConfigHelper.isGoogleAuthOrAccountUrl("https://accounts.youtube.com/accounts/SetSID"))
        assertFalse(com.example.util.WebViewConfigHelper.isGoogleAuthOrAccountUrl("https://m.youtube.com/watch?v=123"))

        val intentUrl = "intent://m.youtube.com/feed/you#Intent;scheme=https;package=com.google.android.youtube;S.browser_fallback_url=https%3A%2F%2Fm.youtube.com%2Ffeed%2Fyou;end"
        assertEquals(
            "https://m.youtube.com/feed/you",
            com.example.util.WebViewConfigHelper.extractFallbackHttpUrlFromIntent(intentUrl)
        )
    }

    @Test
    fun siteVirtualFsManager_buildsVirtualTreeListsFoldersAndSearches() {
        val vfs = com.example.util.SiteVirtualFsManager
        assertEquals("/data/manifest.json", vfs.normalizeVirtualPath("manifest.json", "/data"))
        assertEquals("/", vfs.normalizeVirtualPath("..", "/data"))
        assertEquals("/_external/cdn.example.com", vfs.normalizeVirtualPath("/_external/cdn.example.com/js/.."))

        val files = listOf(
            com.example.util.WebsiteStructureExtractor.SiteFileItem(
                url = "https://example.com/data/manifest.json",
                pathname = "/data/manifest.json",
                filename = "manifest.json",
                extension = "json",
                category = "Icon/Config",
                tag = "link",
                query = "",
                host = "example.com"
            ),
            com.example.util.WebsiteStructureExtractor.SiteFileItem(
                url = "https://example.com/robots.txt",
                pathname = "/robots.txt",
                filename = "robots.txt",
                extension = "txt",
                category = "Config/File",
                tag = "standard",
                query = "",
                host = "example.com"
            )
        )
        val extFiles = listOf(
            com.example.util.WebsiteStructureExtractor.SiteFileItem(
                url = "https://static.cdn.com/js/app.js",
                pathname = "/js/app.js",
                filename = "app.js",
                extension = "js",
                category = "Script",
                tag = "perf:script",
                query = "",
                host = "static.cdn.com",
                size = 4096,
                isExternal = true
            )
        )

        val snap = vfs.buildSnapshot(
            targetUrl = "https://example.com/",
            host = "example.com",
            title = "Example",
            renderedHtml = "<html><body>Real HTML</body></html>",
            files = files,
            externalFiles = extFiles
        )

        val (rootEntry, rootItems) = vfs.listDirectory(snap, "/")
        assertNotNull(rootEntry)
        assertTrue(rootEntry!!.isDirectory)
        assertTrue(rootItems.any { it.name == "data" && it.isDirectory })
        assertTrue(rootItems.any { it.name == "_external" && it.isDirectory })
        assertTrue(rootItems.any { it.name == "index.html" && !it.isDirectory })

        val (_, dataItems) = vfs.listDirectory(snap, "/data")
        assertEquals(1, dataItems.size)
        assertEquals("manifest.json", dataItems[0].name)

        val matches = vfs.searchEntries(snap, "app.js")
        assertTrue(matches.any { it.path == "/_external/static.cdn.com/js/app.js" })

        val tree = vfs.renderTree(snap, "/")
        assertTrue(tree.contains("manifest.json"))
        assertTrue(tree.contains("static.cdn.com"))
    }

    @Test
    fun siteVirtualFsManager_extractsInlinePayloadsSupportsIndexNavigationAndGrep() = kotlinx.coroutines.runBlocking {
        val vfs = com.example.util.SiteVirtualFsManager
        val html = """
            <html>
              <head>
                <style>body { background: #111; color: #eee; font-family: monospace; }</style>
                <script id="__NEXT_DATA__" type="application/json">{"user":"mk_kumar_2637","verified":true,"followers":1234}</script>
                <script>window.__APP_CONFIG__ = { apiBase: "/api/v1/profile", debug: false };</script>
              </head>
              <body>Hello Instagram Profile</body>
            </html>
        """.trimIndent()

        val snap = vfs.buildSnapshot(
            targetUrl = "https://www.instagram.com/mk_kumar_2637",
            host = "www.instagram.com",
            title = "Profile",
            renderedHtml = html,
            files = emptyList(),
            externalFiles = emptyList()
        )

        // Verify /_inline directory and real inline payloads were extracted
        val (_, inlineChildren) = vfs.listDirectory(snap, "/_inline")
        assertTrue("Expected __NEXT_DATA__.json in /_inline", inlineChildren.any { it.name == "__NEXT_DATA__.json" })
        assertTrue("Expected script_1.js in /_inline", inlineChildren.any { it.name == "script_1.js" })
        assertTrue("Expected style_1.css in /_inline", inlineChildren.any { it.name == "style_1.css" })

        // Verify 1-based numeric index resolution (e.g., `cd 1` -> /_inline)
        assertEquals("/_inline", vfs.resolveEntryPath(snap, "1", "/"))
        val statDir = vfs.statEntry(snap, "1", "/")
        assertTrue(statDir.exists)
        assertTrue(statDir.isDirectory)
        assertEquals("/_inline", statDir.path)

        val statFile = vfs.statEntry(snap, "2", "/")
        assertTrue(statFile.exists)
        assertFalse(statFile.isDirectory)
        assertEquals("/index.html", statFile.path)

        // Verify live reading & grepping inside inline JSON without any network call
        val liveJson = vfs.readLiveFile(snap, "__NEXT_DATA__.json", "/_inline")
        assertTrue(liveJson.found)
        assertEquals(200, liveJson.statusCode)
        assertTrue(liveJson.textContent.contains("mk_kumar_2637"))

        val (_, grepMatches) = vfs.grepLiveFile(snap, "__NEXT_DATA__.json", "mk_kumar_2637", "/_inline")
        assertEquals(1, grepMatches.size)
        assertTrue(grepMatches[0].line.contains("mk_kumar_2637"))
    }
}



