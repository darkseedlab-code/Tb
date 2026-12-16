package com.example.util

import com.example.server.TermuxCliScriptGenerator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Base64
import java.util.Locale

/**
 * Kali NetHunter Chroot Manager & Bridge Engine (v6.3).
 *
 * Enables seamless integration between Termux Browser (`tbrowser`) and a rooted
 * Android Kali NetHunter Chroot environment:
 * - Auto-detects NetHunter chroot directories (`/data/local/nhsystem/kali-arm64`, `kali-armhf`, `kalifs`, etc.)
 * - Inspects chroot bind-mounts (`/proc`, `/sys`, `/dev`, `/dev/pts`, `/sdcard`) and `bootkali` helpers
 * - Safely mounts & unmounts chroot filesystems without duplicate mounts
 * - Installs `tbrowser` CLI natively into `<chroot>/usr/local/bin/tbrowser` so Kali terminal can control the browser directly
 * - Fixes chroot DNS resolution (`/etc/resolv.conf`) with validated nameservers
 * - Checks installed CLI tools, runs `apt-get update/upgrade`, installs packages, manages services, and runs safe chroot shell commands
 */
object NetHunterChrootManager {

    val KNOWN_CHROOT_PATHS = listOf(
        "/data/local/nhsystem/kali-arm64",
        "/data/local/nhsystem/kali-armhf",
        "/data/local/nhsystem/kali-amd64",
        "/data/local/nhsystem/kali-i386",
        "/data/local/nhsystem/kalifs",
        "/data/local/nhsystem/kali-arm64-full",
        "/data/local/nhsystem/kali-arm64-minimal",
        "/data/local/nhsystem/kali-arm64-nano",
        "/data/local/nhsystem/kali",
        "/data/local/nhsystem/chroot",
        "/data/local/kali-arm64",
        "/data/local/kali-armhf",
        "/data/local/kalifs",
        "/data/local/kali",
        "/data/local/mnt",
        "/data/local/linux",
        "/data/data/com.termux/files/home/kali-arm64",
        "/data/data/com.termux/files/home/kali-armhf",
        "/data/data/com.termux/files/home/kali-arm64-full",
        "/data/data/com.termux/files/home/kali-arm64-minimal",
        "/data/data/com.termux/files/home/kali-arm64-nano"
    )

    @Volatile
    private var customChrootPath: String? = null

    data class ChrootMountStatus(
        val proc: Boolean,
        val sys: Boolean,
        val dev: Boolean,
        val devPts: Boolean,
        val sdcard: Boolean
    ) {
        val activeCount: Int
            get() = listOf(proc, sys, dev, devPts, sdcard).count { it }
        val isCoreMounted: Boolean
            get() = proc && sys && dev
    }

    data class ChrootStatusReport(
        val detectedPath: String?,
        val chrootExists: Boolean,
        val bootkaliAvailable: Boolean,
        val cliInstalledInChroot: Boolean,
        val mounts: ChrootMountStatus,
        val osRelease: String,
        val resolvConf: String,
        val formattedText: String,
        val jsonOutput: String
    )

    // =========================================================================
    // Pure-JVM Validators, Escapers & Parsers
    // =========================================================================

    fun setCustomChrootPath(path: String?): Boolean {
        if (path.isNullOrBlank() || path.equals("auto", ignoreCase = true)) {
            customChrootPath = null
            return true
        }
        val clean = path.trim().trimEnd('/')
        if (!isValidChrootPath(clean)) return false
        customChrootPath = clean
        return true
    }

    fun getCustomChrootPath(): String? = customChrootPath

    fun isValidChrootPath(path: String): Boolean {
        val clean = path.trim()
        return clean.startsWith("/") &&
            clean.length in 5..180 &&
            !clean.contains("..") &&
            clean.matches(Regex("^/[a-zA-Z0-9._/-]+$"))
    }

    fun isValidPackageToken(pkg: String): Boolean {
        val p = pkg.trim()
        return p.isNotEmpty() && p.length <= 80 && p.matches(Regex("^[a-z0-9][a-z0-9.+_-]*$"))
    }

    fun isValidServiceName(service: String): Boolean {
        val s = service.trim()
        return s.isNotEmpty() && s.length <= 50 && s.matches(Regex("^[a-zA-Z0-9._-]+$"))
    }

