package com.tappyai.app.reviews.ui

import com.tappyai.app.profile.data.ProfileCollectionsRepository
import com.tappyai.app.reviews.data.Review
import com.tappyai.app.reviews.data.ReviewGroupedNotification
import com.tappyai.app.reviews.data.SEED_REVIEWS
import com.tappyai.app.reviews.data.NotificationActor
import com.tappyai.app.reviews.data.isSocialNotificationType
import com.tappyai.core.network.NetworkError
import com.tappyai.core.network.NetworkResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * "Repost to my profile" (2026-12-15, web parity): the sheet row's state machine, the request it
 * builds, the "Chia sẻ" merge and which notification types are social.
 */
class RepostToProfileTest {

    private class FakeRepo(var next: NetworkResult<Unit> = NetworkResult.Success(Unit)) : ProfileCollectionsRepository {
        val calls = mutableListOf<String>()
        override suspend fun getLiked(): NetworkResult<List<Review>> = NetworkResult.Success(emptyList())
        override suspend fun getShared(): NetworkResult<List<Review>> = NetworkResult.Success(emptyList())
        override suspend fun recordShare(reviewId: String, channel: String): NetworkResult<Unit> = NetworkResult.Success(Unit)
        override suspend fun repostToProfile(reviewId: String): NetworkResult<Unit> { calls += "POST $reviewId"; return next }
        override suspend fun removeRepost(reviewId: String): NetworkResult<Unit> { calls += "DELETE $reviewId"; return next }
    }

    @Test
    fun `the sheet starts not reposted, a tap adds, a second tap removes, a busy row ignores taps`() {
        val s0 = RepostState()
        assertFalse(s0.reposted)
        assertEquals(RepostAction.Add, RepostMachine.actionFor(s0))
        val repo = FakeRepo()
        val s1 = runBlocking { RepostMachine.perform(repo, "r1", s0) }
        assertTrue(s1.reposted); assertFalse(s1.busy); assertFalse(s1.failed)
        assertEquals(RepostAction.Remove, RepostMachine.actionFor(s1))
        val s2 = runBlocking { RepostMachine.perform(repo, "r1", s1) }
        assertFalse(s2.reposted)
        assertEquals(listOf("POST r1", "DELETE r1"), repo.calls)
        assertNull(RepostMachine.actionFor(RepostMachine.begin(s0)))
        assertEquals(s0.copy(busy = true), RepostMachine.begin(s0))
        val ignored = runBlocking { RepostMachine.perform(repo, "r1", RepostMachine.begin(s0)) }
        assertTrue(ignored.busy)
        assertEquals("no extra request while busy", 2, repo.calls.size)
    }

    @Test
    fun `a failure keeps the row where it was and carries the server message, else the generic sentence`() {
        val own = NetworkError.Http(400, "Bad Request", serverCode = "own_post", serverMessage = "  Bạn không thể đăng lại bài của chính mình.  ")
        val repo = FakeRepo(NetworkResult.Error(own))
        val s = runBlocking { RepostMachine.perform(repo, "r1", RepostState()) }
        assertFalse(s.reposted); assertFalse(s.busy); assertTrue(s.failed)
        assertEquals("Bạn không thể đăng lại bài của chính mình.", s.errorMessage)
        val signedOut = runBlocking { RepostMachine.perform(FakeRepo(NetworkResult.Error(NetworkError.Http(401, "Unauthorized"))), "r1", RepostState()) }
        assertTrue(signedOut.failed); assertNull(signedOut.errorMessage)
        // A failed REMOVE keeps the row "reposted".
        val removeFailed = runBlocking { RepostMachine.perform(FakeRepo(NetworkResult.Error(NetworkError.Timeout)), "r1", RepostState(reposted = true)) }
        assertTrue(removeFailed.reposted); assertTrue(removeFailed.failed)
        // The next attempt clears the error.
        assertFalse(RepostMachine.begin(removeFailed).failed)
        assertNull(RepostMachine.serverMessageOf(NetworkError.Http(400, "x", serverMessage = "   ")))
    }

