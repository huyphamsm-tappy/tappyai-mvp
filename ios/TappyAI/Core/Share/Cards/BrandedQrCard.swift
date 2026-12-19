import SwiftUI

/// The TappyAI QR card (profile QR, and the "Mã QR" layout of an Explore post) — port of web
/// `src/lib/qr/brandedCard.ts` and Android `BrandedQrCard.kt` (sample #1). Lockup + tagline, the
/// code with its full quiet zone and blue brackets OUTSIDE it, name + caption, the slogan banner
/// with the hoodie otter, the website panel, and the feature strip. Nothing is drawn inside the code.
///
/// Both apps are published (owner 29/11/2026: the card still said «Sắp có»), so the bottom panel carries, for each store, its platform chip
/// (green Android robot head / black Apple mark, `PlatformLogo`, Web `drawPlatformLogo`), its name and ITS OWN QR code: a person who scans the
/// one under their phone's logo lands on that store's TappyAI page and can install. Then «Hoặc truy cập website» (`apps`).
struct BrandedQrCardView: View {
    let text: String
    let displayName: String
    let caption: String
    let invite: String?
    let tagline: String?
    let slogan: String?
    let sloganSub: String?
    let websiteLabel: String?
    let features: [String]
    let website: String?
    /// «Tải ứng dụng TappyAI» with Google Play and the App Store each as logo + name + its own QR code, then «Hoặc truy cập website».
    /// Nil keeps the single-column website panel.
    var apps: StoreApps? = nil

    struct StoreApps {
        let title: String
        let androidLabel: String
        let iosLabel: String
        let androidURL: String
        let iosURL: String
        let orWebsite: String
    }

    private let width: CGFloat = 1200
    private let pad: CGFloat = 60
    private let qrSide: CGFloat = 780

    var body: some View {
        VStack(spacing: 0) {
            // Lockup
            VStack(spacing: 16) {
                Image("OtterMark").resizable().scaledToFill().frame(width: 150, height: 150).clipShape(Circle())
                (Text("Tappy").foregroundColor(CardLight.ink) + Text("AI").foregroundColor(CardLight.brandBlue))
                    .font(.system(size: 64, weight: .heavy))
                if let tagline, !tagline.isEmpty {
                    Text(tagline).font(.system(size: 28, weight: .medium)).foregroundStyle(CardLight.muted)
                        .lineLimit(1).minimumScaleFactor(0.6).padding(.top, 2)
                }
            }
            .padding(.top, pad)

            CardQRBlock(text: text, side: qrSide).padding(.top, 60)

            if !displayName.trimmingCharacters(in: .whitespaces).isEmpty {
                Text(displayName.trimmingCharacters(in: .whitespaces))
                    .font(.system(size: 58, weight: .heavy)).foregroundStyle(CardLight.ink)
                    .lineLimit(1).minimumScaleFactor(0.5).padding(.top, 40).padding(.horizontal, pad)
            }
            Text(caption).font(.system(size: 29, weight: .medium)).foregroundStyle(CardLight.muted)
                .lineLimit(1).minimumScaleFactor(0.6).padding(.top, 18).padding(.horizontal, pad)
            if let invite, !invite.isEmpty {
                Text(invite).font(.system(size: 29, weight: .medium)).foregroundStyle(CardLight.muted)
                    .lineLimit(1).minimumScaleFactor(0.6).padding(.top, 10).padding(.horizontal, pad)
            }

            if let slogan, !slogan.isEmpty {
                CardBanner(slogan: slogan, sub: sloganSub, width: width - pad * 2)
                    .padding(.top, 150)
            }

            if let website, !website.isEmpty { websitePanel(website).padding(.top, 36) }

            if !features.isEmpty { featureStrip.padding(.top, 30) }
            Spacer().frame(height: pad)
        }
        .frame(width: width)
        .background(CardLightGround())
        .environment(\.colorScheme, .light)
    }

