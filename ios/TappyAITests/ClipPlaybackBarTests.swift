import XCTest
@testable import TappyAI

/// The playback pill under a feed clip (web `v3-xp-bar`): the volume rule, the «m:ss / m:ss» text, and where its controls are wired.
final class ClipPlaybackBarTests: XCTestCase {

    // MARK: - Volume

    func testVolumeIsClampedToZeroAndOne() {
        XCTAssertEqual(ClipVolume.clamp(-0.5), 0)
        XCTAssertEqual(ClipVolume.clamp(0), 0)
        XCTAssertEqual(ClipVolume.clamp(0.4), 0.4)
        XCTAssertEqual(ClipVolume.clamp(1), 1)
        XCTAssertEqual(ClipVolume.clamp(7), 1)
    }

    func testAVolumeThatIsNotANumberFallsBackToFull() {
        XCTAssertEqual(ClipVolume.clamp(.nan), 1)
        XCTAssertEqual(ClipVolume.clamp(.infinity), 1)
    }

    func testAMutedClipShowsZeroOnTheSlider() {
        XCTAssertEqual(ClipVolume.shown(volume: 0.7, isMuted: true), 0)
        XCTAssertEqual(ClipVolume.shown(volume: 0.7, isMuted: false), 0.7)
        XCTAssertEqual(ClipVolume.shown(volume: 3, isMuted: false), 1)
    }

    // MARK: - Clock

    func testClockIsMinutesAndTwoDigitSeconds() {
        XCTAssertEqual(ClipClock.text(0), "0:00")
        XCTAssertEqual(ClipClock.text(9.9), "0:09")
        XCTAssertEqual(ClipClock.text(65), "1:05")
        XCTAssertEqual(ClipClock.text(600), "10:00")
    }

    func testClockSurvivesNonsense() {
        XCTAssertEqual(ClipClock.text(-3), "0:00")
        XCTAssertEqual(ClipClock.text(.nan), "0:00")
        XCTAssertEqual(ClipClock.text(.infinity), "0:00")
        XCTAssertEqual(ClipClock.text(1e30), "5999:59")   // clamped to 359 999 s instead of trapping on Int(...)
    }

    func testTheTimeTextIsPositionSlashLength() {
        XCTAssertEqual(ClipClock.pair(position: 12, duration: 75), "0:12 / 1:15")
        XCTAssertEqual(ClipScrubberBar.clock(75), "1:15")
    }

    // MARK: - Where the pill is wired (source pin)

    private func source(_ relative: String) throws -> String {
        let root = URL(fileURLWithPath: #filePath).deletingLastPathComponent().deletingLastPathComponent()
        return try String(contentsOf: root.appendingPathComponent(relative), encoding: .utf8)
    }

    func testThePageUsesThePillAndHasNoSeparateSpeakerCircle() throws {
        let page = try source("TappyAI/Features/Reviews/UI/ReviewPostView.swift")
        XCTAssertTrue(page.contains("ClipPlaybackBar("))
        XCTAssertFalse(page.contains("clipMuteButton"), "the speaker lives in the pill now")
        XCTAssertTrue(page.contains(".fullScreenCover(isPresented: $showClipFullScreen"))
        XCTAssertTrue(page.contains("!showClipFullScreen { videoPlayer.setActive(false) }"),
                      "covering the page with the full-screen view must not stop the clip")
    }

    func testThePillKeepsTheSpeakerIdentifierAndHasAllFiveControls() throws {
        let bar = try source("TappyAI/Features/Reviews/UI/ClipPlaybackBar.swift")
        for id in ["feed-clip-play", "feed-clip-mute", "feed-clip-volume", "feed-clip-fullscreen"] {
            XCTAssertTrue(bar.contains("\"\(id)\""), id)
        }
        let scrubber = try source("TappyAI/Features/Reviews/UI/ClipScrubberBar.swift")
        XCTAssertTrue(scrubber.contains("\"feed-clip-scrubber\""))
        XCTAssertTrue(bar.contains("player.toggleClipMute()"))
        XCTAssertTrue(bar.contains("player.togglePlay()"))
        XCTAssertTrue(bar.contains(".resizeAspect"), "full screen fits the whole picture")
    }
}
