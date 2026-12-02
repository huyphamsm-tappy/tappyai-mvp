package com.tappyai.app.chat.data

import com.tappyai.app.chat.AiSourcePolicy
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull

/**
 * The live frame `8:` kind `tappy.presentation.v1` (web `src/lib/presentation/read.ts` + `contract.ts`): the blocks the MODEL declared for its
 * answer. The client trusts nothing in it: every block is re-read with the contract's own bounds; a booking needs a valid https link for ITS id
 * (else it is dropped, a booking card is always actionable). View data only: the model's words are plain text, no link is built here.
 *
 * Read here: compare, profiles, gallery, ask, booking. A gallery holds captions only; its pictures come from the separate `tappy.subject_images.v1` frame.
 */
sealed interface PresentationBlock {
    val id: String

    data class Compare(override val id: String, val title: String?, val columns: List<String>, val rows: List<CompareRow>, val pick: Int?) : PresentationBlock
    data class Profiles(override val id: String, val title: String?, val items: List<ProfileItem>) : PresentationBlock
    /** Two or three pictures of what the answer is about: a caption and the words to find the picture (the pictures come from the server, by caption). */
    data class Gallery(override val id: String, val title: String?, val items: List<GalleryItem>) : PresentationBlock
    data class Ask(override val id: String, val questions: List<PresentationQuestion>) : PresentationBlock
    data class Booking(override val id: String, val kind: String, val title: String, val detail: String?, val link: BookingLink) : PresentationBlock
}

data class CompareRow(val label: String, val cells: List<String>)
data class ProfilePoint(val lead: String?, val text: String)
data class ProfileItem(val name: String, val subtitle: String?, val points: List<ProfilePoint>, val sources: List<String>)
data class GalleryItem(val caption: String, val query: String)
data class PresentationQuestion(val text: String, val options: List<String>)

/** `handoff`: guest | merchant_login | app. */
data class BookingLink(val url: String, val label: String, val providerId: String, val handoff: String)

data class PresentationFrame(val blocks: List<PresentationBlock>)

internal object PresentationFrames {
    const val KIND = "tappy.presentation.v1"

    private const val MAX_BLOCKS = 12
    private const val MAX_SCAN = 200
    private const val MAX_ID = 64
    private const val MAX_TITLE = 160
    private val BOOKING_KINDS = setOf("flight", "hotel", "transport", "ticket", "activity", "product")
    private val HANDOFFS = setOf("guest", "merchant_login", "app")
    private val REF = Regex("""^[A-Za-z0-9_.:-]{1,64}$""")
    private val PROVIDER = Regex("""^[a-z0-9_]{1,40}$""")
    private val URL_IN_TEXT = Regex("""https?://|www\.""", RegexOption.IGNORE_CASE)

    /** The frame as the contract reads it, or null when nothing drawable is in it. Never throws. */
    fun read(o: JsonObject): PresentationFrame? = runCatching {
        if (o.num("v") != 1.0) return@runCatching null
        val pres = o["presentation"] as? JsonObject ?: return@runCatching null
        if (pres.num("v") != 1.0) return@runCatching null
        val links = o["links"] as? JsonObject
        val blocks = mutableListOf<PresentationBlock>()
        val seen = mutableSetOf<String>()
        val list = pres.arr("blocks")
        for (i in 0 until minOf(list.size, MAX_SCAN)) {
            if (blocks.size >= MAX_BLOCKS) break
            val raw = list[i] as? JsonObject ?: continue
            val id = raw.str("id")?.takeIf { it.length in 1..MAX_ID } ?: continue
            if (id in seen) continue
            val block = when (raw.str("type")) {
                "compare" -> compare(id, raw)
                "profiles" -> profiles(id, raw)
                "ask" -> ask(id, raw)
                "gallery" -> gallery(id, raw)
                "booking" -> booking(id, raw, links?.get(id) as? JsonObject)
                else -> null
            } ?: continue
            seen += id
            blocks += block
        }
        blocks.takeIf { it.isNotEmpty() }?.let { PresentationFrame(it) }
    }.getOrNull()