    private fun review(id: String, place: String) = SEED_REVIEWS.first().copy(id = id, placeName = place)

    @Test
    fun `shares are the own link-only posts then the reposts, one row per review id, real-place posts stay in posts`() {
        val own = review("a", "Chia sẻ")
        val place = review("p", "Phở Thìn")
        val repostedDup = review("a", "Chia sẻ")
        val reposted1 = review("x", "Quán Ngon")
        val reposted2 = review("y", "Chia sẻ")
        val split = splitVisitorPosts(listOf(own, place), listOf(repostedDup, reposted1, reposted2))
        assertEquals(listOf("p"), split.posts.map { it.id })
        assertEquals(listOf("a", "x", "y"), split.shares.map { it.id })
        assertEquals(CreatorProfileTab.Posts, split.initialTab)
        assertEquals(listOf("a"), mergeShares(listOf(own), listOf(repostedDup)).map { it.id })
        // Without reposts the old behaviour is unchanged.
        assertEquals(listOf("a"), splitVisitorPosts(listOf(own, place)).shares.map { it.id })
        // Only reposts, no real-place posts: opens on "Chia sẻ".
        val onlyReposts = splitVisitorPosts(emptyList(), listOf(reposted1))
        assertEquals(listOf("x"), onlyReposts.shares.map { it.id })
        assertEquals(CreatorProfileTab.Shared, onlyReposts.initialTab)
    }

    @Test
    fun `like follow comment and share are the social types - a share with an actor renders like a like`() {
        for (t in listOf("like", "follow", "comment", "share")) assertTrue(t, isSocialNotificationType(t))
        for (t in listOf("deal", "system", "message", "profile_view", "explore", "")) assertFalse(t, isSocialNotificationType(t))
        fun group(type: String, actors: List<NotificationActor>) = ReviewGroupedNotification(
            id = "n", type = type, category = "social", url = "/reviews/r1", actors = actors, title = "", text = "",
            commentBody = null, createdAt = "", count = 1, unread = true,
        )
        val actor = NotificationActor("u2", "Lan", null)
        assertTrue(group("share", listOf(actor)).isSocial)
        assertFalse("no actor, generic row", group("share", emptyList()).isSocial)
    }

    // ── Source pins: wiring that only the Android runtime can exercise ──

    private fun root(): File = generateSequence(File(".").absoluteFile) { it.parentFile }
        .first { File(it, "app/src/main/java/com/tappyai/app").isDirectory }
    private fun src(rel: String): String = File(root(), rel).readText().replace("\r\n", "\n")

    @Test
    fun `the requests match the contract - POST channel profile, DELETE on the same path, reshared feed query`() {
        val api = src("app/src/main/java/com/tappyai/app/profile/data/ProfileCollectionsApi.kt")
        assertTrue(api.contains("@DELETE(\"api/reviews/{id}/share\")\n    suspend fun removeRepost(@Path(\"id\") reviewId: String): RecordShareResponseDto"))
        val repo = src("app/src/main/java/com/tappyai/app/profile/data/ProfileCollectionsRepository.kt")
        assertTrue(repo.contains("api.recordShare(reviewId, RecordShareRequestDto(channel = REPOST_CHANNEL))"))
        assertTrue(repo.contains("const val REPOST_CHANNEL = \"profile\""))
        val feed = src("app/src/main/java/com/tappyai/app/reviews/data/ReviewsApi.kt")
        assertTrue(feed.contains("@Query(\"reshared\") reshared: Boolean? = null"))
        val real = src("app/src/main/java/com/tappyai/app/reviews/data/RealReviewsRepository.kt")
        assertTrue(real.contains("reshared = if (reshared) true else null,"))
        val vm = src("app/src/main/java/com/tappyai/app/reviews/ui/ReviewProfileViewModel.kt")
        assertTrue("limit 20, failure = empty", vm.contains("userId = userId, reshared = true) as? NetworkResult.Success)?.data\n                ?: emptyList()"))
    }

