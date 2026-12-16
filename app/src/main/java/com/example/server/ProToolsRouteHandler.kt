package com.example.server

import com.example.util.DomInspector
import com.example.util.ProToolsManager
import com.example.util.SiteVirtualFsManager
import org.json.JSONArray
import org.json.JSONObject

/**
 * Modular HTTP route handler for Ultra-Pro v4.0 tools & commands:
 * - /eval/async, /headless/eval/async
 * - /browser-req, /headless/browser-req
 * - /session/save, /session/load, /session/list, /session/delete
 * - /extract/links, /extract/images, /extract/forms, /extract/meta, /extract/tables, /extract/contacts, /extract/perf
 * - /console/on, /console/list, /console/clear
 * - /domwatch/on, /domwatch/events, /domwatch/clear
 * - /wswatch/on, /wswatch/events, /wswatch/clear
 * - /wait, /wait/text, /wait/url, /scroll-to, /select, /hover, /press, /submit, /highlight, /inject-css
 * - /net/dns, /net/ping, /net/redirect, /net/rdap, /net/robots, /net/diff
 * - /util/codec, /doctor
 */
object ProToolsRouteHandler {

    private fun normalize(path: String): String {
        return if (path.startsWith("/headless/")) path.removePrefix("/headless") else path
    }

    fun canHandle(path: String): Boolean {
        val norm = normalize(path)
        return norm in setOf(
            "/eval/async", "/async-eval",
            "/browser-req", "/req", "/fetch",
            "/session", "/session/save", "/session/load", "/session/list", "/session/delete",
            "/extract/links", "/links",
            "/extract/images", "/images",
            "/extract/forms", "/forms",
            "/extract/meta", "/meta",
            "/extract/tables", "/tables",
            "/extract/contacts", "/contacts",
            "/extract/perf", "/perf",
            "/console", "/console/on", "/console/list", "/console/clear",
            "/domwatch", "/domwatch/on", "/domwatch/events", "/domwatch/clear",
            "/wswatch", "/wswatch/on", "/wswatch/events", "/wswatch/clear",
            "/wait", "/wait/text", "/wait/url",
            "/scroll-to", "/select", "/hover", "/press", "/submit", "/highlight", "/inject-css",
            "/net/dns", "/dns",
            "/net/ping", "/ping",
            "/net/redirect", "/redirect",
            "/net/rdap", "/rdap",
            "/net/robots", "/robots",
            "/net/diff", "/diff",
            "/util/codec", "/codec", "/encode",
            "/doctor"
        )
    }

