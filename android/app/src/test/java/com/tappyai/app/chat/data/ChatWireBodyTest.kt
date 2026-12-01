package com.tappyai.app.chat.data

import com.tappyai.app.chat.AttachmentPreparer
import com.tappyai.app.history.data.SavedAttachmentDto
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 01/12 (iOS 4697761, aa145f1, 8e4911a, e85a945): the request body must (a) show the server's `exceedsTextCeiling` a literal
 * `"type":"image"` / `"contentType":"image/jpeg"` (a body over 256 KB without one is refused 413 body_too_large; Swift's `\/` hid it),
 * (b) stay under the platform's 4.5 MB for a picture, and (c) save pictures with the keys `path` / `contentType` as written (no snake_case).
 */
class ChatWireBodyTest {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }

    /** The server's regex (src/lib/http/readCappedBody.ts exceedsTextCeiling), as written there. */
    private val mediaMarker = Regex("\"type\"\\s*:\\s*\"image\"|\"contentType\"\\s*:\\s*\"(?:image/(?:png|jpeg|webp|gif)|application/pdf)\"")

    @Test fun `a photo part is sent with a literal type image and a slash that is not escaped`() {
        val body = json.encodeToString(
            ChatRequest(listOf(ChatMessageDto("user", textAndImageContent("what is this", "data:image/jpeg;base64," + "A".repeat(400_000))))),
        )
        assertTrue("body > 256 KB", body.length > 256 * 1024)
        assertTrue(mediaMarker.containsMatchIn(body))
        assertFalse(body.contains("\\/"))
        assertTrue(body.contains("data:image/jpeg;base64,"))
    }

    @Test fun `a PDF attachment is sent as contentType application slash pdf, literally`() {
        val att = AttachmentDto(url = "data:application/pdf;base64,AAAA", contentType = "application/pdf", name = "a.pdf")
        val body = json.encodeToString(att)
        assertTrue(body.contains("\"contentType\":\"application/pdf\""))
        assertTrue(mediaMarker.containsMatchIn(body))
        assertFalse(body.contains("content_type"))
    }

    @Test fun `a saved picture reference uses the keys path and contentType`() {
        val body = json.encodeToString(SavedAttachmentDto(path = "u/1/a.jpg", contentType = "image/jpeg", name = "a.jpg"))
        assertTrue(body.contains("\"path\":\"u/1/a.jpg\""))
        assertTrue(body.contains("\"contentType\":\"image/jpeg\""))
        assertFalse(body.contains("content_type"))
        assertFalse(body.contains("\\/"))
        assertFalse("a link is never saved", body.contains("\"url\""))
    }

    @Test fun `a picture data URL is held to 4 million characters, under the platform's 4_5 MB body`() {
        assertEquals(4_000_000, AttachmentPreparer.MAX_SEND_DATA_URL_CHARS)
        assertTrue(AttachmentPreparer.fitsRequestBody(2_900_000))
        assertFalse(AttachmentPreparer.fitsRequestBody(3_100_000))
        assertEquals(listOf(1600, 1200, 900), AttachmentPreparer.PHOTO_SIDES.toList())
    }
}
