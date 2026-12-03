import Foundation

// MARK: - Message

struct ChatMessage: Identifiable, Equatable, Sendable {
    let id: String
    let role: MessageRole
    var content: String
    var status: MessageStatus
    var toolInvocations: [ToolInvocation]
    /// The LIVE place decision for this turn, from the `8:` annotation.
    ///
    /// Session-only, and deliberately NOT part of `content`: the chat persists `{role, content}`,
    /// so this cannot survive a reload and is not meant to. A reopened conversation falls back to
    /// the durable `[TAPPY_PLACES]` block inside the text, which is what that block exists for.
    var livePlaces: PlacesLiveView?
    /// The same decision projected for the share artifact (`SharePlacesView(from:)`). In memory
    /// for the session; never persisted — Places data is live-only, and `persistConversation`
    /// sends `content` alone.
    var placesView: SharePlacesView? = nil
    /// The pictures and documents the person sent with this question (a user message), up to 5 pictures and 3 documents. In memory for the session,
    /// like the web's `experimental_attachments`: never part of `content`, never saved with the conversation (`persistConversation` sends `content` alone).
    var attachments: [ChatAttachment] = []
    /// The first of them (a question used to carry one).
    var attachment: ChatAttachment? { attachments.first }
    /// The Deep Research card of this reply (`tappy.research.v1`): plan, steps, source count and the cited sources. In memory for the
    /// session, like the web's annotations: never part of `content`, never saved (the server keeps the text alone). Nil on every other reply.
    var research: ResearchStatus? = nil
    /// The report's charts (`tappy.research_charts.v1`), drawn from figures the server checked. In memory only; empty on every other reply.
    var charts: [ResearchChart] = []
    /// The pictures that go under the answer's headings (`tappy.doc_media.v1`). Live only: in memory, never saved; empty on every other reply.
    var docMedia: [DocMediaItem] = []
    /// The emergency hotlines of this reply (`tappy.safety.v1`), drawn as a card with call buttons. In memory only; empty on every other reply.
    var safetyCards: [EmergencyCardItem] = []
    /// The blocks the model declared for this reply (`tappy.presentation.v1`): table, subject cards, gallery, questions, booking. In memory only.
    var presentation: PresentationFrame? = nil
    /// The pictures the server found for this reply's subject cards and gallery (`tappy.subject_images.v1`). In memory only.
    var subjectImages: SubjectImagesFrame? = nil
    /// A reply the server says is a REPORT (a reopened conversation: `document: {kind: "report", title, sourceCount}`), drawn as the report's
    /// summary card with the full page, like the one the same report had while it was written. Nil on every other reply.
    var reportDocument: ReportDocumentInfo? = nil
    /// The pictures and place cards of this reply as the server sent them (`tappy.doc_media.v1`, `tappy.subject_images.v1`, `tappy.places.v1`), kept
    /// so they are saved with the conversation and come back when it is reopened (web 6c060e3). The latest element of each kind; assistant replies only.
    var storedMedia: [JSONValue] = []

    /// Remembers one media element: it replaces the earlier one of its kind; an EMPTY place decision (`cleared: true`) only removes it.
    mutating func recordMedia(kind: String, value: JSONValue) {
        storedMedia.removeAll { $0.kind == kind }
        if case .object(let o) = value, case .bool(true)? = o["cleared"] { return }
        storedMedia.append(value)
    }

    init(id: String = UUID().uuidString, role: MessageRole, content: String,
         status: MessageStatus = .complete, toolInvocations: [ToolInvocation] = [],
         livePlaces: PlacesLiveView? = nil, attachment: ChatAttachment? = nil, attachments: [ChatAttachment] = []) {
        self.id = id
        self.role = role
        self.content = content
        self.status = status
        self.toolInvocations = toolInvocations
        self.livePlaces = livePlaces
        self.attachments = attachments.isEmpty ? [attachment].compactMap { $0 } : attachments
    }

    var isUser: Bool { role == .user }
    var isAssistant: Bool { role == .assistant }
}

enum MessageRole: String, Sendable, Codable {
    case user, assistant
}

enum MessageStatus: Equatable, Sendable {
    case sending
    case streaming
    case complete
    case failed
}

// MARK: - Tool invocations (rendered per Web behavior)

struct ToolInvocation: Equatable, Sendable, Identifiable {
    let id: String
    let toolName: String
    var state: ToolState