    suspend fun handle(
        controller: BrowserController,
        path: String,
        queryParams: Map<String, String>,
        payload: String?,
        cliVersion: String,
        port: Int
    ): RouteReply {
        val norm = normalize(path)
        val wantJson = queryParams["format"]?.equals("json", ignoreCase = true) == true
        val isFull = queryParams["full"]?.equals("true", ignoreCase = true) == true ||
            queryParams["log"]?.equals("true", ignoreCase = true) == true

        return when (norm) {
            "/eval/async", "/async-eval" -> {
                val script = queryParams["script"]
                    ?: extractField(payload, "script")
                    ?: payload?.takeIf { !it.trimStart().startsWith("{") }
                    ?: "document.title"
                val timeoutMs = queryParams["timeout"]?.toLongOrNull()
                    ?: extractField(payload, "timeout")?.toLongOrNull()
                    ?: 15_000L
                val res = ProToolsManager.executeAsyncJs(controller, script, timeoutMs)
                val resp = JSONObject().apply {
                    put("status", if (res.ok) "ok" else "error")
                    put("ok", res.ok)
                    put("result", res.value)
                    put("elapsedMs", res.elapsedMs)
                    put("timedOut", res.timedOut)
                    if (res.error != null) put("error", res.error)
                }
                RouteReply(
                    if (res.ok) 200 else 500,
                    "application/json; charset=utf-8",
                    resp.toString(2),
                    "AsyncEval (${res.elapsedMs}ms, ok=${res.ok})",
                    res.ok
                )
            }

            "/browser-req", "/req", "/fetch" -> {
                val reqMethod = queryParams["method"] ?: extractField(payload, "method") ?: "GET"
                val reqUrl = queryParams["url"] ?: extractField(payload, "url") ?: ""
                if (reqUrl.isBlank()) {
                    return RouteReply(400, "application/json; charset=utf-8", """{"status":"error","message":"url is required"}""", "BrowserReq missing url", false)
                }
                val reqBody = queryParams["body"] ?: extractField(payload, "body")
                val headersJson = extractObjectString(payload, "headers") ?: queryParams["headers"] ?: "{}"
                val script = ProToolsManager.buildBrowserFetchScript(reqMethod, reqUrl, headersJson, reqBody)
                val res = ProToolsManager.executeAsyncJs(controller, script, 20_000L)
                if (!res.ok) {
                    val err = JSONObject().apply {
                        put("status", "error")
                        put("error", res.error ?: "Browser fetch failed")
                        put("elapsedMs", res.elapsedMs)
                    }
                    return RouteReply(502, "application/json; charset=utf-8", err.toString(2), "BrowserReq error", false)
                }
                if (wantJson) {
                    RouteReply(200, "application/json; charset=utf-8", res.value, "BrowserReq JSON $reqMethod $reqUrl")
                } else {
                    val parsed = try { JSONObject(res.value) } catch (_: Exception) { JSONObject() }
                    val text = buildString {
                        appendLine("==================================================")
                        appendLine("  ⚡ Browser-Context Fetch: ${parsed.optString("method", reqMethod)} ${parsed.optString("url", reqUrl)}")
                        appendLine("  📡 Status: HTTP ${parsed.optInt("status", 0)} ${parsed.optString("statusText")} (${parsed.optLong("durationMs", res.elapsedMs)}ms | ${parsed.optInt("bodyLength")} chars)")
                        appendLine("==================================================")
                        val hdrs = parsed.optJSONObject("headers")
                        if (hdrs != null && hdrs.length() > 0) {
                            val keys = hdrs.keys()
                            while (keys.hasNext()) {
                                val k = keys.next()
                                appendLine("  $k: ${hdrs.optString(k)}")
                            }
                            appendLine("--------------------------------------------------")
                        }
                        appendLine(parsed.optString("body", res.value))
                    }
                    RouteReply(200, "text/plain; charset=utf-8", text, "BrowserReq $reqMethod ${parsed.optInt("status", 0)}")
                }
            }

            "/session/save" -> {
                val name = queryParams["name"] ?: extractField(payload, "name") ?: "default"
                val saved = ProToolsManager.saveSession(controller, name)
                val cookieCount = saved.rawCookies.split(";").count { it.contains("=") }
                val resp = JSONObject().apply {
                    put("status", "ok")
                    put("name", saved.name)
                    put("url", saved.url)
                    put("host", saved.host)
                    put("cookieCount", cookieCount)
                    put("savedAtMs", saved.savedAtMs)
                    put("message", "Saved session profile '${saved.name}' ($cookieCount cookies + storage)")
                }
                RouteReply(200, "application/json; charset=utf-8", resp.toString(2), "Session saved: ${saved.name}")
            }

            "/session/load" -> {
                val name = queryParams["name"] ?: extractField(payload, "name") ?: "default"
                val reload = queryParams["reload"]?.toBooleanStrictOrNull() ?: true
                val loaded = ProToolsManager.loadSession(controller, name, reload)
                    ?: return RouteReply(404, "application/json; charset=utf-8", """{"status":"error","message":"Session profile not found: $name"}""", "Session not found: $name", false)
                val resp = JSONObject().apply {
                    put("status", "ok")
                    put("name", loaded.name)
                    put("url", loaded.url)
                    put("host", loaded.host)
                    put("message", "Loaded session profile '${loaded.name}' for ${loaded.host}")
                }
                RouteReply(200, "application/json; charset=utf-8", resp.toString(2), "Session loaded: ${loaded.name}")
            }

            "/session", "/session/list" -> {
                val profiles = ProToolsManager.listSessions()
                if (wantJson) {
                    val arr = JSONArray()
                    profiles.forEach { p ->
                        arr.put(JSONObject().apply {
                            put("name", p.name)
                            put("host", p.host)
                            put("url", p.url)
                            put("cookieCount", p.rawCookies.split(";").count { it.contains("=") })
                            put("savedAtMs", p.savedAtMs)
                        })
                    }
                    val resp = JSONObject().apply {
                        put("status", "ok")
                        put("count", profiles.size)
                        put("sessions", arr)
                    }
                    RouteReply(200, "application/json; charset=utf-8", resp.toString(2), "Sessions list (${profiles.size})")
                } else {
                    val text = buildString {
                        appendLine("🔐 Saved Browser Session Profiles (${profiles.size}):")
                        if (profiles.isEmpty()) {
                            appendLine("  (none yet — run `tbrowser session save accountA` to snapshot current login)")
                        } else {
                            profiles.forEach { p ->
                                val cCount = p.rawCookies.split(";").count { it.contains("=") }
                                appendLine("  • ${p.name}  [${p.host}] ($cCount cookies) -> ${p.url}")
                            }
                        }
                    }
                    RouteReply(200, "text/plain; charset=utf-8", text, "Sessions list (${profiles.size})")
                }
            }

            "/session/delete" -> {
                val name = queryParams["name"] ?: extractField(payload, "name") ?: ""
                val ok = ProToolsManager.deleteSession(name)
                RouteReply(
                    if (ok) 200 else 404,
                    "application/json; charset=utf-8",
                    """{"status":"${if (ok) "ok" else "error"}","deleted":$ok,"name":"$name"}""",
                    "Session delete $name ($ok)",
                    ok
                )
            }

            "/extract/links", "/links" -> {
                val filter = queryParams["q"] ?: queryParams["filter"] ?: ""
                val limit = if (isFull) 5000 else (queryParams["limit"]?.toIntOrNull() ?: 200)
                val raw = DomInspector.cleanJsonResult(controller.executeJs(ProToolsManager.buildLinksJs(filter, limit)))
                if (wantJson) {
                    RouteReply(200, "application/json; charset=utf-8", raw, "Extracted links JSON")
                } else {
                    val obj = safeJson(raw)
                    val arr = obj.optJSONArray("links") ?: JSONArray()
                    val text = buildString {
                        appendLine("🔗 Extracted Links (${arr.length()}) — ${obj.optString("url")}")
                        for (i in 0 until arr.length()) {
                            val item = arr.getJSONObject(i)
                            val tag = if (item.optBoolean("external")) "EXT" else "INT"
                            val lbl = item.optString("text").ifBlank { "(no text)" }
                            appendLine("  [${i + 1}] [$tag] $lbl -> ${item.optString("href")}")
                        }
                    }
                    RouteReply(200, "text/plain; charset=utf-8", text, "Extracted ${arr.length()} links")
                }
            }

            "/extract/images", "/images" -> {
                val limit = if (isFull) 5000 else (queryParams["limit"]?.toIntOrNull() ?: 150)
                val raw = DomInspector.cleanJsonResult(controller.executeJs(ProToolsManager.buildImagesJs(limit)))
                if (wantJson) {
                    RouteReply(200, "application/json; charset=utf-8", raw, "Extracted images JSON")
                } else {
                    val obj = safeJson(raw)
                    val arr = obj.optJSONArray("images") ?: JSONArray()
                    val text = buildString {
                        appendLine("🖼️ Extracted Images (${arr.length()}) — ${obj.optString("url")}")
                        for (i in 0 until arr.length()) {
                            val item = arr.getJSONObject(i)
                            appendLine("  [${i + 1}] ${item.optInt("width")}x${item.optInt("height")} ${item.optString("alt").ifBlank { "" }} -> ${item.optString("src")}")
                        }
                    }
                    RouteReply(200, "text/plain; charset=utf-8", text, "Extracted ${arr.length()} images")
                }
            }

            "/extract/forms", "/forms" -> {
                val raw = DomInspector.cleanJsonResult(controller.executeJs(ProToolsManager.buildFormsJs()))
                if (wantJson) {
                    RouteReply(200, "application/json; charset=utf-8", raw, "Extracted forms JSON")
                } else {
                    val obj = safeJson(raw)
                    val arr = obj.optJSONArray("forms") ?: JSONArray()
                    val text = buildString {
                        appendLine("📝 Extracted Forms (${arr.length()}) — ${obj.optString("url")}")
                        for (i in 0 until arr.length()) {
                            val f = arr.getJSONObject(i)
                            appendLine("  Form #${i + 1}: [${f.optString("method")}] ${f.optString("action")} (id=${f.optString("id")})")
                            val fields = f.optJSONArray("fields") ?: JSONArray()
                            for (j in 0 until fields.length()) {
                                val fld = fields.getJSONObject(j)
                                appendLine("    - <${fld.optString("tag")}> type=${fld.optString("type")} name='${fld.optString("name")}' id='${fld.optString("id")}' val='${fld.optString("valuePreview")}'")
                            }
                        }
                    }
                    RouteReply(200, "text/plain; charset=utf-8", text, "Extracted ${arr.length()} forms")
                }
            }

            "/extract/meta", "/meta" -> {
                val raw = DomInspector.cleanJsonResult(controller.executeJs(ProToolsManager.buildMetaJs()))
                if (wantJson) {
                    RouteReply(200, "application/json; charset=utf-8", raw, "Extracted meta JSON")
                } else {
                    val obj = safeJson(raw)
                    val metas = obj.optJSONArray("metas") ?: JSONArray()
                    val text = buildString {
                        appendLine("🏷️  Page Metadata & SEO — ${obj.optString("url")}")
                        appendLine("  Title     : ${obj.optString("title")}")
                        appendLine("  Lang      : ${obj.optString("lang").ifBlank { "-" }}")
                        appendLine("  Canonical : ${obj.optString("canonical").ifBlank { "-" }}")
                        appendLine("  Icon      : ${obj.optString("icon").ifBlank { "-" }}")
                        appendLine("  JSON-LD   : ${obj.optInt("ldJsonCount")} block(s)")
                        appendLine("--------------------------------------------------")
                        for (i in 0 until metas.length()) {
                            val m = metas.getJSONObject(i)
                            appendLine("  ${m.optString("key")}: ${m.optString("value")}")
                        }
                    }
                    RouteReply(200, "text/plain; charset=utf-8", text, "Extracted ${metas.length()} meta tags")
                }
            }

            "/extract/tables", "/tables" -> {
                val idx = queryParams["index"]?.toIntOrNull() ?: -1
                val fmt = queryParams["format"]?.lowercase() ?: "text"
                val raw = DomInspector.cleanJsonResult(controller.executeJs(ProToolsManager.buildTablesJs(idx)))
                if (fmt == "json") {
                    RouteReply(200, "application/json; charset=utf-8", raw, "Extracted tables JSON")
                } else {
                    val obj = safeJson(raw)
                    val tables = obj.optJSONArray("tables") ?: JSONArray()
                    val text = buildString {
                        if (fmt != "csv") {
                            appendLine("📊 Extracted HTML Tables (${tables.length()} / ${obj.optInt("totalTables")} total)")
                        }
                        for (i in 0 until tables.length()) {
                            val t = tables.getJSONObject(i)
                            if (fmt != "csv") appendLine("\n--- Table #${t.optInt("index")} (${t.optInt("rowCount")} rows) ---")
                            val rows = t.optJSONArray("rows") ?: JSONArray()
                            for (r in 0 until rows.length()) {
                                val cells = rows.getJSONArray(r)
                                val vals = (0 until cells.length()).map { cells.optString(it) }
                                if (fmt == "csv") {
                                    appendLine(vals.joinToString(",") { "\"${it.replace("\"", "\"\"")}\"" })
                                } else {
                                    appendLine("  | " + vals.joinToString(" | ") + " |")
                                }
                            }
                        }
                    }
                    RouteReply(200, "text/plain; charset=utf-8", text, "Extracted ${tables.length()} tables")
                }
            }

