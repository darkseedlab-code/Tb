package com.example

import com.example.server.DnsServerRouteHandler
import com.example.server.TermuxCliScriptGenerator
import com.example.server.TermuxHttpServer
import com.example.util.LocalDnsServerManager
import com.example.util.VercelDnsProjectGenerator
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedInputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.DatagramSocket
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.nio.file.Files
import java.util.Base64
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.ZipInputStream
import kotlin.concurrent.thread

/**
 * Pure-JVM & Live UDP/HTTP/Bash E2E verification suite for:
 * 1. Real RFC 1035 UDP DNS Server (custom A/AAAA/TXT/CNAME, wildcards, blocklist sinkhole)
 * 2. Real RFC 8484 Wire DoH & JSON DoH endpoints (/dns-query, /resolve)
 * 3. Ready-to-deploy Vercel Live DoH Server project ZIP generator
 * 4. All v6.1 `tbrowser` DNS CLI commands (`dns-server`, `dns-record`, `dns-block`, `doh-query`, `dns-vercel`)
 */
class LocalAndVercelDnsServerTest {

    @Test
    fun localUdpDnsServer_handlesRealUdpPacketsCustomRecordsWildcardsAndBlocklist() = runBlocking {
        // Pick an ephemeral free UDP port
        val freePort = DatagramSocket(0).use { it.localPort }
        LocalDnsServerManager.removeRecord("all")
        LocalDnsServerManager.removeBlockedDomain("all")
        LocalDnsServerManager.clearCache()

        LocalDnsServerManager.addRecord("myapp.local", "A", "10.10.20.30", 120)
        LocalDnsServerManager.addRecord("*.dev.local", "A", "127.0.0.1", 120)
        LocalDnsServerManager.addRecord("verify.local", "TXT", "hello-dns-v6", 60)
        LocalDnsServerManager.addBlockedDomain("ads.example.test")

        val started = LocalDnsServerManager.start(port = freePort, upstream = "1.1.1.1")
        assertTrue("Expected UDP DNS server running: ${started.lastError}", started.isRunning)

        try {
            // 1. Live UDP query for custom A record
            val aOut = LocalDnsServerManager.testLocalUdpQuery("myapp.local", "A")
            assertTrue("Expected 10.10.20.30 in UDP reply, got:\n$aOut", aOut.contains("10.10.20.30"))

            // 2. Live UDP query for wildcard record
            val wcOut = LocalDnsServerManager.testLocalUdpQuery("api.dev.local", "A")
            assertTrue("Expected wildcard 127.0.0.1 in UDP reply, got:\n$wcOut", wcOut.contains("127.0.0.1"))

            // 3. Live UDP query for custom TXT record
            val txtOut = LocalDnsServerManager.testLocalUdpQuery("verify.local", "TXT")
            assertTrue("Expected TXT hello-dns-v6 in UDP reply, got:\n$txtOut", txtOut.contains("hello-dns-v6"))

            // 4. Live UDP query for blocked subdomain -> sinkhole 0.0.0.0
            val blkOut = LocalDnsServerManager.testLocalUdpQuery("tracker.ads.example.test", "A")
            assertTrue("Expected sinkhole 0.0.0.0 for blocked subdomain, got:\n$blkOut", blkOut.contains("0.0.0.0"))

            // 5. RFC 8484 Wire DoH (GET ?dns=<base64url> and POST raw bytes)
            val wireQuery = LocalDnsServerManager.buildQueryPacket("myapp.local", LocalDnsServerManager.TYPE_A, 0x4242)
            val b64Url = Base64.getUrlEncoder().withoutPadding().encodeToString(wireQuery)
            val getWireReply = DnsServerRouteHandler.handleBinaryRoute("/dns-query", "GET", mapOf("dns" to b64Url), null)
            assertEquals(200, getWireReply.statusCode)
            assertEquals("application/dns-message", getWireReply.contentType)
            assertTrue(LocalDnsServerManager.summarizeWireResponse(getWireReply.bytes).contains("10.10.20.30"))

            val postWireReply = DnsServerRouteHandler.handleBinaryRoute("/dns-query", "POST", emptyMap(), wireQuery)
            assertEquals(200, postWireReply.statusCode)
            assertTrue(LocalDnsServerManager.summarizeWireResponse(postWireReply.bytes).contains("10.10.20.30"))

            // 6. JSON DoH API (/dns-query?name=...&type=A)
            val jsonResp = LocalDnsServerManager.handleJsonDnsQuery("myapp.local", "A")
            assertTrue("Expected JSON custom record answer, got: $jsonResp", jsonResp.contains("\"data\":\"10.10.20.30\""))
            val blockedJson = LocalDnsServerManager.handleJsonDnsQuery("sub.ads.example.test", "A")
            assertTrue("Expected JSON sinkhole answer, got: $blockedJson", blockedJson.contains("\"data\":\"0.0.0.0\""))
        } finally {
            LocalDnsServerManager.stop()
            LocalDnsServerManager.addRecord("tbrowser.local", "A", "127.0.0.1", 300)
        }
    }

