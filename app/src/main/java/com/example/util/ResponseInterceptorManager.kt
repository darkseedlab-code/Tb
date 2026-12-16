package com.example.util

import android.util.Log
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import com.example.model.InterceptAction
import com.example.model.InterceptDecision
import com.example.model.InterceptRule
import com.example.model.PendingIntercept
import com.example.model.RepeaterResult
import com.example.model.TrafficRecord
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.nio.charset.Charset
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Burp-Suite-style live HTTP response interceptor, Match & Replace engine,
 * traffic history logger, and session-aware request repeater for Termux Browser.
 */
object ResponseInterceptorManager {

    private const val TAG = "ResponseInterceptor"
    private const val MAX_HISTORY = 1000
    private const val MAX_PREVIEW_BYTES = 65_536
    private const val MAX_BODY_CAPTURE_BYTES = 2 * 1024 * 1024 // 2 MB cap
    private const val DEFAULT_INTERCEPT_TIMEOUT_SEC = 90L

    private val requestCounter = AtomicInteger(0)
    private val historyCounter = AtomicInteger(0)

    private val okHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .proxySelector(ProxifyBridgeManager.okHttpProxySelector)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    // StateFlows for UI & Termux API observation
    private val _isInterceptEnabled = MutableStateFlow(false)
    val isInterceptEnabled: StateFlow<Boolean> = _isInterceptEnabled.asStateFlow()

    private val _isTrafficCaptureEnabled = MutableStateFlow(false)
    val isTrafficCaptureEnabled: StateFlow<Boolean> = _isTrafficCaptureEnabled.asStateFlow()

    private val _scopeFilter = MutableStateFlow("")
    val scopeFilter: StateFlow<String> = _scopeFilter.asStateFlow()

    private val _interceptTextOnly = MutableStateFlow(true)
    val interceptTextOnly: StateFlow<Boolean> = _interceptTextOnly.asStateFlow()

    private val _rules = MutableStateFlow<List<InterceptRule>>(emptyList())
    val rules: StateFlow<List<InterceptRule>> = _rules.asStateFlow()

    private val _pendingIntercepts = MutableStateFlow<List<PendingIntercept>>(emptyList())
    val pendingIntercepts: StateFlow<List<PendingIntercept>> = _pendingIntercepts.asStateFlow()

    private val _trafficHistory = MutableStateFlow<List<TrafficRecord>>(emptyList())
    val trafficHistory: StateFlow<List<TrafficRecord>> = _trafficHistory.asStateFlow()

    private class PendingSlot(
        val item: PendingIntercept,
        val latch: CountDownLatch = CountDownLatch(1),
        @Volatile var decision: InterceptDecision? = null
    )

    private val pendingSlots = ConcurrentHashMap<String, PendingSlot>()

    // --- Configuration controls ---

    fun setInterceptEnabled(enabled: Boolean) {
        _isInterceptEnabled.value = enabled
        if (!enabled) {
            // Release all waiting requests immediately so WebView never hangs
            forwardAllPending()
        }
    }

    fun setTrafficCaptureEnabled(enabled: Boolean) {
        _isTrafficCaptureEnabled.value = enabled
    }

    fun setScopeFilter(scope: String) {
        _scopeFilter.value = scope.trim()
    }

    fun setInterceptTextOnly(textOnly: Boolean) {
        _interceptTextOnly.value = textOnly
    }

    fun shouldRunJsHook(): Boolean {
        return _isInterceptEnabled.value ||
            _isTrafficCaptureEnabled.value ||
            _rules.value.any { it.enabled }
    }

    // --- Rules CRUD ---

    fun addRule(rule: InterceptRule): InterceptRule {
        _rules.update { listOf(rule) + it }
        return rule
    }

    fun deleteRule(id: String): Boolean {
        var removed = false
        _rules.update { list ->
            val filtered = list.filterNot { it.id == id }
            removed = filtered.size != list.size
            filtered
        }
        return removed
    }

    fun clearRules() {
        _rules.value = emptyList()
    }

    fun toggleRule(id: String, enabled: Boolean? = null): Boolean {
        var found = false
        _rules.update { list ->
            list.map { rule ->
                if (rule.id == id) {
                    found = true
                    rule.copy(enabled = enabled ?: !rule.enabled)
                } else rule
            }
        }
        return found
    }

