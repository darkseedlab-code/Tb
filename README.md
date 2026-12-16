# 🌐 Termux Browser (Android Web Automation & Live Proxy Engine)

> **Termux se poora Android Browser chalao + Burp-Suite style Live HTTP Response Modify karo!**  
> An open, scriptable Android Web Browser controllable directly from Termux terminal via CLI (`tbrowser`), local REST API (`http://127.0.0.1:8765`), Python, and Android `am broadcast` intents.

---

## ⚡ 1-Step Fast Setup (Termux Me Install / Update Karein)

Apne Android phone me **Termux** open karein aur yeh single command paste karein (har naye update ke baad isse dubara run karein):

```bash
curl -s http://127.0.0.1:8765/cli.sh > tbrowser && chmod +x tbrowser && mv tbrowser $PREFIX/bin/
```

Iske baad `tbrowser` command Termux me globally install/update ho jayega!

### 🔄 1-Command Full Auto-Update (App APK + Termux CLI + Kali Chroot!)
Baar-baar GitHub se APK download/install aur setup commands chalane ki zaroorat nahi! Agar Termux me `gh` login hai to **zero token** ke saath public + private dono repos automatically kaam karte hain:
```bash
# Option 1 (Sabse easy — jab Termux me `gh` login ho):
tbrowser update-config auto
# (Ya sirf repo ka naam: tbrowser update-config <repo_name>)

# Option 2 (Manual owner/repo — public ya optional PAT token ke saath):
tbrowser update-config <github_username>/<repo_name> [ghp_optional_token]
```
Uske baad jab bhi GitHub Action naya APK build kare, Termux me bas yeh **ek command** run karein:
```bash
tbrowser update
```
Yeh automatically logged-in `gh` CLI (ya Release URL) se latest APK download + SHA-256 verify + root se silently install (`pm install -r -d`, data safe!) + server restart + Termux CLI update + Kali NetHunter Chroot `/usr/local/bin/tbrowser` auto-sync kar dega! *(Check only: `tbrowser update --check` | Force reinstall: `tbrowser update --force` | CLI only: `tbrowser update --cli-only`)*

---

## 🧪 Quick Test Script (Feature Health Check)

Sabhi browser features ko ek command me test karne ke liye Termux me run karein:

```bash
# Option 1: tbrowser command se
tbrowser test

# Option 2: Direct curl se
curl -s http://127.0.0.1:8765/test.sh | bash
```

Yeh script automatic test karega:
- Server connection & health (`/status`)
- Website navigation, JS execution, DOM & element inspection
- Page scrolling, HTML source & text scraping
- Live screenshot capture & multi-tab management
- Fast mode, cookies set/list/clear & Netscape `cookies.txt` export
- Headless background engine navigation, scroll, status & DOM inspection

---

## 📖 Complete `tbrowser` CLI Commands Reference (v6.8 Ultra-Pro Max — 260+ Commands)

### 🕸️ 0P. Kali NetHunter Proxify + Tinyproxy Target-Website Capture Bridge (NEW v6.8!)

Kisi **ek specific target website** (ya sabhi websites) ke HTTP/HTTPS request, headers aur response payloads ko live Kali NetHunter `proxify` (`127.0.0.1:8080` -> `tinyproxy` `127.0.0.1:8888`) me route karke dedicated folder `/root/proxify_logs/<domain>` me auto-save karein (app ke **🛡️ Tools & ZIP** tab me 1-tap **Proxify + Tinyproxy Live Bridge** card bhi hai):

```bash
# 1-command me SIRF ek target website ka traffic capture karein (auto-routes + opens site + saves to /root/proxify_logs/example.com):
tbrowser proxify capture example.com

# Live stream me sirf us target website ke requests/responses real-time dekhein (Ctrl+C se viewer band, capture chalta rahega):
tbrowser proxify live example.com

# Captured req/resp payloads me koi keyword / API / header / token search karein:
tbrowser proxify search "Authorization" example.com

# Sabhi captured website folders list karein / file dump karein / /sdcard par export karein:
tbrowser proxify domains
tbrowser proxify logs 80 example.com
tbrowser proxify dump <filename> example.com
tbrowser proxify export example.com

# Routing scope live badlein (sirf ek domain ya 'all' websites):
tbrowser proxify target example.com
tbrowser proxify target all

# Sabhi websites capture / manual route / stop:
tbrowser proxify start
tbrowser proxify on 127.0.0.1:8080 example.com
tbrowser proxify status
tbrowser proxify off    # ya poora band karne ke liye: tbrowser proxify stop
```

### 🐉 0K. Kali NetHunter Chroot Ultra Suite — 29 Tools (v6.5+)

`tbrowser` ab **Termux AND Kali NetHunter Chroot dono** ke andar natively chalta hai! One-shot bootstrap, safe bind-mounting, DNS sync, KeX VNC desktop, SSH server, Python venvs, shared storage bridge, live browser cookie sync to Kali, APT suite aur config backups (app ke **🛡️ Tools & ZIP** tab me bhi 1-tap available):

```bash
# Termux se 1-command me full Kali NetHunter bootstrap + CLI install:
tbrowser update && tbrowser nh-boot

# Ya direct Kali NetHunter Chroot ke andar se:
curl -s http://127.0.0.1:8765/cli.sh > /usr/local/bin/tbrowser && chmod +x /usr/local/bin/tbrowser
```

