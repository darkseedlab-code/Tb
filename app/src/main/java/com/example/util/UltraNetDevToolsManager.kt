package com.example.util

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.net.URI
import java.net.URLDecoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Base64
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import kotlin.math.ln

/**
 * Pure-JVM Network Diagnostics, HTTP/TLS/Policy Auditors, Cryptography, Encoding,
 * JSON/Regex/Text/Time/CIDR/Cron/Chmod/MIME/Entropy/Watch-URL Developer Toolkit (v5.0).
 */
object UltraNetDevToolsManager {

    private val client = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val secureRandom = SecureRandom()
    private val urlWatchHashes = ConcurrentHashMap<String, Pair<String, Long>>()

    // =========================================================================
    // 1. NETWORK, HTTP, TCP, DNS, TLS, WELL-KNOWN, CSP, COOKIE & CACHE TOOLS
    // =========================================================================

    fun httpHead(rawUrl: String): String {
        val url = ProToolsManager.normalizeUrl(rawUrl)
        val t0 = System.currentTimeMillis()
        val req = Request.Builder().url(url).head().header("User-Agent", WebViewConfigHelper.FALLBACK_MOBILE_UA).build()
        return client.newCall(req).execute().use { r ->
            buildString {
                appendLine("⚡ HTTP HEAD $url")
                appendLine("  Status  : ${r.code} ${r.message} (${System.currentTimeMillis() - t0}ms)")
                appendLine("  Protocol: ${r.protocol}")
                for (i in 0 until r.headers.size) {
                    appendLine("  ${r.headers.name(i)}: ${r.headers.value(i)}")
                }
            }
        }
    }

    fun httpOptions(rawUrl: String): String {
        val url = ProToolsManager.normalizeUrl(rawUrl)
        val req = Request.Builder().url(url).method("OPTIONS", null).header("User-Agent", WebViewConfigHelper.FALLBACK_MOBILE_UA).build()
        return client.newCall(req).execute().use { r ->
            buildString {
                appendLine("⚡ HTTP OPTIONS $url -> HTTP ${r.code}")
                appendLine("  Allow                     : ${r.header("Allow") ?: "(not advertised)"}")
                appendLine("  Access-Control-Allow-Origin : ${r.header("Access-Control-Allow-Origin") ?: "-"}")
                appendLine("  Access-Control-Allow-Methods: ${r.header("Access-Control-Allow-Methods") ?: "-"}")
                appendLine("  Access-Control-Allow-Headers: ${r.header("Access-Control-Allow-Headers") ?: "-"}")
            }
        }
    }

    fun corsCheck(rawUrl: String, testOrigin: String = "https://example.org"): String {
        val url = ProToolsManager.normalizeUrl(rawUrl)
        val req = Request.Builder()
            .url(url)
            .header("Origin", testOrigin)
            .header("User-Agent", WebViewConfigHelper.FALLBACK_MOBILE_UA)
            .build()
        return client.newCall(req).execute().use { r ->
            val acao = r.header("Access-Control-Allow-Origin") ?: "(none)"
            val acac = r.header("Access-Control-Allow-Credentials") ?: "(none)"
            val acam = r.header("Access-Control-Allow-Methods") ?: "(none)"
            val vary = r.header("Vary") ?: "(none)"
            val warning = when {
                acao == testOrigin && acac.equals("true", true) -> "WARN: Reflects arbitrary Origin with Credentials=true"
                acao == "*" && acac.equals("true", true) -> "WARN: Wildcard ACAO with Credentials=true"
                acao == "*" -> "INFO: Public wildcard CORS (*)"
                acao == "(none)" -> "PASS: No permissive CORS headers returned for test origin"
                else -> "INFO: Restricted CORS origin ($acao)"
            }
            buildString {
                appendLine("🛡️ CORS Policy Check — $url")
                appendLine("  Test Origin : $testOrigin")
                appendLine("  HTTP Status : ${r.code}")
                appendLine("  ACAO        : $acao")
                appendLine("  Credentials : $acac")
                appendLine("  Methods     : $acam")
                appendLine("  Vary        : $vary")
                appendLine("  Assessment  : $warning")
            }
        }
    }

    fun httpSimple(method: String, rawUrl: String, body: String? = null, full: Boolean = false): String {
        val url = ProToolsManager.normalizeUrl(rawUrl)
        val m = method.uppercase()
        val t0 = System.currentTimeMillis()
        val builder = Request.Builder().url(url).header("User-Agent", WebViewConfigHelper.FALLBACK_MOBILE_UA)
        if (m == "POST" || m == "PUT" || m == "PATCH") {
            val contentType = if ((body ?: "").trimStart().startsWith("{") || (body ?: "").trimStart().startsWith("[")) {
                "application/json; charset=utf-8"
            } else {
                "text/plain; charset=utf-8"
            }
            builder.method(m, (body ?: "").toRequestBody(contentType.toMediaType()))
        } else {
            builder.method(m, null)
        }
        return client.newCall(builder.build()).execute().use { r ->
            val txt = r.body?.string().orEmpty()
            buildString {
                appendLine("⚡ $m $url -> HTTP ${r.code} (${System.currentTimeMillis() - t0}ms, ${txt.length} chars)")
                appendLine("  Content-Type: ${r.header("Content-Type") ?: "-"}")
                appendLine("--------------------------------------------------")
                appendLine(if (full) txt else txt.take(12000))
            }
        }
    }

