package com.example.server

/**
 * Generates the Ultra-Pro v4.0 Termux Bash CLI (`cli.sh`), Automated Diagnostics Suite (`test.sh`),
 * and Python Automation SDK (`python.py`).
 */
object TermuxCliScriptGenerator {

    const val CLI_VERSION = "8.5.0"

    private val AGENT_META_COMMANDS = setOf("-a", "--agent", "agent", "ask", "-r", "--root-agent", "-ra", "-ri", "-ria", "-rai")

    @Volatile
    private var cachedTopLevelCommands: Set<String>? = null

    /**
     * Dynamically extracts every top-level tbrowser CLI command & alias from the
     * generated script (excluding recursive agent entrypoints) so the AI agent
     * automatically supports 100% of tbrowser commands and tools without drift.
     */
    fun extractAllTopLevelCommands(): Set<String> {
        cachedTopLevelCommands?.let { return it }
        val script = generateTermuxBashCliScript(8765)
        val mainIdx = script.indexOf("case \"\$cmd\" in")
        if (mainIdx < 0) return emptySet()
        val mainBlock = script.substring(mainIdx)
        val armRegex = Regex("^    ([a-zA-Z0-9_|?*\".,-]+)\\)")
        val validTokenRegex = Regex("^([a-z][a-z0-9_.-]*|--?[a-z][a-z0-9_-]*)$")
        val names = linkedSetOf<String>()
        for (line in mainBlock.lines()) {
            if (line == "esac") break
            val match = armRegex.find(line) ?: continue
            val rawPattern = match.groupValues[1]
            if (rawPattern == "*") continue
            for (token in rawPattern.split("|")) {
                val clean = token.trim().removeSurrounding("\"").lowercase()
                if (clean.isNotEmpty() && clean !in AGENT_META_COMMANDS && validTokenRegex.matches(clean)) {
                    names.add(clean)
                }
            }
        }
        cachedTopLevelCommands = names
        return names
    }

