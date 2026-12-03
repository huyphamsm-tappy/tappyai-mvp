import Foundation

// ─────────────────────────────────────────────────────────────────────────────
// TWO PLACE PAYLOADS, DELIBERATELY DIFFERENT. Swift mirrors of the server's
// `PersistedRecommendation` (src/lib/recommendation/marker.ts) and `LivePlace`
// (src/lib/recommendation/liveView.ts), and of Android's `PlacesMarkerView.kt` /
// `PlacesLiveView.kt`.
//
//   `8:` annotation  → the LIVE card. Richer (categories, trade-offs, reference prices, hotel
//                      class), and NEVER stored: the chat saves `{role, content}` only, so it is
//                      gone on reload. Because it is not storage, no provider storage term applies
//                      to it — which is why it may carry the Google-sourced name, rating and hours
//                      that the durable payload has to drop.
//   `[TAPPY_PLACES]` → the DURABLE card. Rides in the message TEXT, the only channel that survives
//                      a save/reload round trip, and therefore the one bound by those terms.
//
// So a live card being richer than the card the same turn leaves behind after a reload is the
// designed outcome, not a defect — and the fix for the durable one is never to copy this payload
// into storage, nor to re-fetch on reload.
//
// Nothing here re-derives anything: every field is read straight from the server's projection.
// ─────────────────────────────────────────────────────────────────────────────

// MARK: - Commerce facts (CCP)

/// The Commerce Capability Platform's facts on an action it resolved (web `CommerceActionFacts`,
/// src/lib/recommendation/actions.ts; Android `LiveCommerceFacts`). Present only on a commerce
/// handoff. Nothing here is re-derived: the merchant, the depth the URL lands at, the login
/// boundary and the opaque ids the handoff beacon reports are all the server's.
///
/// 🚨 THE URL IS NOT HERE, AND THE MODEL NEVER WROTE IT. The action's `url` is the one CCP
/// validated — the card opens it verbatim and reports `linkId` + `requestId`, never the URL.
struct LiveCommerceFacts: Codable, Equatable, Sendable {
    var linkId: String = ""
    var requestId: String = ""
    var providerId: String = ""
    /// L0–L5 the URL lands at for a guest.
    var depth: Int = 0
    var guestDepth: Int = 0
    var authRequiredAt: String = ""
    /// True when the merchant asks for a login BEFORE the landed step can be completed.
    var loginRequired: Bool = false
    /// `guest` · `merchant_login` · `app` — what the user meets after the tap.
    var handoff: String?
    var authenticatedDepth: Int?
    var freshnessType: String = ""
    var expiresAt: String?
    var tracked: Bool = false
    var capability: String?
    var primary: Bool = true
    /// Observed price / availability / schedule facts when a source stated them; never inferred.
    var facts: LiveCommerceObservedFacts?
}

struct LiveCommerceObservedFacts: Codable, Equatable, Sendable {
    var source: String = ""
    var retrievedAt: String = ""
    var expiresAt: String?
    var freshnessType: String = ""
    var price: LiveCommercePrice?
    var availability: String?
    var inventory: Int?
    var schedule: LiveCommerceSchedule?
}

struct LiveCommercePrice: Codable, Equatable, Sendable {
    var listPrice: Double?
    var salePrice: Double?
    var currency: String = "VND"
}

struct LiveCommerceSchedule: Codable, Equatable, Sendable {
    var date: String = ""
    var time: String?
}

// MARK: - Durable: [TAPPY_PLACES]

struct PersistedPlaceAction: Codable, Equatable, Sendable, Identifiable {
    var kind: String = ""
    /// `direct` vs `search` — the honesty field, so a label cannot overpromise.
    var urlKind: String = ""
    var url: String = ""
    /// The RESOLVED label key (`v3.action.purchaseLoginOn`, `v3.action.viewOn`, …), decided by the
    /// server's one label resolver and rendered here from the catalogue (`placeActionLabel`) —
    /// never re-derived on the device.
    var labelKey: String = ""
    var platform: String?
    var attributed: Bool?
    /// CCP facts for a commerce handoff (carried onto the card from the live view). Nil otherwise.
    var commerce: LiveCommerceFacts?

