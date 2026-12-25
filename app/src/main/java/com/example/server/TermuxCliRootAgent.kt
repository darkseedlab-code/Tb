package com.example.server

/**
 * Standalone OpenCode-style Root & Phone AI Agent (`tbrowser -r -a "<prompt>" --yes-all`).
 *
 * Guarantees:
 * - 0% tbrowser server/CLI usage: never calls ensure_server, never hits :8765, never exposes run_tbrowser.
 * - Exact ANSI colors: Bright White for AI thinking/output, Bright Green for normal commands,
 *   Bright Red for root commands (and escalated su/sudo/doas inside run_shell).
 * - Mandatory interactive [y/N/q] confirmation before EVERY root command, even with --yes-all.
 * - Brick-protection guardrails block catastrophic commands unconditionally.
 * - Separate persistent /tmp session memory, reuses ~/.config/tbrowser/agent.env (Groq + Gemini).
 */
object TermuxCliRootAgent {

    fun generateRootAgentUsageBlock(): String = """    echo ""
    echo "[22] Standalone OpenCode Root Agent (0% tbrowser, Per-Command Root y/n!):"
    echo "  -r -a \"<prompt>\" [opts]           OpenCode-style shell/file/root AI agent (NO :8765 server!)"
    echo "  --root-agent \"<prompt>\" [opts]    Same standalone mode (also supports: -ra \"<prompt>\")"
    echo "      Colors: White=AI thinking/output | Green=normal commands | Red=ROOT commands (y/n!)"
    echo "      Tools : run_shell, run_root, read_file, write_file, edit_file (diff), list_dir, search_files"
    echo "      --yes-all | --yes | -y        Auto-run non-root tools; ROOT STILL asks [y/N/q] EVERY time!"
    echo "      --provider <gemini|groq>      Pick AI provider (or shorthand: --gemini | --groq)"
    echo "      --model <model_id>            Model override (gemini-4-hydrogen | openai/gpt-oss-120b)"
    echo "      --session <name>              Separate /tmp memory workspace (default: default)"
    echo "      --cwd <dir>                   Working directory for OpenCode file/shell tools"
    echo "      --steps <n>                   Max agent steps (default: 12, max: 30)"
    echo "      --no-exec | --plan            Preview actions & diffs without executing"
    echo "      --new | --fresh               Reset root agent /tmp session memory"
"""

