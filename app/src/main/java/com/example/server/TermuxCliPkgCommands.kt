package com.example.server

/**
 * Generates Termux-style lightweight Public Mode package management commands (`tbrowser pkg ...`
 * and `tbrowser update-mode ...`) inside the `tbrowser` bash CLI.
 *
 * Both update systems coexist:
 *   1. Legacy Full-APK OTA (`tbrowser update` / `tbrowser update-config`) — unchanged!
 *   2. New Public Package Mode (`tbrowser pkg update && tbrowser pkg upgrade`) — downloads only
 *      ~60–95 KB gzipped CLI & docs packages with ETag/304 caching and SHA-256 verification.
 */
object TermuxCliPkgCommands {

    fun generatePkgUsageBlock(): String {
        return """    echo "[1B] Public Mode & Termux-Style Package Upgrades (Low Data ~60-95 KB!):"
    echo "  pkg update | pkg check            Check public package index (~1 KB w/ ETag 304!)"
    echo "  pkg upgrade [pkg|--with-app|--dry-run|--force]  Upgrade changed CLI/docs pkgs only"
    echo "  pkg all | pkg up                  1-command update + upgrade (like Termux 'pkg upgrade')"
    echo "  pkg list [--upgradable]           Show installed vs latest packages & KB sizes"
    echo "  pkg search [word]                 Search commands offline from tbrowser-docs pkg"
    echo "  pkg info <pkg>                    Show package SHA-256, sizes, feed URL & status"
    echo "  pkg rollback                      Restore previous tbrowser CLI backup instantly"
    echo "  pkg doctor | pkg test             Check health or run safe end-to-end self-test!"
    echo "  pkg repo <auto|owner/repo|https://url|local|show|clear>  Set public/private feed"
    echo "  pkg mode <both|public|ota|show>   Control default 'tbrowser update' mode (keep both!)"
    echo "  pkg export [out_dir]              Export public-index.json + .gz pkgs from app"
    echo "  update-mode <both|public|ota|show> Shortcut alias for 'tbrowser pkg mode'"
    echo "  update --pkg | --full-apk         Force lightweight pkg mode or full APK OTA once"
    echo ""
"""
    }

