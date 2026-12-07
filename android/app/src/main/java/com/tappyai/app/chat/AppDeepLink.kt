package com.tappyai.app.chat

import java.net.URI

/**
 * The address an installed app opens for the same page as a web address — iOS `AppDeepLink`: one table by site, never by the place or the
 * question. Only a page an app can open directly (a TikTok clip, a YouTube video); everything else stays a web address (null).
 * Without it an https link opens the browser even when the app is installed (UAT 07/12: TikTok and YouTube installed, Chrome opened).
 */
internal fun appDeepLink(url: String): String? {
    val uri = runCatching { URI(url.trim()) }.getOrNull() ?: return null
    val host = uri.host?.lowercase() ?: return null
    val path = uri.rawPath.orEmpty()
    fun idOk(id: String) = id.isNotEmpty() && id.all { it.isLetterOrDigit() || it == '-' || it == '_' }
    return when {
        host == "tiktok.com" || host.endsWith(".tiktok.com") -> {
            val parts = path.split('/').filter { it.isNotEmpty() }
            val i = parts.indexOf("video")
            val id = parts.getOrNull(i + 1)
            if (i >= 0 && id != null && id.all { it in '0'..'9' }) "snssdk1233://aweme/detail/$id" else null
        }
        host == "youtube.com" || host.endsWith(".youtube.com") -> {
            val id = uri.rawQuery.orEmpty().split('&').firstOrNull { it.startsWith("v=") }?.substring(2).orEmpty()
            // Android's YouTube app answers `vnd.youtube://<id>` (iOS's `youtube://` is not registered there)
            if (path == "/watch" && idOk(id) && id.none { it == '%' }) "vnd.youtube://$id" else null
        }
        host == "youtu.be" -> path.removePrefix("/").takeIf { idOk(it) }?.let { "vnd.youtube://$it" }
        else -> null
    }
}