    @Test
    fun vercelLiveDohGenerator_producesCompleteValidDeployableZip() {
        val bundle = VercelDnsProjectGenerator.generateZipBundle(
            customRecords = listOf(LocalDnsServerManager.CustomDnsRecord("portal.local", "A", "192.168.1.99", 300)),
            blockedDomains = listOf("ads.bad.example"),
            upstreamHost = "8.8.8.8"
        )
        assertEquals("vercel-dns-server.zip", bundle.filename)
        assertTrue(bundle.zipBytes.size > 1500)

        val entries = mutableMapOf<String, String>()
        ZipInputStream(ByteArrayInputStream(bundle.zipBytes)).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                entries[entry.name] = zis.readBytes().toString(Charsets.UTF_8)
                zis.closeEntry()
            }
        }

        val expected = listOf(
            "vercel-dns-server/package.json",
            "vercel-dns-server/vercel.json",
            "vercel-dns-server/dns-config.json",
            "vercel-dns-server/api/dns-query.js",
            "vercel-dns-server/api/index.js",
            "vercel-dns-server/README.md"
        )
        for (path in expected) {
            assertTrue("Missing file in Vercel ZIP: $path", entries.containsKey(path))
        }

        val cfg = entries["vercel-dns-server/dns-config.json"]!!
        assertTrue(cfg.contains("https://dns.google/dns-query"))
        assertTrue(cfg.contains("portal.local"))
        assertTrue(cfg.contains("192.168.1.99"))
        assertTrue(cfg.contains("ads.bad.example"))

        val handlerJs = entries["vercel-dns-server/api/dns-query.js"]!!
        assertTrue(handlerJs.contains("application/dns-message"))
        assertTrue(handlerJs.contains("application/dns-json"))

        // Route registration sanity check
        assertTrue(TermuxHttpServer.isRouteSupported("/dns-query"))
        assertTrue(TermuxHttpServer.isRouteSupported("/resolve"))
        assertTrue(TermuxHttpServer.isRouteSupported("/dns-server/start"))
        assertTrue(TermuxHttpServer.isRouteSupported("/dns-server/vercel/zip"))
    }

    @Test
    fun v61DnsCliCommands_executeCleanlyAndExtractVercelProject() {
        val tempDir = Files.createTempDirectory("tbrowser_dns_cli_").toFile()
        val capturedPaths = CopyOnWriteArrayList<String>()
        val serverSocket = ServerSocket(0)
        val port = serverSocket.localPort
        val running = AtomicBoolean(true)

        val serverThread = thread(isDaemon = true) {
            while (running.get() && !serverSocket.isClosed) {
                try {
                    val client = serverSocket.accept()
                    handleDnsStub(client, capturedPaths)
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

            val cmds = listOf(
                listOf("dns-server", "status", "--log"),
                listOf("dns-server", "start", "5353", "1.1.1.1"),
                listOf("dns-server", "upstream", "8.8.8.8"),
                listOf("dns-server", "logs"),
                listOf("dns-server", "test", "tbrowser.local"),
                listOf("dns-server", "stop"),
                listOf("dns-record", "add", "myapp.local", "A", "127.0.0.1"),
                listOf("dns-record", "list", "--json"),
                listOf("dns-record", "del", "myapp.local"),
                listOf("dns-block", "add", "ads.example.com"),
                listOf("dns-block", "list"),
                listOf("dns-block", "del", "ads.example.com"),
                listOf("doh-query", "tbrowser.local", "A"),
                listOf("dns-vercel", File(tempDir, "my-vercel-dns").absolutePath)
            )

            for (cmd in cmds) {
                val (code, out) = runCli(*cmd.toTypedArray())
                assertEquals("Command failed: ${cmd.joinToString(" ")}\n$out", 0, code)
                assertTrue("Empty output for ${cmd.joinToString(" ")}", out.isNotBlank())
            }

            // Verify Vercel project was extracted (or ZIP saved if unzip absent)
            val exportDir = File(tempDir, "my-vercel-dns")
            assertTrue(
                "Expected extracted api/dns-query.js or vercel-dns-server.zip in ${exportDir.listFiles()?.map { it.name }}",
                File(exportDir, "api/dns-query.js").exists() || File(exportDir, "vercel-dns-server.zip").exists()
            )

            // Verify all hit routes are supported by TermuxHttpServer
            val unsupported = capturedPaths.distinct().filterNot { TermuxHttpServer.isRouteSupported(it) }
            assertTrue("Unsupported routes hit by DNS CLI: $unsupported", unsupported.isEmpty())
        } finally {
            running.set(false)
            try { serverSocket.close() } catch (_: Exception) {}
            try { serverThread.join(1000) } catch (_: Exception) {}
            tempDir.deleteRecursively()
        }
    }

    private fun handleDnsStub(socket: Socket, capturedPaths: CopyOnWriteArrayList<String>) {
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
            val qp = mutableMapOf<String, String>()
            if (query.isNotEmpty()) {
                for (pair in query.split("&")) {
                    val kv = pair.split("=", limit = 2)
                    qp[URLDecoder.decode(kv[0], "UTF-8")] = if (kv.size > 1) URLDecoder.decode(kv[1], "UTF-8") else ""
                }
            }

            if (path == "/dns-server/vercel/zip") {
                val zip = VercelDnsProjectGenerator.generateZipBundle().zipBytes
                val hdr = "HTTP/1.1 200 OK\r\nContent-Type: application/zip\r\nContent-Length: ${zip.size}\r\nConnection: close\r\n\r\n"
                out.write(hdr.toByteArray())
                out.write(zip)
                out.flush()
                return
            }

            val body = """{"status":"ok","path":"$path"}"""
            val bytes = body.toByteArray(Charsets.UTF_8)
            val hdr = "HTTP/1.1 200 OK\r\nContent-Type: application/json; charset=utf-8\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
            out.write(hdr.toByteArray())
            out.write(bytes)
            out.flush()
        } catch (_: Exception) {
        } finally {
            try { socket.close() } catch (_: Exception) {}
        }
    }
}
