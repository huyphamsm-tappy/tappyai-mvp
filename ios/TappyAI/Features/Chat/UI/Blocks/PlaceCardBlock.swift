import SwiftUI

/// PlaceCardBlock (mockup v206 `renderPlaceCard`): the one card for a restaurant, a stay, a shop, any place the server returns.
///
/// Cover picture with the category badge, the rating and the name on it; the status line; the «ĐẶC TRƯNG NỔI BẬT» box with the points that
/// belong to this place; the gold call to action; the Maps / Website / Call buttons; the review buttons. Every part is drawn only from what the
/// server sent: no picture → a compact header, no points → no box, no booking action → no gold button, no phone → no Call button.
struct PlaceCardBlock: View {
    let entry: AnswerBlockAssembly.PlaceEntry
    @Environment(\.savePlaceAction) private var savePlace
    @State private var saved = false

    private var place: PlaceCardView { entry.place }
    private var grouped: GroupedPlaceActions { groupPlaceActions(place.actions) }
    private var ordered: [PersistedPlaceAction] { grouped.ordered }

    /// The filled gold button: the first action when it finishes a plan (order, book, buy).
    private var lead: PersistedPlaceAction? {
        // A keyword search on a delivery/booking platform (a «Tìm trên GrabFood» for a venue that is not on it) is not a booking of THIS place:
        // never the gold button (owner UAT 05/12). Only a direct link (a product, a venue page) may lead.
        guard let first = ordered.first, PlaceActionStyle.isLead(kind: first.kind), first.urlKind != "search" else { return nil }
        return first
    }

    /// The hotel's own booking page from the provider's price check: a gold «Đặt phòng» on each hotel card (the web's per-card booking button).
    private var stayBookURL: URL? {
        guard lead == nil, let raw = place.stayOffer?.url else { return nil }
        return safeWebURL(raw)
    }

    private var maps: PersistedPlaceAction? { ordered.first { $0.kind == "maps" || $0.kind == "directions" } }
    private var call: PersistedPlaceAction? { ordered.first { $0.kind == "call" } }
    private var website: PersistedPlaceAction? {
        ordered.first { $0.id != lead?.id && !["maps", "directions", "call", "review", "social"].contains($0.kind) && !PlaceActionStyle.isLead(kind: $0.kind) }
    }
    /// A review button only when the server vouches that the link belongs to THIS place (`attributed`). A review action that is just a keyword
    /// search on a platform («Link review», «Review trên TikTok») returned other people's clips, so it is not drawn (owner UAT 05/12).
    /// A «social» link (the place's own page) is a direct link, kept.
    private var reviews: [PersistedPlaceAction] {
        ordered.filter { ($0.kind == "review" && $0.attributed == true) || ($0.kind == "social" && $0.urlKind != "search") }
    }
    /// Booking-type actions beyond the gold one (rare); drawn as full-width outline buttons so none is lost.
    private var moreBooks: [PersistedPlaceAction] { ordered.filter { PlaceActionStyle.isLead(kind: $0.kind) && $0.id != lead?.id } }