    fun checkTcpPort(rawHost: String, port: Int, timeoutMs: Int = 2000): Pair<Boolean, Long> {
        val host = ProToolsManager.extractHost(rawHost)
        val t0 = System.currentTimeMillis()
        return try {
            Socket().use { s ->
                s.connect(InetSocketAddress(host, port), timeoutMs.coerceIn(200, 8000))
            }
            true to (System.currentTimeMillis() - t0)
        } catch (_: Exception) {
            false to (System.currentTimeMillis() - t0)
        }
    }

    fun scanCommonPorts(rawHost: String): String {
        val host = ProToolsManager.extractHost(rawHost)
        val common = listOf(80 to "HTTP", 443 to "HTTPS", 8080 to "HTTP-Alt", 8443 to "HTTPS-Alt", 3000 to "Dev-3000", 5000 to "Dev-5000", 8000 to "Dev-8000", 22 to "SSH", 21 to "FTP", 53 to "DNS")
        return buildString {
            appendLine("🔌 Common TCP Port Connectivity Check — $host")
            for ((p, label) in common) {
                val (open, ms) = checkTcpPort(host, p, 900)
                val status = if (open) "OPEN   (${ms}ms)" else "CLOSED/FILTERED"
                appendLine("  %-5d %-10s : %s".format(Locale.US, p, label, status))
            }
        }
    }

    fun dnsAll(rawHost: String): String {
        val host = ProToolsManager.extractHost(rawHost)
        val addrs = InetAddress.getAllByName(host)
        val v4 = addrs.filterIsInstance<Inet4Address>().mapNotNull { it.hostAddress }.distinct()
        val v6 = addrs.filterIsInstance<Inet6Address>().mapNotNull { it.hostAddress }.distinct()
        val canonical = addrs.firstOrNull()?.canonicalHostName ?: host
        return buildString {
            appendLine("🌐 Full DNS Resolution — $host")
            appendLine("  Canonical : $canonical")
            appendLine("  IPv4 (${v4.size}) : ${v4.joinToString(", ").ifBlank { "(none)" }}")
            appendLine("  IPv6 (${v6.size}) : ${v6.joinToString(", ").ifBlank { "(none)" }}")
        }
    }

    fun reverseDns(ip: String): String {
        val addr = InetAddress.getByName(ip.trim())
        return "🔁 Reverse PTR ($ip) -> ${addr.canonicalHostName}"
    }

    fun localNetworkInfo(): String {
        val lines = mutableListOf<String>()
        lines.add("📡 Device Network Interfaces:")
        try {
            val ifaces = NetworkInterface.getNetworkInterfaces()
            while (ifaces.hasMoreElements()) {
                val iface = ifaces.nextElement()
                if (!iface.isUp) continue
                val addrs = iface.inetAddresses.toList().mapNotNull { it.hostAddress }
                if (addrs.isNotEmpty()) {
                    lines.add("  • ${iface.name} (loopback=${iface.isLoopback}): ${addrs.joinToString(", ")}")
                }
            }
        } catch (e: Exception) {
            lines.add("  Error: ${e.message}")
        }
        return lines.joinToString("\n")
    }

    fun tlsCiphers(rawHost: String, port: Int = 443): String {
        val host = ProToolsManager.extractHost(rawHost)
        val factory = SSLSocketFactory.getDefault() as SSLSocketFactory
        val socket = factory.createSocket() as SSLSocket
        return socket.use { s ->
            s.connect(InetSocketAddress(host, port), 5000)
            s.soTimeout = 5000
            s.startHandshake()
            val sess = s.session
            val certs = sess.peerCertificates.filterIsInstance<X509Certificate>()
            val leaf = certs.firstOrNull()
            val fp = leaf?.let { sha256Hex(it.encoded) } ?: "-"
            buildString {
                appendLine("🔒 TLS Handshake & Certificate Details — $host:$port")
                appendLine("  Protocol    : ${sess.protocol}")
                appendLine("  Cipher Suite: ${sess.cipherSuite}")
                appendLine("  Chain Depth : ${certs.size}")
                if (leaf != null) {
                    appendLine("  Subject     : ${leaf.subjectX500Principal.name}")
                    appendLine("  Issuer      : ${leaf.issuerX500Principal.name}")
                    appendLine("  Valid From  : ${leaf.notBefore}")
                    appendLine("  Valid Until : ${leaf.notAfter}")
                    appendLine("  SHA-256 FP  : $fp")
                }
            }
        }
    }

    fun parseSitemap(rawUrl: String, full: Boolean = false): String {
        val norm = ProToolsManager.normalizeUrl(rawUrl)
        val u = URI(norm)
        val sitemapUrl = if (norm.endsWith(".xml", true)) norm else "${u.scheme}://${u.authority}/sitemap.xml"
        val req = Request.Builder().url(sitemapUrl).header("User-Agent", WebViewConfigHelper.FALLBACK_MOBILE_UA).build()
        return client.newCall(req).execute().use { r ->
            val xml = r.body?.string().orEmpty()
            val locs = Regex("<loc>\\s*([^<]+)\\s*</loc>", RegexOption.IGNORE_CASE)
                .findAll(xml).map { it.groupValues[1].trim() }.distinct().toList()
            val itemsToPrint = if (full) locs else locs.take(150)
            buildString {
                appendLine("🗺️ Sitemap Parser — $sitemapUrl (HTTP ${r.code})")
                appendLine("  URLs Found: ${locs.size}")
                itemsToPrint.forEachIndexed { i, loc -> appendLine("  [${i + 1}] $loc") }
                if (!full && locs.size > 150) appendLine("  ... (+${locs.size - 150} more; pass --log for all)")
            }
        }
    }