    private fun incrementRuleHit(ruleId: String) {
        _rules.update { list ->
            list.map { if (it.id == ruleId) it.copy(hitCount = it.hitCount + 1) else it }
        }
    }

    // --- Pending queue controls (called from Termux HTTP API or In-App UI) ---

    fun getPendingById(id: String?): PendingIntercept? {
        val current = _pendingIntercepts.value
        if (current.isEmpty()) return null
        return if (id.isNullOrBlank()) current.first() else current.find { it.id == id }
    }

    fun resolvePending(
        id: String?,
        action: InterceptAction,
        modifiedStatusCode: Int? = null,
        modifiedHeaders: Map<String, String>? = null,
        modifiedBody: String? = null
    ): PendingIntercept? {
        val target = getPendingById(id) ?: return null
        val slot = pendingSlots.remove(target.id) ?: return null
        slot.decision = InterceptDecision(
            action = action,
            modifiedStatusCode = modifiedStatusCode,
            modifiedHeaders = modifiedHeaders,
            modifiedBody = modifiedBody
        )
        _pendingIntercepts.update { list -> list.filterNot { it.id == target.id } }
        slot.latch.countDown()
        return target
    }

    fun forwardAllPending(): Int {
        val ids = pendingSlots.keys.toList()
        var count = 0
        for (id in ids) {
            val slot = pendingSlots.remove(id)
            if (slot != null) {
                slot.decision = InterceptDecision(action = InterceptAction.FORWARD)
                slot.latch.countDown()
                count++
            }
        }
        _pendingIntercepts.value = emptyList()
        return count
    }

    // --- History controls ---

    fun clearTrafficHistory() {
        _trafficHistory.value = emptyList()
    }

    fun getTrafficById(id: String): TrafficRecord? {
        return _trafficHistory.value.find { it.id == id }
    }

    private fun recordTraffic(record: TrafficRecord) {
        _trafficHistory.update { list ->
            (listOf(record) + list).take(MAX_HISTORY)
        }
    }

    // --- URL Matching & Rule Engine ---

    fun matchesUrlPattern(url: String, pattern: String): Boolean {
        val trimmed = pattern.trim()
        if (trimmed.isEmpty() || trimmed == "*") return true
        val lowerUrl = url.lowercase()
        val lowerPattern = trimmed.lowercase()

        // Support wildcard '*' matching
        if (lowerPattern.contains("*")) {
            val regexStr = lowerPattern
                .split("*")
                .joinToString(".*") { Regex.escape(it) }
            return try {
                Regex(regexStr, RegexOption.IGNORE_CASE).containsMatchIn(lowerUrl)
            } catch (_: Exception) {
                lowerUrl.contains(lowerPattern.replace("*", ""))
            }
        }

        // Plain substring match (fast and intuitive for bug hunters)
        return lowerUrl.contains(lowerPattern)
    }

    fun isStaticAssetUrl(url: String): Boolean {
        val cleanPath = url.substringBefore("?").substringBefore("#").lowercase()
        val staticExts = listOf(
            ".png", ".jpg", ".jpeg", ".gif", ".webp", ".svg", ".ico", ".bmp",
            ".woff", ".woff2", ".ttf", ".eot", ".otf",
            ".mp4", ".webm", ".mp3", ".wav", ".ogg", ".avi", ".mov",
            ".css", ".map"
        )
        return staticExts.any { cleanPath.endsWith(it) }
    }

    fun isTextMimeType(mimeType: String): Boolean {
        val lower = mimeType.lowercase()
        return lower.startsWith("text/") ||
            lower.contains("json") ||
            lower.contains("javascript") ||
            lower.contains("ecmascript") ||
            lower.contains("xml") ||
            lower.contains("html") ||
            lower.contains("x-www-form-urlencoded")
    }

    data class RuleApplicationResult(
        val statusCode: Int,
        val headers: Map<String, String>,
        val body: String,
        val wasModified: Boolean,
        val matchedRuleNames: List<String>
    )

