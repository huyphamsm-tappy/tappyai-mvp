import XCTest
@testable import TappyAI

/// Owner UAT 28/11: the app was in Vietnamese on an English phone and the screens mixed the two languages («Bài viết mới» above «Choose video»),
/// because `NSLocalizedString` (≈740 call sites) followed the PHONE's language while `Text("key")` followed the app's. `AppLanguageBundle` makes
/// the bundle answer in the app language, whatever the phone says.
@MainActor
final class AppLanguageBundleTests: XCTestCase {
    private var savedLanguage: String?

    override func setUp() {
        super.setUp()
        savedLanguage = UserDefaultsStore().string(.language)
        AppLanguageBundle.install()
    }

    override func tearDown() {
        UserDefaultsStore().set(savedLanguage, .language)
        super.tearDown()
    }

    func testNSLocalizedStringFollowsTheLanguageChosenInTheApp() {
        let store = UserDefaultsStore()
        store.set("vi", .language)
        XCTAssertEqual(NSLocalizedString("review.pickVideo", comment: ""), "Chọn video")
        store.set("en", .language)
        XCTAssertEqual(NSLocalizedString("review.pickVideo", comment: ""), "Choose video")
    }

    func testSwitchingNeedsNoRestart() {
        let store = UserDefaultsStore()
        store.set("vi", .language)
        let vi = NSLocalizedString("deals.footer", comment: "")
        store.set("en", .language)
        let en = NSLocalizedString("deals.footer", comment: "")
        XCTAssertNotEqual(vi, en, "the same key answers differently once the app language changes")
        XCTAssertTrue(vi.hasPrefix("Đây không phải quảng cáo"))
        XCTAssertTrue(en.hasPrefix("These are not paid ads"))
    }

    func testAKeyThatIsNotInTheCatalogStillAnswersWithItself() {
        UserDefaultsStore().set("vi", .language)
        XCTAssertEqual(NSLocalizedString("no.such.key.anywhere", comment: ""), "no.such.key.anywhere")
    }

    func testInstallTwiceIsHarmless() {
        AppLanguageBundle.install()
        AppLanguageBundle.install()
        UserDefaultsStore().set("en", .language)
        XCTAssertEqual(NSLocalizedString("review.pickVideo", comment: ""), "Choose video")
    }
}
