package com.tappyai.app.chat.data

import com.tappyai.app.chat.AttachKind
import com.tappyai.app.chat.AttachLimits
import com.tappyai.app.chat.AttachVerdict
import com.tappyai.app.chat.AttachedFile
import com.tappyai.app.chat.AttachmentPreparer
import com.tappyai.app.chat.ChatAttachment
import com.tappyai.app.chat.ChatMessage
import com.tappyai.app.chat.ChatTextFile
import com.tappyai.app.chat.attachmentCheck
import com.tappyai.app.chat.attachmentNote
import com.tappyai.app.chat.attachmentRoom
import com.tappyai.core.designsystem.component.TappyChatRole
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 02/11 (owner: Android follows the web's one-brain chat) and 29/11 (owner UAT: «Tappy hiện không nhận hình ảnh và file như web»; iOS
 * `ChatAttachment`): the composer's "+" attaches pictures and documents, as on the web (ChatInterface.tsx handleImageSelect + the "+" menu;
 * the server: clientInput.ts validateAttachment).
 *  - SEVERAL files per message: up to 5 pictures and 3 documents, together at most 3 MB (the server's own limits, said before sending);
 *  - pictures PNG / JPG / WEBP / GIF; documents PDF, Word (.docx) and Excel (.xlsx) up to 3 MB — the server reads their text; anything else is
 *    refused before sending, with the web's words; plain text files are read on the phone into the message box;
 *  - every file goes as the web sends it: `experimental_attachments: [{ url: data:<type>;base64,…, contentType, name }]`;
 *  - an earlier turn's files are not sent again either - the history names them.
 */
class ChatAttachmentTest {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private class Fake(override val kind: AttachKind, override val sizeBytes: Long = 100) : AttachedFile

    @Test fun `the web's limits - four image types, PDF Word and Excel up to 3 MB`() {
        for (m in listOf("image/png", "image/jpeg", "image/webp", "image/gif")) assertEquals(m, AttachVerdict.Ok(AttachKind.Image), attachmentCheck(m, 9_000_000))
        assertEquals(AttachVerdict.Ok(AttachKind.Pdf), attachmentCheck("application/pdf", 3_000_000))
        assertEquals(AttachVerdict.PdfTooLarge, attachmentCheck("application/pdf", 3_000_001))
        assertEquals(AttachVerdict.Ok(AttachKind.Word), attachmentCheck(AttachLimits.DOCX_MIME, 10))
        assertEquals(AttachVerdict.Ok(AttachKind.Excel), attachmentCheck(AttachLimits.XLSX_MIME, 10))
        assertEquals(AttachVerdict.PdfTooLarge, attachmentCheck(AttachLimits.DOCX_MIME, 3_000_001))
        assertEquals(AttachVerdict.Unsupported, attachmentCheck("image/heic", 10))
        assertEquals(AttachVerdict.Unsupported, attachmentCheck("application/zip", 10))
        assertEquals(AttachVerdict.Unsupported, attachmentCheck(null, 10))
    }

    @Test fun `a file the system gave no type is told by its extension - Word and Excel often come that way`() {
        assertEquals(AttachVerdict.Ok(AttachKind.Word), attachmentCheck("application/octet-stream", 10, "Báo cáo.DOCX"))
        assertEquals(AttachVerdict.Ok(AttachKind.Excel), attachmentCheck(null, 10, "so-lieu.xlsx"))
        assertEquals(AttachVerdict.Unsupported, attachmentCheck(null, 10, "ghi-chu.pages"))
    }

    @Test fun `room beside the files already chosen - 5 pictures, 3 documents, 3 MB together`() {
        val five = List(5) { Fake(AttachKind.Image) }
        assertEquals(AttachVerdict.TooManyImages, attachmentRoom(five, AttachKind.Image, 10))
        assertNull("a document still fits beside five pictures", attachmentRoom(five, AttachKind.Pdf, 10))
        val three = List(3) { Fake(AttachKind.Word) }
        assertEquals(AttachVerdict.TooManyDocuments, attachmentRoom(three, AttachKind.Excel, 10))
        assertNull("a picture still fits beside three documents", attachmentRoom(three, AttachKind.Image, 10))
        assertEquals(AttachVerdict.TooBig, attachmentRoom(listOf(Fake(AttachKind.Pdf, 2_000_000)), AttachKind.Image, 1_000_001))
        assertNull(attachmentRoom(listOf(Fake(AttachKind.Pdf, 2_000_000)), AttachKind.Image, 1_000_000))
        assertNull(attachmentRoom(emptyList(), AttachKind.Pdf, 3_000_000))
    }

    @Test fun `every file goes as experimental_attachments with the text as content`() {
        val dto = ChatMessageDto(
            role = "user", content = textContent("Tóm tắt giúp mình"),
            experimental_attachments = listOf(
                AttachmentDto("data:application/pdf;base64,JVBERi0=", "application/pdf", "Hợp đồng.pdf"),
                AttachmentDto("data:image/jpeg;base64,/9j/", "image/jpeg", "photo.jpg"),
            ),
        )
        val body = json.encodeToString(ChatMessageDto.serializer(), dto)
        assertEquals(
            """{"role":"user","content":"Tóm tắt giúp mình","experimental_attachments":[{"url":"data:application/pdf;base64,JVBERi0=","contentType":"application/pdf","name":"Hợp đồng.pdf"},{"url":"data:image/jpeg;base64,/9j/","contentType":"image/jpeg","name":"photo.jpg"}]}""",
            body,
        )
        // a turn without one carries no such field (encodeDefaults=false)
        assertFalse("experimental_attachments" in json.encodeToString(ChatMessageDto.serializer(), ChatMessageDto("user", textContent("x"))))
    }

    @Test fun `a nameless file gets the server's own fallback name, a nameless picture is just a photo`() {
        assertEquals("tai-lieu.pdf", ChatAttachment("1", AttachKind.Pdf, " ", "application/pdf", ByteArray(1)).name)
        assertEquals("tai-lieu.docx", ChatAttachment("2", AttachKind.Word, "", AttachLimits.DOCX_MIME, ByteArray(1)).name)
        assertEquals("bang-tinh.xlsx", ChatAttachment("3", AttachKind.Excel, "", AttachLimits.XLSX_MIME, ByteArray(1)).name)
        assertEquals("photo.jpg", ChatAttachment("4", AttachKind.Image, "", "image/jpeg", ByteArray(1)).name)
    }

    @Test fun `earlier files are named in the history - documents by name, pictures as photo - and not sent again`() {
        val files = listOf(
            ChatAttachment("1", AttachKind.Pdf, "Hợp đồng.pdf", "application/pdf", ByteArray(1)),
            ChatAttachment("2", AttachKind.Image, "", "image/jpeg", ByteArray(1)),
        )
        assertEquals("[Attached with this message: Hợp đồng.pdf, photo]", attachmentNote(files))
        val msgs = listOf(
            ChatMessage(1, TappyChatRole.User, "Đọc giúp", attachments = files),
            ChatMessage(2, TappyChatRole.Assistant, "Đã đọc."),
            ChatMessage(3, TappyChatRole.User, "Điều 5 nói gì?"),
        )
        val out = compactHistory(msgs)
        assertEquals("Đọc giúp\n[Attached with this message: Hợp đồng.pdf, photo]", out[0].text)
        assertTrue(out[0].attachments.isEmpty())
        // a question that was only files becomes the note itself
        val only = compactHistory(listOf(ChatMessage(1, TappyChatRole.User, "", attachments = files), ChatMessage(2, TappyChatRole.User, "tiếp")))
        assertEquals("[Attached with this message: Hợp đồng.pdf, photo]", only[0].text)
    }

    @Test fun `a picture is drawn no bigger than 1600 on its longer side and its data URL length is counted as base64`() {
        assertEquals(800 to 600, AttachmentPreparer.fittedSize(800, 600, 1600))
        assertEquals(1600 to 1200, AttachmentPreparer.fittedSize(4000, 3000, 1600))
        assertEquals(900 to 1600, AttachmentPreparer.fittedSize(1800, 3200, 1600))
        assertEquals("data:image/jpeg;base64,".length + 8, AttachmentPreparer.dataUrlLength(4, "image/jpeg"))
        assertEquals("data:image/jpeg;base64,".length + 4, AttachmentPreparer.dataUrlLength(3, "image/jpeg"))
    }

    @Test fun `plain text files are read into the message - UTF-8, a byte-order mark, a long file cut, and binary refused`() {
        assertTrue(ChatTextFile.isTextFile("ghi chu.TXT") && ChatTextFile.isTextFile("a.md") && ChatTextFile.isTextFile("d.csv") && !ChatTextFile.isTextFile("a.pdf") && !ChatTextFile.isTextFile("noext"))
        val vi = "Xin chào, đây là ghi chú của mình. ".repeat(10)
        val ok = ChatTextFile.read(vi.toByteArray(Charsets.UTF_8), "ghi chu.txt", room = 5_000) as ChatTextFile.Result.Ok
        assertFalse(ok.truncated)
        assertTrue(ok.block, ok.block.startsWith("\n\n📎 ghi chu.txt\n```\nXin chào") && ok.block.endsWith("\n```\n"))
        // a UTF-8 mark is dropped
        val bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + vi.toByteArray(Charsets.UTF_8)
        assertTrue((ChatTextFile.read(bom, "a.txt", 5_000) as ChatTextFile.Result.Ok).block.contains("```\nXin chào"))
        // too long: the beginning only, and it says so
        val long = ChatTextFile.read("x".repeat(30_000).toByteArray(), "log.log", room = 24_000) as ChatTextFile.Result.Ok
        assertTrue(long.truncated && long.block.contains("📎 log.log (truncated)"))
        assertEquals("cut to the room the message has", ChatTextFile.MAX_CHARS, long.block.count { it == 'x' })
        // a fence longer than any run of backticks inside
        val fenced = ChatTextFile.read(("a ````` b ".repeat(30)).toByteArray(), "k.md", 5_000) as ChatTextFile.Result.Ok
        assertTrue(fenced.block.contains("\n``````\n"))
        // binary, empty, and no room
        assertEquals(ChatTextFile.Result.Unreadable, ChatTextFile.read(byteArrayOf(1, 0, 2, 0), "b.txt", 5_000))
        assertEquals(ChatTextFile.Result.Unreadable, ChatTextFile.read(ByteArray(0), "b.txt", 5_000))
        assertEquals(ChatTextFile.Result.Unreadable, ChatTextFile.read("   \n ".toByteArray(), "b.txt", 5_000))
        assertEquals(ChatTextFile.Result.NoRoom, ChatTextFile.read("hello".toByteArray(), "b.txt", room = 300))
    }

    @Test fun `the menu offers attaching first, the picker takes several files, and the repository sends every file as an attachment`() {
        fun src(p: String) = File("src/main/java/com/tappyai/app/chat/$p").let { if (it.exists()) it else File("app/" + it.path) }.readText()
        assertTrue(src("ChatModeMenu.kt").contains("R.string.chat_attach"))
        assertTrue("several files at once", src("ChatScreen.kt").contains("ActivityResultContracts.OpenMultipleDocuments()"))
        assertTrue(src("data/RealChatRepository.kt").contains("experimental_attachments = attachments.map {"))
        for (f in listOf("values/strings_chat.xml", "values-vi/strings_chat.xml")) {
            val xml = File("src/main/res/$f").let { if (it.exists()) it else File("app/" + it.path) }.readText()
            for (k in listOf("chat_attach", "chat_attach_hint", "chat_attach_unsupported", "chat_attach_pdf_too_large", "chat_attach_too_many_images", "chat_attach_too_many_documents", "chat_attach_too_big", "chat_attach_text_unreadable", "chat_attach_text_no_room", "chat_attach_text_truncated", "chat_attach_read_failed")) assertTrue("$f $k", "name=\"$k\"" in xml)
        }
    }
}
