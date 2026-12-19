package com.tappyai.app.chat

import com.tappyai.app.chat.data.PresentationBlock
import com.tappyai.app.chat.data.PresentationFrame
import com.tappyai.app.chat.data.ProfileItem
import com.tappyai.app.chat.data.ProfilePoint
import java.text.Normalizer

/**
 * How the answer's data blocks are put together, one rule for every kind of question (never per question) — iOS `AnswerBlockAssembly`.
 *
 * The server sends the same recommendation through two channels: the place card (`tappy.places.v1`) and, from the model, a `profiles` block
 * whose points describe the same place («Đặt giao: Có giao hàng», «Giờ: …»). The web draws ONE card per place and uses the matching profile's
 * points as the lines of the card's «ĐẶC TRƯNG NỔI BẬT» box; a profile that names no place card is not drawn when place cards exist. Matching is
 * by the folded name of the subject, never by a list of known names.
 */
internal object AnswerBlockAssembly {
    /** One place card with the profile points that belong to it. */
    data class PlaceEntry(val place: PlaceCardView, val points: List<ProfilePoint>, val sources: List<String>)

    /** The profile items of a presentation frame, in order (empty when it has none). */
    fun profileItems(frame: PresentationFrame?): List<ProfileItem> =
        frame?.blocks?.flatMap { (it as? PresentationBlock.Profiles)?.items.orEmpty() }.orEmpty()

    /** Lowercased, accents and punctuation removed, so «Cháo Sò Huyết – Thập Cẩm» and «chao so huyet thap cam» are one key. */
    fun nameKey(raw: String): String {
        val folded = Normalizer.normalize(raw, Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "").replace('đ', 'd').replace('Đ', 'D')
        return folded.lowercase().filter { it.isLetterOrDigit() }
    }

    /** Two names are the same subject when their keys are equal, or one holds the other and the shorter is a real word group (>= 5 letters). */
    fun sameSubject(a: String, b: String): Boolean {
        val x = nameKey(a)
        val y = nameKey(b)
        if (x.isEmpty() || y.isEmpty()) return false
        if (x == y) return true
        val (short, long) = if (x.length <= y.length) x to y else y to x
        return short.length >= 5 && long.contains(short)
    }

    /** Each place card with the points of the profile that names it. A profile matches at most one card, a card takes the first profile that matches. */
    fun entries(places: List<PlaceCardView>, profiles: List<ProfileItem>): List<PlaceEntry> {
        val used = HashSet<Int>()
        return places.map { place ->
            val index = profiles.indices.firstOrNull { it !in used && sameSubject(profiles[it].name, place.name) }
            if (index != null) {
                used += index
                PlaceEntry(place, profiles[index].points, profiles[index].sources)
            } else {
                PlaceEntry(place, emptyList(), emptyList())
            }
        }
    }

    /** The frame without its `profiles` blocks: they are drawn by the place cards, never a second time (null when nothing else is left). */
    fun frameWithoutProfiles(frame: PresentationFrame): PresentationFrame? =
        frame.copy(blocks = frame.blocks.filter { it !is PresentationBlock.Profiles }).takeIf { it.blocks.isNotEmpty() }

    /**
     * iOS `PresentationRules.framed`: place cards already on the answer replace the model's profile cards AND its comparison table
     * (one look, never two); a comparison written as a markdown table in the text replaces the declared comparison.
     */
    fun frameBesidePlaces(frame: PresentationFrame, hasPlaces: Boolean, textHasTable: Boolean): PresentationFrame? =
        frame.copy(
            blocks = frame.blocks.filter { b ->
                when (b) {
                    is PresentationBlock.Profiles -> !hasPlaces
                    is PresentationBlock.Compare -> !hasPlaces && !textHasTable
                    else -> true
                }
            },
        ).takeIf { it.blocks.isNotEmpty() }

    private val TABLE_SEPARATOR = Regex("""^\s*\|?\s*:?-{2,}:?\s*(\|\s*:?-{2,}:?\s*)+\|?\s*$""")

    /** Whether the text holds a markdown table: a header row with a pipe, a separator row of dashes, then a row (iOS `textHasTable`). */
    fun textHasTable(markdown: String): Boolean {
        val lines = markdown.lines()
        for (i in 0 until lines.size - 2) {
            if (lines[i].contains('|') && TABLE_SEPARATOR.matches(lines[i + 1]) && lines[i + 2].contains('|')) return true
        }
        return false
    }

    private val STATUS_LEADS =setOf("giotoinay", "giomocua", "giohoatdong", "giomo", "openinghours", "hours", "opennow")
    private val RATING_LEADS = setOf("danhgia", "rating", "ratings", "diemdanhgia", "reviews")

    /**
     * The profile's points minus the ones that only repeat what the card already prints (the open/closed line, the rating pill):
     * «Giờ tối nay: Đang mở…», «Đánh giá: 4.0/5 từ 447…». One rule by the point's lead word, for every place.
     */
    fun shownPoints(points: List<ProfilePoint>, hasStatus: Boolean, hasRating: Boolean): List<ProfilePoint> =
        points.filter { p ->
            val lead = nameKey(p.lead.orEmpty())
            !(hasStatus && lead in STATUS_LEADS) && !(hasRating && lead in RATING_LEADS)
        }
}

private val NOT_A_PARAGRAPH = Regex("""^\s*(#{1,6}\s|[-*+]\s|\d+[.)]\s|>|\||```|!\[|---|\*\*\*)""")

/**
 * The OPENING paragraph of an answer and the rest (split at the first blank line), or null when the answer does not open with a paragraph
 * (a heading, a list, a table, a quote, a code block, a picture) — then the cards stand under the whole text (iOS `splitLead` / `leadPlaced`).
 * The rest is empty for a one-paragraph reply.
 */
internal fun splitLead(text: String): Pair<String, String>? {
    if (text.isBlank() || NOT_A_PARAGRAPH.containsMatchIn(text)) return null
    val at = text.indexOf("\n\n")
    if (at < 0) return text.trim() to ""
    val lead = text.substring(0, at).trim()
    if (lead.isEmpty()) return null
    return lead to text.substring(at + 2).trim()
}

/** «4,6 (1,2k)»: the guest rating with its count; nothing when there is no rating (iOS `ratingText`). */
internal fun placeRatingPill(rating: Double?, count: Int?, vi: Boolean): String? {
    if (rating == null) return null
    fun dec(v: Double, suffix: String = ""): String = String.format(java.util.Locale.US, "%.1f", v).let { if (vi) it.replace('.', ',') else it } + suffix
    val score = dec(rating)
    if (count == null || count <= 0) return score
    val shown = if (count >= 1000) dec(count / 1000.0, "k") else count.toString()
    return "$score ($shown)"
}
