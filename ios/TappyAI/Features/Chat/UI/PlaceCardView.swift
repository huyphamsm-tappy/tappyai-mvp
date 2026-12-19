import SwiftUI

/// The place card on iOS — the SwiftUI counterpart of web's `PlaceDecision.tsx` and Android's
/// `PlaceCard.kt`.
///
/// A PORT of proven behaviour, not a redesign. It renders what the server already decided and
/// states nothing of its own:
///
///   • every row is conditional on the server having supplied the value. A place the source knew
///     only a name and a map link for renders a name and a map button — not a card full of empty
///     rows, and never a placeholder standing in for a fact. The server stopped writing its
///     "unknown" sentence into the payload for exactly this reason, so an absent field here is
///     genuinely absent;
///   • ordering is the server's `rank`. Nothing is re-sorted, re-scored or re-grouped on the client;
///   • "Popular" appears only where web puts it — the top-ranked place with enough ratings for the
///     word to mean something — so the three platforms cannot disagree about which place is popular.
///
/// WHY SOME DURABLE CARDS ARE THINNER THAN THE LIVE ONE. The live rail is built from the `8:`
/// annotation, which is never stored; the durable card is built from the message text, which is.
/// Google Places content must not be stored, so a Google-sourced row persists only its identifiers
/// and our own derived values (`mayPersist` on the server). That is a licensing outcome, not a bug,
/// and it must never be "fixed" here by re-fetching or by inventing a value.
/// The card layout before the step-1 rework (`PlaceCardsView` in `PlaceCardsSection.swift` is the one the chat draws now). Kept for reference
/// until the rework is signed off; nothing draws it.
struct LegacyPlaceCardsView: View {
    let places: [PlaceCardView]
    /// «Xem tất cả trên bản đồ» — the live annotation's own Maps search URL; nil hides the footer.
    var mapsSearchURL: String? = nil
    /// Cards above «Xem thêm» (server `shown`); nil renders every card.
    var shown: Int? = nil

    @State private var active: PlaceFilterId = .all
    @State private var expanded = false

    /// Android `PlaceDecisionSection`: chips (only the useful ones) → a horizontally paged row of cards →
    /// the fold → the Maps footer. A chip restarts the row at its first admitted place.
    var body: some View {
        if places.isEmpty {
            EmptyView()
        } else {
            let filters = placeFilters(places)
            let current = filters.contains(active) ? active : .all
            let folded = foldedPlaces(places, shown: shown, expanded: expanded, filter: current)
            VStack(alignment: .leading, spacing: Spacing.md) {
                if showsPlaceFilterRow(places, filters: filters) {
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: Spacing.sm) {
                            ForEach(filters, id: \.self) { f in chip(f, selected: f == current) }
                        }
                    }
                }

                if !folded.pages.isEmpty {
                    // Card width: the screen less the chat gutters, with the next card peeking when there is one
                    // (Android `PAGE_PEEK`). Natural height — the row is as tall as its tallest card.
                    let width = max(UIScreen.main.bounds.width - 32 - (folded.pages.count > 1 ? 40 : 0), 240)
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(alignment: .top, spacing: Spacing.sm) {
                            ForEach(folded.pages) { place in
                                PlaceCardRow(place: place).frame(width: width)
                            }
                        }
                    }
                    .id(current)
                    .accessibilityIdentifier("place-cards")
                }

                if let shown, shown > 0, places.count > shown, current == .all, folded.hidden > 0 || expanded {
                    Button { expanded.toggle() } label: {
                        Text(expanded ? String(localized: "place.showLess")
                             : String(format: String(localized: "place.showMore"), folded.hidden))
                            .font(.system(size: 14, weight: .medium))
                            .frame(maxWidth: .infinity)
                    }
                    .buttonStyle(.plain)
                    .foregroundStyle(TappyColor.accent)
                    .accessibilityIdentifier("place-show-more")
                }

