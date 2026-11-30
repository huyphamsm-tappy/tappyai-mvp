package com.tappyai.app.chat

import android.net.Uri
import com.tappyai.app.R

// Pictures and documents the person adds to a question, as the web does (`composerAttachment.ts`, `ChatInterface.tsx`; the server reads
// them in `clientInput.ts` validateAttachment) and as iOS now does (`ChatAttachment.swift`, 29/11, owner UAT «Tappy hiện không nhận hình ảnh
// và file như web»): SEVERAL files per message (up to 5 pictures and 3 documents, together at most 3 MB), Word (.docx) and Excel (.xlsx) next
// to PDF (the server reads their text), and plain text files (`ChatTextFile`: read on the phone and put into the message). Before, one
// picture or one PDF.

/** What a file the composer accepts is. Word and Excel are DOCUMENTS like a PDF: their bytes go to the server, which reads the text. */
enum class AttachKind {
    Image, Pdf, Word, Excel;

    /** A file whose text the server reads (PDF, Word, Excel), as opposed to a picture. */
    val isDocument: Boolean get() = this != Image
}

/** The verdict on a picked file: accepted, or why it is refused. */
sealed interface AttachVerdict {
    data class Ok(val kind: AttachKind) : AttachVerdict
    data object Unsupported : AttachVerdict
    data object PdfTooLarge : AttachVerdict
    /** More than 5 pictures (web `attach.tooManyImages`). */
    data object TooManyImages : AttachVerdict
    /** More than 3 documents (web `attach.tooManyPdfs`). */
    data object TooManyDocuments : AttachVerdict
    /** The files together over 3 MB (web `attach.tooBig`). */
    data object TooBig : AttachVerdict

    /** The sentence to show when the file is refused (the web's `attach.*`); null when accepted. */
    val errorRes: Int?
        get() = when (this) {
            is Ok -> null
            Unsupported -> R.string.chat_attach_unsupported
            PdfTooLarge -> R.string.chat_attach_pdf_too_large
            TooManyImages -> R.string.chat_attach_too_many_images
            TooManyDocuments -> R.string.chat_attach_too_many_documents
            TooBig -> R.string.chat_attach_too_big
        }
}

object AttachLimits {
    /** The largest document the server reads (web `PDF_MAX_BYTES`, the same for PDF, Word and Excel). */
    const val DOCUMENT_BYTES = 3_000_000L
    const val PDF_MIME = com.tappyai.app.chat.data.PDF_MIME
    const val DOCX_MIME = "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
    const val XLSX_MIME = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
    /** The picture types the server accepts (clientInput.ts `IMAGE_ATTACHMENT_TYPES`). */
    val imageMimes: Set<String> = setOf("image/png", "image/jpeg", "image/webp", "image/gif")
    /** Per message (clientInput.ts `maxImagePartsPerMessage` / `maxPdfPartsPerMessage`). */
    const val MAX_IMAGES = 5
    const val MAX_DOCUMENTS = 3
    /** All the files of one message together, after photos are shrunk (web `ATTACH_TOTAL_BYTES`): under the server's request-body ceiling. */
    const val TOTAL_BYTES = 3_000_000L
    /** The server refuses a picture whose data URL is longer than this (clientInput.ts `maxImageDataUrlChars`). */
    const val MAX_IMAGE_DATA_URL_CHARS = 8_000_000
    /** At most this many files of one picking are looked at (the web's `attachableList`). */
    const val MAX_PICKED_AT_ONCE = 12

    /** A file the system gave no type (or `application/octet-stream`) is told by its extension: Word and Excel often come that way. */
    fun normalizedMime(mime: String?, name: String?): String {
        val type = mime.orEmpty().lowercase()
        if (type.isNotEmpty() && type != "application/octet-stream") return type
        return when (name.orEmpty().substringAfterLast('.', "").lowercase()) {
            "docx" -> DOCX_MIME
            "xlsx" -> XLSX_MIME
            else -> type
        }
    }
}

/**
 * Whether a file may be sent: a PNG / JPEG / WEBP / GIF picture, or a PDF / Word / Excel document up to 3 000 000 bytes; nothing else. Pure.
 * The web applies no size limit to a picture here (the server bounds it, and the app shrinks a photo before it goes), only to a document.
 * [name] is read only when the system gave no type (Word / Excel by extension). Plain text files are NOT attachments: see [ChatTextFile].
 */
