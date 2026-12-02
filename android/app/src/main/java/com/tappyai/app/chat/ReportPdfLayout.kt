package com.tappyai.app.chat

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.tappyai.app.R
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// The designed page of the downloaded report (owner UAT 02/12/2026: "PDF chỉ toàn text"). A port of the web's reportPdfDesign.ts through iOS
// `ReportPdfWriter.swift`: a dark hero with the Tappy mark, key-figure cards, a highlight card beside a bar card, numbered coloured section chips,
// light table cards, a scope note and a data note, the sources, and a footer on every page. ReportPdfDesign.kt reads those parts from the report's
// text; this file draws them. Two passes over the same layout code, as the plain page does: the first only counts the pages ("01 / 07" needs the
// total), the second draws them. A report with no "##" part has nothing to design: the plain page (writeReportPdf) keeps it.

/** The designed page's colours (the web's `reportPdfDesign.ts`). */
internal object DPalette {
    private fun c(rgb: Int) = 0xFF000000.toInt() or rgb
    val navy = c(0x0A1A33)
    val navy2 = c(0x10264A)
    val blue = c(0x2F6BFF)
    val amber = c(0xF5A800)
    val coral = c(0xF0786A)
    val violet = c(0x8B6BF0)
    val teal = c(0x17B3A0)
    val ink = c(0x14213D)
    val muted = c(0x5B6785)
    val soft = c(0x8FA8D8)
    val line = c(0xDCE4F4)
    val background = c(0xF6F8FD)
    val tableHead = c(0xEEF2FB)
    val track = c(0xE9EFFA)
    val white = c(0xFFFFFF)
    val footer = c(0x7A86A3)
    val hint = c(0x8A94AD)
    val scopeFill = c(0xEEEBFF)
    val caveatFill = c(0xFFF3D6)
    val caveatLabel = c(0xA15C00)
    val caveatBody = c(0x5B4A1A)
    val chips = listOf(blue, amber, coral, violet, teal)
    val kpiAccents = listOf(blue, amber, coral)
}

/** The colour of the chip of section [index] (1-based): blue, amber, coral, violet, teal, then round again. */
internal fun chipColor(index: Int): Int = DPalette.chips[((index - 1) % DPalette.chips.size + DPalette.chips.size) % DPalette.chips.size]

/** The words of the designed page, in the language of the report. */
data class PdfDesignLabels(
    val kind: String,
    val sourcesWord: String,
    val scope: String,
    val caveats: String,
    val sources: String,
    val highlight: String,
    val unit: String,
    val footer: String,
    val brand: String,
    val line: String,
) {
    companion object {
        fun forLanguage(lang: String): PdfDesignLabels =
            if (lang == "vi") {
                PdfDesignLabels("BÁO CÁO NGHIÊN CỨU", "NGUỒN", "PHẠM VI", "LƯU Ý DỮ LIỆU", "NGUỒN", "ĐIỂM CHÍNH", "ĐƠN VỊ", "CẬP NHẬT", "TAPPYAI RESEARCH", "NGHIÊN CỨU  /  PHÂN TÍCH")
            } else {
                PdfDesignLabels("RESEARCH REPORT", "SOURCES", "SCOPE", "DATA NOTE", "SOURCES", "KEY POINT", "UNIT", "UPDATED", "TAPPYAI RESEARCH", "RESEARCH  /  INTELLIGENCE")
            }
    }
}

/** The footer of a designed page, two digits each side: "01 / 07". */
internal fun pageLabelPadded(n: Int, total: Int): String {
    fun two(v: Int) = if (v < 10) "0$v" else "$v"
    return "${two(n)} / ${two(total)}"
}

/** The left of the footer: "CẬP NHẬT dd/MM/yyyy  ·  TAPPYAI RESEARCH". */
internal fun footerLeft(labels: PdfDesignLabels, updated: String): String = "${labels.footer} $updated  ·  ${labels.brand}".uppercase()

