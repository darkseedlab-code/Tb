package com.example.util

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Base64
import java.util.Locale

/**
 * Extended Kali NetHunter Chroot Administration, Environment & Bridge Tools (v6.4).
 *
 * Adds 16 additional chroot tools on top of NetHunterChrootManager:
 * 1.  bootChrootFull      - One-shot mount + DNS sync + tbrowser CLI install + status
 * 2.  getChrootSysInfo    - Kernel, OS release, chroot disk size, RAM, uptime & mounts
 * 3.  getChrootProcesses  - Running process inspection inside chroot (with filter)
 * 4.  getChrootPorts      - Listening TCP/UDP ports & sockets inside chroot
 * 5.  getChrootUsers      - Linux login accounts & sudo group members in chroot
 * 6.  getChrootEnv        - Runtime versions (bash, python3, node, go, ruby, java, tbrowser) & env
 * 7.  aptSearch           - Search Kali/Debian APT packages safely
 * 8.  aptRemove           - Remove validated APT packages inside chroot
 * 9.  aptClean            - Clean APT cache & autoremove orphaned packages
 * 10. manageAptRepos      - Inspect /etc/apt/sources.list or upgrade Kali mirror to HTTPS
 * 11. manageKex           - Kali NetHunter KeX (VNC desktop) status, start, stop & setup guide
 * 12. manageSsh           - Dedicated OpenSSH server manager (status, start, stop, port, keys)
 * 13. managePythonVenv    - Create/list PEP-668-safe Python virtual environments & pip install
 * 14. manageSharedStorage - Bridge /sdcard/TermuxBrowser <-> <chroot>/root/shared
 * 15. syncBrowserCookies  - Export live Termux Browser Netscape cookies.txt directly into chroot
 * 16. backupChrootConfig  - Archive Kali APT/SSH/DNS/shell configs into timestamped .tar.gz
 */
object NetHunterExtendedTools {

    // =========================================================================
    // Pure-JVM Input Validators & Command Builders
    // =========================================================================

    fun isValidVenvName(name: String): Boolean {
        val clean = name.trim()
        return clean.length in 1..40 && clean.matches(Regex("^[a-zA-Z0-9][a-zA-Z0-9._-]*$"))
    }

    fun isValidSearchToken(query: String): Boolean {
        val clean = query.trim()
        return clean.length in 1..60 && clean.matches(Regex("^[a-zA-Z0-9._+-]+$"))
    }

    fun isValidSafeFileName(name: String): Boolean {
        val clean = name.trim()
        return clean.isNotEmpty() &&
            clean.length <= 120 &&
            !clean.contains("..") &&
            !clean.startsWith("/") &&
            clean.matches(Regex("^[a-zA-Z0-9._/-]+$"))
    }

    fun isValidBackupDestDir(dir: String): Boolean {
        val clean = dir.trim()
        return clean.startsWith("/") &&
            clean.length in 4..160 &&
            !clean.contains("..") &&
            clean.matches(Regex("^/[a-zA-Z0-9._/-]+$"))
    }

    // =========================================================================
    // 1. One-Shot Kali NetHunter Chroot Bootstrap
    // =========================================================================

    suspend fun bootChrootFull(
        serverPort: Int = 8765,
        ns1: String = "1.1.1.1",
        ns2: String = "8.8.8.8"
    ): String = withContext(Dispatchers.IO) {
        val path = NetHunterChrootManager.detectChrootPath()
            ?: return@withContext NetHunterChrootManager.chrootNotFoundMsg()
        val mountOut = NetHunterChrootManager.mountChroot()
        val dnsOut = NetHunterChrootManager.syncChrootDns(ns1, ns2)
        val cliOut = NetHunterChrootManager.installCliIntoChroot(serverPort)
        val status = NetHunterChrootManager.getChrootStatus()
        buildString {
            appendLine("============================================================")
            appendLine("  🚀 Kali NetHunter Full Bootstrap Complete ($path)")
            appendLine("============================================================")
            appendLine("[1/3] Mount Filesystems : ${if (mountOut.contains("MOUNTED_OK")) "✅ OK" else "⚠️ Check below"}")
            appendLine("[2/3] Sync DNS          : ${if (dnsOut.contains(ns1)) "✅ $ns1 / $ns2" else "⚠️ Check below"}")
            appendLine("[3/3] tbrowser CLI      : ${if (cliOut.contains("Installed tbrowser")) "✅ Installed at /usr/local/bin/tbrowser" else "⚠️ Check below"}")
            appendLine("")
            append(status.formattedText)
        }
    }

