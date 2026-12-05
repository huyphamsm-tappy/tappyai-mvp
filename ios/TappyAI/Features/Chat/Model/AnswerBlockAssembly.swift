import Foundation

/// How the answer's data blocks are put together, one rule for every kind of question (never per question).
///
/// The server sends the same recommendation through two channels: the place card (`tappy.places.v1`) and, from the model, a `profiles` block whose
/// points describe the same place («Đặt giao: Có giao hàng», «Giờ: …»). The web draws ONE card per place and uses the matching profile's points as
/// the lines of the card's «ĐẶC TRƯNG NỔI BẬT» box; a profile that names no place card is not drawn when place cards exist. This file is that
/// rule, pure, so the phone draws what the web draws. Matching is by the folded name of the subject, never by a list of known names.
enum AnswerBlockAssembly {
    /// One place card with the profile points that belong to it.
    struct PlaceEntry: Equatable, Identifiable {
        let place: PlaceCardView
        let points: [PresentationBlock.ProfilePoint]
        let sources: [String]
        var id: String { place.id }
    }

    /// The profile items of a presentation frame, in order (empty when it has none).
    static func profileItems(_ frame: PresentationFrame?) -> [PresentationBlock.ProfileItem] {
        guard let frame else { return [] }
        return frame.blocks.flatMap { block -> [PresentationBlock.ProfileItem] in
            if case .profiles(_, _, let items) = block { return items }
            return []
        }
    }

    /// Lowercased, accents and punctuation removed, so «Cháo Sò Huyết – Thập Cẩm» and «chao so huyet thap cam» are one key.
    static func nameKey(_ raw: String) -> String {
        let folded = raw.folding(options: [.diacriticInsensitive, .caseInsensitive, .widthInsensitive], locale: Locale(identifier: "vi"))
            .replacingOccurrences(of: "đ", with: "d").replacingOccurrences(of: "Đ", with: "d")
        return String(folded.lowercased().unicodeScalars.filter { CharacterSet.alphanumerics.contains($0) }.map(Character.init))
    }

    /// Two names are the same subject when their keys are equal, or one holds the other and the shorter is a real word group (>= 5 letters).
    static func sameSubject(_ a: String, _ b: String) -> Bool {
        let x = nameKey(a), y = nameKey(b)
        guard !x.isEmpty, !y.isEmpty else { return false }
        if x == y { return true }
        let (short, long) = x.count <= y.count ? (x, y) : (y, x)
        return short.count >= 5 && long.contains(short)
    }

    /// Each place card with the points of the profile that names it. A profile matches at most one card, a card takes the first profile that matches.
    static func entries(places: [PlaceCardView], profiles: [PresentationBlock.ProfileItem]) -> [PlaceEntry] {
        var used = Set<Int>()
        return places.map { place in
            if let index = profiles.indices.first(where: { !used.contains($0) && sameSubject(profiles[$0].name, place.name) }) {
                used.insert(index)
                return PlaceEntry(place: place, points: profiles[index].points, sources: profiles[index].sources)
            }
            return PlaceEntry(place: place, points: [], sources: [])
        }
    }

    /// One subject (a person, a company, a thing): the model's `profiles` points joined with the server's Wikipedia entity of the same name.
    struct EntityEntry: Equatable, Identifiable {
        let name: String
        let subtitle: String?
        let summary: String?
        /// The entity's own picture (already host-checked by `MediaBlocks`), else nil.
        let image: String?
        /// The Wikipedia page (already checked by `MediaBlocks`), else nil.
        let href: String?
        let points: [PresentationBlock.ProfilePoint]
        let sources: [String]
        var id: String { nameKey(name) }
    }

    /// The subject cards of a reply. With place cards on the page there are none (their points sit in the place cards). Otherwise every profile,
    /// joined with the entity of the same name for its picture / summary / page; an entity no profile names is drawn only when the reply has no
    /// profiles at all (the web: `entities && !profilesNode`). Drawn once per subject.
    static func entities(profiles: [PresentationBlock.ProfileItem], media: [MediaBlock], hasPlaces: Bool) -> [EntityEntry] {
        if hasPlaces { return [] }
        let all = media.flatMap { block -> [MediaBlock.Entity] in
            if case .entities(let list) = block { return list }
            return []
        }
        var out: [EntityEntry] = []
        var seen = Set<String>()
        for item in profiles {
            let match = all.first { sameSubject($0.name, item.name) }
            let entry = EntityEntry(name: item.name, subtitle: item.subtitle, summary: match?.summary, image: match?.image, href: match?.href,
                                    points: item.points, sources: item.sources)
            if seen.insert(entry.id).inserted { out.append(entry) }
        }
        if profiles.isEmpty {
            for e in all {
                let entry = EntityEntry(name: e.name, subtitle: nil, summary: e.summary, image: e.image, href: e.href, points: [], sources: [])
                if seen.insert(entry.id).inserted { out.append(entry) }
            }
        }
        return out
    }

    /// The reply's frame for the part drawn under the places: with place cards on the page the subject cards and the table are not drawn again
    /// (their points already sit in the cards), everything else of the frame stays.
    /// The frame without its `profiles` blocks: they are drawn by the place cards / the subject cards, never a third time.
    static func frameWithoutProfiles(_ frame: PresentationFrame) -> PresentationFrame {
        let kept = frame.blocks.filter { if case .profiles = $0 { return false } else { return true } }
        return PresentationFrame(blocks: kept, links: frame.links)
    }

    static func frameBesidePlaces(_ frame: PresentationFrame, hasPlaces: Bool, textHasTable: Bool) -> PresentationFrame {
        PresentationRules.framed(frame, hasPlaces: hasPlaces, textHasTable: textHasTable)
    }
}
