package com.example.server

/**
 * Standalone OpenCode-style Root & Phone AI Agent ULTRA (`tbrowser -r -a "<prompt>" --yes-all`).
 *
 * Ultra Features:
 * - 0% tbrowser server/CLI usage: never calls ensure_server, never hits :8765 (blocked in fetch_url too!).
 * - Exact ANSI colors: Bright White for AI thinking/output, Bright Green for normal commands,
 *   Bright Red for root commands (and escalated su/sudo/doas/magisk su inside run_shell).
 * - Mandatory interactive [y/N/q] confirmation before EVERY root command, even with --yes-all.
 * - Brick-protection guardrails block catastrophic commands unconditionally.
 * - 14 OpenCode tools: run_shell, run_root, read_file, write_file, edit_file (diff), multi_edit,
 *   list_dir, search_files, glob_files, fetch_url, undo_last_edit, todo_plan, git_ops, verify_project.
 * - Interactive REPL mode when launched with no prompt (`tbrowser -r` or `--repl`) with /commands
 *   (/plan, /diff, /pin, /unpin, /context, /export, /retry, /keys, /inspect, /undo, /model, /cd).
 * - Auto project context (AGENTS.md/CLAUDE.md/.opencode.md + git status), loop-guard,
 *   multi-Gemini API key auto-rotation + model fallback, token/latency metrics, chmod 600 /tmp history.
 */
object TermuxCliRootAgent {

    fun generateRootAgentUsageBlock(): String = """    echo ""
    echo "[22] Standalone OpenCode Root Agent ULTRA (0% tbrowser, Per-Command Root y/n!):"
    echo "  -r -a \"<prompt>\" [opts]           OpenCode-style shell/file/root AI agent (NO :8765 server!)"
    echo "  -r | --root-agent | -ra           No prompt -> interactive OpenCode REPL (/help /undo /model /cd)"
    echo "      Colors: White=AI thinking/output | Green=normal commands | Red=ROOT commands (y/n!)"
    echo "      Tools : run_shell, run_root, read_file, write_file, edit_file, multi_edit, list_dir,"
    echo "              search_files, glob_files, fetch_url, undo_last_edit, todo_plan, git_ops, verify_project"
    echo "      --yes-all | --allow-root      Auto-run non-root AND root commands (red display + brick-guard!)"
    echo "      --yes | -y                    Auto-run non-root only; ROOT still asks [y/N/q] EVERY time"
    echo "      --model <model_id>            Model override (default: gemini-4-hydrogen)"
    echo "      --session <name>              Separate /tmp memory workspace (default: default)"
    echo "      --cwd <dir>                   Working directory for OpenCode file/shell tools"
    echo "      --steps <n|unlimited>         Optional step cap (default: unlimited — runs until done!)"
    echo "      --no-limit                    Explicitly run with unlimited steps"
    echo "      --repl                        Force interactive chat REPL mode"
    echo "      --no-exec | --plan            Preview actions & diffs without executing"
    echo "      --new | --fresh               Reset root agent /tmp session memory"
    echo "      --think | --no-think          Show live Thinking -> Act -> Observe -> Verify loop (default: ON)"
    echo "      -i | --inspect                Phone/dir tree + safe read + bug/leak/error scan, verify, fix & summary"
    echo "      -r -i -a \"<problem>\" --yes-all  Targeted inspection focused on your prompt/problem + auto-fix"
    echo "      --inspect-root <dir>          Custom root directory for -i inspection scan"
    echo "      --inspect-depth <n>           Max tree recursion depth for -i (default: 4)"
"""

