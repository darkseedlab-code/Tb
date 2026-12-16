package com.example

import com.example.server.NetHunterRouteHandler
import com.example.server.TermuxCliScriptGenerator
import com.example.server.TermuxHttpServer
import com.example.util.NetHunterChrootManager
import com.example.util.NetHunterExtendedTools
import com.example.util.OutputFormatTransformer
import com.example.util.ProxifyBridgeManager
import com.example.util.RootToolsManager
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
import java.net.URLDecoder
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/**
 * Pure-JVM & Live Bash E2E verification suite for v6.3 Kali NetHunter Chroot Bridge & Manager.
 */
class NetHunterChrootVerificationTest {

    @Test
    fun validatorsAndBuilders_protectPathsPackagesServicesAndQuoteSafely() {
        // Path validator
        assertTrue(NetHunterChrootManager.isValidChrootPath("/data/local/nhsystem/kali-arm64"))
        assertTrue(NetHunterChrootManager.isValidChrootPath("/data/local/nhsystem/kalifs"))
        assertFalse(NetHunterChrootManager.isValidChrootPath("relative/path"))
        assertFalse(NetHunterChrootManager.isValidChrootPath("/data/../etc"))
        assertFalse(NetHunterChrootManager.isValidChrootPath("/data/local/nh;rm -rf /"))

        // Package & service validators
        assertTrue(NetHunterChrootManager.isValidPackageToken("python3-pip"))
        assertTrue(NetHunterChrootManager.isValidPackageToken("libssl3"))
        assertFalse(NetHunterChrootManager.isValidPackageToken("curl;whoami"))
        assertFalse(NetHunterChrootManager.isValidPackageToken("-rf"))

        assertTrue(NetHunterChrootManager.isValidServiceName("postgresql"))
        assertTrue(NetHunterChrootManager.isValidServiceName("ssh"))
        assertFalse(NetHunterChrootManager.isValidServiceName("ssh && id"))

        // Single quoting & chroot command builder (with busybox/toybox fallback)
        assertEquals("'hello '\"'\"'kali'\"'\"''", NetHunterChrootManager.shellSingleQuote("hello 'kali'"))
        val execCmd = NetHunterChrootManager.buildChrootExecCommand("/data/local/nhsystem/kali-arm64", "uname -a")
        assertTrue(execCmd.contains("CHROOT_BIN=") && execCmd.contains("'/data/local/nhsystem/kali-arm64' /usr/bin/env -i"))
        assertTrue(execCmd.contains("'uname -a'"))

        // bootkali & /proc/mounts chroot extractors
        assertEquals(
            "/data/local/nhsystem/kalifs",
            NetHunterChrootManager.extractChrootFromBootkali("mnt=/data/local/nhsystem/kalifs\nexport PATH=/usr/bin")
        )
        assertEquals(
            "/data/local/kali-custom",
            NetHunterChrootManager.extractChrootFromProcMounts("proc /data/local/kali-custom/proc proc rw 0 0")
        )

        // Mount table parser
        val procMounts = """
            proc /data/local/nhsystem/kali-arm64/proc proc rw,relatime 0 0
            sysfs /data/local/nhsystem/kali-arm64/sys sysfs rw,relatime 0 0
            tmpfs /data/local/nhsystem/kali-arm64/dev tmpfs rw,nosuid 0 0
            devpts /data/local/nhsystem/kali-arm64/dev/pts devpts rw 0 0
            /dev/fuse /data/local/nhsystem/kali-arm64/sdcard fuse rw 0 0
        """.trimIndent()
        val parsed = NetHunterChrootManager.parseMountsForChroot(procMounts, "/data/local/nhsystem/kali-arm64")
        assertEquals(5, parsed.activeCount)
        assertTrue(parsed.isCoreMounted)
        assertTrue(parsed.proc && parsed.sys && parsed.dev && parsed.devPts && parsed.sdcard)

        // Mount & Umount scripts
        val mScript = NetHunterChrootManager.buildMountScript("/data/local/nhsystem/kali-arm64")
        assertTrue(mScript.contains("mount -t proc proc"))
        assertTrue(mScript.contains("mount -o bind /dev"))
        assertTrue(mScript.contains("/sdcard"))

        val uScript = NetHunterChrootManager.buildUmountScript("/data/local/nhsystem/kali-arm64")
        assertTrue(uScript.contains("umount") && uScript.contains("umount -l"))
    }

