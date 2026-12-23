package com.example

import com.example.server.TermuxCliScriptGenerator
import com.example.server.TermuxHttpServer
import com.example.server.UltraToolsRouteHandler
import com.example.util.UltraNetDevToolsManager
import com.example.util.UltraToolsManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/**
 * Comprehensive verification suite for all 110+ new Ultra-Pro v5.0 commands & tools.
 * Tests:
 * 1. Pure-JVM correctness of every UltraNetDevToolsManager & UltraToolsManager engine.
 * 2. Live bash execution of EVERY SINGLE ONE of the 115+ new CLI commands against a real localhost
 *    HTTP server verifying:
 *    - exit code 0 for every command
 *    - proper `url_enc` query encoding AND real HTTP POST body delivery
 *    - 100% route support in `TermuxHttpServer.isRouteSupported`
 *    - real end-to-end outputs for dev/crypto/network utilities
 */
class UltraV5CommandsVerificationTest {

    @Test
    fun ultraNetDevTools_allPureJvmEnginesProduceAccurateResults() {
        // UUID & Random
        val uuids = UltraNetDevToolsManager.generateUuids(3).lines()
        assertEquals(3, uuids.size)
        assertTrue(uuids.all { it.length == 36 })
        assertEquals(24, UltraNetDevToolsManager.generateRandom("hex", 24).length)
        assertEquals(16, UltraNetDevToolsManager.generateRandom("pass", 16).length)

        // Hashing & HMAC
        assertEquals(
            "2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824",
            UltraNetDevToolsManager.hashAll("hello", "sha256")
        )
        assertTrue(UltraNetDevToolsManager.hashAll("hello", "all").contains("SHA-512"))
        val hmac = UltraNetDevToolsManager.hmacHex("secret", "hello", "sha256")
        assertEquals("88aab3ede8d3adf94d26ab90d3bafd4a2083070c3bcce9c014ee04a443847c0b", hmac)

        // Base32, ROT13, HTML entities, Unicode escapes
        val b32 = UltraNetDevToolsManager.base32Encode("Termux")
        assertEquals("Termux", UltraNetDevToolsManager.base32Decode(b32))
        assertEquals("Uryyb", UltraNetDevToolsManager.rot13("Hello"))
        assertEquals("Hello", UltraNetDevToolsManager.rot13("Uryyb"))
        val he = UltraNetDevToolsManager.htmlEncode("<a href=\"x\">'&</a>")
        assertEquals("&lt;a href=&quot;x&quot;&gt;&#x27;&amp;&lt;/a&gt;", he)
        assertEquals("<a href=\"x\">'&</a>", UltraNetDevToolsManager.htmlDecode(he))
        val ue = UltraNetDevToolsManager.unicodeEscape("Hi \u2713")
        assertTrue(ue.contains("\\u2713"))
        assertEquals("Hi \u2713", UltraNetDevToolsManager.unicodeUnescape(ue))

        // JSON tools
        val rawJson = """{"user":{"name":"Nitin","role":"pro"},"active":true}"""
        assertTrue(UltraNetDevToolsManager.jsonTool("pretty", rawJson).contains("\n"))
        assertEquals(rawJson, UltraNetDevToolsManager.jsonTool("minify", "{ \"user\" : { \"name\" : \"Nitin\", \"role\" : \"pro\" }, \"active\" : true }"))
        assertTrue(UltraNetDevToolsManager.jsonTool("keys", rawJson).contains("role"))
        assertEquals("pro", UltraNetDevToolsManager.jsonTool("get", rawJson, "user.role"))

        // Regex, Time, CIDR, HTTP code, MIME, Chmod, Cron, Diff, Case, Slugify, Entropy, QR
        assertTrue(UltraNetDevToolsManager.regexTest("v(\\d+)", "tbrowser v5").contains("v5"))
        assertTrue(UltraNetDevToolsManager.timeNow().contains("ISO-8601"))
        assertTrue(UltraNetDevToolsManager.timeConvert("0").contains("1970-01-01T00:00:00Z"))
        assertTrue(UltraNetDevToolsManager.timeConvert("1970-01-01T00:00:00Z").contains("Unix(s)=0"))
        val cidrOut = UltraNetDevToolsManager.calculateCidr("192.168.1.10/24")
        assertTrue(cidrOut.contains("192.168.1.0/24"))
        assertTrue(cidrOut.contains("255.255.255.0"))
        assertTrue(cidrOut.contains("Usable: 254"))
        assertTrue(UltraNetDevToolsManager.explainHttpCode(429).contains("Too Many Requests"))
        assertTrue(UltraNetDevToolsManager.lookupMime("webp").contains("image/webp"))
        assertTrue(UltraNetDevToolsManager.chmodCalc("755").contains("rwxr-xr-x"))
        assertTrue(UltraNetDevToolsManager.chmodCalc("rw-r--r--").contains("644"))
        assertTrue(UltraNetDevToolsManager.explainCron("*/15 * * * *").contains("every 15 minute"))
        assertTrue(UltraNetDevToolsManager.diffText("a\nb", "a\nc").contains("- 2: b"))
        assertEquals("hello_world", UltraNetDevToolsManager.convertCase("snake", "Hello World"))
        assertEquals("helloWorld", UltraNetDevToolsManager.convertCase("camel", "hello_world"))
        assertEquals("hello-world", UltraNetDevToolsManager.convertCase("kebab", "HelloWorld"))
        assertEquals("termux-browser-v5", UltraNetDevToolsManager.slugify("Termux Browser v5!!"))
        assertTrue(UltraNetDevToolsManager.shannonEntropy("aB9\$kL2!pQ7@xZ4#") > 3.5)
        assertTrue(UltraNetDevToolsManager.textStats("hello world").contains("Entropy"))
        assertTrue(UltraNetDevToolsManager.renderTerminalBadgeQr("https://example.com").contains("██"))

        // Network/Policy pure-JVM parsers
        val parsedUrl = UltraNetDevToolsManager.parseUrlDetails("https://example.com:8443/api/v1?q=hello%20world&id=42#top")
        assertTrue(parsedUrl.contains("example.com") && parsedUrl.contains("hello world"))
        val csp = UltraNetDevToolsManager.parseCspHeader("default-src 'self'; script-src 'unsafe-inline' *")
        assertTrue(csp.contains("unsafe-inline") && csp.contains("Wildcard"))
        val cookieAudit = UltraNetDevToolsManager.auditSetCookiesFromHeaders("https://example.com", listOf("sid=abc; HttpOnly; Secure; SameSite=Lax"))
        assertTrue(cookieAudit.contains("HttpOnly:OK") && cookieAudit.contains("Secure:OK"))
        assertTrue(UltraNetDevToolsManager.computeMurmurHash3_32("test".toByteArray()) != 0)
        assertTrue(UltraNetDevToolsManager.localNetworkInfo().contains("Device Network Interfaces"))
    }

