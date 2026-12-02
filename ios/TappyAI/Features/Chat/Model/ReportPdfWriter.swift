import UIKit

// The finished Deep Research report drawn as an A4 PDF (port of Android's PdfWriter in ReportExport.kt). Two passes over the same layout code:
// the first only counts the pages (the footer needs "n / N"), the second draws them. Text is laid out with TextKit (NSLayoutManager) so a block
// can be cut between lines at a page break; a heading is kept with the lines after it; a table is a grid whose rows are never split, and a table
// that cannot be a grid (too many columns, a row taller than a page) flows as text. Nothing is drawn outside the margins except the footer.
//
// Two looks over the same code: the plain page (`writeReportPdf`, the Android port) and the designed page (`writeDesignedReportPdf`, 02/12/2026:
// a port of the web's designed PDF — dark hero with the Tappy mark, key-figure cards, a highlight card beside a bar card, numbered section chips,
// light table cards, a scope note and a data note, sources, a footer on every page; ReportPdfDesign.swift reads those parts from the report).

/// A block of text laid out in a width: its lines (top and bottom in points, the glyph range of each), and how to draw some of them.
private final class PdfTextBlock {
    struct Line {
        let top: CGFloat
        let bottom: CGFloat
        let glyphs: NSRange
    }

    private let storage: NSTextStorage
    private let manager = NSLayoutManager()
    private let container: NSTextContainer
    private(set) var lines: [Line] = []

    var height: CGFloat { lines.last?.bottom ?? 0 }

    init(text: String, font: UIFont, color: UIColor, width: CGFloat, lineMultiple: CGFloat = PdfStyle.lineMultiple, alignment: NSTextAlignment = .left) {
        let paragraph = NSMutableParagraphStyle()
        paragraph.lineHeightMultiple = lineMultiple
        paragraph.lineBreakMode = .byWordWrapping
        paragraph.alignment = alignment
        storage = NSTextStorage(string: text, attributes: [.font: font, .foregroundColor: color, .paragraphStyle: paragraph])
        container = NSTextContainer(size: CGSize(width: max(width, 1), height: CGFloat.greatestFiniteMagnitude))
        container.lineFragmentPadding = 0
        manager.addTextContainer(container)
        storage.addLayoutManager(manager)
        manager.ensureLayout(for: container)
        var found: [Line] = []
        manager.enumerateLineFragments(forGlyphRange: manager.glyphRange(for: container)) { rect, _, _, glyphs, _ in
            found.append(Line(top: rect.minY, bottom: rect.maxY, glyphs: glyphs))
        }
        lines = found
    }

    /// Draws lines `first...last` with the top of line `first` at `origin`, clipped to `clipWidth` and to those lines.
    func draw(first: Int, last: Int, at origin: CGPoint, clipWidth: CGFloat, in cg: CGContext) {
        let top = lines[first].top
        let bottom = lines[last].bottom
        let start = lines[first].glyphs.location
        let range = NSRange(location: start, length: NSMaxRange(lines[last].glyphs) - start)
        cg.saveGState()
        cg.clip(to: CGRect(x: origin.x, y: origin.y, width: clipWidth, height: bottom - top))
        let layoutOrigin = CGPoint(x: origin.x, y: origin.y - top)
        manager.drawBackground(forGlyphRange: range, at: layoutOrigin)
        manager.drawGlyphs(forGlyphRange: range, at: layoutOrigin)
        cg.restoreGState()
    }

    /// Draws the whole block with its top at `origin`.
    func drawAll(at origin: CGPoint, clipWidth: CGFloat, in cg: CGContext) {
        guard !lines.isEmpty else { return }
        draw(first: 0, last: lines.count - 1, at: origin, clipWidth: clipWidth, in: cg)
    }
}

private func pdfFont(_ size: CGFloat, bold: Bool) -> UIFont {
    UIFont.systemFont(ofSize: size, weight: bold ? .bold : .regular)
}

private func pdfColor(_ hex: UInt32) -> UIColor {
    UIColor(red: CGFloat((hex >> 16) & 0xFF) / 255, green: CGFloat((hex >> 8) & 0xFF) / 255, blue: CGFloat(hex & 0xFF) / 255, alpha: 1)
}

