package com.tappyai.app.reviews

import com.tappyai.app.reviews.data.CommentDto
import com.tappyai.app.reviews.data.CommentsResponseDto
import com.tappyai.app.reviews.data.MutedClipSet
import com.tappyai.app.reviews.data.toDomain
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Web parity for the Explore / clip / safety items (handoff 4.7): per-clip mute, the blocked-profile strip,
 * hidden comments and the photo-cache button. Logic runs for real; the Compose wiring is pinned by source,
 * as the sibling tests do.
 */
class ExploreSafetyParityTest {

    private fun src(rel: String): String = File(rel).readText()
    private val json = Json { ignoreUnknownKeys = true }

    // ── (a) the speaker mutes ONE clip, remembered ──

    @Test
    fun `muting a clip touches only that clip and survives a reload of the saved list`() {
        val set = MutedClipSet()
        assertTrue(set.setMuted("https://cdn/a.m3u8", true))
        assertTrue(set.isMuted("https://cdn/a.m3u8"))
        assertFalse("another clip is untouched", set.isMuted("https://cdn/b.m3u8"))
        val restored = MutedClipSet(set.snapshot())
        assertTrue(restored.isMuted("https://cdn/a.m3u8"))
        assertTrue(restored.setMuted("https://cdn/a.m3u8", false))
        assertFalse(restored.isMuted("https://cdn/a.m3u8"))
        assertFalse("unmuting a clip that was never muted changes nothing", restored.setMuted("https://cdn/zzz", false))
    }

    @Test
    fun `a missing or blank clip key is never muted and never stored`() {
        val set = MutedClipSet()
        assertFalse(set.setMuted(null, true))
        assertFalse(set.setMuted("  ", true))
        assertFalse(set.isMuted(null))
        assertEquals(emptyList<String>(), set.snapshot())
    }

    @Test
    fun `the remembered list is bounded and drops the oldest first`() {
        val set = MutedClipSet(maxKeys = 3)
        for (i in 1..5) set.setMuted("clip$i", true)
        assertEquals(listOf("clip3", "clip4", "clip5"), set.snapshot())
        set.setMuted("clip3", true) // muting again makes it the newest
        set.setMuted("clip6", true)
        assertEquals(listOf("clip5", "clip3", "clip6"), set.snapshot())
    }

    @Test
    fun `the card mutes the clip, not the feed - the feed flag is untouched and a tap never unmutes`() {
        val card = src("src/main/java/com/tappyai/app/reviews/ui/ReviewCard.kt")
        assertTrue(card.contains("audioUnlocked = audioUnlocked && !clipMuted"))
        assertTrue(card.contains("ClipMuteStore.setMuted(context, review.mediaUrl, clipMuted)"))
        assertTrue("remembered per clip: state is keyed by the review", card.contains("remember(review.id) { mutableStateOf(hasOwnSound && ClipMuteStore.isMuted(context, review.mediaUrl)) }"))
        assertTrue("only clips the app plays itself have a speaker", card.contains("review.sourceType == null || review.sourceType == ReviewSourceType.Upload"))
        // 14/12 (web `v3-xp-bar`): the speaker moved from the 40 dp top-right circle into the playback pill, beside the volume slider.
        // The mute behaviour (ClipMuteStore, "tap while locked turns sound on") is pinned above; here: no floating circle any more.
        val body = card.substring(card.indexOf("fun ReviewCard("), card.indexOf("private fun ReviewMediaBackground("))
        assertFalse("no old floating speaker composable", card.contains("ClipSpeakerButton"))
        assertFalse("no top-right speaker circle", body.contains(".padding(top = soundTopOffset, end = 16.dp)") || body.contains("Alignment.TopEnd"))
        assertTrue("the pill carries the speaker and the volume", body.contains("onToggleSound = {") && body.contains("onVolume = { raw ->") && body.contains("onRequestAudioUnlock()"))
        assertTrue("a muted-clip tap while locked unmutes and unlocks", body.contains("if (!audioUnlocked) {") && body.contains("ClipMuteStore.setMuted(context, review.mediaUrl, false)"))
        val pager = src("src/main/java/com/tappyai/app/reviews/ui/ReviewClipPager.kt")
        assertTrue("the feed's own flag is still a single value, never flipped by the speaker", pager.contains("var audioUnlocked by rememberSaveable { mutableStateOf(true) }"))
    }

    // ── (b) the blocked strip ──