    @Test
    fun ultraToolsManager_vaultsAndJsBuildersWorkCorrectly() {
        // Bookmarks vault
        UltraToolsManager.deleteBookmark("all")
        UltraToolsManager.addBookmark("gh", "github.com")
        assertEquals("https://github.com", UltraToolsManager.getBookmark("gh")?.url)
        assertEquals(1, UltraToolsManager.listBookmarks().size)
        assertTrue(UltraToolsManager.deleteBookmark("gh"))

        // Snippets vault
        UltraToolsManager.deleteSnippet("all")
        UltraToolsManager.addSnippet("title", "document.title")
        assertEquals("document.title", UltraToolsManager.getSnippet("title")?.code)
        assertEquals(1, UltraToolsManager.listSnippets().size)
        assertTrue(UltraToolsManager.deleteSnippet("title"))

        // Macros vault
        UltraToolsManager.deleteMacro("all")
        val m = UltraToolsManager.saveMacro("flow", listOf("open https://example.com", "scroll down"))
        assertEquals(2, m.steps.size)
        assertEquals(1, UltraToolsManager.listMacros().size)
        assertTrue(UltraToolsManager.deleteMacro("flow"))

        // JS builder sanity checks
        assertTrue(UltraToolsManager.buildHeadingsJs().contains("h1,h2,h3,h4,h5,h6"))
        assertTrue(UltraToolsManager.buildA11yAuditJs().contains("img-alt"))
        assertTrue(UltraToolsManager.buildSeoAuditJs().contains("canonical"))
        assertTrue(UltraToolsManager.buildMarkdownExportJs().contains("# "))
        assertTrue(UltraToolsManager.buildDarkModeJs(true).contains("hue-rotate"))
        assertTrue(UltraToolsManager.buildReaderModeJs(true).contains("max-width"))
        assertTrue(UltraToolsManager.buildOutlineDebugJs(true).contains("outline"))
        assertTrue(UltraToolsManager.buildXPathJs("//h1").contains("XPathResult"))
        assertTrue(UltraToolsManager.buildBrokenImagesJs().contains("naturalWidth"))
        assertTrue(UltraToolsManager.buildFormsFillJs("""{"#u":"a"}""").contains("dispatchEvent"))

        // Route handler check
        assertTrue(UltraToolsRouteHandler.canHandle("/a11y"))
        assertTrue(UltraToolsRouteHandler.canHandle("/headless/a11y"))
        assertTrue(UltraToolsRouteHandler.canHandle("/dev/cidr"))
        assertTrue(TermuxHttpServer.isRouteSupported("/dev/hmac"))
        assertTrue(TermuxHttpServer.isRouteSupported("/net/favicon-hash"))
    }

