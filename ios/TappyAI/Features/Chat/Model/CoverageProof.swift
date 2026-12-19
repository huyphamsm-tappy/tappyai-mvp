import Foundation

// Unified Response Renderer, step 2: the proof that a drawing keeps what the original text said. In this step it is a MEASUREMENT: the composer
// creates no replacement (OFF), and uses the proof only for the report page, which shows the whole text. Rules are plain string checks, no model
// and no guess about meaning:
//  - a UNIT (a sentence, a table cell, a code line) is covered when it appears word for word in what is drawn («verbatim»), or when every
//    meaningful token of it does («tokensCovered»): numbers with their unit, dates and times, links, proper names, and the words that carry a
//    condition or an exception (không, trừ, nếu, chỉ, tối đa, ...);
//  - a unit with NO meaningful token can only be covered word for word: its context cannot be shown to be kept any other way.

struct CoverageProof: Equatable, Sendable {
    enum Status: String, Equatable, Sendable { case verbatim, tokensCovered, missing }

    struct Unit: Equatable, Sendable {
        let id: String
        let status: Status
        /// The tokens that are not in what is drawn (or "no-token-context" for a unit that has none and is not verbatim).
        let missing: [String]
    }

    let rangeIds: [String]
    let units: [Unit]

    /// Every unit is covered. A text with no unit at all (only rules) is vacuously whole.
    var passed: Bool { units.allSatisfy { $0.status != .missing } }
}

enum CoverageChecker {

    /// Proves (or fails to prove) that `visibleText` carries every unit of `ranges`.
    static func evaluate(ranges: [SourceRange], visibleText: String) -> CoverageProof {
        let visible = normalize(visibleText)
        var units: [CoverageProof.Unit] = []
        for range in ranges {
            for (offset, unit) in self.units(of: range).enumerated() {
                let id = "\(range.id)#\(offset)"
                let normalized = normalize(unit)
                if normalized.isEmpty { continue }
                if visible.contains(normalized) {
                    units.append(.init(id: id, status: .verbatim, missing: []))
                    continue
                }
                let found = tokens(in: unit)
                if found.isEmpty {
                    units.append(.init(id: id, status: .missing, missing: ["no-token-context"]))
                    continue
                }
                let absent = found.filter { !tokenPresent($0, in: visible) }
                units.append(.init(id: id, status: absent.isEmpty ? .tokensCovered : .missing, missing: absent))
            }
        }
        return CoverageProof(rangeIds: ranges.map(\.id), units: units)
    }

    // MARK: Units

    /// The pieces of one range that are checked on their own: sentences, table cells, code lines.
    static func units(of range: SourceRange) -> [String] {
        switch range.block {
        case .rule:
            return []
        case .table(let rows):
            return rows.flatMap { $0 }.filter { !$0.trimmingCharacters(in: .whitespaces).isEmpty }
        case .code(let lines):
            return lines.filter { !$0.trimmingCharacters(in: .whitespaces).isEmpty }
        default:
            return sentences(range.text)
        }
    }

    static func sentences(_ text: String) -> [String] {
        text.components(separatedBy: "\n").flatMap { line -> [String] in
            let parts = line.replacingOccurrences(of: #"(?<=[.!?…])\s+"#, with: "\u{1F}", options: .regularExpression)
                .components(separatedBy: "\u{1F}")
            return parts.map { $0.trimmingCharacters(in: .whitespaces) }.filter { !$0.isEmpty }
        }
    }

    // MARK: Normal form

    /// Accents, đ and case aside; markdown emphasis marks removed; white space collapsed. Punctuation and symbols (%, °, :) stay.
    static func normalize(_ text: String) -> String {
        let folded = text.folding(options: [.diacriticInsensitive, .caseInsensitive], locale: nil)
            .replacingOccurrences(of: "đ", with: "d")
        let plain = folded.replacingOccurrences(of: #"[*_`]+"#, with: "", options: .regularExpression)
        return plain.split(whereSeparator: { $0.isWhitespace }).joined(separator: " ")
    }

    // MARK: Tokens

    /// The words that carry a condition or an exception, in normal form (a phrase of two words is matched as written).
    static let qualifiers: [String] = [
        "khong", "tru", "ngoai tru", "neu", "chi", "toi thieu", "toi da", "truoc", "sau", "moi",
        "except", "unless", "only", "at least", "at most", "per", "without", "before", "after", "each"
    ]

    /// The meaningful tokens of one unit, in normal form: numbers with their unit, dates, times, links, proper names, qualifiers.
    static func tokens(in unit: String) -> [String] {
        var out: [String] = []
        let normalized = normalize(unit)
        // numbers with an attached unit or percent / degree sign; dates; times
        out += matches(#"\d+(?:[.,]\d+)*(?:\s?(?:%|°[cf]?|[a-z/]{1,10}))?"#, in: normalized)
        out += matches(#"\d{1,2}[/-]\d{1,2}(?:[/-]\d{2,4})?"#, in: normalized)
        out += matches(#"\d{1,2}(?::|h)\d{2}"#, in: normalized)
        // links as written
        for link in matches(#"https?://[^\s)\]>"']+"#, in: unit) {
            out.append(link.trimmingCharacters(in: CharacterSet(charactersIn: ".,;:!?")).lowercased())
        }
        // proper names: runs of capitalised words, the first word of the unit set aside (a sentence starts with a capital anyway)
        let words = unit.split(whereSeparator: { $0.isWhitespace }).map(String.init)
        var run: [String] = []
        for (index, raw) in words.enumerated() {
            let word = raw.trimmingCharacters(in: CharacterSet.punctuationCharacters)
            if index > 0, let first = word.unicodeScalars.first, CharacterSet.uppercaseLetters.contains(first), word.count > 1 {
                run.append(word)
            } else {
                if !run.isEmpty { out.append(normalize(run.joined(separator: " "))); run = [] }
            }
        }
        if !run.isEmpty { out.append(normalize(run.joined(separator: " "))) }
        // words in quotation marks
        out += matches(#"[“"]([^”"]{2,60})[”"]"#, in: unit, group: 1).map(normalize)
        // conditions and exceptions: each one the unit uses
        let padded = " " + normalized.replacingOccurrences(of: #"[^a-z0-9% ]+"#, with: " ", options: .regularExpression) + " "
        for word in qualifiers where padded.contains(" \(word) ") { out.append("q:" + word) }
        var seen = Set<String>()
        return out.filter { !$0.isEmpty && seen.insert($0).inserted }
    }

    private static func tokenPresent(_ token: String, in visible: String) -> Bool {
        if token.hasPrefix("q:") {
            let word = String(token.dropFirst(2))
            let padded = " " + visible.replacingOccurrences(of: #"[^a-z0-9% ]+"#, with: " ", options: .regularExpression) + " "
            return padded.contains(" \(word) ")
        }
        return visible.contains(token)
    }

    private static func matches(_ pattern: String, in text: String, group: Int = 0) -> [String] {
        guard let re = try? NSRegularExpression(pattern: pattern) else { return [] }
        let ns = text as NSString
        return re.matches(in: text, range: NSRange(location: 0, length: ns.length)).compactMap { m in
            let r = m.range(at: group)
            return r.location == NSNotFound ? nil : ns.substring(with: r)
        }
    }
}
