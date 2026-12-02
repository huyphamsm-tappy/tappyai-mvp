package com.tappyai.app.chat

// The designed page of the downloaded report (owner UAT 02/12/2026: the PDF was "only text", the web's is a designed page). A port of the web's
// `reportDesign.ts` through iOS `ReportPdfDesign.swift`: what the designed page needs to know about ANY finished report, read from its text by
// fixed rules - no model call, nothing keyed to a topic, a company or a number. Pure and deterministic; the drawing is in ReportPdfLayout.kt.
//   title / scope   the first "# " line and the "Phạm vi: ..." line under it;
//   sections        every "## " part, its title without its leading number, its blocks; the sources list (a heading named Nguồn / Sources) apart;
//   kpis            up to three key figures from the SUMMARY section, each number copied verbatim from a sentence of the report; fewer than two = none;
//   highlight       the report's own main sentence (the closing paragraph of the summary, else the first sentence of its first paragraph);
//   bars            the first table with a share / percentage column over three to eight rows, drawn as bars as well as a table;
//   caveats         the first two items of the section that states what is doubtful or limited.
// It shows nothing it cannot read from the text: no confidence label, no invented figure.

data class DesignKpi(val value: String, val unit: String, val label: String, val note: String)

data class DesignBarRow(val label: String, val value: Double, val text: String)

data class DesignBars(val title: String, val unit: String, val rows: List<DesignBarRow>)

data class DesignSection(val index: Int, val title: String, val blocks: List<PdfBlock>)

data class ReportDesign(
    val title: String,
    val scope: String,
    val sections: List<DesignSection>,
    val sources: List<PdfBlock>,
    val kpis: List<DesignKpi>,
    val highlight: String,
    val bars: DesignBars?,
    val caveats: List<String>,
    /** The position in [sections] of the summary (the designed cards follow it). */
    val summaryAt: Int,
)

// ---- small text helpers -------------------------------------------------------------------------------------------------------------------

private fun rx(pattern: String) = Regex(pattern, RegexOption.IGNORE_CASE)

private val CITATIONS = rx("""\[(\d{1,3})\](?:\[(\d{1,3})\])*""")
private val MD_LINK = rx("""\[([^\]]+)\]\([^)\s]+\)""")
private val MD_MARKS = rx("""[*_`]+""")
private val RUNS_OF_SPACE = rx("""\s+""")
private val SPACE_BEFORE_PUNCT = rx("""\s+([.,;:!?)])""")

/** The text a person reads: citation marks, Markdown marks and runs of spaces removed. */
fun designPlainText(s: String): String {
    var t = CITATIONS.replace(s, "")
    t = MD_LINK.replace(t, "$1")
    t = MD_MARKS.replace(t, "")
    t = RUNS_OF_SPACE.replace(t, " ")
    t = SPACE_BEFORE_PUNCT.replace(t, "$1")
    return t.trim()
}

/** The text cut at the last word that fits [max] characters, with an ellipsis when something was left out. */
fun designClip(s: String, max: Int): String {
    val t = s.trim()
    if (t.length <= max) return t
    val cut = t.take(max)
    var out = cut
    val at = cut.lastIndexOf(' ')
    if (at >= 0 && at > (max * 0.6).toInt()) out = cut.substring(0, at)
    out = out.trimEnd { it in " ,;:–—-\t\n" }
    return "$out…"
}

private val SENTENCE_CUT = Regex("""(?<=[.!?])\s+(?=\p{Lu}|\d)""")

private fun sentencesOf(s: String): List<String> = SENTENCE_CUT.split(s)

private fun words(s: String): List<String> = s.split(Regex("""\s+""")).filter { it.isNotEmpty() }

private fun lastWords(s: String, n: Int) = words(s).takeLast(n).joinToString(" ")

private fun firstWords(s: String, n: Int) = words(s).take(n).joinToString(" ")

// ---- key figures --------------------------------------------------------------------------------------------------------------------------

private val TRAILING_VERB = rx("""\s*(đạt|là|khoảng|ở mức|vào|tăng|giảm|lên|xuống|đến|tới|gần|hơn|trên|dưới|còn|chỉ|với|cho|của|trong|tại|từ|ở|mức|đã|sẽ|được|:|,|—|–|-|\()\s*$""")
private val LEADING_CONJ = rx("""^(và|nhưng|còn|nên|vì|do|theo|nếu|khi|mà)\s+""")