    fun generateTermuxBashCliScript(port: Int): String {
        val d = "$"
        return """#!/usr/bin/env bash
# ==============================================================================
# Termux & Kali NetHunter Chroot Browser CLI (tbrowser) v$CLI_VERSION ULTRA PRO MAX (245+ Commands)
# Works natively inside BOTH Termux AND Kali NetHunter Chroot!
# Includes Kali NetHunter Chroot Bridge, Rooted Device Toolkit, Local/Vercel DNS,
# Subdomain Finder, Website Security Suite, Live VFS Explorer & Dev Toolkit
# Supports Universal '--log' (or '- - log') Full Untruncated Output & All Output Formats!
# ==============================================================================

CLI_VERSION="$CLI_VERSION"
PORT=${d}{TBROWSER_PORT:-$port}
HOST="${d}{TBROWSER_HOST:-127.0.0.1}"
BASE="http://${d}HOST:${d}PORT"

if [ -f /etc/os-release ] && grep -qiE "kali|debian|ubuntu|nethunter" /etc/os-release 2>/dev/null && [ ! -d "/data/data/com.termux/files/usr/bin" ]; then
    TB_ENV="kali-chroot"
elif [ -n "${d}PREFIX" ] && [[ "${d}PREFIX" == *"com.termux"* ]] && [ -d "/data/data/com.termux/files/usr" ]; then
    TB_ENV="termux"
elif [ -f /etc/os-release ] && grep -qiE "kali|debian|ubuntu|nethunter" /etc/os-release 2>/dev/null; then
    TB_ENV="kali-chroot"
else
    TB_ENV="linux"
fi

TB_LOG_MODE="${d}{TB_LOG_MODE:-false}"
TB_OUT_FMT="${d}{TB_OUT_FMT:-}"
TB_LOG_FILE="${d}{TB_LOG_FILE:-}"
REAL_CURL=${d}(command -v curl 2>/dev/null || ([ -x /usr/bin/curl ] && echo /usr/bin/curl) || echo "/data/data/com.termux/files/usr/bin/curl")

# Universal pre-parser: strips '--log' / '- - log' / '--full' / '--all' and
# output format flags ('--json', '--text', '--table', '--csv', '--yaml', '--md',
# '--html', '--raw', '--pretty', '--lines', '--kv', '--output=...') from anywhere
# in the command line so every single command works with them automatically!
_tb_clean_args=()
while [ ${d}# -gt 0 ]; do
    case "${d}1" in
        -)
            if [ "${d}2" = "-" ] && { [ "${d}3" = "log" ] || [ "${d}3" = "full" ] || [ "${d}3" = "all" ]; }; then
                TB_LOG_MODE="true"
                shift 3
                continue
            elif [ "${d}2" = "-log" ] || [ "${d}2" = "log" ]; then
                TB_LOG_MODE="true"
                shift 2
                continue
            fi
            _tb_clean_args+=("${d}1")
            shift
            ;;
        --)
            if [ "${d}2" = "log" ] || [ "${d}2" = "full" ] || [ "${d}2" = "all" ]; then
                TB_LOG_MODE="true"
                shift 2
                continue
            fi
            _tb_clean_args+=("${d}1")
            shift
            ;;
        --log|-log|--full|--all|--total|--print-all|-L)
            TB_LOG_MODE="true"
            shift
            ;;
        --log-file=*)
            TB_LOG_MODE="true"
            TB_LOG_FILE="${d}{1#*=}"
            shift
            ;;
        --log-file)
            TB_LOG_MODE="true"
            TB_LOG_FILE="${d}{2:-tbrowser_output.log}"
            shift 2 2>/dev/null || shift
            ;;
        --output=*|--format=*|--out=*)
            TB_OUT_FMT="${d}{1#*=}"
            shift
            ;;
        --output|--format|-F)
            TB_OUT_FMT="${d}2"
            shift 2 2>/dev/null || shift
            ;;
        --json|--table|--csv|--yaml|--yml|--md|--markdown|--html|--raw|--pretty|--lines|--kv|--text|--plain)
            TB_OUT_FMT="${d}{1#--}"
            shift
            ;;
        --all-formats|--all-types)
            TB_OUT_FMT="all"
            TB_LOG_MODE="true"
            shift
            ;;
        *)
            _tb_clean_args+=("${d}1")
            shift
            ;;
    esac
done
set -- "${d}{_tb_clean_args[@]}"
export TB_LOG_MODE TB_OUT_FMT TB_LOG_FILE

# Smart curl wrapper: automatically injects full=true (when --log is active) and
# out_fmt=<format> (when any output format flag is passed) into BASE URL requests,
# and logs/prints complete untruncated output in the exact response format.
curl() {
    local args=()
    local has_out_file="false"
    local a
    for a in "${d}@"; do
        if [ "${d}a" = "-o" ] || [ "${d}a" = "--output" ]; then
            has_out_file="true"
        fi
        if [[ "${d}a" == "${d}BASE"* ]]; then
            local extra=""
            if [ "${d}TB_LOG_MODE" = "true" ]; then
                extra="full=true"
            fi
            if [ -n "${d}TB_OUT_FMT" ] && [ "${d}TB_OUT_FMT" != "all" ]; then
                [ -n "${d}extra" ] && extra="${d}extra&"
                extra="${d}extra""out_fmt=${d}TB_OUT_FMT&format=${d}TB_OUT_FMT"
            fi
            if [ -n "${d}extra" ]; then
                if [[ "${d}a" == *"?"* ]]; then
                    a="${d}a&${d}extra"
                else
                    a="${d}a?${d}extra"
                fi
            fi
        fi
        args+=("${d}a")
    done

    if [ "${d}has_out_file" = "true" ]; then
        "${d}REAL_CURL" "${d}{args[@]}"
        return ${d}?
    fi

    if [ "${d}TB_OUT_FMT" = "all" ]; then
        local fmts=("default" "json" "text" "table" "csv" "yaml" "md" "kv")
        local f
        for f in "${d}{fmts[@]}"; do
            echo "==================== [ FORMAT: ${d}{f^^} ] ===================="
            local f_args=()
            for a in "${d}@"; do
                if [[ "${d}a" == "${d}BASE"* ]]; then
                    local sep="?"
                    [[ "${d}a" == *"?"* ]] && sep="&"
                    if [ "${d}f" = "default" ]; then
                        a="${d}a${d}{sep}full=true"
                    else
                        a="${d}a${d}{sep}full=true&out_fmt=${d}f&format=${d}f"
                    fi
                fi
                f_args+=("${d}a")
            done
            "${d}REAL_CURL" "${d}{f_args[@]}"
            echo ""
        done
        return 0
    fi

    if [ "${d}TB_LOG_MODE" = "true" ] && [ -n "${d}TB_LOG_FILE" ]; then
        "${d}REAL_CURL" "${d}{args[@]}" | tee -a "${d}TB_LOG_FILE"
        return ${d}{PIPESTATUS[0]:-0}
    else
        "${d}REAL_CURL" "${d}{args[@]}"
        return ${d}?
    fi
}

json_esc() {
    printf '%s' "${d}1" | sed 's/\\/\\\\/g; s/"/\\"/g; s/\t/\\t/g' | tr '\n' ' '
}

url_enc() {
    local s="${d}1" i c o=""
    local LC_ALL=C
    for (( i=0; i<${d}{#s}; i++ )); do
        c="${d}{s:${d}i:1}"
        case "${d}c" in
            [a-zA-Z0-9.~_-]) o+="${d}c" ;;
            *) printf -v c '%%%02X' "'${d}c"; o+="${d}c" ;;
        esac
    done
    printf '%s' "${d}o"
}

ensure_server() {
    if ! "${d}REAL_CURL" -s --connect-timeout 1 "${d}BASE/status" >/dev/null 2>&1; then
        if command -v am >/dev/null 2>&1; then
            echo "[i] Server not active on ${d}PORT. Starting background headless service..."
            am start-foreground-service -n com.aistudio.termuxbrowser.mzpqv/com.example.service.TermuxBrowserService --es action start >/dev/null 2>&1 || \
            am startservice -n com.aistudio.termuxbrowser.mzpqv/com.example.service.TermuxBrowserService --es action start >/dev/null 2>&1 || \
            am broadcast -a com.aistudio.termuxbrowser.CMD --es cmd start_service >/dev/null 2>&1

            for i in 1 2 3 4 5 6; do
                sleep 0.5
                if "${d}REAL_CURL" -s --connect-timeout 1 "${d}BASE/status" >/dev/null 2>&1; then
                    echo "[✓] Background headless server active on port ${d}PORT"
                    return 0
                fi
            done
            if command -v su >/dev/null 2>&1; then
                su -c "am start-foreground-service -n com.aistudio.termuxbrowser.mzpqv/com.example.service.TermuxBrowserService --es action start >/dev/null 2>&1 || am startservice -n com.aistudio.termuxbrowser.mzpqv/com.example.service.TermuxBrowserService --es action start >/dev/null 2>&1 || am start -n com.aistudio.termuxbrowser.mzpqv/com.example.MainActivity >/dev/null 2>&1" >/dev/null 2>&1 || true
                for i in 1 2 3 4 5 6; do
                    sleep 0.5
                    if "${d}REAL_CURL" -s --connect-timeout 1 "${d}BASE/status" >/dev/null 2>&1; then
                        echo "[✓] Background headless server active on port ${d}PORT"
                        return 0
                    fi
                done
            fi
        else
            echo "[i] Running inside ${d}TB_ENV (Android 'am' not present). Keep Termux Browser app open so ${d}BASE is reachable."
        fi
    fi
}

usage() {
    echo "============================================================"
    echo "  🌐 Termux & Kali NetHunter CLI (tbrowser) v${d}CLI_VERSION ULTRA PRO"
    echo "  Connected to: ${d}BASE | Env: ${d}TB_ENV"
    echo "============================================================"
    echo "Usage: tbrowser <command> [arguments] [--log | - - log] [--format=<type>]"
    echo ""
    echo "[0] Universal Full-Log & Multi-Format Output Flags (Works on ALL 245+ commands!):"
    echo "  --log | - - log | --full | --all  Print 100% total untruncated output in native format"
    echo "  --log-file=<file>                 Print full output AND append to log file"
    echo "  --json | --pretty | --raw         Print output as formatted or compact JSON"
    echo "  --text | --plain | --kv | --lines Print output as clean human-readable text or key=value"
    echo "  --table | --csv | --yaml | --md   Print output as ASCII table, CSV, YAML, or Markdown"
    echo "  --html | --all-formats            Print output as HTML table or ALL formats at once!"
    echo ""
    echo "[1] Core Browser & Tabs:"
    echo "  open <url> [--fast]               Open URL or search query"
    echo "  back | forward | reload | stop    Navigation controls"
    echo "  status | version | doctor         Status, version & full health diagnostics"
    echo "  tabs | newtab [url] | switchtab <id> | closetab <id>"
    echo "  source | text | screenshot [file] Extract HTML, text or PNG screenshot"
    echo "  desktop <on|off> | adblock [on|off] | fastmode [on|off] | bypass | hud [on|off]"
    echo "  logs | logs-clear | test | commands [filter]"
    echo "  update [--check|--force|--cli-only|--pkg|--full-apk] Full APK OTA or lightweight pkg mode!"
    echo "  update-config <auto|repo|user/repo|url|show|clear> [token] Save repo once (auto-uses gh login!)"
    echo ""
${TermuxCliPkgCommands.generatePkgUsageBlock()}
    echo "[2] JavaScript, Async Promises & Browser-Context Fetch:"
    echo "  eval <script> | js <script>       Execute JavaScript in active page"
    echo "  async-eval <script> [timeout_ms]  Await Promises / async fetch() in browser!"
    echo "  eval-file <file.js> [--async]     Execute a local .js file cleanly in browser"
    echo "  req <METHOD> <url> [body] [--json] In-browser window.fetch() (real TLS & cookies!)"
    echo ""
    echo "[3] Automation, DOM & Interactive Controls:"
    echo "  click <sel> | type <sel> <txt> | select <sel> <val> | hover <sel> | submit [sel]"
    echo "  press <Key> [sel] | scroll [dir|y] | scroll-to <sel> | highlight <sel> [color]"
    echo "  css <css_code>                    Inject live CSS styles into active page"
    echo "  wait <sel> [sec] | wait-text <txt> [sec] | wait-url <part> [sec]"
    echo "  dom [sel] [attr] | element <sel> [attr] | elements <sel> [limit]"
    echo ""
    echo "[4] Cookies & Multi-Session Profile Vault:"
    echo "  cookies [url] | cookies-json [url] | setcookie <k> <v> [url] | clearcookies"
    echo "  session save <name>               Snapshot cookies + localStorage + sessionStorage"
    echo "  session load <name>               Restore saved session & reload instantly"
    echo "  session list | session del <name|all>"
    echo ""
    echo "[5] Live Site Explorer (VFS) & Real Folder/File Saver:"
    echo "  explore [url] [--headless]        Interactive shell (ls, cd 1, cat 2, grep, save)"
    echo "  fs [--headless] <load|ls|stat|cat|head|grep|raw|tree|find|save> [args]"
    echo "  save [url|vpath|#] [dest_dir]     Save real folders & real files directly to Termux"
    echo "  structure [url] [tree|json|flat]  Extract full site directory & CDN tree"
    echo "  zip [url] [out.zip] [--external]  Download full website source code + assets ZIP"
    echo ""
    echo "[6] Deep Page Extractors & Live Monitors:"
    echo "  links [filter] [--json]           Extract all internal/external links"
    echo "  images [--json]                   Extract all images & dimensions"
    echo "  forms [--json]                    Extract all forms & input fields"
    echo "  meta [--json]                     Extract SEO, OpenGraph, canonical & JSON-LD"
    echo "  tables [idx] [--json|--csv]       Extract HTML tables as text, JSON or CSV"
    echo "  contacts [--json]                 Extract emails, phones & social links"
    echo "  perf [--json]                     Navigation timing, TTFB & slowest assets"
    echo "  console <on|list|clear> [--json]  Hook & read browser console.log/warn/error"
    echo "  dom-watch <on|events|clear>       Monitor live DOM mutations & script adds"
    echo "  ws-watch <on|events|clear>        Monitor live browser WebSocket frames"
    echo ""
    echo "[7] Security Audit, Recon & Network Diagnostics:"
    echo "  audit | headers | ssl | tech | storage | jwt | endpoints  ([url] [--json])"
    echo "  dns <host> [--json]               Resolve IPv4/IPv6 & canonical hostname"
    echo "  ping <url> [count] [--json]       Measure live HTTP latency (min/avg/max ms)"
    echo "  redirect <url> [--json]           Trace full HTTP 301/302 redirect chain"
    echo "  rdap <domain> [--json]            Query RDAP/WHOIS domain registration info"
    echo "  robots <url>                      Fetch robots.txt & sitemap.xml preview"
    echo "  diff <url1> <url2>                Compare status, headers & body of 2 URLs"
    echo "  encode <b64|b64d|url|urld|hex|hexd|sha256|sha1|md5|jwt> <data>"
    echo "  bughunt [query] [target]          A-Z Web Recon & Security Cheatsheet"
    echo ""
    echo "[8] Live Response Intercept, Auto-Rewrite & Repeater:"
    echo "  intercept <on|off|status|scope|list|show|edit|replace|modify|forward|drop>"
    echo "  rewrite <add|body|header|list|del>"
    echo "  traffic <on|off|list|show|clear>"
    echo "  repeat <METHOD> <url> [body]"
    echo ""
    echo "[9] Headless Background Mode (Bina app UI open kiye):"
    echo "  headless <open|scroll|click|type|eval|async-eval|text|source|dom|element|elements|"
    echo "            cookies|screenshot|fast|bypass|structure|explore|fs|save|status|start|stop>"
${TermuxCliUltraCommands.generateUltraUsageBlock()}${TermuxCliAgentCommands.generateAgentUsageBlock()}${TermuxCliRootAgent.generateRootAgentUsageBlock()}    echo "============================================================"
}
${TermuxCliRootAgent.generateRootAgentHelperBlock()}
${TermuxCliPkgCommands.generatePkgHelpers()}
cmd="${d}1"
shift 2>/dev/null || true

case "${d}cmd" in
    help|-h|--help|"")
        usage
        ;;
    commands|cmds)
        q="${d}1"
        if [ -n "${d}q" ]; then
            usage | grep -i -- "${d}q" || echo "[i] No commands matching '${d}q'"
        else
            usage
        fi
        ;;
    version|-v|--version)
        echo "tbrowser CLI local : v${d}CLI_VERSION"
        srv_ver=${d}(curl -s --connect-timeout 2 "${d}BASE/version" 2>/dev/null)
        if [ -n "${d}srv_ver" ]; then
            echo "Termux Browser app : ${d}srv_ver"
        fi
        ;;
    doctor|health|diag)
        ensure_server
        fmt="${d}{TB_OUT_FMT:-text}"
        [ "${d}1" = "--json" ] && fmt="json"
        curl -s -G "${d}BASE/doctor" --data-urlencode "format=${d}fmt"
        echo ""
        ;;
    update-config|ota-config)
        conf_file="${d}{TBROWSER_UPDATE_CONF:-${d}{HOME:-/tmp}/.tbrowser_update.conf}"
        arg1="${d}1"
        arg2="${d}2"
        gh_ok="false"
        gh_user=""
        if [ "${d}{TBROWSER_DISABLE_GH:-0}" != "1" ] && command -v gh >/dev/null 2>&1 && { gh auth status >/dev/null 2>&1 || [ -n "${d}(gh auth token 2>/dev/null | tr -d '\r\n')" ]; }; then
            gh_ok="true"
            gh_user=${d}(gh api user --jq '.login' 2>/dev/null | tr -d '\r\n')
        fi
        if [ -z "${d}arg1" ] || [ "${d}arg1" = "show" ] || [ "${d}arg1" = "status" ]; then
            if [ -f "${d}conf_file" ]; then
                # shellcheck disable=SC1090
                . "${d}conf_file"
                tok_mask="(none - public repo)"
                if [ -n "${d}TBROWSER_GH_TOKEN" ]; then
                    tok_mask="${d}{TBROWSER_GH_TOKEN:0:6}********"
                elif [ "${d}gh_ok" = "true" ]; then
                    tok_mask="(auto via logged-in gh CLI)"
                fi
                echo "============================================================"
                echo "  🔄 tbrowser 1-Command OTA Update Config (${d}conf_file)"
                echo "============================================================"
                echo "  GitHub Repo  : ${d}{TBROWSER_REPO:-(not set)}"
                echo "  Direct APK   : ${d}{TBROWSER_APK_URL:-(auto from latest-apk release)}"
                echo "  GitHub CLI   : ${d}( [ "${d}gh_ok" = "true" ] && echo "✅ Logged in (@${d}{gh_user:-gh} — zero-token auto-auth)" || echo "not logged in" )"
                echo "  GitHub Token : ${d}tok_mask"
                echo "  Last Commit  : ${d}{TBROWSER_LAST_SHA:-(none yet)}"
                echo "============================================================"
            else
                echo "[i] No OTA update config set yet."
                if [ "${d}gh_ok" = "true" ]; then
                    echo "    ✅ GitHub CLI (gh) is logged in as @${d}{gh_user:-user} — NO token needed!"
                    echo "    Configure in 1 second:"
                    echo "      tbrowser update-config auto"
                    echo "      tbrowser update-config <repo_name>         (auto-prefixes @${d}{gh_user:-user}/)"
                else
                    echo "    Configure once for 1-command App APK + Termux + Kali auto-updates:"
                    echo "      tbrowser update-config <github_user>/<repo_name>"
                    echo "    (Private repo? Either run 'gh auth login' or pass PAT token as 2nd arg)"
                fi
            fi
            exit 0
        fi
        if [ "${d}arg1" = "clear" ] || [ "${d}arg1" = "reset" ]; then
            rm -f "${d}conf_file"
            echo "[✓] Cleared OTA update config (${d}conf_file)."
            exit 0
        fi
        repo_val=""
        apk_url_val=""
        if [ "${d}arg1" = "auto" ]; then
            git_url=${d}(git remote get-url origin 2>/dev/null)
            if [ -n "${d}git_url" ]; then
                case "${d}git_url" in
                    *github.com[:/]*)
                        repo_val=${d}(printf '%s' "${d}git_url" | sed -E 's#.*github\.com[:/]([^/]+/[^/.]+)(\.git)?/?#\1#')
                        ;;
                esac
            fi
            if [ -z "${d}repo_val" ] && [ "${d}gh_ok" = "true" ]; then
                echo "[*] Searching your GitHub repos via logged-in 'gh' CLI..."
                candidates=${d}(gh repo list --limit 50 --json nameWithOwner --jq '.[].nameWithOwner' 2>/dev/null | grep -iE 'termux|tbrowser|browser')
                for cand in ${d}candidates; do
                    if gh release view latest-apk -R "${d}cand" >/dev/null 2>&1; then
                        repo_val="${d}cand"
                        break
                    fi
                done
                if [ -z "${d}repo_val" ] && [ -n "${d}candidates" ]; then
                    cand_count=${d}(printf '%s\n' "${d}candidates" | grep -c '.')
                    if [ "${d}cand_count" -eq 1 ]; then
                        repo_val=${d}(printf '%s\n' "${d}candidates" | head -n 1)
                    else
                        echo "[i] Multiple matching repos found in your GitHub account:"
                        printf '%s\n' "${d}candidates" | sed 's/^/    - /'
                        echo "    Pick one with: tbrowser update-config <owner>/<repo>"
                        exit 1
                    fi
                fi
            fi
            if [ -z "${d}repo_val" ]; then
                echo "[!] Could not auto-detect repo. Set manually with: tbrowser update-config <repo_name_or_owner/repo>"
                exit 1
            fi
        else
            case "${d}arg1" in
                http://*.apk*|https://*.apk*)
                    apk_url_val="${d}arg1"
                    ;;
                https://github.com/*|http://github.com/*)
                    repo_val="${d}{arg1#http*://github.com/}"
                    repo_val="${d}{repo_val%.git}"
                    repo_val="${d}{repo_val%/}"
                    ;;
                */*)
                    repo_val="${d}{arg1%.git}"
                    repo_val="${d}{repo_val%/}"
                    ;;
                *)
                    if [ "${d}gh_ok" = "true" ] && [ -n "${d}gh_user" ] && printf '%s' "${d}arg1" | grep -qE '^[A-Za-z0-9._-]+${d}'; then
                        repo_val="${d}gh_user/${d}{arg1%.git}"
                    else
                        echo "[!] Invalid repo or APK URL: '${d}arg1'"
                        echo "    Use: tbrowser update-config <owner>/<repo> [gh_token]"
                        echo "     or: tbrowser update-config auto  (when 'gh' is logged in)"
                        echo "     or: tbrowser update-config https://.../TermuxBrowser-debug.apk"
                        exit 1
                    fi
                    ;;
            esac
        fi
        umask 077
        cat > "${d}conf_file" <<TBCONF
TBROWSER_REPO="${d}repo_val"
TBROWSER_APK_URL="${d}apk_url_val"
TBROWSER_GH_TOKEN="${d}arg2"
TBROWSER_LAST_SHA=""
TBCONF
        chmod 600 "${d}conf_file" 2>/dev/null || true
        echo "[✓] Saved 1-command OTA config -> ${d}conf_file"
        [ -n "${d}repo_val" ] && echo "    GitHub Repo : ${d}repo_val (release tag: latest-apk)"
        [ "${d}gh_ok" = "true" ] && [ -z "${d}arg2" ] && echo "    Auth Mode   : ✅ Termux 'gh' CLI (logged in as @${d}{gh_user:-user} — works on private & public repos!)"
        [ -n "${d}apk_url_val" ] && echo "    Direct APK  : ${d}apk_url_val"
        echo "    Now whenever GitHub Actions finishes building, simply run: tbrowser update"
        ;;
    pkg)
        _tb_pkg_main "${d}@"
        ;;
    update-mode)
        _tb_pkg_main mode "${d}@"
        ;;
    update|upgrade|sync)
        conf_file="${d}{TBROWSER_UPDATE_CONF:-${d}{HOME:-/tmp}/.tbrowser_update.conf}"
        [ -f "${d}conf_file" ] && . "${d}conf_file"
        _tb_pkg_load_conf
        upd_check="false"
        upd_force="false"
        upd_cli_only="false"
        upd_pkg_mode="false"
        upd_force_full_apk="false"
        while [ ${d}# -gt 0 ]; do
            case "${d}1" in
                --check|-c) upd_check="true"; shift ;;
                --force|-f) upd_force="true"; shift ;;
                --cli-only|--cli) upd_cli_only="true"; shift ;;
                --pkg|--public|--lite) upd_pkg_mode="true"; shift ;;
                --full-apk|--ota) upd_force_full_apk="true"; shift ;;
                --apk)
                    if [[ "${d}2" == http*://*.apk* ]]; then
                        TBROWSER_APK_URL="${d}2"
                    else
                        TBROWSER_REPO="${d}{2#http*://github.com/}"
                        TBROWSER_REPO="${d}{TBROWSER_REPO%.git}"
                    fi
                    shift 2 2>/dev/null || shift
                    ;;
                *) shift ;;
            esac
        done

        # Public Package Mode coexistence:
        # Runs lightweight gzipped pkg upgrade when '--pkg' is passed OR mode is 'public' (unless '--full-apk').
        # When mode is 'both' (default) or 'ota', the existing full APK OTA system runs 100% unchanged!
        if [ "${d}upd_pkg_mode" = "true" ] || { [ "${d}TBROWSER_PKG_MODE" = "public" ] && [ "${d}upd_force_full_apk" != "true" ] && [ "${d}upd_cli_only" != "true" ]; }; then
            _pkg_args=()
            [ "${d}upd_check" = "true" ] && _pkg_args+=(--dry-run)
            [ "${d}upd_force" = "true" ] && _pkg_args+=(--force)
            _tb_pkg_upgrade "${d}{_pkg_args[@]}"
            _pkg_rc=${d}?
            if [ "${d}upd_force_full_apk" != "true" ]; then
                echo "[i] Public pkg mode active (full APK skipped to save data). For APK OTA run: tbrowser update --full-apk"
            fi
            exit ${d}_pkg_rc
        fi

        # Detect logged-in Termux GitHub CLI ('gh') for zero-token private/public repo access
        gh_ok="false"
        if [ "${d}{TBROWSER_DISABLE_GH:-0}" != "1" ] && command -v gh >/dev/null 2>&1 && { gh auth status >/dev/null 2>&1 || [ -n "${d}(gh auth token 2>/dev/null | tr -d '\r\n')" ]; }; then
            gh_ok="true"
        fi

        # ----- PHASE 1: Android App APK Auto-Update (gh CLI / GitHub Release latest-apk / Direct URL) -----
        apk_updated="skipped"
        if [ "${d}upd_cli_only" != "true" ] && { [ -n "${d}TBROWSER_REPO" ] || [ -n "${d}TBROWSER_APK_URL" ]; }; then
            meta_json=""
            remote_sha=""
            remote_short=""
            remote_ver=""
            remote_sha256=""
            remote_built=""
            dl_apk_url="${d}TBROWSER_APK_URL"
            use_gh_dl="false"
            eff_token="${d}TBROWSER_GH_TOKEN"
            if [ -z "${d}eff_token" ] && [ "${d}gh_ok" = "true" ]; then
                eff_token=${d}(gh auth token 2>/dev/null | tr -d '\r\n')
            fi
            gh_auth_hdr=()
            [ -n "${d}eff_token" ] && gh_auth_hdr=(-H "Authorization: Bearer ${d}eff_token")

            if [ -n "${d}TBROWSER_REPO" ]; then
                if [ "${d}gh_ok" = "true" ] && [ -z "${d}dl_apk_url" ]; then
                    echo "[1/3] Checking latest GitHub APK release for ${d}TBROWSER_REPO (via logged-in gh CLI)..."
                    use_gh_dl="true"
                    tmp_meta="${d}{TMPDIR:-/tmp}/tbrowser_meta_${d}${d}.json"
                    if gh release download latest-apk -R "${d}TBROWSER_REPO" -p "latest-meta.json" -O "${d}tmp_meta" --clobber >/dev/null 2>&1 && [ -s "${d}tmp_meta" ]; then
                        meta_json=${d}(cat "${d}tmp_meta")
                    fi
                    rm -f "${d}tmp_meta" 2>/dev/null || true
                else
                    echo "[1/3] Checking latest GitHub APK release for ${d}TBROWSER_REPO..."
                fi

                if [ -z "${d}meta_json" ]; then
                    if [ -n "${d}eff_token" ]; then
                        rel_json=${d}("${d}REAL_CURL" -sL "${d}{gh_auth_hdr[@]}" -H "Accept: application/vnd.github+json" "https://api.github.com/repos/${d}TBROWSER_REPO/releases/tags/latest-apk")
                        meta_api=${d}(printf '%s' "${d}rel_json" | tr ',' '\n' | grep -B 4 '"name"[[:space:]]*:[[:space:]]*"latest-meta.json"' | sed -n 's/.*"url"[[:space:]]*:[[:space:]]*"\([^"]*releases\/assets[^"]*\)".*/\1/p' | head -n 1)
                        apk_api=${d}(printf '%s' "${d}rel_json" | tr ',' '\n' | grep -B 4 '"name"[[:space:]]*:[[:space:]]*"TermuxBrowser-debug.apk"' | sed -n 's/.*"url"[[:space:]]*:[[:space:]]*"\([^"]*releases\/assets[^"]*\)".*/\1/p' | head -n 1)
                        [ -n "${d}meta_api" ] && meta_json=${d}("${d}REAL_CURL" -sL "${d}{gh_auth_hdr[@]}" -H "Accept: application/octet-stream" "${d}meta_api")
                        [ -n "${d}apk_api" ] && [ -z "${d}dl_apk_url" ] && dl_apk_url="${d}apk_api"
                    else
                        meta_json=${d}("${d}REAL_CURL" -sL "https://github.com/${d}TBROWSER_REPO/releases/download/latest-apk/latest-meta.json" 2>/dev/null)
                        [ -z "${d}dl_apk_url" ] && dl_apk_url="https://github.com/${d}TBROWSER_REPO/releases/download/latest-apk/TermuxBrowser-debug.apk"
                    fi
                fi

                if printf '%s' "${d}meta_json" | grep -q '"commit"'; then
                    remote_sha=${d}(printf '%s' "${d}meta_json" | sed -n 's/.*"commit"[[:space:]]*:[[:space:]]*"\([^"]*\)".*/\1/p' | head -n 1)
                    remote_short=${d}(printf '%s' "${d}meta_json" | sed -n 's/.*"shortCommit"[[:space:]]*:[[:space:]]*"\([^"]*\)".*/\1/p' | head -n 1)
                    remote_ver=${d}(printf '%s' "${d}meta_json" | sed -n 's/.*"cliVersion"[[:space:]]*:[[:space:]]*"\([^"]*\)".*/\1/p' | head -n 1)
                    remote_sha256=${d}(printf '%s' "${d}meta_json" | sed -n 's/.*"sha256"[[:space:]]*:[[:space:]]*"\([^"]*\)".*/\1/p' | head -n 1)
                    remote_built=${d}(printf '%s' "${d}meta_json" | sed -n 's/.*"builtAt"[[:space:]]*:[[:space:]]*"\([^"]*\)".*/\1/p' | head -n 1)
                fi
            fi

            if [ "${d}upd_check" = "true" ]; then
                echo "============================================================"
                echo "  🔎 tbrowser OTA Update Check"
                echo "============================================================"
                echo "  Local CLI     : v${d}CLI_VERSION"
                echo "  Installed SHA : ${d}{TBROWSER_LAST_SHA:-(unknown)}"
                echo "  GitHub Repo   : ${d}{TBROWSER_REPO:-(direct url)}"
                echo "  Auth Method   : ${d}( [ "${d}use_gh_dl" = "true" ] && echo "gh CLI (logged in)" || ([ -n "${d}eff_token" ] && echo "Bearer Token" || echo "Public URL") )"
                echo "  Latest Remote : v${d}{remote_ver:-unknown} (${d}{remote_short:-unknown}) @ ${d}{remote_built:-unknown}"
                if [ -n "${d}remote_sha" ] && [ "${d}remote_sha" = "${d}TBROWSER_LAST_SHA" ]; then
                    echo "  Status        : ✅ Already up-to-date!"
                else
                    echo "  Status        : ⬇️ Update available! Run: tbrowser update"
                fi
                echo "============================================================"
                exit 0
            fi

            need_apk="true"
            if [ "${d}upd_force" != "true" ] && [ -n "${d}remote_sha" ] && [ "${d}remote_sha" = "${d}TBROWSER_LAST_SHA" ]; then
                echo "[✓] Android APK already matches latest GitHub build (${d}{remote_short:-${d}remote_sha} / v${d}{remote_ver:-${d}CLI_VERSION}). Skipping APK reinstall (use --force to force)."
                need_apk="false"
                apk_updated="up-to-date"
            fi

            if [ "${d}need_apk" = "true" ] && { [ "${d}use_gh_dl" = "true" ] || [ -n "${d}dl_apk_url" ]; }; then
                tmp_apk="${d}{TMPDIR:-/tmp}/tbrowser_latest_${d}${d}.apk"
                dl_rc=1
                echo "[*] Downloading latest Termux Browser APK (${d}{remote_ver:-latest} ${d}{remote_short})..."
                if [ "${d}use_gh_dl" = "true" ]; then
                    gh release download latest-apk -R "${d}TBROWSER_REPO" -p "TermuxBrowser-debug.apk" -O "${d}tmp_apk" --clobber
                    dl_rc=${d}?
                    if [ "${d}dl_rc" -ne 0 ] || [ ! -s "${d}tmp_apk" ]; then
                        echo "[i] 'latest-apk' release not found; trying latest GitHub Actions workflow artifact via 'gh'..."
                        tmp_art="${d}{TMPDIR:-/tmp}/tbrowser_art_${d}${d}"
                        mkdir -p "${d}tmp_art"
                        if gh run download -R "${d}TBROWSER_REPO" -n "TermuxBrowser-APK" -D "${d}tmp_art" >/dev/null 2>&1; then
                            found_apk=${d}(find "${d}tmp_art" -maxdepth 3 -name "*.apk" 2>/dev/null | head -n 1)
                            if [ -n "${d}found_apk" ] && [ -s "${d}found_apk" ]; then
                                mv "${d}found_apk" "${d}tmp_apk"
                                dl_rc=0
                            fi
                        fi
                        rm -rf "${d}tmp_art" 2>/dev/null || true
                    fi
                fi
                if [ "${d}dl_rc" -ne 0 ] && [ -n "${d}dl_apk_url" ]; then
                    if [ -n "${d}eff_token" ] && [[ "${d}dl_apk_url" == *"api.github.com"* ]]; then
                        "${d}REAL_CURL" -fL --progress-bar "${d}{gh_auth_hdr[@]}" -H "Accept: application/octet-stream" "${d}dl_apk_url" -o "${d}tmp_apk"
                    else
                        "${d}REAL_CURL" -fL --progress-bar "${d}dl_apk_url" -o "${d}tmp_apk"
                    fi
                    dl_rc=${d}?
                fi
                if [ "${d}dl_rc" -eq 0 ] && [ -s "${d}tmp_apk" ] && head -c 2 "${d}tmp_apk" 2>/dev/null | grep -q "PK"; then
                    if [ -n "${d}remote_sha256" ] && command -v sha256sum >/dev/null 2>&1; then
                        got_sha=${d}(sha256sum "${d}tmp_apk" | awk '{print ${d}1}')
                        if [ "${d}got_sha" != "${d}remote_sha256" ]; then
                            echo "[!] APK SHA-256 mismatch! Expected ${d}remote_sha256, got ${d}got_sha. Aborting install."
                            rm -f "${d}tmp_apk"
                            exit 1
                        fi
                        echo "[✓] APK SHA-256 verified (${d}{got_sha:0:12}...)"
                    fi
                    if command -v su >/dev/null 2>&1; then
                        echo "[*] Silently installing updated APK via root (pm install -r -d — keeping all data)..."
                        _apk_size=${d}(wc -c < "${d}tmp_apk" 2>/dev/null | tr -d '[:space:]')
                        _clean_env="env -i PATH=/system/bin:/system/xbin:/product/bin:/apex/com.android.runtime/bin:/apex/com.android.art/bin ANDROID_ROOT=/system ANDROID_DATA=/data"
                        _su_mode="su"
                        if su -mm -c "true" >/dev/null 2>&1; then
                            _su_mode="su -mm"
                        fi
                        _run_pm_install() {
                            local _out _rc _staged="/data/local/tmp/tbrowser_update.apk"
                            # Stage APK once into /data/local/tmp with readable mode & SELinux context
                            ${d}_su_mode -c "cp '${d}tmp_apk' '${d}_staged' && chmod 644 '${d}_staged' && (command -v chcon >/dev/null 2>&1 && chcon u:object_r:shell_data_file:s0 '${d}_staged' 2>/dev/null || true)" >/dev/null 2>&1 || true

                            # Method 1: clean env -i + --user 0 + </dev/null via /system/bin/pm
                            _out=${d}(${d}_su_mode -c "${d}_clean_env /system/bin/pm install -r -d --user 0 '${d}_staged' </dev/null" 2>&1)
                            _rc=${d}?
                            if [ "${d}_rc" -eq 0 ] && printf '%s' "${d}_out" | grep -qi "Success"; then
                                ${d}_su_mode -c "rm -f '${d}_staged'" >/dev/null 2>&1 || true
                                pm_out="${d}_out"; pm_rc=0; return 0
                            fi
                            if printf '%s' "${d}_out" | grep -qi "INSTALL_FAILED_UPDATE_INCOMPATIBLE"; then
                                ${d}_su_mode -c "rm -f '${d}_staged'" >/dev/null 2>&1 || true
                                pm_out="${d}_out"; pm_rc=${d}_rc; return "${d}_rc"
                            fi

                            # Method 2: direct /system/bin/cmd package install (bypasses pm wrapper quirks)
                            echo "    [i] Method 1 failed (${d}_out) — retrying via cmd package install..."
                            _out=${d}(${d}_su_mode -c "${d}_clean_env /system/bin/cmd package install -r -d --user 0 '${d}_staged' </dev/null" 2>&1)
                            _rc=${d}?
                            if [ "${d}_rc" -eq 0 ] && printf '%s' "${d}_out" | grep -qi "Success"; then
                                ${d}_su_mode -c "rm -f '${d}_staged'" >/dev/null 2>&1 || true
                                pm_out="${d}_out"; pm_rc=0; return 0
                            fi

                            # Method 3: file-backed staged session (no pipe FD passed to system_server)
                            if [ -n "${d}_apk_size" ] && [ "${d}_apk_size" -gt 0 ] 2>/dev/null; then
                                echo "    [i] Method 2 failed (${d}_out) — retrying via staged pm session..."
                                _out=${d}(${d}_su_mode -c "${d}_clean_env /system/bin/sh -c 'sid=\${d}(/system/bin/pm install-create -r -d -S ${d}_apk_size 2>&1 | sed -n \"s/.*\\[\\([0-9][0-9]*\\)\\].*/\\1/p\" | head -n 1); [ -n \"\${d}sid\" ] || { echo \"install-create failed\"; exit 2; }; /system/bin/pm install-write -S ${d}_apk_size \"\${d}sid\" base.apk \"${d}_staged\" && /system/bin/pm install-commit \"\${d}sid\"' </dev/null" 2>&1)
                                _rc=${d}?
                                if [ "${d}_rc" -eq 0 ] && printf '%s' "${d}_out" | grep -qi "Success"; then
                                    ${d}_su_mode -c "rm -f '${d}_staged'" >/dev/null 2>&1 || true
                                    pm_out="${d}_out"; pm_rc=0; return 0
                                fi

                                # Method 4: stdin stream (-S) fallback
                                echo "    [i] Method 3 failed (${d}_out) — retrying via stdin stream (-S ${d}_apk_size)..."
                                _out=${d}(${d}_su_mode -c "${d}_clean_env /system/bin/pm install -r -d -S ${d}_apk_size" < "${d}tmp_apk" 2>&1)
                                _rc=${d}?
                                if [ "${d}_rc" -eq 0 ] && printf '%s' "${d}_out" | grep -qi "Success"; then
                                    ${d}_su_mode -c "rm -f '${d}_staged'" >/dev/null 2>&1 || true
                                    pm_out="${d}_out"; pm_rc=0; return 0
                                fi
                            fi
                            ${d}_su_mode -c "rm -f '${d}_staged'" >/dev/null 2>&1 || true
                            pm_out="${d}_out"; pm_rc=${d}_rc; return "${d}_rc"
                        }
                        pm_out=""; pm_rc=1
                        _run_pm_install
                        echo "    ${d}pm_out"
                        if [ "${d}pm_rc" -ne 0 ] && printf '%s' "${d}pm_out" | grep -qi "INSTALL_FAILED_UPDATE_INCOMPATIBLE"; then
                            echo "[!] Signature mismatch detected — switching cleanly to persistent signature via root..."
                            ${d}_su_mode -c "${d}_clean_env /system/bin/pm uninstall com.aistudio.termuxbrowser.mzpqv >/dev/null 2>&1 || true" >/dev/null 2>&1 || true
                            _run_pm_install
                            echo "    ${d}pm_out"
                        fi
                        if [ "${d}pm_rc" -eq 0 ] && printf '%s' "${d}pm_out" | grep -qi "Success"; then
                            echo "[✓] Android App APK updated silently!"
                            apk_updated="installed"
                            if [ -n "${d}remote_sha" ] && [ -f "${d}conf_file" ]; then
                                sed -i "s/^TBROWSER_LAST_SHA=.*/TBROWSER_LAST_SHA=\"${d}remote_sha\"/" "${d}conf_file" 2>/dev/null || true
                            fi
                            echo "[*] Restarting Termux Browser service on updated APK..."
                            if command -v am >/dev/null 2>&1; then
                                am start-foreground-service -n com.aistudio.termuxbrowser.mzpqv/com.example.service.TermuxBrowserService --es action start >/dev/null 2>&1 || \
                                am startservice -n com.aistudio.termuxbrowser.mzpqv/com.example.service.TermuxBrowserService --es action start >/dev/null 2>&1 || true
                            fi
                            ${d}_su_mode -c "${d}_clean_env /system/bin/am start-foreground-service -n com.aistudio.termuxbrowser.mzpqv/com.example.service.TermuxBrowserService --es action start >/dev/null 2>&1 || ${d}_clean_env /system/bin/am start -n com.aistudio.termuxbrowser.mzpqv/com.example.MainActivity >/dev/null 2>&1" >/dev/null 2>&1 || true
                            for _i in 1 2 3 4 5 6 7 8 9 10; do
                                sleep 0.7
                                if "${d}REAL_CURL" -s --connect-timeout 1 "${d}BASE/status" >/dev/null 2>&1; then
                                    break
                                fi
                            done
                        else
                            echo "[!] Root pm install failed (rc=${d}pm_rc). Check signature/root."
                            if printf '%s' "${d}pm_out" | grep -qiE "Failed transaction|2147483646"; then
                                echo "[i] Diagnosis: Android 'package' Binder service rejected cmd (check 'df -h /data' or reboot phone once)."
                            fi
                            mkdir -p /sdcard/Download 2>/dev/null || true
                            cp "${d}tmp_apk" /sdcard/Download/TermuxBrowser-debug.apk 2>/dev/null && \
                                echo "[i] Saved verified APK -> /sdcard/Download/TermuxBrowser-debug.apk (tap to install manually)" || true
                            command -v termux-open >/dev/null 2>&1 && termux-open /sdcard/Download/TermuxBrowser-debug.apk 2>/dev/null || true
                        fi
                    else
                        mkdir -p /sdcard/Download 2>/dev/null || true
                        cp "${d}tmp_apk" /sdcard/Download/TermuxBrowser-debug.apk 2>/dev/null || true
                        echo "[i] Non-root device: saved APK to /sdcard/Download/TermuxBrowser-debug.apk"
                        command -v termux-open >/dev/null 2>&1 && termux-open /sdcard/Download/TermuxBrowser-debug.apk 2>/dev/null || true
                        apk_updated="downloaded"
                    fi
                else
                    echo "[!] Could not download valid APK for ${d}{TBROWSER_REPO:-${d}dl_apk_url} (check repo name, gh login, or GitHub Actions build)."
                    echo "[i] If you moved/changed repo, update it once with: tbrowser update-config <owner>/<repo>  (or 'tbrowser update-config auto' inside your git folder)"
                fi
                rm -f "${d}tmp_apk" 2>/dev/null || true
            fi
        elif [ "${d}upd_check" = "true" ]; then
            echo "[i] OTA repo not configured yet. Run once: tbrowser update-config auto"
            exit 0
        fi

        # ----- PHASE 2: Termux / Local tbrowser CLI Auto-Update -----
        ensure_server
        target_bin="${d}0"
        if [ -d "${d}target_bin" ] || [ ! -w "${d}target_bin" ]; then
            if [ -n "${d}PREFIX" ] && [ -d "${d}PREFIX/bin" ]; then
                target_bin="${d}PREFIX/bin/tbrowser"
            elif [ -d "/usr/local/bin" ]; then
                target_bin="/usr/local/bin/tbrowser"
            fi
        fi
        tmp_cli="${d}{TMPDIR:-/tmp}/tbrowser_update_${d}${d}.sh"
        echo "[2/3] Updating tbrowser CLI from ${d}BASE/cli.sh..."
        code=${d}("${d}REAL_CURL" -s -w "%{http_code}" "${d}BASE/cli.sh" -o "${d}tmp_cli")
        if [ "${d}code" = "200" ] && grep -q "CLI_VERSION=" "${d}tmp_cli" && { ! command -v bash >/dev/null 2>&1 || bash -n "${d}tmp_cli" 2>/dev/null; }; then
            if [ -d "${d}target_bin" ]; then
                echo "[!] Target '${d}target_bin' is a directory. Remove/rename it and retry."
                rm -f "${d}tmp_cli"
                exit 1
            fi
            chmod +x "${d}tmp_cli"
            if ! mv "${d}tmp_cli" "${d}target_bin"; then
                echo "[!] Failed to install updated CLI to ${d}target_bin."
                rm -f "${d}tmp_cli"
                exit 1
            fi
            new_ver=${d}(sed -n 's/^CLI_VERSION="\([^"]*\)".*/\1/p' "${d}target_bin" | head -n 1)
            echo "[✓] Updated tbrowser CLI -> v${d}{new_ver:-latest} (${d}target_bin)"

            # ----- PHASE 3: Auto-Sync Updated CLI into ALL Kali NetHunter Chroots -----
            if [ "${d}TB_ENV" = "termux" ] && command -v su >/dev/null 2>&1; then
                kali_sync=${d}(su -c "sh -c 'synced=\"\"; for p in /data/local/nhsystem/kali-arm64 /data/local/nhsystem/kali-armhf /data/local/nhsystem/kali-amd64 /data/local/nhsystem/kalifs \${d}(find /data/local/nhsystem /data/local -maxdepth 1 -mindepth 1 2>/dev/null); do if [ -d \"\${d}p/usr/bin\" ] || [ -d \"\${d}p/bin\" ]; then mkdir -p \"\${d}p/usr/local/bin\" && cp \"${d}target_bin\" \"\${d}p/usr/local/bin/tbrowser\" && chmod 755 \"\${d}p/usr/local/bin/tbrowser\" && synced=\"\${d}synced \${d}p/usr/local/bin/tbrowser\"; fi; done; echo \"\${d}synced\"'" 2>/dev/null)
                if [ -n "${d}kali_sync" ]; then
                    echo "[3/3] [✓] Auto-synced Kali NetHunter Chroot CLI ->${d}kali_sync (v${d}{new_ver:-latest})"
                fi
            fi

            if [ -z "${d}TBROWSER_REPO" ] && [ -z "${d}TBROWSER_APK_URL" ] && [ "${d}upd_cli_only" != "true" ]; then
                if [ "${d}gh_ok" = "true" ]; then
                    echo "[i] Tip: 'gh' is already logged in! Enable 1-command App+CLI auto-update with:"
                    echo "    tbrowser update-config auto"
                else
                    echo "[i] Tip: Enable 1-command App APK + Termux + Kali auto-update with:"
                    echo "    tbrowser update-config <github_user>/<repo_name>"
                fi
            fi
        else
            echo "[!] CLI update failed (HTTP ${d}code). Make sure Termux Browser app is running."
            rm -f "${d}tmp_cli"
            exit 1
        fi
        ;;
    headless)
        sub="${d}1"
        shift 2>/dev/null || true
        ensure_server
        case "${d}sub" in
            open)
                url="${d}1"
                wait="${d}{2:-true}"
                if [ -z "${d}url" ]; then
                    echo "Usage: tbrowser headless open <url> [wait=true|false]"
                    exit 1
                fi
                echo "[Headless] Loading ${d}url in background..."
                u_esc=${d}(json_esc "${d}url")
                curl -s -X POST "${d}BASE/headless/open" -H "Content-Type: application/json" -d "{\"url\":\"${d}u_esc\",\"wait\":${d}wait}"
                echo ""
                ;;
            scroll)
                dir="${d}{1:-down}"
                case "${d}dir" in
                    down|up|top|bottom)
                        curl -s -X POST "${d}BASE/headless/scroll" -H "Content-Type: application/json" -d "{\"direction\":\"${d}dir\"}"
                        ;;
                    *)
                        curl -s -X POST "${d}BASE/headless/scroll" -H "Content-Type: application/json" -d "{\"y\":${d}dir}"
                        ;;
                esac
                echo ""
                ;;
            click)
                sel="${d}1"
                if [ -z "${d}sel" ]; then
                    echo "Usage: tbrowser headless click <selector>"
                    exit 1
                fi
                s_esc=${d}(json_esc "${d}sel")
                curl -s -X POST "${d}BASE/headless/click" -H "Content-Type: application/json" -d "{\"selector\":\"${d}s_esc\"}"
                echo ""
                ;;
            type|fill)
                sel="${d}1"
                text="${d}2"
                if [ -z "${d}sel" ] || [ -z "${d}text" ]; then
                    echo "Usage: tbrowser headless type <selector> <text>"
                    exit 1
                fi
                s_esc=${d}(json_esc "${d}sel")
                t_esc=${d}(json_esc "${d}text")
                curl -s -X POST "${d}BASE/headless/type" -H "Content-Type: application/json" -d "{\"selector\":\"${d}s_esc\",\"text\":\"${d}t_esc\"}"
                echo ""
                ;;
            js|eval)
                script="${d}*"
                if [ -z "${d}script" ]; then
                    echo "Usage: tbrowser headless eval <javascript>"
                    exit 1
                fi
                printf '%s' "${d}script" | curl -s -X POST "${d}BASE/headless/eval" -H "Content-Type: text/plain; charset=utf-8" --data-binary @-
                echo ""
                ;;
            async-eval|aeval)
                script="${d}*"
                if [ -z "${d}script" ]; then
                    echo "Usage: tbrowser headless async-eval <javascript>"
                    exit 1
                fi
                printf '%s' "${d}script" | curl -s -X POST "${d}BASE/headless/eval/async" -H "Content-Type: text/plain; charset=utf-8" --data-binary @-
                echo ""
                ;;
            text)
                curl -s "${d}BASE/headless/text"
                echo ""
                ;;
            source|html)
                curl -s "${d}BASE/headless/source"
                echo ""
                ;;
            dom)
                sel="${d}1"
                attr="${d}2"
                if [ -n "${d}sel" ]; then
                    if [ -n "${d}attr" ]; then
                        curl -s -G "${d}BASE/headless/element" --data-urlencode "selector=${d}sel" --data-urlencode "attr=${d}attr"
                    else
                        curl -s -G "${d}BASE/headless/element" --data-urlencode "selector=${d}sel"
                    fi
                else
                    curl -s "${d}BASE/headless/dom"
                fi
                echo ""
                ;;
            element)
                sel="${d}1"
                attr="${d}2"
                if [ -z "${d}sel" ]; then
                    echo "Usage: tbrowser headless element <selector> [attribute]"
                    exit 1
                fi
                if [ -n "${d}attr" ]; then
                    curl -s -G "${d}BASE/headless/element" --data-urlencode "selector=${d}sel" --data-urlencode "attr=${d}attr"
                else
                    curl -s -G "${d}BASE/headless/element" --data-urlencode "selector=${d}sel"
                fi
                echo ""
                ;;
            elements)
                sel="${d}{1:-a}"
                limit="${d}{2:-20}"
                curl -s -G "${d}BASE/headless/elements" --data-urlencode "selector=${d}sel" --data-urlencode "limit=${d}limit"
                echo ""
                ;;
            cookies|Cookies|COOKIES|cookies.txt)
                url="${d}1"
                rm -f cookies.txt
                echo "[*] [Headless] Exporting cookies for: ${d}{url:-active page}..."
                if [ -n "${d}url" ]; then
                    curl -s -G "${d}BASE/headless/cookies.txt" --data-urlencode "url=${d}url" -o cookies.txt
                else
                    curl -s "${d}BASE/headless/cookies.txt" -o cookies.txt
                fi
                if [ -s cookies.txt ]; then
                    count=${d}(grep -v "^#" cookies.txt | grep -c "[^[:space:]]" 2>/dev/null || echo 0)
                    echo "[✓] Headless cookies saved to cookies.txt (${d}{count} cookies exported)"
                    cat cookies.txt
                else
                    echo "[!] No cookies found for: ${d}{url:-active page}"
                    printf "# Netscape HTTP Cookie File\n# No cookies found for %s\n" "${d}{url:-active page}" > cookies.txt
                fi
                ;;
            screenshot)
                file="${d}{1:-headless_screenshot.png}"
                echo "[Headless] Capturing screenshot to ${d}file..."
                curl -s "${d}BASE/headless/screenshot" -o "${d}file"
                echo "Saved: ${d}file (${d}(wc -c < "${d}file" 2>/dev/null || echo 0) bytes)"
                ;;
            status)
                curl -s "${d}BASE/headless/status"
                echo ""
                ;;
            start)
                if command -v am >/dev/null 2>&1; then
                    echo "Starting background Termux Browser service..."
                    am start-foreground-service -n com.aistudio.termuxbrowser.mzpqv/com.example.service.TermuxBrowserService --es action start >/dev/null 2>&1 || \
                    am startservice -n com.aistudio.termuxbrowser.mzpqv/com.example.service.TermuxBrowserService --es action start >/dev/null 2>&1
                    sleep 1
                else
                    echo "[i] Inside ${d}TB_ENV: open Termux Browser app on Android to start :${d}PORT."
                fi
                curl -s "${d}BASE/status"
                echo ""
                ;;
            stop)
                echo "Stopping background Termux Browser service..."
                if command -v am >/dev/null 2>&1; then
                    am start-foreground-service -n com.aistudio.termuxbrowser.mzpqv/com.example.service.TermuxBrowserService --es action stop >/dev/null 2>&1 || \
                    am startservice -n com.aistudio.termuxbrowser.mzpqv/com.example.service.TermuxBrowserService --es action stop >/dev/null 2>&1 || \
                    curl -s -X POST "${d}BASE/stop" >/dev/null 2>&1
                else
                    curl -s -X POST "${d}BASE/stop" >/dev/null 2>&1
                fi
                echo "Stopped."
                ;;
            fast|fastmode)
                state="${d}{1:-on}"
                enable="true"
                [ "${d}state" = "off" ] || [ "${d}state" = "false" ] && enable="false"
                curl -s -X POST "${d}BASE/headless/fastmode" -H "Content-Type: application/json" -d "{\"enabled\":${d}enable}"
                echo ""
                ;;
            bypass)
                curl -s "${d}BASE/headless/bypass"
                echo ""
                ;;
            structure|tree)
                url="${d}1"
                fmt="${d}2"
                if [ -n "${d}url" ]; then
                    curl -s -G "${d}BASE/structure" --data-urlencode "url=${d}url" --data-urlencode "headless=true" --data-urlencode "format=${d}{fmt:-tree}"
                else
                    curl -s -G "${d}BASE/structure" --data-urlencode "headless=true" --data-urlencode "format=${d}{fmt:-tree}"
                fi
                echo ""
                ;;
            explore|browse|vfs)
                bash "${d}0" explore --headless "${d}@"
                ;;
            fs)
                bash "${d}0" fs --headless "${d}@"
                ;;
            save|dl|download)
                bash "${d}0" save --headless "${d}@"
                ;;
            *)
                echo "Usage: tbrowser headless <open|scroll|click|type|eval|async-eval|text|source|dom|element|elements|cookies|screenshot|fast|bypass|structure|explore|fs|save|status|start|stop>"
                ;;
        esac
        ;;
    open)
        ensure_server
        url="${d}1"
        fast_opt="${d}2"
        if [ -z "${d}url" ]; then
            echo "Error: URL is required"
            exit 1
        fi
        u_esc=${d}(json_esc "${d}url")
        if [ "${d}fast_opt" = "--fast" ] || [ "${d}fast_opt" = "-f" ]; then
            curl -s -X POST "${d}BASE/open" -H "Content-Type: application/json" -d "{\"url\":\"${d}u_esc\",\"fast-mode\":true}"
        else
            curl -s -X POST "${d}BASE/open" -H "Content-Type: application/json" -d "{\"url\":\"${d}u_esc\"}"
        fi
        echo ""
        ;;
    js|eval)
        ensure_server
        script="${d}*"
        if [ -z "${d}script" ]; then
            echo "Error: JavaScript script required"
            exit 1
        fi
        printf '%s' "${d}script" | curl -s -X POST "${d}BASE/eval" -H "Content-Type: text/plain; charset=utf-8" --data-binary @-
        echo ""
        ;;
    async-eval|aeval)
        ensure_server
        script="${d}1"
        timeout_ms="${d}{2:-15000}"
        if [ -z "${d}script" ]; then
            echo "Usage: tbrowser async-eval '<js_with_await>' [timeout_ms]"
            exit 1
        fi
        printf '%s' "${d}script" | curl -s -X POST "${d}BASE/eval/async?timeout=${d}timeout_ms" -H "Content-Type: text/plain; charset=utf-8" --data-binary @-
        echo ""
        ;;
    eval-file|run-js)
        ensure_server
        jsfile=""
        use_async="false"
        timeout_ms="15000"
        for a in "${d}@"; do
            case "${d}a" in
                --async|-a) use_async="true" ;;
                [0-9]*)
                    if [ "${d}a" -gt 100 ] 2>/dev/null; then
                        timeout_ms="${d}a"
                    elif [ -z "${d}jsfile" ]; then
                        jsfile="${d}a"
                    fi
                    ;;
                *)
                    [ -z "${d}jsfile" ] && jsfile="${d}a"
                    ;;
            esac
        done
        if [ -z "${d}jsfile" ] || [ ! -f "${d}jsfile" ]; then
            echo "Usage: tbrowser eval-file <local_script.js> [--async] [timeout_ms]"
            exit 1
        fi
        if [ "${d}use_async" = "true" ]; then
            curl -s -X POST "${d}BASE/eval/async?timeout=${d}timeout_ms" -H "Content-Type: text/plain; charset=utf-8" --data-binary "@${d}jsfile"
        else
            curl -s -X POST "${d}BASE/eval" -H "Content-Type: text/plain; charset=utf-8" --data-binary "@${d}jsfile"
        fi
        echo ""
        ;;
    req|fetch|browser-req)
        ensure_server
        rmethod="${d}1"
        rurl="${d}2"
        shift 2 2>/dev/null || true
        if [ -z "${d}rmethod" ] || [ -z "${d}rurl" ]; then
            echo "Usage: tbrowser req <GET|POST|PUT|DELETE> <url> [body] [--json]"
            exit 1
        fi
        rbody=""
        fmt="${d}{TB_OUT_FMT:-text}"
        for a in "${d}@"; do
            if [ "${d}a" = "--json" ]; then
                fmt="json"
            elif [ -z "${d}rbody" ]; then
                rbody="${d}a"
            fi
        done
        m_esc=${d}(json_esc "${d}rmethod")
        u_esc=${d}(json_esc "${d}rurl")
        if [ -n "${d}rbody" ]; then
            b_esc=${d}(json_esc "${d}rbody")
            curl -s -X POST "${d}BASE/browser-req?format=${d}fmt" -H "Content-Type: application/json" -d "{\"method\":\"${d}m_esc\",\"url\":\"${d}u_esc\",\"body\":\"${d}b_esc\"}"
        else
            curl -s -X POST "${d}BASE/browser-req?format=${d}fmt" -H "Content-Type: application/json" -d "{\"method\":\"${d}m_esc\",\"url\":\"${d}u_esc\"}"
        fi
        echo ""
        ;;
    session|sessions|profile)
        ensure_server
        sub="${d}1"
        shift 2>/dev/null || true
        case "${d}sub" in
            save)
                nm="${d}{1:-default}"
                curl -s -G "${d}BASE/session/save" --data-urlencode "name=${d}nm"
                echo ""
                ;;
            load|use|switch)
                nm="${d}{1:-default}"
                curl -s -G "${d}BASE/session/load" --data-urlencode "name=${d}nm"
                echo ""
                ;;
            list|ls|"")
                fmt="${d}{TB_OUT_FMT:-text}"
                [ "${d}1" = "--json" ] && fmt="json"
                curl -s -G "${d}BASE/session/list" --data-urlencode "format=${d}fmt"
                echo ""
                ;;
            del|delete|rm)
                nm="${d}1"
                if [ -z "${d}nm" ]; then
                    echo "Usage: tbrowser session del <name|all>"
                    exit 1
                fi
                curl -s -G "${d}BASE/session/delete" --data-urlencode "name=${d}nm"
                echo ""
                ;;
            *)
                echo "Usage: tbrowser session <save|load|list|del> [name]"
                ;;
        esac
        ;;
    click)
        ensure_server
        sel="${d}1"
        if [ -z "${d}sel" ]; then
            echo "Error: CSS selector required"
            exit 1
        fi
        s_esc=${d}(json_esc "${d}sel")
        curl -s -X POST "${d}BASE/click" -H "Content-Type: application/json" -d "{\"selector\":\"${d}s_esc\"}"
        echo ""
        ;;
    type|fill)
        ensure_server
        sel="${d}1"
        text="${d}2"
        if [ -z "${d}sel" ] || [ -z "${d}text" ]; then
            echo "Usage: tbrowser type <selector> <text>"
            exit 1
        fi
        s_esc=${d}(json_esc "${d}sel")
        t_esc=${d}(json_esc "${d}text")
        curl -s -X POST "${d}BASE/type" -H "Content-Type: application/json" -d "{\"selector\":\"${d}s_esc\",\"text\":\"${d}t_esc\"}"
        echo ""
        ;;
    select)
        ensure_server
        sel="${d}1"
        val="${d}2"
        if [ -z "${d}sel" ] || [ -z "${d}val" ]; then
            echo "Usage: tbrowser select <selector> <value>"
            exit 1
        fi
        curl -s -G "${d}BASE/select" --data-urlencode "selector=${d}sel" --data-urlencode "value=${d}val"
        echo ""
        ;;
    hover)
        ensure_server
        sel="${d}1"
        if [ -z "${d}sel" ]; then
            echo "Usage: tbrowser hover <selector>"
            exit 1
        fi
        curl -s -G "${d}BASE/hover" --data-urlencode "selector=${d}sel"
        echo ""
        ;;
    press|key)
        ensure_server
        k="${d}1"
        sel="${d}2"
        if [ -z "${d}k" ]; then
            echo "Usage: tbrowser press <Enter|Escape|Tab|ArrowDown|...> [selector]"
            exit 1
        fi
        if [ -n "${d}sel" ]; then
            curl -s -G "${d}BASE/press" --data-urlencode "key=${d}k" --data-urlencode "selector=${d}sel"
        else
            curl -s -G "${d}BASE/press" --data-urlencode "key=${d}k"
        fi
        echo ""
        ;;
    submit)
        ensure_server
        sel="${d}1"
        if [ -n "${d}sel" ]; then
            curl -s -G "${d}BASE/submit" --data-urlencode "selector=${d}sel"
        else
            curl -s "${d}BASE/submit"
        fi
        echo ""
        ;;
    scroll-to|scrollto)
        ensure_server
        sel="${d}1"
        if [ -z "${d}sel" ]; then
            echo "Usage: tbrowser scroll-to <selector>"
            exit 1
        fi
        curl -s -G "${d}BASE/scroll-to" --data-urlencode "selector=${d}sel"
        echo ""
        ;;
    highlight|hl)
        ensure_server
        sel="${d}1"
        clr="${d}{2:-#00FF88}"
        if [ -z "${d}sel" ]; then
            echo "Usage: tbrowser highlight <selector> [color]"
            exit 1
        fi
        curl -s -G "${d}BASE/highlight" --data-urlencode "selector=${d}sel" --data-urlencode "color=${d}clr"
        echo ""
        ;;
    css|inject-css)
        ensure_server
        css_code="${d}*"
        if [ -z "${d}css_code" ]; then
            echo "Usage: tbrowser css 'body { background: #000 !important; }'"
            exit 1
        fi
        printf '%s' "${d}css_code" | curl -s -X POST "${d}BASE/inject-css" -H "Content-Type: text/plain; charset=utf-8" --data-binary @-
        echo ""
        ;;
    wait)
        ensure_server
        sel="${d}1"
        sec="${d}{2:-10}"
        if [ -z "${d}sel" ]; then
            echo "Usage: tbrowser wait <css_selector> [timeout_sec]"
            exit 1
        fi
        curl -s -G "${d}BASE/wait" --data-urlencode "selector=${d}sel" --data-urlencode "timeout=${d}sec"
        echo ""
        ;;
    wait-text)
        ensure_server
        txt="${d}1"
        sec="${d}{2:-10}"
        if [ -z "${d}txt" ]; then
            echo "Usage: tbrowser wait-text <text> [timeout_sec]"
            exit 1
        fi
        curl -s -G "${d}BASE/wait/text" --data-urlencode "text=${d}txt" --data-urlencode "timeout=${d}sec"
        echo ""
        ;;
    wait-url)
        ensure_server
        sub="${d}1"
        sec="${d}{2:-10}"
        if [ -z "${d}sub" ]; then
            echo "Usage: tbrowser wait-url <url_substring> [timeout_sec]"
            exit 1
        fi
        curl -s -G "${d}BASE/wait/url" --data-urlencode "match=${d}sub" --data-urlencode "timeout=${d}sec"
        echo ""
        ;;
    dom)
        ensure_server
        sel="${d}1"
        attr="${d}2"
        if [ -n "${d}sel" ]; then
            if [ -n "${d}attr" ]; then
                curl -s -G "${d}BASE/element" --data-urlencode "selector=${d}sel" --data-urlencode "attr=${d}attr"
            else
                curl -s -G "${d}BASE/element" --data-urlencode "selector=${d}sel"
            fi
        else
            curl -s "${d}BASE/dom"
        fi
        echo ""
        ;;
    element)
        ensure_server
        sel="${d}1"
        attr="${d}2"
        if [ -z "${d}sel" ]; then
            echo "Usage: tbrowser element <selector> [attribute]"
            exit 1
        fi
        if [ -n "${d}attr" ]; then
            curl -s -G "${d}BASE/element" --data-urlencode "selector=${d}sel" --data-urlencode "attr=${d}attr"
        else
            curl -s -G "${d}BASE/element" --data-urlencode "selector=${d}sel"
        fi
        echo ""
        ;;
    elements)
        ensure_server
        sel="${d}{1:-a}"
        limit="${d}{2:-20}"
        curl -s -G "${d}BASE/elements" --data-urlencode "selector=${d}sel" --data-urlencode "limit=${d}limit"
        echo ""
        ;;
    links)
        ensure_server
        q=""
        fmt="${d}{TB_OUT_FMT:-text}"
        for a in "${d}@"; do
            if [ "${d}a" = "--json" ]; then fmt="json"; elif [ -z "${d}q" ]; then q="${d}a"; fi
        done
        curl -s -G "${d}BASE/extract/links" --data-urlencode "q=${d}q" --data-urlencode "format=${d}fmt"
        echo ""
        ;;
    images|imgs)
        ensure_server
        fmt="${d}{TB_OUT_FMT:-text}"
        [ "${d}1" = "--json" ] && fmt="json"
        curl -s -G "${d}BASE/extract/images" --data-urlencode "format=${d}fmt"
        echo ""
        ;;
    forms)
        ensure_server
        fmt="${d}{TB_OUT_FMT:-text}"
        [ "${d}1" = "--json" ] && fmt="json"
        curl -s -G "${d}BASE/extract/forms" --data-urlencode "format=${d}fmt"
        echo ""
        ;;
    meta)
        ensure_server
        fmt="${d}{TB_OUT_FMT:-text}"
        [ "${d}1" = "--json" ] && fmt="json"
        curl -s -G "${d}BASE/extract/meta" --data-urlencode "format=${d}fmt"
        echo ""
        ;;
    tables)
        ensure_server
        idx="-1"
        fmt="${d}{TB_OUT_FMT:-text}"
        for a in "${d}@"; do
            case "${d}a" in
                --json) fmt="json" ;;
                --csv) fmt="csv" ;;
                *) idx="${d}a" ;;
            esac
        done
        curl -s -G "${d}BASE/extract/tables" --data-urlencode "index=${d}idx" --data-urlencode "format=${d}fmt"
        echo ""
        ;;
    contacts)
        ensure_server
        fmt="${d}{TB_OUT_FMT:-text}"
        [ "${d}1" = "--json" ] && fmt="json"
        curl -s -G "${d}BASE/extract/contacts" --data-urlencode "format=${d}fmt"
        echo ""
        ;;
    perf|timing)
        ensure_server
        fmt="${d}{TB_OUT_FMT:-text}"
        [ "${d}1" = "--json" ] && fmt="json"
        curl -s -G "${d}BASE/extract/perf" --data-urlencode "format=${d}fmt"
        echo ""
        ;;
    console)
        ensure_server
        sub="${d}{1:-list}"
        fmt="${d}{TB_OUT_FMT:-text}"
        [ "${d}2" = "--json" ] || [ "${d}1" = "--json" ] && fmt="json"
        case "${d}sub" in
            on|start|hook) curl -s "${d}BASE/console/on" ;;
            clear) curl -s "${d}BASE/console/clear" ;;
            *) curl -s -G "${d}BASE/console/list" --data-urlencode "format=${d}fmt" ;;
        esac
        echo ""
        ;;
    dom-watch|domwatch)
        ensure_server
        sub="${d}{1:-events}"
        fmt="${d}{TB_OUT_FMT:-text}"
        [ "${d}2" = "--json" ] || [ "${d}1" = "--json" ] && fmt="json"
        case "${d}sub" in
            on|start|hook) curl -s "${d}BASE/domwatch/on" ;;
            clear) curl -s "${d}BASE/domwatch/clear" ;;
            *) curl -s -G "${d}BASE/domwatch/events" --data-urlencode "format=${d}fmt" ;;
        esac
        echo ""
        ;;
    ws-watch|wswatch)
        ensure_server
        sub="${d}{1:-events}"
        fmt="${d}{TB_OUT_FMT:-text}"
        [ "${d}2" = "--json" ] || [ "${d}1" = "--json" ] && fmt="json"
        case "${d}sub" in
            on|start|hook) curl -s "${d}BASE/wswatch/on" ;;
            clear) curl -s "${d}BASE/wswatch/clear" ;;
            *) curl -s -G "${d}BASE/wswatch/events" --data-urlencode "format=${d}fmt" ;;
        esac
        echo ""
        ;;
    dns)
        ensure_server
        h=""
        fmt="${d}{TB_OUT_FMT:-text}"
        for a in "${d}@"; do
            if [ "${d}a" = "--json" ]; then fmt="json"; elif [ -z "${d}h" ]; then h="${d}a"; fi
        done
        if [ -n "${d}h" ]; then
            curl -s -G "${d}BASE/net/dns" --data-urlencode "host=${d}h" --data-urlencode "format=${d}fmt"
        else
            curl -s -G "${d}BASE/net/dns" --data-urlencode "format=${d}fmt"
        fi
        echo ""
        ;;
    ping)
        ensure_server
        u=""
        cnt="3"
        fmt="${d}{TB_OUT_FMT:-text}"
        for a in "${d}@"; do
            case "${d}a" in
                --json) fmt="json" ;;
                [0-9]*) cnt="${d}a" ;;
                *) [ -z "${d}u" ] && u="${d}a" ;;
            esac
        done
        if [ -n "${d}u" ]; then
            curl -s -G "${d}BASE/net/ping" --data-urlencode "url=${d}u" --data-urlencode "count=${d}cnt" --data-urlencode "format=${d}fmt"
        else
            curl -s -G "${d}BASE/net/ping" --data-urlencode "count=${d}cnt" --data-urlencode "format=${d}fmt"
        fi
        echo ""
        ;;
    redirect|redirects|trace)
        ensure_server
        u=""
        fmt="${d}{TB_OUT_FMT:-text}"
        for a in "${d}@"; do
            if [ "${d}a" = "--json" ]; then fmt="json"; elif [ -z "${d}u" ]; then u="${d}a"; fi
        done
        if [ -n "${d}u" ]; then
            curl -s -G "${d}BASE/net/redirect" --data-urlencode "url=${d}u" --data-urlencode "format=${d}fmt"
        else
            curl -s -G "${d}BASE/net/redirect" --data-urlencode "format=${d}fmt"
        fi
        echo ""
        ;;
    rdap|whois|whois-rdap)
        ensure_server
        dom_arg=""
        fmt="${d}{TB_OUT_FMT:-text}"
        for a in "${d}@"; do
            if [ "${d}a" = "--json" ]; then fmt="json"; elif [ -z "${d}dom_arg" ]; then dom_arg="${d}a"; fi
        done
        if [ -n "${d}dom_arg" ]; then
            curl -s -G "${d}BASE/net/rdap" --data-urlencode "domain=${d}dom_arg" --data-urlencode "format=${d}fmt"
        else
            curl -s -G "${d}BASE/net/rdap" --data-urlencode "format=${d}fmt"
        fi
        echo ""
        ;;
    robots|sitemap)
        ensure_server
        u="${d}1"
        if [ -n "${d}u" ]; then
            curl -s -G "${d}BASE/net/robots" --data-urlencode "url=${d}u"
        else
            curl -s "${d}BASE/net/robots"
        fi
        echo ""
        ;;
    diff)
        ensure_server
        u1="${d}{1:-https://example.com}"
        u2="${d}{2:-https://example.org}"
        curl -s -G "${d}BASE/net/diff" --data-urlencode "urlA=${d}u1" --data-urlencode "urlB=${d}u2"
        echo ""
        ;;
    encode|decode|codec)
        ensure_server
        mode="${d}{1:-b64}"
        shift 2>/dev/null || true
        data="${d}*"
        [ -z "${d}data" ] && data="hello"
        curl -s -G "${d}BASE/util/codec" --data-urlencode "mode=${d}mode" --data-urlencode "data=${d}data"
        echo ""
        ;;
    scroll)
        ensure_server
        dir="${d}{1:-down}"
        case "${d}dir" in
            down|up|top|bottom)
                curl -s -X POST "${d}BASE/scroll" -H "Content-Type: application/json" -d "{\"direction\":\"${d}dir\"}"
                ;;
            *)
                curl -s -X POST "${d}BASE/scroll" -H "Content-Type: application/json" -d "{\"y\":${d}dir}"
                ;;
        esac
        echo ""
        ;;
    source|html)
        ensure_server
        curl -s "${d}BASE/source"
        echo ""
        ;;
    text)
        ensure_server
        curl -s "${d}BASE/text"
        echo ""
        ;;
    screenshot)
        ensure_server
        file="${d}{1:-screenshot.png}"
        echo "Capturing screenshot to ${d}file..."
        curl -s "${d}BASE/screenshot" -o "${d}file"
        echo "Saved: ${d}file (${d}(wc -c < "${d}file" 2>/dev/null || echo 0) bytes)"
        ;;
    back)
        ensure_server
        curl -s "${d}BASE/back"
        echo ""
        ;;
    forward)
        ensure_server
        curl -s "${d}BASE/forward"
        echo ""
        ;;
    reload)
        ensure_server
        curl -s "${d}BASE/reload"
        echo ""
        ;;
    stop)
        ensure_server
        curl -s "${d}BASE/stop"
        echo ""
        ;;
    status)
        ensure_server
        curl -s "${d}BASE/status"
        echo ""
        ;;
    tabs)
        ensure_server
        curl -s "${d}BASE/tabs"
        echo ""
        ;;
    newtab)
        ensure_server
        url="${d}{1:-https://www.google.com}"
        u_esc=${d}(json_esc "${d}url")
        curl -s -X POST "${d}BASE/tabs/new" -H "Content-Type: application/json" -d "{\"url\":\"${d}u_esc\"}"
        echo ""
        ;;
    switchtab)
        ensure_server
        id="${d}1"
        id_esc=${d}(json_esc "${d}id")
        curl -s -X POST "${d}BASE/tabs/switch" -H "Content-Type: application/json" -d "{\"id\":\"${d}id_esc\"}"
        echo ""
        ;;
    closetab)
        ensure_server
        id="${d}1"
        id_esc=${d}(json_esc "${d}id")
        curl -s -X POST "${d}BASE/tabs/close" -H "Content-Type: application/json" -d "{\"id\":\"${d}id_esc\"}"
        echo ""
        ;;
    cookies|Cookies|COOKIES|cookies.txt)
        ensure_server
        url="${d}1"
        rm -f cookies.txt
        echo "[*] Exporting cookies for: ${d}{url:-active page}..."
        if [ -n "${d}url" ]; then
            curl -s -G "${d}BASE/cookies.txt" --data-urlencode "url=${d}url" -o cookies.txt
        else
            curl -s "${d}BASE/cookies.txt" -o cookies.txt
        fi
        if [ -s cookies.txt ]; then
            count=${d}(grep -v "^#" cookies.txt | grep -c "[^[:space:]]" 2>/dev/null || echo 0)
            echo "[✓] Cookies saved to cookies.txt (${d}{count} cookies exported in Netscape format)"
            cat cookies.txt
        else
            echo "[!] No cookies found for: ${d}{url:-active page}"
            printf "# Netscape HTTP Cookie File\n# No cookies found for %s\n" "${d}{url:-active page}" > cookies.txt
        fi
        ;;
    cookies-json)
        ensure_server
        url="${d}1"
        if [ -n "${d}url" ]; then
            curl -s -G "${d}BASE/cookies" --data-urlencode "url=${d}url"
        else
            curl -s "${d}BASE/cookies"
        fi
        echo ""
        ;;
    setcookie|addcookie)
        ensure_server
        name="${d}1"
        val="${d}2"
        url="${d}3"
        if [ -z "${d}name" ] || [ -z "${d}val" ]; then
            echo "Usage: tbrowser setcookie <name> <value> [url]"
            exit 1
        fi
        n_esc=${d}(json_esc "${d}name")
        v_esc=${d}(json_esc "${d}val")
        if [ -n "${d}url" ]; then
            u_esc=${d}(json_esc "${d}url")
            curl -s -X POST "${d}BASE/cookies" -H "Content-Type: application/json" -d "{\"name\":\"${d}n_esc\",\"value\":\"${d}v_esc\",\"url\":\"${d}u_esc\"}"
        else
            curl -s -X POST "${d}BASE/cookies" -H "Content-Type: application/json" -d "{\"name\":\"${d}n_esc\",\"value\":\"${d}v_esc\"}"
        fi
        echo ""
        ;;
    clearcookies)
        ensure_server
        curl -s -X POST "${d}BASE/cookies/clear"
        echo ""
        ;;
    desktop)
        ensure_server
        val="${d}{1:-true}"
        [ "${d}val" = "on" ] && val="true"
        [ "${d}val" = "off" ] && val="false"
        curl -s -X POST "${d}BASE/desktop" -H "Content-Type: application/json" -d "{\"enabled\":${d}val}"
        echo ""
        ;;
    bypass)
        ensure_server
        curl -s -X POST "${d}BASE/bypass"
        echo ""
        ;;
    adblock)
        ensure_server
        val="${d}1"
        if [ -n "${d}val" ]; then
            [ "${d}val" = "on" ] && val="true"
            [ "${d}val" = "off" ] && val="false"
            curl -s -X POST "${d}BASE/adblock" -H "Content-Type: application/json" -d "{\"enabled\":${d}val}"
        else
            curl -s "${d}BASE/adblock"
        fi
        echo ""
        ;;
    fastmode|speed)
        ensure_server
        val="${d}1"
        if [ -n "${d}val" ]; then
            [ "${d}val" = "on" ] && val="true"
            [ "${d}val" = "off" ] && val="false"
            curl -s -X POST "${d}BASE/fastmode" -H "Content-Type: application/json" -d "{\"enabled\":${d}val}"
        else
            curl -s "${d}BASE/fastmode"
        fi
        echo ""
        ;;
    test)
        ensure_server
        "${d}REAL_CURL" -s "${d}BASE/test.sh" | bash
        ;;
    logs)
        ensure_server
        fmt="${d}{TB_OUT_FMT:-json}"
        lim="100"
        [ "${d}TB_LOG_MODE" = "true" ] && lim="1000"
        curl -s -G "${d}BASE/logs" --data-urlencode "limit=${d}lim" --data-urlencode "format=${d}fmt"
        echo ""
        ;;
    logs-clear)
        ensure_server
        curl -s -X POST "${d}BASE/logs/clear"
        echo ""
        ;;
    hud|overlay)
        ensure_server
        val="${d}1"
        if [ -n "${d}val" ]; then
            [ "${d}val" = "on" ] && val="true"
            [ "${d}val" = "off" ] && val="false"
            curl -s -X POST "${d}BASE/hud" -H "Content-Type: application/json" -d "{\"show\":${d}val}"
        else
            curl -s -X POST "${d}BASE/hud"
        fi
        echo ""
        ;;
    bughunt|hunt|recon)
        ensure_server
        q="${d}1"
        tgt="${d}2"
        curl -s -G "${d}BASE/bughunt" --data-urlencode "q=${d}q" --data-urlencode "target=${d}{tgt:-target.com}"
        echo ""
        ;;
    structure|tree)
        ensure_server
        url="${d}1"
        fmt="${d}2"
        if [[ "${d}url" =~ ^(--)?(json|flat|tree)$ ]]; then
            fmt="${d}url"
            fmt="${d}{fmt#--}"
            url=""
        fi
        fmt="${d}{fmt#--}"
        if [ -n "${d}url" ]; then
            echo "[*] Extracting website file and asset structure for: ${d}url..."
            curl -s -G "${d}BASE/structure" --data-urlencode "url=${d}url" --data-urlencode "format=${d}{fmt:-tree}"
        else
            echo "[*] Extracting file structure of active webpage..."
            curl -s -G "${d}BASE/structure" --data-urlencode "format=${d}{fmt:-tree}"
        fi
        echo ""
        ;;
    intercept|proxy|burp)
        ensure_server
        sub="${d}1"
        shift 2>/dev/null || true
        case "${d}sub" in
            on)
                scope="${d}1"
                if [ -n "${d}scope" ]; then
                    sc_esc=${d}(json_esc "${d}scope")
                    curl -s -X POST "${d}BASE/intercept/on" -H "Content-Type: application/json" -d "{\"scope\":\"${d}sc_esc\"}"
                else
                    curl -s -X POST "${d}BASE/intercept/on"
                fi
                echo ""
                ;;
            off)
                curl -s -X POST "${d}BASE/intercept/off"
                echo ""
                ;;
            scope)
                scope="${d}1"
                sc_esc=${d}(json_esc "${d}scope")
                curl -s -X POST "${d}BASE/intercept/scope" -H "Content-Type: application/json" -d "{\"scope\":\"${d}sc_esc\"}"
                echo ""
                ;;
            status|"")
                curl -s "${d}BASE/intercept/status?format=text"
                echo ""
                ;;
            list|ls|pending|queue)
                curl -s "${d}BASE/intercept/pending?format=text"
                echo ""
                ;;
            show|view|inspect)
                id="${d}1"
                curl -s -G "${d}BASE/intercept/show" --data-urlencode "id=${d}id" --data-urlencode "format=text"
                echo ""
                ;;
            body)
                id="${d}1"
                curl -s -G "${d}BASE/intercept/body" --data-urlencode "id=${d}id"
                echo ""
                ;;
            edit)
                id="${d}1"
                status_override="${d}2"
                tmpfile="${d}{TMPDIR:-/tmp}/tbrowser_resp_${d}${d}.txt"
                http_code=${d}(curl -s -G -w "%{http_code}" "${d}BASE/intercept/body" --data-urlencode "id=${d}id" -o "${d}tmpfile")
                if [ "${d}http_code" != "200" ]; then
                    echo "[!] No paused response found. Turn on 'tbrowser intercept on' and load a page first."
                    rm -f "${d}tmpfile"
                    exit 1
                fi
                editor_bin="${d}{EDITOR:-nano}"
                command -v "${d}editor_bin" >/dev/null 2>&1 || editor_bin="vi"
                echo "[*] Opening live response in ${d}editor_bin... Save & exit to send modified response to browser!"
                "${d}editor_bin" "${d}tmpfile"
                qs="raw=true"
                [ -n "${d}id" ] && qs="${d}qs&id=${d}id"
                [ -n "${d}status_override" ] && qs="${d}qs&status=${d}status_override"
                curl -s -X POST "${d}BASE/intercept/forward?${d}qs" --data-binary "@${d}tmpfile"
                rm -f "${d}tmpfile"
                echo ""
                ;;
            replace)
                match_str="${d}1"
                repl_str="${d}2"
                id="${d}3"
                if [ -z "${d}match_str" ]; then
                    echo "Usage: tbrowser intercept replace <match_text> <replace_text> [id]"
                    exit 1
                fi
                match_esc=${d}(json_esc "${d}match_str")
                repl_esc=${d}(json_esc "${d}repl_str")
                curl -s -X POST "${d}BASE/intercept/forward?id=${d}id" -H "Content-Type: application/json" -d "{\"match\":\"${d}match_esc\",\"replace\":\"${d}repl_esc\"}"
                echo ""
                ;;
            modify|send)
                id="${d}1"
                body_str="${d}2"
                status_code="${d}3"
                if [ -z "${d}body_str" ]; then
                    body_str="${d}id"
                    id=""
                fi
                qs="raw=true"
                [ -n "${d}id" ] && qs="${d}qs&id=${d}id"
                [ -n "${d}status_code" ] && qs="${d}qs&status=${d}status_code"
                printf '%s' "${d}body_str" | curl -s -X POST "${d}BASE/intercept/forward?${d}qs" --data-binary @-
                echo ""
                ;;
            forward|fwd|next)
                id="${d}1"
                if [ "${d}id" = "all" ]; then
                    curl -s -X POST "${d}BASE/intercept/forward?all=true"
                else
                    curl -s -X POST "${d}BASE/intercept/forward?id=${d}id"
                fi
                echo ""
                ;;
            drop|block)
                id="${d}1"
                curl -s -X POST "${d}BASE/intercept/drop?id=${d}id"
                echo ""
                ;;
            *)
                echo "Usage: tbrowser intercept <on|off|status|scope|list|show|edit|replace|modify|forward|drop>"
                ;;
        esac
        ;;
    rewrite|rule|rules)
        ensure_server
        sub="${d}1"
        shift 2>/dev/null || true
        case "${d}sub" in
            add|replace)
                pat="${d}1"
                match_str="${d}2"
                repl_str="${d}3"
                code="${d}4"
                if [ -z "${d}pat" ] || [ -z "${d}match_str" ]; then
                    echo "Usage: tbrowser rewrite add <url_pattern> <match_text> <replace_text> [status_code]"
                    exit 1
                fi
                p_esc=${d}(json_esc "${d}pat")
                m_esc=${d}(json_esc "${d}match_str")
                r_esc=${d}(json_esc "${d}repl_str")
                extra=""
                [ -n "${d}code" ] && extra=",\"overrideStatusCode\":${d}code"
                curl -s -X POST "${d}BASE/intercept/rules/add" -H "Content-Type: application/json" -d "{\"urlPattern\":\"${d}p_esc\",\"matchText\":\"${d}m_esc\",\"replaceText\":\"${d}r_esc\"${d}extra}"
                echo ""
                ;;
            body)
                pat="${d}1"
                body_str="${d}2"
                code="${d}{3:-200}"
                if [ -z "${d}pat" ] || [ -z "${d}body_str" ]; then
                    echo "Usage: tbrowser rewrite body <url_pattern> <new_body> [status_code]"
                    exit 1
                fi
                p_esc=${d}(json_esc "${d}pat")
                b_esc=${d}(json_esc "${d}body_str")
                curl -s -X POST "${d}BASE/intercept/rules/add" -H "Content-Type: application/json" -d "{\"urlPattern\":\"${d}p_esc\",\"overrideBody\":\"${d}b_esc\",\"overrideStatusCode\":${d}code}"
                echo ""
                ;;
            header)
                pat="${d}1"
                hname="${d}2"
                hval="${d}3"
                if [ -z "${d}pat" ] || [ -z "${d}hname" ]; then
                    echo "Usage: tbrowser rewrite header <url_pattern> <HeaderName> <HeaderValue>"
                    exit 1
                fi
                p_esc=${d}(json_esc "${d}pat")
                hn_esc=${d}(json_esc "${d}hname")
                hv_esc=${d}(json_esc "${d}hval")
                curl -s -X POST "${d}BASE/intercept/rules/add" -H "Content-Type: application/json" -d "{\"urlPattern\":\"${d}p_esc\",\"headerName\":\"${d}hn_esc\",\"headerValue\":\"${d}hv_esc\"}"
                echo ""
                ;;
            list|ls|"")
                curl -s "${d}BASE/intercept/rules?format=text"
                echo ""
                ;;
            del|delete|rm)
                id="${d}1"
                if [ "${d}id" = "all" ]; then
                    curl -s -X POST "${d}BASE/intercept/rules/delete?all=true"
                else
                    curl -s -X POST "${d}BASE/intercept/rules/delete?id=${d}id"
                fi
                echo ""
                ;;
            *)
                echo "Usage: tbrowser rewrite <add|body|header|list|del>"
                ;;
        esac
        ;;
    traffic|history)
        ensure_server
        sub="${d}1"
        shift 2>/dev/null || true
        case "${d}sub" in
            on)
                curl -s -X POST "${d}BASE/traffic/capture?enabled=true"
                echo ""
                ;;
            off)
                curl -s -X POST "${d}BASE/traffic/capture?enabled=false"
                echo ""
                ;;
            show|view)
                id="${d}1"
                curl -s -G "${d}BASE/traffic/show" --data-urlencode "id=${d}id" --data-urlencode "format=text"
                echo ""
                ;;
            clear)
                curl -s -X POST "${d}BASE/traffic/clear"
                echo ""
                ;;
            list|ls|"")
                q="${d}1"
                curl -s -G "${d}BASE/traffic" --data-urlencode "format=text" --data-urlencode "q=${d}q"
                echo ""
                ;;
            *)
                curl -s -G "${d}BASE/traffic" --data-urlencode "format=text" --data-urlencode "q=${d}sub"
                echo ""
                ;;
        esac
        ;;
    repeat|repeater)
        ensure_server
        rmethod="${d}1"
        rurl="${d}2"
        rbody="${d}3"
        if [ -z "${d}rmethod" ] || [ -z "${d}rurl" ]; then
            echo "Usage: tbrowser repeat <GET|POST|PUT|DELETE> <url> [json_body]"
            exit 1
        fi
        m_esc=${d}(json_esc "${d}rmethod")
        u_esc=${d}(json_esc "${d}rurl")
        if [ -n "${d}rbody" ]; then
            b_esc=${d}(json_esc "${d}rbody")
            curl -s -X POST "${d}BASE/repeater?format=text" -H "Content-Type: application/json" -d "{\"method\":\"${d}m_esc\",\"url\":\"${d}u_esc\",\"body\":\"${d}b_esc\"}"
        else
            curl -s -X POST "${d}BASE/repeater?format=text" -H "Content-Type: application/json" -d "{\"method\":\"${d}m_esc\",\"url\":\"${d}u_esc\"}"
        fi
        echo ""
        ;;
    explore|browse|vfs)
        ensure_server
        hl_mode="false"
        target_url=""
        for arg in "${d}@"; do
            case "${d}arg" in
                --headless|-H) hl_mode="true" ;;
                *) [ -z "${d}target_url" ] && target_url="${d}arg" ;;
            esac
        done

        vfs_ep() {
            if [ "${d}hl_mode" = "true" ]; then
                echo "${d}BASE/headless/fs/${d}1"
            else
                echo "${d}BASE/fs/${d}1"
            fi
        }

        mode_lbl="auto"
        [ "${d}hl_mode" = "true" ] && mode_lbl="headless"
        load_tmp="${d}{TMPDIR:-/tmp}/tbrowser_load_${d}${d}.txt"
        if [ -n "${d}target_url" ]; then
            echo "[*] Loading live site filesystem (${d}mode_lbl) for: ${d}target_url..."
            lcode=${d}(curl -s -G -w "%{http_code}" "${d}(vfs_ep load)" --data-urlencode "url=${d}target_url" -o "${d}load_tmp")
        else
            echo "[*] Loading live site filesystem (${d}mode_lbl) for active page..."
            lcode=${d}(curl -s -G -w "%{http_code}" "${d}(vfs_ep load)" -o "${d}load_tmp")
        fi

        if [ "${d}lcode" != "200" ]; then
            echo "[!] Failed to load site filesystem (HTTP ${d}lcode)."
            cat "${d}load_tmp" 2>/dev/null
            rm -f "${d}load_tmp"
            exit 1
        fi
        cat "${d}load_tmp"
        rm -f "${d}load_tmp"

        stat_root=${d}(curl -s -G "${d}(vfs_ep stat)" --data-urlencode "path=/" --data-urlencode "format=json")
        site_host=${d}(echo "${d}stat_root" | sed -n 's/.*"host"[[:space:]]*:[[:space:]]*"\([^"]*\)".*/\1/p' | head -n 1)
        [ -z "${d}site_host" ] && site_host="site"

        echo ""
        echo "Interactive Live Explorer v${d}CLI_VERSION (Bina save kiye real folders & files dekho)"
        echo "Quick Tip: Type 'cd 1', 'cat 2', 'head 2 40', 'grep token 2', 'info 1', 'save 1', '..' or 'help'"
        cwd="/"
        while true; do
            printf "\033[1;36mvfs:%s:%s>\033[0m " "${d}site_host" "${d}cwd"
            IFS= read -r line || break
            [ -z "${d}line" ] && continue
            set -f
            set -- ${d}line
            set +f
            ecmd="${d}1"
            shift 2>/dev/null || true
            case "${d}ecmd" in
                exit|quit|q)
                    echo "[*] Exited live site explorer."
                    break
                    ;;
                clear|cls)
                    clear 2>/dev/null || printf '\033[2J\033[H'
                    ;;
                pwd)
                    echo "${d}site_host:${d}cwd"
                    ;;
                ..)
                    stat_up=${d}(curl -s -G "${d}(vfs_ep stat)" --data-urlencode "cwd=${d}cwd" --data-urlencode "path=.." --data-urlencode "format=json")
                    new_path=${d}(echo "${d}stat_up" | sed -n 's/.*"path"[[:space:]]*:[[:space:]]*"\([^"]*\)".*/\1/p' | head -n 1)
                    [ -n "${d}new_path" ] && cwd="${d}new_path"
                    curl -s -G "${d}(vfs_ep ls)" --data-urlencode "cwd=${d}cwd" --data-urlencode "path=."
                    ;;
                ls|ll|dir)
                    p="${d}{1:-.}"
                    curl -s -G "${d}(vfs_ep ls)" --data-urlencode "cwd=${d}cwd" --data-urlencode "path=${d}p"
                    ;;
                cd)
                    dest="${d}{1:-/}"
                    stat_resp=${d}(curl -s -G "${d}(vfs_ep stat)" --data-urlencode "cwd=${d}cwd" --data-urlencode "path=${d}dest" --data-urlencode "format=json")
                    if echo "${d}stat_resp" | grep -Eq '"exists"[[:space:]]*:[[:space:]]*true' && echo "${d}stat_resp" | grep -Eq '"isDirectory"[[:space:]]*:[[:space:]]*true'; then
                        new_path=${d}(echo "${d}stat_resp" | sed -n 's/.*"path"[[:space:]]*:[[:space:]]*"\([^"]*\)".*/\1/p' | head -n 1)
                        [ -n "${d}new_path" ] && cwd="${d}new_path"
                        curl -s -G "${d}(vfs_ep ls)" --data-urlencode "cwd=${d}cwd" --data-urlencode "path=."
                    elif echo "${d}stat_resp" | grep -Eq '"exists"[[:space:]]*:[[:space:]]*true'; then
                        echo "[!] '${d}dest' is a file (not a folder). Use: cat ${d}dest"
                    else
                        echo "[!] Folder not found: ${d}dest"
                    fi
                    ;;
                info|stat)
                    p="${d}{1:-.}"
                    curl -s -G "${d}(vfs_ep stat)" --data-urlencode "cwd=${d}cwd" --data-urlencode "path=${d}p"
                    ;;
                url)
                    p="${d}{1:-.}"
                    stat_u=${d}(curl -s -G "${d}(vfs_ep stat)" --data-urlencode "cwd=${d}cwd" --data-urlencode "path=${d}p" --data-urlencode "format=json")
                    echo "${d}stat_u" | sed -n 's/.*"url"[[:space:]]*:[[:space:]]*"\([^"]*\)".*/\1/p' | head -n 1
                    ;;
                cat|view|read)
                    f="${d}1"
                    hl="${d}2"
                    if [ -z "${d}f" ]; then
                        echo "Usage: cat <file|#> [head_lines]"
                    elif [ -n "${d}hl" ]; then
                        curl -s -G "${d}(vfs_ep cat)" --data-urlencode "cwd=${d}cwd" --data-urlencode "path=${d}f" --data-urlencode "head=${d}hl"
                    else
                        curl -s -G "${d}(vfs_ep cat)" --data-urlencode "cwd=${d}cwd" --data-urlencode "path=${d}f"
                    fi
                    ;;
                head)
                    f="${d}1"
                    hl="${d}{2:-40}"
                    if [ -z "${d}f" ]; then
                        echo "Usage: head <file|#> [lines]"
                    else
                        curl -s -G "${d}(vfs_ep cat)" --data-urlencode "cwd=${d}cwd" --data-urlencode "path=${d}f" --data-urlencode "head=${d}hl"
                    fi
                    ;;
                raw)
                    f="${d}1"
                    if [ -z "${d}f" ]; then
                        echo "Usage: raw <file|#>"
                    else
                        curl -s -G "${d}(vfs_ep raw)" --data-urlencode "cwd=${d}cwd" --data-urlencode "path=${d}f"
                        echo ""
                    fi
                    ;;
                grep)
                    pat="${d}1"
                    f="${d}{2:-/index.html}"
                    if [ -z "${d}pat" ]; then
                        echo "Usage: grep <pattern> [file|#]"
                    else
                        curl -s -G "${d}(vfs_ep grep)" --data-urlencode "cwd=${d}cwd" --data-urlencode "q=${d}pat" --data-urlencode "path=${d}f"
                    fi
                    ;;
                tree)
                    p="${d}{1:-.}"
                    curl -s -G "${d}(vfs_ep tree)" --data-urlencode "cwd=${d}cwd" --data-urlencode "path=${d}p"
                    ;;
                find|search)
                    q="${d}1"
                    curl -s -G "${d}(vfs_ep find)" --data-urlencode "q=${d}q"
                    ;;
                headless)
                    hval="${d}1"
                    if [ "${d}hval" = "on" ] || [ "${d}hval" = "true" ]; then
                        hl_mode="true"
                    elif [ "${d}hval" = "off" ] || [ "${d}hval" = "false" ]; then
                        hl_mode="false"
                    fi
                    echo "[i] Explorer headless mode: ${d}hl_mode"
                    ;;
                open|reload|load)
                    u="${d}1"
                    if [ -n "${d}u" ]; then
                        curl -s -G "${d}(vfs_ep load)" --data-urlencode "url=${d}u"
                    else
                        curl -s -G "${d}(vfs_ep load)"
                    fi
                    stat_root=${d}(curl -s -G "${d}(vfs_ep stat)" --data-urlencode "path=/" --data-urlencode "format=json")
                    site_host=${d}(echo "${d}stat_root" | sed -n 's/.*"host"[[:space:]]*:[[:space:]]*"\([^"]*\)".*/\1/p' | head -n 1)
                    [ -z "${d}site_host" ] && site_host="site"
                    cwd="/"
                    ;;
                save-all)
                    sdest="${d}{1:-./${d}{site_host}_files}"
                    tmpz="${d}{TMPDIR:-/tmp}/tbrowser_vfs_${d}${d}.zip"
                    echo "[*] Downloading ALL real folders & files for ${d}site_host into ${d}sdest..."
                    code=${d}(curl -s -G -w "%{http_code}" "${d}(vfs_ep download)" --data-urlencode "path=/" -o "${d}tmpz")
                    if [ "${d}code" = "200" ] && [ -s "${d}tmpz" ]; then
                        mkdir -p "${d}sdest"
                        if command -v unzip >/dev/null 2>&1; then
                            unzip -o -q "${d}tmpz" -d "${d}sdest" && rm -f "${d}tmpz"
                            echo "[✓] Saved ${d}(find "${d}sdest" -type f 2>/dev/null | wc -l) real files & folders to: ${d}sdest"
                        elif command -v python3 >/dev/null 2>&1; then
                            python3 -m zipfile -e "${d}tmpz" "${d}sdest" && rm -f "${d}tmpz"
                            echo "[✓] Saved ${d}(find "${d}sdest" -type f 2>/dev/null | wc -l) real files & folders to: ${d}sdest"
                        else
                            mv "${d}tmpz" "${d}{sdest}.zip"
                            echo "[✓] Saved archive to: ${d}{sdest}.zip (install unzip: pkg install unzip)"
                        fi
                    else
                        echo "[!] Save failed (HTTP ${d}code)"
                        rm -f "${d}tmpz"
                    fi
                    ;;
                save|dl|download)
                    sp="${d}{1:-.}"
                    sdest="${d}2"
                    chk=${d}(curl -s -G "${d}(vfs_ep stat)" --data-urlencode "cwd=${d}cwd" --data-urlencode "path=${d}sp" --data-urlencode "format=json")
                    resolved_p=${d}(echo "${d}chk" | sed -n 's/.*"path"[[:space:]]*:[[:space:]]*"\([^"]*\)".*/\1/p' | head -n 1)
                    [ -z "${d}resolved_p" ] && resolved_p="${d}sp"
                    if [ -z "${d}sdest" ]; then
                        slug=${d}(printf '%s' "${d}resolved_p" | sed 's|^/||; s|[^a-zA-Z0-9._-]|_|g')
                        sdest="./saved_${d}{slug:-${d}site_host}"
                    fi
                    if echo "${d}chk" | grep -Eq '"exists"[[:space:]]*:[[:space:]]*true' && echo "${d}chk" | grep -Eq '"isDirectory"[[:space:]]*:[[:space:]]*false'; then
                        fname=${d}(basename "${d}resolved_p")
                        outf="${d}sdest"
                        [ -d "${d}outf" ] && outf="${d}outf/${d}fname"
                        mkdir -p "${d}(dirname "${d}outf")" 2>/dev/null
                        code=${d}(curl -s -G -w "%{http_code}" "${d}(vfs_ep raw)" --data-urlencode "cwd=${d}cwd" --data-urlencode "path=${d}sp" -o "${d}outf")
                        if [ "${d}code" = "200" ]; then
                            echo "[✓] Saved real file -> ${d}outf (${d}(wc -c < "${d}outf" 2>/dev/null || echo 0) bytes)"
                        else
                            echo "[!] Save failed (HTTP ${d}code)"
                            rm -f "${d}outf"
                        fi
                    else
                        tmpz="${d}{TMPDIR:-/tmp}/tbrowser_vfs_${d}${d}.zip"
                        echo "[*] Downloading real files from ${d}resolved_p into ${d}sdest..."
                        code=${d}(curl -s -G -w "%{http_code}" "${d}(vfs_ep download)" --data-urlencode "cwd=${d}cwd" --data-urlencode "path=${d}sp" -o "${d}tmpz")
                        if [ "${d}code" = "200" ] && [ -s "${d}tmpz" ]; then
                            mkdir -p "${d}sdest"
                            if command -v unzip >/dev/null 2>&1; then
                                unzip -o -q "${d}tmpz" -d "${d}sdest" && rm -f "${d}tmpz"
                                echo "[✓] Saved ${d}(find "${d}sdest" -type f 2>/dev/null | wc -l) real files & folders to: ${d}sdest"
                            elif command -v python3 >/dev/null 2>&1; then
                                python3 -m zipfile -e "${d}tmpz" "${d}sdest" && rm -f "${d}tmpz"
                                echo "[✓] Saved ${d}(find "${d}sdest" -type f 2>/dev/null | wc -l) real files & folders to: ${d}sdest"
                            else
                                mv "${d}tmpz" "${d}{sdest}.zip"
                                echo "[✓] Saved archive to: ${d}{sdest}.zip (install unzip: pkg install unzip)"
                            fi
                        else
                            echo "[!] Failed to download folder (HTTP ${d}code)"
                            rm -f "${d}tmpz"
                        fi
                    fi
                    ;;
                help|\?)
                    echo "  ls [dir|#]            List numbered folders & files"
                    echo "  cd <dir|#>            Enter folder by name or index number (auto-lists!)"
                    echo "  ..                    Go up one folder"
                    echo "  pwd                   Print current host & virtual path"
                    echo "  cat <file|#> [lines]  Read real live file content without saving"
                    echo "  head <file|#> [n]     Read first N lines of live file (default 40)"
                    echo "  raw <file|#>          Print raw live file bytes"
                    echo "  grep <pat> [file|#]   Search inside a live file without saving"
                    echo "  info <path|#>         Show file/folder metadata & live URL"
                    echo "  url <path|#>          Print direct source URL"
                    echo "  tree [dir|#]          Print folder tree"
                    echo "  find <query>          Search files & folders across site & CDN"
                    echo "  save [path|#] [dest]  Save real file or folder to Termux storage"
                    echo "  save-all [dest]       Save entire site's real folders & files"
                    echo "  open <url>            Load a different URL into explorer"
                    echo "  reload                Rescan current page"
                    echo "  headless [on|off]     Toggle background headless engine"
                    echo "  clear                 Clear terminal screen"
                    echo "  exit                  Leave explorer"
                    ;;
                *)
                    echo "[!] Unknown command '${d}ecmd'. Type 'help' for commands."
                    ;;
            esac
        done
        ;;
    fs)
        ensure_server
        fs_prefix="${d}BASE/fs"
        if [ "${d}1" = "--headless" ] || [ "${d}1" = "-H" ]; then
            fs_prefix="${d}BASE/headless/fs"
            shift 2>/dev/null || true
        fi
        sub="${d}1"
        shift 2>/dev/null || true
        case "${d}sub" in
            load|scan|open)
                u="${d}1"
                if [ -n "${d}u" ]; then
                    curl -s -G "${d}fs_prefix/load" --data-urlencode "url=${d}u"
                else
                    curl -s -G "${d}fs_prefix/load"
                fi
                echo ""
                ;;
            ls|dir|"")
                p="${d}{1:-/}"
                u="${d}2"
                if [ -n "${d}u" ]; then
                    curl -s -G "${d}fs_prefix/ls" --data-urlencode "path=${d}p" --data-urlencode "url=${d}u"
                else
                    curl -s -G "${d}fs_prefix/ls" --data-urlencode "path=${d}p"
                fi
                echo ""
                ;;
            stat|info)
                p="${d}{1:-/}"
                curl -s -G "${d}fs_prefix/stat" --data-urlencode "path=${d}p"
                echo ""
                ;;
            cat|view|read)
                p="${d}1"
                hl="${d}2"
                if [ -z "${d}p" ]; then
                    echo "Usage: tbrowser fs cat <virtual_path|#> [head_lines]"
                    exit 1
                fi
                if [ -n "${d}hl" ]; then
                    curl -s -G "${d}fs_prefix/cat" --data-urlencode "path=${d}p" --data-urlencode "head=${d}hl"
                else
                    curl -s -G "${d}fs_prefix/cat" --data-urlencode "path=${d}p"
                fi
                echo ""
                ;;
            head)
                p="${d}1"
                hl="${d}{2:-40}"
                if [ -z "${d}p" ]; then
                    echo "Usage: tbrowser fs head <virtual_path|#> [lines]"
                    exit 1
                fi
                curl -s -G "${d}fs_prefix/cat" --data-urlencode "path=${d}p" --data-urlencode "head=${d}hl"
                echo ""
                ;;
            grep)
                pat="${d}1"
                p="${d}{2:-/index.html}"
                if [ -z "${d}pat" ]; then
                    echo "Usage: tbrowser fs grep <pattern> [virtual_path|#]"
                    exit 1
                fi
                curl -s -G "${d}fs_prefix/grep" --data-urlencode "q=${d}pat" --data-urlencode "path=${d}p"
                echo ""
                ;;
            raw)
                p="${d}1"
                if [ -z "${d}p" ]; then
                    echo "Usage: tbrowser fs raw <virtual_path|#>"
                    exit 1
                fi
                curl -s -G "${d}fs_prefix/raw" --data-urlencode "path=${d}p"
                ;;
            tree)
                p="${d}{1:-/}"
                curl -s -G "${d}fs_prefix/tree" --data-urlencode "path=${d}p"
                echo ""
                ;;
            find|search)
                q="${d}1"
                curl -s -G "${d}fs_prefix/find" --data-urlencode "q=${d}q"
                echo ""
                ;;
            save|dl|download)
                if [ "${d}fs_prefix" = "${d}BASE/headless/fs" ]; then
                    bash "${d}0" save --headless "${d}@"
                else
                    bash "${d}0" save "${d}@"
                fi
                ;;
            *)
                echo "Usage: tbrowser fs [--headless] <load|ls|stat|cat|head|grep|raw|tree|find|save> [args]"
                ;;
        esac
        ;;
    save|dl|download)
        ensure_server
        fs_prefix="${d}BASE/fs"
        if [ "${d}1" = "--headless" ] || [ "${d}1" = "-H" ]; then
            fs_prefix="${d}BASE/headless/fs"
            shift 2>/dev/null || true
        fi
        arg1="${d}1"
        dest="${d}2"
        vpath="/"
        target_url=""
        case "${d}arg1" in
            http://*|https://*)
                target_url="${d}arg1"
                vpath="/"
                ;;
            "")
                vpath="/"
                ;;
            /*|[0-9]*)
                vpath="${d}arg1"
                ;;
            *)
                vpath="/${d}arg1"
                ;;
        esac

        if [ -n "${d}target_url" ]; then
            echo "[*] Scanning real site files for: ${d}target_url..."
            curl -s -G "${d}fs_prefix/load" --data-urlencode "url=${d}target_url" >/dev/null
        fi

        chk=${d}(curl -s -G "${d}fs_prefix/stat" --data-urlencode "path=${d}vpath" --data-urlencode "format=json")
        resolved_p=${d}(echo "${d}chk" | sed -n 's/.*"path"[[:space:]]*:[[:space:]]*"\([^"]*\)".*/\1/p' | head -n 1)
        [ -n "${d}resolved_p" ] && vpath="${d}resolved_p"
        if echo "${d}chk" | grep -Eq '"exists"[[:space:]]*:[[:space:]]*true' && echo "${d}chk" | grep -Eq '"isDirectory"[[:space:]]*:[[:space:]]*false'; then
            fname=${d}(basename "${d}vpath")
            outf="${d}{dest:-./${d}fname}"
            [ -d "${d}outf" ] && outf="${d}outf/${d}fname"
            mkdir -p "${d}(dirname "${d}outf")" 2>/dev/null
            echo "[*] Saving real file ${d}vpath -> ${d}outf..."
            code=${d}(curl -s -G -w "%{http_code}" "${d}fs_prefix/raw" --data-urlencode "path=${d}vpath" -o "${d}outf")
            if [ "${d}code" = "200" ]; then
                sz=${d}(wc -c < "${d}outf" 2>/dev/null || echo 0)
                echo "[✓] Saved real file: ${d}outf (${d}sz bytes)"
            else
                echo "[!] Failed to save file (HTTP ${d}code)"
                cat "${d}outf" 2>/dev/null
                rm -f "${d}outf"
            fi
        else
            if [ -z "${d}dest" ]; then
                host_slug=${d}(echo "${d}chk" | sed -n 's/.*"host"[[:space:]]*:[[:space:]]*"\([^"]*\)".*/\1/p' | head -n 1 | sed 's|[^a-zA-Z0-9._-]|_|g')
                [ -z "${d}host_slug" ] && host_slug="site"
                path_slug=${d}(printf '%s' "${d}vpath" | sed 's|^/||; s|[^a-zA-Z0-9._-]|_|g')
                if [ -n "${d}path_slug" ]; then
                    dest="./${d}{host_slug}_${d}{path_slug}"
                else
                    dest="./${d}{host_slug}_files"
                fi
            fi
            tmpz="${d}{TMPDIR:-/tmp}/tbrowser_save_${d}${d}.zip"
            echo "[*] Downloading real folders & files (${d}vpath) into ${d}dest..."
            code=${d}(curl -s -G -w "%{http_code}" "${d}fs_prefix/download" --data-urlencode "path=${d}vpath" -o "${d}tmpz")
            if [ "${d}code" = "200" ] && [ -s "${d}tmpz" ]; then
                mkdir -p "${d}dest"
                if command -v unzip >/dev/null 2>&1; then
                    unzip -o -q "${d}tmpz" -d "${d}dest" && rm -f "${d}tmpz"
                    fcount=${d}(find "${d}dest" -type f 2>/dev/null | wc -l)
                    echo "[✓] Saved ${d}fcount real files & folders into: ${d}dest"
                    echo "[i] Browse in Termux: ls -la ${d}dest"
                elif command -v python3 >/dev/null 2>&1; then
                    python3 -m zipfile -e "${d}tmpz" "${d}dest" && rm -f "${d}tmpz"
                    fcount=${d}(find "${d}dest" -type f 2>/dev/null | wc -l)
                    echo "[✓] Saved ${d}fcount real files & folders into: ${d}dest"
                    echo "[i] Browse in Termux: ls -la ${d}dest"
                else
                    mv "${d}tmpz" "${d}{dest}.zip"
                    echo "[✓] Saved real files archive to: ${d}{dest}.zip"
                    echo "[i] Tip: run 'pkg install unzip' so tbrowser save unpacks directly into folders."
                fi
            else
                echo "[!] Failed to download files (HTTP ${d}code)"
                cat "${d}tmpz" 2>/dev/null
                rm -f "${d}tmpz"
            fi
        fi
        echo ""
        ;;
    zip|mirror|clone|download-zip)
        ensure_server
        url="${d}1"
        outfile="${d}2"
        ext_flag="${d}3"
        include_ext="false"
        if [ "${d}url" = "--external" ]; then
            include_ext="true"; url=""; outfile=""
        elif [ "${d}outfile" = "--external" ]; then
            include_ext="true"; outfile=""
        elif [ "${d}ext_flag" = "--external" ]; then
            include_ext="true"
        fi
        if [ -z "${d}outfile" ]; then
            slug=${d}(printf '%s' "${d}{url:-active_site}" | sed 's|https\?://||; s|[^a-zA-Z0-9._-]|_|g' | cut -c1-40)
            outfile="${d}{slug}_source.zip"
        fi
        echo "[*] Archiving full website source code + assets to ${d}outfile..."
        if [ -n "${d}url" ]; then
            http_code=${d}(curl -s -G -w "%{http_code}" "${d}BASE/export/zip" --data-urlencode "external=${d}include_ext" --data-urlencode "url=${d}url" -o "${d}outfile")
        else
            http_code=${d}(curl -s -G -w "%{http_code}" "${d}BASE/export/zip" --data-urlencode "external=${d}include_ext" -o "${d}outfile")
        fi
        if [ "${d}http_code" = "200" ] && [ -s "${d}outfile" ]; then
            sz=${d}(wc -c < "${d}outfile" 2>/dev/null || echo 0)
            echo "[✓] Saved full site source ZIP: ${d}outfile (${d}sz bytes)"
            command -v unzip >/dev/null 2>&1 && echo "[i] Preview contents: unzip -l ${d}outfile"
        else
            echo "[!] Failed to export ZIP (HTTP ${d}http_code)"
            cat "${d}outfile" 2>/dev/null
            rm -f "${d}outfile"
        fi
        echo ""
        ;;
    audit|headers|ssl|tls|tech|storage|jwt|endpoints)
        ensure_server
        arg1="${d}1"
        arg2="${d}2"
        fmt="${d}{TB_OUT_FMT:-text}"
        tgt=""
        if [ "${d}arg1" = "--json" ]; then
            fmt="json"
        elif [ -n "${d}arg1" ]; then
            tgt="${d}arg1"
            [ "${d}arg2" = "--json" ] && fmt="json"
        fi
        if [ -n "${d}tgt" ]; then
            curl -s -G "${d}BASE/${d}cmd" --data-urlencode "format=${d}fmt" --data-urlencode "url=${d}tgt"
        else
            curl -s -G "${d}BASE/${d}cmd" --data-urlencode "format=${d}fmt"
        fi
        echo ""
        ;;
${TermuxCliUltraCommands.generateUltraCaseBlock()}${TermuxCliAgentCommands.generateAgentCaseBlock()}${TermuxCliRootAgent.generateRootAgentCaseBlock()}    *)
        echo "[!] Unknown command: '${d}cmd'. Run 'tbrowser commands' or 'tbrowser update'."
        usage
        exit 1
        ;;
esac
"""
    }

