package com.tappyai.app.chat

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import java.net.URI

/**
 * The server's `[TAPPY_MEDIA]` block (web `src/lib/media/mediaHosts.ts`, iOS `MediaBlock`): news pictures, one to three Wikipedia subject cards, the
 * option cards of a recommendation, or the fixed banner of a live-information topic. The block is persisted with the message, so it is treated like
 * every other marker: the raw JSON never shows, and nothing the block names is trusted. Every URL is re-checked HERE before it can reach an image
 * loader or a link, so a stored or forged block can never point the app at a host outside the lists.
 */
sealed interface MediaBlock {
    data class NewsItem(val src: String, val href: String, val label: String, val title: String)
    /** The subject card of a knowledge answer: a Wikipedia summary. */
    data class Entity(val name: String, val summary: String, val image: String?, val href: String)
    /** One option of a recommendation that has no place or product card of its own: text only, no picture. */
    data class Option(
        val name: String,
        val badge: String?,
        val figure: String?,
        val figureNote: String?,
        val verdict: String?,
        val highlights: List<String>,
        val extras: List<String>,
        val caveat: String?,
        val href: String?,
        val linkLabel: String?,
    )

    data class News(val items: List<NewsItem>) : MediaBlock
    /** One card, or 2-3 side by side for a comparison. */
    data class Entities(val entities: List<Entity>) : MediaBlock
    data class Options(val title: String?, val options: List<Option>) : MediaBlock
    /** The fixed banner of a live-information topic (gold, oil, exchange rate, ...): a closed list, picture [variant] of the topic. */
    data class Topic(val key: String, val variant: Int) : MediaBlock
}

object MediaBlocks {
    private const val MAX_URL = 1024
    private const val MAX_NEWS = 6
    private const val MAX_ENTITIES = 3
    private const val MAX_OPTIONS = 6

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    // NOTE: every literal ']' and '}' is escaped (Android's regex engine rejects a lone one, see ChatResponseParser).
    private val CLOSED = Regex("""\[TAPPY_MEDIA\]([\s\S]*?)\[/TAPPY_MEDIA\]""", RegexOption.IGNORE_CASE)
    private val TAIL = Regex("""\[/?TAPPY_MEDIA\][\s\S]*$""", RegexOption.IGNORE_CASE)
    private val WIKI_PAGE = Regex("""^https://(vi|en)\.wikipedia\.org/wiki/[^?#\s]+$""")
    private val IP_LIKE = Regex("""^[0-9.]+$""")

    /** News CDNs of the RSS feeds get_news reads, and Wikimedia's file hosts. */
    private val IMAGE_SUFFIXES = listOf("vnecdn.net", "tuoitre.vn", "tuoitre.com.vn", "dantri.com.vn", "dtrinews.vn")
    private val IMAGE_EXACT = setOf("upload.wikimedia.org", "thumb.wikimedia.org")
    /** Article pages of those outlets, and Wikipedia article pages. */
    private val PAGE_SUFFIXES = listOf("vnexpress.net", "tuoitre.vn", "dantri.com.vn")
    private val PAGE_EXACT = setOf("vi.wikipedia.org", "en.wikipedia.org")

    /** The topic banners the web ships (`lib/media/topicImages.ts`, files in `public/topics/`): how many pictures each topic has. A closed list. */
    val TOPIC_VARIANTS: Map<String, Int> = mapOf("gold" to 2, "oil" to 2, "currency" to 3, "stocks" to 2, "crypto" to 2, "growth" to 1, "rates" to 1, "markets" to 2)

    private fun hasSuffix(host: String, suffix: String) = host == suffix || host.endsWith(".$suffix")

    /** The host of a well-formed https URL without credentials, or null. Never an IP literal or an internal name. */
    internal fun safeHttpsHost(raw: String): String? {
        if (raw.length > MAX_URL) return null
        val u = runCatching { URI(raw) }.getOrNull() ?: return null
        if (!u.scheme.equals("https", ignoreCase = true) || u.rawUserInfo != null) return null
        val host = u.host?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null
        if (!com.tappyai.core.common.SafeUrl.isPublicHost(host)) return null // the one gate: no IP of any spelling, no single-label / internal name
        if (host.contains(':') || IP_LIKE.matches(host)) return null
        return host
    }

    fun isAllowedImage(url: String?): Boolean {
        if (url == null) return false
        val host = safeHttpsHost(url) ?: return false
        if (AiSourcePolicy.isAiProductSource(url)) return false
        return host in IMAGE_EXACT || IMAGE_SUFFIXES.any { hasSuffix(host, it) }
    }

    fun isAllowedPage(url: String?): Boolean {
        if (url == null) return false
        val host = safeHttpsHost(url) ?: return false
        if (AiSourcePolicy.isAiProductSource(url)) return false
        // a Wikipedia link is an article page only
        if (host in PAGE_EXACT) return WIKI_PAGE.matches(url)
        return PAGE_SUFFIXES.any { hasSuffix(host, it) }
    }

    /** The picture of a topic banner on the web host (`topic-<key>.webp`, then `topic-<key>-<n>.webp`). */
    fun topicImageUrl(key: String, variant: Int, origin: String = com.tappyai.app.share.TappyShare.CANONICAL_ORIGIN): String? {
        val count = TOPIC_VARIANTS[key] ?: return null
        if (variant < 0 || variant >= count) return null
        val file = if (variant == 0) "topic-$key.webp" else "topic-$key-$variant.webp"
        return "${origin.trimEnd('/')}/topics/$file"
    }