    private func websitePanel(_ website: String) -> some View {
        if let apps { return AnyView(appsPanel(apps, website)) }
        return AnyView(plainWebsitePanel(website))
    }

    /// Two columns, as the Web card: the apps on the left (platform chip per system), a divider, the website on the right.
    private func appsPanel(_ apps: StoreApps, _ website: String) -> some View {
        HStack(spacing: 0) {
            VStack(spacing: 18) {
                Text(apps.title).font(.system(size: 32, weight: .heavy)).foregroundStyle(CardLight.ink)
                    .lineLimit(1).minimumScaleFactor(0.6)
                HStack(spacing: 28) {
                    storeCell(kind: .android, label: apps.androidLabel, url: apps.androidURL)
                    storeCell(kind: .apple, label: apps.iosLabel, url: apps.iosURL)
                }
            }
            .padding(.horizontal, 28)
            .frame(width: (width - pad * 2) * 0.62)

            Rectangle().fill(CardLight.panelBorder).frame(width: 2).padding(.vertical, 36)

            VStack(spacing: 20) {
                Text(apps.orWebsite).font(.system(size: 27, weight: .semibold)).foregroundStyle(CardLight.ink)
                    .lineLimit(1).minimumScaleFactor(0.6)
                CardWebsitePill(website: website)
            }
            .padding(.horizontal, 24)
            .frame(maxWidth: .infinity)
        }
        .frame(width: width - pad * 2, height: 360)
        .background(RoundedRectangle(cornerRadius: 32, style: .continuous).fill(Color.white))
        .overlay(RoundedRectangle(cornerRadius: 32, style: .continuous).stroke(CardLight.panelBorder, lineWidth: 2))
    }

    /// One store: its own QR code (to that store's TappyAI page) with the platform chip and name under it.
    private func storeCell(kind: PlatformLogo.Kind, label: String, url: String) -> some View {
        VStack(spacing: 12) {
            ZStack {
                RoundedRectangle(cornerRadius: 16, style: .continuous).fill(Color.white)
                if let qr = CardQR.image(for: url) {
                    Image(uiImage: qr).interpolation(.none).resizable().padding(10)
                }
            }
            .frame(width: 190, height: 190)
            .overlay(RoundedRectangle(cornerRadius: 16, style: .continuous).stroke(CardLight.panelBorder, lineWidth: 2))
            HStack(spacing: 12) {
                PlatformLogo(kind: kind).accessibilityHidden(true)
                Text(label).font(.system(size: 26, weight: .bold)).foregroundStyle(CardLight.ink)
                    .lineLimit(1).minimumScaleFactor(0.6)
            }
        }
    }

    private func plainWebsitePanel(_ website: String) -> some View {
        VStack(spacing: 20) {
            if let label = websiteLabel, !label.isEmpty {
                Text(label).font(.system(size: 27, weight: .semibold)).foregroundStyle(CardLight.ink)
            }
            CardWebsitePill(website: website)
        }
        .frame(width: width - pad * 2, height: 190)
        .background(RoundedRectangle(cornerRadius: 32, style: .continuous).fill(Color.white))
        .overlay(RoundedRectangle(cornerRadius: 32, style: .continuous).stroke(CardLight.panelBorder, lineWidth: 2))
    }

    private var featureStrip: some View {
        let icons = ["bubble.left", "mappin.and.ellipse", "person.2", "heart"]
        return HStack(spacing: 24) {
            ForEach(Array(features.prefix(4).enumerated()), id: \.offset) { i, label in
                HStack(spacing: 10) {
                    Image(systemName: icons[i % icons.count]).font(.system(size: 26, weight: .medium))
                        .foregroundStyle(i == 3 ? Color(hex: 0xF0457A) : CardLight.blue)
                    Text(label).font(.system(size: 21, weight: .medium)).foregroundStyle(CardLight.muted)
                        .lineLimit(1).minimumScaleFactor(0.5)
                }
            }
        }
        .frame(width: width - pad * 2)
    }
}

