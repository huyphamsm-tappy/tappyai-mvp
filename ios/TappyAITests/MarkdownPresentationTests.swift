import XCTest
@testable import TappyAI

/// Layout step 2 (owner spec 26/11, §B): the presentation of an answer's blocks is decided from the text's own structure. These pin each rule on
/// a text written the way the model writes it, with no reference to any subject.
final class MarkdownPresentationTests: XCTestCase {

    private func items(_ markdown: String) -> [PresentedBlock] {
        MarkdownPresentation.items(MarkdownBlocks.parse(markdown))
    }

    // MARK: Foldable sections (mockup «Tuổi trẻ và học tập ▾»)

    func testThreeLevelTwoHeadingsMakeSectionsAndTheTextBeforeThemIsTheLead() {
        let result = items("Mở đầu.\n\n## Một\nA\n\n## Hai\nB\n\n## Ba\nC")
        let split = MarkdownPresentation.sections(result)
        XCTAssertEqual(split?.lead, [.block(.paragraph("Mở đầu."))])
        XCTAssertEqual(split?.sections.count, 3)
        XCTAssertEqual(split?.sections[1].body, [.block(.paragraph("B"))])
    }

    func testFewerThanThreeHeadingsAreNotSections() {
        XCTAssertNil(MarkdownPresentation.sections(items("## Một\nA\n\n## Hai\nB")))
        XCTAssertNil(MarkdownPresentation.sections(items("Chỉ có chữ.\n\n- a\n- b")))
    }

    func testSectionsKeepEverythingOnceAndInOrder() {
        let result = items("## Một\nA\n- x\n\n## Hai\nB\n\n## Ba\nC")
        guard let split = MarkdownPresentation.sections(result) else { return XCTFail("sections") }
        let count = split.lead.count + split.sections.reduce(0) { $0 + 1 + $1.body.count }
        XCTAssertEqual(count, result.count, "nothing is lost or repeated when the answer is cut into sections")
    }

    // MARK: Timeline (mockup «Dòng thời gian nổi bật»)

    func testThreeBulletsThatOpenWithAYearAreATimeline() {
        let result = items("- **1995:** Đồng sáng lập Zip2.\n- **1999–2002:** Lập X.com.\n- **2022** — Mua Twitter.")
        XCTAssertEqual(result, [.timeline(entries: [
            TimelineEntry(label: "1995", text: "Đồng sáng lập Zip2."),
            TimelineEntry(label: "1999–2002", text: "Lập X.com."),
            TimelineEntry(label: "2022", text: "Mua Twitter."),
        ])])
    }

    func testTwoYearBulletsAreStillABulletList() {
        let result = items("- 1995: A\n- 2002: B")
        XCTAssertEqual(result.count, 2)
        if case .timeline = result[0] { XCTFail("two points are not a timeline") }
    }

    func testABulletListThatDoesNotOpenWithYearsStaysBullets() {
        let result = items("- Giá 2024 tăng\n- Có 1995 người\n- Mở cửa 8h")
        XCTAssertEqual(result.count, 3)
        for item in result { if case .timeline = item { XCTFail("not a timeline") } }
    }

    func testAYearBulletRunKeepsTheTextAroundItAndStopsAtTheFirstOtherBullet() {
        let result = items("Mốc chính:\n\n- 1995: A\n- 2000: B\n- 2005: C\n- Ghi chú khác\n\nHết.")
        XCTAssertEqual(result.count, 4)
        if case .timeline(let e) = result[1] { XCTAssertEqual(e.map(\.label), ["1995", "2000", "2005"]) } else { XCTFail("timeline second") }
        XCTAssertEqual(result[2], .block(.bullet(depth: 0, text: "Ghi chú khác")))
    }

    // MARK: Data box

    func testAShortLineEndingWithAColonAboveATableIsItsTitleAndTheShortLineBelowIsItsCaption() {
        let result = items("Doanh số theo năm:\n| Năm | Doanh số |\n|---|---|\n| 2024 | 10 |\nNguồn: thống kê nội bộ")
        XCTAssertEqual(result, [.dataBox(title: "Doanh số theo năm", rows: [["Năm", "Doanh số"], ["2024", "10"]],
                                         caption: "Nguồn: thống kê nội bộ")])
    }

    func testAParagraphWithoutAColonIsNotATitle() {
        let result = items("Đây là một đoạn văn.\n| A | B |\n|---|---|\n| 1 | 2 |")
        XCTAssertEqual(result, [.block(.paragraph("Đây là một đoạn văn.")), .dataBox(title: nil, rows: [["A", "B"], ["1", "2"]], caption: nil)])
    }