    enum ToolState: Equatable, Sendable {
        case calling
        case result(Data)
    }
}

// MARK: - Content parsing (matches Web's parseCTA / parsePlan / parseFollowups)

struct ParsedContent: Equatable, Sendable {
    let text: String
    let ctaButtons: [CTAButton]
    let plan: TappyPlan?
    let followups: [String]
    let images: [ParsedImage]
    /// D1 — the decoded shopping decision, or nil when the turn carried none.
    /// Defaulted so existing call sites that build a ParsedContent keep compiling unchanged.
    var shopping: ShoppingDecisionView? = nil
    /// The `[TAPPY_PLAN]` block VERBATIM (the JSON between the tags), present exactly when `plan`
    /// is. A plan SHARE sends this to `POST /api/plans/share` — the real payload the model emitted,
    /// including fields `TappyPlan` does not model (the wire `label`/`items`/`photo_url`), so the
    /// recipient's brochure is the whole plan. The server whitelists it before storing anything.
    var planJSON: String? = nil
    /// The DURABLE place cards carried by `[TAPPY_PLACES]`, best first. Empty on every turn that
    /// carried none — which today is every turn, because the server emits the block only when
    /// `EMIT_TAPPY_PLACES` is on. Parsing it now is what lets that flag be flipped without raw JSON
    /// reaching a user, which is how `[TAPPY_SHOPPING]` and `[CTA_BUTTONS]` both leaked before.
    var places: [PersistedPlace] = []
    /// `[TAPPY_MEDIA]` news pictures / Wikipedia subject cards, host-checked (`MediaBlocks`). Empty
    /// unless the server flags (CONSULT_V3 / ANSWER_V4) emit them.
    var media: [MediaBlock] = []
    /// The reply's prose in reading order with its `![alt](url)` pictures kept WHERE the model wrote them (`text` and `images` above are the
    /// older split: all the prose, then all the pictures). A text piece is clean prose; a run of pictures with only blank space between
    /// them is one `.images`. The same pictures as `images`, the same prose as `text`, only in order.
    var segments: [ReplySegment] = []
}

/// One piece of a reply's prose, in the order the model wrote it.
enum ReplySegment: Equatable, Sendable {
    case text(String)
    case images([ParsedImage])
}

struct ParsedImage: Equatable, Sendable, Identifiable {
    let alt: String
    let url: String
    var id: String { url }
}

struct CTAButton: Equatable, Sendable, Identifiable {
    let label: String
    let type: String
    let url: String
    let primary: Bool
    var id: String { "\(label)-\(url)" }
}

/// The `[TAPPY_PLAN]` block, in the shape the backend emits (the planning prompt in
/// `src/lib/ai/promptBuilder.ts`; web type `TappyPlan` in `src/components/TripPlanCard.tsx`;
/// Android `chat/ChatResponse.kt`):
///
///     {"type","title","people","budget_total","days":[{"label","items":[{"time","emoji",
///      "category","name","description","price","address","maps_link","booking_link",
///      "place_id","photo_url"}]}],"cost_breakdown":{…},"share_text","local_tips":[…]}
///
/// Required: `days`, and `items` on every day — a block without them does not decode, so a plan
/// in another shape can never turn into days with nothing in them. An item without a `name` is
/// dropped unless it has words (`description`), which then stand in for the name. Prices go through
/// `PlanPrice.amount`, like web `projectPlanPrices`: a sentinel such as "chưa có giá" is not a price.
struct TappyPlan: Equatable, Sendable, Decodable {
    let type: String?
    /// May be empty: the model usually writes one, but only `days` is validated server-side.
    let title: String
    let people: Int?
    let budgetTotal: String?
    let days: [PlanDay]
    /// The server's cost lines in the order it wrote them (web, Android). A decoder cannot see that order, so `ContentParser` restores it from the
    /// raw block with `withCostLinesOrdered(byRawJSON:)`; straight from a decoder the lines are sorted by key.
    private(set) var costBreakdown: [CostLine]?
    let shareText: String?
    let localTips: [LocalTip]?

