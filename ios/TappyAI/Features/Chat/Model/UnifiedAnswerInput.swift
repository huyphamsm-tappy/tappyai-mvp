import Foundation

// Unified Response Renderer, step 3 (owner-approved 04/12/2026): the switch and the pure bridge between what a chat row holds and the composer.
// The switch is OFF unless a launch argument or a stored value turns it on; nothing about the old drawing changes while it is off. The bridge is
// pure so a test can show exactly what the composer is given, without a view.

/// The one switch for the unified answer. A value stored under `tappy.unifiedAnswer` always wins (the launch argument `-tappy.unifiedAnswer YES|NO`
/// is read as that value). With none stored: ON in a TestFlight build, so the owner's UAT shows the new layout; OFF everywhere else (App Store,
/// debug and simulator runs). No screen of the app sets it.
enum UnifiedAnswerFlag {
    static let defaultsKey = "tappy.unifiedAnswer"

    static func isOn(_ defaults: UserDefaults = .standard, testFlight: Bool = UnifiedAnswerFlag.isTestFlightBuild) -> Bool {
        if defaults.object(forKey: defaultsKey) != nil { return defaults.bool(forKey: defaultsKey) }
        return testFlight
    }

    /// TestFlight builds carry a sandbox receipt; an App Store build carries a production one, a debug or simulator run none.
    static var isTestFlightBuild: Bool {
        Bundle.main.appStoreReceiptURL?.lastPathComponent == "sandboxReceipt"
    }
}

extension AnswerModel {
    /// The blocks of the answer's text as they are DRAWN, by range id. The drawing numbers unnumbered level-2 headings «1. 2. …» when the answer has at
    /// least two of them (`MarkdownPresentation.numberHeadings`); that must be decided on the WHOLE text, not on each run the composer cuts around the
    /// cards it places (a run with one heading would lose its number, a run with two would count again from 1). The ranges keep the original words:
    /// only what is drawn is numbered.
    var displayBlocks: [String: MarkdownBlock] {
        let numbered = MarkdownPresentation.numberHeadings(ranges.map(\.block))
        var out: [String: MarkdownBlock] = [:]
        for (range, block) in zip(ranges, numbered) { out[range.id] = block }
        return out
    }
}

/// What one finished reply holds, reduced to what the composer needs. Built by the chat row from its own fields.
struct UnifiedAnswerFacts: Equatable {
    var text: String
    var isStreaming = false
    var isUnreadable = false
    /// A Deep Research reply or a stored report: its own cards and page draw it.
    var hasResearchOrReport = false
    /// Pictures written inside the text, a picture strip, or charts: the composer does not carry them yet, so such a reply keeps the old drawing.
    var hasInlinePictures = false
    var presentation: PresentationFrame? = nil
    var places: [PlaceCardView] = []
    var hasPlan = false
    var hasSafety = false
    var docMedia: [DocMediaItem] = []
    var hasMedia = false
    var hasPartnerLinks = false
    var hasSources = false
    var showsProNote = false
}

enum UnifiedAnswer {

    /// Only a finished, readable, plain answer goes through the composer. Everything else keeps the drawing it always had, so nothing is lost
    /// by turning the switch on.
    static func isEligible(_ facts: UnifiedAnswerFacts) -> Bool {
        !facts.isStreaming && !facts.isUnreadable && !facts.hasResearchOrReport && !facts.hasInlinePictures
            && !facts.text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
    }

    /// The composer's input for an eligible reply. The old rule that dropped subject cards and the comparison whenever a place card existed is
    /// NOT applied: the composer hides only what an exact repeat proves.
    static func input(_ facts: UnifiedAnswerFacts) -> AnswerInput {
        var refs: [AttachmentRef] = []
        if facts.hasSafety { refs.append(AttachmentRef(kind: .safety, id: "safety")) }
        if facts.hasPlan { refs.append(AttachmentRef(kind: .plan, id: "plan")) }
        // with a plan the places ride inside the trip answer
        if !facts.places.isEmpty, !facts.hasPlan { refs.append(AttachmentRef(kind: .places, id: "places")) }
        if facts.hasMedia { refs.append(AttachmentRef(kind: .media, id: "media")) }
        for (index, item) in facts.docMedia.enumerated() {
            refs.append(AttachmentRef(kind: .pictures, id: "pic-\(index)", anchorTitle: item.title))
        }
        if facts.hasPartnerLinks { refs.append(AttachmentRef(kind: .partnerLinks, id: "partners")) }
        if facts.hasSources { refs.append(AttachmentRef(kind: .sources, id: "sources")) }
        if facts.showsProNote { refs.append(AttachmentRef(kind: .proNote, id: "pro")) }
        return AnswerInput(text: facts.text, frame: facts.presentation, drops: facts.presentation?.drops ?? [], attachments: refs, places: facts.places.map(digest(of:)))
    }

    /// The visible words of a place card, joined (what a subject card is compared against).
    static func digest(of place: PlaceCardView) -> PlaceDigest {
        var parts: [String] = [place.name]
        if let address = place.address { parts.append(address) }
        if let hours = place.openingHours { parts.append(hours) }
        if let price = place.priceSignal { parts.append(price) }
        parts += place.categories
        parts += place.reasons
        if let tradeOff = place.tradeOff { parts.append(tradeOff) }
        return PlaceDigest(name: place.name, text: parts.joined(separator: " "))
    }
}
