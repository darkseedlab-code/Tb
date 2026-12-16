package com.example.util

import android.webkit.CookieManager
import com.example.server.BrowserController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.net.URI
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Live Virtual Site Filesystem Engine (v3.0).
 * Lets Termux browse any website's discovered folders, real loaded assets, CDN files,
 * and live inline JSON/JS/CSS payloads (ls, cd, stat, tree, find, grep),
 * inspect REAL live file contents without saving to disk (cat, head, raw),
 * and export any single file, subfolder, or the full site into REAL directories & files on Termux.
 */
object SiteVirtualFsManager {

    private const val MAX_SINGLE_FILE_BYTES = 4 * 1024 * 1024 // 4 MB cap
    private const val MAX_SUBTREE_EXPORT_BYTES = 25 * 1024 * 1024 // 25 MB cap
    private const val MAX_CONCURRENT_FETCHES = 6
    private const val MAX_INLINE_FILES = 30

    private val okHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(18, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    data class VfsEntry(
        val name: String,
        val path: String,
        val isDirectory: Boolean,
        val url: String = "",
        val category: String = "",
        val extension: String = "",
        val sizeHint: Long = 0L,
        val isExternal: Boolean = false
    )

    data class VfsSnapshot(
        val targetUrl: String,
        val origin: String,
        val host: String,
        val title: String,
        val loadedAtMs: Long,
        val renderedHtml: String,
        val entriesByPath: Map<String, VfsEntry>,
        val childrenByDir: Map<String, List<VfsEntry>>,
        val totalFiles: Int,
        val totalDirs: Int,
        val inlineContents: Map<String, ByteArray> = emptyMap()
    )

    data class VfsStatResult(
        val exists: Boolean,
        val path: String,
        val isDirectory: Boolean,
        val host: String,
        val name: String = "",
        val category: String = "",
        val extension: String = "",
        val url: String = "",
        val sizeHint: Long = 0L,
        val childCount: Int = 0
    )

    data class LiveFileContent(
        val found: Boolean,
        val path: String,
        val url: String,
        val statusCode: Int,
        val contentType: String,
        val bytes: ByteArray,
        val isBinary: Boolean,
        val error: String? = null
    ) {
        val textContent: String
            get() = String(bytes, Charsets.UTF_8)
    }

    data class GrepMatch(
        val lineNumber: Int,
        val line: String
    )

    data class SubtreeExportResult(
        val zipBytes: ByteArray,
        val rootPath: String,
        val host: String,
        val filesSaved: Int,
        val filesSkipped: Int,
        val totalBytes: Int
    )

    @Volatile
    private var currentSnapshot: VfsSnapshot? = null

    fun getCurrentSnapshot(): VfsSnapshot? = currentSnapshot

    /**
     * Normalizes any virtual path (supports relative paths, `.`, `..`, duplicate slashes).
     */
    fun normalizeVirtualPath(rawPath: String?, cwd: String = "/"): String {
        val input = rawPath?.trim().orEmpty()
        val combined = when {
            input.isEmpty() || input == "." -> cwd
            input.startsWith("/") -> input
            else -> "${cwd.trimEnd('/')}/$input"
        }
        val stack = ArrayDeque<String>()
        for (segment in combined.replace('\\', '/').split('/')) {
            when {
                segment.isEmpty() || segment == "." -> continue
                segment == ".." -> if (stack.isNotEmpty()) stack.removeLast()
                else -> stack.addLast(segment)
            }
        }
        return if (stack.isEmpty()) "/" else "/" + stack.joinToString("/")
    }

    /**
     * Resolves either a virtual path OR a 1-based numeric index shortcut (e.g. `1`, `3`)
     * against the current working directory `cwd`.
     */
    fun resolveEntryPath(snapshot: VfsSnapshot, rawPath: String?, cwd: String = "/"): String {
        val trimmed = rawPath?.trim().orEmpty()
        val normCwd = normalizeVirtualPath(cwd)
        if (trimmed.isEmpty() || trimmed == ".") return normCwd

        // Support 1-based numeric shortcut like `cd 1` or `cat 3`
        val idx = trimmed.toIntOrNull()
        if (idx != null && idx > 0) {
            val children = snapshot.childrenByDir[normCwd].orEmpty()
            if (idx <= children.size) {
                return children[idx - 1].path
            }
        }

        // Exact normalized path lookup
        val norm = normalizeVirtualPath(trimmed, normCwd)
        if (snapshot.entriesByPath.containsKey(norm)) {
            return norm
        }

        // Case-insensitive match inside cwd for convenient mobile typing
        if (!trimmed.contains('/')) {
            val children = snapshot.childrenByDir[normCwd].orEmpty()
            val ciExact = children.firstOrNull { it.name.equals(trimmed, ignoreCase = true) }
            if (ciExact != null) return ciExact.path
            val prefixMatches = children.filter { it.name.startsWith(trimmed, ignoreCase = true) }
            if (prefixMatches.size == 1) return prefixMatches[0].path
        }

        return norm
    }

    /**
     * Returns metadata about a single virtual path (or 1-based index) without serializing child arrays.
     */
    fun statEntry(snapshot: VfsSnapshot, rawPath: String?, cwd: String = "/"): VfsStatResult {
        val resolved = resolveEntryPath(snapshot, rawPath, cwd)
        val entry = snapshot.entriesByPath[resolved]
            ?: return VfsStatResult(
                exists = false,
                path = resolved,
                isDirectory = false,
                host = snapshot.host
            )
        val childCount = if (entry.isDirectory) snapshot.childrenByDir[resolved]?.size ?: 0 else 0
        return VfsStatResult(
            exists = true,
            path = entry.path,
            isDirectory = entry.isDirectory,
            host = snapshot.host,
            name = entry.name,
            category = entry.category,
            extension = entry.extension,
            url = entry.url,
            sizeHint = entry.sizeHint,
            childCount = childCount
        )
    }

    /**
     * Pure JVM-safe extractor for inline `<script type="application/json">`, `<script>`,
     * and `<style>` blocks from live rendered HTML (exposes real SPA/Instagram Relay/Next.js JSON blobs!).
     */
    fun extractInlineAssetsFromHtml(renderedHtml: String): Map<String, Pair<String, ByteArray>> {
        if (renderedHtml.isBlank()) return emptyMap()
        val result = linkedMapOf<String, Pair<String, ByteArray>>()
        var jsonCount = 0
        var jsCount = 0
        var cssCount = 0

        val scriptRegex = Regex(
            pattern = "<script\\b([^>]*)>([\\s\\S]*?)</script>",
            options = setOf(RegexOption.IGNORE_CASE)
        )
        for (match in scriptRegex.findAll(renderedHtml)) {
            if (result.size >= MAX_INLINE_FILES) break
            val attrs = match.groupValues[1]
            val body = match.groupValues[2].trim()
            if (body.length < 24) continue
            // Skip external script tags with src=
            if (Regex("\\bsrc\\s*=", RegexOption.IGNORE_CASE).containsMatchIn(attrs)) continue

            val isJson = attrs.contains("application/json", ignoreCase = true) ||
                attrs.contains("application/ld+json", ignoreCase = true) ||
                attrs.contains("__NEXT_DATA__", ignoreCase = true) ||
                attrs.contains("data-sjs", ignoreCase = true) ||
                (body.startsWith("{") && body.endsWith("}"))

            val bytes = body.toByteArray(Charsets.UTF_8)
            if (bytes.size > MAX_SINGLE_FILE_BYTES) continue

            if (isJson && jsonCount < 15) {
                jsonCount++
                val idHint = Regex("\\bid\\s*=\\s*[\"']([a-zA-Z0-9_-]{2,32})[\"']", RegexOption.IGNORE_CASE)
                    .find(attrs)?.groupValues?.getOrNull(1)
                val fileName = if (!idHint.isNullOrBlank()) "${idHint}.json" else "data_${jsonCount}.json"
                val vPath = "/_inline/$fileName"
                if (!result.containsKey(vPath)) {
                    result[vPath] = Pair("Inline JSON", bytes)
                }
            } else if (!isJson && jsCount < 10) {
                jsCount++
                result["/_inline/script_${jsCount}.js"] = Pair("Inline Script", bytes)
            }
        }

        val styleRegex = Regex(
            pattern = "<style\\b[^>]*>([\\s\\S]*?)</style>",
            options = setOf(RegexOption.IGNORE_CASE)
        )
        for (match in styleRegex.findAll(renderedHtml)) {
            if (result.size >= MAX_INLINE_FILES || cssCount >= 5) break
            val body = match.groupValues[1].trim()
            if (body.length < 30) continue
            val bytes = body.toByteArray(Charsets.UTF_8)
            if (bytes.size > MAX_SINGLE_FILE_BYTES) continue
            cssCount++
            result["/_inline/style_${cssCount}.css"] = Pair("Inline CSS", bytes)
        }

        return result
    }

    /**
     * Pure JVM-safe snapshot builder from a list of discovered SiteFileItems + rendered HTML.
     */
    fun buildSnapshot(
        targetUrl: String,
        host: String,
        title: String,
        renderedHtml: String,
        files: List<WebsiteStructureExtractor.SiteFileItem>,
        externalFiles: List<WebsiteStructureExtractor.SiteFileItem> = emptyList()
    ): VfsSnapshot {
        val origin = extractOrigin(targetUrl)
        val entries = linkedMapOf<String, VfsEntry>()
        val dirChildren = linkedMapOf<String, LinkedHashMap<String, VfsEntry>>()
        val inlineContents = linkedMapOf<String, ByteArray>()

        fun ensureDir(dirPath: String) {
            val norm = normalizeVirtualPath(dirPath)
            if (norm == "/") {
                dirChildren.getOrPut("/") { linkedMapOf() }
                entries.putIfAbsent("/", VfsEntry(name = "/", path = "/", isDirectory = true, url = origin))
                return
            }
            val segments = norm.removePrefix("/").split("/")
            var parent = "/"
            dirChildren.getOrPut("/") { linkedMapOf() }
            entries.putIfAbsent("/", VfsEntry(name = "/", path = "/", isDirectory = true, url = origin))

            var running = ""
            for (seg in segments) {
                running = "$running/$seg"
                val node = VfsEntry(
                    name = seg,
                    path = running,
                    isDirectory = true,
                    url = if (running.startsWith("/_external/") || running.startsWith("/_inline")) "" else "$origin$running"
                )
                entries.putIfAbsent(running, node)
                dirChildren.getOrPut(running) { linkedMapOf() }
                dirChildren.getOrPut(parent) { linkedMapOf() }.putIfAbsent(seg, node)
                parent = running
            }
        }

        fun addFileNode(virtualPath: String, url: String, category: String, ext: String, sizeHint: Long, isExternal: Boolean) {
            val norm = normalizeVirtualPath(virtualPath)
            if (norm == "/") return
            val parent = norm.substringBeforeLast("/", "").ifBlank { "/" }
            val name = norm.substringAfterLast("/")
            if (name.isBlank()) return

            ensureDir(parent)

            // Avoid clobbering an existing directory with a file of the exact same name
            val existing = entries[norm]
            if (existing != null && existing.isDirectory) {
                val nestedName = if (ext.isNotBlank()) "index.$ext" else "index.html"
                val nestedPath = "$norm/$nestedName"
                val fileNode = VfsEntry(
                    name = nestedName,
                    path = nestedPath,
                    isDirectory = false,
                    url = url,
                    category = category,
                    extension = ext.ifBlank { "html" },
                    sizeHint = sizeHint,
                    isExternal = isExternal
                )
                entries[nestedPath] = fileNode
                dirChildren.getOrPut(norm) { linkedMapOf() }[nestedName] = fileNode
                return
            }

            val fileNode = VfsEntry(
                name = name,
                path = norm,
                isDirectory = false,
                url = url,
                category = category,
                extension = ext,
                sizeHint = sizeHint,
                isExternal = isExternal
            )
            entries[norm] = fileNode
            dirChildren.getOrPut(parent) { linkedMapOf() }[name] = fileNode
        }

        ensureDir("/")
        // Always include the real live rendered page at /index.html
        addFileNode(
            virtualPath = "/index.html",
            url = targetUrl,
            category = "Rendered HTML",
            ext = "html",
            sizeHint = renderedHtml.toByteArray(Charsets.UTF_8).size.toLong(),
            isExternal = false
        )

        // Extract real inline JSON/JS/CSS payloads from live DOM into /_inline/
        val inlineExtracted = extractInlineAssetsFromHtml(renderedHtml)
        for ((vPath, catAndBytes) in inlineExtracted) {
            val (cat, bytes) = catAndBytes
            val ext = vPath.substringAfterLast('.', "")
            inlineContents[vPath] = bytes
            addFileNode(
                virtualPath = vPath,
                url = "$targetUrl#$vPath",
                category = cat,
                ext = ext,
                sizeHint = bytes.size.toLong(),
                isExternal = false
            )
        }

        // Add all same-origin files & paths
        for (item in files) {
            val rawPath = item.pathname.trim()
            if (rawPath.isBlank() || rawPath == "/") continue
            val clean = normalizeVirtualPath(rawPath)
            addFileNode(
                virtualPath = clean,
                url = item.url.ifBlank { "$origin$clean" },
                category = item.category,
                ext = item.extension,
                sizeHint = item.size,
                isExternal = false
            )
        }

        // Add real loaded external/CDN resources under /_external/<host>/...
        for (extItem in externalFiles) {
            val extHost = extItem.host.ifBlank { extractSafeHost(extItem.url) }
            if (extHost.isBlank()) continue
            val rel = extItem.pathname.trim().removePrefix("/")
            val targetName = if (rel.isBlank()) {
                val fallbackExt = when (extItem.category) {
                    "Script" -> "js"
                    "Stylesheet" -> "css"
                    "Image" -> "img"
                    else -> "txt"
                }
                "resource_${extItem.url.hashCode().toUInt()}.$fallbackExt"
            } else rel
            val vPath = normalizeVirtualPath("/_external/$extHost/$targetName")
            addFileNode(
                virtualPath = vPath,
                url = extItem.url,
                category = extItem.category,
                ext = extItem.extension,
                sizeHint = extItem.size,
                isExternal = true
            )
        }

        val sortedChildren = dirChildren.mapValues { (_, map) ->
            map.values.sortedWith(
                compareByDescending<VfsEntry> { it.isDirectory }.thenBy { it.name.lowercase() }
            )
        }

        val fileCount = entries.values.count { !it.isDirectory }
        val dirCount = entries.values.count { it.isDirectory }

        val snapshot = VfsSnapshot(
            targetUrl = targetUrl,
            origin = origin,
            host = host,
            title = title,
            loadedAtMs = System.currentTimeMillis(),
            renderedHtml = renderedHtml,
            entriesByPath = entries,
            childrenByDir = sortedChildren,
            totalFiles = fileCount,
            totalDirs = dirCount,
            inlineContents = inlineContents
        )
        currentSnapshot = snapshot
        return snapshot
    }

    /**
     * Scans the active browser page (or loads `requestedUrl` first) into the Virtual Site FS.
     * Waits briefly after page load so modern SPAs (React/Instagram/Next.js) populate
     * `performance.getEntriesByType('resource')` and dynamic JSON scripts.
     */
    suspend fun loadFromBrowser(
        controller: BrowserController,
        requestedUrl: String? = null
    ): VfsSnapshot = withContext(Dispatchers.IO) {
        val cleanUrl = requestedUrl?.trim()?.takeIf { it.isNotBlank() }?.let { raw ->
            if (raw.startsWith("http://") || raw.startsWith("https://")) raw else "https://$raw"
        }
        if (cleanUrl != null) {
            controller.openUrl(cleanUrl, waitForLoad = true)
            // Brief settle window so SPA JS/CSS/API requests register in PerformanceResourceTiming
            delay(1200)
        }

        val renderedHtml = controller.getPageSource()
        val rawExtract = controller.executeJs(WebsiteStructureExtractor.buildExtractionJs())
        val parsed = WebsiteStructureExtractor.parseAndBuildTree(rawExtract)

        val effectiveUrl = parsed.targetUrl.takeIf { it.startsWith("http") }
            ?: cleanUrl
            ?: (controller.getBrowserState()["url"] as? String)
            ?: "https://example.com"

        val host = parsed.host.ifBlank { extractSafeHost(effectiveUrl) }

        buildSnapshot(
            targetUrl = effectiveUrl,
            host = host,
            title = parsed.title,
            renderedHtml = renderedHtml,
            files = parsed.files,
            externalFiles = parsed.externalFiles
        )
    }

    /**
     * Ensures a snapshot is loaded; if none exists yet, automatically captures the active browser tab.
     */
    suspend fun ensureSnapshot(controller: BrowserController, requestedUrl: String? = null): VfsSnapshot {
        if (!requestedUrl.isNullOrBlank()) {
            return loadFromBrowser(controller, requestedUrl)
        }
        return currentSnapshot ?: loadFromBrowser(controller, null)
    }

    fun listDirectory(snapshot: VfsSnapshot, path: String = "/", cwd: String = "/"): Pair<VfsEntry?, List<VfsEntry>> {
        val resolved = resolveEntryPath(snapshot, path, cwd)
        val entry = snapshot.entriesByPath[resolved]
        if (entry == null) return Pair(null, emptyList())
        if (!entry.isDirectory) return Pair(entry, listOf(entry))
        return Pair(entry, snapshot.childrenByDir[resolved].orEmpty())
    }

    fun searchEntries(snapshot: VfsSnapshot, query: String): List<VfsEntry> {
        val q = query.trim().lowercase().removePrefix("*").removeSuffix("*")
        if (q.isEmpty()) return snapshot.entriesByPath.values.filter { !it.isDirectory }
        return snapshot.entriesByPath.values.filter { entry ->
            entry.path.lowercase().contains(q) ||
                entry.name.lowercase().contains(q) ||
                entry.category.lowercase().contains(q) ||
                entry.extension.lowercase() == q.removePrefix(".")
        }.sortedWith(compareByDescending<VfsEntry> { it.isDirectory }.thenBy { it.path.lowercase() })
    }

    fun renderTree(snapshot: VfsSnapshot, startPath: String = "/", cwd: String = "/", maxLines: Int = 250): String {
        val norm = resolveEntryPath(snapshot, startPath, cwd)
        val rootEntry = snapshot.entriesByPath[norm] ?: return "[!] Path not found: $norm"
        val sb = StringBuilder()
        var lineCount = 0

        sb.appendLine("📂 Virtual Site FS: ${snapshot.host}$norm (${snapshot.totalFiles} files, ${snapshot.totalDirs} folders)")
        if (!rootEntry.isDirectory) {
            sb.appendLine("└── 📄 ${rootEntry.name} [${rootEntry.category}] -> ${rootEntry.url}")
            return sb.toString()
        }

        fun walk(dirPath: String, prefix: String) {
            if (lineCount >= maxLines) return
            val children = snapshot.childrenByDir[dirPath].orEmpty()
            for (i in children.indices) {
                if (lineCount >= maxLines) {
                    sb.appendLine("$prefix└── ... (truncated at $maxLines entries; use `ls <folder>` to drill in)")
                    return
                }
                val child = children[i]
                val isLast = (i == children.lastIndex)
                val connector = if (isLast) "└── " else "├── "
                val icon = if (child.isDirectory) "📁" else fileEmoji(child.extension, child.category)
                val suffix = if (child.isDirectory) "/" else " [${child.category.ifBlank { "File" }}]"
                sb.appendLine("$prefix$connector$icon ${child.name}$suffix")
                lineCount++
                if (child.isDirectory) {
                    val nextPrefix = if (isLast) "$prefix    " else "$prefix│   "
                    walk(child.path, nextPrefix)
                }
            }
        }

        walk(norm, "")
        return sb.toString()
    }

    /**
     * Reads REAL live data for any file path (or 1-based index) in the virtual FS
     * WITHOUT saving anything to disk. Uses in-memory live DOM for `/index.html` & `/_inline/...`
     * and the browser's live cookies + Referer for network files!
     */
    suspend fun readLiveFile(
        snapshot: VfsSnapshot,
        rawPath: String,
        cwd: String = "/"
    ): LiveFileContent = withContext(Dispatchers.IO) {
        val norm = resolveEntryPath(snapshot, rawPath, cwd)

        // 1. Rendered live HTML directly from active WebView DOM
        if (norm == "/index.html") {
            val bytes = snapshot.renderedHtml.toByteArray(Charsets.UTF_8)
            return@withContext LiveFileContent(
                found = true,
                path = norm,
                url = snapshot.targetUrl,
                statusCode = 200,
                contentType = "text/html; charset=utf-8",
                bytes = bytes,
                isBinary = false
            )
        }

        // 2. Real inline JSON/JS/CSS extracted from the live rendered page
        val inlineBytes = snapshot.inlineContents[norm]
        if (inlineBytes != null) {
            val ct = when {
                norm.endsWith(".json") -> "application/json; charset=utf-8"
                norm.endsWith(".js") -> "application/javascript; charset=utf-8"
                norm.endsWith(".css") -> "text/css; charset=utf-8"
                else -> "text/plain; charset=utf-8"
            }
            return@withContext LiveFileContent(
                found = true,
                path = norm,
                url = "${snapshot.targetUrl}#$norm",
                statusCode = 200,
                contentType = ct,
                bytes = inlineBytes,
                isBinary = false
            )
        }

        // 3. Resolve URL from VFS entry, or fallback to origin + path for direct path probing
        val entry = snapshot.entriesByPath[norm]
        if (entry != null && entry.isDirectory) {
            return@withContext LiveFileContent(
                found = false,
                path = norm,
                url = entry.url,
                statusCode = 400,
                contentType = "text/plain",
                bytes = ByteArray(0),
                isBinary = false,
                error = "'$norm' is a directory. Use `ls $norm` or `cd $norm` to view files inside it."
            )
        }

        val targetUrl = when {
            entry != null && entry.url.startsWith("http") -> entry.url
            rawPath.startsWith("http://") || rawPath.startsWith("https://") -> rawPath
            norm.startsWith("/_external/") -> {
                val rest = norm.removePrefix("/_external/")
                val extHost = rest.substringBefore("/")
                val extRel = rest.substringAfter("/", "")
                "https://$extHost/$extRel"
            }
            else -> "${snapshot.origin}$norm"
        }

        fetchRealBytes(targetUrl, snapshot.targetUrl, snapshot.origin, norm)
    }

    /**
     * Searches inside a real live file's text content (case-insensitive) without saving anything to disk.
     */
    suspend fun grepLiveFile(
        snapshot: VfsSnapshot,
        rawPath: String,
        pattern: String,
        cwd: String = "/",
        maxMatches: Int = 80
    ): Pair<LiveFileContent, List<GrepMatch>> {
        val live = readLiveFile(snapshot, rawPath, cwd)
        if (!live.found || live.isBinary || pattern.isBlank()) {
            return Pair(live, emptyList())
        }
        val needle = pattern.lowercase()
        val matches = mutableListOf<GrepMatch>()
        val lines = live.textContent.lines()
        for (i in lines.indices) {
            val line = lines[i]
            if (line.lowercase().contains(needle)) {
                matches.add(GrepMatch(lineNumber = i + 1, line = line.take(300)))
                if (matches.size >= maxMatches) break
            }
        }
        return Pair(live, matches)
    }

    /**
     * Downloads real live data for all files under a given virtual directory (or `/` for full site)
     * and packages them cleanly so Termux `tbrowser save` can unpack real folders & real files directly.
     */
    suspend fun exportSubtreeAsRealFilesZip(
        snapshot: VfsSnapshot,
        rawPath: String = "/",
        cwd: String = "/",
        maxFiles: Int = 80,
        includeExternal: Boolean = true
    ): SubtreeExportResult = withContext(Dispatchers.IO) {
        val norm = resolveEntryPath(snapshot, rawPath, cwd)
        val entry = snapshot.entriesByPath[norm]

        val candidateFiles: List<VfsEntry> = when {
            entry != null && !entry.isDirectory -> listOf(entry)
            norm == "/" -> snapshot.entriesByPath.values.filter {
                !it.isDirectory && (includeExternal || !it.isExternal)
            }
            else -> snapshot.entriesByPath.values.filter {
                !it.isDirectory && (it.path == norm || it.path.startsWith("$norm/"))
            }
        }

        // Prioritize code/data/config files first, then images/fonts
        val prioritized = candidateFiles.sortedBy { filePriority(it) }.take(maxFiles.coerceIn(1, 150))

        val zipEntries = linkedMapOf<String, ByteArray>()
        val totalBytesCounter = AtomicInteger(0)
        val skippedCounter = AtomicInteger(0)
        val semaphore = Semaphore(MAX_CONCURRENT_FETCHES)

        val fetchedList = coroutineScope {
            prioritized.map { fileEntry ->
                async(Dispatchers.IO) {
                    semaphore.withPermit {
                        if (totalBytesCounter.get() >= MAX_SUBTREE_EXPORT_BYTES) {
                            skippedCounter.incrementAndGet()
                            return@withPermit Pair<VfsEntry, ByteArray?>(fileEntry, null)
                        }
                        val content = readLiveFile(snapshot, fileEntry.path)
                        if (content.found && content.statusCode in 200..299 && content.bytes.isNotEmpty()) {
                            if (totalBytesCounter.addAndGet(content.bytes.size) <= MAX_SUBTREE_EXPORT_BYTES) {
                                Pair(fileEntry, content.bytes)
                            } else {
                                skippedCounter.incrementAndGet()
                                Pair(fileEntry, null)
                            }
                        } else {
                            skippedCounter.incrementAndGet()
                            Pair(fileEntry, null)
                        }
                    }
                }
            }.awaitAll()
        }

        val prefixToStrip = if (norm == "/") "/" else "${norm.trimEnd('/')}/"
        for ((fileEntry, bytes) in fetchedList) {
            if (bytes != null) {
                val relPath = when {
                    entry != null && !entry.isDirectory -> fileEntry.name
                    fileEntry.path.startsWith(prefixToStrip) -> fileEntry.path.removePrefix(prefixToStrip)
                    else -> fileEntry.path.removePrefix("/")
                }
                val safeRel = SiteZipExporter.sanitizeZipEntryPath(relPath, fileEntry.name.ifBlank { "file.bin" })
                zipEntries[safeRel] = bytes
            }
        }

        val zipBytes = SiteZipExporter.createZipArchive(zipEntries)
        SubtreeExportResult(
            zipBytes = zipBytes,
            rootPath = norm,
            host = snapshot.host,
            filesSaved = zipEntries.size,
            filesSkipped = skippedCounter.get(),
            totalBytes = zipBytes.size
        )
    }

    private fun fetchRealBytes(url: String, referer: String, origin: String, virtualPath: String): LiveFileContent {
        return try {
            val cookies = try {
                CookieManager.getInstance().getCookie(url)
            } catch (_: Throwable) {
                null
            }
            val reqBuilder = Request.Builder()
                .url(url)
                .header("User-Agent", WebViewConfigHelper.FALLBACK_MOBILE_UA)
                .header("Referer", referer)
                .header("Accept", "*/*")
                .header("Accept-Language", "en-US,en;q=0.9")
            if (origin.startsWith("http")) {
                reqBuilder.header("Origin", origin)
            }
            if (!cookies.isNullOrBlank()) {
                reqBuilder.header("Cookie", cookies)
            }

            okHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
                val contentType = resp.header("Content-Type") ?: "application/octet-stream"
                val body = resp.body
                val out = ByteArrayOutputStream()
                if (body != null) {
                    val stream = body.byteStream()
                    val buf = ByteArray(8192)
                    var total = 0
                    while (true) {
                        val read = stream.read(buf)
                        if (read == -1) break
                        if (total + read > MAX_SINGLE_FILE_BYTES) {
                            out.write(buf, 0, MAX_SINGLE_FILE_BYTES - total)
                            break
                        }
                        out.write(buf, 0, read)
                        total += read
                    }
                }
                val bytes = out.toByteArray()
                val isBin = isBinaryContent(contentType, bytes)
                LiveFileContent(
                    found = resp.code in 200..299,
                    path = virtualPath,
                    url = url,
                    statusCode = resp.code,
                    contentType = contentType,
                    bytes = bytes,
                    isBinary = isBin,
                    error = if (resp.code !in 200..299) "HTTP ${resp.code} ${resp.message}" else null
                )
            }
        } catch (e: Exception) {
            LiveFileContent(
                found = false,
                path = virtualPath,
                url = url,
                statusCode = 0,
                contentType = "text/plain",
                bytes = ByteArray(0),
                isBinary = false,
                error = e.message ?: "Network fetch failed"
            )
        }
    }

