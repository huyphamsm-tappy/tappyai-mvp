import XCTest
@testable import TappyAI

/// Unified Response Renderer, step 2: the proof that what is drawn keeps what the text said. Plain string rules, no guess about meaning.
final class CoverageProofTests: XCTestCase {

    private func proof(_ original: String, drawn: String) -> CoverageProof {
        CoverageChecker.evaluate(ranges: AnswerComposer.sourceRanges(of: original), visibleText: drawn)
    }

    // MARK: verbatim

    func testTheSameTextIsCoveredWordForWord() {
        let text = "Giá vé là 120.000đ mỗi người.\n\n## Lưu ý\nKhông áp dụng ngày lễ."
        let result = proof(text, drawn: text)
        XCTAssertTrue(result.passed)
        XCTAssertTrue(result.units.allSatisfy { $0.status == .verbatim })
    }

    func testAccentsCaseAndMarkdownMarksDoNotMatter() {
        let result = proof("**Giá vé** là 120.000đ.", drawn: "gia ve la 120.000d.")
        XCTAssertTrue(result.passed)
    }

    func testARuleAloneIsVacuouslyWhole() {
        XCTAssertTrue(proof("---", drawn: "").passed)
    }

    // MARK: meaningful tokens

    func testALostNumberFailsTheProof() {
        let result = proof("Vé người lớn 120.000đ, trẻ em 60.000đ.", drawn: "Vé người lớn 120.000đ, trẻ em.")
        XCTAssertFalse(result.passed)
        XCTAssertTrue(result.units[0].missing.contains { $0.contains("60.000") })
    }

    func testALostConditionWordFailsTheProof() {
        let result = proof("Được hoàn tiền nếu hủy trước 24 giờ.", drawn: "Được hoàn tiền, hủy 24 giờ.")
        XCTAssertFalse(result.passed)
        XCTAssertTrue(result.units[0].missing.contains("q:neu") || result.units[0].missing.contains("q:truoc"))
    }

    func testALostExceptionFailsTheProof() {
        XCTAssertFalse(proof("Mở cửa mỗi ngày trừ thứ Hai.", drawn: "Mở cửa mỗi ngày thứ Hai.").passed)
    }

    func testALostProperNameFailsTheProof() {
        XCTAssertFalse(proof("Bạn nên ghé Chợ Bến Thành vào buổi sáng.", drawn: "Bạn nên ghé chợ vào buổi sáng.").passed)
    }

    func testALostTimeOrDateFailsTheProof() {
        XCTAssertFalse(proof("Xe chạy lúc 06:30 ngày 12/12.", drawn: "Xe chạy buổi sáng.").passed)
    }

    func testALostLinkFailsTheProof() {
        XCTAssertFalse(proof("Xem thêm tại https://example.com/tin ở đây.", drawn: "Xem thêm ở đây.").passed)
    }

    func testAReorderedButCompleteSentenceIsTokensCovered() {
        let result = proof("Giá 120.000đ cho Chợ Bến Thành.", drawn: "Chợ Bến Thành giá 120.000đ.")
        XCTAssertTrue(result.passed)
        XCTAssertEqual(result.units[0].status, .tokensCovered)
    }

    func testASentenceWithNoTokenAndNoVerbatimMatchCannotBeProved() {
        let result = proof("đi chơi vui vẻ nhé.", drawn: "chúc vui vẻ.")
        XCTAssertFalse(result.passed)
        XCTAssertEqual(result.units[0].missing, ["no-token-context"])
    }

    // MARK: table and code

    func testEveryTableCellIsAUnit() {
        let table = "| Tên | Giá |\n|---|---|\n| Phở | 60k |"
        XCTAssertTrue(proof(table, drawn: "Tên Giá Phở 60k").passed)
        XCTAssertFalse(proof(table, drawn: "Tên Giá Phở").passed, "the lost cell «60k» fails it")
    }

    func testEveryCodeLineIsAUnit() {
        let code = "```\nlet a = 1\nlet b = 2\n```"
        XCTAssertTrue(proof(code, drawn: "let a = 1\nlet b = 2").passed)
        XCTAssertFalse(proof(code, drawn: "let a = 1").passed)
    }

    // MARK: pieces

    func testSentencesSplitAtTheirEndsAndLines() {
        XCTAssertEqual(CoverageChecker.sentences("Một. Hai! Ba?\nBốn"), ["Một.", "Hai!", "Ba?", "Bốn"])
    }

    func testNormalizeFoldsAccentsCaseAndDStroke() {
        XCTAssertEqual(CoverageChecker.normalize("  **Đà   Nẵng**  "), "da nang")
    }

    func testTokensListNumbersNamesAndQualifiersOnce() {
        let tokens = CoverageChecker.tokens(in: "Đến Hội An lúc 7:30 với 25°C, không mưa.")
        XCTAssertTrue(tokens.contains("hoi an"))
        XCTAssertTrue(tokens.contains("q:khong"))
        XCTAssertTrue(tokens.contains { $0.contains("7:30") })
        XCTAssertTrue(tokens.contains { $0.contains("25") })
        XCTAssertEqual(tokens.count, Set(tokens).count, "no token twice")
    }
}