            "/extract/contacts", "/contacts" -> {
                val raw = DomInspector.cleanJsonResult(controller.executeJs(ProToolsManager.buildContactsJs()))
                if (wantJson) {
                    RouteReply(200, "application/json; charset=utf-8", raw, "Extracted contacts JSON")
                } else {
                    val obj = safeJson(raw)
                    val emails = obj.optJSONArray("emails") ?: JSONArray()
                    val phones = obj.optJSONArray("phones") ?: JSONArray()
                    val socials = obj.optJSONArray("socials") ?: JSONArray()
                    val text = buildString {
                        appendLine("📇 Extracted Contacts & Social Links — ${obj.optString("url")}")
                        appendLine("  Emails (${emails.length()}):")
                        for (i in 0 until emails.length()) appendLine("    • ${emails.optString(i)}")
                        appendLine("  Phones (${phones.length()}):")
                        for (i in 0 until phones.length()) appendLine("    • ${phones.optString(i)}")
                        appendLine("  Social Profiles (${socials.length()}):")
                        for (i in 0 until socials.length()) appendLine("    • ${socials.optString(i)}")
                    }
                    RouteReply(200, "text/plain; charset=utf-8", text, "Extracted contacts")
                }
            }

            "/extract/perf", "/perf" -> {
                val raw = DomInspector.cleanJsonResult(controller.executeJs(ProToolsManager.buildPerfJs()))
                if (wantJson) {
                    RouteReply(200, "application/json; charset=utf-8", raw, "Page perf JSON")
                } else {
                    val obj = safeJson(raw)
                    val slowest = obj.optJSONArray("slowestResources") ?: JSONArray()
                    val text = buildString {
                        appendLine("==================================================")
                        appendLine("  ⚡ Browser Performance & Timing Metrics")
                        appendLine("  URL : ${obj.optString("url")}")
                        appendLine("==================================================")
                        appendLine("  DNS Lookup      : ${obj.optInt("dnsMs")} ms")
                        appendLine("  TCP Connect     : ${obj.optInt("tcpMs")} ms")
                        appendLine("  TTFB            : ${obj.optInt("ttfbMs")} ms")
                        appendLine("  DOM Interactive : ${obj.optInt("domInteractiveMs")} ms")
                        appendLine("  DOM Complete    : ${obj.optInt("domCompleteMs")} ms")
                        appendLine("  Load Event      : ${obj.optInt("loadEventMs")} ms")
                        appendLine("  DOM Nodes       : ${obj.optInt("domNodes")}")
                        appendLine("  Resources       : ${obj.optInt("resourceCount")} (${SiteVirtualFsManager.formatBytes(obj.optLong("totalTransferBytes"))})")
                        if (slowest.length() > 0) {
                            appendLine("--------------------------------------------------")
                            appendLine("  Top Slowest Resources:")
                            for (i in 0 until slowest.length()) {
                                val r = slowest.getJSONObject(i)
                                appendLine("    ${r.optInt("ms")}ms [${r.optString("type")}] ${r.optString("name")}")
                            }
                        }
                        appendLine("==================================================")
                    }
                    RouteReply(200, "text/plain; charset=utf-8", text, "Page perf metrics")
                }
            }

