import Foundation

// Unified Response Renderer, step 2: the composer. A PURE function from what an answer arrived with (its text, the presentation frame, what the
// other channels hold) to an `AnswerModel`: the text cut into ranges, every extra placed by an anchor that is certain or by a fixed position, the
// ledger that says where each range went, and the diagnostics. It draws nothing and nothing calls it yet (step 3 wires it behind a flag that is OFF).
// Rules (owner decisions, 04/12):
//  - the text is always drawn in full (a `base` run of ranges) unless a proof allows otherwise; `replacement` is OFF and never created;
//  - an extra is put under the text it belongs to only when the match is exact (a heading or a bold list lead named like it); else a fixed spot;
//  - nothing is hidden for «meaning the same»: only for an exact repeat (the same name and every one of its words already on a place card, every
//    cell of a comparison already in a table of the text), and each hiding leaves a diagnostic;
//  - a block of a kind the app does not know shows a neutral card of its safe words, or nothing; its raw payload stays in the drop.

/// Everything one answer arrived with. Each field is what the screen already has, so the composer needs no network and no view.
struct AnswerInput: Equatable, Sendable {
    /// The answer's text as the chat draws it (markers already taken out).
    var text: String
    var frame: PresentationFrame? = nil
    /// What `PresentationFrames.decode` left out (step 1).
    var drops: [PresentationDrop] = []
    var attachments: [AttachmentRef] = []
    var places: [PlaceDigest] = []
    /// The reply is a finished report: its text is on the report page and the chat shows the summary card.
    var reportRelocated = false
}

enum AnswerComposer {

    // MARK: Entry point

