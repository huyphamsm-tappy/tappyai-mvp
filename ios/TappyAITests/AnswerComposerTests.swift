import XCTest
@testable import TappyAI

/// Unified Response Renderer, step 2: the pure composer. The text is cut into ranges that all end up in exactly one place; extras go under the text
/// only on an exact anchor; nothing is hidden except an exact repeat (with a diagnostic); a block the app does not know keeps its safe words;
/// replacement is OFF.
final class AnswerComposerTests: XCTestCase {

    // MARK: helpers

    private func frame(_ blocks: String, links: String = "{}") throws -> PresentationFrame {
        let json = #"{"kind":"tappy.presentation.v1","v":1,"presentation":{"v":1,"blocks":\#(blocks)},"links":\#(links)}"#
        let item = try XCTUnwrap(try JSONSerialization.jsonObject(with: Data(json.utf8)) as? [String: Any])
        return try XCTUnwrap(PresentationFrames.frame(item))
    }

    private func profile(_ id: String, _ items: String, title: String? = nil) -> String {
        let t = title.map { #","title":"\#($0)""# } ?? ""
        return #"{"id":"\#(id)","type":"profiles"\#(t),"items":\#(items)}"#
    }

    private func item(_ name: String, _ points: [String], subtitle: String? = nil) -> String {
        let pts = points.map { #"{"text":"\#($0)"}"# }.joined(separator: ",")
        let sub = subtitle.map { #","subtitle":"\#($0)""# } ?? ""
        return #"{"name":"\#(name)"\#(sub),"points":[\#(pts)]}"#
    }

    private func drops(_ blocks: String) throws -> [PresentationDrop] {
        let json = #"{"kind":"tappy.presentation.v1","v":1,"presentation":{"v":1,"blocks":\#(blocks)}}"#
        let object = try XCTUnwrap(try JSONSerialization.jsonObject(with: Data(json.utf8)) as? [String: Any])
        return PresentationFrames.decode(object).drops
    }

    /// One word per node: what kind of thing it is, in drawing order.
    private func labels(_ model: AnswerModel) -> [String] {
        model.visibleNodes.map { node in
            switch node.content {
            case .prose: return "prose"
            case .presentation(let block): return block.typeName
            case .attachment(let ref): return ref.kind.rawValue
            case .neutral: return "neutral"
            }
        }
    }

    private let twoSections = "Mở đầu về hai công ty.\n\n## Elon Musk\nElon Musk là doanh nhân.\n\n## Tesla\nTesla sản xuất xe điện."

    // MARK: ranges

    func testRangesCoverTheTextAndKeepStableIds() {
        let ranges = AnswerComposer.sourceRanges(of: twoSections)
        XCTAssertEqual(ranges.map(\.kind), [.paragraph, .heading, .paragraph, .heading, .paragraph])
        XCTAssertEqual(ranges, AnswerComposer.sourceRanges(of: twoSections), "the same text gives the same ranges")
        let changed = AnswerComposer.sourceRanges(of: twoSections.replacingOccurrences(of: "xe điện", with: "xe hơi"))
        XCTAssertEqual(ranges.map(\.id).enumerated().filter { changed[$0.offset].id != $0.element }.map(\.offset), [4], "only the changed range gets a new id")
    }

    func testATableAndACodeBlockHaveTheirWordsAsRangeText() {
        let ranges = AnswerComposer.sourceRanges(of: "| A | B |\n|---|---|\n| 1 | 2 |\n\n```\nlet x = 1\n```")
        XCTAssertEqual(ranges.map(\.kind), [.table, .code])
        XCTAssertEqual(ranges[0].text, "A | B\n1 | 2")
        XCTAssertEqual(ranges[1].text, "let x = 1")
    }

    // MARK: the text is whole

    func testPlainTextIsOneBaseRunAndEveryRangeIsRendered() {
        let model = AnswerComposer.compose(AnswerInput(text: twoSections))
        XCTAssertEqual(labels(model), ["prose"])
        XCTAssertEqual(model.proseRangeIds, model.ranges.map(\.id))
        XCTAssertTrue(model.ledger.missing(from: model.ranges).isEmpty)
        XCTAssertTrue(model.diagnostics.isEmpty)
        XCTAssertEqual(model.nodes[0].role, .base)
    }

    func testEmptyAndBlankInputDoNotBreakAnything() {
        XCTAssertTrue(AnswerComposer.compose(AnswerInput(text: "")).nodes.isEmpty)
        XCTAssertTrue(AnswerComposer.compose(AnswerInput(text: "  \n\n ")).nodes.isEmpty)
        let onlyExtras = AnswerComposer.compose(AnswerInput(text: "", attachments: [AttachmentRef(kind: .places, id: "p"), AttachmentRef(kind: .sources, id: "s")]))
        XCTAssertEqual(labels(onlyExtras), ["places", "sources"])
    }

    func testComposeIsDeterministic() throws {
        let input = AnswerInput(text: twoSections, frame: try frame("[\(profile("p", "[\(item("Tesla", ["Xe điện"]))]"))]"),
                                attachments: [AttachmentRef(kind: .sources, id: "s")])
        XCTAssertEqual(AnswerComposer.compose(input), AnswerComposer.compose(input))
    }

    // MARK: anchors

    func testASubjectNamedByAHeadingGoesUnderItsSection() throws {
        let f = try frame("[\(profile("p1", "[\(item("Elon Musk", ["Sinh năm 1971"]))]"))]")
        let model = AnswerComposer.compose(AnswerInput(text: twoSections, frame: f))
        XCTAssertEqual(labels(model), ["prose", "profiles", "prose"])
        guard case .prose(let before) = model.nodes[0].content, case .prose(let after) = model.nodes[2].content else { return XCTFail("prose runs") }
        XCTAssertEqual(before.count, 3, "the opening, the heading and its paragraph")
        XCTAssertEqual(after.count, 2, "the next section")
        XCTAssertEqual(model.nodes[1].anchor, .afterSection(model.ranges[1].id))
        XCTAssertEqual(model.proseRangeIds, model.ranges.map(\.id), "cutting the text lost and doubled nothing")
    }

    func testASubjectNoBlockNamesGoesToTheFixedSpotUnderTheText() throws {
        let f = try frame("[\(profile("p1", "[\(item("Không có trong bài", ["Một dòng"]))]"))]")
        let model = AnswerComposer.compose(AnswerInput(text: twoSections, frame: f))
        XCTAssertEqual(labels(model), ["prose", "profiles"])
        XCTAssertEqual(model.nodes[1].anchor, .fixed(.tail, order: 0))
    }

    func testABlockWithATitleOrAnUnanchoredItemIsNotSplit() throws {
        let titled = try frame("[\(profile("p1", "[\(item("Elon Musk", ["a"]))]", title: "Hai người"))]")
        XCTAssertEqual(labels(AnswerComposer.compose(AnswerInput(text: twoSections, frame: titled))), ["prose", "profiles"])
        let mixed = try frame("[\(profile("p2", "[\(item("Elon Musk", ["a"])),\(item("Ai đó", ["b"]))]"))]")
        let model = AnswerComposer.compose(AnswerInput(text: twoSections, frame: mixed))
        XCTAssertEqual(labels(model), ["prose", "profiles"], "one item without an anchor keeps the block whole")
        guard case .presentation(.profiles(_, _, let items)) = model.nodes[1].content else { return XCTFail("profiles") }
        XCTAssertEqual(items.count, 2)
    }

    func testTwoSubjectsEachUnderTheirOwnSection() throws {
        let f = try frame("[\(profile("p", "[\(item("Elon Musk", ["a"])),\(item("Tesla", ["b"]))]"))]")
        let model = AnswerComposer.compose(AnswerInput(text: twoSections, frame: f))
        XCTAssertEqual(labels(model), ["prose", "profiles", "prose", "profiles"])
        XCTAssertEqual(model.proseRangeIds, model.ranges.map(\.id))
    }

    func testAPictureGoesRightAfterTheHeadingItNames() {
        let refs = [AttachmentRef(kind: .pictures, id: "pic", anchorTitle: "Tesla"), AttachmentRef(kind: .pictures, id: "lost", anchorTitle: "Không có mục này")]
        let model = AnswerComposer.compose(AnswerInput(text: twoSections, attachments: refs))
        XCTAssertEqual(labels(model), ["prose", "pictures", "prose", "pictures"], "the unmatched one is under the text, never lost")
        XCTAssertEqual(model.nodes[1].anchor, .afterRange(model.ranges[3].id))
    }

    // MARK: fixed order

    func testTheFixedOrderOfEverythingWithoutAnAnchor() throws {
        let f = try frame("""
            [\(profile("p", "[\(item("Ai đó", ["a"]))]")),
            {"id":"g","type":"gallery","items":[{"caption":"A","query":"a"},{"caption":"B","query":"b"}]},
            {"id":"q","type":"ask","questions":[{"text":"Mấy người?","options":["2","4"]}]}]
            """)
        let attachments = [AttachmentRef(kind: .sources, id: "s"), AttachmentRef(kind: .proNote, id: "n"), AttachmentRef(kind: .partnerLinks, id: "l"),
                           AttachmentRef(kind: .places, id: "pl"), AttachmentRef(kind: .plan, id: "pn"), AttachmentRef(kind: .researchCard, id: "r"),
                           AttachmentRef(kind: .safety, id: "sf")]
        let model = AnswerComposer.compose(AnswerInput(text: "Mở đầu.\n\n## Mục\nNội dung.", frame: f, attachments: attachments))
        XCTAssertEqual(labels(model), ["researchCard", "prose", "safety", "gallery", "prose", "profiles", "plan", "places", "ask",
                                       "partnerLinks", "sources", "proNote"])
    }

    // MARK: only exact repeats are hidden

    func testSubjectCardsAndPlaceCardsBothShowWhenTheyDiffer() throws {
        let f = try frame("[\(profile("p", "[\(item("Hà Nội", ["Thủ đô của Việt Nam"]))]"))]")
        let places = [PlaceDigest(name: "Phở Thìn", text: "Phở Thìn 13 Lò Đúc Mở cửa 6h-22h")]
        let model = AnswerComposer.compose(AnswerInput(text: "Gợi ý.", frame: f, attachments: [AttachmentRef(kind: .places, id: "pl")], places: places))
        XCTAssertEqual(labels(model), ["prose", "profiles", "places"])
        XCTAssertTrue(model.diagnostics.isEmpty)
    }

    func testAProfileItemThatOnlyRepeatsAPlaceCardIsHiddenWithADiagnostic() throws {
        let f = try frame("[\(profile("p", "[\(item("Phở Thìn", ["Mở cửa 6h-22h"])),\(item("Bún chả Hương Liên", ["Có ghế ngoài trời"]))]"))]")
        let places = [PlaceDigest(name: "Phở Thìn", text: "Phở Thìn 13 Lò Đúc Mở cửa 6h-22h Giá 60k")]
        let model = AnswerComposer.compose(AnswerInput(text: "Gợi ý.", frame: f, places: places))
        guard case .presentation(.profiles(_, _, let items)) = model.nodes.last?.content else { return XCTFail("profiles") }
        XCTAssertEqual(items.map(\.name), ["Bún chả Hương Liên"], "only the exact repeat is gone; the other card stays")
        XCTAssertEqual(model.diagnostics, [AnswerDiagnostic(code: "hiddenByRule", nodeId: "p", detail: "profileItemRepeatsPlace")])
    }

    func testAProfileItemThatAddsSomethingToAPlaceCardStays() throws {
        let f = try frame("[\(profile("p", "[\(item("Phở Thìn", ["Mở cửa 6h-22h", "Có chỗ đậu xe"]))]"))]")
        let places = [PlaceDigest(name: "Phở Thìn", text: "Phở Thìn 13 Lò Đúc Mở cửa 6h-22h")]
        let model = AnswerComposer.compose(AnswerInput(text: "Gợi ý.", frame: f, places: places))
        XCTAssertEqual(labels(model), ["prose", "profiles"])
    }

    func testAComparisonThatOnlyRepeatsATableOfTheTextIsHidden() throws {
        let text = "| Tiêu chí | A | B |\n|---|---|---|\n| Giá | 1 | 2 |"
        let same = try frame(#"[{"id":"c","type":"compare","columns":["A","B"],"rows":[{"label":"Giá","cells":["1","2"]}]}]"#)
        let hidden = AnswerComposer.compose(AnswerInput(text: text, frame: same))
        XCTAssertEqual(labels(hidden), ["prose"])
        XCTAssertEqual(hidden.nodes.last?.dedupe, .hidden(rule: "compareRepeatsTable"))
        XCTAssertEqual(hidden.diagnostics.map(\.detail), ["compareRepeatsTable"])
        let more = try frame(#"[{"id":"c","type":"compare","columns":["A","B"],"rows":[{"label":"Giá","cells":["1","3"]}]}]"#)
        XCTAssertEqual(labels(AnswerComposer.compose(AnswerInput(text: text, frame: more))), ["prose", "compare"], "a cell the table lacks keeps it")
    }

    func testASubjectCardOfTheServerStepsAsideOnlyWhenTheProfilesHaveEveryName() throws {
        let f = try frame("[\(profile("p", "[\(item("Elon Musk", ["a"]))]"))]")
        let both = AttachmentRef(kind: .media, id: "m", entityNames: ["Elon Musk"])
        let extra = AttachmentRef(kind: .media, id: "m2", entityNames: ["Elon Musk", "Tesla"])
        let model = AnswerComposer.compose(AnswerInput(text: "x", frame: f, attachments: [both, extra]))
        XCTAssertEqual(model.nodes.filter(\.isHidden).count, 1)
        XCTAssertEqual(model.diagnostics.map(\.detail), ["subjectCardRepeatsProfiles"])
    }

    // MARK: blocks the app does not know

    func testAnUnknownBlockShowsItsSafeWordsAndNothingTechnical() throws {
        let unknown = #"{"id":"f1","type":"metrics","title":"Giá vàng","items":[{"label":"SJC","value":"80 triệu/lượng"}],"ref":"r9","url":"https://x.com"}"#
        let model = AnswerComposer.compose(AnswerInput(text: "Giá hôm nay.", drops: try drops("[\(unknown)]")))
        XCTAssertEqual(labels(model), ["prose", "neutral"])
        guard case .neutral(let card) = model.nodes[1].content else { return XCTFail("neutral card") }
        XCTAssertEqual(card.title, "Giá vàng")
        XCTAssertEqual(card.lines, ["SJC", "80 triệu/lượng"])
        XCTAssertEqual(model.diagnostics, [AnswerDiagnostic(code: "unknownBlockKept", nodeId: nil, detail: "other:unknownType")])
    }

    func testAnUnknownBlockWithNoSafeWordsMakesNoCardAndSaysSo() throws {
        let bare = #"{"id":"u","type":"x","url":"https://a.com","ref":"r"}"#
        let model = AnswerComposer.compose(AnswerInput(text: "Câu trả lời.", drops: try drops("[\(bare)]")))
        XCTAssertEqual(labels(model), ["prose"], "the original answer stays, no empty card")
        XCTAssertEqual(model.diagnostics.map(\.code), ["unknownBlockNoSafeText"])
    }

    func testABookingWithoutItsLinkIsNeverTurnedIntoACard() throws {
        let booking = #"{"id":"b","type":"booking","kind":"hotel","title":"Đặt phòng","ref":"r1"}"#
        let model = AnswerComposer.compose(AnswerInput(text: "Gợi ý.", drops: try drops("[\(booking)]")))
        XCTAssertEqual(labels(model), ["prose"])
        XCTAssertTrue(model.diagnostics.isEmpty)
    }

    func testNeutralFieldsKeepOnlySafeWords() {
        func card(_ json: String) -> NeutralCard? { NeutralCardFields.extract(raw: json) }
        let address = card(#"{"id":"a","type":"x","title":"Xem https://evil.com ngay","note":"ok"}"#)
        XCTAssertNil(address?.title, "a title with an address is not shown")
        XCTAssertEqual(address?.lines, ["ok"])
        XCTAssertEqual(card(#"{"id":"m","type":"x","note":"[TAPPY_PLAN] hack","text":"fine"}"#)?.lines, ["fine"], "a protocol marker never shows")
        XCTAssertNil(card(#"{"title":"cut off"#), "a truncated payload is not read")
        XCTAssertNil(card("not json"))
        let many = (1...20).map { String(format: #"{"text":"v%02d"}"#, $0) }.joined(separator: ",")
        XCTAssertEqual(card(#"{"items":["# + many + "]}")?.lines.count, NeutralCardFields.maxLines)
    }

    func testNeutralFieldsAreAnAllowlistNotADenylist() {
        func card(_ json: String) -> NeutralCard? { NeutralCardFields.extract(raw: json) }
        // a field name we did not list is never read, whatever it holds; so are nested ones under an unlisted container
        let unlisted = card(#"{"id":"a","type":"x","title":"Giá vàng","providerName":"Agoda","token":"abc123","email":"a@b.vn","hotel":{"text":"Khách sạn A"},"refCode":"R-9"}"#)
        XCTAssertEqual(unlisted?.title, "Giá vàng")
        XCTAssertEqual(unlisted?.lines, [], "only the title is listed; nothing else may show")
        XCTAssertNil(card(#"{"id":"a","type":"x","providerName":"Agoda","token":"abc123","booking":{"title":"Đặt phòng","ref":"r1"}}"#),
                     "a block with only unlisted fields makes no card at all")
        // listed fields inside listed containers do show
        XCTAssertEqual(card(#"{"rows":[{"label":"SJC","cells":["80","81"]}]}"#)?.lines, ["80", "81", "SJC"], "fields are read in name order")
    }

    // MARK: report and replacement

    func testAFinishedReportIsRelocatedWithAProofAndKeepsEveryRange() {
        let text = "# Báo cáo\nĐoạn một có 25°C.\n\n## Mục\nĐoạn hai."
        let model = AnswerComposer.compose(AnswerInput(text: text, attachments: [AttachmentRef(kind: .reportSummary, id: "rep")], reportRelocated: true))
        XCTAssertEqual(labels(model), ["reportSummary"])
        guard case .relocated(let of, let page, let proof) = model.nodes[0].role else { return XCTFail("relocated") }
        XCTAssertEqual(of, model.ranges.map(\.id))
        XCTAssertEqual(page, "report")
        XCTAssertTrue(proof.passed)
        XCTAssertTrue(model.ledger.missing(from: model.ranges).isEmpty)
        XCTAssertTrue(model.proseRangeIds.isEmpty)
    }

    func testAReportSummaryWithoutRelocationLeavesTheTextAlone() {
        let model = AnswerComposer.compose(AnswerInput(text: "Một đoạn.", attachments: [AttachmentRef(kind: .reportSummary, id: "rep")]))
        XCTAssertEqual(labels(model), ["reportSummary", "prose"])
    }

    func testReplacementIsOffForEveryFixture() throws {
        let f = try frame("[\(profile("p", "[\(item("Elon Musk", ["a"]))]"))]")
        let inputs = [AnswerInput(text: twoSections), AnswerInput(text: twoSections, frame: f),
                      AnswerInput(text: twoSections, attachments: [AttachmentRef(kind: .pictures, id: "x", anchorTitle: "Tesla")]),
                      AnswerInput(text: twoSections, reportRelocated: true)]
        for input in inputs {
            for node in AnswerComposer.compose(input).nodes {
                if case .replacement = node.role { XCTFail("the composer must never create a replacement") }
            }
        }
    }

    func testEveryFixtureKeepsEveryRangeExactlyOnce() throws {
        let f = try frame("[\(profile("p", "[\(item("Elon Musk", ["a"])),\(item("Tesla", ["b"]))]"))]")
        let inputs = [AnswerInput(text: twoSections), AnswerInput(text: twoSections, frame: f),
                      AnswerInput(text: twoSections, attachments: [AttachmentRef(kind: .pictures, id: "x", anchorTitle: "Elon Musk"),
                                                                    AttachmentRef(kind: .chart, id: "c", anchorTitle: "Tesla")]),
                      AnswerInput(text: "- **Hội An** - phố cổ\n- **Huế** - cố đô\n\nKết.", frame: try frame("[\(profile("q", "[\(item("Huế", ["x"]))]"))]"))]
        for input in inputs {
            let model = AnswerComposer.compose(input)
            XCTAssertTrue(model.ledger.missing(from: model.ranges).isEmpty)
            XCTAssertEqual(model.proseRangeIds, model.ranges.map(\.id), "each range is drawn once, in order")
        }
    }

    func testASubjectNamedByABoldListLeadGoesAfterTheWholeList() throws {
        let text = "- **Hội An** - phố cổ\n- **Huế** - cố đô\n\nKết luận."
        let f = try frame("[\(profile("q", "[\(item("Huế", ["Cố đô"]))]"))]")
        let model = AnswerComposer.compose(AnswerInput(text: text, frame: f))
        XCTAssertEqual(labels(model), ["prose", "profiles", "prose"])
        guard case .prose(let first) = model.nodes[0].content else { return XCTFail("prose") }
        XCTAssertEqual(first.count, 2, "both list items stay together")
    }
}