    private fun clean(raw: Any?, max: Int): String {
        val s = (raw as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull ?: return ""
        val spaced = s.map { if (it.code < 0x20) ' ' else it }.joinToString("")
        return spaced.split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ").take(max)
    }

    private fun str(o: JsonObject, k: String) = (o[k] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull

    private fun cleanList(raw: Any?, maxItems: Int, maxLength: Int): List<String> {
        val list = raw as? JsonArray ?: return emptyList()
        return list.map { clean(it, maxLength) }.filter { it.isNotEmpty() }.take(maxItems)
    }

    private fun entity(raw: Any?): MediaBlock.Entity? {
        val o = raw as? JsonObject ?: return null
        val name = clean(o["name"], 80)
        val summary = clean(o["summary"], 700)
        val href = str(o, "href")
        if (name.isEmpty() || summary.isEmpty() || !isAllowedPage(href)) return null
        val image = str(o, "image")?.takeIf { isAllowedImage(it) }
        return MediaBlock.Entity(name, summary, image, href!!)
    }

    private fun option(raw: Any?): MediaBlock.Option? {
        val o = raw as? JsonObject ?: return null
        val name = clean(o["name"], 90)
        if (name.isEmpty()) return null
        fun opt(k: String, max: Int) = clean(o[k], max).takeIf { it.isNotEmpty() }
        // the link is one the server's tools returned, re-checked here as safe https
        val href = str(o, "href")?.takeIf { it.length <= MAX_URL && safeHttpsHost(it) != null && !AiSourcePolicy.isAiProductSource(it) }
        return MediaBlock.Option(
            name = name, badge = opt("badge", 40), figure = opt("figure", 40), figureNote = opt("figureNote", 120),
            verdict = opt("verdict", 220), highlights = cleanList(o["highlights"], 5, 180), extras = cleanList(o["extras"], 4, 140),
            caveat = opt("caveat", 220), href = href, linkLabel = if (href == null) null else opt("linkLabel", 40),
        )
    }

    /** Re-validates one decoded block. Anything not allowed is dropped; nothing valid left gives null. */
    fun sanitize(r: JsonObject): MediaBlock? {
        if ((r["v"] as? JsonPrimitive)?.intOrNull != 1) return null
        return when (str(r, "kind")) {
            "news" -> {
                val items = ((r["items"] as? JsonArray) ?: JsonArray(emptyList())).mapNotNull { x ->
                    val o = x as? JsonObject ?: return@mapNotNull null
                    val src = str(o, "src")?.takeIf { isAllowedImage(it) } ?: return@mapNotNull null
                    val href = str(o, "href")?.takeIf { isAllowedPage(it) } ?: return@mapNotNull null
                    val label = clean(o["label"], 40)
                    MediaBlock.NewsItem(src, href, label.ifEmpty { safeHttpsHost(href).orEmpty() }, clean(o["title"], 160))
                }.take(MAX_NEWS)
                if (items.isEmpty()) null else MediaBlock.News(items)
            }
            "entity" -> entity(r["entity"])?.let { MediaBlock.Entities(listOf(it)) }
            "entities" -> {
                val seen = HashSet<String>()
                val list = ((r["entities"] as? JsonArray) ?: JsonArray(emptyList())).mapNotNull(::entity).filter { seen.add(it.href) }.take(MAX_ENTITIES)
                if (list.isEmpty()) null else MediaBlock.Entities(list)
            }
            "topic" -> {
                val key = str(r, "topic") ?: return null
                val count = TOPIC_VARIANTS[key] ?: return null
                val v = (r["variant"] as? JsonPrimitive)?.intOrNull ?: 0
                MediaBlock.Topic(key, if (v in 0 until count) v else 0)
            }
            "options" -> {
                val list = ((r["options"] as? JsonArray) ?: JsonArray(emptyList())).mapNotNull(::option).take(MAX_OPTIONS)
                if (list.isEmpty()) return null
                MediaBlock.Options(clean(r["title"], 90).ifEmpty { null }, list)
            }
            else -> null
        }
    }

    data class Parsed(val text: String, val blocks: List<MediaBlock>)

    /**
     * Removes every `[TAPPY_MEDIA]` block from [content] - complete, malformed, or still arriving - and returns the valid ones.
     * Stripping never depends on whether the JSON parsed.
     */
    fun parse(content: String): Parsed {
        if (!content.contains("TAPPY_MEDIA]", ignoreCase = true)) return Parsed(content, emptyList())
        val blocks = ArrayList<MediaBlock>()
        val text = StringBuilder()
        var cursor = 0
        for (m in CLOSED.findAll(content)) {
            text.append(content, cursor, m.range.first)
            cursor = m.range.last + 1
            val body = m.groupValues[1].trim()
            val obj = runCatching { json.parseToJsonElement(body) }.getOrNull() as? JsonObject
            obj?.let(::sanitize)?.let { blocks += it }
        }
        text.append(content, cursor, content.length)
        // a block still arriving, or an orphan tag: removed to the end of the text
        return Parsed(TAIL.replace(text.toString(), "").trim(), blocks)
    }
}
