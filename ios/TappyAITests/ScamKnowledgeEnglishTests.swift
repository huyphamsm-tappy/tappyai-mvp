import XCTest
@testable import TappyAI

/// Owner 14/12/2026: an English reader of Scam Shield saw the 25 official scenarios in Vietnamese only. The bundle carries TappyAI's English translation
/// (`bocongan2026.en.json`, generated from the web module) beside the Vietnamese record, and the screen picks one by the app language.
final class ScamKnowledgeEnglishTests: XCTestCase {
    private let vietnameseLetters = try! NSRegularExpression(
        pattern: "[àáảãạăằắẳẵặâầấẩẫậèéẻẽẹêềếểễệìíỉĩịòóỏõọôồốổỗộơờớởỡợùúủũụưừứửữựỳýỷỹỵđ]", options: [.caseInsensitive])

    private func hasVietnamese(_ s: String) -> Bool {
        vietnameseLetters.firstMatch(in: s, range: NSRange(s.startIndex..., in: s)) != nil
    }

    func testEnglishLoadsTheTranslationAndVietnameseStaysTheOriginal() {
        let vi = ScamKnowledge.load(language: "vi")
        let en = ScamKnowledge.load(language: "en")
        XCTAssertFalse(vi.isTranslation)
        XCTAssertTrue(en.isTranslation)
        XCTAssertEqual(en.scenarios.count, 25)
        XCTAssertEqual(en.scenarios.map(\.officialNumber), vi.scenarios.map(\.officialNumber))
        XCTAssertEqual(en.groups.map(\.officialNumber), vi.groups.map(\.officialNumber))
        XCTAssertEqual(en.source.url, vi.source.url, "the translation points at the same official source")
    }

    func testEveryEnglishRecordMatchesTheVietnameseListsLineForLineAndHasNoVietnameseLetters() {
        let vi = ScamKnowledge.load(language: "vi")
        let en = ScamKnowledge.load(language: "en")
        for (a, b) in zip(vi.scenarios, en.scenarios) {
            XCTAssertEqual(a.guidance.warningSigns.count, b.guidance.warningSigns.count, "\(a.id) warningSigns")
            XCTAssertEqual(a.guidance.commonRequests.count, b.guidance.commonRequests.count, "\(a.id) commonRequests")
            XCTAssertEqual(a.guidance.whatToDo.count, b.guidance.whatToDo.count, "\(a.id) whatToDo")
            XCTAssertEqual(a.guidance.whatNotToDo.count, b.guidance.whatNotToDo.count, "\(a.id) whatNotToDo")
            let text = [b.official.title, b.official.summary] + b.guidance.warningSigns + b.guidance.commonRequests + b.guidance.whatToDo + b.guidance.whatNotToDo
            XCTAssertFalse(text.contains(where: hasVietnamese), "\(b.id) still has Vietnamese letters")
        }
        XCTAssertFalse(en.groups.contains { hasVietnamese($0.label) || hasVietnamese($0.description) })
        XCTAssertEqual(en.official.preventionMeasures.count, vi.official.preventionMeasures.count)
        XCTAssertFalse(en.official.preventionMeasures.contains(where: hasVietnamese))
        XCTAssertFalse(hasVietnamese(en.official.reportAdvice))
        XCTAssertEqual(en.official.hotline, "113")
    }
}
