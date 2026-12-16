package com.example.util

import android.webkit.CookieManager
import com.example.server.BrowserController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.URI
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Full Website / Domain Source ZIP Exporter.
 * Captures rendered HTML, directory structure tree, HTTP headers snapshot,
 * well-known config files (robots.txt, sitemap.xml, manifest.json),
 * and all discovered frontend code/assets (JS, CSS, JSON, SVG, images, fonts)
 * into a structured, zip-slip-safe .zip archive.
 */
object SiteZipExporter {

    private const val DEFAULT_MAX_FILES = 60
    private const val MAX_SINGLE_FILE_BYTES = 2 * 1024 * 1024 // 2 MB per asset
    private const val MAX_TOTAL_ZIP_SOURCE_BYTES = 20 * 1024 * 1024 // 20 MB total cap
    private const val MAX_CONCURRENT_DOWNLOADS = 6

    private val okHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    data class SiteZipResult(
        val zipBytes: ByteArray,
        val filename: String,
        val targetUrl: String,
        val host: String,
        val filesArchived: Int,
        val totalAssetsDiscovered: Int,
        val failedCount: Int,
        val totalBytes: Int,
        val summaryText: String
    )

    data class AssetEntry(
        val url: String,
        val zipPath: String,
        val category: String
    )

    /**
     * Sanitizes any URL path into a safe relative ZIP entry path (prevents Zip Slip / path traversal).
     */
    fun sanitizeZipEntryPath(rawPath: String, defaultName: String = "index.html"): String {
        val withoutQuery = rawPath.substringBefore("?").substringBefore("#")
        val normalized = withoutQuery
            .replace('\\', '/')
            .split("/")
            .filter { it.isNotBlank() && it != "." && it != ".." }
            .map { segment ->
                segment.replace(Regex("[^a-zA-Z0-9._\\-+]"), "_").take(80)
            }
            .filter { it.isNotBlank() }
            .joinToString("/")

        return when {
            normalized.isBlank() -> defaultName
            normalized.endsWith("/") -> "${normalized}index.html"
            else -> normalized
        }
    }

