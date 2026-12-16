package com.example

import com.example.server.RootToolsRouteHandler
import com.example.server.TermuxCliScriptGenerator
import com.example.server.TermuxHttpServer
import com.example.util.OutputFormatTransformer
import com.example.util.RootToolsManager
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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
 * Pure-JVM & Live Bash E2E verification suite for v6.2 Rooted Device Toolkit.
 */
class RootToolsVerificationTest {

    @Test
    fun safetyGuardrailsAndValidators_blockDestructiveCommandsAndValidateInputs() {
        // Destructive bricking commands MUST be blocked
        assertNotNull(RootToolsManager.validateSafeCommand("rm -rf /"))
        assertNotNull(RootToolsManager.validateSafeCommand("rm -rf /system"))
        assertNotNull(RootToolsManager.validateSafeCommand("rm -fr /data"))
        assertNotNull(RootToolsManager.validateSafeCommand("dd if=/dev/zero of=/dev/block/bootdevice/by-name/boot"))
        assertNotNull(RootToolsManager.validateSafeCommand("mkfs.ext4 /dev/block/sda1"))
        assertNotNull(RootToolsManager.validateSafeCommand("wipefs -a /dev/sda"))
        assertNotNull(RootToolsManager.validateSafeCommand(":(){ :|:& };:"))
        assertNotNull(RootToolsManager.validateSafeCommand("   "))

        // Safe admin commands MUST be allowed
        assertNull(RootToolsManager.validateSafeCommand("id && getenforce"))
        assertNull(RootToolsManager.validateSafeCommand("iptables -t nat -L -n -v"))
        assertNull(RootToolsManager.validateSafeCommand("ip route show"))
        assertNull(RootToolsManager.validateSafeCommand("rm -f /data/local/tmp/test.log"))

        // Input validators
        assertTrue(RootToolsManager.isValidDomainOrHost("myapp.local"))
        assertFalse(RootToolsManager.isValidDomainOrHost("bad; rm -rf /"))
        assertTrue(RootToolsManager.isValidIp("127.0.0.1"))
        assertTrue(RootToolsManager.isValidIp("::1"))
        assertFalse(RootToolsManager.isValidIp("999.999.1.1"))
        assertTrue(RootToolsManager.isValidPackageName("com.android.chrome"))
        assertFalse(RootToolsManager.isValidPackageName("com.bad;whoami"))
        assertEquals("dns.server", RootToolsManager.sanitizeFilter("dns.server;whoami"))

        // Hosts parser
        val hosts = RootToolsManager.parseHostsEntries(
            """
            # comment
            127.0.0.1 localhost myapp.local
            ::1 ip6-localhost
            """.trimIndent()
        )
        assertEquals(3, hosts.size)
        assertEquals("127.0.0.1" to "myapp.local", hosts[1])

        // DNS redirect iptables builder
        val onCmd = RootToolsManager.buildDnsRedirectCommand(enable = true, localPort = 5353)
        assertTrue(onCmd.contains("-A OUTPUT -p udp --dport 53") && onCmd.contains("--to-ports 5353"))
        val offCmd = RootToolsManager.buildDnsRedirectCommand(enable = false, localPort = 5353)
        assertTrue(offCmd.contains("-D OUTPUT -p tcp --dport 53"))
    }

    @Test
    fun rootToolsManagerAndRouteHandler_workWithSimulatedMagiskRootEnvironment() = runBlocking {
        val originalRunner = RootToolsManager.commandRunner
        val seenCmds = mutableListOf<Pair<Boolean, String>>()
        RootToolsManager.commandRunner = RootToolsManager.CommandRunner { cmd, asRoot, _ ->
            seenCmds.add(asRoot to cmd)
            when {
                cmd == "id" -> RootToolsManager.ExecResult(0, "uid=0(root) gid=0(root) context=u:r:magisk:s0", "", 5, asRoot)
                cmd.contains("magisk -v") -> RootToolsManager.ExecResult(0, "27.0:MAGISK", "", 3, asRoot)
                cmd.contains("getenforce") -> RootToolsManager.ExecResult(0, "Enforcing", "", 2, asRoot)
                cmd == "uname -a" -> RootToolsManager.ExecResult(0, "Linux localhost 6.1.75-android14 #1 SMP PREEMPT aarch64", "", 2, asRoot)
                cmd.contains("busybox") -> RootToolsManager.ExecResult(0, "/data/adb/magisk/busybox", "", 2, asRoot)
                cmd.contains("/data/adb/modules/hosts") && cmd.startsWith("if [") -> RootToolsManager.ExecResult(0, "/data/adb/modules/hosts/system/etc/hosts", "", 2, asRoot)
                cmd.startsWith("cat ") -> RootToolsManager.ExecResult(0, "127.0.0.1 localhost\n127.0.0.1 myapp.local\n", "", 3, asRoot)
                else -> RootToolsManager.ExecResult(0, "ok: $cmd", "", 4, asRoot)
            }
        }

        try {
            val status = RootToolsManager.getRootStatus()
            assertTrue(status.isRooted)
            assertTrue(status.rootManager.contains("Magisk"))
            assertEquals("Enforcing", status.selinuxMode)
            assertTrue(status.busyboxAvailable)
            assertTrue(status.jsonOutput.contains("\"rooted\":true"))

            val hostsList = RootToolsManager.manageHosts("list")
            assertTrue(hostsList.contains("myapp.local"))

            val dnsOn = RootToolsManager.manageLocalDnsRedirect("on", 5353)
            assertTrue(dnsOn.contains("ENABLED") && dnsOn.contains("5353"))

            // Route handler checks
            val statusReply = RootToolsRouteHandler.handle("/root/status", mapOf("out_fmt" to "json"), null)
            assertEquals(200, statusReply.statusCode)
            assertTrue(statusReply.body.contains("\"rooted\":true"))

            // Destructive command blocked with HTTP 403
            val blockedReply = RootToolsRouteHandler.handle("/root/exec", emptyMap(), "rm -rf /system")
            assertEquals(403, blockedReply.statusCode)
            assertFalse(blockedReply.isSuccess)
            assertTrue(blockedReply.body.contains("Blocked potentially destructive"))

            // Safe su -c command succeeds
            val okReply = RootToolsRouteHandler.handle("/root/exec", mapOf("out_fmt" to "json"), "id")
            assertEquals(200, okReply.statusCode)
            assertTrue(okReply.body.contains("uid=0(root)"))
        } finally {
            RootToolsManager.commandRunner = originalRunner
        }
    }

