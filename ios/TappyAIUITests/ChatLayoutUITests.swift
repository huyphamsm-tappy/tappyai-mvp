import XCTest

/// Layout check on the real chat screen (owner UAT 30/11: answers laid out wider than the phone, cut off on both sides). Drives the chat against
/// the fixture backend in several reply shapes (place cards, an article with a table, and a `wide` reply built to ask for more room than a phone
/// column has) and fails when anything that is on screen is cut off at the LEFT edge or a text is wider than the screen. A shape that is meant to
/// scroll sideways (the place carousel, a code block) may run past the RIGHT edge; it must never start before the left edge.
///
/// This checks the shared rule (`ChatMessageList` holds every row to the viewport width), not any one reply: every shape goes through the same check.
/// The whole accessibility tree is read in ONE snapshot per check (asking elements one by one took minutes).
final class ChatLayoutUITests: XCTestCase {
    override func setUp() {
        super.setUp()
        continueAfterFailure = true
    }

    func testPlaceCardsAnswer() { scenario(shape: "full", kind: "plain") }
    func testArticleWithTable() { scenario(shape: "none", kind: "article") }
    func testWideContent() { scenario(shape: "none", kind: "wide") }
    func testWideContentWithPlaceCards() { scenario(shape: "full", kind: "wide") }

    // Unified renderer, step 4: the SAME fixture reply drawn with the switch OFF («old») and ON («new»); both screens are attached and both
    // go through the same left-edge check. The new drawing must also be the one in use when the switch is ON, and absent when it is OFF.
    func testOldVsNewPlaceCardsAnswer() { compare(shape: "places3", kind: "plain") }
    func testOldVsNewArticleWithTable() { compare(shape: "none", kind: "article") }
    func testOldVsNewSubjectCards() { compare(shape: "none", kind: "entities") }
    func testOldVsNewSubjectCardsWithPlaces() { compare(shape: "places3", kind: "entities") }
    /// Blocks with missing data (a thin subject card, a gallery with no pictures, unknown blocks, a booking with no link): no blank area in either.
    func testOldVsNewBlocksWithMissingData() { compare(shape: "none", kind: "partial") }
    /// Step 5: every block of the frame is unknown; the old drawing shows none of it, the new drawing one neutral card for the one with words.
    func testOldVsNewOnlyUnknownBlocks() { compare(shape: "none", kind: "unknownonly") }

    private func compare(shape: String, kind: String) {
        scenario(shape: shape, kind: kind, unified: false)
        scenario(shape: shape, kind: kind, unified: true)
    }

    private func scenario(shape: String, kind: String, unified: Bool? = nil) {
        let mode = unified == nil ? "" : (unified == true ? "new" : "old")
        let tag = unified == nil ? "[\(shape)/\(kind)]" : "[\(mode) \(shape)/\(kind)]"
        setStub(["chat": "stream", "shape": shape, "kind": kind])
        defer { setStub(["chat": "off", "shape": "full", "kind": "alt"]) }
        let app = XCUIApplication()
        app.launchArguments = ["-uitest-route", "chat", "-uitest-lang", "vi", "-AppleLanguages", "(vi)", "-AppleLocale", "vi_VN", "-uitest-theme", "light"]
        if let unified { app.launchArguments += ["-tappy.unifiedAnswer", unified ? "YES" : "NO"] }
        app.launch()
        let input = any(app, "chat-input")
        XCTAssertTrue(input.waitForExistence(timeout: 60), "\(tag) the chat opens")
        input.tap()
        input.typeText("Kiem tra bo cuc")
        any(app, "chat-send").tap()
        // Step 4 evidence: shoot only a FINISHED reply (no fixed sleep: a long article was still streaming after 10 s on the runner).
        let finished = waitUntilReplyFinished(app, tag: tag)
        if finished, let unified {
            let inUse = any(app, "unified-answer").exists
            XCTAssertEqual(inUse, unified, "\(tag) the unified drawing is \(unified ? "in use" : "absent")")
        }
        // Step 5: a block the app does not know, with words, becomes ONE neutral card in the new drawing only; the one with only an address
        // makes none, and no address or field name ever shows.
        if finished, let unified, kind == "partial" || kind == "unknownonly" {
            attachHierarchy(app, tag: tag)
            checkNeutralCard(app, tag: tag, expected: unified)
            let leaks = app.staticTexts.matching(NSPredicate(format: "label CONTAINS[c] %@ OR label CONTAINS[c] %@", "example.com", "mystery")).count
            XCTAssertEqual(leaks, 0, "\(tag) no address or block name shows")
        }
        // The list follows a reply to its end; go back to the start of the conversation so the shots cover the whole answer top to bottom.
        for _ in 0..<8 { app.swipeDown() }
        Thread.sleep(forTimeInterval: 0.6)
        attach("\(tag)-top")
        check(app, tag: "\(tag) top")
        // Heading numbers are decided on the whole answer: the same «1. Elon Musk» in the old and the new drawing.
        if kind == "entities", unified != nil {
            let numbered = app.staticTexts.matching(NSPredicate(format: "label BEGINSWITH %@", "1. Elon")).count
            XCTAssertGreaterThan(numbered, 0, "\(tag) the first heading is numbered «1. Elon Musk»")
        }
        for step in 1...(kind == "article" ? 6 : 3) {
            app.swipeUp()
            Thread.sleep(forTimeInterval: 0.6)
            attach("\(tag)-scroll-\(step)")
            check(app, tag: "\(tag) scroll \(step)")
            if kind == "partial" { checkNoBlankGap(app, tag: "\(tag) scroll \(step)") }
        }
        if kind == "partial" { checkNoBlankGap(app, tag: "\(tag) top") }
    }

