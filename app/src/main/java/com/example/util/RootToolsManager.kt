package com.example.util

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Rooted Android Device Administration, System Diagnostics & Local Network Toolkit (v6.2).
 *
 * Designed strictly for legitimate device administration & developer debugging on the user's
 * own rooted Android device (Magisk / KernelSU / APatch / SuperSU):
 * - Root environment & SELinux inspection (su, Magisk, KernelSU, APatch, BusyBox, getenforce)
 * - System, CPU/RAM, battery, thermal, getprop, logcat, dmesg & process diagnostics
 * - Network inspection (ss/netstat sockets, ip route, ip neigh/ARP, iptables)
 * - System-wide Local DNS Port-53 Redirect via iptables NAT -> LocalDnsServerManager (:5353)
 * - Safe /etc/hosts (and Magisk systemless hosts) viewer & entry manager with validation
 * - Safe `su -c` admin shell with destructive-command brick-protection guardrails
 */
object RootToolsManager {

    data class ExecResult(
        val exitCode: Int,
        val stdout: String,
        val stderr: String,
        val durationMs: Long,
        val ranAsRoot: Boolean
    ) {
        val isSuccess: Boolean get() = exitCode == 0
        val combinedOutput: String
            get() = buildString {
                if (stdout.isNotBlank()) append(stdout.trimEnd())
                if (stderr.isNotBlank()) {
                    if (isNotEmpty()) appendLine()
                    append("[stderr] ").append(stderr.trimEnd())
                }
            }
    }

    data class RootStatusReport(
        val isRooted: Boolean,
        val suBinariesFound: List<String>,
        val uidInfo: String,
        val rootManager: String,
        val selinuxMode: String,
        val kernelInfo: String,
        val busyboxAvailable: Boolean,
        val formattedText: String,
        val jsonOutput: String
    )

    fun interface CommandRunner {
        fun exec(command: String, asRoot: Boolean, timeoutMs: Long): ExecResult
    }

    private fun resolveSuBinary(): String {
        val candidates = listOf(
            "/data/adb/ksu/bin/su",
            "/data/adb/ap/bin/su",
            "/debug_ramdisk/su",
            "/sbin/su",
            "/system/bin/su",
            "/system/xbin/su",
            "/su/bin/su"
        )
        return candidates.firstOrNull { File(it).exists() } ?: "su"
    }

    private fun runProcessArgv(argv: List<String>, asRoot: Boolean, timeoutMs: Long): ExecResult {
        val start = System.currentTimeMillis()
        return try {
            val proc = ProcessBuilder(argv).start()
            proc.outputStream.close()
            val outBuilder = StringBuilder()
            val errBuilder = StringBuilder()
            val outThread = Thread {
                try {
                    proc.inputStream.bufferedReader().use { r ->
                        val buf = CharArray(4096)
                        var n: Int
                        while (r.read(buf).also { n = it } != -1 && outBuilder.length < 150_000) {
                            outBuilder.append(buf, 0, n)
                        }
                    }
                } catch (_: Exception) {}
            }
            val errThread = Thread {
                try {
                    proc.errorStream.bufferedReader().use { r ->
                        val buf = CharArray(2048)
                        var n: Int
                        while (r.read(buf).also { n = it } != -1 && errBuilder.length < 40_000) {
                            errBuilder.append(buf, 0, n)
                        }
                    }
                } catch (_: Exception) {}
            }
            outThread.start()
            errThread.start()
            val finished = proc.waitFor(timeoutMs.coerceIn(1000L, 30_000L), TimeUnit.MILLISECONDS)
            if (!finished) {
                proc.destroyForcibly()
                return ExecResult(
                    exitCode = 124,
                    stdout = outBuilder.toString(),
                    stderr = "Command timed out after ${timeoutMs}ms",
                    durationMs = System.currentTimeMillis() - start,
                    ranAsRoot = asRoot
                )
            }
            outThread.join(500)
            errThread.join(500)
            ExecResult(
                exitCode = proc.exitValue(),
                stdout = outBuilder.toString(),
                stderr = errBuilder.toString(),
                durationMs = System.currentTimeMillis() - start,
                ranAsRoot = asRoot
            )
        } catch (e: Exception) {
            ExecResult(
                exitCode = 127,
                stdout = "",
                stderr = e.message ?: "Failed to spawn process",
                durationMs = System.currentTimeMillis() - start,
                ranAsRoot = asRoot
            )
        }
    }

