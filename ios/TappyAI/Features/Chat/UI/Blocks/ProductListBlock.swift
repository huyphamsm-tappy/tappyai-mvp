import SwiftUI

/// ProductListBlock + ComparisonTableBlock + the «Nói gọn» callout (mockup v206 shopping list), drawn from the `[TAPPY_SHOPPING]` decision.
///
/// One card per product configuration the server considered: picture, name, price range, the listing's own rating, the stated specs, the
/// seller and the handoffs the Commerce platform resolved. «Nói gọn» carries only the server's own reasons for its recommendation. «So sánh N
/// lựa chọn» opens the comparison the decision already carries. A value the server did not send is not drawn; nothing is ranked or added here.
struct ProductListBlock: View {
    let decision: ShoppingDecisionView
    @State private var showComparison = false

    private var recommendedKey: String? { decision.entities.first(where: { $0.recommended })?.key }

    private var reasons: [String] {
        guard let rec = decision.recommendation, rec.entityKey == recommendedKey else { return [] }
        return rec.reasons.texts(lang: LocalizationManager.currentLanguageCode, hasRatingLine: false)
    }

    private var comparison: ShoppingComparison? { shoppingComparison(from: decision, labels: .localized) }

    var body: some View {
        if decision.entities.isEmpty {
            EmptyView()
        } else {
            VStack(alignment: .leading, spacing: Spacing.sm) {
                ForEach(decision.entities) { entity in
                    productCard(entity, recommendedSeller: entity.key == recommendedKey ? decision.recommendation?.seller : nil)
                }
                if !reasons.isEmpty || decision.recommendation?.tradeOff != nil { summary }
                if let comparison {
                    Button { showComparison = true } label: {
                        HStack(spacing: 6) {
                            Image(systemName: "tablecells")
                            Text(String(format: BlockTheme.isEnglish ? "Compare %d options" : "So sánh %d lựa chọn", comparison.entities.count))
                                .font(.footnote.weight(.bold))
                        }
                        .foregroundStyle(BlockTheme.onGold).frame(maxWidth: .infinity).padding(.vertical, 12)
                        .background(BlockTheme.gold, in: RoundedRectangle(cornerRadius: BlockTheme.buttonRadius, style: .continuous))
                    }
                    .buttonStyle(.plain)
                    .accessibilityIdentifier("product-compare")
                    .sheet(isPresented: $showComparison) {
                        ShoppingComparisonSheet(comparison: comparison) { showComparison = false }
                    }
                }
            }
            .accessibilityIdentifier("product-list-block")
        }
    }

    // MARK: Card

