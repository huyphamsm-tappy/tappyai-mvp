import XCTest
@testable import TappyAI

/// Unified Response Renderer, step 3: the switch is OFF by default, only a finished plain reply is eligible, and the bridge gives the composer
/// exactly what the chat row holds (no old «drop the cards when places exist» rule).
final class UnifiedAnswerTests: XCTestCase {

    private func isolatedDefaults() -> UserDefaults {
        let suite = "unified-answer-tests-\(UUID().uuidString)"
        let defaults = UserDefaults(suiteName: suite)!
        defaults.removePersistentDomain(forName: suite)
        return defaults
    }

    private func frame(_ blocks: String) throws -> PresentationFrame {
        let json = #"{"kind":"tappy.presentation.v1","v":1,"presentation":{"v":1,"blocks":\#(blocks)}}"#
        let item = try XCTUnwrap(try JSONSerialization.jsonObject(with: Data(json.utf8)) as? [String: Any])
        return try XCTUnwrap(PresentationFrames.frame(item))
    }

    private let profiles = #"[{"id":"p","type":"profiles","items":[{"name":"Hà Nội","points":[{"text":"Thủ đô của Việt Nam"}]}]}]"#

    // MARK: the switch

    func testTheSwitchIsOffByDefaultOutsideTestFlight() {
        XCTAssertFalse(UnifiedAnswerFlag.isOn(isolatedDefaults(), testFlight: false), "App Store, debug and simulator: the old drawing")
        XCTAssertFalse(UnifiedAnswerFlag.isOn(isolatedDefaults()), "this test run is not a TestFlight build")
    }

    func testTheSwitchIsOnByDefaultInATestFlightBuild() {
        XCTAssertTrue(UnifiedAnswerFlag.isOn(isolatedDefaults(), testFlight: true))
    }

    func testAStoredValueAlwaysWinsOverTheBuildDefault() {
        let defaults = isolatedDefaults()
        defaults.set(true, forKey: UnifiedAnswerFlag.defaultsKey)
        XCTAssertTrue(UnifiedAnswerFlag.isOn(defaults, testFlight: false))
        XCTAssertTrue(UnifiedAnswerFlag.isOn(defaults, testFlight: true))
        defaults.set(false, forKey: UnifiedAnswerFlag.defaultsKey)
        XCTAssertFalse(UnifiedAnswerFlag.isOn(defaults, testFlight: false))
        XCTAssertFalse(UnifiedAnswerFlag.isOn(defaults, testFlight: true), "NO turns it off even in TestFlight (to compare with the old drawing)")
    }

    func testTheSwitchKeyIsTheLaunchArgumentName() {
        XCTAssertEqual(UnifiedAnswerFlag.defaultsKey, "tappy.unifiedAnswer")
    }

    // MARK: eligibility

    func testAFinishedPlainReplyIsEligible() {
        XCTAssertTrue(UnifiedAnswer.isEligible(UnifiedAnswerFacts(text: "Một câu trả lời.")))
    }

    func testEveryOtherKindOfReplyKeepsTheOldDrawing() {
        XCTAssertFalse(UnifiedAnswer.isEligible(UnifiedAnswerFacts(text: "x", isStreaming: true)), "still arriving")
        XCTAssertFalse(UnifiedAnswer.isEligible(UnifiedAnswerFacts(text: "x", isUnreadable: true)))
        XCTAssertFalse(UnifiedAnswer.isEligible(UnifiedAnswerFacts(text: "x", hasResearchOrReport: true)))
        XCTAssertFalse(UnifiedAnswer.isEligible(UnifiedAnswerFacts(text: "x", hasInlinePictures: true)), "pictures in the text are not carried yet")
        XCTAssertFalse(UnifiedAnswer.isEligible(UnifiedAnswerFacts(text: "  \n ")), "no words")
    }

    // MARK: the bridge