    @Volatile
    private var suSupportsMountMaster: Boolean? = null

    private val defaultRunner = CommandRunner { command, asRoot, timeoutMs ->
        if (!asRoot) {
            return@CommandRunner runProcessArgv(listOf("sh", "-c", command), false, timeoutMs)
        }
        val suBin = resolveSuBinary()
        val useMm = suSupportsMountMaster
        if (useMm != false) {
            val mmRes = runProcessArgv(listOf(suBin, "-mm", "-c", command), true, timeoutMs)
            val errLower = mmRes.stderr.lowercase(Locale.US)
            val unsupportedFlag = mmRes.exitCode != 0 && (
                errLower.contains("invalid option") ||
                    errLower.contains("unknown option") ||
                    errLower.contains("unrecognized") ||
                    errLower.contains("usage:")
                )
            if (!unsupportedFlag) {
                if (mmRes.exitCode == 0) suSupportsMountMaster = true
                return@CommandRunner mmRes
            }
            suSupportsMountMaster = false
        }
        runProcessArgv(listOf(suBin, "-c", command), true, timeoutMs)
    }

    @Volatile
    var commandRunner: CommandRunner = defaultRunner

    private val KNOWN_SU_PATHS = listOf(
        "/system/bin/su",
        "/system/xbin/su",
        "/sbin/su",
        "/su/bin/su",
        "/vendor/bin/su",
        "/data/adb/magisk/magisk",
        "/data/adb/ksu/bin/ksud",
        "/data/adb/ap/bin/apd"
    )

    private val DESTRUCTIVE_BLOCKLIST = listOf(
        Regex("""\brm\s+-[a-zA-Z]*r[a-zA-Z]*f[a-zA-Z]*\s+(/(\s|$)|/system\b|/vendor\b|/data(\s|$)|/boot\b|\*)"""),
        Regex("""\brm\s+-[a-zA-Z]*f[a-zA-Z]*r[a-zA-Z]*\s+(/(\s|$)|/system\b|/vendor\b|/data(\s|$)|/boot\b|\*)"""),
        Regex("""\bdd\b.*\bof=/dev/block/"""),
        Regex("""\b(mkfs|wipefs|mke2fs|flash_image|fastboot\s+erase)\b"""),
        Regex("""\bformat\s+/dev/"""),
        Regex(""":\(\)\s*\{\s*:\|:\&\s*\}\s*;\s*:""")
    )

    // =========================================================================
    // Pure-JVM Safety Validators & Parsers
    // =========================================================================

    /**
     * Returns null if command is safe to execute, or a human-readable block reason
     * if it matches catastrophic device-bricking patterns.
     */
    fun validateSafeCommand(command: String): String? {
        val trimmed = command.trim()
        if (trimmed.isEmpty()) return "Command cannot be empty."
        if (trimmed.length > 4000) return "Command exceeds 4000 characters."
        for (pattern in DESTRUCTIVE_BLOCKLIST) {
            if (pattern.containsMatchIn(trimmed)) {
                return "Blocked potentially destructive command matching brick-protection guardrail."
            }
        }
        return null
    }

    fun isValidDomainOrHost(host: String): Boolean {
        val h = host.trim().lowercase(Locale.US)
        return h.isNotEmpty() && h.length <= 253 && h.matches(Regex("^[a-z0-9]([a-z0-9.-]*[a-z0-9])?$"))
    }

    fun isValidIp(ip: String): Boolean {
        val v = ip.trim()
        val ipv4 = Regex("^((25[0-5]|2[0-4]\\d|[01]?\\d\\d?)\\.){3}(25[0-5]|2[0-4]\\d|[01]?\\d\\d?)$")
        val ipv6 = Regex("^[0-9a-fA-F:]+$")
        return ipv4.matches(v) || (v.contains(":") && ipv6.matches(v))
    }

