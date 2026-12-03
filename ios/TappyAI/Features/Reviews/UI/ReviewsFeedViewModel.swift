import Foundation
import Combine

@MainActor
final class ReviewsFeedViewModel: AppObservableObject {
    @AppPublished var reviews: [Review] = []
    @AppPublished var activeTab: FeedTab = .forYou
    @AppPublished var isLoading = false
    @AppPublished var isLoadingMore = false
    @AppPublished var error: AppError?
    @AppPublished var activeIndex: Int = 0
    @AppPublished var commentReviewId: String?
    @AppPublished var comments: [ReviewComment] = []
    @AppPublished var commentCount: Int = 0
    @AppPublished var isLoadingComments = false
    @AppPublished var commentText = ""
    @AppPublished var isPostingComment = false
    @AppPublished var commentError: String?
    /// The comment the next post replies to (Web: one level of thread), nil = a new top-level comment.
    @AppPublished var replyingTo: ReviewComment?
    @AppPublished var shareReviewId: String?
    @AppPublished var menuReviewId: String?

    let service: ReviewsService
    private let session: SessionStore
    private var page = 0
    private var hasMore = true
    private var feedTask: Task<Void, Never>?
    private let log = AppLogger.reviews

    var isAuthenticated: Bool { session.state.isAuthenticated }
    var currentUserId: String? { session.userId }

    init(service: ReviewsService, session: SessionStore) {
        self.service = service
        self.session = session
    }

    /// A fixed list opened at one post (a profile's clips): no network feed, no further pages.
    func seed(_ posts: [Review], start: Int) {
        reviews = posts
        hasMore = false
        activeIndex = max(0, min(start, max(0, posts.count - 1)))
    }

    // MARK: - Feed loading

    func loadFeed() async {
        guard !isLoading else { return }
        isLoading = true
        error = nil
        page = 0
        hasMore = true

        do {
            let response = try await service.fetchFeed(
                page: 0,
                sort: feedSort,
                following: activeTab == .following
            )
            reviews = response.reviews
            hasMore = response.reviews.count >= response.limit
            page = 1
            activeIndex = 0
        } catch {
            self.error = error as? AppError ?? .unexpected(message: error.localizedDescription)
            log.error("feed load failed: \(error)")
        }
        isLoading = false
    }

    func loadMore() async {
        guard !isLoadingMore, hasMore, !isLoading else { return }
        isLoadingMore = true

        do {
            let response = try await service.fetchFeed(
                page: page,
                sort: feedSort,
                following: activeTab == .following
            )
            reviews.append(contentsOf: response.reviews)
            hasMore = response.reviews.count >= response.limit
            page += 1
        } catch {
            log.error("feed load more failed: \(error)")
        }
        isLoadingMore = false
    }

    func refresh() async {
        page = 0
        hasMore = true
        error = nil

        do {
            let response = try await service.fetchFeed(
                page: 0,
                sort: feedSort,
                following: activeTab == .following
            )
            reviews = response.reviews
            hasMore = response.reviews.count >= response.limit
            page = 1
            activeIndex = 0
        } catch {
            log.error("feed refresh failed: \(error)")
        }
    }

    func switchTab(_ tab: FeedTab) {
        guard tab != activeTab else { return }
        activeTab = tab
        reviews = []
        activeIndex = 0
        isLoading = false
        feedTask?.cancel()
        feedTask = Task { await loadFeed() }
    }

    private var feedSort: FeedSort {
        switch activeTab {
        case .forYou: return .trending
        case .following, .latest: return .latest
        }
    }

    // MARK: - Like (optimistic, matches Web double-tap + rail behavior)

    /// 03/11: a second tap while the first request is out sent a second toggle (like then unlike), and a failed one rolled back to a stale value.
    private var reactionBusy: Set<String> = []

    func toggleLike(reviewId: String) {
        guard let idx = reviews.firstIndex(where: { $0.id == reviewId }), reactionBusy.insert("like:" + reviewId).inserted else { return }
        let wasLiked = reviews[idx].likedByMe
        let oldCount = reviews[idx].likeCount
        reviews[idx].likedByMe = !wasLiked
        reviews[idx].likeCount = max(0, oldCount + (wasLiked ? -1 : 1))

        Task {
            defer { reactionBusy.remove("like:" + reviewId) }
            do {
                let result = try await service.toggleLike(reviewId: reviewId)
                if let i = reviews.firstIndex(where: { $0.id == reviewId }) {
                    reviews[i].likedByMe = result.liked
                }
            } catch {
                if let i = reviews.firstIndex(where: { $0.id == reviewId }) {
                    reviews[i].likedByMe = wasLiked
                    reviews[i].likeCount = oldCount
                }
                log.error("like failed: \(error)")
            }
        }
    }