    private func productCard(_ entity: ShoppingEntityView, recommendedSeller: String?) -> some View {
        let offer = featuredOffer(entity, seller: recommendedSeller)
        let rating = ratingFacts(rating: offer?.rating, count: offer?.ratingCount, lang: LocalizationManager.currentLanguageCode)
        let chips = specChips(entity, spec: ShoppingFactsLabels.spec, condition: ShoppingFactsLabels.condition)
        let handoffs = entity.commerceHandoffs
        let actions = (handoffs.detail + handoffs.search).map(\.asPlaceCardAction)
        return VStack(alignment: .leading, spacing: Spacing.xs) {
            HStack(alignment: .top, spacing: Spacing.sm) {
                productPicture(entity)
                VStack(alignment: .leading, spacing: 3) {
                    if entity.recommended {
                        Text(BlockTheme.isEnglish ? "RECOMMENDED" : "NÊN CHỌN").font(.system(size: 10, weight: .heavy)).tracking(0.6)
                            .foregroundStyle(BlockTheme.green)
                    }
                    Text(verbatim: entity.config).font(.subheadline.weight(.bold)).foregroundStyle(BlockTheme.text)
                        .fixedSize(horizontal: false, vertical: true)
                    Text(verbatim: shoppingPriceRangeText(low: entity.priceLow, high: entity.priceHigh,
                                                          unknown: String(localized: "shoppingDecision.noPrice")))
                        .font(.system(size: 15, weight: .bold)).foregroundStyle(BlockTheme.gold)
                    HStack(spacing: 6) {
                        if let rating {
                            Image(systemName: "star.fill").font(.system(size: 10)).foregroundStyle(BlockTheme.gold)
                            Text(verbatim: ShoppingFactsLabels.ratingLine(rating)).font(.caption).foregroundStyle(BlockTheme.muted)
                        }
                        if let seller = offer?.seller, !seller.isEmpty {
                            Text(verbatim: seller).font(.caption).foregroundStyle(BlockTheme.muted).lineLimit(1)
                        }
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
            }
            if !chips.isEmpty {
                ChatFlowLayout(spacing: 6) {
                    ForEach(Array(chips.enumerated()), id: \.offset) { _, chip in
                        Text(verbatim: chip).font(.caption).foregroundStyle(BlockTheme.text)
                            .padding(.horizontal, 9).padding(.vertical, 4)
                            .background(BlockTheme.inner, in: Capsule())
                            .overlay(Capsule().stroke(BlockTheme.line, lineWidth: 1))
                    }
                }
            }
            if !actions.isEmpty {
                ChatFlowLayout(spacing: 6) {
                    ForEach(Array(actions.enumerated()), id: \.offset) { index, action in
                        let lead = index == 0 && action.urlKind == "direct"
                        Button { openPlaceAction(action) } label: {
                            Text(placeActionLabel(labelKey: action.labelKey, urlKind: action.urlKind, platform: action.platform).text)
                                .font(.caption.weight(.bold)).lineLimit(1)
                                .foregroundStyle(lead ? BlockTheme.onGold : BlockTheme.text)
                                .padding(.horizontal, 12).padding(.vertical, 8)
                                .background(lead ? BlockTheme.gold : BlockTheme.inner, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                                .overlay(RoundedRectangle(cornerRadius: 10, style: .continuous).stroke(lead ? Color.clear : BlockTheme.line, lineWidth: 1))
                        }
                        .buttonStyle(.plain)
                    }
                }
                .onAppear {
                    let sink = DIContainer.shared.resolve(CommerceEventSink.self)
                    for a in actions { if let c = a.commerce { CommerceHandoffReporter.rendered(c, sink: sink) } }
                }
            } else if let urlString = offer?.url, let url = safeWebURL(urlString) {
                Button { UIApplication.shared.open(url) } label: {
                    Text(String(localized: "shoppingDecision.view")).font(.caption.weight(.bold)).foregroundStyle(BlockTheme.text)
                        .padding(.horizontal, 12).padding(.vertical, 8)
                        .background(BlockTheme.inner, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                        .overlay(RoundedRectangle(cornerRadius: 10, style: .continuous).stroke(BlockTheme.line, lineWidth: 1))
                }
                .buttonStyle(.plain)
            }
        }
        .padding(Spacing.sm)
        .blockCard()
        .accessibilityElement(children: .contain)
    }

    @ViewBuilder private func productPicture(_ entity: ShoppingEntityView) -> some View {
        if let image = entity.image, let url = safeWebURL(image) {
            AsyncImage(url: url) { phase in
                switch phase {
                case .success(let img): img.resizable().aspectRatio(contentMode: .fill)
                case .failure: BlockTheme.inner
                default: BlockTheme.inner
                }
            }
            .frame(width: 72, height: 72).clipped()
            .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
            .accessibilityHidden(true)
        }
    }

    // MARK: Nói gọn

    private var summary: some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(BlockTheme.isEnglish ? "IN SHORT" : "NÓI GỌN").font(.system(size: 11, weight: .heavy)).tracking(0.8).foregroundStyle(BlockTheme.gold)
            ForEach(Array(reasons.enumerated()), id: \.offset) { _, reason in
                Text(verbatim: "• " + reason).font(.footnote).foregroundStyle(BlockTheme.text).fixedSize(horizontal: false, vertical: true)
            }
            if let tradeOff = decision.recommendation?.tradeOff {
                Text(verbatim: String(localized: "shoppingDecision.tradeOff") + ": " + tradeOff.text(lang: LocalizationManager.currentLanguageCode))
                    .font(.footnote).foregroundStyle(TappyColor.warning).fixedSize(horizontal: false, vertical: true)
            }
        }
        .padding(Spacing.sm).frame(maxWidth: .infinity, alignment: .leading)
        .background(BlockTheme.gold.opacity(0.12), in: RoundedRectangle(cornerRadius: BlockTheme.innerRadius, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: BlockTheme.innerRadius, style: .continuous).stroke(BlockTheme.gold.opacity(0.4), lineWidth: 1))
    }
}
