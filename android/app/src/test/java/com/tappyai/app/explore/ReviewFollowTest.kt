package com.tappyai.app.explore

import com.tappyai.app.reviews.data.ReviewDto
import com.tappyai.app.reviews.data.SEED_REVIEWS
import com.tappyai.app.reviews.data.toDomain
import com.tappyai.app.reviews.ui.withFollowState
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The rail avatar's "+" is the DIRECT follow (owner ruling 2026-09-13): tap the avatar → the
 * creator's profile; tap the badge → follow/unfollow the author while staying on the clip; the
 * header's own "+" → Create Post. Three actions, kept apart.
 *
 * Nothing new on the wire: the feed route already stamps `is_following` on every row for a
 * signed-in viewer (`followedAuthorIds.includes(r.user_id)`), and the toggle is the existing
 * `POST /api/users/{id}/follow` the profile screen calls through `ReviewsRepository.toggleFollow`.
 */
class ReviewFollowTest {

    private fun src(rel: String): String {
        var dir: File? = File(".").absoluteFile
        while (dir != null) {
            val f = File(dir, rel)
            if (f.isFile) return f.readText().replace(Regex("(?m)^\\s*//.*$"), "")
            dir = dir.parentFile
        }
        error("$rel not found")
    }

    private val card get() = src("app/src/main/java/com/tappyai/app/reviews/ui/ReviewCard.kt")
    private val vm get() = src("app/src/main/java/com/tappyai/app/reviews/ui/ReviewsFeedViewModel.kt")

    @Test
    fun `the feed row's is_following reaches the model, false when absent`() {
        val json = Json { ignoreUnknownKeys = true }
        val followed = json.decodeFromString<ReviewDto>("""{"id":"r1","user_id":"u1","place_name":"Chia sẻ","is_following":true}""").toDomain()
        val notFollowed = json.decodeFromString<ReviewDto>("""{"id":"r2","user_id":"u2","place_name":"Chia sẻ"}""").toDomain()
        assertTrue(followed.isFollowingAuthor)
        assertFalse(notFollowed.isFollowingAuthor)
    }

    @Test
    fun `withFollowState flips every row by that author and hands the others back unchanged`() {
        val rows = SEED_REVIEWS.take(4)
        val author = rows[0].userId
        val byAuthor = rows.count { it.userId == author }
        val out = rows.withFollowState(author, true)
        assertEquals(byAuthor, out.count { it.isFollowingAuthor })
        rows.indices.filter { rows[it].userId != author }.forEach { assertSame(rows[it], out[it]) }
        assertSame("an equal state is a no-op for that row", rows[0], rows.withFollowState(author, false)[0])
        assertEquals(rows, rows.withFollowState("nobody", true))
    }

    @Test
    fun `the ViewModel follows through the existing toggle, optimistically, with rollback and a self guard`() {
        val fn = vm.substring(vm.indexOf("fun toggleFollow(review: Review) {"), vm.indexOf("private val followInFlight"))
        assertTrue("the existing repository toggle (POST /api/users/{id}/follow)", fn.contains("repository.toggleFollow(authorId)"))
        assertTrue("optimistic flip of every row by the author", fn.contains("s.reviews.withFollowState(authorId, target)"))
        assertTrue("the server's answer is written back", fn.contains("s.reviews.withFollowState(authorId, result.data)"))
        assertTrue("a failure reverts to what was shown", fn.contains("s.reviews.withFollowState(authorId, shown)"))
        assertTrue("never follow oneself, never double-fire", fn.contains("if (authorId == _uiState.value.currentUserId || authorId in followInFlight) return"))
        assertFalse("no new endpoint or client of its own", vm.contains("@POST") || vm.contains("followUser(") || vm.contains("HttpClient"))
    }

    @Test
    fun `the avatar opens the profile, the badge follows, and the badge is absent on the viewer's own post`() {
        // 02/12 (iOS 67c3200, owner UAT): the word "Theo dõi" beside the name hid the creator's name, so follow is a small «+» on the avatar's corner
        // (a tick when you already follow); the photo and the name open the profile; same two callbacks.
        val avatar = src("app/src/main/java/com/tappyai/app/reviews/ui/ReviewFeedOverlay.kt")
        val avatarTap = avatar.indexOf("onClick = onAuthorClick")
        val badge = avatar.indexOf("if (!isMe && onFollow != null) {")
        val badgeTap = avatar.indexOf("onClickLabel = followLabel, onClick = onFollow")
        assertTrue("avatar tap → profile callback; follow tap → follow callback, in that order", avatarTap in 1 until badge && badge < badgeTap)
        assertTrue("Follow / Following by the author's state", avatar.contains("if (following) R.string.reviews_profile_following else R.string.reviews_profile_follow"))
        assertTrue("a small plus badge (18 dp inside a 32 dp target), no capsule word beside the name", avatar.contains(".size(18.dp)") && avatar.contains(".size(32.dp)") && !avatar.contains("Color.White.copy(alpha = 0.2f)"))
        val pager = src("app/src/main/java/com/tappyai/app/reviews/ui/ReviewClipPager.kt")
        assertTrue(pager.contains("onFollow = { viewModel.toggleFollow(review) },") && pager.contains("onAvatarClick = { onAuthorClick(review.userId) },"))
    }

    @Test
    fun `the header keeps its own Create Post plus, separate from the follow badge`() {
        val screens = src("app/src/main/java/com/tappyai/app/reviews/ui/ReviewsScreens.kt")
        val bar = screens.substring(screens.indexOf("private fun FeedTopBar("), screens.indexOf("private fun BrandWordmark3D("))
        assertTrue(bar.contains("onClick = onCompose") && bar.contains("Icons.Filled.Add") && bar.contains("stringResource(R.string.reviews_tab_compose)"))
        // 2026-11-30 (owner, iOS): search, bell and profile left this header; the "+" is the only action, at the end of the tabs' row.
        assertTrue("+ is the header's only action, at the end", bar.contains(".align(Alignment.TopEnd)") && !bar.contains("onClick = onNotifications") && !bar.contains("onClick = onProfile"))
        val nav = src("app/src/main/java/com/tappyai/app/reviews/ui/ReviewsNavHost.kt")
        assertTrue("the existing composer flow", nav.contains("onCompose = { navController.navigate(ReviewsRoute.Composer) },"))
    }
}