    func doubleTapLike(reviewId: String) {
        guard let idx = reviews.firstIndex(where: { $0.id == reviewId }) else { return }
        if reviews[idx].likedByMe { return }
        guard reactionBusy.insert("like:" + reviewId).inserted else { return }
        let oldCount = reviews[idx].likeCount
        reviews[idx].likedByMe = true
        reviews[idx].likeCount = oldCount + 1

        Task {
            defer { reactionBusy.remove("like:" + reviewId) }
            do {
                let result = try await service.toggleLike(reviewId: reviewId)
                if let i = reviews.firstIndex(where: { $0.id == reviewId }) {
                    reviews[i].likedByMe = result.liked
                }
            } catch {
                if let i = reviews.firstIndex(where: { $0.id == reviewId }) {
                    reviews[i].likedByMe = false
                    reviews[i].likeCount = oldCount
                }
            }
        }
    }

    // MARK: - Save (optimistic)

    func toggleSave(reviewId: String) {
        guard let idx = reviews.firstIndex(where: { $0.id == reviewId }), reactionBusy.insert("save:" + reviewId).inserted else { return }
        let wasSaved = reviews[idx].savedByMe
        let oldCount = reviews[idx].saveCount
        reviews[idx].savedByMe = !wasSaved
        reviews[idx].saveCount = max(0, oldCount + (wasSaved ? -1 : 1))

        Task {
            defer { reactionBusy.remove("save:" + reviewId) }
            do {
                let result = try await service.toggleSave(reviewId: reviewId)
                if let i = reviews.firstIndex(where: { $0.id == reviewId }) {
                    reviews[i].savedByMe = result.saved
                }
            } catch {
                if let i = reviews.firstIndex(where: { $0.id == reviewId }) {
                    reviews[i].savedByMe = wasSaved
                    reviews[i].saveCount = oldCount
                }
                log.error("save failed: \(error)")
            }
        }
    }

    // MARK: - Comments

    func openComments(reviewId: String) {
        commentReviewId = reviewId
        comments = []
        commentCount = 0
        commentText = ""
        commentError = nil
        replyingTo = nil
        Task { await loadComments(reviewId: reviewId) }
    }

    func closeComments() {
        commentReviewId = nil
    }

    func loadComments(reviewId: String) async {
        isLoadingComments = true
        commentError = nil
        do {
            let response = try await service.fetchComments(reviewId: reviewId)
            comments = response.comments
            commentCount = response.count
        } catch {
            commentError = NSLocalizedString("review.comments.error.load", comment: "")
            log.error("comments load failed: \(error)")
        }
        isLoadingComments = false
    }

    func postComment() {
        guard let reviewId = commentReviewId else { return }
        let body = commentText.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !body.isEmpty, body.count <= 300, !isPostingComment else { return }
        isPostingComment = true
        commentError = nil
        let savedText = commentText
        let parent = replyingTo
        commentText = ""

        Task {
            do {
                let response = try await service.postComment(reviewId: reviewId, body: body, parentId: parent.map(CommentActions.parentId(forReplyingTo:)))
                replyingTo = nil
                comments.append(response.comment)
                commentCount = response.count
                if let idx = reviews.firstIndex(where: { $0.id == reviewId }) {
                    reviews[idx].commentCount = response.count
                }
            } catch {
                commentText = savedText
                commentError = ServerSentence.of(error, else: NSLocalizedString("review.comments.error.post", comment: ""))
                log.error("post comment failed: \(error)")
            }
            isPostingComment = false
        }
    }

    /// Picks (or takes back) `reaction` on a comment: shown at once, undone if the server refuses.
    func react(to comment: ReviewComment, with reaction: CommentReaction) {
        guard let idx = comments.firstIndex(where: { $0.id == comment.id }) else { return }
        let before = comments[idx]
        comments[idx] = CommentActions.applying(reaction, to: before)
        let result = CommentActions.resulting(reaction, on: before)
        Task {
            do { try await service.setCommentReaction(commentId: comment.id, reaction: result) } catch {
                if let i = comments.firstIndex(where: { $0.id == comment.id }) { comments[i] = before }
                log.error("comment reaction failed: \(error)")
            }
        }
    }

    /// True when the signed-in person owns the post whose comments are open, so they may hide a comment under it.
    var isPostOwner: Bool {
        guard let me = currentUserId, let reviewId = commentReviewId,
              let owner = reviews.first(where: { $0.id == reviewId })?.userId else { return false }
        return me == owner
    }