    // =========================================================================
    // 2. Deep Chroot System Health & Info
    // =========================================================================

    suspend fun getChrootSysInfo(): String = withContext(Dispatchers.IO) {
        val path = NetHunterChrootManager.detectChrootPath()
            ?: return@withContext NetHunterChrootManager.chrootNotFoundMsg()
        val hostDisk = RootToolsManager.commandRunner.exec(
            "du -sh ${NetHunterChrootManager.shellSingleQuote(path)} 2>/dev/null || echo 'size: unavailable'",
            asRoot = true,
            timeoutMs = 8_000
        ).stdout.trim()
        val inner = """
            echo "--- OS & KERNEL ---"
            uname -a
            cat /etc/os-release 2>/dev/null | grep -E '^(PRETTY_NAME|VERSION_ID|ID)='
            echo ""
            echo "--- MEMORY & UPTIME ---"
            uptime 2>/dev/null
            free -h 2>/dev/null
            echo ""
            echo "--- DISK USAGE ---"
            df -h / 2>/dev/null
            echo ""
            echo "--- INSTALLED PACKAGES COUNT ---"
            dpkg -l 2>/dev/null | grep -c '^ii' | awk '{print "Installed .deb packages: " $1}'
        """.trimIndent()
        val res = RootToolsManager.commandRunner.exec(
            NetHunterChrootManager.buildChrootExecCommand(path, inner),
            asRoot = true,
            timeoutMs = 10_000
        )
        val combined = "Chroot Dir Size: $hostDisk\n\n${res.combinedOutput}"
        NetHunterChrootManager.formatBox("🖥️ Kali NetHunter System Info ($path)", combined, res.exitCode)
    }

    // =========================================================================
    // 3. Running Processes inside Chroot
    // =========================================================================

    suspend fun getChrootProcesses(filter: String = ""): String = withContext(Dispatchers.IO) {
        val path = NetHunterChrootManager.detectChrootPath()
            ?: return@withContext NetHunterChrootManager.chrootNotFoundMsg()
        val clean = RootToolsManager.sanitizeFilter(filter)
        val inner = if (clean.isNotEmpty()) {
            "ps aux 2>/dev/null | grep -iE 'PID|$clean' | head -n 80"
        } else {
            "ps aux --sort=-%mem 2>/dev/null | head -n 60 || ps -ef | head -n 60"
        }
        val res = RootToolsManager.commandRunner.exec(
            NetHunterChrootManager.buildChrootExecCommand(path, inner),
            asRoot = true,
            timeoutMs = 8_000
        )
        NetHunterChrootManager.formatBox(
            "⚙️ Kali Chroot Processes${if (clean.isNotEmpty()) " (filter: $clean)" else ""}",
            res.combinedOutput,
            res.exitCode
        )
    }

    // =========================================================================
    // 4. Listening Ports & Active Sockets inside Chroot
    // =========================================================================

    suspend fun getChrootPorts(): String = withContext(Dispatchers.IO) {
        val path = NetHunterChrootManager.detectChrootPath()
            ?: return@withContext NetHunterChrootManager.chrootNotFoundMsg()
        val inner = "ss -tulnp 2>/dev/null || netstat -tulnp 2>/dev/null || cat /proc/net/tcp /proc/net/udp | head -n 60"
        val res = RootToolsManager.commandRunner.exec(
            NetHunterChrootManager.buildChrootExecCommand(path, inner),
            asRoot = true,
            timeoutMs = 8_000
        )
        NetHunterChrootManager.formatBox("🔌 Kali Chroot Listening Ports & Sockets", res.combinedOutput, res.exitCode)
    }