    /// INVESTIGATION ONLY (owner-approved 04/12/2026): attaches what the accessibility tree really holds at the moment the neutral card is checked.
    /// It asserts nothing and changes no locator. Two attachments per call: the WHOLE `debugDescription` of the app (not cut), and a list of the elements
    /// that match the card's words or identifiers, with type, identifier, label, frame, `isHittable` and `exists`, found by a query over every element
    /// of the app (not limited to any container). The matches use «contains», so a label that joins several of the card's words is found too.
    private func attachHierarchy(_ app: XCUIApplication, tag: String) {
        let full = XCTAttachment(string: app.debugDescription)
        full.name = "\(tag)-full-accessibility-hierarchy"
        full.lifetime = .keepAlways
        add(full)

        var lines: [String] = []
        let probes: [(String, NSPredicate)] = [
            ("label contains «Giá vàng»", NSPredicate(format: "label CONTAINS[c] %@", "Giá vàng")),
            ("label contains «triệu/lượng»", NSPredicate(format: "label CONTAINS[c] %@", "triệu/lượng")),
            ("label contains «SJC»", NSPredicate(format: "label CONTAINS[c] %@", "SJC")),
            ("identifier unified-neutral-card", NSPredicate(format: "identifier == %@", "unified-neutral-card")),
            ("identifier unified-answer", NSPredicate(format: "identifier == %@", "unified-answer")),
        ]
        for (name, predicate) in probes {
            let query = app.descendants(matching: .any).matching(predicate)
            let count = query.count
            lines.append("\(name): \(count) match(es)")
            for index in 0..<min(count, 30) {
                let element = query.element(boundBy: index)
                lines.append("  [\(index)] type=\(element.elementType.rawValue) identifier='\(element.identifier)' label='\(element.label)' frame=\(element.frame) hittable=\(element.isHittable) exists=\(element.exists)")
            }
        }
        let list = XCTAttachment(string: lines.joined(separator: "\n"))
        list.name = "\(tag)-matching-elements"
        list.lifetime = .keepAlways
        add(list)
    }