private fun labelBefore(before: String): String {
    // the clause the figure belongs to: what follows the last comma, colon, semicolon, dash or bracket
    var t = before.split(',', ';', ':', '(', '–', '—').last().trim()
    repeat(4) { if (TRAILING_VERB.containsMatchIn(t)) t = TRAILING_VERB.replace(t, "").trim() }
    return LEADING_CONJ.replace(lastWords(t, 7), "")
}

private val NOTE_LEAD = rx("""^[\s,;:–—)-]+""")

private fun noteAfter(after: String): String {
    val t = NOTE_LEAD.replace(after, "")
    val first = t.split('.', ';').first()
    return designClip(firstWords(first, 9), 46)
}

private val RANGE_BEFORE = rx("""(từ|between)\s*$""")
private val RANGE_AFTER = rx("""^\s*(đến|tới|–|—|-|to)\s*\d""")

/** A figure that is one end of a range ("từ 4.250 USD đến 6.300 USD") is not a headline number. */
private fun inRange(s: String, at: Int, len: Int): Boolean {
    val before = s.substring(maxOf(0, at - 6), at)
    val after = s.substring(minOf(s.length, at + len))
    return RANGE_BEFORE.containsMatchIn(before) || RANGE_AFTER.containsMatchIn(after)
}

private val QTY = rx("""(?<![\d.,])(\d{1,3}(?:\.\d{3})+(?:,\d+)?|\d+(?:[.,]\d+)?)\s?(nghìn tỷ|tỷ|triệu|nghìn|trillion|billion|million|thousand)(?![\p{L}\p{N}])(?:\s?(USD|đồng|VND|xe|chip|euro|EUR|oz)(?![\p{L}\p{N}]))?""")
private val MONEY = rx("""(?<![\d.,])(\d{1,3}(?:\.\d{3})+(?:,\d+)?|\d{3,}(?:,\d+)?)\s?(USD(?:/oz)?|VND|EUR|euro|đồng(?:/\p{L}+)?)(?![\p{L}\p{N}])""")
private val PCT = rx("""(?<![\d.,])([+\-−]?\d+(?:[.,]\d+)?)\s?%""")
private val LIST_MARK = rx("""^(?:•\s+|\d{1,3}\.\s+)""")
private val PCT_SIGN_LEAD = rx("""(tăng|giảm|increase|decrease|grew|fell)\s*(khoảng|gần|hơn)?\s*$""")
private val VERSUS = rx("""^\s*(so với (?:cùng kỳ|quý trước|quý \d|năm trước|năm ngoái|năm \d{4}|tháng trước|tháng \d{1,2}|[^\s,.;]+(?:\s[^\s,.;]+)?))""")

/** The lines of the text blocks of a section, as the sentences the figures are read from: paragraphs and list items, a list marker dropped. */
private fun sentenceTexts(blocks: List<PdfBlock>): List<String> =
    blocks.filter { it.level == 0 && it.rows == null }
        .flatMap { b -> b.text.split('\n').map { designPlainText(LIST_MARK.replace(it, "")) } }
        .flatMap(::sentencesOf)
        .filter { it.length >= 12 }

private class Fig(val at: Int, val kpi: DesignKpi)

