package com.tappyai.app.history

import com.tappyai.app.chat.AttachKind
import com.tappyai.app.chat.ChatAttachment
import com.tappyai.app.history.data.ConversationDto
import com.tappyai.app.history.data.StoredMessageDto
import com.tappyai.app.history.data.decodeMessages
import com.tappyai.app.history.data.toDomain
import com.tappyai.app.history.data.toDto
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Pictures kept with a saved conversation (web 30/11: POST /api/chat-media, `attachments` on PUT/POST /api/conversations). */
class SavedAttachmentTest {
    // The app's Json: ignoreUnknownKeys, encodeDefaults off (NetworkModule).
    private val json = Json { ignoreUnknownKeys = true }

    private fun ref(n: Int, type: String = "image/jpeg") = SavedAttachment(path = "ai/u/$n.jpg", contentType = type, name = "p$n.jpg", width = 800, height = 600, url = "https://signed/$n")
    private fun jpeg() = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 0, 0)
    private fun pic(id: String, bytes: ByteArray = jpeg(), kind: AttachKind = AttachKind.Image) =
        ChatAttachment(id = id, kind = kind, name = "x.jpg", mime = "image/jpeg", bytes = bytes)

    @Test fun `a save carries paths only and never a url`() {
        val dto = StoredChatMessage("user", "hi", listOf(ref(1))).toDto()
        val body = json.encodeToString(StoredMessageDto.serializer(), dto)
        assertTrue(body.contains("\"path\":\"ai/u/1.jpg\""))
        assertTrue(body.contains("\"contentType\":\"image/jpeg\""))
        assertFalse(body.contains("url"))
        assertFalse(body.contains("signed"))
    }

    @Test fun `a message without pictures has no attachments field`() {
        val body = json.encodeToString(StoredMessageDto.serializer(), StoredChatMessage("assistant", "ok").toDto())
        assertEquals("{\"role\":\"assistant\",\"content\":\"ok\"}", body)
    }

    @Test fun `at most four pictures per message and each path once`() {
        val out = SavedAttachments.forSave((1..6).map { ref(it) } + ref(1))
        assertEquals(4, out.size)
        assertEquals(listOf("ai/u/1.jpg", "ai/u/2.jpg", "ai/u/3.jpg", "ai/u/4.jpg"), out.map { it.path })
        assertTrue(out.all { it.url == null })
    }

    @Test fun `only jpeg png and webp are kept, a gif and a blank path are dropped`() {
        val out = SavedAttachments.forSave(
            listOf(ref(1, "image/gif"), ref(2, "image/png"), ref(3, "image/webp"), ref(4, "application/pdf"), SavedAttachment("", "image/jpeg")),
        )
        assertEquals(listOf("ai/u/2.jpg", "ai/u/3.jpg"), out.map { it.path })
    }

    @Test fun `an old reopened turn sends its paths again, and a live picture adds its uploaded path`() {
        val restored = listOf(ref(1))
        val live = listOf(pic("a"), pic("b"))
        val uploaded = mapOf("a" to SavedAttachment("ai/u/new.jpg", "image/jpeg", "x.jpg", 10, 20))
        val refs = SavedAttachments.refsForTurn(restored, live, uploaded)
        assertEquals(listOf("ai/u/1.jpg", "ai/u/new.jpg"), refs.map { it.path }) // "b" has no path yet: text only, retried later
        assertEquals(listOf("ai/u/1.jpg"), SavedAttachments.refsForTurn(restored, emptyList(), emptyMap()).map { it.path })
    }

    @Test fun `a document is never a kept attachment`() {
        val pdf = pic("d", kind = AttachKind.Pdf)
        assertFalse(SavedAttachments.needsUpload(pdf, emptyMap(), emptySet()))
        assertTrue(SavedAttachments.refsForTurn(emptyList(), listOf(pdf), mapOf("d" to ref(9))).isEmpty())
    }

    @Test fun `upload decision once, retry after a soft failure, never after a refusal`() {
        val a = pic("a")
        assertTrue(SavedAttachments.needsUpload(a, emptyMap(), emptySet()))
        assertFalse(SavedAttachments.needsUpload(a, mapOf("a" to ref(1)), emptySet())) // uploaded: not again
        assertFalse(SavedAttachments.needsUpload(a, emptyMap(), setOf("a"))) // refused for good
        assertFalse(SavedAttachments.needsUpload(pic("g", bytes = byteArrayOf(0x47, 0x49, 0x46, 0x38, 0x39, 0x61, 0, 0, 0, 0, 0, 0)), emptyMap(), emptySet())) // a GIF
        assertTrue(SavedAttachments.refusedForGood(MediaUploadFailure.ImageTooLarge))
        assertTrue(SavedAttachments.refusedForGood(MediaUploadFailure.BadImageType))
        assertTrue(SavedAttachments.refusedForGood(MediaUploadFailure.FileNotFound))
        assertFalse(SavedAttachments.refusedForGood(MediaUploadFailure.RateLimit))
        assertFalse(SavedAttachments.refusedForGood(MediaUploadFailure.UploadFailed))
        assertFalse(SavedAttachments.refusedForGood(MediaUploadFailure.Network))
    }

    @Test fun `the server's error keys map to failures`() {
        assertEquals(MediaUploadFailure.FileNotFound, SavedAttachments.failureOf(400, "file_not_found"))
        assertEquals(MediaUploadFailure.ImageTooLarge, SavedAttachments.failureOf(400, "image_too_large"))
        assertEquals(MediaUploadFailure.BadImageType, SavedAttachments.failureOf(400, "bad_image_type"))
        assertEquals(MediaUploadFailure.RateLimit, SavedAttachments.failureOf(429, "rate_limit"))
        assertEquals(MediaUploadFailure.UploadFailed, SavedAttachments.failureOf(500, "upload_failed"))
        // without a readable key: by status
        assertEquals(MediaUploadFailure.RateLimit, SavedAttachments.failureOf(429, null))
        assertEquals(MediaUploadFailure.UploadFailed, SavedAttachments.failureOf(502, null))
        assertEquals(MediaUploadFailure.ImageTooLarge, SavedAttachments.failureOf(413, null))
        assertEquals(MediaUploadFailure.Network, SavedAttachments.failureOf(401, null))
        assertEquals("rate_limit", SavedAttachments.errorKeyOf("{\"error\":\"rate_limit\",\"message\":\"Chậm lại\"}"))
        assertNull(SavedAttachments.errorKeyOf("<html>"))
        assertNull(SavedAttachments.errorKeyOf(null))
    }

    @Test fun `picture types are told by their bytes`() {
        assertEquals("image/jpeg", SavedAttachments.sniffType(jpeg()))
        assertEquals("image/png", SavedAttachments.sniffType(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)))
        assertEquals("image/webp", SavedAttachments.sniffType("RIFF1234WEBPVP8 ".toByteArray(Charsets.ISO_8859_1)))
        assertNull(SavedAttachments.sniffType("GIF89a......".toByteArray(Charsets.ISO_8859_1)))
        assertNull(SavedAttachments.sniffType(ByteArray(0)))
    }

    @Test fun `the history read keeps the references and their signed url`() {
        val body = """[{"id":"c1","title":"t","messages":[
            {"role":"user","content":"look","attachments":[
              {"path":"ai/u/1.jpg","contentType":"image/jpeg","name":"a.jpg","width":800,"height":600,"url":"https://signed/1?token=x"},
              {"path":"ai/u/2.jpg","contentType":"image/png"}]},
            {"role":"assistant","content":"nice"}]}]"""
        val rows = json.decodeFromString<List<ConversationDto>>(body)
        val messages = rows.single().decodeMessages(json).map { it.toDomain() }
        assertEquals(2, messages.size)
        val user = messages[0]
        assertEquals("https://signed/1?token=x", user.attachments[0].url)
        assertNull(user.attachments[1].url) // the picture is gone: no link
        assertEquals("ai/u/2.jpg", user.attachments[1].path)
        assertTrue(messages[1].attachments.isEmpty())
        // saving the reopened chat sends the paths back, with no url
        val saved = json.encodeToString(StoredMessageDto.serializer(), user.toDto())
        assertTrue(saved.contains("ai/u/1.jpg") && saved.contains("ai/u/2.jpg"))
        assertFalse(saved.contains("signed"))
    }

    @Test fun `an old row without attachments still reads`() {
        val body = """[{"id":"c1","messages":[{"role":"user","content":"hi"}]}]"""
        val m = json.decodeFromString<List<ConversationDto>>(body).single().decodeMessages(json).single().toDomain()
        assertTrue(m.attachments.isEmpty())
    }

    @Test fun `aspect ratio is reserved only when the server recorded a size`() {
        assertEquals(4f / 3f, SavedAttachments.aspectOf(ref(1))!!, 0.001f)
        assertNull(SavedAttachments.aspectOf(SavedAttachment("p", "image/jpeg")))
    }

    // ── strings: vi and en carry the same keys ────────────────────────────────────────────────────────────────────────────────────
    private fun keys(path: String): Set<String> {
        var dir: File? = File(System.getProperty("user.dir")!!).absoluteFile
        while (dir != null && !File(dir, "app/src/main").exists()) dir = dir.parentFile
        return Regex("""<string name="([^"]+)"""").findAll(File(dir!!, "app/src/main/$path").readText()).map { it.groupValues[1] }.toSet()
    }

    @Test fun `the kept picture strings exist in vi and en`() {
        val vi = keys("res/values-vi/strings_chat.xml")
        val en = keys("res/values/strings_chat.xml")
        assertTrue("chat_saved_picture_gone" in vi && "chat_saved_picture_gone" in en)
        assertEquals("every English chat string has a Vietnamese one", emptySet<String>(), en - vi)
        assertEquals("every Vietnamese chat string has an English one", emptySet<String>(), vi - en)
    }
}
