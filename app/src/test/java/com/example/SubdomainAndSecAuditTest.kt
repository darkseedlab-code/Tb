package com.example

import com.example.server.SecurityToolsRouteHandler
import com.example.server.TermuxCliScriptGenerator
import com.example.server.TermuxHttpServer
import com.example.util.OutputFormatTransformer
import com.example.util.SubdomainAndSecAuditEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
 * Pure-JVM unit & live bash E2E verification suite for v6.0 Passive Subdomain Finder
 * & Defensive Website Security Assessment Suite.
 */
class SubdomainAndSecAuditTest {

    @Test
    fun subdomainParsers_normalizeAndDeduplicateAccurately() {
        assertEquals("sub.example.com", SubdomainAndSecAuditEngine.normalizeDomain("https://SUB.Example.com:8443/login?a=1#top"))
        assertEquals("example.com", SubdomainAndSecAuditEngine.extractRootDomain("https://www.api.example.com/v1"))
        assertEquals("example.co.uk", SubdomainAndSecAuditEngine.extractRootDomain("portal.example.co.uk"))

        val crtSample = """
            [
              {"common_name":"*.example.com","name_value":"*.example.com\napi.example.com\ndev.example.com"},
              {"common_name":"mail.example.com","name_value":"mail.example.com\nAPI.EXAMPLE.COM\notherdomain.org"}
            ]
        """.trimIndent()
        val parsed = SubdomainAndSecAuditEngine.parseCrtShJson(crtSample, "example.com")
        assertEquals(listOf("api.example.com", "dev.example.com", "example.com", "mail.example.com"), parsed)

        val htSample = """
            app.example.com,93.184.216.34
            cdn.example.com,104.16.1.2
            unrelated.net,1.1.1.1
        """.trimIndent()
        val htMap = SubdomainAndSecAuditEngine.parseHackerTargetHostSearch(htSample, "example.com")
        assertEquals(2, htMap.size)
        assertEquals("93.184.216.34", htMap["app.example.com"])
        assertEquals("104.16.1.2", htMap["cdn.example.com"])
        assertTrue(SubdomainAndSecAuditEngine.parseHackerTargetHostSearch("API count exceeded", "example.com").isEmpty())
    }

    @Test
    fun dnsEmailAndTakeoverEvaluators_scoreAndClassifyCorrectly() {
        val dohJson = """
            {"Status":0,"Answer":[{"name":"example.com.","type":16,"TTL":300,"data":"\"v=spf1 include:_spf.google.com -all\""}]}
        """.trimIndent()
        val doh = SubdomainAndSecAuditEngine.parseDohJson(dohJson)
        assertEquals(0, doh.status)
        assertEquals(1, doh.answers.size)
        assertTrue(doh.answers[0].data.contains("v=spf1"))

        val strong = SubdomainAndSecAuditEngine.evaluateEmailSecurity(
            domain = "secure.example.com",
            txtRecords = listOf("v=spf1 include:_spf.example.com -all"),
            dmarcRecords = listOf("v=DMARC1; p=reject; rua=mailto:dmarc@example.com"),
            caaRecords = listOf("0 issue \"letsencrypt.org\""),
            mxRecords = listOf("10 mx1.example.com.")
        )
        assertEquals("A+", strong.grade)
        assertEquals(100, strong.score)
        assertTrue(strong.jsonOutput.contains("\"grade\":\"A+\""))

        val weak = SubdomainAndSecAuditEngine.evaluateEmailSecurity(
            domain = "weak.example.com",
            txtRecords = listOf("v=spf1 +all"),
            dmarcRecords = emptyList(),
            caaRecords = emptyList(),
            mxRecords = emptyList()
        )
        assertEquals("F", weak.grade)
        assertTrue(weak.recommendations.any { it.contains("CRITICAL") })

        val dangling = SubdomainAndSecAuditEngine.evaluateCnameTakeoverRisk(
            host = "docs.example.com",
            cnameTargets = listOf("old-org.github.io"),
            dnsStatus = 3
        )
        assertEquals("HIGH", dangling.riskLevel)
        assertEquals("GitHub Pages", dangling.matchedProvider)
        assertTrue(dangling.advisory.contains("POTENTIAL DANGLING CNAME"))

        val active = SubdomainAndSecAuditEngine.evaluateCnameTakeoverRisk(
            host = "docs.example.com",
            cnameTargets = listOf("active-org.github.io"),
            dnsStatus = 0
        )
        assertEquals("LOW", active.riskLevel)
    }