    fun generateTestScript(port: Int): String {
        val d = "$"
        return """#!/usr/bin/env bash
# ==============================================================================
# Termux Browser v$CLI_VERSION - Automated Ultra-Pro Diagnostics & Test Suite
# ==============================================================================

PORT=${d}{TBROWSER_PORT:-$port}
HOST="${d}{TBROWSER_HOST:-127.0.0.1}"
BASE="http://${d}HOST:${d}PORT"

GREEN='\033[0;32m'
RED='\033[0;31m'
YELLOW='\033[1;33m'
CYAN='\033[0;36m'
NC='\033[0m'

echo -e "${d}{CYAN}======================================================${d}{NC}"
echo -e "${d}{CYAN}   🚀 Running Termux Browser v$CLI_VERSION Ultra-Pro Tests${d}{NC}"
echo -e "${d}{CYAN}   Connected: ${d}{BASE}${d}{NC}"
echo -e "${d}{CYAN}======================================================${d}{NC}"
echo ""

PASSED=0
FAILED=0

run_test() {
    local name="${d}1"
    local cmd="${d}2"
    echo -e "${d}{YELLOW}▶ Testing: ${d}{name}...${d}{NC}"
    local out
    out=${d}(eval "${d}cmd")
    if [ ${d}? -eq 0 ] && [ -n "${d}out" ]; then
        echo -e "${d}{GREEN}  ✔ PASS:${d}{NC} ${d}{out:0:75}"
        PASSED=${d}((PASSED + 1))
    else
        echo -e "${d}{RED}  ✘ FAIL${d}{NC}"
        FAILED=${d}((FAILED + 1))
    fi
}

run_test "1. Server Health (/status)" "curl -s ${d}{BASE}/status | grep '\"cliVersion\"'"
run_test "2. Version Endpoint (/version)" "curl -s ${d}{BASE}/version | grep '\"cliVersion\"'"
run_test "3. System Doctor (/doctor)" "curl -s ${d}{BASE}/doctor | grep 'Diagnostics'"
run_test "4. Open Website (example.com)" "curl -s -X POST ${d}{BASE}/open -H 'Content-Type: application/json' -d '{\"url\":\"https://example.com\"}' | grep '\"status\":\"ok\"'"
run_test "5. JavaScript Eval (/eval)" "curl -s -X POST ${d}{BASE}/eval -H 'Content-Type: text/plain' --data-binary 'document.title'"
run_test "6. Async Promise Eval (/eval/async)" "curl -s -X POST ${d}{BASE}/eval/async -H 'Content-Type: text/plain' --data-binary 'await Promise.resolve(42)' | grep '42'"
run_test "7. Page Text (/text)" "curl -s ${d}{BASE}/text | head -c 80"
run_test "8. Page Source (/source)" "curl -s ${d}{BASE}/source | head -c 80"
run_test "9. DOM Summary (/dom)" "curl -s ${d}{BASE}/dom | grep '\"status\"'"
run_test "10. Extract Links (/extract/links)" "curl -s '${d}{BASE}/extract/links?format=json' | grep '\"links\"'"
run_test "11. Extract Meta (/extract/meta)" "curl -s '${d}{BASE}/extract/meta?format=json' | grep '\"metas\"'"
run_test "12. Extract Forms (/extract/forms)" "curl -s '${d}{BASE}/extract/forms?format=json' | grep '\"forms\"'"
run_test "13. Performance Metrics (/extract/perf)" "curl -s '${d}{BASE}/extract/perf?format=json' | grep '\"domNodes\"'"
run_test "14. Console Hook (/console/on)" "curl -s ${d}{BASE}/console/on | grep '\"hooked\"'"
run_test "15. DOM Watch Hook (/domwatch/on)" "curl -s ${d}{BASE}/domwatch/on | grep '\"active\"'"
run_test "16. WebSocket Watch (/wswatch/on)" "curl -s ${d}{BASE}/wswatch/on | grep '\"hooked\"'"
run_test "17. Session Save (/session/save)" "curl -s '${d}{BASE}/session/save?name=test_prof' | grep '\"status\"'"
run_test "18. Session List (/session/list)" "curl -s '${d}{BASE}/session/list?format=json' | grep 'test_prof'"
run_test "19. Session Delete (/session/delete)" "curl -s '${d}{BASE}/session/delete?name=test_prof' | grep '\"deleted\":true'"
run_test "20. Virtual FS Load (/fs/load)" "curl -s ${d}{BASE}/fs/load | grep 'Live Site Filesystem'"
run_test "21. Virtual FS Stat (/fs/stat)" "curl -s '${d}{BASE}/fs/stat?path=/&format=json' | grep '\"isDirectory\":true'"
run_test "22. Virtual FS Cat (/fs/cat)" "curl -s '${d}{BASE}/fs/cat?path=/index.html&head=5' | grep 'File'"
run_test "23. Codec Base64 (/util/codec)" "curl -s '${d}{BASE}/util/codec?mode=b64&data=hello' | grep 'aGVsbG8='"
run_test "24. Codec SHA256 (/util/codec)" "curl -s '${d}{BASE}/util/codec?mode=sha256&data=hello' | grep '2cf24dba'"
run_test "25. DNS Lookup (/net/dns)" "curl -s '${d}{BASE}/net/dns?host=example.com&format=json' | grep '\"host\"'"
run_test "26. Headless Status (/headless/status)" "curl -s ${d}{BASE}/headless/status | grep '\"mode\"'"
run_test "27. Headless FastMode (/headless/fastmode)" "curl -s -X POST ${d}{BASE}/headless/fastmode -H 'Content-Type: application/json' -d '{\"enabled\":false}' | grep '\"fastMode\"'"
run_test "28. Intercept Status (/intercept/status)" "curl -s ${d}{BASE}/intercept/status | grep '\"interceptEnabled\"'"
run_test "29. Traffic List (/traffic)" "curl -s ${d}{BASE}/traffic | grep '\"status\"'"
run_test "30. BugHunt Cheatsheet (/bughunt.json)" "curl -s ${d}{BASE}/bughunt.json | grep '\"commands\"'"

echo ""
echo -e "${d}{CYAN}======================================================${d}{NC}"
echo -e "Tests Finished! ${d}{GREEN}Passed: ${d}{PASSED}${d}{NC} | ${d}{RED}Failed: ${d}{FAILED}${d}{NC}"
echo -e "${d}{CYAN}======================================================${d}{NC}"
"""
    }