    func testATitleOnlyTakesItsOwnLineWhenTheParagraphHasMoreLines() {
        let result = items("Câu mở đầu.\nBảng số liệu:\n| A | B |\n|---|---|\n| 1 | 2 |")
        XCTAssertEqual(result, [.block(.paragraph("Câu mở đầu.")), .dataBox(title: "Bảng số liệu", rows: [["A", "B"], ["1", "2"]], caption: nil)])
    }

    func testALongLineIsNeverATitle() {
        let long = String(repeating: "x", count: 95) + ":"
        XCTAssertNil(MarkdownPresentation.titleLine(long))
    }

    func testAMultiLineCaptionIsNotACaption() {
        XCTAssertNil(MarkdownPresentation.captionLine("một dòng\nhai dòng"))
        XCTAssertNil(MarkdownPresentation.captionLine(String(repeating: "y", count: 161)))
        XCTAssertEqual(MarkdownPresentation.captionLine("Chú thích ngắn"), "Chú thích ngắn")
    }

    // MARK: Numbered headings

    func testTwoUnnumberedLevelTwoHeadingsAreNumbered() {
        let result = items("## Thị trường\nNội dung.\n## Giá cả\nNội dung khác.")
        XCTAssertEqual(result.compactMap { if case .block(.heading(2, let t)) = $0 { return t } else { return nil } },
                       ["1. Thị trường", "2. Giá cả"])
    }

    func testASingleHeadingIsNotNumbered() {
        let result = items("## Kết luận\nNội dung.")
        XCTAssertEqual(result.first, .block(.heading(level: 2, text: "Kết luận")))
    }

    func testAHeadingTheModelNumberedKeepsItsNumber() {
        let result = items("## 2. Thị trường\nNội dung.\n## Giá cả\nNội dung khác.")
        XCTAssertEqual(result.compactMap { if case .block(.heading(2, let t)) = $0 { return t } else { return nil } },
                       ["2. Thị trường", "2. Giá cả"])
    }

    // MARK: Quote and order stay as they are

    func testAQuoteStaysAQuoteBlock() {
        XCTAssertEqual(items("> Lưu ý: số liệu chưa xác minh."), [.block(.quote("Lưu ý: số liệu chưa xác minh."))])
    }

    func testTheAnswerDocumentEntryGivesTheSameItemsAsTheParserAndThePresentation() {
        let markdown = "Doanh số:\n| Năm | Số |\n|---|---|\n| 2024 | 10 |\nNguồn: nội bộ\n## Một\nĐoạn.\n## Hai\nĐoạn."
        XCTAssertEqual(AnswerDocument.items(markdown), MarkdownPresentation.items(MarkdownBlocks.parse(markdown)))
    }

    // MARK: Glued heading repair (AnswerDocument)

    func testAHeadingStuckToTheEndOfASentenceIsBrokenOntoItsOwnLine() {
        XCTAssertEqual(AnswerDocument.repaired("Đoạn đầu nhé.## Tiêu đề\nNội dung."), "Đoạn đầu nhé.\n## Tiêu đề\nNội dung.")
        XCTAssertEqual(AnswerDocument.items("Đoạn đầu nhé.## Tiêu đề\nNội dung."),
                       [.block(.paragraph("Đoạn đầu nhé.")), .block(.heading(level: 2, text: "Tiêu đề")), .block(.paragraph("Nội dung."))])
    }

    func testAHashInsideAWordIsNotAHeading() {
        XCTAssertEqual(AnswerDocument.repaired("Ngôn ngữ C# rất phổ biến."), "Ngôn ngữ C# rất phổ biến.")
        XCTAssertEqual(AnswerDocument.repaired("Xem #hashtag nhé."), "Xem #hashtag nhé.")
    }

    func testACodeBlockIsNeverChanged() {
        let code = "```\nvalue.## not a heading\n```"
        XCTAssertEqual(AnswerDocument.repaired(code), code)
    }

    func testAHeadingAtTheStartOfALineIsLeftAlone() {
        XCTAssertEqual(AnswerDocument.repaired("## Đã đúng\nNội dung."), "## Đã đúng\nNội dung.")
    }

    func testTheOrderOfBlocksIsKept() {
        let result = items("# Tiêu đề\nĐoạn đầu.\n- một\n- hai")
        XCTAssertEqual(result, [.block(.heading(level: 1, text: "Tiêu đề")), .block(.paragraph("Đoạn đầu.")),
                                .block(.bullet(depth: 0, text: "một")), .block(.bullet(depth: 0, text: "hai"))])
    }
}