    private fun compare(id: String, raw: JsonObject): PresentationBlock? {
        val colsRaw = raw.arr("columns")
        if (colsRaw.size !in 2..6) return null
        val columns = colsRaw.map { cleanText(it, 60) ?: return null }
        val rows = mutableListOf<CompareRow>()
        val rowsRaw = raw.arr("rows")
        for (i in 0 until minOf(rowsRaw.size, MAX_SCAN)) {
            if (rows.size >= 12) break
            val r = rowsRaw[i] as? JsonObject ?: continue
            val cellsRaw = r.arr("cells")
            if (cellsRaw.size != columns.size) continue
            val label = cleanText(r["label"], 80) ?: continue
            val cells = cellsRaw.map { cleanText(it, 200) ?: return@map null }
            if (cells.any { it == null }) continue
            rows += CompareRow(label, cells.filterNotNull())
        }
        if (rows.isEmpty()) return null
        var pick: Int? = null
        if (raw.containsKey("pick")) {
            val p = raw.num("pick") ?: return null
            if (p != Math.floor(p) || p < 0 || p >= columns.size) return null
            pick = p.toInt()
        }
        return PresentationBlock.Compare(id, raw["title"]?.let { cleanText(it, MAX_TITLE) }, columns, rows, pick)
    }

    private fun profiles(id: String, raw: JsonObject): PresentationBlock? {
        val itemsRaw = raw.arr("items")
        val items = mutableListOf<ProfileItem>()
        val names = mutableSetOf<String>()
        for (i in 0 until minOf(itemsRaw.size, MAX_SCAN)) {
            if (items.size >= 6) break
            val it = itemsRaw[i] as? JsonObject ?: continue
            val name = cleanText(it["name"], 80) ?: continue
            if (!names.add(name.lowercase())) continue
            val pointsRaw = it.arr("points")
            val points = mutableListOf<ProfilePoint>()
            for (j in 0 until minOf(pointsRaw.size, MAX_SCAN)) {
                if (points.size >= 6) break
                val p = pointsRaw[j] as? JsonObject ?: continue
                val text = cleanText(p["text"], 260) ?: continue
                points += ProfilePoint(p["lead"]?.let { l -> cleanText(l, 60) }, text)
            }
            if (points.isEmpty()) {
                names.remove(name.lowercase())
                continue
            }
            val sourcesRaw = it.arr("sources")
            val sources = mutableListOf<String>()
            for (k in 0 until minOf(sourcesRaw.size, MAX_SCAN)) {
                if (sources.size >= 5) break
                val s = cleanText(sourcesRaw[k], 60) ?: continue
                // a source is a NAME: an address is not accepted, a card carries no link
                if (!URL_IN_TEXT.containsMatchIn(s) && s !in sources) sources += s
            }
            items += ProfileItem(name, it["subtitle"]?.let { s -> cleanText(s, 120) }, points, sources)
        }
        if (items.isEmpty()) return null
        return PresentationBlock.Profiles(id, raw["title"]?.let { cleanText(it, MAX_TITLE) }, items)
    }

    /** Two or three entries, each a caption and the words to find its picture (no address in them); the model declares `images`, the contract carries `items`: both are read. */
    private fun gallery(id: String, raw: JsonObject): PresentationBlock? {
        val list = (raw["images"] as? JsonArray) ?: (raw["items"] as? JsonArray) ?: return null
        val items = mutableListOf<GalleryItem>()
        val seen = mutableSetOf<String>()
        for (i in 0 until minOf(list.size, MAX_SCAN)) {
            if (items.size >= 3) break
            val e = list[i] as? JsonObject ?: continue
            val caption = cleanText(e["caption"], 80) ?: continue
            val query = cleanText(e["query"], 100) ?: continue
            if (URL_IN_TEXT.containsMatchIn(query) || !seen.add(caption.lowercase())) continue
            items += GalleryItem(caption, query)
        }
        if (items.size < 2) return null
        return PresentationBlock.Gallery(id, raw["title"]?.let { cleanText(it, MAX_TITLE) }, items)
    }

