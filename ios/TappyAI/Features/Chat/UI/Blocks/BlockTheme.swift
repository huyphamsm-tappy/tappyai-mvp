import SwiftUI

/// The look of the shared answer blocks (mockup v206 tokens: card #0D162B, inner box #081022, gold CTA #F5B82E, blue #1D68FE, sky #38BDF8,
/// green #10B981). Dark values are the mockup's; light values keep the same roles on a light screen. One place, used by every block.
enum BlockTheme {
    static let card = TappyColor.dynamic(light: 0xFFFFFF, dark: 0x0D162B)
    static let inner = TappyColor.dynamic(light: 0xF1F4F9, dark: 0x081022)
    static let line = TappyColor.dynamic(light: 0xDDE3EC, dark: 0x1B2A47)
    static let text = ChatTheme.text
    static let muted = TappyColor.dynamic(light: 0x5B6678, dark: 0x9AA8C2)
    static let gold = Color(hex: 0xF5B82E)
    static let onGold = Color(hex: 0x1A1300)
    static let blue = Color(hex: 0x1D68FE)
    static let sky = Color(hex: 0x38BDF8)
    static let green = Color(hex: 0x10B981)

    static let cardRadius: CGFloat = 20
    static let innerRadius: CGFloat = 14
    static let buttonRadius: CGFloat = 12

    static var isEnglish: Bool { LocalizationManager.currentLanguageCode == "en" }
}

/// A section's title the way the web and the mockup write it: small, capitals, monospaced, sky blue («TÓM TẮT TIỂU SỬ JENSEN HUANG»).
struct SectionEyebrow: View {
    let text: String

    var body: some View {
        Text(verbatim: text.uppercased())
            .font(.system(size: 12, weight: .semibold, design: .monospaced))
            .tracking(0.4)
            .foregroundStyle(BlockTheme.sky)
            .fixedSize(horizontal: false, vertical: true)
            .padding(.top, 4)
            .accessibilityAddTraits(.isHeader)
    }
}

extension View {
    /// The card of a block: one fill, one hairline, clipped to the radius; never wider than the column it is given.
    func blockCard(radius: CGFloat = BlockTheme.cardRadius) -> some View {
        background(BlockTheme.card, in: RoundedRectangle(cornerRadius: radius, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: radius, style: .continuous).stroke(BlockTheme.line, lineWidth: 1))
            .clipShape(RoundedRectangle(cornerRadius: radius, style: .continuous))
            .frame(maxWidth: .infinity, alignment: .leading)
    }

    /// The darker box inside a card (the mockup's «ĐẶC TRƯNG NỔI BẬT» box).
    func blockInner(radius: CGFloat = BlockTheme.innerRadius) -> some View {
        background(BlockTheme.inner, in: RoundedRectangle(cornerRadius: radius, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: radius, style: .continuous).stroke(BlockTheme.line, lineWidth: 1))
    }
}
