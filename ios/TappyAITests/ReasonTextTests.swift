import XCTest
@testable import TappyAI

/// A ranking reason is said in the reader's language from its `attribute` + `params` (web `reasonText.ts`), not shown as the English `evidence`.
final class ReasonTextTests: XCTestCase {

    private func p(_ n: [String: Double] = [:], attribute: String? = nil) -> ReasonParams { ReasonParams(numbers: n, attribute: attribute) }

    func testEachAttributeIsSaidInVietnameseAndEnglish() {
        let cases: [(String, [String: Double], String, String)] = [
            ("rating", ["value": 4.9], "đánh giá 4.9", "rated 4.9"),
            ("reviewCount", ["count": 1500], "1.500 lượt đánh giá", "1,500 reviews"),
            ("price", ["priceVnd": 15_900_000], "giá 15,9 triệu", "priced 15.9 million VND"),
            ("distance", ["km": 1.2], "cách 1.2 km", "1.2 km away"),
            ("stars", ["stars": 4], "4 sao", "4-star"),
            ("eta", ["minutes": 5], "đón sau 5 phút", "5 min to pickup"),
        ]
        for (attr, nums, vi, en) in cases {
            XCTAssertEqual(ReasonText.text(attribute: attr, evidence: "english", params: p(nums), lang: "vi"), vi, attr)
            XCTAssertEqual(ReasonText.text(attribute: attr, evidence: "english", params: p(nums), lang: "en"), en, attr)
        }
        XCTAssertEqual(ReasonText.text(attribute: "directPage", evidence: "x", params: nil, lang: "vi"), "trang đặt trực tiếp")
    }

    func testWithoutDataTheEvidenceIsShownAsBefore() {
        XCTAssertEqual(ReasonText.text(attribute: "rating", evidence: "rated 4.9", params: nil, lang: "vi"), "rated 4.9")
        XCTAssertEqual(ReasonText.text(attribute: "wifi", evidence: "has wifi", params: p(attribute: "wifi"), lang: "vi"), "has wifi")
        XCTAssertEqual(ReasonText.text(attribute: "chuyên", evidence: "chuyên Apple", params: nil, lang: "en"), "chuyên Apple")
        XCTAssertEqual(ReasonText.text(attribute: "price", evidence: "e", params: p(["priceVnd": 0]), lang: "vi"), "e", "no price is not said as «giá 0đ»")
    }

    func testTheRatingFactsAreDroppedOnlyWhenTheCardShowsItsRatingLine() {
        let rs: [(attribute: String, evidence: String, params: ReasonParams?)] = [
            ("rating", "rated 4.3", p(["value": 4.3])),
            ("reviewCount", "255 reviews", p(["count": 255])),
            ("distance", "1 km away", p(["km": 1])),
        ]
        XCTAssertEqual(ReasonText.list(rs, lang: "vi", hasRatingLine: true), ["cách 1 km"])
        XCTAssertEqual(ReasonText.list(rs, lang: "vi", hasRatingLine: false), ["đánh giá 4.3", "255 lượt đánh giá", "cách 1 km"])
    }

    func testParamsAreReadFromTheServersJsonAndOddValuesAreSkipped() throws {
        let json = #"{"attribute":"rating","evidence":"rated 4.9","params":{"value":4.9,"note":"x","attribute":"wifi"}}"#
        let live = try JSONDecoder().decode(LivePlaceReason.self, from: Data(json.utf8))
        XCTAssertEqual(live.params?.numbers, ["value": 4.9])
        XCTAssertEqual(live.params?.attribute, "wifi")
        let persisted = try JSONDecoder().decode(PersistedPlaceReason.self, from: Data(#"{"attribute":"a","evidence":"e"}"#.utf8))
        XCTAssertNil(persisted.params, "a block saved before params existed")
        let shopping = try JSONDecoder().decode(ShoppingReason.self, from: Data(#"{"attribute":"price","evidence":"15900000 VND","params":{"priceVnd":15900000}}"#.utf8))
        XCTAssertEqual(shopping.text(lang: "vi"), "giá 15,9 triệu")
    }

    func testTheSharedTextSaysItsReasonsFromTheDataAndDropsTheRatingOnes() throws {
        let json = #"""
        {"kind":"tappy.places.v1","domain":"food","items":[{"name":"Quán A","rating":4.3,
          "reasons":[{"attribute":"rating","evidence":"rated 4.3","params":{"value":4.3}},
                     {"attribute":"distance","evidence":"0.8 km away","params":{"km":0.8}}]}]}
        """#
        let view = try XCTUnwrap(SharePlacesViewParser.parse(annotationPayload: Data(json.utf8)))
        XCTAssertEqual(view.items[0].reasons.count, 1, "the rating reason is on the rating line already")
        XCTAssertTrue(["cách 0.8 km", "0.8 km away"].contains(view.items[0].reasons[0]), "\(view.items[0].reasons)")
    }

    func testAPlaceCardSaysItsReasonsInTheReadersLanguageWithoutTheRatingLine() throws {
        let json = #"""
        {"kind":"tappy.places.v1","v":1,"domain":"food","items":[{"id":"1","name":"Quán A","rating":4.3,"ratingCount":255,
          "reasons":[{"attribute":"rating","evidence":"rated 4.3","params":{"value":4.3}},
                     {"attribute":"distance","evidence":"0.8 km away","params":{"km":0.8}}],
          "tradeOff":{"attribute":"price","evidence":"priced 300000 VND","params":{"priceVnd":300000}}}]}
        """#
        let view = try ResponseDecoder.json.decode(PlacesLiveView.self, from: Data(json.utf8))
        let card = view.items[0].toCardView(lang: "vi")
        XCTAssertEqual(card.reasons, ["cách 0.8 km"])
        XCTAssertEqual(card.tradeOff, "giá 300k")
    }
}
