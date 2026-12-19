import Foundation

// The designed page of the downloaded report (owner UAT 02/12/2026: the iPhone PDF was plain text, the web's is a designed page). A port of the
// web's `reportDesign.ts`: what the designed page needs to know about ANY finished report, read from its text by fixed rules — no model call and
// nothing keyed to a topic, a company or a number. Pure and deterministic; the drawing is in ReportPdfWriter.swift.
//   title / scope   the first "# " line and the "Phạm vi: …" line under it;
//   sections        every "## " part, its title without its leading number, its blocks; the sources list (a heading named Nguồn / Sources) apart;
//   kpis            up to three key figures from the SUMMARY section, each number copied verbatim from a sentence of the report; fewer than two = none;
//   highlight       the report's own main sentence (the closing paragraph of the summary, else the first sentence of its first paragraph);
//   bars            the first table with a share / percentage column over three to eight rows, drawn as bars as well as a table;
//   caveats         the first two items of the section that states what is doubtful or limited.
// It shows nothing it cannot read from the text: no confidence label, no invented figure.

struct DesignKpi: Equatable, Sendable {
    let value: String
    let unit: String
    let label: String
    let note: String
}

struct DesignBarRow: Equatable, Sendable {
    let label: String
    let value: Double
    let text: String
}

struct DesignBars: Equatable, Sendable {
    let title: String
    let unit: String
    let rows: [DesignBarRow]
}

struct DesignSection: Equatable, Sendable {
    let index: Int
    let title: String
    let blocks: [PdfBlock]
}

struct ReportDesign: Equatable, Sendable {
    let title: String
    let scope: String
    let sections: [DesignSection]
    let sources: [PdfBlock]
    let kpis: [DesignKpi]
    let highlight: String
    let bars: DesignBars?
    let caveats: [String]
    /// The position in `sections` of the summary (the designed cards follow it).
    let summaryAt: Int
}

// MARK: - Small text helpers

private func rdRegex(_ pattern: String) -> NSRegularExpression? {
    try? NSRegularExpression(pattern: pattern, options: [.caseInsensitive])
}

private func rdTest(_ pattern: String, _ s: String) -> Bool {
    guard let re = rdRegex(pattern) else { return false }
    return re.firstMatch(in: s, range: NSRange(location: 0, length: (s as NSString).length)) != nil
}

private func rdReplace(_ s: String, _ pattern: String, _ template: String) -> String {
    guard let re = rdRegex(pattern) else { return s }
    return re.stringByReplacingMatches(in: s, range: NSRange(location: 0, length: (s as NSString).length), withTemplate: template)
}

private func rdTrim(_ s: String) -> String { s.trimmingCharacters(in: .whitespacesAndNewlines) }

