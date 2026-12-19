import XCTest
@testable import TappyAI

/// The Deals page as the web draws it (owner 20/11/2026): only Accesstrade, Lazada, Agoda and Vexere, and — with no managed deal — the booking
/// partners that have a tracked link (`GET /api/deals/partners`). Rules: web `partnerAllowlist.ts`, `DealsView.tsx`.
final class DealPartnerCardsTests: XCTestCase {

    func testOnePlatformTilePerSlugAndNoDealIsFiltered() throws {
        func deal(_ id: String, _ slug: String, _ name: String) -> String {
            #"{"id":"\#(id)","partnerSlug":"\#(slug)","partnerName":"\#(name)","title":"t","officialUrl":"https://shopee.vn/x"}"#
        }
        let json = "{\"deals\":[\(deal("1", "shopee", "Shopee")),\(deal("2", "shopee", "Shopee")),\(deal("3", "shopeefood", "ShopeeFood")),\(deal("4", "shopee", "Shopee")),\(deal("5", "agoda", "Agoda")),\(deal("6", "", "Grab"))]}"
        let r = try ResponseDecoder.json.decode(DealsResponse.self, from: Data(json.utf8))
        XCTAssertEqual(r.deals.count, 6, "every deal is kept, Shopee included")
        XCTAssertEqual(DealPlatforms.tiles(r.deals).map(\.name), ["Shopee", "ShopeeFood", "Agoda", "Grab"])
    }

    func testAnEndDateWithAPlusZeroOffsetCountsDown() {
        let now = ISO8601Timestamp.date(from: "2026-12-02T00:00:00+00:00")!
        XCTAssertEqual(DealsView.endLabel("2026-12-04T10:00:00+00:00", now: now), "Còn 2 ngày")
        XCTAssertNil(DealsView.endLabel("2026-12-01T10:00:00+00:00", now: now))
    }

    func testThePartnerListDecodesAndDropsTheBadRows() throws {
        let json = #"{"success":true,"partners":[{"providerId":"vexere","partnerName":"Vexere","descriptionKey":"deals.partner.vexere","url":"/go/at?x=1"},{"providerId":"x"},{"providerId":"agoda","partnerName":"Agoda","descriptionKey":"deals.partner.agoda","url":"https://example.com/a"}]}"#
        let r = try ResponseDecoder.json.decode(DealPartnerCardsResponse.self, from: Data(json.utf8))
        XCTAssertEqual(r.partners.map(\.providerId), ["vexere", "agoda"])
        XCTAssertEqual(try ResponseDecoder.json.decode(DealPartnerCardsResponse.self, from: Data("{}".utf8)).partners, [])
    }

    func testACardOpensItsTrackedLinkOnlyWhenItIsSafe() throws {
        let base = try XCTUnwrap(URL(string: "https://www.tappyai.com"))
        func card(_ url: String) -> DealPartnerCard { DealPartnerCard(providerId: "p", partnerName: "Vexere", descriptionKey: "k", url: url) }
        XCTAssertEqual(DealPartnerCardLink.url(for: card("/go/at?p=1&s=2"), base: base)?.absoluteString, "https://www.tappyai.com/go/at?p=1&s=2")
        XCTAssertEqual(DealPartnerCardLink.url(for: card("https://ul.pub/abc"), base: base)?.absoluteString, "https://ul.pub/abc")
        for bad in ["", "http://example.com", "javascript:alert(1)", "tel:113", "//evil.example/x", "/go/at x", "mailto:a@b.c"] {
            XCTAssertNil(DealPartnerCardLink.url(for: card(bad), base: base), bad)
        }
    }

    func testEveryStringThePartnerCardsShowHasACatalogEntry() {
        for key in ["deals.partnersTitle", "deals.partnersHint", "deals.partnerCta", "deals.partner.traveloka",
                    "deals.partner.vexere", "deals.partner.agoda", "deals.partner.lazada"] {
            XCTAssertNotEqual(NSLocalizedString(key, comment: ""), key, key)
        }
    }
}