    /**
     * Builds an in-memory ZIP archive from a map of relative paths -> file bytes.
     * Pure JVM compatible for fast unit testing.
     */
    fun createZipArchive(entries: Map<String, ByteArray>): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            val usedPaths = mutableSetOf<String>()
            for ((rawPath, content) in entries) {
                var safePath = sanitizeZipEntryPath(rawPath, "file.bin")
                if (usedPaths.contains(safePath)) {
                    var idx = 1
                    val dot = safePath.lastIndexOf('.')
                    val base = if (dot > 0) safePath.substring(0, dot) else safePath
                    val ext = if (dot > 0) safePath.substring(dot) else ""
                    while (usedPaths.contains("${base}_$idx$ext")) {
                        idx++
                    }
                    safePath = "${base}_$idx$ext"
                }
                usedPaths.add(safePath)
                zos.putNextEntry(ZipEntry(safePath))
                zos.write(content)
                zos.closeEntry()
            }
        }
        return baos.toByteArray()
    }

    /**
     * Exports the active browser page or a given target URL + all its code & assets into a ZIP archive.
     */
    suspend fun exportSiteToZip(
        controller: BrowserController,
        requestedUrl: String? = null,
        includeExternal: Boolean = false,
        maxFiles: Int = DEFAULT_MAX_FILES,
        onProgress: (String) -> Unit = {}
    ): SiteZipResult = withContext(Dispatchers.IO) {
        val normalizedUrl = requestedUrl?.trim()?.takeIf { it.isNotBlank() }?.let { raw ->
            if (raw.startsWith("http://") || raw.startsWith("https://")) raw else "https://$raw"
        }

        if (normalizedUrl != null) {
            onProgress("Loading $normalizedUrl...")
            controller.openUrl(normalizedUrl, waitForLoad = true)
        }

        onProgress("Capturing rendered HTML & DOM asset map...")
        val renderedHtml = controller.getPageSource()
        val extractionRaw = controller.executeJs(WebsiteStructureExtractor.buildExtractionJs())
        val structure = WebsiteStructureExtractor.parseAndBuildTree(extractionRaw)

        val effectiveUrl = structure.targetUrl.takeIf { it.startsWith("http") }
            ?: normalizedUrl
            ?: (controller.getBrowserState()["url"] as? String)
            ?: "https://example.com"

        val host = extractSafeHost(effectiveUrl)
        val rootFolder = sanitizeZipEntryPath(host, "website")

        val zipFiles = linkedMapOf<String, ByteArray>()
        zipFiles["$rootFolder/index.html"] = renderedHtml.toByteArray(Charsets.UTF_8)
        zipFiles["$rootFolder/STRUCTURE_TREE.txt"] = structure.asciiTree.toByteArray(Charsets.UTF_8)

        // Fetch live HTTP response headers of main URL
        onProgress("Capturing HTTP response headers...")
        val headersSnapshot = fetchHeadersSnapshot(effectiveUrl)
        zipFiles["$rootFolder/HTTP_HEADERS.txt"] = headersSnapshot.toByteArray(Charsets.UTF_8)

        // Build candidate asset queue (code/scripts/css/config first, then images/fonts/routes)
        val candidates = buildAssetDownloadQueue(
            structure = structure,
            rootFolder = rootFolder,
            baseUrl = effectiveUrl,
            includeExternal = includeExternal,
            maxFiles = maxFiles.coerceIn(5, 150)
        )

        onProgress("Downloading ${candidates.size} code & asset files...")

        val downloadedMeta = mutableListOf<JSONObject>()
        val failedUrls = mutableListOf<String>()
        val totalSourceBytes = AtomicInteger(renderedHtml.length)
        val completedCount = AtomicInteger(0)
        val semaphore = Semaphore(MAX_CONCURRENT_DOWNLOADS)

        val results = coroutineScope {
            candidates.map { asset ->
                async(Dispatchers.IO) {
                    semaphore.withPermit {
                        if (totalSourceBytes.get() >= MAX_TOTAL_ZIP_SOURCE_BYTES) {
                            return@withPermit Pair<AssetEntry, ByteArray?>(asset, null)
                        }
                        val bytes = downloadAssetBytes(asset.url, effectiveUrl)
                        val done = completedCount.incrementAndGet()
                        if (done % 5 == 0 || done == candidates.size) {
                            onProgress("Downloaded $done/${candidates.size} assets...")
                        }
                        if (bytes != null && bytes.size <= MAX_SINGLE_FILE_BYTES) {
                            if (totalSourceBytes.addAndGet(bytes.size) <= MAX_TOTAL_ZIP_SOURCE_BYTES) {
                                Pair(asset, bytes)
                            } else {
                                Pair(asset, null)
                            }
                        } else {
                            Pair(asset, null)
                        }
                    }
                }
            }.awaitAll()
        }

        for ((asset, bytes) in results) {
            if (bytes != null) {
                zipFiles[asset.zipPath] = bytes
                downloadedMeta.add(
                    JSONObject().apply {
                        put("url", asset.url)
                        put("zipPath", asset.zipPath)
                        put("category", asset.category)
                        put("bytes", bytes.size)
                    }
                )
            } else {
                failedUrls.add(asset.url)
            }
        }

        // Write export manifest report inside ZIP
        val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss z", Locale.US).format(Date())
        val manifestJson = JSONObject().apply {
            put("tool", "Termux Browser Full Site Source Exporter")
            put("targetUrl", effectiveUrl)
            put("host", host)
            put("exportedAt", timestamp)
            put("filesArchived", zipFiles.size + 1)
            put("assetsDownloaded", downloadedMeta.size)
            put("assetsFailed", failedUrls.size)
            put("includeExternal", includeExternal)
            put("downloadedFiles", JSONArray(downloadedMeta))
            put("failedUrls", JSONArray(failedUrls.take(50)))
        }
        zipFiles["$rootFolder/MANIFEST_REPORT.json"] = manifestJson.toString(2).toByteArray(Charsets.UTF_8)

        onProgress("Compressing ${zipFiles.size} files into ZIP...")
        val zipBytes = createZipArchive(zipFiles)

        val dateSlug = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
        val zipFileName = "${rootFolder}_source_$dateSlug.zip"
        val sizeKb = String.format(Locale.US, "%.1f KB", zipBytes.size / 1024.0)

        val summary = buildString {
            appendLine("==================================================")
            appendLine("  📦 Full Website Source ZIP Ready!")
            appendLine("==================================================")
            appendLine("  Target     : $effectiveUrl")
            appendLine("  Archive    : $zipFileName ($sizeKb)")
            appendLine("  Files Saved: ${zipFiles.size} (HTML + Tree + Headers + ${downloadedMeta.size} assets)")
            appendLine("  Skipped    : ${failedUrls.size}")
            appendLine("==================================================")
        }

        SiteZipResult(
            zipBytes = zipBytes,
            filename = zipFileName,
            targetUrl = effectiveUrl,
            host = host,
            filesArchived = zipFiles.size,
            totalAssetsDiscovered = structure.totalFiles,
            failedCount = failedUrls.size,
            totalBytes = zipBytes.size,
            summaryText = summary
        )
    }

    private fun buildAssetDownloadQueue(
        structure: WebsiteStructureExtractor.StructureResult,
        rootFolder: String,
        baseUrl: String,
        includeExternal: Boolean,
        maxFiles: Int
    ): List<AssetEntry> {
        val seenUrls = mutableSetOf<String>()
        val priorityList = mutableListOf<AssetEntry>()
        val secondaryList = mutableListOf<AssetEntry>()

        fun addCandidate(url: String, path: String, category: String, highPriority: Boolean, isExternal: Boolean = false) {
            if (!url.startsWith("http://") && !url.startsWith("https://")) return
            if (!seenUrls.add(url)) return

            val safeRel = sanitizeZipEntryPath(path, "asset_${seenUrls.size}.txt")
            val finalZipPath = if (isExternal) {
                val extHost = extractSafeHost(url)
                "$rootFolder/external/$extHost/$safeRel"
            } else {
                "$rootFolder/$safeRel"
            }

            val entry = AssetEntry(url = url, zipPath = finalZipPath, category = category)
            if (highPriority) priorityList.add(entry) else secondaryList.add(entry)
        }

        // Prioritize code & config assets (JS, CSS, JSON, XML, HTML, manifest, robots)
        val highPriorityCategories = setOf("Script", "Stylesheet", "Config/File", "Icon/Config")
        val highPriorityExts = setOf("js", "mjs", "css", "json", "xml", "txt", "svg", "html", "htm", "map")

        for (file in structure.files) {
            val isCode = file.category in highPriorityCategories || file.extension.lowercase() in highPriorityExts
            val isMediaOrImg = file.category in setOf("Image", "Font/Asset")
            // Skip crawling arbitrary HTML page links unless they have a concrete file extension, to keep ZIP focused & fast
            val isNavRoute = file.category == "Route/Page" && file.extension.isBlank()
            if (isNavRoute) continue

            val targetPath = when {
                file.pathname == "/" || file.pathname.isBlank() -> continue
                file.extension.isBlank() && file.category == "Script" -> "${file.pathname.trimEnd('/')}.js"
                file.extension.isBlank() && file.category == "Stylesheet" -> "${file.pathname.trimEnd('/')}.css"
                else -> file.pathname
            }

            if (isCode) {
                addCandidate(file.url, targetPath, file.category, highPriority = true)
            } else if (isMediaOrImg) {
                addCandidate(file.url, targetPath, file.category, highPriority = false)
            }
        }

        // Always try standard web config files on same origin
        try {
            val uri = URI(baseUrl)
            val origin = "${uri.scheme ?: "https"}://${uri.authority}"
            addCandidate("$origin/robots.txt", "robots.txt", "Config/File", highPriority = true)
            addCandidate("$origin/sitemap.xml", "sitemap.xml", "Config/File", highPriority = true)
            addCandidate("$origin/manifest.json", "manifest.json", "Config/File", highPriority = true)
            addCandidate("$origin/.well-known/security.txt", ".well-known/security.txt", "Config/File", highPriority = true)
        } catch (_: Exception) {}

        // Optionally include external CDN scripts/CSS from raw JSON
        if (includeExternal) {
            try {
                val json = JSONObject(structure.rawJson)
                val extArr = json.optJSONArray("external") ?: JSONArray()
                for (i in 0 until extArr.length()) {
                    val obj = extArr.optJSONObject(i) ?: continue
                    val extUrl = obj.optString("url", "")
                    val extCat = obj.optString("category", "External")
                    if (extCat == "Script" || extCat == "Stylesheet") {
                        val path = try {
                            URI(extUrl).path.ifBlank { "asset_$i.js" }
                        } catch (_: Exception) {
                            "asset_$i.js"
                        }
                        addCandidate(extUrl, path, extCat, highPriority = false, isExternal = true)
                    }
                }
            } catch (_: Exception) {}
        }

        return (priorityList + secondaryList).take(maxFiles)
    }

    private fun downloadAssetBytes(assetUrl: String, referer: String): ByteArray? {
        return try {
            val cookies = try {
                CookieManager.getInstance().getCookie(assetUrl)
            } catch (_: Throwable) {
                null
            }
            val reqBuilder = Request.Builder()
                .url(assetUrl)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36")
                .header("Referer", referer)
            if (!cookies.isNullOrBlank()) {
                reqBuilder.header("Cookie", cookies)
            }

            okHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val body = resp.body ?: return null
                val contentLength = body.contentLength()
                if (contentLength > MAX_SINGLE_FILE_BYTES) return null

                val stream = body.byteStream()
                val out = ByteArrayOutputStream()
                val buf = ByteArray(8192)
                var total = 0
                while (true) {
                    val read = stream.read(buf)
                    if (read == -1) break
                    total += read
                    if (total > MAX_SINGLE_FILE_BYTES) return null
                    out.write(buf, 0, read)
                }
                out.toByteArray()
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun fetchHeadersSnapshot(url: String): String {
        return try {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/124.0.0.0 Mobile Safari/537.36")
                .build()
            okHttpClient.newCall(req).execute().use { resp ->
                buildString {
                    appendLine("URL: $url")
                    appendLine("HTTP ${resp.code} ${resp.message}")
                    appendLine("Protocol: ${resp.protocol}")
                    appendLine("--------------------------------------------------")
                    for (i in 0 until resp.headers.size) {
                        appendLine("${resp.headers.name(i)}: ${resp.headers.value(i)}")
                    }
                }
            }
        } catch (e: Exception) {
            "Failed to capture HTTP headers for $url: ${e.message}"
        }
    }

    private fun extractSafeHost(url: String): String {
        return try {
            URI(url).host?.replace(Regex("[^a-zA-Z0-9._\\-]"), "_")?.ifBlank { "website" } ?: "website"
        } catch (_: Exception) {
            "website"
        }
    }
}
