package com.tappyai.app.chat.report

/**
 * The rules of the research report's summary card and four-tab page (iOS `ResearchReportModel`, owner spec 26/11 step 4): decided from the report's own
 * text. No percentage, no minutes estimate, no number the server did not send. Pure, so each rule is tested without a view.
 */
internal object ResearchReportModel {
    /** The excerpt of the summary card: at most this many characters. */
    const val EXCERPT_LIMIT = 1600

    /** Text before the first `##` heading is the first section, keyed by this title (the screen shows it in the app's language). */
    const val INTRO_TITLE = "Mở đầu"

    data class Section(val title: String, val body: String)

    private fun String.trimmed() = trim()
    private fun isHeading(line: String): Boolean = line.trimmed().let { it.startsWith("## ") || it.startsWith("# ") }
    private fun isSectionHeading(line: String): Boolean = line.trimmed().startsWith("## ")
    private fun isTitleLine(line: String): Boolean = line.trimmed().let { it.startsWith("# ") && !it.startsWith("## ") }
    private fun isSourcesLabel(line: String): Boolean = line.trimmed().lowercase().let { it.startsWith("nguồn:") || it.startsWith("sources:") }
    internal fun isSourcesHeading(line: String): Boolean {
        val t = line.lowercase()
        return isHeading(line) && listOf("nguồn", "sources", "tài liệu tham khảo", "references").any { t.contains(it) }
    }
    private fun isNumberedLine(line: String): Boolean {
        val t = line.trimmed()
        val dot = t.indexOf('.')
        return dot > 0 && t.substring(0, dot).all { it.isDigit() }
    }

    /** The first section that is not the sources list, cut at a line boundary, with links and citation marks removed (the link text stays, `[1]` goes). */
    fun excerpt(report: String): String {
        val lines = report.split('\n')
        var section = mutableListOf<String>()
        var started = false
        for (line in lines) {
            if (isSectionHeading(line)) {
                if (started) break
                if (isSourcesHeading(line)) continue
                started = true
                continue
            }
            if (isTitleLine(line)) continue
            if (!started && section.isEmpty() && line.isBlank()) continue
            section += line
        }
        if (!started) {
            section = mutableListOf()
            for (line in lines) {
                if (isSourcesHeading(line) || isSourcesLabel(line)) break
                if (isTitleLine(line)) continue
                section += line
            }
        }
        return cut(clean(section.joinToString("\n")).trim(), EXCERPT_LIMIT)
    }

    /** The number of sources to name: the larger of the server's link list and the numbered lines under the sources heading. */
    fun sourceCount(report: String, links: Int): Int {
        var numbered = 0
        var inSources = false
        for (line in report.split('\n')) {
            if (isHeading(line)) { inSources = isSourcesHeading(line); continue }
            if (inSources && isNumberedLine(line)) numbered++
        }
        return maxOf(links, numbered)
    }

    private val MD_LINK = Regex("""\[([^\]]*)\]\((https://[^)\s]+)\)""")

    /**
     * The sources a reopened report can show: its https Markdown links, one per address, in order (a stored report has no link list from the server).
     * Used so the card's count and the Sources tab agree with each other (a count the text cannot back is never shown).
     */
    fun linksIn(report: String): List<com.tappyai.app.chat.data.ResearchLink> {
        val seen = LinkedHashMap<String, String>()
        for (m in MD_LINK.findAll(report)) {
            val url = m.groupValues[2]
            if (url !in seen) seen[url] = m.groupValues[1].trim()
        }
        return seen.entries.mapIndexed { i, e -> com.tappyai.app.chat.data.ResearchLink(i + 1, e.value, e.key) }
    }

    /** The source count of a reopened report (no stored link list): what its text backs, the larger of its links and its numbered sources lines. */
    fun restoredSourceCount(report: String): Int = sourceCount(report, linksIn(report).size)

    /** The report's `##` sections in order: title (without the marks) and the body under it. Text before the first heading is the first section ([INTRO_TITLE]). */
    fun sections(report: String): List<Section> {
        val out = mutableListOf<Section>()
        var title = INTRO_TITLE
        var body = mutableListOf<String>()
        fun flush() {
            val text = body.joinToString("\n").trim()
            if (text.isNotEmpty() || title != INTRO_TITLE) out += Section(title, text)
        }
        for (line in report.split('\n')) {
            if (line.trimmed().startsWith("## ")) {
                flush()
                title = line.trimmed().drop(3).trim()
                body = mutableListOf()
            } else body += line
        }
        flush()
        return out
    }

    /** The sources section of a report whose link list was not stored (a reopened chat): its text, or null when the report has none. */
    fun sourcesSection(report: String): Section? = sections(report).lastOrNull { isSourcesHeading("## ${it.title}") }?.takeIf { it.body.isNotBlank() }

    private val TABLE_SEP = Regex("""^\|?\s*:?-{2,}[\s:|-]*$""")

    /** The Markdown tables of the report (header row, separator, rows), each as its own text, in order: the "Dữ liệu" tab's data boxes. */
    fun dataTables(report: String): List<String> {
        val out = mutableListOf<String>()
        val cur = mutableListOf<String>()
        fun flush() {
            if (cur.size >= 3 && TABLE_SEP.containsMatchIn(cur[1].trim())) out += cur.joinToString("\n")
            cur.clear()
        }
        for (line in report.split('\n')) {
            if (line.trimmed().startsWith("|")) cur += line.trimmed() else flush()
        }
        flush()
        return out
    }

    /** Removes `[text](url)` → text, `[n]` citation marks and the bold marks of the excerpt. */
    fun clean(text: String): String = text
        .replace(Regex("""\[([^\]]*)\]\([^)]*\)"""), "$1")
        .replace(Regex("""\[\d+\]"""), "")
        .replace("**", "")
        .replace(Regex(" {2,}"), " ")

    /** The text cut at a line boundary at or below [limit] characters; a single line longer than the limit is cut at the limit. */
    fun cut(text: String, limit: Int): String {
        if (text.length <= limit) return text
        val head = text.take(limit)
        val lastBreak = head.lastIndexOf('\n')
        return if (lastBreak > limit / 2) head.substring(0, lastBreak).trim() else head
    }
}