    @Test
    fun wafWaybackHstsClickjackMethodsSecTxtAndDomAuditors_workCorrectly() {
        val waf = SubdomainAndSecAuditEngine.fingerprintWafFromHeaders(
            url = "https://example.com",
            statusCode = 200,
            headers = mapOf("Server" to "cloudflare", "CF-Ray" to "8abc123-SJC"),
            setCookies = listOf("__cf_bm=xyz; Path=/; HttpOnly; Secure")
        )
        assertTrue(waf.detectedProviders.contains("Cloudflare WAF/CDN"))
        assertTrue(waf.jsonOutput.contains("Cloudflare WAF/CDN"))

        val wb = SubdomainAndSecAuditEngine.parseWaybackLines(
            "https://example.com/app.js\nhttps://example.com/index.html\nhttps://example.com/app.js\nhttps://example.com/static/vendor.js",
            filter = ".js"
        )
        assertEquals(listOf("https://example.com/app.js", "https://example.com/static/vendor.js"), wb)

        assertTrue(SubdomainAndSecAuditEngine.evaluateClickjacking("https://example.com", mapOf("X-Frame-Options" to "DENY")).contains("PROTECTED"))
        assertTrue(SubdomainAndSecAuditEngine.evaluateClickjacking("https://example.com", emptyMap()).contains("VULNERABLE"))

        assertTrue(
            SubdomainAndSecAuditEngine.evaluateHsts(
                "https://example.com",
                mapOf("Strict-Transport-Security" to "max-age=31536000; includeSubDomains; preload"),
                httpRedirectsToHttps = true
            ).contains("EXCELLENT")
        )
        assertTrue(SubdomainAndSecAuditEngine.evaluateHttpMethods("https://example.com", 200, "GET, HEAD, OPTIONS, TRACE", null).contains("TRACE"))
        assertTrue(SubdomainAndSecAuditEngine.evaluateSecurityTxt("https://example.com/.well-known/security.txt", 200, "Contact: mailto:sec@example.com\nExpires: 2027-01-01T00:00:00Z").contains("Valid RFC 9116"))
        assertEquals("AKIA****WXYZ (len=20)", SubdomainAndSecAuditEngine.maskSecretPreview("AKIA123456789012WXYZ"))

        // DOM Security JS Builders
        assertTrue(SubdomainAndSecAuditEngine.buildMixedContentAuditJs().contains("http://"))
        assertTrue(SubdomainAndSecAuditEngine.buildSriAuditJs().contains("integrity"))
        assertTrue(SubdomainAndSecAuditEngine.buildFormSecurityAuditJs().contains("noopener"))
        assertTrue(SubdomainAndSecAuditEngine.buildClientSecretAuditJs().contains("AKIA"))

        // Route handler & headless prefix check
        assertTrue(SecurityToolsRouteHandler.canHandleText("/subdomains"))
        assertTrue(SecurityToolsRouteHandler.canHandleText("/headless/subdomains"))
        assertTrue(SecurityToolsRouteHandler.canHandleText("/headless/sec/report"))
        assertTrue(TermuxHttpServer.isRouteSupported("/subdomains/live"))
        assertTrue(TermuxHttpServer.isRouteSupported("/sec/secret-scan"))
        assertFalse(TermuxHttpServer.isRouteSupported("/nonexistent/v6"))
    }

