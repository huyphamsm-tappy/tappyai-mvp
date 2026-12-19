import Foundation
import SwiftUI

/// Parses assistant message content for structured blocks — exact port of Web's
/// parsePlan / parseCTA / parseFollowups / parseShoppingMarker pipeline (ChatInterface.tsx).
///
/// 🚨 THE MARKER CONTRACT. The server owns a CLOSED set of marker blocks and injects them into the
/// assistant TEXT stream — the only channel that survives persistence and reload. It does not know
/// or care which client is reading. So every marker the server can emit must be handled HERE, or
/// its raw JSON renders as message body. `[TAPPY_SHOPPING]` shipped web-only and did exactly that
/// (P0-1), the same way `[CTA_BUTTONS]` did before it. When a marker is added server-side, this
/// file and Android `ChatResponseParser` are part of that change, not a follow-up to it.
enum ContentParser {

    /// Each pattern is compiled once: a reply is parsed up to 20 times a second while it streams, and `stripMarkerResidue` alone ran
    /// three patterns for every marker name on every pass.
    private final class RegexCache: @unchecked Sendable {
        private let lock = NSLock()
        private var compiled: [String: NSRegularExpression] = [:]

        func regex(_ pattern: String, _ options: NSRegularExpression.Options = .caseInsensitive) -> NSRegularExpression? {
            let key = "\(options.rawValue)|\(pattern)"
            lock.lock(); defer { lock.unlock() }
            if let hit = compiled[key] { return hit }
            guard let made = try? NSRegularExpression(pattern: pattern, options: options) else { return nil }
            compiled[key] = made
            return made
        }
    }

    private static let regexCache = RegexCache()

    static func parse(_ rawContent: String) -> ParsedContent {
        // One place for «no literal ** in any answer» (web `normalizeReplyMarkdown`): prose bold balanced, markdown stripped
        // from the strings inside the marker blocks, before any card sees them.
        let content = MarkdownNormalize.normalizeReply(rawContent)
        // `[TAPPY_MEDIA]` (news pictures / subject card): host-checked and removed before anything else reads the text.
        // (`[TAPPY_ASK]` has no card any more; an older server's block is only hidden, by `stripMarkerResidue`.)
        let mediaResult = MediaBlocks.parse(content)
        let (textAfterPlan, plan, planJSON) = parsePlanBlock(mediaResult.text)
        let (textAfterCta, buttons) = parseCTA(textAfterPlan)
        let (textAfterFollowups, followups) = parseFollowups(textAfterCta)
        // D1 — decode the shopping decision instead of discarding it. Decode and strip stay
        // independent: `stripMarkerResidue` below runs regardless, because a block we cannot
        // understand is still a block the user must not read.
        let shopping = decodeShoppingDecision(textAfterFollowups)
        // The DURABLE place cards. Last in the chain, matching Web and Android, and MUTATING like
        // parseCTA rather than left to the residue pass: the server composes prose + places + CTA,
        // so an end-anchored removal here would take the rest of the reply with it (rule 3/4 of the
        // shared fixture contract, and the shape `[CTA_BUTTONS]` leaked through once already).
        let (textAfterPlaces, places) = parsePlaces(textAfterFollowups)
        // Owner 01/11: a link to another AI product's page is never shown (label stays, link goes). Only the prose, after every
        // marker block is out, so a URL inside a block's JSON is never cut by this pass.
        let clean = AiSourcePolicy.stripAiLinks(stripMarkerResidue(textAfterPlaces))
        let images = extractImages(clean)
        let text = stripImages(clean)
        return ParsedContent(
            text: text,
            ctaButtons: buttons,
            plan: plan,
            followups: followups,
            images: images,
            shopping: shopping,
            planJSON: planJSON,
            places: places,
            media: mediaResult.blocks,
            segments: replySegments(clean)
        )
    }

    // MARK: - Shopping decision (D1)

