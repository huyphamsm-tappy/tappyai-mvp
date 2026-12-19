import Foundation

/// "Đăng lại lên trang của tôi" (web `ShareSheet` profile row): the pure rules, kept apart from the views so they are unit-tested.

/// The two calls behind the row: `POST /api/reviews/{id}/share {"channel":"profile"}` reposts, `DELETE` of the same path removes it.
enum RepostRequests {
    static let channel = "profile"

    static func add(reviewId: String) -> Endpoint {
        let body = try? JSONSerialization.data(withJSONObject: ["channel": channel])
        return Endpoint(path: "/api/reviews/\(reviewId)/share", method: .post, body: body, requiresAuth: true)
    }

    static func remove(reviewId: String) -> Endpoint {
        Endpoint(path: "/api/reviews/\(reviewId)/share", method: .delete, requiresAuth: true)
    }

    /// `GET /api/reviews/feed?userId=&reshared=true&limit=20` — the posts that person reposted, same shape as the profile feed.
    static func resharedFeed(userId: String) -> Endpoint {
        Endpoint(path: "/api/reviews/feed", method: .get, query: [
            URLQueryItem(name: "userId", value: userId),
            URLQueryItem(name: "reshared", value: "true"),
            URLQueryItem(name: "limit", value: "20"),
        ])
    }
}

/// The row's state. It starts as `.idle` ("not reposted") every time the sheet opens, like the web.
struct RepostState: Equatable, Sendable {
    enum Phase: Equatable, Sendable { case idle, busy, reposted }
    private(set) var phase: Phase = .idle
    private(set) var errorMessage: String?

    /// A tap is ignored while a request is in flight; otherwise returns what to send.
    enum Action: Equatable, Sendable { case add, remove }
    mutating func tap() -> Action? {
        switch phase {
        case .busy: return nil
        case .idle:
            phase = .busy; errorMessage = nil
            return .add
        case .reposted:
            phase = .busy; errorMessage = nil
            return .remove
        }
    }

    /// `action` is what `tap()` returned. A failure puts the row back where it was.
    mutating func finish(_ action: Action, success: Bool, message: String? = nil) {
        guard phase == .busy else { return }
        if success {
            phase = action == .add ? .reposted : .idle
            errorMessage = nil
        } else {
            phase = action == .add ? .idle : .reposted
            errorMessage = message
        }
    }

    var isReposted: Bool { phase == .reposted }
    var isBusy: Bool { phase == .busy }
}

enum RepostPolicy {
    /// The one-tap repost button on a clip's action rail: never on the viewer's own clip (the server refuses it with `own_post`).
    static func showsRailButton(isOwnPost: Bool) -> Bool { !isOwnPost }

    /// What to tell the person when a repost / un-repost failed: the server's own sentence for a validation refusal
    /// (own post → its localized sentence), else the generic "sign in and try again".
    static func failureMessage(_ error: Error) -> String {
        if case AppError.validation(let m) = error {
            return m == "own_post" ? NSLocalizedString("review.repost.ownPost", comment: "") : m
        }
        return NSLocalizedString("review.repost.failed", comment: "")
    }
}

enum RepostMerge {
    /// The Shares tab of a profile: the person's own link-only posts plus the posts they reposted, one row per review id
    /// (first occurrence wins, own posts first).
    static func sharesTab(ownLinkOnly: [Review], reposted: [Review]) -> [Review] {
        var seen = Set<String>()
        var out: [Review] = []
        for r in ownLinkOnly + reposted where seen.insert(r.id).inserted { out.append(r) }
        return out
    }

    /// Reposted posts must not also show up in the Posts tab twice: the base feed is kept as is.
    static func dedupe(_ reviews: [Review]) -> [Review] {
        var seen = Set<String>()
        return reviews.filter { seen.insert($0.id).inserted }
    }
}

enum NotificationSocial {
    /// Types whose actor's avatar opens the actor's profile; a `share` renders like a like.
    static let types: Set<String> = ["like", "follow", "comment", "share"]

    static func isSocial(_ type: String) -> Bool { types.contains(type) }

    /// The actor id to open, or nil when the row is not social / has no usable actor.
    static func profileActorId(type: String, actorId: String?) -> String? {
        guard isSocial(type), let id = actorId, !id.isEmpty else { return nil }
        return id
    }
}