/// The designed page's colours (the web's `reportPdfDesign.ts`).
private enum DPalette {
    static let navy = pdfColor(0x0A1A33)
    static let navy2 = pdfColor(0x10264A)
    static let blue = pdfColor(0x2F6BFF)
    static let amber = pdfColor(0xF5A800)
    static let coral = pdfColor(0xF0786A)
    static let violet = pdfColor(0x8B6BF0)
    static let teal = pdfColor(0x17B3A0)
    static let ink = pdfColor(0x14213D)
    static let muted = pdfColor(0x5B6785)
    static let soft = pdfColor(0x8FA8D8)
    static let line = pdfColor(0xDCE4F4)
    static let background = pdfColor(0xF6F8FD)
    static let tableHead = pdfColor(0xEEF2FB)
    static let track = pdfColor(0xE9EFFA)
    static let chips: [UIColor] = [blue, amber, coral, violet, teal]
}

/// The words of the designed page, in the language of the app.
struct PdfDesignLabels {
    let kind: String
    let sourcesWord: String
    let scope: String
    let caveats: String
    let sources: String
    let highlight: String
    let unit: String
    let footer: String
    let brand: String
    let line: String

    static func forLanguage(_ lang: String) -> PdfDesignLabels {
        lang == "vi"
            ? PdfDesignLabels(kind: "BÁO CÁO NGHIÊN CỨU", sourcesWord: "NGUỒN", scope: "PHẠM VI", caveats: "LƯU Ý DỮ LIỆU", sources: "NGUỒN",
                              highlight: "ĐIỂM CHÍNH", unit: "ĐƠN VỊ", footer: "CẬP NHẬT", brand: "TAPPYAI RESEARCH", line: "NGHIÊN CỨU  /  PHÂN TÍCH")
            : PdfDesignLabels(kind: "RESEARCH REPORT", sourcesWord: "SOURCES", scope: "SCOPE", caveats: "DATA NOTE", sources: "SOURCES",
                              highlight: "KEY POINT", unit: "UNIT", footer: "UPDATED", brand: "TAPPYAI RESEARCH", line: "RESEARCH  /  INTELLIGENCE")
    }
}

/// Lays the report out on A4 pages. With no context it only counts the pages; with one it draws them.
private final class PdfPageWriter {
    private let context: UIGraphicsPDFRendererContext?
    private let total: Int
    private let margin: CGFloat
    private let width: CGFloat
    private let bottom: CGFloat
    private let bodyLineH: CGFloat
    private let design: ReportDesign?
    private let labels: PdfDesignLabels
    private let updated: String
    private var y: CGFloat
    private var pageOpen = false
    private(set) var pages = 0

    private let now: Date

    init(context: UIGraphicsPDFRendererContext?, total: Int, design: ReportDesign? = nil, labels: PdfDesignLabels = .forLanguage("vi"),
         updated: String = "", now: Date = Date()) {
        self.context = context
        self.now = now
        self.total = total
        self.design = design
        self.labels = labels
        self.updated = updated
        let m: CGFloat = design == nil ? PdfStyle.margin : 40
        self.margin = m
        self.y = m
        let w = PdfStyle.pageW - 2 * m
        self.width = w
        self.bottom = PdfStyle.pageH - m - PdfStyle.footerH
        self.bodyLineH = PdfTextBlock(text: "Ag", font: pdfFont(design == nil ? PdfStyle.body : 10.5, bold: false), color: .black, width: w,
                                      lineMultiple: design == nil ? PdfStyle.lineMultiple : 1.4).height
    }

    private var designed: Bool { design != nil }

    private func newPage() {
        finishPage()
        pages += 1
        context?.beginPage()
        pageOpen = true
        y = margin
        if designed, let cg = context?.cgContext {
            cg.setFillColor(DPalette.background.cgColor)
            cg.fill(CGRect(x: 0, y: 0, width: PdfStyle.pageW, height: PdfStyle.pageH))
        }
    }

    private func finishPage() {
        guard pageOpen else { return }
        pageOpen = false
        guard context != nil else { return }
        if designed {
            let size: CGFloat = 7.5
            let left = "\(labels.footer) \(updated)  ·  \(labels.brand)".uppercased()
            put(left, font: pdfFont(size, bold: true), color: pdfColor(0x7A86A3), x: margin, y: PdfStyle.pageH - 40, width: width * 0.7, lineMultiple: 1.1)
            put(pageLabelPadded(pages, total), font: pdfFont(size, bold: true), color: pdfColor(0x7A86A3),
                x: PdfStyle.pageW - margin - 80, y: PdfStyle.pageH - 40, width: 80, lineMultiple: 1.1, alignment: .right)
            return
        }
        let label = pageLabel(pages, total)
        let attributes: [NSAttributedString.Key: Any] = [.font: pdfFont(10, bold: false), .foregroundColor: UIColor(white: 0.4, alpha: 1)]
        let size = (label as NSString).size(withAttributes: attributes)
        (label as NSString).draw(at: CGPoint(x: (PdfStyle.pageW - size.width) / 2, y: PdfStyle.pageH - PdfStyle.margin - 4), withAttributes: attributes)
    }