    fun isValidPackageName(pkg: String): Boolean {
        return pkg.matches(Regex("^[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z0-9_]+)+$"))
    }

    fun sanitizeFilter(raw: String): String {
        val beforeSep = raw.trim().split(Regex("[;|&$`\\n\\r]"), limit = 2).firstOrNull().orEmpty()
        return beforeSep.replace(Regex("[^a-zA-Z0-9._:@/-]"), "")
    }

    fun parseHostsEntries(content: String): List<Pair<String, String>> {
        val out = mutableListOf<Pair<String, String>>()
        content.lines().forEach { line ->
            val clean = line.substringBefore("#").trim()
            if (clean.isNotEmpty()) {
                val parts = clean.split(Regex("\\s+"))
                if (parts.size >= 2) {
                    val ip = parts[0]
                    parts.drop(1).forEach { host -> out.add(ip to host) }
                }
            }
        }
        return out
    }

    fun buildDnsRedirectCommand(enable: Boolean, localPort: Int): String {
        val p = localPort.coerceIn(1024, 65535)
        val op = if (enable) "-A" else "-D"
        return buildString {
            append("iptables -t nat $op OUTPUT -p udp --dport 53 ! -d 127.0.0.1 -j REDIRECT --to-ports $p 2>&1; ")
            append("iptables -t nat $op OUTPUT -p tcp --dport 53 ! -d 127.0.0.1 -j REDIRECT --to-ports $p 2>&1")
        }
    }

    fun detectSuPathsOnDisk(): List<String> {
        return KNOWN_SU_PATHS.filter { path ->
            try { File(path).exists() } catch (_: Exception) { false }
        }
    }

    // =========================================================================
    // Rooted Device Tools (Async IO Execution)
    // =========================================================================

    suspend fun getRootStatus(): RootStatusReport = withContext(Dispatchers.IO) {
        val diskSu = detectSuPathsOnDisk()
        val idRes = commandRunner.exec("id", asRoot = true, timeoutMs = 5000)
        val isRooted = idRes.isSuccess && idRes.stdout.contains("uid=0")

        val magiskRes = commandRunner.exec("magisk -v 2>/dev/null || ksud -V 2>/dev/null || apd -V 2>/dev/null || echo none", asRoot = isRooted, timeoutMs = 3000)
        val rootMgrRaw = magiskRes.stdout.trim().lines().firstOrNull().orEmpty()
        val rootManager = when {
            rootMgrRaw.contains("MAGISK", ignoreCase = true) || diskSu.any { it.contains("magisk") } -> "Magisk ($rootMgrRaw)"
            rootMgrRaw.contains("ksu", ignoreCase = true) || diskSu.any { it.contains("ksu") } -> "KernelSU ($rootMgrRaw)"
            diskSu.any { it.contains("/ap/") } -> "APatch ($rootMgrRaw)"
            isRooted -> "Standard su ($rootMgrRaw)".replace(" (none)", "")
            else -> "Not granted / Non-rooted"
        }

        val seRes = commandRunner.exec("getenforce 2>/dev/null || echo Unknown", asRoot = isRooted, timeoutMs = 3000)
        val selinux = seRes.stdout.trim().ifBlank { "Unknown" }

        val unameRes = commandRunner.exec("uname -a", asRoot = false, timeoutMs = 3000)
        val kernel = unameRes.stdout.trim().ifBlank { "Unknown" }

        val bbRes = commandRunner.exec("command -v busybox 2>/dev/null || ls /data/adb/magisk/busybox 2>/dev/null", asRoot = isRooted, timeoutMs = 3000)
        val hasBusybox = bbRes.stdout.trim().isNotEmpty()

        val uidLine = if (isRooted) idRes.stdout.trim() else "Non-root (${idRes.stderr.trim().ifBlank { "su denied or missing" }})"

        val text = buildString {
            appendLine("============================================================")
            appendLine("  🔓 Rooted Device Diagnostics & Environment Status")
            appendLine("============================================================")
            appendLine("  Root Access  : ${if (isRooted) "✅ GRANTED (uid=0)" else "❌ NOT AVAILABLE / DENIED"}")
            appendLine("  Root Manager : $rootManager")
            appendLine("  UID Info     : $uidLine")
            appendLine("  SELinux Mode : $selinux")
            appendLine("  BusyBox      : ${if (hasBusybox) "✅ Available" else "Not found"}")
            appendLine("  SU Paths     : ${if (diskSu.isEmpty()) "(none visible to app)" else diskSu.joinToString(", ")}")
            appendLine("  Kernel       : $kernel")
            appendLine("============================================================")
        }

        val json = """{"status":"ok","rooted":$isRooted,"rootManager":${jStr(rootManager)},"uid":${jStr(uidLine)},"selinux":${jStr(selinux)},"busybox":$hasBusybox,"suPaths":${jArr(diskSu)},"kernel":${jStr(kernel)}}"""
        RootStatusReport(isRooted, diskSu, uidLine, rootManager, selinux, kernel, hasBusybox, text, json)
    }

