package com.example

import com.example.server.AgentRouteHandler
import com.example.server.TermuxCliScriptGenerator
import com.example.server.TermuxHttpServer
import com.example.util.GroqAgentManager
import kotlinx.coroutines.runBlocking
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
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

/**
 * Pure-JVM & Live Bash/Python3 E2E verification suite for the v8.5.0 Gemini-Only Multi-Key AI Browser Agent
 * (`tbrowser -a "<prompt>"`) with persistent /tmp memory and safe allowlist execution.
 */
class GroqAgentVerificationTest {

    @Test
    fun groqAgentManager_validatorsMaskingAndSessionSanitization_workSafely() {
        // Dynamic command extraction discovers the full tbrowser toolset
        val allKnown = TermuxCliScriptGenerator.extractAllTopLevelCommands()
        assertTrue("Expected > 180 dynamically extracted tbrowser commands, got ${allKnown.size}", allKnown.size > 180)
        val shellExecSubs = setOf("root-exec", "su-run", "nh-exec", "kali")
        for (cmd in allKnown) {
            val sample = if (cmd in shellExecSubs) "$cmd id" else cmd
            val res = GroqAgentManager.validateTbrowserCommand(sample)
            assertTrue("Command '$sample' should be allowed, got: ${res.reason}", res.allowed)
        }

        // Standard & quoted JS/macro commands allowed without privileged flag
        val openRes = GroqAgentManager.validateTbrowserCommand("open https://example.com")
        assertTrue(openRes.allowed && !openRes.isPrivileged)
        assertTrue(GroqAgentManager.validateTbrowserCommand("tbrowser headers").allowed)
        assertTrue(GroqAgentManager.validateTbrowserCommand("links --json").allowed)
        assertTrue(GroqAgentManager.validateTbrowserCommand("proxify status").allowed)
        assertTrue(GroqAgentManager.validateTbrowserCommand("traffic list").allowed)
        assertTrue(GroqAgentManager.validateTbrowserCommand("""eval "document.title && 1"""").allowed)
        assertTrue(GroqAgentManager.validateTbrowserCommand("""macro add smoke "open https://example.com; scroll down"""").allowed)

        // Privileged commands allowed with isPrivileged=true
        listOf("root-exec id", "kali uname -a", "proxify clear", "clearcookies", "nh-update", "session del prod").forEach { cmd ->
            val res = GroqAgentManager.validateTbrowserCommand(cmd)
            assertTrue("Expected privileged command '$cmd' allowed, got: ${res.reason}", res.allowed)
            assertTrue("Expected '$cmd' flagged privileged", res.isPrivileged)
        }

        // Blocked unquoted shell injection, recursive agent calls, and brick-risk commands
        assertFalse(GroqAgentManager.validateTbrowserCommand("open https://example.com; rm -rf /").allowed)
        assertFalse(GroqAgentManager.validateTbrowserCommand("headers | cat /etc/passwd").allowed)
        assertFalse(GroqAgentManager.validateTbrowserCommand("eval `id`").allowed)
        assertFalse(GroqAgentManager.validateTbrowserCommand("open $(whoami)").allowed)
        assertFalse(GroqAgentManager.validateTbrowserCommand("-a \"loop\"").allowed)
        assertFalse(GroqAgentManager.validateTbrowserCommand("agent key leak").allowed)
        assertFalse(GroqAgentManager.validateTbrowserCommand("root-exec rm -rf /").allowed)
        assertFalse(GroqAgentManager.validateTbrowserCommand("kali mkfs.ext4 /dev/sda1").allowed)

        // Session sanitization blocks path traversal
        assertEquals(".._.._etc", GroqAgentManager.sanitizeSession("../../etc"))
        assertEquals("default", GroqAgentManager.sanitizeSession("   "))
        assertEquals("proj-1.test", GroqAgentManager.sanitizeSession("proj-1.test"))

        // Key masking never reveals secret
        assertEquals("(not set)", GroqAgentManager.maskKey(""))
        assertEquals("(not set)", GroqAgentManager.maskKey("MY_GEMINI_API_KEY"))
        assertEquals("AIzaSy********", GroqAgentManager.maskKey("AIzaSy1234567890abcdef"))
        assertEquals("****", GroqAgentManager.maskKey("short"))

        // Multi-key parsing deduplicates and trims cleanly
        assertEquals(
            listOf("AIzaSyKeyOne111111", "AIzaSyKeyTwo222222"),
            GroqAgentManager.parseApiKeys("AIzaSyKeyOne111111, AIzaSyKeyTwo222222 , AIzaSyKeyOne111111\n")
        )
        assertTrue(GroqAgentManager.fingerprintKey("AIzaSyKeyOne111111") != GroqAgentManager.fingerprintKey("AIzaSyKeyTwo222222"))
    }

    @Test
    fun agentRouteHandler_persistsHistoryAcrossTurnsAndCompactsCleanly() = runBlocking {
        val tempDir = Files.createTempDirectory("tbrowser_agent_kt_").toFile()
        val capturedGroqBodies = CopyOnWriteArrayList<String>()
        val serverSocket = ServerSocket(0)
        val port = serverSocket.localPort
        val running = AtomicBoolean(true)

        val mockGroq = thread(isDaemon = true) {
            while (running.get() && !serverSocket.isClosed) {
                try {
                    val client = serverSocket.accept()
                    handleMockGroqKotlin(client, capturedGroqBodies)
                } catch (_: Exception) {
                    if (!running.get() || serverSocket.isClosed) break
                }
            }
        }

        val origBase = GroqAgentManager.geminiApiBaseUrl
        try {
            GroqAgentManager.init(tempDir)
            GroqAgentManager.clearCooldowns()
            GroqAgentManager.geminiApiBaseUrl = "http://127.0.0.1:$port/v1beta/openai"

            // Routes registered in TermuxHttpServer
            listOf("/agent/status", "/agent/chat", "/agent/history", "/agent/sessions", "/agent/clear", "/agent/command")
                .forEach { assertTrue("Route missing: $it", TermuxHttpServer.isRouteSupported(it)) }

            // /agent/command blocks destructive brick-risk command
            val rBlk = AgentRouteHandler.handle("/agent/command", mapOf("cmd" to "root-exec rm -rf /"), null)
            assertEquals(403, rBlk.statusCode)
            assertTrue(rBlk.body.contains("\"allowed\": false") || rBlk.body.contains("\"allowed\":false"))

            // /agent/command allows non-destructive privileged command with privileged=true
            val rPriv = AgentRouteHandler.handle("/agent/command", mapOf("cmd" to "root-exec id"), null)
            assertEquals(200, rPriv.statusCode)
            assertTrue(rPriv.body.contains("\"allowed\": true") || rPriv.body.contains("\"allowed\":true"))
            assertTrue(rPriv.body.contains("\"privileged\": true") || rPriv.body.contains("\"privileged\":true"))

            // Turn 1 via /agent/chat with Gemini key pool
            val r1 = AgentRouteHandler.handle(
                "/agent/chat",
                emptyMap(),
                """{"prompt":"check example.com headers","session":"hunt1"}""",
                headerGeminiKey = "AIzaSyDemoSecretKey999"
            )
            assertEquals("Turn 1 failed: ${r1.body}", 200, r1.statusCode)
            assertTrue(r1.body.contains("Checked headers"))
            assertTrue(GroqAgentManager.getHistoryFile("hunt1").exists())
            assertTrue(GroqAgentManager.getPromptLogFile("hunt1").exists())

            // Turn 2 must carry Turn 1 history inside Gemini request payload!
            val r2 = AgentRouteHandler.handle(
                "/agent/chat",
                emptyMap(),
                """{"prompt":"ab forms check karo","session":"hunt1","geminiApiKeys":"AIzaSyBackupKey888888"}""",
                headerGeminiKey = "AIzaSyDemoSecretKey999"
            )
            assertEquals("Turn 2 failed: ${r2.body}", 200, r2.statusCode)
            assertEquals(2, capturedGroqBodies.size)
            assertTrue("Turn 2 should include Turn 1 prompt from tmp history:\n${capturedGroqBodies[1]}",
                capturedGroqBodies[1].contains("check example.com headers"))

            // /agent/status masks keys, reports key pool count & shows 4 messages
            val rStat = AgentRouteHandler.handle(
                "/agent/status",
                mapOf("session" to "hunt1"),
                null,
                headerGeminiKey = "AIzaSyDemoSecretKey999,AIzaSyBackupKey888888"
            )
            assertEquals(200, rStat.statusCode)
            assertTrue(rStat.body.contains("AIzaSy********"))
            assertFalse(rStat.body.contains("SecretKey999"))
            assertFalse(rStat.body.contains("BackupKey888888"))
            assertTrue(rStat.body.contains("\"geminiKeyCount\": 2") || rStat.body.contains("\"geminiKeyCount\":2"))
            assertTrue(rStat.body.contains("\"messageCount\": 4") || rStat.body.contains("\"messageCount\":4"))

            // /agent/sessions & /agent/clear
            val rSess = AgentRouteHandler.handle("/agent/sessions", emptyMap(), null)
            assertTrue(rSess.body.contains("hunt1"))
            val rClr = AgentRouteHandler.handle("/agent/clear", mapOf("session" to "hunt1"), null)
            assertEquals(200, rClr.statusCode)
            assertFalse(GroqAgentManager.getHistoryFile("hunt1").exists())
        } finally {
            running.set(false)
            GroqAgentManager.geminiApiBaseUrl = origBase
            try { serverSocket.close() } catch (_: Exception) {}
            try { mockGroq.join(1000) } catch (_: Exception) {}
            tempDir.deleteRecursively()
        }
        Unit
    }

    @Test
    fun cliAgentFlag_runsMultiStepToolLoop_persistsTmpMemory_andBlocksUnsafeCommands() {
        val tempDir = Files.createTempDirectory("tbrowser_agent_cli_").toFile()
        val tmpHistDir = File(tempDir, "tmp_mem").apply { mkdirs() }
        val confFile = File(tempDir, "agent.env")

        val tbrowserHits = CopyOnWriteArrayList<String>()
        val groqPayloads = CopyOnWriteArrayList<String>()
        val groqStep = AtomicInteger(0)

        val tbSocket = ServerSocket(0)
        val tbPort = tbSocket.localPort
        val groqSocket = ServerSocket(0)
        val groqPort = groqSocket.localPort
        val running = AtomicBoolean(true)

        val tbThread = thread(isDaemon = true) {
            while (running.get() && !tbSocket.isClosed) {
                try {
                    val client = tbSocket.accept()
                    handleMockTbrowser(client, tbrowserHits)
                } catch (_: Exception) {
                    if (!running.get() || tbSocket.isClosed) break
                }
            }
        }
        val groqThread = thread(isDaemon = true) {
            while (running.get() && !groqSocket.isClosed) {
                try {
                    val client = groqSocket.accept()
                    handleMockGroqToolLoop(client, groqPayloads, groqStep)
                } catch (_: Exception) {
                    if (!running.get() || groqSocket.isClosed) break
                }
            }
        }

        try {
            val cliFile = File(tempDir, "tbrowser").apply {
                writeText(TermuxCliScriptGenerator.generateTermuxBashCliScript(tbPort))
                setExecutable(true)
            }

            // 1. bash -n syntax check
            val syn = ProcessBuilder("bash", "-n", cliFile.absolutePath).redirectErrorStream(true).start()
            val synOut = syn.inputStream.bufferedReader().readText()
            assertTrue("bash -n timeout", syn.waitFor(10, TimeUnit.SECONDS))
            assertEquals("CLI bash syntax error:\n$synOut", 0, syn.exitValue())

            fun runCli(vararg args: String): Pair<Int, String> {
                val pb = ProcessBuilder(listOf("bash", cliFile.absolutePath) + args)
                    .directory(tempDir)
                    .redirectErrorStream(true)
                pb.environment()["TBROWSER_PORT"] = tbPort.toString()
                pb.environment()["TBROWSER_HOST"] = "127.0.0.1"
                pb.environment()["TBROWSER_AGENT_CONF"] = confFile.absolutePath
                pb.environment()["TBROWSER_AGENT_TMP"] = tmpHistDir.absolutePath
                pb.environment()["GEMINI_API_BASE"] = "http://127.0.0.1:$groqPort/v1beta/openai"
                pb.environment().remove("GEMINI_API_KEY")
                pb.environment().remove("GEMINI_API_KEYS")
                val proc = pb.start()
                proc.outputStream.close()
                val out = proc.inputStream.bufferedReader().readText()
                assertTrue("Timed out: ${args.joinToString(" ")}", proc.waitFor(20, TimeUnit.SECONDS))
                return proc.exitValue() to out
            }

            // 2. Help lists v8.5.0 Gemini-Only Multi-Key AI Browser Agent flag -a
            val (cHelp, oHelp) = runCli("help")
            assertEquals(0, cHelp)
            assertTrue("Expected Gemini AI Browser Agent in help:\n$oHelp", oHelp.contains("Gemini AI Browser Agent"))
            assertTrue("Expected key add in help:\n$oHelp", oHelp.contains("key add"))
            assertTrue(oHelp.contains("-a \"<prompt>\""))

            // 3. Verify Groq provider/flags are cleanly rejected with exit 1
            val (cGProv, oGProv) = runCli("agent", "provider", "groq")
            assertEquals("Expected agent provider groq to exit 1:\n$oGProv", 1, cGProv)
            assertTrue("Expected Groq removal message:\n$oGProv", oGProv.contains("removed"))

            val (cGFlag, oGFlag) = runCli("-a", "hello", "--groq")
            assertEquals("Expected --groq flag to exit 1:\n$oGFlag", 1, cGFlag)
            assertTrue("Expected Groq removal message on --groq:\n$oGFlag", oGFlag.contains("removed"))

            // 4. Manage multiple Gemini API keys (add, list, remove, status) & verify masking
            val (cAdd1, oAdd1) = runCli("agent", "key", "add", "AIzaSyTestSecretOne111111")
            assertEquals("agent key add 1 failed:\n$oAdd1", 0, cAdd1)
            assertTrue(confFile.exists())
            assertTrue(oAdd1.contains("AIzaSy********"))
            assertFalse(oAdd1.contains("SecretOne111111"))

            val (cAdd2, oAdd2) = runCli("agent", "key", "add", "AIzaSyTestSecretTwo222222")
            assertEquals("agent key add 2 failed:\n$oAdd2", 0, cAdd2)
            assertFalse(oAdd2.contains("SecretTwo222222"))

            val (cKeys, oKeys) = runCli("agent", "keys")
            assertEquals("agent keys failed:\n$oKeys", 0, cKeys)
            assertTrue("Expected 2 keys in pool:\n$oKeys", oKeys.contains("Total: 2 Gemini API key"))
            assertFalse(oKeys.contains("SecretOne111111"))
            assertFalse(oKeys.contains("SecretTwo222222"))

            val (cRem, oRem) = runCli("agent", "key", "remove", "2")
            assertEquals("agent key remove 2 failed:\n$oRem", 0, cRem)
            assertTrue("Expected remaining: 1:\n$oRem", oRem.contains("remaining: 1"))

            val (cStat, oStat) = runCli("agent", "status")
            assertEquals(0, cStat)
            assertTrue(oStat.contains("AIzaSy********"))
            assertTrue(oStat.contains("Gemini-only"))
            assertFalse(oStat.contains("SecretOne111111"))

            // 5. Turn 1: single key triggers fast 429 burst retry, runs normal/quoted JS cmds, skips privileged w/o --yes-all, blocks brick cmd
            val (c1, o1) = runCli("-a", "open example.com and check status", "--yes")
            assertEquals("Turn 1 failed:\n$o1", 0, c1)
            val toolMatch = Regex("""tools=(\d+)""").find(o1)
            val toolCount = toolMatch?.groupValues?.get(1)?.toIntOrNull() ?: 0
            assertTrue("Expected CLI to load > 180 real tbrowser tools, got:\n$o1", toolCount > 180)
            assertTrue("Expected 429 auto-retry log:\n$o1", o1.contains("429 rate limit"))
            assertTrue("Expected tool execution output:\n$o1", o1.contains("Proposed: tbrowser open https://example.com"))
            assertTrue("Expected quoted JS eval execution:\n$o1", o1.contains("Proposed: tbrowser eval \"1 && 2\""))
            assertTrue("Expected privileged command skipped under --yes:\n$o1", o1.contains("[PRIVILEGED] Proposed: tbrowser root-exec id") && o1.contains("--yes-all"))
            assertTrue("Expected destructive brick command blocked:\n$o1", o1.contains("Blocked:"))
            assertTrue("Expected final summary:\n$o1", o1.contains("Turn 1 complete"))
            assertTrue("Expected mock tbrowser /open hit, got $tbrowserHits", tbrowserHits.contains("/open"))
            assertTrue("Expected mock tbrowser /eval hit, got $tbrowserHits", tbrowserHits.contains("/eval"))

            val histFile = File(tmpHistDir, "tbrowser_agent_history_default.json")
            assertTrue("History JSON must be saved in tmp dir", histFile.exists())

            // 6. Turn 2 (separate CLI process!): must load Turn 1 memory from tmp & send it to Gemini!
            val (c2, o2) = runCli("-a", "ab links check karo", "--yes")
            assertEquals("Turn 2 failed:\n$o2", 0, c2)
            assertTrue("Expected memory count >= 2 msgs:\n$o2", o2.contains("memory=2 msgs"))
            assertTrue("Expected Turn 2 completion:\n$o2", o2.contains("Remembered Turn 1"))

            val turn2Payload = groqPayloads.last()
            assertTrue("Turn 2 Gemini payload MUST contain Turn 1 prompt from tmp:\n$turn2Payload",
                turn2Payload.contains("open example.com and check status"))
            assertTrue("Turn 2 Gemini payload MUST contain Turn 1 assistant summary:\n$turn2Payload",
                turn2Payload.contains("Turn 1 complete"))

            // 6b. Run with explicit --gemini flag reusing same tmp session memory!
            val (cGem, oGem) = runCli("-a", "gemini follow-up check", "--gemini", "--yes")
            assertEquals("Gemini CLI turn failed:\n$oGem", 0, cGem)
            assertTrue("Expected provider=gemini:\n$oGem", oGem.contains("provider=gemini"))
            assertTrue("Expected remembered Turn 2 memory:\n$oGem", oGem.contains("memory=4 msgs"))

            // 7. History, sessions, doctor & clear (including key clear)
            val (cHist, oHist) = runCli("agent", "history", "10")
            assertEquals(0, cHist)
            assertTrue(oHist.contains("open example.com and check status") && oHist.contains("ab links check karo"))

            val (cSess, oSess) = runCli("agent", "sessions")
            assertEquals(0, cSess)
            assertTrue(oSess.contains("default"))

            val (cDoc, oDoc) = runCli("agent", "doctor")
            assertEquals(0, cDoc)
            assertTrue(oDoc.contains("Reachable"))
            assertTrue("Expected Gemini-Only in doctor:\n$oDoc", oDoc.contains("Gemini-Only"))

            val (cKeyClr, oKeyClr) = runCli("agent", "key", "clear")
            assertEquals("agent key clear failed:\n$oKeyClr", 0, cKeyClr)
            val (cKeysEmpty, oKeysEmpty) = runCli("agent", "keys")
            assertEquals(0, cKeysEmpty)
            assertTrue("Expected 0 keys after clear:\n$oKeysEmpty", oKeysEmpty.contains("no Gemini API keys set", ignoreCase = true))

            val (cClr, oClr) = runCli("agent", "clear", "default")
            assertEquals(0, cClr)
            assertTrue(oClr.contains("Cleared"))
            assertFalse(histFile.exists())
        } finally {
            running.set(false)
            try { tbSocket.close() } catch (_: Exception) {}
            try { groqSocket.close() } catch (_: Exception) {}
            try { tbThread.join(1000) } catch (_: Exception) {}
            try { groqThread.join(1000) } catch (_: Exception) {}
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun groqAgentManager_autoFallsBackOnModelNotFound() = runBlocking {
        val tempDir = Files.createTempDirectory("tbrowser_agent_fb_").toFile()
        val serverSocket = ServerSocket(0)
        val port = serverSocket.localPort
        val running = AtomicBoolean(true)
        val calls = CopyOnWriteArrayList<String>()

        val mock = thread(isDaemon = true) {
            while (running.get() && !serverSocket.isClosed) {
                try {
                    val client = serverSocket.accept()
                    try {
                        val (path, body) = readHttp(client)
                        calls.add("$path:$body")
                        when {
                            path.endsWith("/models") -> sendJson(
                                client,
                                """{"data":[{"id":"models/imagen-3.0"},{"id":"models/gemini-2.5-flash"}]}"""
                            )
                            body.contains("missing-model-xyz") || body.contains("gemini-4-hydrogen") -> sendJsonWithStatus(
                                client,
                                404,
                                "Not Found",
                                """{"error":{"message":"The model does not exist","code":"model_not_found"}}"""
                            )
                            else -> sendJson(
                                client,
                                """{"choices":[{"message":{"role":"assistant","content":"Fallback succeeded."}}]}"""
                            )
                        }
                    } finally {
                        try { client.close() } catch (_: Exception) {}
                    }
                } catch (_: Exception) {
                    if (!running.get() || serverSocket.isClosed) break
                }
            }
        }

        val origBase = GroqAgentManager.geminiApiBaseUrl
        try {
            GroqAgentManager.init(tempDir)
            GroqAgentManager.clearCooldowns()
            GroqAgentManager.geminiApiBaseUrl = "http://127.0.0.1:$port/v1beta/openai"
            val reply = GroqAgentManager.chatWithHistory(
                prompt = "hello",
                session = "fb_test",
                model = "missing-model-xyz",
                overrideKey = "AIzaSyDummyKey123456"
            )
            assertTrue("Expected fallback success, got error=${reply.error}", reply.success)
            assertEquals("gemini-2.5-flash", reply.model)
            assertEquals("Fallback succeeded.", reply.content)
            assertTrue("Expected /models lookup", calls.any { it.startsWith("/v1beta/openai/models:") })
        } finally {
            running.set(false)
            GroqAgentManager.geminiApiBaseUrl = origBase
            try { serverSocket.close() } catch (_: Exception) {}
            try { mock.join(1000) } catch (_: Exception) {}
            tempDir.deleteRecursively()
        }
        Unit
    }

    @Test
    fun geminiProvider_routesAlwaysGeminiAndRotatesMultipleKeysBeforeFallback() = runBlocking {
        assertEquals("gemini", GroqAgentManager.resolveProvider("gemini", "", "", "AIza_1"))
        assertEquals("gemini", GroqAgentManager.resolveProvider("groq", "gemini-4-hydrogen", "", "AIza_1"))
        assertEquals("gemini", GroqAgentManager.resolveProvider(null, "", "", "AIza_1"))
        assertEquals("gemini", GroqAgentManager.resolveProvider("groq", "", "legacy_key", "AIza_1"))

        val tempDir = Files.createTempDirectory("tbrowser_agent_gem_").toFile()
        val serverSocket = ServerSocket(0)
        val port = serverSocket.localPort
        val running = AtomicBoolean(true)
        val authSeen = CopyOnWriteArrayList<String>()
        val modelsSeen = CopyOnWriteArrayList<String>()
        val mock = thread(isDaemon = true) {
            while (running.get() && !serverSocket.isClosed) {
                try {
                    val client = serverSocket.accept()
                    try {
                        val (path, body, headers) = readHttpWithHeaders(client)
                        val auth = headers["authorization"] ?: ""
                        if (path.endsWith("/chat/completions")) {
                            authSeen.add(auth)
                            val mdl = Regex(""""model"\s*:\s*"([^"]+)"""").find(body)?.groupValues?.get(1) ?: ""
                            modelsSeen.add(mdl)
                        }
                        when {
                            path.endsWith("/models") -> sendJson(
                                client,
                                """{"data":[{"id":"models/gemini-4-hydrogen"},{"id":"models/gemini-3.5-flash-lite"}]}"""
                            )
                            auth.contains("AIzaSyKeyOneQuotaHit") -> sendJsonWithStatus(
                                client,
                                429,
                                "Too Many Requests",
                                """{"error":{"code":429,"message":"You exceeded your current quota","status":"RESOURCE_EXHAUSTED"}}"""
                            )
                            else -> sendJson(
                                client,
                                """{"choices":[{"message":{"role":"assistant","content":"Gemini key2 same-model ok."}}]}"""
                            )
                        }
                    } finally {
                        try { client.close() } catch (_: Exception) {}
                    }
                } catch (_: Exception) {
                    if (!running.get() || serverSocket.isClosed) break
                }
            }
        }
        val origGemBase = GroqAgentManager.geminiApiBaseUrl
        try {
            GroqAgentManager.init(tempDir)
            GroqAgentManager.clearCooldowns()
            GroqAgentManager.geminiApiBaseUrl = "http://127.0.0.1:$port/v1beta/openai"
            val r = AgentRouteHandler.handle(
                path = "/agent/chat",
                queryParams = emptyMap(),
                payload = """{"prompt":"hi gemini","session":"g1","provider":"gemini","model":"gemini-4-hydrogen"}""",
                headerGeminiKey = "AIzaSyKeyOneQuotaHit,AIzaSyKeyTwoHealthy99"
            )
            assertEquals("Expected 200 for multi-key Gemini /agent/chat: ${r.body}", 200, r.statusCode)
            assertTrue("Should stay on strong model gemini-4-hydrogen using backup key #2:\n${r.body}", r.body.contains("gemini-4-hydrogen"))
            assertTrue("Expected key2 reply:\n${r.body}", r.body.contains("Gemini key2 same-model ok."))
            assertEquals("Must try key1 then key2 on same model without downgrading", listOf("gemini-4-hydrogen", "gemini-4-hydrogen"), modelsSeen.toList())
            assertTrue(authSeen[0].contains("AIzaSyKeyOneQuotaHit"))
            assertTrue(authSeen[1].contains("AIzaSyKeyTwoHealthy99"))
        } finally {
            running.set(false)
            GroqAgentManager.geminiApiBaseUrl = origGemBase
            try { serverSocket.close() } catch (_: Exception) {}
            try { mock.join(1000) } catch (_: Exception) {}
            tempDir.deleteRecursively()
        }
        Unit
    }

    private fun readHttp(socket: Socket): Pair<String, String> {
        val (path, body, _) = readHttpWithHeaders(socket)
        return path to body
    }

    private fun readHttpWithHeaders(socket: Socket): Triple<String, String, Map<String, String>> {
        socket.soTimeout = 5000
        val input = BufferedInputStream(socket.getInputStream())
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
        val reqLine = readLine() ?: return Triple("", "", emptyMap())
        val path = reqLine.split(" ").getOrNull(1)?.substringBefore('?') ?: "/"
        var contentLen = 0
        val headers = mutableMapOf<String, String>()
        while (true) {
            val h = readLine() ?: break
            if (h.isEmpty()) break
            val colon = h.indexOf(':')
            if (colon > 0) {
                val k = h.substring(0, colon).trim().lowercase()
                val v = h.substring(colon + 1).trim()
                headers[k] = v
                if (k == "content-length") {
                    contentLen = v.toIntOrNull() ?: 0
                }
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
        return Triple(path, body, headers)
    }

    private fun sendJson(socket: Socket, body: String) = sendJsonWithStatus(socket, 200, "OK", body)

    private fun sendJsonWithStatus(socket: Socket, code: Int, reason: String, body: String) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        val out = socket.getOutputStream()
        out.write("HTTP/1.1 $code $reason\r\nContent-Type: application/json\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray())
        out.write(bytes)
        out.flush()
    }

    private fun handleMockTbrowser(socket: Socket, hits: CopyOnWriteArrayList<String>) {
        try {
            val (path, _) = readHttp(socket)
            hits.add(path)
            sendJson(socket, """{"status":"ok","path":"$path","title":"Example Domain"}""")
        } catch (_: Exception) {
        } finally {
            try { socket.close() } catch (_: Exception) {}
        }
    }

    private fun handleMockGroqKotlin(socket: Socket, captured: CopyOnWriteArrayList<String>) {
        try {
            val (_, body) = readHttp(socket)
            captured.add(body)
            val reply = """{"choices":[{"message":{"role":"assistant","content":"Checked headers successfully."}}]}"""
            sendJson(socket, reply)
        } catch (_: Exception) {
        } finally {
            try { socket.close() } catch (_: Exception) {}
        }
    }

    private fun handleMockGroqToolLoop(socket: Socket, captured: CopyOnWriteArrayList<String>, step: AtomicInteger) {
        try {
            val (_, body) = readHttp(socket)
            captured.add(body)
            val n = step.incrementAndGet()
            if (n == 2) {
                sendJsonWithStatus(
                    socket,
                    429,
                    "Too Many Requests",
                    """{"error":{"message":"Rate limit reached. Please try again in 150ms.","code":"rate_limit_exceeded"}}"""
                )
                return
            }
            val reply = when (n) {
                1 -> """{"choices":[{"message":{"role":"assistant","tool_calls":[{"id":"tc_open","type":"function","function":{"name":"run_tbrowser","arguments":"{\"command\":\"open https://example.com\",\"reason\":\"Open target page\"}"}},{"id":"tc_eval","type":"function","function":{"name":"run_tbrowser","arguments":"{\"command\":\"eval \\\"1 && 2\\\"\",\"reason\":\"Quoted JS logic\"}"}},{"id":"tc_priv","type":"function","function":{"name":"run_tbrowser","arguments":"{\"command\":\"root-exec id\",\"reason\":\"Privileged check\"}"}},{"id":"tc_bad","type":"function","function":{"name":"run_tbrowser","arguments":"{\"command\":\"root-exec rm -rf /\",\"reason\":\"Should be blocked\"}"}}]}}]}"""
                3 -> """{"choices":[{"message":{"role":"assistant","content":"Turn 1 complete: opened example.com and blocked unsafe command."}}]}"""
                else -> """{"choices":[{"message":{"role":"assistant","content":"Remembered Turn 1 and ready for links check."}}]}"""
            }
            sendJson(socket, reply)
        } catch (_: Exception) {
        } finally {
            try { socket.close() } catch (_: Exception) {}
        }
    }
}