    // =========================================================================
    // 5. Chroot Linux Users & Sudoers
    // =========================================================================

    suspend fun getChrootUsers(): String = withContext(Dispatchers.IO) {
        val path = NetHunterChrootManager.detectChrootPath()
            ?: return@withContext NetHunterChrootManager.chrootNotFoundMsg()
        val inner = """
            echo "--- LOGIN SHELL USERS (/etc/passwd) ---"
            grep -E '(bash|zsh|sh)$' /etc/passwd | cut -d: -f1,3,6,7
            echo ""
            echo "--- SUDO / ROOT GROUPS ---"
            grep -E '^(root|sudo|kali|adm):' /etc/group 2>/dev/null
        """.trimIndent()
        val res = RootToolsManager.commandRunner.exec(
            NetHunterChrootManager.buildChrootExecCommand(path, inner),
            asRoot = true,
            timeoutMs = 6_000
        )
        NetHunterChrootManager.formatBox("👤 Kali Chroot Accounts & Groups", res.combinedOutput, res.exitCode)
    }

    // =========================================================================
    // 6. Chroot Runtime & Environment Versions
    // =========================================================================

    suspend fun getChrootEnv(): String = withContext(Dispatchers.IO) {
        val path = NetHunterChrootManager.detectChrootPath()
            ?: return@withContext NetHunterChrootManager.chrootNotFoundMsg()
        val inner = """
            echo "PATH=${'$'}PATH"
            echo "HOME=${'$'}HOME | LANG=${'$'}LANG"
            echo ""
            echo "--- RUNTIME VERSIONS ---"
            for pair in "bash:bash --version | head -n 1" \
                        "python3:python3 --version 2>&1" \
                        "pip3:pip3 --version 2>&1" \
                        "node:node --version 2>&1" \
                        "go:go version 2>&1" \
                        "ruby:ruby --version 2>&1" \
                        "git:git --version 2>&1" \
                        "curl:curl --version 2>&1 | head -n 1" \
                        "openssl:openssl version 2>&1" \
                        "tbrowser:sed -n 's/^CLI_VERSION=\"\([^\"]*\)\".*/tbrowser v\1/p' /usr/local/bin/tbrowser 2>/dev/null | head -n 1"; do
              name="${'$'}{pair%%:*}"
              cmd="${'$'}{pair#*:}"
              out=$(eval "${'$'}cmd" 2>/dev/null | head -n 1)
              printf "  %-10s : %s\n" "${'$'}name" "${'$'}{out:-not installed}"
            done
        """.trimIndent()
        val res = RootToolsManager.commandRunner.exec(
            NetHunterChrootManager.buildChrootExecCommand(path, inner),
            asRoot = true,
            timeoutMs = 8_000
        )
        NetHunterChrootManager.formatBox("🧪 Kali Chroot Runtime & Env", res.combinedOutput, res.exitCode)
    }

    // =========================================================================
    // 7-10. Kali APT Search, Remove, Clean & Mirror Repo Manager
    // =========================================================================

    suspend fun aptSearch(query: String): String = withContext(Dispatchers.IO) {
        val path = NetHunterChrootManager.detectChrootPath()
            ?: return@withContext NetHunterChrootManager.chrootNotFoundMsg()
        val q = query.trim()
        if (!isValidSearchToken(q)) {
            return@withContext "Invalid APT search query: '$query'. Example: tbrowser nh-apt-search jq"
        }
        val inner = "apt-cache search -- ${NetHunterChrootManager.shellSingleQuote(q)} 2>&1 | head -n 60"
        val res = RootToolsManager.commandRunner.exec(
            NetHunterChrootManager.buildChrootExecCommand(path, inner),
            asRoot = true,
            timeoutMs = 10_000
        )
        NetHunterChrootManager.formatBox("🔍 Kali APT Search: $q", res.combinedOutput, res.exitCode)
    }

