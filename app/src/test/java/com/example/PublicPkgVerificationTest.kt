package com.example

import com.example.server.TermuxCliScriptGenerator
import com.example.server.TermuxHttpServer
import com.example.server.TermuxPkgGenerator
import com.sun.net.httpserver.HttpServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.net.InetSocketAddress
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Pure-JVM & Live Bash/HTTP E2E verification suite for tbrowser Public Mode
 * (Termux pkg-style lightweight gzipped upgrades with ETag 304 caching, SHA-256
 * verification, rollback, and coexistence with the legacy full-APK OTA system).
 */
class PublicPkgVerificationTest {

    @Test
    fun exportPublicPackageBundle() {
        val outDirEnv = System.getenv("TBROWSER_EXPORT_PKG_DIR")?.takeIf { it.isNotBlank() }
        val tempDir = if (outDirEnv == null) Files.createTempDirectory("tb_pkg_exp_").toFile() else null
        val outDir = (if (outDirEnv != null) File(outDirEnv) else tempDir!!).apply { mkdirs() }
        try {
            val repo = System.getenv("TBROWSER_EXPORT_REPO").orEmpty()
            val commit = System.getenv("TBROWSER_EXPORT_COMMIT").orEmpty()
            val bundle = TermuxPkgGenerator.buildPublicBundle(
                port = 8765,
                repo = repo,
                commitSha = commit
            )

            File(outDir, TermuxPkgGenerator.PUBLIC_INDEX_FILE).writeText(bundle.indexJson, StandardCharsets.UTF_8)
            File(outDir, TermuxPkgGenerator.CLI_PKG_FILE).writeBytes(bundle.cli.gzipBytes)
            File(outDir, TermuxPkgGenerator.DOCS_PKG_FILE).writeBytes(bundle.docs.gzipBytes)
            File(outDir, TermuxPkgGenerator.INSTALL_SCRIPT_FILE).apply {
                writeText(bundle.installScript, StandardCharsets.UTF_8)
                setExecutable(true)
            }

            // Confirm huge bandwidth savings (~60-110 KB gzip vs ~300-450 KB raw / ~30 MB APK)
            assertTrue("Expected gzip compression to shrink CLI significantly", bundle.cli.compressedSizeBytes < bundle.cli.rawSizeBytes / 2)
            assertTrue("Expected CLI package under 200 KB gzip, got ${bundle.cli.compressedSizeBytes}", bundle.cli.compressedSizeBytes < 200_000L)
            assertTrue("Expected docs index under 10 KB gzip, got ${bundle.docs.compressedSizeBytes}", bundle.docs.compressedSizeBytes < 10_000L)
            assertTrue("Index JSON must list all 3 package entries",
                bundle.indexJson.contains(TermuxPkgGenerator.CLI_PKG_NAME) &&
                    bundle.indexJson.contains(TermuxPkgGenerator.DOCS_PKG_NAME) &&
                    bundle.indexJson.contains(TermuxPkgGenerator.APP_PKG_NAME)
            )
            assertTrue("Optional app pkg must have autoUpgrade: false", bundle.indexJson.contains("\"autoUpgrade\": false"))

            // Syntax check standalone public installer script
            val syn = ProcessBuilder("bash", "-n", File(outDir, TermuxPkgGenerator.INSTALL_SCRIPT_FILE).absolutePath)
                .redirectErrorStream(true).start()
            val synOut = syn.inputStream.bufferedReader().readText()
            assertEquals("install-public.sh bash -n failed:\n$synOut", 0, syn.waitFor())
        } finally {
            tempDir?.deleteRecursively()
        }
    }

