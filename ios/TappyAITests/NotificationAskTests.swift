import XCTest
import UserNotifications
@testable import TappyAI

final class NotificationAskTests: XCTestCase {
    private let now = Date(timeIntervalSince1970: 1_800_000_000)

    func testAsksOnceTheStatusIsUndecidedAndTheAccountIsSignedIn() {
        XCTAssertTrue(NotificationAsk.shouldAsk(status: .notDetermined, signedIn: true, asks: 0, lastAskedAt: nil, now: now))
    }

    func testNeverAsksAGuest() {
        XCTAssertFalse(NotificationAsk.shouldAsk(status: .notDetermined, signedIn: false, asks: 0, lastAskedAt: nil, now: now))
    }

    func testLeavesAlreadyDecidedStatusesAlone() {
        for status in [UNAuthorizationStatus.authorized, .denied, .provisional, .ephemeral] {
            XCTAssertFalse(NotificationAsk.shouldAsk(status: status, signedIn: true, asks: 0, lastAskedAt: nil, now: now), "\(status.rawValue)")
        }
    }

    func testWaitsAWeekAfterALater() {
        let yesterday = now.addingTimeInterval(-24 * 3600)
        XCTAssertFalse(NotificationAsk.shouldAsk(status: .notDetermined, signedIn: true, asks: 1, lastAskedAt: yesterday, now: now))
        let eightDaysAgo = now.addingTimeInterval(-8 * 24 * 3600)
        XCTAssertTrue(NotificationAsk.shouldAsk(status: .notDetermined, signedIn: true, asks: 1, lastAskedAt: eightDaysAgo, now: now))
    }

    func testStopsAfterTwoExplanations() {
        let longAgo = now.addingTimeInterval(-60 * 24 * 3600)
        XCTAssertFalse(NotificationAsk.shouldAsk(status: .notDetermined, signedIn: true, asks: NotificationAsk.maxAsks, lastAskedAt: longAgo, now: now))
    }

    func testMemoryCountsAndKeepsTheTime() {
        let suite = "NotificationAskTests-\(UUID().uuidString)"
        let defaults = UserDefaults(suiteName: suite)!
        defer { defaults.removePersistentDomain(forName: suite) }
        let memory = NotificationAskMemory(defaults: defaults)
        XCTAssertEqual(memory.asks, 0)
        XCTAssertNil(memory.lastAskedAt)
        memory.recordAsk(at: now)
        XCTAssertEqual(memory.asks, 1)
        XCTAssertEqual(memory.lastAskedAt, now)
    }
}