    fun checkRobotsRule(rawUrl: String, testPath: String): String {
        val norm = ProToolsManager.normalizeUrl(rawUrl)
        val u = URI(norm)
        val robotsUrl = "${u.scheme}://${u.authority}/robots.txt"
        val path = if (testPath.startsWith("/")) testPath else "/$testPath"
        val req = Request.Builder().url(robotsUrl).header("User-Agent", WebViewConfigHelper.FALLBACK_MOBILE_UA).build()
        return client.newCall(req).execute().use { r ->
            if (!r.isSuccessful) return "🤖 robots.txt not found at $robotsUrl (HTTP ${r.code}) -> Path '$path' is ALLOWED by default."
            val text = r.body?.string().orEmpty()
            var inWildcard = false
            val disallows = mutableListOf<String>()
            val allows = mutableListOf<String>()
            text.lines().forEach { rawLine ->
                val line = rawLine.substringBefore("#").trim()
                if (line.startsWith("User-agent:", true)) {
                    val ua = line.substringAfter(":").trim()
                    inWildcard = ua == "*"
                } else if (inWildcard && line.startsWith("Disallow:", true)) {
                    val rule = line.substringAfter(":").trim()
                    if (rule.isNotEmpty()) disallows.add(rule)
                } else if (inWildcard && line.startsWith("Allow:", true)) {
                    val rule = line.substringAfter(":").trim()
                    if (rule.isNotEmpty()) allows.add(rule)
                }
            }
            val matchedAllow = allows.filter { path.startsWith(it) }.maxByOrNull { it.length }
            val matchedDisallow = disallows.filter { path.startsWith(it) }.maxByOrNull { it.length }
            val allowed = matchedDisallow == null || (matchedAllow != null && matchedAllow.length >= matchedDisallow.length)
            "🤖 robots.txt Check ($robotsUrl)\n  Path   : $path\n  Result : ${if (allowed) "ALLOWED" else "DISALLOWED"}\n  Match  : ${matchedAllow ?: matchedDisallow ?: "(no specific rule)"}"
        }
    }

    fun probeWellKnown(rawUrl: String): String {
        val u = URI(ProToolsManager.normalizeUrl(rawUrl))
        val origin = "${u.scheme}://${u.authority}"
        val paths = listOf(
            "/.well-known/security.txt",
            "/.well-known/openid-configuration",
            "/.well-known/jwks.json",
            "/.well-known/assetlinks.json",
            "/.well-known/apple-app-site-association",
            "/.well-known/change-password",
            "/.well-known/webfinger"
        )
        return buildString {
            appendLine("🔎 RFC /.well-known/ Discovery — $origin")
            for (p in paths) {
                val req = Request.Builder().url("$origin$p").head().header("User-Agent", WebViewConfigHelper.FALLBACK_MOBILE_UA).build()
                val status = try {
                    client.newCall(req).execute().use { r -> "HTTP ${r.code} (${r.header("Content-Type") ?: "-"})" }
                } catch (e: Exception) { "ERR: ${e.message}" }
                appendLine("  %-44s -> %s".format(Locale.US, p, status))
            }
        }
    }

    fun computeMurmurHash3_32(data: ByteArray, seed: Int = 0): Int {
        val c1 = 0xcc9e2d51.toInt()
        val c2 = 0x1b873593
        var h1 = seed
        val roundedEnd = data.size and 0xfffffffc.toInt()
        var i = 0
        while (i < roundedEnd) {
            var k1 = (data[i].toInt() and 0xff) or
                ((data[i + 1].toInt() and 0xff) shl 8) or
                ((data[i + 2].toInt() and 0xff) shl 16) or
                (data[i + 3].toInt() shl 24)
            k1 *= c1
            k1 = Integer.rotateLeft(k1, 15)
            k1 *= c2
            h1 = h1 xor k1
            h1 = Integer.rotateLeft(h1, 13)
            h1 = h1 * 5 + 0xe6546b64.toInt()
            i += 4
        }
        var k1 = 0
        when (data.size and 0x03) {
            3 -> {
                k1 = (data[roundedEnd + 2].toInt() and 0xff) shl 16
                k1 = k1 or ((data[roundedEnd + 1].toInt() and 0xff) shl 8)
                k1 = k1 or (data[roundedEnd].toInt() and 0xff)
                k1 *= c1; k1 = Integer.rotateLeft(k1, 15); k1 *= c2; h1 = h1 xor k1
            }
            2 -> {
                k1 = (data[roundedEnd + 1].toInt() and 0xff) shl 8
                k1 = k1 or (data[roundedEnd].toInt() and 0xff)
                k1 *= c1; k1 = Integer.rotateLeft(k1, 15); k1 *= c2; h1 = h1 xor k1
            }
            1 -> {
                k1 = data[roundedEnd].toInt() and 0xff
                k1 *= c1; k1 = Integer.rotateLeft(k1, 15); k1 *= c2; h1 = h1 xor k1
            }
        }
        h1 = h1 xor data.size
        h1 = h1 xor (h1 ushr 16)
        h1 *= 0x85ebca6b.toInt()
        h1 = h1 xor (h1 ushr 13)
        h1 *= 0xc2b2ae35.toInt()
        h1 = h1 xor (h1 ushr 16)
        return h1
    }