    fun shellSingleQuote(value: String): String {
        return "'" + value.replace("'", "'\"'\"'") + "'"
    }

    fun buildChrootExecCommand(chrootPath: String, innerCommand: String): String {
        val quotedPath = shellSingleQuote(chrootPath)
        val quotedInner = shellSingleQuote(innerCommand)
        return "CHROOT_BIN=$(command -v chroot 2>/dev/null || ([ -x /data/adb/magisk/busybox ] && echo '/data/adb/magisk/busybox chroot') || (command -v busybox >/dev/null 2>&1 && echo 'busybox chroot') || echo 'toybox chroot'); " +
            "\$CHROOT_BIN $quotedPath /usr/bin/env -i " +
            "HOME=/root " +
            "USER=root " +
            "TERM=xterm-256color " +
            "LANG=C.UTF-8 " +
            "PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin " +
            "/bin/bash -lc $quotedInner"
    }

    /**
     * Pure-JVM helper to extract a Kali chroot directory from `/proc/mounts` lines
     * or `bootkali` script contents.
     */
    fun extractChrootFromBootkali(bootkaliContent: String): String? {
        val regex = Regex("""(?m)^\s*(?:mnt|CHROOT|KALIFS|NH_CHROOT)\s*=\s*["']?(/[a-zA-Z0-9._/-]+)["']?""")
        val m = regex.find(bootkaliContent) ?: return null
        val path = m.groupValues[1].trimEnd('/')
        return path.takeIf { isValidChrootPath(it) && (it.contains("kali", true) || it.contains("nhsystem", true) || it.contains("chroot", true)) }
    }

    fun extractChrootFromProcMounts(procMountsContent: String): String? {
        for (line in procMountsContent.lines()) {
            val parts = line.split(" ")
            if (parts.size >= 2 && parts[1].endsWith("/proc") && parts[1].length > 6) {
                val base = parts[1].removeSuffix("/proc")
                if (isValidChrootPath(base) && (base.contains("kali", true) || base.contains("nhsystem", true) || base.contains("chroot", true) || base.startsWith("/data/local/"))) {
                    return base
                }
            }
        }
        return null
    }

    fun parseMountsForChroot(procMountsContent: String, chrootPath: String): ChrootMountStatus {
        val base = chrootPath.trimEnd('/')
        val lines = procMountsContent.lines()
        fun hasMount(sub: String): Boolean {
            val target = "$base$sub"
            return lines.any { line ->
                val parts = line.split(" ")
                parts.size >= 2 && (parts[1] == target || parts[1].endsWith(target))
            }
        }
        return ChrootMountStatus(
            proc = hasMount("/proc"),
            sys = hasMount("/sys"),
            dev = hasMount("/dev"),
            devPts = hasMount("/dev/pts"),
            sdcard = hasMount("/sdcard")
        )
    }

    fun buildMountScript(chrootPath: String): String {
        val p = shellSingleQuote(chrootPath)
        return """
            CHROOT=$p
            if [ ! -d "${'$'}CHROOT/bin" ] && [ ! -d "${'$'}CHROOT/usr/bin" ]; then
              echo "ERROR: Invalid Kali chroot directory: ${'$'}CHROOT"
              exit 1
            fi
            mkdir -p "${'$'}CHROOT/proc" "${'$'}CHROOT/sys" "${'$'}CHROOT/dev" "${'$'}CHROOT/dev/pts" "${'$'}CHROOT/sdcard" "${'$'}CHROOT/dev/shm"
            grep -q " ${'$'}CHROOT/proc " /proc/mounts || mount -t proc proc "${'$'}CHROOT/proc"
            grep -q " ${'$'}CHROOT/sys " /proc/mounts || mount -t sysfs sysfs "${'$'}CHROOT/sys"
            grep -q " ${'$'}CHROOT/dev " /proc/mounts || mount -o bind /dev "${'$'}CHROOT/dev"
            grep -q " ${'$'}CHROOT/dev/pts " /proc/mounts || mount -t devpts devpts "${'$'}CHROOT/dev/pts"
            if [ -d /sdcard ]; then
              grep -q " ${'$'}CHROOT/sdcard " /proc/mounts || mount -o bind /sdcard "${'$'}CHROOT/sdcard"
            fi
            echo "MOUNTED_OK:${'$'}CHROOT"
        """.trimIndent()
    }