    // ── Plan card v2 (ANDROID-REQUESTS R22, owner 29/09). All optional: a plan without them still
    //    draws, every image slot falling back to its area's gradient placeholder. ──
    /// "travel" | "hotel" | "flight" | "food" | "entertainment" | "shopping" | "spa".
    let domain: String?
    /// "Quy Nhơn, Bình Định" — the destination as the server wrote it, never derived here.
    let destination: String?
    /// "3 ngày · 2 đêm" / "Tối nay · 18:00–22:30".
    let duration: String?
    /// One or two lines under the title.
    let tagline: String?
    /// The STORED hero image key (`<mang>-<kieu>-N`, 16:9), resolved through the image manifest.
    let heroImage: String?
    /// The server's per-person figure; the app never divides.
    let budgetPerPerson: String?
    /// Up to 4 "Điểm nổi bật" tiles, each with its STORED image key.
    let highlights: [Highlight]?
    /// "Where to stay" (web `v206.trip.stays`): up to 3 hotels the turn's own lookups returned; the server fixed the price and the booking page.
    let stays: [Stay]?
    /// "What to try" (web `v206.trip.dishes`): up to 6 dishes; a venue, address and price appear only for a place the turn searched.
    let dishes: [Dish]?
    /// Plan v2 (web `planV2.ts`, `CONSULT_PLAN_V2`): who the plan is for, folded onto the plan by the server. Absent on a plan without it.
    let traveler: Traveler?
    /// Plan v2: what the plan took for granted because the person did not say, at most 4 (web `assumptions`).
    let assumptions: [String]?

    /// Plan v2 `traveler`: the party, the pace the plan is built for and what the person enjoys.
    struct Traveler: Equatable, Sendable {
        let party: String?
        let pace: String?
        let interests: [String]
    }

    /// One line of the cost block: the server's label and its amount (a number the server wrote is kept as text).
    struct CostLine: Equatable, Sendable {
        let key: String
        let value: String
    }

    /// A cost value as the server wrote it: text, or a bare number (turned into text). Anything else is nil and the line is dropped.
    private struct CostValue: Decodable, Sendable {
        let text: String?
        init(from decoder: Decoder) throws {
            guard let c = try? decoder.singleValueContainer() else { text = nil; return }
            if let s = try? c.decode(String.self) { text = s }
            else if let n = try? c.decode(Int64.self) { text = String(n) }
            else if let d = try? c.decode(Double.self) { text = String(d) }
            else { text = nil }
        }
    }

    /// The same plan with its cost lines in the order `raw` (the verbatim block) wrote them; a line the raw text does not name keeps its place
    /// after the named ones. Unchanged when there is nothing to reorder.
    func withCostLinesOrdered(byRawJSON raw: String) -> TappyPlan {
        guard let lines = costBreakdown, lines.count > 1 else { return self }
        let order = JSONKeyOrder.keys(ofTopLevel: "cost_breakdown", in: raw)
        guard !order.isEmpty else { return self }
        var rest = lines
        var ordered: [CostLine] = []
        for key in order {
            if let at = rest.firstIndex(where: { $0.key == key }) { ordered.append(rest.remove(at: at)) }
        }
        var copy = self
        copy.costBreakdown = ordered + rest
        return copy
    }

    struct Highlight: Equatable, Sendable, Decodable {
        let label: String
        /// A stored key (`diem-<loai>` or a hero key), never a URL.
        let image: String?
    }

    struct PlanDay: Equatable, Sendable, Decodable {
        /// "Ngày 1", "Tối nay"… Empty when the block has none; surfaces fall back to "Day N".
        let label: String
        let items: [PlanItem]
        /// "Khám phá thành phố biển" — the day's theme (plan card v2, optional).
        let title: String?

        private enum CodingKeys: String, CodingKey { case label, items, title }

        init(label: String, items: [PlanItem], title: String? = nil) {
            self.label = label
            self.items = items
            self.title = title
        }

        init(from decoder: Decoder) throws {
            let c = try decoder.container(keyedBy: CodingKeys.self)
            title = ((try? c.decodeIfPresent(String.self, forKey: .title)) ?? nil)?
                .trimmingCharacters(in: .whitespacesAndNewlines).nilIfEmpty
            label = ((try? c.decodeIfPresent(String.self, forKey: .label)) ?? nil)?
                .trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
            // Required: a day without `items` is not a plan day.
            items = try c.decode([Lossy<PlanItem>].self, forKey: .items).compactMap(\.value)
        }
    }

    struct PlanItem: Equatable, Sendable, Decodable {
        let time: String
        let emoji: String
        let category: String
        let name: String
        let description: String?
        let price: String?
        let address: String?
        let mapsLink: String?
        let bookingLink: String?
        let placeId: String?
        let photoUrl: String?
        /// Plan card v2: the STORED image key of this stop (`diem-<loai>`, 1:1), resolved via the manifest.
        /// The card draws the stop's own `photoUrl` (https only, as the web does) first, then this key's picture, then the area's placeholder.
        let image: String?