    /// Decodes the `[TAPPY_SHOPPING]` payload into its model.
    ///
    /// Reads only the CLOSED form: an unterminated block is a decision still arriving, and half a
    /// decision is not a decision. It never mutates the text — stripping remains the residue pass's
    /// job, so a payload that fails to decode still cannot reach the user.
    static func decodeShoppingDecision(_ content: String) -> ShoppingDecisionView? {
        guard let regex = regexCache.regex(#"\[TAPPY_SHOPPING\]([\s\S]*?)\[/TAPPY_SHOPPING\]"#) else { return nil }

        let range = NSRange(content.startIndex..., in: content)
        guard let m = regex.firstMatch(in: content, range: range),
              let bodyRange = Range(m.range(at: 1), in: content) else { return nil }

        let body = String(content[bodyRange]).trimmingCharacters(in: .whitespacesAndNewlines)
        guard let data = body.data(using: .utf8),
              let view = try? JSONDecoder().decode(ShoppingDecisionView.self, from: data),
              !view.entities.isEmpty // an empty decision is not a decision
        else { return nil }

        return view
    }

    // MARK: - Durable place cards ([TAPPY_PLACES])

    /// Pulls the durable place block out of the reply and returns the text WITHOUT it.
    ///
    /// Closed form first, then the bare form located by BRACE MATCHING — the same two-step every
    /// other structured marker uses here, for the same reason: the block's POSITION is not fixed,
    /// and `[CTA_BUTTONS]` really does follow it in production.
    ///
    /// 🔑 DECODE AND STRIP STAY INDEPENDENT. A payload that cannot be decoded still has its block
    /// removed, because a block we cannot understand is still a block the user must not read. A
    /// payload whose `items` is missing or empty yields NO places rather than an empty card, which
    /// is the answer Web's `parsePlacesMarker` gives — a turn cannot show a card on one platform
    /// and a blank frame on another.
    static func parsePlaces(_ content: String) -> (text: String, places: [PersistedPlace]) {
        let withTag = regexCache.regex(#"\[TAPPY_PLACES\]([\s\S]*?)\[/TAPPY_PLACES\]"#)
        let range = NSRange(content.startIndex..., in: content)

        var text: String
        var jsonStr: String?

        if let r = withTag, let m = r.firstMatch(in: content, range: range),
           let jsonRange = Range(m.range(at: 1), in: content) {
            jsonStr = String(content[jsonRange]).trimmingCharacters(in: .whitespacesAndNewlines)
            text = r.stringByReplacingMatches(in: content, range: range, withTemplate: "")
        } else if let span = findMarkerJson(content, "[TAPPY_PLACES]") {
            jsonStr = span.json.trimmingCharacters(in: .whitespacesAndNewlines)
            text = String(content[content.startIndex..<span.start]) + String(content[span.end...])
        } else {
            return (content, [])
        }

        // Any FURTHER block is stripped without rendering: only the first carries the turn's
        // decision, and a leftover second block would otherwise show as raw JSON.
        while let extra = findMarkerJson(text, "[TAPPY_PLACES]") {
            text = String(text[text.startIndex..<extra.start]) + String(text[extra.end...])
        }

        guard let body = jsonStr,
              let data = body.data(using: .utf8),
              let payload = try? JSONDecoder().decode(PlacesMarkerPayload.self, from: data),
              !payload.items.isEmpty
        else { return (text, []) }

        return (text, payload.items)
    }

    // MARK: - CTA Buttons

    /// Where a brace-matched marker payload sits inside the content.
    private struct MarkerSpan {
        let start: String.Index
        let end: String.Index
        let json: String
    }

    /// Locates the `{…}` payload that follows `marker` by matching braces — the Swift twin of web's
    /// `findMarkerJson` (ChatInterface.tsx) and Android's `findMarkerJson` (ChatResponse.kt).
    ///
    /// Brace matching rather than a regex because the block's POSITION is not fixed: another marker
    /// may follow it. Braces inside JSON strings are skipped and `\"` is honoured, so a `}` in a
    /// label or URL cannot end the scan early. Returns nil when the braces do not balance, which is
    /// a payload still arriving mid-stream — a normal outcome, not a corrupt stream.
    private static func findMarkerJson(_ content: String, _ marker: String) -> MarkerSpan? {
        guard let markerRange = content.range(of: marker, options: .caseInsensitive) else { return nil }

        var open = markerRange.upperBound
        while open < content.endIndex, content[open].isWhitespace { open = content.index(after: open) }
        guard open < content.endIndex, content[open] == "{" else { return nil }

        var depth = 0
        var inString = false
        var escaped = false
        var i = open
        while i < content.endIndex {
            let c = content[i]
            if escaped {
                escaped = false
            } else if inString {
                if c == "\\" { escaped = true } else if c == "\"" { inString = false }
            } else if c == "\"" {
                inString = true
            } else if c == "{" {
                depth += 1
            } else if c == "}" {
                depth -= 1
                if depth == 0 {
                    let end = content.index(after: i)
                    return MarkerSpan(start: markerRange.lowerBound, end: end, json: String(content[open..<end]))
                }
            }
            i = content.index(after: i)
        }
        return nil // payload still arriving — braces do not balance yet
    }

    static func parseCTA(_ content: String) -> (text: String, buttons: [CTAButton]) {
        // D2 FIX (P4-02). The bare form is located by BRACE MATCHING, not by an end-anchored regex.
        //
        // It used to be `\[CTA_BUTTONS\](\{[\s\S]*\})\s*$`. The model emits `[FOLLOWUPS]` AFTER the
        // CTA block and followups are stripped later in the chain, so at this point something still
        // trailed the block, `\s*$` could not match, and the buttons were silently LOST. On iOS the
        // block itself did not reach the user — `stripMarkerResidue`'s end-anchored pattern removed
        // it — but that pattern also deleted EVERY CHARACTER AFTER IT, so any prose the model wrote
        // following the CTA block disappeared too.
        //
        // Dropping the `$` is worse, not better: `\{[\s\S]*\}` runs greedily to the LAST brace in
        // the message and swallows trailing prose. Web settled on brace matching after hitting both
        // failures; Android and iOS now use the same algorithm, pinned by the shared fixtures in
        // shared/structured-content/marker-fixtures.json.
        let withTag = regexCache.regex(#"\[CTA_BUTTONS\]([\s\S]*?)\[/CTA_BUTTONS\]"#)
        let range = NSRange(content.startIndex..., in: content)

        var text: String
        var jsonStr: String?

        if let r = withTag, let m = r.firstMatch(in: content, range: range),
           let jsonRange = Range(m.range(at: 1), in: content) {
            jsonStr = String(content[jsonRange]).trimmingCharacters(in: .whitespaces)
            text = r.stringByReplacingMatches(in: content, range: range, withTemplate: "")
        } else if let span = findMarkerJson(content, "[CTA_BUTTONS]") {
            jsonStr = span.json.trimmingCharacters(in: .whitespaces)
            text = String(content[content.startIndex..<span.start]) + String(content[span.end...])
        } else {
            return (content, [])
        }

        // Any FURTHER block is stripped without rendering: only the first has ever produced
        // buttons, and a leftover second block would otherwise show as raw JSON.
        while let extra = findMarkerJson(text, "[CTA_BUTTONS]") {
            text = String(text[text.startIndex..<extra.start]) + String(text[extra.end...])
        }
        text = text.trimmingCharacters(in: .whitespacesAndNewlines)

        guard let json = jsonStr,
              let data = json.data(using: .utf8),
              let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
              let buttonsArr = obj["buttons"] as? [[String: Any]] else {
            return (text, [])
        }

        let buttons = buttonsArr.compactMap { dict -> CTAButton? in
            guard let label = dict["label"] as? String,
                  let type = dict["type"] as? String,
                  let url = dict["url"] as? String else { return nil }
            // Web parity: a button the Web would drop is dropped here too (see `isAllowedCTAURL`).
            guard isAllowedCTAURL(url) else { return nil }
            // Owner 01/11: a button to another AI product's page is not shown.
            guard !AiSourcePolicy.isAiProductSource(url) else { return nil }
            let primary = dict["primary"] as? Bool ?? false
            return CTAButton(label: label, type: type, url: url, primary: primary)
        }

        return (text, buttons)
    }

    /// Which CTA button URLs may be shown and opened. A direct port of the filter in Web `parseCTA`
    /// (`src/lib/structuredContent/parseCta.ts`, Web commits bb09167 / 4601184, present in the Web final a43948d):
    /// a button is a link to `http(s)`, a phone / mail link (`tel:`, `mailto:`) or a same-site path
    /// (`/…`, but not `//…` or `/\…`) — never `javascript:`, `data:` or any other scheme — and the URL carries no
    /// whitespace or control character (`[\u0000- \u007f]`, tested after a trim). Matching is case-insensitive.
    static func isAllowedCTAURL(_ raw: String) -> Bool {
        let t = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !t.isEmpty else { return false }
        if t.unicodeScalars.contains(where: { $0.value <= 0x20 || $0.value == 0x7f }) { return false }
        let lower = t.lowercased()
        if lower.hasPrefix("https://") || lower.hasPrefix("http://") || lower.hasPrefix("tel:") || lower.hasPrefix("mailto:") {
            return true
        }
        if t.hasPrefix("/") {
            let next = t.dropFirst().first
            return next != "/" && next != "\\"
        }
        return false
    }

    /// The address a CTA button may OPEN: the web's policy (`isAllowedCTAURL`) narrowed to what a phone opens from a chat — http(s)
    /// (never another AI product's page), `tel:` and `mailto:`. A same-site path is not opened from here, and `javascript:`, `intent:`,
    /// `file:`, `itms-apps:` and every other scheme never are.
    static func ctaOpenURL(_ raw: String) -> URL? {
        guard isAllowedCTAURL(raw) else { return nil }
        let t = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        let lower = t.lowercased()
        if lower.hasPrefix("tel:") || lower.hasPrefix("mailto:") { return URL(string: t) }
        return safeWebURL(t)
    }

    // MARK: - Trip Plan

    static func parsePlan(_ content: String) -> (text: String, plan: TappyPlan?) {
        let (text, plan, _) = parsePlanBlock(content)
        return (text, plan)
    }

    /// `parsePlan`, plus the block itself — kept verbatim for the share (see `ParsedContent.planJSON`).
    static func parsePlanBlock(_ content: String) -> (text: String, plan: TappyPlan?, planJSON: String?) {
        guard let regex = regexCache.regex(#"\[TAPPY_PLAN\]([\s\S]*?)\[/TAPPY_PLAN\]"#) else {
            return (content, nil, nil)
        }
        let range = NSRange(content.startIndex..., in: content)
        guard let m = regex.firstMatch(in: content, range: range),
              let jsonRange = Range(m.range(at: 1), in: content) else {
            return (content, nil, nil)
        }

        let text = regex.stringByReplacingMatches(in: content, range: range, withTemplate: "").trimmingCharacters(in: .whitespacesAndNewlines)
        let jsonStr = String(content[jsonRange]).trimmingCharacters(in: .whitespacesAndNewlines)

        guard let data = jsonStr.data(using: .utf8),
              let plan = try? JSONDecoder().decode(TappyPlan.self, from: data),
              !plan.days.isEmpty else {
            return (text, nil, nil)
        }
        // The decoder cannot keep the order the server wrote the cost lines in; the raw block can.
        return (text, plan.withCostLinesOrdered(byRawJSON: jsonStr), jsonStr)
    }

    // MARK: - Follow-up suggestions

    static func parseFollowups(_ content: String) -> (text: String, followups: [String]) {
        guard let regex = regexCache.regex(#"\[FOLLOWUPS\]([^\n]*?)(?:\[/FOLLOWUPS\]|\n|$)"#) else {
            return (content, [])
        }
        let range = NSRange(content.startIndex..., in: content)
        var followups: [String] = []
        var text = content

        if let m = regex.firstMatch(in: content, range: range),
           let innerRange = Range(m.range(at: 1), in: content) {
            let inner = String(content[innerRange])
            followups = inner.components(separatedBy: "|")
                .map { $0.trimmingCharacters(in: .whitespaces) }
                .filter { !$0.isEmpty }
            if followups.count > 3 { followups = Array(followups.prefix(3)) }
            text = regex.stringByReplacingMatches(in: content, range: range, withTemplate: "")
        }

        // Strip stray/orphan markers
        if let orphan = regexCache.regex(#"\[/?FOLLOWUPS\]"#) {
            text = orphan.stringByReplacingMatches(in: text, range: NSRange(text.startIndex..., in: text), withTemplate: "")
        }
        return (text.trimmingCharacters(in: .whitespacesAndNewlines), followups)
    }

    // MARK: - Marker residue (P0-1)

    /// Every marker block name the server can emit.
    ///
    /// ONE list, so "which markers exist" is a single fact rather than a property spread across
    /// four parse functions that each learned about markers at a different time. That drift is
    /// what produced this bug: `[TAPPY_SHOPPING]` was added server-side and taught to the web
    /// only, and iOS rendered its JSON as message body. When the server gains a marker, it is
    /// added here.
    ///
    /// Phase K: `TAPPY_MEDIA` (news pictures / Wikipedia subject card, persisted with the message
    /// behind CONSULT_V3 / TAPPY_ANSWER_V4) and the model's control lines `TAPPY_TASK` /
    /// `TAPPY_RANK` (removed server-side, dropped here again as a backstop). Nothing renders
    /// them yet; what matters is that their raw JSON never reaches a user.
    static let markerNames = [
        "TAPPY_PLAN", "CTA_BUTTONS", "FOLLOWUPS", "TAPPY_SHOPPING", "TAPPY_PLACES", "TAPPY_ASK",
        "TAPPY_MEDIA", "TAPPY_TASK", "TAPPY_RANK", "TAPPY_FUTURE",
    ]

    /// Removes every marker block the decode steps did not consume.
    ///
    /// Runs AFTER parsePlan / parseCTA / parseFollowups, so each of those has already taken the
    /// block it understands; what is left here is residue, and residue must never render.
    ///
    /// Three shapes per marker, because one is not enough — the lesson `[CTA_BUTTONS]` taught
    /// and `[TAPPY_SHOPPING]` repeated:
    ///
    ///   closed        a whole block nothing claimed (a second CTA block, or the shopping block,
    ///                 which iOS decodes into nothing: the decision CARD is V3 UX/UI work, but the
    ///                 JSON must not reach the user in the meantime).
    ///   unterminated  a block whose closing tag never arrived. Reachable, not defensive: a
    ///                 planning turn runs at maxTokens 4096 and the rulebook tells the model not
    ///                 to shorten a plan, so a reply that stops at finishReason "length" ends
    ///                 mid-JSON. END-ANCHORED on purpose — a mid-text open tag falls through to
    ///                 the orphan strip instead of swallowing the rest of the reply.
    ///   orphan        a lone opening or closing tag whose partner was consumed upstream.
    static func stripMarkerResidue(_ content: String) -> String {
        var text = content
        for name in markerNames {
            let patterns = [
                #"\[\#(name)\][\s\S]*?\[/\#(name)\]"#,
                #"\[\#(name)\][\s\S]*$"#,
                #"\[/?\#(name)\]"#,
            ]
            for pattern in patterns {
                guard let regex = regexCache.regex(pattern) else { continue }
                text = regex.stringByReplacingMatches(
                    in: text,
                    range: NSRange(text.startIndex..., in: text),
                    withTemplate: ""
                )
            }
        }
        return text.trimmingCharacters(in: .whitespacesAndNewlines)
    }

    // MARK: - Extract markdown images

    /// A markdown image: its address may hold one level of brackets ("…/Foo_(bar).jpg") — the first ")" is not its end — and
    /// every http(s) image is removed from the text, but only an https one is drawn (`extractImages`).
    private static let imageSyntax = #"!\[([^\]]*)\]\((https?://(?:[^()\s]|\([^()\s]*\))+)\)"#

    static func extractImages(_ content: String) -> [ParsedImage] {
        guard let regex = regexCache.regex(imageSyntax) else {
            return []
        }
        let range = NSRange(content.startIndex..., in: content)
        var images: [ParsedImage] = []
        regex.enumerateMatches(in: content, range: range) { match, _, _ in
            guard let m = match,
                  let altRange = Range(m.range(at: 1), in: content),
                  let urlRange = Range(m.range(at: 2), in: content) else { return }
            let url = String(content[urlRange])
            // only https is drawn (an http picture is dropped, never left in the text), and never a picture a page of another
            // AI product serves (owner 01/11)
            // 02/12: also a public host, no credentials, no query string (data can leave in it) — `safeModelImageURL`
            if safeModelImageURL(url) == nil { return }
            images.append(ParsedImage(alt: String(content[altRange]), url: url))
        }
        return images
    }

    // MARK: - Strip markdown images

    static func stripImages(_ content: String) -> String {
        guard let regex = regexCache.regex(imageSyntax) else {
            return content
        }
        let range = NSRange(content.startIndex..., in: content)
        // The picture is drawn by the image strip; its alt text is not a caption, so it must not be left behind as a stray line.
        let result = regex.stringByReplacingMatches(in: content, range: range, withTemplate: "")
            .replacingOccurrences(of: #"\n{3,}"#, with: "\n\n", options: .regularExpression)
        return result.trimmingCharacters(in: .whitespacesAndNewlines)
    }

    // MARK: - Prose and pictures in the order written

    /// A text piece ready to show: no run of blank lines, no list mark left alone on its last line (the picture that followed it was the item's
    /// content), trimmed.
    private static func tidySegmentText(_ raw: String) -> String {
        var t = raw.replacingOccurrences(of: #"\n{3,}"#, with: "\n\n", options: .regularExpression)
            .trimmingCharacters(in: .whitespacesAndNewlines)
        var lines = t.components(separatedBy: "\n")
        if let last = lines.last, last.trimmingCharacters(in: .whitespaces).range(of: #"^(?:[-*+•>]|\d{1,3}[.)])$"#, options: .regularExpression) != nil {
            lines.removeLast()
            t = lines.joined(separator: "\n").trimmingCharacters(in: .whitespacesAndNewlines)
        }
        return t
    }

    /// The prose and the pictures in reading order: a picture sits between the words before and after it, and pictures with only blank space
    /// between them are one run. Same rules as `extractImages` for which picture is drawn (https only, never another AI product's page);
    /// a picture that is not drawn is removed from the text without breaking it.
    static func replySegments(_ content: String) -> [ReplySegment] {
        guard let regex = regexCache.regex(imageSyntax) else {
            let only = tidySegmentText(content)
            return only.isEmpty ? [] : [.text(only)]
        }
        let ns = content as NSString
        var out: [ReplySegment] = []
        var pending: [ParsedImage] = []
        var textBuf = ""
        func flushText() {
            let t = tidySegmentText(textBuf)
            if !t.isEmpty { out.append(.text(t)) }
            textBuf = ""
        }
        func flushImages() {
            if !pending.isEmpty { out.append(.images(pending)); pending = [] }
        }
        func addText(_ piece: String) {
            if !piece.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                flushImages()
                textBuf += piece
            } else if pending.isEmpty {
                textBuf += piece
            }
        }
        var at = 0
        for m in regex.matches(in: content, range: NSRange(location: 0, length: ns.length)) {
            addText(ns.substring(with: NSRange(location: at, length: m.range.location - at)))
            at = m.range.location + m.range.length
            let url = ns.substring(with: m.range(at: 2))
            if !url.lowercased().hasPrefix("https://") || AiSourcePolicy.isAiProductSource(url) { continue }
            flushText()
            pending.append(ParsedImage(alt: ns.substring(with: m.range(at: 1)), url: url))
        }
        addText(ns.substring(from: at))
        flushImages()
        flushText()
        return out
    }

    // MARK: - Parse place from internal_booking URL

    static func parsePlaceFromUrl(_ urlString: String) -> (placeId: String, name: String, address: String, type: String)? {
        guard let comps = URLComponents(string: urlString) else { return nil }
        let items = comps.queryItems ?? []
        let placeId = items.first(where: { $0.name == "placeId" })?.value ?? ""
        guard !placeId.isEmpty else { return nil }
        let name = items.first(where: { $0.name == "name" })?.value ?? ""
        let address = items.first(where: { $0.name == "address" })?.value ?? ""
        let type = items.first(where: { $0.name == "type" })?.value ?? ""
        return (placeId, name, address, type)
    }

    // MARK: - Detect first place name from text/buttons

    static func detectFirstPlaceName(text: String, buttons: [CTAButton]) -> String {
        if let booking = buttons.first(where: { $0.type == "internal_booking" }),
           let comps = URLComponents(string: booking.url),
           let name = comps.queryItems?.first(where: { $0.name == "name" })?.value, !name.isEmpty {
            return name
        }
        if let regex = regexCache.regex(#"\*\*([^*]{3,40})\*\*"#, []),
           let m = regex.firstMatch(in: text, range: NSRange(text.startIndex..., in: text)),
           let r = Range(m.range(at: 1), in: text) {
            return String(text[r])
        }
        return ""
    }

    // MARK: - Does the reply carry a place worth saving?

    /// A bold name that reads like a venue: followed, in the same paragraph, by a rating, an address or hours (web `replyHasSavablePlace`).
    private static let venueLine: NSRegularExpression? = regexCache.regex(
        #"\*\*[^*\n]{3,60}\*\*[^\n]{0,80}(?:⭐|★|đánh giá|reviews?|\d+\s*(?:đường|street|quận|q\.|phường|district)|\bmở\b|\bopen\b|\d{1,2}[:h]\d{2})"#)

    /// Web `replyHasSavablePlace`: a rendered place card, a maps / booking / internal-booking button, or — with no card — a bold name
    /// that reads like a venue. A bold phrase alone is not a place ("**cần check kỹ**" in a shopping checklist offered «Lưu địa điểm»),
    /// and neither is a button that only opens a shop or a link.
    static func replyHasSavablePlace(text: String, buttons: [CTAButton], hasPlaceCards: Bool) -> Bool {
        if hasPlaceCards { return true }
        if buttons.contains(where: { $0.type == "maps" || $0.type == "booking" || $0.type == "internal_booking" }) { return true }
        guard let venueLine else { return false }
        return venueLine.firstMatch(in: text, range: NSRange(text.startIndex..., in: text)) != nil
    }

    // MARK: - Markdown → AttributedString

    static func renderMarkdown(_ text: String) -> AttributedString {
        do {
            var options = AttributedString.MarkdownParsingOptions()
            options.interpretedSyntax = .inlineOnlyPreservingWhitespace
            var rendered = try AttributedString(markdown: text, options: options)
            // A link opens only as http(s) and never to another AI product's page; any other scheme keeps its label as plain text.
            let unsafe = rendered.runs.compactMap { run -> Range<AttributedString.Index>? in
                guard let link = run.link else { return nil }
                return safeWebURL(link.absoluteString) == nil ? run.range : nil
            }
            for range in unsafe { rendered[range].link = nil }
            // Mockup v206 «source pill»: a link whose label is short (a source name: «NVIDIA», «Britannica», «Wikipedia») is a tinted chip, not an
            // underlined blue word. A long link label (a sentence) keeps the plain link look. One rule, every answer.
            let pills = rendered.runs.compactMap { run -> Range<AttributedString.Index>? in
                guard run.link != nil else { return nil }
                let label = String(rendered[run.range].characters).trimmingCharacters(in: .whitespacesAndNewlines)
                return label.count <= 26 && label.split(separator: " ").count <= 3 ? run.range : nil
            }
            for range in pills {
                rendered[range].backgroundColor = Color(red: 0.22, green: 0.74, blue: 0.97).opacity(0.16)
                rendered[range].underlineStyle = nil
            }
            return rendered
        } catch {
            return AttributedString(text)
        }
    }
}
