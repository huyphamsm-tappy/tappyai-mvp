package com.tappyai.app.reviews.ui

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** iOS 0778a7e (owner 2/12): the search bar sits ABOVE the feed tabs and stops short of the "+"; the speaker follows the sound the clip really has. */
class FeedSearchAboveTabsTest {
    private val screens = File("src/main/java/com/tappyai/app/reviews/ui/ReviewsScreens.kt").readText()

    @Test
    fun `the search row is composed before the tabs inside the top bar, the plus sits top end`() {
        val bar = screens.substring(screens.indexOf("private fun FeedTopBar("))
        val search = bar.indexOf("reviews_feed_search_hint")
        val tabs = bar.indexOf("FeedTabs(selected = selected")
        assertTrue(search in 0 until tabs)
        assertTrue(bar.contains(".padding(end = 46.dp)"))
        assertTrue(bar.contains(".align(Alignment.TopEnd)"))
    }

    @Test
    fun `the clip speaker icon is the muted state the player really has`() {
        val card = File("src/main/java/com/tappyai/app/reviews/ui/ReviewCard.kt").readText()
        // sound = feed permission AND not muted; the icon is that same muted flag (no separate "I muted it" flag to drift)
        assertTrue(card.contains("audioUnlocked = audioUnlocked && !clipMuted"))
        // iOS `videoPlayer.isMuted`: the icon is what is actually heard, so a still-locked feed also shows the muted icon
        // and one tap on the speaker turns sound on. 14/12: the speaker now lives in the playback pill; the card hands it that same flag.
        assertTrue(card.contains("val soundHeard = audioUnlocked && !clipMuted"))
        assertTrue(card.contains("soundHeard = soundHeard"))
        val bar = File("src/main/java/com/tappyai/app/reviews/ui/ReviewPlaybackBar.kt").readText()
        assertTrue(bar.contains("if (soundHeard) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff"))
        assertTrue(File("src/main/java/com/tappyai/app/reviews/ui/ReviewClipPager.kt").readText().contains("var audioUnlocked by rememberSaveable { mutableStateOf(true) }"))
    }
}