    suspend fun aptRemove(pkgInput: String): String = withContext(Dispatchers.IO) {
        val path = NetHunterChrootManager.detectChrootPath()
            ?: return@withContext NetHunterChrootManager.chrootNotFoundMsg()
        val pkgs = pkgInput.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
        if (pkgs.isEmpty() || pkgs.any { !NetHunterChrootManager.isValidPackageToken(it) }) {
            return@withContext "Invalid package name(s): '$pkgInput'. Example: tbrowser nh-apt-remove htop"
        }
        val pkgList = pkgs.joinToString(" ")
        val inner = "export DEBIAN_FRONTEND=noninteractive; apt-get remove -y $pkgList"
        val res = RootToolsManager.commandRunner.exec(
            NetHunterChrootManager.buildChrootExecCommand(path, inner),
            asRoot = true,
            timeoutMs = 25_000
        )
        NetHunterChrootManager.formatBox("🗑️ Kali APT Remove: $pkgList", res.combinedOutput, res.exitCode)
    }

    suspend fun aptClean(): String = withContext(Dispatchers.IO) {
        val path = NetHunterChrootManager.detectChrootPath()
            ?: return@withContext NetHunterChrootManager.chrootNotFoundMsg()
        val inner = "export DEBIAN_FRONTEND=noninteractive; apt-get -y autoremove && apt-get clean && apt-get autoclean && df -h /"
        val res = RootToolsManager.commandRunner.exec(
            NetHunterChrootManager.buildChrootExecCommand(path, inner),
            asRoot = true,
            timeoutMs = 25_000
        )
        NetHunterChrootManager.formatBox("🧹 Kali APT Autoremove & Cache Clean", res.combinedOutput, res.exitCode)
    }

    suspend fun manageAptRepos(actionInput: String = "list"): String = withContext(Dispatchers.IO) {
        val path = NetHunterChrootManager.detectChrootPath()
            ?: return@withContext NetHunterChrootManager.chrootNotFoundMsg()
        val action = actionInput.trim().lowercase(Locale.US)
        val inner = when (action) {
            "fix-https", "https" -> """
                cp /etc/apt/sources.list /etc/apt/sources.list.bak 2>/dev/null
                sed -i 's|http://http\.kali\.org|https://http.kali.org|g' /etc/apt/sources.list
                echo "Updated /etc/apt/sources.list to HTTPS (backup at /etc/apt/sources.list.bak):"
                cat /etc/apt/sources.list
            """.trimIndent()
            else -> """
                echo "--- /etc/apt/sources.list ---"
                cat /etc/apt/sources.list 2>/dev/null
                if [ -d /etc/apt/sources.list.d ] && [ -n "$(ls -A /etc/apt/sources.list.d 2>/dev/null)" ]; then
                  echo ""
                  echo "--- /etc/apt/sources.list.d/ ---"
                  head -n 40 /etc/apt/sources.list.d/* 2>/dev/null
                fi
            """.trimIndent()
        }
        val res = RootToolsManager.commandRunner.exec(
            NetHunterChrootManager.buildChrootExecCommand(path, inner),
            asRoot = true,
            timeoutMs = 8_000
        )
        NetHunterChrootManager.formatBox("📚 Kali APT Repositories ($action)", res.combinedOutput, res.exitCode)
    }

    // =========================================================================
    // 11. Kali NetHunter KeX (VNC Desktop) Manager
    // =========================================================================

