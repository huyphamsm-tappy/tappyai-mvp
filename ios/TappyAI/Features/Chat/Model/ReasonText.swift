import Foundation

// A ranking reason, said in the reader's language (web `reasonText.ts`).
//
// The server sends each reason as DATA — `attribute` plus `params` — beside `evidence`, an English sentence assembled from the same numbers
// ("rated 4.9 · 1500 reviews · 15900000 VND"). Showing `evidence` put English and a raw integer under a Vietnamese heading (owner UAT 02/12).
// The wording is chosen here from the app's own strings.
//
// THE FALLBACK IS THE OLD BEHAVIOUR: a reason with no params, an attribute nothing here covers, or a block saved before `params` existed
// resolves to `evidence`. Nothing renders empty because of this file.

/// The numbers (and the amenity name) a reason carries. Read leniently: a value of another type is skipped, never a failure.
struct ReasonParams: Codable, Equatable, Sendable {
    var numbers: [String: Double] = [:]
    var attribute: String?

    init(numbers: [String: Double] = [:], attribute: String? = nil) {
        self.numbers = numbers
        self.attribute = attribute
    }

    private struct AnyKey: CodingKey {
        var stringValue: String
        var intValue: Int? { nil }
        init?(stringValue: String) { self.stringValue = stringValue }
        init?(intValue: Int) { nil }
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: AnyKey.self)
        var nums: [String: Double] = [:]
        var attr: String?
        for key in c.allKeys {
            if let n = try? c.decode(Double.self, forKey: key) {
                nums[key.stringValue] = n
            } else if key.stringValue == "attribute", let s = try? c.decode(String.self, forKey: key) {
                attr = s
            }
        }
        self.init(numbers: nums, attribute: attr)
    }

    func encode(to encoder: Encoder) throws {
        var c = encoder.container(keyedBy: AnyKey.self)
        for (k, v) in numbers { if let key = AnyKey(stringValue: k) { try c.encode(v, forKey: key) } }
        if let attribute, let key = AnyKey(stringValue: "attribute") { try c.encode(attribute, forKey: key) }
    }
}

enum ReasonText {

    /// Rating and review-count reasons say what the card's own rating line («4.3 · 255 đánh giá») already says.
    static func isRatingFact(_ attribute: String) -> Bool {
        attribute == "rating" || attribute == "reviewCount"
    }

    /// One reason in `lang` ("vi" or anything else = English). `evidence` when the data cannot be said.
    static func text(attribute: String, evidence: String, params: ReasonParams?, lang: String) -> String {
        let vi = lang == "vi"
        let n = params?.numbers ?? [:]
        switch attribute {
        case "rating":
            if let v = n["value"] { return (vi ? "đánh giá " : "rated ") + plain(v) }
        case "reviewCount":
            if let c = n["count"] { return vi ? "\(grouped(c, vi: true)) lượt đánh giá" : "\(grouped(c, vi: false)) reviews" }
        case "price":
            if let p = n["priceVnd"], p.isFinite, p > 0 { return (vi ? "giá " : "priced ") + price(p, vi: vi) }
        case "distance":
            if let km = n["km"] { return vi ? "cách \(plain(km)) km" : "\(plain(km)) km away" }
        case "stars":
            if let s = n["stars"] { return vi ? "\(plain(s)) sao" : "\(plain(s))-star" }
        case "eta":
            if let m = n["minutes"] { return vi ? "đón sau \(plain(m)) phút" : "\(plain(m)) min to pickup" }
        case "directPage":
            return vi ? "trang đặt trực tiếp" : "direct booking page"
        default:
            break
        }
        return evidence
    }

    /// The reasons of a card: translated, empty ones dropped, and — when the card already shows its rating line — the rating facts dropped too.
    static func list(_ reasons: [(attribute: String, evidence: String, params: ReasonParams?)], lang: String, hasRatingLine: Bool) -> [String] {
        reasons
            .filter { !(hasRatingLine && isRatingFact($0.attribute)) }
            .map { text(attribute: $0.attribute, evidence: $0.evidence, params: $0.params, lang: lang) }
            .filter { !$0.trimmingCharacters(in: .whitespaces).isEmpty }
    }

    // MARK: Number words

    /// 4.9 → "4.9", 5.0 → "5" (as the web's `String(value)`).
    private static func plain(_ v: Double) -> String {
        v == v.rounded() && abs(v) < 1e9 ? String(Int(v)) : String(v)
    }

    private static func grouped(_ v: Double, vi: Bool) -> String {
        let whole = Int64(max(0, min(v.isFinite ? v : 0, 1e12)).rounded())
        let digits = Array(String(whole))
        var out = ""
        for (i, d) in digits.enumerated() {
            if i > 0 && (digits.count - i) % 3 == 0 { out.append(vi ? "." : ",") }
            out.append(d)
        }
        return out
    }

    private static func price(_ v: Double, vi: Bool) -> String {
        if vi { return formatCompactVnd(v) }
        let whole = Int64(max(0, min(v, 1e15)).rounded(.towardZero))
        if whole >= 999_950 {
            let tenths = (whole + 50_000) / 100_000
            let a = tenths / 10, b = tenths % 10
            return (b > 0 ? "\(a).\(b)" : "\(a)") + " million VND"
        }
        return grouped(Double(whole), vi: false) + " VND"
    }
}
