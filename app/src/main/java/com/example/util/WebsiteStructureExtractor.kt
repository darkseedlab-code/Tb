package com.example.util

import org.json.JSONArray
import org.json.JSONObject

/**
 * Extracts, analyzes, and builds a comprehensive directory & file structure tree
 * of any website by analyzing rendered DOM, scripts, stylesheets, media, routes,
 * APIs, AND real browser-loaded network resources via PerformanceResourceTiming.
 */
object WebsiteStructureExtractor {

    /**
     * Client-side JavaScript snippet that extracts all internal and external asset URLs,
     * stylesheets, scripts, media, forms, sitemaps, API endpoints, and real loaded
     * browser resources (`performance.getEntriesByType('resource')`).
     */
    fun buildExtractionJs(): String {
        return """
            (function() {
                try {
                    var baseHref = window.location.href;
                    var currentHost = window.location.hostname;
                    
                    var files = [];
                    var externalAssets = [];
                    var seenUrls = {};

                    function inferCategory(path, initiator, fallbackCat) {
                        var lower = (path || '').toLowerCase();
                        if (lower.endsWith('.js') || lower.endsWith('.mjs') || lower.endsWith('.jsx') || initiator === 'script') return 'Script';
                        if (lower.endsWith('.css') || lower.endsWith('.scss') || initiator === 'css') return 'Stylesheet';
                        if (/\.(png|jpe?g|gif|webp|svg|ico|bmp|avif)$/.test(lower) || initiator === 'img') return 'Image';
                        if (/\.(mp4|webm|m3u8|mp3|wav|ogg|mov)$/.test(lower) || initiator === 'video' || initiator === 'audio') return 'Media';
                        if (/\.(woff2?|ttf|eot|otf)$/.test(lower)) return 'Font/Asset';
                        if (/\.(json|xml|yaml|yml|txt|webmanifest|map)$/.test(lower)) return 'Config/File';
                        if (initiator === 'fetch' || initiator === 'xmlhttprequest') return 'API/Data';
                        return fallbackCat || 'Asset';
                    }

                    function addAsset(rawUrl, category, tag, transferSize) {
                        if (!rawUrl || typeof rawUrl !== 'string') return;
                        var trimmed = rawUrl.trim();
                        if (!trimmed || trimmed.startsWith('data:') || trimmed.startsWith('blob:') || trimmed.startsWith('javascript:') || trimmed.startsWith('#')) return;

                        try {
                            var resolved = new URL(trimmed, baseHref);
                            if (resolved.protocol !== 'http:' && resolved.protocol !== 'https:') return;
                            var fullUrl = resolved.href;
                            if (seenUrls[fullUrl]) return;
                            seenUrls[fullUrl] = true;

                            var path = resolved.pathname || '/';
                            var lastSlash = path.lastIndexOf('/');
                            var filename = lastSlash !== -1 ? path.substring(lastSlash + 1) : path;
                            var dotIdx = filename.lastIndexOf('.');
                            var extension = dotIdx !== -1 ? filename.substring(dotIdx + 1).toLowerCase() : '';
                            var sizeVal = (typeof transferSize === 'number' && transferSize > 0) ? transferSize : 0;

                            if (resolved.hostname === currentHost || resolved.hostname.endsWith('.' + currentHost)) {
                                files.push({
                                    url: fullUrl,
                                    host: resolved.hostname,
                                    pathname: path,
                                    filename: filename || '/',
                                    extension: extension,
                                    category: category,
                                    tag: tag,
                                    query: resolved.search || '',
                                    size: sizeVal,
                                    isExternal: false
                                });
                            } else {
                                externalAssets.push({
                                    url: fullUrl,
                                    host: resolved.hostname,
                                    pathname: path,
                                    filename: filename || '/',
                                    extension: extension,
                                    category: category,
                                    tag: tag,
                                    query: resolved.search || '',
                                    size: sizeVal,
                                    isExternal: true
                                });
                            }
                        } catch(e) {}
                    }

                    // 0. Real loaded browser network resources (PerformanceResourceTiming API)
                    // Captures real SPA bundles, CDN JS/CSS, XHR/fetch endpoints, fonts & images!
                    if (window.performance && typeof performance.getEntriesByType === 'function') {
                        try {
                            var perfEntries = performance.getEntriesByType('resource') || [];
                            for (var p = 0; p < perfEntries.length && p < 300; p++) {
                                var entry = perfEntries[p];
                                if (entry && entry.name) {
                                    var pCat = inferCategory(entry.name.split('?')[0], entry.initiatorType || '', 'Loaded Resource');
                                    addAsset(entry.name, pCat, 'perf:' + (entry.initiatorType || 'res'), entry.transferSize || entry.decodedBodySize || 0);
                                }
                            }
                        } catch(e) {}
                    }

                    // 1. Scripts (JS / Modules)
                    document.querySelectorAll('script[src]').forEach(function(s) {
                        addAsset(s.src || s.getAttribute('src'), 'Script', 'script', 0);
                    });

                    // 2. Stylesheets (CSS)
                    document.querySelectorAll('link[rel*=stylesheet], link[as=style]').forEach(function(l) {
                        addAsset(l.href || l.getAttribute('href'), 'Stylesheet', 'link', 0);
                    });

                    // 3. Fonts & Preloaded Assets
                    document.querySelectorAll('link[as=font], link[rel=preload]').forEach(function(l) {
                        addAsset(l.href || l.getAttribute('href'), 'Font/Asset', 'link', 0);
                    });

                    // 4. Icons, Favicon, Manifest
                    document.querySelectorAll('link[rel*=icon], link[rel=manifest]').forEach(function(l) {
                        addAsset(l.href || l.getAttribute('href'), 'Icon/Config', 'link', 0);
                    });

                    // 5. Images
                    document.querySelectorAll('img[src], img[data-src], picture source[srcset]').forEach(function(i) {
                        addAsset(i.src || i.getAttribute('src') || i.getAttribute('data-src'), 'Image', 'img', 0);
                    });

                    // 6. Media (Video / Audio)
                    document.querySelectorAll('video[src], audio[src], video source[src], audio source[src]').forEach(function(m) {
                        addAsset(m.src || m.getAttribute('src'), 'Media', 'media', 0);
                    });

                    // 7. Internal Links & Page Routes
                    document.querySelectorAll('a[href]').forEach(function(a) {
                        addAsset(a.href || a.getAttribute('href'), 'Route/Page', 'a', 0);
                    });

                    // 8. Form Actions & API targets
                    document.querySelectorAll('form[action]').forEach(function(f) {
                        addAsset(f.action || f.getAttribute('action'), 'API/Form', 'form', 0);
                    });

                    // 9. IFrames
                    document.querySelectorAll('iframe[src]').forEach(function(f) {
                        addAsset(f.src || f.getAttribute('src'), 'IFrame', 'iframe', 0);
                    });

                    // 10. Scan inline HTML source for discovered relative paths & endpoints
                    var pageHtml = document.documentElement.innerHTML;
                    var pathRegex = /(?:["'])(?:\/|https?:\/\/[a-zA-Z0-9.-]+)(\/[a-zA-Z0-9_.-]+)*(?:\?[a-zA-Z0-9_=&.-]+)?(?:["'])/g;
                    var match;
                    var limit = 0;
                    while ((match = pathRegex.exec(pageHtml)) !== null && limit < 200) {
                        limit++;
                        var found = match[0].replace(/['"]/g, '');
                        if (found.length > 2 && (found.startsWith('/') || found.includes(currentHost))) {
                            addAsset(found, 'Discovered Path', 'code', 0);
                        }
                    }

                    // Standard well-known files
                    addAsset('/favicon.ico', 'Icon/Config', 'standard', 0);
                    addAsset('/robots.txt', 'Config/File', 'standard', 0);
                    addAsset('/sitemap.xml', 'Config/File', 'standard', 0);

                    return JSON.stringify({
                        status: 'ok',
                        targetUrl: baseHref,
                        host: currentHost,
                        title: document.title || 'Untitled',
                        totalFiles: files.length,
                        totalExternal: externalAssets.length,
                        files: files,
                        external: externalAssets.slice(0, 150)
                    });
                } catch(err) {
                    return JSON.stringify({ status: 'error', error: err.message });
                }
            })();
        """.trimIndent()
    }

