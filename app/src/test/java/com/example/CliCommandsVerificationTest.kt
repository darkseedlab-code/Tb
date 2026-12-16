package com.example

import com.example.server.ProToolsRouteHandler
import com.example.server.TermuxCliScriptGenerator
import com.example.server.TermuxHttpServer
import com.example.util.ProToolsManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.ServerSocket
import java.net.Socket
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.concurrent.thread

/**
 * Exhaustive verification suite for Ultra-Pro v4.0:
 * 1. Validates bash syntax (`bash -n`) of generated `cli.sh` and `test.sh`.
 * 2. Tests pure-JVM `ProToolsManager` engines (codec, session vault, JS builders).
 * 3. Spins up a real localhost HTTP stub server and executes EVERY SINGLE `tbrowser` CLI command
 *    via real `bash` + `curl`, verifying exit code 0, proper quoting/URL-encoding, and that every
 *    endpoint invoked by the CLI is genuinely handled by `TermuxHttpServer.isRouteSupported`.
 */
class CliCommandsVerificationTest {

    @Test
    fun generatedBashScripts_passBashSyntaxCheck() {
        val tempDir = Files.createTempDirectory("tbrowser_syntax_").toFile()
        try {
            val cliFile = File(tempDir, "tbrowser.sh").apply {
                writeText(TermuxCliScriptGenerator.generateTermuxBashCliScript(8765))
                setExecutable(true)
            }
            val testFile = File(tempDir, "test.sh").apply {
                writeText(TermuxCliScriptGenerator.generateTestScript(8765))
                setExecutable(true)
            }

            for (script in listOf(cliFile, testFile)) {
                val proc = ProcessBuilder("bash", "-n", script.absolutePath)
                    .redirectErrorStream(true)
                    .start()
                val out = proc.inputStream.bufferedReader().readText()
                assertTrue("Timed out checking ${script.name}", proc.waitFor(10, TimeUnit.SECONDS))
                assertEquals("bash -n failed for ${script.name}:\n$out", 0, proc.exitValue())
            }
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun proToolsManager_codecAndSessionVaultWorkCorrectly() {
        assertEquals("aGVsbG8gd29ybGQ=", ProToolsManager.runCodec("b64", "hello world").output)
        assertEquals("hello world", ProToolsManager.runCodec("b64d", "aGVsbG8gd29ybGQ=").output)
        assertEquals("hello+world%26a%3D1", ProToolsManager.runCodec("url", "hello world&a=1").output)
        assertEquals("hello world&a=1", ProToolsManager.runCodec("urld", "hello+world%26a%3D1").output)
        assertEquals("6869", ProToolsManager.runCodec("hex", "hi").output)
        assertEquals("hi", ProToolsManager.runCodec("hexd", "6869").output)
        assertEquals(
            "2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824",
            ProToolsManager.runCodec("sha256", "hello").output
        )
        assertEquals("aaf4c61ddcc5e8a2dabede0f3b482cd9aea9434d", ProToolsManager.runCodec("sha1", "hello").output)
        assertEquals("5d41402abc4b2a76b9719d911017c592", ProToolsManager.runCodec("md5", "hello").output)

        // JWT decode test (header={"alg":"HS256","typ":"JWT"}, payload={"sub":"42","role":"dev"})
        val sampleJwt = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJzdWIiOiI0MiIsInJvbGUiOiJkZXYifQ.sig"
        val decodedJwt = ProToolsManager.runCodec("jwt", sampleJwt)
        assertTrue(decodedJwt.ok)
        assertTrue(decodedJwt.output.contains("\"alg\":\"HS256\""))
        assertTrue(decodedJwt.output.contains("\"role\":\"dev\""))

        // Session vault CRUD
        ProToolsManager.clearAllSessions()
        ProToolsManager.putSessionProfile(
            ProToolsManager.SavedSessionProfile(
                name = "accA",
                url = "https://example.com/dash",
                host = "example.com",
                rawCookies = "sid=123",
                localStorageJson = "{\"theme\":\"dark\"}",
                sessionStorageJson = "{}",
                savedAtMs = System.currentTimeMillis()
            )
        )
        ProToolsManager.putSessionProfile(
            ProToolsManager.SavedSessionProfile(
                name = "accB",
                url = "https://example.com/admin",
                host = "example.com",
                rawCookies = "sid=456",
                localStorageJson = "{}",
                sessionStorageJson = "{}",
                savedAtMs = System.currentTimeMillis()
            )
        )
        assertEquals(2, ProToolsManager.listSessions().size)
        assertTrue(ProToolsManager.deleteSession("accA"))
        assertEquals(1, ProToolsManager.listSessions().size)
        assertTrue(ProToolsManager.deleteSession("all"))
        assertEquals(0, ProToolsManager.listSessions().size)

        // JS builder sanity checks
        assertTrue(ProToolsManager.buildAsyncEvalStartJs("id1", "await Promise.resolve(1)").contains("__tbAsync"))
        assertTrue(ProToolsManager.buildBrowserFetchScript("POST", "https://example.com/api", "{}", "{\"a\":1}").contains("fetch("))
        assertTrue(ProToolsManager.buildLinksJs("api", 50).contains("querySelectorAll('a[href]')"))
        assertTrue(ProToolsManager.buildTablesJs(0).contains("querySelectorAll('table')"))
        assertTrue(ProToolsManager.buildConsoleHookJs().contains("__tbConsole"))
        assertTrue(ProToolsManager.buildDomWatchHookJs().contains("MutationObserver"))
        assertTrue(ProToolsManager.buildWsWatchHookJs().contains("window.WebSocket"))
        assertTrue(ProToolsManager.buildSelectJs("select#lang", "en").contains("change"))
        assertTrue(ProToolsManager.buildHighlightJs("a.btn", "#ff0").contains("outline"))
        assertTrue(ProToolsManager.buildInjectCssJs("body{color:red}").contains("style"))

        // Route handler coverage sanity
        assertTrue(ProToolsRouteHandler.canHandle("/eval/async"))
        assertTrue(ProToolsRouteHandler.canHandle("/headless/eval/async"))
        assertTrue(ProToolsRouteHandler.canHandle("/browser-req"))
        assertTrue(ProToolsRouteHandler.canHandle("/doctor"))
        assertTrue(TermuxHttpServer.isRouteSupported("/headless/fast"))
        assertTrue(TermuxHttpServer.isRouteSupported("/headless/fastmode"))
        assertTrue(TermuxHttpServer.isRouteSupported("/headless/structure"))
        assertFalse(TermuxHttpServer.isRouteSupported("/nonexistent/route/xyz"))
    }

    private data class RecordedRequest(
        val method: String,
        val path: String,
        val query: String,
        val body: String
    )

    @Test
    fun everyCliCommand_executesCleanlyAndHitsSupportedRoutes() {
        val tempDir = Files.createTempDirectory("tbrowser_e2e_").toFile()
        val recorded = CopyOnWriteArrayList<RecordedRequest>()
        val stubZipBytes = buildSampleZipBytes()
        val stubPngBytes = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)

        val serverSocket = ServerSocket(0)
        val port = serverSocket.localPort
        val running = java.util.concurrent.atomic.AtomicBoolean(true)

        val serverThread = thread(isDaemon = true) {
            while (running.get() && !serverSocket.isClosed) {
                try {
                    val client = serverSocket.accept()
                    handleStubRequest(client, recorded, stubZipBytes, stubPngBytes)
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
            val sampleJsFile = File(tempDir, "sample.js").apply {
                writeText("const x = \"hello\"; Promise.resolve(x);")
            }

            fun runCli(vararg args: String, stdinText: String? = null): Pair<Int, String> {
                val cmd = mutableListOf("bash", cliFile.absolutePath)
                cmd.addAll(args)
                val pb = ProcessBuilder(cmd)
                    .directory(tempDir)
                    .redirectErrorStream(true)
                pb.environment()["TBROWSER_PORT"] = port.toString()
                pb.environment()["TBROWSER_HOST"] = "127.0.0.1"
                val proc = pb.start()
                if (stdinText != null) {
                    proc.outputStream.bufferedWriter().use { it.write(stdinText) }
                } else {
                    proc.outputStream.close()
                }
                val output = proc.inputStream.bufferedReader().readText()
                assertTrue("Command timed out: ${args.joinToString(" ")}", proc.waitFor(15, TimeUnit.SECONDS))
                return proc.exitValue() to output
            }

            val commandsToTest = listOf<List<String>>(
                // Help, version, discovery, doctor
                listOf("help"),
                listOf("commands"),
                listOf("commands", "dns"),
                listOf("version"),
                listOf("doctor"),
                listOf("doctor", "--json"),
                listOf("status"),

                // Navigation & core browser
                listOf("open", "https://example.com/search?a=1&b=2"),
                listOf("open", "https://example.com", "--fast"),
                listOf("back"),
                listOf("forward"),
                listOf("reload"),
                listOf("stop"),
                listOf("source"),
                listOf("text"),
                listOf("screenshot", File(tempDir, "shot.png").absolutePath),
                listOf("tabs"),
                listOf("newtab", "https://example.com"),
                listOf("switchtab", "tab-1"),
                listOf("closetab", "tab-1"),
                listOf("desktop", "on"),
                listOf("desktop", "off"),
                listOf("bypass"),
                listOf("adblock"),
                listOf("adblock", "on"),
                listOf("fastmode"),
                listOf("fastmode", "on"),
                listOf("logs"),
                listOf("logs-clear"),
                listOf("hud", "on"),

                // JS, async Promises, eval-file & browser-context fetch
                listOf("eval", "document.querySelector(\"a[href='x']\").textContent"),
                listOf("js", "1 + 1"),
                listOf("async-eval", "await Promise.resolve({ok: true})", "5000"),
                listOf("eval-file", sampleJsFile.absolutePath),
                listOf("eval-file", sampleJsFile.absolutePath, "--async"),
                listOf("req", "GET", "https://example.com/api?k=1&v=2"),
                listOf("req", "POST", "https://example.com/api", "{\"hello\":\"world\"}", "--json"),

                // Automation, DOM & Interactive Controls
                listOf("click", "button[data-action=\"save\"]"),
                listOf("type", "input[name=\"q\"]", "hello \"quoted\" world"),
                listOf("select", "select#lang", "en"),
                listOf("hover", ".dropdown-trigger"),
                listOf("press", "Enter", "input[name=\"q\"]"),
                listOf("submit", "form#login"),
                listOf("scroll", "down"),
                listOf("scroll", "450"),
                listOf("scroll-to", "#footer"),
                listOf("highlight", "a.primary", "#00ff88"),
                listOf("css", "body { background: #111; color: #fff; }"),
                listOf("wait", "#app", "3"),
                listOf("wait-text", "Welcome", "3"),
                listOf("wait-url", "example.com", "3"),
                listOf("dom"),
                listOf("dom", "a[href*=\"login\"]", "href"),
                listOf("element", "input[name=\"email\"]", "value"),
                listOf("elements", "a[href]", "10"),

                // Cookies & Session Vault
                listOf("cookies", "https://example.com/a?x=1&y=2"),
                listOf("cookies-json", "https://example.com/a?x=1"),
                listOf("setcookie", "sid", "tok_123", "https://example.com"),
                listOf("clearcookies"),
                listOf("session", "save", "acc1"),
                listOf("session", "list"),
                listOf("session", "list", "--json"),
                listOf("session", "load", "acc1"),
                listOf("session", "del", "acc1"),

                // Deep Page Extractors & Live Monitors
                listOf("links"),
                listOf("links", "api", "--json"),
                listOf("images"),
                listOf("images", "--json"),
                listOf("forms"),
                listOf("forms", "--json"),
                listOf("meta"),
                listOf("meta", "--json"),
                listOf("tables"),
                listOf("tables", "0", "--csv"),
                listOf("tables", "0", "--json"),
                listOf("contacts"),
                listOf("contacts", "--json"),
                listOf("perf"),
                listOf("perf", "--json"),
                listOf("console", "on"),
                listOf("console", "list"),
                listOf("console", "clear"),
                listOf("dom-watch", "on"),
                listOf("dom-watch", "events"),
                listOf("dom-watch", "clear"),
                listOf("ws-watch", "on"),
                listOf("ws-watch", "events"),
                listOf("ws-watch", "clear"),

                // Network Toolkit & Codec
                listOf("dns", "example.com"),
                listOf("dns", "example.com", "--json"),
                listOf("ping", "https://example.com", "2"),
                listOf("redirect", "https://example.com"),
                listOf("rdap", "example.com"),
                listOf("robots", "https://example.com"),
                listOf("diff", "https://a.example.com", "https://b.example.com"),
                listOf("encode", "b64", "hello world"),
                listOf("encode", "sha256", "hello"),

                // Security Audit, Recon, Structure & ZIP
                listOf("bughunt"),
                listOf("bughunt", "x", "example.com"),
                listOf("bughunt", "xss", "example.com"),
                listOf("structure", "https://example.com?a=1&b=2", "tree"),
                listOf("zip", "https://example.com", File(tempDir, "site.zip").absolutePath),
                listOf("audit", "https://example.com"),
                listOf("headers", "https://example.com", "--json"),
                listOf("ssl", "example.com"),
                listOf("tech", "example.com"),
                listOf("storage"),
                listOf("jwt"),
                listOf("endpoints"),

                // Live Interceptor, Rewrite Rules, Traffic & Repeater
                listOf("intercept", "on", "api"),
                listOf("intercept", "status"),
                listOf("intercept", "scope", "*api*"),
                listOf("intercept", "list"),
                listOf("intercept", "show", "1"),
                listOf("intercept", "replace", "old\"val", "new\"val", "1"),
                listOf("intercept", "modify", "1", "{\"ok\":true}", "200"),
                listOf("intercept", "forward", "all"),
                listOf("intercept", "drop", "1"),
                listOf("intercept", "off"),
                listOf("rewrite", "add", "*api*", "old", "new", "200"),
                listOf("rewrite", "body", "*api*", "{\"ok\":true}", "200"),
                listOf("rewrite", "header", "*api*", "X-Custom", "1"),
                listOf("rewrite", "list"),
                listOf("rewrite", "del", "1"),
                listOf("rewrite", "del", "all"),
                listOf("traffic", "on"),
                listOf("traffic", "list"),
                listOf("traffic", "show", "1"),
                listOf("traffic", "clear"),
                listOf("traffic", "off"),
                listOf("repeat", "POST", "https://example.com/api", "{\"a\":1}"),

                // Virtual Site Filesystem & Save
                listOf("fs", "load", "https://example.com?a=1&b=2"),
                listOf("fs", "ls", "/"),
                listOf("fs", "stat", "/index.html"),
                listOf("fs", "cat", "/index.html", "10"),
                listOf("fs", "head", "/index.html", "5"),
                listOf("fs", "grep", "hello", "/index.html"),
                listOf("fs", "raw", "/index.html"),
                listOf("fs", "tree", "/"),
                listOf("fs", "find", "js"),
                listOf("save", "/index.html", File(tempDir, "saved_index.html").absolutePath),
                listOf("save", "/", File(tempDir, "saved_site_dir").absolutePath),

                // Headless Background Mode (every subcommand!)
                listOf("headless", "status"),
                listOf("headless", "open", "https://example.com?p=1", "true"),
                listOf("headless", "scroll", "down"),
                listOf("headless", "click", "button#go"),
                listOf("headless", "type", "input#q", "hello \"bg\""),
                listOf("headless", "eval", "document.title"),
                listOf("headless", "async-eval", "await Promise.resolve('bg')"),
                listOf("headless", "text"),
                listOf("headless", "source"),
                listOf("headless", "dom"),
                listOf("headless", "dom", "h1", "id"),
                listOf("headless", "element", "h1", "class"),
                listOf("headless", "elements", "a[href]", "5"),
                listOf("headless", "cookies", "https://example.com?a=1"),
                listOf("headless", "screenshot", File(tempDir, "hl.png").absolutePath),
                listOf("headless", "fast", "on"),
                listOf("headless", "fast", "off"),
                listOf("headless", "bypass"),
                listOf("headless", "structure", "https://example.com", "tree"),
                listOf("headless", "fs", "ls", "/"),
                listOf("headless", "save", "/", File(tempDir, "hl_saved_dir").absolutePath)
            )

            val failures = mutableListOf<String>()
            for (cmdArgs in commandsToTest) {
                val (code, out) = runCli(*cmdArgs.toTypedArray())
                if (code != 0) {
                    failures.add("CMD `${cmdArgs.joinToString(" ")}` exited $code:\n$out")
                }
            }

            // Interactive `explore` shell test with piped commands
            val (exploreCode, exploreOut) = runCli(
                "explore",
                "https://example.com?x=1",
                stdinText = "ls\npwd\ncd 1\n..\ninfo /index.html\nurl /index.html\ncat /index.html 5\nhead /index.html 3\nraw /index.html\ngrep hello /index.html\ntree\nfind js\nheadless on\nheadless off\nhelp\nexit\n"
            )
            if (exploreCode != 0 || !exploreOut.contains("Exited live site explorer")) {
                failures.add("CMD `explore` failed (exit=$exploreCode):\n$exploreOut")
            }

            // Headless interactive `explore` + `fs save` delegation tests
            val (hlExploreCode, hlExploreOut) = runCli(
                "headless",
                "explore",
                "https://example.com",
                stdinText = "ls\nexit\n"
            )
            if (hlExploreCode != 0 || !hlExploreOut.contains("Exited live site explorer")) {
                failures.add("CMD `headless explore` failed (exit=$hlExploreCode):\n$hlExploreOut")
            }
            val (fsSaveCode, fsSaveOut) = runCli("fs", "save", "/index.html", File(tempDir, "fs_saved.html").absolutePath)
            if (fsSaveCode != 0) {
                failures.add("CMD `fs save` failed (exit=$fsSaveCode):\n$fsSaveOut")
            }

            // Verify saved files were actually written
            assertTrue("screenshot file missing", File(tempDir, "shot.png").length() > 0)
            assertTrue("headless screenshot missing", File(tempDir, "hl.png").length() > 0)
            assertTrue("zip export missing", File(tempDir, "site.zip").length() > 0)
            assertTrue("saved single file missing", File(tempDir, "saved_index.html").length() > 0)

            assertTrue(
                "Some CLI commands failed:\n${failures.joinToString("\n---\n")}",
                failures.isEmpty()
            )

            // CRITICAL: Assert EVERY SINGLE HTTP path hit by `cli.sh` is supported by TermuxHttpServer!
            val distinctPaths = recorded.map { it.path }.distinct().sorted()
            assertTrue("Expected at least 60 distinct server routes exercised, got ${distinctPaths.size}", distinctPaths.size >= 60)

            val unsupportedPaths = distinctPaths.filterNot { TermuxHttpServer.isRouteSupported(it) }
            assertTrue(
                "CLI called unsupported server endpoints: $unsupportedPaths",
                unsupportedPaths.isEmpty()
            )

            // Also verify `test.sh` executes cleanly and every route it hits is supported!
            val testScriptFile = File(tempDir, "run_test.sh").apply {
                writeText(TermuxCliScriptGenerator.generateTestScript(port))
                setExecutable(true)
            }
            val testProc = ProcessBuilder("bash", testScriptFile.absolutePath)
                .directory(tempDir)
                .redirectErrorStream(true)
                .apply {
                    environment()["TBROWSER_PORT"] = port.toString()
                    environment()["TBROWSER_HOST"] = "127.0.0.1"
                }
                .start()
            val testOut = testProc.inputStream.bufferedReader().readText()
            assertTrue("test.sh timed out", testProc.waitFor(20, TimeUnit.SECONDS))
            assertEquals("test.sh exited non-zero:\n$testOut", 0, testProc.exitValue())
            assertTrue("test.sh reported failures:\n$testOut", testOut.contains("Failed: 0"))
        } finally {
            running.set(false)
            try { serverSocket.close() } catch (_: Exception) {}
            try { serverThread.join(1000) } catch (_: Exception) {}
            tempDir.deleteRecursively()
        }
    }

    private fun handleStubRequest(
        socket: Socket,
        recorded: CopyOnWriteArrayList<RecordedRequest>,
        stubZipBytes: ByteArray,
        stubPngBytes: ByteArray
    ) {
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

            recorded.add(RecordedRequest(method, path, query, body))

            val isZip = path == "/export/zip" || path.endsWith("/fs/download")
            val isPng = path.endsWith("/screenshot")

            when {
                isZip -> {
                    val hdr = "HTTP/1.1 200 OK\r\nContent-Type: application/zip\r\nContent-Length: ${stubZipBytes.size}\r\nConnection: close\r\n\r\n"
                    out.write(hdr.toByteArray())
                    out.write(stubZipBytes)
                }
                isPng -> {
                    val hdr = "HTTP/1.1 200 OK\r\nContent-Type: image/png\r\nContent-Length: ${stubPngBytes.size}\r\nConnection: close\r\n\r\n"
                    out.write(hdr.toByteArray())
                    out.write(stubPngBytes)
                }
                else -> {
                    val replyBody = when {
                        path == "/status" || path == "/headless/status" ->
                            """{"status":"ok","mode":"ui","url":"https://example.com","cliVersion":"4.0.0"}"""
                        path == "/version" ->
                            """{"status":"ok","cliVersion":"4.0.0","features":["ultra-pro-v4"]}"""
                        path == "/doctor" ->
                            "Termux Browser Diagnostics: OK"
                        path == "/eval/async" || path == "/headless/eval/async" ->
                            """{"status":"ok","ok":true,"result":"42"}"""
                        path == "/extract/links" ->
                            """{"status":"ok","links":[]}"""
                        path == "/extract/meta" ->
                            """{"status":"ok","metas":[]}"""
                        path == "/extract/forms" ->
                            """{"status":"ok","forms":[]}"""
                        path == "/extract/perf" ->
                            """{"status":"ok","domNodes":42}"""
                        path == "/console/on" ->
                            """{"status":"ok","hooked":true}"""
                        path == "/domwatch/on" ->
                            """{"status":"ok","active":true}"""
                        path == "/wswatch/on" ->
                            """{"status":"ok","hooked":true}"""
                        path == "/session/list" ->
                            """{"status":"ok","sessions":[{"name":"test_prof"}]}"""
                        path == "/session/delete" ->
                            """{"status":"ok","deleted":true}"""
                        path.endsWith("/fs/load") ->
                            "Live Site Filesystem: example.com"
                        path.endsWith("/fs/stat") -> {
                            if (query.contains("index.html")) {
                                """{"status":"ok","exists":true,"isDirectory":false,"path":"/index.html","host":"example.com","url":"https://example.com/index.html"}"""
                            } else {
                                """{"status":"ok","exists":true,"isDirectory":true,"path":"/","host":"example.com","url":"https://example.com/"}"""
                            }
                        }
                        path.endsWith("/fs/cat") ->
                            "File: /index.html\n<html>hello</html>"
                        path.endsWith("/fs/raw") ->
                            "<html><body>hello</body></html>"
                        path == "/util/codec" && query.contains("mode=b64") ->
                            "aGVsbG8="
                        path == "/util/codec" && query.contains("mode=sha256") ->
                            "2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824"
                        path == "/net/dns" ->
                            """{"status":"ok","host":"example.com","addresses":["93.184.216.34"]}"""
                        path == "/headless/fastmode" || path == "/headless/fast" || path == "/fastmode" ->
                            """{"status":"ok","fastMode":false}"""
                        path == "/intercept/status" ->
                            """{"status":"ok","interceptEnabled":false}"""
                        path == "/bughunt.json" ->
                            """{"status":"ok","commands":[]}"""
                        else ->
                            """{"status":"ok","path":"$path"}"""
                    }
                    val bytes = replyBody.toByteArray(Charsets.UTF_8)
                    val hdr = "HTTP/1.1 200 OK\r\nContent-Type: application/json; charset=utf-8\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
                    out.write(hdr.toByteArray())
                    out.write(bytes)
                }
            }
            out.flush()
        } catch (_: Exception) {
        } finally {
            try { socket.close() } catch (_: Exception) {}
        }
    }

    private fun buildSampleZipBytes(): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            zos.putNextEntry(ZipEntry("index.html"))
            zos.write("<html><body>hello</body></html>".toByteArray(Charsets.UTF_8))
            zos.closeEntry()
        }
        return baos.toByteArray()
    }
}
