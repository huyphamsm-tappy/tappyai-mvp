package com.tappyai.app.history

import com.tappyai.app.chat.RestoredReport
import com.tappyai.app.history.data.StoredMessageDto
import com.tappyai.app.history.data.toDomain
import com.tappyai.app.history.data.toDto
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 01/12: a stored deep-research report (`document: {kind:'report'}` on GET /api/conversations) is rebuilt as the finished research card. */
class StoredReportDocumentTest {
    private val json = Json { ignoreUnknownKeys = true }
    private fun decode(s: String) = json.decodeFromString(StoredMessageDto.serializer(), s).toDomain()

    @Test fun `a reply with a report document keeps kind, title and source count`() {
        val m = decode("""{"role":"assistant","content":"# Phú Quốc hay Nha Trang\n\nNội dung","document":{"kind":"report","title":"Phú Quốc hay Nha Trang","sourceCount":7}}""")
        assertEquals(StoredDocument("report", "Phú Quốc hay Nha Trang", 7), m.document)
        val status = RestoredReport.statusFor(m.document, m.content)!!
        assertEquals("Phú Quốc hay Nha Trang", status.title)
        assertEquals("done", status.phase)
        // 02/12: the server's 7 is not shown when the text lists no source (Samsung: card said 23, Sources tab said none)
        assertEquals(0, status.sources)
        assertTrue(status.steps.isEmpty() && status.links.isEmpty())
    }

    @Test fun `the restored count is what the text backs - its links, or its numbered sources lines`() {
        val withLinks = "# T\n\nA [báo](https://a.vn/x) và [lại](https://a.vn/x) và [khác](https://b.vn).\n"
        val doc = StoredDocument("report", "T", 23)
        assertEquals(2, RestoredReport.statusFor(doc, withLinks)!!.sources)
        val numbered = "# T\n\nNội dung\n\n## Nguồn\n1. A — a.vn\n2. B — b.vn\n3. C — c.vn\n"
        assertEquals(3, RestoredReport.statusFor(doc, numbered)!!.sources)
        assertEquals(2, com.tappyai.app.chat.report.ResearchReportModel.linksIn(withLinks).size)
        assertEquals("báo", com.tappyai.app.chat.report.ResearchReportModel.linksIn(withLinks)[0].title)
        assertEquals(0, com.tappyai.app.chat.report.ResearchReportModel.linksIn("[x](http://insecure.vn) [y](javascript:1)").size)
    }

    @Test fun `a reply without a document, or with an unknown kind, is an ordinary message`() {
        assertNull(decode("""{"role":"assistant","content":"Chào bạn"}""").document)
        assertNull(RestoredReport.statusFor(decode("""{"role":"assistant","content":"x"}""").document, "x"))
        val other = decode("""{"role":"assistant","content":"x","document":{"kind":"slides","title":"t","sourceCount":1}}""")
        assertNull(RestoredReport.statusFor(other.document, "x"))
        assertNull(decode("""{"role":"assistant","content":"x","document":{}}""").document)
    }

    @Test fun `missing fields degrade to a card that still downloads, and an empty text gives no card`() {
        val m = decode("""{"role":"assistant","content":"# Báo cáo","document":{"kind":"report"}}""")
        val status = RestoredReport.statusFor(m.document, m.content)!!
        assertEquals("", status.title)
        assertEquals(0, status.sources)
        assertNull(RestoredReport.statusFor(m.document, "   "))
        assertEquals(0, decode("""{"role":"assistant","content":"x","document":{"kind":"report","sourceCount":-3}}""").document!!.sourceCount)
    }

    @Test fun `saving again sends the whole report text and never a document field, and keeps the pictures of a user turn`() {
        val report = decode("""{"role":"assistant","content":"# T\n\nbody","document":{"kind":"report","title":"T","sourceCount":2}}""")
        val body = json.encodeToString(StoredMessageDto.serializer(), report.toDto())
        assertFalse(body.contains("document"))
        assertTrue(body.contains("body"))
        val picture = SavedAttachment(path = "ai/u/1.jpg", contentType = "image/jpeg", name = "p.jpg", width = 8, height = 6, url = "https://signed/1")
        val user = StoredChatMessage("user", "xem ảnh", listOf(picture)).toDto()
        val userBody = json.encodeToString(StoredMessageDto.serializer(), user)
        assertTrue(userBody.contains("\"path\":\"ai/u/1.jpg\""))
        assertFalse(userBody.contains("document"))
        assertFalse(userBody.contains("signed"))
    }

    @Test fun `a user turn never becomes a report card in the chat view model`() {
        val src = java.io.File("src/main/java/com/tappyai/app/chat/ChatViewModel.kt").let { if (it.exists()) it else java.io.File("app/" + it.path) }.readText()
        assertTrue(src.contains("research = if (isUser) null else RestoredReport.statusFor(stored.document, parsed?.text ?: stored.content)"))
    }
}