            "/console/on" -> {
                val raw = DomInspector.cleanJsonResult(controller.executeJs(ProToolsManager.buildConsoleHookJs()))
                RouteReply(200, "application/json; charset=utf-8", raw, "Console hook enabled")
            }

            "/console", "/console/list" -> {
                val raw = DomInspector.cleanJsonResult(controller.executeJs(ProToolsManager.buildConsoleReadJs(false)))
                if (wantJson) {
                    RouteReply(200, "application/json; charset=utf-8", raw, "Console logs JSON")
                } else {
                    val obj = safeJson(raw)
                    val logs = obj.optJSONArray("logs") ?: JSONArray()
                    val text = buildString {
                        appendLine("🖥️ Browser Console Logs (hooked=${obj.optBoolean("hooked")}, count=${logs.length()}):")
                        if (!obj.optBoolean("hooked")) {
                            appendLine("  Tip: Run `tbrowser console on` first to capture live console.log/warn/error events.")
                        }
                        for (i in 0 until logs.length()) {
                            val l = logs.getJSONObject(i)
                            appendLine("  [${l.optString("level").uppercase()}] ${l.optString("message")}")
                        }
                    }
                    RouteReply(200, "text/plain; charset=utf-8", text, "Console logs (${logs.length()})")
                }
            }

            "/console/clear" -> {
                val raw = DomInspector.cleanJsonResult(controller.executeJs(ProToolsManager.buildConsoleReadJs(true)))
                RouteReply(200, "application/json; charset=utf-8", raw, "Console logs cleared")
            }

            "/domwatch/on" -> {
                val raw = DomInspector.cleanJsonResult(controller.executeJs(ProToolsManager.buildDomWatchHookJs()))
                RouteReply(200, "application/json; charset=utf-8", raw, "DOM watch enabled")
            }