    fun generatePkgHelpers(): String {
        val d = "$"
        return """# ===== Public Package Mode Helpers (Termux pkg-style, zero-auth, low-data) =====
TB_PKG_DIR="${d}{TBROWSER_PKG_DIR:-${d}{HOME:-/tmp}/.tbrowser_pkg}"
TB_PKG_CONF="${d}TB_PKG_DIR/repo.conf"
TB_PKG_INDEX="${d}TB_PKG_DIR/index.json"
TB_PKG_ETAG="${d}TB_PKG_DIR/index.etag"
TB_PKG_INSTALLED="${d}TB_PKG_DIR/installed.json"
TB_PKG_BACKUP="${d}TB_PKG_DIR/tbrowser.bak"

_tb_pkg_load_conf() {
    TBROWSER_PKG_REPO=""
    TBROWSER_PKG_URL=""
    TBROWSER_PKG_TAG="${TermuxPkgGenerator.PUBLIC_RELEASE_TAG}"
    TBROWSER_PKG_MODE="both"
    [ -f "${d}TB_PKG_CONF" ] && . "${d}TB_PKG_CONF"
    # Allow explicit environment overrides for CI/testing
    [ -n "${d}{TBROWSER_PKG_REPO_OVERRIDE:-}" ] && TBROWSER_PKG_REPO="${d}TBROWSER_PKG_REPO_OVERRIDE"
    [ -n "${d}{TBROWSER_PKG_URL_OVERRIDE:-}" ] && TBROWSER_PKG_URL="${d}TBROWSER_PKG_URL_OVERRIDE"
    [ -n "${d}{TBROWSER_PKG_MODE_OVERRIDE:-}" ] && TBROWSER_PKG_MODE="${d}TBROWSER_PKG_MODE_OVERRIDE"
    [ -z "${d}TBROWSER_PKG_TAG" ] && TBROWSER_PKG_TAG="${TermuxPkgGenerator.PUBLIC_RELEASE_TAG}"
    [ -z "${d}TBROWSER_PKG_MODE" ] && TBROWSER_PKG_MODE="both"
}

_tb_pkg_save_conf() {
    mkdir -p "${d}TB_PKG_DIR"
    umask 077
    cat > "${d}TB_PKG_CONF" <<TBPCFG
TBROWSER_PKG_REPO="${d}TBROWSER_PKG_REPO"
TBROWSER_PKG_URL="${d}TBROWSER_PKG_URL"
TBROWSER_PKG_TAG="${d}TBROWSER_PKG_TAG"
TBROWSER_PKG_MODE="${d}TBROWSER_PKG_MODE"
TBPCFG
    chmod 600 "${d}TB_PKG_CONF" 2>/dev/null || true
}

_tb_pkg_resolve_base_url() {
    if [ -n "${d}TBROWSER_PKG_URL" ]; then
        printf '%s' "${d}{TBROWSER_PKG_URL%/}"
        return 0
    fi
    if [ -n "${d}TBROWSER_PKG_REPO" ]; then
        printf '%s' "https://github.com/${d}TBROWSER_PKG_REPO/releases/download/${d}TBROWSER_PKG_TAG"
        return 0
    fi
    # Fallback: reuse existing update-config repo if set
    local _ota_conf="${d}{TBROWSER_UPDATE_CONF:-${d}{HOME:-/tmp}/.tbrowser_update.conf}"
    if [ -f "${d}_ota_conf" ]; then
        local _ota_repo=""
        _ota_repo=${d}(sed -n 's/^TBROWSER_REPO="\([^"]*\)".*/\1/p' "${d}_ota_conf" | head -n 1)
        if [ -n "${d}_ota_repo" ]; then
            printf '%s' "https://github.com/${d}_ota_repo/releases/download/${d}TBROWSER_PKG_TAG"
            return 0
        fi
    fi
    # Last fallback: local running Termux Browser server mirror
    printf '%s' "${d}BASE/pkg"
    return 0
}

_tb_pkg_check_url_safe() {
    case "${d}1" in
        https://*|http://127.0.0.1*|http://localhost*|http://\[::1\]*) return 0 ;;
        *)
            echo "[!] Refusing insecure non-HTTPS package URL: ${d}1" >&2
            echo "    Use https://... (or http://127.0.0.1/... for local app mirror)." >&2
            return 1
            ;;
    esac
}

_tb_pkg_target_bin() {
    local tb="${d}0"
    if [ -d "${d}tb" ] || [ ! -w "${d}tb" ]; then
        if [ -n "${d}PREFIX" ] && [ -d "${d}PREFIX/bin" ]; then
            tb="${d}PREFIX/bin/tbrowser"
        elif [ -d "/usr/local/bin" ]; then
            tb="/usr/local/bin/tbrowser"
        fi
    fi
    printf '%s' "${d}tb"
}

_tb_pkg_fmt_bytes() {
    python3 -c '
import sys
n = int(sys.argv[1] or 0)
if n >= 1048576:
    print(f"{n/1048576:.2f} MB")
elif n >= 1024:
    print(f"{n/1024:.1f} KB")
else:
    print(f"{n} B")
' "${d}1"
}

_tb_pkg_sha256() {
    if command -v sha256sum >/dev/null 2>&1; then
        sha256sum "${d}1" | awk '{print ${d}1}'
    else
        python3 -c 'import hashlib,sys; print(hashlib.sha256(open(sys.argv[1],"rb").read()).hexdigest())' "${d}1"
    fi
}

_tb_pkg_effective_repo() {
    if [ -n "${d}TBROWSER_PKG_REPO" ]; then
        printf '%s' "${d}TBROWSER_PKG_REPO"
        return 0
    fi
    local _ota_conf="${d}{TBROWSER_UPDATE_CONF:-${d}{HOME:-/tmp}/.tbrowser_update.conf}"
    if [ -f "${d}_ota_conf" ]; then
        sed -n 's/^TBROWSER_REPO="\([^"]*\)".*/\1/p' "${d}_ota_conf" | head -n 1
    fi
}

_tb_pkg_gh_ready() {
    [ "${d}{TBROWSER_DISABLE_GH:-0}" != "1" ] && command -v gh >/dev/null 2>&1 && { gh auth status >/dev/null 2>&1 || [ -n "${d}(gh auth token 2>/dev/null | tr -d '\r\n')" ]; }
}

_tb_pkg_fetch_index() {
    local quiet="${d}{1:-false}"
    mkdir -p "${d}TB_PKG_DIR"
    local feed_base idx_url tmp_idx tmp_hdr etag_in http_code new_etag eff_repo
    feed_base=${d}(_tb_pkg_resolve_base_url)
    eff_repo=${d}(_tb_pkg_effective_repo)
    _tb_pkg_check_url_safe "${d}feed_base" || return 1
    if [ "${d}feed_base" = "${d}BASE/pkg" ]; then
        idx_url="${d}BASE/pkg/index.json"
    else
        idx_url="${d}feed_base/${TermuxPkgGenerator.PUBLIC_INDEX_FILE}"
    fi
    tmp_idx="${d}{TMPDIR:-/tmp}/tb_pkg_idx_${d}${d}.json"
    tmp_hdr="${d}{TMPDIR:-/tmp}/tb_pkg_hdr_${d}${d}.txt"
    etag_in=""
    [ -f "${d}TB_PKG_ETAG" ] && [ -f "${d}TB_PKG_INDEX" ] && etag_in=${d}(tr -d '\r\n' < "${d}TB_PKG_ETAG")

    if [ -n "${d}etag_in" ]; then
        http_code=${d}("${d}REAL_CURL" -sL --connect-timeout 8 --max-time 20 -H "If-None-Match: ${d}etag_in" -D "${d}tmp_hdr" -o "${d}tmp_idx" -w "%{http_code}" "${d}idx_url" 2>/dev/null)
    else
        http_code=${d}("${d}REAL_CURL" -sL --connect-timeout 8 --max-time 20 -D "${d}tmp_hdr" -o "${d}tmp_idx" -w "%{http_code}" "${d}idx_url" 2>/dev/null)
    fi

    if [ "${d}http_code" = "304" ] && [ -f "${d}TB_PKG_INDEX" ]; then
        rm -f "${d}tmp_idx" "${d}tmp_hdr"
        [ "${d}quiet" != "true" ] && echo "Hit:1 ${d}feed_base [${TermuxPkgGenerator.PUBLIC_RELEASE_TAG}] (304 Not Modified — 0 B body!)"
        return 0
    fi
    if [ "${d}http_code" = "200" ] && [ -s "${d}tmp_idx" ] && grep -q '"packages"' "${d}tmp_idx"; then
        local idx_bytes
        idx_bytes=${d}(wc -c < "${d}tmp_idx" | tr -d '[:space:]')
        mv "${d}tmp_idx" "${d}TB_PKG_INDEX"
        new_etag=${d}(grep -i '^etag:' "${d}tmp_hdr" | tail -n 1 | sed -E 's/^[Ee][Tt][Aa][Gg]:[[:space:]]*//' | tr -d '\r\n')
        [ -n "${d}new_etag" ] && printf '%s' "${d}new_etag" > "${d}TB_PKG_ETAG"
        rm -f "${d}tmp_hdr"
        [ "${d}quiet" != "true" ] && echo "Get:1 ${d}feed_base [${TermuxPkgGenerator.PUBLIC_RELEASE_TAG}] (${d}(_tb_pkg_fmt_bytes "${d}idx_bytes"))"
        return 0
    fi
    # Automatic private-repo fallback via logged-in gh CLI when public URL returns 404/403
    if [ -n "${d}eff_repo" ] && [ -z "${d}TBROWSER_PKG_URL" ] && _tb_pkg_gh_ready; then
        if gh release download "${d}TBROWSER_PKG_TAG" -R "${d}eff_repo" -p "${TermuxPkgGenerator.PUBLIC_INDEX_FILE}" -O "${d}tmp_idx" --clobber >/dev/null 2>&1 && [ -s "${d}tmp_idx" ] && grep -q '"packages"' "${d}tmp_idx"; then
            local gh_bytes
            gh_bytes=${d}(wc -c < "${d}tmp_idx" | tr -d '[:space:]')
            mv "${d}tmp_idx" "${d}TB_PKG_INDEX"
            rm -f "${d}tmp_hdr"
            [ "${d}quiet" != "true" ] && echo "Get:1 gh://${d}eff_repo [${d}TBROWSER_PKG_TAG] (${d}(_tb_pkg_fmt_bytes "${d}gh_bytes"), private-repo auto-auth)"
            return 0
        fi
    fi
    rm -f "${d}tmp_idx" "${d}tmp_hdr"
    echo "[!] Failed to fetch public package index (HTTP ${d}{http_code:-0}) from:" >&2
    echo "    ${d}idx_url" >&2
    if [ "${d}feed_base" = "${d}BASE/pkg" ]; then
        echo "[i] Fix: Open Termux Browser app OR set repo once: tbrowser pkg repo <owner>/<repo>" >&2
    else
        echo "[i] Fix: Ensure '${d}TBROWSER_PKG_TAG' release exists (GitHub Actions -> publish-pkg.yml), or run 'tbrowser pkg repo local'." >&2
    fi
    return 1
}

_tb_pkg_run_summary() {
    local target_bin
    target_bin=${d}(_tb_pkg_target_bin)
    python3 - "${d}TB_PKG_INDEX" "${d}TB_PKG_INSTALLED" "${d}CLI_VERSION" "${d}{1:-summary}" "${d}target_bin" "${d}TB_PKG_DIR" <<'PYEOF'
import hashlib, json, sys, os

idx_path, inst_path, cli_ver, mode, target_bin, pkg_dir = sys.argv[1:7]
idx = json.load(open(idx_path))
try:
    inst = json.load(open(inst_path))
except Exception:
    inst = {}

def fmt_b(n):
    n = int(n or 0)
    if n >= 1048576:
        return f"{n/1048576:.2f} MB"
    if n >= 1024:
        return f"{n/1024:.1f} KB"
    return f"{n} B"

def file_sha256(path):
    try:
        if path and os.path.isfile(path):
            h = hashlib.sha256()
            with open(path, "rb") as f:
                for chunk in iter(lambda: f.read(65536), b""):
                    h.update(chunk)
            return h.hexdigest()
    except Exception:
        pass
    return ""

def local_pkg_path(name):
    if name == "tbrowser-cli":
        return target_bin
    if name == "tbrowser-docs":
        return os.path.join(pkg_dir, "docs.json")
    return os.path.join(pkg_dir, "packages", name)

def pkg_needs_upgrade(p, cur):
    name = p.get("name", "")
    ver = p.get("version", "")
    sha = p.get("sha256", "")
    rsha = p.get("rawSha256", "")
    cur_ver = cur.get("version", cli_ver if name == "tbrowser-cli" else "")
    cur_sha = cur.get("sha256", "")
    disk_rsha = file_sha256(local_pkg_path(name))
    if rsha and disk_rsha:
        return disk_rsha != rsha
    if cur_sha and sha:
        return cur_sha != sha
    return (ver != cur_ver) or (name == "tbrowser-docs" and not cur)

pkgs = idx.get("packages", [])
upgradable = []
opt_apk = None

for p in pkgs:
    name = p.get("name", "")
    ver = p.get("version", "")
    sz = int(p.get("compressedBytes", p.get("sizeBytes", 0)) or 0)
    cur = inst.get(name, {})
    cur_ver = cur.get("version", cli_ver if name == "tbrowser-cli" else "")
    is_opt = bool(p.get("optional", False))
    if is_opt:
        if ver and ver != cli_ver:
            opt_apk = (name, ver, sz)
        continue
    if pkg_needs_upgrade(p, cur):
        upgradable.append((name, cur_ver or "(none)", ver, sz))

if mode == "summary":
    if upgradable:
        total_b = sum(x[3] for x in upgradable)
        print(f"{len(upgradable)} package(s) can be upgraded ({fmt_b(total_b)} download).")
        print("Run 'tbrowser pkg list --upgradable' to see them, or 'tbrowser pkg upgrade' to upgrade.")
    else:
        print("All packages are up to date.")
    if opt_apk:
        nm, ov, osz = opt_apk
        sz_lbl = fmt_b(osz) if osz > 0 else "full APK"
        print(f"[i] Optional native APK available: {nm} v{ov} ({sz_lbl}) — skipped by default to save data.")
        print("    Upgrade APK anytime via: tbrowser pkg upgrade --with-app  (or: tbrowser update --full-apk)")
elif mode in ("list", "upgradable"):
    only_up = (mode == "upgradable")
    print(f"{'PACKAGE':<16} {'INSTALLED':<12} {'LATEST':<12} {'DOWNLOAD':<12} STATUS")
    shown = 0
    for p in pkgs:
        name = p.get("name", "")
        ver = p.get("version", "")
        sz = int(p.get("compressedBytes", p.get("sizeBytes", 0)) or 0)
        cur = inst.get(name, {})
        cur_ver = cur.get("version", cli_ver if name == "tbrowser-cli" else "(app)")
        is_opt = bool(p.get("optional", False))
        if is_opt:
            st = "optional-apk" if (ver and ver != cli_ver) else "up-to-date"
            if only_up and st == "up-to-date":
                continue
        else:
            needs = pkg_needs_upgrade(p, cur)
            st = "upgradable" if needs else "up-to-date"
            if only_up and not needs:
                continue
        dl_s = fmt_b(sz) if sz > 0 else "-"
        print(f"{name:<16} {str(cur_ver):<12} {str(ver):<12} {dl_s:<12} {st}")
        shown += 1
    if shown == 0:
        print("  (no upgradable packages)")
PYEOF
}

_tb_pkg_record_installed() {
    python3 - "${d}TB_PKG_INSTALLED" "${d}1" "${d}2" "${d}3" "${d}4" <<'PYEOF'
import json, sys, time
path, name, ver, sha, rsha = sys.argv[1:6]
try:
    data = json.load(open(path))
except Exception:
    data = {}
data[name] = {
    "version": ver,
    "sha256": sha,
    "rawSha256": rsha,
    "updatedAt": time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime())
}
open(path, "w").write(json.dumps(data, indent=2))
PYEOF
}

_tb_pkg_sync_kali() {
    local target_bin="${d}1"
    local new_ver="${d}2"
    if [ "${d}TB_ENV" = "termux" ] && command -v su >/dev/null 2>&1; then
        local kali_sync
        kali_sync=${d}(su -c "sh -c 'synced=\"\"; for p in /data/local/nhsystem/kali-arm64 /data/local/nhsystem/kali-armhf /data/local/nhsystem/kali-amd64 /data/local/nhsystem/kalifs \${d}(find /data/local/nhsystem /data/local -maxdepth 1 -mindepth 1 2>/dev/null); do if [ -d \"\${d}p/usr/bin\" ] || [ -d \"\${d}p/bin\" ]; then mkdir -p \"\${d}p/usr/local/bin\" && cp \"${d}target_bin\" \"\${d}p/usr/local/bin/tbrowser\" && chmod 755 \"\${d}p/usr/local/bin/tbrowser\" && synced=\"\${d}synced \${d}p/usr/local/bin/tbrowser\"; fi; done; echo \"\${d}synced\"'" 2>/dev/null)
        if [ -n "${d}kali_sync" ]; then
            echo "[✓] Auto-synced Kali NetHunter Chroot CLI ->${d}kali_sync (v${d}{new_ver:-latest})"
        fi
    fi
}

_tb_pkg_upgrade() {
    _tb_pkg_load_conf
    local dry_run="false"
    local force="false"
    local with_app="false"
    local no_refresh="false"
    local req_pkgs=()
    while [ ${d}# -gt 0 ]; do
        case "${d}1" in
            --dry-run|-n) dry_run="true"; shift ;;
            --force|-f) force="true"; shift ;;
            --with-app|--app|--full-apk) with_app="true"; shift ;;
            --no-refresh) no_refresh="true"; shift ;;
            --all|-y|--yes) shift ;;
            -*) shift ;;
            *) req_pkgs+=("${d}1"); shift ;;
        esac
    done

    if [ "${d}no_refresh" != "true" ] || [ ! -f "${d}TB_PKG_INDEX" ]; then
        _tb_pkg_fetch_index || return 1
    fi

    local feed_base
    feed_base=${d}(_tb_pkg_resolve_base_url)
    _tb_pkg_check_url_safe "${d}feed_base" || return 1
    local filter_csv
    filter_csv=${d}(IFS=,; echo "${d}{req_pkgs[*]}")

    local target_bin
    target_bin=${d}(_tb_pkg_target_bin)
    local plan
    plan=${d}(python3 - "${d}TB_PKG_INDEX" "${d}TB_PKG_INSTALLED" "${d}CLI_VERSION" "${d}force" "${d}filter_csv" "${d}target_bin" "${d}TB_PKG_DIR" <<'PYEOF'
import hashlib, json, os, sys
idx_path, inst_path, cli_ver, force, filter_csv, target_bin, pkg_dir = sys.argv[1:8]
idx = json.load(open(idx_path))
try:
    inst = json.load(open(inst_path))
except Exception:
    inst = {}

def file_sha256(path):
    try:
        if path and os.path.isfile(path):
            h = hashlib.sha256()
            with open(path, "rb") as f:
                for chunk in iter(lambda: f.read(65536), b""):
                    h.update(chunk)
            return h.hexdigest()
    except Exception:
        pass
    return ""

def local_pkg_path(name):
    if name == "tbrowser-cli":
        return target_bin
    if name == "tbrowser-docs":
        return os.path.join(pkg_dir, "docs.json")
    return os.path.join(pkg_dir, "packages", name)

wanted = set(x.strip() for x in filter_csv.split(",") if x.strip())
for p in idx.get("packages", []):
    name = p.get("name", "")
    if p.get("optional", False):
        continue
    if wanted and name not in wanted:
        continue
    ver = p.get("version", "")
    fname = p.get("file", "")
    sha = p.get("sha256", "")
    rsha = p.get("rawSha256", "")
    url = p.get("url", "")
    sz = int(p.get("compressedBytes", p.get("sizeBytes", 0)) or 0)
    cur = inst.get(name, {})
    cur_ver = cur.get("version", cli_ver if name == "tbrowser-cli" else "")
    cur_sha = cur.get("sha256", "")
    disk_rsha = file_sha256(local_pkg_path(name))
    if force == "true":
        needs = True
    elif rsha and disk_rsha:
        needs = (disk_rsha != rsha)
    elif cur_sha and sha:
        needs = (cur_sha != sha)
    else:
        needs = (ver != cur_ver) or (name == "tbrowser-docs" and not cur)
    if needs:
        print(f"{name}\t{ver}\t{fname}\t{sha}\t{rsha}\t{sz}\t{url}")
PYEOF
    )

    if [ -z "${d}plan" ]; then
        echo "[✓] All lightweight packages are already up to date (0 B downloaded)."
        if [ "${d}with_app" = "true" ]; then
            echo "[*] --with-app requested: delegating optional APK upgrade to full OTA updater..."
            "${d}0" update --full-apk
            return ${d}?
        fi
        return 0
    fi

    local total_dl=0
    local upgraded_cnt=0
    local apk_note="false"

    while IFS=${d}'\t' read -r p_name p_ver p_file p_sha p_rsha p_sz p_url; do
        [ -z "${d}p_name" ] && continue
        local dl_url=""
        if [ "${d}feed_base" = "${d}BASE/pkg" ]; then
            dl_url="${d}BASE/pkg/${d}p_file"
        elif [ -n "${d}p_url" ] && [ -z "${d}TBROWSER_PKG_URL" ]; then
            dl_url="${d}p_url"
        else
            dl_url="${d}feed_base/${d}p_file"
        fi
        _tb_pkg_check_url_safe "${d}dl_url" || return 1

        if [ "${d}dry_run" = "true" ]; then
            echo "[DRY-RUN] Would upgrade ${d}p_name -> v${d}p_ver (${d}(_tb_pkg_fmt_bytes "${d}p_sz")) from ${d}dl_url"
            total_dl=${d}((total_dl + p_sz))
            upgraded_cnt=${d}((upgraded_cnt + 1))
            continue
        fi

        local tmp_gz="${d}{TMPDIR:-/tmp}/tb_pkg_dl_${d}{p_name}_${d}${d}.gz"
        local tmp_out="${d}{TMPDIR:-/tmp}/tb_pkg_out_${d}{p_name}_${d}${d}"
        local eff_repo
        eff_repo=${d}(_tb_pkg_effective_repo)
        echo "[*] Downloading ${d}p_name v${d}p_ver (${d}(_tb_pkg_fmt_bytes "${d}p_sz"))..."
        if ! "${d}REAL_CURL" -fL -sS --connect-timeout 10 --max-time 60 "${d}dl_url" -o "${d}tmp_gz" 2>/dev/null; then
            if [ -n "${d}eff_repo" ] && [ -z "${d}TBROWSER_PKG_URL" ] && _tb_pkg_gh_ready && gh release download "${d}TBROWSER_PKG_TAG" -R "${d}eff_repo" -p "${d}p_file" -O "${d}tmp_gz" --clobber >/dev/null 2>&1; then
                echo "    [i] Downloaded via gh CLI (private repo auto-auth)"
            else
                echo "[!] Failed to download ${d}p_name from ${d}dl_url" >&2
                rm -f "${d}tmp_gz" "${d}tmp_out"
                return 1
            fi
        fi
        local got_bytes
        got_bytes=${d}(wc -c < "${d}tmp_gz" | tr -d '[:space:]')
        if [ -n "${d}p_sha" ]; then
            local got_sha
            got_sha=${d}(_tb_pkg_sha256 "${d}tmp_gz")
            if [ "${d}got_sha" != "${d}p_sha" ]; then
                echo "[!] SHA-256 mismatch for ${d}p_name! Expected ${d}p_sha, got ${d}got_sha" >&2
                rm -f "${d}tmp_gz" "${d}tmp_out"
                return 1
            fi
        fi

        if ! gzip -dc "${d}tmp_gz" > "${d}tmp_out" 2>/dev/null; then
            echo "[!] Failed to decompress ${d}p_name (.gz corrupt)" >&2
            rm -f "${d}tmp_gz" "${d}tmp_out"
            return 1
        fi
        if [ -n "${d}p_rsha" ]; then
            local got_rsha
            got_rsha=${d}(_tb_pkg_sha256 "${d}tmp_out")
            if [ "${d}got_rsha" != "${d}p_rsha" ]; then
                echo "[!] Decompressed SHA-256 mismatch for ${d}p_name! Aborting." >&2
                rm -f "${d}tmp_gz" "${d}tmp_out"
                return 1
            fi
        fi

        if [ "${d}p_name" = "${TermuxPkgGenerator.CLI_PKG_NAME}" ]; then
            if ! grep -q "CLI_VERSION=" "${d}tmp_out" || { command -v bash >/dev/null 2>&1 && ! bash -n "${d}tmp_out" 2>/dev/null; }; then
                echo "[!] ${d}p_name failed syntax/integrity validation. Aborting." >&2
                rm -f "${d}tmp_gz" "${d}tmp_out"
                return 1
            fi
            if [ -f "${d}target_bin" ] && [ ! -d "${d}target_bin" ]; then
                cp "${d}target_bin" "${d}TB_PKG_BACKUP" 2>/dev/null || true
            fi
            chmod 755 "${d}tmp_out"
            if ! mv "${d}tmp_out" "${d}target_bin"; then
                echo "[!] Failed to install ${d}p_name -> ${d}target_bin" >&2
                rm -f "${d}tmp_gz" "${d}tmp_out"
                return 1
            fi
            echo "[✓] Upgraded ${d}p_name -> v${d}p_ver (${d}target_bin) [backup saved for rollback]"
            _tb_pkg_sync_kali "${d}target_bin" "${d}p_ver"
        elif [ "${d}p_name" = "${TermuxPkgGenerator.DOCS_PKG_NAME}" ]; then
            mkdir -p "${d}TB_PKG_DIR"
            mv "${d}tmp_out" "${d}TB_PKG_DIR/docs.json"
            echo "[✓] Upgraded ${d}p_name -> v${d}p_ver (${d}TB_PKG_DIR/docs.json)"
        else
            mkdir -p "${d}TB_PKG_DIR/packages"
            mv "${d}tmp_out" "${d}TB_PKG_DIR/packages/${d}p_name"
            echo "[✓] Upgraded ${d}p_name -> v${d}p_ver"
        fi
        rm -f "${d}tmp_gz"
        _tb_pkg_record_installed "${d}p_name" "${d}p_ver" "${d}p_sha" "${d}p_rsha"
        total_dl=${d}((total_dl + got_bytes))
        upgraded_cnt=${d}((upgraded_cnt + 1))
    done <<TBPLAN
${d}plan
TBPLAN

    if [ "${d}dry_run" = "true" ]; then
        echo "[DRY-RUN] Total planned download: ${d}(_tb_pkg_fmt_bytes "${d}total_dl") (${d}upgraded_cnt package(s), full APK skipped!)"
        return 0
    fi
    local saved_line
    saved_line=${d}(python3 - "${d}TB_PKG_INDEX" "${d}total_dl" <<'PYEOF'
import json, sys
idx_p, dl = sys.argv[1], int(sys.argv[2] or 0)
apk_sz = 31457280
try:
    for p in json.load(open(idx_p)).get("packages", []):
        if p.get("optional") and int(p.get("sizeBytes", 0) or 0) > 0:
            apk_sz = int(p.get("sizeBytes"))
            break
except Exception:
    pass
saved = max(0, apk_sz - dl)
pct = (saved * 100.0 / apk_sz) if apk_sz > 0 else 99.0
print(f"saved ~{saved/1048576:.1f} MB ({pct:.1f}%) vs full APK")
PYEOF
    )
    echo "[✓] Done: upgraded ${d}upgraded_cnt package(s), downloaded ${d}(_tb_pkg_fmt_bytes "${d}total_dl") (${d}saved_line)!"
    if [ "${d}with_app" = "true" ]; then
        echo "[*] --with-app requested: running full APK OTA upgrade..."
        "${d}0" update --full-apk
    fi
}

_tb_pkg_main() {
    _tb_pkg_load_conf
    local sub="${d}{1:-status}"
    shift 2>/dev/null || true
    case "${d}sub" in
        update|refresh|sync-index|check)
            _tb_pkg_fetch_index || return 1
            _tb_pkg_run_summary "summary"
            ;;
        upgrade|install)
            _tb_pkg_upgrade "${d}@"
            ;;
        all|up|auto-upgrade)
            _tb_pkg_fetch_index || return 1
            _tb_pkg_upgrade --no-refresh "${d}@"
            ;;
        full-upgrade|dist-upgrade)
            _tb_pkg_upgrade --with-app "${d}@"
            ;;
        search|find)
            local q="${d}{1:-}"
            local docs_file="${d}TB_PKG_DIR/docs.json"
            if [ ! -f "${d}docs_file" ]; then
                echo "[i] Offline command index not downloaded yet — fetching tbrowser-docs (~2 KB)..."
                _tb_pkg_upgrade tbrowser-docs || return 1
            fi
            python3 - "${d}docs_file" "${d}q" <<'PYEOF'
import json, sys
data = json.load(open(sys.argv[1]))
q = sys.argv[2].strip().lower()
cmds = data.get("commands", [])
hits = [c for c in cmds if (q in c.lower())] if q else cmds
print(f"tbrowser-docs v{data.get('version','?')} — {len(hits)}/{len(cmds)} command(s) matching '{q or '*'}':")
for i in range(0, min(len(hits), 120), 5):
    print("  " + "  ".join(f"{c:<16}" for c in hits[i:i+5]))
if len(hits) > 120:
    print(f"  ... and {len(hits)-120} more (pass a filter word to narrow down)")
PYEOF
            ;;
        doctor|diag|health)
            local eff_url eff_repo
            eff_url=${d}(_tb_pkg_resolve_base_url)
            eff_repo=${d}(_tb_pkg_effective_repo)
            echo "============================================================"
            echo "  🩺 tbrowser Package Manager Doctor"
            echo "============================================================"
            echo "  Local CLI     : v${d}CLI_VERSION"
            echo "  Update Mode   : ${d}TBROWSER_PKG_MODE  (both | public | ota)"
            echo "  Public Feed   : ${d}eff_url"
            echo "  GitHub Repo   : ${d}{eff_repo:-(not set)}"
            echo "  gh Auth       : ${d}( _tb_pkg_gh_ready && echo "✅ Logged in (private+public OK)" || echo "not logged in (public HTTPS OK)" )"
            echo "  URL Safety    : ${d}( _tb_pkg_check_url_safe "${d}eff_url" >/dev/null 2>&1 && echo "✅ Safe" || echo "❌ Insecure HTTP" )"
            echo "  Tools         : curl=${d}(command -v curl >/dev/null 2>&1 && echo OK || echo MISSING) gzip=${d}(command -v gzip >/dev/null 2>&1 && echo OK || echo MISSING) sha256=${d}(command -v sha256sum >/dev/null 2>&1 && echo OK || echo py) python3=${d}(command -v python3 >/dev/null 2>&1 && echo OK || echo MISSING)"
            echo "  Index Cache   : ${d}( [ -f "${d}TB_PKG_INDEX" ] && echo "✅ cached" || echo "none yet" )"
            echo "  Rollback Bak  : ${d}( [ -f "${d}TB_PKG_BACKUP" ] && echo "✅ ready" || echo "none yet" )"
            echo "============================================================"
            if _tb_pkg_fetch_index; then
                _tb_pkg_run_summary "summary"
            else
                echo "[!] Feed check failed — run 'tbrowser pkg repo local' (with app running) OR 'tbrowser pkg repo <owner>/<repo>'."
                return 1
            fi
            ;;
        test|self-test)
            echo "============================================================"
            echo "  🧪 tbrowser pkg Safe Self-Test (Zero changes to your CLI)"
            echo "============================================================"
            local pass=0 fail=0
            _t_ok() { echo "  [PASS] ${d}1"; pass=${d}((pass + 1)); }
            _t_no() { echo "  [FAIL] ${d}1"; fail=${d}((fail + 1)); }

            # 1. URL safety check
            if _tb_pkg_check_url_safe "http://evil.example.com/pkg" >/dev/null 2>&1; then
                _t_no "Insecure remote HTTP URL should be blocked"
            else
                _t_ok "Blocks insecure remote HTTP URLs"
            fi

            # 2. Fetch index + verify ETag cache
            if _tb_pkg_fetch_index "true" && [ -s "${d}TB_PKG_INDEX" ]; then
                _t_ok "Fetched package index (${d}(_tb_pkg_fmt_bytes "${d}(wc -c < "${d}TB_PKG_INDEX" | tr -d '[:space:]')"))"
            else
                _t_no "Could not fetch package index"
                echo "Result: ${d}pass passed, ${d}fail failed"
                return 1
            fi

            # 3. Verify 2nd fetch succeeds (304 ETag hit when supported)
            local re_out
            re_out=${d}(_tb_pkg_fetch_index 2>&1)
            if [ ${d}? -eq 0 ]; then
                if printf '%s' "${d}re_out" | grep -q "304 Not Modified"; then
                    _t_ok "ETag/304 zero-body caching active (0 B body)"
                else
                    _t_ok "Re-fetch index OK (server returned fresh index)"
                fi
            else
                _t_no "Re-fetch index failed"
            fi

            # 4. Safe temp download + SHA-256 + gzip + bash -n check of tbrowser-cli (does NOT replace live binary!)
            local cli_meta f_name f_sha f_rsha f_url f_sz t_gz t_sh eff_url
            eff_url=${d}(_tb_pkg_resolve_base_url)
            cli_meta=${d}(python3 - "${d}TB_PKG_INDEX" <<'PYEOF'
import json, sys
for p in json.load(open(sys.argv[1])).get("packages", []):
    if p.get("name") == "tbrowser-cli":
        print(p.get("file","tbrowser-cli.sh.gz"))
        print(p.get("sha256",""))
        print(p.get("rawSha256",""))
        print(p.get("url",""))
        print(p.get("compressedBytes",0))
        break
PYEOF
            )
            f_name=${d}(printf '%s\n' "${d}cli_meta" | sed -n '1p')
            f_sha=${d}(printf '%s\n' "${d}cli_meta" | sed -n '2p')
            f_rsha=${d}(printf '%s\n' "${d}cli_meta" | sed -n '3p')
            f_url=${d}(printf '%s\n' "${d}cli_meta" | sed -n '4p')
            f_sz=${d}(printf '%s\n' "${d}cli_meta" | sed -n '5p')
            [ "${d}eff_url" = "${d}BASE/pkg" ] && f_url="${d}BASE/pkg/${d}f_name"
            [ -z "${d}f_url" ] && f_url="${d}eff_url/${d}f_name"
            t_gz="${d}{TMPDIR:-/tmp}/tb_selftest_${d}${d}.gz"
            t_sh="${d}{TMPDIR:-/tmp}/tb_selftest_${d}${d}.sh"
            local dl_ok="false" eff_repo
            eff_repo=${d}(_tb_pkg_effective_repo)
            if "${d}REAL_CURL" -fL -sS --connect-timeout 10 --max-time 30 "${d}f_url" -o "${d}t_gz" 2>/dev/null; then
                dl_ok="true"
            elif [ -n "${d}eff_repo" ] && [ -z "${d}TBROWSER_PKG_URL" ] && _tb_pkg_gh_ready && gh release download "${d}TBROWSER_PKG_TAG" -R "${d}eff_repo" -p "${d}f_name" -O "${d}t_gz" --clobber >/dev/null 2>&1; then
                dl_ok="true"
            fi
            if [ "${d}dl_ok" = "true" ] && [ -s "${d}t_gz" ]; then
                _t_ok "Downloaded ${d}f_name (${d}(_tb_pkg_fmt_bytes "${d}(wc -c < "${d}t_gz" | tr -d '[:space:]')"))"
                if [ -n "${d}f_sha" ] && [ "${d}(_tb_pkg_sha256 "${d}t_gz")" = "${d}f_sha" ]; then
                    _t_ok "Archive SHA-256 verified"
                else
                    _t_no "Archive SHA-256 mismatch"
                fi
                if gzip -dc "${d}t_gz" > "${d}t_sh" 2>/dev/null && [ -n "${d}f_rsha" ] && [ "${d}(_tb_pkg_sha256 "${d}t_sh")" = "${d}f_rsha" ]; then
                    _t_ok "Gzip decompress & script SHA-256 verified"
                    if bash -n "${d}t_sh" 2>/dev/null; then
                        _t_ok "bash -n syntax check PASSED"
                    else
                        _t_no "bash -n syntax check failed"
                    fi
                else
                    _t_no "Gzip decompress or raw SHA-256 failed"
                fi
            else
                _t_no "Failed to download ${d}f_name from ${d}f_url"
            fi
            rm -f "${d}t_gz" "${d}t_sh"
            echo "============================================================"
            echo "  Result: ${d}pass passed, ${d}fail failed"
            echo "============================================================"
            [ "${d}fail" -eq 0 ] || return 1
            ;;
        help|-h|--help)
            echo "============================================================"
            echo "  📦 tbrowser Two-System Update Guide (Simple!)"
            echo "============================================================"
            echo "  System 1 (OLD - Full APK, ~30 MB):"
            echo "    tbrowser update --full-apk      (app + CLI, jab app code badle)"
            echo "  System 2 (NEW - Public Pkg, ~60-95 KB — 99.7% kam data!):"
            echo "    tbrowser pkg all                (1-command check + upgrade CLI/docs)"
            echo "    tbrowser pkg doctor             (health check + fix tips)"
            echo "    tbrowser pkg test               (safe end-to-end test)"
            echo "    tbrowser pkg search <word>      (offline command search)"
            echo "    tbrowser pkg rollback           (wapas purana version)"
            echo "    tbrowser pkg repo local         (local app se test karne ke liye)"
            echo "    tbrowser pkg repo <user>/<repo> (GitHub release feed set karein)"
            echo "    tbrowser update-mode public     (default 'tbrowser update' ko low-data karein)"
            echo "    tbrowser update-mode both       (dono systems alag-alag chalayein)"
            echo "============================================================"
            ;;
        list|ls)
            if [ ! -f "${d}TB_PKG_INDEX" ]; then
                _tb_pkg_fetch_index "true" || return 1
            fi
            if [ "${d}1" = "--upgradable" ] || [ "${d}1" = "-u" ]; then
                _tb_pkg_run_summary "upgradable"
            else
                _tb_pkg_run_summary "list"
            fi
            ;;
        info|show)
            local pkg_q="${d}{1:-${TermuxPkgGenerator.CLI_PKG_NAME}}"
            if [ ! -f "${d}TB_PKG_INDEX" ]; then
                _tb_pkg_fetch_index "true" || return 1
            fi
            python3 - "${d}TB_PKG_INDEX" "${d}TB_PKG_INSTALLED" "${d}pkg_q" "${d}CLI_VERSION" <<'PYEOF'
import json, sys
idx = json.load(open(sys.argv[1]))
try:
    inst = json.load(open(sys.argv[2]))
except Exception:
    inst = {}
target, cli_ver = sys.argv[3], sys.argv[4]
for p in idx.get("packages", []):
    if p.get("name") == target:
        cur = inst.get(target, {})
        print(f"Package          : {p.get('name')}")
        print(f"Latest Version   : {p.get('version')}")
        print(f"Installed Version: {cur.get('version', cli_ver if target == 'tbrowser-cli' else '(not tracked)')}")
        print(f"Archive File     : {p.get('file')}")
        print(f"Compressed Size  : {p.get('compressedBytes', 0)} bytes")
        print(f"Raw Size         : {p.get('sizeBytes', 0)} bytes")
        print(f"SHA-256          : {p.get('sha256') or '(none)'}")
        print(f"Optional APK     : {p.get('optional', False)}")
        print(f"Description      : {p.get('description', '')}")
        if p.get("url"):
            print(f"URL              : {p.get('url')}")
        sys.exit(0)
print(f"[!] Package not found: {target}", file=sys.stderr)
sys.exit(1)
PYEOF
            ;;
        rollback|undo)
            local target_bin
            target_bin=${d}(_tb_pkg_target_bin)
            if [ ! -f "${d}TB_PKG_BACKUP" ]; then
                echo "[!] No rollback backup found at ${d}TB_PKG_BACKUP" >&2
                return 1
            fi
            if command -v bash >/dev/null 2>&1 && ! bash -n "${d}TB_PKG_BACKUP" 2>/dev/null; then
                echo "[!] Backup failed syntax check — refusing rollback." >&2
                return 1
            fi
            cp "${d}TB_PKG_BACKUP" "${d}target_bin"
            chmod 755 "${d}target_bin"
            local restored_ver
            restored_ver=${d}(sed -n 's/^CLI_VERSION="\([^"]*\)".*/\1/p' "${d}target_bin" | head -n 1)
            echo "[✓] Rolled back ${d}target_bin -> v${d}{restored_ver:-unknown}"
            _tb_pkg_sync_kali "${d}target_bin" "${d}restored_ver"
            ;;
        repo|feed|source)
            local arg="${d}{1:-show}"
            case "${d}arg" in
                show|status|"")
                    local eff_url
                    eff_url=${d}(_tb_pkg_resolve_base_url)
                    echo "============================================================"
                    echo "  📦 tbrowser Public Package Repo (${d}TB_PKG_CONF)"
                    echo "============================================================"
                    echo "  Update Mode  : ${d}TBROWSER_PKG_MODE  (both | public | ota)"
                    echo "  Public Repo  : ${d}{TBROWSER_PKG_REPO:-(auto / local)}"
                    echo "  Release Tag  : ${d}TBROWSER_PKG_TAG"
                    echo "  Effective URL: ${d}eff_url"
                    echo "  Index Cache  : ${d}( [ -f "${d}TB_PKG_INDEX" ] && echo "cached" || echo "none" )"
                    echo "============================================================"
                    ;;
                clear|reset)
                    TBROWSER_PKG_REPO=""
                    TBROWSER_PKG_URL=""
                    TBROWSER_PKG_TAG="${TermuxPkgGenerator.PUBLIC_RELEASE_TAG}"
                    rm -f "${d}TB_PKG_INDEX" "${d}TB_PKG_ETAG"
                    _tb_pkg_save_conf
                    echo "[✓] Cleared public package repo config (reverted to auto/local fallback)."
                    ;;
                local|app)
                    TBROWSER_PKG_REPO=""
                    TBROWSER_PKG_URL="${d}BASE/pkg"
                    rm -f "${d}TB_PKG_INDEX" "${d}TB_PKG_ETAG"
                    _tb_pkg_save_conf
                    echo "[✓] Public package feed set to local app mirror: ${d}TBROWSER_PKG_URL"
                    ;;
                auto)
                    local detected=""
                    local git_url=""
                    git_url=${d}(git remote get-url origin 2>/dev/null)
                    case "${d}git_url" in
                        *github.com[:/]*)
                            detected=${d}(printf '%s' "${d}git_url" | sed -E 's#.*github\.com[:/]([^/]+/[^/.]+)(\.git)?/?#\1#')
                            ;;
                    esac
                    if [ -z "${d}detected" ]; then
                        local _ota_conf="${d}{TBROWSER_UPDATE_CONF:-${d}{HOME:-/tmp}/.tbrowser_update.conf}"
                        [ -f "${d}_ota_conf" ] && detected=${d}(sed -n 's/^TBROWSER_REPO="\([^"]*\)".*/\1/p' "${d}_ota_conf" | head -n 1)
                    fi
                    if [ -z "${d}detected" ]; then
                        echo "[!] Could not auto-detect repo. Use: tbrowser pkg repo <owner>/<repo>  (or 'tbrowser pkg repo local')" >&2
                        return 1
                    fi
                    TBROWSER_PKG_REPO="${d}detected"
                    TBROWSER_PKG_URL=""
                    rm -f "${d}TB_PKG_INDEX" "${d}TB_PKG_ETAG"
                    _tb_pkg_save_conf
                    echo "[✓] Public package repo auto-configured -> ${d}TBROWSER_PKG_REPO (tag: ${d}TBROWSER_PKG_TAG)"
                    ;;
                https://*|http://127.0.0.1*|http://localhost*|http://\[::1\]*)
                    local clean_u="${d}{arg%/}"
                    clean_u="${d}{clean_u%/${TermuxPkgGenerator.PUBLIC_INDEX_FILE}}"
                    TBROWSER_PKG_URL="${d}clean_u"
                    TBROWSER_PKG_REPO=""
                    rm -f "${d}TB_PKG_INDEX" "${d}TB_PKG_ETAG"
                    _tb_pkg_save_conf
                    echo "[✓] Public package mirror URL saved -> ${d}TBROWSER_PKG_URL"
                    ;;
                http://*)
                    echo "[!] Refusing insecure remote HTTP URL. Use https://... (or http://127.0.0.1/... for local tests)." >&2
                    return 1
                    ;;
                */*)
                    local clean_r="${d}{arg#https://github.com/}"
                    clean_r="${d}{clean_r#http://github.com/}"
                    clean_r="${d}{clean_r%.git}"
                    clean_r="${d}{clean_r%/}"
                    TBROWSER_PKG_REPO="${d}clean_r"
                    TBROWSER_PKG_URL=""
                    rm -f "${d}TB_PKG_INDEX" "${d}TB_PKG_ETAG"
                    _tb_pkg_save_conf
                    echo "[✓] Public package repo saved -> ${d}TBROWSER_PKG_REPO (tag: ${d}TBROWSER_PKG_TAG, zero-token!)"
                    ;;
                *)
                    echo "[!] Usage: tbrowser pkg repo <auto|owner/repo|https://url|local|show|clear>" >&2
                    return 1
                    ;;
            esac
            ;;
        mode)
            local m="${d}{1:-show}"
            case "${d}m" in
                show|status|"")
                    echo "Current update mode: ${d}TBROWSER_PKG_MODE"
                    echo "  both   -> 'tbrowser update' keeps full APK OTA; 'tbrowser pkg upgrade' uses lightweight public pkgs"
                    echo "  public -> 'tbrowser update' defaults to lightweight public pkgs (~60-95 KB; pass --full-apk for APK)"
                    echo "  ota    -> 'tbrowser update' always uses full GitHub Actions APK OTA"
                    ;;
                both|public|ota)
                    TBROWSER_PKG_MODE="${d}m"
                    _tb_pkg_save_conf
                    echo "[✓] Update mode set to: ${d}TBROWSER_PKG_MODE (both systems remain available!)"
                    ;;
                *)
                    echo "[!] Invalid mode '${d}m'. Choose: both | public | ota" >&2
                    return 1
                    ;;
            esac
            ;;
        export)
            local out_dir="${d}{1:-./tbrowser-public-pkg}"
            mkdir -p "${d}out_dir"
            ensure_server
            echo "[*] Exporting public package bundle from ${d}BASE/pkg -> ${d}out_dir..."
            "${d}REAL_CURL" -fsSL "${d}BASE/pkg/index.json" -o "${d}out_dir/${TermuxPkgGenerator.PUBLIC_INDEX_FILE}" && \
            "${d}REAL_CURL" -fsSL "${d}BASE/pkg/${TermuxPkgGenerator.CLI_PKG_FILE}" -o "${d}out_dir/${TermuxPkgGenerator.CLI_PKG_FILE}" && \
            "${d}REAL_CURL" -fsSL "${d}BASE/pkg/${TermuxPkgGenerator.DOCS_PKG_FILE}" -o "${d}out_dir/${TermuxPkgGenerator.DOCS_PKG_FILE}" && \
            "${d}REAL_CURL" -fsSL "${d}BASE/pkg/install.sh" -o "${d}out_dir/${TermuxPkgGenerator.INSTALL_SCRIPT_FILE}" || {
                echo "[!] Export failed. Make sure Termux Browser app is running." >&2
                return 1
            }
            echo "[✓] Exported 4 files to ${d}out_dir:"
            ls -lh "${d}out_dir"
            ;;
        status|"")
            echo "============================================================"
            echo "  📦 tbrowser Public Package Manager (Low-Data Mode)"
            echo "============================================================"
            echo "  Local CLI    : v${d}CLI_VERSION"
            echo "  Update Mode  : ${d}TBROWSER_PKG_MODE  (both | public | ota)"
            echo "  Public Feed  : ${d}(_tb_pkg_resolve_base_url)"
            echo "  Rollback Bak : ${d}( [ -f "${d}TB_PKG_BACKUP" ] && echo "ready" || echo "none" )"
            echo "------------------------------------------------------------"
            echo "  Quick Start  : tbrowser pkg all        (low-data upgrade ~60-95 KB)"
            echo "  Full APK OTA : tbrowser update --full-apk  (old full APK system)"
            echo "  Health/Test  : tbrowser pkg doctor | tbrowser pkg test"
            echo "  All Help     : tbrowser pkg help"
            echo "============================================================"
            ;;
        *)
            echo "[!] Unknown pkg subcommand: '${d}sub'" >&2
            echo "    Try: tbrowser pkg <all|update|upgrade|list|search|info|rollback|doctor|test|repo|mode|export|help>" >&2
            return 1
            ;;
    esac
}
"""
    }
}