    @Test
    fun `the rail has a one-tap repost button - between save and share, green when reposted, dimmed when busy, hidden on own clip`() {
        val overlay = src("app/src/main/java/com/tappyai/app/reviews/ui/ReviewFeedOverlay.kt")
        val rail = overlay.substring(overlay.indexOf("internal fun ReviewActionRail("), overlay.indexOf("private fun RailButton("))
        val save = rail.indexOf("R.string.reviews_action_save")
        val repost = rail.indexOf("Icons.Filled.Repeat")
        val share = rail.indexOf("Icons.AutoMirrored.Filled.Reply")
        assertTrue("save → repost → share", save in 0 until repost && repost < share)
        assertTrue(rail.contains("if (repost != null) {") && rail.contains("tint = if (repost.reposted) FeedReposted else FeedTextPrimary") && rail.contains("enabled = !repost.busy"))
        assertTrue(rail.contains("R.string.share_v6_reposted else R.string.share_v6_repost"))
        assertTrue(overlay.contains("private val FeedReposted = Color(0xFF4ADE80)"))
        assertTrue("dimmed + not clickable while busy", overlay.contains(".alpha(if (enabled) 1f else 0.5f)") && overlay.contains(".clickable(enabled = enabled,"))
        val state = src("app/src/main/java/com/tappyai/app/reviews/ui/RepostState.kt")
        assertTrue("hidden on the viewer's own clip", state.contains("if (isMe) return null"))
        assertTrue("failure toast: server message else generic", state.contains("Toast.makeText(context, state.errorMessage ?: generic, Toast.LENGTH_SHORT).show()"))
        assertTrue("per card, starts not reposted", state.contains("remember(reviewId) { mutableStateOf(RepostState()) }"))
        assertTrue(src("app/src/main/java/com/tappyai/app/reviews/ui/ReviewCard.kt").contains("repost = rememberRepostRail(review.id, isMe),"))
    }

    @Test
    fun `the sheet row, the avatar tap and both hosts are wired, with EN and VI strings`() {
        val host = src("app/src/main/java/com/tappyai/app/reviews/ui/ReviewShare.kt")
        assertTrue(host.contains("repost = com.tappyai.app.share.ShareRepostRow("))
        assertTrue(src("app/src/main/java/com/tappyai/app/share/TappyShareSheet.kt").contains("\"share-repost\""))
        val inbox = src("app/src/main/java/com/tappyai/app/notifications/InboxScreen.kt")
        assertTrue(inbox.contains("onOpenActor(actor.id)"))
        assertTrue(src("app/src/main/java/com/tappyai/app/profile/ProfileTab.kt").contains("onOpenActor = { userId -> navController.navigate(ProfileRoute.AuthorProfile(userId)) }"))
        assertTrue(src("app/src/main/java/com/tappyai/app/reviews/ui/ReviewsNavHost.kt").contains("onOpenActor = { userId -> navController.navigate(ReviewsRoute.AuthorProfile(userId = userId)) }"))
        val keys = listOf("share_v6_repost", "share_v6_repost_desc", "share_v6_reposted", "share_v6_reposted_desc", "share_v6_repost_failed")
        val en = src("app/src/main/res/values/strings_share_card.xml"); val vi = src("app/src/main/res/values-vi/strings_share_card.xml")
        for (k in keys) assertTrue(k, en.contains("name=\"$k\"") && vi.contains("name=\"$k\""))
        assertTrue(vi.contains("Đăng lại lên trang của tôi") && vi.contains("Bài hiện ở tab Chia sẻ trên hồ sơ của bạn") && vi.contains("Đã thêm vào trang của bạn") && vi.contains("Bấm để bỏ đăng lại"))
        assertTrue(en.contains("Repost to my profile") && en.contains("Shows in the Shares tab of your profile") && en.contains("Added to your profile") && en.contains("Tap to remove the repost"))
        assertTrue(src("app/src/main/res/values/strings_inbox_v3.xml").contains("inbox_v3_open_actor_profile") && src("app/src/main/res/values-vi/strings_inbox_v3.xml").contains("inbox_v3_open_actor_profile"))
    }
}