    static func compose(_ input: AnswerInput) -> AnswerModel {
        let ranges = sourceRanges(of: input.text)
        var diagnostics: [AnswerDiagnostic] = []
        var sequence = 0
        func nextId() -> String { sequence += 1; return "n\(sequence)" }

        var header: [(AnswerNode, Int)] = []
        var lead: [(AnswerNode, Int)] = []
        var tail: [(AnswerNode, Int)] = []
        var footer: [(AnswerNode, Int)] = []
        var anchored: [Int: [AnswerNode]] = [:]

        func place(_ node: AnswerNode) {
            switch node.anchor {
            case .fixed(let zone, let order):
                switch zone {
                case .header: header.append((node, order))
                case .lead: lead.append((node, order))
                case .tail: tail.append((node, order))
                case .footer: footer.append((node, order))
                }
            case .afterSection, .afterRange:
                // the gap is decided by the caller of `place` through `anchored`
                break
            }
        }

        // The report: its text is on the report page; relocate only when the proof says the page holds every unit.
        var relocation: (nodeId: String, proof: CoverageProof)?
        if input.reportRelocated, !ranges.isEmpty {
            let proof = CoverageChecker.evaluate(ranges: ranges, visibleText: input.text)
            if proof.passed {
                relocation = (nextId(), proof)
            } else {
                diagnostics.append(.init(code: "reportRelocationUnproven", nodeId: nil, detail: "coverage"))
            }
        }
        if let relocation {
            let summary = input.attachments.first { $0.kind == .reportSummary } ?? AttachmentRef(kind: .reportSummary, id: "report")
            place(AnswerNode(id: relocation.nodeId, origin: .range(ranges.map(\.id)),
                             role: .relocated(of: ranges.map(\.id), page: "report", proof: relocation.proof),
                             anchor: .fixed(.header, order: 1), content: .attachment(summary)))
        }

        // The presentation blocks
        let tables: [[[String]]] = ranges.compactMap { if case .table(let rows) = $0.block { return rows } else { return nil } }
        var profileNames = Set<String>()
        if let frame = input.frame {
            for block in frame.blocks {
                switch block {
                case .profiles(let id, let title, let items):
                    var kept: [PresentationBlock.ProfileItem] = []
                    for item in items {
                        if AnswerDuplicates.profileItem(item, repeatsOneOf: input.places) != nil {
                            diagnostics.append(.init(code: "hiddenByRule", nodeId: id, detail: "profileItemRepeatsPlace"))
                        } else {
                            kept.append(item)
                        }
                    }
                    guard !kept.isEmpty else { continue }
                    for item in kept { profileNames.insert(SubjectImages.key(item.name)) }
                    // One node per item under its own section, only when EVERY item has an exact anchor and the block has no title of its own
                    // (a title would have nowhere to go); else one node under the text.
                    let gaps = kept.map { gap(forName: $0.name, in: ranges) }
                    if title == nil, gaps.allSatisfy({ $0 != nil }) {
                        for (index, item) in kept.enumerated() {
                            let found = gaps[index]!
                            let node = AnswerNode(id: kept.count == 1 ? id : "\(id)#\(index)", origin: .server(channel: "presentation", blockId: id),
                                                  role: .supplement, anchor: found.anchor,
                                                  content: .presentation(.profiles(id: kept.count == 1 ? id : "\(id)#\(index)", title: nil, items: [item])))
                            anchored[found.gap, default: []].append(node)
                        }
                    } else {
                        place(AnswerNode(id: id, origin: .server(channel: "presentation", blockId: id), role: .supplement, anchor: .fixed(.tail, order: 0),
                                         content: .presentation(.profiles(id: id, title: title, items: kept))))
                    }
                case .compare(let id, _, let columns, let rows, _):
                    var node = AnswerNode(id: id, origin: .server(channel: "presentation", blockId: id), role: .supplement,
                                          anchor: .fixed(.tail, order: 1), content: .presentation(block))
                    if AnswerDuplicates.compare(columns: columns, rows: rows, coveredBy: tables) {
                        node.dedupe = .hidden(rule: "compareRepeatsTable")
                        diagnostics.append(.init(code: "hiddenByRule", nodeId: id, detail: "compareRepeatsTable"))
                    }
                    place(node)
                case .gallery(let id, _, _):
                    place(AnswerNode(id: id, origin: .server(channel: "presentation", blockId: id), role: .supplement,
                                     anchor: .fixed(.lead, order: 1), content: .presentation(block)))
                case .booking(let id, _, _, _, _, _):
                    place(AnswerNode(id: id, origin: .server(channel: "presentation", blockId: id), role: .supplement,
                                     anchor: .fixed(.tail, order: 7), content: .presentation(block)))
                case .ask(let id, _):
                    place(AnswerNode(id: id, origin: .server(channel: "presentation", blockId: id), role: .supplement,
                                     anchor: .fixed(.tail, order: 8), content: .presentation(block)))
                }
            }
        }

        // The other channels
        for ref in input.attachments where !(ref.kind == .reportSummary && relocation != nil) {
            var node = AnswerNode(id: nextId(), origin: .server(channel: ref.kind.rawValue, blockId: ref.id), role: .supplement,
                                  anchor: fixedAnchor(for: ref.kind), content: .attachment(ref))
            if (ref.kind == .pictures || ref.kind == .chart), let title = ref.anchorTitle, let at = gap(forTitle: title, in: ranges) {
                node = AnswerNode(id: node.id, origin: node.origin, role: .supplement, anchor: at.anchor, content: node.content)
                anchored[at.gap, default: []].append(node)
                continue
            }
            // a subject card the model's profile cards already show (every name of it) is not drawn twice
            if ref.kind == .media, !ref.entityNames.isEmpty, ref.entityNames.allSatisfy({ profileNames.contains(SubjectImages.key($0)) }) {
                node.dedupe = .hidden(rule: "subjectCardRepeatsProfiles")
                diagnostics.append(.init(code: "hiddenByRule", nodeId: node.id, detail: "subjectCardRepeatsProfiles"))
            }
            place(node)
        }

        // Blocks the app does not know: a neutral card of the safe words, or nothing (never an empty card); the raw payload stays in the drop.
        for drop in input.drops {
            guard neutralReasons(drop.reason) else { continue }
            if let card = NeutralCardFields.extract(raw: drop.raw) {
                place(AnswerNode(id: nextId(), origin: .server(channel: "presentation", blockId: drop.blockId), role: .supplement,
                                 anchor: .fixed(.tail, order: 9), content: .neutral(card)))
                diagnostics.append(.init(code: "unknownBlockKept", nodeId: nil, detail: "\(drop.loggableType):\(drop.reason.code)"))
            } else {
                diagnostics.append(.init(code: "unknownBlockNoSafeText", nodeId: nil, detail: "\(drop.loggableType):\(drop.reason.code)"))
            }
        }

        // The order: header, then the text with the anchored extras under their sections and the lead extras under the opening, then the tail and
        // the footer, each by its fixed order.
        let leadGap = ranges.firstIndex { if case .heading = $0.block { return true } else { return false } } ?? ranges.count
        func inOrder(_ items: [(AnswerNode, Int)]) -> [AnswerNode] { items.sorted { $0.1 < $1.1 }.map { $0.0 } }
        var nodes: [AnswerNode] = inOrder(header)
        var ledger = RangeLedger()
        var run: [String] = []
        func flush() {
            guard !run.isEmpty else { return }
            let node = AnswerNode(id: nextId(), origin: .range(run), role: .base, anchor: .fixed(.header, order: 99), content: .prose(run))
            for id in run { ledger.entries[id] = .rendered(nodeId: node.id) }
            nodes.append(node)
            run = []
        }
        for i in 0...ranges.count {
            var insertion: [AnswerNode] = []
            if i == leadGap { insertion += inOrder(lead) }
            insertion += anchored[i] ?? []
            if !insertion.isEmpty { flush(); nodes += insertion }
            if i < ranges.count {
                if let relocation { ledger.entries[ranges[i].id] = .relocated(nodeId: relocation.nodeId, page: "report") } else { run.append(ranges[i].id) }
            }
        }
        flush()
        nodes += inOrder(tail)
        nodes += inOrder(footer)
        return AnswerModel(ranges: ranges, nodes: nodes, ledger: ledger, diagnostics: diagnostics)
    }

