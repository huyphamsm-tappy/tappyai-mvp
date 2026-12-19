package com.tappyai.app.reviews.video.overlay

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Web `video.overlay.unsavedBlocksPost`: unsaved text on the clip blocks Post, with the web's sentence. */
class OverlayUnsavedBlocksPostTest {
    @Test
    fun `only a clip post with unsaved edits is blocked`() {
        assertTrue(overlayBlocksPost(isVideoPost = true, assetId = "a1", unsavedEdits = true))
        assertFalse(overlayBlocksPost(true, "a1", false))
        assertFalse(overlayBlocksPost(true, null, true))
        assertFalse(overlayBlocksPost(false, "a1", true))
    }

    @Test
    fun `the composer asks the gate before the terms and the post, and the sentence is the web's in vi and en`() {
        val src = File("src/main/java/com/tappyai/app/reviews/ui/ReviewsScreens.kt").readText()
        assertTrue(src.indexOf("overlayBlocksPost(") in 0 until src.indexOf("viewModel.submit(body = body, rating = rating, placeName = placeName, mode = mediaMode)\n            else showTerms"))
        val vi = File("src/main/res/values-vi/strings_explorevideo.xml").readText()
        val en = File("src/main/res/values/strings_explorevideo.xml").readText()
        assertTrue(vi.contains("Chữ trên video chưa lưu được nên chưa đăng bài. Hãy lưu chữ rồi đăng lại."))
        assertTrue(en.contains("The text on your video could not be saved, so the post was not published. Save the text and post again."))
    }
}