/// The text a person reads: citation marks, Markdown marks and runs of spaces removed.
func designPlainText(_ s: String) -> String {
    var t = rdReplace(s, #"\[(\d{1,3})\](?:\[(\d{1,3})\])*"#, "")
    t = rdReplace(t, #"\[([^\]]+)\]\([^)\s]+\)"#, "$1")
    t = rdReplace(t, #"[*_`]+"#, "")
    t = rdReplace(t, #"\s+"#, " ")
    t = rdReplace(t, #"\s+([.,;:!?)])"#, "$1")
    return rdTrim(t)
}

/// The text cut at the last word that fits `max` characters, with an ellipsis when something was left out.
func designClip(_ s: String, _ max: Int) -> String {
    let t = rdTrim(s)
    if t.count <= max { return t }
    let cut = String(t.prefix(max))
    var out = cut
    if let at = cut.lastIndex(of: " "), cut.distance(from: cut.startIndex, to: at) > Int(Double(max) * 0.6) {
        out = String(cut[..<at])
    }
    while let last = out.last, " ,;:–—-\t\n".contains(last) { out.removeLast() }
    return out + "…"
}

/// A text cut into sentences where a full stop (or ! ?) is followed by a capital letter or a digit.
private func rdSentences(_ s: String) -> [String] {
    guard let re = rdRegex(#"(?<=[.!?])\s+(?=\p{Lu}|\d)"#) else { return [s] }
    let ns = s as NSString
    var out: [String] = []
    var from = 0
    for m in re.matches(in: s, range: NSRange(location: 0, length: ns.length)) {
        out.append(ns.substring(with: NSRange(location: from, length: m.range.location - from)))
        from = m.range.location + m.range.length
    }
    out.append(ns.substring(from: from))
    return out
}

private func rdLastWords(_ s: String, _ n: Int) -> String {
    s.split(whereSeparator: { $0.isWhitespace }).suffix(n).joined(separator: " ")
}

private func rdFirstWords(_ s: String, _ n: Int) -> String {
    s.split(whereSeparator: { $0.isWhitespace }).prefix(n).joined(separator: " ")
}

// MARK: - Key figures

private let trailingVerbPattern = #"\s*(đạt|là|khoảng|ở mức|vào|tăng|giảm|lên|xuống|đến|tới|gần|hơn|trên|dưới|còn|chỉ|với|cho|của|trong|tại|từ|ở|mức|đã|sẽ|được|:|,|—|–|-|\()\s*$"#

private func rdLabelBefore(_ before: String) -> String {
    // the clause the figure belongs to: what follows the last comma, colon, semicolon, dash or bracket
    let parts = before.split(omittingEmptySubsequences: false, whereSeparator: { ",;:(–—".contains($0) })
    var t = rdTrim(String(parts.last ?? Substring(before)))
    for _ in 0..<4 where rdTest(trailingVerbPattern, t) {
        t = rdTrim(rdReplace(t, trailingVerbPattern, ""))
    }
    return rdReplace(rdLastWords(t, 7), #"^(và|nhưng|còn|nên|vì|do|theo|nếu|khi|mà)\s+"#, "")
}

private func rdNoteAfter(_ after: String) -> String {
    let t = rdReplace(after, #"^[\s,;:–—)-]+"#, "")
    let first = t.split(omittingEmptySubsequences: false, whereSeparator: { ".;".contains($0) }).first.map(String.init) ?? ""
    return designClip(rdFirstWords(first, 9), 46)
}

/// A figure that is one end of a range ("từ 4.250 USD đến 6.300 USD") is not a headline number.
private func rdInRange(_ s: String, at: Int, len: Int) -> Bool {
    let ns = s as NSString
    let from = max(0, at - 6)
    let before = ns.substring(with: NSRange(location: from, length: at - from))
    let after = ns.substring(from: min(ns.length, at + len))
    return rdTest(#"(từ|between)\s*$"#, before) || rdTest(#"^\s*(đến|tới|–|—|-|to)\s*\d"#, after)
}

private let qtyPattern = #"(?<![\d.,])(\d{1,3}(?:\.\d{3})+(?:,\d+)?|\d+(?:[.,]\d+)?)\s?(nghìn tỷ|tỷ|triệu|nghìn|trillion|billion|million|thousand)(?![\p{L}\p{N}])(?:\s?(USD|đồng|VND|xe|chip|euro|EUR|oz)(?![\p{L}\p{N}]))?"#
private let moneyPattern = #"(?<![\d.,])(\d{1,3}(?:\.\d{3})+(?:,\d+)?|\d{3,}(?:,\d+)?)\s?(USD(?:/oz)?|VND|EUR|euro|đồng(?:/\p{L}+)?)(?![\p{L}\p{N}])"#
private let pctPattern = #"(?<![\d.,])([+\-−]?\d+(?:[.,]\d+)?)\s?%"#

private func rdMatch(_ pattern: String, _ s: String) -> (ns: NSString, m: NSTextCheckingResult)? {
    guard let re = rdRegex(pattern) else { return nil }
    let ns = s as NSString
    guard let m = re.firstMatch(in: s, range: NSRange(location: 0, length: ns.length)) else { return nil }
    return (ns, m)
}

private func rdGroup(_ hit: (ns: NSString, m: NSTextCheckingResult), _ i: Int) -> String? {
    let r = hit.m.range(at: i)
    return r.location == NSNotFound ? nil : hit.ns.substring(with: r)
}

/// The lines of the text blocks of a section, as the sentences the figures are read from: paragraphs and list items, a list marker dropped.
private func rdSentenceTexts(_ blocks: [PdfBlock]) -> [String] {
    var texts: [String] = []
    for b in blocks where b.level == 0 && b.rows == nil {
        for line in b.text.components(separatedBy: "\n") {
            var l = line
            if let m = rdMatch(#"^(?:•\s+|\d{1,3}\.\s+)"#, l) { l = (l as NSString).substring(from: m.m.range.length) }
            texts.append(designPlainText(l))
        }
    }
    return texts.flatMap(rdSentences).filter { $0.count >= 12 }
}

/// Key figures from a section's sentences, in order of appearance: quantities with a scale word first, then percentages; at most `max`.
func designKeyFigures(_ blocks: [PdfBlock], max: Int = 3) -> [DesignKpi] {
    var seen = Set<String>()
    var qty: [(at: Int, k: DesignKpi)] = []
    var pct: [(at: Int, k: DesignKpi)] = []
    var money: [(at: Int, k: DesignKpi)] = []
    for (i, s) in rdSentenceTexts(blocks).enumerated() {
        let q = rdMatch(qtyPattern, s)
        let mo = q == nil ? rdMatch(moneyPattern, s) : nil
        if let mo {
            if rdInRange(s, at: mo.m.range.location, len: mo.m.range.length) { continue }
            let num = rdGroup(mo, 1) ?? ""
            if !seen.contains(num) {
                seen.insert(num)
                let ns = s as NSString
                let before = rdLabelBefore(ns.substring(to: mo.m.range.location))
                let after = rdNoteAfter(ns.substring(from: mo.m.range.location + mo.m.range.length))
                let letters = before.unicodeScalars.filter { CharacterSet.letters.contains($0) }.count
                if letters >= 6 || !after.isEmpty {
                    let label = before.count >= 6 ? before : designClip(rdFirstWords(after, 5), 30)
                    money.append((i, DesignKpi(value: num, unit: (rdGroup(mo, 2) ?? "").uppercased(), label: label, note: before.count >= 6 ? after : "")))
                }
                continue
            }
        }
        if let q {
            let num = rdGroup(q, 1) ?? ""
            if !seen.contains(num) {
                seen.insert(num)
                let scale = rdGroup(q, 2) ?? ""
                let cur = rdGroup(q, 3)
                let unit = (scale + (cur.map { " " + $0 } ?? "")).uppercased()
                let ns = s as NSString
                let before = rdLabelBefore(ns.substring(to: q.m.range.location))
                let after = rdNoteAfter(ns.substring(from: q.m.range.location + q.m.range.length))
                qty.append((i, DesignKpi(value: num, unit: unit, label: before.isEmpty ? designClip(rdFirstWords(after, 5), 30) : before, note: before.isEmpty ? "" : after)))
            }
            continue
        }
        if let p = rdMatch(pctPattern, s) {
            let num = rdGroup(p, 1) ?? ""
            if seen.contains(num) { continue }
            seen.insert(num)
            let ns = s as NSString
            let at = p.m.range.location
            let lead = ns.substring(with: NSRange(location: Swift.max(0, at - 16), length: at - Swift.max(0, at - 16)))
            var sign = ""
            if !(num.hasPrefix("+") || num.hasPrefix("-") || num.hasPrefix("−")),
               let g = rdMatch(#"(tăng|giảm|increase|decrease|grew|fell)\s*(khoảng|gần|hơn)?\s*$"#, lead) {
                let word = (rdGroup(g, 1) ?? "").lowercased()
                sign = ["giảm", "decrease", "fell"].contains(word) ? "−" : "+"
            }
            let rest = ns.substring(from: at + p.m.range.length)
            let vs = rdMatch(#"^\s*(so với (?:cùng kỳ|quý trước|quý \d|năm trước|năm ngoái|năm \d{4}|tháng trước|tháng \d{1,2}|[^\s,.;]+(?:\s[^\s,.;]+)?))"#, rest)
            let unit = vs.flatMap { rdGroup($0, 1) }?.uppercased() ?? ""
            pct.append((i, DesignKpi(value: "\(sign)\(num)%", unit: unit, label: rdLabelBefore(ns.substring(to: at)), note: vs == nil ? rdNoteAfter(rest) : "")))
        }
    }
    let firstTier = qty + money
    let fill = Array(pct.prefix(Swift.max(0, max - firstTier.count)))
    return Array((firstTier + fill).prefix(max)).sorted { $0.at < $1.at }.map(\.k)
}

// MARK: - Bars

private let shareHeadPattern = #"(%|thị phần|tỷ trọng|tỉ trọng|\bshare\b|tỷ lệ)"#

func designNumberOf(_ s: String) -> Double? {
    guard let hit = rdMatch(#"^[~≈+\-−]?\s*(\d+(?:[.,]\d+)?)"#, designPlainText(s)), let g = rdGroup(hit, 1) else { return nil }
    return Double(g.replacingOccurrences(of: ",", with: "."))
}

/// The first table with a share / percentage column over three to eight rows, as bars; nil when there is none.
func designBars(_ blocks: [PdfBlock]) -> DesignBars? {
    for b in blocks {
        guard let rows = b.rows, rows.count >= 4, rows.count <= 9, let head = rows.first else { continue }
        for c in 1..<max(head.count, 1) where rdTest(shareHeadPattern, head[c]) {
            let data = rows.dropFirst().map { r in
                (label: designPlainText(r.first ?? ""), value: designNumberOf(c < r.count ? r[c] : ""), text: designPlainText(c < r.count ? r[c] : ""))
            }
            let ok = data.filter { !$0.label.isEmpty && ($0.value ?? -1) >= 0 && ($0.value ?? 101) <= 100 }
            if ok.count >= 3 && ok.count == data.count {
                let title = rdReplace(designPlainText(head[c]), #"\s*\(%\)\s*$"#, "")
                return DesignBars(title: title, unit: head[c].contains("%") ? "%" : "",
                                  rows: ok.map { DesignBarRow(label: $0.label, value: $0.value ?? 0, text: $0.text) })
            }
        }
    }
    return nil
}

// MARK: - The model

private let summaryPattern = #"(tóm tắt|tổng quan|summary|overview|executive|điểm chính|key findings)"#
private let doubtPattern = #"(chưa chắc|còn nghi ngờ|nghi ngờ|chưa rõ|uncertain|doubt|hạn chế|limitation|caveat|lưu ý|rủi ro)"#
private let sourcesHeadPattern = #"^(nguồn|nguồn tham khảo|tài liệu tham khảo|sources?|references)$"#

private func rdIsList(_ b: PdfBlock) -> Bool {
    guard b.level == 0, b.rows == nil else { return false }
    return b.text.components(separatedBy: "\n").allSatisfy { rdTest(#"^(•|\d{1,3}\.)\s"#, $0) }
}

private func rdListItems(_ b: PdfBlock) -> [String] {
    b.text.components(separatedBy: "\n").map { rdReplace($0, #"^(•|\d{1,3}\.)\s+"#, "") }
}

private func rdIsPara(_ b: PdfBlock) -> Bool { b.level == 0 && b.rows == nil && !rdIsList(b) }

/// The report's blocks as the designed page reads them. nil when the report has no "##" part (nothing to design: the plain layout keeps it).
func reportDesign(_ blocks: [PdfBlock]) -> ReportDesign? {
    let h1 = blocks.firstIndex { $0.level == 1 }
    let title = h1.map { designPlainText(blocks[$0].text) } ?? ""
    var i = h1.map { $0 + 1 } ?? 0
    var scope = ""
    if i < blocks.count, rdIsPara(blocks[i]), !blocks[i].text.contains("\n"), rdTest(#"^\s*(phạm vi|scope)\s*:"#, blocks[i].text) {
        scope = rdTrim(rdReplace(designPlainText(blocks[i].text), #"^(phạm vi|scope)\s*:\s*"#, ""))
        if let first = scope.first { scope = first.uppercased() + scope.dropFirst() }
        i += 1
    }
    var sections: [DesignSection] = []
    var sources: [PdfBlock] = []
    var cur: (index: Int, title: String, blocks: [PdfBlock])?
    func closeCurrent() {
        if let c = cur { sections.append(DesignSection(index: c.index, title: c.title, blocks: c.blocks)) }
        cur = nil
    }
    var inSources = false
    while i < blocks.count {
        let b = blocks[i]
        i += 1
        if b.level >= 2, rdTest(sourcesHeadPattern, rdReplace(designPlainText(b.text), #"^\d+[.)]\s*"#, "")) { inSources = true; continue }
        if inSources { sources.append(b); continue }
        if b.level == 2 {
            closeCurrent()
            cur = (sections.count + 1, rdReplace(designPlainText(b.text), #"^\d+[.)]\s*"#, ""), [])
            continue
        }
        if cur == nil { cur = (sections.count + 1, "", []) }
        cur?.blocks.append(b)
    }
    closeCurrent()
    guard sections.contains(where: { !$0.title.isEmpty }) else { return nil }

    let summaryAt = sections.firstIndex { rdTest(summaryPattern, $0.title) } ?? 0
    let summary = sections[summaryAt]
    let kpis = designKeyFigures(summary.blocks)
    var highlight = ""
    let paras = summary.blocks.filter(rdIsPara).map { designPlainText($0.text) }.filter { $0.count >= 40 }
    var after: [String] = []
    if let listIdx = summary.blocks.firstIndex(where: rdIsList) {
        after = summary.blocks[listIdx...].filter(rdIsPara).map { designPlainText($0.text) }.filter { $0.count >= 40 }
    }
    if let pick = after.last ?? paras.first { highlight = designClip(rdSentences(pick).first ?? pick, 170) }
    let bars = designBars(sections.flatMap(\.blocks))
    var caveats: [String] = []
    if let doubt = sections.first(where: { rdTest(doubtPattern, $0.title) && $0.blocks.contains(where: rdIsList) }) {
        caveats = Array(doubt.blocks.filter(rdIsList).flatMap(rdListItems).map { designClip(designPlainText($0), 150) }.filter { !$0.isEmpty }.prefix(2))
    }
    return ReportDesign(title: title, scope: scope, sections: sections, sources: sources,
                        kpis: kpis.count >= 2 ? kpis : [], highlight: highlight, bars: bars, caveats: caveats, summaryAt: summaryAt)
}