    /// The post's owner hides (or shows again) a comment: shown at once, undone if the server refuses (404 not the owner, 409 held by moderation).
    func setCommentHidden(_ comment: ReviewComment, hidden: Bool) {
        guard let idx = comments.firstIndex(where: { $0.id == comment.id }) else { return }
        let before = comments[idx]
        comments[idx] = CommentActions.settingHidden(hidden, on: before)
        Task {
            do { try await service.setCommentHidden(commentId: comment.id, hidden: hidden) } catch {
                if let i = comments.firstIndex(where: { $0.id == comment.id }) { comments[i] = before }
                log.error("hide comment failed: \(error)")
            }
        }
    }

    func deleteComment(commentId: String) {
        guard let reviewId = commentReviewId else { return }
        Task {
            do {
                let response = try await service.deleteComment(reviewId: reviewId, commentId: commentId)
                comments = CommentActions.removing(commentId, from: comments)
                commentCount = response.count
                if let idx = reviews.firstIndex(where: { $0.id == reviewId }) {
                    reviews[idx].commentCount = response.count
                }
            } catch {
                log.error("delete comment failed: \(error)")
            }
        }
    }

    // MARK: - Follow

    /// Creators the viewer followed in this session, from the server's answer to each tap.
    @AppPublished var followedAuthors: Set<String> = []

    func toggleFollow(userId: String) {
        Task {
            do {
                let answer = try await service.toggleFollow(userId: userId)
                if answer.following { followedAuthors.insert(userId) } else { followedAuthors.remove(userId) }
            } catch {
                log.error("follow failed: \(error)")
            }
        }
    }

    // MARK: - Share

    func openShare(reviewId: String) {
        shareReviewId = reviewId
    }

    func closeShare() {
        shareReviewId = nil
    }

    // MARK: - Delete / Hide (own-post menu)

    func deleteReview(reviewId: String) {
        Task {
            do {
                try await service.deleteReview(reviewId: reviewId)
                reviews.removeAll { $0.id == reviewId }
                if activeIndex >= reviews.count { activeIndex = max(0, reviews.count - 1) }
            } catch {
                log.error("delete review failed: \(error)")
            }
        }
    }

    func hideReview(reviewId: String) {
        Task {
            do {
                try await service.hideReview(reviewId: reviewId, hidden: true)
                reviews.removeAll { $0.id == reviewId }
                if activeIndex >= reviews.count { activeIndex = max(0, reviews.count - 1) }
            } catch {
                log.error("hide review failed: \(error)")
            }
        }
    }

    /// Drops posts by people the viewer has blocked (App Store 1.2). The server already hides them from
    /// the next fetch; this makes the feed on screen agree straight away.
    func dropAuthors(_ blocked: Set<String>) {
        guard !blocked.isEmpty, reviews.contains(where: { blocked.contains($0.userId ?? "") }) else { return }
        reviews.removeAll { blocked.contains($0.userId ?? "") }
        if activeIndex >= reviews.count { activeIndex = max(0, reviews.count - 1) }
    }

    /// A post the person just reported leaves their feed straight away.
    func dropReviews(_ ids: Set<String>) {
        guard !ids.isEmpty, reviews.contains(where: { ids.contains($0.id) }) else { return }
        reviews.removeAll { ids.contains($0.id) }
        if activeIndex >= reviews.count { activeIndex = max(0, reviews.count - 1) }
    }

    // MARK: - Report (someone else's post)

    /// Set when a report finishes; the feed shows it as an alert, then clears it.
    @AppPublished var reportOutcome: ReviewReportOutcome?

    func reportReview(reviewId: String, reason: ReviewReportReason) {
        Task {
            let result: Result<ReviewReportResponse, Error>
            do { result = .success(try await service.reportReview(reviewId: reviewId, reason: reason)) }
            catch {
                result = .failure(error)
                log.error("report review failed: \(error)")
            }
            reportOutcome = ReviewReportOutcome.from(result)
        }
    }

    // MARK: - Interact (watch-time signal)

    func interact(reviewId: String, watchSeconds: Int, completionRate: Double) async {
        await service.interact(reviewId: reviewId, watchSeconds: watchSeconds, completionRate: completionRate)
    }

    // MARK: - Infinite scroll check

    func checkLoadMore(currentIndex: Int) {
        let threshold = reviews.count - 3
        if currentIndex >= threshold {
            Task { await loadMore() }
        }
    }
}
