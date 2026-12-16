package com.example.server

import com.example.util.SiteVirtualFsManager
import org.json.JSONArray
import org.json.JSONObject

/**
 * Modular HTTP route handler for the Virtual Site Filesystem (`/fs/...` and `/headless/fs/...`):
 * - /fs/load     -> Scan target URL or active browser page into live VFS
 * - /fs/ls       -> List folders & files (with [1], [2] quick-index numbers) without saving
 * - /fs/stat     -> Exact metadata for a single file/folder (bulletproof `cd`, `info`, `save`)
 * - /fs/tree     -> Print ASCII directory tree from any virtual directory
 * - /fs/find     -> Search files & folders by name/extension/category
 * - /fs/grep     -> Search text inside any REAL live file without saving to disk
 * - /fs/cat      -> Fetch & inspect REAL live file data without saving to disk
 * - /fs/raw      -> Stream raw real live file bytes
 * - /fs/download -> Stream real files of any subfolder or full site as ZIP for unpacking into real Termux folders
 */
object SiteFsRouteHandler {

    private fun normalizeRoute(path: String): String {
        return if (path.startsWith("/headless/fs")) path.removePrefix("/headless") else path
    }

    fun canHandleText(path: String): Boolean {
        return normalizeRoute(path) in setOf("/fs", "/fs/load", "/fs/ls", "/fs/stat", "/fs/tree", "/fs/find", "/fs/grep")
    }

    fun isBinaryRoute(path: String): Boolean {
        val norm = normalizeRoute(path)
        return norm == "/fs/cat" || norm == "/fs/raw" || norm == "/fs/download" || norm == "/fs/save"
    }