| Command | Kya Karta Hai (Description) | Example |
|---|---|---|
| `tbrowser nh-boot [ns1] [ns2]` (`kali-boot`) | One-shot bootstrap: mount + DNS sync + install `tbrowser` CLI in Kali + status | `tbrowser nh-boot` |
| `tbrowser nh-status` (`kali-status`) | Kali NetHunter chroot auto-detect, mounts (`/proc`,`/sys`,`/dev`,`/sdcard`), OS, DNS & CLI status | `tbrowser nh-status --log` |
| `tbrowser nh-install-cli` (`kali-cli`) | `tbrowser` CLI ko seedha `<chroot>/usr/local/bin/tbrowser` me install karein | `tbrowser nh-install-cli` |
| `tbrowser nh-mount` \| `nh-umount` | Safely bind-mount ya unmount karein (`/proc`, `/sys`, `/dev`, `/dev/pts`, `/sdcard`) | `tbrowser nh-mount` |
| `tbrowser nh-dns-sync [ns1] [ns2]` (`kali-dns`) | Kali chroot `/etc/resolv.conf` DNS fix & sync karein (default `1.1.1.1`, `8.8.8.8`) | `tbrowser nh-dns-sync 1.1.1.1 8.8.8.8` |
| `tbrowser nh-sysinfo` \| `nh-ps [f]` \| `nh-ports` | Chroot disk size, RAM, kernel, `.deb` count, running processes & listening ports | `tbrowser nh-sysinfo --log` |
| `tbrowser nh-users` \| `nh-env` \| `nh-tools` | Linux accounts/sudoers, runtime versions (`python3`, `node`, `go`, `tbrowser`) & tools audit | `tbrowser nh-env` |
| `tbrowser nh-update` \| `nh-install <pkg>` \| `nh-apt-search <q>` | APT update/upgrade, package install & `apt-cache search` | `tbrowser nh-apt-search jq` |
| `tbrowser nh-apt-remove <pkg>` \| `nh-apt-clean` \| `nh-repos [fix-https]` | Remove packages, clean APT cache & switch Kali mirror to HTTPS | `tbrowser nh-repos fix-https` |
| `tbrowser nh-kex <status\|start\|stop>` \| `nh-ssh <status\|start\|stop>` | Kali NetHunter KeX (VNC GUI desktop) & OpenSSH server manager | `tbrowser nh-ssh start` |
| `tbrowser nh-service <list\|status\|start\|stop\|restart> [svc]` | Kali chroot services manage karein (`ssh`, `postgresql`, `apache2`, `nginx`...) | `tbrowser nh-service status postgresql` |
| `tbrowser nh-venv <list\|create\|pip> [name] [pkgs]` | PEP-668 safe Python 3 virtual environments under `/root/venvs/` | `tbrowser nh-venv pip work requests` |
| `tbrowser nh-share <ls\|setup\|push\|pull> [file]` | Bridge files between Android `/sdcard/TermuxBrowser` <-> Kali `/root/shared` | `tbrowser nh-share ls` |
| `tbrowser nh-sync-cookies [url]` (`kali-cookies`) | Active Termux Browser cookies ko `<chroot>/root/tbrowser_cookies.txt` me sync karein | `tbrowser nh-sync-cookies` |
| `tbrowser nh-backup [dest_dir]` (`kali-backup`) | Kali APT/SSH/DNS/shell configs ko timestamped `.tar.gz` me backup karein | `tbrowser nh-backup` |
| `tbrowser nh-path <dir\|auto>` \| `tbrowser kali "<cmd>"` | Custom chroot path override aur safe Kali shell runner (brick-protection guard ke saath) | `tbrowser kali "uname -a && id"` |

### 🔓 0R. Rooted Device Admin, System Diagnostics & Local DNS Port-53 Routing (v6.2)

Magisk / KernelSU / APatch / `su` rooted Android devices ke liye 17 admin & diagnostics commands (brick-protection guardrail ke saath, app ke **🛡️ Tools & ZIP** tab me bhi 1-tap available):

| Command | Kya Karta Hai (Description) | Example |
|---|---|---|
| `tbrowser root-status` (`su-check`) | `su`, Magisk/KernelSU/APatch, SELinux (`getenforce`), BusyBox & kernel check | `tbrowser root-status --log` |
| `tbrowser root-dns-redirect <on\|off\|status> [port]` | System-wide UDP/TCP Port 53 ko `iptables` NAT se apke Local DNS Server (`:5353`) par redirect karein | `tbrowser root-dns-redirect on 5353` |
| `tbrowser root-hosts <list\|add\|del> [domain] [ip]` | Magisk systemless hosts ya `/system/etc/hosts` view aur safe manage karein (auto `.bak` backup) | `tbrowser root-hosts add myapp.local 127.0.0.1` |
| `tbrowser root-sysinfo` \| `root-props [filter]` | Device model, SDK, RAM, `df -h` storage aur `getprop` search | `tbrowser root-props dns` |
| `tbrowser root-netstat` \| `root-routes` \| `root-arp` | Active sockets/ports (`ss`/`netstat`), routing table aur ARP neighbors | `tbrowser root-netstat --log` |
| `tbrowser root-iptables [filter\|nat\|mangle]` | Firewall & NAT rules inspect karein | `tbrowser root-iptables nat` |
| `tbrowser root-ps [filter]` \| `root-pkgs [filter]` \| `root-pkg-info <pkg>` | Running processes aur installed app APK/UID/SDK inspection | `tbrowser root-pkg-info com.android.chrome` |
| `tbrowser root-logcat [lines] [filter]` \| `root-dmesg [lines]` | Live system `logcat` aur kernel `dmesg` logs | `tbrowser root-logcat 100 Error` |
| `tbrowser root-battery` \| `root-settings <system\|secure\|global> [key]` | Battery/thermal sensors aur read-only Android settings | `tbrowser root-battery` |
| `tbrowser root-exec <cmd>` (`su-run`) | Safe `su -c` admin command runner (destructive partition/wipe commands blocked) | `tbrowser root-exec "id && uname -a"` |

### 🛰️ 0. Apna Local UDP/DoH DNS Server & Vercel Live DoH Generator (v6.1)

Built-in zero-root **Local UDP DNS Server (`:5353`) + Local RFC 8484 DoH (`/dns-query`)** aur 1-command **Vercel Live DoH Server** generator (app ke **🛡️ Tools & ZIP** tab me bhi 1-tap available):