    /// Step 5: the neutral card of an unknown block with words («Giá vàng» / «SJC» / «80 triệu/lượng» in the fixture). Looked up by the words on screen, in
    /// ONE accessibility snapshot, inside the answer of the reply under test: the unified answer's own area in the new drawing, the chat list's band in the
    /// old one (which has no such container). The hierarchy of what was found (type, identifier, frame, ancestors) is always attached, so a failure shows
    /// what the accessibility tree really exposes.
    ///  - old drawing: neither the title nor the value is anywhere in the answer, and there is no `unified-neutral-card` element;
    ///  - new drawing: the title and the value are each on screen exactly once, and they belong to ONE card: the smallest element that holds both holds
    ///    nothing else with words (no paragraph of the answer, no other card).
    private func checkNeutralCard(_ app: XCUIApplication, tag: String, expected: Bool) {
        guard let root = try? app.snapshot() else { return XCTFail("\(tag): no snapshot") }
        struct Entry { let snapshot: XCUIElementSnapshot; let path: [XCUIElementSnapshot] }
        var all: [Entry] = []
        func walk(_ s: XCUIElementSnapshot, _ path: [XCUIElementSnapshot]) {
            all.append(Entry(snapshot: s, path: path))
            s.children.forEach { walk($0, path + [s]) }
        }
        walk(root, [])
        let screen = root.frame
        let region: CGRect
        if expected {
            guard let answer = all.first(where: { $0.snapshot.identifier == "unified-answer" }) else { return XCTFail("\(tag): no unified answer area") }
            region = answer.snapshot.frame
        } else {
            region = CGRect(x: 0, y: 130, width: screen.width, height: max(0, screen.height - 360))
        }
        func inside(_ e: Entry) -> Bool { region.contains(CGPoint(x: e.snapshot.frame.midX, y: e.snapshot.frame.midY)) }
        func found(_ label: String) -> [Entry] { all.filter { $0.snapshot.label == label && inside($0) } }
        let titles = found("Giá vàng"), values = found("80 triệu/lượng")
        let cardElements = all.filter { $0.snapshot.identifier == "unified-neutral-card" }

        func describe(_ e: Entry) -> String {
            let chain = e.path.map { "\($0.elementType.rawValue):'\($0.identifier)':'\($0.label.prefix(24))'" }.joined(separator: " > ")
            return "type=\(e.snapshot.elementType.rawValue) id='\(e.snapshot.identifier)' label='\(e.snapshot.label)' frame=\(e.snapshot.frame)\n    ancestors: \(chain)"
        }
        var report = "region \(region)\nelements with identifier unified-neutral-card: \(cardElements.count)\n"
        report += "title hits: \(titles.count)\n" + titles.map(describe).joined(separator: "\n") + "\n"
        report += "value hits: \(values.count)\n" + values.map(describe).joined(separator: "\n") + "\n"
        let note = XCTAttachment(string: report)
        note.name = "\(tag)-neutral-card-hierarchy"
        note.lifetime = .keepAlways
        add(note)

        guard expected else {
            XCTAssertEqual(titles.count, 0, "\(tag) old drawing: the card's title is not in the answer")
            XCTAssertEqual(values.count, 0, "\(tag) old drawing: the card's value is not in the answer")
            XCTAssertEqual(cardElements.count, 0, "\(tag) old drawing: no neutral card element")
            return
        }
        XCTAssertEqual(titles.count, 1, "\(tag) the card's title shows exactly once in the answer")
        XCTAssertEqual(values.count, 1, "\(tag) the card's value shows exactly once in the answer")
        guard let title = titles.first, let value = values.first else { return }
        // the smallest element that holds both: its path is the longest prefix the two share
        var common: XCUIElementSnapshot?
        for (a, b) in zip(title.path, value.path) {
            if a.frame == b.frame, a.elementType == b.elementType, a.identifier == b.identifier, a.label == b.label { common = a } else { break }
        }
        guard let card = common else { return XCTFail("\(tag): the title and the value share no container") }
        var words: [String] = []
        func collectWords(_ s: XCUIElementSnapshot) { if !s.label.isEmpty { words.append(s.label) }; s.children.forEach(collectWords) }
        collectWords(card)
        let allowed: Set<String> = ["Giá vàng", "SJC", "80 triệu/lượng"]
        let foreign = words.filter { !allowed.contains($0) }
        XCTAssertTrue(foreign.isEmpty, "\(tag) the title and the value are NOT one card: their container also holds \(foreign.prefix(6)) (see \(tag)-neutral-card-hierarchy)")
    }

    /// A block that has nothing to show must leave no empty area: between two things on screen, inside the chat list, the free space stays small.
    /// The measured widest gap is always attached, so a failure shows its size.
    private func checkNoBlankGap(_ app: XCUIApplication, tag: String) {
        guard let root = try? app.snapshot() else { return XCTFail("\(tag): no snapshot") }
        let screen = root.frame
        // the chat list lies between the header and the input bar
        let top: CGFloat = 130, bottom = screen.height - 230
        var all: [XCUIElementSnapshot] = []
        func walk(_ s: XCUIElementSnapshot) { all.append(s); s.children.forEach(walk) }
        walk(root)
        let boxes = all.filter { [.staticText, .button, .image].contains($0.elementType) && $0.frame.width > 0 && $0.frame.height > 0 }
            .map(\.frame).filter { $0.maxY > top && $0.minY < bottom }.sorted { $0.minY < $1.minY }
        // only the space BETWEEN two things counts (a short chat has free space above and below the answer, which is not a hole in it)
        guard let first = boxes.first else { return }
        var reach = first.maxY
        var widest: CGFloat = 0
        for box in boxes.dropFirst() {
            widest = max(widest, box.minY - reach)
            reach = max(reach, box.maxY)
        }
        let note = XCTAttachment(string: "widest empty band: \(Int(widest)) pt (chat list \(Int(top))...\(Int(bottom)))")
        note.name = "\(tag)-widest-gap"
        note.lifetime = .keepAlways
        add(note)
        XCTAssertLessThan(widest, 240, "\(tag): an empty band of \(Int(widest)) pt inside the answer")
    }

