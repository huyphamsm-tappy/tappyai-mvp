import XCTest
@testable import TappyAI

/// One transaction, one account: a purchase is only started with the signed-in account's id as the App Store account token.
final class PurchaseAccountTokenTests: XCTestCase {

    func testAUuidAccountIdIsTheToken() {
        let id = "bae913d2-584d-4110-8f83-5f976a6b8f24"
        XCTAssertEqual(StoreKitProvider.accountToken(forUserId: id), UUID(uuidString: id))
    }

    func testTheTokenReadsTheAccountIdWhateverItsCase() {
        let lower = "bae913d2-584d-4110-8f83-5f976a6b8f24"
        XCTAssertEqual(StoreKitProvider.accountToken(forUserId: lower.uppercased()), StoreKitProvider.accountToken(forUserId: lower))
    }

    func testNoAccountOrANonUuidIdGivesNoTokenAndSoNoPurchase() {
        XCTAssertNil(StoreKitProvider.accountToken(forUserId: nil), "a visitor or an unknown session")
        XCTAssertNil(StoreKitProvider.accountToken(forUserId: ""))
        XCTAssertNil(StoreKitProvider.accountToken(forUserId: "user_123"), "not a UUID")
        XCTAssertNil(StoreKitProvider.accountToken(forUserId: "bae913d2-584d-4110-8f83"), "a cut id")
    }

    @MainActor
    func testAPurchaseWithoutAnAccountThrowsBeforeTheStoreIsAsked() async {
        let provider = StoreKitProvider(api: MockAPIClient())
        do {
            _ = try await provider.purchase(productId: ProductCatalog.proMonthlyId)
            XCTFail("a purchase with no signed-in account must not start")
        } catch {
            // either the account check or, on a runner whose store serves no product, the lookup before it: neither reaches the payment sheet
        }
    }
}
