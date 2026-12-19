import Foundation

struct ReviewsService: Sendable {
    private let api: APIClient

    init(api: APIClient) {
        self.api = api
    }

    // MARK: - Feed

    func fetchFeed(page: Int, sort: FeedSort, following: Bool, city: String? = nil) async throws -> FeedResponse {
        var query: [URLQueryItem] = [
            URLQueryItem(name: "page", value: "\(page)"),
            URLQueryItem(name: "limit", value: "12"),
            URLQueryItem(name: "sort", value: sort.rawValue),
        ]
        if following {
            query.append(URLQueryItem(name: "following", value: "true"))
        }
        if let city, !city.isEmpty {
            query.append(URLQueryItem(name: "city", value: city))
        }
        let endpoint = Endpoint(
            path: "/api/reviews/feed",
            method: .get,
            query: query,
            requiresAuth: following
        )
        return try await api.send(endpoint, as: FeedResponse.self)
    }

    // MARK: - Post search

    /// `GET /api/reviews/feed?search=&limit=20` — the web's Explore search (place, text and hashtags).
    /// Two characters minimum, as for people. A `#` typed in front of a hashtag is not part of the word.
    func searchPosts(query: String) async throws -> [Review] {
        let trimmed = query.trimmingCharacters(in: .whitespacesAndNewlines)
        let term = trimmed.hasPrefix("#") ? String(trimmed.dropFirst()) : trimmed
        guard term.count >= 2 else { return [] }
        let endpoint = Endpoint(
            path: "/api/reviews/feed",
            method: .get,
            query: [URLQueryItem(name: "search", value: term), URLQueryItem(name: "limit", value: "20")]
        )
        return try await api.send(endpoint, as: FeedResponse.self).reviews
    }

    // MARK: - People search

    /// `GET /api/users/search?q=` — the people search Web and Android both have and iOS did not.
    ///
    /// The server enforces a 2-character minimum and returns an empty list below it; that check is
    /// mirrored here so a one-character query costs nothing rather than a round trip that can only
    /// come back empty. `requiresAuth` because `is_following` is computed for the CALLER — an
    /// anonymous request would get a result set whose follow state is meaningless.
    func searchUsers(query: String) async throws -> [UserSearchResult] {
        let trimmed = query.trimmingCharacters(in: .whitespacesAndNewlines)
        guard trimmed.count >= 2 else { return [] }
        let endpoint = Endpoint(
            path: "/api/users/search",
            method: .get,
            query: [URLQueryItem(name: "q", value: trimmed)],
            requiresAuth: true
        )
        return try await api.send(endpoint, as: UserSearchResponse.self).users
    }

    // MARK: - The author's own posts

    /// `GET /api/reviews/mine` — every post this user has made, INCLUDING ones they hid and ones
    /// the safety gate did not publish.
    ///
    /// A separate endpoint from the feed, not a feed parameter, and the difference matters:
    /// `/api/reviews/feed?userId=` excludes hidden rows even for their owner, so it can never be
    /// the author's own view. This route is self-scoped server-side from the verified session, so
    /// there is no caller-supplied id to get wrong.
    ///
    /// 🚨 This is the ONLY endpoint that returns `Review.moderation` for every row, which is what
    /// tells an author WHY a post of theirs is not public. Without it the composer's one-time
    /// notice is the only place they are ever told, and it is gone as soon as it is dismissed.
    ///
    /// Decoded as `ReviewListResponse`, not `FeedResponse`: the route sends `{ reviews }` with no
    /// `page`/`limit`, and the feed shape declares both required — see `ReviewListResponse`.
    func fetchMyReviews() async throws -> ReviewListResponse {
        let endpoint = Endpoint(path: "/api/reviews/mine", method: .get, requiresAuth: true)
        return try await api.send(endpoint, as: ReviewListResponse.self)
    }

    // MARK: - The bearer's own collections (`OwnCollection`)

    /// `GET /api/reviews/liked` — the posts this account has liked, newest like first.
    ///
    /// The same shape, gate and cap as `/saved`: the bearer's own likes only (no user parameter),
    /// hidden and held posts filtered out server-side, unservable media stripped, 100 at most.
    func fetchLikedReviews() async throws -> CollectionReviewListResponse {
        let endpoint = Endpoint(path: "/api/reviews/liked", method: .get, requiresAuth: true)
        return try await api.send(endpoint, as: CollectionReviewListResponse.self)
    }

    /// `GET /api/reviews/saved` — the posts this account has saved, newest save first.
    func fetchSavedReviews() async throws -> CollectionReviewListResponse {
        let endpoint = Endpoint(path: "/api/reviews/saved", method: .get, requiresAuth: true)
        return try await api.send(endpoint, as: CollectionReviewListResponse.self)
    }

    /// `GET /api/reviews/shared` — the posts this account has shared (`review_shares`), one per
    /// post with its latest share first; the route collapses the history rows.
    func fetchSharedReviews() async throws -> CollectionReviewListResponse {
        let endpoint = Endpoint(path: "/api/reviews/shared", method: .get, requiresAuth: true)
        return try await api.send(endpoint, as: CollectionReviewListResponse.self)
    }