        private enum CodingKeys: String, CodingKey {
            case time, emoji, category, name, description, price, address, image
            case mapsLink = "maps_link", bookingLink = "booking_link"
            case placeId = "place_id", photoUrl = "photo_url"
        }

        init(from decoder: Decoder) throws {
            let c = try decoder.container(keyedBy: CodingKeys.self)
            func text(_ key: CodingKeys) -> String? {
                guard let raw = (try? c.decodeIfPresent(String.self, forKey: key)) ?? nil else { return nil }
                let v = raw.trimmingCharacters(in: .whitespacesAndNewlines)
                return v.isEmpty ? nil : v
            }
            // A stop needs a name OR words (the web shows a stop whose name is blank); with neither there is nothing to show.
            let words = text(.description)
            guard let name = text(.name) ?? (words == nil ? nil : "") else {
                throw DecodingError.keyNotFound(CodingKeys.name, .init(codingPath: c.codingPath,
                                                                       debugDescription: "plan item without a name or words"))
            }
            self.name = name
            time = text(.time) ?? ""
            emoji = text(.emoji) ?? ""
            category = text(.category) ?? ""
            description = words
            price = PlanPrice.amount(text(.price))
            address = text(.address)
            mapsLink = text(.mapsLink)
            bookingLink = text(.bookingLink)
            placeId = text(.placeId)
            photoUrl = text(.photoUrl)
            image = text(.image)
        }
    }

    /// Words the plan card may show: one line, no link, no protocol marker (the server's `planStaysDishes.ts` drops the same).
    static func cleanLine(_ raw: String?, max: Int) -> String? {
        guard let raw else { return nil }
        let folded = raw.unicodeScalars.map { $0.value < 0x20 || $0.value == 0x7f ? " " : String($0) }.joined()
        let t = folded.split(whereSeparator: { $0 == " " }).joined(separator: " ")
        let lower = t.lowercased()
        guard !t.isEmpty, !lower.contains("http://"), !lower.contains("https://"), !lower.contains("www."),
              !lower.contains("[tappy_"), !lower.contains("[/tappy_"), !lower.contains("[cta_"), !lower.contains("[followups")
        else { return nil }
        return String(t.prefix(max))
    }

    struct Stay: Equatable, Sendable, Decodable {
        let name: String
        let why: String?
        /// The nightly price the server took from the Agoda offer, as text ("1.200.000đ/đêm").
        let price: String?
        let address: String?
        /// `https` only; the server attaches the Agoda page of that hotel.
        let bookingLink: String?

        private enum CodingKeys: String, CodingKey { case name, why, price, address, bookingLink = "booking_link" }

        init(from decoder: Decoder) throws {
            let c = try decoder.container(keyedBy: CodingKeys.self)
            func line(_ key: CodingKeys, _ max: Int) -> String? {
                TappyPlan.cleanLine((try? c.decodeIfPresent(String.self, forKey: key)) ?? nil, max: max)
            }
            guard let name = line(.name, 80) else {
                throw DecodingError.keyNotFound(CodingKeys.name, .init(codingPath: c.codingPath, debugDescription: "stay without a name"))
            }
            self.name = name
            why = line(.why, 160)
            price = line(.price, 40)
            address = line(.address, 120)
            let link = ((try? c.decodeIfPresent(String.self, forKey: .bookingLink)) ?? nil)?.trimmingCharacters(in: .whitespacesAndNewlines)
            bookingLink = link.flatMap { $0.lowercased().hasPrefix("https://") && $0.count <= 1500 ? $0 : nil }
        }
    }

    struct Dish: Equatable, Sendable, Decodable {
        let dish: String
        let venue: String?
        let address: String?
        let price: String?
        let note: String?

        private enum CodingKeys: String, CodingKey { case dish, venue, address, price, note }

        init(from decoder: Decoder) throws {
            let c = try decoder.container(keyedBy: CodingKeys.self)
            func line(_ key: CodingKeys, _ max: Int) -> String? {
                TappyPlan.cleanLine((try? c.decodeIfPresent(String.self, forKey: key)) ?? nil, max: max)
            }
            guard let dish = line(.dish, 60) else {
                throw DecodingError.keyNotFound(CodingKeys.dish, .init(codingPath: c.codingPath, debugDescription: "dish without a name"))
            }
            self.dish = dish
            venue = line(.venue, 80)
            address = line(.address, 120)
            price = line(.price, 40)
            note = line(.note, 120)
        }
    }