    @Test
    fun `the profile shows the blocked strip with Bo chan instead of a bare error`() {
        val screen = src("src/main/java/com/tappyai/app/reviews/ui/SelfProfileScreen.kt")
        assertTrue(screen.contains("uiState.isBlocked ->"))
        assertTrue(screen.contains("BlockedProfileStrip(onUnblock = {"))
        val vm = src("src/main/java/com/tappyai/app/reviews/ui/ReviewProfileViewModel.kt")
        assertTrue(vm.contains("isBlocked = loadedUserId?.let { it in blocked } ?: false"))
        assertTrue(vm.contains("val ok = safety.unblock(userId)"))
        val vi = src("src/main/res/values-vi/strings_safety.xml")
        assertTrue(vi.contains("""<string name="safety_profile_you_blocked">Bạn đã chặn người này nên không xem được hồ sơ.</string>"""))
        assertTrue(src("src/main/res/values/strings_safety.xml").contains("safety_profile_you_blocked"))
    }

    // ── (c) hidden comments ──

    @Test
    fun `a comment the server marks hidden is read with who hid it, and a normal one is not hidden`() {
        val hiddenByOwner = json.decodeFromString<CommentsResponseDto>(
            """{"comments":[{"id":"c1","body":"x","created_at":"t","user_id":"u","hidden_at":"2026-11-28T00:00:00Z","hidden_by":"owner"},
               {"id":"c2","body":"y","created_at":"t","user_id":"u","hidden_at":"2026-11-28T00:00:00Z","hidden_by":null},
               {"id":"c3","body":"z","created_at":"t","user_id":"u"}],"count":3}""",
        ).comments.map(CommentDto::toDomain)
        assertTrue(hiddenByOwner[0].isHidden && hiddenByOwner[0].hiddenByOwner)
        assertTrue("held by the system after reports", hiddenByOwner[1].isHidden && !hiddenByOwner[1].hiddenByOwner)
        assertFalse(hiddenByOwner[2].isHidden)
        assertNull(hiddenByOwner[2].hiddenAt)
    }

    @Test
    fun `hidden comments draw muted italic with the web's three notes, and only the post owner gets the eye on unheld comments`() {
        val item = src("src/main/java/com/tappyai/app/reviews/ui/ReviewCommentSection.kt")
        assertTrue(item.contains("fontStyle = if (comment.isHidden) FontStyle.Italic else FontStyle.Normal"))
        assertTrue(item.contains("if (isOwn) R.string.reviews_comment_hidden_for_you else R.string.reviews_comment_hidden_owner"))
        assertTrue(item.contains("R.string.reviews_comment_hidden_review"))
        // web: review.user_id === me && c.user_id !== me && (!hidden_at || hidden_by === 'owner')
        assertTrue(item.contains("viewerOwnsPost && onToggleCommentHidden != null && currentUserId != null && c.userId != currentUserId && (!c.isHidden || c.hiddenByOwner)"))
        val vi = src("src/main/res/values-vi/strings_reviews.xml")
        assertTrue(vi.contains("Bạn đã ẩn bình luận này (chỉ bạn và người viết nhìn thấy)"))
        assertTrue(vi.contains("Bình luận đang được xem xét vì bị báo cáo"))
        assertTrue(vi.contains("Chủ bài viết đã ẩn bình luận này khỏi người khác"))
        assertTrue(src("src/main/java/com/tappyai/app/reviews/data/ReviewsApi.kt").contains("""@POST("api/comments/{commentId}/hide")"""))
    }

    // ── (d) the photo-cache button ──

    @Test
    fun `Settings has Xoa bo nho dem anh, confirmed, clearing the Messenger copies and the image cache`() {
        val screen = src("src/main/java/com/tappyai/app/profile/SettingsScreen.kt")
        assertTrue(screen.contains("onClick = { confirmClearPhotoCache = true }"))
        assertTrue(screen.contains("viewModel.clearPhotoCache {"))
        val vm = src("src/main/java/com/tappyai/app/profile/SettingsViewModel.kt")
        assertTrue(vm.contains("ChatPhotoFiles.clearAll(appContext.filesDir)"))
        assertTrue(vm.contains("clearTappyImageCache(appContext)"))
        val vi = src("src/main/res/values-vi/strings_settings.xml")
        assertTrue(vi.contains("""<string name="settings_clear_photo_cache">Xóa bộ nhớ đệm ảnh</string>"""))
        assertTrue(vi.contains("Giải phóng dung lượng trên thiết bị này. Ảnh trong tin nhắn vẫn còn, sẽ tải lại từ máy chủ khi bạn mở."))
        assertTrue(src("src/main/res/values/strings_settings.xml").contains("Clear photo cache"))
    }
}
