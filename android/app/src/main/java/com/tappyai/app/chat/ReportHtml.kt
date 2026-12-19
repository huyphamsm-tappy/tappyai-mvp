package com.tappyai.app.chat

import java.io.OutputStream

// Web "Tải HTML" (reportExport.ts reportHtml, 20/11): the finished report as ONE standalone .html page the person keeps - the same blocks as the
// Markdown, the brand colours, a cover (title, date, source count), zebra tables, callout quotes. No script, no request: built on the phone and
// saved where the person chooses. Text is escaped; links are https only (the same reader as the Word file).

private fun htmlEsc(s: String) = s.replace(Regex("[\\u0000-\\u0008\\u000B\\u000C\\u000E-\\u001F]"), "")
    .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

/** Inline Markdown as HTML: bold, italic, code, https links (rel noopener, no referrer); everything else is text. */
internal fun inlineHtml(s: String): String = inlineRuns(s).joinToString("") { r ->
    val t = htmlEsc(r.text)
    var h = when {
        r.code -> "<code>$t</code>"
        else -> t
    }
    if (r.bold) h = "<strong>$h</strong>"
    if (r.italic) h = "<em>$h</em>"
    if (r.link != null) h = "<a href=\"${htmlEsc(r.link)}\" target=\"_blank\" rel=\"noopener noreferrer\">$h</a>"
    h
}

private const val HTML_CSS = """body{font-family:'Be Vietnam Pro','Segoe UI','Noto Sans',Roboto,Arial,sans-serif;font-size:16px;line-height:1.72;color:#14181f;max-width:760px;margin:32px auto;padding:0 24px}
.cover{position:relative;border:1px solid #e3e6eb;border-radius:12px;padding:20px 24px 18px 28px;margin:0 0 24px;overflow:hidden}
.cover::before{content:"";position:absolute;left:0;top:0;bottom:0;width:6px;background:linear-gradient(#007AFF,#FF9500)}
.cover .eyebrow{font-size:11px;font-weight:700;letter-spacing:.1em;text-transform:uppercase;color:#007AFF}.cover .ttl{font-size:28px;line-height:1.2;font-weight:800;margin:6px 0 0}
.cover .meta{margin-top:12px;display:flex;gap:8px;flex-wrap:wrap}.cover .pill{font-size:12px;padding:3px 10px;border-radius:999px;background:#eef1f5;color:#4a5260;border:1px solid #e3e6eb}
h1,h2,h3,h4{line-height:1.35}h1{font-size:30px;margin:0 0 6px}h2{font-size:22px;margin:32px 0 10px;border-bottom:2px solid #E5F1FF;padding-bottom:6px}h3{font-size:18px;margin:24px 0 8px;color:#007AFF}h4{font-size:16px;margin:18px 0 6px}
p{margin:0 0 14px}ul,ol{margin:10px 0 16px;padding-left:26px}li{margin:6px 0}a{color:#007AFF}code{background:#eef1f5;border-radius:4px;padding:1px 5px;font-size:.92em}
pre{background:#eef1f5;border-radius:8px;padding:12px;overflow-x:auto}
blockquote{border-left:4px solid #FF9500;background:#FFF4E5;border-radius:0 10px 10px 0;padding:10px 14px;margin:12px 0}
table{border-collapse:collapse;width:100%;font-size:14px;line-height:1.55;margin:14px 0 18px}th,td{border:0;border-bottom:1px solid #e3e6eb;padding:8px 10px;text-align:left;vertical-align:top}
th{font-size:12px;letter-spacing:.06em;text-transform:uppercase;color:#7b8494}tbody tr:nth-child(even) td{background:#eef1f5}
@media print{body{margin:0 auto}h2,h3{break-after:avoid}table{break-inside:avoid}}"""