    struct LocalTip: Equatable, Sendable, Decodable {
        let text: String
        /// "tool" | "general"
        let basis: String
        let place: String?
    }

    private enum CodingKeys: String, CodingKey {
        case type, title, people, days
        case budgetTotal = "budget_total", costBreakdown = "cost_breakdown"
        case shareText = "share_text", localTips = "local_tips"
        case domain, destination, duration, tagline, highlights, stays, dishes
        case traveler, assumptions
        case heroImage = "hero_image", budgetPerPerson = "budget_per_person"
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        // Required: the one field web `parsePlan` validates. Per DAY it is lossy: a malformed day
        // (no `items` array) is dropped and the rest of the plan still renders. A day whose `items`
        // is empty is well-formed and stays — the backend emits one (e.g. a trailing "Chi tiết chi
        // phí"). When EVERY day is malformed — a block in another shape — it is not a plan.
        let entries = try c.decode([Lossy<PlanDay>].self, forKey: .days)
        let decoded = entries.compactMap(\.value)
        guard entries.isEmpty || !decoded.isEmpty else {
            throw DecodingError.dataCorruptedError(forKey: .days, in: c, debugDescription: "no well-formed plan day")
        }
        days = decoded
        type = (try? c.decodeIfPresent(String.self, forKey: .type)) ?? nil
        title = ((try? c.decodeIfPresent(String.self, forKey: .title)) ?? nil)?
            .trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        let people = (try? c.decodeIfPresent(Int.self, forKey: .people)) ?? nil
        self.people = (people ?? 0) > 0 ? people : nil
        budgetTotal = PlanPrice.amount((try? c.decodeIfPresent(String.self, forKey: .budgetTotal)) ?? nil)
        // A numeric value is kept (as text) and one odd value costs only its own line, never the whole block.
        let rawLines = ((try? c.decodeIfPresent([String: CostValue].self, forKey: .costBreakdown)) ?? nil) ?? [:]
        let breakdown: [CostLine] = rawLines.keys.sorted().compactMap { key in
            PlanPrice.amount(rawLines[key]?.text).map { CostLine(key: key, value: $0) }
        }
        costBreakdown = breakdown.isEmpty ? nil : breakdown
        let share = ((try? c.decodeIfPresent(String.self, forKey: .shareText)) ?? nil)?
            .trimmingCharacters(in: .whitespacesAndNewlines)
        shareText = (share?.isEmpty ?? true) ? nil : share
        let tips: [Lossy<LocalTip>]? = (try? c.decodeIfPresent([Lossy<LocalTip>].self, forKey: .localTips)) ?? nil
        localTips = tips?.compactMap(\.value)

        // Plan card v2 — each optional and lenient: a wrong-typed field is absent, never a failed plan.
        func text(_ key: CodingKeys) -> String? {
            guard let raw = (try? c.decodeIfPresent(String.self, forKey: key)) ?? nil else { return nil }
            return raw.trimmingCharacters(in: .whitespacesAndNewlines).nilIfEmpty
        }
        domain = text(.domain)
        destination = text(.destination)
        duration = text(.duration)
        tagline = text(.tagline)
        heroImage = text(.heroImage)
        budgetPerPerson = PlanPrice.amount(text(.budgetPerPerson))
        let marked: [Lossy<Highlight>]? = (try? c.decodeIfPresent([Lossy<Highlight>].self, forKey: .highlights)) ?? nil
        highlights = marked?.compactMap(\.value)
        // Web: "where to stay" up to 3, "what to try" up to 6; one odd entry costs only itself.
        let stayRows: [Lossy<Stay>]? = (try? c.decodeIfPresent([Lossy<Stay>].self, forKey: .stays)) ?? nil
        let keptStays = Array((stayRows?.compactMap(\.value) ?? []).prefix(3))
        stays = keptStays.isEmpty ? nil : keptStays
        let dishRows: [Lossy<Dish>]? = (try? c.decodeIfPresent([Lossy<Dish>].self, forKey: .dishes)) ?? nil
        let keptDishes = Array((dishRows?.compactMap(\.value) ?? []).prefix(6))
        dishes = keptDishes.isEmpty ? nil : keptDishes
        // Plan v2: same rules as the web fold (`planV2.ts`): one line each, no link, no marker; a wrong-typed value is absent.
        let travelerRaw = (try? c.decodeIfPresent(RawTraveler.self, forKey: .traveler)) ?? nil
        let partyLine = TappyPlan.cleanLine(travelerRaw?.party, max: 80)
        let paceLine = TappyPlan.cleanLine(travelerRaw?.pace, max: 80)
        let interestLines = (travelerRaw?.interests ?? []).compactMap { TappyPlan.cleanLine($0, max: 40) }.prefix(5)
        traveler = (partyLine == nil && paceLine == nil && interestLines.isEmpty)
            ? nil
            : Traveler(party: partyLine, pace: paceLine, interests: Array(interestLines))
        let asmRaw = ((try? c.decodeIfPresent([String].self, forKey: .assumptions)) ?? nil) ?? []
        let asm = asmRaw.compactMap { TappyPlan.cleanLine($0, max: 100) }.prefix(4)
        assumptions = asm.isEmpty ? nil : Array(asm)
    }