| Command | Kya Karta Hai (Description) | Example |
|---|---|---|
| `tbrowser dns-server <start\|stop\|status\|upstream\|logs\|test>` | Local UDP DNS (`:5353`) start/stop, upstream (`1.1.1.1`/`8.8.8.8`/`9.9.9.9`), live logs & UDP self-test | `tbrowser dns-server start 5353 1.1.1.1` |
| `tbrowser dns-record <add\|list\|del> [host] [type] [val]` | Custom `A`/`AAAA`/`CNAME`/`TXT` & wildcard (`*.dev.local`) DNS records manage karein | `tbrowser dns-record add myapp.local A 127.0.0.1` |
| `tbrowser dns-block <add\|list\|del> [domain]` | Custom domain & subdomain ad/tracker sinkhole (`0.0.0.0` / `::`) | `tbrowser dns-block add ads.example.com` |
| `tbrowser doh-query <domain> [type]` | Local RFC 8484 / JSON DoH endpoint (`http://127.0.0.1:8765/dns-query`) query karein | `tbrowser doh-query myapp.local A` |
| `tbrowser dns-vercel [dest_dir]` | Ready-to-deploy **Vercel Live DoH Server** project (with custom records & blocklist) export karein | `tbrowser dns-vercel ./my-vercel-dns && cd ./my-vercel-dns && vercel --prod` |

### 🌐 0A. Subdomain Finder & Website Security Assessment Suite (v6.0 — 16 Tools!)

Passive OSINT reconnaissance aur full defensive website security assessment (Termux CLI + in-app **🛡️ Tools & ZIP** tab dono me 1-tap available):

| Command | Kya Karta Hai (Description) | Example |
|---|---|---|
| `tbrowser subdomains <domain> [--live]` | Certificate Transparency (`crt.sh`) + OSINT + live DNS Subdomain Finder (`subfinder`, `subs`) | `tbrowser subdomains example.com --log` |
| `tbrowser sub-live <domain>` | Subdomains discover karke live HTTP/HTTPS status, server aur page title probe karta hai (`subprobe`) | `tbrowser sub-live example.com --table` |
| `tbrowser sub-takeover <host>` | Passive DNS-over-HTTPS CNAME aur dangling cloud-service takeover risk audit (`cname-audit`) | `tbrowser sub-takeover docs.example.com` |
| `tbrowser dns-sec <domain>` | DNS & Email Security Audit: SPF, DMARC, CAA & MX score/grade (`mail-sec`, `spf-dmarc`) | `tbrowser dns-sec example.com --json` |
| `tbrowser caa-check <domain>` | DNS CAA Certificate Authority issuance restriction audit | `tbrowser caa-check example.com` |
| `tbrowser waf <url>` | Passive WAF / CDN fingerprinter (Cloudflare, Akamai, AWS, Fastly, Imperva, Vercel, F5...) | `tbrowser waf https://example.com` |
| `tbrowser wayback <domain> [filter]` | Passive Wayback Machine historical URLs, JS & API endpoint archive (`archive-urls`) | `tbrowser wayback example.com .js --log` |
| `tbrowser clickjack <url>` | `X-Frame-Options` & CSP `frame-ancestors` clickjacking protection audit (`frame-audit`) | `tbrowser clickjack https://example.com` |
| `tbrowser hsts-audit <url>` | `Strict-Transport-Security` (`max-age`, `includeSubDomains`, `preload`) + HTTP->HTTPS audit | `tbrowser hsts-audit https://example.com` |
| `tbrowser methods-audit <url>` | Passive HTTP `OPTIONS` & `Allow` methods hardening check | `tbrowser methods-audit https://example.com` |
| `tbrowser security-txt <url>` | RFC 9116 `/.well-known/security.txt` validation | `tbrowser security-txt https://example.com` |
| `tbrowser mixed-content` | Live HTTPS page par insecure `http://` scripts/iframes/forms/images audit | `tbrowser mixed-content --json` |
| `tbrowser sri-audit` | External `<script>`/`<link>` tags par missing Subresource Integrity (`integrity`) check | `tbrowser sri-audit --log` |
| `tbrowser form-audit` | Forms ke HTTPS action, anti-CSRF token hints, password autocomplete & `target=_blank` audit | `tbrowser form-audit` |
| `tbrowser secret-scan` | Active DOM aur inline scripts me accidentally exposed API key/token patterns ka masked audit (`leaks`) | `tbrowser secret-scan` |
| `tbrowser sec-report <url>` | Executive `A+`–`F` Website Security Assessment Scorecard (Headers + TLS + WAF + DNS/Email + Fixes) | `tbrowser sec-report https://example.com --log` |

### 🔥 0B. Universal `--log` (`- - log`) Full Output & All Output Formats (Works on ALL 200+ Commands!)

Kisi bhi `tbrowser` command ke piche `--log` ya `- - log` (space ke saath bhi) lagane par output **bina kisi truncation ke 100% total** usi native format me print hota hai. Saath hi kisi bhi command ke saath all types output format flags use kar sakte hain:

| Flag / Option | Kya Karta Hai (Behavior) | Example |
|---|---|---|
| `--log` / `- - log` / `--full` / `--all` | Jis format me output aa raha hai usi format me **100% total untruncated output** print karta hai | `tbrowser status - - log` / `tbrowser subdomains example.com --log` |
| `--log-file=<file>` | Full output terminal par print karta hai **aur** file me bhi save/append karta hai | `tbrowser sec-report example.com --log-file=report.log` |
| `--json` / `--pretty` / `--raw` | Kisi bhi command ka output formatted JSON ya compact raw JSON me convert karke print karta hai | `tbrowser cidr 10.0.0.0/24 --json - - log` |
| `--text` / `--plain` / `--kv` / `--lines` | Clean human-readable text ya `key=value` lines me print karta hai | `tbrowser status --kv - - log` |
| `--table` / `--csv` / `--yaml` / `--md` / `--html` | Output ko ASCII Table, CSV, YAML, Markdown table, ya HTML table me print karta hai | `tbrowser status --table` / `tbrowser vitals --yaml` |
| `--all-formats` / `--all-types` | Ek hi command ka output ek saath **sabhi formats** (Default, JSON, Text, Table, CSV, YAML, Markdown, KV) me print karta hai | `tbrowser status --all-formats` |

### ⚡ 0C. Ultra-Pro Max v5.0+ Expansion (130+ Brand-New Tools & Commands)

