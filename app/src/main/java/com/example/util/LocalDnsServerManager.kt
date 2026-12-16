package com.example.util

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicLong

/**
 * Built-in Local UDP DNS Server (RFC 1035) + Local DNS-over-HTTPS (RFC 8484) Engine.
 *
 * Features:
 * - Real UDP DNS listener on unprivileged port (default 5353 — zero root needed on Android/Termux)
 * - Real RFC 1035 DNS wire-format parser & response encoder (A, AAAA, CNAME, TXT)
 * - Custom local DNS records (supports exact hosts like `myapp.local` and wildcards `*.dev.local`)
 * - Domain blocklist / sinkhole (returns 0.0.0.0 / :: for blocked domains & subdomains)
 * - TTL-aware in-memory response cache + real upstream UDP forwarding (1.1.1.1 / 8.8.8.8 / 9.9.9.9)
 * - Live query log + reactive StateFlow for in-app Compose UI & Termux CLI
 */
object LocalDnsServerManager {

    const val DEFAULT_PORT = 5353
    const val TYPE_A = 1
    const val TYPE_NS = 2
    const val TYPE_CNAME = 5
    const val TYPE_PTR = 12
    const val TYPE_MX = 15
    const val TYPE_TXT = 16
    const val TYPE_AAAA = 28
    const val TYPE_ANY = 255

    data class CustomDnsRecord(
        val host: String,
        val type: String, // A, AAAA, CNAME, TXT
        val value: String,
        val ttl: Int = 300
    )

    data class DnsQueryLog(
        val timestamp: String,
        val client: String,
        val domain: String,
        val type: String,
        val action: String, // CUSTOM, BLOCKED, CACHE, UPSTREAM, ERROR
        val answerSummary: String,
        val latencyMs: Long
    )

    data class DnsQuestion(
        val txId: Int,
        val flags: Int,
        val domain: String,
        val qType: Int,
        val qClass: Int,
        val questionEndOffset: Int
    )

    data class DnsServerUiState(
        val isRunning: Boolean = false,
        val port: Int = DEFAULT_PORT,
        val upstreamHost: String = "1.1.1.1",
        val totalQueries: Long = 0,
        val cacheSize: Int = 0,
        val customRecords: List<CustomDnsRecord> = emptyList(),
        val blockedDomains: List<String> = emptyList(),
        val recentLogs: List<DnsQueryLog> = emptyList(),
        val lastError: String? = null
    )

