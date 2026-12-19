import XCTest
@testable import TappyAI

/// The moderation gate's refusals (web 03/12) keep the server's sentence all the way to the screen.
final class ServerSentenceTests: XCTestCase {

    private func body(_ code: String, message: String?) -> Data {
        var o: [String: String] = ["error": code, "code": code]
        if let message { o["message"] = message }
        return try! JSONSerialization.data(withJSONObject: o)
    }

    func testEachModerationRefusalCarriesItsSentence() {
        for (status, code) in [(422, "content_blocked"), (429, "moderation_locked"), (503, "moderation_unavailable")] {
            let error = URLSessionAPIClient.mapHTTP(status: status, data: body(code, message: "Nội dung này chưa đăng được."))
            XCTAssertEqual(ServerSentence.of(error), "Nội dung này chưa đăng được.", code)
        }
    }

    func testWithoutASentenceThereIsNoneToShowAndTheScreenKeepsItsOwnLine() {
        let error = URLSessionAPIClient.mapHTTP(status: 422, data: body("content_blocked", message: nil))
        XCTAssertNil(ServerSentence.of(error), "a machine code is not a sentence")
        XCTAssertEqual(ServerSentence.of(error, else: "generic"), "generic")
        XCTAssertNil(ServerSentence.of(URLSessionAPIClient.mapHTTP(status: 400, data: Data(#"{"error":"group_full"}"#.utf8))))
        XCTAssertNil(ServerSentence.of(AppError.offline))
    }

    func testAGroupShowsTheModerationSentenceNotTheNameRequiredLine() {
        let error = URLSessionAPIClient.mapHTTP(status: 422, data: body("content_blocked", message: "Tên nhóm chưa phù hợp."))
        XCTAssertEqual(GroupErrorMessages.text(for: error, action: .create), "Tên nhóm chưa phù hợp.")
    }

    func testOtherRefusalsAreUnchanged() {
        XCTAssertEqual(URLSessionAPIClient.mapHTTP(status: 429, data: body("request_limit", message: nil)), .network(status: 429, code: "request_limit"))
    }
}