    /// The raw `traveler` object as the server writes it; every field optional so a wrong type costs only that field.
    private struct RawTraveler: Decodable {
        let party: String?
        let pace: String?
        let interests: [String]?
    }

    /// Decodes an element or yields nil, so one malformed element does not sink the whole array.
    private struct Lossy<T: Decodable & Sendable>: Decodable, Sendable {
        let value: T?
        init(from decoder: Decoder) throws { value = try? T(from: decoder) }
    }
}

/// What the plan card shows beyond the days — the same pieces as web `TripPlanCard`.
enum PlanCardContent {
    /// "3 người · 2.500.000đ": people (only when more than one) and the budget, joined so a
    /// missing half leaves no dangling separator. Nil when neither exists.
    static func summary(_ plan: TappyPlan) -> String? {
        var parts: [String] = []
        if let people = plan.people, people > 1 {
            parts.append(String(format: NSLocalizedString("chat.plan.people", comment: ""), people))
        }
        if let budget = plan.budgetTotal { parts.append(budget) }
        return parts.isEmpty ? nil : parts.joined(separator: " · ")
    }

    /// Tips with text; a "tool" tip keeps its place, anything else is general advice.
    static func tips(_ plan: TappyPlan) -> [(place: String?, text: String)] {
        (plan.localTips ?? []).compactMap { tip in
            let text = tip.text.trimmingCharacters(in: .whitespacesAndNewlines)
            guard !text.isEmpty else { return nil }
            let place = tip.place?.trimmingCharacters(in: .whitespacesAndNewlines)
            return (tip.basis == "tool" && !(place ?? "").isEmpty ? place : nil, text)
        }
    }

    /// A Maps / booking link the card may open: http(s) with a host, else nil.
    static func link(_ raw: String?) -> URL? {
        guard let raw else { return nil }
        return safeWebURL(raw)
    }
}

/// A plan price is shown only when it IS a price — port of web `planAmount`
/// (`src/lib/plans/planPrice.ts`) and Android `PlanPrice.kt`. A value is kept when it has a digit
/// or says the thing is free; the model's "no price" sentinels are dropped, never rewritten.
enum PlanPrice {
    private static let noPrice = try! NSRegularExpression(
        pattern: #"chưa\s*có\s*giá|chưa\s*rõ\s*giá|không\s*rõ\s*giá|price\s*not\s*available|no\s*price|\bn/a\b|\bunknown\b"#,
        options: [.caseInsensitive])
    private static let free = try! NSRegularExpression(
        pattern: #"^(?:miễn\s*phí|free)(?!\p{L})"#, options: [.caseInsensitive])

    static func amount(_ raw: String?) -> String? {
        guard let v = raw?.trimmingCharacters(in: .whitespacesAndNewlines), !v.isEmpty else { return nil }
        let range = NSRange(v.startIndex..., in: v)
        if noPrice.firstMatch(in: v, range: range) != nil { return nil }
        if v.rangeOfCharacter(from: .decimalDigits) != nil { return v }
        if free.firstMatch(in: v, range: range) != nil { return v }
        return nil
    }
}

// MARK: - Conversation CRUD

struct Conversation: Decodable, Sendable, Identifiable {
    let id: String
    let title: String?
    let category: String?
    let messages: [ConversationMessage]