    private data class CapturedCall(
        val method: String,
        val path: String,
        val query: String,
        val body: String
    )

    @Test
    fun all115NewUltraV5CliCommands_executeCleanlyWithProperEncodingAndSupportedRoutes() {
        val tempDir = Files.createTempDirectory("tbrowser_v5_e2e_").toFile()
        val captured = CopyOnWriteArrayList<CapturedCall>()
        val serverSocket = ServerSocket(0)
        val port = serverSocket.localPort
        val running = AtomicBoolean(true)

        val serverThread = thread(isDaemon = true) {
            while (running.get() && !serverSocket.isClosed) {
                try {
                    val client = serverSocket.accept()
                    handleLiveStub(client, captured)
                } catch (_: Exception) {
                    if (!running.get() || serverSocket.isClosed) break
                }
            }
        }

        try {
            val cliFile = File(tempDir, "tbrowser").apply {
                writeText(TermuxCliScriptGenerator.generateTermuxBashCliScript(port))
                setExecutable(true)
            }

            fun runCli(vararg args: String): Pair<Int, String> {
                val cmd = mutableListOf("bash", cliFile.absolutePath)
                cmd.addAll(args)
                val pb = ProcessBuilder(cmd)
                    .directory(tempDir)
                    .redirectErrorStream(true)
                pb.environment()["TBROWSER_PORT"] = port.toString()
                pb.environment()["TBROWSER_HOST"] = "127.0.0.1"
                val proc = pb.start()
                proc.outputStream.close()
                val out = proc.inputStream.bufferedReader().readText()
                assertTrue("Timed out: ${args.joinToString(" ")}", proc.waitFor(15, TimeUnit.SECONDS))
                return proc.exitValue() to out
            }

            // ALL 115+ NEW ULTRA v5.0 COMMANDS
            val v5Commands = listOf<List<String>>(
                // [10] Deep Web, Content, Accessibility & SEO Auditors (20)
                listOf("headings"),
                listOf("scripts"),
                listOf("styles"),
                listOf("iframes"),
                listOf("videos"),
                listOf("svgs"),
                listOf("fonts"),
                listOf("comments"),
                listOf("hidden"),
                listOf("aria"),
                listOf("a11y"),
                listOf("seo"),
                listOf("wordcount"),
                listOf("emails"),
                listOf("phones"),
                listOf("socials"),
                listOf("rss"),
                listOf("manifest"),
                listOf("globals"),
                listOf("cookies-js"),

                // [11] Advanced Interaction, Visual QA & Live DOM Editing (25)
                listOf("click-text", "Sign In"),
                listOf("click-all", "button.close", "5"),
                listOf("clear-input", "input[name=\"q\"]"),
                listOf("focus", "input#email"),
                listOf("blur", "input#email"),
                listOf("check", "input#agree", "on"),
                listOf("doubleclick", ".card"),
                listOf("rightclick", ".card"),
                listOf("scroll-percent", "75"),
                listOf("scroll-pos"),
                listOf("zoom", "1.25"),
                listOf("darkmode", "on"),
                listOf("reader", "on"),
                listOf("outline", "on"),
                listOf("hide", ".popup"),
                listOf("show", ".popup"),
                listOf("remove", ".overlay"),
                listOf("set-attr", "h1", "data-id", "42"),
                listOf("set-text", "h1", "Hello Ultra v5"),
                listOf("set-html", "div#box[data-x='1']", "<b>Bold & Clean</b>"),
                listOf("inject-js-url", "https://example.com/helper.js"),
                listOf("title"),
                listOf("url"),
                listOf("viewport"),
                listOf("ua"),

                // [12] Storage CRUD, Web Vitals, XPath, Markdown & Forms (24)
                listOf("ls-get"),
                listOf("ls-set", "theme", "dark"),
                listOf("ls-del", "theme"),
                listOf("ls-clear"),
                listOf("ss-get"),
                listOf("ss-set", "step", "2"),
                listOf("ss-del", "step"),
                listOf("ss-clear"),
                listOf("indexeddb"),
                listOf("caches"),
                listOf("sw"),
                listOf("resources", "script", "20"),
                listOf("vitals"),
                listOf("colors"),
                listOf("computed", "body", "font-size"),
                listOf("xpath", "//h1", "10"),
                listOf("selector-count", "a[href]"),
                listOf("exists", "#app"),
                listOf("text-find", "Login", "10"),
                listOf("markdown"),
                listOf("jsonld"),
                listOf("microdata"),
                listOf("broken-imgs"),
                listOf("forms-fill", """{"#user":"dev","#lang":"en"}"""),

                // [13] Bookmarks, Snippets & Macros (12)
                listOf("bookmark", "add", "docs", "https://example.com/docs"),
                listOf("bookmark", "list"),
                listOf("bookmark", "open", "docs"),
                listOf("bookmark", "del", "docs"),
                listOf("snippet", "add", "getTitle", "document.title"),
                listOf("snippet", "list"),
                listOf("snippet", "run", "getTitle"),
                listOf("snippet", "del", "getTitle"),
                listOf("macro", "add", "smoke", "open https://example.com; scroll down"),
                listOf("macro", "list"),
                listOf("macro", "run", "smoke"),
                listOf("macro", "del", "smoke"),

                // [14] Network, HTTP, TLS, Favicon, CSP, Cookie & Cache Toolkit (20)
                listOf("http-head", "https://example.com"),
                listOf("http-options", "https://example.com"),
                listOf("cors-check", "https://example.com", "https://test.org"),
                listOf("http-get", "https://example.com"),
                listOf("http-post", "https://example.com/api?k=1&v=2", """{"hello":"world"}"""),
                listOf("port-check", "example.com", "443", "1000"),
                listOf("port-scan", "example.com"),
                listOf("dns-all", "example.com"),
                listOf("rdns", "1.1.1.1"),
                listOf("ip-info"),
                listOf("tls-ciphers", "example.com", "443"),
                listOf("sitemap-parse", "https://example.com"),
                listOf("robots-check", "https://example.com", "/admin"),
                listOf("well-known", "https://example.com"),
                listOf("favicon-hash", "https://example.com"),
                listOf("csp-parse", "https://example.com"),
                listOf("cookie-audit", "https://example.com"),
                listOf("cache-audit", "https://example.com"),
                listOf("url-parse", "https://example.com:8443/path?a=1&b=hello%20world#sec"),
                listOf("watch-url", "https://example.com"),

                // [15] Developer, Crypto, Encoding, JSON, Regex, CIDR, Cron & Text (30)
                listOf("uuid", "2"),
                listOf("rand", "hex", "16"),
                listOf("hash", "hello", "sha256"),
                listOf("hmac", "secret", "hello", "sha256"),
                listOf("b32", "Termux"),
                listOf("b32d", "KRSXE3LVPA======"),
                listOf("rot13", "Hello"),
                listOf("html-enc", "<b>&\"'</b>"),
                listOf("html-dec", "&lt;b&gt;&amp;&lt;/b&gt;"),
                listOf("unicode-esc", "Hi"),
                listOf("unicode-unesc", "Hi \\u0041"),
                listOf("json-pretty", """{"a":1,"b":2}"""),
                listOf("json-minify", """{ "a" : 1 , "b" : 2 }"""),
                listOf("json-keys", """{"a":1,"b":2}"""),
                listOf("json-get", "user.role", """{"user":{"role":"ultra"}}"""),
                listOf("regex-test", "v(\\d+)", "tbrowser v5"),
                listOf("regex-extract", "\\d+", "port 8765"),
                listOf("time-now"),
                listOf("time-conv", "0"),
                listOf("cidr", "10.0.0.0/24"),
                listOf("http-code", "429"),
                listOf("mime", "webp"),
                listOf("chmod-calc", "755"),
                listOf("cron-explain", "*/15 * * * *"),
                listOf("diff-text", "hello", "world"),
                listOf("case-conv", "snake", "Hello Ultra World"),
                listOf("slugify", "Termux Browser Ultra v5!"),
                listOf("stats-text", "hello world"),
                listOf("entropy", "aB9\$kL2!pQ7@"),
                listOf("qr-ascii", "https://example.com")
            )

            assertTrue("Expected at least 115 new commands tested, got ${v5Commands.size}", v5Commands.size >= 115)

            val failures = mutableListOf<String>()
            val outputs = mutableMapOf<String, String>()
            for (cmdArgs in v5Commands) {
                val (code, out) = runCli(*cmdArgs.toTypedArray())
                outputs[cmdArgs[0]] = out
                if (code != 0) {
                    failures.add("CMD `${cmdArgs.joinToString(" ")}` exited $code:\n$out")
                }
            }

            assertTrue("Some v5 CLI commands failed:\n${failures.joinToString("\n---\n")}", failures.isEmpty())

            // Verify real end-to-end outputs from real Kotlin engines (proving POST bodies + url_enc work!)
            assertTrue("hash sha256 output mismatch: ${outputs["hash"]}", outputs["hash"]!!.contains("2cf24dba5fb0a30e26e83b2ac5b9e29e"))
            assertTrue("hmac output mismatch: ${outputs["hmac"]}", outputs["hmac"]!!.contains("88aab3ede8d3adf94d26ab90d3bafd4a"))
            assertTrue("rot13 output mismatch: ${outputs["rot13"]}", outputs["rot13"]!!.contains("Uryyb"))
            assertTrue("json-get output mismatch: ${outputs["json-get"]}", outputs["json-get"]!!.contains("ultra"))
            assertTrue("cidr output mismatch: ${outputs["cidr"]}", outputs["cidr"]!!.contains("Usable: 254"))
            assertTrue("chmod-calc output mismatch: ${outputs["chmod-calc"]}", outputs["chmod-calc"]!!.contains("rwxr-xr-x"))
            assertTrue("case-conv output mismatch: ${outputs["case-conv"]}", outputs["case-conv"]!!.contains("hello_ultra_world"))
            assertTrue("slugify output mismatch: ${outputs["slugify"]}", outputs["slugify"]!!.contains("termux-browser-ultra-v5"))
            assertTrue("url-parse output mismatch: ${outputs["url-parse"]}", outputs["url-parse"]!!.contains("hello world"))

            // Verify set-html and http-post delivered exact POST body + percent-encoded query param!
            val setHtmlCall = captured.firstOrNull { it.path == "/set-html" }
            assertEquals("POST", setHtmlCall?.method)
            assertEquals("<b>Bold & Clean</b>", setHtmlCall?.body)
            assertTrue("set-html query not encoded properly: ${setHtmlCall?.query}", setHtmlCall?.query?.contains("selector=") == true)

            val httpPostCall = captured.firstOrNull { it.path == "/net/post" }
            assertEquals("POST", httpPostCall?.method)
            assertEquals("""{"hello":"world"}""", httpPostCall?.body)

            // Verify EVERY SINGLE HTTP path hit by all 115+ commands is supported by TermuxHttpServer!
            val distinctPaths = captured.map { it.path }.distinct().sorted()
            assertTrue("Expected at least 110 distinct v5 routes hit, got ${distinctPaths.size}", distinctPaths.size >= 110)

            val unsupported = distinctPaths.filterNot { TermuxHttpServer.isRouteSupported(it) }
            assertTrue("v5 CLI hit unsupported server routes: $unsupported", unsupported.isEmpty())
        } finally {
            running.set(false)
            try { serverSocket.close() } catch (_: Exception) {}
            try { serverThread.join(1000) } catch (_: Exception) {}
            tempDir.deleteRecursively()
        }
    }