    @Test
    fun publicPkgRoutesRegisteredAndPkgManagerEndToEndFlowWorks() {
        listOf(
            "/pkg/index.json",
            "/public-index.json",
            "/pkg/${TermuxPkgGenerator.CLI_PKG_FILE}",
            "/pkg/${TermuxPkgGenerator.DOCS_PKG_FILE}",
            "/pkg/install.sh",
            "/pkg/${TermuxPkgGenerator.INSTALL_SCRIPT_FILE}"
        ).forEach { route ->
            assertTrue("Missing HTTP route: $route", TermuxHttpServer.isRouteSupported(route))
        }

        val dir = Files.createTempDirectory("tb_pkg_e2e_").toFile()
        val pkgDir = File(dir, "pkg_state").apply { mkdirs() }
        val binDir = File(dir, "bin").apply { mkdirs() }
        val exportDir = File(dir, "exported")
        val targetBin = File(binDir, "tbrowser")

        val bundle = TermuxPkgGenerator.buildPublicBundle(port = 8765, repo = "demo/tbrowser", commitSha = "abcdef1234567890", apkSizeBytes = 32_000_000L)
        // Simulate a newer CLI package version in the public feed so upgrade triggers cleanly
        val newerCliRaw = (TermuxCliScriptGenerator.generateTermuxBashCliScript(8765)
            .replaceFirst("CLI_VERSION=\"${TermuxCliScriptGenerator.CLI_VERSION}\"", "CLI_VERSION=\"9.0.0\""))
            .toByteArray(StandardCharsets.UTF_8)
        val newerCliGz = TermuxPkgGenerator.gzipBytes(newerCliRaw)
        val newerCliArt = TermuxPkgGenerator.PkgArtifact(
            name = TermuxPkgGenerator.CLI_PKG_NAME,
            fileName = TermuxPkgGenerator.CLI_PKG_FILE,
            version = "9.0.0",
            description = "Upgraded test CLI",
            rawBytes = newerCliRaw,
            gzipBytes = newerCliGz,
            rawSha256 = TermuxPkgGenerator.sha256Hex(newerCliRaw),
            sha256 = TermuxPkgGenerator.sha256Hex(newerCliGz)
        )
        val newerIndex = TermuxPkgGenerator.buildPublicIndexJson(
            repo = "",
            appVersion = "9.0.0",
            commitSha = "9999999abcdef",
            cli = newerCliArt,
            docs = bundle.docs,
            apkSizeBytes = 32_000_000L,
            apkSha256 = "deadbeef"
        )
        val newerEtag = "\"etag-v9\""

        val cliDlHits = AtomicInteger(0)
        val docsDlHits = AtomicInteger(0)
        val corruptGz = AtomicBoolean(false)

        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val port = server.address.port
        val indexHandler: (com.sun.net.httpserver.HttpExchange) -> Unit = { ex ->
            val inm = ex.requestHeaders.getFirst("If-None-Match")?.trim()
            if (inm == newerEtag) {
                ex.responseHeaders.add("ETag", newerEtag)
                ex.sendResponseHeaders(304, -1)
                ex.close()
            } else {
                val bytes = newerIndex.toByteArray(StandardCharsets.UTF_8)
                ex.responseHeaders.add("Content-Type", "application/json")
                ex.responseHeaders.add("ETag", newerEtag)
                ex.sendResponseHeaders(200, bytes.size.toLong())
                ex.responseBody.use { it.write(bytes) }
            }
        }
        server.createContext("/pkg/index.json", indexHandler)
        server.createContext("/pkg/${TermuxPkgGenerator.PUBLIC_INDEX_FILE}", indexHandler)
        server.createContext("/pkg/${TermuxPkgGenerator.CLI_PKG_FILE}") { ex ->
            cliDlHits.incrementAndGet()
            val bytes = if (corruptGz.get()) "CORRUPTED".toByteArray() else newerCliGz
            ex.responseHeaders.add("Content-Type", "application/gzip")
            ex.sendResponseHeaders(200, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        server.createContext("/pkg/${TermuxPkgGenerator.DOCS_PKG_FILE}") { ex ->
            docsDlHits.incrementAndGet()
            ex.responseHeaders.add("Content-Type", "application/gzip")
            ex.sendResponseHeaders(200, bundle.docs.gzipBytes.size.toLong())
            ex.responseBody.use { it.write(bundle.docs.gzipBytes) }
        }
        server.createContext("/pkg/install.sh") { ex ->
            val bytes = bundle.installScript.toByteArray(StandardCharsets.UTF_8)
            ex.responseHeaders.add("Content-Type", "text/x-shellscript")
            ex.sendResponseHeaders(200, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        server.createContext("/status") { ex ->
            val ok = """{"status":"ok"}""".toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, ok.size.toLong())
            ex.responseBody.use { it.write(ok) }
        }
        server.start()

        try {
            targetBin.writeText(TermuxCliScriptGenerator.generateTermuxBashCliScript(port), StandardCharsets.UTF_8)
            targetBin.setExecutable(true)

            // 1. bash -n syntax validation
            val syn = ProcessBuilder("bash", "-n", targetBin.absolutePath).redirectErrorStream(true).start()
            val synOut = syn.inputStream.bufferedReader().readText()
            assertEquals("Generated tbrowser CLI bash -n failed:\n$synOut", 0, syn.waitFor())

            fun runCli(vararg args: String, extraEnv: Map<String, String> = emptyMap()): Pair<Int, String> {
                val pb = ProcessBuilder(listOf("bash", targetBin.absolutePath) + args)
                    .directory(dir)
                    .redirectErrorStream(true)
                pb.environment()["TBROWSER_PORT"] = port.toString()
                pb.environment()["TBROWSER_HOST"] = "127.0.0.1"
                pb.environment()["TBROWSER_PKG_DIR"] = pkgDir.absolutePath
                pb.environment()["TBROWSER_UPDATE_CONF"] = File(dir, "missing_ota.conf").absolutePath
                pb.environment()["PREFIX"] = dir.absolutePath
                pb.environment().putAll(extraEnv)
                val p = pb.start()
                val out = p.inputStream.bufferedReader(StandardCharsets.UTF_8).readText()
                return p.waitFor() to out
            }

            // 2. Reject insecure remote HTTP URL
            val (cInsecure, oInsecure) = runCli("pkg", "repo", "http://evil.example.com/pkg")
            assertEquals("Insecure remote HTTP URL must be refused:\n$oInsecure", 1, cInsecure)
            assertTrue(oInsecure.contains("insecure", ignoreCase = true))

            // 3. Configure local feed URL
            val (cRepo, oRepo) = runCli("pkg", "repo", "http://127.0.0.1:$port/pkg")
            assertEquals("pkg repo failed:\n$oRepo", 0, cRepo)
            assertTrue(File(pkgDir, "repo.conf").exists())

            // 4. First `pkg update` fetches index (~1 KB) & reports 2 upgradable + optional APK skipped
            val (cUpd1, oUpd1) = runCli("pkg", "update")
            assertEquals("pkg update 1 failed:\n$oUpd1", 0, cUpd1)
            assertTrue("Expected Get:1 index log:\n$oUpd1", oUpd1.contains("Get:1"))
            assertTrue("Expected 2 package(s) upgradable:\n$oUpd1", oUpd1.contains("2 package(s) can be upgraded"))
            assertTrue("Expected optional APK notice:\n$oUpd1", oUpd1.contains("skipped by default to save data"))

            // 5. Second `pkg update` sends ETag -> 304 Not Modified (0 B body!)
            val (cUpd2, oUpd2) = runCli("pkg", "update")
            assertEquals("pkg update 2 failed:\n$oUpd2", 0, cUpd2)
            assertTrue("Expected ETag 304 hit:\n$oUpd2", oUpd2.contains("304 Not Modified"))

            // 6. Dry-run upgrade makes 0 package downloads
            val (cDry, oDry) = runCli("pkg", "upgrade", "--dry-run")
            assertEquals("pkg upgrade --dry-run failed:\n$oDry", 0, cDry)
            assertTrue(oDry.contains("[DRY-RUN]"))
            assertEquals(0, cliDlHits.get())
            assertEquals(0, docsDlHits.get())

            // 7. Corrupt SHA-256 must fail cleanly and NOT overwrite existing CLI
            corruptGz.set(true)
            val (cBad, oBad) = runCli("pkg", "upgrade")
            assertEquals("Corrupt archive must fail:\n$oBad", 1, cBad)
            assertTrue("Expected SHA-256 mismatch:\n$oBad", oBad.contains("SHA-256 mismatch"))
            assertTrue(targetBin.readText().contains("CLI_VERSION=\"${TermuxCliScriptGenerator.CLI_VERSION}\""))
            corruptGz.set(false)

            // 8. Real `pkg upgrade` downloads CLI + docs gz, verifies SHA-256, backs up, installs v9.0.0!
            cliDlHits.set(0)
            docsDlHits.set(0)
            val (cUp, oUp) = runCli("pkg", "upgrade")
            assertEquals("pkg upgrade failed:\n$oUp", 0, cUp)
            assertEquals(1, cliDlHits.get())
            assertEquals(1, docsDlHits.get())
            assertTrue("Expected v9.0.0 installed:\n$oUp", oUp.contains("Upgraded tbrowser-cli -> v9.0.0"))
            assertTrue("Expected docs upgraded:\n$oUp", oUp.contains("Upgraded tbrowser-docs"))
            assertTrue("Expected backup saved:\n$oUp", File(pkgDir, "tbrowser.bak").exists())
            assertTrue("Expected docs.json saved", File(pkgDir, "docs.json").exists())
            assertTrue("Expected target binary updated to 9.0.0", targetBin.readText().contains("CLI_VERSION=\"9.0.0\""))
            assertTrue("Expected exact MB/% saved summary:\n$oUp", oUp.contains("saved ~") && oUp.contains("vs full APK"))

            // 8b. Offline `pkg search` over downloaded tbrowser-docs package
            val (cSrch, oSrch) = runCli("pkg", "search", "dns")
            assertEquals("pkg search failed:\n$oSrch", 0, cSrch)
            assertTrue("Expected dns commands found:\n$oSrch", oSrch.contains("tbrowser-docs") && oSrch.contains("dns"))

            // 8c. `pkg doctor` and `pkg test` (safe self-test without modifying live binary)
            val (cDoc, oDoc) = runCli("pkg", "doctor")
            assertEquals("pkg doctor failed:\n$oDoc", 0, cDoc)
            assertTrue("Expected doctor healthy checks:\n$oDoc", oDoc.contains("Package Manager Doctor") && oDoc.contains("Safe"))

            val (cSelf, oSelf) = runCli("pkg", "test")
            assertEquals("pkg test failed:\n$oSelf", 0, cSelf)
            assertTrue("Expected self-test all passed:\n$oSelf", oSelf.contains("[PASS]") && oSelf.contains("0 failed"))

            // 8d. `pkg help` and `pkg all` (1-command update + upgrade)
            val (cHelp, oHelp) = runCli("pkg", "help")
            assertEquals(0, cHelp)
            assertTrue("Expected simple 2-system guide:\n$oHelp", oHelp.contains("Two-System Update Guide") && oHelp.contains("pkg all"))

            val (cAll, oAll) = runCli("pkg", "all")
            assertEquals("pkg all failed:\n$oAll", 0, cAll)
            assertTrue("Expected 304 ETag hit + 0 B downloaded:\n$oAll", oAll.contains("304 Not Modified") && oAll.contains("0 B downloaded"))

            // 9. Follow-up `pkg upgrade` downloads 0 B! (cliDlHits stays 2: 1 upgrade + 1 pkg self-test)
            val (cNoop, oNoop) = runCli("pkg", "upgrade")
            assertEquals("pkg upgrade noop failed:\n$oNoop", 0, cNoop)
            assertTrue("Expected already up to date (0 B downloaded):\n$oNoop", oNoop.contains("0 B downloaded"))
            assertEquals(2, cliDlHits.get())

            // 10. `pkg list` & `pkg info`
            val (cList, oList) = runCli("pkg", "list")
            assertEquals(0, cList)
            assertTrue(oList.contains("tbrowser-cli") && oList.contains("tbrowser-docs") && oList.contains("tbrowser-app"))
            val (cInfo, oInfo) = runCli("pkg", "info", "tbrowser-cli")
            assertEquals(0, cInfo)
            assertTrue(oInfo.contains("Latest Version   : 9.0.0"))

            // 11. `pkg rollback` restores original CLI_VERSION cleanly!
            val (cRb, oRb) = runCli("pkg", "rollback")
            assertEquals("pkg rollback failed:\n$oRb", 0, cRb)
            assertTrue("Expected rollback to ${TermuxCliScriptGenerator.CLI_VERSION}:\n$oRb", oRb.contains("v${TermuxCliScriptGenerator.CLI_VERSION}"))
            assertTrue(targetBin.readText().contains("CLI_VERSION=\"${TermuxCliScriptGenerator.CLI_VERSION}\""))

            // 12. Coexistence mode toggle: `pkg mode public` routes `tbrowser update` to lightweight pkg mode!
            val (cMode, oMode) = runCli("update-mode", "public")
            assertEquals("update-mode public failed:\n$oMode", 0, cMode)
            assertTrue(oMode.contains("public"))
            val (cUpdPub, oUpdPub) = runCli("update")
            assertEquals("tbrowser update in public mode failed:\n$oUpdPub", 0, cUpdPub)
            assertTrue("Expected public pkg mode active hint:\n$oUpdPub", oUpdPub.contains("Public pkg mode active"))

            // Restore default `both` mode
            val (cBoth, _) = runCli("pkg", "mode", "both")
            assertEquals(0, cBoth)

            // 13. `pkg export` exports all 4 files cleanly from server
            val (cExp, oExp) = runCli("pkg", "export", exportDir.absolutePath)
            assertEquals("pkg export failed:\n$oExp", 0, cExp)
            assertTrue(File(exportDir, TermuxPkgGenerator.PUBLIC_INDEX_FILE).exists())
            assertTrue(File(exportDir, TermuxPkgGenerator.CLI_PKG_FILE).exists())
            assertTrue(File(exportDir, TermuxPkgGenerator.DOCS_PKG_FILE).exists())
            assertTrue(File(exportDir, TermuxPkgGenerator.INSTALL_SCRIPT_FILE).exists())

            // 14. Zero-auth standalone `install-public.sh` bootstrap into fresh bin dir
            val freshBin = File(dir, "fresh_tbrowser")
            val freshPkgDir = File(dir, "fresh_pkg")
            val instFile = File(dir, "install-public.sh").apply {
                writeText(bundle.installScript, StandardCharsets.UTF_8)
                setExecutable(true)
            }
            val pInst = ProcessBuilder("bash", instFile.absolutePath).redirectErrorStream(true).apply {
                environment()["TBROWSER_PKG_URL"] = "http://127.0.0.1:$port/pkg"
                environment()["TBROWSER_PKG_DIR"] = freshPkgDir.absolutePath
                environment()["TBROWSER_BIN"] = freshBin.absolutePath
            }.start()
            val oInst = pInst.inputStream.bufferedReader().readText()
            assertEquals("install-public.sh failed:\n$oInst", 0, pInst.waitFor())
            assertTrue("Fresh binary must exist & contain v9.0.0", freshBin.exists() && freshBin.readText().contains("CLI_VERSION=\"9.0.0\""))
            assertTrue("Fresh repo.conf must be created", File(freshPkgDir, "repo.conf").exists())
        } finally {
            server.stop(0)
            dir.deleteRecursively()
        }
    }

    @Test
    fun sameVersionDifferentSha256TriggersUpgradeWithoutForce() {
        val dir = Files.createTempDirectory("tb_pkg_sha_samever_").toFile()
        val pkgDir = File(dir, "pkg_state").apply { mkdirs() }
        val binDir = File(dir, "bin").apply { mkdirs() }
        val targetBin = File(binDir, "tbrowser")

        val baseCliScript = TermuxCliScriptGenerator.generateTermuxBashCliScript(8765)
        val sameVer = TermuxCliScriptGenerator.CLI_VERSION
        // Remote CLI keeps the EXACT same CLI_VERSION string, only adds a new commit marker comment
        val commit1CliRaw = (baseCliScript + "\n# commit-marker-v1\n").toByteArray(StandardCharsets.UTF_8)
        val commit2CliRaw = (baseCliScript + "\n# commit-marker-v2\n").toByteArray(StandardCharsets.UTF_8)

        val bundleBase = TermuxPkgGenerator.buildPublicBundle(port = 8765, repo = "", commitSha = "aaa111", apkSizeBytes = 32_000_000L)
        val docs1Raw = bundleBase.docs.rawBytes
        val docs2Raw = String(docs1Raw, StandardCharsets.UTF_8)
            .replace("\"commit\": \"aaa111\"", "\"commit\": \"bbb222\"")
            .let { if (it.contains("bbb222")) it else it.replaceFirst("{", "{\"rev\": \"bbb222\", ") }
            .toByteArray(StandardCharsets.UTF_8)

        fun makeArt(name: String, file: String, raw: ByteArray): TermuxPkgGenerator.PkgArtifact {
            val gz = TermuxPkgGenerator.gzipBytes(raw)
            return TermuxPkgGenerator.PkgArtifact(
                name = name,
                fileName = file,
                version = sameVer,
                description = "Same-version test artifact",
                rawBytes = raw,
                gzipBytes = gz,
                rawSha256 = TermuxPkgGenerator.sha256Hex(raw),
                sha256 = TermuxPkgGenerator.sha256Hex(gz)
            )
        }

        val activeCli = java.util.concurrent.atomic.AtomicReference(makeArt(TermuxPkgGenerator.CLI_PKG_NAME, TermuxPkgGenerator.CLI_PKG_FILE, commit1CliRaw))
        val activeDocs = java.util.concurrent.atomic.AtomicReference(makeArt(TermuxPkgGenerator.DOCS_PKG_NAME, TermuxPkgGenerator.DOCS_PKG_FILE, docs1Raw))
        val activeEtag = java.util.concurrent.atomic.AtomicReference("\"etag-c1\"")
        val cliDlHits = AtomicInteger(0)
        val docsDlHits = AtomicInteger(0)

        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val port = server.address.port
        val idxHandler: (com.sun.net.httpserver.HttpExchange) -> Unit = { ex ->
            val etag = activeEtag.get()
            val inm = ex.requestHeaders.getFirst("If-None-Match")?.trim()
            if (inm == etag) {
                ex.responseHeaders.add("ETag", etag)
                ex.sendResponseHeaders(304, -1)
                ex.close()
            } else {
                val idxJson = TermuxPkgGenerator.buildPublicIndexJson(
                    repo = "",
                    appVersion = sameVer,
                    commitSha = etag,
                    cli = activeCli.get(),
                    docs = activeDocs.get(),
                    apkSizeBytes = 32_000_000L,
                    apkSha256 = "deadbeef"
                )
                val bytes = idxJson.toByteArray(StandardCharsets.UTF_8)
                ex.responseHeaders.add("Content-Type", "application/json")
                ex.responseHeaders.add("ETag", etag)
                ex.sendResponseHeaders(200, bytes.size.toLong())
                ex.responseBody.use { it.write(bytes) }
            }
        }
        server.createContext("/pkg/index.json", idxHandler)
        server.createContext("/pkg/${TermuxPkgGenerator.PUBLIC_INDEX_FILE}", idxHandler)
        server.createContext("/pkg/${TermuxPkgGenerator.CLI_PKG_FILE}") { ex ->
            cliDlHits.incrementAndGet()
            val bytes = activeCli.get().gzipBytes
            ex.responseHeaders.add("Content-Type", "application/gzip")
            ex.sendResponseHeaders(200, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        server.createContext("/pkg/${TermuxPkgGenerator.DOCS_PKG_FILE}") { ex ->
            docsDlHits.incrementAndGet()
            val bytes = activeDocs.get().gzipBytes
            ex.responseHeaders.add("Content-Type", "application/gzip")
            ex.sendResponseHeaders(200, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        server.start()

        try {
            targetBin.writeText(baseCliScript, StandardCharsets.UTF_8)
            targetBin.setExecutable(true)

            fun runCli(vararg args: String): Pair<Int, String> {
                val pb = ProcessBuilder(listOf("bash", targetBin.absolutePath) + args)
                    .directory(dir)
                    .redirectErrorStream(true)
                pb.environment()["TBROWSER_PORT"] = port.toString()
                pb.environment()["TBROWSER_HOST"] = "127.0.0.1"
                pb.environment()["TBROWSER_PKG_DIR"] = pkgDir.absolutePath
                pb.environment()["TBROWSER_UPDATE_CONF"] = File(dir, "missing_ota.conf").absolutePath
                pb.environment()["PREFIX"] = dir.absolutePath
                val p = pb.start()
                val out = p.inputStream.bufferedReader(StandardCharsets.UTF_8).readText()
                return p.waitFor() to out
            }

            assertEquals(0, runCli("pkg", "repo", "http://127.0.0.1:$port/pkg").first)

            // Phase 1: Untracked local CLI with SAME version (v8.5.0) but different SHA-256 -> `pkg all` auto-upgrades!
            val (cUpd, oUpd) = runCli("pkg", "update")
            assertEquals("pkg update failed:\n$oUpd", 0, cUpd)
            assertTrue("Expected 2 same-version upgradable pkgs:\n$oUpd", oUpd.contains("2 package(s) can be upgraded"))

            val (cAll1, oAll1) = runCli("pkg", "all")
            assertEquals("pkg all (phase 1) failed:\n$oAll1", 0, cAll1)
            assertTrue("Expected commit-marker-v1 installed without --force", targetBin.readText().contains("# commit-marker-v1"))
            assertEquals(1, cliDlHits.get())
            assertEquals(1, docsDlHits.get())

            // Follow-up `pkg upgrade` sees identical SHA-256 -> 0 B downloaded
            val (cNoop1, oNoop1) = runCli("pkg", "upgrade")
            assertEquals("pkg upgrade noop failed:\n$oNoop1", 0, cNoop1)
            assertTrue("Expected 0 B downloaded:\n$oNoop1", oNoop1.contains("0 B downloaded"))
            assertEquals(1, cliDlHits.get())

            // Phase 2: New commit keeps SAME version (v8.5.0), changes SHA-256 -> `pkg upgrade` auto-upgrades!
            activeCli.set(makeArt(TermuxPkgGenerator.CLI_PKG_NAME, TermuxPkgGenerator.CLI_PKG_FILE, commit2CliRaw))
            activeDocs.set(makeArt(TermuxPkgGenerator.DOCS_PKG_NAME, TermuxPkgGenerator.DOCS_PKG_FILE, docs2Raw))
            activeEtag.set("\"etag-c2\"")

            val (cList, oList) = runCli("pkg", "update")
            assertEquals(0, cList)
            assertTrue("Expected same-version commit-v2 flagged upgradable:\n$oList", oList.contains("2 package(s) can be upgraded"))

            val (cUp2, oUp2) = runCli("pkg", "upgrade")
            assertEquals("pkg upgrade (phase 2) failed:\n$oUp2", 0, cUp2)
            assertTrue("Expected commit-marker-v2 installed without --force", targetBin.readText().contains("# commit-marker-v2"))
            assertTrue("Expected docs.json updated to rev bbb222", File(pkgDir, "docs.json").readText().contains("bbb222"))
            assertEquals(2, cliDlHits.get())
            assertEquals(2, docsDlHits.get())
        } finally {
            server.stop(0)
            dir.deleteRecursively()
        }
    }
}