    fun buildUmountScript(chrootPath: String): String {
        val p = shellSingleQuote(chrootPath)
        return """
            CHROOT=$p
            for sub in /sdcard /dev/pts /dev /sys /proc; do
              if grep -q " ${'$'}CHROOT${'$'}sub " /proc/mounts 2>/dev/null; then
                umount -l "${'$'}CHROOT${'$'}sub" 2>/dev/null || umount "${'$'}CHROOT${'$'}sub" 2>/dev/null
              fi
            done
            echo "UNMOUNTED_OK:${'$'}CHROOT"
        """.trimIndent()
    }

    // =========================================================================
    // Live NetHunter Chroot Operations (via RootToolsManager.commandRunner)
    // =========================================================================

    suspend fun detectChrootPath(): String? = withContext(Dispatchers.IO) {
        val forced = customChrootPath
        if (!forced.isNullOrBlank()) {
            val qf = shellSingleQuote(forced)
            val check = RootToolsManager.commandRunner.exec(
                "if [ -d $qf/usr/bin ] || [ -d $qf/bin ] || [ -f $qf/etc/os-release ]; then echo FOUND; fi",
                asRoot = true,
                timeoutMs = 3000
            )
            if (check.stdout.contains("FOUND")) return@withContext forced
        }

        // Stage 1: Prefer an already-mounted active Kali/Linux chroot from /proc/mounts!
        // Prevents kali-armhf vs kalifs mismatch when multiple chroot folders exist.
        val mountsRaw = RootToolsManager.commandRunner.exec("cat /proc/mounts 2>/dev/null", asRoot = true, timeoutMs = 3000).stdout
        val fromMounts = extractChrootFromProcMounts(mountsRaw)
        if (fromMounts != null) {
            val qm = shellSingleQuote(fromMounts)
            val verifyMounted = RootToolsManager.commandRunner.exec(
                "if [ -d $qm/usr/bin ] || [ -d $qm/bin ] || [ -f $qm/etc/os-release ]; then echo FOUND; fi",
                asRoot = true,
                timeoutMs = 2000
            )
            if (verifyMounted.stdout.contains("FOUND")) return@withContext fromMounts
        }

        // Stage 2: Single-line POSIX probe over all known NetHunter/Kali/Termux paths (no bare * globs for zsh safety)
        val candidates = KNOWN_CHROOT_PATHS.joinToString(" ") { shellSingleQuote(it) }
        val probe = "for d in $candidates \$(find /data/local/nhsystem /data/local/nhsystem/chroot /data/data/com.offsec.nethunter/files/chroot -maxdepth 1 -mindepth 1 2>/dev/null); do if [ -d \"\$d/usr/bin\" ] || [ -d \"\$d/bin\" ] || [ -f \"\$d/etc/os-release\" ]; then echo \"\$d\"; exit 0; fi; done"
        val res = RootToolsManager.commandRunner.exec(probe, asRoot = true, timeoutMs = 4000)
        val foundDirect = res.stdout.trim().lines().firstOrNull { it.startsWith("/") }
        if (foundDirect != null && isValidChrootPath(foundDirect)) {
            return@withContext foundDirect
        }

        // Stage 3: Inspect bootkali helper script for configured mnt= / CHROOT= path
        val bootkaliTxt = RootToolsManager.commandRunner.exec(
            "cat /system/bin/bootkali /data/data/com.offsec.nethunter/files/scripts/bootkali 2>/dev/null | head -n 80",
            asRoot = true,
            timeoutMs = 3000
        ).stdout
        val fromBootkali = extractChrootFromBootkali(bootkaliTxt)
        if (fromBootkali != null) {
            val qb = shellSingleQuote(fromBootkali)
            val verify = RootToolsManager.commandRunner.exec(
                "if [ -d $qb/usr/bin ] || [ -d $qb/bin ]; then echo FOUND; fi",
                asRoot = true,
                timeoutMs = 2000
            )
            if (verify.stdout.contains("FOUND")) return@withContext fromBootkali
        }

        null
    }

