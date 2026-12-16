package com.example.server

import com.example.model.InterceptAction
import com.example.model.InterceptRule
import com.example.util.ResponseInterceptorManager
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class RouteReply(
    val statusCode: Int = 200,
    val contentType: String = "application/json; charset=utf-8",
    val body: String,
    val summary: String,
    val isSuccess: Boolean = true
)

/**
 * Handles all Burp-Suite-style HTTP endpoints for TermuxHttpServer:
 * /intercept/..., /traffic/..., and /repeater.
 */
object InterceptRouteHandler {

    fun canHandle(path: String): Boolean {
        return path.startsWith("/intercept") ||
            path.startsWith("/traffic") ||
            path == "/repeater" ||
            path == "/repeat"
    }

    fun handle(
        method: String,
        path: String,
        queryParams: Map<String, String>,
        payload: String?
    ): RouteReply {
        return when (path) {
            "/intercept", "/intercept/status" -> {
                val json = ResponseInterceptorManager.getStatusSummaryJson()
                if (queryParams["format"] == "text") {
                    val text = buildString {
                        appendLine("==================================================")
                        appendLine("  ⚡ Termux Browser Live Response Interceptor")
                        appendLine("==================================================")
                        appendLine("  Live Intercept : ${if (json.getBoolean("interceptEnabled")) "ON (PAUSING)" else "OFF"}")
                        appendLine("  Traffic Capture: ${if (json.getBoolean("trafficCaptureEnabled")) "ON" else "OFF"}")
                        appendLine("  Scope Filter   : ${json.optString("scopeFilter").ifBlank { "* (All URLs)" }}")
                        appendLine("  Text/API Only  : ${json.getBoolean("textOnly")}")
                        appendLine("  Paused Queue   : ${json.getInt("pendingCount")}")
                        appendLine("  Rewrite Rules  : ${json.getInt("activeRulesCount")} active / ${json.getInt("rulesCount")} total")
                        appendLine("  HTTP History   : ${json.getInt("historyCount")} captured")
                        appendLine("==================================================")
                    }
                    RouteReply(200, "text/plain; charset=utf-8", text, "Intercept status (text)")
                } else {
                    RouteReply(200, "application/json; charset=utf-8", json.toString(2), "Intercept status")
                }
            }

            "/intercept/on" -> {
                val scope = queryParams["scope"] ?: extractField(payload, "scope")
                val textOnly = queryParams["textOnly"]?.toBooleanStrictOrNull()
                    ?: extractField(payload, "textOnly")?.toBooleanStrictOrNull()
                if (scope != null) ResponseInterceptorManager.setScopeFilter(scope)
                if (textOnly != null) ResponseInterceptorManager.setInterceptTextOnly(textOnly)
                ResponseInterceptorManager.setInterceptEnabled(true)
                val resp = ResponseInterceptorManager.getStatusSummaryJson().apply {
                    put("message", "Live response interception ENABLED. Matching responses will pause until forwarded/modified.")
                }
                RouteReply(200, "application/json; charset=utf-8", resp.toString(2), "Intercept ON (scope=${ResponseInterceptorManager.scopeFilter.value})")
            }

            "/intercept/off" -> {
                ResponseInterceptorManager.setInterceptEnabled(false)
                val resp = ResponseInterceptorManager.getStatusSummaryJson().apply {
                    put("message", "Live response interception DISABLED. All paused responses forwarded.")
                }
                RouteReply(200, "application/json; charset=utf-8", resp.toString(2), "Intercept OFF")
            }

            "/intercept/toggle" -> {
                val enabled = queryParams["enabled"]?.toBooleanStrictOrNull()
                    ?: extractField(payload, "enabled")?.toBooleanStrictOrNull()
                    ?: !ResponseInterceptorManager.isInterceptEnabled.value
                val scope = queryParams["scope"] ?: extractField(payload, "scope")
                if (scope != null) ResponseInterceptorManager.setScopeFilter(scope)
                ResponseInterceptorManager.setInterceptEnabled(enabled)
                val resp = ResponseInterceptorManager.getStatusSummaryJson()
                RouteReply(200, "application/json; charset=utf-8", resp.toString(2), "Intercept toggled: $enabled")
            }

            "/intercept/scope" -> {
                val scope = queryParams["scope"] ?: extractField(payload, "scope") ?: ""
                ResponseInterceptorManager.setScopeFilter(scope)
                val resp = ResponseInterceptorManager.getStatusSummaryJson()
                RouteReply(200, "application/json; charset=utf-8", resp.toString(2), "Scope set: '$scope'")
            }

            "/intercept/pending" -> {
                val list = ResponseInterceptorManager.pendingIntercepts.value
                if (queryParams["format"] == "text") {
                    val text = if (list.isEmpty()) {
                        "[i] No paused responses in queue. (Intercept=${if (ResponseInterceptorManager.isInterceptEnabled.value) "ON" else "OFF"})"
                    } else {
                        buildString {
                            appendLine("⏸ Paused Live Responses (${list.size}):")
                            appendLine("--------------------------------------------------")
                            list.forEach { item ->
                                appendLine("[${item.id}] ${item.method} ${item.statusCode} (${item.mimeType}, ${item.responseBody.length} chars) [${item.source}]")
                                appendLine("  URL: ${item.url}")
                            }
                            appendLine("--------------------------------------------------")
                            appendLine("Tip: Run `tbrowser intercept edit ${list.first().id}` or `tbrowser intercept show ${list.first().id}`")
                        }
                    }
                    RouteReply(200, "text/plain; charset=utf-8", text, "Pending queue (${list.size})")
                } else {
                    val arr = JSONArray()
                    list.forEach { item ->
                        arr.put(JSONObject().apply {
                            put("id", item.id)
                            put("method", item.method)
                            put("url", item.url)
                            put("statusCode", item.statusCode)
                            put("mimeType", item.mimeType)
                            put("bodyLength", item.responseBody.length)
                            put("source", item.source)
                            put("timestamp", item.timestamp)
                        })
                    }
                    val resp = JSONObject().apply {
                        put("status", "ok")
                        put("count", list.size)
                        put("pending", arr)
                    }
                    RouteReply(200, "application/json; charset=utf-8", resp.toString(2), "Pending queue JSON (${list.size})")
                }
            }

            "/intercept/show" -> {
                val id = queryParams["id"] ?: extractField(payload, "id")
                val item = ResponseInterceptorManager.getPendingById(id)
                    ?: return RouteReply(
                        404,
                        "application/json; charset=utf-8",
                        """{"status":"error","message":"No paused response found${if (!id.isNullOrBlank()) " for id=$id" else ""}"}""",
                        "Pending item not found",
                        false
                    )

                if (queryParams["format"] == "text") {
                    val text = buildString {
                        appendLine("==================================================")
                        appendLine("  ID     : ${item.id} (${item.source})")
                        appendLine("  URL    : ${item.method} ${item.url}")
                        appendLine("  STATUS : HTTP ${item.statusCode} ${item.reasonPhrase}")
                        appendLine("  MIME   : ${item.mimeType} (${item.responseBody.length} chars)")
                        appendLine("--------------------------------------------------")
                        appendLine("  RESPONSE HEADERS:")
                        item.responseHeaders.forEach { (k, v) -> appendLine("    $k: $v") }
                        appendLine("--------------------------------------------------")
                        appendLine("  RESPONSE BODY:")
                        appendLine(item.responseBody)
                        appendLine("==================================================")
                    }
                    RouteReply(200, "text/plain; charset=utf-8", text, "Show pending ${item.id}")
                } else {
                    val resp = JSONObject().apply {
                        put("status", "ok")
                        put("id", item.id)
                        put("method", item.method)
                        put("url", item.url)
                        put("statusCode", item.statusCode)
                        put("reasonPhrase", item.reasonPhrase)
                        put("mimeType", item.mimeType)
                        put("source", item.source)
                        put("requestHeaders", JSONObject(item.requestHeaders as Map<*, *>))
                        put("responseHeaders", JSONObject(item.responseHeaders as Map<*, *>))
                        put("body", item.responseBody)
                    }
                    RouteReply(200, "application/json; charset=utf-8", resp.toString(2), "Show pending JSON ${item.id}")
                }
            }

            "/intercept/body" -> {
                val id = queryParams["id"]
                val item = ResponseInterceptorManager.getPendingById(id)
                    ?: return RouteReply(
                        404,
                        "text/plain; charset=utf-8",
                        "",
                        "No paused response body available",
                        false
                    )
                RouteReply(200, "text/plain; charset=utf-8", item.responseBody, "Raw body ${item.id} (${item.responseBody.length} chars)")
            }

            "/intercept/forward", "/intercept/modify" -> {
                val forwardAll = queryParams["all"]?.toBooleanStrictOrNull() == true ||
                    extractField(payload, "all")?.toBooleanStrictOrNull() == true
                if (forwardAll) {
                    val count = ResponseInterceptorManager.forwardAllPending()
                    return RouteReply(
                        200,
                        "application/json; charset=utf-8",
                        """{"status":"ok","forwarded":$count,"message":"Forwarded $count pending response(s)"}""",
                        "Forwarded all ($count)"
                    )
                }

                val isRawBody = queryParams["raw"]?.toBooleanStrictOrNull() == true
                val id = queryParams["id"] ?: if (!isRawBody) extractField(payload, "id") else null
                val pending = ResponseInterceptorManager.getPendingById(id)
                    ?: return RouteReply(
                        404,
                        "application/json; charset=utf-8",
                        """{"status":"error","message":"No paused response found to forward"}""",
                        "No paused response",
                        false
                    )

                var modBody: String? = null
                var modStatus: Int? = queryParams["status"]?.toIntOrNull()
                var modHeaders: Map<String, String>? = null
                var isModified = false

                if (isRawBody) {
                    modBody = payload ?: ""
                    isModified = true
                } else if (!payload.isNullOrBlank()) {
                    try {
                        val json = JSONObject(payload)
                        if (json.has("status") && !json.isNull("status")) {
                            modStatus = json.optInt("status").takeIf { it in 100..599 }
                            if (modStatus != null) isModified = true
                        }
                        if (json.has("headers") && !json.isNull("headers")) {
                            val hObj = json.getJSONObject("headers")
                            val map = mutableMapOf<String, String>()
                            val keys = hObj.keys()
                            while (keys.hasNext()) {
                                val k = keys.next()
                                map[k] = hObj.optString(k, "")
                            }
                            if (map.isNotEmpty()) {
                                modHeaders = map
                                isModified = true
                            }
                        }
                        if (json.has("body") && !json.isNull("body")) {
                            modBody = json.getString("body")
                            isModified = true
                        } else if (json.has("match") && !json.isNull("match")) {
                            val matchStr = json.getString("match")
                            val replaceStr = json.optString("replace", "")
                            if (matchStr.isNotEmpty()) {
                                modBody = pending.responseBody.replace(matchStr, replaceStr)
                                isModified = true
                            }
                        }
                    } catch (_: Exception) {
                        // Fallback: treat non-JSON payload as raw modified body
                        modBody = payload
                        isModified = true
                    }
                }

                val headerParam = queryParams["header"]
                if (!headerParam.isNullOrBlank() && headerParam.contains(":")) {
                    val idx = headerParam.indexOf(':')
                    val k = headerParam.substring(0, idx).trim()
                    val v = headerParam.substring(idx + 1).trim()
                    if (k.isNotEmpty()) {
                        modHeaders = (modHeaders ?: emptyMap()) + (k to v)
                        isModified = true
                    }
                }

                val action = if (isModified || path == "/intercept/modify") InterceptAction.MODIFY else InterceptAction.FORWARD
                val resolved = ResponseInterceptorManager.resolvePending(
                    id = pending.id,
                    action = action,
                    modifiedStatusCode = modStatus,
                    modifiedHeaders = modHeaders,
                    modifiedBody = modBody
                )

                val resp = JSONObject().apply {
                    put("status", "ok")
                    put("id", resolved?.id ?: pending.id)
                    put("action", action.name.lowercase())
                    put("url", pending.url)
                    put("statusCode", modStatus ?: pending.statusCode)
                    put("bodyLength", (modBody ?: pending.responseBody).length)
                    put("message", if (action == InterceptAction.MODIFY) "Modified response sent to browser!" else "Original response forwarded to browser!")
                }
                RouteReply(200, "application/json; charset=utf-8", resp.toString(2), "${action.name} ${pending.id}")
            }

            "/intercept/drop" -> {
                val id = queryParams["id"] ?: extractField(payload, "id")
                val dropped = ResponseInterceptorManager.resolvePending(id, InterceptAction.DROP)
                    ?: return RouteReply(
                        404,
                        "application/json; charset=utf-8",
                        """{"status":"error","message":"No paused response found to drop"}""",
                        "Drop failed (none pending)",
                        false
                    )
                val resp = JSONObject().apply {
                    put("status", "ok")
                    put("id", dropped.id)
                    put("action", "drop")
                    put("url", dropped.url)
                    put("message", "Response dropped!")
                }
                RouteReply(200, "application/json; charset=utf-8", resp.toString(2), "Dropped ${dropped.id}")
            }

            "/intercept/rules" -> {
                val rules = ResponseInterceptorManager.rules.value
                if (queryParams["format"] == "text") {
                    val text = if (rules.isEmpty()) {
                        "[i] No rewrite rules configured."
                    } else {
                        buildString {
                            appendLine("⚡ Auto Response Rewrite Rules (${rules.size}):")
                            appendLine("--------------------------------------------------")
                            rules.forEach { r ->
                                val state = if (r.enabled) "ON " else "OFF"
                                appendLine("[${r.id}] [$state] Pattern: ${r.urlPattern} (hits=${r.hitCount})")
                                if (r.matchText.isNotEmpty()) appendLine("   Replace: '${r.matchText}' -> '${r.replaceText}'")
                                if (r.overrideBody != null) appendLine("   Body   : ${r.overrideBody.take(120)}")
                                if (r.overrideStatusCode != null) appendLine("   Status : HTTP ${r.overrideStatusCode}")
                                if (r.overrideHeaders.isNotEmpty()) appendLine("   Headers: ${r.overrideHeaders}")
                            }
                        }
                    }
                    RouteReply(200, "text/plain; charset=utf-8", text, "Rules list (${rules.size})")
                } else {
                    val arr = JSONArray()
                    rules.forEach { r ->
                        arr.put(JSONObject().apply {
                            put("id", r.id)
                            put("name", r.name)
                            put("urlPattern", r.urlPattern)
                            put("enabled", r.enabled)
                            put("matchText", r.matchText)
                            put("replaceText", r.replaceText)
                            put("overrideBody", r.overrideBody ?: JSONObject.NULL)
                            put("overrideStatusCode", r.overrideStatusCode ?: JSONObject.NULL)
                            put("overrideHeaders", JSONObject(r.overrideHeaders as Map<*, *>))
                            put("hitCount", r.hitCount)
                        })
                    }
                    val resp = JSONObject().apply {
                        put("status", "ok")
                        put("count", rules.size)
                        put("rules", arr)
                    }
                    RouteReply(200, "application/json; charset=utf-8", resp.toString(2), "Rules JSON (${rules.size})")
                }
            }

            "/intercept/rules/add" -> {
                val json = try {
                    if (!payload.isNullOrBlank()) JSONObject(payload) else JSONObject()
                } catch (_: Exception) {
                    JSONObject()
                }
                val urlPattern = queryParams["urlPattern"] ?: json.optString("urlPattern", "*")
                val name = queryParams["name"] ?: json.optString("name", "Rule: $urlPattern")
                val matchText = queryParams["match"] ?: json.optString("matchText", json.optString("match", ""))
                val replaceText = queryParams["replace"] ?: json.optString("replaceText", json.optString("replace", ""))
                val overrideBody = queryParams["body"] ?: if (json.has("overrideBody") && !json.isNull("overrideBody")) json.getString("overrideBody") else null
                val overrideStatus = queryParams["status"]?.toIntOrNull()
                    ?: if (json.has("overrideStatusCode") && !json.isNull("overrideStatusCode")) json.optInt("overrideStatusCode").takeIf { it in 100..599 } else null

                val headersMap = mutableMapOf<String, String>()
                if (json.has("overrideHeaders") && !json.isNull("overrideHeaders")) {
                    val hObj = json.getJSONObject("overrideHeaders")
                    val keys = hObj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        headersMap[k] = hObj.optString(k, "")
                    }
                }
                val hName = queryParams["headerName"] ?: json.optString("headerName", "")
                val hVal = queryParams["headerValue"] ?: json.optString("headerValue", "")
                if (hName.isNotBlank()) {
                    headersMap[hName] = hVal
                }

                val added = ResponseInterceptorManager.addRule(
                    InterceptRule(
                        name = name,
                        urlPattern = urlPattern.ifBlank { "*" },
                        matchText = matchText,
                        replaceText = replaceText,
                        overrideBody = overrideBody,
                        overrideStatusCode = overrideStatus,
                        overrideHeaders = headersMap
                    )
                )
                val resp = JSONObject().apply {
                    put("status", "ok")
                    put("id", added.id)
                    put("urlPattern", added.urlPattern)
                    put("message", "Rewrite rule added (${added.id})")
                }
                RouteReply(200, "application/json; charset=utf-8", resp.toString(2), "Added rule ${added.id}")
            }

            "/intercept/rules/delete" -> {
                val deleteAll = queryParams["all"]?.toBooleanStrictOrNull() == true ||
                    extractField(payload, "all")?.toBooleanStrictOrNull() == true
                if (deleteAll) {
                    ResponseInterceptorManager.clearRules()
                    return RouteReply(200, "application/json; charset=utf-8", """{"status":"ok","message":"All rewrite rules cleared"}""", "Cleared all rules")
                }
                val id = queryParams["id"] ?: extractField(payload, "id") ?: ""
                val ok = ResponseInterceptorManager.deleteRule(id)
                RouteReply(
                    if (ok) 200 else 404,
                    "application/json; charset=utf-8",
                    """{"status":"${if (ok) "ok" else "error"}","id":"$id","deleted":$ok}""",
                    "Delete rule $id ($ok)",
                    ok
                )
            }

            "/intercept/rules/toggle" -> {
                val id = queryParams["id"] ?: extractField(payload, "id") ?: ""
                val enabled = queryParams["enabled"]?.toBooleanStrictOrNull()
                    ?: extractField(payload, "enabled")?.toBooleanStrictOrNull()
                val ok = ResponseInterceptorManager.toggleRule(id, enabled)
                RouteReply(
                    if (ok) 200 else 404,
                    "application/json; charset=utf-8",
                    """{"status":"${if (ok) "ok" else "error"}","id":"$id","toggled":$ok}""",
                    "Toggle rule $id ($ok)",
                    ok
                )
            }

            "/traffic", "/traffic/list" -> {
                val filter = (queryParams["q"] ?: "").trim().lowercase()
                val items = ResponseInterceptorManager.trafficHistory.value.filter {
                    filter.isEmpty() || it.url.lowercase().contains(filter) || it.method.lowercase().contains(filter)
                }
                if (queryParams["format"] == "text") {
                    val sdf = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
                    val text = if (items.isEmpty()) {
                        "[i] No captured HTTP traffic yet. Run `tbrowser traffic on` or `tbrowser intercept on`."
                    } else {
                        buildString {
                            appendLine("🌐 Captured HTTP Traffic History (${items.size}):")
                            appendLine("-----------------------------------------------------------------")
                            items.forEach { tx ->
                                val modTag = when {
                                    tx.wasDropped -> " [DROPPED]"
                                    tx.wasModified -> " [MODIFIED]"
                                    else -> ""
                                }
                                appendLine("[${tx.id}] ${sdf.format(Date(tx.timestamp))} ${tx.method} ${tx.statusCode} ${tx.contentLength}B (${tx.durationMs}ms)$modTag")
                                appendLine("   ${tx.url}")
                            }
                        }
                    }
                    RouteReply(200, "text/plain; charset=utf-8", text, "Traffic list (${items.size})")
                } else {
                    val arr = JSONArray()
                    items.forEach { tx ->
                        arr.put(JSONObject().apply {
                            put("id", tx.id)
                            put("timestamp", tx.timestamp)
                            put("method", tx.method)
                            put("url", tx.url)
                            put("statusCode", tx.statusCode)
                            put("mimeType", tx.mimeType)
                            put("contentLength", tx.contentLength)
                            put("wasModified", tx.wasModified)
                            put("wasDropped", tx.wasDropped)
                            put("matchedRuleName", tx.matchedRuleName ?: JSONObject.NULL)
                            put("durationMs", tx.durationMs)
                            put("source", tx.source)
                        })
                    }
                    val resp = JSONObject().apply {
                        put("status", "ok")
                        put("count", items.size)
                        put("traffic", arr)
                    }
                    RouteReply(200, "application/json; charset=utf-8", resp.toString(2), "Traffic JSON (${items.size})")
                }
            }

            "/traffic/show" -> {
                val id = queryParams["id"] ?: extractField(payload, "id") ?: ""
                val tx = if (id.isBlank()) {
                    ResponseInterceptorManager.trafficHistory.value.firstOrNull()
                } else {
                    ResponseInterceptorManager.getTrafficById(id)
                } ?: return if (queryParams["format"] == "text") {
                    RouteReply(
                        404,
                        "text/plain; charset=utf-8",
                        "[!] Traffic record not found: ${id.ifBlank { "(latest)" }}\n[i] It may have been evicted by newer requests or a browser/service restart.\n[i] Run 'tbrowser traffic list' to inspect currently retained IDs.",
                        "Traffic not found",
                        false
                    )
                } else {
                    RouteReply(
                        404,
                        "application/json; charset=utf-8",
                        """{"status":"error","message":"Traffic record not found: $id"}""",
                        "Traffic not found",
                        false
                    )
                }

                if (queryParams["format"] == "text") {
                    val text = buildString {
                        appendLine("==================================================")
                        appendLine("  ID       : ${tx.id} (${tx.source})")
                        appendLine("  REQUEST  : ${tx.method} ${tx.url}")
                        appendLine("  STATUS   : HTTP ${tx.statusCode} (${tx.mimeType}, ${tx.contentLength}B, ${tx.durationMs}ms)")
                        appendLine("  MODIFIED : ${tx.wasModified} | DROPPED: ${tx.wasDropped}")
                        if (!tx.matchedRuleName.isNullOrBlank()) appendLine("  RULE     : ${tx.matchedRuleName}")
                        appendLine("--------------------------------------------------")
                        appendLine("  RESPONSE HEADERS:")
                        tx.responseHeaders.forEach { (k, v) -> appendLine("    $k: $v") }
                        appendLine("--------------------------------------------------")
                        appendLine("  RESPONSE BODY:")
                        appendLine(tx.responseBodyPreview)
                        appendLine("==================================================")
                    }
                    RouteReply(200, "text/plain; charset=utf-8", text, "Traffic show ${tx.id}")
                } else {
                    val resp = JSONObject().apply {
                        put("status", "ok")
                        put("id", tx.id)
                        put("method", tx.method)
                        put("url", tx.url)
                        put("statusCode", tx.statusCode)
                        put("mimeType", tx.mimeType)
                        put("contentLength", tx.contentLength)
                        put("wasModified", tx.wasModified)
                        put("wasDropped", tx.wasDropped)
                        put("responseHeaders", JSONObject(tx.responseHeaders as Map<*, *>))
                        put("body", tx.responseBodyPreview)
                    }
                    RouteReply(200, "application/json; charset=utf-8", resp.toString(2), "Traffic show JSON ${tx.id}")
                }
            }

            "/traffic/capture" -> {
                val enabled = queryParams["enabled"]?.toBooleanStrictOrNull()
                    ?: extractField(payload, "enabled")?.toBooleanStrictOrNull()
                    ?: !ResponseInterceptorManager.isTrafficCaptureEnabled.value
                ResponseInterceptorManager.setTrafficCaptureEnabled(enabled)
                val resp = ResponseInterceptorManager.getStatusSummaryJson()
                RouteReply(200, "application/json; charset=utf-8", resp.toString(2), "Traffic capture: $enabled")
            }

            "/traffic/clear" -> {
                ResponseInterceptorManager.clearTrafficHistory()
                RouteReply(200, "application/json; charset=utf-8", """{"status":"ok","message":"Traffic history cleared"}""", "Traffic cleared")
            }

            "/repeater", "/repeat" -> {
                val json = try {
                    if (!payload.isNullOrBlank()) JSONObject(payload) else JSONObject()
                } catch (_: Exception) {
                    JSONObject()
                }
                val reqMethod = queryParams["method"] ?: json.optString("method", "GET")
                val reqUrl = queryParams["url"] ?: json.optString("url", "")
                if (reqUrl.isBlank()) {
                    return RouteReply(400, "application/json; charset=utf-8", """{"status":"error","message":"url is required"}""", "Repeater missing url", false)
                }
                val reqBody = if (json.has("body") && !json.isNull("body")) json.getString("body") else null
                val useCookies = queryParams["cookies"]?.toBooleanStrictOrNull()
                    ?: json.optBoolean("useBrowserCookies", true)
                val headers = mutableMapOf<String, String>()
                if (json.has("headers") && !json.isNull("headers")) {
                    val hObj = json.getJSONObject("headers")
                    val keys = hObj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        headers[k] = hObj.optString(k, "")
                    }
                }

                val result = ResponseInterceptorManager.executeRepeaterRequest(
                    method = reqMethod,
                    url = reqUrl,
                    headers = headers,
                    body = reqBody,
                    useBrowserCookies = useCookies
                )

                if (queryParams["format"] == "text") {
                    val text = buildString {
                        appendLine("==================================================")
                        appendLine("  🔁 Repeater: ${result.method} ${result.url}")
                        appendLine("  Status: HTTP ${result.statusCode} ${result.reasonPhrase} (${result.durationMs}ms)")
                        if (result.error != null) appendLine("  Error : ${result.error}")
                        appendLine("--------------------------------------------------")
                        result.responseHeaders.forEach { (k, v) -> appendLine("  $k: $v") }
                        appendLine("--------------------------------------------------")
                        appendLine(result.responseBody)
                    }
                    RouteReply(if (result.success) 200 else 502, "text/plain; charset=utf-8", text, "Repeater ${result.method} ${result.statusCode}", result.success)
                } else {
                    val resp = JSONObject().apply {
                        put("status", if (result.success) "ok" else "error")
                        put("url", result.url)
                        put("method", result.method)
                        put("statusCode", result.statusCode)
                        put("reasonPhrase", result.reasonPhrase)
                        put("durationMs", result.durationMs)
                        if (result.error != null) put("error", result.error)
                        put("headers", JSONObject(result.responseHeaders as Map<*, *>))
                        put("body", result.responseBody)
                    }
                    RouteReply(if (result.success) 200 else 502, "application/json; charset=utf-8", resp.toString(2), "Repeater ${result.method} ${result.statusCode}", result.success)
                }
            }

            else -> RouteReply(404, "application/json; charset=utf-8", """{"status":"error","message":"Unknown intercept route: $path"}""", "404 $path", false)
        }
    }

    private fun extractField(jsonStr: String?, field: String): String? {
        if (jsonStr.isNullOrBlank()) return null
        return try {
            val obj = JSONObject(jsonStr)
            if (obj.has(field) && !obj.isNull(field)) obj.getString(field) else null
        } catch (_: Exception) {
            null
        }
    }
}
