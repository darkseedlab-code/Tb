package com.example.server

/**
 * Ultra-Pro v5.0 CLI Extension (110+ additional browser, web-audit, visual QA,
 * storage CRUD, bookmark/snippet/macro, network diagnostics & developer commands).
 * Injected cleanly into TermuxCliScriptGenerator to keep CLI generation modular.
 */
object TermuxCliUltraCommands {

    fun generateUltraUsageBlock(): String = """    echo ""
    echo "[10] Deep Web, Content, Accessibility & SEO Auditors (20 tools):"
    echo "  headings | scripts | styles | iframes | videos | svgs | fonts | comments"
    echo "  hidden | aria | a11y | seo | wordcount | emails | phones | socials"
    echo "  rss | manifest | globals | cookies-js"
    echo ""
    echo "[11] Advanced Interaction, Visual QA & Live DOM Editing (25 tools):"
    echo "  click-text <txt> | click-all <sel> [max] | clear-input <sel> | focus <sel> | blur [sel]"
    echo "  check <sel> [on|off] | doubleclick <sel> | rightclick <sel>"
    echo "  scroll-percent <0-100> | scroll-pos | zoom <0.5-3.0|reset>"
    echo "  darkmode [on|off] | reader [on|off] | outline [on|off]"
    echo "  hide <sel> | show <sel> | remove <sel> | set-attr <sel> <attr> <val>"
    echo "  set-text <sel> <txt> | set-html <sel> <html> | inject-js-url <url>"
    echo "  title | url | viewport | ua"
    echo ""
    echo "[12] Storage CRUD, Web Vitals, XPath, Markdown & Form Tools (24 tools):"
    echo "  ls-get [key] | ls-set <k> <v> | ls-del <k> | ls-clear"
    echo "  ss-get [key] | ss-set <k> <v> | ss-del <k> | ss-clear"
    echo "  indexeddb | caches | sw | resources [type] [limit] | vitals | colors"
    echo "  computed <sel> [prop] | xpath <expr> [limit] | selector-count <sel> | exists <sel>"
    echo "  text-find <query> [limit] | markdown | jsonld | microdata | broken-imgs"
    echo "  forms-fill <json_map>"
    echo ""
    echo "[13] Bookmarks, Reusable JS Snippets & Multi-Step Macros (12 tools):"
    echo "  bookmark <add|list|open|del> [name] [url]"
    echo "  snippet <add|list|run|del> [name] [js_code]"
    echo "  macro <add|list|run|del> [name] ['open url; wait #id; click .btn']"
    echo ""
    echo "[14] Network, HTTP, TLS, Favicon, CSP, Cookie & Cache Toolkit (20 tools):"
    echo "  http-head <url> | http-options <url> | cors-check <url> [origin]"
    echo "  http-get <url> | http-post <url> [body]"
    echo "  port-check <host> <port> [ms] | port-scan <host> | dns-all <host> | rdns <ip>"
    echo "  ip-info | tls-ciphers <host> [port] | sitemap-parse <url> | robots-check <url> <path>"
    echo "  well-known <url> | favicon-hash <url> | csp-parse <url> | cookie-audit <url>"
    echo "  cache-audit <url> | url-parse <url> | watch-url <url>"
    echo ""
    echo "[15] Developer, Crypto, Encoding, JSON, Regex, CIDR, Cron & Text (30 tools):"
    echo "  uuid [count] | rand [hex|alnum|pass|num] [len] | hash <text> [algo] | hmac <secret> <data> [algo]"
    echo "  b32 <text> | b32d <b32> | rot13 <text> | html-enc <text> | html-dec <text>"
    echo "  unicode-esc <text> | unicode-unesc <text>"
    echo "  json-pretty <json> | json-minify <json> | json-keys <json> | json-get <path> <json>"
    echo "  regex-test <pattern> <text> | regex-extract <pattern> [text]"
    echo "  time-now | time-conv <epoch|iso> | cidr <ip/prefix> | http-code <code>"
    echo "  mime <ext|mime> | chmod-calc <755|rwxr-xr-x> | cron-explain '<5-fields>'"
    echo "  diff-text <textA> <textB> | case-conv <upper|lower|title|camel|snake|kebab|pascal> <txt>"
    echo "  slugify <text> | stats-text <text> | entropy <text> | qr-ascii <text>"
    echo ""
    echo "[16] Subdomain Finder & Website Security Assessment Suite (v6.0 - 16 tools):"
    echo "  subdomains <domain> [--live]      Passive CT/OSINT Subdomain Finder + DNS check (alias: subfinder, subs)"
    echo "  sub-live <domain>                 Discover subdomains + live HTTP/HTTPS status, server & title probe"
    echo "  sub-takeover <host>               Passive CNAME & dangling cloud-service takeover risk check"
    echo "  dns-sec <domain>                  DNS & Email Security Audit: SPF, DMARC, CAA & MX (alias: mail-sec, spf-dmarc)"
    echo "  caa-check <domain>                Audit DNS CAA Certificate Authority issuance restrictions"
    echo "  waf <url>                         Passive WAF / CDN fingerprinter (Cloudflare, Akamai, AWS, Fastly...)"
    echo "  wayback <domain> [filter]         Passive Wayback Machine historical URL & JS/API asset inventory"
    echo "  clickjack <url>                   Audit X-Frame-Options & CSP frame-ancestors clickjacking defense"
    echo "  hsts-audit <url>                  Audit Strict-Transport-Security & HTTP->HTTPS redirect posture"
    echo "  methods-audit <url>               Passive HTTP OPTIONS & Allow methods hardening check"
    echo "  security-txt <url>                Fetch & validate RFC 9116 /.well-known/security.txt"
    echo "  mixed-content                     Audit live page for insecure http:// resources on https://"
    echo "  sri-audit                         Audit external <script>/<link> tags missing Subresource Integrity"
    echo "  form-audit                        Audit forms for HTTPS action, anti-CSRF tokens & tabnabbing links"
    echo "  secret-scan                       Passive client-side scan for exposed API key / token patterns (masked)"
    echo "  sec-report <url>                  Executive A+..F Website Security Assessment Scorecard (alias: site-audit)"
    echo ""
    echo "[17] Custom Local UDP/DoH DNS Server & Vercel Live DoH Generator (v6.1 - 5 tools):"
    echo "  dns-server <start|stop|status|upstream|logs|logs-clear|cache-clear|test> [args]"
    echo "  dns-record <add|list|del> [host] [A|AAAA|CNAME|TXT] [value] [ttl]"
    echo "  dns-block <add|list|del> [domain] Sinkhole/block custom domains -> 0.0.0.0"
    echo "  doh-query <domain> [type]         Query local RFC 8484 / JSON DoH endpoint (/dns-query)"
    echo "  dns-vercel [dest_dir]             Export ready-to-deploy Vercel Live DoH Server project!"
    echo ""
    echo "[18] Rooted Device Admin, System Diagnostics & Local DNS Routing (v6.2 - 17 tools):"
    echo "  root-status | su-check            Check su, Magisk/KernelSU/APatch, SELinux, BusyBox & kernel"
    echo "  root-sysinfo | sysinfo            Device model, Android SDK, RAM, uptime & storage (df -h)"
    echo "  root-props [filter]               Search Android getprop system properties"
    echo "  root-ps [filter]                  Inspect running processes (PID, USER, RSS, NAME)"
    echo "  root-netstat | sockets            Inspect active sockets & listening ports (ss/netstat)"
    echo "  root-routes | root-arp            Kernel routing table & local ARP neighbor table"
    echo "  root-iptables [filter|nat|mangle] Inspect iptables firewall/NAT rules"
    echo "  root-dns-redirect <on|off|status> [port] Route system port 53 -> Local DNS Server (:5353)"
    echo "  root-hosts <list|add|del> [domain] [ip]  View/manage Magisk systemless or /system/etc/hosts"
    echo "  root-pkgs [filter] | root-pkg-info <pkg> List installed apps & inspect APK/SDK/UID info"
    echo "  root-logcat [lines] [filter]      Capture system logcat diagnostics"
    echo "  root-dmesg [lines]                Inspect kernel ring buffer (dmesg)"
    echo "  root-battery | thermal            Inspect battery stats & thermal zone temperatures"
    echo "  root-settings <system|secure|global> [k] Read Android system/secure/global settings"
    echo "  root-exec <cmd> | su-run <cmd>    Run safe su -c admin command (with brick-protection guard)"
    echo ""
    echo "[19] Kali NetHunter Chroot Ultra Suite (v6.5 - 29 tools, Auto Termux-su Fallback!):"
    echo "  nh-status | kali-status           Auto-detect Kali NetHunter chroot, mounts, OS & DNS status"
    echo "  nh-scan | kali-scan | nh-find     Deep root + folder diagnostics to locate Kali chroot on device"
    echo "  nh-boot [ns1] [ns2] | kali-boot   One-shot bootstrap: mount + DNS sync + install tbrowser CLI"
    echo "  nh-enter | kali-shell | nh-shell  Enter interactive Kali NetHunter chroot bash shell directly!"
    echo "  nh-mount | nh-umount              Safely bind-mount / unmount /proc, /sys, /dev, /dev/pts, /sdcard"
    echo "  nh-install-cli | kali-cli         Install tbrowser CLI natively into <chroot>/usr/local/bin/tbrowser"
    echo "  nh-dns-sync [ns1] [ns2] | kali-dns Sync working DNS nameservers into <chroot>/etc/resolv.conf"
    echo "  nh-sysinfo | kali-sysinfo         Deep Kali chroot info: disk size, RAM, kernel, OS & .deb count"
    echo "  nh-ps [filter] | kali-ps          List running processes inside Kali chroot"
    echo "  nh-ports | kali-ports             Inspect listening TCP/UDP ports & sockets inside Kali chroot"
    echo "  nh-users | kali-users             List login accounts & sudo/root group members in Kali chroot"
    echo "  nh-env | kali-env                 Show runtime versions (python3, node, go, ruby, git, tbrowser)"
    echo "  nh-tools | kali-tools             Audit installed CLI tools inside Kali chroot"
    echo "  nh-update | kali-update           Run apt-get update && apt-get upgrade inside Kali chroot"
    echo "  nh-install <pkg...> | kali-install Install validated Debian/Kali packages via apt-get"
    echo "  nh-apt-search <q> | kali-search   Search Kali/Debian APT repositories (apt-cache search)"
    echo "  nh-apt-remove <pkg...> | kali-remove Remove validated packages cleanly inside Kali chroot"
    echo "  nh-apt-clean | kali-clean         Run apt-get autoremove && clean to reclaim phone storage"
    echo "  nh-repos [list|fix-https]         Inspect /etc/apt/sources.list or upgrade Kali mirror to HTTPS"
    echo "  nh-service <list|status|start|stop|restart> [svc] Manage chroot services (ssh, postgresql, nginx)"
    echo "  nh-kex <status|start|stop>        Manage Kali NetHunter KeX (VNC GUI desktop) server & displays"
    echo "  nh-ssh <status|start|stop|restart> Dedicated OpenSSH server manager + host-key bootstrap"
    echo "  nh-venv <list|create|pip> [name] [pkgs] PEP-668 safe Python 3 virtual environments (/root/venvs)"
    echo "  nh-share <ls|setup|push|pull> [file] Bridge Android /sdcard/TermuxBrowser <-> Kali /root/shared"
    echo "  nh-sync-cookies [url] | kali-cookies Export live browser session cookies -> /root/tbrowser_cookies.txt"
    echo "  nh-backup [dest_dir] | kali-backup Backup Kali APT/SSH/DNS/shell configs into timestamped .tar.gz"
    echo "  nh-path <abs_path|auto>           Override custom Kali chroot root directory path"
    echo "  nh-exec <cmd> | kali <cmd>        Run safe admin command inside Kali NetHunter chroot"
    echo ""
    echo "[20] Kali NetHunter Proxify + Tinyproxy Target-Website Capture Bridge (v6.9!):"
    echo "  proxify capture <domain|url> [--no-open] Capture ONLY target website -> /root/proxify_logs/<domain>!"
    echo "  proxify target <domain|all>       Scope proxy routing ONLY to <domain> (or 'all' websites)"
    echo "  proxify start [addr] [hp] [dir] [domain] Start tinyproxy + proxify & route traffic"
    echo "  proxify on [addr] [domain]        Route tbrowser WebView+Headless to running Proxify (all or target)"
    echo "  proxify off | proxify stop        Turn off browser proxy routing / stop Proxify + Tinyproxy"
    echo "  proxify ca                        Export Proxify MITM CA cert (/sdcard/Download/proxify_ca.crt)"
    echo "  proxify live [domain_filter]      Stream LIVE Proxify traffic in real time (optional domain filter!)"
    echo "  proxify logs [n] [domain_or_flt]  View live log tail & saved per-site request/response files"
    echo "  proxify search <keyword> [domain] Grep inside captured req/resp payloads (tokens, APIs, headers)"
    echo "  proxify domains | proxify dump <file> [domain] | proxify export [domain] [dest_dir]"
    echo "  proxify status | proxify clear [domain|all]"
"""

