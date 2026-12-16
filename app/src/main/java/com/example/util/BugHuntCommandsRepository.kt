package com.example.util

import com.example.model.BugHuntCommand

object BugHuntCommandsRepository {

    val commands: List<BugHuntCommand> = listOf(
        // === A ===
        BugHuntCommand(
            letter = 'A',
            tool = "Amass",
            category = "Subdomain Recon",
            description = "Advanced passive subdomain enumeration using OSINT, DNS data sources, and network scraping",
            hindiDesc = "Target domain ke passive subdomains khojne ke liye OSINT techniques aur multiple APIs use karta hai",
            commandTemplate = "amass enum -passive -d {domain} -silent -o amass_subs.txt",
            tags = listOf("subdomain", "recon", "passive", "osint")
        ),
        BugHuntCommand(
            letter = 'A',
            tool = "Assetfinder",
            category = "Subdomain Recon",
            description = "Ultra-fast passive subdomain discovery from public feeds, HackerTarget, and certificate transparency",
            hindiDesc = "Light speed me public archives se target ke subdomains discover karne ka fast tool",
            commandTemplate = "assetfinder --subs-only {domain} | grep -E \"\\.{domain}$\" | sort -u > assetfinder_subs.txt",
            tags = listOf("subdomain", "fast", "recon", "asset")
        ),
        BugHuntCommand(
            letter = 'A',
            tool = "Arjun",
            category = "Parameters & Fuzzing",
            description = "High-precision HTTP parameter discovery suite to uncover hidden GET/POST API query parameters",
            hindiDesc = "Hidden GET/POST parameters dhundta hai jo web endpoints aur APIs me unexposed hote hain",
            commandTemplate = "arjun -u \"{url}\" -m GET --passive --headers \"User-Agent: Mozilla/5.0\" -oT arjun_params.txt",
            tags = listOf("parameter", "hidden", "api", "fuzzing")
        ),
        BugHuntCommand(
            letter = 'A',
            tool = "Anew",
            category = "Pipeline Utility",
            description = "Append only fresh unique lines from stdin to target list without breaking sequence",
            hindiDesc = "Recon pipelines me duplicate entries ko filter karke naye records append karta hai",
            commandTemplate = "cat new_subs.txt | anew all_subdomains.txt",
            tags = listOf("pipeline", "filter", "unique", "dedup")
        ),

        // === B ===
        BugHuntCommand(
            letter = 'B',
            tool = "Browser DOM Audit (tbrowser)",
            category = "Browser Automation",
            description = "Inspect active web page DOM, forms, hidden input fields and CSRF tokens in real-time",
            hindiDesc = "Current page ke sabhi forms, hidden fields aur tokens ko live browser se dump karta hai",
            commandTemplate = "tbrowser elements \"form, input[type=hidden]\" 25",
            isTbrowserNative = true,
            tags = listOf("tbrowser", "dom", "forms", "csrf")
        ),
        BugHuntCommand(
            letter = 'B',
            tool = "Bypass Anti-Bot (tbrowser)",
            category = "Browser Automation",
            description = "Automate Cloudflare Turnstile, reCAPTCHA detection and browser challenge solve",
            hindiDesc = "Bot detection, Cloudflare aur reCAPTCHA challenges ko browser se bypass kare",
            commandTemplate = "tbrowser bypass",
            isTbrowserNative = true,
            tags = listOf("tbrowser", "bot", "captcha", "cloudflare")
        ),
        BugHuntCommand(
            letter = 'B',
            tool = "Byp4xx",
            category = "HTTP & Headers",
            description = "Test comprehensive 403 Forbidden and 401 Unauthorized bypass techniques via headers and rewrite paths",
            hindiDesc = "403 aur 401 restricted endpoints par headers aur URL path tricks se bypass test karta hai",
            commandTemplate = "curl -s -k -H \"X-Forwarded-For: 127.0.0.1\" -H \"X-Custom-IP-Authorization: 127.0.0.1\" -H \"X-Original-URL: /admin\" \"{url}/admin\"",
            tags = listOf("403bypass", "headers", "forbidden", "auth")
        ),

        // === C ===
        BugHuntCommand(
            letter = 'C',
            tool = "cURL Security Headers",
            category = "HTTP & Headers",
            description = "Audit defensive security headers (CSP, HSTS, X-Frame-Options, X-Content-Type, Referrer-Policy)",
            hindiDesc = "Target website ke missing security headers (Clickjacking, HSTS, CSP) check karta hai",
            commandTemplate = "curl -sI \"{url}\" | grep -iE \"(strict-transport|x-frame|content-security|x-content-type|referrer-policy|permissions-policy)\"",
            tags = listOf("headers", "security", "csp", "hsts", "clickjacking")
        ),
        BugHuntCommand(
            letter = 'C',
            tool = "crt.sh Scraper",
            category = "Subdomain Recon",
            description = "Query Certificate Transparency logs via crt.sh API for wildcard SSL issued subdomains",
            hindiDesc = "SSL certificate transparency logs se target domain ke subdomains fetch karta hai",
            commandTemplate = "curl -s \"https://crt.sh/?q=%25.{domain}&output=json\" | jq -r '.[].name_value' | sed 's/\\*\\.//g' | sort -u",
            tags = listOf("ssl", "certificates", "subdomain", "crt.sh")
        ),
        BugHuntCommand(
            letter = 'C',
            tool = "Cewl",
            category = "Parameters & Fuzzing",
            description = "Custom wordlist generator spidering a target website to extract custom company keywords",
            hindiDesc = "Target site ke text content ko spider karke customized wordlist generate karta hai",
            commandTemplate = "cewl \"{url}\" -d 2 -m 5 --with-numbers -w {domain}_wordlist.txt",
            tags = listOf("wordlist", "spider", "fuzzing", "keywords")
        ),
        BugHuntCommand(
            letter = 'C',
            tool = "Cookies Exporter (tbrowser)",
            category = "Browser Automation",
            description = "Export authenticated browser session cookies into Netscape format for curl/sqlmap/wfuzz tools",
            hindiDesc = "Browser session ke cookies ko Netscape format (cookies.txt) me export karta hai",
            commandTemplate = "tbrowser cookies \"{url}\"",
            isTbrowserNative = true,
            tags = listOf("tbrowser", "cookies", "session", "auth")
        ),

        // === D ===
        BugHuntCommand(
            letter = 'D',
            tool = "Dnsx",
            category = "Subdomain Recon",
            description = "Fast multi-purpose DNS resolver supporting wildcards, PTR, CNAME, and multi-resolver queries",
            hindiDesc = "Hazaro subdomains ko high speed me verify, wildcard filter aur resolve karta hai",
            commandTemplate = "dnsx -l subdomains.txt -r 1.1.1.1,8.8.8.8,9.9.9.9 -resp -silent -o resolved_subs.txt",
            tags = listOf("dns", "resolver", "cname", "fast")
        ),
        BugHuntCommand(
            letter = 'D',
            tool = "Dig",
            category = "Subdomain Recon",
            description = "Inspect full DNS records (A, AAAA, MX, TXT, NS, SOA, SPF) for misconfigurations",
            hindiDesc = "Target ke sabhi DNS records (MX, TXT, SPF, NS) ki details check karta hai",
            commandTemplate = "dig {domain} ANY +noall +answer",
            tags = listOf("dns", "dig", "spf", "mx", "records")
        ),
        BugHuntCommand(
            letter = 'D',
            tool = "Dirsearch",
            category = "Endpoints & Crawling",
            description = "Advanced command-line directory brute force tool with status code filtering and recursive walk",
            hindiDesc = "Web server par hidden files aur directories (backup, admin, dev) scan karta hai",
            commandTemplate = "dirsearch -u \"{url}\" -e php,html,js,json,bak,zip,tar.gz,env -t 30 --format=simple",
            tags = listOf("directories", "bruteforce", "endpoints", "discovery")
        ),

        // === E ===
        BugHuntCommand(
            letter = 'E',
            tool = "Eyewitness / Gowitness",
            category = "Visual Recon",
            description = "Take automated screenshots of discovered web servers to visually triage live targets",
            hindiDesc = "Discovered subdomains ke web pages ka screenshot le kar visual overview banata hai",
            commandTemplate = "gowitness file -f alive_subdomains.txt --threads 4 --screenshot-path ./screenshots",
            tags = listOf("screenshot", "visual", "triage", "gowitness")
        ),
        BugHuntCommand(
            letter = 'E',
            tool = "Extract Links (tbrowser)",
            category = "Browser Automation",
            description = "Extract all dynamic hyperlink endpoints (href) directly from active rendered JavaScript DOM",
            hindiDesc = "Live page ke sabhi links aur API endpoints ko extract karta hai",
            commandTemplate = "tbrowser eval \"Array.from(document.querySelectorAll('a')).map(a => a.href).filter(Boolean).join('\\n')\"",
            isTbrowserNative = true,
            tags = listOf("tbrowser", "links", "endpoints", "javascript")
        ),
        BugHuntCommand(
            letter = 'E',
            tool = "Env Leak Auditor",
            category = "Endpoints & Crawling",
            description = "Check for inadvertent environment configuration leaks (.env, .git, config.json, Dockerfile)",
            hindiDesc = "Exposed environment files jaise .env, .git/config aur backup files check karta hai",
            commandTemplate = "curl -s -I \"{url}/.env\" \"{url}/.git/config\" \"{url}/config.json\" \"{url}/docker-compose.yml\"",
            tags = listOf("leak", "env", "git", "sensitive")
        ),

        // === F ===
        BugHuntCommand(
            letter = 'F',
            tool = "Ffuf",
            category = "Parameters & Fuzzing",
            description = "Fastest web fuzzer for directory, parameter, virtual host and header fuzzing in Go",
            hindiDesc = "Ultra fast fuzzer jo files, folders, parameters aur virtual hosts scan karta hai",
            commandTemplate = "ffuf -u \"{url}/FUZZ\" -w /usr/share/wordlists/dirb/common.txt -mc 200,301,302,403 -c -t 40 -sf -o ffuf_{domain}.json",
            tags = listOf("ffuf", "fuzzing", "fast", "directories")
        ),
        BugHuntCommand(
            letter = 'F',
            tool = "Findomain",
            category = "Subdomain Recon",
            description = "Cross-platform high performance subdomain enumerator with certificate & threat intelligence",
            hindiDesc = "High performance Rust-based subdomain search aur monitoring tool",
            commandTemplate = "findomain -t {domain} -u findomain_subs.txt --quiet",
            tags = listOf("findomain", "subdomain", "rust", "monitoring")
        ),
        BugHuntCommand(
            letter = 'F',
            tool = "Form Inspector (tbrowser)",
            category = "Browser Automation",
            description = "Dump all HTML forms, input types, names, target actions, and HTTP methods on the current page",
            hindiDesc = "Page ke sabhi form actions, method types aur input names ko JSON me nikalta hai",
            commandTemplate = "tbrowser eval \"JSON.stringify(Array.from(document.forms).map(f => ({action: f.action, method: f.method, inputs: Array.from(f.elements).map(e => e.name)})), null, 2)\"",
            isTbrowserNative = true,
            tags = listOf("tbrowser", "forms", "inputs", "audit")
        ),

        // === G ===
        BugHuntCommand(
            letter = 'G',
            tool = "GAU (GetAllUrls)",
            category = "Endpoints & Crawling",
            description = "Fetch known URLs from AlienVault OTX, Wayback Machine, and Common Crawl archives",
            hindiDesc = "Wayback Machine aur AlienVault se target ke purane aur hidden URLs fetch karta hai",
            commandTemplate = "gau {domain} --threads 10 --blacklist png,jpg,gif,svg,css,woff2 | anew urls.txt",
            tags = listOf("gau", "urls", "wayback", "archive")
        ),
        BugHuntCommand(
            letter = 'G',
            tool = "Git Exposure Check",
            category = "Endpoints & Crawling",
            description = "Check if `.git` folder or `.git/HEAD` is publicly exposed to prevent source code leaks",
            hindiDesc = "Server par .git repository exposed hai ya nahi check karta hai source code leaks ke liye",
            commandTemplate = "curl -s -i \"{url}/.git/HEAD\" | grep -E \"(refs/heads|ref:)\"",
            tags = listOf("git", "sourceleak", "exposure", "critical")
        ),
        BugHuntCommand(
            letter = 'G',
            tool = "Gobuster",
            category = "Endpoints & Crawling",
            description = "Directory, DNS, and VHost brute-forcing tool written in Go with high concurrency",
            hindiDesc = "Web directories aur DNS subdomains brute-force karne ka reliable Go tool",
            commandTemplate = "gobuster dir -u \"{url}\" -w /usr/share/wordlists/dirb/common.txt -t 30 -q -b 404",
            tags = listOf("gobuster", "dirb", "bruteforce", "endpoints")
        ),

        // === H ===
        BugHuntCommand(
            letter = 'H',
            tool = "HTTPx",
            category = "HTTP & Headers",
            description = "Fast and multi-purpose HTTP toolkit for probing alive web servers with status codes and titles",
            hindiDesc = "Subdomains me se kaun si website live hai, status code aur title kya hai filter karta hai",
            commandTemplate = "httpx -l subdomains.txt -title -tech-detect -status-code -content-length -follow-redirects -threads 40 -silent -o alive.txt",
            tags = listOf("httpx", "probing", "alive", "status", "titles")
        ),
        BugHuntCommand(
            letter = 'H',
            tool = "Hakrawler",
            category = "Endpoints & Crawling",
            description = "Simple, fast crawler for gathering endpoints, links, and JS assets from single domains",
            hindiDesc = "Target domain ko crawl karke naye endpoints aur assets discover karta hai",
            commandTemplate = "echo \"{url}\" | hakrawler -depth 2 -scope yolo -insecure | anew hakrawler_urls.txt",
            tags = listOf("crawler", "spider", "endpoints", "fast")
        ),
        BugHuntCommand(
            letter = 'H',
            tool = "Headless Web Scraper (tbrowser)",
            category = "Browser Automation",
            description = "Render modern client-side React/Vue/Angular single-page apps headlessly without opening UI",
            hindiDesc = "Bina app open kiye background headless browser me JS execute karke plain text extract kare",
            commandTemplate = "tbrowser headless open \"{url}\" && tbrowser headless text | head -n 40",
            isTbrowserNative = true,
            tags = listOf("tbrowser", "headless", "scraping", "spa")
        ),

        // === I ===
        BugHuntCommand(
            letter = 'I',
            tool = "Intercept Live Response (tbrowser)",
            category = "Browser Automation",
            description = "Burp-style live HTTP response interceptor to pause, edit in Termux nano/vi, and forward modified responses",
            hindiDesc = "Burp Suite ki tarah target domain ke live responses ko Termux me pause, modify aur send kare",
            commandTemplate = "tbrowser intercept on \"{domain}\" && tbrowser intercept list",
            isTbrowserNative = true,
            tags = listOf("tbrowser", "intercept", "burp", "proxy", "modify", "response")
        ),
        BugHuntCommand(
            letter = 'I',
            tool = "IP & ASN Whois",
            category = "Subdomain Recon",
            description = "Retrieve Autonomous System Number (ASN), network CIDR blocks, and owner registration info",
            hindiDesc = "Target IP ka ASN, network block CIDR aur hosting provider details nikalta hai",
            commandTemplate = "whois -h whois.radb.net -- \"-i origin \$(whois {domain} | grep -ioE 'AS[0-9]+' | head -1)\"",
            tags = listOf("whois", "asn", "network", "cidr")
        ),
        BugHuntCommand(
            letter = 'I',
            tool = "Input Extraction (tbrowser)",
            category = "Browser Automation",
            description = "List all interactive form input elements, placeholders, IDs, and attributes on current page",
            hindiDesc = "Page ke sabhi input elements, query parameters aur text areas inspect karta hai",
            commandTemplate = "tbrowser eval \"Array.from(document.querySelectorAll('input, textarea, select')).map(e => ({tag: e.tagName, name: e.name, id: e.id, type: e.type, placeholder: e.placeholder}))\"",
            isTbrowserNative = true,
            tags = listOf("tbrowser", "inputs", "forms", "params")
        ),
        BugHuntCommand(
            letter = 'I',
            tool = "Interlace",
            category = "Pipeline Utility",
            description = "Multi-threaded command orchestrator to easily multi-thread single-threaded security tools",
            hindiDesc = "Single threaded commands ko multiple threads me parallel execute karta hai",
            commandTemplate = "interlace -tL targets.txt -threads 10 -c \"curl -sI _target_ | head -n 1\"",
            tags = listOf("pipeline", "multithread", "orchestrator")
        ),

        // === J ===
        BugHuntCommand(
            letter = 'J',
            tool = "LinkFinder / JSFinder",
            category = "JS & Secrets",
            description = "Python script to discover hidden endpoints, URLs, and query parameters in JavaScript files",
            hindiDesc = "Compiled JavaScript files (.js) ke andar hidden endpoints aur paths dhundta hai",
            commandTemplate = "python linkfinder.py -i \"{url}/main.js\" -d -o cli",
            tags = listOf("javascript", "endpoints", "linkfinder", "secrets")
        ),
        BugHuntCommand(
            letter = 'J',
            tool = "JQ JSON Filter",
            category = "Pipeline Utility",
            description = "Command-line JSON processor to query, slice, and filter security scan outputs",
            hindiDesc = "API responses aur JSON logs ko parse, filter aur format karne ka tool",
            commandTemplate = "curl -s \"{url}/api/v1/health\" | jq .",
            tags = listOf("jq", "json", "parser", "pipeline")
        ),
        BugHuntCommand(
            letter = 'J',
            tool = "JavaScript Scripts Extractor (tbrowser)",
            category = "Browser Automation",
            description = "Extract all external script sources (<script src=...>) loaded in the active page DOM",
            hindiDesc = "Page me load hone wali sabhi third-party aur local JS files ki list extract karta hai",
            commandTemplate = "tbrowser eval \"Array.from(document.scripts).map(s => s.src).filter(Boolean).join('\\n')\"",
            isTbrowserNative = true,
            tags = listOf("tbrowser", "scripts", "javascript", "recon")
        ),

        // === K ===
        BugHuntCommand(
            letter = 'K',
            tool = "Katana",
            category = "Endpoints & Crawling",
            description = "Next-generation crawling framework with headless browser parsing and automatic form filling",
            hindiDesc = "Modern web crawler jo headless mode me endpoints aur paths spider karta hai",
            commandTemplate = "katana -u \"{url}\" -depth 3 -jc -kf all -c 10 -silent -o katana_endpoints.txt",
            tags = listOf("katana", "spider", "crawler", "modern")
        ),
        BugHuntCommand(
            letter = 'K',
            tool = "Kxss",
            category = "Parameters & Fuzzing",
            description = "Check whether special characters like <, >, \", ' are properly sanitized or reflected",
            hindiDesc = "URL parameters me characters <, >, quotes reflect ho rahe hain ya nahi check karta hai",
            commandTemplate = "echo \"{url}?id=audit\" | kxss",
            tags = listOf("kxss", "reflection", "parameters", "xss_check")
        ),

        // === L ===
        BugHuntCommand(
            letter = 'L',
            tool = "Link Extractor via cURL",
            category = "Endpoints & Crawling",
            description = "Extract all fully qualified HTTP and HTTPS links from target source using regex",
            hindiDesc = "Target HTML source se sabhi absolute web links nikalta hai",
            commandTemplate = "curl -sL \"{url}\" | grep -Eo \"(https?://[a-zA-Z0-9./?=_-]+)\" | sort -u",
            tags = listOf("links", "curl", "regex", "scraping")
        ),
        BugHuntCommand(
            letter = 'L',
            tool = "Live Recon Pipeline",
            category = "Pipeline Utility",
            description = "Complete 1-liner recon pipeline chaining Subfinder with HTTPx and title verification",
            hindiDesc = "Subfinder aur HTTPx ko chain karke live domains ka instant status nikalta hai",
            commandTemplate = "subfinder -d {domain} -silent | httpx -silent -status-code -title -mc 200,301,302",
            tags = listOf("pipeline", "subfinder", "httpx", "chain")
        ),

        // === M ===
        BugHuntCommand(
            letter = 'M',
            tool = "Massdns",
            category = "Subdomain Recon",
            description = "High-performance DNS stub resolver capable of resolving millions of records per second",
            hindiDesc = "Millions of DNS records ko ultra high speed me mass resolve karta hai",
            commandTemplate = "massdns -r resolvers.txt -t A -o S subdomains.txt -w massdns_out.txt",
            tags = listOf("massdns", "dns", "ultra-fast", "resolvers")
        ),
        BugHuntCommand(
            letter = 'M',
            tool = "Method Tampering Audit",
            category = "HTTP & Headers",
            description = "Test allowed HTTP verbs (OPTIONS, PUT, DELETE, PATCH, TRACE) on sensitive endpoints",
            hindiDesc = "Endpoint par allowed HTTP methods (PUT, DELETE, OPTIONS) audit karta hai",
            commandTemplate = "curl -i -X OPTIONS \"{url}/api\"",
            tags = listOf("methods", "options", "verb_tampering", "http")
        ),
        BugHuntCommand(
            letter = 'M',
            tool = "Mapcidr",
            category = "Subdomain Recon",
            description = "Small utility to aggregate, slice, and optimize CIDR network ranges into clean IP lists",
            hindiDesc = "IP addresses aur CIDR blocks ko clean list me format aur convert karta hai",
            commandTemplate = "echo \"192.168.1.0/24\" | mapcidr -silent",
            tags = listOf("cidr", "ip", "network", "range")
        ),

        // === N ===
        BugHuntCommand(
            letter = 'N',
            tool = "Naabu",
            category = "Port Recon",
            description = "Fast SYN/CONNECT port scanner written in Go designed for rapid port discovery",
            hindiDesc = "Target domain ke open ports ko fast speed me scan karta hai",
            commandTemplate = "naabu -host {domain} -p 80,443,8000,8080,8443,8888,9000 -nmap-cli \"nmap -sV\" -silent",
            tags = listOf("naabu", "port", "scanner", "fast")
        ),
        BugHuntCommand(
            letter = 'N',
            tool = "Nmap Web Recon",
            category = "Port Recon",
            description = "Perform service version detection and standard web server discovery on common ports",
            hindiDesc = "Common web ports par service versions aur software details identify karta hai",
            commandTemplate = "nmap -sV -sC -Pn -p 80,443,8080,8443 {domain}",
            tags = listOf("nmap", "ports", "service", "version")
        ),
        BugHuntCommand(
            letter = 'N',
            tool = "Nuclei Config Templates",
            category = "Configuration & Exposure",
            description = "Scan for known configuration exposures, leaked tokens, and misconfigurations",
            hindiDesc = "Misconfigurations, exposed dashboards aur information leaks scan karta hai",
            commandTemplate = "nuclei -u \"{url}\" -tags misconfig,exposure,tech,cve -severity low,medium,high,critical -stats -silent -o nuclei_report.txt",
            tags = listOf("nuclei", "misconfig", "exposure", "templates")
        ),
        BugHuntCommand(
            letter = 'N',
            tool = "Netcat Banner Grab",
            category = "Port Recon",
            description = "Connect to open ports and read greeting service banners to determine software versions",
            hindiDesc = "Target port se connect hokar service banner aur server header grab karta hai",
            commandTemplate = "nc -zv {domain} 80 443 8080",
            tags = listOf("netcat", "banner", "network", "connect")
        ),

        // === O ===
        BugHuntCommand(
            letter = 'O',
            tool = "Open Redirect Check",
            category = "HTTP & Headers",
            description = "Verify whether redirection parameters improperly route user traffic to external domains",
            hindiDesc = "Redirect parameters ko audit karke Location header check karta hai",
            commandTemplate = "curl -sIL \"{url}/redirect?url=https://example.com\" | grep -i \"location:\"",
            tags = listOf("redirect", "location", "header", "audit")
        ),
        BugHuntCommand(
            letter = 'O',
            tool = "OSINT AlienVault OTX",
            category = "Subdomain Recon",
            description = "Query AlienVault Open Threat Exchange for passive DNS records and associated hostnames",
            hindiDesc = "AlienVault threat intelligence database se passive subdomains fetch karta hai",
            commandTemplate = "curl -s \"https://otx.alienvault.com/api/v1/indicators/domain/{domain}/passive_dns\" | jq -r '.passive_dns[].hostname' | sort -u",
            tags = listOf("alienvault", "otx", "osint", "subdomain")
        ),

        // === P ===
        BugHuntCommand(
            letter = 'P',
            tool = "ParamSpider",
            category = "Parameters & Fuzzing",
            description = "Mine parameters from web archives for testing hidden vulnerabilities without sending requests",
            hindiDesc = "Web archives se URL parameters gather karta hai bina active server ko touch kiye",
            commandTemplate = "paramspider -d {domain} --exclude woff,css,js,png,jpg,svg",
            tags = listOf("paramspider", "parameters", "archives", "mining")
        ),
        BugHuntCommand(
            letter = 'P',
            tool = "PureDNS",
            category = "Subdomain Recon",
            description = "High-accuracy DNS resolver with wildcard subdomains detection and validation",
            hindiDesc = "Wildcard DNS entries ko automatically filter karke accurate subdomains nikalta hai",
            commandTemplate = "puredns resolve subdomains.txt -r resolvers.txt -w resolved.txt",
            tags = listOf("puredns", "dns", "wildcard", "resolver")
        ),
        BugHuntCommand(
            letter = 'P',
            tool = "Page Source Extraction (tbrowser)",
            category = "Browser Automation",
            description = "Dump full dynamic outerHTML source of client-rendered DOM into a local file",
            hindiDesc = "Client-side JavaScript se generate hua complete HTML source code extract kare",
            commandTemplate = "tbrowser source > {domain}_page.html",
            isTbrowserNative = true,
            tags = listOf("tbrowser", "source", "html", "scrape")
        ),

        // === Q ===
        BugHuntCommand(
            letter = 'Q',
            tool = "Qsreplace",
            category = "Parameters & Fuzzing",
            description = "Accept URLs from stdin, replace query parameter values with specified placeholder",
            hindiDesc = "URLs ke query values ko audit test value se replace karta hai",
            commandTemplate = "cat urls.txt | qsreplace \"audit_probe\" | head -n 30",
            tags = listOf("qsreplace", "parameters", "replace", "pipeline")
        ),
        BugHuntCommand(
            letter = 'Q',
            tool = "Quick CORS Audit",
            category = "HTTP & Headers",
            description = "Send arbitrary Origin header and verify if Access-Control-Allow-Origin reflects origin",
            hindiDesc = "CORS misconfiguration test karta hai arbitrary origin header bhej kar",
            commandTemplate = "curl -sI -H \"Origin: https://attacker.example.com\" \"{url}\" | grep -iE \"access-control-allow\"",
            tags = listOf("cors", "headers", "misconfig", "origin")
        ),

        // === R ===
        BugHuntCommand(
            letter = 'R',
            tool = "Robots.txt Inspector",
            category = "Endpoints & Crawling",
            description = "Fetch robots.txt to discover hidden admin areas, disallowed paths and developer comments",
            hindiDesc = "Site ka robots.txt check karke hidden directories aur paths nikalta hai",
            commandTemplate = "curl -sL \"{url}/robots.txt\"",
            tags = listOf("robots", "endpoints", "disallow", "recon")
        ),
        BugHuntCommand(
            letter = 'R',
            tool = "Rustscan",
            category = "Port Recon",
            description = "Extremely fast port scanner powered by Rust with automatic adaptive batching",
            hindiDesc = "Fastest Rust port scanner jo seconds me 65k ports scan kar sakta hai",
            commandTemplate = "rustscan -a {domain} --ulimit 5000 -r 1-65535 -- -sV -sC -Pn",
            tags = listOf("rustscan", "ports", "rust", "fast")
        ),
        BugHuntCommand(
            letter = 'R',
            tool = "Route & Sitemap Extractor",
            category = "Endpoints & Crawling",
            description = "Extract all public sitemap routes (<loc>) from sitemap.xml to build comprehensive URL list",
            hindiDesc = "Sitemap.xml se target website ke sabhi public URLs aur endpoints scrape karta hai",
            commandTemplate = "curl -sL \"{url}/sitemap.xml\" | grep -o '<loc>[^<]*' | sed 's/<loc>//' | sort -u",
            tags = listOf("sitemap", "routes", "endpoints", "xml")
        ),

        // === S ===
        BugHuntCommand(
            letter = 'S',
            tool = "Structure Tree (tbrowser structure)",
            category = "Browser Automation",
            description = "Extract and print the full website directory, file, script, asset, and route tree directly in Termux",
            hindiDesc = "Website ke sabhi files, scripts, images aur API endpoints ka complete tree structure Termux me print kare",
            commandTemplate = "tbrowser structure \"{url}\"",
            isTbrowserNative = true,
            tags = listOf("tbrowser", "structure", "tree", "sitemap", "assets", "files")
        ),
        BugHuntCommand(
            letter = 'S',
            tool = "Subfinder",
            category = "Subdomain Recon",
            description = "High-speed passive subdomain discovery tool leveraging over 40+ OSINT services",
            hindiDesc = "40 se zyada public sources se subdomains gather karne ka sabse popular tool",
            commandTemplate = "subfinder -d {domain} -silent -all -recursive -o subfinder_subs.txt",
            tags = listOf("subfinder", "subdomain", "passive", "osint")
        ),
        BugHuntCommand(
            letter = 'S',
            tool = "SSLScan",
            category = "HTTP & Headers",
            description = "Test SSL/TLS cipher suites, weak TLS 1.0/1.1 protocols, heartbleed, and certificate validity",
            hindiDesc = "SSL/TLS protocols, weak ciphers aur certificate validity ko audit karta hai",
            commandTemplate = "sslscan --no-failed {domain}",
            tags = listOf("ssl", "tls", "ciphers", "crypto")
        ),
        BugHuntCommand(
            letter = 'S',
            tool = "SecretFinder",
            category = "JS & Secrets",
            description = "Python tool to discover sensitive keys (AWS, Google, Stripe, tokens) in JavaScript files",
            hindiDesc = "JavaScript bundles me hardcoded API keys aur access tokens detect karta hai",
            commandTemplate = "python SecretFinder.py -i \"{url}/bundle.js\" -o cli",
            tags = listOf("secrets", "apikeys", "tokens", "javascript")
        ),
        BugHuntCommand(
            letter = 'S',
            tool = "Screenshot Capture (tbrowser)",
            category = "Browser Automation",
            description = "Capture full viewport screenshot of the current web page directly into Termux storage",
            hindiDesc = "Active webpage ka high-resolution screenshot Termux storage me save karta hai",
            commandTemplate = "tbrowser screenshot {domain}_snap.png",
            isTbrowserNative = true,
            tags = listOf("tbrowser", "screenshot", "visual", "proof")
        ),
        BugHuntCommand(
            letter = 'S',
            tool = "Shuffledns",
            category = "Subdomain Recon",
            description = "MassDNS wrapper for active subdomain brute-force with wildcard filtering",
            hindiDesc = "MassDNS par based active subdomain brute force aur wildcard filtration tool",
            commandTemplate = "shuffledns -d {domain} -list subdomains.txt -r resolvers.txt -o active_subs.txt",
            tags = listOf("shuffledns", "bruteforce", "dns", "massdns")
        ),

        // === T ===
        BugHuntCommand(
            letter = 'T',
            tool = "Testssl.sh",
            category = "HTTP & Headers",
            description = "Command-line tool which checks a server's service on any port for the support of TLS/SSL ciphers",
            hindiDesc = "Comprehensive TLS/SSL configuration audit script for Linux",
            commandTemplate = "testssl.sh --fast --quiet --color 0 \"{url}\"",
            tags = listOf("testssl", "tls", "security", "certificates")
        ),
        BugHuntCommand(
            letter = 'T',
            tool = "Tech Profiler (WhatWeb)",
            category = "Configuration & Exposure",
            description = "Identify technologies including CMS, blogging platforms, JavaScript libraries, web servers",
            hindiDesc = "Website par use ho rahi technologies, CMS (WordPress/Drupal) aur versions detect karta hai",
            commandTemplate = "whatweb -a 3 -v \"{url}\"",
            tags = listOf("whatweb", "tech", "cms", "fingerprint")
        ),
        BugHuntCommand(
            letter = 'T',
            tool = "Tbrowser Full Audit Dump",
            category = "Browser Automation",
            description = "All-in-one command: export page HTML, plain text, cookies, and screenshot in single pipeline",
            hindiDesc = "Ek hi command me page source, text, cookies aur screenshot dump karta hai",
            commandTemplate = "tbrowser source > {domain}.html && tbrowser text > {domain}.txt && tbrowser cookies \"{url}\" && tbrowser screenshot {domain}.png",
            isTbrowserNative = true,
            tags = listOf("tbrowser", "dump", "audit", "all-in-one")
        ),

        // === U ===
        BugHuntCommand(
            letter = 'U',
            tool = "URO (URL Deduplicator)",
            category = "Pipeline Utility",
            description = "Strip away junk URLs and duplicate endpoints that share the same query parameter schema",
            hindiDesc = "Recon URLs me se junk extensions aur duplicate query structures ko remove karta hai",
            commandTemplate = "cat urls.txt | uro -o clean_urls.txt",
            tags = listOf("uro", "dedup", "clean", "urls")
        ),
        BugHuntCommand(
            letter = 'U',
            tool = "Unfurl",
            category = "Pipeline Utility",
            description = "CLI tool to pull out bits of URLs: domains, paths, query parameter keys and values",
            hindiDesc = "URLs ki list se domains, paths ya parameter keys ko alag karne ka tool",
            commandTemplate = "cat urls.txt | unfurl -u keys | sort -u",
            tags = listOf("unfurl", "keys", "paths", "parser")
        ),

        // === V ===
        BugHuntCommand(
            letter = 'V',
            tool = "Virtual Host Fuzzing",
            category = "Configuration & Exposure",
            description = "Fuzz Host header to discover hidden intranet virtual hosts routed on the same IP",
            hindiDesc = "Host header change karke server par hosted hidden virtual domains dhundta hai",
            commandTemplate = "ffuf -u \"{url}\" -H \"Host: FUZZ.{domain}\" -w subdomains.txt -fs 1234 -c",
            tags = listOf("vhost", "headers", "virtualhost", "ffuf")
        ),
        BugHuntCommand(
            letter = 'V',
            tool = "Version Probe (Nmap)",
            category = "Port Recon",
            description = "Deep version scan with aggressive service scripts on target web application ports",
            hindiDesc = "Aggressive script scanning se server daemon versions aur banners probe karta hai",
            commandTemplate = "nmap -sV -sC -p 80,443 -T4 {domain}",
            tags = listOf("nmap", "version", "scripts", "services")
        ),

        // === W ===
        BugHuntCommand(
            letter = 'W',
            tool = "Website Structure Tree (tbrowser)",
            category = "Browser Automation",
            description = "Dump full hierarchical file, asset, stylesheet, and API tree of any website to terminal",
            hindiDesc = "Kisi bhi website ka complete directory file structure tree Termux terminal me print kare",
            commandTemplate = "tbrowser structure \"{url}\"",
            isTbrowserNative = true,
            tags = listOf("tbrowser", "structure", "tree", "assets", "files", "sitemap")
        ),
        BugHuntCommand(
            letter = 'W',
            tool = "Waybackurls",
            category = "Endpoints & Crawling",
            description = "Fetch URLs that the Wayback Machine has collected for a domain over the years",
            hindiDesc = "Archive.org ke historic crawl se target ke purane URLs aur endpoints fetch karta hai",
            commandTemplate = "echo \"{domain}\" | waybackurls | sort -u | grep -vE \"\\.(png|jpg|gif|css|svg|woff)\" > wayback_endpoints.txt",
            tags = listOf("wayback", "archive", "endpoints", "historical")
        ),
        BugHuntCommand(
            letter = 'W',
            tool = "Wappalyzer CLI",
            category = "Configuration & Exposure",
            description = "Command-line tech stack detector revealing underlying libraries, analytics and CDNs",
            hindiDesc = "CLI se target ke underlying frameworks, libraries aur server versions inspect karta hai",
            commandTemplate = "wappalyzer \"{url}\"",
            tags = listOf("wappalyzer", "tech", "libraries", "fingerprint")
        ),
        BugHuntCommand(
            letter = 'W',
            tool = "Wfuzz",
            category = "Parameters & Fuzzing",
            description = "Flexible web application fuzzer for testing directories, parameters, and HTTP headers",
            hindiDesc = "Flexible fuzzer jo status codes, word count aur regex par filter karta hai",
            commandTemplate = "wfuzz -c -z file,/usr/share/wordlists/dirb/common.txt --hc 404,400 -t 30 \"{url}/FUZZ\"",
            tags = listOf("wfuzz", "fuzzer", "parameters", "directories")
        ),

        // === X ===
        BugHuntCommand(
            letter = 'X',
            tool = "X8 Hidden Parameters",
            category = "Parameters & Fuzzing",
            description = "Hidden HTTP parameter discovery tool written in Rust with advanced heuristics",
            hindiDesc = "Rust me likha high performance hidden parameter discovery tool",
            commandTemplate = "x8 -u \"{url}\" -w /usr/share/wordlists/params.txt -m GET -c 30 -v",
            tags = listOf("x8", "parameters", "rust", "hidden")
        ),
        BugHuntCommand(
            letter = 'X',
            tool = "X-Frame-Options Audit",
            category = "HTTP & Headers",
            description = "Verify if target implements X-Frame-Options or CSP frame-ancestors to prevent Clickjacking",
            hindiDesc = "Clickjacking attacks ko rokne wale X-Frame-Options headers ko verify karta hai",
            commandTemplate = "curl -sI \"{url}\" | grep -iE \"(x-frame-options|frame-ancestors)\"",
            tags = listOf("x-frame-options", "clickjacking", "headers", "csp")
        ),
        BugHuntCommand(
            letter = 'X',
            tool = "XML / SOAP Endpoint Probe",
            category = "Endpoints & Crawling",
            description = "Check for active XML, SOAP or WSDL endpoints often vulnerable to parsing issues",
            hindiDesc = "Server par active XML, SOAP services aur WSDL endpoints check karta hai",
            commandTemplate = "curl -sI \"{url}/?wsdl\" \"{url}/ws\" \"{url}/soap\"",
            tags = listOf("xml", "soap", "wsdl", "api")
        ),

        // === Y ===
        BugHuntCommand(
            letter = 'Y',
            tool = "YASUO Console Finder",
            category = "Configuration & Exposure",
            description = "Discover exposed vulnerable third-party web management interfaces (Tomcat, WebLogic, Jenkins)",
            hindiDesc = "Exposed admin consoles jaise Tomcat, Jenkins aur management ports dhundta hai",
            commandTemplate = "ruby yasuo.rb -r {domain} -p 8080,8443,9000",
            tags = listOf("yasuo", "consoles", "admin", "management")
        ),
        BugHuntCommand(
            letter = 'Y',
            tool = "YAML & OpenAPI Spec Check",
            category = "Endpoints & Crawling",
            description = "Probe for exposed Swagger/OpenAPI documentation files revealing entire API structures",
            hindiDesc = "Exposed Swagger UI aur OpenAPI schema files (swagger.json, openapi.yaml) check karta hai",
            commandTemplate = "curl -sI \"{url}/swagger.json\" \"{url}/api-docs\" \"{url}/openapi.yaml\" \"{url}/docs\"",
            tags = listOf("swagger", "openapi", "yaml", "api_docs")
        ),

        // === Z ===
        BugHuntCommand(
            letter = 'Z',
            tool = "Zmap Network Scanner",
            category = "Port Recon",
            description = "Internet-scale network scanner designed to scan entire subnets on specific ports",
            hindiDesc = "Subnet range par specific ports (443, 80) ko high speed me audit karta hai",
            commandTemplate = "zmap -p 443 {domain} -o live_ips.txt",
            tags = listOf("zmap", "network", "scanner", "subnet")
        ),
        BugHuntCommand(
            letter = 'Z',
            tool = "Zap-CLI Baseline Audit",
            category = "Configuration & Exposure",
            description = "OWASP ZAP CLI to run passive baseline security checks and spidering on web targets",
            hindiDesc = "OWASP ZAP se target website ka passive security baseline scan aur spider run karta hai",
            commandTemplate = "zap-cli quick-scan -s xss,sqli --spider \"{url}\"",
            tags = listOf("zap", "owasp", "baseline", "scanner")
        ),
        BugHuntCommand(
            letter = 'Z',
            tool = "ZIP Full Website Source (tbrowser)",
            category = "Browser Automation",
            description = "Download full rendered HTML, JS, CSS, images, HTTP headers, and directory tree as a .zip archive",
            hindiDesc = "Kisi bhi website ya domain ka poora source code aur assets ek structured .zip file me download karta hai",
            commandTemplate = "tbrowser zip \"{url}\" \"{domain}_source.zip\"",
            isTbrowserNative = true,
            tags = listOf("tbrowser", "zip", "mirror", "source", "download")
        ),
        BugHuntCommand(
            letter = 'A',
            tool = "Audit Security Headers & TLS (tbrowser)",
            category = "HTTP & Headers",
            description = "Run built-in passive security audit: HTTP headers grade (A+-F), TLS cert, DNS IPs & tech stack",
            hindiDesc = "Target site ka instant passive security audit (Headers grade, SSL cert, DNS aur tech stack) chalata hai",
            commandTemplate = "tbrowser audit \"{url}\"",
            isTbrowserNative = true,
            tags = listOf("tbrowser", "audit", "headers", "tls", "security")
        ),
        BugHuntCommand(
            letter = 'C',
            tool = "CDNCheck Fingerprinter",
            category = "Subdomain Recon",
            description = "Detect whether target IP/domain sits behind Cloudflare, Akamai, CloudFront or other CDNs/WAFs",
            hindiDesc = "Check karta hai ki domain ke peeche kaunsa CDN ya WAF (Cloudflare, Akamai, CloudFront) laga hai",
            commandTemplate = "echo \"{domain}\" | cdncheck -resp -cdn -waf",
            tags = listOf("cdn", "waf", "recon", "projectdiscovery")
        ),
        BugHuntCommand(
            letter = 'D',
            tool = "DNSx Record Resolver",
            category = "Subdomain Recon",
            description = "High-speed multi-purpose DNS toolkit to resolve A, AAAA, CNAME, MX, TXT and SPF/DMARC records",
            hindiDesc = "Domain ke sabhi DNS records (A, CNAME, MX, TXT, SPF) high speed me inspect karta hai",
            commandTemplate = "echo \"{domain}\" | dnsx -a -aaaa -cname -mx -txt -resp",
            tags = listOf("dns", "dnsx", "records", "recon")
        ),
        BugHuntCommand(
            letter = 'E',
            tool = "Endpoints, Forms & JS Recon (tbrowser)",
            category = "JS & Secrets",
            description = "Extract all bundled scripts, source maps, forms, hidden fields, and API paths from live rendered DOM",
            hindiDesc = "Live webpage se sabhi JS files, forms, source maps aur API paths turant nikalta hai",
            commandTemplate = "tbrowser endpoints \"{url}\"",
            isTbrowserNative = true,
            tags = listOf("tbrowser", "endpoints", "js", "forms", "sourcemap")
        ),
        BugHuntCommand(
            letter = 'G',
            tool = "GoSpider Deep Link Crawler",
            category = "Endpoints & Crawling",
            description = "Fast web spider that crawls pages, sitemap.xml, robots.txt and JS files to map application routes",
            hindiDesc = "Target site ke pages, sitemap.xml, robots.txt aur JS links ko fast crawl karke map banata hai",
            commandTemplate = "gospider -s \"{url}\" -c 10 -d 2 --sitemap --robots -o gospider_out",
            tags = listOf("gospider", "crawler", "sitemap", "endpoints")
        ),
        BugHuntCommand(
            letter = 'H',
            tool = "HTTP Security Headers Grade (tbrowser)",
            category = "HTTP & Headers",
            description = "Inspect all HTTP response headers and grade HSTS, CSP, X-Frame-Options, CORS and server leaks",
            hindiDesc = "Website ke sabhi HTTP headers aur missing security headers (HSTS, CSP, CORS) check karta hai",
            commandTemplate = "tbrowser headers \"{url}\"",
            isTbrowserNative = true,
            tags = listOf("tbrowser", "headers", "hsts", "csp", "cors")
        ),
        BugHuntCommand(
            letter = 'J',
            tool = "JWT & Storage Inspector (tbrowser)",
            category = "Browser Automation",
            description = "Dump localStorage, sessionStorage & cookies and auto-decode any JWT headers, payloads & expiry",
            hindiDesc = "Active page ke localStorage, sessionStorage aur JWT tokens ko auto-decode karke dikhata hai",
            commandTemplate = "tbrowser jwt \"{url}\"",
            isTbrowserNative = true,
            tags = listOf("tbrowser", "jwt", "storage", "token", "decode")
        ),
        BugHuntCommand(
            letter = 'M',
            tool = "Mirror Website Offline (wget)",
            category = "Endpoints & Crawling",
            description = "Mirror publicly accessible frontend HTML/CSS/JS assets locally with converted offline links",
            hindiDesc = "Termux me wget ke through website ke frontend code aur assets ko local folder me mirror karta hai",
            commandTemplate = "wget --mirror --convert-links --adjust-extension --page-requisites --no-parent \"{url}\"",
            tags = listOf("wget", "mirror", "offline", "source")
        ),
        BugHuntCommand(
            letter = 'S',
            tool = "SSL / TLS Certificate Inspector (tbrowser)",
            category = "Configuration & Exposure",
            description = "Inspect live TLS version, cipher suite, certificate issuer, SANs and expiry countdown",
            hindiDesc = "Target website ka SSL/TLS protocol, cipher, issuer, SAN domains aur expiry days inspect karta hai",
            commandTemplate = "tbrowser ssl \"{url}\"",
            isTbrowserNative = true,
            tags = listOf("tbrowser", "ssl", "tls", "certificate", "sans")
        ),
        BugHuntCommand(
            letter = 'S',
            tool = "SourceMapper JS Unpacker",
            category = "JS & Secrets",
            description = "Reconstruct readable frontend source tree locally from publicly exposed JavaScript .js.map files",
            hindiDesc = "Exposed JavaScript .js.map files se readable frontend code tree local directory me reconstruct karta hai",
            commandTemplate = "sourcemapper -output ./unpacked_src -url \"{url}/main.js.map\"",
            tags = listOf("sourcemap", "javascript", "source", "audit")
        ),
        BugHuntCommand(
            letter = 'S',
            tool = "SSLyze TLS Configuration Audit",
            category = "Configuration & Exposure",
            description = "Analyze TLS/SSL cipher suites, protocol support, HSTS, OCSP stapling and certificate chain health",
            hindiDesc = "Server ke SSL/TLS ciphers, weak protocols aur certificate configuration ko deep audit karta hai",
            commandTemplate = "sslyze --regular {domain}:443",
            tags = listOf("sslyze", "ssl", "tls", "cipher", "audit")
        ),
        BugHuntCommand(
            letter = 'T',
            tool = "Tech Stack Fingerprinter (tbrowser)",
            category = "Configuration & Exposure",
            description = "Fingerprint detected frontend frameworks, CMS, CDN and web server technologies on target URL",
            hindiDesc = "Target website par use hone wale frameworks (React, Next.js, WordPress, Cloudflare) detect karta hai",
            commandTemplate = "tbrowser tech \"{url}\"",
            isTbrowserNative = true,
            tags = listOf("tbrowser", "tech", "fingerprint", "stack")
        ),
        BugHuntCommand(
            letter = 'T',
            tool = "TLSx SAN & Cert Enumerator",
            category = "Subdomain Recon",
            description = "Extract Subject Alternative Names (SANs), CNs and TLS fingerprints across target hosts",
            hindiDesc = "TLS certificates se SAN domains, CNs aur TLS metadata fast extract karta hai",
            commandTemplate = "echo \"{domain}\" | tlsx -san -cn -tls-version -cipher -silent",
            tags = listOf("tlsx", "tls", "san", "certificates", "recon")
        ),
        BugHuntCommand(
            letter = 'T',
            tool = "TestSSL.sh Full Crypto Audit",
            category = "Configuration & Exposure",
            description = "Comprehensive command-line TLS/SSL cipher, protocol and security header compliance checker",
            hindiDesc = "Server ke HTTPS/TLS protocols, ciphers aur security best-practices ka full audit karta hai",
            commandTemplate = "testssl.sh --fast --sneaky \"{url}\"",
            tags = listOf("testssl", "tls", "ssl", "crypto", "audit")
        ),
        BugHuntCommand(
            letter = 'T',
            tool = "TruffleHog Local Source Audit",
            category = "JS & Secrets",
            description = "Scan downloaded website source directory (from tbrowser zip) for accidentally exposed API keys/tokens",
            hindiDesc = "Download kiye gaye website source folder me accidental hardcoded keys/secrets audit karta hai",
            commandTemplate = "trufflehog filesystem ./unzipped_site --only-verified",
            tags = listOf("trufflehog", "secrets", "audit", "source")
        )
    )

    val categories: List<String> = listOf(
        "All",
        "Subdomain Recon",
        "Endpoints & Crawling",
        "Parameters & Fuzzing",
        "HTTP & Headers",
        "Port Recon",
        "Browser Automation",
        "JS & Secrets",
        "Configuration & Exposure",
        "Pipeline Utility"
    )

    fun getAlphabetLetters(): List<Char> {
        return ('A'..'Z').toList()
    }

    fun filterCommands(
        query: String,
        selectedCategory: String,
        selectedLetter: Char?
    ): List<BugHuntCommand> {
        val q = query.trim().lowercase()
        return commands.filter { cmd ->
            val matchesLetter = (selectedLetter == null || cmd.letter == selectedLetter)
            val matchesCategory = (selectedCategory == "All" || cmd.category == selectedCategory)
            val matchesQuery = q.isEmpty() ||
                cmd.tool.lowercase().contains(q) ||
                cmd.description.lowercase().contains(q) ||
                cmd.hindiDesc.lowercase().contains(q) ||
                cmd.commandTemplate.lowercase().contains(q) ||
                cmd.category.lowercase().contains(q) ||
                cmd.tags.any { it.lowercase().contains(q) }

            matchesLetter && matchesCategory && matchesQuery
        }
    }
}
