import Foundation

/// The «Khám phá theo sàn» row of the web: ONE tile per platform, grouped by `partnerSlug` (the name when a deal has no slug), in the order the
/// platforms first appear. Four Shopee deals are one Shopee tile. Nothing is filtered: every deal of the feed is drawn (web 02/12/2026).
enum DealPlatforms {
    struct Tile: Equatable, Identifiable { let key: String; let name: String; var id: String { key } }

    static func tiles(_ deals: [PartnerDeal]) -> [Tile] {
        var seen = Set<String>()
        var out: [Tile] = []
        for d in deals {
            let name = d.partnerName.trimmingCharacters(in: .whitespacesAndNewlines)
            let slug = d.partnerSlug.trimmingCharacters(in: .whitespacesAndNewlines)
            let key = (slug.isEmpty ? name : slug).lowercased()
            guard !key.isEmpty, seen.insert(key).inserted else { continue }
            out.append(Tile(key: key, name: name.isEmpty ? slug : name))
        }
        return out
    }
}

/// A booking partner the server really has a tracked affiliate link for (`GET /api/deals/partners`). The web shows these cards only when the
/// managed feed has no deal, so the page is never an empty shell. No price, discount or availability is claimed: they are front doors.
struct DealPartnerCard: Decodable, Equatable, Identifiable, Sendable {
    let providerId: String
    let partnerName: String
    /// The key of the one-line description (`deals.partner.<provider>`), resolved from the app's own string catalogue.
    let descriptionKey: String
    /// Already the tracked link: absolute `https`, or a path on the server's own origin (`/go/at?...`).
    let url: String

    var id: String { providerId }
}

struct DealPartnerCardsResponse: Decodable, Sendable {
    let partners: [DealPartnerCard]

    enum CodingKeys: String, CodingKey { case partners }
    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        partners = c.lossyArray(DealPartnerCard.self, forKey: .partners)
    }
}

enum DealPartnerCardLink {
    /// The address a card opens: an absolute `https` link, or a path (`/go/at...`) resolved on the server's own origin. Anything else opens nothing.
    static func url(for card: DealPartnerCard, base: URL) -> URL? {
        let raw = card.url.trimmingCharacters(in: .whitespacesAndNewlines)
        if raw.hasPrefix("/"), !raw.hasPrefix("//") {
            guard !raw.unicodeScalars.contains(where: { $0.value < 0x21 || $0.value == 0x7f }),
                  let origin = DealLink.url(from: base.absoluteString),
                  var parts = URLComponents(url: origin, resolvingAgainstBaseURL: false) else { return nil }
            parts.percentEncodedPath = ""
            guard let root = parts.url else { return nil }
            return URL(string: raw, relativeTo: root)?.absoluteURL
        }
        return DealLink.url(from: raw)
    }
}