    suspend fun getSystemInfo(): String = withContext(Dispatchers.IO) {
        val cmd = """
            echo "=== DEVICE & ANDROID ==="
            echo "Model   : $(getprop ro.product.model)"
            echo "Brand   : $(getprop ro.product.brand) ($(getprop ro.product.device))"
            echo "Android : $(getprop ro.build.version.release) (SDK $(getprop ro.build.version.sdk))"
            echo "Patch   : $(getprop ro.build.version.security_patch)"
            echo "ABI     : $(getprop ro.product.cpu.abi)"
            echo "SELinux : $(getenforce 2>/dev/null || echo unknown)"
            echo "Uptime  : $(uptime)"
            echo ""
            echo "=== MEMORY ==="
            head -n 6 /proc/meminfo 2>/dev/null
            echo ""
            echo "=== STORAGE (df -h) ==="
            df -h /data /system /storage/emulated 2>/dev/null | head -n 12
        """.trimIndent()
        val res = commandRunner.exec(cmd, asRoot = true, timeoutMs = 8000)
        val body = res.combinedOutput.ifBlank {
            commandRunner.exec(cmd, asRoot = false, timeoutMs = 8000).combinedOutput
        }
        formatBox("📱 Root System Diagnostics", body, res.exitCode)
    }

    suspend fun getProps(filter: String = "", full: Boolean = false): String = withContext(Dispatchers.IO) {
        val clean = sanitizeFilter(filter)
        val cap = if (full) 2000 else 100
        val cmd = if (clean.isNotEmpty()) {
            "getprop | grep -i '$clean' | head -n $cap"
        } else {
            "getprop | head -n $cap"
        }
        val res = commandRunner.exec(cmd, asRoot = true, timeoutMs = 6000)
        val out = res.combinedOutput.ifBlank { commandRunner.exec(cmd, asRoot = false, timeoutMs = 6000).combinedOutput }
        formatBox("⚙️ Android System Properties${if (clean.isNotEmpty()) " (filter: $clean)" else ""}", out, res.exitCode)
    }

    suspend fun getProcesses(filter: String = "", full: Boolean = false): String = withContext(Dispatchers.IO) {
        val clean = sanitizeFilter(filter)
        val cap = if (full) 500 else 60
        val base = "(ps -A -o PID,USER,RSS,NAME 2>/dev/null || ps -ef 2>/dev/null || ps)"
        val cmd = if (clean.isNotEmpty()) "$base | grep -i '$clean' | head -n $cap" else "$base | head -n $cap"
        val res = commandRunner.exec(cmd, asRoot = true, timeoutMs = 6000)
        formatBox("🧩 Running Processes (Root)", res.combinedOutput, res.exitCode)
    }

    suspend fun getNetstat(full: Boolean = false): String = withContext(Dispatchers.IO) {
        val cap = if (full) 500 else 80
        val cmd = "(ss -tulnp 2>/dev/null || netstat -tulnp 2>/dev/null || cat /proc/net/tcp /proc/net/udp 2>/dev/null) | head -n $cap"
        val res = commandRunner.exec(cmd, asRoot = true, timeoutMs = 6000)
        formatBox("🔌 Active Sockets & Listening Ports", res.combinedOutput, res.exitCode)
    }