| Category | New Commands | Example |
|---|---|---|
| **Deep DOM, A11y & SEO (20)** | `headings`, `scripts`, `styles`, `iframes`, `videos`, `svgs`, `fonts`, `comments`, `hidden`, `aria`, `a11y`, `seo`, `wordcount`, `emails`, `phones`, `socials`, `rss`, `manifest`, `globals`, `cookies-js` | `tbrowser a11y` / `tbrowser seo` |
| **Visual QA, Interaction & DOM Editing (25)** | `click-text`, `click-all`, `clear-input`, `focus`, `blur`, `check`, `doubleclick`, `rightclick`, `scroll-percent`, `scroll-pos`, `zoom`, `darkmode`, `reader`, `outline`, `hide`, `show`, `remove`, `set-attr`, `set-text`, `set-html`, `inject-js-url`, `title`, `url`, `viewport`, `ua` | `tbrowser darkmode on` / `tbrowser outline on` |
| **Storage, Vitals, XPath, Markdown & Forms (24)** | `ls-get/set/del/clear`, `ss-get/set/del/clear`, `indexeddb`, `caches`, `sw`, `resources`, `vitals`, `colors`, `computed`, `xpath`, `selector-count`, `exists`, `text-find`, `markdown`, `jsonld`, `microdata`, `broken-imgs`, `forms-fill` | `tbrowser vitals` / `tbrowser markdown` |
| **Bookmarks, Snippets & Macros Vault (12)** | `bookmark <add\|list\|open\|del>`, `snippet <add\|list\|run\|del>`, `macro <add\|list\|run\|del>` | `tbrowser macro run login_flow` |
| **Network, TLS, DNS & Policy Diagnostics (20)** | `http-head`, `http-options`, `cors-check`, `http-get`, `http-post`, `port-check`, `port-scan`, `dns-all`, `rdns`, `ip-info`, `tls-ciphers`, `sitemap-parse`, `robots-check`, `well-known`, `favicon-hash`, `csp-parse`, `cookie-audit`, `cache-audit`, `url-parse`, `watch-url` | `tbrowser cors-check https://example.com` |
| **Developer, Crypto, JSON, Regex & Text Toolkit (30)** | `uuid`, `rand`, `hash`, `hmac`, `b32`, `b32d`, `rot13`, `html-enc`, `html-dec`, `unicode-esc`, `unicode-unesc`, `json-pretty`, `json-minify`, `json-keys`, `json-get`, `regex-test`, `regex-extract`, `time-now`, `time-conv`, `cidr`, `http-code`, `mime`, `chmod-calc`, `cron-explain`, `diff-text`, `case-conv`, `slugify`, `stats-text`, `entropy`, `qr-ascii` | `tbrowser cidr 10.0.0.0/24` / `tbrowser hash all "hello"` |

### 🚀 0B. Ultra-Pro v4.0 Power Tools (Async JS, Browser Fetch, Sessions, Extractors, Monitors & Network Toolkit)

| Command | Vivaran (Description) | Example |
|---|---|---|
| `tbrowser doctor` | Full server, active tab, headless engine, session vault & interceptor diagnostics | `tbrowser doctor` |
| `tbrowser commands [filter]` | Sabhi 75+ built-in commands ko filter/search karna | `tbrowser commands dns` |
| `tbrowser async-eval <js> [ms]` | `async`/`await` aur Promises ko live browser me resolve karke output lena | `tbrowser async-eval "await fetch('/api').then(r=>r.text())"` |
| `tbrowser eval-file <file.js> [--async]` | Local `.js` file ko bina quote-escaping jhanjhat ke browser me execute karna | `tbrowser eval-file script.js --async` |
| `tbrowser req <METHOD> <url> [body]` | In-browser `window.fetch()` (active tab ke cookies, headers & TLS context ke saath) | `tbrowser req GET "https://example.com/api"` |
| `tbrowser session <save\|load\|list\|del>` | Multi-account cookies + `localStorage` + `sessionStorage` profiles instant save/switch | `tbrowser session save acc1 && tbrowser session load acc2` |
| `tbrowser links\|images\|forms\|meta\|tables\|contacts\|perf` | Deep DOM extractors (links, images, forms, SEO meta, CSV tables, contacts & TTFB/perf) | `tbrowser tables 0 --csv` |
| `tbrowser console <on\|list\|clear>` | Live browser `console.log`/`warn`/`error` capture hook | `tbrowser console on && tbrowser console list` |
| `tbrowser dom-watch <on\|events\|clear>` | Live DOM `MutationObserver` changes & injected scripts monitor | `tbrowser dom-watch on && tbrowser dom-watch events` |
| `tbrowser ws-watch <on\|events\|clear>` | Live WebSocket frame logger (`open`, `send`, `recv`, `close`) | `tbrowser ws-watch on && tbrowser ws-watch events` |
| `tbrowser wait <sel>\|wait-text\|wait-url` | Smart automation waits (CSS selector, page text, or URL substring) | `tbrowser wait "#app" 10` |
| `tbrowser select\|hover\|press\|submit\|scroll-to\|highlight\|css` | Full browser interaction & live CSS injection toolkit | `tbrowser highlight "a.btn" "#00ff88"` |
| `tbrowser dns\|ping\|redirect\|rdap\|robots\|diff` | Built-in network diagnostics: DNS, HTTP latency ping, redirect chain, RDAP/WHOIS, robots/sitemap & URL diff | `tbrowser redirect "https://bit.ly/..."` |
| `tbrowser encode <mode> <data>` | Instant Base64, URL, Hex, SHA-256, SHA-1, MD5 & JWT payload decoder | `tbrowser encode sha256 "hello"` |
| `tbrowser update` | Running app se `tbrowser` CLI ko 1-command self-update karna | `tbrowser update` |

---

### ⚡ 1. Live Response Intercept, Auto-Rewrite, Traffic & Repeater (Burp-Style)

Bina root ya CA certificate ke live WebView + `fetch()`/`XHR` HTTP responses ko Termux ya in-app **⚡ Intercept** tab se pause, edit aur send karein:

