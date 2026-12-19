import XCTest
@testable import TappyAI

/// The analytics door only carries values from closed lists: no chat text, prompt, email or location can pass.
final class AppAnalyticsTests: XCTestCase {
    func testEveryTabIsAKnownScreen() {
        for tab in AppTab.allCases {
            let event = AnalyticsEvent.screen(tab.rawValue)
            XCTAssertNotNil(event, "tab \(tab.rawValue) must be a known screen")
            XCTAssertEqual(event?.name, "screen_view")
            XCTAssertEqual(event?.params["screen_name"], tab.rawValue)
        }
    }

    func testUnknownScreenIsDropped() {
        XCTAssertNil(AnalyticsEvent.screen("a user typed this"))
    }

    func testLoginMethodsAreClosedList() {
        for m in ["password", "email_otp", "google", "apple", "zalo"] {
            XCTAssertEqual(AnalyticsEvent.login(method: m)?.params, ["method": m])
        }
        XCTAssertNil(AnalyticsEvent.login(method: "someone@example.com"))
    }

    func testChatEventCarriesOnlyAnAttachmentFlag() {
        XCTAssertEqual(AnalyticsEvent.chatSent(hasAttachment: true).params, ["has_attachment": "yes"])
        XCTAssertEqual(AnalyticsEvent.chatSent(hasAttachment: false).params, ["has_attachment": "no"])
    }

    func testScamKindIsClosedList() {
        XCTAssertNotNil(AnalyticsEvent.scamCheck(kind: "message"))
        XCTAssertNotNil(AnalyticsEvent.scamCheck(kind: "link"))
        XCTAssertNil(AnalyticsEvent.scamCheck(kind: "https://example.com/pasted"))
    }

    func testNoEventNameDuplicatesWhatFirebaseRecordsItself() {
        let automatic: Set<String> = ["first_open", "session_start", "user_engagement", "app_update", "first_visit"]
        let names = [AnalyticsEvent.screenViewName, AnalyticsEvent.loginName, AnalyticsEvent.chatSentName,
                     AnalyticsEvent.scamCheckName, AnalyticsEvent.repostName]
        XCTAssertTrue(automatic.isDisjoint(with: names))
    }
}