    struct ConversationMessage: Decodable, Sendable {
        let role: String
        let content: String
        /// The pictures of a question, with their signed links. Empty for every older message and for every reply.
        var attachments: [StoredAttachment] = []
        /// Set by the server on a reply that is a report (kind "report"); nil on every other message.
        var document: ReportDocumentInfo? = nil
        /// The stored pictures and place cards of a reply (`media`), as received.
        var media: [JSONValue] = []
    }
}

extension Conversation.ConversationMessage {
    enum CodingKeys: String, CodingKey { case role, content, attachments, document, media }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        role = try c.decode(String.self, forKey: .role)
        content = try c.decode(String.self, forKey: .content)
        attachments = c.lossyArray(StoredAttachment.self, forKey: .attachments)
        document = c.lenient(ReportDocumentInfo.self, forKey: .document)
        media = c.lossyArray(JSONValue.self, forKey: .media)
    }

    /// The message as the chat draws it: text, and its pictures (bytes absent, drawn from the signed link; a picture without a link is gone).
    func chatMessage(id: String) -> ChatMessage {
        let pictures = attachments.map { stored in
            ChatAttachment(kind: .image, name: stored.name ?? "photo.jpg", mime: stored.contentType ?? "image/jpeg", data: Data(),
                           remotePath: stored.path, remoteURL: stored.url.flatMap { URL(string: $0) }, isGone: stored.url == nil)
        }
        let shown = !pictures.isEmpty && MessagePayload.isAttachmentNote(content) ? "" : content
        var message = ChatMessage(id: id, role: MessageRole(rawValue: role) ?? .user, content: shown, attachments: pictures)
        if let document, document.isReport, message.role == .assistant { message.reportDocument = document }
        if message.role == .assistant {
            // The reply's saved pictures and place cards go through the readers the live stream uses, so a reopened answer draws the same cards.
            for element in media {
                guard let object = element.objectValue, let kind = element.kind else { continue }
                message.recordMedia(kind: kind, value: element)
                switch DataStreamLineParser.frame(forAnnotation: object) {
                case .docMedia(let items)?: message.docMedia = items
                case .subjectImages(let frame)?: message.subjectImages = frame
                case .places(let view)?: message.livePlaces = view
                case .presentation(let frame)?: message.presentation = frame
                default: break
                }
            }
        }
        return message
    }
}

/// Lenient: a conversation needs an id; a message that does not decode is dropped (one broken
/// turn must not make the whole history unopenable), and a POST answer without messages is fine.
extension Conversation {
    enum CodingKeys: String, CodingKey { case id, title, category, messages }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = try c.requiredId(forKey: .id)
        title = c.lenient(String.self, forKey: .title)
        category = c.lenient(String.self, forKey: .category)
        messages = c.lossyArray(ConversationMessage.self, forKey: .messages)
    }
}

struct SaveConversationRequest: Encodable, Sendable {
    let title: String
    let category: String
    let messages: [MessagePayload]
}

/// `PUT /api/conversations`. The server writes only the fields it is sent, so a save sends `messages` alone and a rename made elsewhere (the
/// web's history sidebar) survives; the web's own save does the same. `title` is for a caller that really renames.
struct UpdateConversationRequest: Encodable, Sendable {
    let id: String
    var title: String? = nil
    let messages: [MessagePayload]
}

/// One page of `GET /api/conversations`: the server answers the 40 most recent rows (`?before=<updated_at of the last row you have>` gives the
/// next, older page). A row that does not decode is dropped, but still counts as a row and still moves the cursor.
struct ConversationPage: Decodable, Sendable {
    /// The rows that decoded.
    let conversations: [Conversation]
    /// How many rows the server sent (decoded or not).
    let rowCount: Int
    /// The last row's `updated_at`, as the server wrote it: the cursor for the next page. Nil when the page is empty or the row has none.
    let lastUpdatedAt: String?

    private struct Row: Decodable {
        let conversation: Conversation?
        let updatedAt: String?
        private enum CodingKeys: String, CodingKey { case updatedAt = "updated_at" }
        init(from decoder: Decoder) throws {
            conversation = try? Conversation(from: decoder)
            updatedAt = (try? decoder.container(keyedBy: CodingKeys.self))?.lenient(String.self, forKey: .updatedAt)
        }
    }

    init(from decoder: Decoder) throws {
        let rows = ((try? [LossyElement<Row>](from: decoder)) ?? []).compactMap(\.value)
        conversations = rows.compactMap(\.conversation)
        rowCount = rows.count
        lastUpdatedAt = rows.last?.updatedAt
    }