    suspend fun handleTextRoute(
        controller: BrowserController,
        path: String,
        queryParams: Map<String, String>,
        payload: String?
    ): RouteReply {
        val route = normalizeRoute(path)
        val wantJson = queryParams["format"]?.equals("json", ignoreCase = true) == true
        val requestedUrl = queryParams["url"] ?: extractField(payload, "url")

        return when (route) {
            "/fs", "/fs/load" -> {
                val snap = SiteVirtualFsManager.loadFromBrowser(controller, requestedUrl)
                if (wantJson) {
                    val resp = JSONObject().apply {
                        put("status", "ok")
                        put("targetUrl", snap.targetUrl)
                        put("host", snap.host)
                        put("title", snap.title)
                        put("totalFiles", snap.totalFiles)
                        put("totalDirs", snap.totalDirs)
                        put("inlineFiles", snap.inlineContents.size)
                    }
                    RouteReply(200, "application/json; charset=utf-8", resp.toString(2), "VFS loaded: ${snap.host} (${snap.totalFiles} files)")
                } else {
                    val (_, rootItems) = SiteVirtualFsManager.listDirectory(snap, "/")
                    val text = buildString {
                        appendLine("==================================================")
                        appendLine("  📂 Live Site Filesystem Ready: ${snap.host}")
                        appendLine("  🌐 URL   : ${snap.targetUrl}")
                        appendLine("  🏷️  Title : ${snap.title}")
                        appendLine("  📊 Items : ${snap.totalFiles} real files | ${snap.totalDirs} folders | ${snap.inlineContents.size} inline payloads")
                        appendLine("==================================================")
                        rootItems.forEachIndexed { idx, item ->
                            val num = "[${idx + 1}]".padEnd(5)
                            if (item.isDirectory) {
                                val subCount = snap.childrenByDir[item.path]?.size ?: 0
                                appendLine("  $num 📁 ${item.name}/  ($subCount items)")
                            } else {
                                val icon = SiteVirtualFsManager.fileEmoji(item.extension, item.category)
                                val sz = SiteVirtualFsManager.formatBytes(item.sizeHint)
                                appendLine("  $num $icon ${item.name}  [${item.category}] ($sz)")
                            }
                        }
                        appendLine("--------------------------------------------------")
                        appendLine("  Quick Tip: Type `cd 1` or `cat 2` (or exact name) — no need to type long hashes!")
                    }
                    RouteReply(200, "text/plain; charset=utf-8", text, "VFS loaded: ${snap.host}")
                }
            }

            "/fs/stat" -> {
                val snap = SiteVirtualFsManager.ensureSnapshot(controller, requestedUrl)
                val cwd = queryParams["cwd"] ?: "/"
                val rawPath = queryParams["path"] ?: "."
                val stat = SiteVirtualFsManager.statEntry(snap, rawPath, cwd)

                if (!stat.exists) {
                    return RouteReply(
                        404,
                        if (wantJson) "application/json; charset=utf-8" else "text/plain; charset=utf-8",
                        if (wantJson) {
                            JSONObject().apply {
                                put("status", "error")
                                put("exists", false)
                                put("host", stat.host)
                                put("path", stat.path)
                                put("message", "Path not found: ${stat.path}")
                            }.toString()
                        } else {
                            "[!] Path not found: ${stat.path}"
                        },
                        "VFS stat 404: ${stat.path}",
                        false
                    )
                }

                if (wantJson) {
                    val resp = JSONObject().apply {
                        put("status", "ok")
                        put("exists", true)
                        put("host", stat.host)
                        put("path", stat.path)
                        put("name", stat.name)
                        put("isDirectory", stat.isDirectory)
                        put("category", stat.category)
                        put("extension", stat.extension)
                        put("url", stat.url)
                        put("sizeHint", stat.sizeHint)
                        put("childCount", stat.childCount)
                    }
                    RouteReply(200, "application/json; charset=utf-8", resp.toString(), "VFS stat ${stat.path}")
                } else {
                    val text = buildString {
                        appendLine("==================================================")
                        appendLine("  📌 Path     : ${stat.path}")
                        appendLine("  🏷️  Type     : ${if (stat.isDirectory) "Directory (${stat.childCount} items)" else "File [${stat.category}]"}")
                        appendLine("  🌐 Live URL : ${stat.url.ifBlank { "(virtual folder)" }}")
                        if (!stat.isDirectory) {
                            appendLine("  📦 SizeHint : ${SiteVirtualFsManager.formatBytes(stat.sizeHint)}")
                        }
                        appendLine("==================================================")
                    }
                    RouteReply(200, "text/plain; charset=utf-8", text, "VFS stat ${stat.path}")
                }
            }

            "/fs/ls" -> {
                val snap = SiteVirtualFsManager.ensureSnapshot(controller, requestedUrl)
                val cwd = queryParams["cwd"] ?: "/"
                val rawDir = queryParams["path"] ?: "."
                val normPath = SiteVirtualFsManager.resolveEntryPath(snap, rawDir, cwd)
                val (targetEntry, children) = SiteVirtualFsManager.listDirectory(snap, normPath)

                if (targetEntry == null) {
                    return RouteReply(
                        404,
                        if (wantJson) "application/json; charset=utf-8" else "text/plain; charset=utf-8",
                        if (wantJson) """{"status":"error","message":"Directory not found: $normPath"}""" else "[!] Path not found: $normPath",
                        "VFS ls 404: $normPath",
                        false
                    )
                }

                if (wantJson) {
                    val arr = JSONArray()
                    children.forEachIndexed { idx, c ->
                        arr.put(JSONObject().apply {
                            put("index", idx + 1)
                            put("name", c.name)
                            put("path", c.path)
                            put("isDirectory", c.isDirectory)
                            put("category", c.category)
                            put("extension", c.extension)
                            put("sizeHint", c.sizeHint)
                            put("url", c.url)
                        })
                    }
                    val resp = JSONObject().apply {
                        put("status", "ok")
                        put("host", snap.host)
                        put("path", normPath)
                        put("isDirectory", targetEntry.isDirectory)
                        put("count", children.size)
                        put("entries", arr)
                    }
                    RouteReply(200, "application/json; charset=utf-8", resp.toString(2), "VFS ls $normPath (${children.size})")
                } else {
                    val text = buildString {
                        appendLine("📂 ${snap.host}:$normPath (${children.size} items)")
                        if (children.isEmpty()) {
                            appendLine("  (empty folder)")
                        } else {
                            children.forEachIndexed { idx, item ->
                                val num = "[${idx + 1}]".padEnd(5)
                                if (item.isDirectory) {
                                    val subCount = snap.childrenByDir[item.path]?.size ?: 0
                                    appendLine("  $num 📁 ${item.name}/  ($subCount items)")
                                } else {
                                    val icon = SiteVirtualFsManager.fileEmoji(item.extension, item.category)
                                    val sz = SiteVirtualFsManager.formatBytes(item.sizeHint)
                                    appendLine("  $num $icon ${item.name}  [${item.category}] ($sz)")
                                }
                            }
                        }
                    }
                    RouteReply(200, "text/plain; charset=utf-8", text, "VFS ls $normPath")
                }
            }

            "/fs/tree" -> {
                val snap = SiteVirtualFsManager.ensureSnapshot(controller, requestedUrl)
                val cwd = queryParams["cwd"] ?: "/"
                val rawDir = queryParams["path"] ?: "."
                val tree = SiteVirtualFsManager.renderTree(snap, rawDir, cwd)
                RouteReply(200, "text/plain; charset=utf-8", tree, "VFS tree $rawDir")
            }

            "/fs/find" -> {
                val snap = SiteVirtualFsManager.ensureSnapshot(controller, requestedUrl)
                val q = queryParams["q"] ?: ""
                val matches = SiteVirtualFsManager.searchEntries(snap, q)
                if (wantJson) {
                    val arr = JSONArray()
                    matches.forEach { m ->
                        arr.put(JSONObject().apply {
                            put("path", m.path)
                            put("isDirectory", m.isDirectory)
                            put("category", m.category)
                            put("url", m.url)
                        })
                    }
                    val resp = JSONObject().apply {
                        put("status", "ok")
                        put("query", q)
                        put("count", matches.size)
                        put("matches", arr)
                    }
                    RouteReply(200, "application/json; charset=utf-8", resp.toString(2), "VFS find '$q' (${matches.size})")
                } else {
                    val text = buildString {
                        appendLine("🔎 Matches for '$q' on ${snap.host} (${matches.size}):")
                        if (matches.isEmpty()) {
                            appendLine("  (no matching files or folders)")
                        } else {
                            matches.take(100).forEach { m ->
                                val icon = if (m.isDirectory) "📁" else SiteVirtualFsManager.fileEmoji(m.extension, m.category)
                                appendLine("  $icon ${m.path}${if (m.isDirectory) "/" else "  [${m.category}]"}")
                            }
                        }
                    }
                    RouteReply(200, "text/plain; charset=utf-8", text, "VFS find '$q'")
                }
            }

            "/fs/grep" -> {
                val snap = SiteVirtualFsManager.ensureSnapshot(controller, requestedUrl)
                val cwd = queryParams["cwd"] ?: "/"
                val targetPath = queryParams["path"] ?: "/index.html"
                val pattern = queryParams["q"] ?: queryParams["pattern"] ?: ""
                if (pattern.isBlank()) {
                    return RouteReply(400, "text/plain; charset=utf-8", "[!] Usage: grep <pattern> <file|#>", "VFS grep missing pattern", false)
                }
                val (live, matches) = SiteVirtualFsManager.grepLiveFile(snap, targetPath, pattern, cwd)
                if (!live.found && live.bytes.isEmpty()) {
                    return RouteReply(
                        404,
                        "text/plain; charset=utf-8",
                        "[!] Could not read '${live.path}': ${live.error ?: "HTTP ${live.statusCode}"}",
                        "VFS grep failed: ${live.path}",
                        false
                    )
                }
                if (live.isBinary) {
                    return RouteReply(
                        200,
                        "text/plain; charset=utf-8",
                        "[i] '${live.path}' is a binary file (${live.bytes.size} bytes) — cannot grep text.",
                        "VFS grep binary: ${live.path}"
                    )
                }
                val text = buildString {
                    appendLine("🔎 Live Grep '$pattern' in ${live.path} (${matches.size} matches):")
                    if (matches.isEmpty()) {
                        appendLine("  (no matches found)")
                    } else {
                        matches.forEach { m ->
                            appendLine("  L${m.lineNumber}: ${m.line}")
                        }
                    }
                }
                RouteReply(200, "text/plain; charset=utf-8", text, "VFS grep '${live.path}' (${matches.size})")
            }

            else -> RouteReply(404, "application/json; charset=utf-8", """{"status":"error","message":"Unknown VFS route"}""", "404 $path", false)
        }
    }

