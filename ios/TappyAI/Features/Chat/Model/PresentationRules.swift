import Foundation

// Layout step 3 (owner spec 26/11, §3 «khối do model khai báo» and «quy tắc ghép chung»). Pure rules, decided from the data the server sent:
// a block is drawn only when its data is there; the model's own profile and comparison blocks step aside when the answer already has places or
// a markdown table says the same thing (web's rule); a gallery's layout follows how many of its pictures were found.

enum PresentationRules {

    /// The frame as it should be drawn beside this answer. Places already on the answer replace the model's profile cards and comparison table
    /// (one look, never two), and a comparison table written as markdown in the text replaces the declared comparison.
    static func framed(_ frame: PresentationFrame, hasPlaces: Bool, textHasTable: Bool) -> PresentationFrame {
        let blocks = frame.blocks.filter { block in
            switch block {
            case .profiles, .compare:
                if hasPlaces { return false }
                if textHasTable, case .compare = block { return false }
                return true
            default:
                return true
            }
        }
        return PresentationFrame(blocks: blocks, links: frame.links)
    }

    /// The reply's action buttons, minus the ones a place card already offers (the same address, ignoring its query and fragment): a card with its
    /// own «Bản đồ» or «Đặt» is enough (spec §5.1: no button repeated under the answer).
    static func ctaButtonsNotOnPlaces(_ buttons: [CTAButton], placeURLs: [String]) -> [CTAButton] {
        let onCards = Set(placeURLs.map(addressKey))
        return buttons.filter { !onCards.contains(addressKey($0.url)) }
    }

    /// An address without its query and fragment, lowercased; two addresses that name the same page compare equal.
    static func addressKey(_ raw: String) -> String {
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard var parts = URLComponents(string: trimmed) else { return trimmed.lowercased() }
        parts.query = nil
        parts.fragment = nil
        return (parts.string ?? trimmed).lowercased()
    }

    /// Whether the answer's text already holds a markdown table (a header row, a separator row of dashes, then a row).
    static func textHasTable(_ markdown: String) -> Bool {
        MarkdownBlocks.parse(markdown).contains { if case .table = $0 { return true } else { return false } }
    }

    /// Web: three or more subjects, each with at most one point, read as a two-column table (subject | point), not as three cards.
    static func profilesAsTable(_ items: [PresentationBlock.ProfileItem]) -> Bool {
        items.count >= 3 && items.allSatisfy { $0.points.count <= 1 }
    }

    /// The dated points of one subject card (web ff2f59c: the server puts the points whose lead is a year first = key moments), as a timeline:
    /// at least two points whose lead is a year or a span of years. Nil otherwise, and the card keeps all its points as lines.
    static func profileTimeline(_ points: [PresentationBlock.ProfilePoint]) -> [TimelineEntry]? {
        let dated = points.compactMap { point -> TimelineEntry? in
            guard let lead = point.lead?.trimmingCharacters(in: .whitespaces), !lead.isEmpty,
                  let entry = MarkdownPresentation.timelineEntry("\(lead): \(point.text)"), entry.label == lead else { return nil }
            return entry
        }
        return dated.count >= 2 ? dated : nil
    }

    /// How one subject card is arranged (mockup 03/01, Elon Musk): the intro in its own box, short labelled facts as chips under the name
    /// («Nơi sinh · Pretoria»), the dated points as the timeline panel, and every other point as a row. Decided from the points' own shape
    /// (lead + text length), never from the subject. Each point lands in exactly one place.
    struct ProfileLayout: Equatable {
        var intro: [PresentationBlock.ProfilePoint] = []
        var chips: [PresentationBlock.ProfilePoint] = []
        var timeline: [TimelineEntry]?
        var rows: [PresentationBlock.ProfilePoint] = []
    }

    static let maxChipText = 28
    static let introLeads: Set<String> = ["giới thiệu", "tổng quan", "overview", "about", "introduction"]

    static func profileLayout(_ points: [PresentationBlock.ProfilePoint]) -> ProfileLayout {
        var layout = ProfileLayout()
        layout.timeline = profileTimeline(points)
        let datedLeads = Set((layout.timeline ?? []).map(\.label))
        for point in points {
            let lead = point.lead?.trimmingCharacters(in: .whitespaces) ?? ""
            if !lead.isEmpty, datedLeads.contains(lead) { continue }
            if lead.isEmpty || introLeads.contains(lead.lowercased()) {
                layout.intro.append(point)
            } else if point.text.count <= maxChipText {
                layout.chips.append(point)
            } else {
                layout.rows.append(point)
            }
        }
        return layout
    }

    /// The gallery's layout by how many pictures were found: 1 = a wide picture, 2 = side by side, 3 = one large and two small.
    enum GalleryLayout: Equatable {
        case none, wide, pair, trio
    }

    static func galleryLayout(pictures: Int) -> GalleryLayout {
        switch pictures {
        case 1: return .wide
        case 2: return .pair
        case 3: return .trio
        default: return .none
        }
    }
}