                if let url = mapsSearchURL, !url.isEmpty { exploreMapFooter(url) }
            }
        }
    }

    private func chip(_ f: PlaceFilterId, selected: Bool) -> some View {
        Button { active = f; expanded = false } label: {
            Text(f == .all
                 ? String(format: String(localized: "place.filter.all"), places.count)
                 : NSLocalizedString(f.labelKey, comment: ""))
                .font(.system(size: 13, weight: .medium))
                .foregroundStyle(selected ? Color.white : TappyColor.textSecondary)
                .padding(.horizontal, Spacing.md).padding(.vertical, Spacing.xs)
                .background(selected ? TappyColor.accent : TappyColor.surface, in: Capsule())
        }
        .buttonStyle(.plain)
        .accessibilityIdentifier("place-filter-" + f.rawValue)
    }

    private func exploreMapFooter(_ url: String) -> some View {
        Button {
            if let u = safeWebURL(url) { UIApplication.shared.open(u) }
        } label: {
            HStack(spacing: Spacing.md) {
                Image(systemName: "map.fill").foregroundStyle(TappyColor.accent)
                VStack(alignment: .leading, spacing: 2) {
                    Text("place.exploreMap").font(.system(size: 15, weight: .medium)).foregroundStyle(TappyColor.accent)
                    Text("place.exploreMap.hint").font(.system(size: 12)).foregroundStyle(TappyColor.textSecondary)
                }
                Spacer(minLength: 0)
                Image(systemName: "chevron.right").font(.system(size: 13)).foregroundStyle(TappyColor.textSecondary)
            }
            .padding(Spacing.md)
            .overlay(RoundedRectangle(cornerRadius: Radius.lg).stroke(TappyColor.border, lineWidth: 1))
        }
        .buttonStyle(.plain)
        .accessibilityIdentifier("place-explore-map")
    }
}

/// Web parity: `priceBand` in PlaceDecision.tsx — one to four symbols, or nothing at all.
func placePriceBand(_ level: Int?) -> String? {
    guard let level, level >= 1, level <= 4 else { return nil }
    return String(repeating: "₫", count: level)
}

private let popularMinRatings = 100

private struct PlaceCardRow: View {
    let place: PlaceCardView

    /// The user-facing label for an action.
    ///
    /// The server sends a `labelKey` (`v3.action.maps`), not a sentence, so the label is localised
    /// on the device that renders it — the same contract web resolves through its `w5/placeDecision`
    /// catalogue. A key this app version has never seen falls back to a generic "Open" rather than
    /// rendering the raw key, which is what a missing dictionary entry looked like on web.
    private func label(for action: PersistedPlaceAction) -> String {
        // The key is RESOLVED on the server (cross-platform CCP contract): a commerce handoff
        // arrives as `v3.action.purchaseLoginOn` + platform and renders "Mua trên TikTok Shop · cần
        // đăng nhập" here from the same decision web renders. See CommerceActionLabel.swift.
        if action.commerce == nil { return placeActionSpec(action).text }
        return placeActionLabel(labelKey: action.labelKey, urlKind: action.urlKind, platform: action.platform).text
    }

    private var popular: Bool {
        place.rank == 0 && (place.ratingCount ?? 0) >= popularMinRatings
    }

    /// Web groups the same way: the map button leads, the rest follow. An action with no URL is not
    /// a button — it is a lie, and the live projection drops it for the same reason.
    private var usableActions: [PersistedPlaceAction] {
        // Android `groupActions`: the commerce lead, then booking-type actions, then Maps, then the rest.
        groupPlaceActions(place.actions).ordered
    }

    private var hoursLine: String? {
        let hours = place.openingHours.flatMap { $0.isEmpty ? nil : $0 }
        let state = place.openNow.map {
            $0 ? String(localized: "place.card.openNow") : String(localized: "place.card.closedNow")
        }
        let parts = [hours, state].compactMap { $0 }
        return parts.isEmpty ? nil : parts.joined(separator: " · ")
    }