    fun faviconHash(rawUrl: String): String {
        val norm = ProToolsManager.normalizeUrl(rawUrl)
        val u = URI(norm)
        val favUrl = if (norm.endsWith(".ico", true) || norm.endsWith(".png", true)) norm else "${u.scheme}://${u.authority}/favicon.ico"
        val req = Request.Builder().url(favUrl).header("User-Agent", WebViewConfigHelper.FALLBACK_MOBILE_UA).build()
        return client.newCall(req).execute().use { r ->
            if (!r.isSuccessful) return "🎨 Favicon not found at $favUrl (HTTP ${r.code})"
            val bytes = r.body?.bytes() ?: ByteArray(0)
            val b64WithNewlines = Base64.getMimeEncoder(76, byteArrayOf('\n'.code.toByte())).encodeToString(bytes) + "\n"
            val mmh3 = computeMurmurHash3_32(b64WithNewlines.toByteArray(Charsets.UTF_8))
            buildString {
                appendLine("🎨 Favicon Fingerprint — $favUrl (${bytes.size} bytes)")
                appendLine("  MurmurHash3 : $mmh3")
                appendLine("  MD5         : ${digestHex("MD5", bytes)}")
                appendLine("  SHA-256     : ${sha256Hex(bytes)}")
            }
        }
    }

    fun parseCspHeader(csp: String): String {
        if (csp.isBlank()) return "🛡️ CSP: (No Content-Security-Policy header found)"
        val directives = csp.split(";").map { it.trim() }.filter { it.isNotEmpty() }
        val warnings = mutableListOf<String>()
        if (csp.contains("'unsafe-inline'")) warnings.add("WARN: Contains 'unsafe-inline'")
        if (csp.contains("'unsafe-eval'")) warnings.add("WARN: Contains 'unsafe-eval'")
        if (directives.any { it.endsWith(" *") || it.contains(" * ") }) warnings.add("WARN: Wildcard '*' source detected")
        return buildString {
            appendLine("🛡️ Content-Security-Policy Breakdown (${directives.size} directives):")
            directives.forEach { appendLine("  • $it") }
            if (warnings.isNotEmpty()) {
                appendLine("Warnings:")
                warnings.forEach { appendLine("  ! $it") }
            }
        }
    }

    fun fetchAndAuditCsp(rawUrl: String): String {
        val url = ProToolsManager.normalizeUrl(rawUrl)
        val req = Request.Builder().url(url).head().header("User-Agent", WebViewConfigHelper.FALLBACK_MOBILE_UA).build()
        return client.newCall(req).execute().use { r ->
            val csp = r.header("Content-Security-Policy") ?: r.header("Content-Security-Policy-Report-Only") ?: ""
            "URL: $url (HTTP ${r.code})\n" + parseCspHeader(csp)
        }
    }

    fun auditSetCookiesFromHeaders(url: String, setCookies: List<String>): String {
        if (setCookies.isEmpty()) return "🍪 Set-Cookie Audit ($url): No Set-Cookie headers returned."
        return buildString {
            appendLine("🍪 Set-Cookie Security Audit ($url) — ${setCookies.size} cookie(s):")
            setCookies.forEachIndexed { i, raw ->
                val name = raw.substringBefore("=").trim()
                val lower = raw.lowercase()
                val flags = listOf(
                    if (lower.contains("httponly")) "HttpOnly:OK" else "HttpOnly:MISSING",
                    if (lower.contains("secure")) "Secure:OK" else "Secure:MISSING",
                    if (lower.contains("samesite=")) "SameSite:OK" else "SameSite:MISSING"
                )
                appendLine("  [${i + 1}] $name -> ${flags.joinToString(" | ")}")
            }
        }
    }

    fun fetchAndAuditCookies(rawUrl: String): String {
        val url = ProToolsManager.normalizeUrl(rawUrl)
        val req = Request.Builder().url(url).header("User-Agent", WebViewConfigHelper.FALLBACK_MOBILE_UA).build()
        return client.newCall(req).execute().use { r ->
            auditSetCookiesFromHeaders(url, r.headers("Set-Cookie"))
        }
    }

    fun fetchCacheAudit(rawUrl: String): String {
        val url = ProToolsManager.normalizeUrl(rawUrl)
        val req = Request.Builder().url(url).head().header("User-Agent", WebViewConfigHelper.FALLBACK_MOBILE_UA).build()
        return client.newCall(req).execute().use { r ->
            val keys = listOf("Cache-Control", "ETag", "Expires", "Age", "Vary", "Pragma", "CF-Cache-Status", "X-Cache", "X-Cache-Hits", "CDN-Cache-Control")
            buildString {
                appendLine("⚡ HTTP Cache & CDN Header Audit — $url (HTTP ${r.code})")
                keys.forEach { k ->
                    val v = r.header(k)
                    if (v != null) appendLine("  %-18s: %s".format(Locale.US, k, v))
                }
            }
        }
    }

    fun parseUrlDetails(rawUrl: String): String {
        val u = URI(ProToolsManager.normalizeUrl(rawUrl))
        return buildString {
            appendLine("🔗 URL Breakdown:")
            appendLine("  Scheme   : ${u.scheme ?: "-"}")
            appendLine("  Host     : ${u.host ?: "-"}")
            appendLine("  Port     : ${if (u.port == -1) "(default)" else u.port.toString()}")
            appendLine("  Path     : ${u.rawPath.ifBlank { "/" }}")
            appendLine("  Fragment : ${u.fragment ?: "-"}")
            val q = u.rawQuery
            if (!q.isNullOrBlank()) {
                appendLine("  Query Params:")
                q.split("&").forEach { pair ->
                    val kv = pair.split("=", limit = 2)
                    val k = URLDecoder.decode(kv[0], "UTF-8")
                    val v = if (kv.size > 1) URLDecoder.decode(kv[1], "UTF-8") else ""
                    appendLine("    • $k = $v")
                }
            }
        }
    }