            "/domwatch", "/domwatch/events" -> {
                val raw = DomInspector.cleanJsonResult(controller.executeJs(ProToolsManager.buildDomWatchReadJs(false)))
                if (wantJson) {
                    RouteReply(200, "application/json; charset=utf-8", raw, "DOM watch JSON")
                } else {
                    val obj = safeJson(raw)
                    val evs = obj.optJSONArray("events") ?: JSONArray()
                    val text = buildString {
                        appendLine("👁️ Live DOM Mutation Monitor (active=${obj.optBoolean("active")}, events=${evs.length()}):")
                        if (!obj.optBoolean("active")) {
                            appendLine("  Tip: Run `tbrowser dom-watch on` first.")
                        }
                        for (i in 0 until evs.length()) {
                            val e = evs.getJSONObject(i)
                            appendLine("  [${e.optString("type")}] ${e.optString("detail")}")
                        }
                    }
                    RouteReply(200, "text/plain; charset=utf-8", text, "DOM watch (${evs.length()})")
                }
            }

            "/domwatch/clear" -> {
                val raw = DomInspector.cleanJsonResult(controller.executeJs(ProToolsManager.buildDomWatchReadJs(true)))
                RouteReply(200, "application/json; charset=utf-8", raw, "DOM watch cleared")
            }

            "/wswatch/on" -> {
                val raw = DomInspector.cleanJsonResult(controller.executeJs(ProToolsManager.buildWsWatchHookJs()))
                RouteReply(200, "application/json; charset=utf-8", raw, "WS watch enabled")
            }

            "/wswatch", "/wswatch/events" -> {
                val raw = DomInspector.cleanJsonResult(controller.executeJs(ProToolsManager.buildWsWatchReadJs(false)))
                if (wantJson) {
                    RouteReply(200, "application/json; charset=utf-8", raw, "WS watch JSON")
                } else {
                    val obj = safeJson(raw)
                    val evs = obj.optJSONArray("events") ?: JSONArray()
                    val text = buildString {
                        appendLine("🔌 Live WebSocket Monitor (hooked=${obj.optBoolean("hooked")}, frames=${evs.length()}):")
                        if (!obj.optBoolean("hooked")) {
                            appendLine("  Tip: Run `tbrowser ws-watch on` first.")
                        }
                        for (i in 0 until evs.length()) {
                            val e = evs.getJSONObject(i)
                            appendLine("  [${e.optString("dir")}] ${e.optString("url")} -> ${e.optString("data")}")
                        }
                    }
                    RouteReply(200, "text/plain; charset=utf-8", text, "WS watch (${evs.length()})")
                }
            }

            "/wswatch/clear" -> {
                val raw = DomInspector.cleanJsonResult(controller.executeJs(ProToolsManager.buildWsWatchReadJs(true)))
                RouteReply(200, "application/json; charset=utf-8", raw, "WS watch cleared")
            }

            "/wait" -> {
                val selector = queryParams["selector"] ?: extractField(payload, "selector") ?: "body"
                val timeout = queryParams["timeout"]?.toIntOrNull() ?: extractField(payload, "timeout")?.toIntOrNull() ?: 10
                val res = ProToolsManager.waitForSelector(controller, selector, timeout)
                val resp = JSONObject().apply {
                    put("status", if (res.found) "ok" else "timeout")
                    put("found", res.found)
                    put("selector", res.target)
                    put("elapsedMs", res.elapsedMs)
                    put("message", res.detail)
                }
                RouteReply(if (res.found) 200 else 408, "application/json; charset=utf-8", resp.toString(2), "Wait '$selector' (${res.found})", res.found)
            }

            "/wait/text" -> {
                val text = queryParams["text"] ?: extractField(payload, "text") ?: ""
                val timeout = queryParams["timeout"]?.toIntOrNull() ?: extractField(payload, "timeout")?.toIntOrNull() ?: 10
                val res = ProToolsManager.waitForText(controller, text, timeout)
                val resp = JSONObject().apply {
                    put("status", if (res.found) "ok" else "timeout")
                    put("found", res.found)
                    put("text", res.target)
                    put("elapsedMs", res.elapsedMs)
                    put("message", res.detail)
                }
                RouteReply(if (res.found) 200 else 408, "application/json; charset=utf-8", resp.toString(2), "WaitText '$text' (${res.found})", res.found)
            }

            "/wait/url" -> {
                val sub = queryParams["match"] ?: queryParams["url"] ?: extractField(payload, "match") ?: ""
                val timeout = queryParams["timeout"]?.toIntOrNull() ?: extractField(payload, "timeout")?.toIntOrNull() ?: 10
                val res = ProToolsManager.waitForUrl(controller, sub, timeout)
                val resp = JSONObject().apply {
                    put("status", if (res.found) "ok" else "timeout")
                    put("found", res.found)
                    put("match", res.target)
                    put("elapsedMs", res.elapsedMs)
                    put("url", res.detail)
                }
                RouteReply(if (res.found) 200 else 408, "application/json; charset=utf-8", resp.toString(2), "WaitUrl '$sub' (${res.found})", res.found)
            }