    private var priceDistanceLine: String? {
        let band = placePriceBand(place.priceLevel)
        let distance = place.distanceKm.map {
            String(format: String(localized: "place.card.away"), String($0))
        }
        let parts = [band, distance].compactMap { $0 }
        return parts.isEmpty ? nil : parts.joined(separator: " · ")
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            if let image = place.image, !image.isEmpty, let url = safeWebURL(image) {
                // The slot is as tall as the picture only while it loads or once it shows: an image that cannot be loaded leaves NO slot.
                // Owner UAT 26/11: the card kept an empty dark block 120 pt tall above the name when the picture failed to load.
                AsyncImage(url: url) { phase in
                    switch phase {
                    case .success(let img):
                        img.resizable().aspectRatio(contentMode: .fill).frame(height: 120).clipped()
                    case .failure:
                        EmptyView()
                    default:
                        Color.clear.frame(height: 120)
                    }
                }
            }

            VStack(alignment: .leading, spacing: Spacing.xxs) {
                HStack(alignment: .firstTextBaseline, spacing: Spacing.xs) {
                    Text(place.name)
                        .font(.system(size: 15, weight: .semibold))
                        .foregroundStyle(TappyColor.textPrimary)
                        .lineLimit(2)
                    if popular {
                        Text("place.card.popular")
                            .font(.system(size: 11))
                            .foregroundStyle(TappyColor.accent)
                    }
                }

                // Web parity: a hotel CLASS is shown only when there is no guest rating, so a
                // 5-star hotel can never read as a 5.0 review score.
                if place.rating == nil, let stars = place.stars {
                    Text(String(format: String(localized: "place.card.stars"), PlaceStars.text(stars)))
                        .font(.system(size: 13))
                        .foregroundStyle(TappyColor.textSecondary)
                }

                if let rating = place.rating {
                    Text(
                        place.ratingCount.map {
                            "\(rating) · " + String(format: String(localized: "place.card.ratingCount"), String($0))
                        } ?? "\(rating)"
                    )
                    .font(.system(size: 13))
                    .foregroundStyle(TappyColor.textSecondary)
                }

                if let address = place.address, !address.isEmpty {
                    Text(address)
                        .font(.system(size: 13))
                        .foregroundStyle(TappyColor.textSecondary)
                        .lineLimit(2)
                }

                if let hoursLine {
                    Text(hoursLine)
                        .font(.system(size: 13))
                        .foregroundStyle(TappyColor.textSecondary)
                }

                if let priceDistanceLine {
                    Text(priceDistanceLine)
                        .font(.system(size: 13))
                        .foregroundStyle(TappyColor.textSecondary)
                }

                // The provider's OWN price band, shown plainly: unlike the snippet price below it is a structured field, not a number spotted in prose.
                if let band = PriceBand.format(place.priceRangeText, lang: LocalizationManager.currentLanguageCode) {
                    Text(band)
                        .font(.system(size: 12))
                        .foregroundStyle(TappyColor.textSecondary)
                        .accessibilityIdentifier("place-price-range")
                }

                // A price seen in a search snippet. Labelled as REFERENCE, because that is what it
                // is: presenting weak evidence as the place's price is what the label prevents.
                if let signal = place.priceSignal, !signal.isEmpty {
                    Text(String(localized: "place.card.referencePrice") + ": " + signal)
                        .font(.system(size: 12))
                        .foregroundStyle(TappyColor.textSecondary)
                }

                // A hotel's reference price from the realtime check, with the platform and the time of the check (web `stayOfferLine`).
                // Only the provider's own figures, hedged as the web hedges them ("chưa gồm thuế và phí", the booking page has the final price).
                if let offer = place.stayOffer, let line = StayOfferLine.text(offer, lang: LocalizationManager.currentLanguageCode) {
                    Text(line)
                        .font(.system(size: 12))
                        .foregroundStyle(TappyColor.textSecondary)
                        .fixedSize(horizontal: false, vertical: true)
                        .accessibilityIdentifier("place-stay-offer")
                }

                // Provider categories, verbatim. Two, like web — a card is not a tag cloud.
                if !place.categories.isEmpty {
                    Text(place.categories.prefix(2).joined(separator: " · "))
                        .font(.system(size: 12))
                        .foregroundStyle(TappyColor.textSecondary)
                }

                // Why the server ranked it here. Shown only when it said so — a card never writes
                // its own reason, which is the rule the whole decision layer is built on.
                ForEach(place.reasons, id: \.self) { reason in
                    Text(reason)
                        .font(.system(size: 13))
                        .foregroundStyle(TappyColor.textSecondary)
                }

                // The honest half of a recommendation: what it costs you.
                if let tradeOff = place.tradeOff {
                    Text(String(localized: "place.card.tradeOff") + ": " + tradeOff)
                        .font(.system(size: 13))
                        .foregroundStyle(TappyColor.warning)
                }
            }
            .padding(Spacing.sm)

            if !usableActions.isEmpty {
                FlowActions(actions: usableActions, label: label)
                    .padding(.horizontal, Spacing.sm)
                    .padding(.bottom, Spacing.sm)
                    .onAppear {
                        // "commerce action rendered", once per card appearance — the distinction web keeps.
                        let sink = DIContainer.shared.resolve(CommerceEventSink.self)
                        for a in usableActions { if let c = a.commerce { CommerceHandoffReporter.rendered(c, sink: sink) } }
                    }
            }
        }
        .background(TappyColor.surface)
        .clipShape(RoundedRectangle(cornerRadius: Radius.lg))
        .overlay(
            RoundedRectangle(cornerRadius: Radius.lg)
                .stroke(TappyColor.border, lineWidth: 1)
        )
        .accessibilityElement(children: .contain)
    }
}

