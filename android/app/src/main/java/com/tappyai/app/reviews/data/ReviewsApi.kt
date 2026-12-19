package com.tappyai.app.reviews.data

import okhttp3.MultipartBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Multipart
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Part
import retrofit2.http.Path
import retrofit2.http.Query

/**
 * Retrofit contract for the Reviews backend. Built once from the shared [retrofit2.Retrofit]
 * (core:network's NetworkModule) so it reuses the singleton OkHttp client — meaning the
 * [com.tappyai.core.network.AuthInterceptor] automatically attaches `Authorization: Bearer …`
 * for these own-host calls, and the kotlinx.serialization converter handles JSON.
 *
 * Paths are relative (no leading `/`) so they resolve against the base URL's trailing slash.
 * suspend functions get coroutine cancellation for free: cancelling the calling scope cancels
 * the underlying HTTP call. Non-2xx responses throw retrofit2.HttpException, network failures
 * throw IOException — both mapped in one place by core:network's `safeApiCall`.
 */
interface ReviewsApi {

    /**
     * Main feed. Pagination is page+limit, zero-indexed; the response carries no total/cursor,
     * so end-of-feed is inferred when fewer than [limit] items come back.
     */
    @GET("api/reviews/feed")
    suspend fun getFeed(
        @Query("page") page: Int,
        @Query("limit") limit: Int,
        @Query("sort") sort: String? = null,
        @Query("userId") userId: String? = null,
        @Query("search") search: String? = null,
        // Only sent (as true) for the Following tab; null is omitted from the query string, matching
        // the web which appends `&following=true` only for that tab.
        @Query("following") following: Boolean? = null,
        // `reshared=true` with `userId`: the posts that user REPOSTED to their profile (omitted otherwise).
        @Query("reshared") reshared: Boolean? = null,
    ): FeedResponseDto

    @POST("api/reviews/{id}/like")
    suspend fun toggleLike(@Path("id") reviewId: String): LikeResponseDto

    @POST("api/reviews/{id}/save")
    suspend fun toggleSave(@Path("id") reviewId: String): SaveResponseDto

    @GET("api/reviews/{id}/comments")
    suspend fun getComments(
        @Path("id") reviewId: String,
        @Query("limit") limit: Int = 50,
    ): CommentsResponseDto

    @POST("api/reviews/{id}/comments")
    suspend fun postComment(
        @Path("id") reviewId: String,
        @Body body: PostCommentRequestDto,
    ): PostCommentResponseDto

    /** Deletes one of the caller's OWN comments (server enforces `user_id = auth.uid`).
     *  Mirrors the web's `DELETE /api/reviews/{id}/comments?commentId=`; returns {ok, count}. */
    @DELETE("api/reviews/{id}/comments")
    suspend fun deleteComment(
        @Path("id") reviewId: String,
        @Query("commentId") commentId: String,
    ): DeleteCommentResponseDto

    /** The POST's owner hides (`hidden = true`) or shows again (`false`) a comment under their own post.
     *  404 when the caller does not own the post; 409 `held_by_moderation` when the system hid it. */
    @POST("api/comments/{commentId}/hide")
    suspend fun hideComment(
        @Path("commentId") commentId: String,
        @Body body: HideCommentRequestDto,
    ): HideCommentResponseDto

    /** Sets (or changes) the caller's single reaction on a comment. One row per (comment, user)
     *  server-side, so a repeat with a different key just updates it. Web: POST /api/comments/{id}/reactions. */
    @POST("api/comments/{commentId}/reactions")
    suspend fun postReaction(
        @Path("commentId") commentId: String,
        @Body body: ReactionRequestDto,
    ): ReactionResponseDto

    /** Removes the caller's reaction from a comment (web: DELETE /api/comments/{id}/reactions). */
    @DELETE("api/comments/{commentId}/reactions")
    suspend fun deleteReaction(
        @Path("commentId") commentId: String,
    ): ReactionResponseDto

    @GET("api/users/{id}")
    suspend fun getUserProfile(@Path("id") userId: String): UserProfileDto

    /** Searches users by partial name (or exact email/phone) — mirrors the web's
     *  `GET /api/users/search?q=`. Min 2 chars server-side; each result includes the caller's
     *  follow state. 401 when signed out, 429 when rate-limited. */
    @GET("api/users/search")
    suspend fun searchUsers(@Query("q") query: String): UserSearchResponseDto