    func finish() { finishPage() }

    private func pageLabelPadded(_ n: Int, _ total: Int) -> String {
        func two(_ v: Int) -> String { v < 10 ? "0\(v)" : "\(v)" }
        return "\(two(n)) / \(two(total))"
    }

    // MARK: Drawing helpers (no-ops in the counting pass)

    /// A block of text at a fixed place; returns its height. Used by the cards, whose boxes have a fixed size.
    @discardableResult
    private func put(_ text: String, font: UIFont, color: UIColor, x: CGFloat, y: CGFloat, width: CGFloat,
                     lineMultiple: CGFloat = 1.2, alignment: NSTextAlignment = .left) -> CGFloat {
        let block = PdfTextBlock(text: text, font: font, color: color, width: width, lineMultiple: lineMultiple, alignment: alignment)
        if let cg = context?.cgContext { block.drawAll(at: CGPoint(x: x, y: y), clipWidth: width, in: cg) }
        return block.height
    }

    private func measure(_ text: String, font: UIFont, width: CGFloat, lineMultiple: CGFloat = 1.2) -> CGFloat {
        PdfTextBlock(text: text, font: font, color: .black, width: width, lineMultiple: lineMultiple).height
    }

    private func round(_ rect: CGRect, _ radius: CGFloat, fill: UIColor?, stroke: UIColor? = nil, lineWidth: CGFloat = 0.9) {
        guard let cg = context?.cgContext else { return }
        let path = UIBezierPath(roundedRect: rect, cornerRadius: radius).cgPath
        if let fill {
            cg.setFillColor(fill.cgColor)
            cg.addPath(path)
            cg.fillPath()
        }
        if let stroke {
            cg.setStrokeColor(stroke.cgColor)
            cg.setLineWidth(lineWidth)
            cg.addPath(path)
            cg.strokePath()
        }
    }

    private func circle(_ cx: CGFloat, _ cy: CGFloat, _ r: CGFloat, fill: UIColor? = nil, stroke: UIColor? = nil, lineWidth: CGFloat = 1) {
        guard let cg = context?.cgContext else { return }
        let rect = CGRect(x: cx - r, y: cy - r, width: 2 * r, height: 2 * r)
        if let fill { cg.setFillColor(fill.cgColor); cg.fillEllipse(in: rect) }
        if let stroke { cg.setStrokeColor(stroke.cgColor); cg.setLineWidth(lineWidth); cg.strokeEllipse(in: rect) }
    }

    /// Starts a new page when `height` more points do not fit.
    private func ensure(_ height: CGFloat) {
        if pages == 0 { newPage() }
        if y + height > bottom && y > margin { newPage() }
    }

    // MARK: Text, tables

    /// A block of text, drawn line by line so it can run over a page break; a heading (`keepNext`) never ends a page alone.
    private func text(_ text: String, font: UIFont, gapAfter: CGFloat, before: CGFloat = 0, keepNext: Bool = false,
                      color: UIColor = .black, lineMultiple: CGFloat = PdfStyle.lineMultiple) {
        if pages == 0 { newPage() }
        let block = PdfTextBlock(text: text, font: font, color: color, width: width, lineMultiple: lineMultiple)
        if before > 0 && y > margin { y += before }
        if keepNext && y > margin && keepHeadingWithNext(y: y, headingH: block.height, nextLineH: bodyLineH, bottom: bottom) { newPage() }
        let lines = block.lines
        var line = 0
        while line < lines.count {
            if y + (lines[line].bottom - lines[line].top) > bottom && y > margin { newPage() }
            var last = line
            while last + 1 < lines.count && y + (lines[last + 1].bottom - lines[line].top) <= bottom { last += 1 }
            if let cg = context?.cgContext {
                block.draw(first: line, last: last, at: CGPoint(x: margin, y: y), clipWidth: width, in: cg)
            }
            y += lines[last].bottom - lines[line].top
            line = last + 1
        }
        y += gapAfter
    }