    // MARK: Ranges

    /// The answer's text as ranges, read the way the chat reads it (`AnswerDocument.repaired`, then the markdown parser).
    static func sourceRanges(of markdown: String) -> [SourceRange] {
        MarkdownBlocks.parse(AnswerDocument.repaired(markdown)).enumerated().map { index, block in
            let text = plainText(of: block)
            return SourceRange(id: "r\(index)-\(hash8(text))", index: index, kind: kind(of: block), block: block, text: text)
        }
    }

    static func kind(of block: MarkdownBlock) -> SourceRange.Kind {
        switch block {
        case .heading: return .heading
        case .paragraph: return .paragraph
        case .bullet: return .bullet
        case .numbered: return .numbered
        case .quote: return .quote
        case .code: return .code
        case .table: return .table
        case .rule: return .rule
        }
    }

    static func plainText(of block: MarkdownBlock) -> String {
        switch block {
        case .heading(_, let text), .bullet(_, let text), .numbered(_, _, let text): return text
        case .paragraph(let text), .quote(let text): return text
        case .code(let lines): return lines.joined(separator: "\n")
        case .table(let rows): return rows.map { $0.joined(separator: " | ") }.joined(separator: "\n")
        case .rule: return ""
        }
    }

    /// FNV-1a over the text's bytes, low 32 bits as 8 hex digits: the same words give the same id.
    static func hash8(_ text: String) -> String {
        var h: UInt64 = 0xcbf29ce484222325
        for byte in text.utf8 { h = (h ^ UInt64(byte)) &* 0x100000001b3 }
        return String(format: "%08x", UInt32(truncatingIfNeeded: h))
    }

    // MARK: Anchors

    struct Gap { let gap: Int; let anchor: AnswerAnchor }

    /// Where a subject named `name` goes under the text: after the section a heading names it opens, or after the list a bold lead names it
    /// starts. Exact only (the same words, or the name as a whole phrase inside the heading); nil when no block names it.
    static func gap(forName name: String, in ranges: [SourceRange]) -> Gap? {
        let wanted = answerTitleKey(name)
        guard !wanted.isEmpty else { return nil }
        for range in ranges {
            guard let title = ArticleLayout.title(of: range.block) else { continue }
            let key = answerTitleKey(title)
            if key == wanted || " \(key) ".contains(" \(wanted) ") { return gap(after: range, in: ranges) }
        }
        return nil
    }

    /// The same for a picture or a chart that names its section by title (the existing picture rule: the first block titled like it).
    static func gap(forTitle title: String, in ranges: [SourceRange]) -> Gap? {
        let wanted = answerTitleKey(title)
        guard !wanted.isEmpty else { return nil }
        for range in ranges {
            guard let t = ArticleLayout.title(of: range.block), answerTitleKey(t) == wanted else { continue }
            return Gap(gap: range.index + 1, anchor: .afterRange(range.id))
        }
        return nil
    }

    private static func gap(after range: SourceRange, in ranges: [SourceRange]) -> Gap {
        switch range.block {
        case .heading(let level, _):
            var end = ranges.count
            for later in ranges where later.index > range.index {
                if case .heading(let l, _) = later.block, l <= level { end = later.index; break }
            }
            return Gap(gap: end, anchor: .afterSection(range.id))
        default:
            var end = range.index + 1
            while end < ranges.count {
                switch ranges[end].block {
                case .bullet, .numbered: end += 1
                default: return Gap(gap: end, anchor: .afterRange(range.id))
                }
            }
            return Gap(gap: end, anchor: .afterRange(range.id))
        }
    }

    /// The fixed position of a channel's node.
    static func fixedAnchor(for kind: AnswerAttachment) -> AnswerAnchor {
        switch kind {
        case .researchCard: return .fixed(.header, order: 0)
        case .reportSummary: return .fixed(.header, order: 1)
        case .safety: return .fixed(.lead, order: 0)
        case .plan: return .fixed(.tail, order: 2)
        case .places: return .fixed(.tail, order: 3)
        case .media: return .fixed(.tail, order: 4)
        case .pictures, .chart: return .fixed(.tail, order: 5)
        case .shopping: return .fixed(.tail, order: 6)
        case .partnerLinks: return .fixed(.footer, order: 0)
        case .sources: return .fixed(.footer, order: 1)
        case .proNote: return .fixed(.footer, order: 2)
        }
    }

