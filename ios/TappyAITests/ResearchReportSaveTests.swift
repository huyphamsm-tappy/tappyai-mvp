import XCTest
import UniformTypeIdentifiers
@testable import TappyAI

/// Keeping the finished report as a Markdown file (web `reportExport.ts`, Android `ResearchCard.kt` `saveReport`): what goes in the file, what
/// it is called, the document the system's save dialog writes, and what the person is told afterwards. Nothing is sent anywhere.
final class ResearchReportSaveTests: XCTestCase {

    private func source(_ relative: String) throws -> String {
        let root = URL(fileURLWithPath: #filePath).deletingLastPathComponent().deletingLastPathComponent()
        return try String(contentsOf: root.appendingPathComponent(relative), encoding: .utf8)
    }

    private func catalog() throws -> [String: Any] {
        let root = URL(fileURLWithPath: #filePath).deletingLastPathComponent().deletingLastPathComponent()
        let data = try Data(contentsOf: root.appendingPathComponent("TappyAI/Resources/Localizable.xcstrings"))
        let json = try XCTUnwrap(JSONSerialization.jsonObject(with: data) as? [String: Any])
        return try XCTUnwrap(json["strings"] as? [String: Any])
    }

    private func value(_ key: String, _ lang: String, in strings: [String: Any]) -> String? {
        let entry = strings[key] as? [String: Any]
        let loc = (entry?["localizations"] as? [String: Any])?[lang] as? [String: Any]
        return (loc?["stringUnit"] as? [String: Any])?["value"] as? String
    }

    private let report = "# Xe điện\n\n## Doanh số\n\nBán 10 xe [1].\n\n## Nguồn\n\n1. VnExpress — vnexpress.net"
    private let links = [ResearchLink(id: 1, title: "VnExpress", url: "https://vnexpress.net/a")]
    private let charts = [ResearchChart(section: "Doanh số", title: "Theo năm", unit: "xe", kind: .bar,
                                        points: [ChartPoint(label: "2024", value: 10, source: 1), ChartPoint(label: "2025", value: 20, source: 1)])]

    // MARK: - The file

    func testTheFileIsTheReportWithItsChartTablesAndLinkedSources() {
        let md = ResearchReportFile.markdown(report: report, charts: charts, links: links, lang: "vi")
        XCTAssertEqual(md, reportMarkdown(withChartTables(report, charts, "vi"), links))
        XCTAssertTrue(md.contains("## Doanh số\n\n| Mục | Giá trị |"), md)
        XCTAssertTrue(md.contains("1. [VnExpress](https://vnexpress.net/a)"), md)
    }

    func testTheNameComesFromTheCardsTitleAndFallsBackToReport() {
        XCTAssertEqual(ResearchReportFile.fileName(title: "Xe điện: thị trường 2025", format: .markdown), "Xe điện thị trường 2025.md")
        XCTAssertEqual(ResearchReportFile.fileName(title: "  ", format: .markdown), "report.md")
    }

    func testTheMarkdownFormatIsCalledMarkdown() {
        XCTAssertEqual(ResearchExportFormat.markdown.label, "Markdown")
        XCTAssertEqual(ResearchExportFormat.markdown.fileExtension, "md")
    }

    func testThereAreFourFormatsMarkdownPdfWordAndHtmlEachWithItsNameExtensionAndType() {
        XCTAssertEqual(ResearchExportFormat.allCases, [.markdown, .pdf, .word, .html])
        XCTAssertEqual(ResearchExportFormat.html.label, "HTML")
        XCTAssertEqual(ResearchExportFormat.html.fileExtension, "html")
        XCTAssertEqual(ResearchExportFormat.html.contentType, .html)
        XCTAssertEqual(ResearchExportFormat.pdf.label, "PDF")
        XCTAssertEqual(ResearchExportFormat.pdf.fileExtension, "pdf")
        XCTAssertEqual(ResearchExportFormat.pdf.contentType, .pdf)
        XCTAssertEqual(ResearchExportFormat.word.label, "Word")
        XCTAssertEqual(ResearchExportFormat.word.fileExtension, "docx")
        XCTAssertNotEqual(ResearchExportFormat.word.contentType, .pdf)
        XCTAssertEqual(ResearchReportFile.fileName(title: "Xe điện: thị trường 2025", format: .pdf), "Xe điện thị trường 2025.pdf")
        XCTAssertEqual(ResearchReportFile.fileName(title: "", format: .word), "report.docx")
    }

    func testEachFormatsBytesComeFromTheSameReportAndAreTheRightKindOfFile() throws {
        let md = ResearchReportFile.data(format: .markdown, report: report, charts: charts, links: links, lang: "vi", title: "Xe điện")
        XCTAssertEqual(md, Data(ResearchReportFile.markdown(report: report, charts: charts, links: links, lang: "vi").utf8))

        let pdf = ResearchReportFile.data(format: .pdf, report: report, charts: charts, links: links, lang: "vi", title: "Xe điện")
        XCTAssertEqual(String(data: pdf.prefix(4), encoding: .ascii), "%PDF")

        let word = ResearchReportFile.data(format: .word, report: report, charts: charts, links: links, lang: "vi", title: "Xe điện")
        XCTAssertEqual([UInt8](word.prefix(4)), [0x50, 0x4B, 0x03, 0x04]) // a zip
        XCTAssertEqual(word, writeReportDocx(title: "Xe điện", markdown: ResearchReportFile.markdown(report: report, charts: charts, links: links, lang: "vi")))
    }

    func testTheHtmlPageIsStandaloneEscapedAndKeepsTheBlocks() throws {
        let page = reportHtmlPage(title: "A <b> & \"c\"", markdown: "# Tổng quan\n\nXin **chào** [liên kết](https://example.com/a) <script>x</script>\n\n- một\n- hai\n\n| A | B |\n|---|---|\n| 1 | 2 |\n",
                                  lang: "vi", date: "01/12/2026", sources: 3)
        XCTAssertTrue(page.hasPrefix("<!doctype html>"))
        XCTAssertTrue(page.contains("<title>A &lt;b&gt; &amp; &quot;c&quot;</title>"), "the title is escaped")
        XCTAssertTrue(page.contains("<strong>chào</strong>"))
        XCTAssertTrue(page.contains("href=\"https://example.com/a\""))
        XCTAssertTrue(page.contains("&lt;script&gt;x&lt;/script&gt;"), "markup in the text is shown as text, never run")
        XCTAssertFalse(page.contains("<script"), "no script in the page")
        XCTAssertTrue(page.contains("<ul>") && page.contains("<li>một</li>"))
        XCTAssertTrue(page.contains("<table>") && page.contains("<th>A</th>") && page.contains("<td>2</td>"))
        XCTAssertTrue(page.contains("Cập nhật 01/12/2026") && page.contains("3 nguồn"))
        XCTAssertTrue(page.contains("lang=\"vi\""))
    }

    func testAnHttpLinkIsNotAnHtmlLink() {
        XCTAssertFalse(inlineHtml("[x](http://example.com)").contains("<a "))
        XCTAssertFalse(inlineHtml("[x](javascript:alert(1))").contains("<a "))
    }

    // MARK: - The document

    func testTheOneBinaryDocumentCanWriteEveryFormatsTypeAndKeepsItsBytes() throws {
        for format in ResearchExportFormat.allCases {
            XCTAssertTrue(ReportFileDocument.writableContentTypes.contains(format.contentType), format.label)
        }
        let doc = ReportFileDocument(data: Data([1, 2, 3]))
        XCTAssertEqual(doc.data, Data([1, 2, 3]))
        XCTAssertEqual(MarkdownReportDocument.markdownType, ResearchExportFormat.markdown.contentType)
    }

    func testTheDocumentWritesTheTextAsUTF8AndTheTypeIsMarkdown() throws {
        let doc = MarkdownReportDocument(text: "# Tiêu đề\n")
        XCTAssertEqual(Data(doc.text.utf8), Data("# Tiêu đề\n".utf8))
        XCTAssertTrue(MarkdownReportDocument.writableContentTypes.contains(MarkdownReportDocument.markdownType))
        XCTAssertEqual(MarkdownReportDocument.markdownType.preferredFilenameExtension ?? "md", "md")
    }

    // MARK: - What the person is told

    func testSavedAndFailedAreToldAndACancelIsNot() {
        XCTAssertEqual(ResearchReportFile.notice(for: .success(URL(fileURLWithPath: "/tmp/x.md"))), .saved)
        XCTAssertEqual(ResearchReportFile.notice(for: .failure(CocoaError(.fileWriteNoPermission))), .failed)
        XCTAssertEqual(ResearchReportFile.notice(for: .failure(URLError(.cannotWriteToFile))), .failed)
        XCTAssertNil(ResearchReportFile.notice(for: .failure(CocoaError(.userCancelled))), "choosing Cancel is not a failure")
    }

    func testEachNoticeHasItsWordsInBothLanguages() throws {
        XCTAssertEqual(ReportSaveNotice.saved.key, "chat.research.saved")
        XCTAssertEqual(ReportSaveNotice.failed.key, "chat.research.saveFailed")
        let strings = try catalog()
        for key in ["chat.research.saved", "chat.research.saveFailed", "chat.research.download"] {
            for lang in ["vi", "en"] {
                XCTAssertFalse((value(key, lang, in: strings) ?? "").isEmpty, "\(key) \(lang)")
            }
        }
        XCTAssertEqual(value("chat.research.saved", "vi", in: strings), "Đã lưu báo cáo")
        XCTAssertEqual(value("chat.research.saveFailed", "vi", in: strings), "Không lưu được báo cáo. Hãy thử lại hoặc chọn nơi lưu khác.")
        XCTAssertEqual(value("chat.research.saved", "en", in: strings), "Report saved")
        XCTAssertEqual(value("chat.research.download", "vi", in: strings), "Tải báo cáo:")
    }

    // MARK: - Where it is wired

    func testTheCardOffersTheSaveOnlyThroughTheSystemsSaveDialog() throws {
        let card = try source("TappyAI/Features/Chat/UI/ResearchCardView.swift")
        XCTAssertTrue(card.contains(".fileExporter("))
        XCTAssertTrue(card.contains("ResearchCardModel.offersDownload("))
        XCTAssertTrue(card.contains("ResearchReportFile.notice("))
        XCTAssertTrue(card.contains("ReportFileDocument("), "one save dialog for Markdown, PDF and Word")
        XCTAssertTrue(card.contains("Task.detached"), "the file is built off the main thread")
        XCTAssertEqual(card.components(separatedBy: ".fileExporter(").count - 1, 1, "two exporters on one view: only one of them works")
        let list = try source("TappyAI/Features/Chat/UI/ChatMessageList.swift")
        XCTAssertTrue(list.contains("report: isStreaming ? nil : content"), "the card is given the reply's finished text, never anything else")
    }
}
