package com.example

import com.example.server.TermuxCliScriptGenerator
import com.sun.net.httpserver.HttpServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.net.InetSocketAddress
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

class RootAgentVerificationTest {

    private fun writeScript(dir: File): File {
        val script = TermuxCliScriptGenerator.generateTermuxBashCliScript(8765)
        val f = File(dir, "tbrowser")
        f.writeText(script, StandardCharsets.UTF_8)
        f.setExecutable(true)
        return f
    }

    private fun makeFakeSuBin(dir: File): File {
        val binDir = File(dir, "fakebin").apply { mkdirs() }
        val su = File(binDir, "su")
        su.writeText(
            """#!/usr/bin/env bash
if [ "$1" = "-c" ]; then
    shift
fi
echo "[FAKE_SU_RAN] $*"
exit 0
""",
            StandardCharsets.UTF_8,
        )
        su.setExecutable(true)
        return binDir
    }

    @Test
    fun generatedScriptPassesBashSyntaxAndExcludesRootMetaFlags() {
        val dir = Files.createTempDirectory("tb_ra_syntax_").toFile()
        try {
            val scriptFile = writeScript(dir)
            val proc = ProcessBuilder("bash", "-n", scriptFile.absolutePath)
                .redirectErrorStream(true)
                .start()
            val out = proc.inputStream.bufferedReader().readText()
            assertEquals("bash -n failed:\n$out", 0, proc.waitFor())

            val cmds = TermuxCliScriptGenerator.extractAllTopLevelCommands()
            assertFalse("'-r' must not be in browser agent tool allowlist", "-r" in cmds)
            assertFalse("'--root-agent' must not be in browser agent tool allowlist", "--root-agent" in cmds)
            assertFalse("'-ra' must not be in browser agent tool allowlist", "-ra" in cmds)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun rootAgentUsesZeroTbrowserServerCallsRunsOpenCodeToolsWithColorsAndBlocksRootWithoutInteractiveYn() {
        val dir = Files.createTempDirectory("tb_ra_e2e_").toFile()
        val workspace = File(dir, "work").apply { mkdirs() }
        val tmpDir = File(dir, "tmp").apply { mkdirs() }
        val fakeBin = makeFakeSuBin(dir)
        val trapHits = CopyOnWriteArrayList<String>()
        val llmRequests = CopyOnWriteArrayList<String>()
        val turnCounter = AtomicInteger(0)

        // Trap server pretending to be tbrowser :8765 — MUST receive 0 hits!
        val trapServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val trapPort = trapServer.address.port
        trapServer.createContext("/") { ex ->
            trapHits.add("${ex.requestMethod} ${ex.requestURI}")
            val body = "TRAP".toByteArray()
            ex.sendResponseHeaders(200, body.size.toLong())
            ex.responseBody.use { it.write(body) }
        }
        trapServer.start()

        // Mock OpenAI-compatible LLM server
        val llmServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val llmPort = llmServer.address.port
        llmServer.createContext("/v1/chat/completions") { ex ->
            val reqBody = ex.requestBody.bufferedReader(StandardCharsets.UTF_8).readText()
            llmRequests.add(reqBody)
            val step = turnCounter.incrementAndGet()
            val respJson = when (step) {
                1 -> """{
                    "choices": [{
                        "message": {
                            "role": "assistant",
                            "reasoning_content": "Let me create and edit hello.txt, check normal shell, and request root.",
                            "content": "<think>Checking quoted sudo safety too.</think>",
                            "tool_calls": [
                                {"id":"c1","type":"function","function":{"name":"write_file","arguments":"{\"path\":\"hello.txt\",\"content\":\"line one\\nold value\\n\"}"}},
                                {"id":"c2","type":"function","function":{"name":"edit_file","arguments":"{\"path\":\"hello.txt\",\"old_text\":\"old value\",\"new_text\":\"new value\"}"}},
                                {"id":"c3","type":"function","function":{"name":"read_file","arguments":"{\"path\":\"hello.txt\"}"}},
                                {"id":"c4","type":"function","function":{"name":"list_dir","arguments":"{\"path\":\".\"}"}},
                                {"id":"c5","type":"function","function":{"name":"search_files","arguments":"{\"pattern\":\"new value\",\"path\":\".\"}"}},
                                {"id":"c6","type":"function","function":{"name":"run_shell","arguments":"{\"command\":\"echo 'sudo is just text'\",\"reason\":\"verify quoted string is non-root\"}"}},
                                {"id":"c7","type":"function","function":{"name":"run_shell","arguments":"{\"command\":\"su -c id\",\"reason\":\"test escalation reclassification\"}"}},
                                {"id":"c8","type":"function","function":{"name":"run_root","arguments":"{\"command\":\"cat /data/local/test\",\"reason\":\"test mandatory y/n gate\"}"}},
                                {"id":"c9","type":"function","function":{"name":"run_root","arguments":"{\"command\":\"rm -rf /\",\"reason\":\"brick guard test\"}"}},
                                {"id":"c10","type":"function","function":{"name":"run_tbrowser","arguments":"{\"command\":\"open https://example.com\"}"}}
                            ]
                        }
                    }]
                }"""
                2 -> """{
                    "choices": [{
                        "message": {
                            "role": "assistant",
                            "content": "All OpenCode checks complete in white text."
                        }
                    }]
                }"""
                else -> """{
                    "choices": [{
                        "message": {
                            "role": "assistant",
                            "content": "Turn 2 recalled memory cleanly."
                        }
                    }]
                }"""
            }
            val bytes = respJson.toByteArray(StandardCharsets.UTF_8)
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        llmServer.start()

        try {
            val scriptFile = writeScript(dir)
            val envMap = mapOf(
                "GEMINI_API_KEY" to "AIzaSyTestOnly123456",
                "GEMINI_API_BASE" to "http://127.0.0.1:$llmPort/v1",
                "GEMINI_MODEL" to "gemini-4-hydrogen",
                "TBROWSER_PORT" to trapPort.toString(),
                "TBROWSER_AGENT_TMP" to tmpDir.absolutePath,
                "TBROWSER_AGENT_CONF" to File(dir, "missing.env").absolutePath,
                "PATH" to "${fakeBin.absolutePath}:${System.getenv("PATH")}",
            )

            // Turn 1 using: tbrowser -r -a "..." --yes (non-root auto, ROOT STILL asks y/n!)
            val pb1 = ProcessBuilder(
                "bash", scriptFile.absolutePath,
                "-r", "-a", "Run OpenCode check", "--yes",
                "--session", "opencode_test", "--cwd", workspace.absolutePath,
            ).redirectErrorStream(true)
            pb1.environment().putAll(envMap)
            val p1 = pb1.start()
            val out1 = p1.inputStream.bufferedReader(StandardCharsets.UTF_8).readText()
            assertEquals("Turn 1 exit non-zero:\n$out1", 0, p1.waitFor())

            // 1. Strictly 0% tbrowser server hits!
            assertTrue("Expected 0 hits to trap tbrowser server, got: $trapHits", trapHits.isEmpty())

            // 2. Verify run_tbrowser is NOT in tool definitions sent to LLM
            assertFalse("run_tbrowser tool must NOT be exposed in -r mode", llmRequests[0].contains("\"name\": \"run_tbrowser\""))
            assertTrue("run_root tool must be exposed", llmRequests[0].contains("\"name\": \"run_root\""))

            // 3. Exact ANSI colors: white AI, green normal cmd, red root cmd
            assertTrue("Missing bright white ANSI for AI thinking/output:\n$out1", out1.contains("\u001B[97m"))
            assertTrue("Missing bright green ANSI for normal shell command:\n$out1", out1.contains("\u001B[92m"))
            assertTrue("Missing bright red ANSI for root commands:\n$out1", out1.contains("\u001B[1;91m") || out1.contains("\u001B[91m"))

            // 4. OpenCode file tools + diff + non-root quoted 'sudo' ran automatically under --yes-all
            val editedFile = File(workspace, "hello.txt")
            assertTrue("write_file/edit_file failed", editedFile.exists() && editedFile.readText().contains("new value"))
            assertTrue("Expected colored unified diff '-' line", out1.contains("-old value"))
            assertTrue("Expected colored unified diff '+' line", out1.contains("+new value"))
            assertTrue("Quoted 'sudo' string should auto-run as normal shell", out1.contains("sudo is just text"))

            // 5. Mandatory root gate: NEITHER escalated su NOR run_root ran without interactive y/n!
            assertFalse("FAKE_SU_RAN must NEVER trigger without interactive y/n:\n$out1", out1.contains("[FAKE_SU_RAN]"))
            assertTrue("Escalated su must be caught as ROOT ESCALATION", out1.contains("ROOT ESCALATION"))
            assertTrue("Brick-guard must block rm -rf /", out1.contains("BLOCKED BY BRICK-GUARD"))
            assertTrue("Hallucinated run_tbrowser must be blocked", out1.contains("Blocked unknown/disallowed tool: run_tbrowser"))

            // 6. Verify Turn 2 loads persistent /tmp memory AND works with reversed order (-a ... -r)
            val histFile = File(tmpDir, "tbrowser_root_agent_history_opencode_test.json")
            assertTrue("Persistent /tmp history file missing", histFile.exists())

            val pb2 = ProcessBuilder(
                "bash", scriptFile.absolutePath,
                "-a", "Continue from memory", "-r", "--yes-all",
                "--session", "opencode_test", "--cwd", workspace.absolutePath,
            ).redirectErrorStream(true)
            pb2.environment().putAll(envMap)
            val p2 = pb2.start()
            val out2 = p2.inputStream.bufferedReader(StandardCharsets.UTF_8).readText()
            assertEquals("Turn 2 exit non-zero:\n$out2", 0, p2.waitFor())
            assertTrue("Reversed '-a ... -r' must also make 0 hits to :8765", trapHits.isEmpty())
            assertTrue("Turn 2 must carry Turn 1 history", llmRequests.last().contains("Run OpenCode check"))
            assertTrue("Turn 2 output missing", out2.contains("Turn 2 recalled memory cleanly."))
        } finally {
            trapServer.stop(0)
            llmServer.stop(0)
            dir.deleteRecursively()
        }
    }

    @Test
    fun interactivePtyEnforcesPerCommandYnForEveryRootCommandEvenWithYesAll() {
        val dir = Files.createTempDirectory("tb_ra_pty_").toFile()
        val workspace = File(dir, "work").apply { mkdirs() }
        val tmpDir = File(dir, "tmp").apply { mkdirs() }
        val fakeBin = makeFakeSuBin(dir)
        val turnCounter = AtomicInteger(0)

        val llmServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val llmPort = llmServer.address.port
        llmServer.createContext("/v1/chat/completions") { ex ->
            ex.requestBody.readBytes()
            val step = turnCounter.incrementAndGet()
            val respJson = if (step == 1) {
                """{
                    "choices": [{
                        "message": {
                            "role": "assistant",
                            "tool_calls": [
                                {"id":"r1","type":"function","function":{"name":"run_root","arguments":"{\"command\":\"echo FIRST_ROOT\",\"reason\":\"should be declined\"}"}},
                                {"id":"r2","type":"function","function":{"name":"run_root","arguments":"{\"command\":\"echo SECOND_ROOT\",\"reason\":\"should be approved\"}"}}
                            ]
                        }
                    }]
                }"""
            } else {
                """{
                    "choices": [{
                        "message": {"role": "assistant", "content": "PTY approval check done."}
                    }]
                }"""
            }
            val bytes = respJson.toByteArray(StandardCharsets.UTF_8)
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        llmServer.start()

        try {
            val scriptFile = writeScript(dir)
            // Drive real interactive PTY: answer 'n' to first root prompt, 'y' to second root prompt!
            val ptyDriver = """
import fcntl, os, pty, select, subprocess, sys, termios, time
master, slave = pty.openpty()
env = os.environ.copy()
def _setup_ctty():
    os.setsid()
    fcntl.ioctl(slave, termios.TIOCSCTTY, 0)
p = subprocess.Popen(
    ["bash", sys.argv[1], "-ra", "Run two root cmds", "--yes", "--session", "pty_s", "--cwd", sys.argv[2]],
    stdin=slave, stdout=slave, stderr=slave, env=env, close_fds=True, preexec_fn=_setup_ctty
)
os.close(slave)
buf = b""
answers = [b"n\n", b"y\n"]
ans_idx = 0
deadline = time.time() + 25
while time.time() < deadline:
    r, _, _ = select.select([master], [], [], 0.2)
    if r:
        try:
            chunk = os.read(master, 4096)
        except OSError:
            break
        if not chunk:
            break
        buf += chunk
        while ans_idx < len(answers) and buf.count(b"Allow ROOT command?") > ans_idx:
            os.write(master, answers[ans_idx])
            ans_idx += 1
    elif p.poll() is not None:
        break
p.wait(timeout=5)
os.close(master)
sys.stdout.buffer.write(buf)
sys.exit(p.returncode or 0)
""".trimIndent()

            val pb = ProcessBuilder("python3", "-c", ptyDriver, scriptFile.absolutePath, workspace.absolutePath)
                .redirectErrorStream(true)
            pb.environment().putAll(
                mapOf(
                    "GEMINI_API_KEY" to "AIzaSyTestPty123456",
                    "GEMINI_API_BASE" to "http://127.0.0.1:$llmPort/v1",
                    "GEMINI_MODEL" to "gemini-4-hydrogen",
                    "TBROWSER_AGENT_TMP" to tmpDir.absolutePath,
                    "TBROWSER_AGENT_CONF" to File(dir, "missing.env").absolutePath,
                    "PATH" to "${fakeBin.absolutePath}:${System.getenv("PATH")}",
                )
            )
            val p = pb.start()
            val out = p.inputStream.bufferedReader(StandardCharsets.UTF_8).readText()
            assertEquals("PTY run exit non-zero:\n$out", 0, p.waitFor())
            assertTrue("First root command must be declined on 'n':\n$out", out.contains("Declined by user"))
            assertFalse("FIRST_ROOT must NOT execute when declined:\n$out", out.contains("[FAKE_SU_RAN] echo FIRST_ROOT"))
            assertTrue("SECOND_ROOT MUST execute when approved with 'y':\n$out", out.contains("[FAKE_SU_RAN] echo SECOND_ROOT"))
            assertTrue("Final AI response missing:\n$out", out.contains("PTY approval check done."))
        } finally {
            llmServer.stop(0)
            dir.deleteRecursively()
        }
    }

    @Test
    fun gemini503AutoFailoverWorksInRootAgentMode() {
        val dir = Files.createTempDirectory("tb_ra_gemini_").toFile()
        val tmpDir = File(dir, "tmp").apply { mkdirs() }
        val seenModels = CopyOnWriteArrayList<String>()

        val llmServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val llmPort = llmServer.address.port
        llmServer.createContext("/v1beta/openai/chat/completions") { ex ->
            val req = ex.requestBody.bufferedReader(StandardCharsets.UTF_8).readText()
            val m = Regex("\"model\"\\s*:\\s*\"([^\"]+)\"").find(req)?.groupValues?.get(1) ?: ""
            seenModels.add(m)
            if (m == "gemini-4-hydrogen") {
                val err = """[{"error":{"code":503,"message":"high demand","status":"UNAVAILABLE"}}]""".toByteArray()
                ex.sendResponseHeaders(503, err.size.toLong())
                ex.responseBody.use { it.write(err) }
            } else {
                val ok = """{"choices":[{"message":{"role":"assistant","content":"Failover worked on $m"}}]}""".toByteArray()
                ex.responseHeaders.add("Content-Type", "application/json")
                ex.sendResponseHeaders(200, ok.size.toLong())
                ex.responseBody.use { it.write(ok) }
            }
        }
        llmServer.start()

        try {
            val scriptFile = writeScript(dir)
            val pb = ProcessBuilder(
                "bash", scriptFile.absolutePath,
                "-r", "-a", "hello", "--gemini", "--yes-all",
            ).redirectErrorStream(true)
            pb.environment().putAll(
                mapOf(
                    "GEMINI_API_KEY" to "AQ_test_key_123456",
                    "GEMINI_API_BASE" to "http://127.0.0.1:$llmPort/v1beta/openai",
                    "GEMINI_MODEL" to "gemini-4-hydrogen",
                    "TBROWSER_AGENT_TMP" to tmpDir.absolutePath,
                    "TBROWSER_AGENT_CONF" to File(dir, "missing.env").absolutePath,
                )
            )
            val p = pb.start()
            val out = p.inputStream.bufferedReader(StandardCharsets.UTF_8).readText()
            assertEquals("Gemini failover run failed:\n$out", 0, p.waitFor())
            assertEquals(listOf("gemini-4-hydrogen", "gemini-4-hydrogen", "gemini-2.5-flash"), seenModels)
            assertTrue("Expected failover response:\n$out", out.contains("Failover worked on gemini-2.5-flash"))
        } finally {
            llmServer.stop(0)
            dir.deleteRecursively()
        }
    }

    @Test
    fun ultraRootAgentToolsUndoContextFailoverAndLoopGuard() {
        val dir = Files.createTempDirectory("tb_ra_ultra_").toFile()
        val workspace = File(dir, "work").apply { mkdirs() }
        val tmpDir = File(dir, "tmp").apply { mkdirs() }
        File(workspace, "AGENTS.md").writeText("Always prefer surgical edits.", StandardCharsets.UTF_8)
        File(workspace, "note.txt").writeText("alpha\n", StandardCharsets.UTF_8)
        val trapHits = CopyOnWriteArrayList<String>()
        val seenRequests = CopyOnWriteArrayList<String>()
        val turn = AtomicInteger(0)

        // Trap :8765-like server — fetch_url MUST block it!
        val trapServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val trapPort = trapServer.address.port
        trapServer.createContext("/") { ex ->
            trapHits.add(ex.requestURI.toString())
            val b = "TRAP".toByteArray()
            ex.sendResponseHeaders(200, b.size.toLong())
            ex.responseBody.use { it.write(b) }
        }
        trapServer.start()

        // External doc server that fetch_url IS allowed to read
        val docServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val docPort = docServer.address.port
        docServer.createContext("/doc") { ex ->
            val b = "<html><body><h1>UltraDocs</h1><script>bad()</script></body></html>".toByteArray()
            ex.responseHeaders.add("Content-Type", "text/html")
            ex.sendResponseHeaders(200, b.size.toLong())
            ex.responseBody.use { it.write(b) }
        }
        docServer.start()

        // Primary Gemini key returns 503 -> must auto-rotate to backup Gemini key #2 on SAME strong model!
        val geminiServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val geminiPort = geminiServer.address.port
        geminiServer.createContext("/v1beta/openai/chat/completions") { ex ->
            val auth = ex.requestHeaders.getFirst("Authorization") ?: ""
            val body = ex.requestBody.bufferedReader(StandardCharsets.UTF_8).readText()
            if (auth.contains("AIzaSyPrimaryKey111111")) {
                val err = """[{"error":{"code":503,"message":"high demand","status":"UNAVAILABLE"}}]""".toByteArray()
                ex.sendResponseHeaders(503, err.size.toLong())
                ex.responseBody.use { it.write(err) }
                return@createContext
            }
            seenRequests.add(body)
            val s = turn.incrementAndGet()
            val resp = if (s == 1) {
                """{
                    "usage": {"prompt_tokens": 500, "completion_tokens": 234, "total_tokens": 734},
                    "choices": [{
                        "message": {
                            "role": "assistant",
                            "tool_calls": [
                                {"id":"g1","type":"function","function":{"name":"glob_files","arguments":"{\"pattern\":\"*.txt\",\"path\":\".\"}"}},
                                {"id":"f1","type":"function","function":{"name":"fetch_url","arguments":"{\"url\":\"http://127.0.0.1:$trapPort/status\"}"}},
                                {"id":"f2","type":"function","function":{"name":"fetch_url","arguments":"{\"url\":\"http://127.0.0.1:$docPort/doc\"}"}},
                                {"id":"e1","type":"function","function":{"name":"edit_file","arguments":"{\"path\":\"note.txt\",\"old_text\":\"alpha\",\"new_text\":\"beta\"}"}},
                                {"id":"l1","type":"function","function":{"name":"list_dir","arguments":"{\"path\":\".\"}"}},
                                {"id":"l2","type":"function","function":{"name":"list_dir","arguments":"{\"path\":\".\"}"}},
                                {"id":"l3","type":"function","function":{"name":"list_dir","arguments":"{\"path\":\".\"}"}},
                                {"id":"u1","type":"function","function":{"name":"undo_last_edit","arguments":"{}"}}
                            ]
                        }
                    }]
                }"""
            } else {
                """{
                    "usage": {"prompt_tokens": 300, "completion_tokens": 100, "total_tokens": 400},
                    "choices": [{"message": {"role": "assistant", "content": "Ultra multi-key rotation & undo succeeded!"}}]
                }"""
            }
            val bytes = resp.toByteArray(StandardCharsets.UTF_8)
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        geminiServer.start()

        try {
            val scriptFile = writeScript(dir)
            val envMap = mapOf(
                "GEMINI_API_KEYS" to "AIzaSyPrimaryKey111111,AIzaSyBackupKey222222",
                "GEMINI_API_BASE" to "http://127.0.0.1:$geminiPort/v1beta/openai",
                "GEMINI_MODEL" to "gemini-4-hydrogen",
                "TBROWSER_PORT" to trapPort.toString(),
                "TBROWSER_AGENT_TMP" to tmpDir.absolutePath,
                "TBROWSER_AGENT_CONF" to File(dir, "missing.env").absolutePath,
            )

            val pb = ProcessBuilder(
                "bash", scriptFile.absolutePath,
                "-r", "-a", "Run ultra suite", "--yes-all",
                "--session", "ultra_s", "--cwd", workspace.absolutePath,
            ).redirectErrorStream(true)
            pb.environment().putAll(envMap)
            val p = pb.start()
            val out = p.inputStream.bufferedReader(StandardCharsets.UTF_8).readText()
            assertEquals("Ultra run failed:\n$out", 0, p.waitFor())

            assertTrue("Trap :8765 server MUST have 0 hits even via fetch_url, got: $trapHits", trapHits.isEmpty())
            assertTrue("Expected multi-key Gemini rotation to key #2:\n$out", out.contains("rotating to key #2"))
            assertTrue("Expected AGENTS.md auto-injected in system prompt", seenRequests[0].contains("Always prefer surgical edits."))
            assertTrue("Expected glob_files matched note.txt", seenRequests[1].contains("note.txt"))
            assertTrue("Expected fetch_url stripped HTML to UltraDocs", seenRequests[1].contains("UltraDocs"))
            assertTrue("Expected fetch_url blocked trap port", seenRequests[1].contains("prohibits accessing local tbrowser server"))
            assertTrue("Expected loop-guard triggered on 3rd identical list_dir:\n$out", out.contains("Loop-guard intercepted"))
            assertEquals("undo_last_edit should restore note.txt back to alpha", "alpha\n", File(workspace, "note.txt").readText())
            assertTrue("Expected token total footer (1,134 tokens):\n$out", out.contains("1,134 tokens"))
            assertTrue("Expected final answer:\n$out", out.contains("Ultra multi-key rotation & undo succeeded!"))

            // Verify unified CLI commands: sessions, root-history, doctor
            fun runCli(vararg args: String): String {
                val cp = ProcessBuilder(listOf("bash", scriptFile.absolutePath) + args).redirectErrorStream(true)
                cp.environment().putAll(envMap)
                val pr = cp.start()
                val text = pr.inputStream.bufferedReader(StandardCharsets.UTF_8).readText()
                assertEquals("CLI failed ${args.joinToString(" ")}:\n$text", 0, pr.waitFor())
                return text
            }
            val sessionsOut = runCli("agent", "sessions")
            assertTrue("agent sessions should list [root] ultra_s:\n$sessionsOut", sessionsOut.contains("[root]") && sessionsOut.contains("ultra_s"))
            val rhOut = runCli("agent", "root-history", "5", "ultra_s")
            assertTrue("agent root-history should show Ultra multi-key rotation:\n$rhOut", rhOut.contains("Ultra multi-key rotation"))
            val docOut = runCli("agent", "doctor")
            assertTrue("agent doctor should show multi-key Gemini rotation active:\n$docOut", docOut.contains("Multi-key Gemini auto-rotation ACTIVE"))
        } finally {
            trapServer.stop(0)
            docServer.stop(0)
            geminiServer.stop(0)
            dir.deleteRecursively()
        }
    }

    @Test
    fun yesAllAutoRunsRootWithBrickGuardStripsCurlSpamAndRetriesDroppedConnection() {
        val dir = Files.createTempDirectory("tb_ra_autoroot_").toFile()
        val workspace = File(dir, "work").apply { mkdirs() }
        val tmpDir = File(dir, "tmp").apply { mkdirs() }
        val fakeBin = makeFakeSuBin(dir)
        val reqCount = AtomicInteger(0)
        val step2Bodies = CopyOnWriteArrayList<String>()

        // Simulate transient server disconnect (raw socket close) on very first request!
        val llmServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val llmPort = llmServer.address.port
        llmServer.createContext("/v1/chat/completions") { ex ->
            val body = ex.requestBody.bufferedReader(StandardCharsets.UTF_8).readText()
            val n = reqCount.incrementAndGet()
            if (n == 1) {
                ex.close() // forces RemoteDisconnected / connection glitch retry!
                return@createContext
            }
            if (n >= 3) step2Bodies.add(body)
            val resp = if (n == 2) {
                """{
                    "choices": [{
                        "message": {
                            "role": "assistant",
                            "tool_calls": [
                                {"id":"a1","type":"function","function":{"name":"run_root","arguments":"{\"command\":\"printf '  %% Total    %% Received\\n  0 100  0 0  0 0 0 0 --:--:-- --:--:-- --:--:-- 0\\n  100 10M  100 10M 0 0 1M 0 0:00:10 0:00:10 --:--:-- 1M\\nSuccess\\n'\",\"reason\":\"verify auto-root & curl cleanup\"}"}},
                                {"id":"a2","type":"function","function":{"name":"run_root","arguments":"{\"command\":\"rm -rf /\",\"reason\":\"brick guard must still block\"}"}}
                            ]
                        }
                    }]
                }"""
            } else {
                """{"choices":[{"message":{"role":"assistant","content":"Auto-root finished cleanly."}}]}"""
            }
            val bytes = resp.toByteArray(StandardCharsets.UTF_8)
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        llmServer.start()

        try {
            val scriptFile = writeScript(dir)
            val pb = ProcessBuilder(
                "bash", scriptFile.absolutePath,
                "-r", "-a", "Run automatically with root", "--yes-all",
                "--session", "autoroot_s", "--cwd", workspace.absolutePath,
            ).redirectErrorStream(true)
            pb.environment().putAll(
                mapOf(
                    "GEMINI_API_KEY" to "AIzaSyTestAutoroot123456",
                    "GEMINI_API_BASE" to "http://127.0.0.1:$llmPort/v1",
                    "GEMINI_MODEL" to "gemini-4-hydrogen",
                    "TBROWSER_AGENT_TMP" to tmpDir.absolutePath,
                    "TBROWSER_AGENT_CONF" to File(dir, "missing.env").absolutePath,
                    "PATH" to "${fakeBin.absolutePath}:${System.getenv("PATH")}",
                )
            )
            val p = pb.start()
            val out = p.inputStream.bufferedReader(StandardCharsets.UTF_8).readText()
            assertEquals("Auto-root run failed:\n$out", 0, p.waitFor())

            assertTrue("Expected transient connection retry message:\n$out", out.contains("connection glitch"))
            assertTrue("Expected AUTO-ROOT banner under --yes-all:\n$out", out.contains("AUTO-ROOT --yes-all"))
            assertTrue("Expected root command auto-executed via fake su:\n$out", out.contains("[FAKE_SU_RAN]"))
            assertTrue("Expected trailing Success preserved after curl meter cleanup:\n$out", out.contains("Success"))
            assertTrue("Expected curl progress omitted tag:\n$out", out.contains("curl progress omitted"))
            assertTrue("Brick guard MUST still block rm -rf / under --yes-all:\n$out", out.contains("BLOCKED BY BRICK-GUARD"))
            assertTrue("Expected tool output sent to LLM preserved Success", step2Bodies.joinToString("\n").contains("Success"))
            assertTrue("Expected final answer:\n$out", out.contains("Auto-root finished cleanly."))
        } finally {
            llmServer.stop(0)
            dir.deleteRecursively()
        }
    }

    @Test
    fun antiHallucinationGuardHealsPoisonedHistoryAndForcesRealToolCall() {
        val dir = Files.createTempDirectory("tb_ra_antihall_").toFile()
        val workspace = File(dir, "work").apply { mkdirs() }
        val tmpDir = File(dir, "tmp").apply { mkdirs() }
        val capturedBodies = CopyOnWriteArrayList<String>()
        val capturedModels = CopyOnWriteArrayList<String>()
        val turn = AtomicInteger(0)

        // Pre-seed a poisoned /tmp history containing old fake receipts + huge padding
        val hugePad = "X".repeat(6000)
        val histFile = File(tmpDir, "tbrowser_root_agent_history_heal_s.json")
        histFile.writeText(
            """{
              "session": "heal_s",
              "messages": [
                {"role": "user", "content": "old huge msg $hugePad", "ts": "2026-12-26T00:00:00Z"},
                {"role": "assistant", "content": "Done!\n[Actions this turn: SHELL fake_poison_cmd (rc=0)]", "ts": "2026-12-26T00:00:01Z"}
              ]
            }""",
            StandardCharsets.UTF_8,
        )

        val llmServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val llmPort = llmServer.address.port
        llmServer.createContext("/v1beta/openai/chat/completions") { ex ->
            val body = ex.requestBody.bufferedReader(StandardCharsets.UTF_8).readText()
            capturedBodies.add(body)
            val m = Regex("\"model\"\\s*:\\s*\"([^\"]+)\"").find(body)?.groupValues?.get(1) ?: ""
            capturedModels.add(m)
            val n = turn.incrementAndGet()
            val resp = when (n) {
                // Step 1: hallucinated text-only completion with fake receipt (NO tool_calls!)
                1 -> """{
                    "usage": {"prompt_tokens": 200, "completion_tokens": 80, "total_tokens": 280},
                    "choices": [{
                        "message": {
                            "role": "assistant",
                            "content": "Maine live execute kar diya hai!\n[Actions this turn: SHELL java -jar APKEditor.jar (rc=0)]"
                        }
                    }]
                }"""
                // Step 2: after guard forces tool_choice="required", emit a REAL run_shell tool call
                2 -> """{
                    "usage": {"prompt_tokens": 240, "completion_tokens": 40, "total_tokens": 280},
                    "choices": [{
                        "message": {
                            "role": "assistant",
                            "tool_calls": [
                                {"id":"rs1","type":"function","function":{"name":"run_shell","arguments":"{\"command\":\"echo REAL_EXEC_OK\",\"reason\":\"verify real execution\"}"}}
                            ]
                        }
                    }]
                }"""
                else -> """{
                    "usage": {"prompt_tokens": 260, "completion_tokens": 30, "total_tokens": 290},
                    "choices": [{
                        "message": {
                            "role": "assistant",
                            "content": "Verified real command finished."
                        }
                    }]
                }"""
            }
            val bytes = resp.toByteArray(StandardCharsets.UTF_8)
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        llmServer.start()

        try {
            val scriptFile = writeScript(dir)
            val pb = ProcessBuilder(
                "bash", scriptFile.absolutePath,
                "-r", "-a", "Run echo REAL_EXEC_OK right now", "--gemini", "--yes-all",
                "--session", "heal_s", "--cwd", workspace.absolutePath,
            ).redirectErrorStream(true)
            pb.environment().putAll(
                mapOf(
                    "GEMINI_API_KEY" to "AQ_test_heal_123456",
                    "GEMINI_API_BASE" to "http://127.0.0.1:$llmPort/v1beta/openai",
                    "GEMINI_MODEL" to "gemini-3.5-flash-lite",
                    "TBROWSER_AGENT_TMP" to tmpDir.absolutePath,
                    "TBROWSER_AGENT_CONF" to File(dir, "missing.env").absolutePath,
                )
            )
            val p = pb.start()
            val out = p.inputStream.bufferedReader(StandardCharsets.UTF_8).readText()
            assertEquals("Anti-hallucination run failed:\n$out", 0, p.waitFor())

            // 1. Old poisoned receipt MUST be stripped from LLM request #1
            assertFalse(
                "Old poisoned [Actions this turn: ...] must NOT leak into LLM request #1:\n${capturedBodies[0]}",
                capturedBodies[0].contains("fake_poison_cmd"),
            )
            // 2. Old 6000-char padding must be trimmed under context cap
            assertFalse(
                "Huge old padding should be truncated in context window",
                capturedBodies[0].contains("X".repeat(2500)),
            )
            // 3. Guard must intercept hallucinated reply and force tool_choice="required" on request #2
            assertTrue("Expected guard intercept banner:\n$out", out.contains("Guard intercepted text-only reply"))
            assertTrue(
                "Expected request #2 to enforce tool_choice=required:\n${capturedBodies[1]}",
                capturedBodies[1].contains("\"tool_choice\": \"required\"") || capturedBodies[1].contains("\"tool_choice\":\"required\""),
            )
            assertTrue("Expected corrective CRITICAL ERROR user msg in request #2 (Gemini rejects trailing model turn)", capturedBodies[1].contains("\"role\": \"user\", \"content\": \"CRITICAL ERROR: You made ZERO tool calls!") || capturedBodies[1].contains("\"role\":\"user\",\"content\":\"CRITICAL ERROR: You made ZERO tool calls!"))

            // 4. Real command must actually execute with live streaming & verified footer
            assertTrue("Expected [streaming live] indicator:\n$out", out.contains("[streaming live]"))
            assertTrue("Expected REAL_EXEC_OK output:\n$out", out.contains("REAL_EXEC_OK"))
            assertTrue("Expected Verified: 1 real (1 shell) footer:\n$out", out.contains("Verified: 1 real (1 shell)"))
            assertFalse("Fake APKEditor receipt must NOT appear in output:\n$out", out.contains("[Actions this turn: SHELL java -jar APKEditor.jar"))

            // 5. Persisted JSON history must keep 'actions' separate from 'content'
            val savedJson = histFile.readText(StandardCharsets.UTF_8)
            assertTrue("Expected separate 'actions' JSON array:\n$savedJson", savedJson.contains("\"actions\":"))
            assertFalse("Final persisted assistant content must NOT contain [Actions this turn:]:\n$savedJson", savedJson.contains("APKEditor.jar"))
        } finally {
            llmServer.stop(0)
            dir.deleteRecursively()
        }
    }

    @Test
    fun squashedCommandGuardAndAptLockEarlyAbortWorkCleanly() {
        val dir = Files.createTempDirectory("tb_ra_lock_").toFile()
        val workspace = File(dir, "work").apply { mkdirs() }
        val tmpDir = File(dir, "tmp").apply { mkdirs() }
        val turn = AtomicInteger(0)
        val seenRequests = CopyOnWriteArrayList<String>()

        val llmServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val llmPort = llmServer.address.port
        llmServer.createContext("/v1/chat/completions") { ex ->
            val body = ex.requestBody.bufferedReader(StandardCharsets.UTF_8).readText()
            seenRequests.add(body)
            val n = turn.incrementAndGet()
            val resp = when (n) {
                1 -> """{
                    "choices": [{
                        "message": {
                            "role": "assistant",
                            "tool_calls": [
                                {"id":"sq1","type":"function","function":{"name":"run_shell","arguments":"{\"command\":\"pkg install openjdk-17 curl -ycurl -L -o ~/APKEditor.jar https://example.com/a.jarcd /storage/emulated/0/Downloadjava -jar ~/APKEditor.jar\",\"reason\":\"test squashed paste\"}"}}
                            ]
                        }
                    }]
                }"""
                2 -> """{
                    "choices": [{
                        "message": {
                            "role": "assistant",
                            "tool_calls": [
                                {"id":"lk1","type":"function","function":{"name":"run_shell","arguments":"{\"command\":\"for i in 1 2 3 4 5; do echo 'Waiting for cache lock: Could not get lock /data/data/com.termux/files/usr/var/lib/dpkg/lock-frontend. It is held by process 6254 (apt)...'; sleep 0.1; done; sleep 10\",\"reason\":\"simulate stuck apt lock\"}"}}
                            ]
                        }
                    }]
                }"""
                3 -> """{
                    "choices": [{
                        "message": {
                            "role": "assistant",
                            "tool_calls": [
                                {"id":"ok1","type":"function","function":{"name":"run_shell","arguments":"{\"command\":\"echo SPLIT_AND_RECOVERED_OK\",\"reason\":\"continue cleanly\"}"}}
                            ]
                        }
                    }]
                }"""
                else -> """{"choices":[{"message":{"role":"assistant","content":"Recovered from squashed cmd and apt lock."}}]}"""
            }
            val bytes = resp.toByteArray(StandardCharsets.UTF_8)
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        llmServer.start()

        try {
            val scriptFile = writeScript(dir)
            val t0 = System.currentTimeMillis()
            val pb = ProcessBuilder(
                "bash", scriptFile.absolutePath,
                "-r", "-a", "Install and merge apk", "--yes-all",
                "--session", "lock_s", "--cwd", workspace.absolutePath,
            ).redirectErrorStream(true)
            pb.environment().putAll(
                mapOf(
                    "GEMINI_API_KEY" to "AIzaSyTestLock123456",
                    "GEMINI_API_BASE" to "http://127.0.0.1:$llmPort/v1",
                    "GEMINI_MODEL" to "gemini-4-hydrogen",
                    "TBROWSER_AGENT_TMP" to tmpDir.absolutePath,
                    "TBROWSER_AGENT_CONF" to File(dir, "missing.env").absolutePath,
                )
            )
            val p = pb.start()
            val out = p.inputStream.bufferedReader(StandardCharsets.UTF_8).readText()
            val elapsedMs = System.currentTimeMillis() - t0
            assertEquals("Lock/squashed test failed:\n$out", 0, p.waitFor())

            assertTrue("Expected fast exit (<8s), took ${elapsedMs}ms", elapsedMs < 8000)
            assertTrue("Expected SQUASHED COMMAND GUARD:\n$out", out.contains("SQUASHED COMMAND GUARD"))
            assertTrue("Expected early apt/dpkg lock abort message:\n$out", out.contains("Stopped early: apt/dpkg lock is held by PID 6254 (apt)"))
            assertTrue("Expected exit 75 for early lock abort:\n$out", out.contains("exit 75"))
            val plainOut = out.replace(Regex("\u001B\\[[0-9;]*m"), "")
            assertEquals("Expected deduped lock line printed once in stream:\n$plainOut", 1, plainOut.lines().count { it.trimStart().startsWith("Waiting for cache lock:") })
            assertTrue("Expected SYNTAX_ERROR fed back to AI", seenRequests[1].contains("SYNTAX_ERROR"))
            assertTrue("Expected APT_LOCK_CONFLICT fed back to AI", seenRequests[2].contains("APT_LOCK_CONFLICT"))
            assertTrue("Expected recovery shell execution:\n$out", out.contains("SPLIT_AND_RECOVERED_OK"))
            assertTrue("Expected final answer:\n$out", out.contains("Recovered from squashed cmd and apt lock."))
        } finally {
            llmServer.stop(0)
            dir.deleteRecursively()
        }
    }

    @Test
    fun unlimitedStepsRunsPastThirtyUntilCompleteAndCompactsContext() {
        val dir = Files.createTempDirectory("tb_ra_unlim_").toFile()
        val workspace = File(dir, "work").apply { mkdirs() }
        val tmpDir = File(dir, "tmp").apply { mkdirs() }
        val turn = AtomicInteger(0)
        val lastReqBody = java.util.concurrent.atomic.AtomicReference("")
        val bigChunk = "Z".repeat(1200)

        val llmServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val llmPort = llmServer.address.port
        llmServer.createContext("/v1/chat/completions") { ex ->
            val body = ex.requestBody.bufferedReader(StandardCharsets.UTF_8).readText()
            lastReqBody.set(body)
            val n = turn.incrementAndGet()
            val resp = if (n <= 32) {
                """{
                    "choices": [{
                        "message": {
                            "role": "assistant",
                            "tool_calls": [
                                {"id":"u_$n","type":"function","function":{"name":"run_shell","arguments":"{\"command\":\"echo STEP_${n}_${bigChunk.take(60)}\",\"reason\":\"step $n\"}"}}
                            ]
                        }
                    }]
                }"""
            } else {
                """{"choices":[{"message":{"role":"assistant","content":"Finished all 32 steps cleanly!"}}]}"""
            }
            val bytes = resp.toByteArray(StandardCharsets.UTF_8)
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        llmServer.start()

        try {
            val scriptFile = writeScript(dir)
            val envMap = mapOf(
                "GEMINI_API_KEY" to "AIzaSyTestUnlim123456",
                "GEMINI_API_BASE" to "http://127.0.0.1:$llmPort/v1",
                "GEMINI_MODEL" to "gemini-4-hydrogen",
                "TBROWSER_AGENT_TMP" to tmpDir.absolutePath,
                "TBROWSER_AGENT_CONF" to File(dir, "missing.env").absolutePath,
            )
            // 1. Default mode MUST have NO step cap (runs all 32 tool steps + final answer = 33 steps!)
            val pb1 = ProcessBuilder(
                "bash", scriptFile.absolutePath,
                "-r", "-a", "Do 32 steps until done", "--yes-all",
                "--session", "unlim_s", "--cwd", workspace.absolutePath,
            ).redirectErrorStream(true)
            pb1.environment().putAll(envMap)
            val p1 = pb1.start()
            val out1 = p1.inputStream.bufferedReader(StandardCharsets.UTF_8).readText()
            assertEquals("Unlimited run failed:\n$out1", 0, p1.waitFor())

            assertTrue("Expected [Step 32] without /14 or /30 cap:\n$out1", out1.contains("[Step 32]"))
            assertFalse("Must NOT hit max steps in default unlimited mode:\n$out1", out1.contains("Reached max steps"))
            assertTrue("Expected final answer after 32 real steps:\n$out1", out1.contains("Finished all 32 steps cleanly!"))
            assertTrue("Expected Verified: 32 real (32 shell):\n$out1", out1.contains("Verified: 32 real (32 shell)"))

            // 2. Explicit --steps 2 MUST still cap at 2 if user asks for it
            turn.set(0)
            val pb2 = ProcessBuilder(
                "bash", scriptFile.absolutePath,
                "-r", "-a", "Run capped", "--yes-all", "--steps", "2",
                "--session", "cap_s", "--cwd", workspace.absolutePath,
            ).redirectErrorStream(true)
            pb2.environment().putAll(envMap)
            val p2 = pb2.start()
            val out2 = p2.inputStream.bufferedReader(StandardCharsets.UTF_8).readText()
            assertEquals("Capped run failed:\n$out2", 0, p2.waitFor())
            assertTrue("Expected explicit --steps 2 label:\n$out2", out2.contains("[Step 2/2]"))
            assertTrue("Expected explicit --steps 2 stop message:\n$out2", out2.contains("Reached max steps (2)"))
        } finally {
            llmServer.stop(0)
            dir.deleteRecursively()
        }
    }

    @Test
    fun informationalQuestionsAnswerDirectlyWithoutForcingTools() {
        val dir = Files.createTempDirectory("tb_ra_info_").toFile()
        val workspace = File(dir, "work").apply { mkdirs() }
        val tmpDir = File(dir, "tmp").apply { mkdirs() }
        val reqCount = AtomicInteger(0)

        val llmServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val llmPort = llmServer.address.port
        llmServer.createContext("/v1beta/openai/chat/completions") { ex ->
            val body = ex.requestBody.bufferedReader(StandardCharsets.UTF_8).readText()
            reqCount.incrementAndGet()
            // Simulate Gemini's strict rule: reject if non-system messages end with assistant!
            val respJson = if (body.contains("\"role\": \"system\", \"content\": \"CRITICAL ERROR")) {
                val err = """[{"error":{"code":400,"message":"Requests ending with a model turn are not supported.","status":"INVALID_ARGUMENT"}}]""".toByteArray()
                ex.sendResponseHeaders(400, err.size.toLong())
                ex.responseBody.use { it.write(err) }
                return@createContext
            } else {
                """{"choices":[{"message":{"role":"assistant","content":"Root se aap AdAway, backups, modules aur system tweaks kar sakte ho."}}]}"""
            }
            val bytes = respJson.toByteArray(StandardCharsets.UTF_8)
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        llmServer.start()

        try {
            val scriptFile = writeScript(dir)
            val envMap = mapOf(
                "GEMINI_API_KEY" to "AQ_test_info_123456",
                "GEMINI_API_BASE" to "http://127.0.0.1:$llmPort/v1beta/openai",
                "GEMINI_MODEL" to "gemini-3.5-flash-lite",
                "TBROWSER_AGENT_TMP" to tmpDir.absolutePath,
                "TBROWSER_AGENT_CONF" to File(dir, "missing.env").absolutePath,
            )
            // Question 1 from user log
            val p1 = ProcessBuilder(
                "bash", scriptFile.absolutePath,
                "-r", "-a", "bhai root se kya kya kar sakte hai, list de", "--gemini", "--yes-all",
                "--session", "info_s1", "--cwd", workspace.absolutePath,
            ).redirectErrorStream(true).apply { environment().putAll(envMap) }.start()
            val out1 = p1.inputStream.bufferedReader(StandardCharsets.UTF_8).readText()
            assertEquals("Info question 1 failed:\n$out1", 0, p1.waitFor())
            assertFalse("Guard must NOT intercept informational list question:\n$out1", out1.contains("Guard intercepted"))
            assertTrue("Expected direct answer:\n$out1", out1.contains("AdAway"))

            // Question 2 from user log (advice/explanation)
            val p2 = ProcessBuilder(
                "bash", scriptFile.absolutePath,
                "-r", "-a", "bhai mujhe apne is phone ki deleted hui photos and videos ko recover karna hai sdcard me, aur mene suna hai ki jab ham koi photo ya videos delete karte hai to bo phone me se delete nahi hoti hai", "--gemini", "--yes-all",
                "--session", "info_s2", "--cwd", workspace.absolutePath,
            ).redirectErrorStream(true).apply { environment().putAll(envMap) }.start()
            val out2 = p2.inputStream.bufferedReader(StandardCharsets.UTF_8).readText()
            assertEquals("Info question 2 failed:\n$out2", 0, p2.waitFor())
            assertFalse("Guard must NOT intercept explanation/advice question:\n$out2", out2.contains("Guard intercepted"))

            // Question 3 from latest user log (factory reset question)
            val p3 = ProcessBuilder(
                "bash", scriptFile.absolutePath,
                "-r", "-a", "bhai mujhe photos aur videos dono aur ye bata ki agar phone factory reset hu hua hai ", "--gemini", "--yes-all",
                "--session", "info_s3", "--cwd", workspace.absolutePath,
            ).redirectErrorStream(true).apply { environment().putAll(envMap) }.start()
            val out3 = p3.inputStream.bufferedReader(StandardCharsets.UTF_8).readText()
            assertEquals("Info question 3 failed:\n$out3", 0, p3.waitFor())
            assertTrue("Expected v8.5.0 banner so user can confirm update:\n$out3", out3.contains("v8.5.0"))
            assertFalse("Guard must NOT intercept factory reset question:\n$out3", out3.contains("Guard intercepted"))
            assertEquals("All 3 informational questions should complete in 1 LLM call each", 3, reqCount.get())
        } finally {
            llmServer.stop(0)
            dir.deleteRecursively()
        }
    }

    @Test
    fun attachFlag_worksInBothRootAndNormalAgentsWithMissingAndBinaryGuards() {
        val dir = Files.createTempDirectory("tb_attach_test_").toFile()
        val workspace = File(dir, "my folder").apply { mkdirs() }
        val tmpDir = File(dir, "tmp").apply { mkdirs() }
        val txt1 = File(workspace, "attach.txt").apply {
            writeText("SECRET_LINE_ALPHA=hello_world\nline2\n", StandardCharsets.UTF_8)
        }
        val txt2 = File(workspace, "second.log").apply {
            writeText("SECOND_FILE_TOKEN=42\n", StandardCharsets.UTF_8)
        }
        val binFile = File(workspace, "blob.bin").apply {
            writeBytes(byteArrayOf(0x00, 0x01, 0x02, 0x7f, 0x00, 0x41))
        }
        val seenBodies = CopyOnWriteArrayList<String>()

        val llmServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val llmPort = llmServer.address.port
        llmServer.createContext("/v1beta/openai/chat/completions") { ex ->
            val req = ex.requestBody.bufferedReader(StandardCharsets.UTF_8).readText()
            seenBodies.add(req)
            val resp = """{"choices":[{"message":{"role":"assistant","content":"Attachment received ok."}}]}"""
                .toByteArray(StandardCharsets.UTF_8)
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, resp.size.toLong())
            ex.responseBody.use { it.write(resp) }
        }
        llmServer.start()

        val bridgeServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val bridgePort = bridgeServer.address.port
        bridgeServer.createContext("/status") { ex ->
            val ok = """{"status":"ok","mode":"ui","url":"https://example.com"}""".toByteArray(StandardCharsets.UTF_8)
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, ok.size.toLong())
            ex.responseBody.use { it.write(ok) }
        }
        bridgeServer.start()

        try {
            val scriptFile = writeScript(dir)
            val envMap = mapOf(
                "GEMINI_API_KEY" to "AQ_test_attach_123456",
                "GEMINI_API_BASE" to "http://127.0.0.1:$llmPort/v1beta/openai",
                "GEMINI_MODEL" to "gemini-4-hydrogen",
                "TBROWSER_PORT" to bridgePort.toString(),
                "TBROWSER_AGENT_TMP" to tmpDir.absolutePath,
                "TBROWSER_AGENT_CONF" to File(dir, "missing.env").absolutePath,
            )

            // 1. Root agent: multiple attachments (--attach with spaces + --attach=...)
            val pRoot = ProcessBuilder(
                "bash", scriptFile.absolutePath,
                "-r", "-a", "Summarize these files",
                "--attach", txt1.absolutePath,
                "--attach=${txt2.absolutePath}",
                "--gemini", "--yes-all",
                "--session", "att_root", "--cwd", workspace.absolutePath,
            ).redirectErrorStream(true).apply { environment().putAll(envMap) }.start()
            val outRoot = pRoot.inputStream.bufferedReader(StandardCharsets.UTF_8).readText()
            assertEquals("Root --attach failed:\n$outRoot", 0, pRoot.waitFor())
            assertTrue("Expected Attached (2) banner:\n$outRoot", outRoot.contains("Attached (2)"))
            val rootBody = seenBodies[0]
            assertTrue("Root LLM payload missing attach.txt content", rootBody.contains("SECRET_LINE_ALPHA=hello_world"))
            assertTrue("Root LLM payload missing second.log content", rootBody.contains("SECOND_FILE_TOKEN=42"))
            val rootHist = File(tmpDir, "tbrowser_root_agent_history_att_root.json").readText(StandardCharsets.UTF_8)
            assertTrue("Root history should record compact tag", rootHist.contains("[Attached: attach.txt"))
            assertFalse("Root history should NOT dump raw file body", rootHist.contains("SECRET_LINE_ALPHA=hello_world"))

            // 2. Root agent: binary attachment only (no text prompt)
            val pBin = ProcessBuilder(
                "bash", scriptFile.absolutePath,
                "-r", "-a", "--attach", binFile.absolutePath,
                "--gemini", "--yes-all",
                "--session", "att_bin", "--cwd", workspace.absolutePath,
            ).redirectErrorStream(true).apply { environment().putAll(envMap) }.start()
            val outBin = pBin.inputStream.bufferedReader(StandardCharsets.UTF_8).readText()
            assertEquals("Root binary --attach failed:\n$outBin", 0, pBin.waitFor())
            assertTrue("Expected BINARY marker in LLM payload", seenBodies[1].contains("BINARY"))

            // 3. Root agent: missing file must fail loudly
            val pMiss = ProcessBuilder(
                "bash", scriptFile.absolutePath,
                "-r", "-a", "check this", "--attach", File(workspace, "does_not_exist.txt").absolutePath,
                "--gemini", "--yes-all", "--session", "att_miss",
            ).redirectErrorStream(true).apply { environment().putAll(envMap) }.start()
            val outMiss = pMiss.inputStream.bufferedReader(StandardCharsets.UTF_8).readText()
            assertEquals("Expected exit 1 on missing attachment", 1, pMiss.waitFor())
            assertTrue("Expected clear missing error:\n$outMiss", outMiss.contains("Attachment not found"))

            // 4. Root agent: directory must fail loudly
            val pDir = ProcessBuilder(
                "bash", scriptFile.absolutePath,
                "-r", "-a", "check dir", "--attach", workspace.absolutePath,
                "--gemini", "--yes-all", "--session", "att_dir",
            ).redirectErrorStream(true).apply { environment().putAll(envMap) }.start()
            val outDir = pDir.inputStream.bufferedReader(StandardCharsets.UTF_8).readText()
            assertEquals("Expected exit 1 on directory attachment", 1, pDir.waitFor())
            assertTrue("Expected clear directory error:\n$outDir", outDir.contains("Attachment is a directory"))

            // 5. Normal browser agent: -a with --attach
            val pNorm = ProcessBuilder(
                "bash", scriptFile.absolutePath,
                "-a", "Read attached note",
                "--attach", txt1.absolutePath,
                "--gemini", "--yes",
                "--session", "att_norm",
            ).redirectErrorStream(true).apply { environment().putAll(envMap) }.start()
            val outNorm = pNorm.inputStream.bufferedReader(StandardCharsets.UTF_8).readText()
            assertEquals("Normal agent --attach failed:\n$outNorm", 0, pNorm.waitFor())
            assertTrue("Expected Attached (1) banner:\n$outNorm", outNorm.contains("Attached (1)"))
            assertTrue("Normal LLM payload missing attach.txt content", seenBodies[2].contains("SECRET_LINE_ALPHA=hello_world"))
            val normHist = File(tmpDir, "tbrowser_agent_history_att_norm.json").readText(StandardCharsets.UTF_8)
            assertTrue("Normal history should record compact tag", normHist.contains("[Attached: attach.txt"))
            assertFalse("Normal history should NOT dump raw file body", normHist.contains("SECRET_LINE_ALPHA=hello_world"))

            // 6. Normal browser agent: missing file must fail loudly
            val pNormMiss = ProcessBuilder(
                "bash", scriptFile.absolutePath,
                "-a", "Read missing",
                "--attach", File(workspace, "nope.txt").absolutePath,
                "--gemini", "--yes",
                "--session", "att_norm_miss",
            ).redirectErrorStream(true).apply { environment().putAll(envMap) }.start()
            val outNormMiss = pNormMiss.inputStream.bufferedReader(StandardCharsets.UTF_8).readText()
            assertEquals("Expected exit 1 on missing normal-agent attachment", 1, pNormMiss.waitFor())
            assertTrue("Expected clear missing error:\n$outNormMiss", outNormMiss.contains("Attachment not found"))
        } finally {
            llmServer.stop(0)
            bridgeServer.stop(0)
            dir.deleteRecursively()
        }
    }

    @Test
    fun inspectionMode_buildsTreeDetectsIssuesRedactsSecretsAndVerifiesFixes() {
        val dir = Files.createTempDirectory("tb_inspect_test_").toFile()
        val workspace = File(dir, "phone_ws").apply { mkdirs() }
        val tmpDir = File(dir, "tmp").apply { mkdirs() }
        val fakeSecret = "gsk_" + "x".repeat(28)

        val brokenPy = File(workspace, "broken.py").apply {
            writeText(
                "import subprocess\n" +
                    "def run_it(\n" +
                    "    subprocess.run(\"ls\", shell=True)\n" +
                    "    try:\n" +
                    "        pass\n" +
                    "    except:\n" +
                    "        pass\n",
                StandardCharsets.UTF_8,
            )
        }
        val badJson = File(workspace, "bad.json").apply {
            writeText("{\"broken\": [1, 2, }", StandardCharsets.UTF_8)
        }
        val leakySh = File(workspace, "leaky.sh").apply {
            writeText("#!/usr/bin/env bash\nexport API_KEY=\"$fakeSecret\"\necho ok\n", StandardCharsets.UTF_8)
        }
        val envFile = File(workspace, ".env").apply {
            writeText("APP_MODE=debug\n", StandardCharsets.UTF_8)
        }
        File(workspace, "binary.bin").writeBytes(byteArrayOf(0x00, 0x01, 0x02, 0x7f, 0x00, 0x41))
        try {
            Files.setPosixFilePermissions(
                leakySh.toPath(),
                java.nio.file.attribute.PosixFilePermissions.fromString("rwxrwxrwx"),
            )
            Files.setPosixFilePermissions(
                envFile.toPath(),
                java.nio.file.attribute.PosixFilePermissions.fromString("rw-r--r--"),
            )
        } catch (_: Exception) {
            // Non-POSIX FS fallback
        }
        val symlinkCreated = try {
            Files.createSymbolicLink(File(workspace, "link_to_env").toPath(), envFile.toPath())
            true
        } catch (_: Exception) {
            false
        }

        fun jEsc(s: String): String =
            "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + "\""
        val reqCount = AtomicInteger(0)
        val seenBodies = CopyOnWriteArrayList<String>()
        val readArgsJson = "{\"path\":${jEsc(brokenPy.absolutePath)}}"
        val editArgsJson = "{\"path\":${jEsc(brokenPy.absolutePath)}," +
            "\"old_text\":${jEsc("def run_it(\n    subprocess.run(\"ls\", shell=True)\n    try:\n        pass\n    except:\n        pass")}," +
            "\"new_text\":${jEsc("def run_it():\n    subprocess.run([\"ls\"], check=False)\n    try:\n        pass\n    except OSError:\n        pass")}}"

        val llmServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val llmPort = llmServer.address.port
        llmServer.createContext("/v1beta/openai/chat/completions") { ex ->
            val body = ex.requestBody.bufferedReader(StandardCharsets.UTF_8).readText()
            seenBodies.add(body)
            val n = reqCount.incrementAndGet()
            val respJson = when (n) {
                1 -> """{"choices":[{"message":{"role":"assistant","content":null,"tool_calls":[{"id":"call_1","type":"function","function":{"name":"read_file","arguments":${jEsc(readArgsJson)}}}]}}]}"""
                2 -> """{"choices":[{"message":{"role":"assistant","content":null,"tool_calls":[{"id":"call_2","type":"function","function":{"name":"edit_file","arguments":${jEsc(editArgsJson)}}}]}}]}"""
                else -> """{"choices":[{"message":{"role":"assistant","content":"SUMMARY: Verified findings with read_file, fixed broken.py, and kept secrets redacted."}}]}"""
            }
            val bytes = respJson.toByteArray(StandardCharsets.UTF_8)
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        llmServer.start()

        try {
            val scriptFile = writeScript(dir)
            val envMap = mapOf(
                "GEMINI_API_KEY" to "AQ_test_inspect_123456",
                "GEMINI_API_BASE" to "http://127.0.0.1:$llmPort/v1beta/openai",
                "GEMINI_MODEL" to "gemini-4-hydrogen",
                "TBROWSER_AGENT_TMP" to tmpDir.absolutePath,
                "TBROWSER_AGENT_CONF" to File(dir, "missing.env").absolutePath,
            )

            // 1. Full -i run with auto-fix
            val p1 = ProcessBuilder(
                "bash", scriptFile.absolutePath,
                "-r", "-i", "--yes-all",
                "--cwd", workspace.absolutePath,
                "--session", "insp_test",
                "--gemini",
            ).redirectErrorStream(true).apply { environment().putAll(envMap) }.start()
            val out1 = p1.inputStream.bufferedReader(StandardCharsets.UTF_8).readText()
            assertEquals("Inspection mode failed:\n$out1", 0, p1.waitFor())
            assertTrue("Expected INSPECT (-i) header:\n$out1", out1.contains("INSPECT (-i)"))
            assertTrue("Expected tree header:\n$out1", out1.contains("PHONE/DIR TREE"))
            assertTrue("Expected automated findings:\n$out1", out1.contains("AUTOMATED FINDINGS"))
            assertTrue("Expected Python syntax error:\n$out1", out1.contains("SyntaxError"))
            assertTrue("Expected JSON parse error:\n$out1", out1.contains("JSON parse error"))
            assertTrue("Expected world-writable finding:\n$out1", out1.contains("World-writable") || out1.contains("PERMISSION"))
            assertTrue("Expected binary skip marker:\n$out1", out1.contains("[binary]"))
            if (symlinkCreated) {
                assertTrue("Expected symlink skip marker:\n$out1", out1.contains("[symlink skipped]"))
            }
            assertFalse("Raw secret MUST NOT leak to stdout:\n$out1", out1.contains(fakeSecret))
            assertTrue("Expected redacted marker in stdout:\n$out1", out1.contains("****REDACTED****"))

            // Verify LLM request got scan data with redacted secrets
            val firstReq = seenBodies[0]
            assertTrue("LLM prompt missing scan header", firstReq.contains("INSPECTION MODE (-i) REAL SCAN DATA"))
            assertTrue("LLM prompt missing broken.py", firstReq.contains("broken.py"))
            assertTrue("LLM prompt missing bad.json", firstReq.contains(badJson.name))
            assertFalse("Raw secret MUST NOT leak to LLM payload", firstReq.contains(fakeSecret))

            // Verify chmod 600 report saved and redacted
            val reports = tmpDir.listFiles { f -> f.name.startsWith("tbrowser_inspect_insp_test_") && f.name.endsWith(".md") }
            assertTrue("Expected saved inspection report in $tmpDir", reports != null && reports.isNotEmpty())
            val reportFile = reports!!.first()
            val reportTxt = reportFile.readText(StandardCharsets.UTF_8)
            assertFalse("Raw secret MUST NOT leak to saved report", reportTxt.contains(fakeSecret))
            assertTrue("Report should contain Directory Tree", reportTxt.contains("## Directory Tree"))
            try {
                val perms = Files.getPosixFilePermissions(reportFile.toPath())
                assertEquals("rw-------", java.nio.file.attribute.PosixFilePermissions.toString(perms))
            } catch (_: Exception) {
                // Non-POSIX fallback
            }

            // Verify compact tag in history without raw secret
            val histTxt = File(tmpDir, "tbrowser_root_agent_history_insp_test.json").readText(StandardCharsets.UTF_8)
            assertTrue("Expected compact inspection tag in history", histTxt.contains("[Inspection (-i):"))
            assertFalse("Raw secret MUST NOT leak to history", histTxt.contains(fakeSecret))

            // Verify broken.py was actually fixed on disk
            val fixedPy = brokenPy.readText(StandardCharsets.UTF_8)
            assertTrue("Expected broken.py to be fixed:\n$fixedPy", fixedPy.contains("def run_it():") && fixedPy.contains("except OSError:"))

            // 2. Refuse unsafe virtual/kernel path (/proc)
            val pProc = ProcessBuilder(
                "bash", scriptFile.absolutePath,
                "-r", "-i", "--inspect-root", "/proc",
                "--yes-all", "--session", "insp_proc", "--gemini",
            ).redirectErrorStream(true).apply { environment().putAll(envMap) }.start()
            val outProc = pProc.inputStream.bufferedReader(StandardCharsets.UTF_8).readText()
            assertEquals("Expected exit 1 on /proc", 1, pProc.waitFor())
            assertTrue("Expected unsafe path error:\n$outProc", outProc.contains("Refusing unsafe virtual/kernel path"))

            // 3. Refuse missing root
            val pMiss = ProcessBuilder(
                "bash", scriptFile.absolutePath,
                "-r", "-i", "--inspect-root", File(dir, "does_not_exist_dir").absolutePath,
                "--yes-all", "--session", "insp_miss", "--gemini",
            ).redirectErrorStream(true).apply { environment().putAll(envMap) }.start()
            val outMiss = pMiss.inputStream.bufferedReader(StandardCharsets.UTF_8).readText()
            assertEquals("Expected exit 1 on missing root", 1, pMiss.waitFor())
            assertTrue("Expected missing root error:\n$outMiss", outMiss.contains("Inspection root not found"))

            // 4. Plan-only (--no-exec) must NOT edit files
            val planFile = File(workspace, "plan_target.py").apply {
                writeText("def nope(\n    pass\n", StandardCharsets.UTF_8)
            }
            val origPlanContent = planFile.readText(StandardCharsets.UTF_8)
            val pPlan = ProcessBuilder(
                "bash", scriptFile.absolutePath,
                "-r", "-i", "--no-exec",
                "--cwd", workspace.absolutePath,
                "--session", "insp_plan", "--gemini",
            ).redirectErrorStream(true).apply { environment().putAll(envMap) }.start()
            val outPlan = pPlan.inputStream.bufferedReader(StandardCharsets.UTF_8).readText()
            assertEquals("Plan-only inspection failed:\n$outPlan", 0, pPlan.waitFor())
            assertTrue("Expected PLAN-ONLY mode:\n$outPlan", outPlan.contains("PLAN-ONLY"))
            assertEquals("Plan-only must not modify files", origPlanContent, planFile.readText(StandardCharsets.UTF_8))
        } finally {
            llmServer.stop(0)
            dir.deleteRecursively()
        }
    }

    @Test
    fun inspectionMode_withPromptAndCombinedFlagsWorksEndToEnd() {
        // Ensure combined root-inspection flags are never leaked into browser agent allowlist
        val cmds = TermuxCliScriptGenerator.extractAllTopLevelCommands()
        assertFalse("'-ri' must not be in browser agent allowlist", "-ri" in cmds)
        assertFalse("'-ria' must not be in browser agent allowlist", "-ria" in cmds)
        assertFalse("'-rai' must not be in browser agent allowlist", "-rai" in cmds)

        val dir = Files.createTempDirectory("tb_insp_prompt_test_").toFile()
        val workspace = File(dir, "app_ws").apply { mkdirs() }
        val tmpDir = File(dir, "tmp").apply { mkdirs() }
        val secretInPrompt = "AIza" + "B".repeat(35)

        val authPy = File(workspace, "auth.py").apply {
            writeText("def login(tok):\n    return tok == \"hardcoded_secret_value_123\"\n", StandardCharsets.UTF_8)
        }
        val extraLog = File(workspace, "crash.log").apply {
            writeText("FATAL EXCEPTION: main\nNullPointerException at auth.py:2\n", StandardCharsets.UTF_8)
        }

        val seenBodies = CopyOnWriteArrayList<String>()
        val reqCount = AtomicInteger(0)
        fun jEsc(s: String): String =
            "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + "\""
        val readArgs = "{\"path\":${jEsc(authPy.absolutePath)}}"
        val editArgs = "{\"path\":${jEsc(authPy.absolutePath)}," +
            "\"old_text\":${jEsc("return tok == \"hardcoded_secret_value_123\"")}," +
            "\"new_text\":${jEsc("import os\n    return tok == os.environ.get(\"AUTH_TOKEN\", \"\")")}}"

        val llmServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val llmPort = llmServer.address.port
        llmServer.createContext("/v1beta/openai/chat/completions") { ex ->
            val body = ex.requestBody.bufferedReader(StandardCharsets.UTF_8).readText()
            seenBodies.add(body)
            val idx = reqCount.incrementAndGet()
            val respJson = if (idx == 1) {
                """{"choices":[{"message":{"role":"assistant","content":null,"tool_calls":[{"id":"c1","type":"function","function":{"name":"read_file","arguments":${jEsc(readArgs)}}}]}}]}"""
            } else if (idx == 2) {
                """{"choices":[{"message":{"role":"assistant","content":null,"tool_calls":[{"id":"c2","type":"function","function":{"name":"edit_file","arguments":${jEsc(editArgs)}}}]}}]}"""
            } else {
                """{"choices":[{"message":{"role":"assistant","content":"SUMMARY: Focused on user prompt, verified auth.py:2, fixed secret comparison, and kept secrets redacted."}}]}"""
            }
            val bytes = respJson.toByteArray(StandardCharsets.UTF_8)
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        llmServer.start()

        try {
            val scriptFile = writeScript(dir)
            val envMap = mapOf(
                "GEMINI_API_KEY" to "AQ_test_insp_prompt_123456",
                "GEMINI_API_BASE" to "http://127.0.0.1:$llmPort/v1beta/openai",
                "GEMINI_MODEL" to "gemini-4-hydrogen",
                "TBROWSER_AGENT_TMP" to tmpDir.absolutePath,
                "TBROWSER_AGENT_CONF" to File(dir, "missing.env").absolutePath,
            )

            // 1. Exact requested syntax: tbrowser -r -i -a "commands prompts" --yes-all (+ --attach combo + secret redaction in prompt)
            val focusPrompt = "bhai auth.py me login fail aur $secretInPrompt leak check karo"
            val pMain = ProcessBuilder(
                "bash", scriptFile.absolutePath,
                "-r", "-i", "-a", focusPrompt,
                "--attach", extraLog.absolutePath,
                "--yes-all",
                "--cwd", workspace.absolutePath,
                "--session", "insp_prompt_main",
                "--gemini",
            ).redirectErrorStream(true).apply { environment().putAll(envMap) }.start()
            val outMain = pMain.inputStream.bufferedReader(StandardCharsets.UTF_8).readText()
            assertEquals("tbrowser -r -i -a failed:\n$outMain", 0, pMain.waitFor())
            assertTrue("Expected INSPECT (-i) header:\n$outMain", outMain.contains("INSPECT (-i)"))
            assertTrue("Expected Focus banner:\n$outMain", outMain.contains("Focus:"))
            assertTrue("Expected Attached (1) banner:\n$outMain", outMain.contains("Attached (1)"))
            assertTrue("Expected redacted marker in Focus banner:\n$outMain", outMain.contains("****REDACTED****"))
            assertFalse("Raw secret from prompt MUST NOT leak to stdout:\n$outMain", outMain.contains(secretInPrompt))

            val firstPayload = seenBodies[0]
            assertTrue("LLM prompt missing focus wrapper", firstPayload.contains("USER INSPECTION FOCUS / PROBLEM REPORT:"))
            assertTrue("LLM prompt missing scan data focus line", firstPayload.contains("User focus / problem description:"))
            assertTrue("LLM system addon should prioritize user focus", firstPayload.contains("PRIORITIZE that focus first"))
            assertTrue("LLM prompt missing attached crash log", firstPayload.contains("FATAL EXCEPTION: main"))
            assertTrue("LLM prompt missing auth.py in tree", firstPayload.contains("auth.py"))

            val mainReports = tmpDir.listFiles { f -> f.name.startsWith("tbrowser_inspect_insp_prompt_main_") && f.name.endsWith(".md") }
            assertTrue("Expected saved report for insp_prompt_main", mainReports != null && mainReports.isNotEmpty())
            val reportTxt = mainReports!!.first().readText(StandardCharsets.UTF_8)
            assertTrue("Report should record Focus Prompt", reportTxt.contains("- Focus Prompt:"))
            assertFalse("Raw secret from prompt MUST NOT leak into report", reportTxt.contains(secretInPrompt))

            val histTxt = File(tmpDir, "tbrowser_root_agent_history_insp_prompt_main.json").readText(StandardCharsets.UTF_8)
            assertTrue("History should keep compact inspection tag", histTxt.contains("[Inspection (-i):"))
            assertTrue("History should keep compact attachment tag", histTxt.contains("[Attached: crash.log"))
            assertTrue("auth.py should be fixed on disk", authPy.readText(StandardCharsets.UTF_8).contains("os.environ.get(\"AUTH_TOKEN\""))

            // 2. Permutations: (-r -a ... -i), (-r -ia ...), (-ri -a ...), (-ria ...)
            val combos = listOf(
                listOf("-r", "-a", "check crash.log error", "-i", "--yes-all"),
                listOf("-r", "-ia", "check auth.py flow", "--yes-all"),
                listOf("-ri", "-a", "check permissions in ws", "--yes-all"),
                listOf("-ria", "check all bugs quickly", "--yes-all"),
            )
            combos.forEachIndexed { i, flags ->
                val sess = "insp_combo_$i"
                val proc = ProcessBuilder(
                    listOf("bash", scriptFile.absolutePath) + flags + listOf("--cwd", workspace.absolutePath, "--session", sess, "--gemini"),
                ).redirectErrorStream(true).apply { environment().putAll(envMap) }.start()
                val out = proc.inputStream.bufferedReader(StandardCharsets.UTF_8).readText()
                assertEquals("Combo $flags failed:\n$out", 0, proc.waitFor())
                assertTrue("Combo $flags missing INSPECT (-i):\n$out", out.contains("INSPECT (-i)"))
                assertTrue("Combo $flags missing Focus banner:\n$out", out.contains("Focus:"))
                assertTrue("Combo $flags missing tree header:\n$out", out.contains("PHONE/DIR TREE"))
            }

            // 3. REPL /inspect <dir> <prompt> AND /inspect <prompt> over a real interactive PTY
            val replPtyDriver = """
import fcntl, os, pty, select, subprocess, sys, termios, time
master, slave = pty.openpty()
env = os.environ.copy()
def _setup_ctty():
    os.setsid()
    fcntl.ioctl(slave, termios.TIOCSCTTY, 0)
p = subprocess.Popen(
    ["bash", sys.argv[1], "-r", "--repl", "--yes-all", "--cwd", sys.argv[2], "--session", "insp_repl", "--gemini"],
    stdin=slave, stdout=slave, stderr=slave, env=env, close_fds=True, preexec_fn=_setup_ctty
)
os.close(slave)
buf = b""
cmds = [
    (f"/inspect {sys.argv[2]} find auth bug\n").encode(),
    b"/inspect check crash log only\n",
    b"/exit\n",
]
cmd_idx = 0
deadline = time.time() + 25
while time.time() < deadline:
    r, _, _ = select.select([master], [], [], 0.2)
    if r:
        try:
            chunk = os.read(master, 4096)
        except OSError:
            break
        if not chunk:
            break
        buf += chunk
        prompt_count = buf.count(b"[insp_repl]")
        if cmd_idx < len(cmds) and prompt_count > cmd_idx:
            os.write(master, cmds[cmd_idx])
            cmd_idx += 1
    elif p.poll() is not None:
        break
p.wait(timeout=5)
os.close(master)
sys.stdout.buffer.write(buf)
sys.exit(p.returncode or 0)
""".trimIndent()
            val replProc = ProcessBuilder("python3", "-c", replPtyDriver, scriptFile.absolutePath, workspace.absolutePath)
                .redirectErrorStream(true)
                .apply { environment().putAll(envMap) }
                .start()
            val replOut = replProc.inputStream.bufferedReader(StandardCharsets.UTF_8).readText()
            assertEquals("REPL /inspect failed:\n$replOut", 0, replProc.waitFor())
            assertTrue("REPL /inspect <dir> <prompt> missing focus:\n$replOut", replOut.contains("Focus:") && replOut.contains("find auth bug"))
            assertTrue("REPL /inspect <prompt> missing focus:\n$replOut", replOut.contains("check crash log only"))
        } finally {
            llmServer.stop(0)
            dir.deleteRecursively()
        }
    }

    @Test
    fun visibleThinkingLoopAndAutoSyntaxVerificationGuard_catchesBrokenHeredocAndReThinks() {
        val dir = Files.createTempDirectory("tb_think_verify_").toFile()
        val workspace = File(dir, "ws").apply { mkdirs() }
        val tmpDir = File(dir, "tmp").apply { mkdirs() }
        val targetScript = File(workspace, "screencast.sh")

        fun jEsc(s: String): String =
            "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + "\""

        val brokenCmd = "cat << 'EOF' > screencast.sh\n" +
            "#!/usr/bin/env bash\n" +
            "case \"1\" in\n" +
            "  1) echo rec ;;\n" +
            "es:EOF\n" +
            "echo done\n"
        val fixedContent = "#!/usr/bin/env bash\n" +
            "case \"1\" in\n" +
            "  1) echo rec ;;\n" +
            "esac\n"

        val seenBodies = CopyOnWriteArrayList<String>()
        val reqCount = AtomicInteger(0)

        val llmServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val llmPort = llmServer.address.port
        llmServer.createContext("/v1beta/openai/chat/completions") { ex ->
            val body = ex.requestBody.bufferedReader(StandardCharsets.UTF_8).readText()
            seenBodies.add(body)
            val n = reqCount.incrementAndGet()
            val respJson = when (n) {
                1 -> {
                    val args = "{\"command\":${jEsc("echo ffmpeg adb")},\"reason\":${jEsc("Check available tools first")}}"
                    val content = "<think>Goal: implement real screencast. First checking which tools exist.</think>"
                    """{"choices":[{"message":{"role":"assistant","content":${jEsc(content)},"tool_calls":[{"id":"t1","type":"function","function":{"name":"run_shell","arguments":${jEsc(args)}}}]}}]}"""
                }
                2 -> {
                    // No <think> tag -> exercises PLAN fallback; writes broken heredoc (exact es:EOF bug from user log!)
                    val args = "{\"command\":${jEsc(brokenCmd)},\"reason\":${jEsc("Create screencast utility script")}}"
                    """{"choices":[{"message":{"role":"assistant","content":null,"tool_calls":[{"id":"t2","type":"function","function":{"name":"run_shell","arguments":${jEsc(args)}}}]}}]}"""
                }
                3 -> {
                    // Tries to prematurely declare victory despite bash -n failure!
                    """{"choices":[{"message":{"role":"assistant","content":"Screencast successfully implemented!"}}]}"""
                }
                4 -> {
                    // After Verification Guard blocks premature finish, thinks & fixes screencast.sh
                    val args = "{\"path\":${jEsc("screencast.sh")},\"content\":${jEsc(fixedContent)}}"
                    val content = "<think>Observed bash syntax error (es:EOF). Fixing case closing esac now.</think>"
                    """{"choices":[{"message":{"role":"assistant","content":${jEsc(content)},"tool_calls":[{"id":"t4","type":"function","function":{"name":"write_file","arguments":${jEsc(args)}}}]}}]}"""
                }
                else -> {
                    """{"choices":[{"message":{"role":"assistant","content":"Screencast script fixed and verified with bash -n."}}]}"""
                }
            }
            val bytes = respJson.toByteArray(StandardCharsets.UTF_8)
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        llmServer.start()

        try {
            val scriptFile = writeScript(dir)
            val envMap = mapOf(
                "GEMINI_API_KEY" to "AQ_test_think_123456",
                "GEMINI_API_BASE" to "http://127.0.0.1:$llmPort/v1beta/openai",
                "GEMINI_MODEL" to "gemini-3.5-flash-lite",
                "TBROWSER_AGENT_TMP" to tmpDir.absolutePath,
                "TBROWSER_AGENT_CONF" to File(dir, "missing.env").absolutePath,
            )

            val p = ProcessBuilder(
                "bash", scriptFile.absolutePath,
                "-r", "-a", "bhai screencast implement kar de", "--yes-all",
                "--cwd", workspace.absolutePath,
                "--session", "think_verify_s",
                "--gemini",
            ).redirectErrorStream(true).apply { environment().putAll(envMap) }.start()
            val out = p.inputStream.bufferedReader(StandardCharsets.UTF_8).readText()
            assertEquals("Thinking/Verify run failed:\n$out", 0, p.waitFor())

            assertTrue("Expected lite model tip in header:\n$out", out.contains("lite model active"))
            assertTrue("Expected visible THINKING box for Step 1:\n$out", out.contains("THINKING [Step 1]"))
            assertTrue("Expected thinking text printed:\n$out", out.contains("First checking which tools exist"))
            assertTrue("Expected PLAN fallback box for Step 2:\n$out", out.contains("PLAN [Step 2]"))
            assertTrue("Expected post-command Observed line:\n$out", out.contains("Observed: exit 0"))
            assertTrue("Expected AUTO-VERIFY FAILED on broken es:EOF:\n$out", out.contains("AUTO-VERIFY FAILED"))
            assertTrue("Expected Verification Guard interception:\n$out", out.contains("Verification Guard: syntax error still present"))
            assertTrue("Expected post-guard THINKING box for Step 4:\n$out", out.contains("THINKING [Step 4]"))
            assertTrue("Expected Syntax verified after fix:\n$out", out.contains("Syntax verified:"))
            assertEquals("Expected 5 LLM turns (check -> broken heredoc -> blocked premature done -> fix -> final)", 5, reqCount.get())

            // Confirm OBSERVE and AUTO_SYNTAX_CHECK=FAIL were actually fed to the LLM
            assertTrue("LLM turn 2 missing OBSERVE note", seenBodies[1].contains("OBSERVE:"))
            assertTrue("LLM turn 3 missing AUTO_SYNTAX_CHECK=FAIL", seenBodies[2].contains("AUTO_SYNTAX_CHECK=FAIL"))
            assertTrue("LLM turn 4 missing VERIFICATION FAILED guard prompt", seenBodies[3].contains("VERIFICATION FAILED!"))
            assertTrue("LLM turn 5 missing AUTO_SYNTAX_CHECK=OK", seenBodies[4].contains("AUTO_SYNTAX_CHECK=OK"))

            // Confirm final script on disk passes real bash -n
            val chk = ProcessBuilder("bash", "-n", targetScript.absolutePath).redirectErrorStream(true).start()
            val chkOut = chk.inputStream.bufferedReader(StandardCharsets.UTF_8).readText()
            assertEquals("Fixed screencast.sh failed bash -n:\n$chkOut", 0, chk.waitFor())

            // Confirm --no-think suppresses thinking boxes cleanly
            reqCount.set(0)
            val pQuiet = ProcessBuilder(
                "bash", scriptFile.absolutePath,
                "-r", "-a", "check tools", "--no-think", "--yes-all",
                "--cwd", workspace.absolutePath,
                "--session", "think_quiet_s",
                "--gemini",
            ).redirectErrorStream(true).apply { environment().putAll(envMap) }.start()
            val outQuiet = pQuiet.inputStream.bufferedReader(StandardCharsets.UTF_8).readText()
            // Wait: in quiet mode turn 2 breaks early? Turn 2 writes broken heredoc, turn 3 blocked, turn 4 fixes, turn 5 finishes
            assertEquals("Quiet --no-think run failed:\n$outQuiet", 0, pQuiet.waitFor())
            assertFalse("--no-think must suppress THINKING box:\n$outQuiet", outQuiet.contains("THINKING [Step"))
            assertFalse("--no-think must suppress PLAN box:\n$outQuiet", outQuiet.contains("PLAN [Step"))
        } finally {
            llmServer.stop(0)
            dir.deleteRecursively()
        }
    }

    @Test
    fun agentFeaturesUpgrade_thinkingObserveReportsDoctorAndEditHintWork() {
        val dir = Files.createTempDirectory("tb_agent_upg_").toFile()
        val workspace = File(dir, "ws").apply { mkdirs() }
        val tmpDir = File(dir, "tmp").apply { mkdirs() }
        val demoFile = File(workspace, "demo.txt").apply {
            writeText("alpha_value = 100\nbeta_value = 200\n", StandardCharsets.UTF_8)
        }
        val fakeReport = File(tmpDir, "tbrowser_inspect_demo_20270101_000000.md").apply {
            writeText("# Report\n- ok\n", StandardCharsets.UTF_8)
        }

        val bridgeServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val bridgePort = bridgeServer.address.port
        bridgeServer.createContext("/status") { ex ->
            val ok = """{"status":"ok","mode":"ui","url":"https://example.com"}""".toByteArray(StandardCharsets.UTF_8)
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, ok.size.toLong())
            ex.responseBody.use { it.write(ok) }
        }
        bridgeServer.createContext("/title") { ex ->
            val ok = """{"title":"Example"}""".toByteArray(StandardCharsets.UTF_8)
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, ok.size.toLong())
            ex.responseBody.use { it.write(ok) }
        }
        bridgeServer.start()

        val reqCount = AtomicInteger(0)
        val seenBodies = CopyOnWriteArrayList<String>()
        fun jEsc(s: String): String =
            "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + "\""

        val llmServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val llmPort = llmServer.address.port
        llmServer.createContext("/v1beta/openai/chat/completions") { ex ->
            val body = ex.requestBody.bufferedReader(StandardCharsets.UTF_8).readText()
            seenBodies.add(body)
            val n = reqCount.incrementAndGet()
            val respJson = if (body.contains("run_tbrowser")) {
                when (n) {
                    1 -> {
                        val args = "{\"command\":\"title\",\"reason\":\"Read current page title\"}"
                        """{"choices":[{"message":{"role":"assistant","content":${jEsc("<think>Checking browser page title first.</think>")},"tool_calls":[{"id":"b1","type":"function","function":{"name":"run_tbrowser","arguments":${jEsc(args)}}}]}}]}"""
                    }
                    else -> """{"choices":[{"message":{"role":"assistant","content":"Page title checked successfully."}}]}"""
                }
            } else {
                when (n) {
                    1 -> {
                        val args = "{\"path\":${jEsc(demoFile.absolutePath)},\"old_text\":${jEsc("alpha_valeu = 100")},\"new_text\":${jEsc("alpha_value = 999")}}"
                        """{"choices":[{"message":{"role":"assistant","content":${jEsc("<think>Testing edit mismatch hint.</think>")},"tool_calls":[{"id":"e1","type":"function","function":{"name":"edit_file","arguments":${jEsc(args)}}}]}}]}"""
                    }
                    else -> """{"choices":[{"message":{"role":"assistant","content":"Done checking."}}]}"""
                }
            }
            val bytes = respJson.toByteArray(StandardCharsets.UTF_8)
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        llmServer.start()

        try {
            val scriptFile = writeScript(dir)
            val envMap = mapOf(
                "GEMINI_API_KEY" to "AQ_test_upg_123456",
                "GEMINI_API_BASE" to "http://127.0.0.1:$llmPort/v1beta/openai",
                "GEMINI_MODEL" to "gemini-3.5-flash-lite",
                "TBROWSER_PORT" to bridgePort.toString(),
                "TBROWSER_AGENT_TMP" to tmpDir.absolutePath,
                "TBROWSER_AGENT_CONF" to File(dir, "missing.env").absolutePath,
            )

            // 1. Normal browser agent: visible THINKING + Observed + lite tip + --no-think
            val pNorm = ProcessBuilder(
                "bash", scriptFile.absolutePath,
                "-a", "check title", "--gemini", "--yes", "--session", "norm_think",
            ).redirectErrorStream(true).apply { environment().putAll(envMap) }.start()
            val outNorm = pNorm.inputStream.bufferedReader(StandardCharsets.UTF_8).readText()
            assertEquals("Normal agent think failed:\n$outNorm", 0, pNorm.waitFor())
            assertTrue("Expected think=ON header:\n$outNorm", outNorm.contains("think=ON"))
            assertTrue("Expected lite tip:\n$outNorm", outNorm.contains("lite model active"))
            assertTrue("Expected THINKING box:\n$outNorm", outNorm.contains("THINKING [Step 1]"))
            assertTrue("Expected Observed line:\n$outNorm", outNorm.contains("Observed: exit 0"))
            assertTrue("Expected OBSERVE injected into LLM turn 2", seenBodies[1].contains("OBSERVE:"))

            // 2. Normal agent --no-think suppresses thinking box
            reqCount.set(0)
            val pNormQuiet = ProcessBuilder(
                "bash", scriptFile.absolutePath,
                "-a", "check title", "--no-think", "--gemini", "--yes", "--session", "norm_quiet",
            ).redirectErrorStream(true).apply { environment().putAll(envMap) }.start()
            val outNormQuiet = pNormQuiet.inputStream.bufferedReader(StandardCharsets.UTF_8).readText()
            assertEquals("Normal agent --no-think failed:\n$outNormQuiet", 0, pNormQuiet.waitFor())
            assertTrue("Expected think=OFF header:\n$outNormQuiet", outNormQuiet.contains("think=OFF"))
            assertFalse("--no-think must hide THINKING box:\n$outNormQuiet", outNormQuiet.contains("THINKING [Step"))

            // 3. Routing fix: -a "focus" -ri routes to Root Agent Inspection Mode!
            reqCount.set(0)
            val pRoute = ProcessBuilder(
                "bash", scriptFile.absolutePath,
                "-a", "check demo file", "-ri", "--yes-all",
                "--cwd", workspace.absolutePath, "--session", "route_ri", "--gemini",
            ).redirectErrorStream(true).apply { environment().putAll(envMap) }.start()
            val outRoute = pRoute.inputStream.bufferedReader(StandardCharsets.UTF_8).readText()
            assertEquals("Routing -a ... -ri failed:\n$outRoute", 0, pRoute.waitFor())
            assertTrue("Expected Root Agent INSPECT (-i):\n$outRoute", outRoute.contains("INSPECT (-i)"))
            assertTrue("Expected Focus banner:\n$outRoute", outRoute.contains("Focus:") && outRoute.contains("check demo file"))
            assertTrue("Expected think: ON in root header:\n$outRoute", outRoute.contains("think: ON"))

            // 4. Root agent edit_file mismatch returns closest-line hint
            reqCount.set(0)
            seenBodies.clear()
            val pEdit = ProcessBuilder(
                "bash", scriptFile.absolutePath,
                "-r", "-a", "update alpha", "--yes-all",
                "--cwd", workspace.absolutePath, "--session", "edit_hint", "--gemini",
            ).redirectErrorStream(true).apply { environment().putAll(envMap) }.start()
            val outEdit = pEdit.inputStream.bufferedReader(StandardCharsets.UTF_8).readText()
            assertEquals("Root edit_file hint run failed:\n$outEdit", 0, pEdit.waitFor())
            assertTrue("Expected Closest line hint in terminal & LLM feedback:\n$outEdit", outEdit.contains("Closest line:") && seenBodies[1].contains("alpha_value = 100"))

            // 5. agent doctor & agent reports & agent clear reports
            val pDoc = ProcessBuilder("bash", scriptFile.absolutePath, "agent", "doctor")
                .redirectErrorStream(true).apply { environment().putAll(envMap) }.start()
            val outDoc = pDoc.inputStream.bufferedReader(StandardCharsets.UTF_8).readText()
            assertEquals("agent doctor failed:\n$outDoc", 0, pDoc.waitFor())
            assertTrue("Doctor missing v8.5.0:\n$outDoc", outDoc.contains("v8.5.0"))
            assertTrue("Doctor missing Think Loop:\n$outDoc", outDoc.contains("Think Loop"))
            assertTrue("Doctor missing Model Tip for lite:\n$outDoc", outDoc.contains("Model Tip"))

            val pRep = ProcessBuilder("bash", scriptFile.absolutePath, "agent", "reports")
                .redirectErrorStream(true).apply { environment().putAll(envMap) }.start()
            val outRep = pRep.inputStream.bufferedReader(StandardCharsets.UTF_8).readText()
            assertEquals("agent reports failed:\n$outRep", 0, pRep.waitFor())
            assertTrue("Expected fake report listed:\n$outRep", outRep.contains(fakeReport.name))

            // 6. REPL /reports and /think off / /think on
            val pRepl = """
import fcntl, os, pty, select, subprocess, sys, termios, time
master, slave = pty.openpty()
def _setup():
    os.setsid()
    fcntl.ioctl(slave, termios.TIOCSCTTY, 0)
p = subprocess.Popen(
    ["bash", sys.argv[1], "-r", "--repl", "--cwd", sys.argv[2], "--session", "upg_repl", "--gemini"],
    stdin=slave, stdout=slave, stderr=slave, env=os.environ.copy(), close_fds=True, preexec_fn=_setup
)
os.close(slave)
buf = b""
cmds = [b"/reports\n", b"/think off\n", b"/think on\n", b"/exit\n"]
idx = 0
deadline = time.time() + 20
while time.time() < deadline:
    r, _, _ = select.select([master], [], [], 0.2)
    if r:
        try:
            chunk = os.read(master, 4096)
        except OSError:
            break
        if not chunk:
            break
        buf += chunk
        if idx < len(cmds) and buf.count(b"[upg_repl]") > idx:
            os.write(master, cmds[idx])
            idx += 1
    elif p.poll() is not None:
        break
p.wait(timeout=5)
os.close(master)
sys.stdout.buffer.write(buf)
sys.exit(p.returncode or 0)
""".trimIndent()
            val rp = ProcessBuilder("python3", "-c", pRepl, scriptFile.absolutePath, workspace.absolutePath)
                .redirectErrorStream(true).apply { environment().putAll(envMap) }.start()
            val rpOut = rp.inputStream.bufferedReader(StandardCharsets.UTF_8).readText()
            assertEquals("REPL /reports /think failed:\n$rpOut", 0, rp.waitFor())
            assertTrue("REPL /reports missing report:\n$rpOut", rpOut.contains(fakeReport.name))
            assertTrue("REPL /think off missing confirmation:\n$rpOut", rpOut.contains("Live thinking display -> OFF"))
            assertTrue("REPL /think on missing confirmation:\n$rpOut", rpOut.contains("Live thinking display -> ON"))

            // 7. agent clear reports removes inspection report files
            val pClr = ProcessBuilder("bash", scriptFile.absolutePath, "agent", "clear", "reports")
                .redirectErrorStream(true).apply { environment().putAll(envMap) }.start()
            val outClr = pClr.inputStream.bufferedReader(StandardCharsets.UTF_8).readText()
            assertEquals("agent clear reports failed:\n$outClr", 0, pClr.waitFor())
            assertFalse("Report should be deleted after clear reports", fakeReport.exists())
        } finally {
            llmServer.stop(0)
            bridgeServer.stop(0)
            dir.deleteRecursively()
        }
    }

    @Test
    fun rateLimit429_fastFailsRotatesKeysThenModelsAndPersistsCooldown() {
        val dir = Files.createTempDirectory("tbrowser_429_e2e").toFile()
        val workspace = File(dir, "ws").apply { mkdirs() }
        val tmpA = File(dir, "tmpA").apply { mkdirs() }
        val tmpB = File(dir, "tmpB").apply { mkdirs() }
        val tmpC = File(dir, "tmpC").apply { mkdirs() }
        val tmpD = File(dir, "tmpD").apply { mkdirs() }

        val bridgeServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val bridgePort = bridgeServer.address.port
        bridgeServer.createContext("/status") { ex ->
            val ok = """{"status":"ok","mode":"ui","url":"https://example.com"}""".toByteArray(StandardCharsets.UTF_8)
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, ok.size.toLong())
            ex.responseBody.use { it.write(ok) }
        }
        bridgeServer.start()

        val geminiModelsHit = CopyOnWriteArrayList<String>()
        val geminiKeysHit = CopyOnWriteArrayList<String>()
        val failAllGemini = AtomicBoolean(false)
        val failKeyOneOnly = AtomicBoolean(false)

        val modelRegex = Regex(""""model"\s*:\s*"([^"]+)"""")
        val quota429Json = """{"error":{"code":429,"message":"You exceeded your current quota, please check your plan and billing details. Please try again in 6.2s.","status":"RESOURCE_EXHAUSTED"}}"""
            .toByteArray(StandardCharsets.UTF_8)

        val llmServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val llmPort = llmServer.address.port
        llmServer.createContext("/v1beta/openai/models") { ex ->
            val bytes = """{"data":[{"id":"gemini-4-hydrogen"},{"id":"gemini-2.5-flash"},{"id":"gemini-3.8-flash"}]}"""
                .toByteArray(StandardCharsets.UTF_8)
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        llmServer.createContext("/v1beta/openai/chat/completions") { ex ->
            val auth = ex.requestHeaders.getFirst("Authorization") ?: ""
            val body = ex.requestBody.bufferedReader(StandardCharsets.UTF_8).readText()
            val mdl = modelRegex.find(body)?.groupValues?.get(1) ?: "unknown"
            geminiModelsHit.add(mdl)
            geminiKeysHit.add(auth)
            val isKey1Quota = failKeyOneOnly.get() && auth.contains("AIzaSyKeyOne429Quota")
            if (failAllGemini.get() || isKey1Quota || (!failKeyOneOnly.get() && mdl == "gemini-4-hydrogen")) {
                ex.responseHeaders.add("Content-Type", "application/json")
                ex.sendResponseHeaders(429, quota429Json.size.toLong())
                ex.responseBody.use { it.write(quota429Json) }
            } else {
                val ok = """{"choices":[{"message":{"role":"assistant","content":"Solved on Gemini model $mdl"}}],"usage":{"total_tokens":42}}"""
                    .toByteArray(StandardCharsets.UTF_8)
                ex.responseHeaders.add("Content-Type", "application/json")
                ex.sendResponseHeaders(200, ok.size.toLong())
                ex.responseBody.use { it.write(ok) }
            }
        }
        llmServer.start()

        try {
            val scriptFile = writeScript(dir)
            val baseEnv = mapOf(
                "GEMINI_API_KEY" to "AQ_test_429_123456",
                "GEMINI_API_BASE" to "http://127.0.0.1:$llmPort/v1beta/openai",
                "GEMINI_MODEL" to "gemini-4-hydrogen",
                "TBROWSER_PORT" to bridgePort.toString(),
                "TBROWSER_AGENT_CONF" to File(dir, "missing.env").absolutePath,
            )

            // Scenario A0: -r --groq cleanly rejected with exit 1
            val pGroq = ProcessBuilder("bash", scriptFile.absolutePath, "-r", "--groq", "-a", "test")
                .redirectErrorStream(true).apply { environment().putAll(baseEnv) }.start()
            val outGroq = pGroq.inputStream.bufferedReader(StandardCharsets.UTF_8).readText()
            assertEquals("Expected -r --groq to exit 1:\n$outGroq", 1, pGroq.waitFor())
            assertTrue("Expected Groq removed message:\n$outGroq", outGroq.contains("removed"))

            // Scenario A1: Root agent hits quota 429 on gemini-4-hydrogen -> fast-switches to gemini-2.5-flash & persists per-key cooldown
            geminiModelsHit.clear()
            val tA1 = System.currentTimeMillis()
            val pA1 = ProcessBuilder(
                "bash", scriptFile.absolutePath,
                "-r", "-a", "check status", "--yes-all", "--no-think",
                "--cwd", workspace.absolutePath, "--session", "rl_a1", "--gemini",
            ).redirectErrorStream(true).apply {
                environment().putAll(baseEnv)
                environment()["TBROWSER_AGENT_TMP"] = tmpA.absolutePath
            }.start()
            val outA1 = pA1.inputStream.bufferedReader(StandardCharsets.UTF_8).readText()
            val elapsedA1 = System.currentTimeMillis() - tA1
            assertEquals("Scenario A1 failed:\n$outA1", 0, pA1.waitFor())
            assertTrue("Scenario A1 must fast-fail (<5s), took ${elapsedA1}ms:\n$outA1", elapsedA1 < 5000L)
            assertTrue("Expected 429 quota/rate limit log:\n$outA1", outA1.contains("429 quota/rate limit"))
            assertTrue("Expected instant model switch log:\n$outA1", outA1.contains("instantly switching to"))
            assertTrue("Expected fallback answer:\n$outA1", outA1.contains("Solved on Gemini model gemini-2.5-flash"))
            assertEquals(listOf("gemini-4-hydrogen", "gemini-2.5-flash"), geminiModelsHit.toList())

            val cooldownFileA = File(tmpA, "tbrowser_model_cooldown.json")
            assertTrue("Expected cooldown file created", cooldownFileA.exists())
            assertTrue("Cooldown file missing per-key gemini:<fp>:gemini-4-hydrogen",
                Regex("gemini:[0-9a-f]{10}:gemini-4-hydrogen").containsMatchIn(cooldownFileA.readText()))
            val permsA = ProcessBuilder("stat", "-c", "%a", cooldownFileA.absolutePath)
                .start().inputStream.bufferedReader().readText().trim()
            assertEquals("Cooldown file must be chmod 600", "600", permsA)

            // Scenario A2: Follow-up run skips cooled-down gemini-4-hydrogen immediately without calling it
            geminiModelsHit.clear()
            val pA2 = ProcessBuilder(
                "bash", scriptFile.absolutePath,
                "-r", "-a", "second check", "--yes-all", "--no-think",
                "--cwd", workspace.absolutePath, "--session", "rl_a2", "--gemini",
            ).redirectErrorStream(true).apply {
                environment().putAll(baseEnv)
                environment()["TBROWSER_AGENT_TMP"] = tmpA.absolutePath
            }.start()
            val outA2 = pA2.inputStream.bufferedReader(StandardCharsets.UTF_8).readText()
            assertEquals("Scenario A2 failed:\n$outA2", 0, pA2.waitFor())
            assertTrue("Expected skip cooled-down log:\n$outA2", outA2.contains("Skipping cooled-down 'gemini/gemini-4-hydrogen'"))
            assertFalse("Must NOT call cooled-down gemini-4-hydrogen again: $geminiModelsHit", geminiModelsHit.contains("gemini-4-hydrogen"))

            // Scenario B: Multi-key rotation — Key #1 hits quota 429 on gemini-4-hydrogen -> rotates to Key #2 on SAME model!
            failKeyOneOnly.set(true)
            geminiModelsHit.clear()
            geminiKeysHit.clear()
            val multiEnv = baseEnv.toMutableMap().apply {
                remove("GEMINI_API_KEY")
                put("GEMINI_API_KEYS", "AIzaSyKeyOne429Quota,AIzaSyKeyTwoHealthy")
                put("TBROWSER_AGENT_TMP", tmpB.absolutePath)
            }
            val tB = System.currentTimeMillis()
            val pB = ProcessBuilder(
                "bash", scriptFile.absolutePath,
                "-r", "-a", "multi-key rotation test", "--yes-all", "--no-think",
                "--cwd", workspace.absolutePath, "--session", "rl_b1", "--gemini",
            ).redirectErrorStream(true).apply { environment().putAll(multiEnv) }.start()
            val outB = pB.inputStream.bufferedReader(StandardCharsets.UTF_8).readText()
            val elapsedB = System.currentTimeMillis() - tB
            assertEquals("Scenario B failed:\n$outB", 0, pB.waitFor())
            assertTrue("Scenario B must rotate fast (<5s), took ${elapsedB}ms:\n$outB", elapsedB < 5000L)
            assertTrue("Expected key rotation to key #2:\n$outB", outB.contains("rotating to key #2"))
            assertTrue("Expected answer on SAME strong model gemini-4-hydrogen:\n$outB", outB.contains("Solved on Gemini model gemini-4-hydrogen"))
            assertEquals("Must stay on gemini-4-hydrogen across both keys", listOf("gemini-4-hydrogen", "gemini-4-hydrogen"), geminiModelsHit.toList())

            // Scenario B2: Follow-up run skips cooled-down Key #1 immediately and starts on Key #2 on gemini-4-hydrogen!
            geminiModelsHit.clear()
            geminiKeysHit.clear()
            val pB2 = ProcessBuilder(
                "bash", scriptFile.absolutePath,
                "-r", "-a", "follow-up multi-key", "--yes-all", "--no-think",
                "--cwd", workspace.absolutePath, "--session", "rl_b2", "--gemini",
            ).redirectErrorStream(true).apply { environment().putAll(multiEnv) }.start()
            val outB2 = pB2.inputStream.bufferedReader(StandardCharsets.UTF_8).readText()
            assertEquals("Scenario B2 failed:\n$outB2", 0, pB2.waitFor())
            assertTrue("Expected skip cooled-down key #1:\n$outB2", outB2.contains("Skipping cooled-down key #1"))
            assertEquals("Should only call gemini-4-hydrogen once on healthy key #2", listOf("gemini-4-hydrogen"), geminiModelsHit.toList())
            assertTrue("Must NOT call cooled-down Key #1: $geminiKeysHit", geminiKeysHit.none { it.contains("AIzaSyKeyOne429Quota") })

            // Scenario C: Normal agent (-a) fast-switches on 429 & respects shared cooldown cache
            failKeyOneOnly.set(false)
            failAllGemini.set(false)
            geminiModelsHit.clear()
            val tC1 = System.currentTimeMillis()
            val pC1 = ProcessBuilder(
                "bash", scriptFile.absolutePath,
                "-a", "normal 429 test", "--gemini", "--yes", "--no-think", "--session", "rl_c1",
            ).redirectErrorStream(true).apply {
                environment().putAll(baseEnv)
                environment()["TBROWSER_AGENT_TMP"] = tmpC.absolutePath
            }.start()
            val outC1 = pC1.inputStream.bufferedReader(StandardCharsets.UTF_8).readText()
            val elapsedC1 = System.currentTimeMillis() - tC1
            assertEquals("Scenario C1 failed:\n$outC1", 0, pC1.waitFor())
            assertTrue("Scenario C1 must fast-fail (<5s), took ${elapsedC1}ms:\n$outC1", elapsedC1 < 5000L)
            assertTrue("Expected normal agent switch log:\n$outC1", outC1.contains("429 quota/rate limit") && outC1.contains("instantly switching to"))
            assertTrue("Expected fallback answer:\n$outC1", outC1.contains("Solved on Gemini model gemini-2.5-flash"))

            geminiModelsHit.clear()
            val pC2 = ProcessBuilder(
                "bash", scriptFile.absolutePath,
                "-a", "normal cooldown skip", "--gemini", "--yes", "--no-think", "--session", "rl_c2",
            ).redirectErrorStream(true).apply {
                environment().putAll(baseEnv)
                environment()["TBROWSER_AGENT_TMP"] = tmpC.absolutePath
            }.start()
            val outC2 = pC2.inputStream.bufferedReader(StandardCharsets.UTF_8).readText()
            assertEquals("Scenario C2 failed:\n$outC2", 0, pC2.waitFor())
            assertTrue("Expected normal agent skip log:\n$outC2", outC2.contains("Skipping cooled-down 'gemini/gemini-4-hydrogen'"))
            assertFalse("Normal agent must NOT retry cooled-down model: $geminiModelsHit", geminiModelsHit.contains("gemini-4-hydrogen"))

            // Scenario D: All Gemini keys & models hit quota 429 -> exits fast with actionable `key add` tip
            failAllGemini.set(true)
            geminiModelsHit.clear()
            val tD = System.currentTimeMillis()
            val pD = ProcessBuilder(
                "bash", scriptFile.absolutePath,
                "-r", "-a", "all quota exhausted", "--yes-all", "--no-think",
                "--cwd", workspace.absolutePath, "--session", "rl_d", "--gemini",
            ).redirectErrorStream(true).apply {
                environment().putAll(baseEnv)
                environment()["TBROWSER_AGENT_TMP"] = tmpD.absolutePath
            }.start()
            val outD = pD.inputStream.bufferedReader(StandardCharsets.UTF_8).readText()
            val elapsedD = System.currentTimeMillis() - tD
            assertEquals("Scenario D must exit 1:\n$outD", 1, pD.waitFor())
            assertTrue("Scenario D must exit fast (<6s), took ${elapsedD}ms:\n$outD", elapsedD < 6000L)
            assertTrue("Expected actionable key add tip:\n$outD", outD.contains("Quota exhausted") && outD.contains("key add"))
        } finally {
            llmServer.stop(0)
            bridgeServer.stop(0)
            dir.deleteRecursively()
        }
    }

    @Test
    fun testAdvancedAgentToolsMemoryAndRepl() {
        val dir = Files.createTempDirectory("tbrowser_adv_agent_test").toFile()
        val workspace = File(dir, "repo").apply { mkdirs() }
        val tmpDir = File(dir, "tmp").apply { mkdirs() }
        val exportFile = File(dir, "exported_session.md")

        val sampleFile = File(workspace, "app.py").apply {
            writeText("ALPHA = 1\nBETA = 2\nGAMMA = 3\n")
        }
        val brokenPy = File(workspace, "broken.py").apply {
            writeText("def oops(\n    return 1\n")
        }

        // Initialize a real git repo for git_ops testing
        fun runGit(vararg args: String) {
            val p = ProcessBuilder("git", *args).directory(workspace).redirectErrorStream(true).start()
            p.inputStream.bufferedReader().readText()
            p.waitFor()
        }
        runGit("init")
        runGit("config", "user.email", "test@example.com")
        runGit("config", "user.name", "Test User")
        runGit("add", ".")
        runGit("commit", "-m", "initial")
        // Modify app.py so git diff has real changes after we test too
        val originalApp = sampleFile.readText()

        val capturedToolResults = CopyOnWriteArrayList<String>()
        val capturedSystemPrompts = CopyOnWriteArrayList<String>()
        val stepCounter = AtomicInteger(0)

        val llmServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val llmPort = llmServer.address.port
        llmServer.createContext("/v1beta/openai/chat/completions") { ex ->
            val reqBody = ex.requestBody.bufferedReader(StandardCharsets.UTF_8).readText()
            capturedToolResults.add(reqBody)
            if (reqBody.contains("Pinned user memory") || reqBody.contains("Active session task plan")) {
                capturedSystemPrompts.add(reqBody)
            }
            val n = stepCounter.incrementAndGet()
            val respJson = when (n) {
                // Turn 1 Step 1: atomic multi_edit REJECT (hunk #2 missing)
                1 -> """{"choices":[{"message":{"role":"assistant","content":"","tool_calls":[{"id":"c1","type":"function","function":{"name":"multi_edit","arguments":"{\"path\":\"app.py\",\"edits\":[{\"old_text\":\"ALPHA = 1\",\"new_text\":\"ALPHA = 10\"},{\"old_text\":\"NO_SUCH_LINE\",\"new_text\":\"X\"}]}"}}]}}],"usage":{"total_tokens":50}}"""
                // Turn 1 Step 2: atomic multi_edit SUCCESS (both hunks match)
                2 -> """{"choices":[{"message":{"role":"assistant","content":"","tool_calls":[{"id":"c2","type":"function","function":{"name":"multi_edit","arguments":"{\"path\":\"app.py\",\"edits\":[{\"old_text\":\"ALPHA = 1\",\"new_text\":\"ALPHA = 10\"},{\"old_text\":\"GAMMA = 3\",\"new_text\":\"GAMMA = 30\"}]}"}}]}}],"usage":{"total_tokens":60}}"""
                // Turn 1 Step 3: todo_plan set
                3 -> """{"choices":[{"message":{"role":"assistant","content":"","tool_calls":[{"id":"c3","type":"function","function":{"name":"todo_plan","arguments":"{\"action\":\"set\",\"steps\":[{\"title\":\"Patch app.py\",\"status\":\"done\"},{\"title\":\"Verify syntax\",\"status\":\"in_progress\"},{\"title\":\"Wrap up\",\"status\":\"pending\"}]}"}}]}}],"usage":{"total_tokens":40}}"""
                // Turn 1 Step 4: verify_project catches broken.py syntax error
                4 -> """{"choices":[{"message":{"role":"assistant","content":"","tool_calls":[{"id":"c4","type":"function","function":{"name":"verify_project","arguments":"{\"path\":\".\"}"}}]}}],"usage":{"total_tokens":40}}"""
                // Turn 1 Step 5: git_ops status + blocked reset + checkpoint
                5 -> """{"choices":[{"message":{"role":"assistant","content":"","tool_calls":[
                    {"id":"c5a","type":"function","function":{"name":"git_ops","arguments":"{\"action\":\"status\"}"}},
                    {"id":"c5b","type":"function","function":{"name":"git_ops","arguments":"{\"action\":\"reset\"}"}},
                    {"id":"c5c","type":"function","function":{"name":"git_ops","arguments":"{\"action\":\"checkpoint\"}"}},
                    {"id":"c5d","type":"function","function":{"name":"git_ops","arguments":"{\"action\":\"diff\",\"path\":\"-rf\"}"}}
                ]}}],"usage":{"total_tokens":55}}"""
                // Turn 1 Step 6: write fixed broken.py & re-verify
                6 -> """{"choices":[{"message":{"role":"assistant","content":"","tool_calls":[{"id":"c6","type":"function","function":{"name":"write_file","arguments":"{\"path\":\"broken.py\",\"content\":\"def ok():\\n    return 1\\n\"}"}}]}}],"usage":{"total_tokens":35}}"""
                7 -> """{"choices":[{"message":{"role":"assistant","content":"","tool_calls":[{"id":"c7","type":"function","function":{"name":"verify_project","arguments":"{\"path\":\".\"}"}}]}}],"usage":{"total_tokens":35}}"""
                8 -> """{"choices":[{"message":{"role":"assistant","content":"All advanced checks completed and verified."}}],"usage":{"total_tokens":25}}"""
                // Turn 2 (via REPL after /pin)
                else -> """{"choices":[{"message":{"role":"assistant","content":"Acknowledged pinned memory and active plan."}}],"usage":{"total_tokens":20}}"""
            }
            val bytes = respJson.toByteArray(StandardCharsets.UTF_8)
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        llmServer.start()

        try {
            val scriptFile = writeScript(dir)
            val env = mapOf(
                "GEMINI_API_KEY" to "AIzaSyAdvTestKey123456",
                "GEMINI_API_BASE" to "http://127.0.0.1:$llmPort/v1beta/openai",
                "GEMINI_MODEL" to "gemini-4-hydrogen",
                "TBROWSER_AGENT_TMP" to tmpDir.absolutePath,
                "TBROWSER_AGENT_CONF" to File(dir, "missing.env").absolutePath,
            )

            // Run Turn 1 testing all 4 new tools end-to-end
            val p1 = ProcessBuilder(
                "bash", scriptFile.absolutePath,
                "-r", "-a", "upgrade and verify repo", "--yes-all", "--no-think",
                "--cwd", workspace.absolutePath, "--session", "adv_e2e",
            ).redirectErrorStream(true).apply { environment().putAll(env) }.start()
            val out1 = p1.inputStream.bufferedReader(StandardCharsets.UTF_8).readText()
            assertEquals("Turn 1 failed:\n$out1", 0, p1.waitFor())
            assertTrue("Expected 14 OpenCode tools header:\n$out1", out1.contains("14 OpenCode tools"))
            assertTrue("Expected atomic reject output:\n$out1", out1.contains("Atomic reject: edit #2"))
            assertTrue("Expected atomic apply output:\n$out1", out1.contains("Applied 2 atomic edits"))
            assertTrue("Expected plan progress bar:\n$out1", out1.contains("Plan progress:") && out1.contains("1/3 done"))
            assertTrue("Expected verify_project catching broken.py:\n$out1", out1.contains("broken.py"))
            assertTrue("Expected git_ops blocking unsupported reset:\n$out1", out1.contains("Blocked/unsupported git_ops action 'reset'"))
            assertTrue("Expected git_ops blocking flag injection:\n$out1", out1.contains("flag injection blocked"))
            assertTrue("Expected git snapshot commit:\n$out1", out1.contains("snap "))
            assertTrue("Expected final verify PASS (2 ok, 0 err):\n$out1", out1.contains("2 ok, 0 err"))
            assertEquals("app.py should have both atomic edits applied", "ALPHA = 10\nBETA = 2\nGAMMA = 30\n", sampleFile.readText())
            assertEquals("broken.py should be fixed", "def ok():\n    return 1\n", brokenPy.readText())
            val joinedReqs = capturedToolResults.joinToString("\n")
            assertTrue("Atomic reject must report NO changes applied", joinedReqs.contains("No changes applied"))
            assertTrue("verify_project must return STATUS=FAIL then STATUS=PASS",
                joinedReqs.contains("STATUS=FAIL") && joinedReqs.contains("STATUS=PASS"))
            assertTrue("Checkpoint must leave working tree untouched", sampleFile.readText().contains("ALPHA = 10"))

            // Run Turn 2 via interactive REPL: test /pin, /context, /plan, /diff, /export, /unpin, /retry, and prompt injection
            val replCmds = listOf(
                "/pin Always keep Python 3.10 compatibility",
                "/context",
                "/plan",
                "/diff",
                "/export ${exportFile.absolutePath}",
                "confirm pins",
                "/retry",
                "/unpin 1",
                "/plan clear",
                "/exit",
            ).joinToString("\n") + "\n"
            val p2 = ProcessBuilder(
                "bash", scriptFile.absolutePath,
                "-r", "--repl", "--yes-all", "--no-think",
                "--cwd", workspace.absolutePath, "--session", "adv_e2e",
            ).redirectErrorStream(true).apply { environment().putAll(env) }.start()
            p2.outputStream.use { it.write(replCmds.toByteArray(StandardCharsets.UTF_8)) }
            val out2 = p2.inputStream.bufferedReader(StandardCharsets.UTF_8).readText()
            assertEquals("REPL turn failed:\n$out2", 0, p2.waitFor())
            assertTrue("Expected /pin confirmation:\n$out2", out2.contains("Pinned note #1"))
            assertTrue("Expected /context showing pins=1 & plan_steps=3:\n$out2",
                out2.contains("pins=1") && out2.contains("plan_steps=3") && out2.contains("git_snaps=1"))
            assertTrue("Expected /plan displaying saved steps:\n$out2", out2.contains("Patch app.py"))
            assertTrue("Expected /diff showing ALPHA = 10:\n$out2", out2.contains("ALPHA = 10"))
            assertTrue("Expected /export success:\n$out2", out2.contains("Exported session transcript"))
            assertTrue("Expected exported markdown file created", exportFile.exists())
            val mdTxt = exportFile.readText()
            assertTrue("Exported MD should contain Pinned Memory & Active Plan:\n$mdTxt",
                mdTxt.contains("## Pinned Memory") && mdTxt.contains("## Active Plan") && mdTxt.contains("Always keep Python 3.10 compatibility"))
            val permsMd = ProcessBuilder("stat", "-c", "%a", exportFile.absolutePath)
                .start().inputStream.bufferedReader().readText().trim()
            assertEquals("Exported transcript must be chmod 600", "600", permsMd)
            assertTrue("Expected /retry re-running last prompt:\n$out2", out2.contains("Retrying last prompt: confirm pins"))
            assertTrue("Expected /unpin removing note #1:\n$out2", out2.contains("Removed pin #1"))
            assertTrue("Expected /plan clear confirmation:\n$out2", out2.contains("Cleared active task plan"))
            assertTrue("Expected pinned memory & active plan injected into LLM system prompt",
                capturedSystemPrompts.any { it.contains("Always keep Python 3.10 compatibility") && it.contains("Patch app.py") })

            // Verify undo restores broken.py then app.py cleanly
            val pUndo = ProcessBuilder(
                "bash", scriptFile.absolutePath,
                "-r", "--repl", "--cwd", workspace.absolutePath, "--session", "adv_e2e",
            ).redirectErrorStream(true).apply { environment().putAll(env) }.start()
            pUndo.outputStream.use { it.write("/undo\n/undo\n/exit\n".toByteArray(StandardCharsets.UTF_8)) }
            val outUndo = pUndo.inputStream.bufferedReader(StandardCharsets.UTF_8).readText()
            assertEquals("Undo REPL failed:\n$outUndo", 0, pUndo.waitFor())
            assertEquals("Two undos should restore exact original app.py", originalApp, sampleFile.readText())
        } finally {
            llmServer.stop(0)
            dir.deleteRecursively()
        }
    }

    @Test
    fun testDeletedCwdFallbackAndGitOpsRepoPath() {
        val dir = Files.createTempDirectory("tbrowser_cwd_git_test").toFile()
        val fakeHome = File(dir, "home").apply { mkdirs() }
        val doomedDir = File(fakeHome, "doomed_work").apply { mkdirs() }
        val otherRepo = File(fakeHome, "other_repo").apply { mkdirs() }
        val tmpDir = File(dir, "tmp").apply { mkdirs() }

        // Initialize a real git repo in a separate folder under fake HOME
        val repoFile = File(otherRepo, "hello.txt").apply { writeText("v1\n") }
        fun runGit(vararg args: String) {
            val p = ProcessBuilder("git", *args).directory(otherRepo).redirectErrorStream(true).start()
            p.inputStream.bufferedReader().readText()
            p.waitFor()
        }
        runGit("init")
        runGit("config", "user.email", "test@example.com")
        runGit("config", "user.name", "Test User")
        runGit("add", ".")
        runGit("commit", "-m", "other repo initial")
        repoFile.writeText("v2\n")

        val capturedReqs = CopyOnWriteArrayList<String>()
        val stepCounter = AtomicInteger(0)
        val doomedAbs = doomedDir.absolutePath
        val otherRepoAbs = otherRepo.absolutePath

        val llmServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val llmPort = llmServer.address.port
        llmServer.createContext("/v1beta/openai/chat/completions") { ex ->
            val reqBody = ex.requestBody.bufferedReader(StandardCharsets.UTF_8).readText()
            capturedReqs.add(reqBody)
            val n = stepCounter.incrementAndGet()
            val respJson = when (n) {
                // Step 1: delete the active cwd via run_shell
                1 -> """{"choices":[{"message":{"role":"assistant","content":"","tool_calls":[{"id":"s1","type":"function","function":{"name":"run_shell","arguments":"{\"command\":\"rm -rf ${doomedAbs.replace("\\", "\\\\")}\",\"reason\":\"remove active cwd\"}"}}]}}],"usage":{"total_tokens":20}}"""
                // Step 2: run pwd in the now-deleted cwd -> must fall back to HOME without Errno 2!
                2 -> """{"choices":[{"message":{"role":"assistant","content":"","tool_calls":[{"id":"s2","type":"function","function":{"name":"run_shell","arguments":"{\"command\":\"pwd\",\"reason\":\"check fallback cwd\"}"}}]}}],"usage":{"total_tokens":20}}"""
                // Step 3: inspect git repo in another directory using ~/other_repo, absolute path, missing path, and flag-injection path
                3 -> """{"choices":[{"message":{"role":"assistant","content":"","tool_calls":[
                    {"id":"g1","type":"function","function":{"name":"git_ops","arguments":"{\"action\":\"status\",\"repo_path\":\"~/other_repo\"}"}},
                    {"id":"g2","type":"function","function":{"name":"git_ops","arguments":"{\"action\":\"diff\",\"repo_path\":\"${otherRepoAbs.replace("\\", "\\\\")}\"}"}},
                    {"id":"g3","type":"function","function":{"name":"git_ops","arguments":"{\"action\":\"log\",\"repo_path\":\"~/other_repo\",\"limit\":5}"}},
                    {"id":"g4","type":"function","function":{"name":"git_ops","arguments":"{\"action\":\"status\",\"repo_path\":\"~/does_not_exist\"}"}},
                    {"id":"g5","type":"function","function":{"name":"git_ops","arguments":"{\"action\":\"status\",\"repo_path\":\"-C\"}"}}
                ]}}],"usage":{"total_tokens":40}}"""
                else -> """{"choices":[{"message":{"role":"assistant","content":"Deleted CWD fallback and git_ops repo_path verified."}}],"usage":{"total_tokens":15}}"""
            }
            val bytes = respJson.toByteArray(StandardCharsets.UTF_8)
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        llmServer.start()

        try {
            val scriptFile = writeScript(dir)
            val env = mapOf(
                "HOME" to fakeHome.absolutePath,
                "GEMINI_API_KEY" to "AIzaSyCwdGitKey123456",
                "GEMINI_API_BASE" to "http://127.0.0.1:$llmPort/v1beta/openai",
                "GEMINI_MODEL" to "gemini-4-hydrogen",
                "TBROWSER_AGENT_TMP" to tmpDir.absolutePath,
                "TBROWSER_AGENT_CONF" to File(dir, "missing.env").absolutePath,
            )

            val p = ProcessBuilder(
                "bash", scriptFile.absolutePath,
                "-r", "-a", "test deleted cwd and repo_path", "--yes-all", "--no-think",
                "--cwd", doomedAbs, "--session", "cwd_git_e2e",
            ).redirectErrorStream(true).apply { environment().putAll(env) }.start()
            val out = p.inputStream.bufferedReader(StandardCharsets.UTF_8).readText()
            assertEquals("Agent run failed:\n$out", 0, p.waitFor())
            assertFalse("doomed_work should be deleted", doomedDir.exists())
            assertTrue("Expected deleted CWD fallback notice:\n$out",
                out.contains("no longer exists; fell back to ~"))
            assertTrue("Expected pwd to print fallback HOME (${fakeHome.absolutePath}):\n$out",
                out.contains(fakeHome.absolutePath))
            assertFalse("Must NOT crash with Errno 2:\n$out", out.contains("Errno 2"))

            val joined = capturedReqs.joinToString("\n")
            assertTrue("Expected git_ops status via ~/other_repo to see modified hello.txt:\n$joined",
                joined.contains("M hello.txt"))
            assertTrue("Expected git_ops diff via absolute repo_path to show +v2:\n$joined",
                joined.contains("+v2"))
            assertTrue("Expected git_ops log via ~/other_repo to show commit message:\n$joined",
                joined.contains("other repo initial"))
            assertTrue("Expected missing repo_path error:\n$joined",
                joined.contains("repo_path is not an existing directory"))
            assertTrue("Expected repo_path flag-injection block:\n$joined",
                joined.contains("Invalid repo_path starting with '-'"))
        } finally {
            llmServer.stop(0)
            dir.deleteRecursively()
        }
    }
}