    fun watchUrlChange(rawUrl: String): String {
        val url = ProToolsManager.normalizeUrl(rawUrl)
        val req = Request.Builder().url(url).header("User-Agent", WebViewConfigHelper.FALLBACK_MOBILE_UA).build()
        return client.newCall(req).execute().use { r ->
            val body = r.body?.string().orEmpty()
            val hash = sha256Hex(body.toByteArray(Charsets.UTF_8)).take(16)
            val now = System.currentTimeMillis()
            val prev = urlWatchHashes.put(url, hash to now)
            when {
                prev == null -> "👁️ Watch initialized for $url\n  HTTP ${r.code} | Hash: $hash | Size: ${body.length} chars (Baseline saved)"
                prev.first == hash -> "👁️ UNCHANGED — $url\n  HTTP ${r.code} | Hash: $hash (same as ${(now - prev.second) / 1000}s ago)"
                else -> "🚨 CHANGED! — $url\n  HTTP ${r.code} | Old: ${prev.first} -> New: $hash | Size: ${body.length} chars"
            }
        }
    }

    // =========================================================================
    // 2. DEVELOPER, CRYPTO, ENCODING, JSON, REGEX, TIME, CIDR, CRON & TEXT TOOLS
    // =========================================================================

    fun generateUuids(count: Int = 1): String {
        val n = count.coerceIn(1, 50)
        return (1..n).joinToString("\n") { UUID.randomUUID().toString() }
    }

    fun generateRandom(type: String = "hex", length: Int = 32): String {
        val len = length.coerceIn(4, 256)
        val alphabet = when (type.lowercase()) {
            "hex" -> "0123456789abcdef"
            "num", "digits" -> "0123456789"
            "pass", "password" -> "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789!@#\$%^&*_-+"
            else -> "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789"
        }
        return buildString(len) {
            repeat(len) { append(alphabet[secureRandom.nextInt(alphabet.length)]) }
        }
    }

    fun hashAll(data: String, algo: String = "all"): String {
        val bytes = data.toByteArray(Charsets.UTF_8)
        return when (algo.lowercase()) {
            "md5" -> digestHex("MD5", bytes)
            "sha1", "sha-1" -> digestHex("SHA-1", bytes)
            "sha256", "sha-256" -> digestHex("SHA-256", bytes)
            "sha384", "sha-384" -> digestHex("SHA-384", bytes)
            "sha512", "sha-512" -> digestHex("SHA-512", bytes)
            else -> buildString {
                appendLine("MD5     : ${digestHex("MD5", bytes)}")
                appendLine("SHA-1   : ${digestHex("SHA-1", bytes)}")
                appendLine("SHA-256 : ${digestHex("SHA-256", bytes)}")
                appendLine("SHA-384 : ${digestHex("SHA-384", bytes)}")
                appendLine("SHA-512 : ${digestHex("SHA-512", bytes)}")
            }.trimEnd()
        }
    }