    var id: String { "\(kind)-\(url)" }
}

/// Why the server ranked a place where it did. Shown only when it said so.
struct PersistedPlaceReason: Codable, Equatable, Sendable {
    var attribute: String = ""
    var evidence: String = ""
    /// The numbers behind `evidence`, so the sentence is said in the reader's language (`ReasonText`). Absent in older blocks.
    var params: ReasonParams? = nil
}

struct PersistedPlace: Codable, Equatable, Sendable, Identifiable {
    var id: String = ""
    var domain: String = ""
    var kind: String = ""
    var rank: Int = 0
    var name: String?
    var image: String?
    var address: String?
    var rating: Double?
    var ratingCount: Int?
    var openingHours: String?
    var openNow: Bool?
    var phone: String?
    var priceLevel: Int?
    var distanceKm: Double?
    var shortlistPosition: Int?
    var recommended: Bool?
    var matchVerdict: String?
    var reasons: [PersistedPlaceReason] = []
    var actions: [PersistedPlaceAction] = []
}

/// The block envelope.
///
/// `v` IS READ BUT NOT ENFORCED. Web is the reference implementation and decodes any payload
/// carrying a non-empty `items`, whatever the version says — so gating on `v` here would mean a
/// server version bump silently blanked the card on iOS while web kept working. The shared fixture
/// `places-unknown-version` pins that, and unknown FIELDS are tolerated the same way, by
/// `JSONDecoder` ignoring keys the model does not declare.
struct PlacesMarkerPayload: Codable, Equatable, Sendable {
    var v: Int = 1
    var items: [PersistedPlace] = []
}

// MARK: - Live: the `8:` annotation

struct LivePlaceAction: Codable, Equatable, Sendable {
    var kind: String = ""
    var urlKind: String = ""
    var url: String = ""
    var labelKey: String = ""
    var platform: String?
    var attributed: Bool?
    /// CCP facts for a commerce handoff. Nil on every other action.
    var commerce: LiveCommerceFacts?
}

struct LivePlaceReason: Codable, Equatable, Sendable {
    var attribute: String = ""
    var evidence: String = ""
    var params: ReasonParams? = nil
}

struct LivePlace: Codable, Equatable, Sendable {
    var id: String = ""
    var domain: String = ""
    var kind: String = ""
    var name: String = ""
    var image: String?
    var address: String?
    var rating: Double?
    var ratingCount: Int?
    /// Hotel CLASS, 1-5 — never a guest rating. Carried separately so the card cannot confuse them.
    /// A real number: some hotels are 4.5 stars (web 2/12), and an Int read dropped them.
    var stars: Double?
    var openingHours: String?
    var openNow: Bool?
    var phone: String?
    var priceLevel: Int?
    /// A price seen in a search snippet. Weak evidence — the card labels it as reference.
    var priceSignal: String?
    /// The provider's OWN price band, verbatim ("100-200 N ₫") — structured, shown plainly.
    var priceRangeText: String?
    /// A stay's structured provider price (realtime layer) with platform and check time; read leniently, so a bad one never costs the card.
    var stayOffer: LenientStayOffer?
    var distanceKm: Double?
    var categories: [String] = []
    var flags: [String] = []
    var rank: Int = 0
    var shortlistPosition: Int?
    var recommended: Bool?
    var matchVerdict: String?
    var reasons: [LivePlaceReason] = []
    var tradeOff: LivePlaceReason?
    var actions: [LivePlaceAction] = []
}

/// How a hotel class is written: «4» for a whole class, «4.5» for a half one.
enum PlaceStars {
    static func text(_ stars: Double) -> String {
        stars.rounded() == stars ? String(Int(stars)) : String(stars)
    }
}