    fun applyRulesToResponse(
        url: String,
        initialStatusCode: Int,
        initialHeaders: Map<String, String>,
        initialBody: String
    ): RuleApplicationResult {
        val activeRules = _rules.value.filter { it.enabled && matchesUrlPattern(url, it.urlPattern) }
        if (activeRules.isEmpty()) {
            return RuleApplicationResult(
                statusCode = initialStatusCode,
                headers = initialHeaders,
                body = initialBody,
                wasModified = false,
                matchedRuleNames = emptyList()
            )
        }

        var currentStatus = initialStatusCode
        val currentHeaders = initialHeaders.toMutableMap()
        var currentBody = initialBody
        var modified = false
        val matchedNames = mutableListOf<String>()

        for (rule in activeRules) {
            var ruleChangedSomething = false

            if (rule.overrideStatusCode != null && rule.overrideStatusCode in 100..599) {
                currentStatus = rule.overrideStatusCode
                ruleChangedSomething = true
            }

            if (rule.overrideHeaders.isNotEmpty()) {
                for ((k, v) in rule.overrideHeaders) {
                    currentHeaders[k] = v
                }
                ruleChangedSomething = true
            }

            if (rule.overrideBody != null) {
                currentBody = rule.overrideBody
                ruleChangedSomething = true
            } else if (rule.matchText.isNotEmpty() && currentBody.contains(rule.matchText)) {
                currentBody = currentBody.replace(rule.matchText, rule.replaceText)
                ruleChangedSomething = true
            }

            if (ruleChangedSomething) {
                modified = true
                matchedNames.add(rule.name)
                incrementRuleHit(rule.id)
            }
        }

        return RuleApplicationResult(
            statusCode = currentStatus,
            headers = currentHeaders,
            body = currentBody,
            wasModified = modified,
            matchedRuleNames = matchedNames
        )
    }

    // --- Live Pause & Wait Engine (shared by WebView HTTP & JS Fetch Bridge) ---

    data class ProcessedResponse(
        val statusCode: Int,
        val reasonPhrase: String,
        val headers: Map<String, String>,
        val body: String,
        val wasModified: Boolean,
        val wasDropped: Boolean,
        val matchedRuleName: String?
    )