    private func title(for action: PersistedPlaceAction) -> String {
        if action.commerce == nil { return placeActionSpec(action).text }
        return placeActionLabel(labelKey: action.labelKey, urlKind: action.urlKind, platform: action.platform).text
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            header
            VStack(alignment: .leading, spacing: Spacing.sm) {
                if let status = statusLine { statusRow(status) }
                if let offer = place.stayOffer, let line = StayOfferLine.text(offer, lang: LocalizationManager.currentLanguageCode) {
                    Text(line).font(.footnote.weight(.semibold)).foregroundStyle(BlockTheme.text)
                        .fixedSize(horizontal: false, vertical: true)
                        .accessibilityIdentifier("place-stay-offer")
                }
                if let band = PriceBand.format(place.priceRangeText, lang: LocalizationManager.currentLanguageCode) {
                    Text(band).font(.footnote).foregroundStyle(BlockTheme.muted)
                }
                if !shownPoints.isEmpty { highlights }
                if let lead { goldButton(lead) }
                if let url = stayBookURL, let offer = place.stayOffer { stayButton(url, platform: offer.platform) }
                ForEach(moreBooks) { outlineButton($0) }
                utilityRow
                if !reviews.isEmpty {
                    // The mockup's review row: two to a line (one alone takes the line).
                    LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: Spacing.xs), count: min(reviews.count, 2)), spacing: Spacing.xs) {
                        ForEach(reviews) { outlineButton($0, symbol: PlaceActionStyle.icon(kind: $0.kind)) }
                    }
                }
            }
            .padding(Spacing.sm)
        }
        .blockCard()
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier("place-card-block")
        .onAppear {
            // «commerce action rendered», once per card appearance (the distinction the web keeps).
            let sink = DIContainer.shared.resolve(CommerceEventSink.self)
            for a in ordered { if let c = a.commerce { CommerceHandoffReporter.rendered(c, sink: sink) } }
        }
    }

    // MARK: Header

    private var coverURL: URL? { place.image.flatMap { $0.isEmpty ? nil : safeWebURL($0) } }

    @ViewBuilder private var header: some View {
        if let url = coverURL {
            ZStack(alignment: .bottomLeading) {
                // The picture is an OVERLAY of a clear box that takes exactly the card's width: a wide photo filling the frame used to push the whole
                // card past the screen edge (owner UAT 06/12: the second hotel card cut on the right).
                Color.clear
                    .frame(maxWidth: .infinity).frame(height: 156)
                    .overlay {
                        AsyncImage(url: url) { phase in
                            switch phase {
                            case .success(let image):
                                image.resizable().aspectRatio(contentMode: .fill)
                            default:
                                LinearGradient(colors: [BlockTheme.blue.opacity(0.55), BlockTheme.inner], startPoint: .topLeading, endPoint: .bottomTrailing)
                            }
                        }
                    }
                    .clipped()
                LinearGradient(colors: [.clear, Color.black.opacity(0.78)], startPoint: .center, endPoint: .bottom)
                HStack(alignment: .top) {
                    if let badge = badgeText { badgeView(badge) }
                    Spacer(minLength: 0)
                    if let rating = ratingText { ratingPill(rating) }
                }
                .padding(Spacing.xs)
                .frame(maxHeight: .infinity, alignment: .top)
                VStack(alignment: .leading, spacing: 2) {
                    nameText(color: .white)
                    if let address = addressText {
                        Text(address).font(.caption).foregroundStyle(Color.white.opacity(0.85)).lineLimit(2)
                    }
                }
                .padding(Spacing.sm)
            }
            .frame(height: 156)
            .clipped()
            .accessibilityElement(children: .combine)
        } else {
            VStack(alignment: .leading, spacing: 6) {
                HStack(alignment: .center) {
                    if let badge = badgeText { badgeView(badge) }
                    Spacer(minLength: 0)
                    if let rating = ratingText { ratingPill(rating) }
                }
                nameText(color: BlockTheme.text)
                if let address = addressText {
                    Text(address).font(.footnote).foregroundStyle(BlockTheme.muted).fixedSize(horizontal: false, vertical: true)
                }
            }
            .padding(Spacing.sm)
            .frame(maxWidth: .infinity, alignment: .leading)
        }
    }

    private func nameText(color: Color) -> some View {
        HStack(alignment: .firstTextBaseline, spacing: 4) {
            Text(place.name).font(.system(size: 18, weight: .bold)).foregroundStyle(color)
                .fixedSize(horizontal: false, vertical: true)
            Image(systemName: "arrow.up.right").font(.system(size: 11, weight: .bold)).foregroundStyle(color.opacity(0.8)).accessibilityHidden(true)
        }
    }

    private var badgeText: String? {
        let first = place.categories.first?.trimmingCharacters(in: .whitespacesAndNewlines)
        return (first?.isEmpty ?? true) ? nil : first
    }

    private var addressText: String? {
        let a = place.address?.trimmingCharacters(in: .whitespacesAndNewlines)
        return (a?.isEmpty ?? true) ? nil : a
    }

    /// «4,6 (1,2k)»: the guest rating with its count; a hotel's class only when there is no guest rating.
    private var ratingText: String? {
        guard let rating = place.rating else { return nil }
        let score = String(format: "%.1f", rating).replacingOccurrences(of: ".", with: LocalizationManager.currentLanguageCode == "en" ? "." : ",")
        guard let count = place.ratingCount, count > 0 else { return score }
        let shown = count >= 1000 ? String(format: "%.1fk", Double(count) / 1000).replacingOccurrences(of: ".", with: LocalizationManager.currentLanguageCode == "en" ? "." : ",") : String(count)
        return "\(score) (\(shown))"
    }

    private func badgeView(_ text: String) -> some View {
        Text(text).font(.caption2.weight(.bold)).foregroundStyle(Color.white).lineLimit(1)
            .padding(.horizontal, 9).padding(.vertical, 4)
            .background(Color.black.opacity(0.55), in: Capsule())
    }

    private func ratingPill(_ text: String) -> some View {
        HStack(spacing: 3) {
            Image(systemName: "star.fill").font(.system(size: 10)).foregroundStyle(BlockTheme.gold)
            Text(text).font(.caption.weight(.bold)).foregroundStyle(Color.white)
        }
        .padding(.horizontal, 9).padding(.vertical, 4)
        .background(Color.black.opacity(0.55), in: Capsule())
    }

    // MARK: Body parts

    /// «Đang mở · Mở cả ngày»: the server's own open flag and hours line, nothing computed here.
    private var statusLine: (open: Bool?, text: String)? {
        let hours = place.openingHours.flatMap { $0.isEmpty ? nil : $0 }
        if place.openNow == nil && hours == nil { return nil }
        return (place.openNow, hours ?? "")
    }

    private func statusRow(_ status: (open: Bool?, text: String)) -> some View {
        HStack(spacing: 6) {
            if let open = status.open {
                Circle().fill(open ? BlockTheme.green : Color.red).frame(width: 7, height: 7).accessibilityHidden(true)
                Text(open ? String(localized: "place.card.openNow") : String(localized: "place.card.closedNow"))
                    .font(.footnote.weight(.semibold)).foregroundStyle(open ? BlockTheme.green : Color.red)
            }
            if !status.text.isEmpty {
                Text(status.text).font(.footnote).foregroundStyle(BlockTheme.muted).lineLimit(2)
            }
        }
    }

    /// The profile's points minus the ones that only repeat what the card already prints (the open/closed line, the rating pill): «Giờ tối nay:
    /// Đang mở…», «Đánh giá: 4.0/5 từ 447…». One rule by the point's lead word, for every place.
    private var shownPoints: [PresentationBlock.ProfilePoint] {
        let hasStatus = statusLine != nil
        let hasRating = ratingText != nil
        return entry.points.filter { point in
            let lead = AnswerBlockAssembly.nameKey(point.lead ?? "")
            if hasStatus, ["giotoinay", "giomocua", "giohoatdong", "giomo", "openinghours", "hours", "opennow"].contains(lead) { return false }
            if hasRating, ["danhgia", "rating", "ratings", "diemdanhgia", "reviews"].contains(lead) { return false }
            return true
        }
    }

    private var highlights: some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(BlockTheme.isEnglish ? "KEY FEATURES" : "ĐẶC TRƯNG NỔI BẬT")
                .font(.system(size: 11, weight: .heavy)).tracking(0.6).foregroundStyle(BlockTheme.sky)
            ForEach(Array(shownPoints.enumerated()), id: \.offset) { _, point in
                HStack(alignment: .firstTextBaseline, spacing: 6) {
                    Circle().fill(BlockTheme.sky).frame(width: 4, height: 4).offset(y: -2).accessibilityHidden(true)
                    pointText(point)
                }
            }
            if !entry.sources.isEmpty {
                Text((BlockTheme.isEnglish ? "Source: " : "Nguồn: ") + entry.sources.joined(separator: ", "))
                    .font(.caption2).foregroundStyle(BlockTheme.muted)
            }
        }
        .padding(Spacing.sm)
        .frame(maxWidth: .infinity, alignment: .leading)
        .blockInner()
    }

    private func pointText(_ point: PresentationBlock.ProfilePoint) -> Text {
        if let lead = point.lead, !lead.isEmpty {
            return Text(verbatim: lead + ": ").font(.footnote.weight(.semibold)).foregroundColor(BlockTheme.text)
                + Text(verbatim: point.text).font(.footnote).foregroundColor(BlockTheme.muted)
        }
        return Text(verbatim: point.text).font(.footnote).foregroundColor(BlockTheme.muted)
    }

    // MARK: Buttons

    private func goldButton(_ action: PersistedPlaceAction) -> some View {
        Button { openPlaceAction(action) } label: {
            HStack(spacing: 6) {
                Image(systemName: PlaceActionStyle.icon(kind: action.kind)).font(.system(size: 14, weight: .bold))
                Text(title(for: action)).font(.system(size: 15, weight: .bold)).lineLimit(2).multilineTextAlignment(.center)
            }
            .foregroundStyle(BlockTheme.onGold)
            .frame(maxWidth: .infinity).padding(.vertical, 12)
            .background(BlockTheme.gold, in: RoundedRectangle(cornerRadius: BlockTheme.buttonRadius, style: .continuous))
        }
        .buttonStyle(.plain)
        .accessibilityIdentifier("place-card-cta")
    }

    private func stayButton(_ url: URL, platform: String) -> some View {
        Button { openPreferringInstalledApp(url) { _ in } } label: {
            HStack(spacing: 6) {
                Image(systemName: "bed.double.fill").font(.system(size: 14, weight: .bold))
                Text(verbatim: (BlockTheme.isEnglish ? "Book on " : "Đặt phòng trên ") + platform)
                    .font(.system(size: 15, weight: .bold)).lineLimit(2).multilineTextAlignment(.center)
            }
            .foregroundStyle(BlockTheme.onGold)
            .frame(maxWidth: .infinity).padding(.vertical, 12)
            .background(BlockTheme.gold, in: RoundedRectangle(cornerRadius: BlockTheme.buttonRadius, style: .continuous))
        }
        .buttonStyle(.plain)
        .accessibilityIdentifier("place-card-cta")
    }

    private func outlineButton(_ action: PersistedPlaceAction, symbol: String? = nil) -> some View {
        Button { openPlaceAction(action) } label: {
            HStack(spacing: 6) {
                Image(systemName: symbol ?? PlaceActionStyle.icon(kind: action.kind)).font(.system(size: 13, weight: .semibold))
                Text(title(for: action)).font(.footnote.weight(.semibold)).lineLimit(1)
            }
            .foregroundStyle(BlockTheme.text)
            .frame(maxWidth: .infinity).padding(.vertical, 10)
            .background(BlockTheme.inner, in: RoundedRectangle(cornerRadius: BlockTheme.buttonRadius, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: BlockTheme.buttonRadius, style: .continuous).stroke(BlockTheme.line, lineWidth: 1))
        }
        .buttonStyle(.plain)
    }

    /// Maps / Website / Call: one equal-width row of the ones the server sent.
    @ViewBuilder private var utilityRow: some View {
        let items: [(PersistedPlaceAction, String, String)] = [
            maps.map { ($0, BlockTheme.isEnglish ? "Map" : "Bản đồ", "map") },
            website.map { ($0, BlockTheme.isEnglish ? "Website" : "Website", "globe") },
            call.map { ($0, BlockTheme.isEnglish ? "Call" : "Gọi", "phone") },
        ].compactMap { $0 }
        if !items.isEmpty || savePlace != nil {
            // The mockup's one compact row: Maps · Web · Call · Save, equal width, whichever of them exist.
            HStack(spacing: Spacing.xs) {
                ForEach(items, id: \.0.id) { action, label, symbol in
                    utilityButton(label: label, symbol: symbol) { openPlaceAction(action) }
                }
                if let savePlace {
                    utilityButton(label: saved ? (BlockTheme.isEnglish ? "Saved" : "Đã lưu") : (BlockTheme.isEnglish ? "Save" : "Lưu"),
                                  symbol: saved ? "bookmark.fill" : "bookmark") {
                        guard !saved else { return }
                        saved = true
                        savePlace(place.id, place.name, place.address ?? "", "place")
                    }
                    .accessibilityIdentifier("place-card-save")
                }
            }
        }
    }

    private func utilityButton(label: String, symbol: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            VStack(spacing: 4) {
                Image(systemName: symbol).font(.system(size: 15, weight: .semibold)).foregroundStyle(BlockTheme.sky)
                Text(label).font(.caption.weight(.semibold)).foregroundStyle(BlockTheme.text).lineLimit(1).minimumScaleFactor(0.8)
            }
            .frame(maxWidth: .infinity).padding(.vertical, 9)
            .background(BlockTheme.inner, in: RoundedRectangle(cornerRadius: BlockTheme.buttonRadius, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: BlockTheme.buttonRadius, style: .continuous).stroke(BlockTheme.line, lineWidth: 1))
        }
        .buttonStyle(.plain)
    }
}