    @Test
    fun allV6SubdomainAndSecurityCliCommands_executeCleanlyWithLogAndFormats() {
        val tempDir = Files.createTempDirectory("tbrowser_v6_e2e_").toFile()
        val capturedPaths = CopyOnWriteArrayList<String>()
        val capturedQueries = CopyOnWriteArrayList<String>()
        val serverSocket = ServerSocket(0)
        val port = serverSocket.localPort
        val running = AtomicBoolean(true)

        val serverThread = thread(isDaemon = true) {
            while (running.get() && !serverSocket.isClosed) {
                try {
                    val client = serverSocket.accept()
                    handleStub(client, capturedPaths, capturedQueries)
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

            // Syntax check with bash -n
            val syntaxProc = ProcessBuilder("bash", "-n", cliFile.absolutePath).redirectErrorStream(true).start()
            val syntaxOut = syntaxProc.inputStream.bufferedReader().readText()
            assertTrue("bash -n timed out", syntaxProc.waitFor(10, TimeUnit.SECONDS))
            assertEquals("CLI bash syntax error:\n$syntaxOut", 0, syntaxProc.exitValue())

            fun runCli(vararg args: String): Pair<Int, String> {
                val pb = ProcessBuilder(listOf("bash", cliFile.absolutePath) + args)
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

            val v6Commands = listOf(
                listOf("subdomains", "example.com"),
                listOf("subfinder", "example.com", "--live", "--log"),
                listOf("subs", "example.com", "--passive", "--json"),
                listOf("sub-live", "example.com", "-", "-", "log"),
                listOf("sub-takeover", "docs.example.com"),
                listOf("dns-sec", "example.com", "--table"),
                listOf("spf-dmarc", "example.com", "--json"),
                listOf("caa-check", "example.com"),
                listOf("waf", "https://example.com", "--csv"),
                listOf("wayback", "example.com", ".js", "--log"),
                listOf("clickjack", "https://example.com"),
                listOf("hsts-audit", "https://example.com"),
                listOf("methods-audit", "https://example.com"),
                listOf("security-txt", "https://example.com"),
                listOf("mixed-content"),
                listOf("sri-audit"),
                listOf("form-audit"),
                listOf("secret-scan"),
                listOf("sec-report", "https://example.com", "--log")
            )

            for (cmd in v6Commands) {
                val (code, out) = runCli(*cmd.toTypedArray())
                assertEquals("Command failed: ${cmd.joinToString(" ")}\n$out", 0, code)
                assertTrue("Empty output for ${cmd.joinToString(" ")}", out.isNotBlank())
            }

            // Confirm every route hit is supported by TermuxHttpServer
            val distinct = capturedPaths.distinct().filter { it != "/status" }
            assertTrue("Expected >= 15 distinct v6 security routes hit, got ${distinct.size}", distinct.size >= 15)
            val unsupported = distinct.filterNot { TermuxHttpServer.isRouteSupported(it) }
            assertTrue("Unsupported v6 routes hit: $unsupported", unsupported.isEmpty())

            // Verify --log and - - log both forwarded full=true
            assertTrue("Expected full=true forwarded on v6 commands", capturedQueries.any { it.contains("full=true") })
            assertTrue("Expected live=true forwarded on subfinder --live", capturedQueries.any { it.contains("live=true") })
        } finally {
            running.set(false)
            try { serverSocket.close() } catch (_: Exception) {}
            try { serverThread.join(1000) } catch (_: Exception) {}
            tempDir.deleteRecursively()
        }
    }

    private fun handleStub(
        socket: Socket,
        capturedPaths: CopyOnWriteArrayList<String>,
        capturedQueries: CopyOnWriteArrayList<String>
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
            val fullPath = reqLine.split(" ").getOrNull(1) ?: "/"
            val qIdx = fullPath.indexOf('?')
            val path = if (qIdx >= 0) fullPath.substring(0, qIdx) else fullPath
            val query = if (qIdx >= 0) fullPath.substring(qIdx + 1) else ""
            while (true) {
                val h = readLine() ?: break
                if (h.isEmpty()) break
            }

            capturedPaths.add(path)
            capturedQueries.add(query)

            val qp = mutableMapOf<String, String>()
            if (query.isNotEmpty()) {
                for (pair in query.split("&")) {
                    val kv = pair.split("=", limit = 2)
                    qp[URLDecoder.decode(kv[0], "UTF-8")] = if (kv.size > 1) URLDecoder.decode(kv[1], "UTF-8") else ""
                }
            }

            val rawBody = when (path) {
                "/status" -> """{"status":"ok","cliVersion":"6.0.0"}"""
                "/sec/dns-mail" -> SubdomainAndSecAuditEngine.evaluateEmailSecurity(
                    qp["domain"] ?: "example.com",
                    listOf("v=spf1 -all"),
                    listOf("v=DMARC1; p=reject; rua=mailto:dmarc@example.com"),
                    listOf("0 issue \"letsencrypt.org\""),
                    listOf("10 mx.example.com.")
                ).let { if (qp["out_fmt"] == "json" || qp["format"] == "json") it.jsonOutput else it.formattedText }
                "/sec/waf" -> SubdomainAndSecAuditEngine.fingerprintWafFromHeaders(
                    qp["url"] ?: "https://example.com",
                    200,
                    mapOf("Server" to "cloudflare", "CF-Ray" to "test-ray")
                ).formattedText
                else -> """{"status":"ok","route":"$path","full":"${qp["full"].orEmpty()}"}"""
            }

            val defaultCt = if (rawBody.trimStart().startsWith("{")) "application/json; charset=utf-8" else "text/plain; charset=utf-8"
            val (finalCt, finalBody) = OutputFormatTransformer.transform(defaultCt, rawBody, qp["out_fmt"] ?: qp["format"])
            val bytes = finalBody.toByteArray(Charsets.UTF_8)
            val hdr = "HTTP/1.1 200 OK\r\nContent-Type: $finalCt\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
            out.write(hdr.toByteArray())
            out.write(bytes)
            out.flush()
        } catch (_: Exception) {
        } finally {
            try { socket.close() } catch (_: Exception) {}
        }
    }
}
