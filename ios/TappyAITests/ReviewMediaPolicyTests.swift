import XCTest
@testable import TappyAI

/// iOS sends a review post only the addresses the server accepts (web `postMediaFields.ts`, 03/12).
final class ReviewMediaPolicyTests: XCTestCase {

    func testYouTubeIsRecognisedByHostNotBySubstring() {
        for ok in ["https://www.youtube.com/watch?v=abcdefghijk", "https://youtu.be/abcdefghijk", "https://m.youtube.com/shorts/x",
                   "youtu.be/abcdefghijk", "youtube.com/watch?v=abcdefghijk"] {
            XCTAssertEqual(ExternalSource.detect(url: ok), .youtube, ok)
        }
        for bad in ["https://evil.example/?x=youtube.com", "https://youtube.com.evil.example/a", "https://notyoutube.com/a",
                    "https://www.tiktok.com/@a/video/1", ""] {
            XCTAssertNil(ExternalSource.detect(url: bad), bad)
        }
    }

    func testOnlyOwnedOrPosterPicturesAreSent() {
        XCTAssertTrue(ReviewMediaPolicy.isOwnedMediaURL(""))
        XCTAssertTrue(ReviewMediaPolicy.isOwnedMediaURL("https://i.ytimg.com/vi/abcdefghijk/hqdefault.jpg"))
        XCTAssertTrue(ReviewMediaPolicy.isOwnedMediaURL("https://storage.googleapis.com/tappyai-media-prod/a/b.jpg"))
        XCTAssertTrue(ReviewMediaPolicy.isOwnedMediaURL("https://abc123.public.blob.vercel-storage.com/x.jpg"))
        XCTAssertTrue(ReviewMediaPolicy.isOwnedMediaURL("https://media.tappyai.com/v/1.mp4"))
        XCTAssertTrue(ReviewMediaPolicy.isOwnedMediaURL("/placeholders/video-1.jpg"))
        for bad in ["https://p16-sign.tiktokcdn.com/a.jpg", "https://storage.googleapis.com/other-bucket/a.jpg", "http://i.ytimg.com/a.jpg",
                    "https://evil.example/a.jpg", "/other/a.jpg", " https://i.ytimg.com/a.jpg", "javascript:alert(1)"] {
            XCTAssertFalse(ReviewMediaPolicy.isOwnedMediaURL(bad), bad)
        }
    }

    func testAForeignThumbnailIsLeftOutAndALinkGetsItsScheme() {
        XCTAssertNil(ReviewMediaPolicy.sendableThumbnail("https://evil.example/a.jpg"))
        XCTAssertNil(ReviewMediaPolicy.sendableThumbnail(nil))
        XCTAssertNil(ReviewMediaPolicy.sendableThumbnail(""))
        XCTAssertEqual(ReviewMediaPolicy.sendableThumbnail("https://i.ytimg.com/vi/x/hqdefault.jpg"), "https://i.ytimg.com/vi/x/hqdefault.jpg")
        XCTAssertEqual(ReviewMediaPolicy.withScheme(" youtu.be/abc "), "https://youtu.be/abc")
        XCTAssertEqual(ReviewMediaPolicy.withScheme("https://youtu.be/abc"), "https://youtu.be/abc")
    }
}