    /** Toggles follow on the target user (no request body). Insert-or-delete server-side; returns
     *  the new following state and the updated follower count. 400 on self-follow. */
    @POST("api/users/{id}/follow")
    suspend fun toggleFollow(@Path("id") userId: String): FollowResponseDto

    @GET("api/notifications")
    suspend fun getNotifications(): NotificationsResponseDto

    /** `GET /api/reviews/{id}/likes` — who likes this review RIGHT NOW (`review_likes`), newest
     *  first, paged with `before` (the last row's `created_at`). A public read, gated on the review. */
    @GET("api/reviews/{id}/likes")
    suspend fun getLikers(@Path("id") reviewId: String, @Query("before") before: String? = null): LikersResponseDto

    /** `POST /api/notifications/read` with no body marks EVERY unread row of the caller read —
     *  the Inbox's "Đánh dấu đã đọc". Scoped server-side to the bearer. */
    @POST("api/notifications/read")
    suspend fun markAllNotificationsRead(): MarkReadResponseDto

    /** `POST /api/notifications/read` with `{ "ids": [...] }` marks ONLY those rows read (iOS d48c5ff: `{id}` is an unknown key and the server reads it as mark-ALL). */
    @POST("api/notifications/read")
    suspend fun markNotificationsRead(@Body body: MarkReadRequestDto): MarkReadResponseDto

    @POST("api/reviews")
    suspend fun createReview(@Body body: CreateReviewRequestDto): CreateReviewResponseDto

    /**
     * Uploads ONE photo as multipart/form-data (part name `file`) and returns its public Blob URL.
     * Mirrors the web's `POST /api/reviews/upload`: one file per request, ≤5MB, and the server
     * re-sniffs the real image type by magic bytes (JPG/PNG/WebP/GIF) regardless of the client
     * MIME. Callers collect the returned URLs into [CreateReviewRequestDto.photos].
     */
    @Multipart
    @POST("api/reviews/upload")
    suspend fun uploadPhoto(@Part file: MultipartBody.Part): PhotoUploadResponseDto

    /**
     * Server-side oEmbed/OG proxy for a pasted link (TikTok/Facebook block direct client fetch).
     * Returns a best-effort thumbnail + title; fields are null/empty when the provider gives none.
     * YouTube needs no call — its thumbnail URL is derived from the video id client-side.
     */
    @GET("api/explore/oembed")
    suspend fun getOembed(@Query("url") url: String): OembedResponseDto

    /**
     * The backend-owned product config (public, no auth). The composer reads only
     * `video.linkProviders` — the list of platforms a user may import a video from, which the
     * backend owns so no client hardcodes a provider list of its own.
     */
    @GET("api/config")
    suspend fun getConfig(): ProductConfigDto

    /** The caller's own reviews, including hidden ones — see My Reviews. */
    @GET("api/reviews/mine")
    suspend fun getMine(): FeedResponseDto

    /**
     * The caller's saved (bookmarked) reviews — `review_saves` rows for the bearer's own user id,
     * newest save first, hidden/held posts filtered out, up to 100. Self-only by construction: the
     * route has no user parameter. The rows are REDUCED (id, place_name, body, photos, thumbnail,
     * content_type, created_at, saved_at): enough for a grid tile, not for the player — the pager
     * hydrates each through [getReview].
     */
    @GET("api/reviews/saved")
    suspend fun getSaved(): FeedResponseDto

    /**
     * One review in full (`GET /api/reviews/[id]`: author profile, media, counts, liked_by_me /
     * saved_by_me for the bearer). 404 when hidden, held or gone.
     */
    @GET("api/reviews/{id}")
    suspend fun getReview(@Path("id") reviewId: String): ReviewDto

    @PATCH("api/reviews/{id}")
    suspend fun setHidden(@Path("id") reviewId: String, @Body body: SetHiddenRequestDto): OkResponseDto

    /**
     * Records video watch analytics (auth-only; the backend silently ignores anonymous callers and
     * rate-limits 10/min). Fire-and-forget: the response is just {ok}. Mirrors the web's
     * behaviorTracker sendBeacon to the same endpoint.
     */
    @POST("api/reviews/{id}/interact")
    suspend fun recordInteraction(
        @Path("id") reviewId: String,
        @Body body: InteractRequestDto,
    ): OkResponseDto

    @DELETE("api/reviews/{id}")
    suspend fun deleteReview(@Path("id") reviewId: String): OkResponseDto
}
