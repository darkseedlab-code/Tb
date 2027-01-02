package com.example.server

import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.zip.GZIPOutputStream

/**
 * Pure-Kotlin generator for tbrowser's Public Mode lightweight package repository.
 *
 * Mirrors Termux's `pkg update && pkg upgrade` model:
 * - Publishes tiny gzipped CLI & docs packages (~60–95 KB instead of a 25–40 MB APK).
 * - Ships a tiny `public-index.json` (~1 KB) with SHA-256 hashes & versions for ETag/304 delta checks.
 * - Keeps the existing full-APK GitHub Actions OTA release (`latest-apk`) cleanly referenced as optional.
 */
object TermuxPkgGenerator {

    const val SCHEMA_VERSION = 1
    const val PUBLIC_RELEASE_TAG = "public-pkg"
    const val PUBLIC_INDEX_FILE = "public-index.json"
    const val CLI_PKG_NAME = "tbrowser-cli"
    const val CLI_PKG_FILE = "tbrowser-cli.sh.gz"
    const val DOCS_PKG_NAME = "tbrowser-docs"
    const val DOCS_PKG_FILE = "tbrowser-docs.json.gz"
    const val APP_PKG_NAME = "tbrowser-app"
    const val INSTALL_SCRIPT_FILE = "install-public.sh"

    data class PkgArtifact(
        val name: String,
        val fileName: String,
        val version: String,
        val description: String,
        val rawBytes: ByteArray,
        val gzipBytes: ByteArray,
        val rawSha256: String,
        val sha256: String
    ) {
        val rawSizeBytes: Long get() = rawBytes.size.toLong()
        val compressedSizeBytes: Long get() = gzipBytes.size.toLong()
    }

    data class PublicBundle(
        val indexJson: String,
        val indexEtag: String,
        val cli: PkgArtifact,
        val docs: PkgArtifact,
        val installScript: String
    )

    fun sha256Hex(bytes: ByteArray): String {
        val md = MessageDigest.getInstance("SHA-256")
        val digest = md.digest(bytes)
        val sb = StringBuilder(digest.size * 2)
        for (b in digest) {
            val v = b.toInt() and 0xFF
            sb.append("0123456789abcdef"[v ushr 4])
            sb.append("0123456789abcdef"[v and 0x0F])
        }
        return sb.toString()
    }

    fun gzipBytes(raw: ByteArray): ByteArray {
        val bos = ByteArrayOutputStream(raw.size / 3 + 64)
        GZIPOutputStream(bos).use { gz ->
            gz.write(raw)
        }
        return bos.toByteArray()
    }