    suspend fun getRoutes(): String = withContext(Dispatchers.IO) {
        val cmd = "ip route show table all 2>/dev/null | head -n 80 || ip route 2>/dev/null"
        val res = commandRunner.exec(cmd, asRoot = true, timeoutMs = 5000)
        formatBox("🗺️ Kernel Routing Table", res.combinedOutput, res.exitCode)
    }

    suspend fun getArpNeighbors(): String = withContext(Dispatchers.IO) {
        val cmd = "ip neigh show 2>/dev/null || cat /proc/net/arp 2>/dev/null"
        val res = commandRunner.exec(cmd, asRoot = true, timeoutMs = 5000)
        formatBox("📡 ARP / Local Network Neighbors", res.combinedOutput, res.exitCode)
    }

    suspend fun getIptables(tableInput: String = "filter"): String = withContext(Dispatchers.IO) {
        val table = tableInput.trim().lowercase(Locale.US).let {
            if (it in setOf("filter", "nat", "mangle", "raw")) it else "filter"
        }
        val res = commandRunner.exec("iptables -t $table -L -n -v --line-numbers 2>&1", asRoot = true, timeoutMs = 6000)
        formatBox("🧱 iptables Rules (table: $table)", res.combinedOutput, res.exitCode)
    }

    suspend fun manageLocalDnsRedirect(action: String, localPort: Int = LocalDnsServerManager.getPort()): String = withContext(Dispatchers.IO) {
        val p = localPort.coerceIn(1024, 65535)
        return@withContext when (action.trim().lowercase(Locale.US)) {
            "on", "enable", "start" -> {
                val cmd = buildDnsRedirectCommand(enable = true, localPort = p)
                val res = commandRunner.exec(cmd, asRoot = true, timeoutMs = 6000)
                val check = commandRunner.exec("iptables -t nat -L OUTPUT -n -v | grep 'dpt:53' 2>/dev/null", asRoot = true, timeoutMs = 4000)
                buildString {
                    appendLine("==================================================")
                    appendLine("  🌐 Root System-Wide DNS Port-53 Redirect -> :$p")
                    appendLine("==================================================")
                    appendLine("  Status : ${if (res.isSuccess) "✅ ENABLED (All UDP/TCP :53 -> 127.0.0.1:$p)" else "⚠️ Exit ${res.exitCode}"}")
                    if (res.combinedOutput.isNotBlank()) appendLine("  Output : ${res.combinedOutput}")
                    if (check.stdout.isNotBlank()) {
                        appendLine("  Active NAT Rules:")
                        appendLine(check.stdout.trimEnd())
                    }
                    appendLine("  Tip    : Make sure Local DNS Server is running (`tbrowser dns-server start $p`).")
                    appendLine("  Undo   : `tbrowser root-dns-redirect off $p`")
                    appendLine("==================================================")
                }
            }
            "off", "disable", "stop" -> {
                val cmd = buildDnsRedirectCommand(enable = false, localPort = p)
                val res = commandRunner.exec(cmd, asRoot = true, timeoutMs = 6000)
                formatBox("⏹️ Disabled DNS Port-53 Redirect (:$p)", res.combinedOutput.ifBlank { "NAT redirect rules removed." }, res.exitCode)
            }
            else -> {
                val check = commandRunner.exec("iptables -t nat -L OUTPUT -n -v 2>&1 | grep -E 'Chain|53|REDIRECT'", asRoot = true, timeoutMs = 5000)
                formatBox("🔎 Current DNS NAT Redirect Status", check.combinedOutput.ifBlank { "No active port-53 REDIRECT rules." }, check.exitCode)
            }
        }
    }

