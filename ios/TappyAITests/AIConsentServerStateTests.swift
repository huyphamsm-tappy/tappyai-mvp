import XCTest
@testable import TappyAI

/// `GET /api/ai-consent` → `state`: what the server holds for the account, shown in Settings.
final class AIConsentServerStateTests: XCTestCase {
    private func parse(_ json: String) -> AIConsentServerState? { AIConsentServerState.parse(Data(json.utf8)) }

    func testEveryStateOfTheServerIsRead() {
        XCTAssertEqual(parse(#"{"state":"web_only","granted":null}"#), .webOnly)
        XCTAssertEqual(parse(#"{"state":"ios_unasked"}"#), .iosUnasked)
        XCTAssertEqual(parse(#"{"state":"agreed","granted":true,"decision":"agreed","version":2,"currentVersion":2}"#), .agreed)
        XCTAssertEqual(parse(#"{"state":"refused"}"#), .refused)
        XCTAssertEqual(parse(#"{"state":"withdrawn"}"#), .withdrawn)
        XCTAssertEqual(parse(#"{"state":"stale"}"#), .stale)
    }

    func testAnUnknownOrMissingStateIsNil() {
        XCTAssertNil(parse(#"{"state":"something_new"}"#))
        XCTAssertNil(parse(#"{"error":"unauthorized"}"#))
        XCTAssertNil(parse("not json"))
    }

    func testEveryStateHasAWordInBothLanguages() throws {
        let url = URL(fileURLWithPath: #filePath).deletingLastPathComponent().deletingLastPathComponent()
            .appendingPathComponent("TappyAI/Resources/Localizable.xcstrings")
        let text = try String(contentsOf: url, encoding: .utf8)
        for state in [AIConsentServerState.webOnly, .iosUnasked, .agreed, .refused, .withdrawn, .stale] {
            XCTAssertTrue(text.contains("\"\(state.labelKey)\""), state.labelKey)
        }
    }
}