/** The date of the footer and the hero, in the report's language: dd/MM/yyyy. */
internal fun updatedDate(now: Date, lang: String): String =
    SimpleDateFormat("dd/MM/yyyy", if (lang == "vi") Locale("vi", "VN") else Locale.US).format(now)

/** The hero's "RESEARCH NOTE yyyy.MM" stamp. */
internal fun researchNoteStamp(now: Date): String = "RESEARCH NOTE   " + SimpleDateFormat("yyyy.MM", Locale.US).format(now)

/** The hero's second line stamp: "Cập nhật 02/12/2026" ("" when there is no date). */
internal fun heroStamp(labels: PdfDesignLabels, updated: String): String =
    if (updated.isEmpty()) "" else labels.footer.take(1) + labels.footer.drop(1).lowercase() + " " + updated

/** The size of the hero title: the longer the title, the smaller. */
internal fun heroTitleSize(t: String): Float = if (t.length <= 55) 25f else if (t.length <= 100) 21f else if (t.length <= 150) 18f else 16f

/** The size of a key figure: the longer the number, the smaller. */
internal fun kpiValueSize(v: String): Float = if (v.length > 9) 17f else if (v.length > 6) 21f else 25f

/** The number of sources the hero names: the non-blank lines of the sources list. */
internal fun designSourceCount(d: ReportDesign): Int = d.sources.flatMap { it.text.split('\n') }.count { it.isNotBlank() }

/** The logo of the hero: the app's own picture, read at a size a PDF page needs (the file is 1024 px). Null when it cannot be read. */
fun reportPdfLogo(context: Context): Bitmap? = try {
    BitmapFactory.decodeResource(context.resources, R.drawable.tappyai_logo, BitmapFactory.Options().apply { inSampleSize = 4 })
} catch (e: Exception) {
    null
}

private object DStyle {
    const val PAGE_W = 595f
    const val PAGE_H = 842f
    const val MARGIN = 40f
    const val FOOTER_H = 30f
    const val BODY = 10.5f
    const val BODY_MULT = 1.4f
}

private fun dPaint(size: Float, bold: Boolean, color: Int) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
    textSize = size
    typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
    this.color = color
}

private fun dLayout(text: String, size: Float, bold: Boolean, color: Int, width: Float, mult: Float, align: Layout.Alignment = Layout.Alignment.ALIGN_NORMAL): StaticLayout {
    val p = dPaint(size, bold, color)
    return StaticLayout.Builder.obtain(text, 0, text.length, p, maxOf(width.toInt(), 1)).setLineSpacing(0f, mult).setAlignment(align).build()
}

private fun fillPaint(color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; this.color = color }

private fun strokePaint(color: Int, w: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = w; this.color = color }