    @Test
    fun netHunterManagerAndRoutes_workWithSimulatedKaliChroot() = runBlocking {
        val originalRunner = RootToolsManager.commandRunner
        val chroot = "/data/local/nhsystem/kali-arm64"
        NetHunterChrootManager.setCustomChrootPath("auto")

        RootToolsManager.commandRunner = RootToolsManager.CommandRunner { cmd, asRoot, _ ->
            when {
                cmd.contains("for d in") && cmd.contains("kali-arm64") ->
                    RootToolsManager.ExecResult(0, chroot, "", 3, asRoot)
                cmd.contains("/proc/mounts") ->
                    RootToolsManager.ExecResult(
                        0,
                        "proc $chroot/proc proc rw 0 0\nsysfs $chroot/sys sysfs rw 0 0\ntmpfs $chroot/dev tmpfs rw 0 0\n",
                        "",
                        3,
                        asRoot
                    )
                cmd.contains("bootkali") -> RootToolsManager.ExecResult(0, "/system/bin/bootkali", "", 2, asRoot)
                cmd.contains("/etc/os-release") -> RootToolsManager.ExecResult(0, "PRETTY_NAME=\"Kali GNU/Linux Rolling\"", "", 2, asRoot)
                cmd.contains("/usr/local/bin/tbrowser") && cmd.contains("CLI_VERSION") ->
                    RootToolsManager.ExecResult(0, TermuxCliScriptGenerator.CLI_VERSION, "", 2, asRoot)
                cmd.contains("/etc/resolv.conf") && cmd.contains("grep") ->
                    RootToolsManager.ExecResult(0, "nameserver 1.1.1.1 nameserver 8.8.8.8", "", 2, asRoot)
                cmd.contains("base64 -d") && cmd.contains("tbrowser") ->
                    RootToolsManager.ExecResult(0, "-rwxr-xr-x 1 root root 89K $chroot/usr/local/bin/tbrowser", "", 5, asRoot)
                cmd.contains("resolv.conf") && cmd.contains("nameserver 1.1.1.1") ->
                    RootToolsManager.ExecResult(0, "nameserver 1.1.1.1\nnameserver 8.8.8.8", "", 3, asRoot)
                cmd.contains("uname -a") ->
                    RootToolsManager.ExecResult(0, "Linux kali 6.1.75-nethunter aarch64 GNU/Linux", "", 4, asRoot)
                else -> RootToolsManager.ExecResult(0, "ok: $cmd", "", 3, asRoot)
            }
        }

        try {
            val st = NetHunterChrootManager.getChrootStatus()
            assertTrue(st.chrootExists)
            assertEquals(chroot, st.detectedPath)
            assertTrue(st.bootkaliAvailable)
            assertTrue(st.mounts.isCoreMounted)
            assertTrue(st.cliInstalledInChroot)
            assertTrue(st.osRelease.contains("Kali GNU/Linux Rolling"))
            assertTrue(st.jsonOutput.contains("\"detected\":true"))
            assertTrue(st.formattedText.contains("/usr/local/bin/tbrowser"))

            val cliInstall = NetHunterChrootManager.installCliIntoChroot(8765)
            assertTrue(cliInstall.contains("Installed tbrowser"))

            val dnsOk = NetHunterChrootManager.syncChrootDns("1.1.1.1", "8.8.8.8")
            assertTrue(dnsOk.contains("1.1.1.1"))
            val dnsBad = NetHunterChrootManager.syncChrootDns("999.999.1.1", "8.8.8.8")
            assertTrue(dnsBad.contains("Invalid nameserver"))

            val badPkg = NetHunterChrootManager.installChrootPackage("curl;rm -rf /")
            assertTrue(badPkg.contains("Invalid"))

            val badSvc = NetHunterChrootManager.manageChrootService("start", "ssh;id")
            assertTrue(badSvc.contains("Invalid"))

            // Route handler checks
            val rStatus = NetHunterRouteHandler.handle("/nh/status", mapOf("out_fmt" to "json"), null, 8765)
            assertEquals(200, rStatus.statusCode)
            assertTrue(rStatus.body.contains("Kali GNU/Linux Rolling"))

            // Destructive command blocked with 403 inside chroot too
            val rBlocked = NetHunterRouteHandler.handle("/nh/exec", emptyMap(), "rm -rf /", 8765)
            assertEquals(403, rBlocked.statusCode)
            assertFalse(rBlocked.isSuccess)

            // Safe kali command succeeds with 200
            val rExec = NetHunterRouteHandler.handle("/nh/exec", mapOf("out_fmt" to "json"), "uname -a", 8765)
            assertEquals(200, rExec.statusCode)
            assertTrue(rExec.body.contains("Linux kali"))

            // Extended v6.4 validators
            assertTrue(NetHunterExtendedTools.isValidVenvName("work-env_1"))
            assertFalse(NetHunterExtendedTools.isValidVenvName("bad;rm -rf /"))
            assertTrue(NetHunterExtendedTools.isValidSearchToken("python3-pip"))
            assertFalse(NetHunterExtendedTools.isValidSearchToken("jq;id"))
            assertTrue(NetHunterExtendedTools.isValidSafeFileName("notes/report.txt"))
            assertFalse(NetHunterExtendedTools.isValidSafeFileName("../etc/passwd"))
            assertFalse(NetHunterExtendedTools.isValidSafeFileName("/abs/path"))
            assertTrue(NetHunterExtendedTools.isValidBackupDestDir("/sdcard/TermuxBrowser/nh_backups"))
            assertFalse(NetHunterExtendedTools.isValidBackupDestDir("/sdcard/../etc"))

            // Extended v6.4 tools & routes with simulated chroot
            val rBoot = NetHunterRouteHandler.handle("/nh/boot", emptyMap(), null, 8765)
            assertEquals(200, rBoot.statusCode)
            assertTrue(rBoot.body.contains("Full Bootstrap Complete"))

            val rSys = NetHunterRouteHandler.handle("/nh/sysinfo", emptyMap(), null, 8765)
            assertEquals(200, rSys.statusCode)
            val rPorts = NetHunterRouteHandler.handle("/nh/ports", emptyMap(), null, 8765)
            assertEquals(200, rPorts.statusCode)
            val rKex = NetHunterRouteHandler.handle("/nh/kex", mapOf("action" to "status"), null, 8765)
            assertEquals(200, rKex.statusCode)
            val rSsh = NetHunterRouteHandler.handle("/nh/ssh", mapOf("action" to "status"), null, 8765)
            assertEquals(200, rSsh.statusCode)
            val rVenvBad = NetHunterRouteHandler.handle("/nh/venv", mapOf("action" to "create", "name" to "bad;id"), null, 8765)
            assertTrue(rVenvBad.body.contains("Invalid venv name"))
            val rShareBad = NetHunterRouteHandler.handle("/nh/share", mapOf("action" to "push", "file" to "../etc/shadow"), null, 8765)
            assertTrue(rShareBad.body.contains("Invalid filename"))
            val rCookies = NetHunterRouteHandler.handle(
                path = "/nh/sync-cookies",
                queryParams = mapOf("url" to "https://example.com"),
                payload = null,
                serverPort = 8765,
                cookieExporter = { u -> (u ?: "https://example.com") to "# Netscape HTTP Cookie File\n.example.com\tTRUE\t/\tTRUE\t0\tsid\tabc123\n" }
            )
            assertEquals(200, rCookies.statusCode)
            assertTrue(rCookies.body.contains("Cookies Synced: 1") && rCookies.body.contains("tbrowser_cookies.txt"))

            val rBackup = NetHunterRouteHandler.handle("/nh/backup", emptyMap(), null, 8765)
            assertEquals(200, rBackup.statusCode)

            val rScan = NetHunterRouteHandler.handle("/nh/scan", emptyMap(), null, 8765)
            assertEquals(200, rScan.statusCode)
            assertTrue(rScan.body.contains("Deep Scan & Root Diagnostics"))

            // Custom path override validation
            val rBadPath = NetHunterRouteHandler.handle("/nh/set-path", mapOf("path" to "relative/dir"), null, 8765)
            assertEquals(400, rBadPath.statusCode)
            val rGoodPath = NetHunterRouteHandler.handle("/nh/set-path", mapOf("path" to "/data/local/nhsystem/kalifs"), null, 8765)
            assertEquals(200, rGoodPath.statusCode)
            NetHunterChrootManager.setCustomChrootPath("auto")
        } finally {
            NetHunterChrootManager.setCustomChrootPath("auto")
            RootToolsManager.commandRunner = originalRunner
        }
        Unit
    }

