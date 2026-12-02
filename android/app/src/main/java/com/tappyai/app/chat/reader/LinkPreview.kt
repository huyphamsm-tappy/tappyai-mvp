package com.tappyai.app.chat.reader

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull

/**
 * What `GET /api/link-preview?u=` returned for a page: its own title, site, date, description and first passages. `ok == false` is a page that
 * cannot be read automatically (many news sites block it): the sheet then shows the address and the button to the original page, so a tap
 * never leads nowhere. A response is data: every text is bounded and made one line, a missing or wrong field is simply absent.
 */
data class LinkPreview(
    val ok: Boolean = false,
    val title: String? = null,
    val siteName: String? = null,
    val description: String? = null,
    /** The date part of the page's date as dd/MM/yyyy, or null. */
    val publishedOn: String? = null,
    val passages: List<String> = emptyList(),
) {
    companion object {
        private val json = Json { ignoreUnknownKeys = true; isLenient = true }
        private val DATE = Regex("""^(\d{4})-(\d{2})-(\d{2})""")

        fun read(body: String): LinkPreview {
            val o = runCatching { json.parseToJsonElement(body) }.getOrNull() as? JsonObject ?: return LinkPreview()
            if ((o["ok"] as? JsonPrimitive)?.booleanOrNull != true) return LinkPreview()
            val description = text(o["description"], 600)?.takeUnless(::looksLikeCode)
            val passages = ((o["passages"] as? JsonArray) ?: JsonArray(emptyList()))
                .mapNotNull { text(it, 800) }.filterNot(::looksLikeCode).take(8)
            val date = text(o["publishedAt"], 40)?.let { s ->
                DATE.find(s)?.let { m -> "${m.groupValues[3]}/${m.groupValues[2]}/${m.groupValues[1]}" }
            }
            return LinkPreview(true, text(o["title"], 200), text(o["siteName"], 80), description, date, passages)
        }

        private fun text(any: Any?, max: Int): String? {
            val s = (any as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull ?: return null
            val t = s.map { if (it.code < 0x20 || it.code == 0x7f) ' ' else it }.joinToString("")
                .split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ")
            return if (t.isEmpty()) null else t.take(max)
        }

        /** True for a text that is CSS, JavaScript or JSON-ish markup rather than something a person wrote (iOS `LinkPreview.looksLikeCode`). */
        fun looksLikeCode(s: String): Boolean {
            val t = s.trim()
            if (t.isEmpty()) return false
            val lower = t.lowercase()
            val starts = listOf("@charset", "@import", "@font-face", "@keyframes", "@media", "@supports", "<style", "<script", "!function", "(function", "window.", "document.")
            if (starts.any { lower.startsWith(it) }) return true
            val markers = listOf("function(", "function (", "=>{", "var ", "const ", "{background:", "{display:", "{position:", "{margin:", "{padding:", "px;", "px}", "}.", "};")
            if (markers.any { lower.contains(it) }) return true
            val braces = t.count { it == '{' || it == '}' }
            val semicolons = t.count { it == ';' }
            if (braces >= 2 && semicolons >= 2) return true
            val codePunct = t.count { it in "{}();=<>[]" }
            val spaces = t.count { it == ' ' }
            return t.length >= 40 && codePunct.toDouble() / t.length > 0.08 && spaces.toDouble() / t.length < 0.08
        }
    }
}

/** What asking for a preview came to. */
sealed interface LinkPreviewResult {
    /** The server answered (a readable page, or one it cannot read: both are an answer). */
    data class Page(val preview: LinkPreview) : LinkPreviewResult

    /** The server has no such route (404: an older server): the link then opens where it always did, without a sheet in between. */
    data object Unavailable : LinkPreviewResult
}