    private fun handleLiveStub(socket: Socket, captured: CopyOnWriteArrayList<CapturedCall>) {
        try {
            socket.soTimeout = 5000
            val input = BufferedInputStream(socket.getInputStream())
            val out = socket.getOutputStream()

            fun readLine(): String? {
                val buf = ByteArrayOutputStream()
                var b = input.read()
                if (b == -1) return null
                while (b != -1) {
                    if (b == '\n'.code) break
                    if (b != '\r'.code) buf.write(b)
                    b = input.read()
                }
                return buf.toString("UTF-8")
            }

            val reqLine = readLine() ?: return
            val parts = reqLine.split(" ")
            val method = parts.getOrNull(0) ?: "GET"
            val fullPath = parts.getOrNull(1) ?: "/"
            val qIdx = fullPath.indexOf('?')
            val path = if (qIdx >= 0) fullPath.substring(0, qIdx) else fullPath
            val query = if (qIdx >= 0) fullPath.substring(qIdx + 1) else ""

            var contentLen = 0
            while (true) {
                val h = readLine() ?: break
                if (h.isEmpty()) break
                if (h.lowercase().startsWith("content-length:")) {
                    contentLen = h.substring(15).trim().toIntOrNull() ?: 0
                }
            }
            val body = if (contentLen > 0) {
                val arr = ByteArray(contentLen)
                var read = 0
                while (read < contentLen) {
                    val c = input.read(arr, read, contentLen - read)
                    if (c == -1) break
                    read += c
                }
                String(arr, 0, read, Charsets.UTF_8)
            } else ""

            captured.add(CapturedCall(method, path, query, body))

            val qp = mutableMapOf<String, String>()
            if (query.isNotEmpty()) {
                for (pair in query.split("&")) {
                    val kv = pair.split("=", limit = 2)
                    qp[URLDecoder.decode(kv[0], "UTF-8")] = if (kv.size > 1) URLDecoder.decode(kv[1], "UTF-8") else ""
                }
            }

            // Execute REAL pure-JVM UltraNetDevToolsManager engines for /dev/* and offline /net/* routes!
            val rawReply = when (path) {
                "/status" -> """{"status":"ok","url":"https://example.com","mode":"ui","cliVersion":"7.0.0"}"""
                "/dev/hash" -> UltraNetDevToolsManager.hashAll(body.ifBlank { qp["data"].orEmpty() }, qp["algo"] ?: "all")
                "/dev/hmac" -> UltraNetDevToolsManager.hmacHex(qp["secret"] ?: "key", body.ifBlank { qp["data"].orEmpty() }, qp["algo"] ?: "sha256")
                "/dev/b32" -> UltraNetDevToolsManager.base32Encode(body)
                "/dev/b32d" -> UltraNetDevToolsManager.base32Decode(body)
                "/dev/rot13" -> UltraNetDevToolsManager.rot13(body)
                "/dev/html-enc" -> UltraNetDevToolsManager.htmlEncode(body)
                "/dev/html-dec" -> UltraNetDevToolsManager.htmlDecode(body)
                "/dev/unicode-esc" -> UltraNetDevToolsManager.unicodeEscape(body)
                "/dev/unicode-unesc" -> UltraNetDevToolsManager.unicodeUnescape(body)
                "/dev/json-pretty" -> UltraNetDevToolsManager.jsonTool("pretty", body)
                "/dev/json-minify" -> UltraNetDevToolsManager.jsonTool("minify", body)
                "/dev/json-keys" -> UltraNetDevToolsManager.jsonTool("keys", body)
                "/dev/json-get" -> UltraNetDevToolsManager.jsonTool("get", body, qp["path"].orEmpty())
                "/dev/regex-test", "/dev/regex-extract" -> UltraNetDevToolsManager.regexTest(qp["pattern"] ?: ".*", body)
                "/dev/time-now" -> UltraNetDevToolsManager.timeNow()
                "/dev/time-conv" -> UltraNetDevToolsManager.timeConvert(qp["value"] ?: "0")
                "/dev/cidr" -> UltraNetDevToolsManager.calculateCidr(qp["cidr"] ?: "192.168.1.0/24")
                "/dev/http-code" -> UltraNetDevToolsManager.explainHttpCode(qp["code"]?.toIntOrNull() ?: 200)
                "/dev/mime" -> UltraNetDevToolsManager.lookupMime(qp["q"] ?: "json")
                "/dev/chmod" -> UltraNetDevToolsManager.chmodCalc(qp["value"] ?: "755")
                "/dev/cron" -> UltraNetDevToolsManager.explainCron(qp["expr"] ?: "*/15 * * * *")
                "/dev/diff-text" -> UltraNetDevToolsManager.diffText(qp["a"].orEmpty(), qp["b"].orEmpty())
                "/dev/case" -> UltraNetDevToolsManager.convertCase(qp["mode"] ?: "snake", body)
                "/dev/slugify" -> UltraNetDevToolsManager.slugify(body)
                "/dev/stats-text" -> UltraNetDevToolsManager.textStats(body)
                "/dev/entropy" -> "Entropy: ${UltraNetDevToolsManager.shannonEntropy(body)}"
                "/dev/qr" -> UltraNetDevToolsManager.renderTerminalBadgeQr(body)
                "/dev/uuid" -> UltraNetDevToolsManager.generateUuids(qp["count"]?.toIntOrNull() ?: 1)
                "/dev/rand" -> UltraNetDevToolsManager.generateRandom(qp["type"] ?: "hex", qp["len"]?.toIntOrNull() ?: 16)
                "/net/url-parse" -> UltraNetDevToolsManager.parseUrlDetails(qp["url"] ?: "https://example.com")
                "/net/ip-info" -> UltraNetDevToolsManager.localNetworkInfo()
                else -> """{"status":"ok","path":"$path","full":"${qp["full"].orEmpty()}"}"""
            }

            val defaultCt = if (rawReply.trimStart().startsWith("{")) "application/json; charset=utf-8" else "text/plain; charset=utf-8"
            val (finalCt, reply) = com.example.util.OutputFormatTransformer.transform(
                defaultCt,
                rawReply,
                qp["out_fmt"] ?: qp["output"] ?: qp["format"]
            )

            val bytes = reply.toByteArray(Charsets.UTF_8)
            val hdr = "HTTP/1.1 200 OK\r\nContent-Type: $finalCt\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
            out.write(hdr.toByteArray())
            out.write(bytes)
            out.flush()
        } catch (_: Exception) {
        } finally {
            try { socket.close() } catch (_: Exception) {}
        }
    }