    data class SiteFileItem(
        val url: String,
        val pathname: String,
        val filename: String,
        val extension: String,
        val category: String,
        val tag: String,
        val query: String,
        val host: String = "",
        val size: Long = 0L,
        val isExternal: Boolean = false
    )

    data class StructureResult(
        val targetUrl: String,
        val host: String,
        val title: String,
        val totalFiles: Int,
        val totalExternal: Int,
        val files: List<SiteFileItem>,
        val externalFiles: List<SiteFileItem> = emptyList(),
        val categoriesSummary: Map<String, Int>,
        val asciiTree: String,
        val rawJson: String
    )

    private class TreeNode(
        val name: String,
        val isDirectory: Boolean,
        var category: String? = null,
        var extension: String? = null
    ) {
        val children = sortedMapOf<String, TreeNode>(compareBy { it.lowercase() })
    }

    /**
     * Parses the raw JSON string returned by WebView evaluation into a structured
     * hierarchy and generates an ASCII tree structure (including real CDN/external resources).
     */
    fun parseAndBuildTree(rawJson: String): StructureResult {
        val cleaned = DomInspector.cleanJsonResult(rawJson)
        val json = try {
            JSONObject(cleaned)
        } catch (_: Exception) {
            JSONObject().apply {
                put("status", "error")
                put("targetUrl", "unknown")
                put("host", "unknown")
                put("title", "Error parsing response")
                put("files", JSONArray())
            }
        }

        val targetUrl = json.optString("targetUrl", "https://example.com")
        val host = json.optString("host", "example.com")
        val title = json.optString("title", "Website")
        val filesArray = json.optJSONArray("files") ?: JSONArray()
        val extArray = json.optJSONArray("external") ?: JSONArray()
        val totalExternal = json.optInt("totalExternal", extArray.length())

        val fileList = mutableListOf<SiteFileItem>()
        val externalList = mutableListOf<SiteFileItem>()
        val categoryCounts = mutableMapOf<String, Int>()

        val rootNode = TreeNode(name = "${protocolHost(targetUrl)}/", isDirectory = true)

        for (i in 0 until filesArray.length()) {
            val itemObj = filesArray.getJSONObject(i)
            val path = itemObj.optString("pathname", "/").trim()
            val category = itemObj.optString("category", "General")
            val ext = itemObj.optString("extension", "")
            val filename = itemObj.optString("filename", "")
            val fullUrl = itemObj.optString("url", "")
            val tag = itemObj.optString("tag", "")
            val query = itemObj.optString("query", "")
            val itemHost = itemObj.optString("host", host)
            val size = itemObj.optLong("size", 0L)

            fileList.add(
                SiteFileItem(
                    url = fullUrl,
                    pathname = path,
                    filename = filename,
                    extension = ext,
                    category = category,
                    tag = tag,
                    query = query,
                    host = itemHost,
                    size = size,
                    isExternal = false
                )
            )

            categoryCounts[category] = (categoryCounts[category] ?: 0) + 1
            insertPathIntoTree(rootNode, path, category, ext)
        }

        for (i in 0 until extArray.length()) {
            val extObj = extArray.optJSONObject(i) ?: continue
            val extUrl = extObj.optString("url", "")
            val extHost = extObj.optString("host", "")
            val extPath = extObj.optString("pathname", "/").ifBlank { "/" }
            val extFilename = extObj.optString("filename", "")
            val extExt = extObj.optString("extension", "")
            val extCat = extObj.optString("category", "External")
            val extTag = extObj.optString("tag", "")
            val extQuery = extObj.optString("query", "")
            val extSize = extObj.optLong("size", 0L)

            externalList.add(
                SiteFileItem(
                    url = extUrl,
                    pathname = extPath,
                    filename = extFilename,
                    extension = extExt,
                    category = extCat,
                    tag = extTag,
                    query = extQuery,
                    host = extHost,
                    size = extSize,
                    isExternal = true
                )
            )

            if (extHost.isNotBlank()) {
                val virtualExtPath = "/_external/$extHost/${extPath.removePrefix("/")}"
                insertPathIntoTree(rootNode, virtualExtPath, extCat, extExt)
            }
        }

        val treeBuilder = StringBuilder()
        treeBuilder.appendLine("================================================================================")
        treeBuilder.appendLine("  🌐 Website File & Asset Structure: $targetUrl")
        treeBuilder.appendLine("  🏷️  Title: $title")
        treeBuilder.appendLine("  📊 Same-Origin Assets: ${fileList.size} | CDN/External Loaded Files: ${externalList.size}")
        val summaryLine = categoryCounts.entries.joinToString(" | ") { "${it.key}: ${it.value}" }
        if (summaryLine.isNotBlank()) {
            treeBuilder.appendLine("  📂 Breakdown: $summaryLine")
        }
        treeBuilder.appendLine("  💡 Browse live without saving: tbrowser explore \"$targetUrl\"")
        treeBuilder.appendLine("  💾 Save real files to Termux : tbrowser save \"$targetUrl\"")
        treeBuilder.appendLine("================================================================================")
        treeBuilder.appendLine("$targetUrl/")

        renderAsciiTree(rootNode, treeBuilder, prefix = "", isLast = true, isRoot = true)

        treeBuilder.appendLine("================================================================================")

        return StructureResult(
            targetUrl = targetUrl,
            host = host,
            title = title,
            totalFiles = fileList.size,
            totalExternal = totalExternal,
            files = fileList,
            externalFiles = externalList,
            categoriesSummary = categoryCounts,
            asciiTree = treeBuilder.toString(),
            rawJson = cleaned
        )
    }