struct PlacesLiveView: Codable, Equatable, Sendable {
    var kind: String = ""
    var v: Int = 1
    var domain: String = ""
    /// Whether the engine actually RANKED this set. False when rows were retrieved but nothing in
    /// them was scoreable, so the order is the provider's and no position means anything.
    var ranked: Bool?
    var items: [LivePlace] = []
    var mapsSearchUrl: String?
    /// The ids of the places the MODEL named in its reply, pick first, in prose order (web `picked`).
    var picked: [String] = []
    /// How many cards sit above «Xem thêm»; nil renders every card.
    var shown: Int?
    /// The reply named venues and none matched a row — the order is the engine's, not the model's.
    var pickUnmatched: Bool = false
}

// A STORED place decision (a reopened conversation: `message.media`) is the live one cut down to the keys the server keeps (web answerMedia.ts):
// an action is only `{kind, url}`, a view has no `picked` / `pickUnmatched`, a card may lack any of the optional rows. The synthesized decoder
// requires every non-optional key, so a stored view failed whole and the cards never came back (owner UAT 03/12, build 381). These read every
// key leniently: a missing or odd one is its default, a bad card or action is dropped, the rest stays.

extension LivePlaceAction {
    enum CodingKeys: String, CodingKey { case kind, urlKind, url, labelKey, platform, attributed, commerce }
    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        kind = c.lenient(String.self, forKey: .kind, default: "")
        urlKind = c.lenient(String.self, forKey: .urlKind, default: "")
        url = c.lenient(String.self, forKey: .url, default: "")
        labelKey = c.lenient(String.self, forKey: .labelKey, default: "")
        platform = c.lenient(String.self, forKey: .platform)
        attributed = c.lenient(Bool.self, forKey: .attributed)
        commerce = c.lenient(LiveCommerceFacts.self, forKey: .commerce)
    }
}

extension LivePlaceReason {
    enum CodingKeys: String, CodingKey { case attribute, evidence, params }
    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        attribute = c.lenient(String.self, forKey: .attribute, default: "")
        evidence = c.lenient(String.self, forKey: .evidence, default: "")
        params = c.lenient(ReasonParams.self, forKey: .params)
    }
}

extension LivePlace {
    enum CodingKeys: String, CodingKey {
        case id, domain, kind, name, image, address, rating, ratingCount, stars, openingHours, openNow, phone, priceLevel, priceSignal
        case priceRangeText, stayOffer, distanceKm, categories, flags, rank, shortlistPosition, recommended, matchVerdict, reasons, tradeOff, actions
    }
    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = (try? c.requiredId(forKey: .id)) ?? ""
        domain = c.lenient(String.self, forKey: .domain, default: "")
        kind = c.lenient(String.self, forKey: .kind, default: "")
        name = c.lenient(String.self, forKey: .name, default: "")
        image = c.lenient(String.self, forKey: .image)
        address = c.lenient(String.self, forKey: .address)
        rating = c.lenientDouble(forKey: .rating)
        ratingCount = c.lenientInt(forKey: .ratingCount)
        stars = c.lenientDouble(forKey: .stars)
        openingHours = c.lenient(String.self, forKey: .openingHours)
        openNow = c.lenient(Bool.self, forKey: .openNow)
        phone = c.lenient(String.self, forKey: .phone)
        priceLevel = c.lenientInt(forKey: .priceLevel)
        priceSignal = c.lenient(String.self, forKey: .priceSignal)
        priceRangeText = c.lenient(String.self, forKey: .priceRangeText)
        stayOffer = c.lenient(LenientStayOffer.self, forKey: .stayOffer)
        distanceKm = c.lenientDouble(forKey: .distanceKm)
        categories = c.lossyArray(String.self, forKey: .categories)
        flags = c.lossyArray(String.self, forKey: .flags)
        rank = c.lenientInt(forKey: .rank) ?? 0
        shortlistPosition = c.lenientInt(forKey: .shortlistPosition)
        recommended = c.lenient(Bool.self, forKey: .recommended)
        matchVerdict = c.lenient(String.self, forKey: .matchVerdict)
        reasons = c.lossyArray(LivePlaceReason.self, forKey: .reasons)
        tradeOff = c.lenient(LivePlaceReason.self, forKey: .tradeOff)
        actions = c.lossyArray(LivePlaceAction.self, forKey: .actions)
    }
}

