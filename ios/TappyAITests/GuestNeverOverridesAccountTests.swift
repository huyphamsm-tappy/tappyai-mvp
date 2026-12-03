import XCTest
@testable import TappyAI

/// A guest session adopted a moment after launch (what `AuthRepository.reconcileOnLaunch` does with a guest session the SDK still holds)
/// must never replace the account the person is signed in with, and never wipe the «session ended» notice.
@MainActor
final class GuestNeverOverridesAccountTests: XCTestCase {

    func testALateGuestSessionDoesNotReplaceTheAccount() {
        let store = SessionStore(storage: InMemoryTokenStorage(TestFixtures.tokens(expiresIn: 3600, sub: "acct")))
        store.bootstrap()
        XCTAssertEqual(store.state, .authenticated(userId: "acct"))
        store.adoptAnonymousSession(TestFixtures.tokens(expiresIn: 3600, sub: "guest", anonymous: true), anonymousId: "guest")
        XCTAssertEqual(store.state, .authenticated(userId: "acct"))
    }

    func testALateGuestSessionDoesNotClearTheSessionEndedNotice() async {
        let storage = InMemoryTokenStorage(TestFixtures.tokens(expiresIn: -10, sub: "acct"))
        let store = SessionStore(storage: storage,
                                 refresher: MockTokenRefreshing(result: .failure(AppError.authentication(reason: .refreshFailed))))
        store.bootstrap()
        _ = try? await store.validAccessToken()
        XCTAssertEqual(store.notice, .sessionExpired)
        store.adoptAnonymousSession(TestFixtures.tokens(expiresIn: 3600, sub: "guest", anonymous: true), anonymousId: "guest")
        XCTAssertEqual(store.state, .anonymous)
        XCTAssertEqual(store.notice, .sessionExpired, "the person is still told why they are a guest")
    }
}