    @Test
    fun all17V62RootCliCommands_executeCleanlyWithProperRoutesAndPostBodies() {
        val tempDir = Files.createTempDirectory("tbrowser_v62_root_").toFile()
        val captured = CopyOnWriteArrayList<Triple<String, String, String>>() // method, path, body
        val serverSocket = ServerSocket(0)
        val port = serverSocket.localPort
        val running = AtomicBoolean(true)

        val serverThread = thread(isDaemon = true) {
            while (running.get() && !serverSocket.isClosed) {
                try {
                    val client = serverSocket.accept()
                    handleRootStub(client, captured)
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

            // bash -n syntax validation
            val syn = ProcessBuilder("bash", "-n", cliFile.absolutePath).redirectErrorStream(true).start()
            val synOut = syn.inputStream.bufferedReader().readText()
            assertTrue("bash -n timeout", syn.waitFor(10, TimeUnit.SECONDS))
            assertEquals("CLI bash syntax error:\n$synOut", 0, syn.exitValue())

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

            val rootCmds = listOf(
                listOf("root-status", "--log"),
                listOf("su-check", "--json"),
                listOf("root-sysinfo", "-", "-", "log"),
                listOf("root-props", "ro.build"),
                listOf("root-ps", "termux"),
                listOf("root-netstat", "--table"),
                listOf("root-routes"),
                listOf("root-arp"),
                listOf("root-iptables", "nat"),
                listOf("root-dns-redirect", "on", "5353"),
                listOf("root-hosts", "add", "myapp.local", "127.0.0.1"),
                listOf("root-pkgs", "chrome"),
                listOf("root-pkg-info", "com.android.chrome"),
                listOf("root-logcat", "50", "Activity"),
                listOf("root-dmesg", "40"),
                listOf("root-battery"),
                listOf("root-settings", "global", "private_dns_mode"),
                listOf("root-exec", "id && getenforce")
            )

            for (cmd in rootCmds) {
                val (code, out) = runCli(*cmd.toTypedArray())
                assertEquals("Command failed: ${cmd.joinToString(" ")}\n$out", 0, code)
                assertTrue("Empty output for ${cmd.joinToString(" ")}", out.isNotBlank())
            }

            // Confirm root-exec delivered exact POST body
            val execCall = captured.firstOrNull { it.second == "/root/exec" }
            assertEquals("POST", execCall?.first)
            assertEquals("id && getenforce", execCall?.third)

            // Confirm ALL 17 distinct /root/* routes are registered in TermuxHttpServer.isRouteSupported
            val distinctRootRoutes = captured.map { it.second }.filter { it.startsWith("/root/") }.distinct()
            assertEquals("Expected all 17 /root/* routes hit, got $distinctRootRoutes", 17, distinctRootRoutes.size)
            val unsupported = distinctRootRoutes.filterNot { TermuxHttpServer.isRouteSupported(it) }
            assertTrue("Unsupported root routes hit: $unsupported", unsupported.isEmpty())
        } finally {
            running.set(false)
            try { serverSocket.close() } catch (_: Exception) {}
            try { serverThread.join(1000) } catch (_: Exception) {}
            tempDir.deleteRecursively()
        }
    }

    private fun handleRootStub(socket: Socket, captured: CopyOnWriteArrayList<Triple<String, String, String>>) {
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

            captured.add(Triple(method, path, body))

            val qp = mutableMapOf<String, String>()
            if (query.isNotEmpty()) {
                for (pair in query.split("&")) {
                    val kv = pair.split("=", limit = 2)
                    qp[URLDecoder.decode(kv[0], "UTF-8")] = if (kv.size > 1) URLDecoder.decode(kv[1], "UTF-8") else ""
                }
            }

            val rawBody = """{"status":"ok","path":"$path","full":"${qp["full"].orEmpty()}"}"""
            val (ct, finalBody) = OutputFormatTransformer.transform("application/json; charset=utf-8", rawBody, qp["out_fmt"] ?: qp["format"])
            val bytes = finalBody.toByteArray(Charsets.UTF_8)
            val hdr = "HTTP/1.1 200 OK\r\nContent-Type: $ct\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
            out.write(hdr.toByteArray())
            out.write(bytes)
            out.flush()
        } catch (_: Exception) {
        } finally {
            try { socket.close() } catch (_: Exception) {}
        }
    }
}