    // MARK: - Single review

    /// `GET /api/reviews/{id}` — one review, by id.
    ///
    /// 🔑 A REQUEST, not a cache read. Android's detail screen serves the review out of the
    /// in-memory cache the feed populated, and its own comment says why: at the time, "the backend
    /// has no single review GET". That works only when the review was already on screen — open a
    /// SHARED link, which is the entire reason a detail page exists, and there is nothing cached
    /// to show. The endpoint now exists, so this screen resolves from a cold start.
    ///
    /// `requiresAuth: false` — a review detail is a public page and must open for a signed-out
    /// visitor following a shared link. The auth interceptor still attaches a token when there is
    /// one, which is what makes `likedByMe`/`savedByMe` correct for the person reading.
    func fetchReview(id: String) async throws -> Review {
        let endpoint = Endpoint(path: "/api/reviews/\(id)", method: .get)
        return try await api.send(endpoint, as: Review.self)
    }

    // MARK: - Public profile

    /// `GET /api/users/{id}` — someone else's public profile header.
    func fetchUserProfile(userId: String) async throws -> PublicUserProfile {
        let endpoint = Endpoint(path: "/api/users/\(userId)", method: .get)
        return try await api.send(endpoint, as: PublicUserProfile.self)
    }

    /// `GET /api/reviews/feed?userId=` — that person's public posts.
    ///
    /// 🚨 Deliberately NOT `fetchMyReviews`, even when the id is the caller's own. This feed
    /// excludes hidden and unpublished rows for every viewer including the author, which is what
    /// makes it the PUBLIC grid. The author's complete list, with the safety-gate reasons, is
    /// `MyPostsView`.
    func fetchUserReviews(userId: String, page: Int) async throws -> FeedResponse {
        let endpoint = Endpoint(
            path: "/api/reviews/feed",
            method: .get,
            query: [
                URLQueryItem(name: "userId", value: userId),
                URLQueryItem(name: "page", value: "\(page)"),
                URLQueryItem(name: "limit", value: "12"),
                URLQueryItem(name: "sort", value: FeedSort.latest.rawValue),
            ]
        )
        return try await api.send(endpoint, as: FeedResponse.self)
    }

    // MARK: - Like toggle

    func toggleLike(reviewId: String) async throws -> LikeResponse {
        let endpoint = Endpoint(
            path: "/api/reviews/\(reviewId)/like",
            method: .post,
            requiresAuth: true
        )
        return try await api.send(endpoint, as: LikeResponse.self)
    }

    // MARK: - Who likes it

    /// `GET /api/reviews/{id}/likes` — the people who like the post right now (public read: a name
    /// and a picture only). `before` is the previous page's `next_cursor`.
    func fetchLikers(reviewId: String, before: String? = nil) async throws -> LikersPage {
        guard DeepLinkHandler.isSafeId(reviewId) else { throw AppError.validation(message: "invalid review id") }
        let query = before.map { [URLQueryItem(name: "before", value: $0)] } ?? []
        let endpoint = Endpoint(path: "/api/reviews/\(reviewId)/likes", query: query)
        return try await api.send(endpoint, as: LikersPage.self)
    }

    // MARK: - Save toggle

    func toggleSave(reviewId: String) async throws -> SaveResponse {
        let endpoint = Endpoint(
            path: "/api/reviews/\(reviewId)/save",
            method: .post,
            requiresAuth: true
        )
        return try await api.send(endpoint, as: SaveResponse.self)
    }

    // MARK: - Comments

    func fetchComments(reviewId: String, limit: Int = 30) async throws -> CommentsResponse {
        let endpoint = Endpoint(
            path: "/api/reviews/\(reviewId)/comments",
            method: .get,
            query: [URLQueryItem(name: "limit", value: "\(limit)")],
            requiresAuth: false
        )
        return try await api.send(endpoint, as: CommentsResponse.self)
    }

    func postComment(reviewId: String, body: String, parentId: String? = nil) async throws -> PostCommentResponse {
        var fields: [String: String] = ["body": body]
        if let parentId, !parentId.isEmpty { fields["parentId"] = parentId }   // Web: a reply carries `parentId`
        let payload = try JSONSerialization.data(withJSONObject: fields)
        let endpoint = Endpoint(
            path: "/api/reviews/\(reviewId)/comments",
            method: .post,
            body: payload,
            requiresAuth: true
        )
        return try await api.send(endpoint, as: PostCommentResponse.self)
    }

    /// `POST /api/comments/{id}/reactions {reaction}` sets or changes the caller's one reaction; `DELETE` removes it.
    func setCommentReaction(commentId: String, reaction: CommentReaction?) async throws {
        let endpoint: Endpoint
        if let reaction {
            let payload = try JSONSerialization.data(withJSONObject: ["reaction": reaction.rawValue])
            endpoint = Endpoint(path: "/api/comments/\(commentId)/reactions", method: .post, body: payload, requiresAuth: true)
        } else {
            endpoint = Endpoint(path: "/api/comments/\(commentId)/reactions", method: .delete, requiresAuth: true)
        }
        _ = try await api.send(endpoint)
    }