    fun processLiveResponse(
        url: String,
        method: String,
        requestHeaders: Map<String, String>,
        statusCode: Int,
        reasonPhrase: String,
        mimeType: String,
        encoding: String,
        responseHeaders: Map<String, String>,
        responseBody: String,
        isBinary: Boolean,
        source: String,
        startTimeMs: Long,
        timeoutSec: Long = DEFAULT_INTERCEPT_TIMEOUT_SEC
    ): ProcessedResponse {
        // 1. First apply automatic Match & Replace / Override rules
        val afterRules = if (!isBinary) {
            applyRulesToResponse(url, statusCode, responseHeaders, responseBody)
        } else {
            // Still allow status/header rules on binary responses
            val headerRules = _rules.value.filter { it.enabled && matchesUrlPattern(url, it.urlPattern) }
            if (headerRules.isEmpty()) {
                RuleApplicationResult(statusCode, responseHeaders, responseBody, false, emptyList())
            } else {
                applyRulesToResponse(url, statusCode, responseHeaders, responseBody)
            }
        }

        var finalStatus = afterRules.statusCode
        var finalHeaders = afterRules.headers.toMutableMap()
        var finalBody = afterRules.body
        var wasModified = afterRules.wasModified
        var wasDropped = false
        val matchedRuleName = afterRules.matchedRuleNames.joinToString(", ").ifBlank { null }

        // 2. Check if Live Intercept Pause Mode should hold this response for manual editing
        val scope = _scopeFilter.value
        val inScope = scope.isBlank() || matchesUrlPattern(url, scope)
        val passesTypeFilter = !_interceptTextOnly.value || (!isBinary && isTextMimeType(mimeType))

        if (_isInterceptEnabled.value && inScope && passesTypeFilter) {
            val reqId = "req-${requestCounter.incrementAndGet()}"
            val pendingItem = PendingIntercept(
                id = reqId,
                method = method,
                url = url,
                requestHeaders = requestHeaders,
                statusCode = finalStatus,
                reasonPhrase = reasonPhrase.ifBlank { httpReasonPhrase(finalStatus) },
                mimeType = mimeType,
                encoding = encoding,
                responseHeaders = finalHeaders.toMap(),
                responseBody = finalBody,
                isBinary = isBinary,
                source = source
            )
            val slot = PendingSlot(pendingItem)
            pendingSlots[reqId] = slot
            _pendingIntercepts.update { it + pendingItem }

            // Wait on background IO/JavaBridge thread until Termux CLI or UI resolves it (or timeout)
            val resolved = try {
                slot.latch.await(timeoutSec, TimeUnit.SECONDS)
            } catch (_: InterruptedException) {
                false
            }

            if (!resolved) {
                pendingSlots.remove(reqId)
                _pendingIntercepts.update { list -> list.filterNot { it.id == reqId } }
            }

            val decision = slot.decision
            if (decision != null) {
                when (decision.action) {
                    InterceptAction.DROP -> {
                        wasDropped = true
                        wasModified = true
                        finalStatus = 403
                        finalBody = ""
                    }
                    InterceptAction.MODIFY -> {
                        wasModified = true
                        if (decision.modifiedStatusCode != null && decision.modifiedStatusCode in 100..599) {
                            finalStatus = decision.modifiedStatusCode
                        }
                        if (decision.modifiedHeaders != null) {
                            finalHeaders.putAll(decision.modifiedHeaders)
                        }
                        if (decision.modifiedBody != null) {
                            finalBody = decision.modifiedBody
                        }
                    }
                    InterceptAction.FORWARD -> {
                        // Keep current (post-rules) response
                    }
                }
            }
        }

        val duration = System.currentTimeMillis() - startTimeMs

        // 3. Record into HTTP Traffic History when capture, intercept, or modification occurred
        if (_isTrafficCaptureEnabled.value || _isInterceptEnabled.value || wasModified || wasDropped) {
            val histId = "tx-${historyCounter.incrementAndGet()}"
            recordTraffic(
                TrafficRecord(
                    id = histId,
                    method = method,
                    url = url,
                    statusCode = finalStatus,
                    mimeType = mimeType,
                    contentLength = finalBody.toByteArray(Charsets.UTF_8).size,
                    wasModified = wasModified,
                    wasDropped = wasDropped,
                    matchedRuleName = matchedRuleName,
                    requestHeaders = requestHeaders,
                    responseHeaders = finalHeaders.toMap(),
                    responseBodyPreview = if (isBinary) "[binary: $mimeType]" else finalBody.take(MAX_PREVIEW_BYTES),
                    durationMs = duration,
                    source = source
                )
            )
        }

        return ProcessedResponse(
            statusCode = finalStatus,
            reasonPhrase = httpReasonPhrase(finalStatus),
            headers = finalHeaders,
            body = finalBody,
            wasModified = wasModified,
            wasDropped = wasDropped,
            matchedRuleName = matchedRuleName
        )
    }

    // --- WebView shouldInterceptRequest Hook ---