    /// Waits until the reply has finished AND its drawing has settled, then returns true. While a reply streams the round send button is replaced by
    /// the stop button (`chat-send` is absent); when the reply is done `chat-send` is back. After that the screen's content must be the same in two
    /// samples 1.5 s apart (the drawing of a finished reply follows the last word). On timeout it attaches a screenshot and the element tree, fails
    /// the test with the reason, and returns false.
    private func waitUntilReplyFinished(_ app: XCUIApplication, tag: String, timeout: TimeInterval = 150) -> Bool {
        let send = any(app, "chat-send")
        let deadline = Date().addingTimeInterval(timeout)
        // 1. the reply starts: the send button goes away (when it never does, the reply was already over before we looked)
        let startDeadline = Date().addingTimeInterval(20)
        while send.exists, Date() < startDeadline { Thread.sleep(forTimeInterval: 0.25) }
        // 2. the reply ends: the send button is back
        while !send.exists, Date() < deadline { Thread.sleep(forTimeInterval: 0.5) }
        guard send.exists else { return failedToFinish(app, tag: tag, why: "the stop button never went away (reply still streaming after \(Int(timeout)) s)") }
        // 3. the drawing settles
        var last = screenSignature(app)
        var steady = 0
        while steady < 2, Date() < deadline {
            Thread.sleep(forTimeInterval: 1.5)
            let now = screenSignature(app)
            steady = (now == last && now != nil) ? steady + 1 : 0
            last = now
        }
        guard steady >= 2 else { return failedToFinish(app, tag: tag, why: "the content kept changing after the reply finished") }
        return true
    }

    private func failedToFinish(_ app: XCUIApplication, tag: String, why: String) -> Bool {
        attach("\(tag)-TIMEOUT")
        let tree = XCTAttachment(string: String(app.debugDescription.split(separator: "\n").prefix(400).joined(separator: "\n")))
        tree.name = "\(tag)-TIMEOUT-element-tree"
        tree.lifetime = .keepAlways
        add(tree)
        XCTFail("\(tag): \(why)")
        return false
    }

    /// What is on screen, as one string (every label and the number of elements), to tell a settled screen from one that is still changing.
    private func screenSignature(_ app: XCUIApplication) -> String? {
        guard let root = try? app.snapshot() else { return nil }
        var count = 0
        var labels: [String] = []
        func walk(_ s: XCUIElementSnapshot) { count += 1; if !s.label.isEmpty { labels.append(s.label) }; s.children.forEach(walk) }
        walk(root)
        return "\(count)|" + labels.joined(separator: "¦")
    }

    /// Everything with a label that shows on screen must start inside the screen's left edge, and no text may be wider than the screen.
    private func check(_ app: XCUIApplication, tag: String) {
        guard let root = try? app.snapshot() else { return XCTFail("\(tag): no snapshot") }
        let screen = root.frame
        guard screen.width > 0 else { return XCTFail("\(tag): empty screen") }
        var all: [XCUIElementSnapshot] = []
        func walk(_ s: XCUIElementSnapshot) { all.append(s); s.children.forEach(walk) }
        walk(root)
        // Short scrollers inside an answer (the place carousel, a code block, a row of chips) are MEANT to scroll sideways: what they hold may be
        // wider than the screen. The chat list itself is the tall scroller and is never excluded.
        let sideScrollers = all.filter { $0.elementType == .scrollView && $0.frame.height > 0 && $0.frame.height < screen.height * 0.5 }.map(\.frame)
        func inSideScroller(_ f: CGRect) -> Bool {
            sideScrollers.contains { f.midY >= $0.minY && f.midY <= $0.maxY && f.maxX > $0.minX && f.minX < $0.maxX }
        }
        var cutOnLeft: [String] = []
        var tooWide: [String] = []
        for s in all where [.staticText, .button, .image].contains(s.elementType) {
            let f = s.frame
            // A picture or view with no label is a decoration the person cannot read: only what carries words counts.
            guard f.width > 0, f.height > 0, !s.label.isEmpty, !inSideScroller(f) else { continue }
            let onScreen = f.maxY > 0 && f.minY < screen.height
            guard onScreen else { continue }
            if f.maxX > 8, f.minX < -2 {
                cutOnLeft.append("\(s.elementType.rawValue) '\(s.label.prefix(40))' x=\(Int(f.minX))..\(Int(f.maxX))")
            }
            if s.elementType == .staticText, f.width > screen.width + 2 {
                tooWide.append("'\(s.label.prefix(40))' width=\(Int(f.width))")
            }
        }
        XCTAssertTrue(cutOnLeft.isEmpty, "\(tag): cut off at the left edge (screen width \(Int(screen.width))): \(cutOnLeft.prefix(8))")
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
