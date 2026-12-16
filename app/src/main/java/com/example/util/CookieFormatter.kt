package com.example.util

import java.net.URI

/**
 * Utility for formatting cookies into standard Netscape HTTP Cookie File format (.txt),
 * compatible with curl, wget, yt-dlp, and browser cookie exporters.
 */
object CookieFormatter {

    /**
     * Converts a raw cookie string (e.g. "name1=val1; name2=val2") for a target URL into
     * standard Netscape HTTP Cookie File text format.
     */
    fun toNetscapeFormat(targetUrl: String, rawCookies: String): String {
        val sb = StringBuilder()
        sb.append("# Netscape HTTP Cookie File\n")
        sb.append("# Exported by Termux Browser\n\n")

        if (rawCookies.isBlank()) {
            return sb.toString()
        }

        val uri = try {
            val u = if (targetUrl.startsWith("http://", ignoreCase = true) || targetUrl.startsWith("https://", ignoreCase = true)) {
                targetUrl
            } else {
                "https://$targetUrl"
            }
            URI(u)
        } catch (_: Exception) {
            null
        }

        val host = uri?.host ?: targetUrl.replace(Regex("^https?://"), "").split("/")[0].split(":")[0]
        val cleanHost = host.lowercase().trim()
        val baseDomain = if (cleanHost.startsWith("www.")) cleanHost.removePrefix("www.") else cleanHost
        val dotDomain = if (baseDomain.startsWith(".")) baseDomain else ".$baseDomain"

        val defaultExpiry = (System.currentTimeMillis() / 1000L) + (31536000L * 2L) // 2 years in the future

        val parts = rawCookies.split(";")
        for (part in parts) {
            val trimmed = part.trim()
            val eq = trimmed.indexOf('=')
            if (eq > 0) {
                val name = trimmed.substring(0, eq).trim()
                val value = trimmed.substring(eq + 1).trim()
                if (name.isNotEmpty()) {
                    // Check if host-specific cookie or root domain cookie
                    val isHostOnly = name.equals("csm-hit", ignoreCase = true) ||
                            name.equals("rxc", ignoreCase = true) ||
                            (cleanHost.startsWith("www.") && (name.contains("hit") || name.length <= 3))

                    val domain = if (isHostOnly && cleanHost.startsWith("www.")) cleanHost else dotDomain
                    val includeSubdomains = if (domain.startsWith(".")) "TRUE" else "FALSE"
                    val path = "/"
                    val secure = if (isHostOnly) "FALSE" else "TRUE"

                    sb.append(domain).append("\t")
                        .append(includeSubdomains).append("\t")
                        .append(path).append("\t")
                        .append(secure).append("\t")
                        .append(defaultExpiry).append("\t")
                        .append(name).append("\t")
                        .append(value).append("\n")
                }
            }
        }
        return sb.toString()
    }
}