    /**
     * Intercepts WebView HTTP requests when Live Intercept, Traffic Capture, or Rewrite Rules are active.
     * Returns null when nothing needs interception (zero overhead in normal browsing).
     */
    fun interceptWebViewRequest(request: WebResourceRequest?): WebResourceResponse? {
        if (request == null) return null
        val url = request.url?.toString() ?: return null

        // Never intercept non-HTTP or local Termux HTTP server traffic
        if (!url.startsWith("http://", ignoreCase = true) && !url.startsWith("https://", ignoreCase = true)) {
            return null
        }
        val host = request.url?.host?.lowercase() ?: ""
        if (host == "127.0.0.1" || host == "localhost") {
            return null
        }

        val method = request.method?.uppercase() ?: "GET"
        val matchingRules = _rules.value.filter { it.enabled && matchesUrlPattern(url, it.urlPattern) }
        val hasMockOverrideRule = matchingRules.any { it.overrideBody != null }

        // Check if we need to intercept this request at all
        val scope = _scopeFilter.value
        val inScope = scope.isBlank() || matchesUrlPattern(url, scope)
        val shouldPause = _isInterceptEnabled.value && inScope && (!_interceptTextOnly.value || !isStaticAssetUrl(url))
        val shouldCapture = _isTrafficCaptureEnabled.value && inScope && !isStaticAssetUrl(url)

        if (!shouldPause && !shouldCapture && matchingRules.isEmpty()) {
            return null
        }

        // For POST/PUT/PATCH without an explicit full-body mock rule, let WebView + JS Fetch/XHR Bridge handle it
        // because Android WebResourceRequest does not provide POST body bytes!
        if (method !in listOf("GET", "HEAD") && !hasMockOverrideRule) {
            return null
        }

        val startTime = System.currentTimeMillis()
        val reqHeaders = request.requestHeaders ?: emptyMap()

        // Short-circuit mock response if a rule provides full overrideBody without hitting network
        if (hasMockOverrideRule && !shouldPause) {
            val mockResult = applyRulesToResponse(url, 200, mapOf("Content-Type" to "text/html; charset=utf-8"), "")
            val bodyBytes = mockResult.body.toByteArray(Charsets.UTF_8)
            val contentType = mockResult.headers.entries.firstOrNull { it.key.equals("content-type", true) }?.value
                ?: guessMimeType(url)
            val mimeType = contentType.substringBefore(";").trim().ifBlank { "text/plain" }
            val cleanHeaders = sanitizeResponseHeaders(mockResult.headers, bodyBytes.size)
            val histId = "tx-${historyCounter.incrementAndGet()}"
            recordTraffic(
                TrafficRecord(
                    id = histId,
                    method = method,
                    url = url,
                    statusCode = mockResult.statusCode,
                    mimeType = mimeType,
                    contentLength = bodyBytes.size,
                    wasModified = true,
                    matchedRuleName = mockResult.matchedRuleNames.joinToString(", "),
                    requestHeaders = reqHeaders,
                    responseHeaders = cleanHeaders,
                    responseBodyPreview = mockResult.body.take(MAX_PREVIEW_BYTES),
                    durationMs = System.currentTimeMillis() - startTime,
                    source = "mock-rule"
                )
            )
            return WebResourceResponse(
                mimeType,
                "UTF-8",
                mockResult.statusCode,
                httpReasonPhrase(mockResult.statusCode),
                cleanHeaders,
                ByteArrayInputStream(bodyBytes)
            )
        }

        return try {
            val reqBuilder = Request.Builder().url(url)
            if (method == "HEAD") {
                reqBuilder.head()
            } else {
                reqBuilder.get()
            }

            // Copy WebView request headers (skip Accept-Encoding so OkHttp handles transparent gzip cleanly)
            for ((k, v) in reqHeaders) {
                if (!k.equals("Accept-Encoding", ignoreCase = true) && !k.equals("Host", ignoreCase = true)) {
                    try {
                        reqBuilder.header(k, v)
                    } catch (_: Exception) {}
                }
            }

            // Sync WebView session cookies into OkHttp request
            val cookieStr = try {
                CookieManager.getInstance().getCookie(url)
            } catch (_: Exception) {
                null
            }
            if (!cookieStr.isNullOrBlank()) {
                reqBuilder.header("Cookie", cookieStr)
            }

            okHttpClient.newCall(reqBuilder.build()).execute().use { response ->
                val statusCode = response.code
                val reason = response.message.ifBlank { httpReasonPhrase(statusCode) }
                val rawHeaders = LinkedHashMap<String, String>()

                // Sync Set-Cookie back to WebView CookieManager
                val setCookies = response.headers("Set-Cookie")
                if (setCookies.isNotEmpty()) {
                    try {
                        val cm = CookieManager.getInstance()
                        for (sc in setCookies) {
                            cm.setCookie(url, sc)
                        }
                        cm.flush()
                    } catch (_: Exception) {}
                }

                for (i in 0 until response.headers.size) {
                    val name = response.headers.name(i)
                    val value = response.headers.value(i)
                    if (!name.equals("Content-Encoding", true) &&
                        !name.equals("Transfer-Encoding", true) &&
                        !name.equals("Content-Length", true)
                    ) {
                        rawHeaders[name] = value
                    }
                }

                val contentTypeHeader = response.header("Content-Type") ?: guessMimeType(url)
                val mimeType = contentTypeHeader.substringBefore(";").trim().ifBlank { "text/plain" }
                val charsetName = extractCharset(contentTypeHeader) ?: "UTF-8"
                val isText = isTextMimeType(mimeType)

                val rawBytes = response.body?.bytes() ?: ByteArray(0)
                val isBinary = !isText || rawBytes.size > MAX_BODY_CAPTURE_BYTES
                val bodyText = if (isBinary) {
                    ""
                } else {
                    try {
                        String(rawBytes, Charset.forName(charsetName))
                    } catch (_: Exception) {
                        String(rawBytes, Charsets.UTF_8)
                    }
                }

                val processed = processLiveResponse(
                    url = url,
                    method = method,
                    requestHeaders = reqHeaders,
                    statusCode = statusCode,
                    reasonPhrase = reason,
                    mimeType = mimeType,
                    encoding = charsetName,
                    responseHeaders = rawHeaders,
                    responseBody = bodyText,
                    isBinary = isBinary,
                    source = "http",
                    startTimeMs = startTime
                )

                if (processed.wasDropped) {
                    return WebResourceResponse(
                        "text/plain",
                        "UTF-8",
                        403,
                        "Dropped by Termux Interceptor",
                        mapOf("X-TBrowser-Action" to "dropped"),
                        ByteArrayInputStream("Request dropped by Termux Live Interceptor".toByteArray(Charsets.UTF_8))
                    )
                }

                val outputBytes = if (isBinary && !processed.wasModified) {
                    rawBytes
                } else {
                    processed.body.toByteArray(Charsets.UTF_8)
                }
                val finalHeaders = sanitizeResponseHeaders(processed.headers, outputBytes.size)

                WebResourceResponse(
                    mimeType,
                    if (isBinary && !processed.wasModified) charsetName else "UTF-8",
                    processed.statusCode,
                    processed.reasonPhrase,
                    finalHeaders,
                    ByteArrayInputStream(outputBytes)
                )
            }
        } catch (e: Exception) {
            Log.w(TAG, "Interception fallback to native WebView for $url: ${e.message}")
            null
        }
    }