extension PlacesLiveView {
    enum CodingKeys: String, CodingKey { case kind, v, domain, ranked, items, mapsSearchUrl, picked, shown, pickUnmatched }
    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        kind = c.lenient(String.self, forKey: .kind, default: "")
        v = c.lenientInt(forKey: .v) ?? 1
        domain = c.lenient(String.self, forKey: .domain, default: "")
        ranked = c.lenient(Bool.self, forKey: .ranked)
        items = c.lossyArray(LivePlace.self, forKey: .items)
        mapsSearchUrl = c.lenient(String.self, forKey: .mapsSearchUrl)
        picked = c.lossyArray(String.self, forKey: .picked)
        shown = c.lenientInt(forKey: .shown)
        pickUnmatched = c.lenient(Bool.self, forKey: .pickUnmatched, default: false)
    }
}

extension PlacesLiveView {
    /// Web `placesRenderOrder`: the model's picks first, then the engine's order for the rest. Never mutates `items`.
    func renderOrder() -> [LivePlace] {
        let byId = Dictionary(items.map { ($0.id, $0) }, uniquingKeysWith: { first, _ in first })
        let first = picked.compactMap { byId[$0] }
        let seen = Set(first.map(\.id))
        return first + items.filter { !seen.contains($0.id) }
    }
}

/// The annotation's own type tag, verbatim from the server (`liveView.ts`). Checked before the
/// payload is used so a DIFFERENT annotation riding the same `8:` part can never be mistaken for a
/// place decision — the frame is shared, the kind is what identifies it.
let placesAnnotationKind = "tappy.places.v1"

// MARK: - What a card actually draws

/// ONE card, TWO payloads.
///
/// The live annotation and the durable marker are different projections of the same recommendation.
/// Rendering them through two views would guarantee they drifted — the live card gaining a row the
/// reloaded one never gets, or the two disagreeing about which place is "popular". So both are
/// mapped into this shape and there is exactly one card, on all three platforms.
///
/// Fields the durable payload cannot carry (a trade-off, a reference price, provider categories,
/// hotel class) are simply nil on that path, and every row is conditional, so the same card renders
/// the richer live version and the thinner stored one without a placeholder anywhere.
struct PlaceCardView: Equatable, Sendable, Identifiable {
    var id: String
    var name: String
    var rank: Int
    var image: String?
    var address: String?
    var rating: Double?
    var ratingCount: Int?
    var stars: Double?
    var openingHours: String?
    var openNow: Bool?
    var priceLevel: Int?
    var priceSignal: String?
    var distanceKm: Double?
    var categories: [String] = []
    var reasons: [String] = []
    var tradeOff: String?
    var actions: [PersistedPlaceAction] = []
    /// Provider amenity flags (`wifi`, `outdoorSeating`, `vegetarian`) — only the filter chips read them.
    var flags: [String] = []
    /// A stay's reference price from the realtime check (live card only; the durable block does not carry it).
    var stayOffer: LiveStayOffer? = nil
    /// The provider's OWN price band ("100-200 N ₫"), a structured field shown plainly (web `formatPriceBandText`); live card only.
    var priceRangeText: String? = nil
}