/** Key figures from a section's sentences, in order of appearance: quantities with a scale word first, then percentages; at most [max]. */
fun designKeyFigures(blocks: List<PdfBlock>, max: Int = 3): List<DesignKpi> {
    val seen = HashSet<String>()
    val qty = mutableListOf<Fig>()
    val pct = mutableListOf<Fig>()
    val money = mutableListOf<Fig>()
    for ((i, s) in sentenceTexts(blocks).withIndex()) {
        val q = QTY.find(s)
        val mo = if (q == null) MONEY.find(s) else null
        if (mo != null) {
            if (inRange(s, mo.range.first, mo.value.length)) continue
            val num = mo.groupValues[1]
            if (num !in seen) {
                seen += num
                val before = labelBefore(s.substring(0, mo.range.first))
                val after = noteAfter(s.substring(mo.range.first + mo.value.length))
                val letters = before.count { it.isLetter() }
                if (letters >= 6 || after.isNotEmpty()) {
                    val label = if (before.length >= 6) before else designClip(firstWords(after, 5), 30)
                    money += Fig(i, DesignKpi(num, mo.groupValues[2].uppercase(), label, if (before.length >= 6) after else ""))
                }
                continue
            }
        }
        if (q != null) {
            val num = q.groupValues[1]
            if (num !in seen) {
                seen += num
                val scale = q.groupValues[2]
                val cur = q.groups[3]?.value
                val unit = (scale + (cur?.let { " $it" } ?: "")).uppercase()
                val before = labelBefore(s.substring(0, q.range.first))
                val after = noteAfter(s.substring(q.range.first + q.value.length))
                qty += Fig(i, DesignKpi(num, unit, before.ifEmpty { designClip(firstWords(after, 5), 30) }, if (before.isEmpty()) "" else after))
            }
            continue
        }
        val p = PCT.find(s) ?: continue
        val num = p.groupValues[1]
        if (num in seen) continue
        seen += num
        val at = p.range.first
        val lead = s.substring(maxOf(0, at - 16), at)
        var sign = ""
        if (!(num.startsWith("+") || num.startsWith("-") || num.startsWith("−"))) {
            val g = PCT_SIGN_LEAD.find(lead)
            if (g != null) sign = if (g.groupValues[1].lowercase() in listOf("giảm", "decrease", "fell")) "−" else "+"
        }
        val rest = s.substring(at + p.value.length)
        val vs = VERSUS.find(rest)
        pct += Fig(i, DesignKpi("$sign$num%", vs?.groupValues?.get(1)?.uppercase() ?: "", labelBefore(s.substring(0, at)), if (vs == null) noteAfter(rest) else ""))
    }
    val firstTier = qty + money
    val fill = pct.take(maxOf(0, max - firstTier.size))
    return (firstTier + fill).take(max).sortedBy { it.at }.map { it.kpi }
}

// ---- bars ---------------------------------------------------------------------------------------------------------------------------------

private val SHARE_HEAD = rx("""(%|thị phần|tỷ trọng|tỉ trọng|\bshare\b|tỷ lệ)""")
private val LEADING_NUMBER = rx("""^[~≈+\-−]?\s*(\d+(?:[.,]\d+)?)""")
private val UNIT_PERCENT_TAIL = rx("""\s*\(%\)\s*$""")

fun designNumberOf(s: String): Double? =
    LEADING_NUMBER.find(designPlainText(s))?.groupValues?.get(1)?.replace(',', '.')?.toDoubleOrNull()

/** The first table with a share / percentage column over three to eight rows, as bars; null when there is none. */
fun designBars(blocks: List<PdfBlock>): DesignBars? {
    for (b in blocks) {
        val rows = b.rows ?: continue
        if (rows.size < 4 || rows.size > 9) continue
        val head = rows.first()
        for (c in 1 until head.size) {
            if (!SHARE_HEAD.containsMatchIn(head[c])) continue
            val data = rows.drop(1).map { r ->
                val cell = r.getOrElse(c) { "" }
                Triple(designPlainText(r.firstOrNull() ?: ""), designNumberOf(cell), designPlainText(cell))
            }
            val ok = data.filter { it.first.isNotEmpty() && (it.second ?: -1.0) >= 0 && (it.second ?: 101.0) <= 100 }
            if (ok.size >= 3 && ok.size == data.size) {
                val title = UNIT_PERCENT_TAIL.replace(designPlainText(head[c]), "")
                return DesignBars(title, if ('%' in head[c]) "%" else "", ok.map { DesignBarRow(it.first, it.second ?: 0.0, it.third) })
            }
        }
    }
    return null
}

// ---- the model ----------------------------------------------------------------------------------------------------------------------------