    suspend fun manageKex(actionInput: String = "status"): String = withContext(Dispatchers.IO) {
        val path = NetHunterChrootManager.detectChrootPath()
            ?: return@withContext NetHunterChrootManager.chrootNotFoundMsg()
        val action = actionInput.trim().lowercase(Locale.US)
        val inner = when (action) {
            "start" -> """
                if command -v vncserver >/dev/null 2>&1; then
                  USER=root HOME=/root vncserver :1 -localhost yes 2>&1 || true
                  vncserver -list 2>&1
                elif command -v kex >/dev/null 2>&1; then
                  kex --start 2>&1
                else
                  echo "KeX / tigervnc-standalone-server not installed. Install with: tbrowser nh-install kali-win-kex tigervnc-standalone-server"
                fi
            """.trimIndent()
            "stop" -> """
                if command -v vncserver >/dev/null 2>&1; then
                  vncserver -kill :1 2>&1 || true
                  vncserver -list 2>&1
                elif command -v kex >/dev/null 2>&1; then
                  kex --stop 2>&1
                else
                  echo "KeX / vncserver not installed."
                fi
            """.trimIndent()
            else -> """
                echo "KeX Binary     : $(command -v kex 2>/dev/null || echo 'not installed')"
                echo "VNC Server     : $(command -v vncserver 2>/dev/null || echo 'not installed')"
                echo "Active Displays:"
                vncserver -list 2>/dev/null || echo "  (none running)"
                echo ""
                echo "VNC Ports (5900+):"
                ss -tulnp 2>/dev/null | grep -E ':590[0-9]' || echo "  (no VNC listener on 590x)"
            """.trimIndent()
        }
        val res = RootToolsManager.commandRunner.exec(
            NetHunterChrootManager.buildChrootExecCommand(path, inner),
            asRoot = true,
            timeoutMs = 12_000
        )
        NetHunterChrootManager.formatBox("🖥️ Kali NetHunter KeX Desktop ($action)", res.combinedOutput, res.exitCode)
    }

    // =========================================================================
    // 12. Dedicated Kali Chroot OpenSSH Server Manager
    // =========================================================================

    suspend fun manageSsh(actionInput: String = "status"): String = withContext(Dispatchers.IO) {
        val path = NetHunterChrootManager.detectChrootPath()
            ?: return@withContext NetHunterChrootManager.chrootNotFoundMsg()
        val action = actionInput.trim().lowercase(Locale.US)
        val inner = when (action) {
            "start" -> "mkdir -p /run/sshd && (ls /etc/ssh/ssh_host_* >/dev/null 2>&1 || ssh-keygen -A) && service ssh start 2>&1 && service ssh status 2>&1"
            "stop" -> "service ssh stop 2>&1 && service ssh status 2>&1"
            "restart" -> "mkdir -p /run/sshd && service ssh restart 2>&1 && service ssh status 2>&1"
            else -> """
                service ssh status 2>&1 || true
                echo ""
                echo "--- SSHD PORT & CONFIG ---"
                grep -E '^(Port|PermitRootLogin|PasswordAuthentication)' /etc/ssh/sshd_config 2>/dev/null || echo "(default sshd_config)"
                echo ""
                echo "--- HOST KEYS ---"
                ls -1 /etc/ssh/ssh_host_*.pub 2>/dev/null || echo "(no host keys yet — run nh-ssh start)"
            """.trimIndent()
        }
        val res = RootToolsManager.commandRunner.exec(
            NetHunterChrootManager.buildChrootExecCommand(path, inner),
            asRoot = true,
            timeoutMs = 12_000
        )
        NetHunterChrootManager.formatBox("🔐 Kali Chroot OpenSSH ($action)", res.combinedOutput, res.exitCode)
    }

    // =========================================================================
    // 13. PEP-668 Safe Python 3 Virtual Environment Manager
    // =========================================================================