    private fun protocolHost(url: String): String {
        return try {
            val u = java.net.URI(url)
            "${u.scheme ?: "https"}://${u.host ?: url}"
        } catch (_: Exception) {
            url
        }
    }

    private fun insertPathIntoTree(root: TreeNode, path: String, category: String, extension: String) {
        val cleanPath = path.removePrefix("/").removeSuffix("/")
        if (cleanPath.isEmpty()) {
            root.children["/ (root)"] = TreeNode(name = "/ (index/root)", isDirectory = false, category = "Route/Page", extension = "html")
            return
        }

        val segments = cleanPath.split("/").filter { it.isNotEmpty() }
        var current = root

        for (i in segments.indices) {
            val segment = segments[i]
            val isLastSegment = (i == segments.size - 1)

            if (isLastSegment) {
                val isDir = segment.indexOf('.') == -1 &&
                    !category.equals("Script", true) &&
                    !category.equals("Stylesheet", true) &&
                    !category.equals("Image", true) &&
                    !category.equals("Font/Asset", true) &&
                    !category.equals("Media", true) &&
                    !category.equals("API/Data", true)
                val existing = current.children[segment]
                if (existing == null) {
                    current.children[segment] = TreeNode(
                        name = segment,
                        isDirectory = isDir,
                        category = category,
                        extension = extension
                    )
                } else {
                    existing.category = category
                    existing.extension = extension
                }
            } else {
                var dirNode = current.children[segment]
                if (dirNode == null) {
                    dirNode = TreeNode(name = "$segment/", isDirectory = true)
                    current.children[segment] = dirNode
                }
                current = dirNode
            }
        }
    }

