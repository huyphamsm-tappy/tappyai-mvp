import XCTest
@testable import TappyAI

final class ClipFitTests: XCTestCase {
    func testAPhoneShapedClipFillsThePage() {
        XCTAssertFalse(ClipFit.shouldFit(CGSize(width: 1080, height: 1920)))   // 9:16
        XCTAssertFalse(ClipFit.shouldFit(CGSize(width: 720, height: 1280)))
    }

    func testASquareOrLandscapeClipIsFitted() {
        XCTAssertTrue(ClipFit.shouldFit(CGSize(width: 1080, height: 1080)))
        XCTAssertTrue(ClipFit.shouldFit(CGSize(width: 1920, height: 1080)))
        XCTAssertTrue(ClipFit.shouldFit(CGSize(width: 1080, height: 1350)))    // 4:5
    }

    func testAnUnknownSizeKeepsFilling() {
        XCTAssertFalse(ClipFit.shouldFit(.zero))
        XCTAssertFalse(ClipFit.shouldFit(CGSize(width: CGFloat.nan, height: 100)))
        XCTAssertFalse(ClipFit.shouldFit(CGSize(width: 100, height: -1)))
    }
}