    /// A table as a grid: equal columns, a filled bold header row, a thin border round every cell, a row never split over a page.
    private func table(_ rows: [[String]]) {
        if pages == 0 { newPage() }
        let cols = rows.map { $0.count }.max() ?? 0
        let pad = designed ? CGFloat(8) : PdfStyle.cellPad
        let bodySize = designed ? CGFloat(9.5) : PdfStyle.body - 1
        let multiple = designed ? CGFloat(1.25) : PdfStyle.lineMultiple
        // so many columns that a cell has no width: the rows flow as text, cells joined by " | "
        if !tableFitsGrid(cols: cols, width: width, pad: pad) {
            for (r, cells) in rows.enumerated() {
                text(cells.joined(separator: " | "), font: pdfFont(bodySize, bold: r == 0), gapAfter: 4,
                     color: designed ? DPalette.ink : .black, lineMultiple: designed ? 1.35 : PdfStyle.lineMultiple)
            }
            y += designed ? 8 : PdfStyle.gapBody
            return
        }
        let colW = (width / CGFloat(cols)).rounded(.down)
        func measure(_ r: Int) -> (blocks: [PdfTextBlock], rowH: CGFloat) {
            let cells = rows[r]
            let font = designed && r == 0 ? pdfFont(7.5, bold: true) : pdfFont(bodySize, bold: r == 0)
            let color: UIColor = designed ? (r == 0 ? DPalette.muted : DPalette.ink) : .black
            let blocks = (0..<cols).map { c -> PdfTextBlock in
                var s = c < cells.count ? cells[c] : ""
                if designed && r == 0 { s = s.uppercased() }
                return PdfTextBlock(text: s, font: font, color: color, width: colW - 2 * pad, lineMultiple: multiple)
            }
            return (blocks, (blocks.map { $0.height }.max() ?? 0) + 2 * pad)
        }
        func draw(_ r: Int, _ m: (blocks: [PdfTextBlock], rowH: CGFloat)) {
            if let cg = context?.cgContext {
                cg.setLineWidth(designed ? 0.5 : 0.7)
                for c in 0..<cols {
                    let x = margin + CGFloat(c) * colW
                    let rect = CGRect(x: x, y: y, width: colW, height: m.rowH)
                    if designed {
                        cg.setFillColor((r == 0 ? DPalette.tableHead : UIColor.white).cgColor)
                        cg.fill(rect)
                        cg.setStrokeColor(DPalette.line.cgColor)
                    } else {
                        if r == 0 {
                            cg.setFillColor(UIColor(red: 0xEE / 255, green: 0xF2 / 255, blue: 0xFA / 255, alpha: 1).cgColor)
                            cg.fill(rect)
                        }
                        cg.setStrokeColor(UIColor(white: 0xBB / 255, alpha: 1).cgColor)
                    }
                    cg.stroke(rect)
                    let cell = m.blocks[c]
                    if !cell.lines.isEmpty {
                        cell.draw(first: 0, last: cell.lines.count - 1, at: CGPoint(x: x + pad, y: y + pad), clipWidth: colW - 2 * pad, in: cg)
                    }
                }
            }
            y += m.rowH
        }
        let header = measure(0)
        for r in rows.indices {
            let m = r == 0 ? header : measure(r)
            // a row taller than a whole page cannot be a grid row (it would run off the bottom over the footer): its cells flow as text
            if !rowFitsPage(rowH: m.rowH, bodyH: bottom - margin) {
                let font = pdfFont(bodySize, bold: r == 0)
                for cell in rows[r] where !pdfIsBlank(cell) {
                    text(cell, font: font, gapAfter: 4, color: designed ? DPalette.ink : .black, lineMultiple: designed ? 1.35 : PdfStyle.lineMultiple)
                }
                continue
            }
            if y + m.rowH > bottom && y > margin {
                newPage()
                // the header row again on the new page (a table that goes over a page keeps its column names), when it fits with this row
                if r > 0, rowFitsPage(rowH: header.rowH, bodyH: bottom - margin),
                   margin + header.rowH + m.rowH <= bottom {
                    draw(0, header)
                }
            }
            draw(r, m)
        }
        y += designed ? 12 : PdfStyle.gapBody
    }

    // MARK: The plain page

    func render(title: String, blocks: [PdfBlock]) {
        if pages == 0 { newPage() }
        if !pdfIsBlank(title) { text(title, font: pdfFont(PdfStyle.title, bold: true), gapAfter: PdfStyle.gapTitle) }
        for b in blocks {
            if let rows = b.rows, !rows.isEmpty {
                table(rows)
            } else if b.level == 1 && b.text.trimmingCharacters(in: .whitespacesAndNewlines).caseInsensitiveCompare(title.trimmingCharacters(in: .whitespacesAndNewlines)) == .orderedSame {
                // the report's own "# " title is the document title already drawn above
                continue
            } else if b.level == 1 {
                text(b.text, font: pdfFont(PdfStyle.h1, bold: true), gapAfter: PdfStyle.gapHead, before: PdfStyle.beforeH1, keepNext: true)
            } else if b.level == 2 {
                text(b.text, font: pdfFont(PdfStyle.h2, bold: true), gapAfter: PdfStyle.gapHead, before: PdfStyle.beforeH2, keepNext: true)
            } else if b.level == 3 {
                text(b.text, font: pdfFont(PdfStyle.h3, bold: true), gapAfter: PdfStyle.gapHead, before: PdfStyle.beforeH3, keepNext: true)
            } else {
                text(b.text, font: pdfFont(PdfStyle.body, bold: false), gapAfter: PdfStyle.gapBody)
            }
        }
    }