extension LivePlace {
    /// The LIVE projection → the card. Nothing is dropped that the card can show.
    func toCardView(lang: String = LocalizationManager.currentLanguageCode) -> PlaceCardView {
        PlaceCardView(
            id: id,
            name: name,
            rank: rank,
            image: image,
            address: address,
            rating: rating,
            ratingCount: ratingCount,
            stars: stars,
            openingHours: openingHours,
            openNow: openNow,
            priceLevel: priceLevel,
            priceSignal: priceSignal,
            distanceKm: distanceKm,
            categories: categories,
            reasons: ReasonText.list(reasons.map { ($0.attribute, $0.evidence, $0.params) }, lang: lang, hasRatingLine: rating != nil),
            tradeOff: tradeOff.flatMap {
                ReasonText.text(attribute: $0.attribute, evidence: $0.evidence, params: $0.params, lang: lang)
            }.flatMap { $0.isEmpty ? nil : $0 },
            actions: actions.map {
                PersistedPlaceAction(
                    kind: $0.kind, urlKind: $0.urlKind, url: $0.url,
                    labelKey: $0.labelKey, platform: $0.platform, attributed: $0.attributed,
                    commerce: $0.commerce
                )
            },
            flags: flags,
            stayOffer: stayOffer?.offer,
            priceRangeText: priceRangeText
        )
    }
}

extension PersistedPlace {
    /// The DURABLE projection → the same card.
    ///
    /// A place whose name the server could not persist (Google-sourced content) has nothing a
    /// reader could identify it by, so it yields nil and no card is drawn for it. That is a
    /// licensing outcome, not a gap to fill: the prose above still describes the place, and
    /// re-fetching to complete the card is exactly what the storage terms forbid.
    func toCardView(lang: String = LocalizationManager.currentLanguageCode) -> PlaceCardView? {
        guard let known = name?.trimmingCharacters(in: .whitespacesAndNewlines), !known.isEmpty else {
            return nil
        }
        return PlaceCardView(
            id: id,
            name: known,
            rank: rank,
            image: image,
            address: address,
            rating: rating,
            ratingCount: ratingCount,
            openingHours: openingHours,
            openNow: openNow,
            priceLevel: priceLevel,
            distanceKm: distanceKm,
            reasons: ReasonText.list(reasons.map { ($0.attribute, $0.evidence, $0.params) }, lang: lang, hasRatingLine: rating != nil),
            actions: actions
        )
    }
}

// MARK: - Tolerant decoding

// 🚨 SWIFT NEEDS THIS AND THE OTHER TWO PLATFORMS DO NOT.
//
// A synthesised `Decodable` calls `decode(_:forKey:)` for every non-optional property and THROWS
// when the key is absent — a default value does not rescue it. kotlinx.serialization honours
// defaults and JavaScript simply reads `undefined`, so a payload that omits a field decodes fine on
// Android and Web and would blank the card on iOS alone. That is exactly the drift the shared
// fixtures exist to catch (`places-unknown-fields`, `places-unknown-version`), and this is the
// repository's existing answer to it — see `ShoppingEntityView`.
//
// A field the server omitted must not fail the whole payload, and must never acquire a value:
// optionals stay nil, and only structural fields get a neutral fallback.
//
// Written in EXTENSIONS, not in the struct bodies, so the memberwise initialisers survive — a
// custom `init` in the body silently removes them, which `V3_IOS_VERIFICATION_PLAN.md §2.1` names
// as one of the two failures most likely to appear first on this platform.

extension PersistedPlaceAction {
    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        self.init(
            kind: (try? c.decode(String.self, forKey: .kind)) ?? "",
            urlKind: (try? c.decode(String.self, forKey: .urlKind)) ?? "",
            url: (try? c.decode(String.self, forKey: .url)) ?? "",
            labelKey: (try? c.decode(String.self, forKey: .labelKey)) ?? "",
            platform: try? c.decode(String.self, forKey: .platform),
            attributed: try? c.decode(Bool.self, forKey: .attributed),
            commerce: try? c.decode(LiveCommerceFacts.self, forKey: .commerce)
        )
    }
}