    /// A block that was refused for one of these reasons may still have words worth showing; the others (no link, wrong version, a frame with no
    /// blocks) are never turned into a card.
    private static func neutralReasons(_ reason: PresentationDropReason) -> Bool {
        reason.canBecomeNeutralCard
    }
}

// MARK: - Exact repeats

/// The only two situations where something that is drawn is hidden because another thing already says it. Both are exact (word for word, after
/// accents and case), never a guess that two texts mean the same.
enum AnswerDuplicates {

    /// The place card a subject card repeats: the same name, and the subtitle and every point's text already inside that card's words. Nil when
    /// the card adds anything.
    static func profileItem(_ item: PresentationBlock.ProfileItem, repeatsOneOf places: [PlaceDigest]) -> PlaceDigest? {
        let name = SubjectImages.key(item.name)
        for place in places where SubjectImages.key(place.name) == name {
            let words = SubjectImages.key(place.text)
            var all = item.points.map(\.text)
            if let subtitle = item.subtitle { all.append(subtitle) }
            if all.allSatisfy({ words.contains(SubjectImages.key($0)) }) { return place }
        }
        return nil
    }

    /// Whether every word of a comparison (its columns, row labels and cells) is a whole cell of one table of the text.
    static func compare(columns: [String], rows: [PresentationBlock.CompareRow], coveredBy tables: [[[String]]]) -> Bool {
        let cells = Set(tables.flatMap { $0.flatMap { $0 } }.map(answerTitleKey).filter { !$0.isEmpty })
        guard !cells.isEmpty else { return false }
        let wanted = (columns + rows.flatMap { [$0.label] + $0.cells }).map(answerTitleKey).filter { !$0.isEmpty }
        return !wanted.isEmpty && wanted.allSatisfy { cells.contains($0) }
    }
}

// MARK: - Neutral card

/// The safe words of a block the app does not know: a title and plain lines. Field names, ids, links and markers never reach the screen.
enum NeutralCardFields {
    static let maxLines = 12
    private static let maxText = 300
    private static let titleKeys = ["title", "name", "caption", "label"]
    /// An ALLOWLIST: only a string under one of these field names is ever shown, and the reader only walks into the containers named here. Any
    /// other field (ids, references, addresses, provider names, booking data, tokens, anything new the server adds) is never read, so a block can
    /// not put a word on screen by choosing a field name we did not list.
    private static let textKeys: Set<String> = ["title", "name", "caption", "label", "text", "lead", "subtitle", "description", "summary", "detail",
                                                "details", "note", "value", "content"]
    private static let containerKeys: Set<String> = ["items", "points", "rows", "cells", "lines", "entries", "facts", "values"]

    static func extract(raw: String?) -> NeutralCard? {
        guard let raw, let data = raw.data(using: .utf8),
              let object = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any] else { return nil }
        var title: String?
        for key in titleKeys {
            if let value = safe(object[key]) { title = value; break }
        }
        var lines: [String] = []
        collect(object, depth: 0, into: &lines)
        lines = lines.filter { $0 != title }
        var seen = Set<String>()
        lines = lines.filter { seen.insert($0).inserted }
        if lines.count > maxLines { lines = Array(lines.prefix(maxLines)) }
        guard title != nil || !lines.isEmpty else { return nil }
        return NeutralCard(title: title, lines: lines)
    }

    private static func collect(_ value: Any, depth: Int, into lines: inout [String]) {
        guard depth <= 4 else { return }   // rows -> row -> cells -> cell
        if let object = value as? [String: Any] {
            for key in object.keys.sorted() {
                let name = key.lowercased()
                if textKeys.contains(name), let text = object[key] as? String {
                    if let line = safe(text) { lines.append(line) }
                } else if containerKeys.contains(name) {
                    collect(object[key] as Any, depth: depth + 1, into: &lines)
                }
            }
        } else if let array = value as? [Any] {
            for entry in array.prefix(20) {
                if let text = entry as? String {
                    if let line = safe(text) { lines.append(line) }
                } else {
                    collect(entry, depth: depth + 1, into: &lines)
                }
            }
        }
    }

    /// One line of the server's words that is safe to show: bounded, a single line, no protocol marker, no address.
    private static func safe(_ value: Any?) -> String? {
        guard let text = PresentationFrames.text(value, maxText), !text.isEmpty else { return nil }
        let lower = text.lowercased()
        if lower.contains("http://") || lower.contains("https://") || lower.contains("www.") { return nil }
        return text
    }
}