| Command | Vivaran (Description) | Example |
|---|---|---|
| `tbrowser intercept on [scope]` | Live response interception ON karna (optional URL/domain scope filter) | `tbrowser intercept on "api"` |
| `tbrowser intercept off` | Interception OFF karna aur sabhi paused responses ko forward karna | `tbrowser intercept off` |
| `tbrowser intercept status` | Intercept state, scope filter, queue count aur active rules dekhna | `tbrowser intercept status` |
| `tbrowser intercept scope <filter>` | Live URL scope filter update karna (empty `""` for all URLs) | `tbrowser intercept scope "example.com"` |
| `tbrowser intercept list` | Abhi paused sabhi live HTTP responses ki list dekhna | `tbrowser intercept list` |
| `tbrowser intercept show [id]` | Paused response ke headers, status code aur body inspect karna | `tbrowser intercept show` |
| `tbrowser intercept body [id]` | Paused response ka sirf raw body stdout par print karna | `tbrowser intercept body > resp.json` |
| `tbrowser intercept edit [id] [status]` | Paused response ko Termux editor (`nano`/`vi`) me kholna; save karte hi modified response live browser ko send ho jayega | `tbrowser intercept edit` |
| `tbrowser intercept replace <old> <new> [id]` | Paused response body me inline find-and-replace karke turant live send karna | `tbrowser intercept replace '"isPro":false' '"isPro":true'` |
| `tbrowser intercept modify [id] <body> [status]` | Paused response ka poora body aur optional HTTP status code replace karke send karna | `tbrowser intercept modify '{"ok":true}' 200` |
| `tbrowser intercept forward [id\|all]` | Paused response(s) ko bina change kiye browser ko forward karna | `tbrowser intercept forward all` |
| `tbrowser intercept drop [id]` | Paused response ko drop/block karna | `tbrowser intercept drop` |
| `tbrowser rewrite add <url> <old> <new> [code]` | Automatic Match & Replace rule add karna (`*` wildcard supported) | `tbrowser rewrite add "*api*" '"role":"user"' '"role":"admin"'` |
| `tbrowser rewrite body <url> <body> [code]` | Matching URL ke liye full response body override rule add karna | `tbrowser rewrite body "*config.json*" '{"beta":true}' 200` |
| `tbrowser rewrite header <url> <Key> <Val>` | Matching URL ke response me custom header inject/override karna | `tbrowser rewrite header "*api*" "X-Debug" "enabled"` |
| `tbrowser rewrite list` | Sabhi active auto-rewrite rules aur unka hit count dekhna | `tbrowser rewrite list` |
| `tbrowser rewrite del <id\|all>` | Kisi specific rule ya sabhi rules ko delete karna | `tbrowser rewrite del all` |
| `tbrowser traffic on\|off` | Background HTTP Traffic History logging ON/OFF karna | `tbrowser traffic on` |
| `tbrowser traffic list [query]` | Captured HTTP traffic history list karna (optional URL/method filter) | `tbrowser traffic list api` |
| `tbrowser traffic show [id]` | Captured traffic entry ke full headers aur response body dekhna | `tbrowser traffic show` |
| `tbrowser traffic clear` | Captured HTTP traffic history clear karna | `tbrowser traffic clear` |
| `tbrowser repeat <METHOD> <url> [body]` | Burp-style Repeater: browser ke active session cookies ke saath request replay karna | `tbrowser repeat POST "https://example.com/api/me" '{"test":1}'` |

---

### 📂 2. Live Virtual Site Explorer & Real Folder Saver (Bina Save Kiye Browse Karo ya Real Files Save Karo)

Website ke sabhi real loaded folders aur files (same-origin + CDN bundles) ko **bina disk par save kiye** Linux shell ki tarah browse aur read karein, ya kisi bhi single file/folder/poori website ko **real folders & real files** ke roop me Termux me save karein:

| Command | Vivaran (Description) | Example |
|---|---|---|
| `tbrowser explore [url]` | Interactive live site explorer shell (`ls`, `cd`, `pwd`, `cat`, `head`, `tree`, `find`, `save`) — bina save kiye kisi bhi folder me jao aur real file data dekho | `tbrowser explore "https://example.com"` |
| `tbrowser fs load [url]` | Target URL ya active page ko live Virtual Filesystem me load karna | `tbrowser fs load "https://example.com"` |
| `tbrowser fs ls [path]` | Kisi bhi folder ke andar ki real files & subfolders list karna (no disk save) | `tbrowser fs ls /data` |
| `tbrowser fs cat <path> [lines]` | Kisi bhi file ka **real live data** seedha Termux me print karna (browser cookies ke saath, bina save kiye) | `tbrowser fs cat /data/manifest.json` |
| `tbrowser fs raw <path>` | Pure raw file bytes stdout par bhejna (`jq`, `grep`, `less` me pipe karne ke liye) | `tbrowser fs raw /data/manifest.json \| jq` |
| `tbrowser fs tree [path]` | Kisi bhi subfolder ka directory tree print karna | `tbrowser fs tree /_external` |
| `tbrowser fs find <query>` | Poore site me filename, extension ya category search karna | `tbrowser fs find json` |
| `tbrowser save [url\|vpath] [dir]` | Poori website, koi specific folder (`/data`), ya single file (`/data/manifest.json`) ko **real folders & real files** me Termux par save karna | `tbrowser save "https://example.com" ./my_site` |

---

### 📦 3. Full Website Source ZIP Downloader & Security Recon Toolkit

Kisi bhi website ya domain ka poora source code + assets `.zip` me download karein aur built-in passive security/recon audits run karein (in-app **🛡️ Tools & ZIP** tab se bhi 1-tap available hai):

