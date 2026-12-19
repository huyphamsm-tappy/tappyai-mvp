import Foundation

// The finished Deep Research report as ONE standalone .html page the person keeps (web «Tải HTML», reportExport.ts reportHtml; Android
// ReportHtml.kt): the same blocks as the Markdown, the brand colours, a cover (title, date, source count), zebra tables, callout quotes. No
// script, no request: built on the phone and saved where the person chooses. Text is escaped; links are https only (the same reader as the
// Word file).

private func htmlEscape(_ s: String) -> String {
    var kept = String.UnicodeScalarView()
    for u in s.unicodeScalars {
        let v = u.value
        if v <= 0x08 || v == 0x0B || v == 0x0C || (v >= 0x0E && v <= 0x1F) { continue }
        kept.append(u)
    }
    return String(kept)
        .replacingOccurrences(of: "&", with: "&amp;")
        .replacingOccurrences(of: "<", with: "&lt;")
        .replacingOccurrences(of: ">", with: "&gt;")
        .replacingOccurrences(of: "\"", with: "&quot;")
}

/// Inline Markdown as HTML: bold, italic, code, https links (rel noopener, no referrer); everything else is text.
func inlineHtml(_ s: String) -> String {
    inlineRuns(s).map { run -> String in
        var h = htmlEscape(run.text)
        if run.code { h = "<code>\(h)</code>" }
        if run.bold { h = "<strong>\(h)</strong>" }
        if run.italic { h = "<em>\(h)</em>" }
        if let link = run.link { h = "<a href=\"\(htmlEscape(link))\" target=\"_blank\" rel=\"noopener noreferrer\">\(h)</a>" }
        return h
    }.joined()
}

private let reportHtmlCSS = """
body{font-family:'Be Vietnam Pro','Segoe UI','Noto Sans',Roboto,Arial,sans-serif;font-size:16px;line-height:1.72;color:#14181f;max-width:760px;margin:32px auto;padding:0 24px}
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
@media print{body{margin:0 auto}h2,h3{break-after:avoid}table{break-inside:avoid}}
"""

/// The report's blocks as HTML (the body only). Pure.
func reportHtmlBody(markdown: String) -> String {
    var out = ""
    var open: String?
    func closeList() { if let tag = open { out += "</\(tag)>\n" }; open = nil }
    func openList(_ tag: String) { if open != tag { closeList(); out += "<\(tag)>\n"; open = tag } }
    for block in docxParseBlocks(markdown) {
        switch block {
        case .bullet(let text, let depth):
            openList("ul")
            out += "<li\(depth > 0 ? " style=\"margin-left:\(Double(depth) * 1.5)em\"" : "")>\(inlineHtml(text))</li>\n"
        case .numbered(let n, let text):
            openList("ol")
            out += "<li value=\"\(htmlEscape(n))\">\(inlineHtml(text))</li>\n"
        default:
            closeList()
            switch block {
            case .heading(let level, let text):
                let lv = min(max(level, 1), 4)
                out += "<h\(lv)>\(inlineHtml(text))</h\(lv)>\n"
            case .para(let text): out += "<p>\(inlineHtml(text))</p>\n"
            case .quote(let text): out += "<blockquote>\(inlineHtml(text))</blockquote>\n"
            case .code(let lines): out += "<pre><code>\(htmlEscape(lines.joined(separator: "\n")))</code></pre>\n"
            case .rule: out += "<hr>\n"
            case .table(let rows):
                let head = rows.first ?? []
                out += "<table><thead><tr>\(head.map { "<th>\(inlineHtml($0))</th>" }.joined())</tr></thead><tbody>\n"
                for row in rows.dropFirst() { out += "<tr>\(row.map { "<td>\(inlineHtml($0))</td>" }.joined())</tr>\n" }
                out += "</tbody></table>\n"
            case .bullet, .numbered: break
            }
        }
    }
    closeList()
    return out
}

/// The whole page: cover (eyebrow, title, date, source count when known) + body. `date` and `sources` come from the caller so this stays pure.
func reportHtmlPage(title: String, markdown: String, lang: String, date: String, sources: Int) -> String {
    let vi = lang == "vi"
    let eyebrow = vi ? "Báo cáo nghiên cứu · TappyAI" : "Research report · TappyAI"
    let updated = vi ? "Cập nhật" : "Updated"
    let src = vi ? "nguồn" : "sources"
    let sourcePill = sources > 0 ? "<span class=\"pill\">\(sources) \(htmlEscape(src))</span>" : ""
    let cover = "<header class=\"cover\"><div class=\"eyebrow\">\(htmlEscape(eyebrow))</div><div class=\"ttl\">\(htmlEscape(title))</div>"
        + "<div class=\"meta\"><span class=\"pill\">\(htmlEscape(updated)) \(htmlEscape(date))</span>\(sourcePill)</div></header>"
    return "<!doctype html><html lang=\"\(htmlEscape(lang))\"><head><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">"
        + "<title>\(htmlEscape(title))</title><style>\(reportHtmlCSS)</style></head><body>\(cover)\n\(reportHtmlBody(markdown: markdown))</body></html>\n"
}

/// The report as the bytes of a `.html` file.
func writeReportHtml(title: String, markdown: String, lang: String, date: String, sources: Int) -> Data {
    Data(reportHtmlPage(title: title, markdown: markdown, lang: lang, date: date, sources: sources).utf8)
}
