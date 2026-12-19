import Foundation

// Unified Response Renderer, step 1 (proposal V3, owner-approved 04/12/2026): a presentation block that the app does not draw is never dropped
// silently. This file holds the types that say what was dropped and why, and where the evidence goes:
//  - `DiagnosticSnapshot` (on disk and in the unified log) gets ONE allowlisted line per frame: block types from a fixed list, reason codes from a
//    closed list, counts. Never a word the server wrote (that file's rule: «never the text of a conversation»).
//  - the raw payload, the server's type and id stay in memory only (`PresentationDropStore`, the last 20 drops, 64 KB each). The Copy Diagnostics
//    text includes them only in a TestFlight or debug build, where the owner copies it on purpose; never in an App Store build, never on disk.
// Pure apart from the store and the one log call.

/// Why a block, or a whole frame, was not drawn. `code` is the closed-list text a log line may carry.
enum PresentationDropReason: Equatable, Sendable {
    /// A block `type` this version does not know (the contract's places / plan / media / report ride other channels).
    case unknownType
    /// A required field is missing (`id`, `type`, `ref`).
    case missingRequired(String)
    /// A field fails the contract's checks; `path` is a name from a fixed list (`columns`, `rows`, `pick`, `items.points`, ...).
    case invalidField(String)
    /// The thirteenth block and the ones after it (the contract's limit is 12).
    case overLimit
    /// A booking whose partner link the server did not attach (or attached wrongly): a card is only drawn when it is actionable.
    case bookingNoLink
    /// The frame's version is not 1.
    case unsupportedVersion(Int?)
    /// The frame has no `presentation.blocks` list.
    case malformedFrame
    /// The frame had blocks but none was left after the checks and nothing else explains it.
    case noBlockLeft

    var code: String {
        switch self {
        case .unknownType: return "unknownType"
        case .missingRequired(let field): return "missingRequired(\(field))"
        case .invalidField(let path): return "invalidField(\(path))"
        case .overLimit: return "overLimit"
        case .bookingNoLink: return "bookingNoLink"
        case .unsupportedVersion(let v): return "unsupportedVersion(\(v.map(String.init) ?? "none"))"
        case .malformedFrame: return "malformedFrame"
        case .noBlockLeft: return "noBlockLeft"
        }
    }
}

/// One thing the app did not draw, with everything needed to see what the server sent.
struct PresentationDrop: Equatable, Sendable {
    /// The server's own words: kept for the diagnostic copy, NEVER put in a disk or system log line.
    let blockId: String?
    let rawType: String?
    let reason: PresentationDropReason
    /// The payload as JSON (sorted keys), cut at `rawLimit` bytes; nil when it could not be written as JSON.
    let raw: String?
    let rawBytes: Int
    let rawTruncated: Bool

    static let rawLimit = 64 * 1024

    static func make(blockId: String?, rawType: String?, reason: PresentationDropReason, raw: Any) -> PresentationDrop {
        let (text, bytes, truncated) = rawJSON(raw)
        return PresentationDrop(blockId: blockId, rawType: rawType, reason: reason, raw: text, rawBytes: bytes, rawTruncated: truncated)
    }

    static func rawJSON(_ value: Any) -> (text: String?, bytes: Int, truncated: Bool) {
        // JSONSerialization only writes a container at the top: a lone string or number is wrapped
        let object: Any = (value is [String: Any] || value is [Any]) ? value : ["value": value]
        guard JSONSerialization.isValidJSONObject(object),
              let data = try? JSONSerialization.data(withJSONObject: object, options: [.sortedKeys, .withoutEscapingSlashes]) else { return (nil, 0, false) }
        let truncated = data.count > rawLimit
        return (String(decoding: data.prefix(rawLimit), as: UTF8.self), data.count, truncated)
    }

    /// The block type as a log line may name it: one of the contract's nine, else `other`.
    var loggableType: String {
        guard let rawType, PresentationDiagnostics.knownTypes.contains(rawType) else { return rawType == nil ? "none" : "other" }
        return rawType
    }
}

/// What reading one presentation annotation gave: the frame the screens draw (nil when nothing drawable), what was left out, and the types kept.
struct PresentationDecode: Equatable, Sendable {
    let frame: PresentationFrame?
    let drops: [PresentationDrop]
    let keptTypes: [String]

    /// What the stream hands to the chat: the frame WITH its drops, or, when every block was refused, a frame with no blocks that only carries the
    /// drops. Nil when nothing was dropped and nothing is drawable. `frame` keeps meaning «what the old drawing draws».
    var carried: PresentationFrame? {
        let kept = Self.boundedForTheMessage(drops)
        if var frame {
            frame.drops = kept
            return frame
        }
        guard !kept.isEmpty else { return nil }
        var empty = PresentationFrame(blocks: [], links: [:])
        empty.drops = kept
        return empty
    }