    func testTheBridgeListsEachChannelTheRowHolds() {
        let facts = UnifiedAnswerFacts(
            text: "Gợi ý.", places: [PlaceCardView(id: "a", name: "Phở Thìn", rank: 1)], hasSafety: true,
            docMedia: [DocMediaItem(title: "Tesla", src: "https://example.com/a.jpg", source: .wikipedia)],
            hasMedia: true, hasPartnerLinks: true, hasSources: true, showsProNote: true)
        let input = UnifiedAnswer.input(facts)
        XCTAssertEqual(input.attachments.map(\.kind), [.safety, .places, .media, .pictures, .partnerLinks, .sources, .proNote])
        XCTAssertEqual(input.attachments.first { $0.kind == .pictures }?.anchorTitle, "Tesla")
        XCTAssertEqual(input.places.map(\.name), ["Phở Thìn"])
    }

    func testWithAPlanThePlacesRideInsideItAndHaveNoCardOfTheirOwn() {
        let facts = UnifiedAnswerFacts(text: "Lịch trình.", places: [PlaceCardView(id: "a", name: "Khách sạn A", rank: 1)], hasPlan: true)
        XCTAssertEqual(UnifiedAnswer.input(facts).attachments.map(\.kind), [.plan])
    }

    func testPlaceDigestHoldsTheWordsOfTheCard() {
        var place = PlaceCardView(id: "a", name: "Phở Thìn", rank: 1)
        place.address = "13 Lò Đúc"
        place.openingHours = "6h-22h"
        place.categories = ["Phở"]
        place.reasons = ["Nước dùng đậm"]
        let digest = UnifiedAnswer.digest(of: place)
        XCTAssertEqual(digest.name, "Phở Thìn")
        for word in ["13 Lò Đúc", "6h-22h", "Phở", "Nước dùng đậm"] { XCTAssertTrue(digest.text.contains(word), word) }
    }

    // MARK: end to end through the composer

    func testSubjectCardsAndPlaceCardsBothStayWhenTheyDiffer() throws {
        let facts = UnifiedAnswerFacts(text: "Gợi ý ăn tối ở Hà Nội.", presentation: try frame(profiles),
                                       places: [PlaceCardView(id: "a", name: "Phở Thìn", rank: 1)])
        let model = AnswerComposer.compose(UnifiedAnswer.input(facts))
        let kinds = model.visibleNodes.map { node -> String in
            switch node.content {
            case .prose: return "prose"
            case .presentation(let block): return block.typeName
            case .attachment(let ref): return ref.kind.rawValue
            case .neutral: return "neutral"
            }
        }
        XCTAssertEqual(kinds, ["prose", "profiles", "places"], "the old rule would have dropped the subject cards")
    }

    // MARK: blocks the app does not know (step 5)

    private func carriedFrame(_ blocks: String) throws -> PresentationFrame {
        let json = #"{"kind":"tappy.presentation.v1","v":1,"presentation":{"v":1,"blocks":\#(blocks)},"links":{}}"#
        let item = try XCTUnwrap(try JSONSerialization.jsonObject(with: Data(json.utf8)) as? [String: Any])
        return try XCTUnwrap(PresentationFrames.decode(item).carried)
    }

    private func neutralCards(_ model: AnswerModel) -> [NeutralCard] {
        model.visibleNodes.compactMap { if case .neutral(let card) = $0.content { return card } else { return nil } }
    }