    // MARK: The designed page

    func renderDesigned() {
        guard let design else { return }
        if pages == 0 { newPage() }
        hero(design)
        for (i, section) in design.sections.enumerated() {
            if !section.title.isEmpty { sectionHeader(section.index, section.title) }
            for b in section.blocks { designedBlock(b) }
            if i == design.summaryAt {
                kpiRow(design.kpis)
                highlightAndBars(design)
                notes(design)
            }
        }
        sourcesBlock(design.sources)
    }

    private func designedBlock(_ b: PdfBlock) {
        if let rows = b.rows, !rows.isEmpty {
            table(rows)
        } else if b.level == 1 || b.level == 2 {
            text(b.text, font: pdfFont(13, bold: true), gapAfter: 4, before: 10, keepNext: true, color: DPalette.ink, lineMultiple: 1.25)
        } else if b.level == 3 {
            text(b.text, font: pdfFont(10.5, bold: true), gapAfter: 3, before: 8, keepNext: true, color: DPalette.muted, lineMultiple: 1.25)
        } else {
            text(b.text, font: pdfFont(10.5, bold: false), gapAfter: 8, color: DPalette.ink, lineMultiple: 1.4)
        }
    }

    private func titleSize(_ t: String) -> CGFloat {
        t.count <= 55 ? 25 : t.count <= 100 ? 21 : t.count <= 150 ? 18 : 16
    }

    /// The dark band on the first page: the Tappy mark, two pills, the title, the scope line and the tri-colour rule.
    private func hero(_ d: ReportDesign) {
        let pageW = PdfStyle.pageW
        let textW = pageW - 2 * margin - 80
        let title = d.title.isEmpty ? labels.kind.capitalized : d.title
        let titleBlockH = measure(title, font: pdfFont(titleSize(title), bold: true), width: textW, lineMultiple: 1.18)
        let stamp = updated.isEmpty ? "" : String(labels.footer.prefix(1)) + labels.footer.dropFirst().lowercased() + " " + updated
        let sub = [designClip(d.scope, 70), stamp].filter { !$0.isEmpty }.joined(separator: "  ·  ")
        let subH: CGFloat = sub.isEmpty ? 0 : 26
        let bandH = 34 + 44 + 16 + 20 + 16 + titleBlockH + 10 + subH + 3 + 28
        ensure(bandH)
        let top: CGFloat = 0
        if let cg = context?.cgContext {
            cg.saveGState()
            cg.clip(to: CGRect(x: 0, y: top, width: pageW, height: bandH))
            cg.setFillColor(DPalette.navy.cgColor)
            cg.fill(CGRect(x: 0, y: top, width: pageW, height: bandH))
            circle(pageW - 60, top + 40, 112, fill: pdfColor(0x11284D))
            circle(pageW - 90, top + 64, 128, stroke: pdfColor(0x2A4272), lineWidth: 1.1)
            circle(pageW - 130, top + 96, 31, fill: DPalette.blue)
            circle(pageW - 98, top + 66, 8, fill: DPalette.amber)
            circle(pageW - 160, top + 108, 6.5, fill: DPalette.coral)
            cg.restoreGState()
        }
        var cy: CGFloat = 34
        // the mark: a blue tile with a T, as the web draws it when it has no logo picture
        if let logo = UIImage(named: "TappyAILogo") {
            // the logo is a square picture on a white tile, so its corners read as rounded on the dark band (web `logoNode`)
            round(CGRect(x: margin, y: cy, width: 44, height: 44), 11, fill: .white)
            if context != nil { logo.draw(in: CGRect(x: margin + 3, y: cy + 3, width: 38, height: 38)) }
        } else {
            round(CGRect(x: margin, y: cy, width: 44, height: 44), 11, fill: DPalette.blue)
            put("T", font: pdfFont(22, bold: true), color: .white, x: margin, y: cy + 8, width: 44, lineMultiple: 1.0, alignment: .center)
        }
        let month = DateFormatter()
        month.dateFormat = "yyyy.MM"
        put("RESEARCH NOTE   \(month.string(from: now))", font: pdfFont(8, bold: true), color: pdfColor(0xB5C6E8),
            x: pageW - margin - 190, y: 40, width: 190, lineMultiple: 1.0, alignment: .right)
        put("TAPPYAI", font: pdfFont(15, bold: true), color: .white, x: margin + 56, y: cy + 5, width: 200, lineMultiple: 1.0)
        put(labels.line, font: pdfFont(7, bold: true), color: DPalette.soft, x: margin + 56, y: cy + 27, width: 260, lineMultiple: 1.0)
        cy += 44 + 16
        var px = margin
        px += pill(labels.kind, x: px, y: cy, fill: pdfColor(0x14284F), stroke: nil, color: pdfColor(0xCFE0FF)) + 8
        let count = d.sources.flatMap { $0.text.components(separatedBy: "\n") }.filter { !pdfIsBlank($0) }.count
        if count > 0 { _ = pill("\(count) \(labels.sourcesWord)", x: px, y: cy, fill: nil, stroke: DPalette.amber, color: DPalette.amber) }
        cy += 20 + 16
        put(title, font: pdfFont(titleSize(title), bold: true), color: .white, x: margin, y: cy, width: textW, lineMultiple: 1.18)
        cy += titleBlockH + 10
        if !sub.isEmpty {
            put(sub, font: pdfFont(9.5, bold: false), color: pdfColor(0xC3D2EE), x: margin, y: cy, width: textW, lineMultiple: 1.2)
            cy += 26
        }
        if let cg = context?.cgContext {
            cg.setFillColor(DPalette.amber.cgColor); cg.fill(CGRect(x: margin, y: cy, width: 70, height: 3))
            cg.setFillColor(DPalette.coral.cgColor); cg.fill(CGRect(x: margin + 70, y: cy, width: 26, height: 3))
            cg.setFillColor(DPalette.blue.cgColor); cg.fill(CGRect(x: margin + 96, y: cy, width: 56, height: 3))
        }
        y = bandH + 18
    }