            "/scroll-to" -> {
                val sel = queryParams["selector"] ?: extractField(payload, "selector") ?: "body"
                val raw = DomInspector.cleanJsonResult(controller.executeJs(ProToolsManager.buildScrollToJs(sel)))
                RouteReply(200, "application/json; charset=utf-8", raw, "ScrollTo $sel")
            }

            "/select" -> {
                val sel = queryParams["selector"] ?: extractField(payload, "selector") ?: "select"
                val value = queryParams["value"] ?: extractField(payload, "value") ?: ""
                val raw = DomInspector.cleanJsonResult(controller.executeJs(ProToolsManager.buildSelectJs(sel, value)))
                RouteReply(200, "application/json; charset=utf-8", raw, "Select $sel=$value")
            }

            "/hover" -> {
                val sel = queryParams["selector"] ?: extractField(payload, "selector") ?: "body"
                val raw = DomInspector.cleanJsonResult(controller.executeJs(ProToolsManager.buildHoverJs(sel)))
                RouteReply(200, "application/json; charset=utf-8", raw, "Hover $sel")
            }

            "/press" -> {
                val key = queryParams["key"] ?: extractField(payload, "key") ?: "Enter"
                val sel = queryParams["selector"] ?: extractField(payload, "selector")
                val raw = DomInspector.cleanJsonResult(controller.executeJs(ProToolsManager.buildPressKeyJs(key, sel)))
                RouteReply(200, "application/json; charset=utf-8", raw, "Press $key")
            }

            "/submit" -> {
                val sel = queryParams["selector"] ?: extractField(payload, "selector")
                val raw = DomInspector.cleanJsonResult(controller.executeJs(ProToolsManager.buildSubmitJs(sel)))
                RouteReply(200, "application/json; charset=utf-8", raw, "Submit ${sel ?: "form"}")
            }

            "/highlight" -> {
                val sel = queryParams["selector"] ?: extractField(payload, "selector") ?: "a"
                val color = queryParams["color"] ?: extractField(payload, "color") ?: "#00FF88"
                val raw = DomInspector.cleanJsonResult(controller.executeJs(ProToolsManager.buildHighlightJs(sel, color)))
                RouteReply(200, "application/json; charset=utf-8", raw, "Highlight $sel")
            }

            "/inject-css" -> {
                val css = queryParams["css"] ?: extractField(payload, "css") ?: payload ?: ""
                val raw = DomInspector.cleanJsonResult(controller.executeJs(ProToolsManager.buildInjectCssJs(css)))
                RouteReply(200, "application/json; charset=utf-8", raw, "InjectCSS (${css.length} chars)")
            }

            "/net/dns", "/dns" -> {
                val host = queryParams["host"] ?: queryParams["url"] ?: (controller.getBrowserState()["url"] as? String) ?: "example.com"
                val rep = ProToolsManager.resolveDns(host)
                if (wantJson) {
                    val resp = JSONObject().apply {
                        put("status", if (rep.error == null) "ok" else "error")
                        put("host", rep.host)
                        put("canonicalHost", rep.canonicalHost)
                        put("ipv4", JSONArray(rep.ipv4))
                        put("ipv6", JSONArray(rep.ipv6))
                        put("latencyMs", rep.latencyMs)
                        if (rep.error != null) put("error", rep.error)
                    }
                    RouteReply(200, "application/json; charset=utf-8", resp.toString(2), "DNS ${rep.host}")
                } else {
                    val text = buildString {
                        appendLine("🌐 DNS Lookup: ${rep.host} (${rep.latencyMs}ms)")
                        if (rep.error != null) {
                            appendLine("  [!] Error: ${rep.error}")
                        } else {
                            appendLine("  Canonical : ${rep.canonicalHost}")
                            appendLine("  IPv4      : ${rep.ipv4.joinToString(", ").ifBlank { "(none)" }}")
                            appendLine("  IPv6      : ${rep.ipv6.joinToString(", ").ifBlank { "(none)" }}")
                        }
                    }
                    RouteReply(200, "text/plain; charset=utf-8", text, "DNS ${rep.host}")
                }
            }

            "/net/ping", "/ping" -> {
                val target = queryParams["url"] ?: queryParams["host"] ?: (controller.getBrowserState()["url"] as? String) ?: "https://example.com"
                val count = queryParams["count"]?.toIntOrNull() ?: 3
                val rep = ProToolsManager.probeLatency(target, count)
                if (wantJson) {
                    val arr = JSONArray()
                    rep.samples.forEach { s ->
                        arr.put(JSONObject().apply {
                            put("seq", s.seq)
                            put("statusCode", s.statusCode)
                            put("latencyMs", s.latencyMs)
                            put("ok", s.ok)
                            if (s.error != null) put("error", s.error)
                        })
                    }
                    val resp = JSONObject().apply {
                        put("status", "ok")
                        put("url", rep.url)
                        put("host", rep.host)
                        put("ip", rep.resolvedIp)
                        put("minMs", rep.minMs)
                        put("avgMs", rep.avgMs)
                        put("maxMs", rep.maxMs)
                        put("successCount", rep.successCount)
                        put("samples", arr)
                    }
                    RouteReply(200, "application/json; charset=utf-8", resp.toString(2), "Ping ${rep.host}")
                } else {
                    val text = buildString {
                        appendLine("📡 HTTP Latency Probe: ${rep.url} [${rep.resolvedIp.ifBlank { "?" }}]")
                        rep.samples.forEach { s ->
                            if (s.ok) appendLine("  seq=${s.seq} HTTP ${s.statusCode} time=${s.latencyMs}ms")
                            else appendLine("  seq=${s.seq} FAILED (${s.error}) time=${s.latencyMs}ms")
                        }
                        appendLine("  Stats: ${rep.successCount}/${rep.samples.size} ok | min=${rep.minMs}ms avg=${rep.avgMs}ms max=${rep.maxMs}ms")
                    }
                    RouteReply(200, "text/plain; charset=utf-8", text, "Ping ${rep.host} (${rep.avgMs}ms)")
                }
            }

