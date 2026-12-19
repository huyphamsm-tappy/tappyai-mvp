import XCTest
@testable import TappyAI

/// A place card's chips follow the kinds the server derived from what the search returned (phone → call, site → website, booking page →
/// booking); the look depends on the kind alone.
final class PlaceActionStyleTests: XCTestCase {

    func testEveryKindTheServerCanSendHasItsOwnIconAndAnUnknownOneTheGlobe() {
        let kinds = ["maps", "directions", "website", "order", "delivery", "booking", "reservation", "ticket", "purchase", "review", "call", "social"]
        for k in kinds { XCTAssertFalse(PlaceActionStyle.icon(kind: k).isEmpty, k) }
        XCTAssertEqual(PlaceActionStyle.icon(kind: "call"), "phone")
        XCTAssertEqual(PlaceActionStyle.icon(kind: "maps"), "mappin.and.ellipse")
        XCTAssertEqual(PlaceActionStyle.icon(kind: "something-new"), PlaceActionStyle.icon(kind: "website"))
    }

    func testOnlyAKindThatFinishesAPlanCanBeTheFilledLeadButton() {
        for k in ["order", "delivery", "booking", "reservation", "ticket", "purchase"] { XCTAssertTrue(PlaceActionStyle.isLead(kind: k), k) }
        for k in ["maps", "directions", "website", "review", "call", "social", ""] { XCTAssertFalse(PlaceActionStyle.isLead(kind: k), k) }
    }
}
