import XCTest
@testable import TappyAI

/// The apps panel of the QR / share card. Both apps are published (owner 29/11/2026), so the panel no longer says «Sắp có» / «Coming soon»: it shows
/// each store with its own QR code. The title and «Hoặc truy cập website» still carry the Web's wording (`src/lib/i18n/v3/web.ts` `v3.qr.card.*`).
/// The copy the card renders comes from `CardCopy.string`.
final class QRCardAppsPanelStringsTests: XCTestCase {

    func testViWordingIsTheWebs() {
        XCTAssertEqual(CardCopy.string("share.card.orWebsite", lang: "vi"), "Hoặc truy cập website")
        XCTAssertEqual(CardCopy.string("share.card.appsTitle", lang: "vi"), "Tải ứng dụng TappyAI")
        XCTAssertEqual(CardCopy.string("share.card.googlePlay", lang: "vi"), "Google Play")
        XCTAssertEqual(CardCopy.string("share.card.appStore", lang: "vi"), "App Store")
    }

    func testEnWordingIsTheWebs() {
        XCTAssertEqual(CardCopy.string("share.card.orWebsite", lang: "en"), "Or visit the website")
        XCTAssertEqual(CardCopy.string("share.card.appsTitle", lang: "en"), "Get the TappyAI app")
        XCTAssertEqual(CardCopy.string("share.card.googlePlay", lang: "en"), "Google Play")
        XCTAssertEqual(CardCopy.string("share.card.appStore", lang: "en"), "App Store")
    }

    func testNothingOnTheCardSaysComingSoon() {
        for lang in ["vi", "en"] {
            for key in ["share.card.appsTitle", "share.card.googlePlay", "share.card.appStore", "share.card.orWebsite"] {
                let text = CardCopy.string(key, lang: lang).lowercased()
                XCTAssertFalse(text.contains("sắp có") || text.contains("coming soon"), "\(key) [\(lang)]: \(text)")
            }
        }
    }

    func testTheQrCodesPointToTheTwoRealStoreListings() {
        XCTAssertEqual(TappyStoreLinks.appStore, "https://apps.apple.com/vn/app/tappyai/id6816654420")
        XCTAssertEqual(TappyStoreLinks.googlePlay, "https://play.google.com/store/apps/details?id=com.tappyai.app")
        for url in [TappyStoreLinks.appStore, TappyStoreLinks.googlePlay] {
            XCTAssertNotNil(CardQR.image(for: url), "a QR code can be made for \(url)")
        }
    }
}