private val SUMMARY_TITLE = rx("""(tóm tắt|tổng quan|summary|overview|executive|điểm chính|key findings)""")
private val DOUBT_TITLE = rx("""(chưa chắc|còn nghi ngờ|nghi ngờ|chưa rõ|uncertain|doubt|hạn chế|limitation|caveat|lưu ý|rủi ro)""")
private val SOURCES_TITLE = rx("""^(nguồn|nguồn tham khảo|tài liệu tham khảo|sources?|references)$""")
private val LEADING_INDEX = rx("""^\d+[.)]\s*""")
private val SCOPE_LINE = rx("""^\s*(phạm vi|scope)\s*:""")
private val SCOPE_WORD = rx("""^(phạm vi|scope)\s*:\s*""")
private val LIST_LINE = rx("""^(•|\d{1,3}\.)\s""")
private val LIST_ITEM_MARK = rx("""^(•|\d{1,3}\.)\s+""")

private fun isList(b: PdfBlock) = b.level == 0 && b.rows == null && b.text.split('\n').all { LIST_LINE.containsMatchIn(it) }

private fun listItems(b: PdfBlock) = b.text.split('\n').map { LIST_ITEM_MARK.replace(it, "") }

private fun isPara(b: PdfBlock) = b.level == 0 && b.rows == null && !isList(b)

/** The report's blocks as the designed page reads them. Null when the report has no "##" part (nothing to design: the plain layout keeps it). */
fun reportDesign(blocks: List<PdfBlock>): ReportDesign? {
    val h1 = blocks.indexOfFirst { it.level == 1 }
    val title = if (h1 >= 0) designPlainText(blocks[h1].text) else ""
    var i = if (h1 >= 0) h1 + 1 else 0
    var scope = ""
    if (i < blocks.size && isPara(blocks[i]) && '\n' !in blocks[i].text && SCOPE_LINE.containsMatchIn(blocks[i].text)) {
        scope = SCOPE_WORD.replace(designPlainText(blocks[i].text), "").trim()
        scope = scope.replaceFirstChar { it.uppercase() }
        i++
    }
    val sections = mutableListOf<DesignSection>()
    val sources = mutableListOf<PdfBlock>()
    var curIndex = 0
    var curTitle = ""
    var cur: MutableList<PdfBlock>? = null
    fun closeCurrent() {
        cur?.let { sections += DesignSection(curIndex, curTitle, it) }
        cur = null
    }
    var inSources = false
    while (i < blocks.size) {
        val b = blocks[i++]
        if (b.level >= 2 && SOURCES_TITLE.containsMatchIn(LEADING_INDEX.replace(designPlainText(b.text), ""))) { inSources = true; continue }
        if (inSources) { sources += b; continue }
        if (b.level == 2) {
            closeCurrent()
            curIndex = sections.size + 1
            curTitle = LEADING_INDEX.replace(designPlainText(b.text), "")
            cur = mutableListOf()
            continue
        }
        if (cur == null) { curIndex = sections.size + 1; curTitle = ""; cur = mutableListOf() }
        cur!!.add(b)
    }
    closeCurrent()
    if (sections.none { it.title.isNotEmpty() }) return null

    val summaryAt = sections.indexOfFirst { SUMMARY_TITLE.containsMatchIn(it.title) }.coerceAtLeast(0)
    val summary = sections[summaryAt]
    val kpis = designKeyFigures(summary.blocks)
    val paras = summary.blocks.filter(::isPara).map { designPlainText(it.text) }.filter { it.length >= 40 }
    val listIdx = summary.blocks.indexOfFirst(::isList)
    val after = if (listIdx >= 0) summary.blocks.drop(listIdx).filter(::isPara).map { designPlainText(it.text) }.filter { it.length >= 40 } else emptyList()
    val pick = after.lastOrNull() ?: paras.firstOrNull()
    val highlight = if (pick != null) designClip(sentencesOf(pick).first(), 170) else ""
    val bars = designBars(sections.flatMap { it.blocks })
    val doubt = sections.firstOrNull { DOUBT_TITLE.containsMatchIn(it.title) && it.blocks.any(::isList) }
    val caveats = doubt?.blocks?.filter(::isList)?.flatMap(::listItems)?.map { designClip(designPlainText(it), 150) }?.filter { it.isNotEmpty() }?.take(2) ?: emptyList()
    return ReportDesign(title, scope, sections, sources, if (kpis.size >= 2) kpis else emptyList(), highlight, bars, caveats, summaryAt)
}
