import XCTest
@testable import TappyAI

/// Opening one notification must mark only that one (owner UAT 1/12): the server reads `ids`, and a body without it means "mark all".
final class NotificationReadBodyTests: XCTestCase {
    func testOneNotificationIsSentAsAnIdsList() throws {
        let data = try XCTUnwrap(try NotificationsService.readBody(id: "abc"))
        let json = try XCTUnwrap(try JSONSerialization.jsonObject(with: data) as? [String: Any])
        XCTAssertEqual(json["ids"] as? [String], ["abc"])
        XCTAssertNil(json["id"], "`id` alone is not read by the server: it would mark every notification read")
    }

    func testMarkAllHasNoBody() throws {
        XCTAssertNil(try NotificationsService.readBody(id: nil))
    }
}
