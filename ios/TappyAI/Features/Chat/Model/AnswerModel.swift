import Foundation

// Unified Response Renderer, step 2 (proposal V3, owner-approved 04/12/2026): the PURE model of an answer. Nothing here draws and nothing is wired
// into the chat yet (step 3 does that, behind an iOS flag that is OFF by default). The answer's text is cut into SOURCE RANGES; everything the
// server or the app adds is a NODE with an anchor; a LEDGER says where each range ended up, so no word of the original can be lost or drawn twice
// without a test failing. `replacement` exists in the model but the composer never creates one (owner decision 04/12: OFF).

/// One block of the answer's own text, as the markdown parser reads it. The id is stable for the same text at the same place.
struct SourceRange: Equatable, Sendable {
    enum Kind: String, Sendable { case heading, paragraph, bullet, numbered, quote, code, table, rule }

    let id: String
    let index: Int
    let kind: Kind
    let block: MarkdownBlock
    /// The block's words without the markdown markers; a table is one row per line, cells joined by " | ". What a proof compares against.
    let text: String
}

/// Where a node sits when it has no anchor in the text: a zone and an order inside it.
enum AnswerZone: Int, Comparable, Sendable {
    /// Above the text: the research card, the report summary.
    case header = 0
    /// Right under the opening paragraph (up to the first heading): the emergency card, the gallery.
    case lead = 1
    /// Under the whole text, in a fixed order: entity cards, comparison, plan, places, media, pictures, shopping, booking, questions.
    case tail = 3
    /// The last things: partner links, the sources line, the plan note.
    case footer = 4

    static func < (a: AnswerZone, b: AnswerZone) -> Bool { a.rawValue < b.rawValue }
}

/// Where a node goes. An anchor is only used when it is certain (the name matches a heading or a bold list lead exactly); else `fixed`.
enum AnswerAnchor: Equatable, Sendable {
    /// Right after the whole section a heading opens (up to the next heading of the same or a higher level).
    case afterSection(String)
    /// Right after a block; for a list item, after the whole run of list items it belongs to.
    case afterRange(String)
    case fixed(AnswerZone, order: Int)
}

/// What a channel brings that the caller already holds (the drawing of each stays with its own view).
enum AnswerAttachment: String, Equatable, Sendable {
    case researchCard, reportSummary, safety, plan, places, media, pictures, chart, shopping, partnerLinks, sources, proNote
}

struct AttachmentRef: Equatable, Sendable {
    let kind: AnswerAttachment
    let id: String
    /// A picture or a chart names the section it belongs to (`tappy.doc_media.v1` title, a chart's section).
    var anchorTitle: String? = nil
    /// For a `[TAPPY_MEDIA]` subject card: the entity names it shows (it steps aside only for a `profiles` block that has all of them).
    var entityNames: [String] = []
}

/// The words of a place card, so a subject card that only repeats it can be told from one that adds something.
struct PlaceDigest: Equatable, Sendable {
    let name: String
    /// The card's visible words (address, hours, price, category, reason) joined.
    let text: String
}

/// What a block of a kind the app does not know shows when it carries safe words: a title and plain lines. No field names, no JSON.
struct NeutralCard: Equatable, Sendable {
    let title: String?
    let lines: [String]
}

enum AnswerNodeContent: Equatable, Sendable {
    /// A run of the answer's own text (range ids, contiguous, in order).
    case prose([String])
    /// compare / profiles (one item or all) / gallery / ask / booking, as `PresentationFrames` read them.
    case presentation(PresentationBlock)
    case attachment(AttachmentRef)
    case neutral(NeutralCard)
}

enum AnswerNodeOrigin: Equatable, Sendable {
    case range([String])
    case server(channel: String, blockId: String?)
}

enum AnswerNodeRole: Equatable, Sendable {
    /// The answer's own text, drawn as it is.
    case base
    /// Added beside the text; the text stays.
    case supplement
    /// Takes the place of ranges. OFF: the composer never creates one; kept so the model is complete.
    case replacement(of: [String], proof: CoverageProof)
    /// The ranges are shown on another page that holds them all (the report page).
    case relocated(of: [String], page: String, proof: CoverageProof)
}

enum AnswerNodeDedupe: Equatable, Sendable {
    case none
    /// Not drawn because the rule proved it only repeats something that is drawn. Always paired with a diagnostic.
    case hidden(rule: String)
}

struct AnswerNode: Equatable, Sendable {
    let id: String
    let origin: AnswerNodeOrigin
    let role: AnswerNodeRole
    let anchor: AnswerAnchor
    let content: AnswerNodeContent
    var dedupe: AnswerNodeDedupe = .none

    var isHidden: Bool { if case .hidden = dedupe { return true } else { return false } }
}

/// Where each range went. Every range of the answer is in exactly one entry.
struct RangeLedger: Equatable, Sendable {
    enum Entry: Equatable, Sendable {
        case rendered(nodeId: String)
        case replaced(nodeId: String, proof: CoverageProof)
        case relocated(nodeId: String, page: String)
    }

    var entries: [String: Entry] = [:]

    /// Range ids that are in no entry; the composer's own invariant, tested on every fixture.
    func missing(from ranges: [SourceRange]) -> [String] { ranges.map(\.id).filter { entries[$0] == nil } }
}

/// Something the composer did not draw, or drew differently from the plain rule, and why. `detail` is from a closed list (a rule name, a reason code).
struct AnswerDiagnostic: Equatable, Sendable {
    let code: String
    let nodeId: String?
    let detail: String

    var line: String { "answer \(code) detail=\(detail)" }
}

struct AnswerModel: Equatable, Sendable {
    let ranges: [SourceRange]
    let nodes: [AnswerNode]
    let ledger: RangeLedger
    let diagnostics: [AnswerDiagnostic]

    /// The nodes the screen draws, in order.
    var visibleNodes: [AnswerNode] { nodes.filter { !$0.isHidden } }

    /// The range ids drawn as prose, in order (what the test reads to see that the text is whole).
    var proseRangeIds: [String] {
        nodes.flatMap { node -> [String] in
            if case .prose(let ids) = node.content { return ids }
            return []
        }
    }
}
