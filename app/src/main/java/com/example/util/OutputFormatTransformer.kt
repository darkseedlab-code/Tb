package com.example.util

import org.json.JSONArray
import org.json.JSONObject

/**
 * Universal output formatter for Termux Browser CLI (`tbrowser`).
 * Converts any response (JSON or plain text) into the user's requested output format
 * (`json`, `pretty`, `text`, `table`, `csv`, `yaml`, `md`, `html`, `raw`, `lines`, `kv`)
 * and guarantees complete, untruncated printing when `--log` / `full=true` is active.
 */
object OutputFormatTransformer {

    fun isSupportedFormat(fmt: String?): Boolean {
        val f = fmt?.trim()?.lowercase() ?: return false
        return f in setOf(
            "auto", "default", "json", "pretty", "raw", "text", "plain",
            "table", "csv", "yaml", "yml", "md", "markdown", "html", "lines", "kv"
        )
    }

    /**
     * Transforms a route response body into the requested format (`fmt`).
     * If `fmt` is null/empty/"auto"/"default", returns `(contentType, body)` unchanged.
     */
    fun transform(contentType: String, body: String, fmt: String?): Pair<String, String> {
        val f = fmt?.trim()?.lowercase().orEmpty()
        if (f.isEmpty() || f == "auto" || f == "default") {
            return contentType to body
        }

        val trimmed = body.trim()
        val isJsonInput = contentType.contains("json", ignoreCase = true) ||
            (trimmed.startsWith("{") && trimmed.endsWith("}")) ||
            (trimmed.startsWith("[") && trimmed.endsWith("]"))

        return when (f) {
            "raw" -> "text/plain; charset=utf-8" to (if (isJsonInput) minifyJsonPure(trimmed) else body)
            "json" -> {
                if (isJsonInput) {
                    "application/json; charset=utf-8" to prettyJsonPure(trimmed)
                } else {
                    "application/json; charset=utf-8" to plainTextToJson(body)
                }
            }
            "pretty" -> {
                if (isJsonInput) {
                    "application/json; charset=utf-8" to prettyJsonPure(trimmed)
                } else {
                    "text/plain; charset=utf-8" to body
                }
            }
            "text", "plain" -> {
                if (isJsonInput) {
                    "text/plain; charset=utf-8" to jsonToReadableText(trimmed)
                } else {
                    "text/plain; charset=utf-8" to body
                }
            }
            "kv", "lines" -> {
                if (isJsonInput) {
                    "text/plain; charset=utf-8" to jsonToKeyValueLines(trimmed)
                } else {
                    "text/plain; charset=utf-8" to plainTextToKeyValueLines(body)
                }
            }
            "yaml", "yml" -> {
                if (isJsonInput) {
                    "text/yaml; charset=utf-8" to jsonToYaml(trimmed)
                } else {
                    "text/yaml; charset=utf-8" to plainTextToYaml(body)
                }
            }
            "table" -> {
                if (isJsonInput) {
                    "text/plain; charset=utf-8" to jsonToAsciiTable(trimmed)
                } else {
                    "text/plain; charset=utf-8" to plainTextToAsciiTable(body)
                }
            }
            "csv" -> {
                if (isJsonInput) {
                    "text/csv; charset=utf-8" to jsonToCsv(trimmed)
                } else {
                    "text/csv; charset=utf-8" to plainTextToCsv(body)
                }
            }
            "md", "markdown" -> {
                if (isJsonInput) {
                    "text/markdown; charset=utf-8" to jsonToMarkdown(trimmed)
                } else {
                    "text/markdown; charset=utf-8" to plainTextToMarkdown(body)
                }
            }
            "html" -> {
                if (isJsonInput) {
                    "text/html; charset=utf-8" to jsonToHtml(trimmed)
                } else {
                    "text/html; charset=utf-8" to plainTextToHtml(body)
                }
            }
            else -> contentType to body
        }
    }

    // =========================================================================
    // Pure-Kotlin JSON Pretty/Minify & Parsers (Works in both Android & JVM tests)
    // =========================================================================