    suspend fun scanChrootDiagnostics(): String = withContext(Dispatchers.IO) {
        val idRes = RootToolsManager.commandRunner.exec("id", asRoot = true, timeoutMs = 4000)
        val isRoot = idRes.isSuccess && idRes.stdout.contains("uid=0")
        val detected = if (isRoot) detectChrootPath() else null
        val dirs = if (isRoot) {
            RootToolsManager.commandRunner.exec(
                "echo '--- /data/local/nhsystem ---'; ls -la /data/local/nhsystem 2>&1; " +
                    "echo '--- /data/local ---'; ls -la /data/local 2>&1 | head -n 25; " +
                    "echo '--- Termux home (kali*) ---'; ls -ld /data/data/com.termux/files/home/kali* /data/data/com.termux/files/home/*nethunter* 2>&1; " +
                    "echo '--- bootkali ---'; command -v bootkali 2>/dev/null || ls /system/bin/bootkali /data/data/com.offsec.nethunter/files/scripts/bootkali 2>&1; " +
                    "echo '--- chroot binary ---'; command -v chroot busybox toybox 2>&1",
                asRoot = true,
                timeoutMs = 5000
            ).combinedOutput
        } else {
            "(Skipped directory scan — root access not granted to Termux Browser app)"
        }

        buildString {
            appendLine("============================================================")
            appendLine("  🔎 Kali NetHunter Chroot Deep Scan & Root Diagnostics")
            appendLine("============================================================")
            appendLine("  App Root (su)   : ${if (isRoot) "✅ GRANTED (${idRes.stdout.trim()})" else "❌ DENIED / NOT GRANTED (exit=${idRes.exitCode})"}")
            if (!isRoot) {
                appendLine("  ⚠️ FIX STEP 1   : Open Magisk / KernelSU / APatch -> Superuser")
                appendLine("                    -> Grant Root permission to 'Termux Browser' app!")
                appendLine("                    (Also check Magisk Settings -> Mount Namespace = Global)")
            }
            appendLine("  Detected Chroot : ${detected ?: "❌ Not found automatically"}")
            appendLine("  Custom Override : ${customChrootPath ?: "auto-detect"}")
            appendLine("")
            appendLine(dirs)
            appendLine("")
            appendLine("  💡 If your Kali folder is in another path, set it once:")
            appendLine("     tbrowser nh-path /full/path/to/your/kali-rootfs")
            appendLine("============================================================")
        }
    }