    /// A rounded pill with centred text; returns its width.
    private func pill(_ text: String, x: CGFloat, y: CGFloat, fill: UIColor?, stroke: UIColor?, color: UIColor) -> CGFloat {
        let font = pdfFont(7.5, bold: true)
        let w = ((text as NSString).size(withAttributes: [.font: font]).width + 24).rounded()
        round(CGRect(x: x, y: y, width: w, height: 20), 10, fill: fill, stroke: stroke)
        put(text, font: font, color: color, x: x, y: y + 5.5, width: w, lineMultiple: 1.0, alignment: .center)
        return w
    }

    /// A numbered, coloured chip and the section's title beside it; never left alone at the foot of a page.
    private func sectionHeader(_ index: Int, _ title: String) {
        let shown = title.count < 46 ? title.uppercased() : title
        let font = pdfFont(title.count < 46 ? 11.5 : 12, bold: true)
        let h = max(20, measure(shown, font: font, width: width - 40, lineMultiple: 1.2) + 4)
        ensure(h + 8 + 3 * bodyLineH)
        if y > margin { y += 8 }
        let color = DPalette.chips[(index - 1) % DPalette.chips.count]
        round(CGRect(x: margin, y: y, width: 30, height: 20), 10, fill: color)
        put(index < 10 ? "0\(index)" : "\(index)", font: pdfFont(8.5, bold: true), color: .white, x: margin, y: y + 5, width: 30, lineMultiple: 1.0, alignment: .center)
        put(shown, font: font, color: DPalette.ink, x: margin + 40, y: y + 2, width: width - 40, lineMultiple: 1.2)
        y += h + 8
    }

    private func kpiRow(_ kpis: [DesignKpi]) {
        guard kpis.count >= 2 else { return }
        let gap: CGFloat = 12
        let h: CGFloat = 94
        ensure(h + 16)
        let n = CGFloat(kpis.count)
        let w = (width - gap * (n - 1)) / n
        let accents = [DPalette.blue, DPalette.amber, DPalette.coral]
        for (i, k) in kpis.enumerated() {
            let x = margin + CGFloat(i) * (w + gap)
            let accent = accents[i % 3]
            round(CGRect(x: x, y: y, width: w, height: h), 12, fill: .white, stroke: DPalette.line)
            round(CGRect(x: x + 14, y: y + 12, width: 30, height: 3.4), 1.7, fill: accent)
            let size: CGFloat = k.value.count > 9 ? 17 : k.value.count > 6 ? 21 : 25
            var ty = y + 22
            ty += put(k.value, font: pdfFont(size, bold: true), color: DPalette.ink, x: x + 14, y: ty, width: w - 24, lineMultiple: 1.1) + 1
            ty += put(k.unit.isEmpty ? " " : k.unit, font: pdfFont(7.5, bold: true), color: accent, x: x + 14, y: ty, width: w - 24, lineMultiple: 1.1) + 3
            ty += put(designClip(k.label, 30), font: pdfFont(8, bold: false), color: DPalette.muted, x: x + 14, y: ty, width: w - 24, lineMultiple: 1.15)
            if !k.note.isEmpty {
                put(designClip(k.note, 31), font: pdfFont(8, bold: false), color: pdfColor(0x8A94AD), x: x + 14, y: ty, width: w - 24, lineMultiple: 1.15)
            }
        }
        y += h + 16
    }