    fun generateUltraCaseBlock(): String {
        val d = "$"
        return """    # ===== [10] Deep Web, Content, Accessibility & SEO Auditors =====
    headings|scripts|styles|iframes|videos|svgs|fonts|comments|hidden|aria|a11y|seo|wordcount|emails|phones|socials|rss|manifest|globals|cookies-js)
        ensure_server
        fmt="${d}{TB_OUT_FMT:-text}"
        [ "${d}1" = "--json" ] && fmt="json"
        curl -s -G "${d}BASE/${d}cmd" --data-urlencode "format=${d}fmt"
        echo ""
        ;;

    # ===== [11] Advanced Interaction, Visual QA & Live DOM Editing =====
    click-text)
        ensure_server
        curl -s -G "${d}BASE/click-text" --data-urlencode "text=${d}*"
        echo ""
        ;;
    click-all)
        ensure_server
        sel="${d}1"
        lim="${d}{2:-20}"
        curl -s -G "${d}BASE/click-all" --data-urlencode "selector=${d}sel" --data-urlencode "limit=${d}lim"
        echo ""
        ;;
    clear-input|focus|blur|doubleclick|rightclick|hide|show|remove)
        ensure_server
        curl -s -G "${d}BASE/${d}cmd" --data-urlencode "selector=${d}1"
        echo ""
        ;;
    check)
        ensure_server
        sel="${d}1"
        val="${d}{2:-true}"
        [ "${d}val" = "on" ] && val="true"
        [ "${d}val" = "off" ] && val="false"
        curl -s -G "${d}BASE/check" --data-urlencode "selector=${d}sel" --data-urlencode "checked=${d}val"
        echo ""
        ;;
    scroll-percent)
        ensure_server
        curl -s -G "${d}BASE/scroll-percent" --data-urlencode "percent=${d}{1:-50}"
        echo ""
        ;;
    scroll-pos|title|url|viewport|ua)
        ensure_server
        fmt="${d}{TB_OUT_FMT:-text}"
        [ "${d}1" = "--json" ] && fmt="json"
        curl -s -G "${d}BASE/${d}cmd" --data-urlencode "format=${d}fmt"
        echo ""
        ;;
    zoom)
        ensure_server
        curl -s -G "${d}BASE/zoom" --data-urlencode "level=${d}{1:-1}"
        echo ""
        ;;
    darkmode|reader|outline)
        ensure_server
        val="${d}{1:-on}"
        en="true"
        [ "${d}val" = "off" ] || [ "${d}val" = "false" ] && en="false"
        curl -s -G "${d}BASE/${d}cmd" --data-urlencode "enabled=${d}en"
        echo ""
        ;;
    set-attr)
        ensure_server
        curl -s -G "${d}BASE/set-attr" --data-urlencode "selector=${d}1" --data-urlencode "attr=${d}2" --data-urlencode "value=${d}3"
        echo ""
        ;;
    set-text)
        ensure_server
        sel="${d}1"; shift 2>/dev/null || true
        curl -s -G "${d}BASE/set-text" --data-urlencode "selector=${d}sel" --data-urlencode "text=${d}*"
        echo ""
        ;;
    set-html)
        ensure_server
        sel="${d}1"; shift 2>/dev/null || true
        printf '%s' "${d}*" | curl -s -X POST "${d}BASE/set-html?selector=${d}(url_enc "${d}sel")" -H "Content-Type: text/plain" --data-binary @-
        echo ""
        ;;
    inject-js-url)
        ensure_server
        curl -s -G "${d}BASE/inject-js-url" --data-urlencode "url=${d}1"
        echo ""
        ;;

    # ===== [12] Storage CRUD, Web Vitals, XPath, Markdown & Forms =====
    ls-get)
        ensure_server
        curl -s -G "${d}BASE/ls/get" --data-urlencode "key=${d}1"
        echo ""
        ;;
    ls-set)
        ensure_server
        k="${d}1"; shift 2>/dev/null || true
        curl -s -G "${d}BASE/ls/set" --data-urlencode "key=${d}k" --data-urlencode "value=${d}*"
        echo ""
        ;;
    ls-del)
        ensure_server
        curl -s -G "${d}BASE/ls/del" --data-urlencode "key=${d}1"
        echo ""
        ;;
    ls-clear)
        ensure_server
        curl -s "${d}BASE/ls/clear"
        echo ""
        ;;
    ss-get)
        ensure_server
        curl -s -G "${d}BASE/ss/get" --data-urlencode "key=${d}1"
        echo ""
        ;;
    ss-set)
        ensure_server
        k="${d}1"; shift 2>/dev/null || true
        curl -s -G "${d}BASE/ss/set" --data-urlencode "key=${d}k" --data-urlencode "value=${d}*"
        echo ""
        ;;
    ss-del)
        ensure_server
        curl -s -G "${d}BASE/ss/del" --data-urlencode "key=${d}1"
        echo ""
        ;;
    ss-clear)
        ensure_server
        curl -s "${d}BASE/ss/clear"
        echo ""
        ;;
    indexeddb|caches|sw|vitals|colors|markdown|jsonld|microdata|broken-imgs)
        ensure_server
        curl -s "${d}BASE/${d}cmd"
        echo ""
        ;;
    resources)
        ensure_server
        curl -s -G "${d}BASE/resources" --data-urlencode "type=${d}1" --data-urlencode "limit=${d}{2:-100}"
        echo ""
        ;;
    computed)
        ensure_server
        curl -s -G "${d}BASE/computed" --data-urlencode "selector=${d}{1:-body}" --data-urlencode "prop=${d}2"
        echo ""
        ;;
    xpath)
        ensure_server
        curl -s -G "${d}BASE/xpath" --data-urlencode "expr=${d}{1:-//h1}" --data-urlencode "limit=${d}{2:-50}"
        echo ""
        ;;
    selector-count|exists)
        ensure_server
        curl -s -G "${d}BASE/${d}cmd" --data-urlencode "selector=${d}{1:-a}"
        echo ""
        ;;
    text-find)
        ensure_server
        curl -s -G "${d}BASE/text-find" --data-urlencode "q=${d}1" --data-urlencode "limit=${d}{2:-40}"
        echo ""
        ;;
    forms-fill)
        ensure_server
        printf '%s' "${d}{1:-{}}" | curl -s -X POST "${d}BASE/forms-fill" -H "Content-Type: application/json" --data-binary @-
        echo ""
        ;;

    # ===== [13] Bookmarks, Reusable JS Snippets & Multi-Step Macros =====
    bookmark|bm)
        ensure_server
        sub="${d}{1:-list}"; shift 2>/dev/null || true
        case "${d}sub" in
            add|save) curl -s -G "${d}BASE/bookmark/add" --data-urlencode "name=${d}1" --data-urlencode "url=${d}2" ;;
            open|go)  curl -s -G "${d}BASE/bookmark/open" --data-urlencode "name=${d}1" ;;
            del|rm)   curl -s -G "${d}BASE/bookmark/del" --data-urlencode "name=${d}1" ;;
            *)        curl -s "${d}BASE/bookmark/list" ;;
        esac
        echo ""
        ;;
    snippet|snip)
        ensure_server
        sub="${d}{1:-list}"; shift 2>/dev/null || true
        case "${d}sub" in
            add|save)
                nm="${d}1"; shift 2>/dev/null || true
                printf '%s' "${d}*" | curl -s -X POST "${d}BASE/snippet/add?name=${d}(url_enc "${d}nm")" -H "Content-Type: text/plain" --data-binary @-
                ;;
            run|exec) curl -s -G "${d}BASE/snippet/run" --data-urlencode "name=${d}1" ;;
            del|rm)   curl -s -G "${d}BASE/snippet/del" --data-urlencode "name=${d}1" ;;
            *)        curl -s "${d}BASE/snippet/list" ;;
        esac
        echo ""
        ;;
    macro)
        ensure_server
        sub="${d}{1:-list}"; shift 2>/dev/null || true
        case "${d}sub" in
            add|save)
                nm="${d}1"; shift 2>/dev/null || true
                printf '%s' "${d}*" | curl -s -X POST "${d}BASE/macro/add?name=${d}(url_enc "${d}nm")" -H "Content-Type: text/plain" --data-binary @-
                ;;
            run|play) curl -s -G "${d}BASE/macro/run" --data-urlencode "name=${d}1" ;;
            del|rm)   curl -s -G "${d}BASE/macro/del" --data-urlencode "name=${d}1" ;;
            *)        curl -s "${d}BASE/macro/list" ;;
        esac
        echo ""
        ;;

    # ===== [14] Network, HTTP, TLS, Favicon, CSP, Cookie & Cache Toolkit =====
    http-head)    ensure_server; curl -s -G "${d}BASE/net/head" --data-urlencode "url=${d}1"; echo "" ;;
    http-options) ensure_server; curl -s -G "${d}BASE/net/options" --data-urlencode "url=${d}1"; echo "" ;;
    cors-check)   ensure_server; curl -s -G "${d}BASE/net/cors" --data-urlencode "url=${d}1" --data-urlencode "origin=${d}{2:-https://example.org}"; echo "" ;;
    http-get)     ensure_server; curl -s -G "${d}BASE/net/get" --data-urlencode "url=${d}1"; echo "" ;;
    http-post)
        ensure_server
        u="${d}1"; shift 2>/dev/null || true
        printf '%s' "${d}*" | curl -s -X POST "${d}BASE/net/post?url=${d}(url_enc "${d}u")" -H "Content-Type: text/plain" --data-binary @-
        echo ""
        ;;
    port-check)   ensure_server; curl -s -G "${d}BASE/net/port" --data-urlencode "host=${d}1" --data-urlencode "port=${d}{2:-443}" --data-urlencode "timeout=${d}{3:-2000}"; echo "" ;;
    port-scan|port-scan-common) ensure_server; curl -s -G "${d}BASE/net/ports" --data-urlencode "host=${d}1"; echo "" ;;
    dns-all)      ensure_server; curl -s -G "${d}BASE/net/dns-all" --data-urlencode "host=${d}1"; echo "" ;;
    rdns|reverse-dns) ensure_server; curl -s -G "${d}BASE/net/rdns" --data-urlencode "ip=${d}1"; echo "" ;;
    ip-info)      ensure_server; curl -s "${d}BASE/net/ip-info"; echo "" ;;
    tls-ciphers)  ensure_server; curl -s -G "${d}BASE/net/tls-ciphers" --data-urlencode "host=${d}1" --data-urlencode "port=${d}{2:-443}"; echo "" ;;
    sitemap-parse) ensure_server; curl -s -G "${d}BASE/net/sitemap" --data-urlencode "url=${d}1"; echo "" ;;
    robots-check) ensure_server; curl -s -G "${d}BASE/net/robots-check" --data-urlencode "url=${d}1" --data-urlencode "path=${d}{2:-/}"; echo "" ;;
    well-known)   ensure_server; curl -s -G "${d}BASE/net/well-known" --data-urlencode "url=${d}1"; echo "" ;;
    favicon-hash) ensure_server; curl -s -G "${d}BASE/net/favicon-hash" --data-urlencode "url=${d}1"; echo "" ;;
    csp-parse)    ensure_server; curl -s -G "${d}BASE/net/csp" --data-urlencode "url=${d}1"; echo "" ;;
    cookie-audit) ensure_server; curl -s -G "${d}BASE/net/cookie-audit" --data-urlencode "url=${d}1"; echo "" ;;
    cache-audit)  ensure_server; curl -s -G "${d}BASE/net/cache-audit" --data-urlencode "url=${d}1"; echo "" ;;
    url-parse)    ensure_server; curl -s -G "${d}BASE/net/url-parse" --data-urlencode "url=${d}1"; echo "" ;;
    watch-url)    ensure_server; curl -s -G "${d}BASE/net/watch-url" --data-urlencode "url=${d}1"; echo "" ;;

    # ===== [15] Developer, Crypto, Encoding, JSON, Regex, CIDR, Cron & Text =====
    uuid)         ensure_server; curl -s -G "${d}BASE/dev/uuid" --data-urlencode "count=${d}{1:-1}"; echo "" ;;
    rand)         ensure_server; curl -s -G "${d}BASE/dev/rand" --data-urlencode "type=${d}{1:-hex}" --data-urlencode "len=${d}{2:-32}"; echo "" ;;
    hash)
        ensure_server
        txt="${d}1"; algo="${d}{2:-all}"
        printf '%s' "${d}txt" | curl -s -X POST "${d}BASE/dev/hash?algo=${d}(url_enc "${d}algo")" -H "Content-Type: text/plain" --data-binary @-
        echo ""
        ;;
    hmac)
        ensure_server
        sec="${d}1"; dat="${d}2"; algo="${d}{3:-sha256}"
        printf '%s' "${d}dat" | curl -s -X POST "${d}BASE/dev/hmac?secret=${d}(url_enc "${d}sec")&algo=${d}(url_enc "${d}algo")" -H "Content-Type: text/plain" --data-binary @-
        echo ""
        ;;
    b32|b32d|rot13|html-enc|html-dec|unicode-esc|unicode-unesc|json-pretty|json-minify|json-keys|slugify|stats-text|entropy)
        ensure_server
        printf '%s' "${d}*" | curl -s -X POST "${d}BASE/dev/${d}cmd" -H "Content-Type: text/plain" --data-binary @-
        echo ""
        ;;
    json-get)
        ensure_server
        jp="${d}1"; shift 2>/dev/null || true
        printf '%s' "${d}*" | curl -s -X POST "${d}BASE/dev/json-get?path=${d}(url_enc "${d}jp")" -H "Content-Type: text/plain" --data-binary @-
        echo ""
        ;;
    regex-test)
        ensure_server
        pat="${d}1"; shift 2>/dev/null || true
        printf '%s' "${d}*" | curl -s -X POST "${d}BASE/dev/regex-test?pattern=${d}(url_enc "${d}pat")" -H "Content-Type: text/plain" --data-binary @-
        echo ""
        ;;
    regex-extract)
        ensure_server
        pat="${d}1"; shift 2>/dev/null || true
        printf '%s' "${d}*" | curl -s -X POST "${d}BASE/dev/regex-extract?pattern=${d}(url_enc "${d}pat")" -H "Content-Type: text/plain" --data-binary @-
        echo ""
        ;;
    time-now)     ensure_server; curl -s "${d}BASE/dev/time-now"; echo "" ;;
    time-conv)    ensure_server; curl -s -G "${d}BASE/dev/time-conv" --data-urlencode "value=${d}1"; echo "" ;;
    cidr)         ensure_server; curl -s -G "${d}BASE/dev/cidr" --data-urlencode "cidr=${d}1"; echo "" ;;
    http-code)    ensure_server; curl -s -G "${d}BASE/dev/http-code" --data-urlencode "code=${d}{1:-200}"; echo "" ;;
    mime)         ensure_server; curl -s -G "${d}BASE/dev/mime" --data-urlencode "q=${d}1"; echo "" ;;
    chmod-calc)   ensure_server; curl -s -G "${d}BASE/dev/chmod" --data-urlencode "value=${d}1"; echo "" ;;
    cron-explain) ensure_server; curl -s -G "${d}BASE/dev/cron" --data-urlencode "expr=${d}*"; echo "" ;;
    diff-text)    ensure_server; curl -s -G "${d}BASE/dev/diff-text" --data-urlencode "a=${d}1" --data-urlencode "b=${d}2"; echo "" ;;
    case-conv)
        ensure_server
        m="${d}1"; shift 2>/dev/null || true
        printf '%s' "${d}*" | curl -s -X POST "${d}BASE/dev/case?mode=${d}(url_enc "${d}m")" -H "Content-Type: text/plain" --data-binary @-
        echo ""
        ;;
    qr-ascii|qr)
        ensure_server
        printf '%s' "${d}*" | curl -s -X POST "${d}BASE/dev/qr" -H "Content-Type: text/plain" --data-binary @-
        echo ""
        ;;

    # ===== [16] Subdomain Finder & Website Security Assessment Suite (v6.0) =====
    subdomains|subfinder|subs)
        ensure_server
        dom="${d}1"
        live="false"
        resolve="true"
        for a in "${d}@"; do
            case "${d}a" in
                --live|--probe) live="true" ;;
                --no-resolve|--passive) resolve="false" ;;
            esac
        done
        curl -s -G "${d}BASE/subdomains" --data-urlencode "domain=${d}dom" --data-urlencode "live=${d}live" --data-urlencode "resolve=${d}resolve"
        echo ""
        ;;
    sub-live|subprobe)
        ensure_server
        curl -s -G "${d}BASE/subdomains/live" --data-urlencode "domain=${d}1"
        echo ""
        ;;
    sub-takeover|cname-audit)
        ensure_server
        curl -s -G "${d}BASE/subdomains/takeover" --data-urlencode "host=${d}1"
        echo ""
        ;;
    dns-sec|mail-sec|spf-dmarc)
        ensure_server
        curl -s -G "${d}BASE/sec/dns-mail" --data-urlencode "domain=${d}1"
        echo ""
        ;;
    caa-check)
        ensure_server
        curl -s -G "${d}BASE/sec/caa" --data-urlencode "domain=${d}1"
        echo ""
        ;;
    waf|waf-detect)
        ensure_server
        curl -s -G "${d}BASE/sec/waf" --data-urlencode "url=${d}1"
        echo ""
        ;;
    wayback|archive-urls)
        ensure_server
        curl -s -G "${d}BASE/sec/wayback" --data-urlencode "domain=${d}1" --data-urlencode "filter=${d}2"
        echo ""
        ;;
    clickjack|frame-audit)
        ensure_server
        curl -s -G "${d}BASE/sec/clickjack" --data-urlencode "url=${d}1"
        echo ""
        ;;
    hsts-audit)
        ensure_server
        curl -s -G "${d}BASE/sec/hsts" --data-urlencode "url=${d}1"
        echo ""
        ;;
    methods-audit)
        ensure_server
        curl -s -G "${d}BASE/sec/methods" --data-urlencode "url=${d}1"
        echo ""
        ;;
    security-txt)
        ensure_server
        curl -s -G "${d}BASE/sec/security-txt" --data-urlencode "url=${d}1"
        echo ""
        ;;
    mixed-content)
        ensure_server
        curl -s -G "${d}BASE/sec/mixed-content" --data-urlencode "url=${d}1"
        echo ""
        ;;
    sri-audit)
        ensure_server
        curl -s -G "${d}BASE/sec/sri" --data-urlencode "url=${d}1"
        echo ""
        ;;
    form-audit)
        ensure_server
        curl -s -G "${d}BASE/sec/form-audit" --data-urlencode "url=${d}1"
        echo ""
        ;;
    secret-scan|leaks)
        ensure_server
        curl -s -G "${d}BASE/sec/secret-scan" --data-urlencode "url=${d}1"
        echo ""
        ;;
    sec-report|site-audit|full-audit)
        ensure_server
        curl -s -G "${d}BASE/sec/report" --data-urlencode "url=${d}1"
        echo ""
        ;;

    # ===== [17] Custom Local UDP/DoH DNS Server & Vercel Live DoH Generator (v6.1) =====
    dns-server|dnsd|local-dns)
        ensure_server
        sub="${d}{1:-status}"; shift 2>/dev/null || true
        case "${d}sub" in
            start)
                p="${d}{1:-5353}"; up="${d}2"
                curl -s -G "${d}BASE/dns-server/start" --data-urlencode "port=${d}p" --data-urlencode "upstream=${d}up"
                ;;
            stop)
                curl -s "${d}BASE/dns-server/stop"
                ;;
            upstream)
                curl -s -G "${d}BASE/dns-server/upstream" --data-urlencode "host=${d}1"
                ;;
            logs)
                curl -s -G "${d}BASE/dns-server/logs" --data-urlencode "limit=${d}{1:-40}"
                ;;
            logs-clear)
                curl -s "${d}BASE/dns-server/logs/clear"
                ;;
            cache-clear)
                curl -s "${d}BASE/dns-server/cache/clear"
                ;;
            test)
                curl -s -G "${d}BASE/dns-server/test" --data-urlencode "domain=${d}{1:-tbrowser.local}" --data-urlencode "type=${d}{2:-A}"
                ;;
            *)
                curl -s "${d}BASE/dns-server/status"
                ;;
        esac
        echo ""
        ;;
    dns-record|dns-rec)
        ensure_server
        sub="${d}{1:-list}"; shift 2>/dev/null || true
        case "${d}sub" in
            add|set)
                curl -s -G "${d}BASE/dns-server/record/add" --data-urlencode "host=${d}1" --data-urlencode "type=${d}{2:-A}" --data-urlencode "value=${d}3" --data-urlencode "ttl=${d}{4:-300}"
                ;;
            del|rm|delete)
                curl -s -G "${d}BASE/dns-server/record/del" --data-urlencode "host=${d}1" --data-urlencode "type=${d}2"
                ;;
            *)
                curl -s "${d}BASE/dns-server/record/list"
                ;;
        esac
        echo ""
        ;;
    dns-block)
        ensure_server
        sub="${d}{1:-list}"; shift 2>/dev/null || true
        case "${d}sub" in
            add|block)
                curl -s -G "${d}BASE/dns-server/block/add" --data-urlencode "domain=${d}1"
                ;;
            del|rm|unblock)
                curl -s -G "${d}BASE/dns-server/block/del" --data-urlencode "domain=${d}1"
                ;;
            *)
                curl -s "${d}BASE/dns-server/block/list"
                ;;
        esac
        echo ""
        ;;
    doh-query|doh)
        ensure_server
        curl -s -G "${d}BASE/dns-query" --data-urlencode "name=${d}{1:-example.com}" --data-urlencode "type=${d}{2:-A}"
        echo ""
        ;;
    dns-vercel|vercel-dns)
        ensure_server
        dest="${d}{1:-./vercel-dns-server}"
        tmpz="${d}{TMPDIR:-/tmp}/vercel_dns_${d}${d}.zip"
        code=${d}("${d}REAL_CURL" -s -w "%{http_code}" "${d}BASE/dns-server/vercel/zip" -o "${d}tmpz")
        if [ "${d}code" != "200" ]; then
            echo "[!] Failed to export Vercel DNS project (HTTP ${d}code)"
            rm -f "${d}tmpz"
            exit 1
        fi
        mkdir -p "${d}dest"
        if command -v unzip >/dev/null 2>&1; then
            unzip -oq "${d}tmpz" -d "${d}dest"
            if [ -d "${d}dest/vercel-dns-server" ] && [ "${d}dest" != "." ]; then
                cp -rf "${d}dest/vercel-dns-server/"* "${d}dest/" 2>/dev/null || true
                rm -rf "${d}dest/vercel-dns-server"
            fi
            rm -f "${d}tmpz"
            echo "[✓] Ready-to-deploy Vercel Live DoH Server extracted to: ${d}dest"
            echo "    Next steps:"
            echo "      cd ${d}dest"
            echo "      npm i -g vercel && vercel --prod"
        else
            mv "${d}tmpz" "${d}dest/vercel-dns-server.zip"
            echo "[✓] Saved Vercel Live DoH Server ZIP to: ${d}dest/vercel-dns-server.zip"
            echo "    Run: pkg install unzip && unzip ${d}dest/vercel-dns-server.zip"
        fi
        ;;

    # ===== [18] Rooted Device Admin, System Diagnostics & Local DNS Routing (v6.2) =====
    root-status|su-check)
        ensure_server
        curl -s "${d}BASE/root/status"
        echo ""
        ;;
    root-sysinfo|sysinfo)
        ensure_server
        curl -s "${d}BASE/root/sysinfo"
        echo ""
        ;;
    root-props|getprop)
        ensure_server
        curl -s -G "${d}BASE/root/props" --data-urlencode "filter=${d}1"
        echo ""
        ;;
    root-ps)
        ensure_server
        curl -s -G "${d}BASE/root/ps" --data-urlencode "filter=${d}1"
        echo ""
        ;;
    root-netstat|sockets)
        ensure_server
        curl -s "${d}BASE/root/netstat"
        echo ""
        ;;
    root-routes)
        ensure_server
        curl -s "${d}BASE/root/routes"
        echo ""
        ;;
    root-arp)
        ensure_server
        curl -s "${d}BASE/root/arp"
        echo ""
        ;;
    root-iptables)
        ensure_server
        curl -s -G "${d}BASE/root/iptables" --data-urlencode "table=${d}{1:-filter}"
        echo ""
        ;;
    root-dns-redirect)
        ensure_server
        curl -s -G "${d}BASE/root/dns-redirect" --data-urlencode "action=${d}{1:-status}" --data-urlencode "port=${d}{2:-5353}"
        echo ""
        ;;
    root-hosts)
        ensure_server
        curl -s -G "${d}BASE/root/hosts" --data-urlencode "action=${d}{1:-list}" --data-urlencode "domain=${d}2" --data-urlencode "ip=${d}{3:-127.0.0.1}"
        echo ""
        ;;
    root-pkgs)
        ensure_server
        curl -s -G "${d}BASE/root/pkgs" --data-urlencode "filter=${d}1" --data-urlencode "thirdParty=${d}{2:-false}"
        echo ""
        ;;
    root-pkg-info)
        ensure_server
        curl -s -G "${d}BASE/root/pkg-info" --data-urlencode "pkg=${d}1"
        echo ""
        ;;
    root-logcat)
        ensure_server
        curl -s -G "${d}BASE/root/logcat" --data-urlencode "lines=${d}{1:-80}" --data-urlencode "filter=${d}2"
        echo ""
        ;;
    root-dmesg)
        ensure_server
        curl -s -G "${d}BASE/root/dmesg" --data-urlencode "lines=${d}{1:-60}"
        echo ""
        ;;
    root-battery|thermal)
        ensure_server
        curl -s "${d}BASE/root/battery"
        echo ""
        ;;
    root-settings)
        ensure_server
        curl -s -G "${d}BASE/root/settings" --data-urlencode "ns=${d}{1:-global}" --data-urlencode "key=${d}2"
        echo ""
        ;;
    root-exec|su-run)
        ensure_server
        printf '%s' "${d}*" | curl -s -X POST "${d}BASE/root/exec" -H "Content-Type: text/plain; charset=utf-8" --data-binary @-
        echo ""
        ;;

    # ===== [19] Kali NetHunter Chroot Ultra Suite (v6.5 - 29 tools, Auto Termux-su Fallback) =====
    nh-status|kali-status)
        ensure_server
        out=${d}(curl -s "${d}BASE/nh/status")
        if printf '%s' "${d}out" | grep -qiE "NOT FOUND|chroot not detected|permission is NOT granted" && command -v su >/dev/null 2>&1; then
            su -c 'CH=""; for m in '"${d}"'(awk '\''/\/proc /{print '"${d}"'2}'\'' /proc/mounts 2>/dev/null); do b="'"${d}"'{m%/proc}"; if [ -d "'"${d}"'b/usr/bin" ] || [ -d "'"${d}"'b/bin" ]; then CH="'"${d}"'b"; break; fi; done; if [ -z "'"${d}"'CH" ]; then for p in /data/local/nhsystem/kali-arm64 /data/local/nhsystem/kali-armhf /data/local/nhsystem/kali-amd64 /data/local/nhsystem/kalifs '"${d}"'(find /data/local/nhsystem /data/local /data/data/com.termux/files/home -maxdepth 1 -mindepth 1 2>/dev/null); do if [ -d "'"${d}"'p/usr/bin" ] || [ -d "'"${d}"'p/bin" ]; then CH="'"${d}"'p"; break; fi; done; fi; if [ -z "'"${d}"'CH" ]; then echo "❌ Kali chroot not found even via Termux su."; exit 1; fi; echo "============================================================"; echo "  🐉 Kali NetHunter Chroot Status (via Termux su)"; echo "============================================================"; echo "  Chroot Path     : ✅ '"${d}"'CH"; echo "  OS Release      : '"${d}"'(grep -E "^PRETTY_NAME=" "'"${d}"'CH/etc/os-release" 2>/dev/null | head -n 1)"; echo "  DNS resolv.conf : '"${d}"'(grep "^nameserver" "'"${d}"'CH/etc/resolv.conf" 2>/dev/null | tr "\n" " ")"; if [ -x "'"${d}"'CH/usr/local/bin/tbrowser" ]; then echo "  tbrowser in Kali: ✅ Installed ('"${d}"'CH/usr/local/bin/tbrowser)"; else echo "  tbrowser in Kali: ❌ Not installed (run: tbrowser nh-boot)"; fi; echo "============================================================"'
        else
            printf '%s\n' "${d}out"
        fi
        ;;
    nh-scan|kali-scan|nh-find)
        ensure_server
        out=${d}(curl -s "${d}BASE/nh/scan")
        if printf '%s' "${d}out" | grep -qiE "DENIED|Not found automatically|Endpoint not found" && command -v su >/dev/null 2>&1; then
            printf '%s\n' "${d}out"
            echo ""
            echo "[*] Running Termux direct su scan..."
            su -c 'echo "--- /data/local/nhsystem ---"; ls -la /data/local/nhsystem 2>&1; echo "--- Detected Kali chroots ---"; for p in '"${d}"'(find /data/local/nhsystem /data/local -maxdepth 1 -mindepth 1 2>/dev/null); do if [ -d "'"${d}"'p/usr/bin" ] || [ -d "'"${d}"'p/bin" ]; then echo "  ✅ FOUND: '"${d}"'p"; fi; done'
        else
            printf '%s\n' "${d}out"
        fi
        ;;
    nh-boot|kali-boot)
        ensure_server
        ns1="${d}{1:-1.1.1.1}"
        ns2="${d}{2:-8.8.8.8}"
        out=${d}(curl -s -G "${d}BASE/nh/boot" --data-urlencode "ns1=${d}ns1" --data-urlencode "ns2=${d}ns2")
        if printf '%s' "${d}out" | grep -qiE "chroot not detected|permission is NOT granted" && command -v su >/dev/null 2>&1; then
            echo "[*] App root not granted yet — bootstrapping Kali Chroot directly via Termux su..."
            tmp_cli="${d}{TMPDIR:-/tmp}/tbrowser_nh_stage_${d}${d}.sh"
            "${d}REAL_CURL" -s "${d}BASE/cli.sh" -o "${d}tmp_cli" 2>/dev/null || cp "${d}0" "${d}tmp_cli" 2>/dev/null
            su -c "CH=''; for m in ${d}(awk '/\/proc /{print \${d}2}' /proc/mounts 2>/dev/null); do b=\"${d}{m%/proc}\"; if [ -d \"${d}b/usr/bin\" ] || [ -d \"${d}b/bin\" ]; then CH=\"${d}b\"; break; fi; done; [ -z \"${d}CH\" ] && for p in /data/local/nhsystem/kali-arm64 /data/local/nhsystem/kali-armhf /data/local/nhsystem/kali-amd64 /data/local/nhsystem/kalifs ${d}(find /data/local/nhsystem /data/local -maxdepth 1 -mindepth 1 2>/dev/null); do if [ -d \"${d}p/usr/bin\" ] || [ -d \"${d}p/bin\" ]; then CH=\"${d}p\"; break; fi; done; if [ -z \"${d}CH\" ]; then echo '❌ No Kali chroot found.'; exit 1; fi; mkdir -p \"${d}CH/proc\" \"${d}CH/sys\" \"${d}CH/dev\" \"${d}CH/dev/pts\" \"${d}CH/sdcard\" \"${d}CH/usr/local/bin\" \"${d}CH/etc\"; grep -q \" ${d}CH/proc \" /proc/mounts || mount -t proc proc \"${d}CH/proc\"; grep -q \" ${d}CH/sys \" /proc/mounts || mount -t sysfs sysfs \"${d}CH/sys\"; grep -q \" ${d}CH/dev \" /proc/mounts || mount -o bind /dev \"${d}CH/dev\"; grep -q \" ${d}CH/dev/pts \" /proc/mounts || mount -t devpts devpts \"${d}CH/dev/pts\"; [ -d /sdcard ] && (grep -q \" ${d}CH/sdcard \" /proc/mounts || mount -o bind /sdcard \"${d}CH/sdcard\"); printf 'nameserver ${d}ns1\nnameserver ${d}ns2\n' > \"${d}CH/etc/resolv.conf\"; cp '${d}tmp_cli' \"${d}CH/usr/local/bin/tbrowser\" && chmod 755 \"${d}CH/usr/local/bin/tbrowser\"; echo '============================================================'; echo '  🚀 Kali NetHunter Bootstrap Complete (via Termux su)'; echo '============================================================'; echo \"  Chroot Path  : ✅ ${d}CH\"; echo '  Mounts       : ✅ /proc /sys /dev /dev/pts /sdcard'; echo '  DNS Synced   : ✅ ${d}ns1, ${d}ns2'; echo \"  CLI Installed: ✅ ${d}CH/usr/local/bin/tbrowser (v${d}CLI_VERSION)\"; echo '  Enter Kali   : tbrowser nh-enter   (then run: tbrowser status)'; echo '============================================================'"
            rm -f "${d}tmp_cli" 2>/dev/null
        else
            printf '%s\n' "${d}out"
        fi
        ;;
    nh-enter|kali-shell|nh-shell)
        if ! command -v su >/dev/null 2>&1; then
            echo "[!] 'su' not found. Run this from Termux on a rooted Android device."
            exit 1
        fi
        echo "[*] Entering Kali NetHunter Chroot shell (type 'exit' to return to Termux)..."
        su -c 'CH=""; for m in '"${d}"'(awk '\''/\/proc /{print '"${d}"'2}'\'' /proc/mounts 2>/dev/null); do b="'"${d}"'{m%/proc}"; if [ -d "'"${d}"'b/usr/bin" ] || [ -d "'"${d}"'b/bin" ]; then CH="'"${d}"'b"; break; fi; done; [ -z "'"${d}"'CH" ] && for p in /data/local/nhsystem/kali-arm64 /data/local/nhsystem/kali-armhf /data/local/nhsystem/kali-amd64 /data/local/nhsystem/kalifs '"${d}"'(find /data/local/nhsystem /data/local -maxdepth 1 -mindepth 1 2>/dev/null); do if [ -d "'"${d}"'p/usr/bin" ] || [ -d "'"${d}"'p/bin" ]; then CH="'"${d}"'p"; break; fi; done; if [ -z "'"${d}"'CH" ]; then echo "❌ Kali chroot not found under /data/local/nhsystem/"; exit 1; fi; grep -q " '"${d}"'CH/proc " /proc/mounts || mount -t proc proc "'"${d}"'CH/proc" 2>/dev/null; grep -q " '"${d}"'CH/sys " /proc/mounts || mount -t sysfs sysfs "'"${d}"'CH/sys" 2>/dev/null; grep -q " '"${d}"'CH/dev " /proc/mounts || mount -o bind /dev "'"${d}"'CH/dev" 2>/dev/null; grep -q " '"${d}"'CH/dev/pts " /proc/mounts || mount -t devpts devpts "'"${d}"'CH/dev/pts" 2>/dev/null; CB='"${d}"'(command -v chroot 2>/dev/null || ([ -x /data/adb/magisk/busybox ] && echo "/data/adb/magisk/busybox chroot") || echo "toybox chroot"); exec '"${d}"'CB "'"${d}"'CH" /usr/bin/env -i HOME=/root USER=root TERM=xterm-256color LANG=C.UTF-8 PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin /bin/bash -l'
        ;;
    nh-mount|kali-mount)
        ensure_server
        out=${d}(curl -s "${d}BASE/nh/mount")
        if printf '%s' "${d}out" | grep -qiE "chroot not detected|permission is NOT granted" && command -v su >/dev/null 2>&1; then
            su -c 'CH=""; for m in '"${d}"'(awk '\''/\/proc /{print '"${d}"'2}'\'' /proc/mounts 2>/dev/null); do b="'"${d}"'{m%/proc}"; if [ -d "'"${d}"'b/usr/bin" ] || [ -d "'"${d}"'b/bin" ]; then CH="'"${d}"'b"; break; fi; done; [ -z "'"${d}"'CH" ] && for p in /data/local/nhsystem/kali-arm64 /data/local/nhsystem/kali-armhf /data/local/nhsystem/kali-amd64 /data/local/nhsystem/kalifs '"${d}"'(find /data/local/nhsystem /data/local -maxdepth 1 -mindepth 1 2>/dev/null); do if [ -d "'"${d}"'p/usr/bin" ] || [ -d "'"${d}"'p/bin" ]; then CH="'"${d}"'p"; break; fi; done; [ -z "'"${d}"'CH" ] && { echo "❌ Kali chroot not found"; exit 1; }; mkdir -p "'"${d}"'CH/proc" "'"${d}"'CH/sys" "'"${d}"'CH/dev" "'"${d}"'CH/dev/pts" "'"${d}"'CH/sdcard"; grep -q " '"${d}"'CH/proc " /proc/mounts || mount -t proc proc "'"${d}"'CH/proc"; grep -q " '"${d}"'CH/sys " /proc/mounts || mount -t sysfs sysfs "'"${d}"'CH/sys"; grep -q " '"${d}"'CH/dev " /proc/mounts || mount -o bind /dev "'"${d}"'CH/dev"; grep -q " '"${d}"'CH/dev/pts " /proc/mounts || mount -t devpts devpts "'"${d}"'CH/dev/pts"; [ -d /sdcard ] && (grep -q " '"${d}"'CH/sdcard " /proc/mounts || mount -o bind /sdcard "'"${d}"'CH/sdcard"); echo "✅ MOUNTED_OK (via Termux su): '"${d}"'CH"'
        else
            printf '%s\n' "${d}out"
        fi
        ;;
    nh-umount|kali-umount)
        ensure_server
        out=${d}(curl -s "${d}BASE/nh/umount")
        if printf '%s' "${d}out" | grep -qiE "chroot not detected|permission is NOT granted" && command -v su >/dev/null 2>&1; then
            su -c 'CH=""; for m in '"${d}"'(awk '\''/\/proc /{print '"${d}"'2}'\'' /proc/mounts 2>/dev/null); do b="'"${d}"'{m%/proc}"; if [ -d "'"${d}"'b/usr/bin" ] || [ -d "'"${d}"'b/bin" ]; then CH="'"${d}"'b"; break; fi; done; [ -z "'"${d}"'CH" ] && for p in /data/local/nhsystem/kali-arm64 /data/local/nhsystem/kali-armhf /data/local/nhsystem/kali-amd64 /data/local/nhsystem/kalifs '"${d}"'(find /data/local/nhsystem /data/local -maxdepth 1 -mindepth 1 2>/dev/null); do if [ -d "'"${d}"'p/usr/bin" ] || [ -d "'"${d}"'p/bin" ]; then CH="'"${d}"'p"; break; fi; done; [ -z "'"${d}"'CH" ] && { echo "❌ Kali chroot not found"; exit 1; }; for sub in /sdcard /dev/pts /dev /sys /proc; do grep -q " '"${d}"'CH'"${d}"'sub " /proc/mounts && (umount -l "'"${d}"'CH'"${d}"'sub" 2>/dev/null || umount "'"${d}"'CH'"${d}"'sub" 2>/dev/null); done; echo "✅ UNMOUNTED_OK (via Termux su): '"${d}"'CH"'
        else
            printf '%s\n' "${d}out"
        fi
        ;;
    nh-install-cli|kali-cli)
        ensure_server
        out=${d}(curl -s "${d}BASE/nh/install-cli")
        if printf '%s' "${d}out" | grep -qiE "chroot not detected|permission is NOT granted" && command -v su >/dev/null 2>&1; then
            tmp_cli="${d}{TMPDIR:-/tmp}/tbrowser_nh_cli_${d}${d}.sh"
            "${d}REAL_CURL" -s "${d}BASE/cli.sh" -o "${d}tmp_cli" 2>/dev/null || cp "${d}0" "${d}tmp_cli" 2>/dev/null
            su -c "CH=''; for m in \${d}(awk '/\/proc /{print \$2}' /proc/mounts 2>/dev/null); do b=\"\${d}{m%/proc}\"; if [ -d \"\${d}b/usr/bin\" ] || [ -d \"\${d}b/bin\" ]; then CH=\"\${d}b\"; break; fi; done; [ -z \"\${d}CH\" ] && for p in /data/local/nhsystem/kali-arm64 /data/local/nhsystem/kali-armhf /data/local/nhsystem/kali-amd64 /data/local/nhsystem/kalifs \${d}(find /data/local/nhsystem /data/local -maxdepth 1 -mindepth 1 2>/dev/null); do if [ -d \"\${d}p/usr/bin\" ] || [ -d \"\${d}p/bin\" ]; then CH=\"\${d}p\"; break; fi; done; [ -z \"\${d}CH\" ] && { echo '❌ Kali chroot not found'; exit 1; }; mkdir -p \"\${d}CH/usr/local/bin\" && cp '${d}tmp_cli' \"\${d}CH/usr/local/bin/tbrowser\" && chmod 755 \"\${d}CH/usr/local/bin/tbrowser\" && echo \"✅ Installed tbrowser v${d}CLI_VERSION into \${d}CH/usr/local/bin/tbrowser (via Termux su)\""
            rm -f "${d}tmp_cli" 2>/dev/null
        else
            printf '%s\n' "${d}out"
        fi
        ;;
    nh-dns-sync|kali-dns)
        ensure_server
        ns1="${d}{1:-1.1.1.1}"
        ns2="${d}{2:-8.8.8.8}"
        out=${d}(curl -s -G "${d}BASE/nh/dns-sync" --data-urlencode "ns1=${d}ns1" --data-urlencode "ns2=${d}ns2")
        if printf '%s' "${d}out" | grep -qiE "chroot not detected|permission is NOT granted" && command -v su >/dev/null 2>&1; then
            su -c "CH=''; for m in \${d}(awk '/\/proc /{print \$2}' /proc/mounts 2>/dev/null); do b=\"\${d}{m%/proc}\"; if [ -d \"\${d}b/usr/bin\" ] || [ -d \"\${d}b/bin\" ]; then CH=\"\${d}b\"; break; fi; done; [ -z \"\${d}CH\" ] && for p in /data/local/nhsystem/kali-arm64 /data/local/nhsystem/kali-armhf /data/local/nhsystem/kali-amd64 /data/local/nhsystem/kalifs \${d}(find /data/local/nhsystem /data/local -maxdepth 1 -mindepth 1 2>/dev/null); do if [ -d \"\${d}p/usr/bin\" ] || [ -d \"\${d}p/bin\" ]; then CH=\"\${d}p\"; break; fi; done; [ -z \"\${d}CH\" ] && { echo '❌ Kali chroot not found'; exit 1; }; printf 'nameserver ${d}ns1\nnameserver ${d}ns2\n' > \"\${d}CH/etc/resolv.conf\" && echo \"✅ Synced DNS into \${d}CH/etc/resolv.conf (via Termux su):\" && cat \"\${d}CH/etc/resolv.conf\""
        else
            printf '%s\n' "${d}out"
        fi
        ;;
    nh-tools|kali-tools)
        ensure_server
        curl -s "${d}BASE/nh/tools"
        echo ""
        ;;
    nh-sysinfo|kali-sysinfo)
        ensure_server
        curl -s "${d}BASE/nh/sysinfo"
        echo ""
        ;;
    nh-ps|kali-ps)
        ensure_server
        curl -s -G "${d}BASE/nh/ps" --data-urlencode "filter=${d}1"
        echo ""
        ;;
    nh-ports|kali-ports)
        ensure_server
        curl -s "${d}BASE/nh/ports"
        echo ""
        ;;
    nh-users|kali-users)
        ensure_server
        curl -s "${d}BASE/nh/users"
        echo ""
        ;;
    nh-env|kali-env)
        ensure_server
        curl -s "${d}BASE/nh/env"
        echo ""
        ;;
    nh-update|kali-update)
        ensure_server
        curl -s "${d}BASE/nh/update"
        echo ""
        ;;
    nh-install|kali-install)
        ensure_server
        curl -s -G "${d}BASE/nh/install" --data-urlencode "pkg=${d}*"
        echo ""
        ;;
    nh-apt-search|kali-search)
        ensure_server
        curl -s -G "${d}BASE/nh/apt-search" --data-urlencode "q=${d}1"
        echo ""
        ;;
    nh-apt-remove|kali-remove)
        ensure_server
        curl -s -G "${d}BASE/nh/apt-remove" --data-urlencode "pkg=${d}*"
        echo ""
        ;;
    nh-apt-clean|kali-clean)
        ensure_server
        curl -s "${d}BASE/nh/apt-clean"
        echo ""
        ;;
    nh-repos|kali-repos)
        ensure_server
        curl -s -G "${d}BASE/nh/repos" --data-urlencode "action=${d}{1:-list}"
        echo ""
        ;;
    nh-service|kali-service)
        ensure_server
        curl -s -G "${d}BASE/nh/service" --data-urlencode "action=${d}{1:-list}" --data-urlencode "service=${d}2"
        echo ""
        ;;
    nh-kex|kali-kex)
        ensure_server
        curl -s -G "${d}BASE/nh/kex" --data-urlencode "action=${d}{1:-status}"
        echo ""
        ;;
    nh-ssh|kali-ssh)
        ensure_server
        curl -s -G "${d}BASE/nh/ssh" --data-urlencode "action=${d}{1:-status}"
        echo ""
        ;;
    nh-venv|kali-venv)
        ensure_server
        act="${d}{1:-list}"
        vname="${d}{2:-work}"
        shift 2 2>/dev/null || shift ${d}#
        curl -s -G "${d}BASE/nh/venv" --data-urlencode "action=${d}act" --data-urlencode "name=${d}vname" --data-urlencode "pkg=${d}*"
        echo ""
        ;;
    nh-share|kali-share)
        ensure_server
        curl -s -G "${d}BASE/nh/share" --data-urlencode "action=${d}{1:-ls}" --data-urlencode "file=${d}2"
        echo ""
        ;;
    nh-sync-cookies|kali-cookies)
        ensure_server
        curl -s -G "${d}BASE/nh/sync-cookies" --data-urlencode "url=${d}1"
        echo ""
        ;;
    nh-backup|kali-backup)
        ensure_server
        curl -s -G "${d}BASE/nh/backup" --data-urlencode "dest=${d}1"
        echo ""
        ;;
    nh-path)
        ensure_server
        curl -s -G "${d}BASE/nh/set-path" --data-urlencode "path=${d}1"
        echo ""
        ;;
    nh-exec|kali)
        ensure_server
        out=${d}(printf '%s' "${d}*" | curl -s -X POST "${d}BASE/nh/exec" -H "Content-Type: text/plain; charset=utf-8" --data-binary @-)
        if printf '%s' "${d}out" | grep -qiE "chroot not detected|permission is NOT granted" && command -v su >/dev/null 2>&1; then
            kcmd="${d}*"
            su -c "CH=''; for m in \${d}(awk '/\/proc /{print \$2}' /proc/mounts 2>/dev/null); do b=\"\${d}{m%/proc}\"; if [ -d \"\${d}b/usr/bin\" ] || [ -d \"\${d}b/bin\" ]; then CH=\"\${d}b\"; break; fi; done; [ -z \"\${d}CH\" ] && for p in /data/local/nhsystem/kali-arm64 /data/local/nhsystem/kali-armhf /data/local/nhsystem/kali-amd64 /data/local/nhsystem/kalifs \${d}(find /data/local/nhsystem /data/local -maxdepth 1 -mindepth 1 2>/dev/null); do if [ -d \"\${d}p/usr/bin\" ] || [ -d \"\${d}p/bin\" ]; then CH=\"\${d}p\"; break; fi; done; [ -z \"\${d}CH\" ] && { echo '❌ Kali chroot not found'; exit 1; }; CB=\${d}(command -v chroot 2>/dev/null || ([ -x /data/adb/magisk/busybox ] && echo '/data/adb/magisk/busybox chroot') || echo 'toybox chroot'); \${d}CB \"\${d}CH\" /usr/bin/env -i HOME=/root USER=root TERM=xterm-256color LANG=C.UTF-8 PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin /bin/bash -lc '${d}{kcmd//\'/\'\\\'\'}'"
        else
            printf '%s\n' "${d}out"
        fi
        ;;

    # ===== [20] Kali NetHunter Proxify + Tinyproxy Target-Website Capture Bridge (v6.9) =====
    proxify-ca)
        exec "${d}0" proxify ca "${d}@"
        ;;
    proxify-capture)
        exec "${d}0" proxify capture "${d}@"
        ;;
    proxify-target)
        exec "${d}0" proxify target "${d}@"
        ;;
    proxify-search)
        exec "${d}0" proxify search "${d}@"
        ;;
    proxify-domains)
        exec "${d}0" proxify domains "${d}@"
        ;;
    proxify-export)
        exec "${d}0" proxify export "${d}@"
        ;;
    proxify-start)
        exec "${d}0" proxify start "${d}@"
        ;;
    proxify-stop)
        exec "${d}0" proxify stop "${d}@"
        ;;
    proxify-on)
        exec "${d}0" proxify on "${d}@"
        ;;
    proxify-off)
        exec "${d}0" proxify off "${d}@"
        ;;
    proxify-status)
        exec "${d}0" proxify status "${d}@"
        ;;
    proxify-live)
        exec "${d}0" proxify live "${d}@"
        ;;
    proxify-logs)
        exec "${d}0" proxify logs "${d}@"
        ;;
    proxify|nh-proxify)
        sub="${d}{1:-status}"
        shift 2>/dev/null || true
        _tb_norm_dom() {
            local raw="${d}1"
            raw="${d}{raw#http://}"
            raw="${d}{raw#https://}"
            raw="${d}{raw%%/*}"
            raw="${d}{raw%%\?*}"
            raw="${d}{raw%%#*}"
            raw="${d}{raw%%:*}"
            raw="${d}{raw#\*.}"
            raw="${d}{raw#.}"
            printf '%s' "${d}raw" | tr '[:upper:]' '[:lower:]' | sed 's/[^a-z0-9._-]//g'
        }
        case "${d}sub" in
            capture|cap|site|watch)
                ensure_server
                target_raw=""
                auto_open="true"
                p_addr="127.0.0.1:8080"
                p_up="http://127.0.0.1:8888"
                pos_idx=0
                for a in "${d}@"; do
                    case "${d}a" in
                        --no-open|--stay) auto_open="false" ;;
                        *)
                            pos_idx=${d}((pos_idx + 1))
                            if [ "${d}pos_idx" -eq 1 ]; then target_raw="${d}a"
                            elif [ "${d}pos_idx" -eq 2 ]; then p_addr="${d}a"
                            elif [ "${d}pos_idx" -eq 3 ]; then p_up="${d}a"
                            fi
                            ;;
                    esac
                done
                if [ -z "${d}target_raw" ]; then
                    echo "Usage: tbrowser proxify capture <domain|url> [--no-open] [addr=127.0.0.1:8080] [upstream=http://127.0.0.1:8888]"
                    echo "Example: tbrowser proxify capture example.com"
                    exit 1
                fi
                norm_dom=${d}(_tb_norm_dom "${d}target_raw")
                if [ -z "${d}norm_dom" ] || [ "${d}norm_dom" = "all" ] || [ "${d}norm_dom" = "none" ]; then
                    echo "[!] Invalid target domain: '${d}target_raw'"
                    exit 1
                fi
                site_dir="/root/proxify_logs/${d}norm_dom"
                out=${d}(curl -s -G "${d}BASE/nh/proxify/capture" --data-urlencode "domain=${d}norm_dom" --data-urlencode "addr=${d}p_addr" --data-urlencode "upstream=${d}p_up")
                if printf '%s' "${d}out" | grep -qiE "Chroot not detected via app root|NOT YET LISTENING"; then
                    hp_flag=""
                    if [ -n "${d}p_up" ] && [ "${d}p_up" != "none" ] && [ "${d}p_up" != "direct" ]; then
                        hp_flag="-hp '${d}p_up'"
                    fi
                    if [ "${d}TB_ENV" = "kali-chroot" ]; then
                        echo "[*] Starting target-scoped Tinyproxy + Proxify for ${d}norm_dom inside Kali chroot..."
                        pkill -9 tinyproxy 2>/dev/null || true
                        pkill -9 proxify 2>/dev/null || true
                        mkdir -p "${d}site_dir"
                        : > /root/proxify_live.log
                        if [ -n "${d}hp_flag" ] && command -v tinyproxy >/dev/null 2>&1; then
                            [ -f /etc/tinyproxy/tinyproxy.conf ] && sed -i 's/^User .*/User root/; s/^Group .*/Group root/' /etc/tinyproxy/tinyproxy.conf
                            nohup tinyproxy -d >/root/tinyproxy.log 2>&1 </dev/null &
                            sleep 0.6
                        fi
                        pbin=${d}(command -v proxify 2>/dev/null || ([ -x /root/go/bin/proxify ] && echo /root/go/bin/proxify) || echo /usr/local/bin/proxify)
                        if [ -n "${d}hp_flag" ]; then
                            nohup "${d}pbin" -http-addr "${d}p_addr" -hp "${d}p_up" -o "${d}site_dir" -v >/root/proxify_live.log 2>&1 </dev/null &
                        else
                            nohup "${d}pbin" -http-addr "${d}p_addr" -o "${d}site_dir" -v >/root/proxify_live.log 2>&1 </dev/null &
                        fi
                        sleep 1.2
                        head -n 15 /root/proxify_live.log 2>/dev/null || true
                        curl -s -G "${d}BASE/nh/proxify/route" --data-urlencode "action=on" --data-urlencode "addr=${d}p_addr" --data-urlencode "domain=${d}norm_dom"
                        echo ""
                    elif command -v su >/dev/null 2>&1; then
                        echo "[*] Starting target-scoped Tinyproxy + Proxify for ${d}norm_dom via Termux su..."
                        su -c "CH=''; for m in \${d}(awk '/\/proc /{print \$2}' /proc/mounts 2>/dev/null); do b=\"\${d}{m%/proc}\"; if [ -d \"\${d}b/usr/bin\" ] || [ -d \"\${d}b/bin\" ]; then CH=\"\${d}b\"; break; fi; done; [ -z \"\${d}CH\" ] && for p in /data/local/nhsystem/kali-arm64 /data/local/nhsystem/kali-armhf /data/local/nhsystem/kali-amd64 /data/local/nhsystem/kalifs \${d}(find /data/local/nhsystem /data/local -maxdepth 1 -mindepth 1 2>/dev/null); do if [ -d \"\${d}p/usr/bin\" ] || [ -d \"\${d}p/bin\" ]; then CH=\"\${d}p\"; break; fi; done; [ -z \"\${d}CH\" ] && { echo '❌ Kali chroot not found'; exit 1; }; grep -q \" \${d}CH/proc \" /proc/mounts || mount -t proc proc \"\${d}CH/proc\" 2>/dev/null; grep -q \" \${d}CH/sys \" /proc/mounts || mount -t sysfs sysfs \"\${d}CH/sys\" 2>/dev/null; grep -q \" \${d}CH/dev \" /proc/mounts || mount -o bind /dev \"\${d}CH/dev\" 2>/dev/null; grep -q \" \${d}CH/dev/pts \" /proc/mounts || mount -t devpts devpts \"\${d}CH/dev/pts\" 2>/dev/null; CB=\${d}(command -v chroot 2>/dev/null || ([ -x /data/adb/magisk/busybox ] && echo '/data/adb/magisk/busybox chroot') || echo 'toybox chroot'); \${d}CB \"\${d}CH\" /usr/bin/env -i HOME=/root USER=root PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin:/root/go/bin /bin/bash -c \"pkill -9 tinyproxy 2>/dev/null; pkill -9 proxify 2>/dev/null; mkdir -p '${d}site_dir'; : > /root/proxify_live.log; [ -f /etc/tinyproxy/tinyproxy.conf ] && sed -i 's/^User .*/User root/; s/^Group .*/Group root/' /etc/tinyproxy/tinyproxy.conf; command -v tinyproxy >/dev/null 2>&1 && nohup tinyproxy -d >/root/tinyproxy.log 2>&1 </dev/null & sleep 0.6; PBIN=\\\${d}(command -v proxify 2>/dev/null || echo /root/go/bin/proxify); nohup \\\"\\\${d}PBIN\\\" -http-addr '${d}p_addr' ${d}hp_flag -o '${d}site_dir' -v >/root/proxify_live.log 2>&1 </dev/null & sleep 1.2; head -n 15 /root/proxify_live.log\""
                        echo "[*] Routing ONLY ${d}norm_dom (+ *.${d}norm_dom) traffic -> ${d}p_addr..."
                        curl -s -G "${d}BASE/nh/proxify/route" --data-urlencode "action=on" --data-urlencode "addr=${d}p_addr" --data-urlencode "domain=${d}norm_dom"
                        echo ""
                    else
                        printf '%s\n' "${d}out"
                    fi
                else
                    printf '%s\n' "${d}out"
                fi
                if [ "${d}auto_open" = "true" ]; then
                    open_url="${d}target_raw"
                    case "${d}open_url" in
                        http://*|https://*) ;;
                        *) open_url="https://${d}norm_dom" ;;
                    esac
                    echo "[*] Opening target website in Termux Browser: ${d}open_url"
                    curl -s -G "${d}BASE/open" --data-urlencode "url=${d}open_url" >/dev/null 2>&1 || true
                    echo "[✓] Target capture active! Saved folder: ${d}site_dir"
                    echo "    Live stream  : tbrowser proxify live ${d}norm_dom"
                    echo "    Inspect logs : tbrowser proxify logs 80 ${d}norm_dom"
                    echo "    Search data  : tbrowser proxify search <keyword> ${d}norm_dom"
                    echo "    Export files : tbrowser proxify export ${d}norm_dom"
                fi
                ;;
            target|scope)
                ensure_server
                t_dom="${d}1"
                p_addr="${d}{2:-127.0.0.1:8080}"
                if [ -z "${d}t_dom" ]; then
                    echo "Usage: tbrowser proxify target <domain|all> [addr=127.0.0.1:8080]"
                    echo "Examples: tbrowser proxify target example.com | tbrowser proxify target all"
                    exit 1
                fi
                curl -s -G "${d}BASE/nh/proxify/target" --data-urlencode "domain=${d}t_dom" --data-urlencode "addr=${d}p_addr"
                echo ""
                ;;
            start|up)
                ensure_server
                p_addr="${d}{1:-127.0.0.1:8080}"
                p_up="${d}{2:-http://127.0.0.1:8888}"
                p_dir="${d}{3:-/root/proxify_logs}"
                p_dom="${d}4"
                norm_dom=""
                if [ -n "${d}p_dom" ] && [ "${d}p_dom" != "all" ] && [ "${d}p_dom" != "none" ]; then
                    norm_dom=${d}(_tb_norm_dom "${d}p_dom")
                    [ "${d}p_dir" = "/root/proxify_logs" ] && [ -n "${d}norm_dom" ] && p_dir="/root/proxify_logs/${d}norm_dom"
                fi
                out=${d}(curl -s -G "${d}BASE/nh/proxify/start" --data-urlencode "addr=${d}p_addr" --data-urlencode "upstream=${d}p_up" --data-urlencode "log_dir=${d}p_dir" --data-urlencode "domain=${d}norm_dom")
                if printf '%s' "${d}out" | grep -qiE "Chroot not detected via app root|NOT YET LISTENING"; then
                    hp_flag=""
                    if [ -n "${d}p_up" ] && [ "${d}p_up" != "none" ] && [ "${d}p_up" != "direct" ]; then
                        hp_flag="-hp '${d}p_up'"
                    fi
                    if [ "${d}TB_ENV" = "kali-chroot" ]; then
                        echo "[*] Starting Tinyproxy + Proxify natively inside Kali NetHunter chroot..."
                        pkill -9 tinyproxy 2>/dev/null || true
                        pkill -9 proxify 2>/dev/null || true
                        mkdir -p "${d}p_dir"
                        : > /root/proxify_live.log
                        if [ -n "${d}hp_flag" ] && command -v tinyproxy >/dev/null 2>&1; then
                            [ -f /etc/tinyproxy/tinyproxy.conf ] && sed -i 's/^User .*/User root/; s/^Group .*/Group root/' /etc/tinyproxy/tinyproxy.conf
                            nohup tinyproxy -d >/root/tinyproxy.log 2>&1 </dev/null &
                            sleep 0.6
                        fi
                        pbin=${d}(command -v proxify 2>/dev/null || ([ -x /root/go/bin/proxify ] && echo /root/go/bin/proxify) || echo /usr/local/bin/proxify)
                        if [ -n "${d}hp_flag" ]; then
                            nohup "${d}pbin" -http-addr "${d}p_addr" -hp "${d}p_up" -o "${d}p_dir" -v >/root/proxify_live.log 2>&1 </dev/null &
                        else
                            nohup "${d}pbin" -http-addr "${d}p_addr" -o "${d}p_dir" -v >/root/proxify_live.log 2>&1 </dev/null &
                        fi
                        sleep 1.2
                        head -n 20 /root/proxify_live.log 2>/dev/null || true
                        curl -s -G "${d}BASE/nh/proxify/route" --data-urlencode "action=on" --data-urlencode "addr=${d}p_addr" --data-urlencode "domain=${d}norm_dom"
                        echo ""
                    elif command -v su >/dev/null 2>&1; then
                        echo "[*] Starting Tinyproxy + Proxify inside Kali NetHunter chroot via Termux su..."
                        su -c "CH=''; for m in \${d}(awk '/\/proc /{print \$2}' /proc/mounts 2>/dev/null); do b=\"\${d}{m%/proc}\"; if [ -d \"\${d}b/usr/bin\" ] || [ -d \"\${d}b/bin\" ]; then CH=\"\${d}b\"; break; fi; done; [ -z \"\${d}CH\" ] && for p in /data/local/nhsystem/kali-arm64 /data/local/nhsystem/kali-armhf /data/local/nhsystem/kali-amd64 /data/local/nhsystem/kalifs \${d}(find /data/local/nhsystem /data/local -maxdepth 1 -mindepth 1 2>/dev/null); do if [ -d \"\${d}p/usr/bin\" ] || [ -d \"\${d}p/bin\" ]; then CH=\"\${d}p\"; break; fi; done; [ -z \"\${d}CH\" ] && { echo '❌ Kali chroot not found'; exit 1; }; grep -q \" \${d}CH/proc \" /proc/mounts || mount -t proc proc \"\${d}CH/proc\" 2>/dev/null; grep -q \" \${d}CH/sys \" /proc/mounts || mount -t sysfs sysfs \"\${d}CH/sys\" 2>/dev/null; grep -q \" \${d}CH/dev \" /proc/mounts || mount -o bind /dev \"\${d}CH/dev\" 2>/dev/null; grep -q \" \${d}CH/dev/pts \" /proc/mounts || mount -t devpts devpts \"\${d}CH/dev/pts\" 2>/dev/null; CB=\${d}(command -v chroot 2>/dev/null || ([ -x /data/adb/magisk/busybox ] && echo '/data/adb/magisk/busybox chroot') || echo 'toybox chroot'); \${d}CB \"\${d}CH\" /usr/bin/env -i HOME=/root USER=root PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin:/root/go/bin /bin/bash -c \"pkill -9 tinyproxy 2>/dev/null; pkill -9 proxify 2>/dev/null; mkdir -p '${d}p_dir'; : > /root/proxify_live.log; [ -f /etc/tinyproxy/tinyproxy.conf ] && sed -i 's/^User .*/User root/; s/^Group .*/Group root/' /etc/tinyproxy/tinyproxy.conf; command -v tinyproxy >/dev/null 2>&1 && nohup tinyproxy -d >/root/tinyproxy.log 2>&1 </dev/null & sleep 0.6; PBIN=\\\${d}(command -v proxify 2>/dev/null || echo /root/go/bin/proxify); nohup \\\"\\\${d}PBIN\\\" -http-addr '${d}p_addr' ${d}hp_flag -o '${d}p_dir' -v >/root/proxify_live.log 2>&1 </dev/null & sleep 1.2; head -n 20 /root/proxify_live.log\""
                        echo "[*] Routing tbrowser WebView + Headless traffic -> ${d}p_addr (scope: ${d}{norm_dom:-ALL})..."
                        curl -s -G "${d}BASE/nh/proxify/route" --data-urlencode "action=on" --data-urlencode "addr=${d}p_addr" --data-urlencode "domain=${d}norm_dom"
                        echo ""
                        echo "[i] Watch live traffic anytime: tbrowser proxify live ${d}norm_dom"
                    else
                        printf '%s\n' "${d}out"
                    fi
                else
                    printf '%s\n' "${d}out"
                fi
                ;;
            stop|down)
                ensure_server
                out=${d}(curl -s "${d}BASE/nh/proxify/stop")
                printf '%s\n' "${d}out"
                if printf '%s' "${d}out" | grep -qiE "Chroot not detected via app root"; then
                    if [ "${d}TB_ENV" = "kali-chroot" ]; then
                        pkill -9 proxify 2>/dev/null || true
                        pkill -9 tinyproxy 2>/dev/null || true
                        echo "[✓] Stopped proxify & tinyproxy inside Kali chroot."
                    elif command -v su >/dev/null 2>&1; then
                        su -c "pkill -9 proxify 2>/dev/null; pkill -9 tinyproxy 2>/dev/null; echo '[✓] Stopped proxify & tinyproxy via Termux su.'"
                    fi
                fi
                ;;
            on|enable|route)
                ensure_server
                p_addr="${d}{1:-127.0.0.1:8080}"
                p_dom="${d}2"
                curl -s -G "${d}BASE/nh/proxify/route" --data-urlencode "action=on" --data-urlencode "addr=${d}p_addr" --data-urlencode "domain=${d}p_dom"
                echo ""
                ;;
            off|disable)
                ensure_server
                curl -s -G "${d}BASE/nh/proxify/route" --data-urlencode "action=off"
                echo ""
                ;;
            ca|cert|cacert)
                ensure_server
                out=${d}(curl -s "${d}BASE/nh/proxify/ca")
                if printf '%s' "${d}out" | grep -qiE "chroot not detected|permission is NOT granted"; then
                    if [ "${d}TB_ENV" = "kali-chroot" ]; then
                        ca_src=""
                        for c in /root/.config/proxify/cacert.pem /root/.proxify/cacert.pem; do
                            [ -f "${d}c" ] && { ca_src="${d}c"; break; }
                        done
                        if [ -z "${d}ca_src" ]; then
                            echo "[!] Proxify CA cert not generated yet. Run 'tbrowser proxify capture example.com' once first."
                            exit 1
                        fi
                        mkdir -p /sdcard/Download 2>/dev/null || true
                        cp -f "${d}ca_src" /sdcard/Download/proxify_ca.crt 2>/dev/null || cp -f "${d}ca_src" /root/proxify_ca.crt
                        echo "✅ Exported Proxify CA -> /sdcard/Download/proxify_ca.crt (also /root/.config/proxify/cacert.pem)"
                        command -v openssl >/dev/null 2>&1 && echo "   OpenSSL hash: ${d}(openssl x509 -inform PEM -subject_hash_old -in "${d}ca_src" 2>/dev/null | head -n 1).0"
                        echo "   Install in Android Settings -> Security -> Encryption & credentials -> Install a certificate -> CA certificate"
                    elif command -v su >/dev/null 2>&1; then
                        su -c "CH=''; for m in \${d}(awk '/\/proc /{print \$2}' /proc/mounts 2>/dev/null); do b=\"\${d}{m%/proc}\"; if [ -d \"\${d}b/usr/bin\" ] || [ -d \"\${d}b/bin\" ]; then CH=\"\${d}b\"; break; fi; done; [ -z \"\${d}CH\" ] && for p in /data/local/nhsystem/kali-arm64 /data/local/nhsystem/kali-armhf /data/local/nhsystem/kali-amd64 /data/local/nhsystem/kalifs \${d}(find /data/local/nhsystem /data/local -maxdepth 1 -mindepth 1 2>/dev/null); do if [ -d \"\${d}p/usr/bin\" ] || [ -d \"\${d}p/bin\" ]; then CH=\"\${d}p\"; break; fi; done; [ -z \"\${d}CH\" ] && { echo '❌ Kali chroot not found'; exit 1; }; CA=\"\${d}CH/root/.config/proxify/cacert.pem\"; [ -f \"\${d}CA\" ] || CA=\"\${d}CH/root/.proxify/cacert.pem\"; if [ ! -f \"\${d}CA\" ]; then echo '❌ Proxify CA not generated yet at /root/.config/proxify/cacert.pem'; exit 1; fi; mkdir -p /sdcard/Download && cp -f \"\${d}CA\" /sdcard/Download/proxify_ca.crt && echo '✅ Exported Proxify CA -> /sdcard/Download/proxify_ca.crt' && echo '   Install in Android Settings -> Security -> Encryption & credentials -> Install a certificate -> CA certificate'"
                    else
                        printf '%s\n' "${d}out"
                    fi
                else
                    printf '%s\n' "${d}out"
                fi
                ;;
            live|stream|tail)
                arg1="${d}1"
                log_f="/root/proxify_live.log"
                flt=""
                case "${d}arg1" in
                    /*) log_f="${d}arg1"; flt="${d}2" ;;
                    *) flt="${d}arg1" ;;
                esac
                if [ -n "${d}flt" ]; then
                    echo "[*] Streaming LIVE Proxify traffic filtered by '${d}flt' — press Ctrl+C to stop watching..."
                else
                    echo "[*] Streaming LIVE Proxify traffic (${d}log_f) — press Ctrl+C to stop watching (Proxify stays running)..."
                fi
                if [ "${d}TB_ENV" = "kali-chroot" ]; then
                    touch "${d}log_f" 2>/dev/null || true
                    if [ -n "${d}flt" ]; then
                        tail -n 60 -f "${d}log_f" | grep -a --line-buffered -iF "${d}flt"
                    else
                        tail -n 40 -f "${d}log_f"
                    fi
                elif command -v su >/dev/null 2>&1; then
                    if [ -n "${d}flt" ]; then
                        su -c "CH=''; for m in \${d}(awk '/\/proc /{print \$2}' /proc/mounts 2>/dev/null); do b=\"\${d}{m%/proc}\"; if [ -d \"\${d}b/usr/bin\" ] || [ -d \"\${d}b/bin\" ]; then CH=\"\${d}b\"; break; fi; done; [ -z \"\${d}CH\" ] && for p in /data/local/nhsystem/kali-arm64 /data/local/nhsystem/kali-armhf /data/local/nhsystem/kali-amd64 /data/local/nhsystem/kalifs \${d}(find /data/local/nhsystem /data/local -maxdepth 1 -mindepth 1 2>/dev/null); do if [ -d \"\${d}p/usr/bin\" ] || [ -d \"\${d}p/bin\" ]; then CH=\"\${d}p\"; break; fi; done; [ -z \"\${d}CH\" ] && { echo '❌ Kali chroot not found'; exit 1; }; LF=\"\${d}CH${d}log_f\"; touch \"\${d}LF\" 2>/dev/null; tail -n 60 -f \"\${d}LF\"" | grep -a --line-buffered -iF "${d}flt"
                    else
                        su -c "CH=''; for m in \${d}(awk '/\/proc /{print \$2}' /proc/mounts 2>/dev/null); do b=\"\${d}{m%/proc}\"; if [ -d \"\${d}b/usr/bin\" ] || [ -d \"\${d}b/bin\" ]; then CH=\"\${d}b\"; break; fi; done; [ -z \"\${d}CH\" ] && for p in /data/local/nhsystem/kali-arm64 /data/local/nhsystem/kali-armhf /data/local/nhsystem/kali-amd64 /data/local/nhsystem/kalifs \${d}(find /data/local/nhsystem /data/local -maxdepth 1 -mindepth 1 2>/dev/null); do if [ -d \"\${d}p/usr/bin\" ] || [ -d \"\${d}p/bin\" ]; then CH=\"\${d}p\"; break; fi; done; [ -z \"\${d}CH\" ] && { echo '❌ Kali chroot not found'; exit 1; }; LF=\"\${d}CH${d}log_f\"; touch \"\${d}LF\" 2>/dev/null; tail -n 40 -f \"\${d}LF\""
                    fi
                else
                    ensure_server
                    curl -s -G "${d}BASE/nh/proxify/logs" --data-urlencode "lines=80" --data-urlencode "filter=${d}flt"
                    echo ""
                fi
                ;;
            logs|log|ls)
                ensure_server
                n_lines="80"
                flt=""
                dom=""
                case "${d}1" in
                    ''|*[!0-9]*)
                        dom="${d}1"
                        flt="${d}2"
                        ;;
                    *)
                        n_lines="${d}1"
                        dom="${d}2"
                        flt="${d}3"
                        ;;
                esac
                out=${d}(curl -s -G "${d}BASE/nh/proxify/logs" --data-urlencode "lines=${d}n_lines" --data-urlencode "domain=${d}dom" --data-urlencode "filter=${d}flt")
                if printf '%s' "${d}out" | grep -qiE "chroot not detected|permission is NOT granted"; then
                    sub_dir="/root/proxify_logs"
                    norm_dom=${d}(_tb_norm_dom "${d}dom")
                    [ -n "${d}norm_dom" ] && [ "${d}norm_dom" != "all" ] && sub_dir="/root/proxify_logs/${d}norm_dom"
                    if [ "${d}TB_ENV" = "kali-chroot" ]; then
                        echo "=== Live Proxify Log (/root/proxify_live.log) ==="
                        if [ -n "${d}norm_dom" ]; then
                            grep -iaF "${d}norm_dom" /root/proxify_live.log 2>/dev/null | tail -n "${d}n_lines" || echo "(no matching lines yet)"
                        else
                            tail -n "${d}n_lines" /root/proxify_live.log 2>/dev/null || echo "(no live log yet)"
                        fi
                        echo ""
                        echo "=== Saved Files in ${d}sub_dir ==="
                        [ -d "${d}sub_dir" ] && ls -lt "${d}sub_dir" 2>/dev/null | head -n 31 || ls -lt /root/proxify_logs 2>/dev/null | head -n 31 || echo "(no saved logs yet)"
                    elif command -v su >/dev/null 2>&1; then
                        su -c "CH=''; for m in \${d}(awk '/\/proc /{print \$2}' /proc/mounts 2>/dev/null); do b=\"\${d}{m%/proc}\"; if [ -d \"\${d}b/usr/bin\" ] || [ -d \"\${d}b/bin\" ]; then CH=\"\${d}b\"; break; fi; done; [ -z \"\${d}CH\" ] && for p in /data/local/nhsystem/kali-arm64 /data/local/nhsystem/kali-armhf /data/local/nhsystem/kali-amd64 /data/local/nhsystem/kalifs \${d}(find /data/local/nhsystem /data/local -maxdepth 1 -mindepth 1 2>/dev/null); do if [ -d \"\${d}p/usr/bin\" ] || [ -d \"\${d}p/bin\" ]; then CH=\"\${d}p\"; break; fi; done; [ -z \"\${d}CH\" ] && { echo '❌ Kali chroot not found'; exit 1; }; echo '=== Live Proxify Log ==='; tail -n ${d}n_lines \"\${d}CH/root/proxify_live.log\" 2>/dev/null || echo '(empty)'; echo ''; echo '=== Saved Files (${d}sub_dir) ==='; if [ -d \"\${d}CH${d}sub_dir\" ]; then ls -lt \"\${d}CH${d}sub_dir\" 2>/dev/null | head -n 31; else ls -lt \"\${d}CH/root/proxify_logs\" 2>/dev/null | head -n 31; fi"
                    else
                        printf '%s\n' "${d}out"
                    fi
                else
                    printf '%s\n' "${d}out"
                fi
                ;;
            search|grep|find)
                ensure_server
                kw="${d}1"
                dom="${d}2"
                if [ -z "${d}kw" ]; then
                    echo "Usage: tbrowser proxify search <keyword> [domain]"
                    echo "Example: tbrowser proxify search 'Authorization' example.com"
                    exit 1
                fi
                out=${d}(curl -s -G "${d}BASE/nh/proxify/search" --data-urlencode "q=${d}kw" --data-urlencode "domain=${d}dom")
                if printf '%s' "${d}out" | grep -qiE "chroot not detected|permission is NOT granted"; then
                    sub_dir="/root/proxify_logs"
                    norm_dom=${d}(_tb_norm_dom "${d}dom")
                    [ -n "${d}norm_dom" ] && [ "${d}norm_dom" != "all" ] && sub_dir="/root/proxify_logs/${d}norm_dom"
                    if [ "${d}TB_ENV" = "kali-chroot" ]; then
                        grep -rnIFa -- "${d}kw" "${d}sub_dir" 2>/dev/null | head -n 60 || echo "(no matches)"
                    elif command -v su >/dev/null 2>&1; then
                        kw_esc="${d}{kw//\'/\'\\\'\'}"
                        su -c "CH=''; for m in \${d}(awk '/\/proc /{print \$2}' /proc/mounts 2>/dev/null); do b=\"\${d}{m%/proc}\"; if [ -d \"\${d}b/usr/bin\" ] || [ -d \"\${d}b/bin\" ]; then CH=\"\${d}b\"; break; fi; done; [ -z \"\${d}CH\" ] && for p in /data/local/nhsystem/kali-arm64 /data/local/nhsystem/kali-armhf /data/local/nhsystem/kali-amd64 /data/local/nhsystem/kalifs \${d}(find /data/local/nhsystem /data/local -maxdepth 1 -mindepth 1 2>/dev/null); do if [ -d \"\${d}p/usr/bin\" ] || [ -d \"\${d}p/bin\" ]; then CH=\"\${d}p\"; break; fi; done; [ -z \"\${d}CH\" ] && { echo '❌ Kali chroot not found'; exit 1; }; grep -rnIFa -- '${d}kw_esc' \"\${d}CH${d}sub_dir\" 2>/dev/null | head -n 60 || echo '(no matches)'"
                    else
                        printf '%s\n' "${d}out"
                    fi
                else
                    printf '%s\n' "${d}out"
                fi
                ;;
            domains|sites|targets)
                ensure_server
                out=${d}(curl -s "${d}BASE/nh/proxify/domains")
                if printf '%s' "${d}out" | grep -qiE "chroot not detected|permission is NOT granted"; then
                    if [ "${d}TB_ENV" = "kali-chroot" ]; then
                        echo "=== Captured Website Folders (/root/proxify_logs) ==="
                        for d_item in ${d}(find /root/proxify_logs -maxdepth 1 -mindepth 1 -type d 2>/dev/null); do [ -d "${d}d_item" ] && echo "  • ${d}(basename "${d}d_item")  (${d}(find "${d}d_item" -maxdepth 2 -type f 2>/dev/null | wc -l) files)"; done
                    elif command -v su >/dev/null 2>&1; then
                        su -c "CH=''; for m in \${d}(awk '/\/proc /{print \$2}' /proc/mounts 2>/dev/null); do b=\"\${d}{m%/proc}\"; if [ -d \"\${d}b/usr/bin\" ] || [ -d \"\${d}b/bin\" ]; then CH=\"\${d}b\"; break; fi; done; [ -z \"\${d}CH\" ] && for p in /data/local/nhsystem/kali-arm64 /data/local/nhsystem/kali-armhf /data/local/nhsystem/kali-amd64 /data/local/nhsystem/kalifs \${d}(find /data/local/nhsystem /data/local -maxdepth 1 -mindepth 1 2>/dev/null); do if [ -d \"\${d}p/usr/bin\" ] || [ -d \"\${d}p/bin\" ]; then CH=\"\${d}p\"; break; fi; done; [ -z \"\${d}CH\" ] && { echo '❌ Kali chroot not found'; exit 1; }; echo '=== Captured Website Folders (/root/proxify_logs) ==='; for d_item in \${d}(find \"\${d}CH/root/proxify_logs\" -maxdepth 1 -mindepth 1 -type d 2>/dev/null); do [ -d \"\${d}d_item\" ] && echo \"  • \${d}(basename \"\${d}d_item\")  (\${d}(find \"\${d}d_item\" -maxdepth 2 -type f 2>/dev/null | wc -l) files)\"; done"
                    else
                        printf '%s\n' "${d}out"
                    fi
                else
                    printf '%s\n' "${d}out"
                fi
                ;;
            export|save)
                ensure_server
                dom="${d}1"
                dest="${d}{2:-/sdcard/TermuxBrowser/proxify_exports}"
                out=${d}(curl -s -G "${d}BASE/nh/proxify/export" --data-urlencode "domain=${d}dom" --data-urlencode "dest=${d}dest")
                if printf '%s' "${d}out" | grep -qiE "chroot not detected|permission is NOT granted"; then
                    norm_dom=${d}(_tb_norm_dom "${d}dom")
                    src_dir="/root/proxify_logs"
                    out_sub="all_sites"
                    if [ -n "${d}norm_dom" ] && [ "${d}norm_dom" != "all" ]; then
                        src_dir="/root/proxify_logs/${d}norm_dom"
                        out_sub="${d}norm_dom"
                    fi
                    if [ "${d}TB_ENV" = "kali-chroot" ]; then
                        mkdir -p "${d}dest/${d}out_sub" && cp -rf "${d}src_dir/." "${d}dest/${d}out_sub/" 2>/dev/null && echo "[✓] Exported ${d}src_dir -> ${d}dest/${d}out_sub" || echo "[!] Export failed (no files in ${d}src_dir)"
                    elif command -v su >/dev/null 2>&1; then
                        su -c "CH=''; for m in \${d}(awk '/\/proc /{print \$2}' /proc/mounts 2>/dev/null); do b=\"\${d}{m%/proc}\"; if [ -d \"\${d}b/usr/bin\" ] || [ -d \"\${d}b/bin\" ]; then CH=\"\${d}b\"; break; fi; done; [ -z \"\${d}CH\" ] && for p in /data/local/nhsystem/kali-arm64 /data/local/nhsystem/kali-armhf /data/local/nhsystem/kali-amd64 /data/local/nhsystem/kalifs \${d}(find /data/local/nhsystem /data/local -maxdepth 1 -mindepth 1 2>/dev/null); do if [ -d \"\${d}p/usr/bin\" ] || [ -d \"\${d}p/bin\" ]; then CH=\"\${d}p\"; break; fi; done; [ -z \"\${d}CH\" ] && { echo '❌ Kali chroot not found'; exit 1; }; mkdir -p '${d}dest/${d}out_sub' && cp -rf \"\${d}CH${d}src_dir/.\" '${d}dest/${d}out_sub/' 2>/dev/null && echo '[✓] Exported ${d}src_dir -> ${d}dest/${d}out_sub' || echo '[!] Export failed (no files in ${d}src_dir)'"
                    else
                        printf '%s\n' "${d}out"
                    fi
                else
                    printf '%s\n' "${d}out"
                fi
                ;;
            dump|cat|read)
                ensure_server
                fname="${d}1"
                dom="${d}2"
                if [ -z "${d}fname" ]; then
                    echo "Usage: tbrowser proxify dump <filename_in_proxify_logs> [domain]"
                    exit 1
                fi
                out=${d}(curl -s -G "${d}BASE/nh/proxify/logs" --data-urlencode "file=${d}fname" --data-urlencode "domain=${d}dom")
                if printf '%s' "${d}out" | grep -qiE "chroot not detected|permission is NOT granted"; then
                    sub_dir="/root/proxify_logs"
                    norm_dom=${d}(_tb_norm_dom "${d}dom")
                    [ -n "${d}norm_dom" ] && [ "${d}norm_dom" != "all" ] && sub_dir="/root/proxify_logs/${d}norm_dom"
                    if [ "${d}TB_ENV" = "kali-chroot" ]; then
                        cat "${d}sub_dir/${d}fname" 2>/dev/null || cat "/root/proxify_logs/${d}fname" 2>/dev/null || echo "[!] File not found: ${d}fname"
                    elif command -v su >/dev/null 2>&1; then
                        su -c "CH=''; for m in \${d}(awk '/\/proc /{print \$2}' /proc/mounts 2>/dev/null); do b=\"\${d}{m%/proc}\"; if [ -d \"\${d}b/usr/bin\" ] || [ -d \"\${d}b/bin\" ]; then CH=\"\${d}b\"; break; fi; done; [ -z \"\${d}CH\" ] && for p in /data/local/nhsystem/kali-arm64 /data/local/nhsystem/kali-armhf /data/local/nhsystem/kali-amd64 /data/local/nhsystem/kalifs \${d}(find /data/local/nhsystem /data/local -maxdepth 1 -mindepth 1 2>/dev/null); do if [ -d \"\${d}p/usr/bin\" ] || [ -d \"\${d}p/bin\" ]; then CH=\"\${d}p\"; break; fi; done; [ -z \"\${d}CH\" ] && { echo '❌ Kali chroot not found'; exit 1; }; cat \"\${d}CH${d}sub_dir/${d}fname\" 2>/dev/null || cat \"\${d}CH/root/proxify_logs/${d}fname\" 2>/dev/null || echo '[!] File not found'"
                    else
                        printf '%s\n' "${d}out"
                    fi
                else
                    printf '%s\n' "${d}out"
                fi
                ;;
            clear|clean)
                ensure_server
                arg1="${d}1"
                p_dir="/root/proxify_logs"
                dom=""
                case "${d}arg1" in
                    /*) p_dir="${d}arg1" ;;
                    ""|all) dom="" ;;
                    *) dom="${d}arg1" ;;
                esac
                out=${d}(curl -s -G "${d}BASE/nh/proxify/clear" --data-urlencode "log_dir=${d}p_dir" --data-urlencode "domain=${d}dom")
                if printf '%s' "${d}out" | grep -qiE "chroot not detected|permission is NOT granted"; then
                    norm_dom=${d}(_tb_norm_dom "${d}dom")
                    clr_dir="${d}p_dir"
                    [ -n "${d}norm_dom" ] && clr_dir="/root/proxify_logs/${d}norm_dom"
                    if [ "${d}TB_ENV" = "kali-chroot" ]; then
                        find "${d}clr_dir" -mindepth 1 -maxdepth 1 -exec rm -rf {} + 2>/dev/null || true
                        : > /root/proxify_live.log 2>/dev/null || true
                        echo "[✓] Cleared Proxify logs in ${d}clr_dir"
                    elif command -v su >/dev/null 2>&1; then
                        su -c "CH=''; for m in \${d}(awk '/\/proc /{print \$2}' /proc/mounts 2>/dev/null); do b=\"\${d}{m%/proc}\"; if [ -d \"\${d}b/usr/bin\" ] || [ -d \"\${d}b/bin\" ]; then CH=\"\${d}b\"; break; fi; done; [ -z \"\${d}CH\" ] && for p in /data/local/nhsystem/kali-arm64 /data/local/nhsystem/kali-armhf /data/local/nhsystem/kali-amd64 /data/local/nhsystem/kalifs \${d}(find /data/local/nhsystem /data/local -maxdepth 1 -mindepth 1 2>/dev/null); do if [ -d \"\${d}p/usr/bin\" ] || [ -d \"\${d}p/bin\" ]; then CH=\"\${d}p\"; break; fi; done; [ -z \"\${d}CH\" ] && { echo '❌ Kali chroot not found'; exit 1; }; find \"\${d}CH${d}clr_dir\" -mindepth 1 -maxdepth 1 -exec rm -rf {} + 2>/dev/null; : > \"\${d}CH/root/proxify_live.log\" 2>/dev/null; echo '[✓] Cleared Proxify logs in ${d}clr_dir'"
                    else
                        printf '%s\n' "${d}out"
                    fi
                else
                    printf '%s\n' "${d}out"
                fi
                ;;
            status|*)
                ensure_server
                out=${d}(curl -s "${d}BASE/nh/proxify/status")
                printf '%s\n' "${d}out"
                if printf '%s' "${d}out" | grep -qiE "chroot not detected|NOT FOUND" && [ "${d}TB_ENV" = "kali-chroot" ]; then
                    echo "--- Kali Chroot Local Check ---"
                    pgrep -a proxify 2>/dev/null || echo "proxify: not running"
                    pgrep -a tinyproxy 2>/dev/null || echo "tinyproxy: not running"
                elif printf '%s' "${d}out" | grep -qiE "chroot not detected|NOT FOUND" && command -v su >/dev/null 2>&1; then
                    su -c "echo '--- Termux su Process Check ---'; pgrep -a proxify 2>/dev/null || echo 'proxify: not running'; pgrep -a tinyproxy 2>/dev/null || echo 'tinyproxy: not running'"
                fi
                ;;
        esac
        ;;
"""
    }
}
