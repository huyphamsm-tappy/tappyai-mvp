package com.tappyai.app.reviews.data

import com.tappyai.core.network.NetworkResult

/** A pasted external clip (YouTube/TikTok/Facebook) attached to a review being composed.
 *  [thumbnailUrl] is best-effort (may be null when the provider exposes no poster frame). */
data class LinkAttachment(
    val sourceType: String,
    val sourceUrl: String,
    val thumbnailUrl: String?,
)

/** A clip uploaded through [VideoUploader]: its durable [mediaUrl], a poster [thumbnail] (may be null), its length. */
data class UploadedVideo(
    val mediaUrl: String,
    val thumbnail: String?,
    val durationSec: Double?,
)

/**
 * Abstraction over the Reviews backend. ViewModels depend on this, never on Retrofit/OkHttp or
 * the DTOs — every method returns already-mapped domain types wrapped in [NetworkResult] so the
 * caller branches on success/typed-error without touching raw exceptions.
 *
 * Only actions with an existing UI trigger are exposed. The backend also supports post-comment,
 * follow, media upload, delete/hide and watch-time telemetry, but the current (unchanged) UI has
 * no affordance to invoke them, so they're intentionally absent rather than added as dead code.
 */
interface ReviewsRepository {

    /**
     * One page of the feed (or a filtered slice when [userId]/[search] is set). Backend caps
     * [limit] at 20; end-of-feed is when the returned list size is < [limit].
     */
    suspend fun getFeed(
        page: Int,
        limit: Int,
        sort: String? = "latest",
        userId: String? = null,
        search: String? = null,
        following: Boolean = false,
        /** With [userId]: that user's REPOSTED posts (`reshared=true`) instead of their own. */
        reshared: Boolean = false,
    ): NetworkResult<List<Review>>

    /** Toggles like; returns the new liked state. Backend returns no count — caller adjusts locally. */
    suspend fun toggleLike(reviewId: String): NetworkResult<Boolean>

    /** Toggles save; returns the new saved state. */
    suspend fun toggleSave(reviewId: String): NetworkResult<Boolean>

    suspend fun getComments(reviewId: String): NetworkResult<List<ReviewComment>>

    /** Posts a comment on [reviewId] and returns the created comment (already mapped to domain)
     *  together with the review's updated comment count — see [PostedComment]. [parentId] replies
     *  to another comment (one-level thread); null posts a top-level comment. The backend enforces
     *  1–300 chars and rate-limits (10/min); a validation or rate-limit failure surfaces as a typed
     *  [NetworkResult.Error]. */
    suspend fun postComment(reviewId: String, body: String, parentId: String? = null): NetworkResult<PostedComment>

    /** Deletes one of the caller's own comments; returns the review's updated comment count. */
    suspend fun deleteComment(reviewId: String, commentId: String): NetworkResult<Int>

    /** The post's owner hides ([hidden] = true) or shows again a comment under their own post. */
    suspend fun setCommentHidden(commentId: String, hidden: Boolean): NetworkResult<Unit>

    /** Sets (or changes) the caller's single reaction ([reactionKey]) on [commentId]. One per user. */
    suspend fun setReaction(commentId: String, reactionKey: String): NetworkResult<Unit>

    /** Removes the caller's reaction from [commentId]. */
    suspend fun removeReaction(commentId: String): NetworkResult<Unit>

    suspend fun getUserProfile(userId: String): NetworkResult<ReviewProfile>

    /** Searches users by name (or exact email/phone) for the Explore "Users" search mode. */
    suspend fun searchUsers(query: String): NetworkResult<List<UserSearchResult>>

    /** Toggles follow on [userId] (POST /api/users/{id}/follow, no body). Returns the new following
     *  state. Caller adjusts the follower count locally (±1); the backend also returns the count. */
    suspend fun toggleFollow(userId: String): NetworkResult<Boolean>

    /** The Inbox: `GET /api/notifications` grouped the way the web groups it, plus the server's unread total. */
    suspend fun getNotifications(): NetworkResult<NotificationInbox>

    /** Marks every unread notification of the caller read (`POST /api/notifications/read`, no body). */
    suspend fun markAllNotificationsRead(): NetworkResult<Unit>

    /** Marks just [ids] read (`POST /api/notifications/read` `{ids}`); an empty list sends nothing (it would mean "all"). */
    suspend fun markNotificationsRead(ids: List<String>): NetworkResult<Unit>

