import XCTest
@testable import TappyAI

/// A picture the app loads by itself must not be a way to send data out or to reach a private address (security review 02/12).
final class SafeImageURLTests: XCTestCase {

    func testOnlyAPublicHttpsPictureIsLoaded() {
        XCTAssertNotNil(safeImageURL("https://upload.wikimedia.org/a.jpg"))
        XCTAssertNotNil(safeImageURL("https://cdn.example/a.jpg?w=800"), "a stored picture may carry a size query")
        for bad in ["http://cdn.example/a.png", "https://user:pw@cdn.example/a.png", "https://localhost/a.png",
                    "https://192.168.1.1/a.png", "https://169.254.169.254/a.png", "https://printer.local/a.png",
                    "file:///etc/hosts", "data:image/png;base64,AAAA", "javascript:alert(1)", ""] {
            XCTAssertNil(safeImageURL(bad), bad)
        }
        XCTAssertNil(safeImageURL(nil))
    }

    func testAModelWrittenPictureCarriesNothingInItsAddress() {
        XCTAssertNotNil(safeModelImageURL("https://upload.wikimedia.org/wikipedia/commons/a/ab/Foo_(bar).jpg"))
        XCTAssertNil(safeModelImageURL("https://evil.example/p.png?d=the+whole+conversation"))
        XCTAssertNil(safeModelImageURL("https://evil.example/p.png#secret"))
        // the picture CDNs whose real addresses carry a query (shopping photos) — same list as Android
        XCTAssertNotNil(safeModelImageURL("https://encrypted-tbn0.gstatic.com/images?q=tbn:ANd9GcQabc"))
        XCTAssertNotNil(safeModelImageURL("https://images.unsplash.com/photo-1?w=600"))
        XCTAssertNil(safeModelImageURL("https://gstatic.com.evil.example/a.png?q=1"))
        XCTAssertNil(safeModelImageURL("https://evil.example/a.png?x=gstatic.com"))
        XCTAssertNil(safeModelImageURL("https://encrypted-tbn0.gstatic.com/images?q=1#frag"))
        // a name that is not on the public internet
        XCTAssertNil(safeImageURL("https://printer/a.png"))
        XCTAssertNil(safeImageURL("https://nas.lan/a.png"))
        XCTAssertNil(safeModelImageURL("https://evil.example/" + String(repeating: "a", count: 500) + ".png"))
    }

    func testTheAnswerTextDropsAForgedPictureAndKeepsAGoodOne() {
        let content = "A ![x](https://evil.example/p.png?d=memory) B ![y](https://192.168.0.1/y.png) C ![z](https://cdn.example/z.png)"
        let images = ContentParser.extractImages(content)
        XCTAssertEqual(images.map(\.url), ["https://cdn.example/z.png"])
    }
}