    suspend fun managePythonVenv(
        actionInput: String = "list",
        venvName: String = "work",
        packagesInput: String = ""
    ): String = withContext(Dispatchers.IO) {
        val path = NetHunterChrootManager.detectChrootPath()
            ?: return@withContext NetHunterChrootManager.chrootNotFoundMsg()
        val action = actionInput.trim().lowercase(Locale.US)
        if (action == "list") {
            val inner = "mkdir -p /root/venvs && ls -la /root/venvs"
            val res = RootToolsManager.commandRunner.exec(
                NetHunterChrootManager.buildChrootExecCommand(path, inner),
                asRoot = true,
                timeoutMs = 8_000
            )
            return@withContext NetHunterChrootManager.formatBox("🐍 Kali Chroot Python Venvs (/root/venvs)", res.combinedOutput, res.exitCode)
        }

        if (!isValidVenvName(venvName)) {
            return@withContext "Invalid venv name: '$venvName'. Use letters/numbers/._- only (e.g. tbrowser nh-venv create work)."
        }

        val inner = when (action) {
            "create" -> "mkdir -p /root/venvs && python3 -m venv /root/venvs/$venvName 2>&1 && /root/venvs/$venvName/bin/python --version && echo 'Activate with: source /root/venvs/$venvName/bin/activate'"
            "pip", "install" -> {
                val pkgs = packagesInput.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
                if (pkgs.isEmpty() || pkgs.any { !NetHunterChrootManager.isValidPackageToken(it) }) {
                    return@withContext "Invalid pip package(s): '$packagesInput'. Example: tbrowser nh-venv pip work requests httpx"
                }
                val pkgList = pkgs.joinToString(" ")
                "if [ ! -x /root/venvs/$venvName/bin/pip ]; then mkdir -p /root/venvs && python3 -m venv /root/venvs/$venvName; fi && /root/venvs/$venvName/bin/pip install --upgrade $pkgList 2>&1"
            }
            else -> return@withContext "Usage: tbrowser nh-venv <list|create|pip> [venv_name] [packages...]"
        }

        val res = RootToolsManager.commandRunner.exec(
            NetHunterChrootManager.buildChrootExecCommand(path, inner),
            asRoot = true,
            timeoutMs = 30_000
        )
        NetHunterChrootManager.formatBox("🐍 Kali Python Venv ($action: $venvName)", res.combinedOutput, res.exitCode)
    }

    // =========================================================================
    // 14. Android /sdcard/TermuxBrowser <-> Kali /root/shared Bridge
    // =========================================================================

    suspend fun manageSharedStorage(
        actionInput: String = "ls",
        fileArg: String = ""
    ): String = withContext(Dispatchers.IO) {
        val path = NetHunterChrootManager.detectChrootPath()
            ?: return@withContext NetHunterChrootManager.chrootNotFoundMsg()
        val action = actionInput.trim().lowercase(Locale.US)
        val hostShare = "/sdcard/TermuxBrowser"
        val chrootShare = "$path/root/shared"
        val qHost = NetHunterChrootManager.shellSingleQuote(hostShare)
        val qChrootShare = NetHunterChrootManager.shellSingleQuote(chrootShare)

        val cmd = when (action) {
            "setup", "init" -> """
                mkdir -p $qHost $qChrootShare
                echo "Android Shared Folder : $hostShare"
                echo "Kali Chroot Folder    : /root/shared (host: $chrootShare)"
                ls -la $qHost 2>/dev/null | head -n 30
            """.trimIndent()
            "push" -> {
                if (!isValidSafeFileName(fileArg)) {
                    return@withContext "Invalid filename: '$fileArg'. Example: tbrowser nh-share push notes.txt"
                }
                val src = NetHunterChrootManager.shellSingleQuote("$hostShare/$fileArg")
                "mkdir -p $qHost $qChrootShare && cp -rf $src $qChrootShare/ && ls -lh $qChrootShare/"
            }
            "pull" -> {
                if (!isValidSafeFileName(fileArg)) {
                    return@withContext "Invalid filename: '$fileArg'. Example: tbrowser nh-share pull report.txt"
                }
                val src = NetHunterChrootManager.shellSingleQuote("$chrootShare/$fileArg")
                "mkdir -p $qHost $qChrootShare && cp -rf $src $qHost/ && ls -lh $qHost/"
            }
            else -> """
                mkdir -p $qHost $qChrootShare
                echo "=== Android Shared ($hostShare) ==="
                ls -lh $qHost 2>/dev/null | head -n 30
                echo ""
                echo "=== Kali Chroot Shared (/root/shared) ==="
                ls -lh $qChrootShare 2>/dev/null | head -n 30
            """.trimIndent()
        }

        val res = RootToolsManager.commandRunner.exec(cmd, asRoot = true, timeoutMs = 8_000)
        NetHunterChrootManager.formatBox("📂 Android <-> Kali Shared Bridge ($action)", res.combinedOutput, res.exitCode)
    }