    @Test
    fun cliScript_hasZeroDuplicateTopLevelCommandCases() {
        val script = TermuxCliScriptGenerator.generateTermuxBashCliScript(8765)
        val mainCaseIdx = script.indexOf("case \"\$cmd\" in")
        assertTrue("Main case block not found", mainCaseIdx >= 0)
        val mainBlock = script.substring(mainCaseIdx)
        val seen = mutableSetOf<String>()
        val duplicates = mutableListOf<String>()
        val armRegex = Regex("^    ([a-zA-Z0-9_|?*\"-]+)\\)")
        for (line in mainBlock.lines()) {
            val match = armRegex.find(line) ?: continue
            val rawPattern = match.groupValues[1]
            if (rawPattern == "*") continue
            for (token in rawPattern.split("|")) {
                val clean = token.trim().removeSurrounding("\"")
                if (clean.isEmpty() || clean == "*") continue
                if (!seen.add(clean)) {
                    duplicates.add(clean)
                }
            }
        }
        assertTrue("Found duplicate/shadowed CLI commands: $duplicates", duplicates.isEmpty())
        assertTrue("Expected at least 180 unique command aliases/names, got ${seen.size}", seen.size >= 180)
    }

    @Test
    fun cliScript_everyStaticBaseRouteIsSupportedByTermuxHttpServer() {
        val script = TermuxCliScriptGenerator.generateTermuxBashCliScript(8765)
        val routeRegex = Regex("\\\$BASE(/[a-zA-Z0-9/._-]+)")
        val routes = routeRegex.findAll(script)
            .map { it.groupValues[1].trimEnd('.') }
            .filter { !it.endsWith("/") && !it.contains("$") }
            .distinct()
            .sorted()
            .toList()
        assertTrue("Expected at least 140 static CLI routes, got ${routes.size}", routes.size >= 140)
        val unsupported = routes.filterNot { TermuxHttpServer.isRouteSupported(it) }
        assertTrue("Found static CLI routes not supported by TermuxHttpServer: $unsupported", unsupported.isEmpty())
    }