    // The memory a message keeps for blocks it does not draw is BOUNDED (the full list, with raw, goes to `PresentationDropStore`, which has its own
    // cap of 20 drops):
    //  - only drops that can become a neutral card are kept (a booking without a link, a wrong version, a malformed frame never can: nothing is kept);
    //  - at most `maxCarriedDrops` of them, in the order the server sent them;
    //  - a payload larger than `maxCarriedRawBytes` is not kept at all (a card is never made from a cut-off payload anyway);
    //  - and the payloads of one message together stay within `maxCarriedTotalBytes`.
    // So one message holds at most `maxCarriedTotalBytes` of server payload, whatever the server sends.
    static let maxCarriedDrops = 6
    static let maxCarriedRawBytes = 16 * 1024
    static let maxCarriedTotalBytes = 48 * 1024

    static func boundedForTheMessage(_ all: [PresentationDrop]) -> [PresentationDrop] {
        var out: [PresentationDrop] = []
        var total = 0
        for drop in all where drop.reason.canBecomeNeutralCard {
            guard out.count < maxCarriedDrops else { break }
            guard let raw = drop.raw, !drop.rawTruncated else { continue }
            let size = raw.utf8.count
            guard size <= maxCarriedRawBytes, total + size <= maxCarriedTotalBytes else { continue }
            total += size
            out.append(drop)
        }
        return out
    }
}

extension PresentationDropReason {
    /// A block refused for one of these reasons may still have words worth showing. The composer uses the same list (`AnswerComposer.neutralReasons`).
    var canBecomeNeutralCard: Bool {
        switch self {
        case .unknownType, .invalidField, .missingRequired, .overLimit: return true
        case .bookingNoLink, .unsupportedVersion, .malformedFrame, .noBlockLeft: return false
        }
    }
}

extension PresentationBlock {
    /// The contract's name of the block (what `type` says on the wire).
    var typeName: String {
        switch self {
        case .compare: return "compare"
        case .profiles: return "profiles"
        case .gallery: return "gallery"
        case .ask: return "ask"
        case .booking: return "booking"
        }
    }
}

enum PresentationDiagnostics {
    /// The contract's nine block types (web `contract.ts`): the only names a log line may carry; any other type is logged as `other`.
    static let knownTypes: Set<String> = ["compare", "profiles", "gallery", "ask", "booking", "places", "plan", "media", "report"]

    /// The one line a frame leaves in the diagnostics: types kept, how many were dropped and why. Allowlisted values only.
    static func logLine(_ decode: PresentationDecode) -> String {
        let kept = decode.keptTypes.isEmpty ? "none" : decode.keptTypes.joined(separator: ",")
        var line = "presentation frame kept=\(kept) dropped=\(decode.drops.count)"
        if !decode.drops.isEmpty {
            let reasons = decode.drops.map { "\($0.loggableType):\($0.reason.code)" }.joined(separator: ",")
            let bytes = decode.drops.reduce(0) { $0 + $1.rawBytes }
            line += " reasons=\(reasons) rawBytes=\(bytes)"
        }
        return line
    }

    /// Records a decoded frame: the allowlisted line, and the drops (with raw) in memory. A frame that is not a presentation annotation is ignored.
    static func record(_ decode: PresentationDecode, store: PresentationDropStore = .shared, log: (String) -> Void = { DiagnosticSnapshot.shared.record($0) }) {
        guard decode.frame != nil || !decode.drops.isEmpty else { return }
        log(logLine(decode))
        store.add(decode.drops)
    }
}

/// The last drops with their raw payload, in memory only.
final class PresentationDropStore: @unchecked Sendable {
    static let shared = PresentationDropStore()
    static let capacity = 20

    private let lock = NSLock()
    private var drops: [PresentationDrop] = []

    func add(_ new: [PresentationDrop]) {
        guard !new.isEmpty else { return }
        lock.lock()
        drops.append(contentsOf: new)
        if drops.count > Self.capacity { drops.removeFirst(drops.count - Self.capacity) }
        lock.unlock()
    }

    var all: [PresentationDrop] {
        lock.lock(); defer { lock.unlock() }
        return drops
    }

    func clear() {
        lock.lock(); drops = []; lock.unlock()
    }

    /// The text Copy Diagnostics appends: each drop with its server type, id, reason and raw JSON. Empty unless this is a TestFlight or debug build.
    func rawSection(enabled: Bool = PresentationDropStore.isInternalBuild) -> [String] {
        let list = all
        guard enabled, !list.isEmpty else { return [] }
        var out = ["--- presentation drops (raw, memory only) ---"]
        for drop in list {
            let head = "type=\(drop.rawType ?? "none") id=\(drop.blockId ?? "none") reason=\(drop.reason.code) bytes=\(drop.rawBytes)\(drop.rawTruncated ? " truncated" : "")"
            out.append(head)
            if let raw = drop.raw { out.append(raw) }
        }
        return out
    }

    /// TestFlight builds carry a sandbox receipt; a debug build is the developer's own.
    static var isInternalBuild: Bool {
        #if DEBUG
        return true
        #else
        return Bundle.main.appStoreReceiptURL?.lastPathComponent == "sandboxReceipt"
        #endif
    }
}