    private fun renderAsciiTree(
        node: TreeNode,
        builder: StringBuilder,
        prefix: String,
        isLast: Boolean,
        isRoot: Boolean = false
    ) {
        if (!isRoot) {
            val connector = if (isLast) "└── " else "├── "
            val icon = getFileIcon(node.name, node.isDirectory, node.extension, node.category)
            val catLabel = if (!node.isDirectory && node.category != null) " [${node.category}]" else ""
            builder.appendLine("$prefix$connector$icon ${node.name}$catLabel")
        }

        val childrenList = node.children.values.toList()
        for (i in childrenList.indices) {
            val child = childrenList[i]
            val isLastChild = (i == childrenList.size - 1)
            val nextPrefix = if (isRoot) "" else if (isLast) "$prefix    " else "$prefix│   "
            renderAsciiTree(child, builder, nextPrefix, isLastChild, isRoot = false)
        }
    }

    private fun getFileIcon(name: String, isDir: Boolean, ext: String?, category: String?): String {
        if (isDir) return "📁"
        val lowerExt = ext?.lowercase() ?: ""
        val lowerCat = category?.lowercase() ?: ""

        return when {
            lowerCat.contains("script") || lowerExt in listOf("js", "mjs", "ts", "jsx", "tsx") -> "📜"
            lowerCat.contains("stylesheet") || lowerExt in listOf("css", "scss", "sass", "less") -> "🎨"
            lowerCat.contains("image") || lowerExt in listOf("png", "jpg", "jpeg", "gif", "svg", "webp", "ico", "bmp") -> "🖼️"
            lowerCat.contains("media") || lowerExt in listOf("mp4", "webm", "mp3", "wav", "ogg", "mov") -> "🎬"
            lowerCat.contains("font") || lowerExt in listOf("woff", "woff2", "ttf", "eot", "otf") -> "🔤"
            lowerCat.contains("api") || lowerCat.contains("form") -> "⚡"
            lowerCat.contains("config") || lowerExt in listOf("json", "xml", "yaml", "yml", "env", "conf") -> "⚙️"
            lowerExt in listOf("html", "htm", "php", "asp", "aspx", "jsp") -> "📄"
            lowerExt in listOf("pdf", "doc", "docx", "txt", "csv", "md") -> "📑"
            else -> "📄"
        }
    }
}