/// Opens the destination the server built and, for a commerce handoff, reports it (CCP event 6).
///
/// 🚨 THE URL IS OPENED VERBATIM. No rewrite, no fallback to a homepage, no other merchant: the
/// action's URL is the one the Commerce Capability Platform validated. A device with nothing able
/// to open it reports a failed handoff rather than an error on a card the user can still read.
func openPlaceAction(_ action: PersistedPlaceAction) {
    // http(s) only, and never another AI product's page: the CCP builds https addresses, anything else is not its link.
    guard let url = safeWebURL(action.url) else {
        if let c = action.commerce {
            CommerceHandoffReporter.tapped(c, opened: false, transport: DIContainer.shared.resolve(CommerceHandoffTransport.self), sink: DIContainer.shared.resolve(CommerceEventSink.self))
        }
        return
    }
    if let c = action.commerce {
        let transport = DIContainer.shared.resolve(CommerceHandoffTransport.self)
        let sink = DIContainer.shared.resolve(CommerceEventSink.self)
        openPreferringInstalledApp(url) { opened in
            CommerceHandoffReporter.tapped(c, opened: opened, transport: transport, sink: sink)
        }
    } else {
        openPreferringInstalledApp(url) { _ in }
    }
}

/// Opens the address in the app that owns it when that app is installed (TikTok, Facebook, Grab, Agoda… all publish universal links), and in
/// Safari only when no app claims it. A plain `open` of a TikTok page from inside a chat went to the App Store page on the owner's phone
/// (UAT 05/12); `universalLinksOnly` hands the exact link to the installed app and fails (instead of guessing) when none is installed.
func openPreferringInstalledApp(_ url: URL, completion: @escaping (Bool) -> Void) {
    // 1) the app's own address for this exact page (a TikTok clip, a YouTube video), when the app is installed;
    // 2) the universal link; 3) Safari. TikTok's web page for a clip showed «Xem ngay» → App Store even with the app installed (owner UAT 06/12).
    func viaUniversal() {
        UIApplication.shared.open(url, options: [.universalLinksOnly: true]) { openedInApp in
            if openedInApp { completion(true); return }
            UIApplication.shared.open(url, options: [:], completionHandler: completion)
        }
    }
    if let appURL = AppDeepLink.appURL(for: url) {
        UIApplication.shared.open(appURL, options: [:]) { opened in
            if opened { completion(true) } else { viaUniversal() }
        }
    } else {
        viaUniversal()
    }
}

