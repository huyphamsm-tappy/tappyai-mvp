import XCTest
@testable import TappyAI

/// `flags.exploreVideoPipeline` (web EXPLORE_VIDEO_PIPELINE_ENABLED): true = the pipeline, false = the older path, absent = try the pipeline.
final class ExploreVideoFlagTests: XCTestCase {
    private func flags(_ json: String) throws -> AppConfig.Flags {
        try JSONDecoder().decode(AppConfig.Flags.self, from: Data(json.utf8))
    }

    func testTheFlagIsReadAsTheServerSendsIt() throws {
        XCTAssertEqual(try flags(#"{"showProUpgrade":false,"exploreVideoPipeline":true}"#).exploreVideoPipeline, true)
        XCTAssertEqual(try flags(#"{"showProUpgrade":false,"exploreVideoPipeline":false}"#).exploreVideoPipeline, false)
    }

    func testAServerWithoutTheFlagGivesNil() throws {
        XCTAssertNil(try flags(#"{"showProUpgrade":false}"#).exploreVideoPipeline)
    }

    // The clip ceilings come from the server (`upload.*`); a missing, zero or negative number falls back to the defaults (as Android does).
    func testTheClipCeilingsAreTheServersOrTheDefaults() {
        let server = UploadLimits.resolved(sizeMb: 200, acceptSec: 400)
        XCTAssertEqual(server.maxBytes, 200 * 1024 * 1024)
        XCTAssertEqual(server.acceptSec, 400)
        for bad in [nil, 0, -5] as [Int?] {
            let fallback = UploadLimits.resolved(sizeMb: bad, acceptSec: bad)
            XCTAssertEqual(fallback.maxBytes, 150 * 1024 * 1024)
            XCTAssertEqual(fallback.acceptSec, 305)
        }
    }

    func testTheDurationRuleUsesTheGivenCeilingAndRejectsAnUnreadableOne() {
        XCTAssertTrue(UploadLimits.isAcceptableVideoDuration(305, acceptSec: 305))
        XCTAssertFalse(UploadLimits.isAcceptableVideoDuration(306, acceptSec: 305))
        XCTAssertTrue(UploadLimits.isAcceptableVideoDuration(350, acceptSec: 400))
        for bad in [0.0, -1.0, .nan, .infinity] { XCTAssertFalse(UploadLimits.isAcceptableVideoDuration(bad, acceptSec: 305)) }
    }

    // «Thông báo kiểm duyệt» follows `p8.moderationNotices` when the server sends it.
    func testTheNoticesRowFollowsItsOwnFlag() {
        XCTAssertTrue(SafetyFlags(reports: false, userBlocks: false, commentModeration: false, moderationNotices: true).showsNotices)
        XCTAssertFalse(SafetyFlags(reports: true, userBlocks: true, commentModeration: false, moderationNotices: false).showsNotices)
        XCTAssertTrue(SafetyFlags(reports: true, userBlocks: false, commentModeration: false, moderationNotices: nil).showsNotices, "an older server: the old rule")
        XCTAssertFalse(SafetyFlags.off.showsNotices)
    }
}