    @Test
    fun universalLogFlag_andAllOutputFormats_workEndToEndOnCliCommands() {
        val tempDir = Files.createTempDirectory("tbrowser_log_fmt_").toFile()
        val captured = CopyOnWriteArrayList<CapturedCall>()
        val serverSocket = ServerSocket(0)
        val port = serverSocket.localPort
        val running = AtomicBoolean(true)

        val serverThread = thread(isDaemon = true) {
            while (running.get() && !serverSocket.isClosed) {
                try {
                    val client = serverSocket.accept()
                    handleLiveStub(client, captured)
                } catch (_: Exception) {
                    if (!running.get() || serverSocket.isClosed) break
                }
            }
        }

        try {
            val cliFile = File(tempDir, "tbrowser").apply {
                writeText(TermuxCliScriptGenerator.generateTermuxBashCliScript(port))
                setExecutable(true)
            }

            fun runCli(vararg args: String): Pair<Int, String> {
                val cmd = mutableListOf("bash", cliFile.absolutePath)
                cmd.addAll(args)
                val pb = ProcessBuilder(cmd)
                    .directory(tempDir)
                    .redirectErrorStream(true)
                pb.environment()["TBROWSER_PORT"] = port.toString()
                pb.environment()["TBROWSER_HOST"] = "127.0.0.1"
                val proc = pb.start()
                proc.outputStream.close()
                val out = proc.inputStream.bufferedReader().readText()
                assertTrue("Timed out: ${args.joinToString(" ")}", proc.waitFor(15, TimeUnit.SECONDS))
                return proc.exitValue() to out
            }

            // 1. Test `tbrowser status - - log` (with space between dashes as requested by user)
            val (c1, out1) = runCli("status", "-", "-", "log")
            assertEquals(0, c1)
            assertTrue("Expected native JSON status output, got: $out1", out1.contains("\"status\"") && out1.contains("https://example.com"))
            assertTrue("Expected full=true query param on - - log", captured.last().query.contains("full=true"))

            // 2. Test `tbrowser status --log`
            val (c2, out2) = runCli("status", "--log")
            assertEquals(0, c2)
            assertTrue(out2.contains("\"cliVersion\": \"7.0.0\"") || out2.contains("\"cliVersion\":\"7.0.0\""))
            assertTrue(captured.last().query.contains("full=true"))

            // 2b. Verify `--json` propagates cleanly into `format=json` on commands that pass --data-urlencode format=...
            val (cDoc, _) = runCli("doctor", "--json")
            assertEquals(0, cDoc)
            val docQuery = captured.last { it.path == "/doctor" }.query
            assertTrue("Expected format=json on doctor --json, got: $docQuery", docQuery.contains("format=json") && !docQuery.contains("format=text"))

            val (cHead, _) = runCli("headings", "--json")
            assertEquals(0, cHead)
            val headQuery = captured.last { it.path == "/headings" }.query
            assertTrue("Expected format=json on headings --json, got: $headQuery", headQuery.contains("format=json") && !headQuery.contains("format=text"))

            // 3. Test `--log-file` saves complete output to file AND prints to stdout
            val logFile = File(tempDir, "status_full.log")
            val (cLog, outLog) = runCli("status", "--log-file=${logFile.absolutePath}")
            assertEquals(0, cLog)
            assertTrue(logFile.exists() && logFile.readText().contains("https://example.com"))
            assertTrue(outLog.contains("https://example.com"))

            // 4. Test all output format flags on a JSON command (`status`) and a text command (`cidr`)
            val (_, outTable) = runCli("status", "--table", "--log")
            assertTrue("Expected ASCII table output, got:\n$outTable", outTable.contains("| FIELD") && outTable.contains("https://example.com"))

            val (_, outCsv) = runCli("status", "--csv")
            assertTrue("Expected CSV output, got:\n$outCsv", outCsv.contains("field,value") && outCsv.contains("\"status\",\"ok\""))

            val (_, outYaml) = runCli("status", "--yaml")
            assertTrue("Expected YAML output, got:\n$outYaml", outYaml.contains("status: \"ok\""))

            val (_, outMd) = runCli("status", "--md")
            assertTrue("Expected Markdown table output, got:\n$outMd", outMd.contains("| Field | Value |"))

            val (_, outHtml) = runCli("status", "--html")
            assertTrue("Expected HTML table output, got:\n$outHtml", outHtml.contains("<table") && outHtml.contains("https://example.com"))

            val (_, outKv) = runCli("status", "--kv")
            assertTrue("Expected key=value output, got:\n$outKv", outKv.contains("status=ok") && outKv.contains("mode=ui"))

            val (_, outCidrJson) = runCli("cidr", "10.0.0.0/24", "--json", "-", "-", "log")
            assertTrue("Expected CIDR converted to JSON, got:\n$outCidrJson", outCidrJson.contains("\"Network\"") && outCidrJson.contains("10.0.0.0/24"))

            val (_, outAllFmts) = runCli("status", "--all-formats")
            assertTrue(outAllFmts.contains("[ FORMAT: JSON ]") && outAllFmts.contains("[ FORMAT: TABLE ]") && outAllFmts.contains("[ FORMAT: CSV ]"))
        } finally {
            running.set(false)
            try { serverSocket.close() } catch (_: Exception) {}
            serverThread.join(1000)
            tempDir.deleteRecursively()
        }
    }
}
