package com.example.util

import com.example.model.CommandLogItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Dedicated logging utility for the REST API server and automation commands.
 * Captures execution history in real-time with sub-millisecond metrics,
 * request/response payloads, and client IP tracking for in-app overlay display.
 */
object CommandLogger {

    private const val MAX_LOG_CAPACITY = 250

    private val _logs = MutableStateFlow<List<CommandLogItem>>(emptyList())
    val logs: StateFlow<List<CommandLogItem>> = _logs.asStateFlow()

    private val dateFormat = SimpleDateFormat("HH:mm:ss.SSS", Locale.getDefault())

    /**
     * Record a newly executed command from Termux HTTP server or broadcast.
     */
    fun record(
        method: String,
        endpoint: String,
        payload: String? = null,
        statusCode: Int = 200,
        responseSummary: String = "OK",
        durationMs: Long = 0,
        isSuccess: Boolean = true,
        clientIp: String? = null,
        errorMessage: String? = null
    ): CommandLogItem {
        val item = CommandLogItem(
            method = method,
            endpoint = endpoint,
            payload = payload,
            statusCode = statusCode,
            responseSummary = responseSummary,
            durationMs = durationMs,
            isSuccess = isSuccess,
            clientIp = clientIp,
            errorMessage = errorMessage
        )
        record(item)
        return item
    }

    /**
     * Append an existing CommandLogItem into the log stream.
     */
    fun record(item: CommandLogItem) {
        _logs.update { current ->
            (listOf(item) + current).take(MAX_LOG_CAPACITY)
        }
    }

    /**
     * Clear all recorded command history.
     */
    fun clear() {
        _logs.value = emptyList()
    }

    /**
     * Get current list of logged commands.
     */
    fun getLogs(): List<CommandLogItem> = _logs.value

    /**
     * Get recent logs up to [limit].
     */
    fun getRecentLogs(limit: Int = 100): List<CommandLogItem> {
        val list = _logs.value
        return if (limit > 0 && limit < list.size) list.take(limit) else list
    }

    /**
     * Export all logs as a clean plain-text log dump for easy sharing/debugging.
     */
    fun exportLogsAsText(): String {
        val list = _logs.value
        if (list.isEmpty()) return "No automation commands recorded yet."
        val sb = StringBuilder()
        sb.appendLine("=== Termux Browser Automation Logs (${list.size} events) ===")
        list.forEach { log ->
            val time = dateFormat.format(Date(log.timestamp))
            val status = if (log.isSuccess) "SUCCESS [${log.statusCode}]" else "FAILED [${log.statusCode}]"
            sb.appendLine("[$time] ${log.method} ${log.endpoint} -> $status (${log.durationMs}ms)")
            if (!log.clientIp.isNullOrBlank()) {
                sb.appendLine("  Client: ${log.clientIp}")
            }
            if (!log.payload.isNullOrBlank()) {
                sb.appendLine("  Payload: ${log.payload}")
            }
            sb.appendLine("  Response: ${log.responseSummary}")
            if (!log.errorMessage.isNullOrBlank()) {
                sb.appendLine("  Error: ${log.errorMessage}")
            }
            sb.appendLine("---")
        }
        return sb.toString()
    }

    /**
     * Export all logs formatted as a JSON string.
     */
    fun exportLogsAsJson(limit: Int = 100): String {
        val list = getRecentLogs(limit)
        val array = JSONArray()
        list.forEach { log ->
            val obj = JSONObject().apply {
                put("id", log.id)
                put("timestamp", log.timestamp)
                put("time", dateFormat.format(Date(log.timestamp)))
                put("method", log.method)
                put("endpoint", log.endpoint)
                put("statusCode", log.statusCode)
                put("durationMs", log.durationMs)
                put("isSuccess", log.isSuccess)
                put("responseSummary", log.responseSummary)
                if (log.payload != null) put("payload", log.payload)
                if (log.clientIp != null) put("clientIp", log.clientIp)
                if (log.errorMessage != null) put("errorMessage", log.errorMessage)
            }
            array.put(obj)
        }
        val root = JSONObject().apply {
            put("status", "ok")
            put("total", list.size)
            put("logs", array)
        }
        return root.toString(2)
    }

    /**
     * Generate an equivalent `curl` command that can be copied and pasted in Termux to re-run the request.
     */
    fun generateCurlCommand(item: CommandLogItem, port: Int = 8765): String {
        val base = "http://127.0.0.1:$port"
        val fullUrl = "$base${item.endpoint}"
        return if (item.method == "POST") {
            if (!item.payload.isNullOrBlank()) {
                "curl -s -X POST \"$fullUrl\" -H \"Content-Type: application/json\" -d '${item.payload.replace("'", "'\\''")}'"
            } else {
                "curl -s -X POST \"$fullUrl\""
            }
        } else {
            "curl -s \"$fullUrl\""
        }
    }
}