| Command | Vivaran (Description) | Example |
|---|---|---|
| `tbrowser zip [url] [out.zip] [--external]` | Website ka full HTML, JS, CSS, assets, HTTP headers, `robots.txt`, `sitemap.xml` aur directory tree ek structured `.zip` me download karna | `tbrowser zip "https://example.com" site.zip` |
| `tbrowser audit [url] [--json]` | Full passive security audit: HTTP Security Headers Grade (`A+`–`F`), TLS/SSL cert, DNS IPs, tech stack aur `robots.txt`/`security.txt` check | `tbrowser audit "https://example.com"` |
| `tbrowser headers [url] [--json]` | Saare HTTP response headers aur missing security headers (HSTS, CSP, X-Frame-Options, CORS, leaks) inspect karna | `tbrowser headers "https://example.com"` |
| `tbrowser ssl [url] [--json]` | Live TLS version, cipher suite, X.509 certificate Subject/Issuer, SAN domains aur expiry days dekhna | `tbrowser ssl "https://example.com"` |
| `tbrowser tech [url] [--json]` | Frontend/backend frameworks, CMS, CDN aur web server stack fingerprint karna | `tbrowser tech "https://example.com"` |
| `tbrowser storage [url] [--json]` | Active page ke `localStorage`, `sessionStorage` aur cookies dump karna + JWT auto-decode | `tbrowser storage` |
| `tbrowser jwt [url] [--json]` | Active browser session/storage me maujood JWT tokens ko auto-detect aur Header/Payload/Expiry decode karna | `tbrowser jwt` |
| `tbrowser endpoints [url] [--json]` | Live DOM se sabhi JS bundles, `<form>` inputs, source maps (`.js.map`) aur API paths extract karna | `tbrowser endpoints "https://example.com"` |

---

### 🌳 3. Website File Structure & A–Z Bug Hunting Recon

| Command | Vivaran (Description) | Example |
|---|---|---|
| `tbrowser structure [url] [tree\|json\|flat]` | Website ka full directory & file/asset tree (HTML, JS, CSS, APIs, media) Termux me print karna | `tbrowser structure "https://example.com"` |
| `tbrowser structure [url] json` | Website structure ko structured JSON format me nikalna | `tbrowser structure "https://example.com" json` |
| `tbrowser structure [url] flat` | Sirf clean file paths ki flat list print karna (piping ke liye) | `tbrowser structure "https://example.com" flat` |
| `tbrowser headless structure [url] [fmt]` | Background headless engine se website ka full file structure extract karna | `tbrowser headless structure "https://example.com"` |
| `tbrowser bughunt [query] [target]` | Built-in **86+ A to Z Bug Hunting & Web Recon** commands search/print karna (dynamic target replacement ke saath) | `tbrowser bughunt nuclei example.com` |

---

### 🧭 3. Standard Interactive Browser & DOM Inspector Commands

| Command | Vivaran (Description) | Example |
|---|---|---|
| `tbrowser open <url> [--fast]` | Kisi bhi URL ko browser me load karna ya Google search query chalana (`--fast` for Fast Mode) | `tbrowser open "https://github.com"` |
| `tbrowser js <code...>` | Active webpage par custom JavaScript execute karna | `tbrowser js "document.title"` |
| `tbrowser eval <code...>` | `js` ka alias (JavaScript evaluate karna) | `tbrowser eval "document.body.innerText"` |
| `tbrowser click <selector>` | Kisi button, link ya CSS selector par click karna | `tbrowser click "button#submit"` |
| `tbrowser type <sel> <text>` | Input field ya form me text type karna (auto input/change event trigger) | `tbrowser type "input[name=q]" "Termux"` |
| `tbrowser dom [selector] [attr]` | Active page ka DOM summary ya kisi CSS selector ka detailed node/attribute inspect karna | `tbrowser dom "form"` |
| `tbrowser element <sel> [attr]` | Element ke attributes, text, innerHTML aur form values nikalna | `tbrowser element "input[name=csrf]" value` |
| `tbrowser elements <sel> [limit]` | CSS selector match karne wale multiple elements ki JSON list nikalna (default limit 20) | `tbrowser elements "a" 50` |
| `tbrowser scroll [dir\|px]` | Page scroll karna (`down`, `up`, `top`, `bottom`, ya pixel offset) | `tbrowser scroll bottom` |
| `tbrowser source` | Poori website ka HTML `outerHTML` dump karna (Scraping) | `tbrowser source > page.html` |
| `tbrowser text` | Webpage ka plain `innerText` content nikalna | `tbrowser text > page.txt` |
| `tbrowser screenshot [file]` | Browser viewport ka live PNG screenshot lena | `tbrowser screenshot screen.png` |
| `tbrowser back` / `forward` / `reload` / `stop` | Browser navigation controls | `tbrowser reload` |
| `tbrowser status` | Active tab, URL, title aur server ka JSON status dekhna | `tbrowser status` |
| `tbrowser tabs` | Saare open tabs ki list JSON me dekhna | `tbrowser tabs` |
| `tbrowser newtab [url]` | Naya tab open karna | `tbrowser newtab "https://google.com"` |
| `tbrowser switchtab <id>` | Tab ID se dusre tab par switch karna | `tbrowser switchtab "tab-uuid-here"` |
| `tbrowser closetab <id>` | Kisi tab ko band karna | `tbrowser closetab "tab-uuid-here"` |
| `tbrowser cookies [url]` | Active page ya specific URL ke cookies ko Netscape `cookies.txt` me export karna | `tbrowser cookies "https://github.com"` |
| `tbrowser cookies-json [url]` | Cookies ko raw JSON format me output karna | `tbrowser cookies-json "https://github.com"` |
| `tbrowser setcookie <name> <val> [url]` | Login session token ya custom cookie set karna | `tbrowser setcookie "token" "abc123" "https://example.com"` |
| `tbrowser clearcookies` | Saare cookies aur login session data clear karna | `tbrowser clearcookies` |
| `tbrowser desktop <on\|off>` | Desktop view mode toggle karna | `tbrowser desktop on` |
| `tbrowser adblock [on\|off]` | Built-in Ad Blocker toggle karna ya status dekhna | `tbrowser adblock on` |
| `tbrowser bypass` | Cloudflare Turnstile aur reCAPTCHA ko auto-detect & solve karna | `tbrowser bypass` |
| `tbrowser fastmode [on\|off]` | Fast Mode: Hardware acceleration ON, images auto-loading OFF | `tbrowser fastmode on` |
| `tbrowser logs` / `logs-clear` | Incoming API command execution logs dekhna ya clear karna | `tbrowser logs` |
| `tbrowser hud [on\|off]` | On-screen scrollable script debugger HUD overlay toggle karna | `tbrowser hud on` |
| `tbrowser test` | Automated feature test suite run karna | `tbrowser test` |