    private fun ask(id: String, raw: JsonObject): PresentationBlock? {
        val qRaw = raw.arr("questions")
        val questions = mutableListOf<PresentationQuestion>()
        for (i in 0 until minOf(qRaw.size, MAX_SCAN)) {
            if (questions.size >= 3) break
            val q = qRaw[i] as? JsonObject ?: continue
            val text = cleanText(q["text"], 200) ?: continue
            val oRaw = q.arr("options")
            val options = mutableListOf<String>()
            for (j in 0 until minOf(oRaw.size, MAX_SCAN)) {
                if (options.size >= 6) break
                val o = cleanText(oRaw[j], 60) ?: continue
                if (o !in options) options += o
            }
            if (options.isNotEmpty()) questions += PresentationQuestion(text, options)
        }
        return questions.takeIf { it.isNotEmpty() }?.let { PresentationBlock.Ask(id, it) }
    }

    private fun booking(id: String, raw: JsonObject, rawLink: JsonObject?): PresentationBlock? {
        val kind = raw.str("kind")?.takeIf { it in BOOKING_KINDS } ?: return null
        val title = cleanText(raw["title"], MAX_TITLE) ?: return null
        val ref = raw.str("ref")?.takeIf { REF.matches(it) } ?: return null
        if (ref.isEmpty()) return null
        raw["providerId"]?.let { p -> if (p.str()?.let { PROVIDER.matches(it) } != true) return null }
        val detail = raw["detail"]?.let { cleanText(it, 240) }
        val link = bookingLink(rawLink) ?: return null
        return PresentationBlock.Booking(id, kind, title, detail, link)
    }

    private fun bookingLink(o: JsonObject?): BookingLink? {
        o ?: return null
        val url = o.str("url")?.takeIf { it.length <= 2000 && OneBrainFrames.isSafeHttpsUrl(it) && !AiSourcePolicy.isAiProductSource(it) } ?: return null
        val label = o.str("label")?.trim()?.takeIf { it.isNotEmpty() && (o.str("label")?.length ?: 0) <= 80 } ?: return null
        val provider = o.str("providerId")?.takeIf { it.length <= 40 } ?: return null
        val handoff = o.str("handoff")?.takeIf { it in HANDOFFS } ?: return null
        return BookingLink(url, label, provider, handoff)
    }

    /** Single-line plain text, control characters removed, bounded; a text marker inside makes the whole value unusable (null). */
    internal fun cleanText(x: Any?, max: Int): String? {
        val s = when (x) {
            is String -> x
            is JsonPrimitive -> x.takeIf { it.isString }?.contentOrNull
            else -> null
        } ?: return null
        val t = s.replace(Regex("""[\u0000-\u001f\u007f]+""")) { m -> if (m.value.any { it == '\n' || it == '\r' || it == '\t' }) " " else "" }
            .replace(Regex("""\s+"""), " ").trim()
        if (Regex("""\[/?TAPPY_""", RegexOption.IGNORE_CASE).containsMatchIn(t)) return null
        // an empty text is no text (the contract treats "" like a missing value)
        return t.take(max).takeIf { it.isNotEmpty() }
    }

    private fun kotlinx.serialization.json.JsonElement.str(): String? = (this as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
    private fun JsonObject.str(k: String): String? = this[k]?.str()
    private fun JsonObject.num(k: String): Double? = (this[k] as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull
    private fun JsonObject.arr(k: String): JsonArray = this[k] as? JsonArray ?: JsonArray(emptyList())
}
