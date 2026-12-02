import XCTest
@testable import TappyAI

/// A hotel class can be a half number (4.5, web 2/12). Read as an Int it was silently dropped from the card.
final class PlaceStarsTests: XCTestCase {

    private func place(_ stars: String) throws -> LivePlace {
        let json = #"{"kind":"tappy.places.v1","v":1,"domain":"travel","items":[{"id":"h1","name":"Seaside Hotel","kind":"hotel","stars":\#(stars)}]}"#
        let view = try ResponseDecoder.json.decode(PlacesLiveView.self, from: Data(json.utf8))
        return try XCTUnwrap(view.items.first)
    }

    func testAHalfStarHotelKeepsItsClass() throws {
        let card = try place("4.5").toCardView()
        XCTAssertEqual(card.stars, 4.5)
        XCTAssertEqual(PlaceStars.text(try XCTUnwrap(card.stars)), "4.5")
    }

    func testAWholeClassStillReadsWithoutADecimal() throws {
        let card = try place("5").toCardView()
        XCTAssertEqual(card.stars, 5)
        XCTAssertEqual(PlaceStars.text(try XCTUnwrap(card.stars)), "5")
    }

    func testAnUnreadableClassCostsOnlyTheClassNeverTheCard() throws {
        let item = try place(#""four""#)
        XCTAssertNil(item.stars)
        XCTAssertEqual(item.name, "Seaside Hotel")
    }
}