    fun generateTermuxPythonScript(port: Int): String {
        return """#!/usr/bin/env python3
# ==============================================================================
# Termux Browser Python Automation SDK v$CLI_VERSION ULTRA PRO
# ==============================================================================

import requests

BASE_URL = "http://127.0.0.1:$port"

class HeadlessBrowser:
    def __init__(self, base_url):
        self.base = f"{base_url}/headless"

    def open(self, url, wait=True):
        return requests.post(f"{self.base}/open", json={"url": url, "wait": wait}).json()

    def eval(self, script):
        return requests.post(f"{self.base}/eval", data=script.encode("utf-8"), headers={"Content-Type": "text/plain"}).json().get("result")

    def async_eval(self, script, timeout=15000):
        return requests.post(f"{self.base}/eval/async", params={"timeout": timeout}, data=script.encode("utf-8"), headers={"Content-Type": "text/plain"}).json()

    def text(self):
        return requests.get(f"{self.base}/text").text

    def source(self):
        return requests.get(f"{self.base}/source").text

    def status(self):
        return requests.get(f"{self.base}/status").json()

    def fastmode(self, enabled=True):
        return requests.post(f"{self.base}/fastmode", json={"enabled": enabled}).json()

class TermuxBrowser:
    def __init__(self, base_url=BASE_URL):
        self.base = base_url
        self.headless = HeadlessBrowser(base_url)

    def open(self, url):
        return requests.post(f"{self.base}/open", json={"url": url}).json()

    def eval(self, script):
        return requests.post(f"{self.base}/eval", data=script.encode("utf-8"), headers={"Content-Type": "text/plain"}).json().get("result")

    def async_eval(self, script, timeout=15000):
        return requests.post(f"{self.base}/eval/async", params={"timeout": timeout}, data=script.encode("utf-8"), headers={"Content-Type": "text/plain"}).json()

    def browser_req(self, method, url, body=None, headers=None):
        payload = {"method": method, "url": url}
        if body is not None:
            payload["body"] = body
        if headers:
            payload["headers"] = headers
        return requests.post(f"{self.base}/browser-req", params={"format": "json"}, json=payload).json()

    def session_save(self, name):
        return requests.get(f"{self.base}/session/save", params={"name": name}).json()

    def session_load(self, name):
        return requests.get(f"{self.base}/session/load", params={"name": name}).json()

    def links(self, query=""):
        return requests.get(f"{self.base}/extract/links", params={"q": query, "format": "json"}).json()

    def forms(self):
        return requests.get(f"{self.base}/extract/forms", params={"format": "json"}).json()

    def meta(self):
        return requests.get(f"{self.base}/extract/meta", params={"format": "json"}).json()

    def tables(self, index=-1):
        return requests.get(f"{self.base}/extract/tables", params={"index": index, "format": "json"}).json()

    def perf(self):
        return requests.get(f"{self.base}/extract/perf", params={"format": "json"}).json()

    def wait(self, selector, timeout=10):
        return requests.get(f"{self.base}/wait", params={"selector": selector, "timeout": timeout}).json()

    def dns(self, host):
        return requests.get(f"{self.base}/net/dns", params={"host": host, "format": "json"}).json()

    def doctor(self):
        return requests.get(f"{self.base}/doctor", params={"format": "json"}).json()

    def status(self):
        return requests.get(f"{self.base}/status").json()

if __name__ == "__main__":
    b = TermuxBrowser()
    print(b.doctor())
"""
    }
}