/// The two public store listings of TappyAI — the targets of the QR codes on the share card. Same addresses as the web's `src/lib/share/storeListing.ts`
/// (App Store id 6816654420, Google Play package com.tappyai.app); both answer publicly (web check 21/11/2026, App Review approval 29/11).
enum TappyStoreLinks {
    static let appStore = "https://apps.apple.com/vn/app/tappyai/id6816654420"
    static let googlePlay = "https://play.google.com/store/apps/details?id=com.tappyai.app"
}

// MARK: - Platform logo chips (Web `brandedCard.ts` `drawPlatformLogo`, `STORE_LOGO = 46`)

/// Original hand-drawn platform marks: a green chip with the robot head for Android, a black chip with the apple for iOS.
/// Same size and corner radius so the two rows read as a balanced pair. Coordinates are Web's canvas fractions of the chip side.
struct PlatformLogo: View {
    enum Kind { case android, apple }
    let kind: Kind

    /// Web `STORE_LOGO` (46) and the text gap (`x + STORE_LOGO + 18`).
    static let side: CGFloat = 46
    static let textGap: CGFloat = 18
    static let cornerFraction: CGFloat = 0.24
    static let androidGreen: UInt = 0x3DDC84
    static let androidInk: UInt = 0x0B3D22
    static let appleBlack: UInt = 0x111111

    var body: some View {
        ZStack {
            RoundedRectangle(cornerRadius: Self.side * Self.cornerFraction, style: .continuous)
                .fill(Color(hex: kind == .android ? Self.androidGreen : Self.appleBlack))
            switch kind {
            case .android:
                AndroidRobotHead().fill(Color(hex: Self.androidInk))
                AndroidRobotAntennae()
                    .stroke(Color(hex: Self.androidInk), style: StrokeStyle(lineWidth: max(2, Self.side * 0.05), lineCap: .round))
                AndroidRobotEyes().fill(Color(hex: Self.androidGreen))
            case .apple:
                Image(systemName: "applelogo")
                    .font(.system(size: Self.side * 0.56, weight: .regular))
                    .foregroundStyle(Color.white)
            }
        }
        .frame(width: Self.side, height: Self.side)
    }
}

/// Dome: half-disc of radius 0.28 centred at (0.5, 0.64), flat side down.
struct AndroidRobotHead: Shape {
    func path(in rect: CGRect) -> Path {
        let s = rect.width
        var p = Path()
        p.move(to: CGPoint(x: rect.minX + 0.22 * s, y: rect.minY + 0.64 * s))
        p.addArc(center: CGPoint(x: rect.minX + 0.5 * s, y: rect.minY + 0.64 * s), radius: 0.28 * s,
                 startAngle: .degrees(180), endAngle: .degrees(0), clockwise: false)
        p.closeSubpath()
        return p
    }
}

struct AndroidRobotAntennae: Shape {
    func path(in rect: CGRect) -> Path {
        let s = rect.width
        func pt(_ x: CGFloat, _ y: CGFloat) -> CGPoint { CGPoint(x: rect.minX + x * s, y: rect.minY + y * s) }
        var p = Path()
        p.move(to: pt(0.34, 0.4)); p.addLine(to: pt(0.27, 0.27))
        p.move(to: pt(0.66, 0.4)); p.addLine(to: pt(0.73, 0.27))
        return p
    }
}

struct AndroidRobotEyes: Shape {
    func path(in rect: CGRect) -> Path {
        let s = rect.width
        var p = Path()
        for ex in [CGFloat(0.38), CGFloat(0.62)] {
            let r = 0.04 * s
            p.addEllipse(in: CGRect(x: rect.minX + ex * s - r, y: rect.minY + 0.54 * s - r, width: 2 * r, height: 2 * r))
        }
        return p
    }
}