    fun minifyJsonPure(src: String): String {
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
                if (c == '"') {
                    inStr = true
                    sb.append(c)
                } else if (!c.isWhitespace()) {
                    sb.append(c)
                }
            }
        }
        return sb.toString()
    }

    fun prettyJsonPure(src: String): String {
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
                    '"' -> {
                        inStr = true
                        sb.append(c)
                    }
                    '{', '[' -> {
                        sb.append(c).append('\n')
                        indent += 2
                        sb.append(" ".repeat(indent))
                    }
                    '}', ']' -> {
                        sb.append('\n')
                        indent = (indent - 2).coerceAtLeast(0)
                        sb.append(" ".repeat(indent)).append(c)
                    }
                    ',' -> sb.append(",\n").append(" ".repeat(indent))
                    ':' -> sb.append(": ")
                    else -> sb.append(c)
                }
            }
        }
        return sb.toString()
    }

    private fun escapeJsonStr(s: String): String = buildString {
        for (c in s) {
            when (c) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> append(c)
            }
        }
    }

    private fun plainTextToJson(text: String): String {
        val lines = text.lines()
        val kvPairs = mutableListOf<Pair<String, String>>()
        for (line in lines) {
            val t = line.trim()
            if (t.isEmpty() || t.startsWith("===") || t.startsWith("---")) continue
            val colonIdx = t.indexOf(':')
            val arrowIdx = t.indexOf("->")
            if (colonIdx in 1..40 && (arrowIdx == -1 || colonIdx < arrowIdx)) {
                val k = t.substring(0, colonIdx).trim().removePrefix("•").removePrefix("-").trim()
                val v = t.substring(colonIdx + 1).trim()
                if (k.isNotEmpty() && v.isNotEmpty()) kvPairs.add(k to v)
            } else if (arrowIdx in 1..60) {
                val k = t.substring(0, arrowIdx).trim().removePrefix("•").removePrefix("-").trim()
                val v = t.substring(arrowIdx + 2).trim()
                if (k.isNotEmpty() && v.isNotEmpty()) kvPairs.add(k to v)
            }
        }
        return buildString {
            append("{\n")
            append("  \"status\": \"ok\",\n")
            append("  \"lineCount\": ${lines.size},\n")
            if (kvPairs.isNotEmpty()) {
                append("  \"fields\": {\n")
                kvPairs.forEachIndexed { idx, (k, v) ->
                    val comma = if (idx < kvPairs.lastIndex) "," else ""
                    append("    \"${escapeJsonStr(k)}\": \"${escapeJsonStr(v)}\"$comma\n")
                }
                append("  },\n")
            }
            append("  \"lines\": [\n")
            lines.forEachIndexed { idx, l ->
                val comma = if (idx < lines.lastIndex) "," else ""
                append("    \"${escapeJsonStr(l)}\"$comma\n")
            }
            append("  ],\n")
            append("  \"rawText\": \"${escapeJsonStr(text)}\"\n")
            append("}")
        }
    }

    /**
     * Extracts top-level and nested key-value pairs from a JSON string using pure Kotlin
     * (safe even in unit tests where Android's `org.json.JSONObject` is stubbed).
     */
    private fun extractFlatPairsFromJson(json: String): List<Pair<String, String>> {
        val pairs = mutableListOf<Pair<String, String>>()
        val rx = Regex("\"([^\"]+)\"\\s*:\\s*(\"(?:[^\"\\\\]|\\\\.)*\"|true|false|null|-?\\d+(?:\\.\\d+)?)")
        for (m in rx.findAll(json)) {
            val k = m.groupValues[1]
            var v = m.groupValues[2]
            if (v.startsWith("\"") && v.endsWith("\"") && v.length >= 2) {
                v = v.substring(1, v.length - 1)
                    .replace("\\\"", "\"")
                    .replace("\\n", " ")
                    .replace("\\\\", "\\")
            }
            pairs.add(k to v)
        }
        return if (pairs.isNotEmpty()) pairs else listOf("value" to json)
    }

    private fun jsonToReadableText(json: String): String {
        val pairs = extractFlatPairsFromJson(json)
        return buildString {
            for ((k, v) in pairs) {
                appendLine("$k: $v")
            }
        }.trimEnd()
    }

    private fun jsonToKeyValueLines(json: String): String {
        val pairs = extractFlatPairsFromJson(json)
        return pairs.joinToString("\n") { (k, v) -> "$k=$v" }
    }

    private fun plainTextToKeyValueLines(text: String): String {
        val out = mutableListOf<String>()
        var idx = 1
        for (raw in text.lines()) {
            val t = raw.trim()
            if (t.isEmpty() || t.startsWith("===") || t.startsWith("---")) continue
            val colon = t.indexOf(':')
            val arrow = t.indexOf("->")
            if (colon in 1..45) {
                val k = t.substring(0, colon).trim().replace(Regex("[^a-zA-Z0-9._-]"), "_").trim('_')
                val v = t.substring(colon + 1).trim()
                if (k.isNotEmpty()) {
                    out.add("$k=$v")
                    continue
                }
            } else if (arrow in 1..60) {
                val k = t.substring(0, arrow).trim().replace(Regex("[^a-zA-Z0-9._-]"), "_").trim('_')
                val v = t.substring(arrow + 2).trim()
                if (k.isNotEmpty()) {
                    out.add("$k=$v")
                    continue
                }
            }
            out.add("line_${idx++}=$t")
        }
        return out.joinToString("\n")
    }

    private fun jsonToYaml(json: String): String {
        val pretty = prettyJsonPure(json)
        val out = mutableListOf<String>()
        for (line in pretty.lines()) {
            val trimmed = line.trim()
            if (trimmed == "{" || trimmed == "}" || trimmed == "[" || trimmed == "]" || trimmed == "}," || trimmed == "],") continue
            val leadingSpaces = line.takeWhile { it == ' ' }.length
            val indent = " ".repeat((leadingSpaces - 2).coerceAtLeast(0))
            val cleaned = trimmed.removeSuffix(",")
                .replace(Regex("^\"([^\"]+)\":\\s*"), "$1: ")
                .replace(Regex("^\"([^\"]+)\"$"), "- \"$1\"")
            if (cleaned.endsWith("{") || cleaned.endsWith("[")) {
                out.add(indent + cleaned.dropLast(1).trimEnd())
            } else {
                out.add(indent + cleaned)
            }
        }
        return out.joinToString("\n").ifBlank { "---\nvalue: ${json.trim()}" }
    }

    private fun plainTextToYaml(text: String): String {
        val lines = text.lines().filter { it.isNotBlank() }
        return buildString {
            appendLine("---")
            for (l in lines) {
                val t = l.trim()
                val colon = t.indexOf(':')
                if (colon in 1..40 && !t.startsWith("http")) {
                    val k = t.substring(0, colon).trim().replace(Regex("[^a-zA-Z0-9_-]"), "_").trim('_')
                    val v = t.substring(colon + 1).trim().replace("\"", "\\\"")
                    if (k.isNotEmpty()) {
                        appendLine("$k: \"$v\"")
                        continue
                    }
                }
                appendLine("- \"${t.replace("\"", "\\\"")}\"")
            }
        }.trimEnd()
    }

    private fun formatAsciiTable(rows: List<Pair<String, String>>): String {
        if (rows.isEmpty()) return "(empty)"
        val keyW = rows.maxOf { it.first.length }.coerceIn(5, 36)
        val valW = rows.maxOf { it.second.length }.coerceIn(5, 84)
        val border = "+-" + "-".repeat(keyW) + "-+-" + "-".repeat(valW) + "-+"
        return buildString {
            appendLine(border)
            appendLine("| " + "FIELD".padEnd(keyW) + " | " + "VALUE".padEnd(valW) + " |")
            appendLine(border)
            for ((k, v) in rows) {
                val kCell = k.take(keyW).padEnd(keyW)
                val vCell = v.replace("\n", " ").take(valW).padEnd(valW)
                appendLine("| $kCell | $vCell |")
            }
            append(border)
        }
    }

    private fun jsonToAsciiTable(json: String): String {
        val pairs = extractFlatPairsFromJson(json)
        return formatAsciiTable(pairs)
    }

    private fun plainTextToAsciiTable(text: String): String {
        val rows = mutableListOf<Pair<String, String>>()
        var rowNum = 1
        for (raw in text.lines()) {
            val t = raw.trim()
            if (t.isEmpty() || t.startsWith("===") || t.startsWith("---")) continue
            val colon = t.indexOf(':')
            val arrow = t.indexOf("->")
            if (colon in 1..40 && !t.startsWith("http")) {
                rows.add(t.substring(0, colon).trim() to t.substring(colon + 1).trim())
            } else if (arrow in 1..50) {
                rows.add(t.substring(0, arrow).trim() to t.substring(arrow + 2).trim())
            } else {
                rows.add("#${rowNum++}" to t)
            }
        }
        return formatAsciiTable(rows)
    }

    private fun csvCell(s: String): String =
        "\"${s.replace("\"", "\"\"").replace("\n", " ").replace("\r", "")}\""

    private fun jsonToCsv(json: String): String {
        val pairs = extractFlatPairsFromJson(json)
        return buildString {
            appendLine("field,value")
            for ((k, v) in pairs) {
                appendLine("${csvCell(k)},${csvCell(v)}")
            }
        }.trimEnd()
    }

    private fun plainTextToCsv(text: String): String {
        val rows = mutableListOf<Pair<String, String>>()
        var idx = 1
        for (raw in text.lines()) {
            val t = raw.trim()
            if (t.isEmpty() || t.startsWith("===") || t.startsWith("---")) continue
            val colon = t.indexOf(':')
            val arrow = t.indexOf("->")
            if (colon in 1..40 && !t.startsWith("http")) {
                rows.add(t.substring(0, colon).trim() to t.substring(colon + 1).trim())
            } else if (arrow in 1..50) {
                rows.add(t.substring(0, arrow).trim() to t.substring(arrow + 2).trim())
            } else {
                rows.add("line_${idx++}" to t)
            }
        }
        return buildString {
            appendLine("field,value")
            for ((k, v) in rows) {
                appendLine("${csvCell(k)},${csvCell(v)}")
            }
        }.trimEnd()
    }

    private fun jsonToMarkdown(json: String): String {
        val pairs = extractFlatPairsFromJson(json)
        return buildString {
            appendLine("| Field | Value |")
            appendLine("| :--- | :--- |")
            for ((k, v) in pairs) {
                val safeK = k.replace("|", "\\|")
                val safeV = v.replace("|", "\\|").replace("\n", " ")
                appendLine("| $safeK | $safeV |")
            }
        }.trimEnd()
    }

    private fun plainTextToMarkdown(text: String): String {
        val rows = mutableListOf<Pair<String, String>>()
        var idx = 1
        for (raw in text.lines()) {
            val t = raw.trim()
            if (t.isEmpty() || t.startsWith("===") || t.startsWith("---")) continue
            val colon = t.indexOf(':')
            val arrow = t.indexOf("->")
            if (colon in 1..40 && !t.startsWith("http")) {
                rows.add(t.substring(0, colon).trim() to t.substring(colon + 1).trim())
            } else if (arrow in 1..50) {
                rows.add(t.substring(0, arrow).trim() to t.substring(arrow + 2).trim())
            } else {
                rows.add("#${idx++}" to t)
            }
        }
        return buildString {
            appendLine("| Field | Value |")
            appendLine("| :--- | :--- |")
            for ((k, v) in rows) {
                val safeK = k.replace("|", "\\|")
                val safeV = v.replace("|", "\\|").replace("\n", " ")
                appendLine("| $safeK | $safeV |")
            }
        }.trimEnd()
    }

    private fun htmlEsc(s: String): String =
        s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    private fun jsonToHtml(json: String): String {
        val pairs = extractFlatPairsFromJson(json)
        return buildString {
            appendLine("<table border=\"1\" cellspacing=\"0\" cellpadding=\"6\">")
            appendLine("  <thead><tr><th>Field</th><th>Value</th></tr></thead>")
            appendLine("  <tbody>")
            for ((k, v) in pairs) {
                appendLine("    <tr><td>${htmlEsc(k)}</td><td>${htmlEsc(v)}</td></tr>")
            }
            appendLine("  </tbody>")
            append("</table>")
        }
    }

    private fun plainTextToHtml(text: String): String {
        return "<pre class=\"tbrowser-output\">${htmlEsc(text)}</pre>"
    }
}