    @Test
    fun all11V63NetHunterCliCommands_andChrootEnvironmentExecution_succeedCleanly() {
        val tempDir = Files.createTempDirectory("tbrowser_v63_nh_").toFile()
        val captured = CopyOnWriteArrayList<Triple<String, String, String>>()
        val serverSocket = ServerSocket(0)
        val port = serverSocket.localPort
        val running = AtomicBoolean(true)

        val serverThread = thread(isDaemon = true) {
            while (running.get() && !serverSocket.isClosed) {
                try {
                    val client = serverSocket.accept()
                    handleNhStub(client, captured, port)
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

            // bash -n syntax check
            val syn = ProcessBuilder("bash", "-n", cliFile.absolutePath).redirectErrorStream(true).start()
            val synOut = syn.inputStream.bufferedReader().readText()
            assertTrue("bash -n timeout", syn.waitFor(10, TimeUnit.SECONDS))
            assertEquals("CLI bash syntax error:\n$synOut", 0, syn.exitValue())

            fun runCli(clearPrefix: Boolean = false, vararg args: String): Pair<Int, String> {
                val pb = ProcessBuilder(listOf("bash", cliFile.absolutePath) + args)
                    .directory(tempDir)
                    .redirectErrorStream(true)
                pb.environment()["TBROWSER_PORT"] = port.toString()
                pb.environment()["TBROWSER_HOST"] = "127.0.0.1"
                if (clearPrefix) {
                    pb.environment().remove("PREFIX")
                }
                val proc = pb.start()
                proc.outputStream.close()
                val out = proc.inputStream.bufferedReader().readText()
                assertTrue("Timed out: ${args.joinToString(" ")}", proc.waitFor(15, TimeUnit.SECONDS))
                return proc.exitValue() to out
            }

            // 1. Run help inside simulated Kali NetHunter Chroot (PREFIX unset!)
            val (helpCode, helpOut) = runCli(true, "help")
            assertEquals(0, helpCode)
            assertTrue(helpOut.contains("v6.9.0"))
            assertTrue(helpOut.contains("Kali NetHunter Chroot Ultra Suite"))
            assertTrue(helpOut.contains("nh-enter"))
            assertTrue(helpOut.contains("update-config"))
            assertTrue(helpOut.contains("Proxify + Tinyproxy Target-Website Capture Bridge"))

            // 2. Run ALL 28 NetHunter CLI commands + aliases (also with PREFIX unset!)
            val nhCmds = listOf(
                listOf("nh-status", "--log"),
                listOf("kali-status", "--json"),
                listOf("nh-scan"),
                listOf("nh-boot", "1.1.1.1", "8.8.8.8"),
                listOf("nh-mount"),
                listOf("nh-umount"),
                listOf("nh-install-cli"),
                listOf("nh-dns-sync", "1.1.1.1", "8.8.8.8"),
                listOf("nh-tools", "--table"),
                listOf("nh-sysinfo", "--log"),
                listOf("nh-ps", "bash"),
                listOf("nh-ports"),
                listOf("nh-users"),
                listOf("nh-env"),
                listOf("nh-update"),
                listOf("nh-install", "curl", "jq"),
                listOf("nh-apt-search", "jq"),
                listOf("nh-apt-remove", "htop"),
                listOf("nh-apt-clean"),
                listOf("nh-repos", "list"),
                listOf("nh-service", "status", "ssh"),
                listOf("nh-kex", "status"),
                listOf("nh-ssh", "status"),
                listOf("nh-venv", "pip", "work", "requests"),
                listOf("nh-share", "ls"),
                listOf("nh-sync-cookies", "https://example.com"),
                listOf("nh-backup"),
                listOf("nh-path", "/data/local/nhsystem/kali-arm64"),
                listOf("kali", "uname -a && id")
            )

            for (cmd in nhCmds) {
                val (code, out) = runCli(true, *cmd.toTypedArray())
                assertEquals("Command failed: ${cmd.joinToString(" ")}\n$out", 0, code)
                assertTrue("Empty output for ${cmd.joinToString(" ")}", out.isNotBlank())
            }

            // Confirm `kali` / `nh-exec` sent exact POST body
            val execCall = captured.firstOrNull { it.second == "/nh/exec" }
            assertEquals("POST", execCall?.first)
            assertEquals("uname -a && id", execCall?.third)

            // Also exercise all v6.8 Proxify CLI commands end-to-end (including target website capture!)
            val proxifyCmds = listOf(
                listOf("proxify", "status", "--json"),
                listOf("proxify", "capture", "example.com", "--no-open"),
                listOf("proxify", "target", "example.com"),
                listOf("proxify", "on", "127.0.0.1:8080", "example.com"),
                listOf("proxify", "off"),
                listOf("proxify", "start", "127.0.0.1:8080", "http://127.0.0.1:8888", "/root/proxify_logs", "example.com"),
                listOf("proxify", "logs", "50", "example.com"),
                listOf("proxify", "search", "Authorization", "example.com"),
                listOf("proxify", "domains"),
                listOf("proxify", "export", "example.com", "/sdcard/TermuxBrowser/proxify_exports"),
                listOf("proxify", "dump", "req_001.txt", "example.com"),
                listOf("proxify", "clear", "example.com"),
                listOf("proxify", "ca"),
                listOf("proxify", "stop")
            )
            for (cmd in proxifyCmds) {
                val (code, out) = runCli(true, *cmd.toTypedArray())
                assertEquals("Proxify command failed: ${cmd.joinToString(" ")}\n$out", 0, code)
                assertTrue("Empty output for ${cmd.joinToString(" ")}", out.isNotBlank())
            }

            // Confirm ALL 40 distinct /nh/... routes (28 core + 12 proxify) were hit and registered
            val distinctNhRoutes = captured.map { it.second }.filter { it.startsWith("/nh/") }.distinct()
            assertEquals("Expected all 40 /nh/... routes hit, got $distinctNhRoutes", 40, distinctNhRoutes.size)
            val unsupported = distinctNhRoutes.filterNot { TermuxHttpServer.isRouteSupported(it) }
            assertTrue("Unsupported NetHunter routes hit: $unsupported", unsupported.isEmpty())
        } finally {
            running.set(false)
            try { serverSocket.close() } catch (_: Exception) {}
            try { serverThread.join(1000) } catch (_: Exception) {}
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun otaUpdateConfigAndCliOnlyUpdate_workEndToEnd() {
        val tempDir = Files.createTempDirectory("tbrowser_v66_ota_").toFile()
        val captured = CopyOnWriteArrayList<Triple<String, String, String>>()
        val serverSocket = ServerSocket(0)
        val port = serverSocket.localPort
        val running = AtomicBoolean(true)

        val serverThread = thread(isDaemon = true) {
            while (running.get() && !serverSocket.isClosed) {
                try {
                    val client = serverSocket.accept()
                    handleNhStub(client, captured, port)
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
            val confFile = File(tempDir, "ota.conf")

            fun runOta(extraEnv: Map<String, String> = emptyMap(), vararg args: String): Pair<Int, String> {
                val pb = ProcessBuilder(listOf("bash", cliFile.absolutePath) + args)
                    .directory(tempDir)
                    .redirectErrorStream(true)
                pb.environment()["TBROWSER_PORT"] = port.toString()
                pb.environment()["TBROWSER_HOST"] = "127.0.0.1"
                pb.environment()["TBROWSER_UPDATE_CONF"] = confFile.absolutePath
                pb.environment()["TBROWSER_DISABLE_GH"] = "1"
                pb.environment().remove("PREFIX")
                for ((k, v) in extraEnv) {
                    pb.environment()[k] = v
                }
                val proc = pb.start()
                proc.outputStream.close()
                val out = proc.inputStream.bufferedReader().readText()
                assertTrue("Timed out: ${args.joinToString(" ")}", proc.waitFor(15, TimeUnit.SECONDS))
                return proc.exitValue() to out
            }

            // 1. Show when unconfigured
            val (c0, o0) = runOta(emptyMap(), "update-config", "show")
            assertEquals(0, c0)
            assertTrue("Expected unconfigured prompt, got:\n$o0", o0.contains("No OTA update config set yet"))

            // 2. Save GitHub URL with .git suffix + PAT token -> normalized to owner/repo
            val (c1, o1) = runOta(emptyMap(), "update-config", "https://github.com/demo-user/termux-browser.git", "ghp_secret123456789")
            assertEquals("update-config save failed:\n$o1", 0, c1)
            assertTrue("Config file should exist", confFile.exists())
            val confText = confFile.readText()
            assertTrue("Expected normalized repo in conf, got:\n$confText", confText.contains("TBROWSER_REPO=\"demo-user/termux-browser\""))
            assertTrue("Expected token stored in conf", confText.contains("TBROWSER_GH_TOKEN=\"ghp_secret123456789\""))

            // 3. Show masks token and never prints full secret
            val (c2, o2) = runOta(emptyMap(), "update-config", "show")
            assertEquals(0, c2)
            assertTrue("Expected repo in show output:\n$o2", o2.contains("demo-user/termux-browser"))
            assertTrue("Expected masked token in show output:\n$o2", o2.contains("ghp_se********"))
            assertFalse("Token secret leaked in show output:\n$o2", o2.contains("secret123456789"))

            // 4. Reject invalid repo input when gh is not active
            val (cBad, oBad) = runOta(emptyMap(), "update-config", "invalid_single_token")
            assertEquals(1, cBad)
            assertTrue(oBad.contains("Invalid repo or APK URL"))

            // 5. `update --cli-only` updates CLI script cleanly from stub `/cli.sh`
            val (cUpd, oUpd) = runOta(emptyMap(), "update", "--cli-only")
            assertEquals("update --cli-only failed:\n$oUpd", 0, cUpd)
            assertTrue("Expected updated version v6.9.0 in output:\n$oUpd", oUpd.contains("v6.9.0"))
            assertTrue("Expected /cli.sh to be fetched", captured.any { it.second == "/cli.sh" })

            // 6. Test logged-in Termux `gh` CLI native zero-token flow!
            val fakeBinDir = File(tempDir, "fake_bin").apply { mkdirs() }
            File(fakeBinDir, "gh").apply {
                writeText(
                    """#!/usr/bin/env bash
case "$1 $2" in
  "auth status") exit 0 ;;
  "auth token") echo "gho_fake_session_token"; exit 0 ;;
  "api user") echo "nitindev"; exit 0 ;;
  "repo list") printf "nitindev/other-app\nnitindev/termux-browser\n"; exit 0 ;;
  "release view") exit 0 ;;
  "release download")
    out_file=""
    while [ $# -gt 0 ]; do
      if [ "$1" = "-O" ]; then out_file="$2"; shift 2; else shift; fi
    done
    printf '{"commit":"abcdef1234567890","shortCommit":"abcdef1","cliVersion":"6.6.1","builtAt":"2026-12-13T18:30:00Z"}\n' > "${'$'}out_file"
    exit 0
    ;;
esac
exit 1
"""
                )
                setExecutable(true)
            }
            val ghEnv = mapOf(
                "TBROWSER_DISABLE_GH" to "0",
                "PATH" to "${fakeBinDir.absolutePath}:${System.getenv("PATH") ?: "/usr/bin:/bin"}"
            )

            // 6a. `update-config auto` discovers repo via logged-in `gh` CLI (zero token!)
            val (cAuto, oAuto) = runOta(ghEnv, "update-config", "auto")
            assertEquals("update-config auto failed:\n$oAuto", 0, cAuto)
            assertTrue("Expected auto-detected repo:\n$oAuto", confFile.readText().contains("TBROWSER_REPO=\"nitindev/termux-browser\""))
            assertTrue("Expected gh CLI auth confirmation:\n$oAuto", oAuto.contains("Termux 'gh' CLI"))

            // 6b. `update-config <repo-only>` auto-prefixes @nitindev/ via `gh api user`
            val (cShort, oShort) = runOta(ghEnv, "update-config", "my-browser")
            assertEquals("update-config short repo failed:\n$oShort", 0, cShort)
            assertTrue(confFile.readText().contains("TBROWSER_REPO=\"nitindev/my-browser\""))

            // 6c. `update-config show` reports logged-in gh CLI
            val (cShowGh, oShowGh) = runOta(ghEnv, "update-config", "show")
            assertEquals(0, cShowGh)
            assertTrue("Expected gh logged in banner:\n$oShowGh", oShowGh.contains("Logged in (@nitindev"))

            // 6d. `update --check` pulls latest-meta.json via `gh release download`
            val (cChk, oChk) = runOta(ghEnv, "update", "--check")
            assertEquals("update --check failed:\n$oChk", 0, cChk)
            assertTrue("Expected gh CLI auth method:\n$oChk", oChk.contains("gh CLI (logged in)"))
            assertTrue("Expected remote short commit abcdef1:\n$oChk", oChk.contains("abcdef1"))

            // 7. `update-config clear` removes config file
            val (cClr, oClr) = runOta(emptyMap(), "update-config", "clear")
            assertEquals(0, cClr)
            assertFalse("Config file should be deleted after clear", confFile.exists())
            assertTrue(oClr.contains("Cleared OTA update config"))
        } finally {
            running.set(false)
            try { serverSocket.close() } catch (_: Exception) {}
            try { serverThread.join(1000) } catch (_: Exception) {}
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun proxifyBridgeManagerAndRoutes_workSafelyWithSimulatedChrootAndProxyApplier() = runBlocking {
        // Validators
        assertEquals("127.0.0.1" to 8080, ProxifyBridgeManager.parseHostPort("127.0.0.1:8080"))
        assertEquals("127.0.0.1" to 8080, ProxifyBridgeManager.parseHostPort("http://127.0.0.1:8080/"))
        assertEquals(null, ProxifyBridgeManager.parseHostPort("127.0.0.1;rm -rf /"))
        assertTrue(ProxifyBridgeManager.isValidUpstreamUrl("http://127.0.0.1:8888"))
        assertTrue(ProxifyBridgeManager.isValidUpstreamUrl("none"))
        assertFalse(ProxifyBridgeManager.isValidUpstreamUrl("http://127.0.0.1:8888;whoami"))
        assertTrue(ProxifyBridgeManager.isSafeClearDir("/root/proxify_logs"))
        assertFalse(ProxifyBridgeManager.isSafeClearDir("/"))
        assertFalse(ProxifyBridgeManager.isSafeClearDir("/root"))
        assertFalse(ProxifyBridgeManager.isSafeClearDir("/root/../etc"))
        assertTrue(ProxifyBridgeManager.isValidSavedFileName("example.com/req_001.txt"))
        assertFalse(ProxifyBridgeManager.isValidSavedFileName("../../etc/passwd"))

        // Target-domain normalization, matching & per-site log dir validators (v6.8)
        assertEquals("example.com", ProxifyBridgeManager.normalizeTargetDomain("https://Example.COM:8443/login?a=1"))
        assertEquals("api.example.com", ProxifyBridgeManager.normalizeTargetDomain("*.api.example.com"))
        assertEquals("", ProxifyBridgeManager.normalizeTargetDomain("all"))
        assertEquals(null, ProxifyBridgeManager.normalizeTargetDomain("example.com;rm -rf /"))
        assertTrue(ProxifyBridgeManager.matchesTargetDomain("example.com", "example.com"))
        assertTrue(ProxifyBridgeManager.matchesTargetDomain("api.example.com", "example.com"))
        assertFalse(ProxifyBridgeManager.matchesTargetDomain("notexample.com", "example.com"))
        assertFalse(ProxifyBridgeManager.matchesTargetDomain("google.com", "example.com"))
        assertEquals("/root/proxify_logs/example.com", ProxifyBridgeManager.resolveScopedLogDir("/root/proxify_logs", "example.com"))

        val origApplier = ProxifyBridgeManager.webViewProxyApplier
        val origProbe = ProxifyBridgeManager.tcpProbe
        val origRunner = RootToolsManager.commandRunner

        var appliedEnabled = false
        var appliedHost = ""
        var appliedPort = 0
        var appliedTarget = ""

        ProxifyBridgeManager.webViewProxyApplier = ProxifyBridgeManager.WebViewProxyApplier { enabled, host, port, targetDomain ->
            appliedEnabled = enabled
            appliedHost = host
            appliedPort = port
            appliedTarget = targetDomain
            Triple(true, targetDomain.isNotBlank(), "simulated")
        }
        ProxifyBridgeManager.tcpProbe = ProxifyBridgeManager.TcpProbe { _, port, _ ->
            port == 8080 || port == 8888
        }
        RootToolsManager.commandRunner = RootToolsManager.CommandRunner { cmd, asRoot, _ ->
            when {
                cmd.contains("for d in") && cmd.contains("kali-arm64") ->
                    RootToolsManager.ExecResult(0, "/data/local/nhsystem/kali-armhf", "", 2, asRoot)
                cmd.contains("PPID=") ->
                    RootToolsManager.ExecResult(0, "PPID=4242\nTPID=4141\nCOUNT=12\nSIZE=180K\n---LIVE---\n2026/12/14 INFO: resp 200 OK", "", 3, asRoot)
                cmd.contains("grep -rnIFa") ->
                    RootToolsManager.ExecResult(0, "/root/proxify_logs/example.com/req_001.txt:3:Authorization: Bearer demo", "", 3, asRoot)
                cmd.contains("Captured Target Websites") ->
                    RootToolsManager.ExecResult(0, "=== Captured Target Websites in /root/proxify_logs ===\n  🎯 example.com  ->  12 files (180K)", "", 3, asRoot)
                cmd.contains("tar -czf") ->
                    RootToolsManager.ExecResult(0, "✅ Exported 12 captured files -> /sdcard/TermuxBrowser/proxify_exports/proxify_example_com_20261215.tar.gz (180K)", "", 4, asRoot)
                else ->
                    RootToolsManager.ExecResult(0, "HTTP Proxy Listening on 127.0.0.1:8080", "", 4, asRoot)
            }
        }

        try {
            // 1. One-shot target website capture (example.com ONLY -> /root/proxify_logs/example.com)
            val rCapture = NetHunterRouteHandler.handle(
                "/nh/proxify/capture",
                mapOf("domain" to "https://example.com/dashboard", "addr" to "127.0.0.1:8080", "upstream" to "http://127.0.0.1:8888"),
                null,
                8765
            )
            assertEquals(200, rCapture.statusCode)
            assertTrue("Expected browser routed ON for example.com", appliedEnabled && appliedHost == "127.0.0.1" && appliedPort == 8080 && appliedTarget == "example.com")
            assertTrue(ProxifyBridgeManager.isBrowserProxyActive())
            assertEquals("example.com", ProxifyBridgeManager.state.value.targetDomain)
            assertEquals("/root/proxify_logs/example.com", ProxifyBridgeManager.state.value.logDir)

            // OkHttp ProxySelector routes ONLY example.com (+ subdomains) to Proxify; bypasses google.com & localhost!
            assertEquals(java.net.Proxy.Type.HTTP, ProxifyBridgeManager.okHttpProxySelector.select(java.net.URI("https://example.com/api")).first().type())
            assertEquals(java.net.Proxy.Type.HTTP, ProxifyBridgeManager.okHttpProxySelector.select(java.net.URI("https://api.example.com/v2")).first().type())
            assertEquals(java.net.Proxy.NO_PROXY, ProxifyBridgeManager.okHttpProxySelector.select(java.net.URI("https://google.com/")).first())
            assertEquals(java.net.Proxy.NO_PROXY, ProxifyBridgeManager.okHttpProxySelector.select(java.net.URI("http://127.0.0.1:8765/status")).first())

            // Status route returns JSON with targetDomain & savedCount=12
            val rStatus = NetHunterRouteHandler.handle("/nh/proxify/status", mapOf("out_fmt" to "json"), null, 8765)
            assertEquals(200, rStatus.statusCode)
            assertTrue(rStatus.body.contains("\"browserRouted\":true"))
            assertTrue(rStatus.body.contains("\"targetDomain\":\"example.com\""))
            assertTrue(rStatus.body.contains("\"savedCount\":12"))

            // Search, domains & export routes work cleanly
            val rSearch = NetHunterRouteHandler.handle("/nh/proxify/search", mapOf("q" to "Authorization", "domain" to "example.com"), null, 8765)
            assertEquals(200, rSearch.statusCode)
            assertTrue(rSearch.body.contains("Authorization: Bearer demo"))

            val rDomains = NetHunterRouteHandler.handle("/nh/proxify/domains", emptyMap(), null, 8765)
            assertEquals(200, rDomains.statusCode)
            assertTrue(rDomains.body.contains("example.com"))

            val rExport = NetHunterRouteHandler.handle("/nh/proxify/export", mapOf("domain" to "example.com"), null, 8765)
            assertEquals(200, rExport.statusCode)
            assertTrue(rExport.body.contains("Exported 12 captured files"))

            // Switch target scope to 'all' websites dynamically
            val rTargetAll = NetHunterRouteHandler.handle("/nh/proxify/target", mapOf("domain" to "all"), null, 8765)
            assertEquals(200, rTargetAll.statusCode)
            assertEquals("", appliedTarget)
            assertEquals(java.net.Proxy.Type.HTTP, ProxifyBridgeManager.okHttpProxySelector.select(java.net.URI("https://google.com/")).first().type())

            // Unsafe clear path rejected with 400
            val rBadClear = NetHunterRouteHandler.handle("/nh/proxify/clear", mapOf("log_dir" to "/root"), null, 8765)
            assertEquals(400, rBadClear.statusCode)

            // Stop stack disables browser routing cleanly
            val rStop = NetHunterRouteHandler.handle("/nh/proxify/stop", emptyMap(), null, 8765)
            assertEquals(200, rStop.statusCode)
            assertFalse(appliedEnabled)
            assertFalse(ProxifyBridgeManager.isBrowserProxyActive())
        } finally {
            ProxifyBridgeManager.disableBrowserProxy()
            ProxifyBridgeManager.webViewProxyApplier = origApplier
            ProxifyBridgeManager.tcpProbe = origProbe
            RootToolsManager.commandRunner = origRunner
        }
        Unit
    }

    @Test
    fun regressionFixes_v69_zshGlobFree_mountedChrootPriority_reactPicker_trafficHistory_caConfig() = runBlocking {
        // 1. Generated CLI script must NOT contain unquoted /data/local/nhsystem/* globs (prevents zsh nomatch)
        val cliScript = TermuxCliScriptGenerator.generateTermuxBashCliScript(8765)
        assertEquals("6.9.0", TermuxCliScriptGenerator.CLI_VERSION)
        assertFalse("Unquoted /data/local/nhsystem/* glob must not appear in CLI script", cliScript.contains("/data/local/nhsystem/*"))
        assertTrue("CLI should prefer kali-chroot check when /data/data/com.termux/files/usr/bin is absent", cliScript.contains("[ ! -d \"/data/data/com.termux/files/usr/bin\" ]"))
        assertTrue("CLI grep on logs must include -a binary-safe flag", cliScript.contains("grep -a --line-buffered -iF") && cliScript.contains("grep -rnIFa"))
        assertTrue("eval-file must support custom --async timeout parameter", cliScript.contains("eval/async?timeout="))

        // 2. Active mounted chroot in /proc/mounts takes priority over unmounted chroot list
        val origRunner = RootToolsManager.commandRunner
        try {
            RootToolsManager.commandRunner = RootToolsManager.CommandRunner { cmd, asRoot, _ ->
                when {
                    cmd.contains("cat /proc/mounts") ->
                        RootToolsManager.ExecResult(0, "proc /data/local/nhsystem/kalifs/proc proc rw 0 0\n", "", 1, asRoot)
                    cmd.contains("if [ -d '/data/local/nhsystem/kalifs'/usr/bin") ->
                        RootToolsManager.ExecResult(0, "FOUND", "", 1, asRoot)
                    else ->
                        RootToolsManager.ExecResult(0, "", "", 1, asRoot)
                }
            }
            val detected = NetHunterChrootManager.detectChrootPath()
            assertEquals("/data/local/nhsystem/kalifs", detected)
        } finally {
            RootToolsManager.commandRunner = origRunner
        }

        // 3. ProToolsManager smart picker skips aria-hidden="true" and uses React native prototype setter
        val fillJs = com.example.util.ProToolsManager.buildSmartFillInputJs("textarea", "hello")
        assertTrue(fillJs.contains("__tbPick"))
        assertTrue(fillJs.contains("aria-hidden"))
        assertTrue(fillJs.contains("HTMLTextAreaElement.prototype"))
        assertTrue(fillJs.contains("InputEvent"))
        val enterJs = com.example.util.ProToolsManager.buildPressKeyJs("Enter", "textarea")
        assertTrue(enterJs.contains("__tbPick") && enterJs.contains("keyCode: kc"))

        // 4. Traffic history retains > 150 records (e.g. 250 records without evicting early tx items)
        com.example.util.ResponseInterceptorManager.clearTrafficHistory()
        com.example.util.ResponseInterceptorManager.setTrafficCaptureEnabled(true)
        repeat(250) { idx ->
            com.example.util.ResponseInterceptorManager.processLiveResponse(
                url = "https://example.com/api/$idx",
                method = "POST",
                requestHeaders = emptyMap(),
                statusCode = 200,
                reasonPhrase = "OK",
                mimeType = "application/json",
                encoding = "UTF-8",
                responseHeaders = emptyMap(),
                responseBody = """{"ok":true}""",
                isBinary = false,
                source = "fetch/xhr",
                startTimeMs = System.currentTimeMillis()
            )
        }
        assertEquals(250, com.example.util.ResponseInterceptorManager.trafficHistory.value.size)
        val notFoundText = com.example.server.InterceptRouteHandler.handle("GET", "/traffic/show", mapOf("id" to "tx-missing", "format" to "text"), null)
        assertEquals(404, notFoundText.statusCode)
        assertEquals("text/plain; charset=utf-8", notFoundText.contentType)
        assertTrue(notFoundText.body.contains("Traffic record not found: tx-missing"))
        com.example.util.ResponseInterceptorManager.setTrafficCaptureEnabled(false)
        com.example.util.ResponseInterceptorManager.clearTrafficHistory()

        // 5. network_security_config.xml exists and trusts user CA certificates
        val nsc = File("app/src/main/res/xml/network_security_config.xml").takeIf { it.exists() }
            ?: File("src/main/res/xml/network_security_config.xml")
        assertTrue("network_security_config.xml must exist", nsc.exists())
        val nscText = nsc.readText()
        assertTrue(nscText.contains("<certificates src=\"user\""))
    }

    private fun handleNhStub(socket: Socket, captured: CopyOnWriteArrayList<Triple<String, String, String>>, port: Int) {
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

            if (path == "/cli.sh") {
                val scriptBytes = TermuxCliScriptGenerator.generateTermuxBashCliScript(port).toByteArray(Charsets.UTF_8)
                val hdr = "HTTP/1.1 200 OK\r\nContent-Type: text/x-shellscript; charset=utf-8\r\nContent-Length: ${scriptBytes.size}\r\nConnection: close\r\n\r\n"
                out.write(hdr.toByteArray())
                out.write(scriptBytes)
                out.flush()
                return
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
