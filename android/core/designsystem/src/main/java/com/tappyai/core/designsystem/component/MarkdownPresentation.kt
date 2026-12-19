package com.tappyai.core.designsystem.component

/**
 * Pure layout decisions for a markdown answer, ported from iOS `MarkdownPresentation` (ee41fe7 foldable sections, e88c065 year timeline).
 * No Compose here, so JUnit can pin them.
 */
object MarkdownPresentation {

    /** One point of a timeline: the year (or years) the bullet opens with, and the rest of the bullet as written (inline markdown kept). */
    data class TimelineEntry(val label: String, val text: String)

    /** A run of a bullet list: plain bullets, or three or more year-opening bullets drawn as a timeline. */
    sealed interface BulletSegment {
        data class Bullets(val items: List<String>) : BulletSegment
        data class Timeline(val entries: List<TimelineEntry>) : BulletSegment
    }

    /** The fewest year-opening bullets in a row that make a timeline. */
    const val MIN_TIMELINE_ENTRIES = 3

    private val TIMELINE_LINE = Regex(
        """^\**\s*((?:1[0-9]|20)\d{2}(?:\s*[–—-]\s*(?:(?:1[0-9]|20)\d{2}|nay|hiện tại|present))?)\s*\**\s*[:：–—-]\s*\**\s*(\S.*)$""",
        RegexOption.IGNORE_CASE,
    )

    /** A bullet's text as a timeline point: it must open with a year (or a span of years) followed by ":" or a dash. Null otherwise. */
    fun timelineEntry(text: String): TimelineEntry? {
        val m = TIMELINE_LINE.find(text.trim()) ?: return null
        val label = m.groupValues[1].trim()
        val rest = m.groupValues[2].trim()
        return if (rest.isEmpty()) null else TimelineEntry(label, rest)
    }

    /**
     * Cuts a bullet list into runs: every stretch of at least [MIN_TIMELINE_ENTRIES] consecutive year-opening bullets is a timeline, the
     * bullets around it stay bullets (iOS: the run stops at the first bullet that does not open with a year). Nothing is lost or repeated.
     */
    fun bulletSegments(items: List<String>): List<BulletSegment> {
        val out = mutableListOf<BulletSegment>()
        var plain = mutableListOf<String>()
        fun flushPlain() { if (plain.isNotEmpty()) { out += BulletSegment.Bullets(plain); plain = mutableListOf() } }
        var i = 0
        while (i < items.size) {
            val run = mutableListOf<TimelineEntry>()
            var j = i
            while (j < items.size) { run += timelineEntry(items[j]) ?: break; j++ }
            if (run.size >= MIN_TIMELINE_ENTRIES) {
                flushPlain()
                out += BulletSegment.Timeline(run)
                i = j
            } else {
                plain += items[i]
                i++
            }
        }
        flushPlain()
        return out
    }

    private val LEVEL2 = Regex("""^##\s+\S""", RegexOption.MULTILINE)

    /** How many level-2 headings ("## ...") a markdown text holds. */
    fun level2Count(markdown: String): Int = LEVEL2.findAll(markdown).count()

    /**
     * iOS `numberHeadings`: the unnumbered level-2 headings read "1. Title" when the WHOLE answer has at least two of them; one the model numbered
     * keeps its number. [total] is the count over the whole answer (the chat cuts it into runs), [before] how many came in the runs before this one.
     */
    fun numberedHeading(text: String, indexInRun: Int, before: Int, total: Int): String {
        if (total < 2) return text
        val first = text.trim().firstOrNull()
        if (first != null && first.isDigit()) return text
        return "${before + indexInRun + 1}. $text"
    }

    /** The fewest level-2 headings that make an answer a set of sections the reader can fold. */
    const val MIN_FOLDABLE_SECTIONS = 3

    data class Sections<T>(val lead: List<T>, val sections: List<Section<T>>)
    data class Section<T>(val heading: T, val body: List<T>)

    /**
     * An answer's blocks cut at its level-2 headings: what comes before the first heading, then one section per heading. Null when the
     * answer has fewer than [MIN_FOLDABLE_SECTIONS] of them (it is then drawn as one flow).
     */
    fun <T> sections(items: List<T>, isHeading2: (T) -> Boolean): Sections<T>? {
        if (items.count(isHeading2) < MIN_FOLDABLE_SECTIONS) return null
        val lead = mutableListOf<T>()
        val heads = mutableListOf<T>()
        val bodies = mutableListOf<MutableList<T>>()
        for (item in items) {
            when {
                isHeading2(item) -> { heads.add(item); bodies.add(mutableListOf<T>()) }
                heads.isEmpty() -> lead += item
                else -> bodies.last() += item
            }
        }
        return Sections(lead, heads.mapIndexed { k, h -> Section(h, bodies[k]) })
    }
}
