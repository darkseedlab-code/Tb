package com.example.model

import java.util.UUID

enum class InterceptAction {
    FORWARD,
    MODIFY,
    DROP
}

data class InterceptDecision(
    val action: InterceptAction,
    val modifiedStatusCode: Int? = null,
    val modifiedHeaders: Map<String, String>? = null,
    val modifiedBody: String? = null
)

data class InterceptRule(
    val id: String = "rule-${UUID.randomUUID().toString().take(6)}",
    val name: String,
    val urlPattern: String,
    val enabled: Boolean = true,
    val matchText: String = "",
    val replaceText: String = "",
    val overrideBody: String? = null,
    val overrideStatusCode: Int? = null,
    val overrideHeaders: Map<String, String> = emptyMap(),
    val hitCount: Int = 0
)

data class PendingIntercept(
    val id: String,
    val timestamp: Long = System.currentTimeMillis(),
    val method: String,
    val url: String,
    val requestHeaders: Map<String, String>,
    val statusCode: Int,
    val reasonPhrase: String,
    val mimeType: String,
    val encoding: String,
    val responseHeaders: Map<String, String>,
    val responseBody: String,
    val isBinary: Boolean = false,
    val source: String = "http" // "http" or "fetch/xhr"
)

data class TrafficRecord(
    val id: String,
    val timestamp: Long = System.currentTimeMillis(),
    val method: String,
    val url: String,
    val statusCode: Int,
    val mimeType: String,
    val contentLength: Int,
    val wasModified: Boolean = false,
    val wasDropped: Boolean = false,
    val matchedRuleName: String? = null,
    val requestHeaders: Map<String, String> = emptyMap(),
    val responseHeaders: Map<String, String> = emptyMap(),
    val responseBodyPreview: String = "",
    val durationMs: Long = 0L,
    val source: String = "http"
)

data class RepeaterResult(
    val success: Boolean,
    val url: String,
    val method: String,
    val statusCode: Int,
    val reasonPhrase: String,
    val responseHeaders: Map<String, String>,
    val responseBody: String,
    val durationMs: Long,
    val error: String? = null
)