    fun generateRootAgentHelperBlock(): String {
        val d = "$"
        return """
# ===== Standalone OpenCode Root Agent Helper (0% tbrowser server) =====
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

    # Load saved keys/defaults from local agent.env without overriding explicit env vars
    if [ -f "${d}_ra_conf" ]; then
        local _k _v
        while IFS='=' read -r _k _v || [ -n "${d}_k" ]; do
            case "${d}_k" in
                ""|\#*) continue ;;
                GROQ_API_KEY)
                    _v="${d}{_v#\"}"; _v="${d}{_v%\"}"; _v="${d}{_v#\'}"; _v="${d}{_v%\'}"
                    [ -z "${d}GROQ_API_KEY" ] && GROQ_API_KEY="${d}_v"
                    ;;
                GROQ_MODEL)
                    _v="${d}{_v#\"}"; _v="${d}{_v%\"}"; _v="${d}{_v#\'}"; _v="${d}{_v%\'}"
                    [ -z "${d}GROQ_MODEL" ] && GROQ_MODEL="${d}_v"
                    ;;
                GROQ_API_BASE)
                    _v="${d}{_v#\"}"; _v="${d}{_v%\"}"; _v="${d}{_v#\'}"; _v="${d}{_v%\'}"
                    [ -z "${d}GROQ_API_BASE" ] && GROQ_API_BASE="${d}_v"
                    ;;
                GEMINI_API_KEY)
                    _v="${d}{_v#\"}"; _v="${d}{_v%\"}"; _v="${d}{_v#\'}"; _v="${d}{_v%\'}"
                    [ -z "${d}GEMINI_API_KEY" ] && GEMINI_API_KEY="${d}_v"
                    ;;
                GEMINI_MODEL)
                    _v="${d}{_v#\"}"; _v="${d}{_v%\"}"; _v="${d}{_v#\'}"; _v="${d}{_v%\'}"
                    [ -z "${d}GEMINI_MODEL" ] && GEMINI_MODEL="${d}_v"
                    ;;
                GEMINI_API_BASE)
                    _v="${d}{_v#\"}"; _v="${d}{_v%\"}"; _v="${d}{_v#\'}"; _v="${d}{_v%\'}"
                    [ -z "${d}GEMINI_API_BASE" ] && GEMINI_API_BASE="${d}_v"
                    ;;
                AGENT_PROVIDER)
                    _v="${d}{_v#\"}"; _v="${d}{_v%\"}"; _v="${d}{_v#\'}"; _v="${d}{_v%\'}"
                    [ -z "${d}AGENT_PROVIDER" ] && AGENT_PROVIDER="${d}_v"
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
    local _ra_steps="12"
    local _ra_yes="0"
    local _ra_noexec="0"
    local _ra_new="0"
    local _ra_cwd="${d}PWD"
    local _ra_prompt_parts=()

    while [ ${d}# -gt 0 ]; do
        case "${d}1" in
            -a|--agent|ask|-r|--root-agent|-ra) shift ;;
            --provider|-p) _ra_provider_req="${d}2"; shift 2 2>/dev/null || shift ;;
            --provider=*) _ra_provider_req="${d}{1#*=}"; shift ;;
            --gemini) _ra_provider_req="gemini"; shift ;;
            --groq) _ra_provider_req="groq"; shift ;;
            --session|-s) _ra_session="${d}2"; shift 2 2>/dev/null || shift ;;
            --session=*) _ra_session="${d}{1#*=}"; shift ;;
            --model|-m) _ra_model_override="${d}2"; shift 2 2>/dev/null || shift ;;
            --model=*) _ra_model_override="${d}{1#*=}"; shift ;;
            --cwd|-C) _ra_cwd="${d}2"; shift 2 2>/dev/null || shift ;;
            --cwd=*) _ra_cwd="${d}{1#*=}"; shift ;;
            --steps) _ra_steps="${d}2"; shift 2 2>/dev/null || shift ;;
            --steps=*) _ra_steps="${d}{1#*=}"; shift ;;
            --yes|-y|--yes-all|--allow-privileged) _ra_yes="1"; shift ;;
            --no-exec|--plan) _ra_noexec="1"; shift ;;
            --new|--fresh) _ra_new="1"; shift ;;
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

    local _ra_provider="${d}{_ra_provider_req:-${d}AGENT_PROVIDER}"
    if [ -z "${d}_ra_provider" ]; then
        if [ -n "${d}GEMINI_API_KEY" ]; then
            _ra_provider="gemini"
        else
            _ra_provider="groq"
        fi
    fi
    _ra_provider="${d}(printf '%s' "${d}_ra_provider" | tr '[:upper:]' '[:lower:]')"
    case "${d}_ra_provider" in
        google|gemini) _ra_provider="gemini" ;;
        *) _ra_provider="groq" ;;
    esac

    local _ra_key="" _ra_model="" _ra_base=""
    if [ "${d}_ra_provider" = "gemini" ]; then
        _ra_key="${d}GEMINI_API_KEY"
        _ra_model="${d}{_ra_model_override:-${d}{GEMINI_MODEL:-gemini-4-hydrogen}}"
        _ra_base="${d}{GEMINI_API_BASE:-https://generativelanguage.googleapis.com/v1beta/openai}"
    else
        _ra_key="${d}GROQ_API_KEY"
        _ra_model="${d}{_ra_model_override:-${d}{GROQ_MODEL:-openai/gpt-oss-120b}}"
        _ra_base="${d}{GROQ_API_BASE:-https://api.groq.com/openai/v1}"
    fi

    local _ra_prompt="${d}{_ra_prompt_parts[*]}"
    if [ -z "${d}_ra_prompt" ]; then
        echo "Usage: tbrowser -r -a \"<prompt>\" [--yes-all] [--provider gemini|groq] [--model <id>] [--session <name>] [--cwd <dir>] [--steps <n>] [--no-exec] [--new]"
        return 1
    fi

    if [ -z "${d}_ra_key" ]; then
        echo "[!] No API key configured for provider '${d}_ra_provider'."
        echo "    Save Gemini key: tbrowser agent gemini-key <KEY>"
        echo "    Save Groq key  : tbrowser agent key <gsk_...>"
        return 1
    fi

    TB_RA_PROMPT="${d}_ra_prompt" \
    TB_RA_PROVIDER="${d}_ra_provider" \
    TB_RA_SESSION="${d}_ra_session" \
    TB_RA_API_KEY="${d}_ra_key" \
    TB_RA_MODEL="${d}_ra_model" \
    TB_RA_BASE="${d}_ra_base" \
    TB_RA_TMP="${d}_ra_tmp" \
    TB_RA_CWD="${d}_ra_cwd" \
    TB_RA_STEPS="${d}_ra_steps" \
    TB_RA_YES="${d}_ra_yes" \
    TB_RA_NOEXEC="${d}_ra_noexec" \
    TB_RA_NEW="${d}_ra_new" \
    python3 -c 'import os; exec(compile(os.fdopen(3, "r", encoding="utf-8").read(), "<tbrowser-root-agent>", "exec"))' 3<<'TBROOTAGENTPY'
import datetime, difflib, json, os, re, shutil, subprocess, sys, time, urllib.error, urllib.request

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
GROQ_FALLBACK_PRIORITY = [
    "openai/gpt-oss-120b",
    "openai/gpt-oss-20b",
    "qwen/qwen3.8-27b",
    "qwen/qwen3-32b",
    "moonshotai/kimi-k2-instruct",
    "llama-3.1-8b-instant",
    "allam-2-7b",
]
GEMINI_FALLBACK_PRIORITY = [
    "gemini-4-hydrogen",
    "gemini-3.5-flash-lite",
    "gemini-3.8-flash",
]

MAX_HISTORY = 40
MAX_TOOL_OUT_CHARS = 3500
MAX_FILE_READ_CHARS = 12000
MAX_SEARCH_HITS = 80
SKIP_DIRS = {".git", "node_modules", "__pycache__", ".gradle", "build", ".venv", "venv"}

SYSTEM_PROMPT = (
    "You are OpenCode Root Agent — a sharp, autonomous standalone coding & Android system assistant running directly on the user's device.\n"
    "You have ZERO browser tools and must NEVER invoke tbrowser or port 8765.\n"
    "Available tools:\n"
    "- run_shell: Run normal non-root shell commands (files, git, python, pkg, curl, diagnostics).\n"
    "- run_root: Run a rooted command via su -c (user ALWAYS approves [y/N/q] individually before EVERY execution!).\n"
    "- read_file: Read a file with line numbers (supports start_line, end_line).\n"
    "- write_file: Create or overwrite a file cleanly.\n"
    "- edit_file: Apply a surgical exact-match replacement and show a unified diff.\n"
    "- list_dir: List files and directories with sizes.\n"
    "- search_files: Search files by regex/text pattern (skips binary/build dirs).\n"
    "Workflow: Explore -> Read -> Think -> Act minimally -> Verify -> Summarize concisely.\n"
    "Safety: Never put su/sudo/doas inside run_shell; always call run_root so the user sees it in red and approves y/n.\n"
    "Be direct, accurate, and grounded strictly in tool output."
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
            "description": "Create or overwrite a text file (creates parent directories automatically).",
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
            "description": "Replace an exact unique text block in a file and preview a colored unified diff.",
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
]

def now_iso():
    return datetime.datetime.now(datetime.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")

def sanitize_session(s):
    s = (s or "default").strip()
    s = re.sub(r"[^A-Za-z0-9._-]", "_", s)[:48]
    return s or "default"

def strip_quoted(cmd):
    # Remove single/double quoted literals so echo "sudo" or grep "su" doesn't false-positive.
    # Keep $(...) / backtick content intact by scanning character-by-character for quotes.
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
                    # preserve command substitution inside double quotes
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
    stripped = strip_quoted(cmd)
    if ROOT_CMD_TOKEN_RE.search(stripped):
        return True
    return False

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
                return data
        except Exception:
            pass
    return {"session": session, "messages": [], "summary": "", "updated_at": now_iso()}

def save_history(path, data):
    msgs = data.get("messages", [])
    if len(msgs) > MAX_HISTORY:
        overflow = msgs[:-MAX_HISTORY]
        old_sum = str(data.get("summary", "")).strip()
        bits = [f"{m.get('role', '?')}: {str(m.get('content', '')).replace(chr(10), ' ')[:140]}" for m in overflow[-10:]]
        merged = (old_sum + "\n" + "\n".join(bits)).strip()
        if len(merged) > 3000:
            merged = merged[-3000:]
        data["summary"] = merged
        data["messages"] = msgs[-MAX_HISTORY:]
    data["updated_at"] = now_iso()
    os.makedirs(os.path.dirname(path) or ".", exist_ok=True)
    tmp_f = path + ".tmp"
    with open(tmp_f, "w", encoding="utf-8") as f:
        json.dump(data, f, ensure_ascii=False, indent=2)
    os.replace(tmp_f, path)

def append_log(log_path, role, text):
    try:
        with open(log_path, "a", encoding="utf-8") as f:
            one = (text or "").replace("\n", " \\n ")[:1000]
            f.write(f"[{now_iso()}] {role}: {one}\n")
    except Exception:
        pass

def print_header(provider, model, cwd, uid, session, hist_path, auto_yes, no_exec):
    mode = "PLAN-ONLY" if no_exec else ("AUTO NON-ROOT | ROOT=Y/N" if auto_yes else "INTERACTIVE | ROOT=Y/N")
    print(dim("╭──────────────────────────────────────────────────────────────╮"))
    print(dim("│ ") + white_bold("OPENCODE ROOT AGENT") + dim("  •  0% tbrowser  •  ") + red_bold("ROOT GUARD ON") + dim("         │"))
    print(dim("│ ") + dim("provider: ") + white(provider) + dim("  model: ") + white(model))
    print(dim("│ ") + dim("cwd: ") + white(cwd) + dim("  uid: ") + (red_bold(str(uid)) if uid == 0 else green(str(uid))) + dim("  mode: ") + white(mode))
    print(dim("│ ") + dim("session: ") + white(session) + dim("  memory: ") + dim(hist_path))
    print(dim("│ ") + dim("colors: ") + white("AI/thinking") + dim(" | ") + green("normal cmd") + dim(" | ") + red_bold("root cmd (y/n)"))
    print(dim("╰──────────────────────────────────────────────────────────────╯"))

def print_ai_thinking(text):
    if not text:
        return
    for line in text.splitlines():
        print(white(f"  💭 {line}"))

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
    shown = diff_lines[:60]
    for dl in shown:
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
    # Even when stdout/stdin are redirected, allow real interactive approval via /dev/tty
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

def fetch_available_models(api_base, api_key):
    url = api_base.rstrip("/") + "/models"
    req = urllib.request.Request(
        url,
        headers={"Authorization": f"Bearer {api_key}", "User-Agent": "opencode-root-agent/7.0"},
        method="GET",
    )
    try:
        with urllib.request.urlopen(req, timeout=20) as resp:
            data = json.loads(resp.read().decode("utf-8"))
        out = []
        for m in data.get("data", []):
            mid = (m.get("id") or "").strip()
            if mid.startswith("models/"):
                mid = mid[len("models/"):]
            if mid:
                out.append(mid)
        return out
    except Exception:
        return []

def pick_fallback_model(models, failed_model, provider):
    chat = [m for m in models if m != failed_model and not any(h in m.lower() for h in NON_CHAT_HINTS)]
    if not chat:
        return None
    prio = GEMINI_FALLBACK_PRIORITY if provider == "gemini" else GROQ_FALLBACK_PRIORITY
    for pref in prio:
        if pref != failed_model and pref in chat:
            return pref
    return chat[0]

def call_llm(api_base, api_key, model, messages, provider):
    label = "Gemini" if provider == "gemini" else "Groq"
    url = api_base.rstrip("/") + "/chat/completions"
    payload = {
        "model": model,
        "messages": messages,
        "tools": TOOLS,
        "tool_choice": "auto",
        "temperature": 0.2,
    }
    req = urllib.request.Request(
        url,
        data=json.dumps(payload).encode("utf-8"),
        headers={
            "Authorization": f"Bearer {api_key}",
            "Content-Type": "application/json",
            "User-Agent": "opencode-root-agent/7.0",
        },
        method="POST",
    )
    for attempt in range(4):
        try:
            with urllib.request.urlopen(req, timeout=90) as resp:
                return json.loads(resp.read().decode("utf-8"))
        except urllib.error.HTTPError as e:
            err_body = ""
            try:
                err_body = e.read().decode("utf-8", errors="replace")[:450]
            except Exception:
                pass
            if e.code == 429 and attempt < 3:
                wait_s = parse_retry_wait(err_body, e.headers)
                print(white(f"  [i] {label} 429 rate limit — waiting {wait_s:.1f}s & retrying ({attempt + 1}/3)..."), flush=True)
                time.sleep(wait_s)
                continue
            raise RuntimeError(f"{label} API HTTP {e.code}: {err_body}")
        except Exception as e:
            raise RuntimeError(f"{label} API error: {e}")

def exec_shell_cmd(command, cwd, as_root=False):
    t0 = time.time()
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
    try:
        proc = subprocess.run(
            argv,
            cwd=cwd,
            stdout=subprocess.PIPE,
            stderr=subprocess.STDOUT,
            text=True,
            timeout=90,
            shell=False,
        )
        ms = int((time.time() - t0) * 1000)
        out = proc.stdout or ""
        return proc.returncode, clip_text(out.strip() or "(no output)"), ms
    except subprocess.TimeoutExpired:
        return 124, "Command timed out after 90s", int((time.time() - t0) * 1000)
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
    meta = f"{path} (lines {start}-{stop} of {total})"
    return True, formatted or "(empty file)", meta

def tool_write_file(cwd, args):
    path = resolve_path(cwd, args.get("path", ""))
    content = args.get("content")
    if content is None:
        return False, "Missing 'content' argument.", ""
    content = str(content)
    try:
        os.makedirs(os.path.dirname(path) or ".", exist_ok=True)
        with open(path, "w", encoding="utf-8") as f:
            f.write(content)
    except PermissionError:
        return False, f"Permission denied writing {path} (use run_root with user y/n approval if needed)", ""
    except Exception as e:
        return False, f"Write error: {e}", ""
    n_lines = content.count("\n") + (1 if content and not content.endswith("\n") else 0)
    return True, f"Wrote {len(content)} bytes ({n_lines} lines) to {path}", f"{path} (+{n_lines} lines)"

def tool_edit_file(cwd, args):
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
        return False, f"old_text not found in {path}", None
    if count > 1:
        return False, f"old_text matched {count} times in {path}; provide more context for a unique match.", None
    updated = src.replace(old_text, new_text, 1)
    try:
        with open(path, "w", encoding="utf-8") as f:
            f.write(updated)
    except PermissionError:
        return False, f"Permission denied writing {path}", None
    return True, f"Updated {path} (1 replacement).", (src, updated, path)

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
                sz = os.path.getsize(full)
                rows.append(f"[FILE] {name} ({sz} B)")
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
                if len(files_iter) > 3000:
                    break
            if len(files_iter) > 3000:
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
                chunk = bf.read(512)
                if b"\x00" in chunk:
                    continue
            with open(fp, "r", encoding="utf-8", errors="ignore") as f:
                for ln_no, line in enumerate(f, start=1):
                    matched = rx.search(line) if use_rx else (pattern.lower() in line.lower())
                    if matched:
                        rel = os.path.relpath(fp, cwd) if target.startswith(cwd) else fp
                        hits.append(f"{rel}:{ln_no}: {line.rstrip()[:160]}")
                        if len(hits) >= MAX_SEARCH_HITS:
                            break
        except Exception:
            continue
    return True, "\n".join(hits) or f"No matches for '{pattern}'", f"{len(hits)} hit(s)"

def main():
    provider = os.environ.get("TB_RA_PROVIDER", "groq").strip().lower()
    if provider not in ("groq", "gemini"):
        provider = "groq"
    api_key = os.environ.get("TB_RA_API_KEY", "").strip()
    default_base = "https://generativelanguage.googleapis.com/v1beta/openai" if provider == "gemini" else "https://api.groq.com/openai/v1"
    default_model = "gemini-4-hydrogen" if provider == "gemini" else "openai/gpt-oss-120b"
    api_base = os.environ.get("TB_RA_BASE", default_base).strip() or default_base
    model = os.environ.get("TB_RA_MODEL", default_model).strip() or default_model
    session = sanitize_session(os.environ.get("TB_RA_SESSION", "default"))
    tmp_dir = os.environ.get("TB_RA_TMP", "/tmp").strip() or "/tmp"
    cwd = resolve_path(os.getcwd(), os.environ.get("TB_RA_CWD", os.getcwd()))
    if not os.path.isdir(cwd):
        cwd = os.getcwd()
    prompt = os.environ.get("TB_RA_PROMPT", "").strip()
    auto_yes = os.environ.get("TB_RA_YES", "0") == "1"
    no_exec = os.environ.get("TB_RA_NOEXEC", "0") == "1"
    reset = os.environ.get("TB_RA_NEW", "0") == "1"
    try:
        max_steps = max(1, min(30, int(os.environ.get("TB_RA_STEPS", "12"))))
    except ValueError:
        max_steps = 12

    os.makedirs(tmp_dir, exist_ok=True)
    hist_path = os.path.join(tmp_dir, f"tbrowser_root_agent_history_{session}.json")
    log_path = os.path.join(tmp_dir, f"tbrowser_root_agent_prompts_{session}.log")

    data = load_history(hist_path, session, reset)
    prior_msgs = data.get("messages", [])
    summary = str(data.get("summary", "")).strip()

    uid = os.geteuid() if hasattr(os, "geteuid") else -1
    print_header(provider, model, cwd, uid, session, hist_path, auto_yes, no_exec)

    sys_content = SYSTEM_PROMPT + f"\nCurrent working directory: {cwd}\nProcess uid: {uid}"
    if summary:
        sys_content += "\n\nEarlier session memory summary:\n" + summary

    active_msgs = [{"role": "system", "content": sys_content}]
    for m in prior_msgs:
        r = m.get("role")
        txt = str(m.get("content", "")).strip()
        if r in ("user", "assistant") and txt:
            active_msgs.append({"role": r, "content": txt})
    active_msgs.append({"role": "user", "content": prompt})

    executed_digest = []
    failed_models = set()
    final_answer = ""
    aborted = False

    def next_alt_model(cur_model, is_overload=False):
        prio = GEMINI_FALLBACK_PRIORITY if provider == "gemini" else GROQ_FALLBACK_PRIORITY
        if is_overload:
            for cand in prio:
                if cand != cur_model and cand not in failed_models:
                    return cand
        avail = [m for m in fetch_available_models(api_base, api_key) if m not in failed_models]
        return pick_fallback_model(avail, cur_model, provider)

    for step in range(1, max_steps + 1):
        resp = None
        for _fb_try in range(3):
            try:
                resp = call_llm(api_base, api_key, model, active_msgs, provider)
                break
            except Exception as e:
                err_s = str(e)
                is_missing = ("HTTP 404" in err_s or "model_not_found" in err_s)
                is_overload = ("HTTP 503" in err_s or "HTTP 504" in err_s or "UNAVAILABLE" in err_s or "high demand" in err_s.lower())
                if is_missing or is_overload:
                    failed_models.add(model)
                    alt = next_alt_model(model, is_overload=is_overload)
                    if alt and alt not in failed_models:
                        why = "overloaded (503/504)" if is_overload else "unavailable (404)"
                        print(white(f"  [i] Model '{model}' {why} — switching to '{alt}'"), flush=True)
                        model = alt
                        continue
                print(red_bold(f"[!] {err_s}"), file=sys.stderr)
                if executed_digest:
                    partial = f"Stopped early ({err_s[:160]}).\n[Actions this turn: " + " ; ".join(executed_digest) + "]"
                    data["messages"].append({"role": "user", "content": prompt, "ts": now_iso()})
                    data["messages"].append({"role": "assistant", "content": partial, "ts": now_iso()})
                    save_history(hist_path, data)
                append_log(log_path, "USER", prompt)
                append_log(log_path, "ERROR", err_s)
                sys.exit(1)
        if resp is None:
            print(red_bold("[!] All fallback models failed."), file=sys.stderr)
            sys.exit(1)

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
        if combined_think:
            print_ai_thinking(combined_think)

        if not tool_calls:
            final_answer = clean_content or "(done)"
            break

        if clean_content:
            print(white(f"  {clean_content}"))

        active_msgs.append({
            "role": "assistant",
            "content": raw_content or None,
            "tool_calls": tool_calls,
        })

        for tc in tool_calls:
            tc_id = tc.get("id") or f"call_{step}"
            fn = tc.get("function") or {}
            fn_name = fn.get("name", "")
            raw_args = fn.get("arguments") or "{}"
            try:
                args = json.loads(raw_args) if isinstance(raw_args, str) else raw_args
            except Exception:
                args = {}

            # Enforce 0% tbrowser: explicitly block any hallucinated run_tbrowser tool call
            if fn_name not in ("run_shell", "run_root", "read_file", "write_file", "edit_file", "list_dir", "search_files"):
                print(red(f"  🛑 Blocked unknown/disallowed tool: {fn_name}"))
                active_msgs.append({
                    "role": "tool",
                    "tool_call_id": tc_id,
                    "content": f"BLOCKED: tool '{fn_name}' is not available in -r standalone mode (0% tbrowser). Use run_shell, run_root, read_file, write_file, edit_file, list_dir, or search_files.",
                })
                continue

            print("")
            if fn_name in ("run_shell", "run_root"):
                cmd_str = str(args.get("command") or "").strip()
                reason = str(args.get("reason") or "").strip()
                if not cmd_str:
                    active_msgs.append({"role": "tool", "tool_call_id": tc_id, "content": "ERROR: empty command"})
                    continue

                # Auto-reclassify any su/sudo/doas escalation inside run_shell as ROOT
                escalated = (fn_name == "run_shell" and is_root_escalation(cmd_str))
                is_root_cmd = (fn_name == "run_root") or escalated

                if is_root_cmd:
                    badge = "ROOT ESCALATION" if escalated else "ROOT COMMAND"
                    print(red_bold(f"┌─ [Step {step}/{max_steps}] ⚠ {badge} (su) ─────────────────────"))
                    if reason:
                        print(white(f"│  reason : {reason}"))
                    print(red_bold(f"│  # {cmd_str}"))
                else:
                    print(dim(f"┌─ [Step {step}/{max_steps}] ") + green_bold("SHELL") + dim(" ────────────────────────────────"))
                    if reason:
                        print(white(f"│  reason : {reason}"))
                    print(green(f"│  \x24 {cmd_str}"))

                block_reason = is_destructive(cmd_str)
                if block_reason:
                    print(red_bold(f"└─ 🛑 BLOCKED BY BRICK-GUARD: {block_reason}"))
                    executed_digest.append(f"BLOCKED `{cmd_str[:80]}`")
                    active_msgs.append({"role": "tool", "tool_call_id": tc_id, "content": f"BLOCKED: {block_reason}"})
                    continue

                if no_exec:
                    print(dim("└─ [plan-only] skipped (--no-exec)"))
                    executed_digest.append(f"PLANNED `{cmd_str[:80]}`")
                    active_msgs.append({"role": "tool", "tool_call_id": tc_id, "content": f"PLAN_ONLY: skipped '{cmd_str}'"})
                    continue

                if is_root_cmd:
                    # MANDATORY y/n confirmation for EVERY root command — ignores --yes-all!
                    ans = prompt_interactive(red_bold("│  Allow ROOT command? [y/N/q]: "))
                    if ans is None:
                        print(red("└─ ⛔ Non-interactive shell: ROOT command skipped (requires interactive y/n)."))
                        executed_digest.append(f"ROOT_SKIPPED_NONINTERACTIVE `{cmd_str[:80]}`")
                        active_msgs.append({
                            "role": "tool",
                            "tool_call_id": tc_id,
                            "content": "SKIPPED: root command ALWAYS requires interactive y/n approval from the user.",
                        })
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
                    # Execute via su -c (unless already escalated command itself starts with su/sudo)
                    rc, out, ms = exec_shell_cmd(cmd_str, cwd, as_root=(not escalated))
                    print(red(f"└─ exit {rc} ({ms}ms):"))
                    for line in clip_text(out, 1500).splitlines():
                        print(white(f"   {line}"))
                    executed_digest.append(f"ROOT `{cmd_str[:80]}` (rc={rc})")
                    active_msgs.append({"role": "tool", "tool_call_id": tc_id, "content": f"EXIT_CODE={rc}\nOUTPUT:\n{out}"})
                else:
                    should_run = auto_yes
                    if not should_run:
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
                    rc, out, ms = exec_shell_cmd(cmd_str, cwd, as_root=False)
                    print(green(f"└─ exit {rc} ({ms}ms):"))
                    for line in clip_text(out, 1500).splitlines():
                        print(white(f"   {line}"))
                    executed_digest.append(f"SHELL `{cmd_str[:80]}` (rc={rc})")
                    active_msgs.append({"role": "tool", "tool_call_id": tc_id, "content": f"EXIT_CODE={rc}\nOUTPUT:\n{out}"})

            elif fn_name == "read_file":
                target = str(args.get("path") or "")
                print(dim(f"┌─ [Step {step}/{max_steps}] ") + cyan("READ") + dim(f" {target}"))
                ok, res, meta = tool_read_file(cwd, args)
                print((green("└─ ✓ ") + dim(meta)) if ok else (red("└─ ✗ ") + red(res)))
                executed_digest.append(f"READ `{target}`")
                active_msgs.append({"role": "tool", "tool_call_id": tc_id, "content": res})

            elif fn_name == "list_dir":
                target = str(args.get("path") or ".")
                print(dim(f"┌─ [Step {step}/{max_steps}] ") + cyan("LIST") + dim(f" {target}"))
                ok, res, meta = tool_list_dir(cwd, args)
                print((green("└─ ✓ ") + dim(meta)) if ok else (red("└─ ✗ ") + red(res)))
                executed_digest.append(f"LIST `{target}`")
                active_msgs.append({"role": "tool", "tool_call_id": tc_id, "content": res})

            elif fn_name == "search_files":
                pat = str(args.get("pattern") or "")
                target = str(args.get("path") or ".")
                print(dim(f"┌─ [Step {step}/{max_steps}] ") + cyan("SEARCH") + dim(f" /{pat}/ in {target}"))
                ok, res, meta = tool_search_files(cwd, args)
                print((green("└─ ✓ ") + dim(meta)) if ok else (red("└─ ✗ ") + red(res)))
                executed_digest.append(f"SEARCH `{pat}`")
                active_msgs.append({"role": "tool", "tool_call_id": tc_id, "content": res})

            elif fn_name in ("write_file", "edit_file"):
                target = str(args.get("path") or "")
                label = "WRITE" if fn_name == "write_file" else "EDIT"
                print(dim(f"┌─ [Step {step}/{max_steps}] ") + green_bold(label) + dim(f" {target}"))
                if no_exec:
                    print(dim("└─ [plan-only] skipped (--no-exec)"))
                    active_msgs.append({"role": "tool", "tool_call_id": tc_id, "content": f"PLAN_ONLY: skipped {label} {target}"})
                    continue
                if not auto_yes:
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
                    ok, res, meta = tool_write_file(cwd, args)
                    print((green("└─ ✓ ") + dim(meta)) if ok else (red("└─ ✗ ") + red(res)))
                    executed_digest.append(f"WRITE `{target}`")
                    active_msgs.append({"role": "tool", "tool_call_id": tc_id, "content": res})
                else:
                    ok, res, diff_info = tool_edit_file(cwd, args)
                    if ok and diff_info:
                        print_diff(diff_info[0], diff_info[1], diff_info[2])
                        print(green(f"└─ ✓ {res}"))
                    else:
                        print(red(f"└─ ✗ {res}"))
                    executed_digest.append(f"EDIT `{target}`")
                    active_msgs.append({"role": "tool", "tool_call_id": tc_id, "content": res})

        if aborted:
            break
    else:
        final_answer = f"Reached max steps ({max_steps}). Run a follow-up 'tbrowser -r -a \"continue\" --yes-all' to keep going from saved memory."

    if final_answer:
        print_ai_output(final_answer)
    elif aborted:
        print_ai_output("Stopped by user. Progress saved in /tmp memory.")

    persisted_assistant = final_answer or "Stopped by user."
    if executed_digest:
        persisted_assistant += "\n[Actions this turn: " + " ; ".join(executed_digest) + "]"

    data["messages"].append({"role": "user", "content": prompt, "ts": now_iso()})
    data["messages"].append({"role": "assistant", "content": persisted_assistant, "ts": now_iso()})
    save_history(hist_path, data)
    append_log(log_path, "USER", prompt)
    for item in executed_digest:
        append_log(log_path, "TOOL", item)
    append_log(log_path, "AGENT", final_answer or "Stopped by user.")

if __name__ == "__main__":
    main()
TBROOTAGENTPY
}
"""
    }

    fun generateRootAgentCaseBlock(): String {
        return """    # ===== [22] Standalone OpenCode Root Agent (0% tbrowser server, y/n root gate!) =====
    -r|--root-agent|-ra)
        _tb_run_root_agent "${'$'}@"
        exit ${'$'}?
        ;;
"""
    }
}