            "/net/redirect", "/redirect" -> {
                val target = queryParams["url"] ?: (controller.getBrowserState()["url"] as? String) ?: "https://example.com"
                val hops = ProToolsManager.traceRedirects(target)
                if (wantJson) {
                    val arr = JSONArray()
                    hops.forEach { h ->
                        arr.put(JSONObject().apply {
                            put("hop", h.hop)
                            put("url", h.url)
                            put("statusCode", h.statusCode)
                            put("location", h.location ?: JSONObject.NULL)
                            put("latencyMs", h.latencyMs)
                        })
                    }
                    val resp = JSONObject().apply {
                        put("status", "ok")
                        put("count", hops.size)
                        put("hops", arr)
                    }
                    RouteReply(200, "application/json; charset=utf-8", resp.toString(2), "Redirect trace (${hops.size} hops)")
                } else {
                    val text = buildString {
                        appendLine("↪️ HTTP Redirect Chain (${hops.size} hop(s)):")
                        hops.forEach { h ->
                            appendLine("  [${h.hop}] HTTP ${h.statusCode} (${h.latencyMs}ms) ${h.url}")
                            if (!h.location.isNullOrBlank()) appendLine("       -> Location: ${h.location}")
                        }
                    }
                    RouteReply(200, "text/plain; charset=utf-8", text, "Redirect trace (${hops.size})")
                }
            }

            "/net/rdap", "/rdap" -> {
                val domain = queryParams["domain"] ?: queryParams["url"] ?: (controller.getBrowserState()["url"] as? String) ?: "example.com"
                val (ok, body) = ProToolsManager.queryRdap(domain)
                if (wantJson) {
                    RouteReply(if (ok) 200 else 502, "application/json; charset=utf-8", if (ok) body else """{"status":"error","message":"$body"}""", "RDAP $domain", ok)
                } else {
                    val text = if (!ok) {
                        "[!] RDAP lookup failed for $domain: $body"
                    } else {
                        val obj = safeJson(body)
                        val nameservers = obj.optJSONArray("nameservers") ?: JSONArray()
                        val events = obj.optJSONArray("events") ?: JSONArray()
                        val statuses = obj.optJSONArray("status") ?: JSONArray()
                        buildString {
                            appendLine("==================================================")
                            appendLine("  📋 RDAP / WHOIS Domain Info: ${obj.optString("ldhName", domain)}")
                            appendLine("==================================================")
                            if (statuses.length() > 0) {
                                appendLine("  Status : ${(0 until statuses.length()).joinToString(", ") { statuses.optString(it) }}")
                            }
                            for (i in 0 until events.length()) {
                                val ev = events.getJSONObject(i)
                                appendLine("  Event  : ${ev.optString("eventAction")} -> ${ev.optString("eventDate")}")
                            }
                            if (nameservers.length() > 0) {
                                appendLine("  Nameservers:")
                                for (i in 0 until nameservers.length()) {
                                    appendLine("    • ${nameservers.getJSONObject(i).optString("ldhName")}")
                                }
                            }
                            appendLine("==================================================")
                        }
                    }
                    RouteReply(if (ok) 200 else 502, "text/plain; charset=utf-8", text, "RDAP $domain", ok)
                }
            }

            "/net/robots", "/robots" -> {
                val target = queryParams["url"] ?: (controller.getBrowserState()["url"] as? String) ?: "https://example.com"
                val (robots, sitemap) = ProToolsManager.fetchRobotsAndSitemap(target)
                val text = buildString {
                    appendLine("==================================================")
                    appendLine("  🤖 robots.txt & sitemap.xml for $target")
                    appendLine("==================================================")
                    appendLine("--- robots.txt ---")
                    appendLine(if (isFull) robots else robots.take(4000))
                    appendLine("\n--- sitemap.xml (preview) ---")
                    appendLine(if (isFull) sitemap else sitemap.take(3000))
                }
                RouteReply(200, "text/plain; charset=utf-8", text, "Robots/Sitemap $target")
            }