    // =========================================================================
    // 15. Live Browser Session Cookies -> Kali Chroot Sync
    // =========================================================================

    suspend fun syncBrowserCookiesToChroot(
        targetUrl: String,
        netscapeCookiesText: String
    ): String = withContext(Dispatchers.IO) {
        val path = NetHunterChrootManager.detectChrootPath()
            ?: return@withContext NetHunterChrootManager.chrootNotFoundMsg()
        val destFile = "$path/root/tbrowser_cookies.txt"
        val qDest = NetHunterChrootManager.shellSingleQuote(destFile)
        val b64 = Base64.getEncoder().encodeToString(netscapeCookiesText.toByteArray(Charsets.UTF_8))
        val tmpB64 = "/data/local/tmp/tbrowser_nh_cookies.b64"
        val cmd = "mkdir -p ${NetHunterChrootManager.shellSingleQuote("$path/root")} && printf '%s' '$b64' > $tmpB64 && (base64 -d $tmpB64 > $qDest 2>/dev/null || toybox base64 -d $tmpB64 > $qDest 2>/dev/null || busybox base64 -d $tmpB64 > $qDest) && chmod 600 $qDest && rm -f $tmpB64 && wc -l $qDest"
        val res = RootToolsManager.commandRunner.exec(cmd, asRoot = true, timeoutMs = 6_000)
        val cookieCount = netscapeCookiesText.lines().count { it.isNotBlank() && !it.startsWith("#") }
        val summary = buildString {
            appendLine("Target URL    : $targetUrl")
            appendLine("Cookies Synced: $cookieCount")
            appendLine("Chroot Path   : /root/tbrowser_cookies.txt (host: $destFile)")
            appendLine("Usage in Kali : curl -b /root/tbrowser_cookies.txt \"$targetUrl\"")
            appendLine("Shell Result  : ${res.combinedOutput.trim()}")
        }
        NetHunterChrootManager.formatBox("🍪 Synced Browser Cookies -> Kali Chroot", summary, res.exitCode)
    }

    // =========================================================================
    // 16. Kali Chroot Config & Scripts Backup (.tar.gz)
    // =========================================================================

    suspend fun backupChrootConfig(destDirInput: String = "/sdcard/TermuxBrowser/nh_backups"): String = withContext(Dispatchers.IO) {
        val path = NetHunterChrootManager.detectChrootPath()
            ?: return@withContext NetHunterChrootManager.chrootNotFoundMsg()
        val destDir = destDirInput.trim().ifBlank { "/sdcard/TermuxBrowser/nh_backups" }
        if (!isValidBackupDestDir(destDir)) {
            return@withContext "Invalid backup destination directory: '$destDir'. Must be an absolute path without '..'."
        }
        val qDest = NetHunterChrootManager.shellSingleQuote(destDir)
        val qPath = NetHunterChrootManager.shellSingleQuote(path)
        val cmd = """
            mkdir -p $qDest
            TS=$(date +%Y%m%d_%H%M%S 2>/dev/null || echo "latest")
            OUT="$destDir/kali_nh_config_${'$'}TS.tar.gz"
            cd $qPath && tar -czf "${'$'}OUT" \
              etc/apt/sources.list etc/resolv.conf etc/ssh/sshd_config \
              root/.bashrc root/.zshrc usr/local/bin/tbrowser 2>/dev/null || true
            ls -lh "${'$'}OUT" 2>/dev/null || echo "Backup file check failed at ${'$'}OUT"
        """.trimIndent()
        val res = RootToolsManager.commandRunner.exec(cmd, asRoot = true, timeoutMs = 12_000)
        NetHunterChrootManager.formatBox("💾 Kali Chroot Config Backup", res.combinedOutput, res.exitCode)
    }
}