    suspend fun manageHosts(action: String, domain: String = "", ip: String = "127.0.0.1"): String = withContext(Dispatchers.IO) {
        val detectPathCmd = "if [ -f /data/adb/modules/hosts/system/etc/hosts ]; then echo /data/adb/modules/hosts/system/etc/hosts; else echo /system/etc/hosts; fi"
        val hostsPath = commandRunner.exec(detectPathCmd, asRoot = true, timeoutMs = 3000).stdout.trim().ifBlank { "/system/etc/hosts" }

        return@withContext when (action.trim().lowercase(Locale.US)) {
            "add", "set" -> {
                if (!isValidDomainOrHost(domain) || !isValidIp(ip)) {
                    return@withContext "Invalid domain ('$domain') or IP ('$ip'). Example: tbrowser root-hosts add myapp.local 127.0.0.1"
                }
                val cleanHost = domain.trim().lowercase(Locale.US)
                val cleanIp = ip.trim()
                val cmd = "cp '$hostsPath' '${hostsPath}.bak' 2>/dev/null; grep -vE '[[:space:]]${cleanHost}(\$|[[:space:]])' '$hostsPath' > /data/local/tmp/tb_hosts.tmp && printf '%s %s\\n' '$cleanIp' '$cleanHost' >> /data/local/tmp/tb_hosts.tmp && cat /data/local/tmp/tb_hosts.tmp > '$hostsPath' && rm -f /data/local/tmp/tb_hosts.tmp"
                val res = commandRunner.exec(cmd, asRoot = true, timeoutMs = 6000)
                if (res.isSuccess) {
                    "✅ Updated $hostsPath: $cleanIp  $cleanHost (backup saved at ${hostsPath}.bak)"
                } else {
                    "⚠️ Failed to edit $hostsPath (enable Magisk Systemless Hosts if /system is read-only):\n${res.combinedOutput}"
                }
            }
            "del", "rm", "remove" -> {
                if (!isValidDomainOrHost(domain)) {
                    return@withContext "Invalid domain: '$domain'. Example: tbrowser root-hosts del myapp.local"
                }
                val cleanHost = domain.trim().lowercase(Locale.US)
                val cmd = "cp '$hostsPath' '${hostsPath}.bak' 2>/dev/null; grep -vE '[[:space:]]${cleanHost}(\$|[[:space:]])' '$hostsPath' > /data/local/tmp/tb_hosts.tmp && cat /data/local/tmp/tb_hosts.tmp > '$hostsPath' && rm -f /data/local/tmp/tb_hosts.tmp"
                val res = commandRunner.exec(cmd, asRoot = true, timeoutMs = 6000)
                if (res.isSuccess) "✅ Removed '$cleanHost' from $hostsPath" else "⚠️ Failed: ${res.combinedOutput}"
            }
            else -> {
                val res = commandRunner.exec("cat '$hostsPath' 2>&1", asRoot = true, timeoutMs = 4000)
                val entries = parseHostsEntries(res.stdout)
                formatBox("📄 System Hosts ($hostsPath — ${entries.size} entries)", res.combinedOutput, res.exitCode)
            }
        }
    }

    suspend fun getPackages(filter: String = "", thirdPartyOnly: Boolean = false, full: Boolean = false): String = withContext(Dispatchers.IO) {
        val clean = sanitizeFilter(filter)
        val cap = if (full) 1000 else 100
        val flag = if (thirdPartyOnly) "-3" else ""
        val cmd = if (clean.isNotEmpty()) {
            "pm list packages $flag | sed 's/^package://' | grep -i '$clean' | sort | head -n $cap"
        } else {
            "pm list packages $flag | sed 's/^package://' | sort | head -n $cap"
        }
        val res = commandRunner.exec(cmd, asRoot = true, timeoutMs = 8000)
        formatBox("📦 Installed Packages${if (clean.isNotEmpty()) " (filter: $clean)" else ""}", res.combinedOutput, res.exitCode)
    }

    suspend fun getPackageInfo(pkg: String): String = withContext(Dispatchers.IO) {
        val clean = pkg.trim()
        if (!isValidPackageName(clean)) {
            return@withContext "Invalid package name: '$pkg'. Example: tbrowser root-pkg-info com.android.chrome"
        }
        val cmd = """
            echo "APK Path: $(pm path '$clean' 2>/dev/null)"
            dumpsys package '$clean' 2>/dev/null | grep -E 'versionName=|versionCode=|userId=|targetSdk=|firstInstallTime=|lastUpdateTime=|dataDir=' | head -n 20
        """.trimIndent()
        val res = commandRunner.exec(cmd, asRoot = true, timeoutMs = 8000)
        formatBox("🔎 Package Info: $clean", res.combinedOutput, res.exitCode)
    }