    suspend fun getChrootStatus(): ChrootStatusReport = withContext(Dispatchers.IO) {
        val path = detectChrootPath()
        val bootkaliRes = RootToolsManager.commandRunner.exec(
            "command -v bootkali 2>/dev/null || ls /system/bin/bootkali /data/data/com.offsec.nethunter/files/scripts/bootkali 2>/dev/null | head -n 1",
            asRoot = true,
            timeoutMs = 3000
        )
        val hasBootkali = bootkaliRes.stdout.trim().isNotEmpty()

        if (path == null) {
            val text = buildString {
                appendLine("============================================================")
                appendLine("  🐉 Kali NetHunter Chroot Status")
                appendLine("============================================================")
                appendLine("  Chroot Detected : ❌ NOT FOUND")
                appendLine("  Searched Paths  : /data/local/nhsystem/kali-arm64, kalifs, kali-armhf...")
                appendLine("  bootkali Helper : ${if (hasBootkali) "✅ Found" else "Not found"}")
                appendLine("  Custom Path Tip : If installed elsewhere, run:")
                appendLine("                    tbrowser nh-path /data/local/nhsystem/<your-kali-dir>")
                appendLine("============================================================")
            }
            val json = """{"status":"ok","detected":false,"path":null,"bootkali":$hasBootkali,"cliInstalled":false,"coreMounted":false}"""
            return@withContext ChrootStatusReport(
                detectedPath = null,
                chrootExists = false,
                bootkaliAvailable = hasBootkali,
                cliInstalledInChroot = false,
                mounts = ChrootMountStatus(false, false, false, false, false),
                osRelease = "",
                resolvConf = "",
                formattedText = text,
                jsonOutput = json
            )
        }

        val mountsRaw = RootToolsManager.commandRunner.exec("cat /proc/mounts 2>/dev/null", asRoot = true, timeoutMs = 3000).stdout
        val mounts = parseMountsForChroot(mountsRaw, path)

        val cliCheck = RootToolsManager.commandRunner.exec(
            "if [ -x ${shellSingleQuote("$path/usr/local/bin/tbrowser")} ]; then sed -n 's/^CLI_VERSION=\"\\([^\"]*\\)\".*/\\1/p' ${shellSingleQuote("$path/usr/local/bin/tbrowser")} | head -n 1; fi",
            asRoot = true,
            timeoutMs = 3000
        ).stdout.trim()
        val cliInstalled = cliCheck.isNotEmpty()

        val osRel = RootToolsManager.commandRunner.exec(
            "grep -E '^(PRETTY_NAME|VERSION)=' ${shellSingleQuote("$path/etc/os-release")} 2>/dev/null | head -n 2",
            asRoot = true,
            timeoutMs = 3000
        ).stdout.trim().replace("\n", " | ").ifBlank { "Kali NetHunter Linux" }

        val resolv = RootToolsManager.commandRunner.exec(
            "grep '^nameserver' ${shellSingleQuote("$path/etc/resolv.conf")} 2>/dev/null | tr '\n' ' '",
            asRoot = true,
            timeoutMs = 3000
        ).stdout.trim().ifBlank { "(empty — run `tbrowser nh-dns-sync`)" }

        val text = buildString {
            appendLine("============================================================")
            appendLine("  🐉 Kali NetHunter Chroot Status (v6.3)")
            appendLine("============================================================")
            appendLine("  Chroot Path     : ✅ $path")
            appendLine("  OS Release      : $osRel")
            appendLine("  bootkali Helper : ${if (hasBootkali) "✅ Available" else "Not found (direct chroot active)"}")
            appendLine("  Mounts (${mounts.activeCount}/5)    : /proc=${yn(mounts.proc)} /sys=${yn(mounts.sys)} /dev=${yn(mounts.dev)} /dev/pts=${yn(mounts.devPts)} /sdcard=${yn(mounts.sdcard)}")
            appendLine("  DNS resolv.conf : $resolv")
            appendLine("  tbrowser in Kali: ${if (cliInstalled) "✅ Installed (v$cliCheck at /usr/local/bin/tbrowser)" else "❌ Not installed (run: tbrowser nh-install-cli)"}")
            appendLine("============================================================")
        }

        val json = """{"status":"ok","detected":true,"path":${jStr(path)},"osRelease":${jStr(osRel)},"bootkali":$hasBootkali,"cliInstalled":$cliInstalled,"cliVersion":${jStr(cliCheck)},"coreMounted":${mounts.isCoreMounted},"activeMounts":${mounts.activeCount},"resolvConf":${jStr(resolv)}}"""
        ChrootStatusReport(path, true, hasBootkali, cliInstalled, mounts, osRel, resolv, text, json)
    }

    suspend fun mountChroot(): String = withContext(Dispatchers.IO) {
        val path = detectChrootPath() ?: return@withContext chrootNotFoundMsg()
        val res = RootToolsManager.commandRunner.exec(buildMountScript(path), asRoot = true, timeoutMs = 10_000)
        formatBox("🔌 Mount Kali NetHunter Chroot ($path)", res.combinedOutput, res.exitCode)
    }

    suspend fun umountChroot(): String = withContext(Dispatchers.IO) {
        val path = detectChrootPath() ?: return@withContext chrootNotFoundMsg()
        val res = RootToolsManager.commandRunner.exec(buildUmountScript(path), asRoot = true, timeoutMs = 10_000)
        formatBox("⏹️ Unmount Kali NetHunter Chroot ($path)", res.combinedOutput, res.exitCode)
    }

