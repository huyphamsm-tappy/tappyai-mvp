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

    func testTheSwitchIsOffByDefault() {
        XCTAssertFalse(UnifiedAnswerFlag.isOn(isolatedDefaults()))
    }

    func testTheSwitchTurnsOnOnlyWhenTheKeyIsTrue() {
        let defaults = isolatedDefaults()
        defaults.set(true, forKey: UnifiedAnswerFlag.defaultsKey)
        XCTAssertTrue(UnifiedAnswerFlag.isOn(defaults))
        defaults.set(false, forKey: UnifiedAnswerFlag.defaultsKey)
        XCTAssertFalse(UnifiedAnswerFlag.isOn(defaults))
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