    func testAnUnknownBlockWithWordsBecomesOneNeutralCard() throws {
        let frame = try carriedFrame(#"[{"id":"p","type":"profiles","items":[{"name":"Hà Nội","points":[{"text":"Thủ đô"}]}]},{"id":"u1","type":"metrics","title":"Giá vàng","items":[{"label":"SJC","value":"80 triệu/lượng"}]}]"#)
        let model = AnswerComposer.compose(UnifiedAnswer.input(UnifiedAnswerFacts(text: "Mở đầu.", presentation: frame)))
        let cards = neutralCards(model)
        XCTAssertEqual(cards.count, 1)
        XCTAssertEqual(cards.first?.title, "Giá vàng")
        XCTAssertTrue(cards.first?.lines.contains("80 triệu/lượng") == true)
    }

    func testAnUnknownBlockWithOnlyAnAddressMakesNoCardAndSaysSo() throws {
        let frame = try carriedFrame(#"[{"id":"u2","type":"mystery","url":"https://example.com/x"}]"#)
        let model = AnswerComposer.compose(UnifiedAnswer.input(UnifiedAnswerFacts(text: "Một câu trả lời.", presentation: frame)))
        XCTAssertTrue(neutralCards(model).isEmpty, "no empty card")
        XCTAssertTrue(model.diagnostics.contains { $0.code == "unknownBlockNoSafeText" })
        XCTAssertEqual(model.proseRangeIds, model.ranges.map(\.id), "the text is whole")
    }

    func testAReplyWhoseEveryBlockIsUnknownStillGetsItsCard() throws {
        let frame = try carriedFrame(#"[{"id":"u1","type":"metrics","title":"Giá vàng","items":[{"label":"SJC","value":"80 triệu/lượng"}]}]"#)
        XCTAssertFalse(frame.hasBlocks)
        let facts = UnifiedAnswerFacts(text: "Giá vàng ổn định.", presentation: frame)
        XCTAssertTrue(UnifiedAnswer.isEligible(facts))
        XCTAssertEqual(neutralCards(AnswerComposer.compose(UnifiedAnswer.input(facts))).count, 1)
    }

    func testABookingWithoutItsLinkAndAWrongVersionNeverBecomeCards() throws {
        let booking = try carriedFrame(#"[{"id":"p","type":"profiles","items":[{"name":"A","points":[{"text":"x"}]}]},{"id":"b","type":"booking","kind":"hotel","title":"Đặt phòng","ref":"r1"}]"#)
        XCTAssertTrue(neutralCards(AnswerComposer.compose(UnifiedAnswer.input(UnifiedAnswerFacts(text: "Gợi ý.", presentation: booking)))).isEmpty)
        let json = #"{"kind":"tappy.presentation.v1","v":2,"presentation":{"v":1,"blocks":[{"id":"u","type":"metrics","title":"Giá"}]}}"#
        let item = try XCTUnwrap(try JSONSerialization.jsonObject(with: Data(json.utf8)) as? [String: Any])
        // a wrong version keeps NOTHING with the message (its drop can never become a card), so there is no frame to carry
        let decoded = PresentationFrames.decode(item)
        XCTAssertEqual(decoded.drops.map(\.reason), [.unsupportedVersion(2)], "still reported to the diagnostics")
        XCTAssertNil(decoded.carried)
        XCTAssertTrue(neutralCards(AnswerComposer.compose(UnifiedAnswer.input(UnifiedAnswerFacts(text: "Gợi ý.", presentation: decoded.carried)))).isEmpty)
    }

    func testAnUnknownBlockOfOneMessageNeverAppearsInAnother() throws {
        let first = try carriedFrame(#"[{"id":"u1","type":"metrics","title":"Giá vàng"}]"#)
        let second = try carriedFrame(#"[{"id":"u1","type":"timeline","title":"Lịch sử"}]"#)
        func titles(_ frame: PresentationFrame?) -> [String?] {
            neutralCards(AnswerComposer.compose(UnifiedAnswer.input(UnifiedAnswerFacts(text: "Một câu trả lời.", presentation: frame)))).map(\.title)
        }
        XCTAssertEqual(titles(first), ["Giá vàng"])
        XCTAssertEqual(titles(second), ["Lịch sử"], "the same block id in another message is that message's own block")
        XCTAssertEqual(titles(nil), [], "a message with no frame has none, whatever was composed before")
        XCTAssertEqual(titles(first), ["Giá vàng"], "composing the others changed nothing")
    }

    func testTheTextAndThePlaceCardsAreUnchangedByTheDrops() throws {
        let frame = try carriedFrame(#"[{"id":"u1","type":"metrics","title":"Giá vàng"}]"#)
        let text = "Mở đầu.\n\n## Mục một\nNội dung một.\n\n## Mục hai\nNội dung hai."
        let places = [PlaceCardView(id: "a", name: "Phở Thìn", rank: 1)]
        let with = AnswerComposer.compose(UnifiedAnswer.input(UnifiedAnswerFacts(text: text, presentation: frame, places: places)))
        let without = AnswerComposer.compose(UnifiedAnswer.input(UnifiedAnswerFacts(text: text, places: places)))
        XCTAssertEqual(with.ranges.map(\.text), without.ranges.map(\.text))
        XCTAssertEqual(with.visibleNodes.count, without.visibleNodes.count + 1, "exactly the one neutral card more")
    }

    // MARK: heading numbers are decided on the whole text

    private func headingTexts(_ model: AnswerModel) -> [String] {
        let blocks = model.displayBlocks
        return model.ranges.compactMap { range -> String? in
            if case .heading(_, let text)? = blocks[range.id] { return text }
            return nil
        }
    }

    func testHeadingsAreNumberedOnTheWholeTextNotPerRun() throws {
        let text = "Mở đầu.\n\n## Elon Musk\nA.\n\n## Tesla\nB.\n\n## SpaceX\nC."
        let cards = try frame(#"[{"id":"p","type":"profiles","items":[{"name":"Elon Musk","points":[{"text":"x"}]},{"name":"Tesla","points":[{"text":"y"}]}]}]"#)
        let model = AnswerComposer.compose(UnifiedAnswer.input(UnifiedAnswerFacts(text: text, presentation: cards)))
        XCTAssertGreaterThan(model.nodes.filter { if case .prose = $0.content { return true } else { return false } }.count, 1, "the text is cut into runs")
        XCTAssertEqual(headingTexts(model), ["1. Elon Musk", "2. Tesla", "3. SpaceX"], "one count over the whole answer")
    }

    func testOneHeadingStaysUnnumberedAndTheModelsOwnNumberIsKept() {
        let one = AnswerComposer.compose(UnifiedAnswer.input(UnifiedAnswerFacts(text: "## Chỉ một\nA.")))
        XCTAssertEqual(headingTexts(one), ["Chỉ một"])
        let own = AnswerComposer.compose(UnifiedAnswer.input(UnifiedAnswerFacts(text: "## 1) Một\nA.\n\n## Hai\nB.")))
        XCTAssertEqual(headingTexts(own), ["1) Một", "2. Hai"])
    }

    func testNumberingChangesWhatIsDrawnNeverTheRanges() {
        let text = "## Một\nA.\n\n## Hai\nB."
        let model = AnswerComposer.compose(UnifiedAnswer.input(UnifiedAnswerFacts(text: text)))
        XCTAssertEqual(model.ranges.filter { $0.kind == .heading }.map(\.text), ["Một", "Hai"], "the original words")
        XCTAssertTrue(CoverageChecker.evaluate(ranges: model.ranges, visibleText: text).passed)
    }

    func testTheWholeTextIsInTheModelOfAnEligibleReply() {
        let text = "Mở đầu.\n\n## Mục một\nNội dung một.\n\n## Mục hai\nNội dung hai."
        let model = AnswerComposer.compose(UnifiedAnswer.input(UnifiedAnswerFacts(text: text, hasSources: true, showsProNote: true)))
        XCTAssertEqual(model.proseRangeIds, model.ranges.map(\.id))
        XCTAssertTrue(model.ledger.missing(from: model.ranges).isEmpty)
        XCTAssertEqual(model.visibleNodes.last.map { node -> String in
            if case .attachment(let ref) = node.content { return ref.kind.rawValue } else { return "?" }
        }, "proNote", "the Pro note is the last thing")
    }
}
