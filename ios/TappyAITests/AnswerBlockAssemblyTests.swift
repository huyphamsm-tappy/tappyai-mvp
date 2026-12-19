import XCTest
@testable import TappyAI

/// The one rule that joins a place card with the same-name profile and keeps a subject drawn once (any question, no name list).
final class AnswerBlockAssemblyTests: XCTestCase {
    private func profile(_ name: String, _ points: [(String?, String)] = [("Giờ", "Mở cả ngày")]) -> PresentationBlock.ProfileItem {
        .init(name: name, subtitle: nil, points: points.map { .init(lead: $0.0, text: $0.1) }, sources: ["Google Maps"])
    }

    func testNameKeyFoldsAccentsCaseAndPunctuation() {
        XCTAssertEqual(AnswerBlockAssembly.nameKey("Cháo Sò Huyết – Đêm"), AnswerBlockAssembly.nameKey("chao so huyet dem"))
    }

    func testSameSubjectNeedsEqualKeysOrAContainedWordGroup() {
        XCTAssertTrue(AnswerBlockAssembly.sameSubject("Cô Giang", "cháo đêm Cô Giang Quận 1"))
        XCTAssertFalse(AnswerBlockAssembly.sameSubject("Cô", "Cô Giang"))
        XCTAssertFalse(AnswerBlockAssembly.sameSubject("Panama", "Havana"))
    }

    func testPlaceTakesTheMatchingProfilePointsAndTheOthersAreNotDrawn() {
        let place = PlaceCardView(id: "p1", name: "Cô Giang", rank: 1)
        let entries = AnswerBlockAssembly.entries(places: [place], profiles: [profile("Cô Giang"), profile("Cháo sò huyết"), profile("Thập Cẩm")])
        XCTAssertEqual(entries.count, 1)
        XCTAssertEqual(entries[0].points.count, 1)
        XCTAssertEqual(entries[0].sources, ["Google Maps"])
        // with a place card on the page no subject card is drawn
        XCTAssertTrue(AnswerBlockAssembly.entities(profiles: [profile("Cháo sò huyết")], media: [], hasPlaces: true).isEmpty)
    }

    func testPlaceWithoutProfileHasNoPoints() {
        let entries = AnswerBlockAssembly.entries(places: [PlaceCardView(id: "p", name: "TMS Hotel", rank: 1)], profiles: [])
        XCTAssertTrue(entries[0].points.isEmpty)
    }

    func testSubjectJoinsItsEntityOnceAndKeepsOrder() {
        let entity = MediaBlock.Entity(name: "Changpeng Zhao", summary: "Doanh nhân", image: nil, href: "https://vi.wikipedia.org/wiki/Changpeng_Zhao")
        let out = AnswerBlockAssembly.entities(profiles: [profile("Changpeng Zhao")], media: [.entities([entity, entity])], hasPlaces: false)
        XCTAssertEqual(out.count, 1)
        XCTAssertEqual(out[0].summary, "Doanh nhân")
        XCTAssertNotNil(out[0].href)
    }

    func testEntityWithoutProfilesIsDrawnAndAnEntityNoProfileNamesIsNot() {
        let a = MediaBlock.Entity(name: "MacBook Pro", summary: "Máy tính xách tay", image: nil, href: "https://vi.wikipedia.org/wiki/MacBook_Pro")
        XCTAssertEqual(AnswerBlockAssembly.entities(profiles: [], media: [.entities([a])], hasPlaces: false).count, 1)
        let other = profile("Elon Musk")
        XCTAssertEqual(AnswerBlockAssembly.entities(profiles: [other], media: [.entities([a])], hasPlaces: false).map(\.name), ["Elon Musk"])
    }
}
