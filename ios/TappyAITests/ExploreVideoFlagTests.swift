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
}