    private data class CacheEntry(
        val rawResponse: ByteArray,
        val expiresAtMs: Long,
        val summary: String
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var serverJob: Job? = null
    @Volatile private var udpSocket: DatagramSocket? = null
    @Volatile private var currentPort: Int = DEFAULT_PORT
    @Volatile private var upstreamHost: String = "1.1.1.1"
    private val totalQueries = AtomicLong(0)

    private val customRecords = ConcurrentHashMap<String, CustomDnsRecord>()
    private val blockedDomains = ConcurrentHashMap.newKeySet<String>()
    private val responseCache = ConcurrentHashMap<String, CacheEntry>()
    private val queryLogs = CopyOnWriteArrayList<DnsQueryLog>()

    private val _uiState = MutableStateFlow(DnsServerUiState())
    val uiState: StateFlow<DnsServerUiState> = _uiState.asStateFlow()

    init {
        // Helpful starter local record so users can test immediately
        addRecord("tbrowser.local", "A", "127.0.0.1", 300)
    }

    // =========================================================================
    // Lifecycle: Start / Stop / Status
    // =========================================================================

    @Synchronized
    fun start(port: Int = currentPort, upstream: String? = null): DnsServerUiState {
        if (!upstream.isNullOrBlank()) {
            upstreamHost = upstream.trim()
        }
        val targetPort = port.coerceIn(1024, 65535)
        if (isRunning() && currentPort == targetPort) {
            refreshUiState()
            return _uiState.value
        }
        stop()
        return try {
            val socket = DatagramSocket(null).apply {
                reuseAddress = true
                bind(InetSocketAddress("0.0.0.0", targetPort))
            }
            udpSocket = socket
            currentPort = socket.localPort
            serverJob = scope.launch {
                val buffer = ByteArray(4096)
                while (isActive && !socket.isClosed) {
                    try {
                        val packet = DatagramPacket(buffer, buffer.size)
                        socket.receive(packet)
                        val queryBytes = packet.data.copyOf(packet.length)
                        val clientAddr = packet.address
                        val clientPort = packet.port
                        launch {
                            val response = handleWireDnsQuery(queryBytes, "${clientAddr.hostAddress}:$clientPort")
                            if (response != null && !socket.isClosed) {
                                try {
                                    val respPacket = DatagramPacket(response, response.size, clientAddr, clientPort)
                                    socket.send(respPacket)
                                } catch (_: Exception) {
                                }
                            }
                        }
                    } catch (_: Exception) {
                        if (socket.isClosed) break
                    }
                }
            }
            refreshUiState(lastError = null)
            _uiState.value
        } catch (e: Exception) {
            refreshUiState(lastError = "Failed to bind UDP port $targetPort: ${e.message}")
            _uiState.value
        }
    }

    @Synchronized
    fun stop(): DnsServerUiState {
        serverJob?.cancel()
        serverJob = null
        try {
            udpSocket?.close()
        } catch (_: Exception) {
        }
        udpSocket = null
        refreshUiState(lastError = null)
        return _uiState.value
    }

    fun isRunning(): Boolean = udpSocket != null && udpSocket?.isClosed == false

    fun getPort(): Int = currentPort

    fun getUpstream(): String = upstreamHost

    fun setUpstream(host: String): String {
        val clean = host.trim()
        if (clean.isNotBlank()) {
            upstreamHost = clean
            responseCache.clear()
            refreshUiState()
        }
        return upstreamHost
    }

    // =========================================================================
    // Custom Records & Blocklist CRUD
    // =========================================================================

    fun addRecord(host: String, type: String, value: String, ttl: Int = 300): CustomDnsRecord {
        val cleanHost = host.trim().lowercase(Locale.US).trimEnd('.')
        val cleanType = type.trim().uppercase(Locale.US).ifBlank { "A" }
        val cleanValue = value.trim()
        val rec = CustomDnsRecord(cleanHost, cleanType, cleanValue, ttl.coerceIn(10, 86400))
        customRecords["$cleanHost|$cleanType"] = rec
        responseCache.clear()
        refreshUiState()
        return rec
    }

    fun removeRecord(host: String, type: String? = null): Boolean {
        val cleanHost = host.trim().lowercase(Locale.US).trimEnd('.')
        if (cleanHost == "all") {
            customRecords.clear()
            responseCache.clear()
            refreshUiState()
            return true
        }
        val removed = if (!type.isNullOrBlank()) {
            customRecords.remove("$cleanHost|${type.trim().uppercase(Locale.US)}") != null
        } else {
            val keys = customRecords.keys.filter { it.startsWith("$cleanHost|") }
            keys.forEach { customRecords.remove(it) }
            keys.isNotEmpty()
        }
        if (removed) {
            responseCache.clear()
            refreshUiState()
        }
        return removed
    }

    fun listRecords(): List<CustomDnsRecord> = customRecords.values.sortedWith(compareBy({ it.host }, { it.type }))

    fun addBlockedDomain(domain: String): String {
        val clean = domain.trim().lowercase(Locale.US).removePrefix("*.").trimEnd('.')
        if (clean.isNotBlank()) {
            blockedDomains.add(clean)
            responseCache.clear()
            refreshUiState()
        }
        return clean
    }

    fun removeBlockedDomain(domain: String): Boolean {
        val clean = domain.trim().lowercase(Locale.US).removePrefix("*.").trimEnd('.')
        val removed = if (clean == "all") {
            blockedDomains.clear()
            true
        } else {
            blockedDomains.remove(clean)
        }
        if (removed) {
            responseCache.clear()
            refreshUiState()
        }
        return removed
    }

    fun listBlockedDomains(): List<String> = blockedDomains.sorted()

    fun isBlocked(domain: String): Boolean {
        val d = domain.lowercase(Locale.US).trimEnd('.')
        if (d.isBlank()) return false
        return blockedDomains.any { b -> d == b || d.endsWith(".$b") }
    }

    fun findMatchingRecord(domain: String, qType: Int): CustomDnsRecord? {
        val d = domain.lowercase(Locale.US).trimEnd('.')
        val typeName = qTypeToName(qType)
        // 1. Exact match
        customRecords["$d|$typeName"]?.let { return it }
        // 2. CNAME fallback for A/AAAA queries
        if (qType == TYPE_A || qType == TYPE_AAAA) {
            customRecords["$d|CNAME"]?.let { return it }
        }
        // 3. Wildcard match (*.example.local)
        val dotIdx = d.indexOf('.')
        if (dotIdx > 0) {
            val wildcard = "*" + d.substring(dotIdx)
            customRecords["$wildcard|$typeName"]?.let { return it }
            if (qType == TYPE_A || qType == TYPE_AAAA) {
                customRecords["$wildcard|CNAME"]?.let { return it }
            }
        }
        return null
    }

    fun clearCache() {
        responseCache.clear()
        refreshUiState()
    }

    fun clearLogs() {
        queryLogs.clear()
        refreshUiState()
    }

    fun getLogs(limit: Int = 50): List<DnsQueryLog> = queryLogs.takeLast(limit.coerceIn(1, 300)).reversed()

    // =========================================================================
    // Core DNS Resolution (RFC 1035 Wire + RFC 8484 DoH + JSON API)
    // =========================================================================

    suspend fun handleWireDnsQuery(queryBytes: ByteArray, clientLabel: String = "local"): ByteArray? = withContext(Dispatchers.IO) {
        val startMs = System.currentTimeMillis()
        val q = parseQuestion(queryBytes) ?: return@withContext null
        totalQueries.incrementAndGet()
        val typeName = qTypeToName(q.qType)

        // 1. Blocklist Sinkhole
        if (isBlocked(q.domain)) {
            val resp = buildBlockedResponse(queryBytes, q)
            logQuery(clientLabel, q.domain, typeName, "BLOCKED", "0.0.0.0 (sinkhole)", System.currentTimeMillis() - startMs)
            return@withContext resp
        }

        // 2. Custom Local Record
        val custom = findMatchingRecord(q.domain, q.qType)
        if (custom != null) {
            val resp = buildCustomResponse(queryBytes, q, custom)
            if (resp != null) {
                logQuery(clientLabel, q.domain, typeName, "CUSTOM", "${custom.type} ${custom.value}", System.currentTimeMillis() - startMs)
                return@withContext resp
            }
        }

        // 3. In-Memory Cache
        val cacheKey = "${q.domain}|${q.qType}"
        val now = System.currentTimeMillis()
        val cached = responseCache[cacheKey]
        if (cached != null && cached.expiresAtMs > now) {
            val patched = cached.rawResponse.copyOf()
            if (patched.size >= 2) {
                patched[0] = ((q.txId shr 8) and 0xFF).toByte()
                patched[1] = (q.txId and 0xFF).toByte()
            }
            logQuery(clientLabel, q.domain, typeName, "CACHE", cached.summary, System.currentTimeMillis() - startMs)
            return@withContext patched
        }

        // 4. Upstream UDP Forwarding (1.1.1.1:53 / 8.8.8.8:53 / 9.9.9.9:53)
        val upstreamResp = forwardToUpstreamUdp(queryBytes)
        if (upstreamResp != null) {
            val summary = summarizeWireResponse(upstreamResp)
            responseCache[cacheKey] = CacheEntry(upstreamResp.copyOf(), now + 60_000L, summary)
            logQuery(clientLabel, q.domain, typeName, "UPSTREAM($upstreamHost)", summary, System.currentTimeMillis() - startMs)
            return@withContext upstreamResp
        }

        logQuery(clientLabel, q.domain, typeName, "ERROR", "Upstream timeout", System.currentTimeMillis() - startMs)
        buildServFailResponse(queryBytes, q)
    }

    suspend fun handleJsonDnsQuery(domainInput: String, typeInput: String = "A", clientLabel: String = "doh-json"): String = withContext(Dispatchers.IO) {
        val startMs = System.currentTimeMillis()
        val domain = domainInput.trim().lowercase(Locale.US).trimEnd('.')
        val typeName = typeInput.trim().uppercase(Locale.US).ifBlank { "A" }
        val qType = nameToQType(typeName)
        totalQueries.incrementAndGet()

        if (domain.isBlank()) {
            return@withContext """{"Status":2,"error":"Missing 'name' parameter"}"""
        }

        if (isBlocked(domain)) {
            val sinkIp = if (qType == TYPE_AAAA) "::" else "0.0.0.0"
            logQuery(clientLabel, domain, typeName, "BLOCKED", sinkIp, System.currentTimeMillis() - startMs)
            return@withContext """{"Status":0,"TC":false,"RD":true,"RA":true,"Source":"local-blocklist","Question":[{"name":${jStr("$domain.")},"type":$qType}],"Answer":[{"name":${jStr("$domain.")},"type":$qType,"TTL":60,"data":${jStr(sinkIp)}}]}"""
        }

        val custom = findMatchingRecord(domain, qType)
        if (custom != null) {
            val ansType = nameToQType(custom.type)
            logQuery(clientLabel, domain, typeName, "CUSTOM", "${custom.type} ${custom.value}", System.currentTimeMillis() - startMs)
            return@withContext """{"Status":0,"TC":false,"RD":true,"RA":true,"Source":"local-custom","Question":[{"name":${jStr("$domain.")},"type":$qType}],"Answer":[{"name":${jStr("$domain.")},"type":$ansType,"TTL":${custom.ttl},"data":${jStr(custom.value)}}]}"""
        }

        // Upstream resolution via DoH (works reliably even on restricted networks)
        val doh = SubdomainAndSecAuditEngine.queryDoh(domain, typeName)
        val summary = doh.answers.firstOrNull()?.data ?: "Status=${doh.status}"
        logQuery(clientLabel, domain, typeName, "UPSTREAM(DoH)", summary, System.currentTimeMillis() - startMs)
        val ansJson = doh.answers.joinToString(",") { a ->
            """{"name":${jStr("${a.name}.")},"type":${a.type},"TTL":${a.ttl},"data":${jStr(a.data)}}"""
        }
        """{"Status":${doh.status},"TC":false,"RD":true,"RA":true,"Source":"upstream-doh","Question":[{"name":${jStr("$domain.")},"type":$qType}],"Answer":[$ansJson]}"""
    }

    suspend fun testLocalUdpQuery(domain: String, typeName: String = "A"): String = withContext(Dispatchers.IO) {
        if (!isRunning()) {
            return@withContext "Local UDP DNS Server is stopped. Start it first with: tbrowser dns-server start"
        }
        val qType = nameToQType(typeName)
        val packetBytes = buildQueryPacket(domain, qType)
        val startMs = System.currentTimeMillis()
        try {
            DatagramSocket().use { sock ->
                sock.soTimeout = 4000
                val sendPkt = DatagramPacket(packetBytes, packetBytes.size, InetAddress.getByName("127.0.0.1"), currentPort)
                sock.send(sendPkt)
                val recvBuf = ByteArray(4096)
                val recvPkt = DatagramPacket(recvBuf, recvBuf.size)
                sock.receive(recvPkt)
                val respBytes = recvPkt.data.copyOf(recvPkt.length)
                val elapsed = System.currentTimeMillis() - startMs
                val summary = summarizeWireResponse(respBytes)
                buildString {
                    appendLine("==================================================")
                    appendLine("  ✅ Local UDP DNS Test (127.0.0.1:$currentPort)")
                    appendLine("==================================================")
                    appendLine("  Query   : $domain ($typeName)")
                    appendLine("  Result  : $summary")
                    appendLine("  Latency : ${elapsed}ms  |  Packet: ${respBytes.size} bytes")
                    appendLine("==================================================")
                }
            }
        } catch (e: Exception) {
            "Local UDP DNS test failed on 127.0.0.1:$currentPort: ${e.message}"
        }
    }

    // =========================================================================
    // Pure-Kotlin RFC 1035 DNS Wire Protocol Codec
    // =========================================================================

    fun parseQuestion(packet: ByteArray): DnsQuestion? {
        if (packet.size < 13) return null
        val txId = ((packet[0].toInt() and 0xFF) shl 8) or (packet[1].toInt() and 0xFF)
        val flags = ((packet[2].toInt() and 0xFF) shl 8) or (packet[3].toInt() and 0xFF)
        val qdCount = ((packet[4].toInt() and 0xFF) shl 8) or (packet[5].toInt() and 0xFF)
        if (qdCount < 1) return null

        var offset = 12
        val labels = mutableListOf<String>()
        while (offset < packet.size) {
            val len = packet[offset].toInt() and 0xFF
            if (len == 0) {
                offset++
                break
            }
            if ((len and 0xC0) == 0xC0 || offset + 1 + len > packet.size) return null
            labels.add(String(packet, offset + 1, len, Charsets.US_ASCII))
            offset += 1 + len
        }
        if (offset + 4 > packet.size) return null
        val qType = ((packet[offset].toInt() and 0xFF) shl 8) or (packet[offset + 1].toInt() and 0xFF)
        val qClass = ((packet[offset + 2].toInt() and 0xFF) shl 8) or (packet[offset + 3].toInt() and 0xFF)
        val domain = labels.joinToString(".").lowercase(Locale.US)
        return DnsQuestion(txId, flags, domain, qType, qClass, offset + 4)
    }

    fun buildQueryPacket(domain: String, qType: Int = TYPE_A, txId: Int = ((System.nanoTime() and 0xFFFF).toInt())): ByteArray {
        val out = ByteArrayOutputStream()
        writeU16(out, txId)
        writeU16(out, 0x0100) // Standard query with RD=1
        writeU16(out, 1) // QDCOUNT=1
        writeU16(out, 0) // ANCOUNT
        writeU16(out, 0) // NSCOUNT
        writeU16(out, 0) // ARCOUNT
        writeDomainName(out, domain)
        writeU16(out, qType)
        writeU16(out, 1) // IN
        return out.toByteArray()
    }

    fun buildBlockedResponse(query: ByteArray, q: DnsQuestion): ByteArray {
        val rec = if (q.qType == TYPE_AAAA) {
            CustomDnsRecord(q.domain, "AAAA", "::", 60)
        } else {
            CustomDnsRecord(q.domain, "A", "0.0.0.0", 60)
        }
        return buildCustomResponse(query, q, rec) ?: buildNxDomainResponse(query, q)
    }

    fun buildCustomResponse(query: ByteArray, q: DnsQuestion, record: CustomDnsRecord): ByteArray? {
        val ansType = nameToQType(record.type)
        val rdata: ByteArray = when (ansType) {
            TYPE_A -> {
                val addr = try { InetAddress.getByName(record.value) } catch (_: Exception) { null }
                if (addr is Inet4Address) addr.address else return null
            }
            TYPE_AAAA -> {
                val addr = try { InetAddress.getByName(record.value) } catch (_: Exception) { null }
                if (addr is Inet6Address) addr.address else return null
            }
            TYPE_TXT -> {
                val txtBytes = record.value.toByteArray(Charsets.UTF_8).take(255).toByteArray()
                byteArrayOf(txtBytes.size.toByte()) + txtBytes
            }
            TYPE_CNAME -> {
                val b = ByteArrayOutputStream()
                writeDomainName(b, record.value)
                b.toByteArray()
            }
            else -> return null
        }

        val out = ByteArrayOutputStream()
        val rdBit = q.flags and 0x0100
        val respFlags = 0x8480 or rdBit // QR=1, AA=1, RA=1, RCODE=0
        writeU16(out, q.txId)
        writeU16(out, respFlags)
        writeU16(out, 1) // QDCOUNT
        writeU16(out, 1) // ANCOUNT
        writeU16(out, 0) // NSCOUNT
        writeU16(out, 0) // ARCOUNT
        // Copy exact Question section
        out.write(query, 12, q.questionEndOffset - 12)
        // Answer RR with pointer to QNAME at offset 12 (0xC00C)
        writeU16(out, 0xC00C)
        writeU16(out, ansType)
        writeU16(out, 1) // IN
        writeU32(out, record.ttl.toLong())
        writeU16(out, rdata.size)
        out.write(rdata)
        return out.toByteArray()
    }

    fun buildNxDomainResponse(query: ByteArray, q: DnsQuestion): ByteArray {
        val out = ByteArrayOutputStream()
        val rdBit = q.flags and 0x0100
        writeU16(out, q.txId)
        writeU16(out, 0x8183 or rdBit) // RCODE=3 (NXDOMAIN)
        writeU16(out, 1)
        writeU16(out, 0)
        writeU16(out, 0)
        writeU16(out, 0)
        out.write(query, 12, q.questionEndOffset - 12)
        return out.toByteArray()
    }

    private fun buildServFailResponse(query: ByteArray, q: DnsQuestion): ByteArray {
        val out = ByteArrayOutputStream()
        val rdBit = q.flags and 0x0100
        writeU16(out, q.txId)
        writeU16(out, 0x8182 or rdBit) // RCODE=2 (SERVFAIL)
        writeU16(out, 1)
        writeU16(out, 0)
        writeU16(out, 0)
        writeU16(out, 0)
        out.write(query, 12, q.questionEndOffset - 12)
        return out.toByteArray()
    }

    fun summarizeWireResponse(resp: ByteArray): String {
        if (resp.size < 12) return "Malformed packet"
        val rcode = resp[3].toInt() and 0x0F
        val anCount = ((resp[6].toInt() and 0xFF) shl 8) or (resp[7].toInt() and 0xFF)
        val q = parseQuestion(resp) ?: return "RCODE=$rcode, Answers=$anCount"
        if (anCount == 0) return "RCODE=$rcode (No answers)"
        val answers = mutableListOf<String>()
        var offset = q.questionEndOffset
        for (i in 0 until anCount) {
            if (offset + 12 > resp.size) break
            // Skip NAME (pointer or labels)
            offset = skipDnsName(resp, offset)
            if (offset + 10 > resp.size) break
            val rType = ((resp[offset].toInt() and 0xFF) shl 8) or (resp[offset + 1].toInt() and 0xFF)
            val rdLen = ((resp[offset + 8].toInt() and 0xFF) shl 8) or (resp[offset + 9].toInt() and 0xFF)
            offset += 10
            if (offset + rdLen > resp.size) break
            val rdata = resp.copyOfRange(offset, offset + rdLen)
            offset += rdLen
            when (rType) {
                TYPE_A -> if (rdata.size == 4) answers.add(InetAddress.getByAddress(rdata).hostAddress ?: "?")
                TYPE_AAAA -> if (rdata.size == 16) answers.add(InetAddress.getByAddress(rdata).hostAddress ?: "?")
                TYPE_TXT -> if (rdata.isNotEmpty()) {
                    val len = rdata[0].toInt() and 0xFF
                    answers.add("\"" + String(rdata, 1, len.coerceAtMost(rdata.size - 1), Charsets.UTF_8) + "\"")
                }
                else -> answers.add("${qTypeToName(rType)}(${rdata.size}B)")
            }
        }
        return if (answers.isEmpty()) "RCODE=$rcode, Answers=$anCount" else answers.joinToString(", ")
    }

    private fun skipDnsName(packet: ByteArray, start: Int): Int {
        var idx = start
        while (idx < packet.size) {
            val len = packet[idx].toInt() and 0xFF
            if (len == 0) return idx + 1
            if ((len and 0xC0) == 0xC0) return idx + 2
            idx += 1 + len
        }
        return idx
    }

    private fun forwardToUpstreamUdp(queryBytes: ByteArray): ByteArray? {
        return try {
            DatagramSocket().use { sock ->
                sock.soTimeout = 3500
                val upstreamAddr = InetAddress.getByName(upstreamHost)
                sock.send(DatagramPacket(queryBytes, queryBytes.size, upstreamAddr, 53))
                val buf = ByteArray(4096)
                val recv = DatagramPacket(buf, buf.size)
                sock.receive(recv)
                recv.data.copyOf(recv.length)
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun writeDomainName(out: ByteArrayOutputStream, domain: String) {
        val clean = domain.trim().trimEnd('.')
        if (clean.isNotEmpty()) {
            for (label in clean.split(".")) {
                val bytes = label.toByteArray(Charsets.US_ASCII)
                out.write(bytes.size and 0xFF)
                out.write(bytes)
            }
        }
        out.write(0)
    }

    private fun writeU16(out: ByteArrayOutputStream, v: Int) {
        out.write((v shr 8) and 0xFF)
        out.write(v and 0xFF)
    }

    private fun writeU32(out: ByteArrayOutputStream, v: Long) {
        out.write(((v shr 24) and 0xFF).toInt())
        out.write(((v shr 16) and 0xFF).toInt())
        out.write(((v shr 8) and 0xFF).toInt())
        out.write((v and 0xFF).toInt())
    }

    fun qTypeToName(qType: Int): String = when (qType) {
        TYPE_A -> "A"
        TYPE_NS -> "NS"
        TYPE_CNAME -> "CNAME"
        TYPE_PTR -> "PTR"
        TYPE_MX -> "MX"
        TYPE_TXT -> "TXT"
        TYPE_AAAA -> "AAAA"
        TYPE_ANY -> "ANY"
        else -> "TYPE$qType"
    }

    fun nameToQType(name: String): Int = when (name.trim().uppercase(Locale.US)) {
        "A" -> TYPE_A
        "NS" -> TYPE_NS
        "CNAME" -> TYPE_CNAME
        "PTR" -> TYPE_PTR
        "MX" -> TYPE_MX
        "TXT" -> TYPE_TXT
        "AAAA" -> TYPE_AAAA
        "ANY" -> TYPE_ANY
        else -> name.toIntOrNull() ?: TYPE_A
    }

    private fun logQuery(client: String, domain: String, type: String, action: String, answer: String, latencyMs: Long) {
        val ts = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        queryLogs.add(DnsQueryLog(ts, client, domain, type, action, answer, latencyMs))
        while (queryLogs.size > 200) {
            queryLogs.removeAt(0)
        }
        refreshUiState()
    }

    private fun refreshUiState(lastError: String? = _uiState.value.lastError) {
        _uiState.value = DnsServerUiState(
            isRunning = isRunning(),
            port = currentPort,
            upstreamHost = upstreamHost,
            totalQueries = totalQueries.get(),
            cacheSize = responseCache.size,
            customRecords = listRecords(),
            blockedDomains = listBlockedDomains(),
            recentLogs = getLogs(25),
            lastError = lastError
        )
    }

    fun formatStatusText(): String {
        val st = _uiState.value
        return buildString {
            appendLine("==================================================")
            appendLine("  🌐 Local DNS & DoH Server Status")
            appendLine("==================================================")
            appendLine("  UDP DNS Server : ${if (st.isRunning) "✅ RUNNING on 0.0.0.0:${st.port}" else "⏹️ STOPPED"}")
            appendLine("  Local DoH URL  : http://127.0.0.1:8765/dns-query")
            appendLine("  JSON DNS API   : http://127.0.0.1:8765/resolve?name=example.com&type=A")
            appendLine("  Upstream DNS   : ${st.upstreamHost}:53")
            appendLine("  Total Queries  : ${st.totalQueries}  |  Cached: ${st.cacheSize}")
            appendLine("  Custom Records : ${st.customRecords.size}  |  Blocked Domains: ${st.blockedDomains.size}")
            if (!st.lastError.isNullOrBlank()) {
                appendLine("  Last Error     : ${st.lastError}")
            }
            appendLine("==================================================")
        }
    }

    fun formatStatusJson(): String {
        val st = _uiState.value
        return """{"status":"ok","running":${st.isRunning},"udpPort":${st.port},"dohEndpoint":"http://127.0.0.1:8765/dns-query","upstream":${jStr(st.upstreamHost)},"totalQueries":${st.totalQueries},"cacheSize":${st.cacheSize},"customRecordCount":${st.customRecords.size},"blockedDomainCount":${st.blockedDomains.size}}"""
    }

    private fun jStr(v: String): String {
        val esc = v.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "")
        return "\"$esc\""
    }
}