/** The report's blocks as HTML (the body only). */
internal fun reportHtmlBody(markdown: String): String {
    val sb = StringBuilder()
    var open: String? = null // "ul" | "ol"
    fun closeList() { open?.let { sb.append("</$it>\n") }; open = null }
    fun openList(tag: String) { if (open != tag) { closeList(); sb.append("<$tag>\n"); open = tag } }
    for (b in parseBlocks(markdown)) {
        when (b) {
            is DBlock.Bullet -> { openList("ul"); sb.append("<li${if (b.depth > 0) " style=\"margin-left:${b.depth * 1.5}em\"" else ""}>${inlineHtml(b.text)}</li>\n") }
            is DBlock.Numbered -> { openList("ol"); sb.append("<li value=\"${b.n}\">${inlineHtml(b.text)}</li>\n") }
            else -> {
                closeList()
                when (b) {
                    is DBlock.Heading -> { val lv = b.level.coerceIn(1, 4); sb.append("<h$lv>${inlineHtml(b.text)}</h$lv>\n") }
                    is DBlock.Para -> sb.append("<p>${inlineHtml(b.text)}</p>\n")
                    is DBlock.Quote -> sb.append("<blockquote>${inlineHtml(b.text)}</blockquote>\n")
                    is DBlock.Code -> sb.append("<pre><code>${htmlEsc(b.lines.joinToString("\n"))}</code></pre>\n")
                    DBlock.Rule -> sb.append("<hr>\n")
                    is DBlock.Table -> {
                        val head = b.rows.firstOrNull().orEmpty()
                        sb.append("<table><thead><tr>${head.joinToString("") { "<th>${inlineHtml(it)}</th>" }}</tr></thead><tbody>\n")
                        b.rows.drop(1).forEach { r -> sb.append("<tr>${r.joinToString("") { "<td>${inlineHtml(it)}</td>" }}</tr>\n") }
                        sb.append("</tbody></table>\n")
                    }
                    else -> Unit
                }
            }
        }
    }
    closeList()
    return sb.toString()
}

/** The whole page: cover (eyebrow, title, date, source count when known) + body. [date] and [sources] come from the caller so this stays pure. */
internal fun reportHtmlPage(title: String, markdown: String, lang: String, date: String, sources: Int): String {
    val vi = lang == "vi"
    val eyebrow = if (vi) "Báo cáo nghiên cứu · TappyAI" else "Research report · TappyAI"
    val updated = if (vi) "Cập nhật" else "Updated"
    val src = if (vi) "nguồn" else "sources"
    val cover = "<header class=\"cover\"><div class=\"eyebrow\">${htmlEsc(eyebrow)}</div><div class=\"ttl\">${htmlEsc(title)}</div>" +
        "<div class=\"meta\"><span class=\"pill\">${htmlEsc(updated)} ${htmlEsc(date)}</span>${if (sources > 0) "<span class=\"pill\">$sources ${htmlEsc(src)}</span>" else ""}</div></header>"
    return "<!doctype html><html lang=\"${htmlEsc(lang)}\"><head><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">" +
        "<title>${htmlEsc(title)}</title><style>$HTML_CSS</style></head><body>$cover\n${reportHtmlBody(markdown)}</body></html>\n"
}

/** Numbered "n. title — site" lines of the LAST section (the server's sources list) or the card's link count, whichever is larger (web sourceCountOf). */
internal fun reportSourceCount(markdown: String, linkCount: Int): Int {
    val lines = markdown.replace(Regex("""\r\n?"""), "\n").split('\n')
    val last = lines.indexOfLast { Regex("""^\s{0,3}#{1,6}\s""").containsMatchIn(it) }
    val listed = lines.drop(last + 1).count { Regex("""^\s{0,3}\d{1,3}\.\s+.+\s—\s""").containsMatchIn(it) }
    return maxOf(linkCount, listed)
}

fun writeReportHtml(title: String, markdown: String, lang: String, date: String, linkCount: Int, out: OutputStream) {
    out.write(reportHtmlPage(title, markdown, lang, date, reportSourceCount(markdown, linkCount)).toByteArray(Charsets.UTF_8))
}