    suspend fun installCliIntoChroot(port: Int = 8765): String = withContext(Dispatchers.IO) {
        val path = detectChrootPath() ?: return@withContext chrootNotFoundMsg()
        val script = TermuxCliScriptGenerator.generateTermuxBashCliScript(port)
        val b64 = Base64.getEncoder().encodeToString(script.toByteArray(Charsets.UTF_8))
        val targetBin = "$path/usr/local/bin/tbrowser"
        val qDir = shellSingleQuote("$path/usr/local/bin")
        val qBin = shellSingleQuote(targetBin)

        // Write via base64 chunks so large scripts never hit shell arg limits or quoting issues
        val chunks = b64.chunked(3000)
        val tmpB64 = "/data/local/tmp/tbrowser_nh_cli.b64"
        RootToolsManager.commandRunner.exec("mkdir -p $qDir && rm -f $tmpB64", asRoot = true, timeoutMs = 4000)
        for (chunk in chunks) {
            val appendRes = RootToolsManager.commandRunner.exec("printf '%s' '$chunk' >> $tmpB64", asRoot = true, timeoutMs = 4000)
            if (!appendRes.isSuccess) {
                return@withContext "❌ Failed staging CLI script for chroot: ${appendRes.combinedOutput}"
            }
        }
        val decodeCmd = "(base64 -d $tmpB64 > $qBin 2>/dev/null || toybox base64 -d $tmpB64 > $qBin 2>/dev/null || busybox base64 -d $tmpB64 > $qBin) && chmod 755 $qBin && rm -f $tmpB64 && ls -lh $qBin"
        val res = RootToolsManager.commandRunner.exec(decodeCmd, asRoot = true, timeoutMs = 8000)
        if (res.isSuccess) {
            buildString {
                appendLine("============================================================")
                appendLine("  ✅ Installed tbrowser v${TermuxCliScriptGenerator.CLI_VERSION} into Kali NetHunter Chroot!")
                appendLine("============================================================")
                appendLine("  Installed At : $targetBin")
                appendLine("  File Details : ${res.stdout.trim()}")
                appendLine("  How to Use   : Open Kali NetHunter shell and run:")
                appendLine("                 tbrowser status --log")
                appendLine("                 tbrowser subdomains example.com --log")
                appendLine("                 tbrowser dns-server start 5353")
                appendLine("============================================================")
            }
        } else {
            "❌ Failed installing tbrowser into $targetBin:\n${res.combinedOutput}"
        }
    }

    suspend fun syncChrootDns(ns1: String = "1.1.1.1", ns2: String = "8.8.8.8"): String = withContext(Dispatchers.IO) {
        val path = detectChrootPath() ?: return@withContext chrootNotFoundMsg()
        if (!RootToolsManager.isValidIp(ns1) || (ns2.isNotBlank() && !RootToolsManager.isValidIp(ns2))) {
            return@withContext "Invalid nameserver IP(s): '$ns1' / '$ns2'. Example: tbrowser nh-dns-sync 1.1.1.1 8.8.8.8"
        }
        val resolvPath = shellSingleQuote("$path/etc/resolv.conf")
        val content = buildString {
            append("nameserver ${ns1.trim()}\\n")
            if (ns2.isNotBlank() && ns2.trim() != ns1.trim()) {
                append("nameserver ${ns2.trim()}\\n")
            }
        }
        val cmd = "mkdir -p ${shellSingleQuote("$path/etc")} && printf '$content' > $resolvPath && cat $resolvPath"
        val res = RootToolsManager.commandRunner.exec(cmd, asRoot = true, timeoutMs = 5000)
        formatBox("🌐 Synced Kali Chroot DNS ($path/etc/resolv.conf)", res.combinedOutput, res.exitCode)
    }

    suspend fun listChrootTools(): String = withContext(Dispatchers.IO) {
        val path = detectChrootPath() ?: return@withContext chrootNotFoundMsg()
        val inner = """
            echo "=== KALI NETHUNTER CHROOT TOOLKIT AUDIT ==="
            for t in bash curl wget git python3 pip3 node npm jq dig whois openssl nmap tmux zsh tbrowser; do
              p=$(command -v "${'$'}t" 2>/dev/null)
              if [ -n "${'$'}p" ]; then
                printf "  ✅ %-12s -> %s\n" "${'$'}t" "${'$'}p"
              else
                printf "  ❌ %-12s -> not installed\n" "${'$'}t"
              fi
            done
        """.trimIndent()
        val res = RootToolsManager.commandRunner.exec(buildChrootExecCommand(path, inner), asRoot = true, timeoutMs = 10_000)
        formatBox("🧰 Kali Chroot Installed Tools ($path)", res.combinedOutput, res.exitCode)
    }

    suspend fun updateChrootPackages(): String = withContext(Dispatchers.IO) {
        val path = detectChrootPath() ?: return@withContext chrootNotFoundMsg()
        val inner = "export DEBIAN_FRONTEND=noninteractive; apt-get update && apt-get -y upgrade"
        val res = RootToolsManager.commandRunner.exec(buildChrootExecCommand(path, inner), asRoot = true, timeoutMs = 30_000)
        formatBox("📦 Kali Chroot APT Update & Upgrade", res.combinedOutput, res.exitCode)
    }