/// Saving a place from its card: set once by the chat list (the same closure the «Lưu địa điểm» bar under an answer uses), so no card carries a
/// view model. (placeId, name, address, type)
struct SavePlaceActionKey: EnvironmentKey {
    static let defaultValue: ((String, String, String, String) -> Void)? = nil
}

extension EnvironmentValues {
    var savePlaceAction: ((String, String, String, String) -> Void)? {
        get { self[SavePlaceActionKey.self] }
        set { self[SavePlaceActionKey.self] = newValue }
    }
}

/// The place decision of a reply: the cards in the server's order (`rank`), the fold the server chose («Xem thêm N chỗ») and the Maps link.
/// One list for every kind of place; the card is `PlaceCardBlock`.
struct PlaceBlockList: View {
    let entries: [AnswerBlockAssembly.PlaceEntry]
    var mapsSearchURL: String? = nil
    var shown: Int? = nil
    @State private var expanded = false

    private var visible: [AnswerBlockAssembly.PlaceEntry] {
        guard let shown, shown > 0, !expanded, entries.count > shown else { return entries }
        return Array(entries.prefix(shown))
    }

    var body: some View {
        if entries.isEmpty {
            EmptyView()
        } else {
            VStack(alignment: .leading, spacing: Spacing.sm) {
                ForEach(visible) { PlaceCardBlock(entry: $0) }
                if let shown, shown > 0, entries.count > shown {
                    Button { expanded.toggle() } label: {
                        Text(expanded ? String(localized: "place.showLess") : String(format: String(localized: "place.showMore"), entries.count - shown))
                            .font(.footnote.weight(.semibold)).foregroundStyle(BlockTheme.sky)
                            .frame(maxWidth: .infinity).padding(Spacing.sm).blockCard(radius: BlockTheme.buttonRadius)
                    }
                    .buttonStyle(.plain)
                    .accessibilityIdentifier("place-show-more")
                }
                if let url = mapsSearchURL, !url.isEmpty, let u = safeWebURL(url) {
                    Button { UIApplication.shared.open(u) } label: {
                        HStack(spacing: 6) {
                            Image(systemName: "map.fill")
                            Text("place.exploreMap").font(.footnote.weight(.semibold))
                        }
                        .foregroundStyle(BlockTheme.sky).frame(maxWidth: .infinity).padding(Spacing.sm)
                        .blockCard(radius: BlockTheme.buttonRadius)
                    }
                    .buttonStyle(.plain)
                    .accessibilityIdentifier("place-explore-map")
                }
            }
        }
    }
}
