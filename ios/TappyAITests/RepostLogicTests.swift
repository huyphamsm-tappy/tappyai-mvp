import XCTest
@testable import TappyAI

/// Repost to my profile: request building, the row's state machine, the Shares-tab merge and the social notification types.
final class RepostLogicTests: XCTestCase {

    private func review(_ id: String) throws -> Review {
        let json = "{\"id\":\"\(id)\"}".data(using: .utf8)!
        return try JSONDecoder().decode(Review.self, from: json)
    }

    // MARK: - Requests

    func testAddIsAPostWithProfileChannel() throws {
        let e = RepostRequests.add(reviewId: "r1")
        XCTAssertEqual(e.path, "/api/reviews/r1/share")
        XCTAssertEqual(e.method, .post)
        XCTAssertTrue(e.requiresAuth)
        let body = try XCTUnwrap(e.body)
        let obj = try XCTUnwrap(try JSONSerialization.jsonObject(with: body) as? [String: String])
        XCTAssertEqual(obj, ["channel": "profile"])
    }

    func testRemoveIsADeleteOnTheSamePath() {
        let e = RepostRequests.remove(reviewId: "r1")
        XCTAssertEqual(e.path, "/api/reviews/r1/share")
        XCTAssertEqual(e.method, .delete)
        XCTAssertNil(e.body)
        XCTAssertTrue(e.requiresAuth)
    }

    func testResharedFeedQuery() {
        let e = RepostRequests.resharedFeed(userId: "u9")
        XCTAssertEqual(e.path, "/api/reviews/feed")
        XCTAssertEqual(e.method, .get)
        let q = Dictionary(uniqueKeysWithValues: e.query.map { ($0.name, $0.value ?? "") })
        XCTAssertEqual(q, ["userId": "u9", "reshared": "true", "limit": "20"])
    }

    // MARK: - State machine

    func testStartsNotReposted() {
        let s = RepostState()
        XCTAssertEqual(s.phase, .idle)
        XCTAssertFalse(s.isReposted)
    }

    func testTapRepostsThenTapAgainRemoves() {
        var s = RepostState()
        XCTAssertEqual(s.tap(), .add)
        XCTAssertTrue(s.isBusy)
        s.finish(.add, success: true)
        XCTAssertTrue(s.isReposted)
        XCTAssertEqual(s.tap(), .remove)
        s.finish(.remove, success: true)
        XCTAssertEqual(s.phase, .idle)
    }

    func testTapIsIgnoredWhileBusy() {
        var s = RepostState()
        _ = s.tap()
        XCTAssertNil(s.tap())
    }

    func testFailedAddReturnsToIdleWithMessage() {
        var s = RepostState()
        let a = s.tap()!
        s.finish(a, success: false, message: "nope")
        XCTAssertEqual(s.phase, .idle)
        XCTAssertEqual(s.errorMessage, "nope")
    }

    func testFailedRemoveStaysReposted() {
        var s = RepostState()
        let first = s.tap()!
        s.finish(first, success: true)
        let a = s.tap()!
        s.finish(a, success: false, message: "x")
        XCTAssertTrue(s.isReposted)
    }

    // MARK: - Rail button policy

    func testRailButtonIsHiddenOnOwnClipOnly() {
        XCTAssertFalse(RepostPolicy.showsRailButton(isOwnPost: true))
        XCTAssertTrue(RepostPolicy.showsRailButton(isOwnPost: false))
    }

    func testFailureMessageKeepsServerValidationSentence() {
        XCTAssertEqual(RepostPolicy.failureMessage(AppError.validation(message: "Bài này đã bị ẩn")), "Bài này đã bị ẩn")
    }

    func testFailureMessageForOtherErrorsIsGeneric() {
        let generic = NSLocalizedString("review.repost.failed", comment: "")
        XCTAssertEqual(RepostPolicy.failureMessage(AppError.offline), generic)
        XCTAssertEqual(RepostPolicy.failureMessage(AppError.authentication(reason: .unauthenticated)), generic)
        XCTAssertNotEqual(RepostPolicy.failureMessage(AppError.validation(message: "own_post")), "own_post")
    }

    // MARK: - Merge

    func testSharesTabIsDeduplicatedByIdOwnFirst() throws {
        let own = [try review("a"), try review("b")]
        let reposted = [try review("b"), try review("c")]
        let merged = RepostMerge.sharesTab(ownLinkOnly: own, reposted: reposted)
        XCTAssertEqual(merged.map(\.id), ["a", "b", "c"])
    }

    func testSharesTabWithNoReposts() throws {
        let own = [try review("a")]
        XCTAssertEqual(RepostMerge.sharesTab(ownLinkOnly: own, reposted: []).map(\.id), ["a"])
        XCTAssertEqual(RepostMerge.sharesTab(ownLinkOnly: [], reposted: own).map(\.id), ["a"])
    }

    // MARK: - Notifications

    func testSocialTypes() {
        for t in ["like", "follow", "comment", "share"] { XCTAssertTrue(NotificationSocial.isSocial(t), t) }
        for t in ["message", "deal", "system", ""] { XCTAssertFalse(NotificationSocial.isSocial(t), t) }
    }

    func testProfileActorId() {
        XCTAssertEqual(NotificationSocial.profileActorId(type: "share", actorId: "u1"), "u1")
        XCTAssertNil(NotificationSocial.profileActorId(type: "message", actorId: "u1"))
        XCTAssertNil(NotificationSocial.profileActorId(type: "like", actorId: nil))
        XCTAssertNil(NotificationSocial.profileActorId(type: "like", actorId: ""))
    }
}