---

### 🤖 4. Headless Background Automation Commands (Bina App UI Open Kiye)

| Command | Vivaran (Description) | Example |
|---|---|---|
| `tbrowser headless start` / `stop` | Background foreground service start/stop karna | `tbrowser headless start` |
| `tbrowser headless open <url> [wait]` | Background me page load karna (`wait=true\|false`) | `tbrowser headless open "https://github.com"` |
| `tbrowser headless scroll <down\|up\|top\|bottom\|px>` | Headless page scroll karna | `tbrowser headless scroll down` |
| `tbrowser headless click <selector>` | Background me element click karna | `tbrowser headless click "button#submit"` |
| `tbrowser headless type <sel> <text>` | Background me input field fill karna | `tbrowser headless type "input#q" "Termux"` |
| `tbrowser headless eval <js>` | Background headless DOM me JavaScript run karna | `tbrowser headless eval "document.title"` |
| `tbrowser headless dom [sel] [attr]` | Headless DOM summary ya single element inspect karna | `tbrowser headless dom "meta"` |
| `tbrowser headless element <sel> [attr]` | Headless element ke attributes & values lena | `tbrowser headless element "h1"` |
| `tbrowser headless elements <sel> [limit]` | Headless page par matching elements list karna | `tbrowser headless elements "script" 30` |
| `tbrowser headless text` / `source` | Headless page ka text ya HTML dump karna | `tbrowser headless source > page.html` |
| `tbrowser headless cookies [url]` | Headless cookies ko `cookies.txt` (Netscape format) me export karna | `tbrowser headless cookies "https://example.com"` |
| `tbrowser headless screenshot [file]` | Headless page ka PNG screenshot capture karna | `tbrowser headless screenshot bg.png` |
| `tbrowser headless fast [on\|off]` | Headless Fast Mode toggle karna | `tbrowser headless fast on` |
| `tbrowser headless bypass` | Headless engine me Cloudflare/reCAPTCHA bypass run karna | `tbrowser headless bypass` |
| `tbrowser headless structure [url] [fmt]` | Headless mode me website file structure print karna | `tbrowser headless structure "https://example.com"` |
| `tbrowser headless status` | Headless engine status (URL, loading, title) dekhna | `tbrowser headless status` |

---

## 🔌 Pure `cURL` REST API Endpoints (`http://127.0.0.1:8765`)

Bina `tbrowser` wrapper ke direct `curl` se HTTP requests bhej kar browser aur live proxy control karein:

### 🔹 Live Intercept, Rewrite Rules, Traffic & Repeater API
```bash
# Intercept status & toggle ON with scope filter
curl -s http://127.0.0.1:8765/intercept/status
curl -X POST http://127.0.0.1:8765/intercept/on -H "Content-Type: application/json" -d '{"scope":"api"}'
curl -X POST http://127.0.0.1:8765/intercept/off

# List / inspect paused responses
curl -s http://127.0.0.1:8765/intercept/pending
curl -s "http://127.0.0.1:8765/intercept/show?id=REQ_ID"
curl -s "http://127.0.0.1:8765/intercept/body?id=REQ_ID"

# Modify & Send paused response (JSON body, match/replace, status code, or raw payload)
curl -X POST "http://127.0.0.1:8765/intercept/modify?id=REQ_ID" \
  -H "Content-Type: application/json" \
  -d '{"status":200,"match":"\"isPro\":false","replace":"\"isPro\":true"}'

# Send raw modified file as response body
curl -X POST "http://127.0.0.1:8765/intercept/forward?id=REQ_ID&raw=true&status=200" --data-binary @modified.json

# Forward unmodified / Forward all / Drop
curl -X POST "http://127.0.0.1:8765/intercept/forward?id=REQ_ID"
curl -X POST "http://127.0.0.1:8765/intercept/forward?all=true"
curl -X POST "http://127.0.0.1:8765/intercept/drop?id=REQ_ID"

# Auto Match & Replace Rules
curl -s http://127.0.0.1:8765/intercept/rules
curl -X POST http://127.0.0.1:8765/intercept/rules/add \
  -H "Content-Type: application/json" \
  -d '{"urlPattern":"*api*","matchText":"\"role\":\"user\"","replaceText":"\"role\":\"admin\"","overrideStatusCode":200}'
curl -X POST "http://127.0.0.1:8765/intercept/rules/toggle?id=RULE_ID&enabled=false"
curl -X POST "http://127.0.0.1:8765/intercept/rules/delete?id=RULE_ID"

# HTTP Traffic History & Session-Aware Repeater
curl -X POST "http://127.0.0.1:8765/traffic/capture?enabled=true"
curl -s "http://127.0.0.1:8765/traffic?q=api"
curl -s "http://127.0.0.1:8765/traffic/show?id=TX_ID"
curl -X POST http://127.0.0.1:8765/traffic/clear
curl -X POST http://127.0.0.1:8765/repeater \
  -H "Content-Type: application/json" \
  -d '{"method":"POST","url":"https://example.com/api/me","body":"{\"test\":1}","useBrowserCookies":true}'
```

### 🔹 Structure Extractor & Bug Hunt Cheatsheet API
```bash
# Website full file tree (tree / json / flat)
curl -s "http://127.0.0.1:8765/structure?url=https://example.com&format=tree"
curl -s "http://127.0.0.1:8765/structure.json?url=https://example.com"

# A to Z Bug Hunt commands (plain text or JSON)
curl -s "http://127.0.0.1:8765/bughunt?q=xss&target=example.com"
curl -s "http://127.0.0.1:8765/bughunt.json?letter=N&target=example.com"
```