/// The address an installed app opens for the same page as a web address: one table by site, never by the place or the question.
enum AppDeepLink {
    static func appURL(for url: URL) -> URL? {
        guard let host = url.host?.lowercased() else { return nil }
        let path = url.path
        if host == "tiktok.com" || host.hasSuffix(".tiktok.com") {
            // https://www.tiktok.com/@user/video/<id>
            let parts = path.split(separator: "/").map(String.init)
            if let i = parts.firstIndex(of: "video"), i + 1 < parts.count, parts[i + 1].allSatisfy(\.isNumber), !parts[i + 1].isEmpty {
                return URL(string: "snssdk1233://aweme/detail/\(parts[i + 1])")
            }
            return nil
        }
        if host == "youtube.com" || host.hasSuffix(".youtube.com") {
            guard path == "/watch", let id = URLComponents(url: url, resolvingAgainstBaseURL: false)?.queryItems?.first(where: { $0.name == "v" })?.value,
                  !id.isEmpty, id.allSatisfy({ $0.isLetter || $0.isNumber || $0 == "-" || $0 == "_" }) else { return nil }
            return URL(string: "youtube://www.youtube.com/watch?v=\(id)")
        }
        if host == "youtu.be" {
            let id = String(path.dropFirst())
            guard !id.isEmpty, id.allSatisfy({ $0.isLetter || $0.isNumber || $0 == "-" || $0 == "_" }) else { return nil }
            return URL(string: "youtube://www.youtube.com/watch?v=\(id)")
        }
        return nil
    }
}

/// The action row. Wrapped rather than scrolled, so no destination is hidden off-screen.
private struct FlowActions: View {
    let actions: [PersistedPlaceAction]
    let label: (PersistedPlaceAction) -> String

    var body: some View {
        // One flowing row of chips: each takes the width its own label needs, so short ones (Gọi, Trang web) share a line and a long one
        // wraps alone. Before, a fixed «two per row» put four buttons on three lines. Nothing is scrolled off-screen.
        // CI picture 02/12: at 13 pt with 12 pt side padding «Tìm review trên Google» + «Gọi» missed one line by a few points on a carousel card,
        // so the four chips still took three lines. 12 pt text and 9 pt padding bring that pair onto one line.
        ChatFlowLayout(spacing: 6) {
            ForEach(actions) { action in
                let lead = action == actions.first && PlaceActionStyle.isLead(kind: action.kind)
                Button {
                    openPlaceAction(action)
                } label: {
                    HStack(spacing: 4) {
                        Image(systemName: PlaceActionStyle.icon(kind: action.kind))
                            .font(.system(size: 11, weight: .semibold))
                        Text(label(action))
                            .font(.system(size: 12, weight: .medium))
                            .lineLimit(1)
                    }
                    .foregroundStyle(lead ? Color.white : TappyColor.textPrimary)
                    .padding(.horizontal, 9)
                    .padding(.vertical, Spacing.xs)
                    .background(lead ? TappyColor.accent : Color.clear, in: RoundedRectangle(cornerRadius: 10))
                    .overlay(
                        RoundedRectangle(cornerRadius: 10)
                            .stroke(lead ? Color.clear : TappyColor.border, lineWidth: 1)
                    )
                }
                .buttonStyle(.plain)
            }
        }
    }
}