extension LiveCommerceFacts {
    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        self.init(
            linkId: (try? c.decode(String.self, forKey: .linkId)) ?? "",
            requestId: (try? c.decode(String.self, forKey: .requestId)) ?? "",
            providerId: (try? c.decode(String.self, forKey: .providerId)) ?? "",
            depth: (try? c.decode(Int.self, forKey: .depth)) ?? 0,
            guestDepth: (try? c.decode(Int.self, forKey: .guestDepth)) ?? 0,
            authRequiredAt: (try? c.decode(String.self, forKey: .authRequiredAt)) ?? "",
            loginRequired: (try? c.decode(Bool.self, forKey: .loginRequired)) ?? false,
            handoff: try? c.decode(String.self, forKey: .handoff),
            authenticatedDepth: try? c.decode(Int.self, forKey: .authenticatedDepth),
            freshnessType: (try? c.decode(String.self, forKey: .freshnessType)) ?? "",
            expiresAt: try? c.decode(String.self, forKey: .expiresAt),
            tracked: (try? c.decode(Bool.self, forKey: .tracked)) ?? false,
            capability: try? c.decode(String.self, forKey: .capability),
            primary: (try? c.decode(Bool.self, forKey: .primary)) ?? true,
            facts: try? c.decode(LiveCommerceObservedFacts.self, forKey: .facts)
        )
    }
}

extension LiveCommerceObservedFacts {
    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        self.init(
            source: (try? c.decode(String.self, forKey: .source)) ?? "",
            retrievedAt: (try? c.decode(String.self, forKey: .retrievedAt)) ?? "",
            expiresAt: try? c.decode(String.self, forKey: .expiresAt),
            freshnessType: (try? c.decode(String.self, forKey: .freshnessType)) ?? "",
            price: try? c.decode(LiveCommercePrice.self, forKey: .price),
            availability: try? c.decode(String.self, forKey: .availability),
            inventory: try? c.decode(Int.self, forKey: .inventory),
            schedule: try? c.decode(LiveCommerceSchedule.self, forKey: .schedule)
        )
    }
}

extension LiveCommercePrice {
    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        self.init(
            listPrice: try? c.decode(Double.self, forKey: .listPrice),
            salePrice: try? c.decode(Double.self, forKey: .salePrice),
            currency: (try? c.decode(String.self, forKey: .currency)) ?? "VND"
        )
    }
}

extension LiveCommerceSchedule {
    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        self.init(
            date: (try? c.decode(String.self, forKey: .date)) ?? "",
            time: try? c.decode(String.self, forKey: .time)
        )
    }
}

extension PersistedPlaceReason {
    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        self.init(
            attribute: (try? c.decode(String.self, forKey: .attribute)) ?? "",
            evidence: (try? c.decode(String.self, forKey: .evidence)) ?? "",
            params: try? c.decode(ReasonParams.self, forKey: .params)
        )
    }
}

extension PersistedPlace {
    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        self.init(
            id: (try? c.decode(String.self, forKey: .id)) ?? "",
            domain: (try? c.decode(String.self, forKey: .domain)) ?? "",
            kind: (try? c.decode(String.self, forKey: .kind)) ?? "",
            rank: (try? c.decode(Int.self, forKey: .rank)) ?? 0,
            name: try? c.decode(String.self, forKey: .name),
            image: try? c.decode(String.self, forKey: .image),
            address: try? c.decode(String.self, forKey: .address),
            rating: try? c.decode(Double.self, forKey: .rating),
            ratingCount: try? c.decode(Int.self, forKey: .ratingCount),
            openingHours: try? c.decode(String.self, forKey: .openingHours),
            openNow: try? c.decode(Bool.self, forKey: .openNow),
            phone: try? c.decode(String.self, forKey: .phone),
            priceLevel: try? c.decode(Int.self, forKey: .priceLevel),
            distanceKm: try? c.decode(Double.self, forKey: .distanceKm),
            shortlistPosition: try? c.decode(Int.self, forKey: .shortlistPosition),
            recommended: try? c.decode(Bool.self, forKey: .recommended),
            matchVerdict: try? c.decode(String.self, forKey: .matchVerdict),
            reasons: c.lossyArray(PersistedPlaceReason.self, forKey: .reasons),
            actions: c.lossyArray(PersistedPlaceAction.self, forKey: .actions)
        )
    }
}