            "/net/diff", "/diff" -> {
                val urlA = queryParams["urlA"] ?: queryParams["a"] ?: ""
                val urlB = queryParams["urlB"] ?: queryParams["b"] ?: ""
                if (urlA.isBlank() || urlB.isBlank()) {
                    return RouteReply(400, "text/plain; charset=utf-8", "Usage: tbrowser diff <url1> <url2>", "Diff missing urls", false)
                }
                val rep = ProToolsManager.diffUrls(urlA, urlB)
                val maxDiffs = if (isFull) Int.MAX_VALUE else 25
                val maxLineLen = if (isFull) Int.MAX_VALUE else 140
                val text = buildString {
                    appendLine("==================================================")
                    appendLine("  🔍 HTTP Response Diff")
                    appendLine("  A: ${rep.urlA} -> HTTP ${rep.statusA} (${rep.bytesA}B)")
                    appendLine("  B: ${rep.urlB} -> HTTP ${rep.statusB} (${rep.bytesB}B)")
                    appendLine("==================================================")
                    if (rep.error != null) {
                        appendLine("  [!] Error: ${rep.error}")
                    } else {
                        appendLine("  Header Differences (${rep.headerDiffs.size}):")
                        rep.headerDiffs.take(maxDiffs).forEach { appendLine("    ~ $it") }
                        appendLine("  Removed Lines (-${rep.removedLines.size}):")
                        rep.removedLines.take(maxDiffs).forEach { appendLine("    - ${it.take(maxLineLen)}") }
                        appendLine("  Added Lines (+${rep.addedLines.size}):")
                        rep.addedLines.take(maxDiffs).forEach { appendLine("    + ${it.take(maxLineLen)}") }
                    }
                }
                RouteReply(200, "text/plain; charset=utf-8", text, "Diff ${rep.statusA} vs ${rep.statusB}")
            }

            "/util/codec", "/codec", "/encode" -> {
                val mode = queryParams["mode"] ?: extractField(payload, "mode") ?: "b64"
                val data = queryParams["data"] ?: extractField(payload, "data") ?: payload ?: ""
                val res = ProToolsManager.runCodec(mode, data)
                if (wantJson) {
                    val resp = JSONObject().apply {
                        put("status", if (res.ok) "ok" else "error")
                        put("mode", res.mode)
                        put("output", res.output)
                        if (res.error != null) put("error", res.error)
                    }
                    RouteReply(if (res.ok) 200 else 400, "application/json; charset=utf-8", resp.toString(2), "Codec ${res.mode}", res.ok)
                } else {
                    RouteReply(
                        if (res.ok) 200 else 400,
                        "text/plain; charset=utf-8",
                        if (res.ok) res.output else "[!] ${res.error}",
                        "Codec ${res.mode}",
                        res.ok
                    )
                }
            }

            "/doctor" -> {
                val state = controller.getBrowserState()
                val snap = SiteVirtualFsManager.getCurrentSnapshot()
                val sessions = ProToolsManager.listSessions()
                val rt = Runtime.getRuntime()
                val usedMb = (rt.totalMemory() - rt.freeMemory()) / (1024 * 1024)
                val maxMb = rt.maxMemory() / (1024 * 1024)
                if (wantJson) {
                    val resp = JSONObject().apply {
                        put("status", "ok")
                        put("cliVersion", cliVersion)
                        put("port", port)
                        put("activeUrl", state["url"] ?: "")
                        put("headlessActive", state["headlessActive"] ?: false)
                        put("isUiAttached", state["isUiAttached"] ?: false)
                        put("adBlock", controller.isAdBlockEnabled())
                        put("fastMode", controller.isFastModeEnabled())
                        put("vfsHost", snap?.host ?: "")
                        put("vfsFiles", snap?.totalFiles ?: 0)
                        put("savedSessions", sessions.size)
                        put("heapUsedMb", usedMb)
                        put("heapMaxMb", maxMb)
                    }
                    RouteReply(200, "application/json; charset=utf-8", resp.toString(2), "Doctor JSON")
                } else {
                    val text = buildString {
                        appendLine("==================================================")
                        appendLine("  🩺 Termux Browser Ultra-Pro Diagnostics (v$cliVersion)")
                        appendLine("==================================================")
                        appendLine("  ✅ HTTP Bridge   : Listening on 127.0.0.1:$port")
                        appendLine("  ✅ Active URL    : ${state["url"] ?: "(idle)"}")
                        appendLine("  ✅ Headless Core : ${state["headlessActive"] ?: true} | UI Attached: ${state["isUiAttached"] ?: false}")
                        appendLine("  ✅ AdBlock       : ${controller.isAdBlockEnabled()} | FastMode: ${controller.isFastModeEnabled()}")
                        appendLine("  ✅ Live VFS      : ${snap?.let { "${it.host} (${it.totalFiles} files, ${it.totalDirs} dirs)" } ?: "Idle (run `tbrowser explore <url>`)"}")
                        appendLine("  ✅ Session Vault : ${sessions.size} saved profile(s)")
                        appendLine("  ✅ Memory (Heap) : ${usedMb}MB / ${maxMb}MB")
                        appendLine("  ✅ Route Modules : Core + VFS + Security + Intercept + ProTools")
                        appendLine("==================================================")
                    }
                    RouteReply(200, "text/plain; charset=utf-8", text, "Doctor OK")
                }
            }

            else -> RouteReply(404, "application/json; charset=utf-8", """{"status":"error","message":"Unknown ProTools route: $path"}""", "404 $path", false)
        }
    }

    private fun safeJson(raw: String): JSONObject {
        return try {
            JSONObject(raw)
        } catch (_: Exception) {
            JSONObject()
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

    private fun extractObjectString(jsonStr: String?, field: String): String? {
        if (jsonStr.isNullOrBlank()) return null
        return try {
            val obj = JSONObject(jsonStr)
            if (obj.has(field) && !obj.isNull(field)) obj.getJSONObject(field).toString() else null
        } catch (_: Exception) {
            null
        }
    }
}