    fun hmacHex(secret: String, data: String, algo: String = "HmacSHA256"): String {
        val normAlgo = when (algo.lowercase()) {
            "sha1", "hmacsha1" -> "HmacSHA1"
            "sha512", "hmacsha512" -> "HmacSHA512"
            else -> "HmacSHA256"
        }
        val mac = Mac.getInstance(normAlgo)
        mac.init(SecretKeySpec(secret.toByteArray(Charsets.UTF_8), normAlgo))
        return mac.doFinal(data.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
    }

    private const val B32_ALPHA = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"

    fun base32Encode(input: String): String {
        val bytes = input.toByteArray(Charsets.UTF_8)
        if (bytes.isEmpty()) return ""
        val sb = StringBuilder()
        var buffer = 0
        var bitsLeft = 0
        for (b in bytes) {
            buffer = (buffer shl 8) or (b.toInt() and 0xFF)
            bitsLeft += 8
            while (bitsLeft >= 5) {
                sb.append(B32_ALPHA[(buffer shr (bitsLeft - 5)) and 0x1F])
                bitsLeft -= 5
            }
        }
        if (bitsLeft > 0) sb.append(B32_ALPHA[(buffer shl (5 - bitsLeft)) and 0x1F])
        while (sb.length % 8 != 0) sb.append('=')
        return sb.toString()
    }

    fun base32Decode(encoded: String): String {
        val clean = encoded.uppercase(Locale.US).replace("=", "").replace(Regex("\\s+"), "")
        val out = java.io.ByteArrayOutputStream()
        var buffer = 0
        var bitsLeft = 0
        for (ch in clean) {
            val v = B32_ALPHA.indexOf(ch)
            require(v >= 0) { "Invalid Base32 char: $ch" }
            buffer = (buffer shl 5) or v
            bitsLeft += 5
            if (bitsLeft >= 8) {
                out.write((buffer shr (bitsLeft - 8)) and 0xFF)
                bitsLeft -= 8
            }
        }
        return String(out.toByteArray(), Charsets.UTF_8)
    }

    fun rot13(input: String): String = input.map { c ->
        when (c) {
            in 'a'..'m', in 'A'..'M' -> c + 13
            in 'n'..'z', in 'N'..'Z' -> c - 13
            else -> c
        }
    }.joinToString("")

    fun htmlEncode(input: String): String = input
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&#x27;")

    fun htmlDecode(input: String): String = input
        .replace("&#x27;", "'")
        .replace("&#39;", "'")
        .replace("&quot;", "\"")
        .replace("&gt;", ">")
        .replace("&lt;", "<")
        .replace("&amp;", "&")

    fun unicodeEscape(input: String): String =
        input.map { ch -> if (ch.code in 32..126) ch.toString() else "\\u%04x".format(ch.code) }.joinToString("")

    fun unicodeUnescape(input: String): String =
        Regex("\\\\u([0-9a-fA-F]{4})").replace(input) { it.groupValues[1].toInt(16).toChar().toString() }

    fun jsonTool(op: String, rawJson: String, path: String = ""): String {
        val trimmed = rawJson.trim()
        return when (op.lowercase()) {
            "minify" -> minifyJsonPure(trimmed)
            "pretty" -> prettyJsonPure(trimmed)
            "keys" -> {
                val keys = Regex("\"([^\"]+)\"\\s*:").findAll(trimmed).map { it.groupValues[1] }.distinct().toList()
                keys.joinToString("\n")
            }
            "get" -> extractJsonPathPure(trimmed, path)
            else -> prettyJsonPure(trimmed)
        }
    }

    private fun minifyJsonPure(src: String): String {
        val sb = StringBuilder()
        var inStr = false
        var escaped = false
        for (c in src) {
            if (inStr) {
                sb.append(c)
                if (escaped) escaped = false
                else if (c == '\\') escaped = true
                else if (c == '"') inStr = false
            } else {
                if (c == '"') { inStr = true; sb.append(c) }
                else if (!c.isWhitespace()) sb.append(c)
            }
        }
        return sb.toString()
    }

    private fun prettyJsonPure(src: String): String {
        val min = minifyJsonPure(src)
        val sb = StringBuilder()
        var indent = 0
        var inStr = false
        var escaped = false
        for (c in min) {
            if (inStr) {
                sb.append(c)
                if (escaped) escaped = false
                else if (c == '\\') escaped = true
                else if (c == '"') inStr = false
            } else {
                when (c) {
                    '"' -> { inStr = true; sb.append(c) }
                    '{', '[' -> { sb.append(c).append('\n'); indent += 2; sb.append(" ".repeat(indent)) }
                    '}', ']' -> { sb.append('\n'); indent = (indent - 2).coerceAtLeast(0); sb.append(" ".repeat(indent)).append(c) }
                    ',' -> { sb.append(",\n").append(" ".repeat(indent)) }
                    ':' -> sb.append(": ")
                    else -> sb.append(c)
                }
            }
        }
        return sb.toString()
    }

    private fun extractJsonPathPure(src: String, path: String): String {
        if (path.isBlank()) return src
        val key = path.substringAfterLast(".").substringBefore("[")
        val regex = Regex("\"${Regex.escape(key)}\"\\s*:\\s*(\"(?:[^\"\\\\]|\\\\.)*\"|true|false|null|-?\\d+(?:\\.\\d+)?)")
        val m = regex.find(src) ?: return "(not found: $path)"
        val rawVal = m.groupValues[1]
        return if (rawVal.startsWith("\"") && rawVal.endsWith("\"")) rawVal.substring(1, rawVal.length - 1) else rawVal
    }

    fun regexTest(pattern: String, text: String, full: Boolean = false): String {
        if (pattern.isEmpty()) return "Usage: tbrowser regex-test <pattern> <text>"
        val rx = try {
            Regex(pattern)
        } catch (e: Exception) {
            return "[!] Invalid regex pattern '$pattern': ${e.message}"
        }
        val matches = if (full) rx.findAll(text).toList() else rx.findAll(text).take(200).toList()
        return buildString {
            appendLine("🔍 Regex Test — /$pattern/ (Matches: ${matches.size})")
            matches.forEachIndexed { idx, m ->
                val groups = if (m.groupValues.size > 1) " groups=${m.groupValues.drop(1)}" else ""
                appendLine("  [${idx + 1}] @${m.range.first}..${m.range.last}: ${m.value}$groups")
            }
        }.trimEnd()
    }

    fun timeNow(): String {
        val now = Instant.now()
        val iso = DateTimeFormatter.ISO_INSTANT.format(now)
        val rfc = DateTimeFormatter.RFC_1123_DATE_TIME.withZone(ZoneOffset.UTC).format(now)
        return buildString {
            appendLine("🕒 Current Time:")
            appendLine("  Unix (s)  : ${now.epochSecond}")
            appendLine("  Unix (ms) : ${now.toEpochMilli()}")
            appendLine("  ISO-8601  : $iso")
            appendLine("  RFC-1123  : $rfc")
        }.trimEnd()
    }

    fun timeConvert(input: String): String {
        val t = input.trim()
        if (t.isEmpty() || t.equals("now", ignoreCase = true)) return timeNow()
        val asLong = t.toLongOrNull()
        return if (asLong != null) {
            val inst = if (asLong > 10_000_000_000L) Instant.ofEpochMilli(asLong) else Instant.ofEpochSecond(asLong)
            "🕒 Epoch $t -> ${DateTimeFormatter.ISO_INSTANT.format(inst)}"
        } else {
            try {
                val normalizedIso = if (t.matches(Regex("^\\d{4}-\\d{2}-\\d{2}$"))) "${t}T00:00:00Z" else t
                val inst = Instant.parse(normalizedIso)
                "🕒 ISO $t -> Unix(s)=${inst.epochSecond} | Unix(ms)=${inst.toEpochMilli()}"
            } catch (e: Exception) {
                "[!] Invalid epoch or ISO-8601 timestamp: '$t' (example: 1700000000 or 2026-12-08T00:00:00Z)"
            }
        }
    }

    fun calculateCidr(cidr: String): String {
        val clean = cidr.trim().ifEmpty { "192.168.1.0/24" }
        val parts = if (clean.contains("/")) clean.split("/") else listOf(clean, "24")
        if (parts.size != 2) return "[!] Expected IPv4 CIDR like 192.168.1.0/24"
        val octets = parts[0].split(".").mapNotNull { it.toIntOrNull() }
        if (octets.size != 4 || !octets.all { it in 0..255 }) return "[!] Invalid IPv4 address: ${parts[0]}"
        val prefix = parts[1].toIntOrNull() ?: return "[!] Invalid prefix: ${parts[1]}"
        if (prefix !in 0..32) return "[!] Prefix must be 0..32"
        val ipInt = ((octets[0] shl 24) or (octets[1] shl 16) or (octets[2] shl 8) or octets[3]).toLong() and 0xFFFFFFFFL
        val mask = if (prefix == 0) 0L else (0xFFFFFFFFL shl (32 - prefix)) and 0xFFFFFFFFL
        val wildcard = mask xor 0xFFFFFFFFL
        val network = ipInt and mask
        val broadcast = network or wildcard
        val total = 1L shl (32 - prefix)
        val usable = if (prefix >= 31) total else (total - 2).coerceAtLeast(0)
        fun fmt(v: Long) = "${(v shr 24) and 255}.${(v shr 16) and 255}.${(v shr 8) and 255}.${v and 255}"
        return buildString {
            appendLine("🌐 IPv4 CIDR Calculator — $cidr")
            appendLine("  Network   : ${fmt(network)}/$prefix")
            appendLine("  Netmask   : ${fmt(mask)}")
            appendLine("  Wildcard  : ${fmt(wildcard)}")
            appendLine("  Broadcast : ${fmt(broadcast)}")
            appendLine("  First Host: ${fmt(if (prefix >= 31) network else network + 1)}")
            appendLine("  Last Host : ${fmt(if (prefix >= 31) broadcast else broadcast - 1)}")
            appendLine("  Total IPs : $total (Usable: $usable)")
        }.trimEnd()
    }

    fun explainHttpCode(code: Int): String {
        val map = mapOf(
            100 to "Continue — Server received headers, send body",
            101 to "Switching Protocols — Upgrading (e.g. WebSocket)",
            200 to "OK — Request succeeded",
            201 to "Created — Resource created successfully",
            204 to "No Content — Succeeded with empty response body",
            206 to "Partial Content — Range request served",
            301 to "Moved Permanently — Permanent redirect",
            302 to "Found — Temporary redirect",
            304 to "Not Modified — Cached copy is still fresh",
            307 to "Temporary Redirect — Preserves HTTP method",
            308 to "Permanent Redirect — Preserves HTTP method",
            400 to "Bad Request — Malformed syntax or invalid params",
            401 to "Unauthorized — Authentication required/invalid",
            403 to "Forbidden — Authenticated/client lacks permission",
            404 to "Not Found — Resource does not exist",
            405 to "Method Not Allowed — HTTP verb not supported",
            408 to "Request Timeout — Client took too long",
            409 to "Conflict — Resource state conflict",
            413 to "Payload Too Large — Request body exceeds limit",
            415 to "Unsupported Media Type — Wrong Content-Type",
            422 to "Unprocessable Entity — Validation failed",
            429 to "Too Many Requests — Rate limit exceeded",
            500 to "Internal Server Error — Server-side failure",
            502 to "Bad Gateway — Upstream proxy returned invalid response",
            503 to "Service Unavailable — Overloaded or maintenance",
            504 to "Gateway Timeout — Upstream timed out"
        )
        val desc = map[code] ?: when (code / 100) {
            1 -> "Informational response"
            2 -> "Success response"
            3 -> "Redirection response"
            4 -> "Client error response"
            5 -> "Server error response"
            else -> "Unknown HTTP status code"
        }
        return "HTTP $code -> $desc"
    }

    fun lookupMime(query: String): String {
        val table = mapOf(
            "html" to "text/html", "htm" to "text/html", "css" to "text/css",
            "js" to "application/javascript", "mjs" to "text/javascript", "json" to "application/json",
            "xml" to "application/xml", "txt" to "text/plain", "csv" to "text/csv", "md" to "text/markdown",
            "png" to "image/png", "jpg" to "image/jpeg", "jpeg" to "image/jpeg", "gif" to "image/gif",
            "webp" to "image/webp", "svg" to "image/svg+xml", "ico" to "image/x-icon",
            "mp4" to "video/mp4", "webm" to "video/webm", "mp3" to "audio/mpeg", "wav" to "audio/wav",
            "woff" to "font/woff", "woff2" to "font/woff2", "ttf" to "font/ttf",
            "pdf" to "application/pdf", "zip" to "application/zip", "gz" to "application/gzip",
            "wasm" to "application/wasm", "apk" to "application/vnd.android.package-archive"
        )
        val q = query.trim().lowercase().removePrefix(".")
        table[q]?.let { return ".$q -> $it" }
        val byMime = table.entries.filter { it.value.equals(q, true) }.map { ".${it.key}" }
        return if (byMime.isNotEmpty()) "$q -> ${byMime.joinToString(", ")}" else "Unknown extension/MIME: $query"
    }

    fun chmodCalc(input: String): String {
        val t = input.trim()
        if (t.matches(Regex("[0-7]{3,4}"))) {
            val digits = t.takeLast(3).map { it - '0' }
            fun bits(n: Int) = "${if (n and 4 != 0) 'r' else '-'}${if (n and 2 != 0) 'w' else '-'}${if (n and 1 != 0) 'x' else '-'}"
            val sym = digits.joinToString("") { bits(it) }
            return "🔐 chmod $t -> $sym (owner=${bits(digits[0])}, group=${bits(digits[1])}, other=${bits(digits[2])})"
        }
        if (t.length == 9 && t.all { it in "rwx-" }) {
            fun oct(s: String) = (if (s[0] == 'r') 4 else 0) + (if (s[1] == 'w') 2 else 0) + (if (s[2] == 'x') 1 else 0)
            val octal = "${oct(t.substring(0, 3))}${oct(t.substring(3, 6))}${oct(t.substring(6, 9))}"
            return "🔐 chmod $t -> $octal"
        }
        return "Usage: chmod-calc <755 | rwxr-xr-x>"
    }

    fun explainCron(expr: String): String {
        val parts = expr.trim().split(Regex("\\s+"))
        if (parts.size != 5) return "Invalid cron (expected 5 fields: min hour dom month dow)"
        val labels = listOf("Minute (0-59)", "Hour (0-23)", "Day of Month (1-31)", "Month (1-12)", "Day of Week (0-6)")
        fun describe(field: String, unit: String): String = when {
            field == "*" -> "every $unit"
            field.startsWith("*/") -> "every ${field.drop(2)} ${unit}(s)"
            else -> "at $unit $field"
        }
        return buildString {
            appendLine("⏰ Cron Expression: $expr")
            parts.forEachIndexed { i, p -> appendLine("  %-20s : %s".format(Locale.US, labels[i], p)) }
            appendLine("  Summary: Runs ${describe(parts[0], "minute")}, ${describe(parts[1], "hour")}, ${describe(parts[2], "day")}, ${describe(parts[3], "month")}, ${describe(parts[4], "weekday")}")
        }.trimEnd()
    }

    fun diffText(a: String, b: String): String {
        val la = a.lines()
        val lb = b.lines()
        val max = maxOf(la.size, lb.size)
        val out = mutableListOf<String>()
        var diffs = 0
        for (i in 0 until max) {
            val va = la.getOrNull(i)
            val vb = lb.getOrNull(i)
            if (va == vb) {
                out.add("  ${i + 1}: ${va.orEmpty()}")
            } else {
                diffs++
                if (va != null) out.add("- ${i + 1}: $va")
                if (vb != null) out.add("+ ${i + 1}: $vb")
            }
        }
        return "📝 Text Diff ($diffs differing line(s)):\n" + out.joinToString("\n")
    }

    fun convertCase(mode: String, input: String): String {
        val words = input.trim()
            .replace(Regex("([a-z])([A-Z])"), "$1 $2")
            .split(Regex("[\\s_\\-]+"))
            .filter { it.isNotEmpty() }
        return when (mode.lowercase()) {
            "upper" -> input.uppercase(Locale.US)
            "lower" -> input.lowercase(Locale.US)
            "title" -> words.joinToString(" ") { it.lowercase(Locale.US).replaceFirstChar { c -> c.uppercaseChar() } }
            "snake" -> words.joinToString("_") { it.lowercase(Locale.US) }
            "kebab" -> words.joinToString("-") { it.lowercase(Locale.US) }
            "pascal" -> words.joinToString("") { it.lowercase(Locale.US).replaceFirstChar { c -> c.uppercaseChar() } }
            "camel" -> words.mapIndexed { idx, w ->
                val lw = w.lowercase(Locale.US)
                if (idx == 0) lw else lw.replaceFirstChar { c -> c.uppercaseChar() }
            }.joinToString("")
            else -> input
        }
    }

    fun slugify(input: String): String = input.trim()
        .lowercase(Locale.US)
        .replace(Regex("[^a-z0-9\\s-]"), "")
        .replace(Regex("[\\s-]+"), "-")
        .trim('-')

    fun shannonEntropy(input: String): Double {
        if (input.isEmpty()) return 0.0
        val counts = mutableMapOf<Char, Int>()
        for (c in input) counts[c] = (counts[c] ?: 0) + 1
        val len = input.length.toDouble()
        var h = 0.0
        for (count in counts.values) {
            val p = count / len
            h -= p * (ln(p) / ln(2.0))
        }
        return h
    }

    fun textStats(input: String): String {
        val lines = if (input.isEmpty()) emptyList() else input.lines()
        val words = if (input.isBlank()) emptyList() else input.trim().split(Regex("\\s+"))
        val ent = shannonEntropy(input)
        return buildString {
            appendLine("📊 Text & Entropy Stats:")
            appendLine("  Bytes        : ${input.toByteArray(Charsets.UTF_8).size}")
            appendLine("  Chars        : ${input.length}")
            appendLine("  Words        : ${words.size}")
            appendLine("  Lines        : ${lines.size} (Unique: ${lines.toSet().size})")
            appendLine("  Entropy      : %.3f bits/char (%s)".format(Locale.US, ent, if (ent >= 4.2) "HIGH - likely token/secret" else if (ent >= 3.0) "MEDIUM" else "LOW"))
        }.trimEnd()
    }

    fun renderTerminalBadgeQr(data: String): String {
        val hash = sha256Hex(data.toByteArray(Charsets.UTF_8))
        val size = 11
        return buildString {
            appendLine("📱 Visual Fingerprint Matrix for: ${data.take(80)}")
            appendLine("+" + "-".repeat(size * 2) + "+")
            for (r in 0 until size) {
                append("|")
                for (c in 0 until size) {
                    val idx = (r * size + c) % hash.length
                    val nib = hash[idx].digitToIntOrNull(16) ?: 0
                    val bit = ((nib + r + c) % 2 == 0) || (r < 3 && c < 3) || (r < 3 && c >= size - 3) || (r >= size - 3 && c < 3)
                    append(if (bit) "██" else "  ")
                }
                appendLine("|")
            }
            appendLine("+" + "-".repeat(size * 2) + "+")
            appendLine("SHA-256: ${hash.take(24)}...")
        }.trimEnd()
    }

    private fun digestHex(algo: String, bytes: ByteArray): String {
        val md = MessageDigest.getInstance(algo)
        return md.digest(bytes).joinToString("") { "%02x".format(it) }
    }

    private fun sha256Hex(bytes: ByteArray): String = digestHex("SHA-256", bytes)
}
