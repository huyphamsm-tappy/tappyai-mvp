import XCTest
import PDFKit
@testable import TappyAI

/// The designed PDF (owner UAT 02/12/2026: the phone's PDF was plain text, the web's is a designed page). `reportDesign` reads the parts of the
/// page from the report's own text by fixed rules (the web's `reportDesign.ts`); the writer draws them. Nothing here is keyed to a topic.
final class ReportPdfDesignTests: XCTestCase {

    private let report = """
    # Food delivery ở Sài Gòn 2025: GrabFood dẫn đầu

    *Phạm vi: TP. Hồ Chí Minh và toàn Việt Nam, năm 2025; tổng hợp đến ngày 02/12/2026.*

    ## Tóm tắt

    Năm 2025, GrabFood dẫn đầu thị trường food delivery tại TP.HCM với khoảng 50% thị phần. Toàn quốc, GMV ba nền tảng đạt khoảng 2,1 tỷ USD, tăng 19% so với năm trước. Lâm Đồng đón khoảng 20,7 triệu lượt khách năm 2025.

    - GrabFood: khoảng 50% thị phần tại TP.HCM.
    - Gojek và Baemin đã rời thị trường.

    Đánh giá công bằng nhất lúc này: thị trường tập trung hơn và hai nền tảng chi phối.

    ## Thị phần

    | Nền tảng | Thị phần (%) |
    |---|---|
    | GrabFood | 50 |
    | ShopeeFood | 38 |
    | Xanh SM Ngon | 7 |
    | beFood | 5 |

    ## Hạn chế dữ liệu

    - Số liệu riêng cho Sài Gòn còn ít.
    - Các nguồn chưa thống nhất.
    - Mục thứ ba không được lấy.

    ## Nguồn

    1. Báo A — https://a.example.com/x
    2. Báo B — https://b.example.com/y
    """

    private func design() throws -> ReportDesign {
        try XCTUnwrap(reportDesign(pdfBlocks(report)))
    }

    func testTheTitleScopeSectionsAndSourcesAreReadFromTheText() throws {
        let d = try design()
        XCTAssertEqual(d.title, "Food delivery ở Sài Gòn 2025: GrabFood dẫn đầu")
        XCTAssertTrue(d.scope.hasPrefix("TP. Hồ Chí Minh"), "the «Phạm vi:» word is dropped")
        XCTAssertEqual(d.sections.map(\.title), ["Tóm tắt", "Thị phần", "Hạn chế dữ liệu"])
        XCTAssertEqual(d.sections.map(\.index), [1, 2, 3])
        XCTAssertEqual(d.summaryAt, 0)
        XCTAssertEqual(d.sources.count, 1, "the sources list is kept apart, not a numbered section")
    }

    func testKeyFiguresAreCopiedVerbatimFromTheSummaryAndAtMostThree() throws {
        let k = try design().kpis
        XCTAssertGreaterThanOrEqual(k.count, 2)
        XCTAssertLessThanOrEqual(k.count, 3)
        let values = k.map(\.value)
        XCTAssertTrue(values.contains("2,1"), "a quantity with a scale word: \(values)")
        XCTAssertTrue(values.contains("20,7"), "\(values)")
        XCTAssertEqual(k.first(where: { $0.value == "2,1" })?.unit, "TỶ USD")
    }

    func testABarCardNeedsAShareColumnOverThreeToEightRows() throws {
        let bars = try XCTUnwrap(try design().bars)
        XCTAssertEqual(bars.rows.map(\.label), ["GrabFood", "ShopeeFood", "Xanh SM Ngon", "beFood"])
        XCTAssertEqual(bars.rows.map(\.value), [50, 38, 7, 5])
        XCTAssertEqual(bars.unit, "%")
        // a table with no share column is only a table
        let plain = pdfBlocks("# T\n\n## A\n\n| Hãng | Xe |\n|---|---|\n| X | 1 |\n| Y | 2 |\n| Z | 3 |\n")
        XCTAssertNil(reportDesign(plain)?.bars)
    }

    func testTheHighlightIsTheClosingSentenceAndTheCaveatsAreTheFirstTwoItems() throws {
        let d = try design()
        XCTAssertTrue(d.highlight.hasPrefix("Đánh giá công bằng nhất"), d.highlight)
        XCTAssertEqual(d.caveats, ["Số liệu riêng cho Sài Gòn còn ít.", "Các nguồn chưa thống nhất."])
    }

    func testAReportWithFewFiguresHasNoKeyFigureBand() throws {
        let d = try XCTUnwrap(reportDesign(pdfBlocks("# T\n\n## Tóm tắt\n\nChỉ có một con số là 12% trong câu này thôi nhé.\n\n## B\n\nNội dung.\n")))
        XCTAssertTrue(d.kpis.isEmpty, "fewer than two figures: no band")
    }

    func testAReportWithNoSectionIsLeftToThePlainPage() {
        XCTAssertNil(reportDesign(pdfBlocks("# Chỉ có tiêu đề\n\nMột đoạn văn thôi.")))
    }

    func testTheDesignedFileIsAPdfWhosePagesAreTheCountingPassesAndNeverEmpty() throws {
        let blocks = pdfBlocks(report)
        let data = writeDesignedReportPdf(title: "Food delivery", blocks: blocks, lang: "vi", now: Date(timeIntervalSince1970: 1_796_000_000))
        XCTAssertEqual(String(data: data.prefix(4), encoding: .ascii), "%PDF")
        let doc = try XCTUnwrap(PDFDocument(data: data))
        XCTAssertGreaterThanOrEqual(doc.pageCount, 1)
        let text = doc.string ?? ""
        XCTAssertTrue(text.contains("TAPPYAI"), "the hero carries the mark")
        XCTAssertTrue(text.contains("GrabFood"), "the report's own text is in the file")
    }

    func testALongDesignedReportRunsOverPagesAndKeepsEveryFooter() throws {
        let long = (1...10).map { i in
            "## Phần \(i)\n\n" + String(repeating: "Đây là một câu khá dài để đoạn văn chạy qua nhiều dòng trên trang A4. ", count: 14)
        }.joined(separator: "\n\n")
        let blocks = pdfBlocks("# Dài\n\n" + long)
        let d = try XCTUnwrap(reportDesign(blocks))
        let counted = designedPdfPageCount(d, lang: "vi", updated: "02/12/2026")
        XCTAssertGreaterThan(counted, 1)
        let doc = try XCTUnwrap(PDFDocument(data: writeDesignedReportPdf(title: "Dài", blocks: blocks, lang: "vi")))
        XCTAssertEqual(doc.pageCount, counted)
    }

    func testAReportWithNoSectionStillMakesTheOldPlainFile() throws {
        let data = writeDesignedReportPdf(title: "Chỉ chữ", blocks: pdfBlocks("Một đoạn văn thôi."), lang: "vi")
        XCTAssertNotNil(PDFDocument(data: data))
    }
}
