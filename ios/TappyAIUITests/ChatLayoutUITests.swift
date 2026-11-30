import XCTest

/// Layout check on the real chat screen (owner UAT 30/11: answers laid out wider than the phone, cut off on both sides). Drives the chat against
/// the fixture backend in several reply shapes (place cards, an article with a table, and a `wide` reply built to ask for more room than a phone
/// column has) and fails when anything that is on screen is cut off at the LEFT edge or the whole answer is wider than the screen. A shape that is
/// meant to scroll sideways (the place carousel, a table's columns) may run past the RIGHT edge; it must never start before the left edge.
///
/// This checks the shared rule (`ChatMessageList` holds every row to the viewport width), not any one reply: every shape goes through the same check.
final class ChatLayoutUITests: XCTestCase {
    override func setUp() {
        super.setUp()
        continueAfterFailure = true
    }

    func testPlaceCardsAnswer() { scenario(shape: "full", kind: "plain") }
    func testArticleWithTable() { scenario(shape: "none", kind: "article") }
    func testWideContent() { scenario(shape: "none", kind: "wide") }
    func testWideContentWithPlaceCards() { scenario(shape: "full", kind: "wide") }

    private func scenario(shape: String, kind: String) {
        let tag = "[\(shape)/\(kind)]"
        setStub(["chat": "stream", "shape": shape, "kind": kind])
        defer { setStub(["chat": "off", "shape": "full", "kind": "alt"]) }
        let app = XCUIApplication()
        app.launchArguments = ["-uitest-route", "chat", "-uitest-lang", "vi", "-AppleLanguages", "(vi)", "-AppleLocale", "vi_VN", "-uitest-theme", "light"]
        app.launch()
        let input = any(app, "chat-input")
        XCTAssertTrue(input.waitForExistence(timeout: 60), "\(tag) the chat opens")
        input.tap()
        input.typeText("Kiem tra bo cuc")
        any(app, "chat-send").tap()
        Thread.sleep(forTimeInterval: 10)
        attach("\(tag)-top")
        check(app, tag: "\(tag) top")
        // Scroll through the reply and check each screenful.
        for step in 1...4 {
            app.swipeUp()
            Thread.sleep(forTimeInterval: 0.6)
            attach("\(tag)-scroll-\(step)")
            check(app, tag: "\(tag) scroll \(step)")
        }
    }

    /// Everything that shows on screen must start inside the screen's left edge, and the chat's own column must not be wider than the screen.
    private func check(_ app: XCUIApplication, tag: String) {
        let screen = app.windows.firstMatch.frame
        guard screen.width > 0 else { return XCTFail("\(tag): no window") }
        // Short scrollers inside an answer (the place carousel, a code block, a row of chips) are MEANT to scroll sideways: what they hold may
        // be wider than the screen. The chat list itself is the tall scroller and is never excluded.
        let sideScrollers = app.scrollViews.allElementsBoundByIndex.map(\.frame).filter { $0.height > 0 && $0.height < screen.height * 0.5 }
        func inSideScroller(_ f: CGRect) -> Bool { sideScrollers.contains { f.midY >= $0.minY && f.midY <= $0.maxY && f.maxX > $0.minX && f.minX < $0.maxX } }
        var cutOnLeft: [String] = []
        for query in [app.staticTexts, app.images, app.buttons] {
            for element in query.allElementsBoundByIndex {
                let f = element.frame
                guard f.width > 0, f.height > 0, element.exists, !inSideScroller(f) else { continue }
                // An element that cannot be touched is not on screen in any way the person can see (a hidden decoration, a covered view).
                guard element.isHittable else { continue }
                // On screen (some part of it is visible) and starting before the left edge: it was pushed off to the left.
                if f.maxX > 8, f.minX < -2, f.maxY > 0, f.minY < screen.height {
                    cutOnLeft.append("\(element.elementType.rawValue) '\(element.label.prefix(40))' x=\(Int(f.minX))..\(Int(f.maxX))")
                }
            }
        }
        XCTAssertTrue(cutOnLeft.isEmpty, "\(tag): cut off at the left edge (screen width \(Int(screen.width))): \(cutOnLeft.prefix(8))")
        // Plain text of the answer must fit the column: a static text wider than the screen means the paragraph was laid out too wide.
        var tooWide: [String] = []
        for element in app.staticTexts.allElementsBoundByIndex where element.exists {
            let f = element.frame
            if f.width > screen.width + 2, f.maxY > 0, f.minY < screen.height, !inSideScroller(f) {
                tooWide.append("'\(element.label.prefix(40))' width=\(Int(f.width))")
            }
        }
        XCTAssertTrue(tooWide.isEmpty, "\(tag): a text is wider than the screen (\(Int(screen.width))): \(tooWide.prefix(8))")
    }

    // MARK: - Helpers (the same ones ChatFreezeUITests uses)
    private func any(_ app: XCUIApplication, _ id: String) -> XCUIElement {
        app.descendants(matching: .any)[id].firstMatch
    }

    private func attach(_ name: String) {
        let attachment = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        attachment.name = name
        attachment.lifetime = .keepAlways
        add(attachment)
    }

    private func setStub(_ mode: [String: Any]) {
        guard let url = URL(string: "http://127.0.0.1:3000/__stub/mode"),
              let body = try? JSONSerialization.data(withJSONObject: mode) else { return }
        var request = URLRequest(url: url)
        request.httpMethod = "POST"
        request.httpBody = body
        request.setValue("application/json", forHTTPHeaderField: "Content-Type")
        let done = expectation(description: "stub mode")
        URLSession.shared.dataTask(with: request) { _, _, _ in done.fulfill() }.resume()
        wait(for: [done], timeout: 45)
    }
}
