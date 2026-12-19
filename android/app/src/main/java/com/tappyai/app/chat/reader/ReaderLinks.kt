package com.tappyai.app.chat.reader

import java.net.URI

/**
 * Which links of an answer open the quick-read sheet instead of leaving the app (web `src/lib/chat/readerLinks.ts`, iOS `ReaderLinks`,
 * owner 15/11/2026: "bam vao link thi hien khung de doc tin luon"). ONE rule for every answer: an ordinary `https` link to another site.
 * What keeps its usual behaviour: a page that is not an article (a map, a video, a social network, a messenger), a booking or shopping site
 * (a page to ACT on: the partners Agoda, Vexere and Lazada and the other travel and shopping platforms always open where they belong), a
 * tracked partner link, a link of this site and a link with credentials. Pure.
 */
object ReaderLinks {
    private val NOT_READABLE = Regex(
        """(^|\.)(maps\.google\.[a-z.]+|maps\.app\.goo\.gl|goo\.gl|youtube\.com|youtu\.be|tiktok\.com|facebook\.com|fb\.com|fb\.watch|instagram\.com|x\.com|twitter\.com|threads\.net|zalo\.me|t\.me|wa\.me|messenger\.com)$""",
        RegexOption.IGNORE_CASE,
    )
    private val ACTION_SITES = Regex(
        """(^|\.)(agoda\.[a-z.]+|vexere\.com|lazada\.[a-z.]+|shopee\.[a-z.]+|tiki\.vn|booking\.com|traveloka\.com|trip\.com|klook\.com|food\.grab\.com|grab\.com|shopeefood\.vn|befood\.vn|baemin\.vn|cellphones\.com\.vn|dienmayxanh\.com|thegioididong\.com|dienmaycholon\.vn)$""",
        RegexOption.IGNORE_CASE,
    )
    private val WRAPPER_HOSTS = setOf("go.isclix.com")
    private const val MAX_URL = 1500

    /** The address a tap on [url] should read in the sheet, or null when the link keeps its usual behaviour. [ownHost] is this app's own site. */
    fun target(url: String, ownHost: String? = null): String? {
        if (url.isBlank() || url.length > MAX_URL || url.any { it.code < 0x21 || it.code == 0x7f }) return null
        val uri = runCatching { URI(url) }.getOrNull() ?: return null
        if (!"https".equals(uri.scheme, ignoreCase = true) || uri.userInfo != null) return null
        val rawHost = uri.host?.lowercase() ?: return null
        val host = rawHost.removePrefix("www.")
        if (ownHost != null && host == ownHost.lowercase().removePrefix("www.")) return null
        if (NOT_READABLE.containsMatchIn(host) || ACTION_SITES.containsMatchIn(host)) return null
        val path = uri.rawPath.orEmpty()
        if (rawHost.contains("google.") && path.startsWith("/maps")) return null
        if (rawHost in WRAPPER_HOSTS || path == "/go/at") return null
        return url
    }

    /** The host of an address without "www." (the sheet's heading while the page loads, or when it cannot be read). */
    fun hostOf(url: String): String =
        runCatching { URI(url).host.orEmpty().lowercase().removePrefix("www.") }.getOrDefault("")
}