    /** The people who like [reviewId] right now, newest first; [before] pages further back. */
    suspend fun getLikers(reviewId: String, before: String?): NetworkResult<LikersPage>

    /**
     * Uploads a single review photo (multipart `POST /api/reviews/upload`) and returns its public
     * Blob URL on success. [mimeType] must be a real image type; the backend re-sniffs the bytes
     * and rejects anything else (≤5MB). Callers collect the URLs and pass them to [createReview]
     * as [photos] — mirroring the web, where photo upload and review creation are two steps.
     */
    suspend fun uploadReviewPhoto(bytes: ByteArray, mimeType: String): NetworkResult<String>

    /**
     * Best-effort thumbnail URL for a pasted link, via GET /api/explore/oembed. Returns null when
     * the provider exposes none — never fatal; the review can post without a poster frame. YouTube
     * thumbnails are derived client-side and don't call this.
     */
    suspend fun getLinkThumbnail(url: String): NetworkResult<String?>

    /**
     * The platforms the backend accepts a video link from (`GET /api/config` →
     * `video.linkProviders`). The backend owns this list; the composer must not carry one of its
     * own, or Android silently offers a provider the backend will not serve.
     */
    suspend fun getLinkProviders(): NetworkResult<List<String>>

    /** [photos] carries public Blob URLs from [uploadReviewPhoto] (max 6, backend-capped).
     *  [link], when present, attaches an external clip (YouTube/TikTok/Facebook) — the web sends
     *  content_type='video', media_url=source_url, source_type, source_url and a best-effort thumb. */
    suspend fun createReview(
        placeId: String,
        placeName: String,
        body: String,
        rating: Int?,
        photos: List<String>? = null,
        link: LinkAttachment? = null,
        /** An uploaded clip (web: content_type 'video', media_url, thumbnail, source_type 'upload'). */
        video: UploadedVideo? = null,
        /**
         * An Explore-video asset (the new transcode pipeline) that is `ready`: the server owns the media URL/type/length.
         * When set, a failed result's [com.tappyai.core.network.NetworkError.Http.message] carries the server's `error`
         * code (`video_not_ready`, `video_in_use`, …) so the composer can say exactly why.
         */
        videoAssetId: String? = null,
        /**
         * 🚨 Success is NOT the same as published. The returned [ReviewModeration] is the safety
         * gate's outcome for this post: null when the gate is inactive, `PUBLISHED` when it went
         * live, and `RESTRICTED` with the author-facing wording when it did not. A caller that
         * treats [NetworkResult.Success] alone as "posted" is reintroducing the defect this
         * return type exists to prevent.
         */
    ): NetworkResult<ReviewModeration?>

    /**
     * The tapped review, if it was served by a previous feed/search/profile fetch. The detail
     * screen resolves its review from this in-memory cache (it never fetches). Returns null on a
     * cache miss (e.g. cold deep-link) — the caller shows an empty state.
     */
    fun getCachedReview(reviewId: String): Review?

    /** The caller's own reviews, including hidden ones — backs the My Reviews screen. */
    suspend fun getMine(): NetworkResult<List<Review>>

    /**
     * The caller's saved reviews (`GET /api/reviews/saved`), newest save first — the profile's
     * "Đã lưu" grid. Self-only: the server keys the list on the bearer, never on a user id, so
     * another creator's saves cannot be requested. Rows are reduced (no author, media or counts);
     * see [getReview] for the full row.
     */
    suspend fun getSaved(): NetworkResult<List<Review>>

    /** One review in full (`GET /api/reviews/{id}`), cached for [getCachedReview] on success. */
    suspend fun getReview(reviewId: String): NetworkResult<Review>

    /** Hides or unhides one of the caller's own reviews. */
    suspend fun setHidden(reviewId: String, hidden: Boolean): NetworkResult<Unit>

    /** Deletes one of the caller's own reviews. */
    suspend fun deleteReview(reviewId: String): NetworkResult<Unit>

    /** Records video watch analytics for [reviewId] (POST /api/reviews/{id}/interact). Fire-and-
     *  forget — callers ignore the result; a failure never affects playback. */
    suspend fun recordInteraction(reviewId: String, watchSeconds: Int, completionRate: Double): NetworkResult<Unit>
}