    fun generateRootAgentHelperBlock(): String {
        val d = "$"
        return """
# ===== Standalone OpenCode Root Agent ULTRA Helper (0% tbrowser server) =====
_tb_run_root_agent() {
    local _ra_conf="${d}{TBROWSER_AGENT_CONF:-${d}{HOME:-/tmp}/.config/tbrowser/agent.env}"
    local _ra_tmp=""
    local _cand
    if [ -n "${d}TBROWSER_AGENT_TMP" ]; then
        mkdir -p "${d}TBROWSER_AGENT_TMP" 2>/dev/null || true
        _ra_tmp="${d}TBROWSER_AGENT_TMP"
    else
        for _cand in "/tmp" "${d}TMPDIR" "${d}{PREFIX:+${d}PREFIX/tmp}" "${d}{HOME:-.}/.cache/tbrowser/tmp"; do
            [ -z "${d}_cand" ] && continue
            if [ -d "${d}_cand" ] && [ -w "${d}_cand" ]; then
                _ra_tmp="${d}_cand"
                break
            fi
            if mkdir -p "${d}_cand" 2>/dev/null && [ -w "${d}_cand" ]; then
                chmod 700 "${d}_cand" 2>/dev/null || true
                _ra_tmp="${d}_cand"
                break
            fi
        done
        [ -z "${d}_ra_tmp" ] && _ra_tmp="/tmp"
    fi

    # Load saved Gemini keys/defaults from local agent.env without overriding explicit env vars
    local _env_gkey="${d}GEMINI_API_KEY"
    local _env_gkeys="${d}GEMINI_API_KEYS"
    if [ -f "${d}_ra_conf" ]; then
        local _k _v
        while IFS='=' read -r _k _v || [ -n "${d}_k" ]; do
            case "${d}_k" in
                ""|\#*) continue ;;
                GEMINI_API_KEY)
                    _v="${d}{_v#\"}"; _v="${d}{_v%\"}"; _v="${d}{_v#\'}"; _v="${d}{_v%\'}"
                    [ -z "${d}_env_gkey" ] && [ -z "${d}GEMINI_API_KEY" ] && GEMINI_API_KEY="${d}_v"
                    ;;
                GEMINI_API_KEYS)
                    _v="${d}{_v#\"}"; _v="${d}{_v%\"}"; _v="${d}{_v#\'}"; _v="${d}{_v%\'}"
                    [ -z "${d}_env_gkeys" ] && [ -z "${d}GEMINI_API_KEYS" ] && GEMINI_API_KEYS="${d}_v"
                    ;;
                GEMINI_MODEL)
                    _v="${d}{_v#\"}"; _v="${d}{_v%\"}"; _v="${d}{_v#\'}"; _v="${d}{_v%\'}"
                    [ -z "${d}GEMINI_MODEL" ] && GEMINI_MODEL="${d}_v"
                    ;;
                GEMINI_API_BASE)
                    _v="${d}{_v#\"}"; _v="${d}{_v%\"}"; _v="${d}{_v#\'}"; _v="${d}{_v%\'}"
                    [ -z "${d}GEMINI_API_BASE" ] && GEMINI_API_BASE="${d}_v"
                    ;;
                TBROWSER_AGENT_SESSION)
                    _v="${d}{_v#\"}"; _v="${d}{_v%\"}"; _v="${d}{_v#\'}"; _v="${d}{_v%\'}"
                    [ -z "${d}TBROWSER_AGENT_SESSION" ] && TBROWSER_AGENT_SESSION="${d}_v"
                    ;;
            esac
        done < "${d}_ra_conf"
    fi

    if ! command -v python3 >/dev/null 2>&1; then
        echo "[!] python3 is required for root OpenCode agent. Install: pkg install python"
        return 1
    fi

    local _ra_session="${d}{TBROWSER_ROOT_AGENT_SESSION:-${d}{TBROWSER_AGENT_SESSION:-default}}"
    local _ra_model_override=""
    local _ra_provider_req=""
    local _ra_steps="0"
    local _ra_yes="0"
    local _ra_yes_root="0"
    local _ra_noexec="0"
    local _ra_new="0"
    local _ra_repl="0"
    local _ra_think="1"
    local _ra_inspect="0"
    local _ra_inspect_root=""
    local _ra_inspect_depth="0"
    local _ra_cwd_explicit="0"
    local _ra_cwd="${d}PWD"
    local _ra_attach_str=""
    local _ra_rs=${d}'\x1e'
    local _ra_prompt_parts=()

    while [ ${d}# -gt 0 ]; do
        case "${d}1" in
            -a|--agent|ask|-r|--root-agent|-ra) shift ;;
            --provider|-p)
                local _rpv="${d}(printf '%s' "${d}2" | tr '[:upper:]' '[:lower:]')"
                if [ "${d}_rpv" = "groq" ]; then
                    echo "[!] Groq API has been removed. Only Gemini API keys are supported (multi-key rotation enabled)."
                    return 1
                fi
                shift 2 2>/dev/null || shift
                ;;
            --provider=*)
                local _rpv="${d}(printf '%s' "${d}{1#*=}" | tr '[:upper:]' '[:lower:]')"
                if [ "${d}_rpv" = "groq" ]; then
                    echo "[!] Groq API has been removed. Only Gemini API keys are supported (multi-key rotation enabled)."
                    return 1
                fi
                shift
                ;;
            --gemini) shift ;;
            --groq)
                echo "[!] Groq API has been removed. Only Gemini API keys are supported (add keys via: tbrowser agent key add <AIza...>)."
                return 1
                ;;
            --session|-s) _ra_session="${d}2"; shift 2 2>/dev/null || shift ;;
            --session=*) _ra_session="${d}{1#*=}"; shift ;;
            --model|-m) _ra_model_override="${d}2"; shift 2 2>/dev/null || shift ;;
            --model=*) _ra_model_override="${d}{1#*=}"; shift ;;
            --cwd|-C) _ra_cwd="${d}2"; _ra_cwd_explicit="1"; shift 2 2>/dev/null || shift ;;
            --cwd=*) _ra_cwd="${d}{1#*=}"; _ra_cwd_explicit="1"; shift ;;
            --attach|-f|--file)
                if [ ${d}# -lt 2 ] || [ -z "${d}2" ]; then
                    echo "[!] --attach requires a file path (e.g. --attach /path/to/attach.txt)"
                    return 1
                fi
                if [ -z "${d}_ra_attach_str" ]; then _ra_attach_str="${d}2"; else _ra_attach_str="${d}{_ra_attach_str}${d}{_ra_rs}${d}2"; fi
                shift 2
                ;;
            --attach=*|--file=*)
                _att_val="${d}{1#*=}"
                if [ -z "${d}_att_val" ]; then
                    echo "[!] --attach= requires a non-empty file path"
                    return 1
                fi
                if [ -z "${d}_ra_attach_str" ]; then _ra_attach_str="${d}_att_val"; else _ra_attach_str="${d}{_ra_attach_str}${d}{_ra_rs}${d}_att_val"; fi
                shift
                ;;
            -i|--inspect|--inspection|-ia|-ai|-ri|-ria|-rai) _ra_inspect="1"; shift ;;
            --inspect-root)
                if [ ${d}# -lt 2 ] || [ -z "${d}2" ]; then
                    echo "[!] --inspect-root requires a directory path"
                    return 1
                fi
                _ra_inspect="1"; _ra_inspect_root="${d}2"; shift 2
                ;;
            --inspect-root=*) _ra_inspect="1"; _ra_inspect_root="${d}{1#*=}"; shift ;;
            --inspect-depth) _ra_inspect="1"; _ra_inspect_depth="${d}2"; shift 2 2>/dev/null || shift ;;
            --inspect-depth=*) _ra_inspect="1"; _ra_inspect_depth="${d}{1#*=}"; shift ;;
            --steps) _ra_steps="${d}2"; shift 2 2>/dev/null || shift ;;
            --steps=*) _ra_steps="${d}{1#*=}"; shift ;;
            --no-limit|--unlimited) _ra_steps="0"; shift ;;
            --yes|-y) _ra_yes="1"; shift ;;
            --yes-all|--allow-privileged|--allow-root) _ra_yes="1"; _ra_yes_root="1"; shift ;;
            --no-exec|--plan) _ra_noexec="1"; shift ;;
            --new|--fresh) _ra_new="1"; shift ;;
            --repl|--chat) _ra_repl="1"; shift ;;
            --think|--show-thinking) _ra_think="1"; shift ;;
            --no-think|--quiet-think) _ra_think="0"; shift ;;
            --)
                shift
                while [ ${d}# -gt 0 ]; do
                    _ra_prompt_parts+=("${d}1")
                    shift
                done
                ;;
            *) _ra_prompt_parts+=("${d}1"); shift ;;
        esac
    done

    local _ra_raw_keys="${d}GEMINI_API_KEYS,${d}GEMINI_API_KEY"
    local _ra_keys="" _tok _old_ifs="${d}IFS"
    IFS=',; 	
'
    for _tok in ${d}_ra_raw_keys; do
        _tok="${d}{_tok#\"}"; _tok="${d}{_tok%\"}"; _tok="${d}{_tok#\'}"; _tok="${d}{_tok%\'}"
        [ -z "${d}_tok" ] && continue
        case ",${d}_ra_keys," in
            *",${d}_tok,"*) ;;
            *) if [ -z "${d}_ra_keys" ]; then _ra_keys="${d}_tok"; else _ra_keys="${d}_ra_keys,${d}_tok"; fi ;;
        esac
    done
    IFS="${d}_old_ifs"

    local _ra_provider="gemini"
    local _ra_key="${d}{_ra_keys%%,*}"
    local _ra_model="${d}{_ra_model_override:-${d}{GEMINI_MODEL:-gemini-4-hydrogen}}"
    local _ra_base="${d}{GEMINI_API_BASE:-https://generativelanguage.googleapis.com/v1beta/openai}"

    local _ra_prompt="${d}{_ra_prompt_parts[*]}"
    if [ -z "${d}_ra_keys" ]; then
        echo "[!] No Gemini API key configured."
        echo "    Save key(s) : tbrowser agent key <AIza...>[,<AIza2...>]"
        echo "    Add backup  : tbrowser agent key add <AIza...>"
        return 1
    fi

    TB_RA_PROMPT="${d}_ra_prompt" \
    TB_RA_ATTACH="${d}_ra_attach_str" \
    TB_RA_PROVIDER="gemini" \
    TB_RA_SESSION="${d}_ra_session" \
    TB_RA_API_KEY="${d}_ra_key" \
    TB_RA_API_KEYS="${d}_ra_keys" \
    TB_RA_MODEL="${d}_ra_model" \
    TB_RA_MODEL_EXPLICIT="${d}([ -n "${d}_ra_model_override" ] && echo 1 || echo 0)" \
    TB_RA_BASE="${d}_ra_base" \
    TB_RA_TMP="${d}_ra_tmp" \
    TB_RA_CWD="${d}_ra_cwd" \
    TB_RA_CWD_EXPLICIT="${d}_ra_cwd_explicit" \
    TB_RA_STEPS="${d}_ra_steps" \
    TB_RA_YES="${d}_ra_yes" \
    TB_RA_YES_ROOT="${d}_ra_yes_root" \
    TB_RA_NOEXEC="${d}_ra_noexec" \
    TB_RA_NEW="${d}_ra_new" \
    TB_RA_REPL="${d}_ra_repl" \
    TB_RA_THINK="${d}_ra_think" \
    TB_RA_INSPECT="${d}_ra_inspect" \
    TB_RA_INSPECT_ROOT="${d}_ra_inspect_root" \
    TB_RA_INSPECT_DEPTH="${d}_ra_inspect_depth" \
    TB_RA_BLOCKED_PORT="${d}{PORT:-8765}" \
    python3 -c 'import os; exec(compile(os.fdopen(3, "r", encoding="utf-8").read(), "<tbrowser-root-agent>", "exec"))' 3<<'TBROOTAGENTPY'
import contextlib, datetime, difflib, fnmatch, gzip, hashlib, http.client, json, os, random, re, shutil, signal, socket, ssl, stat, subprocess, sys, threading, time, urllib.error, urllib.parse, urllib.request, xml.etree.ElementTree as ET

NO_COLOR = os.environ.get("NO_COLOR", "") == "1"

def c(code, text):
    if NO_COLOR:
        return text
    return f"\033[{code}m{text}\033[0m"

def white(text): return c("97", text)
def white_bold(text): return c("1;97", text)
def green(text): return c("92", text)
def green_bold(text): return c("1;92", text)
def red(text): return c("91", text)
def red_bold(text): return c("1;91", text)
def dim(text): return c("90", text)
def cyan(text): return c("96", text)
def yellow(text): return c("93", text)

DESTRUCTIVE_RE = [
    re.compile(r"\brm\s+-[a-zA-Z]*r[a-zA-Z]*f[a-zA-Z]*\s+(/(\s|\Z)|/\*|\*\Z|/system\b|/vendor\b|/data(\s|/|\Z)|/boot\b|/recovery\b|/persist\b)"),
    re.compile(r"\brm\s+-[a-zA-Z]*f[a-zA-Z]*r[a-zA-Z]*\s+(/(\s|\Z)|/\*|\*\Z|/system\b|/vendor\b|/data(\s|/|\Z)|/boot\b|/recovery\b|/persist\b)"),
    re.compile(r"\brm\b.*\s+--no-preserve-root\b"),
    re.compile(r"\bdd\b.*\bof=/dev/block/"),
    re.compile(r"\b(mkfs|mkfs\.[a-z0-9]+|wipefs|mke2fs|flash_image|fastboot\s+erase)\b"),
    re.compile(r"\bformat\s+/dev/"),
    re.compile(r":\(\)\s*\{\s*:\|:\&\s*\}\s*;\s*:"),
]

# Matches real privilege escalation commands outside quoted strings
ROOT_CMD_TOKEN_RE = re.compile(
    r"(?:^|[;&|(\n`]|&&|\|\||\$\()\s*(?:env\s+(?:[A-Za-z_][A-Za-z0-9_]*=\S+\s+)*)?(?:/(?:[A-Za-z0-9._-]+/)*)?(?:su|sudo|doas|magisk\s+su)(?:\s|\Z|;|&|\|)"
)

RETRY_IN_RE = re.compile(r"try again in\s+([0-9]+(?:\.[0-9]+)?)\s*(ms|s)\b", re.IGNORECASE)
NON_CHAT_HINTS = ("whisper", "embed", "tts", "playai", "guard", "safeguard", "compound", "imagen", "veo", "audio", "aqa", "rerank", "distil", "moderation")
GEMINI_FALLBACK_PRIORITY = [
    "gemini-4-hydrogen",
    "gemini-2.5-flash",
    "gemini-3.8-flash",
    "gemini-3.5-flash-lite",
    "gemini-2.5-flash-lite",
    "gemini-2.0-flash",
]

MAX_HISTORY = 48
MAX_CTX_MSGS = 10
MAX_CTX_CHARS = 9000
MAX_TOOL_OUT_CHARS = 3800
MAX_FILE_READ_CHARS = 14000
MAX_SEARCH_HITS = 100
MAX_GLOB_HITS = 200
MAX_BACKUPS = 25
SKIP_DIRS = {".git", "node_modules", "__pycache__", ".gradle", "build", ".venv", "venv", ".idea"}
CONTEXT_FILES = ("AGENTS.md", "CLAUDE.md", ".opencode.md")

SYSTEM_PROMPT = (
    "You are OpenCode Root Agent ULTRA — a real autonomous coding & Android system engineer running directly on the user's device.\n"
    "You have ZERO browser tools and must NEVER invoke tbrowser or port 8765.\n"
    "Available tools:\n"
    "- run_shell: Normal non-root shell commands (files, git, python, pkg, curl, java, APKEditor, diagnostics).\n"
    "- run_root: Rooted command via su -c (use when root permissions are actually needed).\n"
    "- read_file: Read text file with line numbers (supports start_line, end_line).\n"
    "- write_file: Create or overwrite file (automatic checkpoint saved for undo_last_edit).\n"
    "- edit_file: Surgical exact-match replacement with colored unified diff (auto checkpoint saved).\n"
    "- multi_edit: Atomic multiple exact-match replacements in ONE file (all-or-nothing, single undo checkpoint).\n"
    "- list_dir: List directory entries with types and sizes.\n"
    "- search_files: Recursive regex/text search (skips binary/build dirs).\n"
    "- glob_files: Find files by wildcard glob pattern (e.g. '**/*.kt', '*.py').\n"
    "- fetch_url: Lightweight HTTP GET/HEAD reader for docs/APIs (port 8765 blocked).\n"
    "- undo_last_edit: Restore the most recent file write/edit/multi_edit checkpoint.\n"
    "- todo_plan: Manage a persistent multi-step task checklist (set/update/show/clear) shown to user.\n"
    "- git_ops: Safe git inspection & non-destructive checkpoint (status/diff/log/branch/checkpoint/restore_file; optional repo_path).\n"
    "- verify_project: Fast project syntax/health verifier (.py/.sh/.json/.xml + optional safe test check).\n"
    "CRITICAL ENGINEERING & THINKING PROTOCOL (MANDATORY ON EVERY STEP):\n"
    "1. THINK BEFORE EVERY ACTION: Always begin EVERY step with a short <think>...</think> block (2-5 concise lines) covering:\n"
    "   - Goal: What the user ACTUALLY asked for (exact feature/target — never swap it for an unrelated toy/menu script!).\n"
    "   - Facts: What files/tools/project exist right now (if the user says 'isme' or 'app me' and cwd has no project repo, locate it first or tell them clearly!).\n"
    "   - Next step: The exact single tool call you are running and WHY.\n"
    "   - Verify plan: How you will prove it actually works after running.\n"
    "2. OBSERVE AFTER EVERY COMMAND: Carefully read EXIT_CODE, OUTPUT, and any AUTO_SYNTAX_CHECK message. In your NEXT <think>...</think> block, explicitly note what succeeded, what failed, or what tool was MISSING (e.g. if 'command -v' did NOT return 'screenrecord', NEVER write a script that calls 'screenrecord'!).\n"
    "3. ONE DEPENDENT STEP AT A TIME: When the next command depends on the previous result, execute ONE tool call per step so you can observe its output and re-think cleanly before continuing.\n"
    "4. REAL EXECUTION ONLY: When the user asks to run/install/download/merge/fix/check/create/implement anything, ALWAYS invoke real tools immediately. NEVER fabricate outputs, file sizes, exit codes, or '[Actions this turn: ...]'.\n"
    "5. MANDATORY SELF-VERIFICATION: After creating or editing ANY script/code/config (.sh, .py, .json, .xml, etc.), ALWAYS verify it (e.g. 'bash -n', 'python3 -m py_compile', real dry-run) and fix EVERY error before claiming it is implemented!\n"
    "6. HONOR EXISTING CONSTRAINTS: Prefer run_shell for Termux user-space tasks and run_root for /data/data, /system, pm install, or root-only ops. Never hide su/sudo/doas inside run_shell; call run_root directly.\n"
    "7. CLEAN COMMANDS: One clean logical command per run_shell call (no squashed tokens like '-ycurl', '.jarcd', '.apkls'). Check 'command -v <tool>' before 'pkg install'. Never retry apt locks or HTTP 451 URLs blindly.\n"
    "8. HONEST FINAL SUMMARY: Report concisely in plain text what ACTUALLY ran, what was verified, and any limitation or missing tool/permission."
)

TOOLS = [
    {
        "type": "function",
        "function": {
            "name": "run_shell",
            "description": "Execute a normal non-root shell command in the working directory.",
            "parameters": {
                "type": "object",
                "properties": {
                    "command": {"type": "string", "description": "Shell command to execute (no su/sudo)."},
                    "reason": {"type": "string", "description": "Brief purpose of this command."},
                },
                "required": ["command"],
            },
        },
    },
    {
        "type": "function",
        "function": {
            "name": "run_root",
            "description": "Execute a rooted Android command via su -c. ALWAYS requires explicit user y/n confirmation.",
            "parameters": {
                "type": "object",
                "properties": {
                    "command": {"type": "string", "description": "Root shell command (without leading 'su -c')."},
                    "reason": {"type": "string", "description": "Why root permission is needed."},
                },
                "required": ["command"],
            },
        },
    },
    {
        "type": "function",
        "function": {
            "name": "read_file",
            "description": "Read a text file with 1-based line numbers.",
            "parameters": {
                "type": "object",
                "properties": {
                    "path": {"type": "string", "description": "File path (absolute or relative to cwd)."},
                    "start_line": {"type": "integer", "description": "Optional 1-based start line."},
                    "end_line": {"type": "integer", "description": "Optional 1-based end line (inclusive)."},
                },
                "required": ["path"],
            },
        },
    },
    {
        "type": "function",
        "function": {
            "name": "write_file",
            "description": "Create or overwrite a text file (saves an automatic undo checkpoint first).",
            "parameters": {
                "type": "object",
                "properties": {
                    "path": {"type": "string", "description": "Target file path."},
                    "content": {"type": "string", "description": "Full text content to write."},
                },
                "required": ["path", "content"],
            },
        },
    },
    {
        "type": "function",
        "function": {
            "name": "edit_file",
            "description": "Replace an exact unique text block in a file, preview colored diff, and save an undo checkpoint.",
            "parameters": {
                "type": "object",
                "properties": {
                    "path": {"type": "string", "description": "Target file path."},
                    "old_text": {"type": "string", "description": "Exact existing text to replace."},
                    "new_text": {"type": "string", "description": "New replacement text."},
                },
                "required": ["path", "old_text", "new_text"],
            },
        },
    },
    {
        "type": "function",
        "function": {
            "name": "list_dir",
            "description": "List entries in a directory with types and file sizes.",
            "parameters": {
                "type": "object",
                "properties": {
                    "path": {"type": "string", "description": "Directory path (defaults to cwd)."},
                },
            },
        },
    },
    {
        "type": "function",
        "function": {
            "name": "search_files",
            "description": "Search recursively for a regex or literal text pattern in files.",
            "parameters": {
                "type": "object",
                "properties": {
                    "pattern": {"type": "string", "description": "Regex or literal substring to search for."},
                    "path": {"type": "string", "description": "Directory or file to search (defaults to cwd)."},
                },
                "required": ["pattern"],
            },
        },
    },
    {
        "type": "function",
        "function": {
            "name": "glob_files",
            "description": "Find files matching a wildcard glob pattern (e.g. '*.py', '**/*.kt', 'src/*.ts').",
            "parameters": {
                "type": "object",
                "properties": {
                    "pattern": {"type": "string", "description": "Glob pattern to match against relative paths or filenames."},
                    "path": {"type": "string", "description": "Base directory to scan (defaults to cwd)."},
                },
                "required": ["pattern"],
            },
        },
    },
    {
        "type": "function",
        "function": {
            "name": "fetch_url",
            "description": "Fetch an external HTTP/HTTPS URL (GET or HEAD) to inspect docs or APIs. Local tbrowser port 8765 is blocked.",
            "parameters": {
                "type": "object",
                "properties": {
                    "url": {"type": "string", "description": "Full http:// or https:// URL."},
                    "method": {"type": "string", "description": "GET (default) or HEAD."},
                    "max_chars": {"type": "integer", "description": "Optional max chars to return (default 3500)."},
                },
                "required": ["url"],
            },
        },
    },
    {
        "type": "function",
        "function": {
            "name": "undo_last_edit",
            "description": "Revert the most recent write_file, edit_file, or multi_edit checkpoint saved in this session.",
            "parameters": {
                "type": "object",
                "properties": {},
            },
        },
    },
    {
        "type": "function",
        "function": {
            "name": "multi_edit",
            "description": "Apply multiple atomic exact-match search-and-replace edits in ONE file (all-or-nothing validation, single undo checkpoint, unified diff).",
            "parameters": {
                "type": "object",
                "properties": {
                    "path": {"type": "string", "description": "File path relative to cwd or absolute."},
                    "edits": {
                        "type": "array",
                        "description": "Ordered list of exact-match replacements to apply atomically.",
                        "items": {
                            "type": "object",
                            "properties": {
                                "old_text": {"type": "string", "description": "Exact existing text to replace (must match uniquely)."},
                                "new_text": {"type": "string", "description": "Replacement text."},
                            },
                            "required": ["old_text", "new_text"],
                        },
                    },
                },
                "required": ["path", "edits"],
            },
        },
    },
    {
        "type": "function",
        "function": {
            "name": "todo_plan",
            "description": "Manage a persistent per-session task checklist for multi-step work so progress survives compaction.",
            "parameters": {
                "type": "object",
                "properties": {
                    "action": {"type": "string", "description": "One of: set, update, show, clear."},
                    "steps": {
                        "type": "array",
                        "description": "For action=set: ordered list of steps with title and status (pending|in_progress|done|blocked).",
                        "items": {
                            "type": "object",
                            "properties": {
                                "title": {"type": "string"},
                                "status": {"type": "string"},
                            },
                            "required": ["title"],
                        },
                    },
                    "step_id": {"type": "integer", "description": "For action=update: 1-based step number."},
                    "status": {"type": "string", "description": "For action=update: pending, in_progress, done, or blocked."},
                },
                "required": ["action"],
            },
        },
    },
    {
        "type": "function",
        "function": {
            "name": "git_ops",
            "description": "Safe non-destructive git operations: status, diff, log, branch, checkpoint (stash create snapshot without touching working tree), restore_file.",
            "parameters": {
                "type": "object",
                "properties": {
                    "action": {"type": "string", "description": "One of: status, diff, log, branch, checkpoint, restore_file."},
                    "repo_path": {"type": "string", "description": "Optional git repository directory (supports '~' and relative paths; defaults to current cwd)."},
                    "path": {"type": "string", "description": "Optional file path for diff or required file path for restore_file."},
                    "limit": {"type": "integer", "description": "Optional commit count for log (default 10, max 30)."},
                },
                "required": ["action"],
            },
        },
    },
    {
        "type": "function",
        "function": {
            "name": "verify_project",
            "description": "Run fast syntax & health verification across project files (.py, .sh, .bash, .json, .xml) and optionally detect/run safe check tools.",
            "parameters": {
                "type": "object",
                "properties": {
                    "path": {"type": "string", "description": "Optional directory or file to verify (default: cwd)."},
                    "max_files": {"type": "integer", "description": "Max files to scan (default 60, max 150)."},
                },
            },
        },
    },
]

ALLOWED_TOOLS = {t["function"]["name"] for t in TOOLS}

def now_iso():
    return datetime.datetime.now(datetime.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")

def sanitize_session(s):
    s = (s or "default").strip()
    s = re.sub(r"[^A-Za-z0-9._-]", "_", s)[:48]
    return s or "default"

def strip_quoted(cmd):
    out = []
    i = 0
    n = len(cmd)
    while i < n:
        ch = cmd[i]
        if ch == "\\":
            i += 2
            continue
        if ch == "'":
            j = cmd.find("'", i + 1)
            if j == -1:
                break
            out.append("''")
            i = j + 1
            continue
        if ch == '"':
            i += 1
            buf = []
            while i < n and cmd[i] != '"':
                if cmd[i] == "\\":
                    i += 2
                    continue
                if cmd[i] == "\x24" and i + 1 < n and cmd[i + 1] == "(":
                    buf.append(" ; ")
                    i += 2
                    depth = 1
                    sub = []
                    while i < n and depth > 0:
                        if cmd[i] == "(":
                            depth += 1
                        elif cmd[i] == ")":
                            depth -= 1
                            if depth == 0:
                                i += 1
                                break
                        sub.append(cmd[i])
                        i += 1
                    buf.append("".join(sub))
                    buf.append(" ; ")
                    continue
                i += 1
            if i < n and cmd[i] == '"':
                i += 1
            out.append("".join(buf) if buf else '""')
            continue
        out.append(ch)
        i += 1
    return "".join(out)

def is_root_escalation(cmd):
    if not cmd:
        return False
    return bool(ROOT_CMD_TOKEN_RE.search(strip_quoted(cmd)))

def is_destructive(cmd):
    if not cmd:
        return None
    for pat in DESTRUCTIVE_RE:
        if pat.search(cmd):
            return f"Blocked brick-risk pattern: {pat.pattern[:60]}"
    return None

def split_think(text):
    if not text:
        return "", ""
    thinks = []
    def _cap(m):
        val = m.group(1).strip()
        if val:
            thinks.append(val)
        return ""
    cleaned = re.sub(r"<think>(.*?)</think>", _cap, text, flags=re.DOTALL | re.IGNORECASE)
    return "\n".join(thinks).strip(), cleaned.strip()

def resolve_path(cwd, p):
    raw = os.path.expanduser((p or ".").strip() or ".")
    if os.path.isabs(raw):
        return os.path.normpath(raw)
    return os.path.normpath(os.path.join(cwd, raw))

def clip_text(s, limit=MAX_TOOL_OUT_CHARS):
    if len(s) <= limit:
        return s
    return s[:limit] + f"\n... [truncated {len(s) - limit} chars]"

def _write_secure(path, text):
    os.makedirs(os.path.dirname(path) or ".", exist_ok=True)
    tmp_f = path + ".tmp"
    fd = os.open(tmp_f, os.O_WRONLY | os.O_CREAT | os.O_TRUNC, 0o600)
    with os.fdopen(fd, "w", encoding="utf-8") as f:
        f.write(text)
    os.replace(tmp_f, path)
    try:
        os.chmod(path, 0o600)
    except OSError:
        pass

def load_history(path, session, reset):
    if reset and os.path.exists(path):
        try:
            os.remove(path)
        except Exception:
            pass
    if os.path.exists(path):
        try:
            with open(path, "r", encoding="utf-8") as f:
                data = json.load(f)
            if isinstance(data, dict):
                data.setdefault("session", session)
                data.setdefault("messages", [])
                data.setdefault("summary", "")
                data.setdefault("pins", [])
                data.setdefault("plan", [])
                data.setdefault("git_checkpoints", [])
                data.setdefault("last_prompt", "")
                return data
        except Exception:
            pass
    return {
        "session": session,
        "messages": [],
        "summary": "",
        "pins": [],
        "plan": [],
        "git_checkpoints": [],
        "last_prompt": "",
        "updated_at": now_iso(),
    }

def save_history(path, data):
    msgs = data.get("messages", [])
    if len(msgs) > MAX_HISTORY:
        overflow = msgs[:-MAX_HISTORY]
        old_sum = str(data.get("summary", "")).strip()
        bits = [f"{m.get('role', '?')}: {str(m.get('content', '')).replace(chr(10), ' ')[:160]}" for m in overflow[-12:]]
        merged = (old_sum + "\n" + "\n".join(bits)).strip()
        if len(merged) > 3500:
            merged = merged[-3500:]
        data["summary"] = merged
        data["messages"] = msgs[-MAX_HISTORY:]
    data["updated_at"] = now_iso()
    _write_secure(path, json.dumps(data, ensure_ascii=False, indent=2))

def append_log(log_path, role, text):
    try:
        os.makedirs(os.path.dirname(log_path) or ".", exist_ok=True)
        one = (text or "").replace("\n", " \\n ")[:1000]
        fd = os.open(log_path, os.O_WRONLY | os.O_CREAT | os.O_APPEND, 0o600)
        with os.fdopen(fd, "w", encoding="utf-8") as f:
            f.write(f"[{now_iso()}] {role}: {one}\n")
    except OSError:
        pass

def backup_index_path(tmp_dir, session):
    return os.path.join(tmp_dir, f"tbrowser_root_backups_{session}.json")

def save_backup_checkpoint(tmp_dir, session, file_path):
    idx_path = backup_index_path(tmp_dir, session)
    items = []
    if os.path.exists(idx_path):
        try:
            items = json.load(open(idx_path, encoding="utf-8"))
            if not isinstance(items, list):
                items = []
        except Exception:
            items = []
    existed = os.path.isfile(file_path)
    content = None
    if existed:
        try:
            if os.path.getsize(file_path) > 512 * 1024:
                return
            with open(file_path, "r", encoding="utf-8", errors="replace") as f:
                content = f.read()
        except Exception:
            return
    items.append({"path": file_path, "existed": existed, "content": content, "ts": now_iso()})
    if len(items) > MAX_BACKUPS:
        items = items[-MAX_BACKUPS:]
    try:
        _write_secure(idx_path, json.dumps(items, ensure_ascii=False))
    except Exception:
        pass

def pop_and_restore_backup(tmp_dir, session):
    idx_path = backup_index_path(tmp_dir, session)
    if not os.path.exists(idx_path):
        return False, "No saved edit checkpoints found to undo."
    try:
        items = json.load(open(idx_path, encoding="utf-8"))
    except Exception as e:
        return False, f"Failed reading backup index: {e}"
    if not isinstance(items, list) or not items:
        return False, "Backup stack is empty — nothing to undo."
    entry = items.pop()
    target = str(entry.get("path") or "")
    existed = bool(entry.get("existed", False))
    try:
        if existed:
            os.makedirs(os.path.dirname(target) or ".", exist_ok=True)
            with open(target, "w", encoding="utf-8") as f:
                f.write(str(entry.get("content") or ""))
            msg = f"Restored {target} (saved {entry.get('ts', '')})"
        else:
            if os.path.exists(target):
                os.remove(target)
                msg = f"Removed newly created file {target} (undo write_file)"
            else:
                msg = f"File already removed: {target}"
        _write_secure(idx_path, json.dumps(items, ensure_ascii=False))
        return True, msg
    except Exception as e:
        return False, f"Undo failed for {target}: {e}"

def load_project_context(cwd):
    parts = []
    for fn in CONTEXT_FILES:
        fp = os.path.join(cwd, fn)
        if os.path.isfile(fp):
            try:
                with open(fp, "r", encoding="utf-8", errors="ignore") as f:
                    txt = f.read(1600).strip()
                if txt:
                    parts.append(f"Project guide ({fn}):\n{txt}")
                    break
            except Exception:
                pass
    if shutil.which("git") and os.path.exists(os.path.join(cwd, ".git")):
        try:
            br = subprocess.run(["git", "rev-parse", "--abbrev-ref", "HEAD"], cwd=cwd, stdout=subprocess.PIPE, stderr=subprocess.DEVNULL, text=True, timeout=3)
            st = subprocess.run(["git", "status", "--short"], cwd=cwd, stdout=subprocess.PIPE, stderr=subprocess.DEVNULL, text=True, timeout=3)
            if br.returncode == 0:
                branch = br.stdout.strip()
                dirty = len([l for l in st.stdout.splitlines() if l.strip()])
                parts.append(f"Git repo: branch={branch}, modified_entries={dirty}")
        except Exception:
            pass
    return "\n\n".join(parts)

def print_header(provider, model, cwd, uid, session, hist_path, auto_yes, auto_root, no_exec, key_count, repl_mode, inspect_mode=False, show_thinking=True):
    if inspect_mode:
        suffix = "PLAN-ONLY" if no_exec else ("AUTO-ALL" if auto_root else ("AUTO-FIX" if auto_yes else "VERIFY"))
        mode = f"INSPECT (-i) | {suffix}"
    elif repl_mode:
        mode = "REPL (AUTO-ROOT)" if auto_root else "REPL"
    elif no_exec:
        mode = "PLAN-ONLY"
    elif auto_root:
        mode = "AUTO-ALL | BRICK-GUARD ON"
    elif auto_yes:
        mode = "AUTO NON-ROOT | ROOT=Y/N"
    else:
        mode = "INTERACTIVE | ROOT=Y/N"
    rot_lbl = f"{key_count} keys (auto-rotate)" if key_count > 1 else ("1 key" if key_count == 1 else "0 keys")
    print(dim("╭──────────────────────────────────────────────────────────────╮"))
    print(dim("│ ") + white_bold("OPENCODE ROOT AGENT ULTRA v8.5.0") + dim(" • 0% tbrowser • ") + red_bold("ROOT GUARD ON") + dim(" │"))
    print(dim("│ ") + dim("provider: ") + white("gemini") + dim("  model: ") + white(model) + dim("  keys: ") + cyan(rot_lbl))
    print(dim("│ ") + dim("cwd: ") + white(cwd) + dim("  uid: ") + (red_bold(str(uid)) if uid == 0 else green(str(uid))) + dim("  mode: ") + white(mode))
    print(dim("│ ") + dim("session: ") + white(session) + dim("  memory: ") + dim(hist_path))
    print(dim("│ ") + dim("tools: ") + cyan("14 OpenCode tools") + dim(" | ") + white("AI") + dim(" / ") + green("shell") + dim(" / ") + red_bold("root") + dim(" | ") + cyan("think: " + ("ON" if show_thinking else "OFF")))
    if "lite" in (model or "").lower():
        print(dim("│ ") + yellow("tip: ") + dim("lite model active — use '--model gemini-4-hydrogen' for deeper coding"))
    print(dim("╰──────────────────────────────────────────────────────────────╯"))

def print_ai_thinking(text, step_label="", tag="THINKING", show=True):
    if not show or not text:
        return
    clean_lines = [ln for ln in text.splitlines() if ln.strip()]
    if not clean_lines:
        return
    hdr = f"💭 {tag}" + (f" [{step_label}]" if step_label else "")
    print("")
    print(dim("╭─ ") + cyan(hdr) + dim(" ───────────────────────────────────────────────╮"))
    for line in clean_lines[:24]:
        print(white(f"│  {line}"))
    if len(clean_lines) > 24:
        print(dim(f"│  ... (+{len(clean_lines) - 24} more thinking lines)"))
    print(dim("╰──────────────────────────────────────────────────────────────╯"), flush=True)

def print_ai_output(text):
    print("")
    print(dim("╭─ ") + white_bold("AI Response") + dim(" ────────────────────────────────────────────────╮"))
    for line in (text or "(done)").splitlines():
        print(white(f"  {line}"))
    print(dim("╰──────────────────────────────────────────────────────────────╯"))

def print_diff(old_text, new_text, path):
    diff_lines = list(difflib.unified_diff(
        old_text.splitlines(),
        new_text.splitlines(),
        fromfile=f"a/{path}",
        tofile=f"b/{path}",
        lineterm="",
    ))
    if not diff_lines:
        print(dim("  (no line changes)"))
        return
    for dl in diff_lines[:60]:
        if dl.startswith("+++") or dl.startswith("---"):
            print(dim(f"  {dl}"))
        elif dl.startswith("@@"):
            print(cyan(f"  {dl}"))
        elif dl.startswith("+"):
            print(green(f"  {dl}"))
        elif dl.startswith("-"):
            print(red(f"  {dl}"))
        else:
            print(dim(f"  {dl}"))
    if len(diff_lines) > 60:
        print(dim(f"  ... ({len(diff_lines) - 60} more diff lines)"))

def prompt_interactive(prompt_msg):
    if sys.stdin.isatty():
        try:
            sys.stdout.write(prompt_msg)
            sys.stdout.flush()
            return sys.stdin.readline()
        except (EOFError, KeyboardInterrupt):
            return "q"
    try:
        with open("/dev/tty", "r+") as tty:
            tty.write(prompt_msg)
            tty.flush()
            return tty.readline()
    except Exception:
        return None

def parse_retry_wait(err_text, headers=None):
    if headers:
        ra = headers.get("Retry-After") or headers.get("retry-after")
        if ra:
            try:
                return max(1.0, min(25.0, float(ra) + 0.8))
            except ValueError:
                pass
    m = RETRY_IN_RE.search(err_text or "")
    if m:
        val = float(m.group(1))
        if m.group(2).lower() == "ms":
            val = val / 1000.0
        return max(1.5, min(25.0, val + 1.0))
    return 6.0

_IPV4_LOCK = threading.Lock()

@contextlib.contextmanager
def _maybe_ipv4(enabled):
    if not enabled:
        yield
        return
    with _IPV4_LOCK:
        orig = socket.getaddrinfo
        def _v4_getaddrinfo(host, port, family=0, type=0, proto=0, flags=0):
            return orig(host, port, socket.AF_INET, type, proto, flags)
        socket.getaddrinfo = _v4_getaddrinfo
        try:
            yield
        finally:
            socket.getaddrinfo = orig

def _read_http_body(resp):
    raw = resp.read()
    enc = ""
    try:
        enc = (resp.headers.get("Content-Encoding") or "").lower()
    except Exception:
        pass
    if "gzip" in enc or raw[:2] == b"\x1f\x8b":
        try:
            raw = gzip.decompress(raw)
        except Exception:
            pass
    return raw.decode("utf-8", errors="replace")

def _jitter(base):
    return max(0.5, base + random.uniform(0.15, 0.75))

def fetch_available_models(api_base, api_key):
    url = api_base.rstrip("/") + "/models"
    for attempt in range(2):
        req = urllib.request.Request(
            url,
            headers={
                "Authorization": f"Bearer {api_key}",
                "Accept-Encoding": "gzip, identity",
                "Connection": "close",
                "User-Agent": "opencode-root-agent/8.5.0",
            },
            method="GET",
        )
        try:
            with _maybe_ipv4(attempt == 1):
                with urllib.request.urlopen(req, timeout=20) as resp:
                    data = json.loads(_read_http_body(resp))
            out = []
            for m in data.get("data", []):
                mid = (m.get("id") or "").strip()
                if mid.startswith("models/"):
                    mid = mid[len("models/"):]
                if mid:
                    out.append(mid)
            return out
        except Exception:
            if attempt == 0:
                time.sleep(0.8)
    return []

def pick_fallback_model(models, failed_model, provider="gemini"):
    chat = [m for m in models if m != failed_model and not any(h in m.lower() for h in NON_CHAT_HINTS)]
    if not chat:
        return None
    for pref in GEMINI_FALLBACK_PRIORITY:
        if pref != failed_model and pref in chat:
            return pref
    return chat[0]

def _short_net_err(exc):
    s = str(exc)
    low = s.lower()
    if isinstance(exc, json.JSONDecodeError) or "expecting value" in low or "unterminated" in low:
        return "incomplete/corrupt JSON"
    if isinstance(exc, http.client.IncompleteRead) or "incompleteread" in low:
        return "incomplete response stream"
    if isinstance(exc, (socket.timeout, TimeoutError)) or "timed out" in low:
        return "timed out"
    if isinstance(exc, socket.gaierror) or "no address associated" in low or "name or service not known" in low or "temporary failure in name resolution" in low:
        return "DNS lookup failed"
    if isinstance(exc, http.client.RemoteDisconnected) or "remotedisconnected" in low:
        return "server closed connection"
    if isinstance(exc, ConnectionResetError) or "reset by peer" in low:
        return "connection reset"
    if isinstance(exc, ConnectionAbortedError) or "connection abort" in low:
        return "connection aborted"
    if "network is unreachable" in low or "errno 101" in low:
        return "network unreachable"
    if isinstance(exc, ssl.SSLError) or "ssl" in low or "tls" in low:
        return "TLS/SSL glitch"
    return s[:90] or type(exc).__name__

FAKE_RECEIPT_RE = re.compile(
    r"(?:\\n|\s)*\[(?:Actions|Commands)\s+this\s+turn:[^\]]*\]",
    re.IGNORECASE,
)

SHELL_CMD_HINT_RE = re.compile(
    r"(?:^|[\s\"'])(?:pkg\s+(?:update|upgrade|install|remove)|apt\s+(?:update|install)|curl\s+-|wget\s+|java\s+-jar|python3?\s+|git\s+|cd\s+/|ls\s+-|cp\s+|mv\s+|rm\s+-|mkdir\s+-|chmod\s+|chown\s+|pm\s+install|am\s+start|su\s+-c|grep\s+-|cat\s+|find\s+|tar\s+|unzip\s+|zip\s+)|&&|\|\s*(?:grep|awk|sed|head|tail|cut)\b",
    re.IGNORECASE,
)

INFO_QUESTION_RE = re.compile(
    r"\b(?:kya\s+kya|kya\s+hota|kya\s+hai|kya\s+karu|kya\s+kar\s+sakte|kaise\s+(?:kar|hota|kare|kam)|kyu|kyun|sakte\s+hai[n]?|sakti\s+hai[n]?|sakta\s+hai|mene\s+suna|maine\s+suna|suna\s+hai\s+ki|ye\s+bata(?:o)?|bata(?:o)?\s+ki|agar\s+(?:phone|koi|data|main|me|hum|ham)|matlab|explain|difference|what\s+(?:is|are|can)|how\s+(?:to|do|does|can)|why\s+(?:is|are|do|does)|tell\s+me\s+about|list\s+of|examples?\s+of|ideas?\s+for)\b",
    re.IGNORECASE,
)

ACTION_VERB_RE = re.compile(
    r"\b(?:run|exec(?:ute)?|install|download|merge|patch|build|compile|fix|create|write|edit|delete|remove|inspect|search|find|start|stop|restart|copy|move|unzip|extract|chala|chalao|banao|check\s*karo?|install\s*karo?|download\s*karo?|merge\s*karo?|fix\s*karo?|start\s*karo?|run\s*karo?|delete\s*karo?|copy\s*karo?|move\s*karo?|clean\s*karo?|scan\s*karo?|backup\s*karo?|kar\s*de|kar\s*do)\b",
    re.IGNORECASE,
)

FAKE_EXEC_CLAIM_RE = re.compile(
    r"(?:\b(?:live\s+execute|execute\s+kar\s+diya|chala\s+diya|run\s+kar\s+diya|merge\s+kar\s+diya|install\s+kar\s+diya|download\s+kar\s+diya|successfully\s+executed|i\s+have\s+(?:run|executed|installed|merged|downloaded|created|updated)|rc=0|exit(?:\s+code)?\s+0|live\s+output|file\s+merged\s*&\s*ready|taiyar\s+kar\s+diya|ban\s+gayi\s+hai)\b)",
    re.IGNORECASE,
)

def strip_fake_receipts(text):
    if not text:
        return "", False
    cleaned, n = FAKE_RECEIPT_RE.subn("", text)
    return cleaned.strip(), (n > 0)

def is_actionable_prompt(prompt):
    if not prompt:
        return False
    # Explicit pasted shell commands always require real tool execution
    if SHELL_CMD_HINT_RE.search(prompt):
        return True
    p_s = prompt.strip()
    if p_s.endswith("?"):
        return False
    # Informational/advice questions ("kya kya kar sakte hai, list de", "mene suna hai ki...") should answer directly
    if INFO_QUESTION_RE.search(p_s):
        return False
    return bool(ACTION_VERB_RE.search(p_s))

def looks_like_fake_exec(text, had_fake_receipt=False):
    if had_fake_receipt:
        return True
    if not text:
        return False
    return bool(FAKE_EXEC_CLAIM_RE.search(text))

def build_context_messages(prior_msgs):
    # Strip poisoned [Actions this turn: ...] receipts & enforce token-budgeted window
    kept = []
    total_chars = 0
    for m in reversed(prior_msgs[-MAX_CTX_MSGS:]):
        r = m.get("role")
        raw_txt = str(m.get("content", "")).strip()
        if r not in ("user", "assistant") or not raw_txt:
            continue
        if r == "assistant":
            raw_txt, _ = strip_fake_receipts(raw_txt)
            if len(raw_txt) > 1200:
                raw_txt = raw_txt[:1200] + "\n...[trimmed for context]"
        elif len(raw_txt) > 1800:
            raw_txt = raw_txt[:1800] + "\n...[trimmed]"
        if not raw_txt:
            continue
        if kept and total_chars + len(raw_txt) > MAX_CTX_CHARS:
            break
        kept.append({"role": r, "content": raw_txt})
        total_chars += len(raw_txt)
    kept.reverse()
    return kept

def sanitize_messages_for_llm(messages):
    out = []
    for idx, m in enumerate(messages or []):
        if not isinstance(m, dict):
            continue
        role = m.get("role")
        if role == "system":
            if idx == 0:
                out.append(m)
            else:
                # Never keep mid-conversation system turns: Gemini extracts them and may end on a model turn (HTTP 400).
                txt = str(m.get("content") or "").strip()
                if txt:
                    out.append({"role": "user", "content": txt})
            continue
        if role == "assistant" and not m.get("tool_calls") and not str(m.get("content") or "").strip():
            continue
        if role == "user" and not str(m.get("content") or "").strip():
            continue
        out.append(m)
    # Gemini strictly rejects requests whose last non-system turn is a model/assistant turn.
    last_non_sys = next((m for m in reversed(out) if m.get("role") != "system"), None)
    if last_non_sys is None or last_non_sys.get("role") == "assistant":
        out.append({"role": "user", "content": "Continue and respond directly or call the appropriate tool."})
    return out

def call_llm(api_base, api_key, model, messages, provider="gemini", tool_choice="auto", allow_fast_429_retry=True):
    label = "Gemini"
    url = api_base.rstrip("/") + "/chat/completions"
    safe_messages = sanitize_messages_for_llm(messages)
    payload = {
        "model": model,
        "messages": safe_messages,
        "tools": TOOLS,
        "tool_choice": tool_choice,
        "temperature": 0.2,
    }
    body_bytes = json.dumps(payload).encode("utf-8")
    net_waits = [1.2, 2.5, 4.5, 7.5, 11.0]
    timeouts = [60, 75, 95, 115, 130, 130]
    empty_retried = False
    use_ipv4 = False
    max_attempts = len(net_waits) + 1
    for attempt in range(max_attempts):
        req = urllib.request.Request(
            url,
            data=body_bytes,
            headers={
                "Authorization": f"Bearer {api_key}",
                "Content-Type": "application/json",
                "Accept": "application/json",
                "Accept-Encoding": "gzip, identity",
                "Connection": "close",
                "User-Agent": "opencode-root-agent/8.5.0",
            },
            method="POST",
        )
        t_out = timeouts[min(attempt, len(timeouts) - 1)]
        try:
            with _maybe_ipv4(use_ipv4):
                with urllib.request.urlopen(req, timeout=t_out) as resp:
                    parsed = json.loads(_read_http_body(resp))
            if not (parsed.get("choices") or []) and not empty_retried:
                empty_retried = True
                print(white(f"  [i] {label} returned empty response — quick retry..."), flush=True)
                time.sleep(_jitter(1.0))
                continue
            return parsed
        except urllib.error.HTTPError as e:
            err_body = ""
            try:
                err_body = _read_http_body(e)[:450]
            except Exception:
                pass
            if e.code == 400 and tool_choice != "auto" and ("tool_choice" in err_body.lower() or "required" in err_body.lower()):
                return call_llm(api_base, api_key, model, safe_messages, provider, tool_choice="auto", allow_fast_429_retry=allow_fast_429_retry)
            if e.code == 400 and "model turn" in err_body.lower() and attempt == 0:
                fixed = list(safe_messages) + [{"role": "user", "content": "Respond clearly to the user request now."}]
                return call_llm(api_base, api_key, model, fixed, provider, tool_choice="auto", allow_fast_429_retry=allow_fast_429_retry)
            if e.code == 429:
                wait_hint = parse_retry_wait(err_body, e.headers)
                low_eb = err_body.lower()
                is_quota = any(k in low_eb for k in ("quota", "resource_exhausted", "limit: 0", "exceeded your current", "perday", "per_day", "billing"))
                # Fast-fail immediately on quota exhaustion, slow 429, or when backup Gemini keys exist!
                if allow_fast_429_retry and (not is_quota) and wait_hint <= 3.0 and attempt < 1:
                    wait_s = min(2.5, max(0.3, wait_hint))
                    print(white(f"  [i] {label} 429 rate limit — quick retry in {wait_s:.1f}s (1/1)..."), flush=True)
                    time.sleep(wait_s)
                    continue
                raise RuntimeError(f"{label} API HTTP 429: {err_body}")
            if e.code in (503, 504) and attempt < 1:
                print(white(f"  [i] {label} HTTP {e.code} busy — quick retry in 1.5s..."), flush=True)
                time.sleep(1.5)
                continue
            if e.code in (408, 500, 502) and attempt < 3:
                wait_s = _jitter(1.4 * (1.7 ** attempt))
                print(white(f"  [i] {label} HTTP {e.code} hiccup — retrying in {wait_s:.1f}s ({attempt + 1}/3)..."), flush=True)
                time.sleep(wait_s)
                continue
            raise RuntimeError(f"{label} API HTTP {e.code}: {err_body}")
        except (urllib.error.URLError, TimeoutError, socket.timeout, ConnectionError, BrokenPipeError, ssl.SSLError, http.client.HTTPException, OSError, json.JSONDecodeError) as e:
            if attempt < len(net_waits):
                w = _jitter(net_waits[attempt])
                err_lbl = _short_net_err(e)
                # Flip to IPv4-only on retry #2+ to bypass broken mobile carrier IPv6 routes on Termux
                if not use_ipv4 and attempt >= 1 and any(k in err_lbl for k in ("timed out", "DNS", "unreachable", "reset", "aborted", "closed")):
                    use_ipv4 = True
                    print(white(f"  [i] {label} connection glitch ({err_lbl}) — retrying over IPv4 in {w:.1f}s ({attempt + 1}/{len(net_waits)})..."), flush=True)
                else:
                    print(white(f"  [i] {label} connection glitch ({err_lbl}) — retrying in {w:.1f}s ({attempt + 1}/{len(net_waits)})..."), flush=True)
                time.sleep(w)
                continue
            raise RuntimeError(f"{label} network error after retries: {_short_net_err(e)}")
        except Exception as e:
            raise RuntimeError(f"{label} API error: {e}")

CURL_METER_LINE_RE = re.compile(
    r"^\s*(?:% Total\s+% Received|Dload\s+Upload|\d+\s+[0-9.kKmMgG]+\s+\d+\s+[0-9.kKmMgG]+.*(?:--:--:--|\d+:\d+:\d+))\s*"
)

APT_LOCK_RE = re.compile(
    r"(?:Waiting for cache lock|Could not get lock\s+\S+lock[^\n]*)(?:.*?held by process\s+(\d+)\s*\(([^)]+)\))?",
    re.IGNORECASE,
)

# Catches pasted commands where terminal stripped newlines (e.g. -ycurl, .jarcd, Downloadjava, .apkls)
SQUASHED_CMD_RE = re.compile(
    r"(?:"
    r"(?:^|\s)-y(?:curl|wget|cd|java|python3?|ls|mv|cp|mkdir|chmod|rm|pkg|apt|echo|cat|grep)\b"
    r"|\.(?:jar|apk|zip|tar|gz|sh|py)(?:cd|ls|mv|cp|java|python3?|curl|wget|chmod|echo|rm|mkdir)\b"
    r"|/(?:Download|Documents|sdcard|tmp)(?:java|python3?|curl|wget|ls|cd|cp|mv|rm|chmod|mkdir|echo)\b"
    r")",
    re.IGNORECASE,
)

def detect_squashed_command(cmd_str):
    if not cmd_str:
        return None
    m = SQUASHED_CMD_RE.search(cmd_str)
    if not m:
        return None
    return m.group(0).strip()

def _kill_proc_group(proc):
    try:
        if hasattr(os, "killpg") and proc.pid:
            os.killpg(proc.pid, signal.SIGKILL)
            return
    except Exception:
        pass
    try:
        proc.kill()
    except Exception:
        pass

def _shell_env(as_root=False):
    if as_root:
        return None
    env = os.environ.copy()
    env.setdefault("DEBIAN_FRONTEND", "noninteractive")
    env.setdefault("NEEDRESTART_MODE", "a")
    return env

def clean_shell_output(raw, limit=MAX_TOOL_OUT_CHARS):
    if not raw:
        return "(no output)"
    lines = []
    for ln in raw.splitlines():
        if "\r" in ln:
            parts = [p for p in ln.split("\r") if p.strip()]
            ln = parts[-1] if parts else ""
        lines.append(ln)
    kept = []
    meter_count = 0
    last_ln = None
    dup_skipped = 0
    for ln in lines:
        if CURL_METER_LINE_RE.match(ln):
            meter_count += 1
            continue
        if ln.strip() and ln.strip() == last_ln:
            dup_skipped += 1
            continue
        if dup_skipped > 0:
            kept.append(f"... [repeated {dup_skipped} more time(s)]")
            dup_skipped = 0
        kept.append(ln)
        if ln.strip():
            last_ln = ln.strip()
    if dup_skipped > 0:
        kept.append(f"... [repeated {dup_skipped} more time(s)]")
    if meter_count > 0 and kept:
        cleaned = "\n".join(kept).strip()
        raw = f"[curl progress omitted]\n{cleaned}" if cleaned else "\n".join(lines[-3:]).strip()
    else:
        raw = "\n".join(kept).strip()
    if not raw:
        return "(no output)"
    if len(raw) <= limit:
        return raw
    head_n = int(limit * 0.35)
    tail_n = limit - head_n
    omitted = len(raw) - limit
    return f"{raw[:head_n]}\n... [omitted {omitted} chars in middle] ...\n{raw[-tail_n:]}"

def _fallback_cwd(cwd):
    if cwd and os.path.isdir(cwd):
        return cwd, False
    fb = os.path.expanduser("~")
    if not fb or not os.path.isdir(fb):
        fb = "/tmp" if os.path.isdir("/tmp") else "/"
    return fb, True

def ensure_valid_cwd(st):
    fb, changed = _fallback_cwd(st.cwd)
    if changed:
        old = st.cwd
        st.cwd = fb
        print(yellow(f"  [i] Previous cwd '{old}' no longer exists; fell back to ~ ({fb})"), flush=True)
    return st.cwd

def exec_shell_cmd(command, cwd, as_root=False, stream=False):
    t0 = time.time()
    cwd, cwd_fell_back = _fallback_cwd(cwd)
    if cwd_fell_back:
        print(yellow(f"  [i] Previous cwd no longer exists; fell back to ~ ({cwd})"), flush=True)
    shell_bin = shutil.which("bash") or "/bin/sh"
    if as_root:
        if os.geteuid() == 0:
            argv = [shell_bin, "-c", command]
        else:
            su_bin = shutil.which("su")
            if not su_bin:
                return 127, "su binary not found on PATH (device may not be rooted).", 0
            argv = [su_bin, "-c", command]
    else:
        argv = [shell_bin, "-c", command]
    run_env = _shell_env(as_root=as_root)
    try:
        if stream:
            proc = subprocess.Popen(
                argv,
                cwd=cwd,
                env=run_env,
                stdout=subprocess.PIPE,
                stderr=subprocess.STDOUT,
                text=True,
                bufsize=1,
                shell=False,
                start_new_session=True,
            )
            collected = []
            printed = 0
            meter_skipped = 0
            last_printed_ln = None
            dup_repeat_count = 0
            lock_hits = 0
            lock_pid = ""
            lock_proc = ""
            try:
                assert proc.stdout is not None
                for raw_ln in proc.stdout:
                    collected.append(raw_ln)
                    ln = raw_ln.rstrip("\n")
                    if "\r" in ln:
                        parts = [p for p in ln.split("\r") if p.strip()]
                        ln = parts[-1] if parts else ""
                    s_ln = ln.strip()
                    if not s_ln:
                        continue
                    if CURL_METER_LINE_RE.match(ln):
                        meter_skipped += 1
                        continue
                    lm = APT_LOCK_RE.search(s_ln)
                    if lm:
                        lock_hits += 1
                        if lm.group(1):
                            lock_pid = lm.group(1)
                        if lm.group(2):
                            lock_proc = lm.group(2)
                        if lock_hits >= 3:
                            _kill_proc_group(proc)
                            try:
                                proc.wait(timeout=3)
                            except Exception:
                                pass
                            holder = f"PID {lock_pid} ({lock_proc or 'apt'})" if lock_pid else "another apt/pkg process"
                            print(yellow(f"   [!] Stopped early: apt/dpkg lock is held by {holder} (avoiding 300s hang)."), flush=True)
                            hint = (
                                f"APT_LOCK_CONFLICT: dpkg/apt lock is held by {holder}. "
                                "Killed waiting apt process cleanly so no orphan lock was left. "
                                "DO NOT retry pkg install blindly! First check 'command -v java curl' — "
                                "if already installed, skip pkg completely and continue with the next command. "
                                + (f"If still missing, check whether {holder} is stuck with 'ps -p {lock_pid} -o pid,etime,cmd'." if lock_pid else "Otherwise check running apt/dpkg processes.")
                            )
                            return 75, clean_shell_output("".join(collected)) + "\n" + hint, int((time.time() - t0) * 1000)
                    if s_ln == last_printed_ln:
                        dup_repeat_count += 1
                        continue
                    if dup_repeat_count > 0:
                        print(dim(f"   [repeated {dup_repeat_count} more time(s)]"), flush=True)
                        dup_repeat_count = 0
                    if printed < 80:
                        print(white(f"   {ln}"), flush=True)
                        printed += 1
                    last_printed_ln = s_ln
                    if time.time() - t0 > 300:
                        _kill_proc_group(proc)
                        return 124, clean_shell_output("".join(collected)) + "\nCommand timed out after 300s", int((time.time() - t0) * 1000)
                if dup_repeat_count > 0:
                    print(dim(f"   [repeated {dup_repeat_count} more time(s)]"), flush=True)
                rc = proc.wait(timeout=30)
            except KeyboardInterrupt:
                _kill_proc_group(proc)
                raise
            except subprocess.TimeoutExpired:
                _kill_proc_group(proc)
                return 124, clean_shell_output("".join(collected)) + "\nCommand timed out after 300s", int((time.time() - t0) * 1000)
            if meter_skipped > 0:
                print(dim(f"   [curl progress omitted: {meter_skipped} lines]"), flush=True)
            if printed >= 80:
                print(dim("   ... [additional live output captured for AI]"), flush=True)
            ms = int((time.time() - t0) * 1000)
            return rc, clean_shell_output("".join(collected)), ms

        proc = subprocess.Popen(
            argv,
            cwd=cwd,
            env=run_env,
            stdout=subprocess.PIPE,
            stderr=subprocess.STDOUT,
            text=True,
            shell=False,
            start_new_session=True,
        )
        try:
            out_txt, _ = proc.communicate(timeout=300)
        except subprocess.TimeoutExpired:
            _kill_proc_group(proc)
            return 124, "Command timed out after 300s", int((time.time() - t0) * 1000)
        ms = int((time.time() - t0) * 1000)
        return proc.returncode, clean_shell_output(out_txt or ""), ms
    except KeyboardInterrupt:
        raise
    except Exception as e:
        return 1, f"Execution error: {e}", int((time.time() - t0) * 1000)

def tool_read_file(cwd, args):
    path = resolve_path(cwd, args.get("path", ""))
    try:
        start = int(args.get("start_line") or 1)
    except Exception:
        start = 1
    end_raw = args.get("end_line")
    try:
        end = int(end_raw) if end_raw is not None and str(end_raw).strip() != "" else None
    except Exception:
        end = None
    start = max(1, start)
    if not os.path.exists(path):
        return False, f"File not found: {path}", ""
    if os.path.isdir(path):
        return False, f"Path is a directory (use list_dir): {path}", ""
    try:
        with open(path, "r", encoding="utf-8", errors="replace") as f:
            lines = f.readlines()
    except PermissionError:
        return False, f"Permission denied: {path} (use run_root with user y/n approval if needed)", ""
    except Exception as e:
        return False, f"Read error: {e}", ""
    total = len(lines)
    stop = min(total, end) if end is not None else total
    slice_lines = lines[start - 1:stop]
    formatted = "".join(f"{idx}: {ln}" for idx, ln in enumerate(slice_lines, start=start))
    if len(formatted) > MAX_FILE_READ_CHARS:
        formatted = formatted[:MAX_FILE_READ_CHARS] + f"\n... [truncated at {MAX_FILE_READ_CHARS} chars; total lines={total}]"
    return True, formatted or "(empty file)", f"{path} (lines {start}-{stop} of {total})"

def tool_write_file(cwd, args, tmp_dir, session):
    path = resolve_path(cwd, args.get("path", ""))
    content = args.get("content")
    if content is None:
        return False, "Missing 'content' argument.", ""
    content = str(content)
    save_backup_checkpoint(tmp_dir, session, path)
    try:
        os.makedirs(os.path.dirname(path) or ".", exist_ok=True)
        with open(path, "w", encoding="utf-8") as f:
            f.write(content)
    except PermissionError:
        return False, f"Permission denied writing {path} (use run_root with user y/n approval if needed)", ""
    except Exception as e:
        return False, f"Write error: {e}", ""
    n_lines = content.count("\n") + (1 if content and not content.endswith("\n") else 0)
    return True, f"Wrote {len(content)} bytes ({n_lines} lines) to {path} [checkpoint saved]", f"{path} (+{n_lines} lines)"

def tool_edit_file(cwd, args, tmp_dir, session):
    path = resolve_path(cwd, args.get("path", ""))
    old_text = str(args.get("old_text") or "")
    new_text = str(args.get("new_text") or "")
    if not old_text:
        return False, "Missing 'old_text' argument.", None
    if not os.path.exists(path):
        return False, f"File not found: {path}", None
    try:
        with open(path, "r", encoding="utf-8", errors="replace") as f:
            src = f.read()
    except PermissionError:
        return False, f"Permission denied reading {path}", None
    count = src.count(old_text)
    if count == 0:
        first_old = next((ln.strip() for ln in old_text.splitlines() if ln.strip()), "")
        hint = ""
        if first_old:
            src_lines = [ln.strip() for ln in src.splitlines() if ln.strip()]
            near = difflib.get_close_matches(first_old, src_lines, n=1, cutoff=0.45)
            if near:
                hint = f" Closest line: '{near[0][:100]}'. Read file with read_file and retry exact match."
        return False, f"old_text not found in {path}.{hint}", None
    if count > 1:
        return False, f"old_text matched {count} times in {path}; provide more context for a unique match.", None
    save_backup_checkpoint(tmp_dir, session, path)
    updated = src.replace(old_text, new_text, 1)
    try:
        with open(path, "w", encoding="utf-8") as f:
            f.write(updated)
    except PermissionError:
        return False, f"Permission denied writing {path}", None
    return True, f"Updated {path} (1 replacement, checkpoint saved).", (src, updated, path)

def tool_multi_edit(cwd, args, tmp_dir, session):
    path = resolve_path(cwd, args.get("path", ""))
    edits = args.get("edits")
    if not isinstance(edits, list) or not edits:
        return False, "Missing or empty 'edits' array.", None
    if len(edits) > 25:
        return False, "Too many edits in one call (max 25).", None
    if not os.path.exists(path):
        return False, f"File not found: {path}", None
    try:
        with open(path, "r", encoding="utf-8", errors="replace") as f:
            src = f.read()
    except PermissionError:
        return False, f"Permission denied reading {path}", None
    updated = src
    for idx, item in enumerate(edits, start=1):
        if not isinstance(item, dict):
            return False, f"Edit #{idx} must be an object with old_text and new_text.", None
        old_text = str(item.get("old_text") or "")
        new_text = str(item.get("new_text") or "")
        if not old_text:
            return False, f"Edit #{idx} is missing 'old_text'. No changes applied.", None
        cnt = updated.count(old_text)
        if cnt == 0:
            first_old = next((ln.strip() for ln in old_text.splitlines() if ln.strip()), "")
            hint = ""
            if first_old:
                src_lines = [ln.strip() for ln in updated.splitlines() if ln.strip()]
                near = difflib.get_close_matches(first_old, src_lines, n=1, cutoff=0.45)
                if near:
                    hint = f" Closest line: '{near[0][:100]}'."
            return False, f"Atomic reject: edit #{idx} old_text not found in {path}.{hint} No changes applied.", None
        if cnt > 1:
            return False, f"Atomic reject: edit #{idx} matched {cnt} times in {path}; add more context. No changes applied.", None
        updated = updated.replace(old_text, new_text, 1)
    save_backup_checkpoint(tmp_dir, session, path)
    try:
        with open(path, "w", encoding="utf-8") as f:
            f.write(updated)
    except PermissionError:
        return False, f"Permission denied writing {path}", None
    return True, f"Applied {len(edits)} atomic edits to {path} (1 checkpoint saved).", (src, updated, path)

PLAN_STATUS_VALID = {"pending", "in_progress", "done", "blocked"}

def format_todo_plan(plan):
    if not isinstance(plan, list) or not plan:
        return "(no active plan steps)"
    icons = {"done": "[✓]", "in_progress": "[~]", "blocked": "[!]", "pending": "[ ]"}
    done_cnt = sum(1 for it in plan if str(it.get("status", "pending")) == "done")
    total = len(plan)
    bar_w = 12
    filled = int(round((done_cnt / float(total)) * bar_w)) if total > 0 else 0
    bar = "#" * filled + "-" * (bar_w - filled)
    lines = [f"Plan progress: [{bar}] {done_cnt}/{total} done"]
    for idx, it in enumerate(plan, start=1):
        st_lbl = str(it.get("status") or "pending")
        title = str(it.get("title") or "").strip()
        lines.append(f"  {idx}. {icons.get(st_lbl, '[ ]')} {title} ({st_lbl})")
    return "\n".join(lines)

def tool_todo_plan(st, args):
    action = str(args.get("action") or "show").strip().lower()
    if action == "set":
        raw_steps = args.get("steps")
        if not isinstance(raw_steps, list) or not raw_steps:
            return False, "todo_plan action=set requires a non-empty 'steps' array."
        new_plan = []
        for idx, it in enumerate(raw_steps[:20], start=1):
            if isinstance(it, str):
                title = it.strip()
                st_lbl = "pending"
            elif isinstance(it, dict):
                title = str(it.get("title") or "").strip()
                st_lbl = str(it.get("status") or "pending").strip().lower()
            else:
                continue
            if not title:
                continue
            if st_lbl not in PLAN_STATUS_VALID:
                st_lbl = "pending"
            new_plan.append({"id": idx, "title": title[:160], "status": st_lbl})
        if not new_plan:
            return False, "No valid plan steps provided."
        st.data["plan"] = new_plan
        save_history(st.hist_path, st.data)
        return True, format_todo_plan(new_plan)
    if action == "update":
        plan = list(st.data.get("plan") or [])
        if not plan:
            return False, "Plan is empty — call todo_plan action=set first."
        try:
            sid = int(args.get("step_id") or 0)
        except (ValueError, TypeError):
            sid = 0
        st_lbl = str(args.get("status") or "").strip().lower()
        if sid < 1 or sid > len(plan):
            return False, f"Invalid step_id={sid} (valid: 1..{len(plan)})."
        if st_lbl not in PLAN_STATUS_VALID:
            return False, f"Invalid status='{st_lbl}' (use: pending, in_progress, done, blocked)."
        plan[sid - 1]["status"] = st_lbl
        st.data["plan"] = plan
        save_history(st.hist_path, st.data)
        return True, format_todo_plan(plan)
    if action == "clear":
        st.data["plan"] = []
        save_history(st.hist_path, st.data)
        return True, "Cleared active task plan."
    return True, format_todo_plan(st.data.get("plan") or [])

def _git_run(cwd, git_args, timeout=12):
    r = subprocess.run(["git"] + git_args, cwd=cwd, stdout=subprocess.PIPE, stderr=subprocess.PIPE, text=True, timeout=timeout)
    return r.returncode, (r.stdout or "").strip(), (r.stderr or "").strip()

def tool_git_ops(st, cwd, args, tmp_dir, session):
    if not shutil.which("git"):
        return False, "git is not installed on this device.", "no git"
    action = str(args.get("action") or "status").strip().lower()
    allowed = {"status", "diff", "log", "branch", "checkpoint", "restore_file"}
    if action not in allowed:
        return False, f"Blocked/unsupported git_ops action '{action}'. Allowed: status, diff, log, branch, checkpoint, restore_file.", "blocked"
    repo_raw = str(args.get("repo_path") or "").strip()
    if repo_raw.startswith("-"):
        return False, "Invalid repo_path starting with '-' (flag injection blocked).", "blocked"
    target_cwd = resolve_path(cwd, repo_raw) if repo_raw else cwd
    if not target_cwd or not os.path.isdir(target_cwd):
        return False, f"repo_path is not an existing directory: {target_cwd}", "no dir"
    rc_top, top_out, _ = _git_run(target_cwd, ["rev-parse", "--show-toplevel"])
    if rc_top != 0 or not top_out:
        return False, f"Not inside a git repository: {target_cwd}", "no repo"
    rel_path = str(args.get("path") or "").strip()
    if rel_path.startswith("-"):
        return False, "Invalid path starting with '-' (flag injection blocked).", "blocked"
    if rel_path:
        abs_check = resolve_path(target_cwd, rel_path)
        top_abs = os.path.realpath(top_out)
        if not (os.path.realpath(abs_check) == top_abs or os.path.realpath(abs_check).startswith(top_abs + os.sep)):
            return False, f"Path escapes git repository: {rel_path}", "blocked"
        rel_path = os.path.relpath(abs_check, target_cwd)
    try:
        if action == "status":
            rc, out, err = _git_run(target_cwd, ["status", "--short", "--branch"])
            body = out or err or "(clean)"
            return rc == 0, body[:MAX_TOOL_OUT_CHARS], f"status ({len(body.splitlines())} lines)"
        if action == "branch":
            rc, out, err = _git_run(target_cwd, ["branch", "-vv"])
            body = out or err or "(no branches)"
            return rc == 0, body[:MAX_TOOL_OUT_CHARS], "branches"
        if action == "log":
            try:
                lim = max(1, min(int(args.get("limit") or 10), 30))
            except (ValueError, TypeError):
                lim = 10
            rc, out, err = _git_run(target_cwd, ["log", f"-n{lim}", "--oneline", "--decorate"])
            body = out or err or "(no commits yet)"
            return rc == 0, body[:MAX_TOOL_OUT_CHARS], f"log (-n{lim})"
        if action == "diff":
            g_args = ["diff", "--stat=80", "--no-color"]
            g_full = ["diff", "--no-color"]
            if rel_path:
                g_args.extend(["--", rel_path])
                g_full.extend(["--", rel_path])
            rc1, stat_out, err1 = _git_run(target_cwd, g_args)
            rc2, full_out, err2 = _git_run(target_cwd, g_full)
            if rc1 != 0 and rc2 != 0:
                return False, err2 or err1 or "git diff failed", "diff err"
            if not full_out:
                return True, "(no unstaged changes)", "clean diff"
            combined = ((stat_out + "\n\n") if stat_out else "") + full_out
            if len(combined) > MAX_TOOL_OUT_CHARS:
                combined = combined[:MAX_TOOL_OUT_CHARS] + "\n...[diff truncated]"
            return True, combined, f"diff ({len(full_out.splitlines())} lines)"
        if action == "checkpoint":
            if st.no_exec:
                return True, "PLAN_ONLY: git checkpoint skipped (--no-exec).", "skipped"
            msg = f"tbrowser-checkpoint-{session}-{now_iso()}"
            rc, sha, err = _git_run(target_cwd, ["stash", "create", msg])
            if rc != 0:
                return False, err or "git stash create failed", "err"
            if not sha:
                return True, "Working tree is clean (no uncommitted changes to snapshot).", "clean"
            cps = list(st.data.get("git_checkpoints") or [])
            cps.append({"sha": sha, "msg": msg, "ts": now_iso()})
            st.data["git_checkpoints"] = cps[-15:]
            save_history(st.hist_path, st.data)
            return True, f"Created non-destructive snapshot commit {sha[:12]} ({msg}) — working tree untouched.", f"snap {sha[:10]}"
        if action == "restore_file":
            if not rel_path:
                return False, "git_ops restore_file requires 'path'.", "missing path"
            if st.no_exec:
                return True, f"PLAN_ONLY: restore_file skipped for {rel_path}.", "skipped"
            abs_p = resolve_path(target_cwd, rel_path)
            if os.path.isfile(abs_p):
                save_backup_checkpoint(tmp_dir, session, abs_p)
            rc, _, err = _git_run(target_cwd, ["checkout", "--", rel_path])
            if rc != 0:
                return False, err or f"Failed to restore {rel_path}", "err"
            return True, f"Restored {rel_path} from HEAD (previous version saved in undo stack).", f"restored {rel_path}"
    except subprocess.TimeoutExpired:
        return False, f"git {action} timed out.", "timeout"
    except Exception as e:
        return False, f"git {action} error: {e}", "err"
    return False, "Unhandled git_ops action.", "err"

def tool_verify_project(cwd, args):
    target_raw = str(args.get("path") or ".").strip()
    target = resolve_path(cwd, target_raw)
    try:
        max_files = max(1, min(int(args.get("max_files") or 60), 150))
    except (ValueError, TypeError):
        max_files = 60
    if not os.path.exists(target):
        return False, f"Path not found: {target}", "missing"
    files_to_check = []
    if os.path.isfile(target):
        files_to_check.append(target)
    else:
        for root, dirs, fnames in os.walk(target):
            dirs[:] = sorted(d for d in dirs if d not in SKIP_DIRS)
            for fn in sorted(fnames):
                ext = os.path.splitext(fn)[1].lower()
                if ext in AUTO_VERIFY_EXTS:
                    files_to_check.append(os.path.join(root, fn))
                    if len(files_to_check) >= max_files:
                        break
            if len(files_to_check) >= max_files:
                break
    checked = 0
    all_issues = []
    for fp in files_to_check:
        ext = os.path.splitext(fp)[1].lower()
        try:
            if os.path.getsize(fp) > MAX_INSPECT_FILE_BYTES:
                continue
            with open(fp, "r", encoding="utf-8", errors="replace") as f:
                txt = f.read()
        except Exception:
            continue
        checked += 1
        for sev, cat, ip, ln, msg_i in _check_file_syntax(fp, ext, txt):
            rel = os.path.relpath(ip, cwd) if ip.startswith(cwd) else ip
            all_issues.append(f"[{sev}] {rel}:{ln} — {msg_i}")
    # Also surface detected project type & suggested test runners (without running untrusted code)
    hints = []
    if os.path.isdir(target):
        if os.path.isfile(os.path.join(target, "package.json")):
            hints.append("Node project (package.json)")
        if os.path.isfile(os.path.join(target, "pyproject.toml")) or os.path.isfile(os.path.join(target, "requirements.txt")):
            hints.append("Python project")
        if os.path.isfile(os.path.join(target, "build.gradle.kts")) or os.path.isfile(os.path.join(target, "build.gradle")):
            hints.append("Gradle/Android project")
        if os.path.isfile(os.path.join(target, "Cargo.toml")):
            hints.append("Rust project (Cargo.toml)")
    header = f"VERIFY_PROJECT: checked {checked} file(s) in {target}"
    if hints:
        header += f" | detected: {', '.join(hints)}"
    if not all_issues:
        return True, header + "\nSTATUS=PASS — 0 syntax errors found.", f"{checked} ok, 0 err"
    out = header + f"\nSTATUS=FAIL — {len(all_issues)} issue(s):\n" + "\n".join(all_issues[:40])
    if len(all_issues) > 40:
        out += f"\n... (+{len(all_issues) - 40} more issues)"
    return False, out, f"{checked} checked, {len(all_issues)} fail"

def export_session_markdown(st, out_path_raw=""):
    default_name = f"tbrowser_session_{st.session}_{datetime.datetime.now().strftime('%Y%m%d_%H%M%S')}.md"
    out_path = resolve_path(st.cwd, out_path_raw) if out_path_raw else os.path.join(st.tmp_dir, default_name)
    if os.path.isdir(out_path):
        out_path = os.path.join(out_path, default_name)
    lines = [
        f"# OpenCode Root Agent Session: `{st.session}`",
        f"- Exported: `{now_iso()}`",
        f"- Model: `{st.provider}/{st.model}`",
        f"- CWD: `{st.cwd}`",
        f"- Messages: `{len(st.data.get('messages') or [])}`",
        "",
    ]
    pins = st.data.get("pins") or []
    if pins:
        lines.append("## Pinned Memory")
        for i, p in enumerate(pins, start=1):
            lines.append(f"{i}. {p}")
        lines.append("")
    plan = st.data.get("plan") or []
    if plan:
        lines.append("## Active Plan")
        lines.append(format_todo_plan(plan))
        lines.append("")
    lines.append("## Transcript")
    for m in st.data.get("messages") or []:
        role = str(m.get("role") or "?").upper()
        ts = str(m.get("ts") or "")
        body = str(m.get("content") or "").strip()
        lines.append(f"### {role} ({ts})")
        lines.append(body)
        acts = m.get("actions") or []
        if acts:
            lines.append("")
            lines.append("Actions: " + ", ".join(str(a) for a in acts[:20]))
        lines.append("")
    _write_secure(out_path, "\n".join(lines))
    return out_path

def tool_list_dir(cwd, args):
    path = resolve_path(cwd, args.get("path", "."))
    if not os.path.isdir(path):
        return False, f"Not a directory: {path}", ""
    try:
        entries = sorted(os.listdir(path))
    except PermissionError:
        return False, f"Permission denied listing {path} (use run_root if needed)", ""
    rows = []
    for name in entries[:200]:
        full = os.path.join(path, name)
        if os.path.isdir(full):
            rows.append(f"[DIR]  {name}/")
        else:
            try:
                rows.append(f"[FILE] {name} ({os.path.getsize(full)} B)")
            except Exception:
                rows.append(f"[FILE] {name}")
    if len(entries) > 200:
        rows.append(f"... ({len(entries) - 200} more entries)")
    return True, "\n".join(rows) or "(empty directory)", f"{path} ({len(entries)} items)"

def tool_search_files(cwd, args):
    pattern = str(args.get("pattern") or "")
    target = resolve_path(cwd, args.get("path", "."))
    if not pattern:
        return False, "Missing 'pattern' argument.", ""
    try:
        rx = re.compile(pattern, re.IGNORECASE)
        use_rx = True
    except re.error:
        use_rx = False
    hits = []
    if os.path.isfile(target):
        files_iter = [target]
    elif os.path.isdir(target):
        files_iter = []
        for root, dirs, files in os.walk(target):
            dirs[:] = sorted(d for d in dirs if d not in SKIP_DIRS)
            for fn in sorted(files):
                files_iter.append(os.path.join(root, fn))
                if len(files_iter) > 3500:
                    break
            if len(files_iter) > 3500:
                break
    else:
        return False, f"Path not found: {target}", ""

    for fp in files_iter:
        if len(hits) >= MAX_SEARCH_HITS:
            break
        try:
            if os.path.getsize(fp) > 1024 * 1024:
                continue
            with open(fp, "rb") as bf:
                if b"\x00" in bf.read(512):
                    continue
            with open(fp, "r", encoding="utf-8", errors="ignore") as f:
                for ln_no, line in enumerate(f, start=1):
                    if rx.search(line) if use_rx else (pattern.lower() in line.lower()):
                        rel = os.path.relpath(fp, cwd) if target.startswith(cwd) else fp
                        hits.append(f"{rel}:{ln_no}: {line.rstrip()[:160]}")
                        if len(hits) >= MAX_SEARCH_HITS:
                            break
        except Exception:
            continue
    return True, "\n".join(hits) or f"No matches for '{pattern}'", f"{len(hits)} hit(s)"

def tool_glob_files(cwd, args):
    pattern = str(args.get("pattern") or "").strip()
    base = resolve_path(cwd, args.get("path", "."))
    if not pattern:
        return False, "Missing 'pattern' argument.", ""
    if not os.path.isdir(base):
        return False, f"Not a directory: {base}", ""
    pat_norm = pattern.lstrip("./")
    matches = []
    for root, dirs, files in os.walk(base):
        dirs[:] = sorted(d for d in dirs if d not in SKIP_DIRS)
        for fn in sorted(files):
            fp = os.path.join(root, fn)
            rel = os.path.relpath(fp, base).replace(os.sep, "/")
            if (
                fnmatch.fnmatch(rel, pat_norm)
                or fnmatch.fnmatch(fn, pat_norm)
                or (pat_norm.startswith("**/") and fnmatch.fnmatch(rel, pat_norm[3:]))
            ):
                matches.append(rel)
                if len(matches) >= MAX_GLOB_HITS:
                    break
        if len(matches) >= MAX_GLOB_HITS:
            break
    out = "\n".join(matches) or f"No files matched '{pattern}'"
    return True, out, f"{len(matches)} file(s)"

def tool_fetch_url(args, blocked_port):
    url = str(args.get("url") or "").strip()
    method = str(args.get("method") or "GET").strip().upper()
    if method not in ("GET", "HEAD"):
        method = "GET"
    try:
        max_chars = max(200, min(12000, int(args.get("max_chars") or 3500)))
    except Exception:
        max_chars = 3500
    parsed = urllib.parse.urlparse(url)
    if parsed.scheme not in ("http", "https") or not parsed.hostname:
        return False, f"Invalid URL (http/https required): {url}", ""
    host_l = parsed.hostname.lower()
    port = parsed.port or (443 if parsed.scheme == "https" else 80)
    if host_l in ("127.0.0.1", "localhost", "::1") and str(port) in (str(blocked_port), "8765"):
        return False, f"BLOCKED: -r standalone mode prohibits accessing local tbrowser server (:{port}).", ""
    req = urllib.request.Request(url, method=method, headers={"User-Agent": "opencode-root-agent/8.0"})
    try:
        with urllib.request.urlopen(req, timeout=15) as resp:
            status = resp.status
            ct = resp.headers.get("Content-Type", "")
            if method == "HEAD":
                hdrs = "\n".join(f"{k}: {v}" for k, v in list(resp.headers.items())[:25])
                return True, f"HTTP {status}\n{hdrs}", f"HTTP {status}"
            body = resp.read(max_chars * 2).decode("utf-8", errors="replace")
            if "html" in ct.lower():
                body = re.sub(r"<(script|style)[^>]*>.*?</\1>", " ", body, flags=re.DOTALL | re.IGNORECASE)
                body = re.sub(r"<[^>]+>", " ", body)
                body = re.sub(r"\s+", " ", body).strip()
            return True, f"HTTP {status} ({ct})\n{clip_text(body, max_chars)}", f"HTTP {status} ({len(body)} chars)"
    except urllib.error.HTTPError as e:
        return False, f"HTTP {e.code}: {e.reason}", f"HTTP {e.code}"
    except Exception as e:
        return False, f"Fetch error: {e}", ""

def _parse_api_keys(*raw_vals):
    out = []
    seen = set()
    for rv in raw_vals:
        for tok in re.split(r"[,;\s\r\n]+", str(rv or "")):
            k = tok.strip().strip('"').strip("'")
            if k and k not in seen:
                seen.add(k)
                out.append(k)
    return out

def _key_fp(k):
    return hashlib.sha256((k or "").encode("utf-8")).hexdigest()[:10]

def _mask_key(k):
    if not k:
        return "(not set)"
    return "****" if len(k) <= 8 else k[:6] + "********"

class AgentState:
    def __init__(self):
        self.provider = "gemini"
        self.api_keys = _parse_api_keys(
            os.environ.get("TB_RA_API_KEYS", ""),
            os.environ.get("TB_RA_API_KEY", ""),
            os.environ.get("GEMINI_API_KEYS", ""),
            os.environ.get("GEMINI_API_KEY", ""),
        )
        self.key_idx = 0
        self.api_key = self.api_keys[0] if self.api_keys else ""
        d_base = "https://generativelanguage.googleapis.com/v1beta/openai"
        d_model = "gemini-4-hydrogen"
        self.api_base = os.environ.get("TB_RA_BASE", d_base).strip() or d_base
        self.model = os.environ.get("TB_RA_MODEL", d_model).strip() or d_model
        self.session = sanitize_session(os.environ.get("TB_RA_SESSION", "default"))
        self.tmp_dir = os.environ.get("TB_RA_TMP", "/tmp").strip() or "/tmp"
        self.cwd = resolve_path(os.getcwd(), os.environ.get("TB_RA_CWD", os.getcwd()))
        if not os.path.isdir(self.cwd):
            self.cwd = os.getcwd()
        self.auto_yes = os.environ.get("TB_RA_YES", "0") == "1"
        self.auto_root = os.environ.get("TB_RA_YES_ROOT", "0") == "1"
        self.no_exec = os.environ.get("TB_RA_NOEXEC", "0") == "1"
        self.reset = os.environ.get("TB_RA_NEW", "0") == "1"
        self.show_thinking = os.environ.get("TB_RA_THINK", "1") != "0"
        self.cwd_explicit = os.environ.get("TB_RA_CWD_EXPLICIT", "0") == "1"
        self.inspect_mode = os.environ.get("TB_RA_INSPECT", "0") == "1"
        self.inspect_root = os.environ.get("TB_RA_INSPECT_ROOT", "").strip()
        try:
            _id = int(os.environ.get("TB_RA_INSPECT_DEPTH", "0").strip() or "0")
            self.inspect_depth = max(0, min(_id, 8))
        except ValueError:
            self.inspect_depth = 0
        self.blocked_port = os.environ.get("TB_RA_BLOCKED_PORT", "8765").strip() or "8765"
        raw_steps = os.environ.get("TB_RA_STEPS", "0").strip().lower()
        if raw_steps in ("", "0", "none", "inf", "unlimited", "nolimit"):
            self.max_steps = 0
        else:
            try:
                parsed_steps = int(raw_steps)
                self.max_steps = parsed_steps if parsed_steps > 0 else 0
            except ValueError:
                self.max_steps = 0
        os.makedirs(self.tmp_dir, exist_ok=True)
        self.hist_path = os.path.join(self.tmp_dir, f"tbrowser_root_agent_history_{self.session}.json")
        self.log_path = os.path.join(self.tmp_dir, f"tbrowser_root_agent_prompts_{self.session}.log")
        self.cooldown_path = os.path.join(self.tmp_dir, "tbrowser_model_cooldown.json")
        self.model_explicit = os.environ.get("TB_RA_MODEL_EXPLICIT", "0") == "1"
        self.data = load_history(self.hist_path, self.session, self.reset)
        self.total_tokens = 0
        self.models_cache = {}
        self._skip_cooled_startup_model()

    def _load_cooldowns(self):
        try:
            if not os.path.isfile(self.cooldown_path):
                return {}
            raw = json.load(open(self.cooldown_path, "r", encoding="utf-8"))
            if not isinstance(raw, dict):
                return {}
            now_t = time.time()
            return {str(k): float(v) for k, v in raw.items() if isinstance(v, (int, float)) and float(v) > now_t}
        except Exception:
            return {}

    def _mark_cooldown(self, key_str, target, seconds):
        try:
            cd = self._load_cooldowns()
            ck = f"gemini:{_key_fp(key_str)}:{target}" if key_str else f"gemini:{target}"
            cd[ck] = time.time() + max(5.0, float(seconds))
            _write_secure(self.cooldown_path, json.dumps(cd))
        except Exception:
            pass

    def _is_cooled(self, key_str, model, cd_map=None):
        cd = cd_map if cd_map is not None else self._load_cooldowns()
        now_t = time.time()
        if key_str:
            fp = _key_fp(key_str)
            if cd.get(f"gemini:{fp}:__auth__", 0.0) > now_t:
                return True
            if cd.get(f"gemini:{fp}:{model}", 0.0) > now_t:
                return True
        if cd.get(f"gemini:{model}", 0.0) > now_t:
            return True
        return False

    def _skip_cooled_startup_model(self):
        if not self.api_keys:
            return
        cd = self._load_cooldowns()
        cur_k = self.api_keys[self.key_idx]
        if not self._is_cooled(cur_k, self.model, cd):
            return
        now_t = time.time()
        fp = _key_fp(cur_k)
        rem = int(max(1, max(
            cd.get(f"gemini:{fp}:{self.model}", now_t),
            cd.get(f"gemini:{fp}:__auth__", now_t),
            cd.get(f"gemini:{self.model}", now_t),
        ) - now_t))
        # Prefer healthy backup Gemini key on the SAME strong model before downgrading model!
        for ki, cand_k in enumerate(self.api_keys):
            if not self._is_cooled(cand_k, self.model, cd):
                old_ki = self.key_idx
                self.key_idx = ki
                self.api_key = cand_k
                print(yellow(f"  [i] Skipping cooled-down key #{old_ki+1} ({_mask_key(cur_k)}) on '{self.model}' ({rem}s left) -> starting on key #{ki+1} ({_mask_key(cand_k)})"), flush=True)
                return
        if self.model_explicit:
            return
        for cand in GEMINI_FALLBACK_PRIORITY:
            if cand == self.model:
                continue
            for ki, cand_k in enumerate(self.api_keys):
                if not self._is_cooled(cand_k, cand, cd):
                    print(yellow(f"  [i] Skipping cooled-down 'gemini/{self.model}' ({rem}s left) -> starting on key #{ki+1} / '{cand}'"), flush=True)
                    self.key_idx = ki
                    self.api_key = cand_k
                    self.model = cand
                    return

    def print_key_pool(self):
        if not self.api_keys:
            print(dim("  (no Gemini keys configured)"))
            return
        cd = self._load_cooldowns()
        now_t = time.time()
        for i, k in enumerate(self.api_keys):
            fp = _key_fp(k)
            tag = "active" if i == self.key_idx else ("primary" if i == 0 else "backup")
            cools = []
            auth_rem = int(cd.get(f"gemini:{fp}:__auth__", 0.0) - now_t)
            if auth_rem > 0:
                cools.append(f"auth {auth_rem}s")
            for ck, cv in cd.items():
                if ck.startswith(f"gemini:{fp}:") and not ck.endswith(":__auth__"):
                    rem = int(cv - now_t)
                    if rem > 0:
                        mdl_nm = ck.split(":", 2)[2]
                        cools.append(f"{mdl_nm} {rem}s")
            st_lbl = yellow("⚠ " + ", ".join(cools)) if cools else green("ready")
            print(white(f"  #{i+1} [{tag}] {_mask_key(k)}  ") + st_lbl)

MAX_ATTACH_BYTES = 262144
MAX_ATTACH_CHARS = 24000
MAX_TOTAL_ATTACH_CHARS = 48000

def _fmt_bytes(n):
    if n < 1024:
        return f"{n} B"
    if n < 1024 * 1024:
        return f"{n / 1024.0:.1f} KB"
    return f"{n / (1024.0 * 1024.0):.1f} MB"

def _parse_attach_env(raw):
    if not raw:
        return []
    return [p.strip() for p in raw.split("\x1e") if p.strip()]

def load_attachments(raw_paths, cwd):
    # Read attached files safely. Returns (ok, block_text, summary_tags, err_msg).
    if not raw_paths:
        return True, "", [], ""
    sections = []
    tags = []
    total_chars = 0
    for raw_p in raw_paths:
        expanded = os.path.expanduser(raw_p)
        abs_p = expanded if os.path.isabs(expanded) else os.path.abspath(os.path.join(cwd, expanded))
        if not os.path.exists(abs_p):
            return False, "", [], f"Attachment not found: {raw_p} (resolved: {abs_p})"
        if os.path.isdir(abs_p):
            return False, "", [], f"Attachment is a directory, not a file: {abs_p}"
        try:
            fsize = os.path.getsize(abs_p)
            with open(abs_p, "rb") as f:
                data = f.read(MAX_ATTACH_BYTES + 1)
        except Exception as e:
            return False, "", [], f"Cannot read attachment '{abs_p}': {e}"

        name = os.path.basename(abs_p) or abs_p
        sample = data[:4096]
        if b"\x00" in sample:
            tags.append(f"{name} ({_fmt_bytes(fsize)}, binary)")
            sections.append(
                f"--- FILE: {abs_p} ({fsize} bytes, BINARY) ---\n"
                f"[Binary file omitted from text prompt; use run_shell/run_root to inspect if needed.]\n"
                f"--- END FILE: {abs_p} ---"
            )
            continue

        byte_truncated = len(data) > MAX_ATTACH_BYTES
        if byte_truncated:
            data = data[:MAX_ATTACH_BYTES]
        text = data.decode("utf-8", errors="replace")
        line_count = text.count("\n") + (1 if text and not text.endswith("\n") else 0)
        rem = MAX_TOTAL_ATTACH_CHARS - total_chars
        cap = min(MAX_ATTACH_CHARS, max(0, rem))
        truncated = byte_truncated
        if len(text) > cap:
            orig_len = len(text)
            text = text[:cap] + f"\n... [truncated — showing {cap} of {orig_len} chars (total file {_fmt_bytes(fsize)}); use read_file for more]"
            truncated = True
        total_chars += min(len(text), MAX_ATTACH_CHARS)
        note = " [truncated]" if truncated else ""
        tags.append(f"{name} ({_fmt_bytes(fsize)}, {line_count} lines{note})")
        sections.append(
            f"--- FILE: {abs_p} ({fsize} bytes, {line_count} lines{note}) ---\n"
            f"{text}\n"
            f"--- END FILE: {abs_p} ---"
        )
    block = f"\n\n=== ATTACHED FILES ({len(sections)}) ===\n" + "\n\n".join(sections)
    return True, block, tags, ""

INSPECT_SKIP_DIRS = {
    ".git", "node_modules", "__pycache__", ".gradle", "build", "dist",
    ".cache", "venv", ".venv", ".idea", ".kotlin", "lost+found"
}
INSPECT_SKIP_ABS = (
    "/proc", "/sys", "/dev", "/acct", "/apex", "/config",
    "/d", "/debug_ramdisk", "/mnt/runtime", "/vendor/firmware"
)
MAX_INSPECT_FILE_BYTES = 262144
MAX_INSPECT_FILES = 180
MAX_TREE_ENTRIES = 600
MAX_INSPECT_SECONDS = 12.0
INSPECT_SEV_ORDER = {"CRITICAL": 0, "HIGH": 1, "MEDIUM": 2, "LOW": 3}

INSPECT_SECRET_RULES = [
    ("CRITICAL", "LEAK", "Hardcoded Google/Gemini API key", re.compile(r"\bAIza[0-9A-Za-z\-_]{30,}\b")),
    ("CRITICAL", "LEAK", "Hardcoded Groq API key", re.compile(r"\bgsk_[0-9A-Za-z]{20,}\b")),
    ("CRITICAL", "LEAK", "Hardcoded OpenAI/Bearer sk- key", re.compile(r"\bsk-[0-9A-Za-z\-_]{24,}\b")),
    ("CRITICAL", "LEAK", "Hardcoded GitHub token", re.compile(r"\bgh[pousr]_[0-9A-Za-z]{20,}\b")),
    ("CRITICAL", "LEAK", "Hardcoded AWS access key", re.compile(r"\bAKIA[0-9A-Z]{16}\b")),
    ("CRITICAL", "LEAK", "Embedded private key block", re.compile(r"-----BEGIN (?:RSA |EC |OPENSSH |DSA )?PRIVATE KEY-----")),
    ("HIGH", "LEAK", "Possible hardcoded credential/secret", re.compile(r"(?i)\b(?:api[_-]?key|secret|password|passwd|access[_-]?token|auth[_-]?token)\s*[:=]\s*['\"](?!\s*['\"]|MY_|YOUR_|EXAMPLE|CHANGE_ME|<|\$\{|\$)[A-Za-z0-9+/=_\-:.@!]{12,}['\"]")),
]

INSPECT_BUG_RULES = [
    ("HIGH", "BUG", "Dangerous shell=True execution", re.compile(r"\bsubprocess\.(?:run|Popen|call|check_output)\([^\n]*shell\s*=\s*True")),
    ("HIGH", "BUG", "Dynamic eval()/exec() usage", re.compile(r"(?<!\.)\b(?:eval|exec)\s*\(")),
    ("HIGH", "BUG", "Unsafe chmod 777 permission", re.compile(r"\bchmod\s+(?:-R\s+)?0?777\b")),
    ("MEDIUM", "FLOW", "Bare except clause swallows errors", re.compile(r"^\s*except\s*:\s*(?:#.*)?$")),
    ("MEDIUM", "FLOW", "os.popen() leaks shell/pipe handling", re.compile(r"\bos\.popen\s*\(")),
    ("MEDIUM", "CRASH_LOG", "Runtime exception/crash trace found", re.compile(r"(?:Traceback \(most recent call last\)|FATAL EXCEPTION:|NullPointerException|OutOfMemoryError|ANR in |Segmentation fault)")),
    ("LOW", "BUG", "Explicit FIXME/BUG marker", re.compile(r"(?i)\b(?:FIXME|BUG|HACK)\s*:")),
]

INSPECT_SENSITIVE_NAMES = (".env", "agent.env", "id_rsa", "id_ed25519", "credentials.json")
INSPECT_TEXT_EXTS = {
    ".py", ".sh", ".bash", ".zsh", ".js", ".ts", ".mjs", ".cjs", ".json", ".yaml", ".yml",
    ".toml", ".ini", ".cfg", ".conf", ".env", ".xml", ".html", ".css", ".md", ".txt", ".log",
    ".kt", ".java", ".gradle", ".kts", ".properties", ".sql", ".c", ".h", ".cpp", ".go", ".rs",
}

def _is_unsafe_inspect_path(p):
    norm = os.path.normpath(p)
    for pref in INSPECT_SKIP_ABS:
        if norm == pref or norm.startswith(pref + "/"):
            return True
    return False

def _redact_secret(line):
    out = line.strip()
    out = re.sub(r"\b(AIza)[0-9A-Za-z\-_]{10,}", r"\1****REDACTED****", out)
    out = re.sub(r"\b(gsk_)[0-9A-Za-z]{8,}", r"\1****REDACTED****", out)
    out = re.sub(r"\b(sk-)[0-9A-Za-z\-_]{8,}", r"\1****REDACTED****", out)
    out = re.sub(r"\b(gh[pousr]_)[0-9A-Za-z]{8,}", r"\1****REDACTED****", out)
    out = re.sub(r"\b(AKIA)[0-9A-Z]{8,}", r"\1****REDACTED****", out)
    out = re.sub(r"(?i)(password|passwd|secret|api[_-]?key|access[_-]?token|auth[_-]?token)(\s*[:=]\s*['\"])([^'\"]{6,})(['\"])", r"\1\2****REDACTED****\4", out)
    return out[:140]

def _resolve_inspect_roots(st, override_root=""):
    if override_root:
        target = resolve_path(st.cwd, override_root)
        if not os.path.exists(target):
            return False, [], f"Inspection root not found: {override_root} (resolved: {target})"
        if not os.path.isdir(target):
            return False, [], f"Inspection root is not a directory: {target}"
        if _is_unsafe_inspect_path(target):
            return False, [], f"Refusing unsafe virtual/kernel path for inspection: {target}"
        return True, [target], ""
    if st.cwd_explicit:
        if _is_unsafe_inspect_path(st.cwd):
            return False, [], f"Refusing unsafe virtual/kernel path for inspection: {st.cwd}"
        return True, [st.cwd], ""
    candidates = [
        st.cwd,
        "/data/data/com.termux/files/home",
        "/storage/emulated/0/TermuxBrowser",
        "/storage/emulated/0/Download",
        "/storage/emulated/0/Documents",
    ]
    roots = []
    seen = set()
    for c in candidates:
        if not c or not os.path.isdir(c) or _is_unsafe_inspect_path(c):
            continue
        rp = os.path.realpath(c)
        if rp not in seen:
            seen.add(rp)
            roots.append(c)
    if not roots:
        roots = [st.cwd]
    return True, roots, ""

def _check_file_syntax(abs_p, ext, text):
    issues = []
    if ext == ".py":
        try:
            compile(text, abs_p, "exec")
        except SyntaxError as e:
            issues.append(("HIGH", "SYNTAX", abs_p, int(e.lineno or 1), f"Python SyntaxError: {e.msg}"))
    elif ext == ".json":
        try:
            json.loads(text)
        except json.JSONDecodeError as e:
            issues.append(("HIGH", "SYNTAX", abs_p, int(e.lineno or 1), f"JSON parse error: {e.msg}"))
    elif ext == ".xml":
        try:
            ET.fromstring(text)
        except ET.ParseError as e:
            ln = int(e.position[0]) if hasattr(e, "position") and e.position else 1
            issues.append(("HIGH", "SYNTAX", abs_p, ln, f"XML parse error: {e}"))
    elif ext in (".sh", ".bash") and shutil.which("bash"):
        try:
            r = subprocess.run(["bash", "-n", abs_p], capture_output=True, text=True, timeout=4)
            if r.returncode != 0:
                err_txt = (r.stderr or r.stdout or "shell syntax error").strip().splitlines()[0][:140]
                m_ln = re.search(r"line\s+(\d+)", err_txt)
                ln = int(m_ln.group(1)) if m_ln else 1
                issues.append(("HIGH", "SYNTAX", abs_p, ln, f"Bash syntax error: {err_txt}"))
        except Exception:
            pass
    return issues

AUTO_VERIFY_EXTS = {".py", ".sh", ".bash", ".json", ".xml"}
_SHELL_REDIRECT_RE = re.compile(r"(?:cat\s+<<-?\s*['\"]?[A-Za-z_][A-Za-z0-9_]*['\"]?\s*>+|(?<![2&])>{1,2})\s*(['\"]?)([^\s;&|<>'\"]+\.(?:sh|bash|py|json|xml))\1")

def _extract_redirect_targets(cmd_str, cwd):
    targets = []
    seen = set()
    for m in _SHELL_REDIRECT_RE.finditer(cmd_str or ""):
        raw_p = m.group(2).strip()
        if not raw_p or raw_p.startswith("/dev/"):
            continue
        abs_p = resolve_path(cwd, raw_p)
        if abs_p not in seen:
            seen.add(abs_p)
            targets.append(abs_p)
    return targets

def _auto_verify_file(abs_p):
    ext = os.path.splitext(abs_p)[1].lower()
    if ext not in AUTO_VERIFY_EXTS or not os.path.isfile(abs_p):
        return True, ""
    try:
        if os.path.getsize(abs_p) > MAX_INSPECT_FILE_BYTES:
            return True, ""
        with open(abs_p, "r", encoding="utf-8", errors="replace") as f:
            txt = f.read()
    except Exception:
        return True, ""
    issues = _check_file_syntax(abs_p, ext, txt)
    if not issues:
        return True, ""
    sev, cat, fp, ln, msg_i = issues[0]
    return False, f"{fp}:{ln} — {msg_i}"

def _scan_text_content(abs_p, text, findings):
    ext = os.path.splitext(abs_p)[1].lower()
    base = os.path.basename(abs_p).lower()
    # Skip self-scanning regex definitions in docs/tests? Keep accurate & verify with AI.
    findings.extend(_check_file_syntax(abs_p, ext, text))
    lines = text.splitlines()
    for idx, line in enumerate(lines, start=1):
        if len(findings) >= 120:
            break
        low = line.lower()
        is_env_lookup = ("os.environ" in low or "getenv" in low or "process.env" in low)
        if not is_env_lookup:
            for sev, cat, desc, pat in INSPECT_SECRET_RULES:
                if pat.search(line):
                    findings.append((sev, cat, abs_p, idx, f"{desc}: {_redact_secret(line)}"))
                    break
        if ext in (".log", ".txt") or base.endswith("log"):
            for sev, cat, desc, pat in INSPECT_BUG_RULES:
                if cat == "CRASH_LOG" and pat.search(line):
                    findings.append((sev, cat, abs_p, idx, f"{desc}: {line.strip()[:120]}"))
                    break
        else:
            for sev, cat, desc, pat in INSPECT_BUG_RULES:
                if pat.search(line):
                    # Avoid flagging comment-only mentions of eval/exec
                    if desc.startswith("Dynamic eval") and line.lstrip().startswith(("#", "//", "*")):
                        continue
                    findings.append((sev, cat, abs_p, idx, f"{desc}: {line.strip()[:120]}"))
                    break

def run_inspection_scan(st, override_root="", depth_override=0, focus_prompt=""):
    ok, roots, err = _resolve_inspect_roots(st, override_root)
    if not ok:
        return False, "", "", "", {}, err
    safe_focus = _redact_secret(focus_prompt) if focus_prompt else ""

    max_depth = depth_override if depth_override > 0 else (4 if (override_root or st.cwd_explicit) else 3)
    t0 = time.time()
    tree_lines = []
    findings = []
    stats = {
        "roots": list(roots),
        "dirs": 0,
        "files": 0,
        "read_files": 0,
        "skipped_binary": 0,
        "skipped_large": 0,
        "skipped_perm": 0,
        "skipped_unsafe": 0,
        "timed_out": False,
    }
    scanned_paths = []
    top_fs_entries = []
    if not override_root and not st.cwd_explicit and os.path.isdir("/"):
        try:
            for name in sorted(os.listdir("/"))[:40]:
                full = "/" + name
                tag = "[skip-virtual]" if _is_unsafe_inspect_path(full) else ("/" if os.path.isdir(full) else "")
                top_fs_entries.append(f"/{name}{tag}")
        except Exception:
            pass

    def walk_dir(dir_path, prefix, depth):
        if time.time() - t0 > MAX_INSPECT_SECONDS:
            stats["timed_out"] = True
            return
        if len(tree_lines) >= MAX_TREE_ENTRIES:
            return
        try:
            entries = sorted(os.scandir(dir_path), key=lambda e: (not e.is_dir(follow_symlinks=False), e.name.lower()))
        except PermissionError:
            stats["skipped_perm"] += 1
            tree_lines.append(f"{prefix}[permission denied]")
            return
        except OSError:
            stats["skipped_unsafe"] += 1
            return

        total_e = len(entries)
        for i, entry in enumerate(entries):
            if time.time() - t0 > MAX_INSPECT_SECONDS:
                stats["timed_out"] = True
                return
            if len(tree_lines) >= MAX_TREE_ENTRIES:
                tree_lines.append(f"{prefix}... [tree capped at {MAX_TREE_ENTRIES} entries]")
                return
            is_last = (i == total_e - 1)
            branch = "└── " if is_last else "├── "
            child_pref = prefix + ("    " if is_last else "│   ")
            full_p = entry.path
            name = entry.name

            try:
                if entry.is_symlink():
                    tree_lines.append(f"{prefix}{branch}{name} -> [symlink skipped]")
                    continue
                if _is_unsafe_inspect_path(full_p):
                    stats["skipped_unsafe"] += 1
                    tree_lines.append(f"{prefix}{branch}{name}/ [unsafe virtual path skipped]")
                    continue
                st_info = entry.stat(follow_symlinks=False)
            except PermissionError:
                stats["skipped_perm"] += 1
                tree_lines.append(f"{prefix}{branch}{name} [permission denied]")
                continue
            except OSError:
                stats["skipped_unsafe"] += 1
                continue

            if stat.S_ISDIR(st_info.st_mode):
                stats["dirs"] += 1
                if name in INSPECT_SKIP_DIRS:
                    tree_lines.append(f"{prefix}{branch}{name}/ [skipped]")
                    continue
                tree_lines.append(f"{prefix}{branch}{name}/")
                if depth < max_depth:
                    walk_dir(full_p, child_pref, depth + 1)
            elif stat.S_ISREG(st_info.st_mode):
                stats["files"] += 1
                fsize = st_info.st_size
                mode = stat.S_IMODE(st_info.st_mode)
                ext = os.path.splitext(name)[1].lower()
                low_name = name.lower()

                if (mode & stat.S_IWOTH) and (ext in (".sh", ".py", ".env", ".json", ".conf") or low_name in INSPECT_SENSITIVE_NAMES):
                    findings.append(("HIGH", "PERMISSION", full_p, 0, f"World-writable file (mode {oct(mode)})"))
                if (low_name in INSPECT_SENSITIVE_NAMES or ext in (".key", ".pem")) and (mode & (stat.S_IRGRP | stat.S_IROTH)):
                    findings.append(("MEDIUM", "PERMISSION", full_p, 0, f"Sensitive file readable by group/others (mode {oct(mode)})"))

                note = ""
                if stats["read_files"] < MAX_INSPECT_FILES and (ext in INSPECT_TEXT_EXTS or low_name in INSPECT_SENSITIVE_NAMES or fsize <= 65536):
                    if fsize > MAX_INSPECT_FILE_BYTES:
                        stats["skipped_large"] += 1
                        note = " [large: skipped]"
                    else:
                        try:
                            with open(full_p, "rb") as f:
                                raw = f.read(MAX_INSPECT_FILE_BYTES)
                            if b"\x00" in raw[:2048]:
                                stats["skipped_binary"] += 1
                                note = " [binary]"
                            else:
                                txt = raw.decode("utf-8", errors="replace")
                                stats["read_files"] += 1
                                scanned_paths.append(full_p)
                                _scan_text_content(full_p, txt, findings)
                        except PermissionError:
                            stats["skipped_perm"] += 1
                            note = " [permission denied]"
                        except Exception:
                            note = " [read error]"
                tree_lines.append(f"{prefix}{branch}{name} ({_fmt_bytes(fsize)}){note}")
            else:
                stats["skipped_unsafe"] += 1
                tree_lines.append(f"{prefix}{branch}{name} [special file skipped]")

    for r in roots:
        tree_lines.append(f"{r}/")
        stats["dirs"] += 1
        walk_dir(r, "  ", 1)

    findings.sort(key=lambda x: (INSPECT_SEV_ORDER.get(x[0], 9), x[2], x[3]))
    sev_counts = {"CRITICAL": 0, "HIGH": 0, "MEDIUM": 0, "LOW": 0}
    for sev, _, _, _, _ in findings:
        sev_counts[sev] = sev_counts.get(sev, 0) + 1

    print("")
    print(dim("╭─ ") + cyan("INSPECTION MODE (-i) • PHONE/DIR TREE") + dim(" ─────────────────────╮"))
    if safe_focus:
        print(dim("│ ") + yellow("🎯 Focus: ") + white(safe_focus))
    for tl in tree_lines[:80]:
        print(dim("│ ") + white(tl))
    if len(tree_lines) > 80:
        print(dim(f"│ ... (+{len(tree_lines) - 80} more entries saved in report)"))
    print(dim("├─ ") + white_bold("SCAN STATS") + dim(" ──────────────────────────────────────────────────┤"))
    print(dim("│ ") + green(f"dirs={stats['dirs']}  files={stats['files']}  read={stats['read_files']}") + dim(f"  binary={stats['skipped_binary']}  large={stats['skipped_large']}  perm_skip={stats['skipped_perm']}  unsafe_skip={stats['skipped_unsafe']}"))
    if findings:
        print(dim("├─ ") + red_bold(f"AUTOMATED FINDINGS ({len(findings)})") + dim(" ───────────────────────────────────────┤"))
        for sev, cat, fp, ln, msg_f in findings[:25]:
            loc = f"{fp}:{ln}" if ln > 0 else fp
            col = red_bold if sev in ("CRITICAL", "HIGH") else (yellow if sev == "MEDIUM" else dim)
            print(dim("│ ") + col(f"[{sev}/{cat}] ") + white(loc))
            print(dim("│   ") + dim(msg_f))
        if len(findings) > 25:
            print(dim(f"│ ... (+{len(findings) - 25} more findings saved in report)"))
    else:
        print(dim("├─ ") + green_bold("AUTOMATED FINDINGS (0) — clean static scan!"))
    print(dim("╰──────────────────────────────────────────────────────────────╯"))

    ts_slug = datetime.datetime.now(datetime.timezone.utc).strftime("%Y%m%d_%H%M%S")
    report_path = os.path.join(st.tmp_dir, f"tbrowser_inspect_{st.session}_{ts_slug}.md")
    try:
        os.makedirs(st.tmp_dir, exist_ok=True)
        lines_md = [
            f"# Termux Browser Root Agent Inspection Report (-i)",
            f"- Timestamp: {now_iso()}",
            f"- Roots: {', '.join(roots)}",
            *([f"- Focus Prompt: {safe_focus}"] if safe_focus else []),
            f"- Stats: dirs={stats['dirs']}, files={stats['files']}, read={stats['read_files']}, binary={stats['skipped_binary']}, large={stats['skipped_large']}, perm_skip={stats['skipped_perm']}, unsafe_skip={stats['skipped_unsafe']}, timed_out={stats['timed_out']}",
            f"- Findings: CRITICAL={sev_counts['CRITICAL']}, HIGH={sev_counts['HIGH']}, MEDIUM={sev_counts['MEDIUM']}, LOW={sev_counts['LOW']}",
            "",
            "## Directory Tree",
            "```",
            "\n".join(tree_lines),
            "```",
            "",
            "## Findings",
        ]
        if findings:
            for sev, cat, fp, ln, msg_f in findings:
                loc = f"{fp}:{ln}" if ln > 0 else fp
                lines_md.append(f"- **[{sev}/{cat}]** `{loc}` — {msg_f}")
        else:
            lines_md.append("- No static bugs, leaks, or syntax errors detected.")
        with open(report_path, "w", encoding="utf-8") as rf:
            rf.write("\n".join(lines_md) + "\n")
        try:
            os.chmod(report_path, 0o600)
        except Exception:
            pass
    except Exception:
        report_path = ""

    if report_path:
        print(dim(f"  📄 Full report saved: {report_path}"), flush=True)

    finding_lines = [
        f"[{sev}/{cat}] {fp}:{ln} — {msg_f}" if ln > 0 else f"[{sev}/{cat}] {fp} — {msg_f}"
        for sev, cat, fp, ln, msg_f in findings[:45]
    ]
    top_fs_block = ("\nTop-level / snapshot: " + ", ".join(top_fs_entries)) if top_fs_entries else ""
    tree_block = "\n".join(tree_lines[:220])
    if len(tree_lines) > 220:
        tree_block += f"\n... ({len(tree_lines) - 220} more lines in {report_path})"
    findings_block = "\n".join(finding_lines) if finding_lines else "(0 static findings — still verify critical files manually!)"

    focus_block_line = f"User focus / problem description: {safe_focus}\n" if safe_focus else ""
    prompt_block = (
        f"\n\n=== INSPECTION MODE (-i) REAL SCAN DATA ===\n"
        f"{focus_block_line}"
        f"Roots scanned: {', '.join(roots)}\n"
        f"Stats: dirs={stats['dirs']}, files={stats['files']}, read={stats['read_files']}, "
        f"binary_skipped={stats['skipped_binary']}, large_skipped={stats['skipped_large']}, "
        f"perm_denied={stats['skipped_perm']}, unsafe_skipped={stats['skipped_unsafe']}, timed_out={stats['timed_out']}\n"
        f"Findings count: CRITICAL={sev_counts['CRITICAL']}, HIGH={sev_counts['HIGH']}, MEDIUM={sev_counts['MEDIUM']}, LOW={sev_counts['LOW']}\n"
        f"Report file: {report_path or '(not saved)'}{top_fs_block}\n\n"
        f"--- TREE ---\n{tree_block}\n--- END TREE ---\n\n"
        f"--- AUTOMATED FINDINGS ---\n{findings_block}\n--- END FINDINGS ---\n"
    )
    compact_tag = f"[Inspection (-i): {stats['dirs']} dirs, {stats['files']} files, {stats['read_files']} read, {len(findings)} findings | report: {report_path or 'n/a'}]"
    return True, prompt_block, compact_tag, report_path, stats, ""

INSPECT_SYSTEM_ADDON = (
    "\n\nINSPECTION MODE (-i) PROTOCOL:\n"
    "1. A REAL filesystem tree and automated static scan (syntax, secret leaks, bugs, flow/resource leaks, crash logs, permissions) have already run.\n"
    "2. If the user supplied a specific problem/command prompt (via -a \"...\"), PRIORITIZE that focus first: locate the exact file(s), line(s), and root cause of what and where the problem is happening, and correlate with the tree & automated findings.\n"
    "3. VERIFY every relevant finding with 100% certainty using read_file (never guess or fabricate bugs; skip false positives explicitly).\n"
    "4. If a critical directory/file was unreadable (permission denied) and matters to the user, check with run_root (respecting approval & Brick-Guard).\n"
    "5. If NOT in plan-only (--no-exec) mode, FIX every 100% confirmed bug, leak, syntax error, or broken flow using edit_file (surgical diff, auto checkpoint saved for /undo) or write_file, then RE-VERIFY after each fix (e.g. python3 -m py_compile, bash -n, json parse, or running tests).\n"
    "6. NEVER expose raw API keys/secrets in your output — keep them redacted.\n"
    "7. End with a clear structured SUMMARY covering: (a) User focus & scope/tree stats, (b) Confirmed bugs/leaks/errors (exact file:line + root cause), (c) False positives/skipped items, (d) Exact fixes applied & post-fix verification, and (e) Any remaining recommendations (remind user /undo restores checkpoints)."
)

def run_turn(st, prompt, attachments=None, inspect_mode=False, inspect_root="", inspect_depth=0):
    t_start = time.time()
    att_ok, att_block, att_tags, att_err = load_attachments(attachments or [], st.cwd)
    if not att_ok:
        print(red_bold(f"[!] {att_err}"), file=sys.stderr)
        return 1
    if att_tags:
        print(cyan(f"  📎 Attached ({len(att_tags)}): ") + white(", ".join(att_tags)), flush=True)

    user_prompt = (prompt or "").strip()
    insp_block = ""
    insp_tag = ""
    insp_stats = {}
    if inspect_mode:
        i_ok, insp_block, insp_tag, _insp_rep, insp_stats, i_err = run_inspection_scan(
            st, override_root=inspect_root, depth_override=inspect_depth, focus_prompt=user_prompt
        )
        if not i_ok:
            print(red_bold(f"[!] {i_err}"), file=sys.stderr)
            return 1

    default_prompt = (
        "Perform a complete inspection based on the real tree and scan findings above: "
        "verify every flagged issue 100% with read_file, safely fix confirmed bugs/leaks/errors "
        "(unless plan-only), re-verify each fix, and give a crisp structured summary."
        if inspect_mode else
        "Analyze the attached file(s) and help with any issues or key findings."
    )
    effective_prompt = user_prompt or default_prompt
    if inspect_mode and user_prompt:
        llm_user_content = (
            f"USER INSPECTION FOCUS / PROBLEM REPORT:\n{user_prompt}\n\n"
            f"Using the real tree and scan findings below, investigate the exact problem reported above first, "
            f"verify every finding 100% with read_file, safely fix confirmed issues (unless plan-only), "
            f"re-verify each fix, and deliver a structured summary."
            + att_block + insp_block
        )
    else:
        llm_user_content = effective_prompt + att_block + insp_block
    tag_parts = []
    if att_tags:
        tag_parts.append(f"[Attached: {', '.join(att_tags)}]")
    if insp_tag:
        tag_parts.append(insp_tag)
    history_user_content = effective_prompt + (("\n" + "\n".join(tag_parts)) if tag_parts else "")

    prior_msgs = st.data.get("messages", [])
    summary = str(st.data.get("summary", "")).strip()
    proj_ctx = load_project_context(st.cwd)
    uid = os.geteuid() if hasattr(os, "geteuid") else -1

    sys_content = SYSTEM_PROMPT + f"\nCurrent working directory: {st.cwd}\nProcess uid: {uid}"
    if inspect_mode:
        sys_content += INSPECT_SYSTEM_ADDON
    if proj_ctx:
        sys_content += "\n\n" + proj_ctx
    pins = [str(p).strip() for p in (st.data.get("pins") or []) if str(p).strip()]
    if pins:
        sys_content += "\n\nPinned user memory (always honor these rules/facts):\n" + "\n".join(f"- {p}" for p in pins)
    plan_items = st.data.get("plan") or []
    if plan_items:
        sys_content += "\n\nActive session task plan:\n" + format_todo_plan(plan_items)
    if summary:
        sys_content += "\n\nEarlier session memory summary:\n" + summary
    if user_prompt:
        st.data["last_prompt"] = user_prompt

    active_msgs = [{"role": "system", "content": sys_content}]
    active_msgs.extend(build_context_messages(prior_msgs))
    active_msgs.append({"role": "user", "content": llm_user_content})

    executed_digest = []
    real_exec_counts = {"shell": 0, "root": 0, "file": 0, "other": (insp_stats.get("read_files", 0) or 1) if inspect_mode else 0}
    if inspect_mode:
        executed_digest.append(insp_tag)
    failed_pairs = set()
    missing_models = set()
    auth_bad_keys = set()
    rate_wait_rounds = 0
    turn_tokens = 0
    steps_used = 0
    last_call_sig = ""
    dup_count = 0
    final_answer = ""
    aborted = False
    fake_retries = 0
    syntax_retries = 0
    pending_syntax_errors = {}
    last_tool_note = ""
    next_tool_choice = "auto"

    def _next_healthy_key_for_model(mdl, include_cd=False):
        cd_map = st._load_cooldowns()
        for offset in range(1, len(st.api_keys)):
            ki = (st.key_idx + offset) % len(st.api_keys)
            if ki in auth_bad_keys or (ki, mdl) in failed_pairs:
                continue
            if include_cd or not st._is_cooled(st.api_keys[ki], mdl, cd_map):
                return ki
        return None

    def next_alt_model_and_key(is_overload=False):
        cd_map = st._load_cooldowns()
        if "gemini" not in st.models_cache:
            st.models_cache["gemini"] = fetch_available_models(st.api_base, st.api_key)
        avail_all = st.models_cache["gemini"]
        order = []
        for pref in GEMINI_FALLBACK_PRIORITY:
            if pref != st.model and pref not in missing_models and pref not in order:
                order.append(pref)
        for m in avail_all:
            if m != st.model and m not in missing_models and not any(h in m.lower() for h in NON_CHAT_HINTS) and m not in order:
                order.append(m)
        for cand in order:
            for ki in range(len(st.api_keys)):
                if ki in auth_bad_keys or (ki, cand) in failed_pairs:
                    continue
                if not st._is_cooled(st.api_keys[ki], cand, cd_map):
                    return cand, ki
        if is_overload:
            for cand in order:
                for ki in range(len(st.api_keys)):
                    if ki in auth_bad_keys or (ki, cand) in failed_pairs:
                        continue
                    return cand, ki
        return None, None

    def next_alt_model(is_overload=False):
        alt_m, _ = next_alt_model_and_key(is_overload=is_overload)
        return alt_m

    def compact_turn_messages(msgs, keep_tail=8, max_chars=24000):
        total = sum(len(str(m.get("content") or "")) for m in msgs)
        if total <= max_chars or len(msgs) <= keep_tail + 2:
            return
        cutoff = len(msgs) - keep_tail
        for idx in range(1, cutoff):
            m = msgs[idx]
            if m.get("role") == "tool":
                c_txt = str(m.get("content") or "")
                if len(c_txt) > 360:
                    m["content"] = c_txt[:260] + "\n...[earlier step output compacted]"

    step = 0
    while True:
        step += 1
        if st.max_steps > 0 and step > st.max_steps:
            final_answer = f"Reached max steps ({st.max_steps}). Run a follow-up 'tbrowser -r -a \"continue\" --yes-all' to keep going from saved memory."
            break
        steps_used = step
        step_lbl = f"Step {step}/{st.max_steps}" if st.max_steps > 0 else f"Step {step}"
        compact_turn_messages(active_msgs)
        resp = None
        max_fb_tries = max(12, len(st.api_keys) * 5)
        for _fb_try in range(max_fb_tries):
            try:
                resp = call_llm(
                    st.api_base, st.api_key, st.model, active_msgs,
                    "gemini", tool_choice=next_tool_choice,
                    allow_fast_429_retry=(len(st.api_keys) <= 1),
                )
                next_tool_choice = "auto"
                break
            except KeyboardInterrupt:
                print(yellow("\n  [i] Interrupted by user (Ctrl+C) — saving progress..."))
                aborted = True
                break
            except Exception as e:
                err_s = str(e)
                low_e = err_s.lower()
                is_auth = ("HTTP 401" in err_s or "HTTP 403" in err_s or "api_key_invalid" in low_e or "invalid api key" in low_e)
                is_missing = ("HTTP 404" in err_s or "model_not_found" in err_s)
                is_overload = ("HTTP 500" in err_s or "HTTP 502" in err_s or "HTTP 503" in err_s or "HTTP 504" in err_s or "UNAVAILABLE" in err_s or "high demand" in low_e)
                is_rate = ("HTTP 429" in err_s or "rate_limit" in low_e or "resource_exhausted" in low_e)
                is_quota = is_rate and any(k in low_e for k in ("quota", "resource_exhausted", "limit: 0", "exceeded your current", "perday", "per_day", "billing"))
                is_net = ("network error" in low_e or "connection" in low_e or "timed out" in low_e or "dns lookup" in low_e or "incomplete" in low_e or "json" in low_e)
                if is_auth:
                    auth_bad_keys.add(st.key_idx)
                    st._mark_cooldown(st.api_key, "__auth__", 600)
                elif is_rate:
                    failed_pairs.add((st.key_idx, st.model))
                    st._mark_cooldown(st.api_key, st.model, 300 if is_quota else 60)
                elif is_overload:
                    failed_pairs.add((st.key_idx, st.model))
                    st._mark_cooldown(st.api_key, st.model, 30)
                elif is_missing:
                    missing_models.add(st.model)
                    st._mark_cooldown("", st.model, 600)
                # 1. On 429 / 401 / 403 / 503, FIRST rotate to next healthy Gemini key on SAME strong model!
                if is_auth or is_rate or is_overload:
                    alt_ki = _next_healthy_key_for_model(st.model, include_cd=False)
                    if alt_ki is None and is_rate and not is_quota:
                        alt_ki = _next_healthy_key_for_model(st.model, include_cd=True)
                    if alt_ki is not None:
                        old_ki = st.key_idx
                        st.key_idx = alt_ki
                        st.api_key = st.api_keys[st.key_idx]
                        why = "401/403 auth error" if is_auth else ("429 quota/rate limit" if is_rate else "overloaded (503/504)")
                        print(yellow(f"  [i] Key #{old_ki+1} ({_mask_key(st.api_keys[old_ki])}) hit {why} on '{st.model}' — instantly rotating to key #{st.key_idx+1} ({_mask_key(st.api_key)})!"), flush=True)
                        continue
                # 2. If all keys exhausted on this model (or 404), switch to next fallback Gemini model + healthy key
                if is_missing or is_overload or is_rate:
                    alt_m, alt_ki = next_alt_model_and_key(is_overload=(is_overload or is_rate))
                    if alt_m and alt_ki is not None:
                        why = "429 quota/rate limit" if is_rate else ("overloaded (503/504)" if is_overload else "unavailable (404)")
                        print(yellow(f"  [i] Model '{st.model}' {why} — instantly switching to '{alt_m}' (key #{alt_ki+1})"), flush=True)
                        st.model = alt_m
                        st.key_idx = alt_ki
                        st.api_key = st.api_keys[st.key_idx]
                        continue
                if is_rate and not is_quota and rate_wait_rounds < 2:
                    rate_wait_rounds += 1
                    failed_pairs.clear()
                    wait_c = _jitter(4.0)
                    print(yellow(f"  [i] All Gemini keys & models hit 429 — brief cooldown {wait_c:.1f}s & retrying ({rate_wait_rounds}/2)..."), flush=True)
                    time.sleep(wait_c)
                    continue
                if (is_overload or is_net) and _fb_try < 6:
                    failed_pairs.clear()
                    wait_c = _jitter(3.0 if is_net else 2.5)
                    why_c = "Network blip" if is_net else "All models briefly busy"
                    print(white(f"  [i] {why_c} — cooling down {wait_c:.1f}s & retrying..."), flush=True)
                    time.sleep(wait_c)
                    continue
                print(red_bold(f"[!] {err_s}"), file=sys.stderr)
                if is_rate:
                    print(yellow("  [tip] Quota exhausted across all Gemini key(s) — add another with 'tbrowser agent key add <AIza...>' or '--model gemini-2.5-flash'."), file=sys.stderr)
                if executed_digest:
                    partial = f"Stopped early ({err_s[:160]})."
                    st.data["messages"].append({"role": "user", "content": prompt, "ts": now_iso()})
                    st.data["messages"].append({"role": "assistant", "content": partial, "actions": executed_digest, "ts": now_iso()})
                    save_history(st.hist_path, st.data)
                append_log(st.log_path, "USER", prompt)
                append_log(st.log_path, "ERROR", err_s)
                return 1
        if aborted:
            break
        if resp is None:
            print(red_bold("[!] All Gemini keys & fallback models failed."), file=sys.stderr)
            return 1

        usage = resp.get("usage") or {}
        if isinstance(usage, dict):
            tot = int(usage.get("total_tokens") or 0)
            turn_tokens += tot
            st.total_tokens += tot

        choices = resp.get("choices") or []
        if not choices:
            final_answer = "(empty response from AI provider)"
            break
        msg = choices[0].get("message") or {}
        tool_calls = msg.get("tool_calls") or []
        reasoning = str(msg.get("reasoning_content") or "").strip()
        raw_content = str(msg.get("content") or "")
        think_text, clean_content = split_think(raw_content)

        combined_think = "\n".join(x for x in (reasoning, think_text) if x).strip()
        clean_content, had_fake_receipt = strip_fake_receipts(clean_content)

        # Visible Thinking BEFORE every action (live flushed box!)
        if combined_think:
            print_ai_thinking(combined_think, step_label=step_lbl, tag="THINKING", show=st.show_thinking)
        elif tool_calls and clean_content:
            print_ai_thinking(clean_content, step_label=step_lbl, tag="THINKING", show=st.show_thinking)
            clean_content = ""
        elif tool_calls and st.show_thinking:
            plan_bits = []
            for _tc in tool_calls[:3]:
                _fn = (_tc.get("function") or {}).get("name", "tool")
                _raw_a = (_tc.get("function") or {}).get("arguments") or "{}"
                try:
                    _a = json.loads(_raw_a) if isinstance(_raw_a, str) else _raw_a
                    _why = str((_a or {}).get("reason") or "").strip() if isinstance(_a, dict) else ""
                except Exception:
                    _why = ""
                if _why:
                    plan_bits.append(f"{_fn}: {_why}")
                else:
                    plan_bits.append(f"Run {_fn}")
            if last_tool_note:
                plan_bits.insert(0, f"After previous result ({last_tool_note})")
            print_ai_thinking(" -> ".join(plan_bits), step_label=step_lbl, tag="PLAN", show=st.show_thinking)

        if not tool_calls:
            # Verification Guard: refuse premature "done!" if any created/edited script still has syntax errors!
            if pending_syntax_errors and syntax_retries < 2 and not st.no_exec:
                syntax_retries += 1
                err_lines = "\n".join(f"- {ep}: {emsg}" for ep, emsg in list(pending_syntax_errors.items())[:5])
                print(red_bold(f"  [!] Verification Guard: syntax error still present — sending back to THINK & FIX ({syntax_retries}/2)..."), flush=True)
                if syntax_retries == 2 and "lite" in st.model.lower():
                    alt_strong = next_alt_model(is_overload=True)
                    if alt_strong and "lite" not in alt_strong.lower():
                        print(yellow(f"  [i] Upgrading '{st.model}' -> '{alt_strong}' to fix syntax cleanly."), flush=True)
                        st.model = alt_strong
                active_msgs.append({"role": "assistant", "content": clean_content or "(claimed done)"})
                active_msgs.append({
                    "role": "user",
                    "content": (
                        "VERIFICATION FAILED! You cannot finish yet because file(s) you created/edited have syntax errors:\n"
                        f"{err_lines}\n"
                        "Think in <think>...</think> about the exact cause, FIX the file with edit_file/write_file, "
                        "and re-verify before replying done."
                    ),
                })
                next_tool_choice = "required"
                continue
            real_total = sum(real_exec_counts.values())
            should_enforce = (
                real_total == 0
                and fake_retries < 2
                and (had_fake_receipt or looks_like_fake_exec(clean_content, had_fake_receipt) or is_actionable_prompt(prompt))
            )
            if should_enforce:
                fake_retries += 1
                why_tag = "fake execution claim detected" if (had_fake_receipt or looks_like_fake_exec(clean_content, had_fake_receipt)) else "no tool executed for actionable request"
                print(yellow(f"  [!] Guard intercepted text-only reply ({why_tag}) — forcing REAL tool call ({fake_retries}/2)..."), flush=True)
                # Auto-upgrade off '-lite' model on 2nd refusal for much stronger tool calling
                if fake_retries == 2 and "lite" in st.model.lower():
                    alt_strong = next_alt_model(is_overload=True)
                    if alt_strong and "lite" not in alt_strong.lower():
                        print(yellow(f"  [i] Upgrading '{st.model}' -> '{alt_strong}' for reliable tool calling."), flush=True)
                        st.model = alt_strong
                active_msgs.append({"role": "assistant", "content": clean_content or "(no tool called)"})
                # MUST use role="user" (NOT "system"): Gemini rejects requests ending with a model turn!
                active_msgs.append({
                    "role": "user",
                    "content": (
                        "CRITICAL ERROR: You made ZERO tool calls! Nothing was executed on the phone. "
                        "Think first in <think>...</think>, do NOT fabricate output or '[Actions this turn: ...]', "
                        "and invoke run_shell (or run_root if root is required) RIGHT NOW to actually execute the user's request."
                    ),
                })
                next_tool_choice = "required"
                continue
            final_answer = clean_content or "(done)"
            break

        if clean_content:
            print(white(f"  {clean_content}"))

        active_msgs.append({"role": "assistant", "content": raw_content or None, "tool_calls": tool_calls})

        for tc in tool_calls:
            tc_id = tc.get("id") or f"call_{step}"
            fn = tc.get("function") or {}
            fn_name = fn.get("name", "")
            raw_args = fn.get("arguments") or "{}"
            try:
                args = json.loads(raw_args) if isinstance(raw_args, str) else raw_args
                if not isinstance(args, dict):
                    args = {}
            except Exception:
                active_msgs.append({"role": "tool", "tool_call_id": tc_id, "content": "ERROR: malformed JSON tool arguments; resend valid JSON."})
                continue

            if fn_name not in ALLOWED_TOOLS:
                print(red(f"  🛑 Blocked unknown/disallowed tool: {fn_name}"))
                active_msgs.append({
                    "role": "tool",
                    "tool_call_id": tc_id,
                    "content": f"BLOCKED: tool '{fn_name}' is not available in -r standalone mode (0% tbrowser).",
                })
                continue

            # Loop guard: break identical repeating tool calls
            sig = f"{fn_name}:{json.dumps(args, sort_keys=True)}"
            if sig == last_call_sig:
                dup_count += 1
            else:
                last_call_sig = sig
                dup_count = 1
            if dup_count >= 3:
                print(yellow(f"  [i] Loop-guard intercepted duplicate {fn_name} call."))
                active_msgs.append({"role": "tool", "tool_call_id": tc_id, "content": "LOOP_GUARD: identical tool call repeated 3 times. Choose a different approach or summarize."})
                continue

            print("")
            if fn_name in ("run_shell", "run_root"):
                cmd_str = str(args.get("command") or "").strip()
                reason = str(args.get("reason") or "").strip()
                if not cmd_str:
                    active_msgs.append({"role": "tool", "tool_call_id": tc_id, "content": "ERROR: empty command"})
                    continue

                escalated = (fn_name == "run_shell" and is_root_escalation(cmd_str))
                is_root_cmd = (fn_name == "run_root") or escalated

                if is_root_cmd:
                    badge = "ROOT ESCALATION" if escalated else "ROOT COMMAND"
                    print(red_bold(f"┌─ [{step_lbl}] ⚠ {badge} (su) ─────────────────────"))
                    if reason:
                        print(white(f"│  reason : {reason}"))
                    print(red_bold(f"│  # {cmd_str}"))
                else:
                    print(dim(f"┌─ [{step_lbl}] ") + green_bold("SHELL") + dim(" ────────────────────────────────"))
                    if reason:
                        print(white(f"│  reason : {reason}"))
                    print(green(f"│  \x24 {cmd_str}"))

                block_reason = is_destructive(cmd_str)
                if block_reason:
                    print(red_bold(f"└─ 🛑 BLOCKED BY BRICK-GUARD: {block_reason}"))
                    executed_digest.append(f"BLOCKED `{cmd_str[:80]}`")
                    active_msgs.append({"role": "tool", "tool_call_id": tc_id, "content": f"BLOCKED: {block_reason}"})
                    continue

                squashed_tok = detect_squashed_command(cmd_str)
                if squashed_tok:
                    print(yellow(f"└─ ⚠ SQUASHED COMMAND GUARD: caught missing newline/space near '{squashed_tok}' — asking AI to split cleanly."))
                    executed_digest.append(f"REJECTED_SQUASHED `{squashed_tok}`")
                    active_msgs.append({
                        "role": "tool",
                        "tool_call_id": tc_id,
                        "content": (
                            f"SYNTAX_ERROR: Command contains squashed/concatenated tokens near '{squashed_tok}' "
                            "(likely missing newline or ' && ' from pasted text). "
                            "Split it into clean separate run_shell calls (one logical command per call). "
                            "Also check 'command -v java curl' before calling 'pkg install'!"
                        ),
                    })
                    continue

                if st.no_exec:
                    print(dim("└─ [plan-only] skipped (--no-exec)"))
                    executed_digest.append(f"PLANNED `{cmd_str[:80]}`")
                    active_msgs.append({"role": "tool", "tool_call_id": tc_id, "content": f"PLAN_ONLY: skipped '{cmd_str}'"})
                    continue

                if is_root_cmd:
                    if st.auto_root:
                        print(red_bold("│  [AUTO-ROOT --yes-all] Executing root command automatically..."))
                    else:
                        # Without --yes-all, ALWAYS require interactive y/n for EVERY root command
                        ans = prompt_interactive(red_bold("│  Allow ROOT command? [y/N/q]: "))
                        if ans is None:
                            print(red("└─ ⛔ Non-interactive shell: ROOT command skipped (use --yes-all to auto-run root, or run interactively)."))
                            executed_digest.append(f"ROOT_SKIPPED_NONINTERACTIVE `{cmd_str[:80]}`")
                            active_msgs.append({"role": "tool", "tool_call_id": tc_id, "content": "SKIPPED: root command requires interactive y/n approval or --yes-all."})
                            continue
                        ans_norm = ans.strip().lower()
                        if ans_norm == "q":
                            print(red("└─ Cancelled by user."))
                            aborted = True
                            active_msgs.append({"role": "tool", "tool_call_id": tc_id, "content": "User cancelled execution."})
                            break
                        if ans_norm not in ("y", "yes"):
                            print(red("└─ ⊘ Declined by user (not executed)."))
                            executed_digest.append(f"ROOT_DECLINED `{cmd_str[:80]}`")
                            active_msgs.append({"role": "tool", "tool_call_id": tc_id, "content": "User declined to run this root command."})
                            continue
                    print(red(f"│  [streaming live]"))
                    ensure_valid_cwd(st)
                    rc, out, ms = exec_shell_cmd(cmd_str, st.cwd, as_root=(not escalated), stream=True)
                    print(red(f"└─ exit {rc} ({ms}ms)"))
                    real_exec_counts["root"] += 1
                    executed_digest.append(f"ROOT `{cmd_str[:80]}` (rc={rc})")
                    last_tool_note = f"root exit={rc}"
                    obs_note = "\nOBSERVE: Read EXIT_CODE and OUTPUT carefully in <think> before your next step."
                    if rc != 0:
                        print(yellow(f"  🔎 Observed: root command FAILED (exit={rc}) — analyzing before next step..."), flush=True)
                        obs_note = f"\nOBSERVE: Command FAILED (exit={rc})! Think carefully in <think> about why before retrying or changing approach."
                    else:
                        print(dim(f"  🔎 Observed: exit 0 ({len(out)} chars output) — analyzing next step..."), flush=True)
                    active_msgs.append({"role": "tool", "tool_call_id": tc_id, "content": f"EXIT_CODE={rc}\nOUTPUT:\n{out}{obs_note}"})
                else:
                    if not st.auto_yes:
                        ans = prompt_interactive(green("│  Run command? [Y/n/q]: "))
                        if ans is None:
                            print(dim("└─ Non-interactive shell requires --yes-all (or --yes) to run commands."))
                            aborted = True
                            active_msgs.append({"role": "tool", "tool_call_id": tc_id, "content": "SKIPPED: non-interactive shell requires --yes-all."})
                            break
                        ans_norm = ans.strip().lower()
                        if ans_norm == "q":
                            print(dim("└─ Cancelled by user."))
                            aborted = True
                            active_msgs.append({"role": "tool", "tool_call_id": tc_id, "content": "User cancelled execution."})
                            break
                        if ans_norm == "n":
                            print(dim("└─ Skipped by user."))
                            executed_digest.append(f"SKIPPED `{cmd_str[:80]}`")
                            active_msgs.append({"role": "tool", "tool_call_id": tc_id, "content": "User declined this command."})
                            continue
                    print(green(f"│  [streaming live]"))
                    ensure_valid_cwd(st)
                    rc, out, ms = exec_shell_cmd(cmd_str, st.cwd, as_root=False, stream=True)
                    print(green(f"└─ exit {rc} ({ms}ms)"))
                    real_exec_counts["shell"] += 1
                    executed_digest.append(f"SHELL `{cmd_str[:80]}` (rc={rc})")
                    last_tool_note = f"shell exit={rc}"
                    auto_chk_notes = []
                    for _tgt in _extract_redirect_targets(cmd_str, st.cwd):
                        _ok_v, _err_v = _auto_verify_file(_tgt)
                        if _ok_v:
                            pending_syntax_errors.pop(_tgt, None)
                            print(dim(f"  ✓ Syntax verified: {_tgt}"), flush=True)
                            auto_chk_notes.append(f"AUTO_SYNTAX_CHECK=OK ({_tgt})")
                        else:
                            pending_syntax_errors[_tgt] = _err_v
                            print(red_bold(f"  ✗ AUTO-VERIFY FAILED: {_err_v}"), flush=True)
                            auto_chk_notes.append(f"AUTO_SYNTAX_CHECK=FAIL: {_err_v}")
                    if rc != 0:
                        print(yellow(f"  🔎 Observed: shell command FAILED (exit={rc}) — analyzing before next step..."), flush=True)
                        obs_note = f"\nOBSERVE: Command FAILED (exit={rc})! Think carefully in <think> about the exact error before retrying or changing approach."
                    else:
                        print(dim(f"  🔎 Observed: exit 0 ({len(out)} chars output) — analyzing next step..."), flush=True)
                        obs_note = "\nOBSERVE: Read EXIT_CODE and OUTPUT carefully in <think> before your next step."
                    if auto_chk_notes:
                        obs_note += "\n" + "\n".join(auto_chk_notes)
                        if any("FAIL:" in x for x in auto_chk_notes):
                            obs_note += "\nFIX REQUIRED: Do NOT report success — fix the syntax error above and re-verify!"
                    active_msgs.append({"role": "tool", "tool_call_id": tc_id, "content": f"EXIT_CODE={rc}\nOUTPUT:\n{out}{obs_note}"})

            elif fn_name == "read_file":
                target = str(args.get("path") or "")
                print(dim(f"┌─ [{step_lbl}] ") + cyan("READ") + dim(f" {target}"))
                ok, res, meta = tool_read_file(st.cwd, args)
                print((green("└─ ✓ ") + dim(meta)) if ok else (red("└─ ✗ ") + red(res)))
                real_exec_counts["other"] += 1
                executed_digest.append(f"READ `{target}`")
                active_msgs.append({"role": "tool", "tool_call_id": tc_id, "content": res})

            elif fn_name == "list_dir":
                target = str(args.get("path") or ".")
                print(dim(f"┌─ [{step_lbl}] ") + cyan("LIST") + dim(f" {target}"))
                ok, res, meta = tool_list_dir(st.cwd, args)
                print((green("└─ ✓ ") + dim(meta)) if ok else (red("└─ ✗ ") + red(res)))
                real_exec_counts["other"] += 1
                executed_digest.append(f"LIST `{target}`")
                active_msgs.append({"role": "tool", "tool_call_id": tc_id, "content": res})

            elif fn_name == "search_files":
                pat = str(args.get("pattern") or "")
                target = str(args.get("path") or ".")
                print(dim(f"┌─ [{step_lbl}] ") + cyan("SEARCH") + dim(f" /{pat}/ in {target}"))
                ok, res, meta = tool_search_files(st.cwd, args)
                print((green("└─ ✓ ") + dim(meta)) if ok else (red("└─ ✗ ") + red(res)))
                real_exec_counts["other"] += 1
                executed_digest.append(f"SEARCH `{pat}`")
                active_msgs.append({"role": "tool", "tool_call_id": tc_id, "content": res})

            elif fn_name == "glob_files":
                pat = str(args.get("pattern") or "")
                target = str(args.get("path") or ".")
                print(dim(f"┌─ [{step_lbl}] ") + cyan("GLOB") + dim(f" {pat} in {target}"))
                ok, res, meta = tool_glob_files(st.cwd, args)
                print((green("└─ ✓ ") + dim(meta)) if ok else (red("└─ ✗ ") + red(res)))
                real_exec_counts["other"] += 1
                executed_digest.append(f"GLOB `{pat}`")
                active_msgs.append({"role": "tool", "tool_call_id": tc_id, "content": res})

            elif fn_name == "fetch_url":
                url = str(args.get("url") or "")
                print(dim(f"┌─ [{step_lbl}] ") + cyan("FETCH") + dim(f" {url}"))
                ok, res, meta = tool_fetch_url(args, st.blocked_port)
                print((green("└─ ✓ ") + dim(meta)) if ok else (red("└─ ✗ ") + red(res)))
                real_exec_counts["other"] += 1
                executed_digest.append(f"FETCH `{url[:80]}`")
                active_msgs.append({"role": "tool", "tool_call_id": tc_id, "content": res})

            elif fn_name == "undo_last_edit":
                print(dim(f"┌─ [{step_lbl}] ") + yellow("UNDO"))
                if st.no_exec:
                    print(dim("└─ [plan-only] skipped (--no-exec)"))
                    active_msgs.append({"role": "tool", "tool_call_id": tc_id, "content": "PLAN_ONLY: undo skipped."})
                    continue
                ok, msg_u = pop_and_restore_backup(st.tmp_dir, st.session)
                print((green("└─ ✓ ") + white(msg_u)) if ok else (red("└─ ✗ ") + red(msg_u)))
                real_exec_counts["other"] += 1
                executed_digest.append(f"UNDO ({'ok' if ok else 'miss'})")
                active_msgs.append({"role": "tool", "tool_call_id": tc_id, "content": msg_u})

            elif fn_name == "todo_plan":
                act_p = str(args.get("action") or "show").strip().lower()
                print(dim(f"┌─ [{step_lbl}] ") + cyan("PLAN") + dim(f" ({act_p})"))
                ok, msg_p = tool_todo_plan(st, args)
                if ok:
                    for pln in msg_p.splitlines():
                        print(white(f"│  {pln}"))
                    print(green("└─ ✓ plan updated" if act_p in ("set", "update", "clear") else "└─ ✓ plan shown"))
                else:
                    print(red(f"└─ ✗ {msg_p}"))
                real_exec_counts["other"] += 1
                executed_digest.append(f"PLAN `{act_p}`")
                active_msgs.append({"role": "tool", "tool_call_id": tc_id, "content": msg_p})

            elif fn_name == "git_ops":
                act_g = str(args.get("action") or "status").strip().lower()
                rp_lbl = str(args.get("repo_path") or "").strip()
                hdr_g = f" {act_g}" + (f" ({rp_lbl})" if rp_lbl else "")
                print(dim(f"┌─ [{step_lbl}] ") + cyan("GIT") + dim(hdr_g))
                ok, res_g, meta_g = tool_git_ops(st, st.cwd, args, st.tmp_dir, st.session)
                print((green("└─ ✓ ") + dim(meta_g)) if ok else (red("└─ ✗ ") + red(res_g)))
                real_exec_counts["other"] += 1
                executed_digest.append(f"GIT `{act_g}`")
                active_msgs.append({"role": "tool", "tool_call_id": tc_id, "content": res_g})

            elif fn_name == "verify_project":
                target_v = str(args.get("path") or ".").strip()
                print(dim(f"┌─ [{step_lbl}] ") + cyan("VERIFY") + dim(f" {target_v}"))
                ok, res_v, meta_v = tool_verify_project(st.cwd, args)
                print((green("└─ ✓ ") + dim(meta_v)) if ok else (red_bold("└─ ✗ ") + red(meta_v)))
                if not ok:
                    for vln in res_v.splitlines()[1:6]:
                        print(red(f"│  {vln}"))
                real_exec_counts["other"] += 1
                executed_digest.append(f"VERIFY `{target_v}` ({'pass' if ok else 'fail'})")
                last_tool_note = f"verify {target_v} ({'pass' if ok else 'fail'})"
                active_msgs.append({"role": "tool", "tool_call_id": tc_id, "content": res_v})

            elif fn_name == "multi_edit":
                target = str(args.get("path") or "")
                print(dim(f"┌─ [{step_lbl}] ") + green_bold("MULTI_EDIT") + dim(f" {target}"))
                if st.no_exec:
                    print(dim("└─ [plan-only] skipped (--no-exec)"))
                    active_msgs.append({"role": "tool", "tool_call_id": tc_id, "content": f"PLAN_ONLY: skipped MULTI_EDIT {target}"})
                    continue
                if not st.auto_yes:
                    ans = prompt_interactive(green(f"│  Apply MULTI_EDIT to {target}? [Y/n/q]: "))
                    if ans is None:
                        print(dim("└─ Non-interactive shell requires --yes-all to modify files."))
                        aborted = True
                        active_msgs.append({"role": "tool", "tool_call_id": tc_id, "content": "SKIPPED: requires --yes-all."})
                        break
                    ans_norm = ans.strip().lower()
                    if ans_norm == "q":
                        aborted = True
                        active_msgs.append({"role": "tool", "tool_call_id": tc_id, "content": "User cancelled."})
                        break
                    if ans_norm == "n":
                        print(dim("└─ Skipped by user."))
                        active_msgs.append({"role": "tool", "tool_call_id": tc_id, "content": "User declined file modification."})
                        continue
                ok, res, diff_info = tool_multi_edit(st.cwd, args, st.tmp_dir, st.session)
                if ok and diff_info:
                    print_diff(diff_info[0], diff_info[1], diff_info[2])
                    print(green(f"└─ ✓ {res}"))
                else:
                    print(red(f"└─ ✗ {res}"))
                real_exec_counts["file"] += 1
                executed_digest.append(f"MULTI_EDIT `{target}`")
                abs_t = resolve_path(st.cwd, target)
                if ok:
                    _ok_v, _err_v = _auto_verify_file(abs_t)
                    if _ok_v:
                        pending_syntax_errors.pop(abs_t, None)
                        if os.path.splitext(abs_t)[1].lower() in AUTO_VERIFY_EXTS:
                            print(dim(f"  ✓ Syntax verified: {abs_t}"), flush=True)
                            res += "\nAUTO_SYNTAX_CHECK=OK"
                    else:
                        pending_syntax_errors[abs_t] = _err_v
                        print(red_bold(f"  ✗ AUTO-VERIFY FAILED: {_err_v}"), flush=True)
                        res += f"\nAUTO_SYNTAX_CHECK=FAIL: {_err_v}\nFIX REQUIRED: Fix this syntax error in <think> before claiming done!"
                last_tool_note = f"multi_edit {target} ({'ok' if ok else 'err'})"
                active_msgs.append({"role": "tool", "tool_call_id": tc_id, "content": res})

            elif fn_name in ("write_file", "edit_file"):
                target = str(args.get("path") or "")
                label = "WRITE" if fn_name == "write_file" else "EDIT"
                print(dim(f"┌─ [{step_lbl}] ") + green_bold(label) + dim(f" {target}"))
                if st.no_exec:
                    print(dim("└─ [plan-only] skipped (--no-exec)"))
                    active_msgs.append({"role": "tool", "tool_call_id": tc_id, "content": f"PLAN_ONLY: skipped {label} {target}"})
                    continue
                if not st.auto_yes:
                    ans = prompt_interactive(green(f"│  Apply {label} to {target}? [Y/n/q]: "))
                    if ans is None:
                        print(dim("└─ Non-interactive shell requires --yes-all to modify files."))
                        aborted = True
                        active_msgs.append({"role": "tool", "tool_call_id": tc_id, "content": "SKIPPED: requires --yes-all."})
                        break
                    ans_norm = ans.strip().lower()
                    if ans_norm == "q":
                        aborted = True
                        active_msgs.append({"role": "tool", "tool_call_id": tc_id, "content": "User cancelled."})
                        break
                    if ans_norm == "n":
                        print(dim("└─ Skipped by user."))
                        active_msgs.append({"role": "tool", "tool_call_id": tc_id, "content": "User declined file modification."})
                        continue
                if fn_name == "write_file":
                    ok, res, meta = tool_write_file(st.cwd, args, st.tmp_dir, st.session)
                    print((green("└─ ✓ ") + dim(meta)) if ok else (red("└─ ✗ ") + red(res)))
                    real_exec_counts["file"] += 1
                    executed_digest.append(f"WRITE `{target}`")
                    abs_t = resolve_path(st.cwd, target)
                    if ok:
                        _ok_v, _err_v = _auto_verify_file(abs_t)
                        if _ok_v:
                            pending_syntax_errors.pop(abs_t, None)
                            if os.path.splitext(abs_t)[1].lower() in AUTO_VERIFY_EXTS:
                                print(dim(f"  ✓ Syntax verified: {abs_t}"), flush=True)
                                res += "\nAUTO_SYNTAX_CHECK=OK"
                        else:
                            pending_syntax_errors[abs_t] = _err_v
                            print(red_bold(f"  ✗ AUTO-VERIFY FAILED: {_err_v}"), flush=True)
                            res += f"\nAUTO_SYNTAX_CHECK=FAIL: {_err_v}\nFIX REQUIRED: Fix this syntax error in <think> before claiming done!"
                    last_tool_note = f"write {target} ({'ok' if ok else 'err'})"
                    active_msgs.append({"role": "tool", "tool_call_id": tc_id, "content": res})
                else:
                    ok, res, diff_info = tool_edit_file(st.cwd, args, st.tmp_dir, st.session)
                    if ok and diff_info:
                        print_diff(diff_info[0], diff_info[1], diff_info[2])
                        print(green(f"└─ ✓ {res}"))
                    else:
                        print(red(f"└─ ✗ {res}"))
                    real_exec_counts["file"] += 1
                    executed_digest.append(f"EDIT `{target}`")
                    abs_t = resolve_path(st.cwd, target)
                    if ok:
                        _ok_v, _err_v = _auto_verify_file(abs_t)
                        if _ok_v:
                            pending_syntax_errors.pop(abs_t, None)
                            if os.path.splitext(abs_t)[1].lower() in AUTO_VERIFY_EXTS:
                                print(dim(f"  ✓ Syntax verified: {abs_t}"), flush=True)
                                res += "\nAUTO_SYNTAX_CHECK=OK"
                        else:
                            pending_syntax_errors[abs_t] = _err_v
                            print(red_bold(f"  ✗ AUTO-VERIFY FAILED: {_err_v}"), flush=True)
                            res += f"\nAUTO_SYNTAX_CHECK=FAIL: {_err_v}\nFIX REQUIRED: Fix this syntax error in <think> before claiming done!"
                    last_tool_note = f"edit {target} ({'ok' if ok else 'err'})"
                    active_msgs.append({"role": "tool", "tool_call_id": tc_id, "content": res})

        if aborted:
            break

    elapsed = time.time() - t_start
    if final_answer:
        print_ai_output(final_answer)
    elif aborted:
        print_ai_output("Stopped by user. Progress saved in /tmp memory.")

    real_total = sum(real_exec_counts.values())
    if real_total > 0:
        parts_v = []
        if real_exec_counts["shell"]: parts_v.append(f"{real_exec_counts['shell']} shell")
        if real_exec_counts["root"]: parts_v.append(f"{real_exec_counts['root']} root")
        if real_exec_counts["file"]: parts_v.append(f"{real_exec_counts['file']} file")
        if real_exec_counts["other"]: parts_v.append(f"{real_exec_counts['other']} inspect/net")
        ver_str = green(f"Verified: {real_total} real ({', '.join(parts_v)})")
    else:
        ver_str = yellow("Verified: 0 real tools (text-only reply — NO command ran)")

    tok_part = f" • {turn_tokens:,} tokens" if turn_tokens > 0 else ""
    print(dim(f"  ✓ {elapsed:.1f}s • {steps_used} step(s){tok_part} • {st.provider}/{st.model}"))
    print(f"  {ver_str}")

    # Store actions in a SEPARATE JSON field so the LLM never mimics fake '[Actions this turn: ...]' receipts!
    clean_persisted, _ = strip_fake_receipts(final_answer or "Stopped by user.")
    st.data["messages"].append({"role": "user", "content": history_user_content, "ts": now_iso()})
    st.data["messages"].append({"role": "assistant", "content": clean_persisted, "actions": executed_digest, "ts": now_iso()})
    save_history(st.hist_path, st.data)
    append_log(st.log_path, "USER", history_user_content)
    for item in executed_digest:
        append_log(st.log_path, "TOOL", item)
    append_log(st.log_path, "AGENT", clean_persisted)
    return 0

def run_repl(st, initial_attachments=None):
    queued_attachments = list(initial_attachments or [])
    if queued_attachments:
        print(cyan(f"  📎 Queued for next message: ") + white(", ".join(queued_attachments)))
    print(dim("  Interactive OpenCode REPL ready. Commands: /help /plan /diff /pin /unpin /context /export /retry /status /inspect /reports /think /keys /undo /model /cd /clear /exit"))
    allow_pipe_repl = (os.environ.get("TB_RA_REPL", "0") == "1" and not sys.stdin.isatty())
    while True:
        try:
            if allow_pipe_repl:
                line = sys.stdin.readline()
                if line == "":
                    break
            else:
                line = prompt_interactive(cyan(f"\n[{st.session}] ") + white_bold("❯ "))
        except (EOFError, KeyboardInterrupt):
            print("")
            break
        if line is None:
            break
        text = line.strip()
        if not text:
            continue
        if text in ("/exit", "/quit", "exit", "quit"):
            print(dim("  Bye! Session saved in " + st.hist_path))
            break
        if text == "/help":
            print(white("  /help                Show slash commands"))
            print(white("  /status              Show provider, model, cwd, memory & tokens"))
            print(white("  /context             Show context budget, project guide, pins & plan"))
            print(white("  /plan [clear]        Show or clear persistent task checklist"))
            print(white("  /diff                Show git diff (or latest backup checkpoint info)"))
            print(white("  /pin <note>          Pin rule/fact to survive context compaction"))
            print(white("  /unpin [idx|all]     Remove one pinned note or clear all pins"))
            print(white("  /export [path]       Export session transcript as Markdown (chmod 600)"))
            print(white("  /retry               Re-run the last user prompt cleanly"))
            print(white("  /inspect [dir] [msg] Run tree + safe read + bug/leak audit (-i) with optional focus"))
            print(white("  /reports             List saved -i inspection reports"))
            print(white("  /think [on|off]      Toggle live Thinking -> Act -> Observe boxes"))
            print(white("  /attach <file>       Attach file to next message (repeatable)"))
            print(white("  /detach              Clear queued attachments"))
            print(white("  /model <id>          Switch active Gemini model mid-session"))
            print(white("  /keys                List masked Gemini API key pool & cooldowns"))
            print(white("  /undo                Revert last write_file/edit_file/multi_edit checkpoint"))
            print(white("  /cd <dir>            Change working directory"))
            print(white("  /clear               Reset /tmp memory for this session"))
            print(white("  /exit                Exit REPL"))
            continue
        if text == "/plan" or text.startswith("/plan "):
            arg_p = text[5:].strip().lower()
            if arg_p == "clear":
                st.data["plan"] = []
                save_history(st.hist_path, st.data)
                print(green("  ✓ Cleared active task plan."))
            else:
                print(white(format_todo_plan(st.data.get("plan") or [])))
            continue
        if text == "/diff":
            ok_d, out_d, meta_d = tool_git_ops(st, st.cwd, {"action": "diff"}, st.tmp_dir, st.session)
            if ok_d:
                print(cyan(f"  [{meta_d}]"))
                for dln in out_d.splitlines()[:120]:
                    if dln.startswith("+") and not dln.startswith("+++"):
                        print(green("  " + dln))
                    elif dln.startswith("-") and not dln.startswith("---"):
                        print(red("  " + dln))
                    else:
                        print(white("  " + dln))
            else:
                idx_p = backup_index_path(st.tmp_dir, st.session)
                if os.path.isfile(idx_p):
                    try:
                        bks = json.load(open(idx_p, encoding="utf-8"))
                        if isinstance(bks, list) and bks:
                            last_bk = bks[-1]
                            print(white(f"  No git diff ({out_d}). Latest backup: {last_bk.get('path')} @ {last_bk.get('ts')}"))
                        else:
                            print(dim(f"  No git diff ({out_d}) and backup stack is empty."))
                    except Exception:
                        print(dim(f"  No git diff ({out_d})."))
                else:
                    print(dim(f"  No git diff ({out_d}) and no saved backups."))
            continue
        if text == "/pin" or text.startswith("/pin "):
            note = text[4:].strip()
            pins = list(st.data.get("pins") or [])
            if not note:
                if not pins:
                    print(dim("  (no pinned notes yet — use /pin <note>)"))
                else:
                    for i, pn in enumerate(pins, start=1):
                        print(white(f"  {i}. {pn}"))
            else:
                pins.append(note[:300])
                st.data["pins"] = pins[-20:]
                save_history(st.hist_path, st.data)
                print(green(f"  ✓ Pinned note #{len(st.data['pins'])}: {note[:100]}"))
            continue
        if text == "/unpin" or text.startswith("/unpin "):
            arg_u = text[6:].strip().lower()
            pins = list(st.data.get("pins") or [])
            if arg_u == "all":
                st.data["pins"] = []
                save_history(st.hist_path, st.data)
                print(green("  ✓ Cleared all pinned notes."))
            elif arg_u.isdigit():
                idx_u = int(arg_u)
                if 1 <= idx_u <= len(pins):
                    rem = pins.pop(idx_u - 1)
                    st.data["pins"] = pins
                    save_history(st.hist_path, st.data)
                    print(green(f"  ✓ Removed pin #{idx_u}: {rem[:80]}"))
                else:
                    print(red(f"  ✗ Invalid pin index {idx_u} (1..{len(pins)})."))
            else:
                print(dim("  Usage: /unpin <index> | /unpin all"))
            continue
        if text == "/context":
            proj_c = load_project_context(st.cwd)
            msgs_c = st.data.get("messages") or []
            pins_c = st.data.get("pins") or []
            plan_c = st.data.get("plan") or []
            cps_c = st.data.get("git_checkpoints") or []
            sum_len = len(str(st.data.get("summary") or ""))
            bk_cnt = 0
            idx_p = backup_index_path(st.tmp_dir, st.session)
            if os.path.isfile(idx_p):
                try:
                    raw_b = json.load(open(idx_p, encoding="utf-8"))
                    bk_cnt = len(raw_b) if isinstance(raw_b, list) else 0
                except Exception:
                    bk_cnt = 0
            print(cyan(f"  Session '{st.session}' context budget:"))
            print(white(f"  messages={len(msgs_c)}/{MAX_HISTORY} | summary={sum_len} chars | tokens={st.total_tokens:,}"))
            print(white(f"  pins={len(pins_c)} | plan_steps={len(plan_c)} | undo_backups={bk_cnt} | git_snaps={len(cps_c)}"))
            print(white(f"  project_ctx={len(proj_c)} chars | keys={len(st.api_keys)} | model={st.model}"))
            if pins_c:
                print(dim("  Pinned: " + "; ".join(p[:50] for p in pins_c[:4])))
            continue
        if text == "/export" or text.startswith("/export "):
            ep_raw = text[7:].strip().strip('"').strip("'")
            try:
                out_md = export_session_markdown(st, ep_raw)
                print(green(f"  ✓ Exported session transcript -> {out_md} (chmod 600)"))
            except Exception as e:
                print(red(f"  ✗ Export failed: {e}"))
            continue
        if text == "/retry":
            lp = str(st.data.get("last_prompt") or "").strip()
            if not lp:
                print(dim("  (no previous prompt to retry yet)"))
                continue
            print(cyan(f"  ↻ Retrying last prompt: {lp[:90]}"))
            run_atts = list(queued_attachments)
            queued_attachments.clear()
            run_turn(st, lp, attachments=run_atts)
            continue
        if text == "/keys":
            st.print_key_pool()
            continue
        if text == "/reports":
            r_files = sorted(
                [os.path.join(st.tmp_dir, fn) for fn in os.listdir(st.tmp_dir) if fn.startswith("tbrowser_inspect_") and fn.endswith(".md")],
                key=lambda p: os.path.getmtime(p),
                reverse=True,
            )[:10] if os.path.isdir(st.tmp_dir) else []
            if not r_files:
                print(dim("  (no inspection reports yet — run /inspect)"))
            else:
                for rf in r_files:
                    print(white(f"  • {os.path.basename(rf)} ({os.path.getsize(rf)} bytes) -> {rf}"))
            continue
        if text == "/think" or text.startswith("/think "):
            arg_t = text[6:].strip().lower()
            if arg_t in ("on", "1", "true", "yes"):
                st.show_thinking = True
            elif arg_t in ("off", "0", "false", "no"):
                st.show_thinking = False
            else:
                st.show_thinking = not st.show_thinking
            print(green(f"  ✓ Live thinking display -> {'ON' if st.show_thinking else 'OFF'}"))
            continue
        if text == "/inspect" or text.startswith("/inspect "):
            insp_raw = text[8:].strip()
            insp_arg = ""
            insp_prompt = ""
            if insp_raw:
                first_tok, _, rest_tok = insp_raw.partition(" ")
                first_clean = first_tok.strip('"').strip("'")
                if first_clean and (os.path.isdir(resolve_path(st.cwd, first_clean)) or first_clean.startswith(("/", "./", "../", "~"))):
                    insp_arg = first_clean
                    insp_prompt = rest_tok.strip()
                else:
                    insp_prompt = insp_raw
            run_atts = list(queued_attachments)
            queued_attachments.clear()
            run_turn(st, insp_prompt, attachments=run_atts, inspect_mode=True, inspect_root=insp_arg, inspect_depth=st.inspect_depth)
            continue
        if text == "/status":
            print(white(f"  provider={st.provider} | model={st.model} | cwd={st.cwd}"))
            print(white(f"  session={st.session} | msgs={len(st.data.get('messages', []))} | tokens={st.total_tokens:,}"))
            if queued_attachments:
                print(cyan(f"  queued attachments: {', '.join(queued_attachments)}"))
            continue
        if text.startswith("/attach "):
            p_raw = text[8:].strip().strip('"').strip("'")
            if p_raw:
                queued_attachments.append(p_raw)
                print(green(f"  ✓ Queued attachment: {p_raw} (total: {len(queued_attachments)})"))
            continue
        if text == "/detach":
            queued_attachments.clear()
            print(green("  ✓ Cleared queued attachments."))
            continue
        if text == "/clear":
            st.data = load_history(st.hist_path, st.session, reset=True)
            print(green("  ✓ Session memory cleared."))
            continue
        if text == "/undo":
            ok, msg_u = pop_and_restore_backup(st.tmp_dir, st.session)
            print((green("  ✓ ") + white(msg_u)) if ok else (red("  ✗ ") + red(msg_u)))
            continue
        if text.startswith("/model "):
            st.model = text[7:].strip() or st.model
            print(green(f"  ✓ Switched model -> {st.model}"))
            continue
        if text.startswith("/provider "):
            want = text[10:].strip().lower()
            if want in ("gemini", "google"):
                print(white("  Already using gemini (Gemini-only multi-key mode)"))
            else:
                print(red(f"  ✗ Groq API removed — only 'gemini' is supported (use /keys to check pool)."))
            continue
        if text.startswith("/cd "):
            nxt = resolve_path(st.cwd, text[4:].strip())
            if os.path.isdir(nxt):
                st.cwd = nxt
                print(green(f"  ✓ cwd -> {st.cwd}"))
            else:
                print(red(f"  ✗ Not a directory: {nxt}"))
            continue
        run_atts = list(queued_attachments)
        queued_attachments.clear()
        run_turn(st, text, attachments=run_atts)
    return 0

def main():
    st = AgentState()
    prompt = os.environ.get("TB_RA_PROMPT", "").strip()
    attachments = _parse_attach_env(os.environ.get("TB_RA_ATTACH", ""))
    force_repl = os.environ.get("TB_RA_REPL", "0") == "1"
    repl_mode = force_repl or (not prompt and not attachments and not st.inspect_mode)
    uid = os.geteuid() if hasattr(os, "geteuid") else -1

    print_header(st.provider, st.model, st.cwd, uid, st.session, st.hist_path, st.auto_yes, st.auto_root, st.no_exec, len(st.api_keys), repl_mode, inspect_mode=st.inspect_mode, show_thinking=st.show_thinking)

    if repl_mode:
        if not force_repl and not prompt and not attachments and not sys.stdin.isatty():
            # Allow piped one-shot or graceful hint in non-TTY
            print(white("Usage: tbrowser -r [-i] [-a \"<prompt>\"] [--attach <file>] [--inspect-root <dir>] [--yes-all] [--model <id>] [--session <name>] [--cwd <dir>] [--steps <n>] [--no-exec] [--new]"))
            sys.exit(1)
        sys.exit(run_repl(st, initial_attachments=attachments))
    sys.exit(run_turn(st, prompt, attachments=attachments, inspect_mode=st.inspect_mode, inspect_root=st.inspect_root, inspect_depth=st.inspect_depth))

if __name__ == "__main__":
    main()
TBROOTAGENTPY
}
"""
    }

    fun generateRootAgentCaseBlock(): String {
        return """    # ===== [22] Standalone OpenCode Root Agent ULTRA (0% tbrowser server!) =====
    -r|--root-agent|-ra|-ri|-ria|-rai)
        case "${'$'}cmd" in
            -ri|-ria|-rai) _tb_run_root_agent -i "${'$'}@" ;;
            *) _tb_run_root_agent "${'$'}@" ;;
        esac
        exit ${'$'}?
        ;;
"""
    }
}
