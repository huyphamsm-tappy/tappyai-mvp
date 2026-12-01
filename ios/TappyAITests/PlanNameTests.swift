import XCTest
@testable import TappyAI

/// The plan the account holds is named from the server's `plan` id (`GET /api/subscription`).
final class PlanNameTests: XCTestCase {
    private func status(_ extra: String) throws -> SubscriptionStatusResponse {
        let json = "{\"isPro\":true,\"freeDailyLimit\":0,\"todayMessageCount\":0,\"remaining\":0\(extra)}"
        return try JSONDecoder().decode(SubscriptionStatusResponse.self, from: Data(json.utf8))
    }

    func testEveryPlanIdHasItsName() {
        XCTAssertEqual(ProductCatalog.planName(forPlanId: "pip"), "MoMo · 7 ngày")
        XCTAssertEqual(ProductCatalog.planName(forPlanId: "momo"), "Coco · 1 tháng")
        XCTAssertEqual(ProductCatalog.planName(forPlanId: "coco"), "Coco · 3 tháng")
        XCTAssertEqual(ProductCatalog.planName(forPlanId: "promax1m"), "Tappy · 1 tháng")
        XCTAssertEqual(ProductCatalog.planName(forPlanId: "promax3m"), "Tappy · 3 tháng")
    }

    func testNoNameForFreeGuestUnknownOrTheOldPro() {
        for id in ["free", "guest", "pro", "milo", ""] { XCTAssertNil(ProductCatalog.planName(forPlanId: id), id) }
        XCTAssertNil(ProductCatalog.planName(forPlanId: nil))
    }

    func testThePlanCardsEndDateIsDayMonthYear() {
        XCTAssertEqual(ProfileMainView.planEndText("2026-12-31T12:00:00Z"), "31/12/2026")
        XCTAssertNil(ProfileMainView.planEndText(nil))
        XCTAssertNil(ProfileMainView.planEndText("not a date"))
    }

    func testTheStatusReadsThePlanAndNamesItOnlyWhenPaid() throws {
        XCTAssertEqual(try status(",\"plan\":\"coco\"").planDisplayName, "Coco · 3 tháng")
        XCTAssertNil(try status("").planDisplayName, "a server that sends no plan: no name")
        let free = try JSONDecoder().decode(SubscriptionStatusResponse.self, from: Data(
            "{\"isPro\":false,\"freeDailyLimit\":0,\"todayMessageCount\":0,\"remaining\":0,\"plan\":\"coco\"}".utf8))
        XCTAssertNil(free.planDisplayName, "not paid: no plan name, whatever the field says")
    }
}