fun attachmentCheck(mime: String?, sizeBytes: Long?, name: String? = null): AttachVerdict {
    val type = AttachLimits.normalizedMime(mime, name)
    if (type in AttachLimits.imageMimes) return AttachVerdict.Ok(AttachKind.Image)
    val kind = when (type) {
        AttachLimits.PDF_MIME -> AttachKind.Pdf
        AttachLimits.DOCX_MIME -> AttachKind.Word
        AttachLimits.XLSX_MIME -> AttachKind.Excel
        else -> return AttachVerdict.Unsupported
    }
    return if ((sizeBytes ?: 0L) > AttachLimits.DOCUMENT_BYTES) AttachVerdict.PdfTooLarge else AttachVerdict.Ok(kind)
}

/** What [attachmentRoom] needs to know of a file already chosen. */
interface AttachedFile {
    val kind: AttachKind
    val sizeBytes: Long
}

/** Can one more file of [kind] and [sizeBytes] join the ones already chosen? null = yes; otherwise the refusal. Pure (web `checkAddition`). */
fun attachmentRoom(current: List<AttachedFile>, kind: AttachKind, sizeBytes: Long): AttachVerdict? {
    val documents = current.count { it.kind.isDocument }
    val images = current.size - documents
    if (kind.isDocument && documents >= AttachLimits.MAX_DOCUMENTS) return AttachVerdict.TooManyDocuments
    if (!kind.isDocument && images >= AttachLimits.MAX_IMAGES) return AttachVerdict.TooManyImages
    if (current.sumOf { it.sizeBytes } + sizeBytes > AttachLimits.TOTAL_BYTES) return AttachVerdict.TooBig
    return null
}

/**
 * A picture or document on a question, with its bytes (held in memory for the session: a retry sends the question again). A picture's bytes
 * are the shrunk JPEG that goes to the server; [uri] is the original, only for drawing it.
 */
class ChatAttachment(
    val id: String,
    override val kind: AttachKind,
    name: String,
    /** The type the data URL declares: a document's type or one of the four picture types. */
    val mime: String,
    val bytes: ByteArray,
    val uri: Uri? = null,
) : AttachedFile {
    /** The file's name as the person knows it; a nameless document gets the server's own fallback (clientInput.ts), a nameless picture is just a photo. */
    val name: String = name.trim().ifEmpty {
        when (kind) {
            AttachKind.Pdf -> "tai-lieu.pdf"
            AttachKind.Word -> "tai-lieu.docx"
            AttachKind.Excel -> "bang-tinh.xlsx"
            AttachKind.Image -> "photo.jpg"
        }
    }
    override val sizeBytes: Long get() = bytes.size.toLong()

    override fun equals(other: Any?): Boolean = other is ChatAttachment && other.id == id
    override fun hashCode(): Int = id.hashCode()
}

/** The words that stand for attachments where only text can go (an earlier question in the history): `[Attached with this message: a.pdf, photo]`. */
fun attachmentNote(attachments: List<ChatAttachment>): String =
    "[Attached with this message: ${attachments.joinToString(", ") { if (it.kind.isDocument) it.name else "photo" }}]"

/** The largest document the server reads (web PDF_MAX_BYTES) — the same limit, under its older name. */
const val PDF_LIMIT_BYTES = AttachLimits.DOCUMENT_BYTES

/** How many bytes a stream holds, counted only up to [cap] (review 01/11: the length of a file whose provider reports no size). */
fun countBytesUpTo(input: java.io.InputStream, cap: Long): Long {
    val buf = ByteArray(8192)
    var total = 0L
    while (total < cap) {
        val n = input.read(buf, 0, minOf(buf.size.toLong(), cap - total).toInt())
        if (n < 0) break
        total += n
    }
    return total
}

/** The types the picker offers: pictures, PDF, Word, Excel and plain text (the web's `ATTACH_ACCEPT`). A refused file is rare, and says why. */
val ATTACHABLE_TYPES: Array<String> = arrayOf(
    "image/*", AttachLimits.PDF_MIME, AttachLimits.DOCX_MIME, AttachLimits.XLSX_MIME,
    "text/plain", "text/markdown", "text/csv", "text/tab-separated-values", "application/json", "application/octet-stream",
    // 30/11 on a Samsung SM-A127F: the system files app lists a .csv as `text/comma-separated-values` (or `application/csv` / `application/vnd.ms-excel`),
    // none of which was offered, so the picker GREYED OUT every CSV. Any text/* type is a text file the phone can read (ChatTextFile, by extension).
    "text/*", "text/comma-separated-values", "application/csv", "application/vnd.ms-excel",
)
