import XCTest
@testable import TappyAI

/// The "+" on a creator's avatar becomes a tick once the server says the viewer follows them, and goes back when it says not.
private final class FollowAPI: APIClient, @unchecked Sendable {
    var following: Bool
    init(following: Bool) { self.following = following }

    func send(_ endpoint: Endpoint) async throws -> Data {
        Data(#"{"following":\#(following),"followerCount":3}"#.utf8)
    }

    func send<T: Decodable>(_ endpoint: Endpoint, as type: T.Type) async throws -> T {
        try ResponseDecoder.json.decode(T.self, from: try await send(endpoint))
    }
}

@MainActor
final class FollowTickTests: XCTestCase {

    private func session() -> SessionStore { SessionStore(storage: InMemoryTokenStorage()) }

    private func waitUntil(_ condition: () -> Bool) async {
        for _ in 0..<100 where !condition() { try? await Task.sleep(nanoseconds: 20_000_000) }
    }

    func testTheFeedMarksACreatorFollowedFromTheServersAnswerAndUnmarksIt() async {
        let api = FollowAPI(following: true)
        let vm = ReviewsFeedViewModel(service: ReviewsService(api: api), session: session())
        vm.toggleFollow(userId: "u1")
        await waitUntil { vm.followedAuthors.contains("u1") }
        XCTAssertEqual(vm.followedAuthors, ["u1"])

        api.following = false
        vm.toggleFollow(userId: "u1")
        await waitUntil { vm.followedAuthors.isEmpty }
        XCTAssertTrue(vm.followedAuthors.isEmpty)
    }

    func testTheDetailScreenDoesTheSame() async {
        let vm = ReviewDetailViewModel(reviewId: "r1", service: ReviewsService(api: FollowAPI(following: true)), session: session())
        vm.toggleFollow(userId: "u2")
        await waitUntil { vm.followedAuthors.contains("u2") }
        XCTAssertEqual(vm.followedAuthors, ["u2"])
    }
}