    // --- Live Repeater (Burp Repeater style with live browser session cookies) ---

    fun executeRepeaterRequest(
        method: String,
        url: String,
        headers: Map<String, String> = emptyMap(),
        body: String? = null,
        useBrowserCookies: Boolean = true
    ): RepeaterResult {
        val start = System.currentTimeMillis()
        val normalizedUrl = if (url.startsWith("http://", true) || url.startsWith("https://", true)) {
            url.trim()
        } else {
            "https://${url.trim()}"
        }
        val upperMethod = method.uppercase().ifBlank { "GET" }

        return try {
            val builder = Request.Builder().url(normalizedUrl)
            var contentType = "application/json"

            for ((k, v) in headers) {
                if (k.equals("Content-Type", ignoreCase = true)) {
                    contentType = v
                }
                if (!k.equals("Host", true)) {
                    builder.header(k, v)
                }
            }

            if (useBrowserCookies && !headers.keys.any { it.equals("Cookie", true) }) {
                val browserCookies = try {
                    CookieManager.getInstance().getCookie(normalizedUrl)
                } catch (_: Exception) {
                    null
                }
                if (!browserCookies.isNullOrBlank()) {
                    builder.header("Cookie", browserCookies)
                }
            }

            val reqBody = when (upperMethod) {
                "GET", "HEAD" -> null
                else -> (body ?: "").toRequestBody(contentType.toMediaTypeOrNull())
            }
            builder.method(upperMethod, reqBody)

            okHttpClient.newCall(builder.build()).execute().use { resp ->
                val respBody = resp.body?.string() ?: ""
                val respHeaders = LinkedHashMap<String, String>()
                for (i in 0 until resp.headers.size) {
                    respHeaders[resp.headers.name(i)] = resp.headers.value(i)
                }
                val duration = System.currentTimeMillis() - start

                recordTraffic(
                    TrafficRecord(
                        id = "tx-${historyCounter.incrementAndGet()}",
                        method = upperMethod,
                        url = normalizedUrl,
                        statusCode = resp.code,
                        mimeType = (resp.header("Content-Type") ?: "text/plain").substringBefore(";").trim(),
                        contentLength = respBody.toByteArray(Charsets.UTF_8).size,
                        requestHeaders = headers,
                        responseHeaders = respHeaders,
                        responseBodyPreview = respBody.take(MAX_PREVIEW_BYTES),
                        durationMs = duration,
                        source = "repeater"
                    )
                )

                RepeaterResult(
                    success = true,
                    url = normalizedUrl,
                    method = upperMethod,
                    statusCode = resp.code,
                    reasonPhrase = resp.message.ifBlank { httpReasonPhrase(resp.code) },
                    responseHeaders = respHeaders,
                    responseBody = respBody,
                    durationMs = duration
                )
            }
        } catch (e: Exception) {
            RepeaterResult(
                success = false,
                url = normalizedUrl,
                method = upperMethod,
                statusCode = 0,
                reasonPhrase = "Error",
                responseHeaders = emptyMap(),
                responseBody = "",
                durationMs = System.currentTimeMillis() - start,
                error = e.message ?: "Request failed"
            )
        }
    }

