import XCTest
@testable import TappyAI

/// Web 02/12: POST /api/reviews refuses a picture or video that is not from our own store with 400 `invalid_media` + a sentence.
/// The person reads that sentence, not the generic «could not post».
final class ReviewPostMessageTests: XCTestCase {

    private func mapped(_ json: String) -> AppError {
        URLSessionAPIClient.mapHTTP(status: 400, data: Data(json.utf8))
    }

    func testTheServersSentenceForAnInvalidMediaIsShown() {
        let e = mapped(#"{"error":"invalid_media","field":"images","message":"Ảnh này không hợp lệ."}"#)
        XCTAssertEqual(ReviewPostMessage.serverSentence(e), "Ảnh này không hợp lệ.")
    }

    func testARefusalWithoutASentenceKeepsTheGenericLine() {
        XCTAssertNil(ReviewPostMessage.serverSentence(mapped(#"{"error":"invalid_media"}"#)))
        XCTAssertNil(ReviewPostMessage.serverSentence(mapped("{}")))
        XCTAssertNil(ReviewPostMessage.serverSentence(.offline))
        XCTAssertNil(ReviewPostMessage.serverSentence(.validation(message: "   ")))
    }
}