    /// The cursor as the next request sends it. A `+00:00` offset becomes `Z`: a plus sign in a query reads as a space on the server and the
    /// request would be refused. Any other offset gives nil (paging stops rather than guess).
    static func cursor(from updatedAt: String?) -> String? {
        guard let raw = updatedAt?.trimmingCharacters(in: .whitespacesAndNewlines), !raw.isEmpty else { return nil }
        if raw.hasSuffix("+00:00") { return String(raw.dropLast(6)) + "Z" }
        return raw.contains("+") ? nil : raw
    }
}

struct MessagePayload: Encodable, Sendable {
    let role: String
    let content: String
    /// What the question carries beside its text. Only the chat request sends it (`ChatService.wireMessages`, as
    /// `experimental_attachments`); it is not a coding key, so a saved conversation holds the text alone.
    var attachments: [ChatAttachment] = []
    /// The pictures of this question the server holds (`attachments: [{path, contentType, name}]` in `PUT /api/conversations`): REFERENCES from
    /// `POST /api/chat-media`, never bytes or links. Omitted when there are none.
    var refs: [StoredAttachmentRef] = []
    /// The reply's pictures and place cards, as the server sent them: sent back on EVERY save (a save replaces the whole row, so a message
    /// without its `media` loses it). Omitted when there are none.
    var media: [JSONValue] = []

    private enum CodingKeys: String, CodingKey { case role, content, attachments, media }

    func encode(to encoder: Encoder) throws {
        var c = encoder.container(keyedBy: CodingKeys.self)
        try c.encode(role, forKey: .role)
        try c.encode(content, forKey: .content)
        if !refs.isEmpty { try c.encode(Array(refs.prefix(4)), forKey: .attachments) }
        if !media.isEmpty { try c.encode(media, forKey: .media) }
    }
}

/// A picture the server keeps for a saved question (the web release fd146e1): its place in the person's own folder, not its bytes.
struct StoredAttachmentRef: Encodable, Sendable, Equatable {
    let path: String
    let contentType: String
    let name: String
}

/// What the server tells about a stored reply that is a report (`GET /api/conversations`, web 76d6024): the text itself is unchanged.
struct ReportDocumentInfo: Decodable, Sendable, Equatable {
    let kind: String
    let title: String
    let sourceCount: Int

    private enum CodingKeys: String, CodingKey { case kind, title, sourceCount }
    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        kind = try c.decode(String.self, forKey: .kind)
        title = c.lenient(String.self, forKey: .title) ?? ""
        sourceCount = c.lenientInt(forKey: .sourceCount) ?? 0
    }
    var isReport: Bool { kind == "report" }
}

/// `POST /api/chat-media` answer: `{media: {path, type, contentType, width, height}}`. Only the path is used.
struct ChatMediaResponse: Decodable, Sendable {
    struct Media: Decodable, Sendable { let path: String }
    let media: Media
}

/// A picture of a saved question as `GET /api/conversations` returns it: the path, and a signed link (6 hours, new at every read) when the
/// picture still exists.
struct StoredAttachment: Decodable, Sendable {
    let path: String
    let contentType: String?
    let name: String?
    let url: String?
}

// MARK: - Tool hint mapping (matches Web TOOL_HINTS)

enum ToolHints {
    /// The tools a turn can run, by wire name (web `TOOL_HINTS` + the one-brain tools of `route.ts`). The WORDS are in the String
    /// Catalog (`chat.tool.<name>`); a tool not listed keeps the rotating wait hint.
    static let tools = [
        "search_places", "search_products", "get_weather", "get_gold_price", "get_flight_prices", "get_hotel_prices",
        "get_transport_options", "get_news", "web_search", "save_price_watch",
        // The one-brain tools: the model's own reading, forecast, arithmetic and extra thinking.
        "read_page", "think_deeper", "get_weather_forecast", "calculate",
    ]

    static func hint(for tool: String, locale: String) -> String? {
        guard tools.contains(tool) else { return nil }
        return ChatWelcome.text("chat.tool.\(tool)", language: locale)
    }

    /// The three hints that rotate while the reply has not started and no tool is named (web `THINK_HINTS`).
    static func waitHints(locale: String) -> [String] {
        (1...3).map { ChatWelcome.text("chat.think.\($0)", language: locale) }
    }
}