    // --- JavaScript Fetch / XHR Bridge for POST / PUT / PATCH JSON API Response Modification ---

    class TermuxProxyJsBridge {
        @JavascriptInterface
        fun isActive(): Boolean = shouldRunJsHook()

        @JavascriptInterface
        fun interceptApiResponse(
            url: String,
            method: String,
            statusCode: Int,
            mimeType: String,
            headersJson: String,
            responseBody: String
        ): String {
            val start = System.currentTimeMillis()
            val parsedHeaders = mutableMapOf<String, String>()
            try {
                if (headersJson.isNotBlank()) {
                    val obj = JSONObject(headersJson)
                    val keys = obj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        parsedHeaders[k] = obj.optString(k, "")
                    }
                }
            } catch (_: Exception) {}

            val processed = processLiveResponse(
                url = url,
                method = method.uppercase(),
                requestHeaders = emptyMap(),
                statusCode = statusCode,
                reasonPhrase = httpReasonPhrase(statusCode),
                mimeType = mimeType.ifBlank { "application/json" },
                encoding = "UTF-8",
                responseHeaders = parsedHeaders,
                responseBody = responseBody,
                isBinary = false,
                source = "fetch/xhr",
                startTimeMs = start
            )

            return JSONObject().apply {
                put("dropped", processed.wasDropped)
                put("modified", processed.wasModified)
                put("status", processed.statusCode)
                put("body", processed.body)
                put("headers", JSONObject(processed.headers as Map<*, *>))
            }.toString()
        }
    }

    /**
     * Lightweight JS hook injected into WebView pages so POST / PUT / PATCH / DELETE
     * fetch() and XMLHttpRequest responses can ALSO be intercepted and modified live from Termux!
     */
    val FETCH_XHR_HOOK_JS: String = """
        (function() {
            if (window.__tbrowserProxyHooked) return;
            window.__tbrowserProxyHooked = true;
            if (!window.TermuxProxyBridge) return;

            var origFetch = window.fetch;
            if (origFetch) {
                window.fetch = function(input, init) {
                    var reqUrl = (typeof input === 'string') ? input : (input && input.url ? input.url : '');
                    var method = ((init && init.method) || (input && input.method) || 'GET').toUpperCase();
                    return origFetch.apply(this, arguments).then(function(resp) {
                        try {
                            if (!window.TermuxProxyBridge || !window.TermuxProxyBridge.isActive()) return resp;
                            if (method === 'GET' || method === 'HEAD') return resp;
                            var ct = resp.headers.get('content-type') || 'text/plain';
                            var cloned = resp.clone();
                            return cloned.text().then(function(bodyText) {
                                var hdrs = {};
                                resp.headers.forEach(function(v, k) { hdrs[k] = v; });
                                var fullUrl = reqUrl;
                                try { fullUrl = new URL(reqUrl, window.location.href).href; } catch(e) {}
                                var resStr = window.TermuxProxyBridge.interceptApiResponse(
                                    fullUrl, method, resp.status, ct.split(';')[0].trim(),
                                    JSON.stringify(hdrs), bodyText
                                );
                                var res = JSON.parse(resStr);
                                if (res.dropped) {
                                    return Promise.reject(new TypeError('Dropped by Termux Interceptor'));
                                }
                                if (res.modified) {
                                    var newHeaders = new Headers(res.headers || hdrs);
                                    return new Response(res.body, {
                                        status: res.status || resp.status,
                                        statusText: resp.statusText,
                                        headers: newHeaders
                                    });
                                }
                                return resp;
                            });
                        } catch(e) {
                            return resp;
                        }
                    });
                };
            }

            var origOpen = XMLHttpRequest.prototype.open;
            var origSend = XMLHttpRequest.prototype.send;
            XMLHttpRequest.prototype.open = function(method, url) {
                this.__tbMethod = (method || 'GET').toUpperCase();
                this.__tbUrl = url || '';
                return origOpen.apply(this, arguments);
            };
            XMLHttpRequest.prototype.send = function() {
                var xhr = this;
                xhr.addEventListener('readystatechange', function() {
                    if (xhr.readyState === 4 && window.TermuxProxyBridge && window.TermuxProxyBridge.isActive()) {
                        if (xhr.__tbMethod && xhr.__tbMethod !== 'GET' && xhr.__tbMethod !== 'HEAD') {
                            try {
                                var fullUrl = xhr.__tbUrl;
                                try { fullUrl = new URL(xhr.__tbUrl, window.location.href).href; } catch(e) {}
                                var ct = xhr.getResponseHeader('content-type') || 'text/plain';
                                var resStr = window.TermuxProxyBridge.interceptApiResponse(
                                    fullUrl, xhr.__tbMethod, xhr.status || 200, ct.split(';')[0].trim(),
                                    '{}', String(xhr.responseText || '')
                                );
                                var res = JSON.parse(resStr);
                                if (res.modified) {
                                    Object.defineProperty(xhr, 'responseText', { value: res.body, configurable: true });
                                    Object.defineProperty(xhr, 'response', { value: res.body, configurable: true });
                                    Object.defineProperty(xhr, 'status', { value: res.status || xhr.status, configurable: true });
                                }
                            } catch(e) {}
                        }
                    }
                });
                return origSend.apply(this, arguments);
            };
        })();
    """.trimIndent()

    // --- Helpers ---

    private fun sanitizeResponseHeaders(headers: Map<String, String>, contentLength: Int): Map<String, String> {
        val clean = LinkedHashMap<String, String>()
        for ((k, v) in headers) {
            if (!k.equals("Content-Encoding", true) &&
                !k.equals("Transfer-Encoding", true) &&
                !k.equals("Content-Length", true)
            ) {
                clean[k] = v
            }
        }
        clean["Content-Length"] = contentLength.toString()
        return clean
    }

    private fun extractCharset(contentType: String): String? {
        val regex = Regex("charset=([A-Za-z0-9_\\-]+)", RegexOption.IGNORE_CASE)
        return regex.find(contentType)?.groupValues?.getOrNull(1)
    }

    private fun guessMimeType(url: String): String {
        val clean = url.substringBefore("?").lowercase()
        return when {
            clean.endsWith(".json") -> "application/json"
            clean.endsWith(".js") || clean.endsWith(".mjs") -> "application/javascript"
            clean.endsWith(".css") -> "text/css"
            clean.endsWith(".xml") -> "application/xml"
            clean.endsWith(".svg") -> "image/svg+xml"
            clean.endsWith(".png") -> "image/png"
            clean.endsWith(".jpg") || clean.endsWith(".jpeg") -> "image/jpeg"
            else -> "text/html"
        }
    }

    fun httpReasonPhrase(code: Int): String = when (code) {
        200 -> "OK"
        201 -> "Created"
        204 -> "No Content"
        301 -> "Moved Permanently"
        302 -> "Found"
        304 -> "Not Modified"
        400 -> "Bad Request"
        401 -> "Unauthorized"
        403 -> "Forbidden"
        404 -> "Not Found"
        405 -> "Method Not Allowed"
        429 -> "Too Many Requests"
        500 -> "Internal Server Error"
        502 -> "Bad Gateway"
        503 -> "Service Unavailable"
        else -> "HTTP $code"
    }

    fun getStatusSummaryJson(): JSONObject {
        return JSONObject().apply {
            put("status", "ok")
            put("interceptEnabled", _isInterceptEnabled.value)
            put("trafficCaptureEnabled", _isTrafficCaptureEnabled.value)
            put("scopeFilter", _scopeFilter.value)
            put("textOnly", _interceptTextOnly.value)
            put("pendingCount", _pendingIntercepts.value.size)
            put("rulesCount", _rules.value.size)
            put("activeRulesCount", _rules.value.count { it.enabled })
            put("historyCount", _trafficHistory.value.size)
        }
    }
}
