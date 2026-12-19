import XCTest
@testable import TappyAI

/// The clip's speaker button (owner 2/12: «bấm không có tác dụng»). It flips the sound the clip really has.
final class ClipMuteRuleTests: XCTestCase {

    func testAClipThatIsSilentGetsItsSoundOnTheFirstTap() {
        // A clip that started muted for autoplay: the person never muted it, so the old rule only flipped a flag and stayed silent.
        let next = ClipMuteRule.toggled(isMuted: true)
        XCTAssertFalse(next.muted)
        XCTAssertFalse(next.userMuted)
    }

    func testAClipWithSoundIsMutedByThePersonOnTheTap() {
        let next = ClipMuteRule.toggled(isMuted: false)
        XCTAssertTrue(next.muted)
        XCTAssertTrue(next.userMuted, "remembered as the person's own choice, so it stays muted when they swipe away and back")
    }

    func testTwoTapsReturnToTheStart() {
        let first = ClipMuteRule.toggled(isMuted: false)
        let second = ClipMuteRule.toggled(isMuted: first.muted)
        XCTAssertFalse(second.muted)
        XCTAssertFalse(second.userMuted)
    }
}
