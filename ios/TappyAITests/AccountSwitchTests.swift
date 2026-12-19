import XCTest
@testable import TappyAI

/// A screen holding account A's data must not survive a switch to account B (owner UAT 29/11: the Chat tab kept A's answers after B signed in).
final class AccountSwitchTests: XCTestCase {
    func testSigningOutOfAnAccountResetsTheScreens() {
        XCTAssertTrue(AccountSwitch.resetsScreens(from: "user-a", to: nil))
    }

    func testSwitchingFromOneAccountToAnotherResetsTheScreens() {
        XCTAssertTrue(AccountSwitch.resetsScreens(from: "user-a", to: "user-b"))
    }

    func testTheSameAccountKeepsItsScreens() {
        XCTAssertFalse(AccountSwitch.resetsScreens(from: "user-a", to: "user-a"))
    }

    func testAGuestSigningInKeepsTheConversationAndTheHeldMessage() {
        XCTAssertFalse(AccountSwitch.resetsScreens(from: nil, to: "user-a"))
        XCTAssertFalse(AccountSwitch.resetsScreens(from: nil, to: nil))
    }
}