    /// `POST /api/comments/{id}/hide {hidden}`: the post's owner hides (or shows again) a comment under their own post.
    /// 404 when the caller is not the owner; 409 `held_by_moderation` when showing again a comment hidden by reports or a moderator.
    func setCommentHidden(commentId: String, hidden: Bool) async throws {
        let payload = try JSONSerialization.data(withJSONObject: ["hidden": hidden])
        let endpoint = Endpoint(path: "/api/comments/\(commentId)/hide", method: .post, body: payload, requiresAuth: true)
        _ = try await api.send(endpoint)
    }

    func deleteComment(reviewId: String, commentId: String) async throws -> DeleteCommentResponse {
        let endpoint = Endpoint(
            path: "/api/reviews/\(reviewId)/comments",
            method: .delete,
            query: [URLQueryItem(name: "commentId", value: commentId)],
            requiresAuth: true
        )
        return try await api.send(endpoint, as: DeleteCommentResponse.self)
    }

    // MARK: - Follow toggle

    func toggleFollow(userId: String) async throws -> FollowResponse {
        let endpoint = Endpoint(
            path: "/api/users/\(userId)/follow",
            method: .post,
            requiresAuth: true
        )
        return try await api.send(endpoint, as: FollowResponse.self)
    }

    // MARK: - Share history

    /// `POST /api/reviews/{id}/share {"channel": …}` — records ONE completed share (the "Đã chia sẻ"
    /// history). Called only after the share really happened, never when the sheet merely opens.
    /// The channel must match `^[a-z0-9][a-z0-9._:-]{0,63}$`: "copy", "native", "ios:<activity type>".
    /// Best effort: the share already succeeded, so a failure here is not surfaced.
    func recordShare(reviewId: String, channel: String) async {
        let safe = String(channel.lowercased().unicodeScalars.map { c -> Character in
            let ok = (c.value >= 97 && c.value <= 122) || (c.value >= 48 && c.value <= 57) || ".:_-".unicodeScalars.contains(c)
            return ok ? Character(c) : "-"
        }.prefix(64))
        guard let first = safe.first, first.isLetter || first.isNumber,
              let body = try? JSONSerialization.data(withJSONObject: ["channel": safe]) else { return }
        let endpoint = Endpoint(path: "/api/reviews/\(reviewId)/share", method: .post, body: body, requiresAuth: true)
        _ = try? await api.send(endpoint)
    }

    /// Repost to my profile (`channel: "profile"`). Throws on refusal: `.validation("own_post"…)` for one's own post, auth errors signed out.
    func repost(reviewId: String) async throws {
        _ = try await api.send(RepostRequests.add(reviewId: reviewId))
    }

    func removeRepost(reviewId: String) async throws {
        _ = try await api.send(RepostRequests.remove(reviewId: reviewId))
    }

    /// The posts a person reposted. Never throws: a failure is an empty list so the profile still loads.
    func fetchResharedReviews(userId: String) async -> [Review] {
        let feed = try? await api.send(RepostRequests.resharedFeed(userId: userId), as: FeedResponse.self)
        return feed?.reviews ?? []
    }

    // MARK: - Report review

    /// `POST /api/reviews/{id}/report {"reason": …}` — account session required.
    func reportReview(reviewId: String, reason: ReviewReportReason) async throws -> ReviewReportResponse {
        let body = try JSONSerialization.data(withJSONObject: ["reason": reason.rawValue])
        let endpoint = Endpoint(
            path: "/api/reviews/\(reviewId)/report",
            method: .post,
            body: body,
            requiresAuth: true
        )
        return try await api.send(endpoint, as: ReviewReportResponse.self)
    }

    // MARK: - Delete review

    func deleteReview(reviewId: String) async throws {
        let endpoint = Endpoint(
            path: "/api/reviews/\(reviewId)",
            method: .delete,
            requiresAuth: true
        )
        _ = try await api.send(endpoint)
    }

    // MARK: - Interact (watch-time signal, non-blocking)

    func interact(reviewId: String, watchSeconds: Int, completionRate: Double) async {
        let payload: [String: Any] = [
            "watch_seconds": watchSeconds,
            "completion_rate": completionRate
        ]
        guard let body = try? JSONSerialization.data(withJSONObject: payload) else { return }
        let endpoint = Endpoint(
            path: "/api/reviews/\(reviewId)/interact",
            method: .post,
            body: body,
            requiresAuth: false
        )
        _ = try? await api.send(endpoint)
    }

    // MARK: - Hide review

    func hideReview(reviewId: String, hidden: Bool) async throws {
        let payload = try JSONSerialization.data(withJSONObject: ["is_hidden": hidden])
        let endpoint = Endpoint(
            path: "/api/reviews/\(reviewId)",
            method: .patch,
            body: payload,
            requiresAuth: true
        )
        _ = try await api.send(endpoint)
    }
}