/** Lays the designed report out on A4 pages. With [doc] null it only counts the pages; with a document it draws them. */
private class DesignedPdfWriter(
    private val doc: PdfDocument?,
    private val total: Int,
    private val design: ReportDesign,
    private val labels: PdfDesignLabels,
    private val updated: String,
    private val now: Date,
    private val logo: Bitmap?,
) {
    var pages = 0
        private set
    private var page: PdfDocument.Page? = null
    private val canvas: Canvas? get() = page?.canvas
    private val margin = DStyle.MARGIN
    private val width = DStyle.PAGE_W - 2 * margin
    private val bottom = DStyle.PAGE_H - margin - DStyle.FOOTER_H
    private var y = margin
    private val bodyLineH = dLayout("Ag", DStyle.BODY, false, 0, width, DStyle.BODY_MULT).height.toFloat()

    private fun newPage() {
        finishPage()
        pages++
        y = margin
        if (doc != null) {
            val p = doc.startPage(PdfDocument.PageInfo.Builder(DStyle.PAGE_W.toInt(), DStyle.PAGE_H.toInt(), pages).create())
            page = p
            p.canvas.drawRect(0f, 0f, DStyle.PAGE_W, DStyle.PAGE_H, fillPaint(DPalette.background))
        }
    }

    private fun finishPage() {
        val p = page ?: return
        put(footerLeft(labels, updated), 7.5f, true, DPalette.footer, margin, DStyle.PAGE_H - 40f, width * 0.7f, 1.1f)
        put(pageLabelPadded(pages, total), 7.5f, true, DPalette.footer, DStyle.PAGE_W - margin - 80f, DStyle.PAGE_H - 40f, 80f, 1.1f, Layout.Alignment.ALIGN_OPPOSITE)
        doc!!.finishPage(p)
        page = null
    }

    fun finish() = finishPage()

    // ---- drawing helpers (no-ops in the counting pass) ------------------------------------------------------------------------------------

    /** A block of text at a fixed place; returns its height. Used by the cards, whose boxes have a fixed size. */
    private fun put(text: String, size: Float, bold: Boolean, color: Int, x: Float, y: Float, width: Float, mult: Float = 1.2f,
                    align: Layout.Alignment = Layout.Alignment.ALIGN_NORMAL): Float {
        val layout = dLayout(text, size, bold, color, width, mult, align)
        canvas?.let { c ->
            c.save()
            c.translate(x, y)
            layout.draw(c)
            c.restore()
        }
        return layout.height.toFloat()
    }

    private fun measure(text: String, size: Float, bold: Boolean, width: Float, mult: Float = 1.2f): Float =
        dLayout(text, size, bold, 0, width, mult).height.toFloat()

    private fun round(r: RectF, radius: Float, fill: Int? = null, stroke: Int? = null, lineWidth: Float = 0.9f) {
        val c = canvas ?: return
        if (fill != null) c.drawRoundRect(r, radius, radius, fillPaint(fill))
        if (stroke != null) c.drawRoundRect(r, radius, radius, strokePaint(stroke, lineWidth))
    }

    private fun rect(x: Float, y: Float, w: Float, h: Float) = RectF(x, y, x + w, y + h)

    /** Starts a new page when [height] more points do not fit. */
    private fun ensure(height: Float) {
        if (pages == 0) newPage()
        if (y + height > bottom && y > margin) newPage()
    }

    /** Draws lines [first]..[last] of a layout with the top of line [first] at ([x], [y]), clipped to those lines. */
    private fun drawLines(layout: StaticLayout, first: Int, last: Int, x: Float, y: Float, clipW: Float) {
        val c = canvas ?: return
        c.save()
        c.translate(x, y - layout.getLineTop(first))
        c.clipRect(0f, layout.getLineTop(first).toFloat(), clipW, layout.getLineBottom(last).toFloat())
        layout.draw(c)
        c.restore()
    }

    // ---- text and tables --------------------------------------------------------------------------------------------------------------------

    /** A block of text, drawn line by line so it can run over a page break; a heading ([keepNext]) never ends a page alone. */
    private fun text(text: String, size: Float, bold: Boolean, color: Int, gapAfter: Float, before: Float = 0f, keepNext: Boolean = false, mult: Float = DStyle.BODY_MULT) {
        if (pages == 0) newPage()
        val layout = dLayout(text, size, bold, color, width, mult)
        if (before > 0 && y > margin) y += before
        if (keepNext && y > margin && keepHeadingWithNext(y.toInt(), layout.height, bodyLineH.toInt(), bottom.toInt())) newPage()
        var line = 0
        while (line < layout.lineCount) {
            if (y + (layout.getLineBottom(line) - layout.getLineTop(line)) > bottom && y > margin) newPage()
            var last = line
            while (last + 1 < layout.lineCount && y + (layout.getLineBottom(last + 1) - layout.getLineTop(line)) <= bottom) last++
            drawLines(layout, line, last, margin, y, width)
            y += layout.getLineBottom(last) - layout.getLineTop(line)
            line = last + 1
        }
        y += gapAfter
    }

    private class Row(val cells: List<StaticLayout>, val h: Float)

    /** A table as a light grid: equal columns, a tinted small-caps header row, a thin border round every cell, a row never split over a page. */
    private fun table(rows: List<List<String>>) {
        if (pages == 0) newPage()
        val cols = rows.maxOf { it.size }
        val pad = 8f
        val bodySize = 9.5f
        // so many columns that a cell has no width: the rows flow as text, cells joined by " | "
        if (!tableFitsGrid(cols, width.toInt(), pad.toInt())) {
            rows.forEachIndexed { r, cells -> text(cells.joinToString(" | "), bodySize, r == 0, DPalette.ink, 4f, mult = 1.35f) }
            y += 8f
            return
        }
        val colW = Math.floor((width / cols).toDouble()).toFloat()
        fun measureRow(r: Int): Row {
            val cells = rows[r]
            val head = r == 0
            val layouts = (0 until cols).map { c ->
                var s = cells.getOrElse(c) { "" }
                if (head) s = s.uppercase()
                dLayout(s, if (head) 7.5f else bodySize, head, if (head) DPalette.muted else DPalette.ink, colW - 2 * pad, 1.25f)
            }
            return Row(layouts, (layouts.maxOf { it.height }) + 2 * pad)
        }
        fun draw(r: Int, m: Row) {
            val c = canvas
            if (c != null) {
                val stroke = strokePaint(DPalette.line, 0.5f)
                for (col in 0 until cols) {
                    val x = margin + col * colW
                    val box = rect(x, y, colW, m.h)
                    c.drawRect(box, fillPaint(if (r == 0) DPalette.tableHead else DPalette.white))
                    c.drawRect(box, stroke)
                    val cell = m.cells[col]
                    if (cell.lineCount > 0) drawLines(cell, 0, cell.lineCount - 1, x + pad, y + pad, colW - 2 * pad)
                }
            }
            y += m.h
        }
        val header = measureRow(0)
        for (r in rows.indices) {
            val m = if (r == 0) header else measureRow(r)
            // a row taller than a whole page cannot be a grid row (it would run off the bottom over the footer): its cells flow as text
            if (!rowFitsPage(m.h.toInt(), (bottom - margin).toInt())) {
                rows[r].filter { it.isNotBlank() }.forEach { text(it, bodySize, r == 0, DPalette.ink, 4f, mult = 1.35f) }
                continue
            }
            if (y + m.h > bottom && y > margin) {
                newPage()
                // the header row again on the new page (a table that goes over a page keeps its column names), when it fits with this row
                if (r > 0 && rowFitsPage(header.h.toInt(), (bottom - margin).toInt()) && margin + header.h + m.h <= bottom) draw(0, header)
            }
            draw(r, m)
        }
        y += 12f
    }

    // ---- the designed page ------------------------------------------------------------------------------------------------------------------

    fun renderDesigned() {
        val d = design
        if (pages == 0) newPage()
        hero(d)
        for ((i, section) in d.sections.withIndex()) {
            if (section.title.isNotEmpty()) sectionHeader(section.index, section.title)
            for (b in section.blocks) designedBlock(b)
            if (i == d.summaryAt) {
                kpiRow(d.kpis)
                highlightAndBars(d)
                notes(d)
            }
        }
        sourcesBlock(d.sources)
    }

    private fun designedBlock(b: PdfBlock) {
        val rows = b.rows
        when {
            rows != null && rows.isNotEmpty() -> table(rows)
            b.level == 1 || b.level == 2 -> text(b.text, 13f, true, DPalette.ink, 4f, before = 10f, keepNext = true, mult = 1.25f)
            b.level == 3 -> text(b.text, 10.5f, true, DPalette.muted, 3f, before = 8f, keepNext = true, mult = 1.25f)
            else -> text(b.text, 10.5f, false, DPalette.ink, 8f, mult = 1.4f)
        }
    }

    /** The dark band on the first page: the Tappy mark, two pills, the title, the scope line and the tri-colour rule. */
    private fun hero(d: ReportDesign) {
        val pageW = DStyle.PAGE_W
        val textW = pageW - 2 * margin - 80f
        val title = d.title.ifEmpty { labels.kind.take(1) + labels.kind.drop(1).lowercase() }
        val titleSize = heroTitleSize(title)
        val titleBlockH = measure(title, titleSize, true, textW, 1.18f)
        val sub = listOf(designClip(d.scope, 70), heroStamp(labels, updated)).filter { it.isNotEmpty() }.joinToString("  ·  ")
        val subH = if (sub.isEmpty()) 0f else 26f
        val bandH = 34f + 44f + 16f + 20f + 16f + titleBlockH + 10f + subH + 3f + 28f
        ensure(bandH)
        val c = canvas
        if (c != null) {
            c.save()
            c.clipRect(0f, 0f, pageW, bandH)
            c.drawRect(0f, 0f, pageW, bandH, fillPaint(DPalette.navy))
            c.drawCircle(pageW - 60f, 40f, 112f, fillPaint(0xFF11284D.toInt()))
            c.drawCircle(pageW - 90f, 64f, 128f, strokePaint(0xFF2A4272.toInt(), 1.1f))
            c.drawCircle(pageW - 130f, 96f, 31f, fillPaint(DPalette.blue))
            c.drawCircle(pageW - 98f, 66f, 8f, fillPaint(DPalette.amber))
            c.drawCircle(pageW - 160f, 108f, 6.5f, fillPaint(DPalette.coral))
            c.restore()
        }
        var cy = 34f
        if (logo != null) {
            // the logo is a square picture on a white tile, so its corners read as rounded on the dark band (web `logoNode`)
            round(rect(margin, cy, 44f, 44f), 11f, fill = DPalette.white)
            canvas?.drawBitmap(logo, null, rect(margin + 3f, cy + 3f, 38f, 38f), Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        } else {
            // the mark: a blue tile with a T, as the web draws it when it has no logo picture
            round(rect(margin, cy, 44f, 44f), 11f, fill = DPalette.blue)
            put("T", 22f, true, DPalette.white, margin, cy + 8f, 44f, 1.0f, Layout.Alignment.ALIGN_CENTER)
        }
        put(researchNoteStamp(now), 8f, true, 0xFFB5C6E8.toInt(), pageW - margin - 190f, 40f, 190f, 1.0f, Layout.Alignment.ALIGN_OPPOSITE)
        put("TAPPYAI", 15f, true, DPalette.white, margin + 56f, cy + 5f, 200f, 1.0f)
        put(labels.line, 7f, true, DPalette.soft, margin + 56f, cy + 27f, 260f, 1.0f)
        cy += 44f + 16f
        var px = margin
        px += pill(labels.kind, px, cy, 0xFF14284F.toInt(), null, 0xFFCFE0FF.toInt()) + 8f
        val count = designSourceCount(d)
        if (count > 0) pill("$count ${labels.sourcesWord}", px, cy, null, DPalette.amber, DPalette.amber)
        cy += 20f + 16f
        put(title, titleSize, true, DPalette.white, margin, cy, textW, 1.18f)
        cy += titleBlockH + 10f
        if (sub.isNotEmpty()) {
            put(sub, 9.5f, false, 0xFFC3D2EE.toInt(), margin, cy, textW, 1.2f)
            cy += 26f
        }
        if (c != null) {
            c.drawRect(margin, cy, margin + 70f, cy + 3f, fillPaint(DPalette.amber))
            c.drawRect(margin + 70f, cy, margin + 96f, cy + 3f, fillPaint(DPalette.coral))
            c.drawRect(margin + 96f, cy, margin + 152f, cy + 3f, fillPaint(DPalette.blue))
        }
        y = bandH + 18f
    }

    /** A rounded pill with centred text; returns its width. */
    private fun pill(text: String, x: Float, y: Float, fill: Int?, stroke: Int?, color: Int): Float {
        val w = Math.round(dPaint(7.5f, true, color).measureText(text) + 24f).toFloat()
        round(rect(x, y, w, 20f), 10f, fill = fill, stroke = stroke)
        put(text, 7.5f, true, color, x, y + 5.5f, w, 1.0f, Layout.Alignment.ALIGN_CENTER)
        return w
    }

    /** A numbered, coloured chip and the section's title beside it; never left alone at the foot of a page. */
    private fun sectionHeader(index: Int, title: String) {
        val short = title.length < 46
        val shown = if (short) title.uppercase() else title
        val size = if (short) 11.5f else 12f
        val h = maxOf(20f, measure(shown, size, true, width - 40f, 1.2f) + 4f)
        ensure(h + 8f + 3f * bodyLineH)
        if (y > margin) y += 8f
        round(rect(margin, y, 30f, 20f), 10f, fill = chipColor(index))
        put(if (index < 10) "0$index" else "$index", 8.5f, true, DPalette.white, margin, y + 5f, 30f, 1.0f, Layout.Alignment.ALIGN_CENTER)
        put(shown, size, true, DPalette.ink, margin + 40f, y + 2f, width - 40f, 1.2f)
        y += h + 8f
    }

    private fun kpiRow(kpis: List<DesignKpi>) {
        if (kpis.size < 2) return
        val gap = 12f
        val h = 94f
        ensure(h + 16f)
        val n = kpis.size
        val w = (width - gap * (n - 1)) / n
        for ((i, k) in kpis.withIndex()) {
            val x = margin + i * (w + gap)
            val accent = DPalette.kpiAccents[i % 3]
            round(rect(x, y, w, h), 12f, fill = DPalette.white, stroke = DPalette.line)
            round(rect(x + 14f, y + 12f, 30f, 3.4f), 1.7f, fill = accent)
            var ty = y + 22f
            ty += put(k.value, kpiValueSize(k.value), true, DPalette.ink, x + 14f, ty, w - 24f, 1.1f) + 1f
            ty += put(k.unit.ifEmpty { " " }, 7.5f, true, accent, x + 14f, ty, w - 24f, 1.1f) + 3f
            ty += put(designClip(k.label, 30), 8f, false, DPalette.muted, x + 14f, ty, w - 24f, 1.15f)
            if (k.note.isNotEmpty()) put(designClip(k.note, 31), 8f, false, DPalette.hint, x + 14f, ty, w - 24f, 1.15f)
        }
        y += h + 16f
    }

    private fun highlightAndBars(d: ReportDesign) {
        if (d.highlight.isEmpty() && d.bars == null) return
        val bars = d.bars
        if (bars == null) {
            val inner = width - 36f
            val textH = measure(d.highlight, 13.5f, true, inner, 1.25f)
            val h = 16f + 14f + textH + 16f
            ensure(h + 16f)
            round(rect(margin, y, width, h), 10f, fill = DPalette.navy2)
            put(labels.highlight, 7.5f, true, DPalette.soft, margin + 18f, y + 16f, inner, 1.0f)
            put(d.highlight, 13.5f, true, DPalette.white, margin + 18f, y + 30f, inner, 1.25f)
            y += h + 16f
            return
        }
        val rows = bars.rows
        val h = (46 + rows.size * 27 + 12).toFloat()
        ensure(h + 16f)
        val wl = Math.round(width * 0.4f).toFloat()
        val wr = width - wl - 12f
        round(rect(margin, y, wl, h), 14f, fill = DPalette.navy2)
        put(labels.highlight, 7.5f, true, DPalette.soft, margin + 16f, y + 18f, wl - 32f, 1.0f)
        val text = if (d.highlight.isEmpty()) "" else designClip(d.highlight, 130)
        if (text.isNotEmpty()) put(text, if (text.length > 90) 12f else 14f, true, DPalette.white, margin + 16f, y + 34f, wl - 32f, 1.25f)
        val rx = margin + wl + 12f
        round(rect(rx, y, wr, h), 14f, fill = DPalette.white, stroke = DPalette.line)
        put(bars.title.uppercase(), 7.5f, true, DPalette.muted, rx + 16f, y + 16f, wr - 120f, 1.0f)
        if (bars.unit.isNotEmpty()) put("${labels.unit}: ${bars.unit}", 7f, true, DPalette.hint, rx + wr - 16f - 90f, y + 16f, 90f, 1.0f, Layout.Alignment.ALIGN_OPPOSITE)
        val maxValue = maxOf(rows.maxOf { it.value }, 1.0)
        val trackW = maxOf(wr - 200f, 20f)
        for ((i, r) in rows.withIndex()) {
            val ry = y + 38f + i * 27f
            put(designClip(r.label, 18), 9f, i == 0, DPalette.ink, rx + 16f, ry + 5f, 96f, 1.0f)
            val tx = rx + 16f + 96f + 8f
            round(rect(tx, ry + 9f, trackW, 8f), 4f, fill = DPalette.track)
            round(rect(tx, ry + 9f, maxOf(8f, (r.value / maxValue).toFloat() * trackW), 8f), 4f, fill = DPalette.chips[i % 3])
            put(r.text, 9f, true, DPalette.ink, tx + trackW + 8f, ry + 5f, 56f, 1.0f, Layout.Alignment.ALIGN_OPPOSITE)
        }
        y += h + 16f
    }

    private class Note(val fill: Int, val label: String, val color: Int, val body: String, val bodyColor: Int, val size: Float)

    private fun notes(d: ReportDesign) {
        val parts = mutableListOf<Note>()
        if (d.scope.isNotEmpty()) parts += Note(DPalette.scopeFill, labels.scope, DPalette.violet, designClip(d.scope, 170), DPalette.ink, 8.5f)
        if (d.caveats.isNotEmpty()) parts += Note(DPalette.caveatFill, labels.caveats, DPalette.caveatLabel, d.caveats.joinToString("\n") { "• $it" }, DPalette.caveatBody, 8f)
        if (parts.isEmpty()) return
        val gap = 12f
        val cellW = if (parts.size == 2) (width - gap) / 2f else width
        val h = parts.maxOf { 10f + 12f + measure(it.body, it.size, false, cellW - 24f, 1.3f) + 10f }
        ensure(h + 16f)
        for ((i, p) in parts.withIndex()) {
            val x = margin + i * (cellW + gap)
            round(rect(x, y, cellW, h), 8f, fill = p.fill)
            put(p.label, 7.5f, true, p.color, x + 12f, y + 10f, cellW - 24f, 1.0f)
            put(p.body, p.size, false, p.bodyColor, x + 12f, y + 24f, cellW - 24f, 1.3f)
        }
        y += h + 16f
    }

    private fun sourcesBlock(sources: List<PdfBlock>) {
        val lines = sources.flatMap { it.text.split('\n') }.filter { it.isNotBlank() }
        if (lines.isEmpty()) return
        text(labels.sources, 7.5f, true, DPalette.muted, 6f, before = 10f, keepNext = true, mult = 1.1f)
        for (line in lines) text(designClip(line, 220), 7.5f, false, DPalette.muted, 2f, mult = 1.2f)
    }
}

/**
 * The report as the designed A4 page (the web's look), written to [out]; the caller closes it. A report with no "##" part has nothing to design:
 * the plain page ([writeReportPdf]) keeps it. [logo] is the hero's picture (see [reportPdfLogo]); without it the hero draws a blue tile with a T.
 */
fun writeDesignedReportPdf(title: String, markdown: String, lang: String, out: OutputStream, logo: Bitmap? = null, now: Date = Date()) {
    val design = reportDesign(pdfBlocks(markdown))
    if (design == null) {
        writeReportPdf(title, markdown, out)
        return
    }
    val labels = PdfDesignLabels.forLanguage(lang)
    val updated = updatedDate(now, lang)
    val total = DesignedPdfWriter(null, 0, design, labels, updated, now, logo).also { it.renderDesigned() }.pages
    val doc = PdfDocument()
    DesignedPdfWriter(doc, total, design, labels, updated, now, logo).also { it.renderDesigned(); it.finish() }
    doc.writeTo(out)
    doc.close()
}