    private fun isBinaryContent(contentType: String, bytes: ByteArray): Boolean {
        val lower = contentType.lowercase()
        val textLike = lower.startsWith("text/") ||
            lower.contains("json") ||
            lower.contains("javascript") ||
            lower.contains("ecmascript") ||
            lower.contains("xml") ||
            lower.contains("svg") ||
            lower.contains("html") ||
            lower.contains("css")
        if (textLike) return false
        if (bytes.isEmpty()) return false
        val checkLen = bytes.size.coerceAtMost(512)
        for (i in 0 until checkLen) {
            if (bytes[i] == 0.toByte()) return true
        }
        return lower.startsWith("image/") || lower.startsWith("audio/") || lower.startsWith("video/") ||
            lower.contains("font") || lower.contains("octet-stream") || lower.contains("zip")
    }

    private fun filePriority(entry: VfsEntry): Int = when {
        entry.path == "/index.html" -> 0
        entry.path.startsWith("/_inline/") -> 1
        entry.category in setOf("Config/File", "Icon/Config", "API/Data") -> 2
        entry.category in setOf("Script", "Stylesheet") -> 3
        !entry.isExternal -> 4
        else -> 5
    }

    fun fileEmoji(ext: String, category: String): String {
        val e = ext.lowercase()
        val c = category.lowercase()
        return when {
            c.contains("json") || e == "json" -> "🧩"
            c.contains("script") || e in setOf("js", "mjs", "ts", "jsx", "tsx") -> "📜"
            c.contains("style") || e in setOf("css", "scss") -> "🎨"
            c.contains("image") || e in setOf("png", "jpg", "jpeg", "gif", "webp", "svg", "ico") -> "🖼️"
            c.contains("config") || e in setOf("xml", "txt", "webmanifest", "map") -> "⚙️"
            c.contains("api") || c.contains("data") -> "⚡"
            c.contains("font") || e in setOf("woff", "woff2", "ttf") -> "🔤"
            else -> "📄"
        }
    }

    fun formatBytes(bytes: Long): String = when {
        bytes <= 0L -> "-"
        bytes < 1024L -> "${bytes}B"
        bytes < 1024L * 1024L -> String.format(Locale.US, "%.1fKB", bytes / 1024.0)
        else -> String.format(Locale.US, "%.2fMB", bytes / (1024.0 * 1024.0))
    }

    private fun extractOrigin(url: String): String {
        return try {
            val u = URI(url)
            "${u.scheme ?: "https"}://${u.authority ?: u.host ?: "example.com"}"
        } catch (_: Exception) {
            url.trimEnd('/')
        }
    }

    private fun extractSafeHost(url: String): String {
        return try {
            URI(url).host ?: "website"
        } catch (_: Exception) {
            "website"
        }
    }
}