    private func highlightAndBars(_ d: ReportDesign) {
        if d.highlight.isEmpty && d.bars == nil { return }
        guard let bars = d.bars else {
            let inner = width - 36
            let textH = measure(d.highlight, font: pdfFont(13.5, bold: true), width: inner, lineMultiple: 1.25)
            let h = 16 + 14 + textH + 16
            ensure(h + 16)
            round(CGRect(x: margin, y: y, width: width, height: h), 10, fill: DPalette.navy2)
            put(labels.highlight, font: pdfFont(7.5, bold: true), color: DPalette.soft, x: margin + 18, y: y + 16, width: inner, lineMultiple: 1.0)
            put(d.highlight, font: pdfFont(13.5, bold: true), color: .white, x: margin + 18, y: y + 30, width: inner, lineMultiple: 1.25)
            y += h + 16
            return
        }
        let rows = bars.rows
        let h = CGFloat(46 + rows.count * 27 + 12)
        ensure(h + 16)
        let wl = (width * 0.4).rounded()
        let wr = width - wl - 12
        round(CGRect(x: margin, y: y, width: wl, height: h), 14, fill: DPalette.navy2)
        put(labels.highlight, font: pdfFont(7.5, bold: true), color: DPalette.soft, x: margin + 16, y: y + 18, width: wl - 32, lineMultiple: 1.0)
        let text = d.highlight.isEmpty ? "" : designClip(d.highlight, 130)
        put(text, font: pdfFont(text.count > 90 ? 12 : 14, bold: true), color: .white, x: margin + 16, y: y + 34, width: wl - 32, lineMultiple: 1.25)
        let rx = margin + wl + 12
        round(CGRect(x: rx, y: y, width: wr, height: h), 14, fill: .white, stroke: DPalette.line)
        put(bars.title.uppercased(), font: pdfFont(7.5, bold: true), color: DPalette.muted, x: rx + 16, y: y + 16, width: wr - 120, lineMultiple: 1.0)
        if !bars.unit.isEmpty {
            put("\(labels.unit): \(bars.unit)", font: pdfFont(7, bold: true), color: pdfColor(0x8A94AD), x: rx + wr - 16 - 90, y: y + 16, width: 90, lineMultiple: 1.0, alignment: .right)
        }
        let maxValue = max(rows.map(\.value).max() ?? 1, 1)
        let trackW = max(wr - 200, 20)
        for (i, r) in rows.enumerated() {
            let ry = y + 38 + CGFloat(i) * 27
            put(designClip(r.label, 18), font: pdfFont(9, bold: i == 0), color: DPalette.ink, x: rx + 16, y: ry + 5, width: 96, lineMultiple: 1.0)
            let tx = rx + 16 + 96 + 8
            round(CGRect(x: tx, y: ry + 9, width: trackW, height: 8), 4, fill: DPalette.track)
            round(CGRect(x: tx, y: ry + 9, width: max(8, CGFloat(r.value / maxValue) * trackW), height: 8), 4, fill: DPalette.chips[i % 3])
            put(r.text, font: pdfFont(9, bold: true), color: DPalette.ink, x: tx + trackW + 8, y: ry + 5, width: 56, lineMultiple: 1.0, alignment: .right)
        }
        y += h + 16
    }