    suspend fun getLogcat(lines: Int = 80, filter: String = ""): String = withContext(Dispatchers.IO) {
        val n = lines.coerceIn(10, 1000)
        val clean = sanitizeFilter(filter)
        val cmd = if (clean.isNotEmpty()) {
            "logcat -d -t $n | grep -i '$clean' | tail -n $n"
        } else {
            "logcat -d -t $n"
        }
        val res = commandRunner.exec(cmd, asRoot = true, timeoutMs = 8000)
        formatBox("📜 System Logcat (last $n lines)", res.combinedOutput, res.exitCode)
    }

    suspend fun getDmesg(lines: Int = 60): String = withContext(Dispatchers.IO) {
        val n = lines.coerceIn(10, 500)
        val res = commandRunner.exec("dmesg 2>&1 | tail -n $n", asRoot = true, timeoutMs = 6000)
        formatBox("🧠 Kernel dmesg (last $n lines)", res.combinedOutput, res.exitCode)
    }

    suspend fun getBatteryAndThermal(): String = withContext(Dispatchers.IO) {
        val cmd = """
            echo "=== BATTERY ==="
            dumpsys battery 2>/dev/null | head -n 20
            echo ""
            echo "=== THERMAL ZONES ==="
            for z in /sys/class/thermal/thermal_zone*; do
              [ -f "${'$'}z/temp" ] && t=$(cat "${'$'}z/type" 2>/dev/null) && v=$(cat "${'$'}z/temp" 2>/dev/null) && echo "  ${'$'}t: ${'$'}v"
            done | head -n 25
        """.trimIndent()
        val res = commandRunner.exec(cmd, asRoot = true, timeoutMs = 6000)
        formatBox("🔋 Battery & Thermal Sensors", res.combinedOutput, res.exitCode)
    }

    suspend fun getAndroidSettings(namespaceInput: String, key: String = "", full: Boolean = false): String = withContext(Dispatchers.IO) {
        val ns = namespaceInput.trim().lowercase(Locale.US).let {
            if (it in setOf("system", "secure", "global")) it else "global"
        }
        val cleanKey = sanitizeFilter(key)
        val cap = if (full) 1000 else 80
        val cmd = if (cleanKey.isNotEmpty()) {
            "settings get $ns $cleanKey"
        } else {
            "settings list $ns | sort | head -n $cap"
        }
        val res = commandRunner.exec(cmd, asRoot = true, timeoutMs = 6000)
        formatBox("🛠️ Android Settings ($ns${if (cleanKey.isNotEmpty()) "/$cleanKey" else ""})", res.combinedOutput, res.exitCode)
    }

    suspend fun runSafeRootShell(command: String, timeoutMs: Long = 12_000L): ExecResult = withContext(Dispatchers.IO) {
        val blockReason = validateSafeCommand(command)
        if (blockReason != null) {
            return@withContext ExecResult(
                exitCode = 403,
                stdout = "",
                stderr = blockReason,
                durationMs = 0L,
                ranAsRoot = false
            )
        }
        commandRunner.exec(command, asRoot = true, timeoutMs = timeoutMs)
    }

    private fun formatBox(title: String, content: String, exitCode: Int): String = buildString {
        appendLine("============================================================")
        appendLine("  $title  (exit=$exitCode)")
        appendLine("============================================================")
        appendLine(content.ifBlank { "(No output — verify root permission is granted to Termux Browser in Magisk/KernelSU)" })
        appendLine("============================================================")
    }

    private fun jStr(v: String): String {
        val esc = v.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "")
        return "\"$esc\""
    }

    private fun jArr(items: List<String>): String = items.joinToString(prefix = "[", postfix = "]", separator = ",") { jStr(it) }
}