### 🔹 Core Browser Control, DOM, Tabs & Cookies API
```bash
# Status & API Help
curl -s http://127.0.0.1:8765/status
curl -s http://127.0.0.1:8765/help

# Open URL (normal or fast-mode)
curl -X POST http://127.0.0.1:8765/open -H "Content-Type: application/json" -d '{"url":"https://wikipedia.org"}'
curl -X POST http://127.0.0.1:8765/open -H "Content-Type: application/json" -d '{"url":"https://news.ycombinator.com","fast-mode":true}'

# Execute JavaScript, Click, Type, Scroll
curl -X POST http://127.0.0.1:8765/eval -d '{"script":"document.title"}'
curl -X POST http://127.0.0.1:8765/click -d '{"selector":"button.search"}'
curl -X POST http://127.0.0.1:8765/type -d '{"selector":"input[name=q]","text":"Android Automation"}'
curl -X POST http://127.0.0.1:8765/scroll -d '{"y":600}'

# DOM Inspector & Scraping
curl -s http://127.0.0.1:8765/dom
curl -s "http://127.0.0.1:8765/element?selector=input[name=q]&attr=value"
curl -s "http://127.0.0.1:8765/elements?selector=a&limit=25"
curl -s http://127.0.0.1:8765/source > scraped_page.html
curl -s http://127.0.0.1:8765/text > extracted_content.txt
curl -s http://127.0.0.1:8765/screenshot -o screenshot.png

# Tabs
curl -s http://127.0.0.1:8765/tabs
curl -X POST http://127.0.0.1:8765/tabs/new -d '{"url":"https://github.com"}'
curl -X POST http://127.0.0.1:8765/tabs/switch -d '{"id":"YOUR_TAB_ID"}'
curl -X POST http://127.0.0.1:8765/tabs/close -d '{"id":"YOUR_TAB_ID"}'

# Cookies (JSON, Netscape cookies.txt, Set, Clear)
curl -s "http://127.0.0.1:8765/cookies?url=https://github.com"
curl -s "http://127.0.0.1:8765/cookies.txt?url=https://github.com" -o cookies.txt
curl -X POST http://127.0.0.1:8765/cookies \
  -H "Content-Type: application/json" \
  -d '{"url":"https://github.com","name":"user_session","value":"YOUR_TOKEN_HERE"}'
curl -X POST http://127.0.0.1:8765/cookies/clear
```

---

## 📡 Android `am broadcast` Commands (Zero Setup)

Termux me Android ke Activity Manager se direct commands bhejein:

```bash
# Open URL
am broadcast -a com.aistudio.termuxbrowser.CMD --es cmd open --es url "https://github.com"

# Execute JavaScript
am broadcast -a com.aistudio.termuxbrowser.CMD --es cmd js --es script "document.body.style.background='red'"

# Reload / Back / Scroll / Click
am broadcast -a com.aistudio.termuxbrowser.CMD --es cmd reload
am broadcast -a com.aistudio.termuxbrowser.CMD --es cmd back
am broadcast -a com.aistudio.termuxbrowser.CMD --es cmd scroll --ei y 600
am broadcast -a com.aistudio.termuxbrowser.CMD --es cmd click --es selector "#my-button"
```

---

## 🐍 Python Automation in Termux

Termux me Python script chala kar browser aur response rewrites automate karein:

```bash
# Download built-in template script
curl -s http://127.0.0.1:8765/python.py > bot.py
python bot.py
```

**Python Script Example:**
```python
import requests
import time

BASE = "http://127.0.0.1:8765"

# 1. Add an automatic response Match & Replace rule
requests.post(f"{BASE}/intercept/rules/add", json={
    "urlPattern": "*wikipedia.org*",
    "matchText": "Wikipedia",
    "replaceText": "TermuxWiki"
})

# 2. Open Website & Extract Title
requests.post(f"{BASE}/open", json={"url": "https://wikipedia.org"})
time.sleep(2)
title = requests.post(f"{BASE}/eval", json={"script": "document.title"}).json().get("result")
print("Page Title:", title)

# 3. Extract Website File Structure
tree = requests.get(f"{BASE}/structure", params={"format": "tree"}).text
print(tree)

# 4. Take Screenshot
with open("wikipedia.png", "wb") as f:
    f.write(requests.get(f"{BASE}/screenshot").content)
```

---

## 🛠️ GitHub Actions Se APK Kaise Banayein

Is repository me **`.github/workflows/build-apk.yml`** pre-configured hai:

1. Repository ko GitHub par push karein:
   ```bash
   git add .
   git commit -m "Update Termux Browser commands & live interceptor"
   git push origin main
   ```
2. GitHub repository me **Actions** tab par jayein.
3. Workflow automatic start ho jayega.
4. Run complete hone ke baad repo ke **Releases** section (`Termux Browser Latest APK`) se seedha **`TermuxBrowser-debug.apk`** download karke install karein (direct APK, no ZIP, aur GitHub Actions storage quota limit ka koi issue nahi!).

---

## 📱 App Highlights
- **📦 Full Website Source ZIP Downloader:** In-app **🛡️ Tools & ZIP** tab + `tbrowser zip` CLI se kisi bhi domain/website ke rendered HTML, JS, CSS, assets, HTTP headers, aur directory tree ko 1-click `.zip` me save karein (zero storage permissions via Android SAF).
- **🛡️ Built-In Passive Security & Recon Toolkit:** One-tap HTTP Security Headers Grader (`A+`–`F`), SSL/TLS Certificate & SAN Inspector, Tech Stack Fingerprinter, `localStorage`/`sessionStorage` + JWT Decoder, aur JS/Form/Endpoint Recon.
- **⚡ Burp-Style Live Response Interceptor:** In-app **Intercept** tab (Live Queue, Auto Rewrite Rules, HTTP History) + floating paused-response alert pill + full Termux `tbrowser intercept` / `rewrite` / `traffic` / `repeat` CLI support.
- **🎯 A to Z Bug Hunt Hub (86+ Commands):** Searchable, filterable recon & web auditing command library with dynamic target substitution and 1-tap copy/run.
- **🌳 Website File Structure Extractor & Headless Engine:** Inspect any site's directory/asset hierarchy as an ASCII tree, JSON, or flat path list, and run background automation without opening the app UI.