    suspend fun installChrootPackage(pkgInput: String): String = withContext(Dispatchers.IO) {
        val path = detectChrootPath() ?: return@withContext chrootNotFoundMsg()
        val pkgs = pkgInput.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
        if (pkgs.isEmpty() || pkgs.any { !isValidPackageToken(it) }) {
            return@withContext "Invalid package name(s): '$pkgInput'. Example: tbrowser nh-install curl jq dnsutils"
        }
        val pkgList = pkgs.joinToString(" ")
        val inner = "export DEBIAN_FRONTEND=noninteractive; apt-get update -qq && apt-get install -y $pkgList"
        val res = RootToolsManager.commandRunner.exec(buildChrootExecCommand(path, inner), asRoot = true, timeoutMs = 30_000)
        formatBox("📥 Kali Chroot Install: $pkgList", res.combinedOutput, res.exitCode)
    }

    suspend fun manageChrootService(actionInput: String, serviceInput: String = ""): String = withContext(Dispatchers.IO) {
        val path = detectChrootPath() ?: return@withContext chrootNotFoundMsg()
        val action = actionInput.trim().lowercase(Locale.US)
        val inner = if (serviceInput.isBlank() || action == "list") {
            "service --status-all 2>&1"
        } else {
            if (!isValidServiceName(serviceInput)) {
                return@withContext "Invalid service name: '$serviceInput'. Example: tbrowser nh-service status ssh"
            }
            val safeAction = if (action in setOf("start", "stop", "restart", "status")) action else "status"
            "service ${serviceInput.trim()} $safeAction 2>&1"
        }
        val res = RootToolsManager.commandRunner.exec(buildChrootExecCommand(path, inner), asRoot = true, timeoutMs = 10_000)
        formatBox("⚙️ Kali Chroot Service (${serviceInput.ifBlank { "all" }} $action)", res.combinedOutput, res.exitCode)
    }

    suspend fun runSafeChrootCommand(innerCommand: String, timeoutMs: Long = 15_000L): RootToolsManager.ExecResult = withContext(Dispatchers.IO) {
        val blockReason = RootToolsManager.validateSafeCommand(innerCommand)
        if (blockReason != null) {
            return@withContext RootToolsManager.ExecResult(403, "", blockReason, 0L, false)
        }
        val path = detectChrootPath()
            ?: return@withContext RootToolsManager.ExecResult(404, "", chrootNotFoundMsg(), 0L, false)
        RootToolsManager.commandRunner.exec(buildChrootExecCommand(path, innerCommand), asRoot = true, timeoutMs = timeoutMs)
    }

    internal fun chrootNotFoundMsg(): String {
        val idCheck = RootToolsManager.commandRunner.exec("id", asRoot = true, timeoutMs = 2500)
        val hasRoot = idCheck.isSuccess && idCheck.stdout.contains("uid=0")
        return if (!hasRoot) {
            "❌ Root (su) permission is NOT granted to Termux Browser app (exit=${idCheck.exitCode}, ${idCheck.stderr.trim().ifBlank { "denied" }}).\n" +
                "👉 Fix: Open Magisk / KernelSU / APatch -> Superuser -> Enable 'Termux Browser', then run: tbrowser nh-scan"
        } else {
            "❌ Kali NetHunter chroot not detected automatically (checked /data/local/nhsystem/*, /data/local/kali*, Termux home kali-*, /proc/mounts & bootkali).\n" +
                "👉 Run `tbrowser nh-scan` to see exact directories on your phone, or set manually:\n" +
                "   tbrowser nh-path /full/path/to/kali-arm64"
        }
    }

    private fun yn(b: Boolean): String = if (b) "✅" else "❌"

    internal fun formatBox(title: String, content: String, exitCode: Int): String = buildString {
        appendLine("============================================================")
        appendLine("  $title  (exit=$exitCode)")
        appendLine("============================================================")
        appendLine(content.ifBlank { "(No output — ensure root is granted and Kali NetHunter chroot is mounted)" })
        appendLine("============================================================")
    }

    private fun jStr(v: String): String {
        val esc = v.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "")
        return "\"$esc\""
    }
}
