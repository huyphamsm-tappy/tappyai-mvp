import XCTest
@testable import TappyAI

/// The app address for a web address: only the pages an app can open directly; everything else stays a web address.
final class AppDeepLinkTests: XCTestCase {
    private func app(_ s: String) -> String? { AppDeepLink.appURL(for: URL(string: s)!)?.absoluteString }

    func testATikTokClipOpensTheAppOnThatClip() {
        XCTAssertEqual(app("https://www.tiktok.com/@khachsan/video/7312345678901234567"), "snssdk1233://aweme/detail/7312345678901234567")
        XCTAssertEqual(app("https://tiktok.com/@a.b/video/123?lang=vi"), "snssdk1233://aweme/detail/123")
    }

    func testAYouTubeVideoOpensTheApp() {
        XCTAssertEqual(app("https://www.youtube.com/watch?v=abc_DEF-123"), "youtube://www.youtube.com/watch?v=abc_DEF-123")
        XCTAssertEqual(app("https://youtu.be/abc123"), "youtube://www.youtube.com/watch?v=abc123")
    }

    func testOtherAddressesAndMalformedIdsStayWebAddresses() {
        XCTAssertNil(app("https://www.tiktok.com/search?q=hotel"))
        XCTAssertNil(app("https://www.tiktok.com/@a/video/12ab"))
        XCTAssertNil(app("https://www.youtube.com/results?search_query=x"))
        XCTAssertNil(app("https://www.youtube.com/watch?v=a%20b"))
        XCTAssertNil(app("https://example.com/@a/video/123"))
        XCTAssertNil(app("https://nottiktok.com/@a/video/123"))
    }
}
