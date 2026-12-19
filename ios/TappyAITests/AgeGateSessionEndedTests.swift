import XCTest
@testable import TappyAI

/// A session that cannot be renewed must show the «Đăng nhập lại nhé» notice, not the age screen (UI test testExpiredSessionShowsNotice).
final class AgeGateSessionEndedTests: XCTestCase {

    func testAnEndedSessionIsNotAnUnreadableAge() {
        XCTAssertTrue(AgeGateModifier.sessionEnded(AppError.authentication(reason: .unauthenticated)))
        XCTAssertTrue(AgeGateModifier.sessionEnded(AppError.authentication(reason: .sessionExpired)))
        XCTAssertTrue(AgeGateModifier.sessionEnded(AppError.authentication(reason: .refreshFailed)))
    }

    func testOtherFailuresStillHoldTheAccountOnTheAgeScreen() {
        XCTAssertFalse(AgeGateModifier.sessionEnded(AppError.offline))
        XCTAssertFalse(AgeGateModifier.sessionEnded(AppError.authentication(reason: .forbidden)))
        XCTAssertFalse(AgeGateModifier.sessionEnded(AppError.authentication(reason: .ageGate(code: "age_unknown", message: nil))))
    }
}