    fun isoNowUtc(): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
        sdf.timeZone = TimeZone.getTimeZone("UTC")
        return sdf.format(Date())
    }

    private fun jsonEsc(value: String): String {
        val sb = StringBuilder(value.length + 8)
        for (ch in value) {
            when (ch) {
                '\\' -> sb.append("\\\\")
                '"' -> sb.append("\\\"")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> {
                    if (ch.code < 0x20) {
                        sb.append(String.format(Locale.US, "\\u%04x", ch.code))
                    } else {
                        sb.append(ch)
                    }
                }
            }
        }
        return sb.toString()
    }

    fun buildCliPackage(port: Int = 8765): PkgArtifact {
        val script = TermuxCliScriptGenerator.generateTermuxBashCliScript(port)
        val raw = script.toByteArray(StandardCharsets.UTF_8)
        val gz = gzipBytes(raw)
        return PkgArtifact(
            name = CLI_PKG_NAME,
            fileName = CLI_PKG_FILE,
            version = TermuxCliScriptGenerator.CLI_VERSION,
            description = "tbrowser CLI + Gemini Multi-Key Agent + OpenCode Root Agent ULTRA + pkg manager",
            rawBytes = raw,
            gzipBytes = gz,
            rawSha256 = sha256Hex(raw),
            sha256 = sha256Hex(gz)
        )
    }

    fun buildDocsPackage(): PkgArtifact {
        val commands = TermuxCliScriptGenerator.extractAllTopLevelCommands().toList().sorted()
        val cmdJson = commands.joinToString(",") { "\"${jsonEsc(it)}\"" }
        val json = """{"version":"${jsonEsc(TermuxCliScriptGenerator.CLI_VERSION)}","commandCount":${commands.size},"commands":[$cmdJson]}"""
        val raw = json.toByteArray(StandardCharsets.UTF_8)
        val gz = gzipBytes(raw)
        return PkgArtifact(
            name = DOCS_PKG_NAME,
            fileName = DOCS_PKG_FILE,
            version = TermuxCliScriptGenerator.CLI_VERSION,
            description = "Offline command index & cheatsheet metadata (${commands.size} commands)",
            rawBytes = raw,
            gzipBytes = gz,
            rawSha256 = sha256Hex(raw),
            sha256 = sha256Hex(gz)
        )
    }

    fun buildPublicIndexJson(
        repo: String = "",
        appVersion: String = TermuxCliScriptGenerator.CLI_VERSION,
        commitSha: String = "",
        builtAt: String = isoNowUtc(),
        cli: PkgArtifact,
        docs: PkgArtifact,
        apkSizeBytes: Long = 0L,
        apkSha256: String = ""
    ): String {
        val cleanRepo = repo.trim().removePrefix("https://github.com/").removePrefix("http://github.com/").removeSuffix(".git").trim('/')
        val shortCommit = if (commitSha.length >= 7) commitSha.substring(0, 7) else commitSha
        val cliUrl = if (cleanRepo.isNotEmpty()) {
            "https://github.com/$cleanRepo/releases/download/$PUBLIC_RELEASE_TAG/${cli.fileName}"
        } else {
            ""
        }
        val docsUrl = if (cleanRepo.isNotEmpty()) {
            "https://github.com/$cleanRepo/releases/download/$PUBLIC_RELEASE_TAG/${docs.fileName}"
        } else {
            ""
        }
        val apkUrl = if (cleanRepo.isNotEmpty()) {
            "https://github.com/$cleanRepo/releases/download/latest-apk/TermuxBrowser-debug.apk"
        } else {
            ""
        }
        val appPkgBlock = """
    {
      "name": "$APP_PKG_NAME",
      "version": "${jsonEsc(appVersion)}",
      "file": "TermuxBrowser-debug.apk",
      "url": "${jsonEsc(apkUrl)}",
      "sizeBytes": $apkSizeBytes,
      "compressedBytes": $apkSizeBytes,
      "sha256": "${jsonEsc(apkSha256)}",
      "rawSha256": "${jsonEsc(apkSha256)}",
      "optional": true,
      "autoUpgrade": false,
      "description": "Full Android APK (optional — only downloaded on --with-app or 'tbrowser update --full-apk')"
    }""".trimIndent()

        return buildString {
            appendLine("{")
            appendLine("  \"schema\": $SCHEMA_VERSION,")
            appendLine("  \"channel\": \"public\",")
            appendLine("  \"releaseTag\": \"$PUBLIC_RELEASE_TAG\",")
            appendLine("  \"repo\": \"${jsonEsc(cleanRepo)}\",")
            appendLine("  \"commit\": \"${jsonEsc(commitSha)}\",")
            appendLine("  \"shortCommit\": \"${jsonEsc(shortCommit)}\",")
            appendLine("  \"appVersion\": \"${jsonEsc(appVersion)}\",")
            appendLine("  \"builtAt\": \"${jsonEsc(builtAt)}\",")
            appendLine("  \"packages\": [")
            appendLine("    {")
            appendLine("      \"name\": \"${cli.name}\",")
            appendLine("      \"version\": \"${jsonEsc(cli.version)}\",")
            appendLine("      \"file\": \"${cli.fileName}\",")
            appendLine("      \"url\": \"${jsonEsc(cliUrl)}\",")
            appendLine("      \"sizeBytes\": ${cli.rawSizeBytes},")
            appendLine("      \"compressedBytes\": ${cli.compressedSizeBytes},")
            appendLine("      \"sha256\": \"${cli.sha256}\",")
            appendLine("      \"rawSha256\": \"${cli.rawSha256}\",")
            appendLine("      \"optional\": false,")
            appendLine("      \"autoUpgrade\": true,")
            appendLine("      \"description\": \"${jsonEsc(cli.description)}\"")
            appendLine("    },")
            appendLine("    {")
            appendLine("      \"name\": \"${docs.name}\",")
            appendLine("      \"version\": \"${jsonEsc(docs.version)}\",")
            appendLine("      \"file\": \"${docs.fileName}\",")
            appendLine("      \"url\": \"${jsonEsc(docsUrl)}\",")
            appendLine("      \"sizeBytes\": ${docs.rawSizeBytes},")
            appendLine("      \"compressedBytes\": ${docs.compressedSizeBytes},")
            appendLine("      \"sha256\": \"${docs.sha256}\",")
            appendLine("      \"rawSha256\": \"${docs.rawSha256}\",")
            appendLine("      \"optional\": false,")
            appendLine("      \"autoUpgrade\": true,")
            appendLine("      \"description\": \"${jsonEsc(docs.description)}\"")
            appendLine("    },")
            append(appPkgBlock.prependIndent("    "))
            appendLine()
            appendLine("  ]")
            append("}")
        }
    }

    fun buildPublicBundle(
        port: Int = 8765,
        repo: String = "",
        commitSha: String = "",
        builtAt: String = isoNowUtc(),
        apkSizeBytes: Long = 0L,
        apkSha256: String = ""
    ): PublicBundle {
        val cli = buildCliPackage(port)
        val docs = buildDocsPackage()
        val index = buildPublicIndexJson(
            repo = repo,
            appVersion = TermuxCliScriptGenerator.CLI_VERSION,
            commitSha = commitSha,
            builtAt = builtAt,
            cli = cli,
            docs = docs,
            apkSizeBytes = apkSizeBytes,
            apkSha256 = apkSha256
        )
        val etag = "\"" + sha256Hex(index.toByteArray(StandardCharsets.UTF_8)).substring(0, 16) + "\""
        val install = generatePublicInstallScript(defaultRepo = repo)
        return PublicBundle(
            indexJson = index,
            indexEtag = etag,
            cli = cli,
            docs = docs,
            installScript = install
        )
    }

    /**
     * Generates a standalone zero-auth Termux bootstrap installer script for Public Mode.
     * Anyone can install `tbrowser` directly with:
     *   curl -fsSL https://github.com/<owner>/<repo>/releases/download/public-pkg/install-public.sh | bash
     */
    fun generatePublicInstallScript(defaultRepo: String = ""): String {
        val d = "$"
        val cleanRepo = defaultRepo.trim().removePrefix("https://github.com/").removePrefix("http://github.com/").removeSuffix(".git").trim('/')
        return """#!/usr/bin/env bash
# ==============================================================================
# tbrowser Public Mode Zero-Auth Installer (Termux Package-Style, Low Data)
# Installs tbrowser-cli (~60-95 KB gzip) with SHA-256 verification — no APK needed!
# ==============================================================================
set -e

REPO="${d}{TBROWSER_PKG_REPO:-$cleanRepo}"
TAG="${d}{TBROWSER_PKG_TAG:-$PUBLIC_RELEASE_TAG}"
BASE_URL="${d}{TBROWSER_PKG_URL:-}"
PKG_DIR="${d}{TBROWSER_PKG_DIR:-${d}{HOME:-/tmp}/.tbrowser_pkg}"
TARGET_BIN="${d}{TBROWSER_BIN:-}"

if [ -z "${d}TARGET_BIN" ]; then
    if [ -n "${d}PREFIX" ] && [ -d "${d}PREFIX/bin" ]; then
        TARGET_BIN="${d}PREFIX/bin/tbrowser"
    elif [ -d "/usr/local/bin" ] && [ -w "/usr/local/bin" ]; then
        TARGET_BIN="/usr/local/bin/tbrowser"
    else
        mkdir -p "${d}HOME/.local/bin"
        TARGET_BIN="${d}HOME/.local/bin/tbrowser"
    fi
fi

if [ -z "${d}BASE_URL" ]; then
    if [ -z "${d}REPO" ]; then
        echo "[!] Set TBROWSER_PKG_REPO=<owner>/<repo> or TBROWSER_PKG_URL=<https://.../feed>"
        exit 1
    fi
    BASE_URL="https://github.com/${d}REPO/releases/download/${d}TAG"
fi
BASE_URL="${d}{BASE_URL%/}"

case "${d}BASE_URL" in
    https://*|http://127.0.0.1*|http://localhost*) ;;
    *)
        echo "[!] Refusing insecure non-HTTPS package URL: ${d}BASE_URL"
        exit 1
        ;;
esac

mkdir -p "${d}PKG_DIR"
tmp_idx="${d}{TMPDIR:-/tmp}/tb_pub_idx_${d}${d}.json"
tmp_gz="${d}{TMPDIR:-/tmp}/tb_pub_cli_${d}${d}.sh.gz"
tmp_sh="${d}{TMPDIR:-/tmp}/tb_pub_cli_${d}${d}.sh"
trap 'rm -f "${d}tmp_idx" "${d}tmp_gz" "${d}tmp_sh"' EXIT

echo "[*] Fetching public package index (${d}BASE_URL/$PUBLIC_INDEX_FILE)..."
curl -fsSL "${d}BASE_URL/$PUBLIC_INDEX_FILE" -o "${d}tmp_idx"

meta=${d}(python3 -c '
import json, sys
d = json.load(open(sys.argv[1]))
for p in d.get("packages", []):
    if p.get("name") == "$CLI_PKG_NAME":
        print(p.get("version",""))
        print(p.get("file","$CLI_PKG_FILE"))
        print(p.get("sha256",""))
        print(p.get("rawSha256",""))
        print(p.get("compressedBytes",0))
        sys.exit(0)
sys.exit(1)
' "${d}tmp_idx")
pkg_ver=${d}(printf '%s\n' "${d}meta" | sed -n '1p')
pkg_file=${d}(printf '%s\n' "${d}meta" | sed -n '2p')
pkg_sha=${d}(printf '%s\n' "${d}meta" | sed -n '3p')
pkg_raw_sha=${d}(printf '%s\n' "${d}meta" | sed -n '4p')
pkg_bytes=${d}(printf '%s\n' "${d}meta" | sed -n '5p')

echo "[*] Downloading $CLI_PKG_NAME v${d}pkg_ver (${d}pkg_bytes bytes gzip)..."
curl -fsSL "${d}BASE_URL/${d}pkg_file" -o "${d}tmp_gz"

if [ -n "${d}pkg_sha" ]; then
    got_sha=${d}(sha256sum "${d}tmp_gz" | awk '{print ${d}1}')
    if [ "${d}got_sha" != "${d}pkg_sha" ]; then
        echo "[!] Archive SHA-256 mismatch! Expected ${d}pkg_sha, got ${d}got_sha"
        exit 1
    fi
fi

gzip -dc "${d}tmp_gz" > "${d}tmp_sh"
if [ -n "${d}pkg_raw_sha" ]; then
    got_raw=${d}(sha256sum "${d}tmp_sh" | awk '{print ${d}1}')
    if [ "${d}got_raw" != "${d}pkg_raw_sha" ]; then
        echo "[!] Script SHA-256 mismatch! Expected ${d}pkg_raw_sha, got ${d}got_raw"
        exit 1
    fi
fi

grep -q "CLI_VERSION=" "${d}tmp_sh"
bash -n "${d}tmp_sh"
[ -f "${d}TARGET_BIN" ] && cp "${d}TARGET_BIN" "${d}PKG_DIR/tbrowser.bak" 2>/dev/null || true
chmod 755 "${d}tmp_sh"
mv "${d}tmp_sh" "${d}TARGET_BIN"
cp "${d}tmp_idx" "${d}PKG_DIR/index.json"

umask 077
cat > "${d}PKG_DIR/repo.conf" <<TBPC
TBROWSER_PKG_REPO="${d}REPO"
TBROWSER_PKG_URL="${d}BASE_URL"
TBROWSER_PKG_TAG="${d}TAG"
TBROWSER_PKG_MODE="both"
TBPC
chmod 600 "${d}PKG_DIR/repo.conf" 2>/dev/null || true

python3 -c '
import json, sys, time
path, ver, sha, rsha = sys.argv[1:5]
try:
    cur = json.load(open(path))
except Exception:
    cur = {}
cur["$CLI_PKG_NAME"] = {"version": ver, "sha256": sha, "rawSha256": rsha, "updatedAt": time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime())}
open(path, "w").write(json.dumps(cur, indent=2))
' "${d}PKG_DIR/installed.json" "${d}pkg_ver" "${d}pkg_sha" "${d}pkg_raw_sha"

echo "[✓] Installed $CLI_PKG_NAME v${d}pkg_ver -> ${d}TARGET_BIN"
echo "[i] Next time just run: tbrowser pkg update && tbrowser pkg upgrade"
"""
    }
}
