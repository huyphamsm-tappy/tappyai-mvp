import SwiftUI

/// PartnerLinksBlock (mockup v206): the partner links of an answer as tiles, then the other platforms as small chips. The partner order is the
/// owner's (a bus or train ticket from Vexere first, rooms from Agoda, shopping from Lazada). A tile is a link: a tap opens the partner's
/// page. The label and the address are the server's own, nothing is composed here.
struct PartnerLinkTiles: View {
    let partners: [PartnerLink]
    let more: [PartnerLink]

    var body: some View {
        VStack(alignment: .leading, spacing: Spacing.xs) {
            if !partners.isEmpty {
                Text(verbatim: BlockTheme.isEnglish ? "PARTNER LINKS" : "LIÊN KẾT ĐỐI TÁC")
                    .font(.system(size: 11, weight: .heavy)).tracking(0.8)
                    .foregroundStyle(BlockTheme.sky)
                    .accessibilityAddTraits(.isHeader)
                ForEach(partners) { link in tile(link) }
            }
            if !more.isEmpty {
                Text(verbatim: BlockTheme.isEnglish ? "MORE OPTIONS" : "THAM KHẢO THÊM")
                    .font(.system(size: 11, weight: .heavy)).tracking(0.8)
                    .foregroundStyle(BlockTheme.sky)
                    .padding(.top, partners.isEmpty ? 0 : Spacing.xxs)
                ChatFlowLayout(spacing: 6) {
                    ForEach(more) { link in
                        if let url = safeWebURL(link.url) {
                            Link(destination: url) {
                                HStack(spacing: 5) {
                                    Text(verbatim: link.title).font(.caption.weight(.semibold)).lineLimit(1)
                                    Image(systemName: "arrow.up.right").font(.system(size: 9, weight: .bold))
                                }
                                .foregroundStyle(BlockTheme.text)
                                .padding(.horizontal, 11).padding(.vertical, 7)
                                .background(BlockTheme.inner, in: Capsule())
                                .overlay(Capsule().stroke(BlockTheme.line, lineWidth: 1))
                            }
                        }
                    }
                }
            }
        }
        .accessibilityIdentifier("partner-link-tiles")
    }

    @ViewBuilder
    private func tile(_ link: PartnerLink) -> some View {
        if let url = safeWebURL(link.url) {
            Link(destination: url) {
                HStack(alignment: .center, spacing: Spacing.sm) {
                    Image(systemName: symbol(for: link.brand))
                        .font(.system(size: 16, weight: .semibold))
                        .foregroundStyle(BlockTheme.onGold)
                        .frame(width: 38, height: 38)
                        .background(BlockTheme.gold, in: RoundedRectangle(cornerRadius: 11, style: .continuous))
                        .accessibilityHidden(true)
                    VStack(alignment: .leading, spacing: 2) {
                        Text(verbatim: link.title)
                            .font(.footnote.weight(.bold))
                            .foregroundStyle(BlockTheme.text)
                            .multilineTextAlignment(.leading)
                            .fixedSize(horizontal: false, vertical: true)
                        if let name = link.captionBrand {
                            Text(verbatim: name).font(.caption).foregroundStyle(BlockTheme.muted)
                        }
                    }
                    Spacer(minLength: 0)
                    Image(systemName: "chevron.right")
                        .font(.system(size: 12, weight: .semibold))
                        .foregroundStyle(BlockTheme.muted)
                        .accessibilityHidden(true)
                }
                .padding(Spacing.sm)
                .frame(maxWidth: .infinity, alignment: .leading)
                .blockCard(radius: BlockTheme.innerRadius)
            }
            .buttonStyle(.plain)
            .accessibilityElement(children: .combine)
            .accessibilityHint(Text(verbatim: BlockTheme.isEnglish ? "Opens the partner's page" : "Mở trang của đối tác"))
        }
    }

    private func symbol(for brand: PartnerLink.Brand) -> String {
        switch brand {
        case .vexere: return "bus"
        case .agoda: return "bed.double.fill"
        case .lazada: return "cart.fill"
        case .other: return "arrow.up.right.square"
        }
    }
}