    suspend fun handleBinaryRoute(
        controller: BrowserController,
        path: String,
        queryParams: Map<String, String>,
        payload: String?
    ): BinaryRouteReply {
        val route = normalizeRoute(path)
        val requestedUrl = queryParams["url"] ?: extractField(payload, "url")
        val snap = SiteVirtualFsManager.ensureSnapshot(controller, requestedUrl)
        val cwd = queryParams["cwd"] ?: "/"
        val targetPath = queryParams["path"] ?: "/"

        return when (route) {
            "/fs/cat", "/fs/raw" -> {
                val rawMode = route == "/fs/raw" || queryParams["raw"]?.toBooleanStrictOrNull() == true
                val headLines = queryParams["head"]?.toIntOrNull()
                val live = SiteVirtualFsManager.readLiveFile(snap, targetPath, cwd)

                if (!live.found && live.bytes.isEmpty()) {
                    val err = "[!] Could not read '${live.path}' (${live.error ?: "HTTP ${live.statusCode}"})\n    URL: ${live.url}\n"
                    return BinaryRouteReply(
                        statusCode = if (live.statusCode in 400..599) live.statusCode else 404,
                        contentType = "text/plain; charset=utf-8",
                        bytes = err.toByteArray(Charsets.UTF_8),
                        summary = "VFS cat failed: ${live.path} (${live.statusCode})",
                        isSuccess = false
                    )
                }

                if (rawMode) {
                    val fileName = live.path.substringAfterLast("/").ifBlank { "file.bin" }
                    return BinaryRouteReply(
                        statusCode = 200,
                        contentType = live.contentType,
                        bytes = live.bytes,
                        extraHeaders = mapOf(
                            "X-VFS-Path" to live.path,
                            "X-VFS-Url" to live.url,
                            "X-VFS-Status" to live.statusCode.toString(),
                            "Content-Disposition" to "inline; filename=\"$fileName\""
                        ),
                        summary = "VFS raw ${live.path} (${live.bytes.size}B)"
                    )
                }

                val formatted = buildString {
                    appendLine("==================================================")
                    appendLine("  📄 File   : ${live.path}")
                    appendLine("  🌐 Source : ${live.url}")
                    appendLine("  📡 Status : HTTP ${live.statusCode} | ${live.contentType} | ${SiteVirtualFsManager.formatBytes(live.bytes.size.toLong())}")
                    appendLine("==================================================")
                    if (live.isBinary) {
                        val hexPreview = live.bytes.take(64).joinToString(" ") { "%02X".format(it) }
                        appendLine("  [Binary File — ${live.bytes.size} bytes]")
                        appendLine("  Hex Header: $hexPreview")
                        appendLine("  Save real binary file: tbrowser save \"${live.path}\"")
                    } else {
                        val text = live.textContent
                        if (headLines != null && headLines > 0) {
                            val lines = text.lines()
                            appendLine(lines.take(headLines).joinToString("\n"))
                            if (lines.size > headLines) {
                                appendLine("\n... (${lines.size - headLines} more lines; run without head to view full file)")
                            }
                        } else {
                            appendLine(text)
                        }
                    }
                }

                BinaryRouteReply(
                    statusCode = 200,
                    contentType = "text/plain; charset=utf-8",
                    bytes = formatted.toByteArray(Charsets.UTF_8),
                    summary = "VFS cat ${live.path} (${live.bytes.size}B)"
                )
            }

            "/fs/download", "/fs/save" -> {
                val maxFiles = queryParams["maxFiles"]?.toIntOrNull() ?: 80
                val includeExt = queryParams["external"]?.toBooleanStrictOrNull() ?: true
                val exported = SiteVirtualFsManager.exportSubtreeAsRealFilesZip(
                    snapshot = snap,
                    rawPath = targetPath,
                    cwd = cwd,
                    maxFiles = maxFiles,
                    includeExternal = includeExt
                )
                BinaryRouteReply(
                    statusCode = 200,
                    contentType = "application/zip",
                    bytes = exported.zipBytes,
                    extraHeaders = mapOf(
                        "X-VFS-Host" to exported.host,
                        "X-VFS-Root" to exported.rootPath,
                        "X-Files-Saved" to exported.filesSaved.toString(),
                        "X-Files-Skipped" to exported.filesSkipped.toString()
                    ),
                    summary = "VFS export ${exported.host}:${exported.rootPath} (${exported.filesSaved} real files)"
                )
            }

            else -> BinaryRouteReply(
                statusCode = 404,
                contentType = "text/plain; charset=utf-8",
                bytes = "Unknown binary VFS route".toByteArray(Charsets.UTF_8),
                summary = "404 $path",
                isSuccess = false
            )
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