    private func notes(_ d: ReportDesign) {
        struct Note { let fill: UIColor; let label: String; let color: UIColor; let body: String; let bodyColor: UIColor; let size: CGFloat }
        var parts: [Note] = []
        if !d.scope.isEmpty {
            parts.append(Note(fill: pdfColor(0xEEEBFF), label: labels.scope, color: DPalette.violet, body: designClip(d.scope, 170), bodyColor: DPalette.ink, size: 8.5))
        }
        if !d.caveats.isEmpty {
            parts.append(Note(fill: pdfColor(0xFFF3D6), label: labels.caveats, color: pdfColor(0xA15C00),
                              body: d.caveats.map { "• " + $0 }.joined(separator: "\n"), bodyColor: pdfColor(0x5B4A1A), size: 8))
        }
        if parts.isEmpty { return }
        let gap: CGFloat = 12
        let cellW = parts.count == 2 ? (width - gap) / 2 : width
        let heights = parts.map { 10 + 12 + measure($0.body, font: pdfFont($0.size, bold: false), width: cellW - 24, lineMultiple: 1.3) + 10 }
        let h = heights.max() ?? 0
        ensure(h + 16)
        for (i, p) in parts.enumerated() {
            let x = margin + CGFloat(i) * (cellW + gap)
            round(CGRect(x: x, y: y, width: cellW, height: h), 8, fill: p.fill)
            put(p.label, font: pdfFont(7.5, bold: true), color: p.color, x: x + 12, y: y + 10, width: cellW - 24, lineMultiple: 1.0)
            put(p.body, font: pdfFont(p.size, bold: false), color: p.bodyColor, x: x + 12, y: y + 24, width: cellW - 24, lineMultiple: 1.3)
        }
        y += h + 16
    }

    private func sourcesBlock(_ sources: [PdfBlock]) {
        let lines = sources.flatMap { $0.text.components(separatedBy: "\n") }.filter { !pdfIsBlank($0) }
        if lines.isEmpty { return }
        text(labels.sources, font: pdfFont(7.5, bold: true), gapAfter: 6, before: 10, keepNext: true, color: DPalette.muted, lineMultiple: 1.1)
        for line in lines {
            text(designClip(line, 220), font: pdfFont(7.5, bold: false), gapAfter: 2, color: DPalette.muted, lineMultiple: 1.2)
        }
    }
}

private func pdfIsBlank(_ s: String) -> Bool { s.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty }

/// How many A4 pages the report takes (the first pass: the footer of each page says "n / N").
func pdfPageCount(title: String, blocks: [PdfBlock]) -> Int {
    let counter = PdfPageWriter(context: nil, total: 0)
    counter.render(title: title, blocks: blocks)
    return counter.pages
}

/// The report as an A4 PDF: the title, then each block, pages as needed, "n / N" at the foot. Built in memory; the caller saves it.
func writeReportPdf(title: String, blocks: [PdfBlock]) -> Data {
    let total = pdfPageCount(title: title, blocks: blocks)
    let format = UIGraphicsPDFRendererFormat()
    format.documentInfo = [kCGPDFContextTitle as String: title, kCGPDFContextCreator as String: "TappyAI"]
    let renderer = UIGraphicsPDFRenderer(bounds: CGRect(x: 0, y: 0, width: PdfStyle.pageW, height: PdfStyle.pageH), format: format)
    return renderer.pdfData { ctx in
        let writer = PdfPageWriter(context: ctx, total: total)
        writer.render(title: title, blocks: blocks)
        writer.finish()
    }
}

/// How many A4 pages the designed report takes.
func designedPdfPageCount(_ design: ReportDesign, lang: String, updated: String) -> Int {
    let counter = PdfPageWriter(context: nil, total: 0, design: design, labels: .forLanguage(lang), updated: updated)
    counter.renderDesigned()
    return counter.pages
}

/// The report as the designed A4 page (the web's look). A report with no "##" part has nothing to design: the plain page keeps it.
func writeDesignedReportPdf(title: String, blocks: [PdfBlock], lang: String, now: Date = Date()) -> Data {
    guard let design = reportDesign(blocks) else { return writeReportPdf(title: title, blocks: blocks) }
    let df = DateFormatter()
    df.locale = Locale(identifier: lang == "vi" ? "vi_VN" : "en_US")
    df.dateFormat = "dd/MM/yyyy"
    let updated = df.string(from: now)
    let labels = PdfDesignLabels.forLanguage(lang)
    let total = designedPdfPageCount(design, lang: lang, updated: updated)
    let format = UIGraphicsPDFRendererFormat()
    format.documentInfo = [kCGPDFContextTitle as String: design.title.isEmpty ? title : design.title, kCGPDFContextCreator as String: "TappyAI"]
    let renderer = UIGraphicsPDFRenderer(bounds: CGRect(x: 0, y: 0, width: PdfStyle.pageW, height: PdfStyle.pageH), format: format)
    return renderer.pdfData { ctx in
        let writer = PdfPageWriter(context: ctx, total: total, design: design, labels: labels, updated: updated, now: now)
        writer.renderDesigned()
        writer.finish()
    }
}