extension PlacesMarkerPayload {
    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        self.init(
            v: (try? c.decode(Int.self, forKey: .v)) ?? 1,
            items: c.lossyArray(PersistedPlace.self, forKey: .items)
        )
    }
}

extension LivePlaceAction {
    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        self.init(
            kind: (try? c.decode(String.self, forKey: .kind)) ?? "",
            urlKind: (try? c.decode(String.self, forKey: .urlKind)) ?? "",
            url: (try? c.decode(String.self, forKey: .url)) ?? "",
            labelKey: (try? c.decode(String.self, forKey: .labelKey)) ?? "",
            platform: try? c.decode(String.self, forKey: .platform),
            attributed: try? c.decode(Bool.self, forKey: .attributed),
            commerce: try? c.decode(LiveCommerceFacts.self, forKey: .commerce)
        )
    }
}

extension LivePlaceReason {
    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        self.init(
            attribute: (try? c.decode(String.self, forKey: .attribute)) ?? "",
            evidence: (try? c.decode(String.self, forKey: .evidence)) ?? "",
            params: try? c.decode(ReasonParams.self, forKey: .params)
        )
    }
}

extension LivePlace {
    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        self.init(
            id: (try? c.decode(String.self, forKey: .id)) ?? "",
            domain: (try? c.decode(String.self, forKey: .domain)) ?? "",
            kind: (try? c.decode(String.self, forKey: .kind)) ?? "",
            name: (try? c.decode(String.self, forKey: .name)) ?? "",
            image: try? c.decode(String.self, forKey: .image),
            address: try? c.decode(String.self, forKey: .address),
            rating: try? c.decode(Double.self, forKey: .rating),
            ratingCount: try? c.decode(Int.self, forKey: .ratingCount),
            stars: try? c.decode(Double.self, forKey: .stars),
            openingHours: try? c.decode(String.self, forKey: .openingHours),
            openNow: try? c.decode(Bool.self, forKey: .openNow),
            phone: try? c.decode(String.self, forKey: .phone),
            priceLevel: try? c.decode(Int.self, forKey: .priceLevel),
            priceSignal: try? c.decode(String.self, forKey: .priceSignal),
            priceRangeText: try? c.decode(String.self, forKey: .priceRangeText),
            stayOffer: try? c.decode(LenientStayOffer.self, forKey: .stayOffer),
            distanceKm: try? c.decode(Double.self, forKey: .distanceKm),
            categories: c.lossyArray(String.self, forKey: .categories),
            flags: c.lossyArray(String.self, forKey: .flags),
            rank: (try? c.decode(Int.self, forKey: .rank)) ?? 0,
            shortlistPosition: try? c.decode(Int.self, forKey: .shortlistPosition),
            recommended: try? c.decode(Bool.self, forKey: .recommended),
            matchVerdict: try? c.decode(String.self, forKey: .matchVerdict),
            reasons: c.lossyArray(LivePlaceReason.self, forKey: .reasons),
            tradeOff: try? c.decode(LivePlaceReason.self, forKey: .tradeOff),
            actions: c.lossyArray(LivePlaceAction.self, forKey: .actions)
        )
    }
}

extension PlacesLiveView {
    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        self.init(
            kind: (try? c.decode(String.self, forKey: .kind)) ?? "",
            v: (try? c.decode(Int.self, forKey: .v)) ?? 1,
            domain: (try? c.decode(String.self, forKey: .domain)) ?? "",
            ranked: try? c.decode(Bool.self, forKey: .ranked),
            items: c.lossyArray(LivePlace.self, forKey: .items),
            mapsSearchUrl: try? c.decode(String.self, forKey: .mapsSearchUrl),
            picked: (try? c.decode([String].self, forKey: .picked)) ?? [],
            shown: try? c.decode(Int.self, forKey: .shown),
            pickUnmatched: (try? c.decode(Bool.self, forKey: .pickUnmatched)) ?? false
        )
    }
}
