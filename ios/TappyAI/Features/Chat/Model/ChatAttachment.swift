import Foundation

// Pictures and documents the person adds to a question, as the web does (`composerAttachment.ts`, `ChatInterface.tsx`; the server reads them in
// `clientInput.ts` validateAttachment). Android does the same (`chat/Attachments.kt`).
//
// Parity with the web (owner UAT 29/11: «Tappy hiện không nhận hình ảnh và file như web»): SEVERAL files per message (up to 5 pictures and 3 documents,
// together at most 3 MB), Word (.docx) and Excel (.xlsx) next to PDF (the server reads their text), and plain text files (`ChatTextFile`: read on the phone
// and put into the message). Before, one picture or one PDF.

/// What a file the composer accepts is. `word` and `excel` are DOCUMENTS like a PDF: their bytes go to the server, which reads the text.
enum ChatAttachmentKind: String, Equatable, Sendable {
    case image, pdf, word, excel

    /// A file whose text the server reads (PDF, Word, Excel), as opposed to a picture.
    var isDocument: Bool { self != .image }
}

/// The verdict on a picked file: accepted, or why it is refused.
enum AttachmentCheck: Equatable, Sendable {
    case ok(ChatAttachmentKind)
    case unsupported
    case pdfTooLarge
    /// More than 5 pictures, more than 3 documents, or the files together over 3 MB (web `attach.tooManyImages` / `tooManyPdfs` / `tooBig`).
    case tooManyImages
    case tooManyDocuments
    case tooBig

    /// The catalog key of the sentence to show when the file is refused (the web's `attach.*`); nil when accepted.
    var errorKey: String? {
        switch self {
        case .ok: return nil
        case .unsupported: return "chat.attach.unsupported"
        case .pdfTooLarge: return "chat.attach.pdfTooLarge"
        case .tooManyImages: return "chat.attach.tooManyImages"
        case .tooManyDocuments: return "chat.attach.tooManyDocuments"
        case .tooBig: return "chat.attach.tooBig"
        }
    }
}

enum ChatAttachmentLimits {
    /// The largest document the server reads (web `PDF_MAX_BYTES`, the same for PDF, Word and Excel).
    static let pdfBytes = 3_000_000
    static let pdfMime = "application/pdf"
    static let docxMime = "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
    static let xlsxMime = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
    /// The picture types the server accepts (clientInput.ts `IMAGE_ATTACHMENT_TYPES`).
    static let imageMimes: Set<String> = ["image/png", "image/jpeg", "image/webp", "image/gif"]
    /// Per message (clientInput.ts `maxImagePartsPerMessage` / `maxPdfPartsPerMessage`).
    static let maxImages = 5
    static let maxDocuments = 3
    /// All the files of one message together, after photos are shrunk (web `ATTACH_TOTAL_BYTES`): under the server's request-body ceiling.
    static let totalBytes = 3_000_000

    /// A file the system gave no type (or `application/octet-stream`) is told by its extension: Word and Excel often come that way.
    static func normalizedMime(_ mime: String?, name: String?) -> String {
        let type = (mime ?? "").lowercased()
        if !type.isEmpty && type != "application/octet-stream" { return type }
        let ext = ((name ?? "") as NSString).pathExtension.lowercased()
        switch ext {
        case "docx": return docxMime
        case "xlsx": return xlsxMime
        default: return type
        }
    }
}

/// Whether a file may be sent: a PNG / JPEG / WEBP / GIF picture, or a PDF / Word / Excel document up to 3 000 000 bytes; nothing else. Pure.
/// The web applies no size limit to a picture here (the server bounds it, and the app shrinks a photo before it goes), only to a document.
/// `name` is read only when the system gave no type (Word / Excel by extension). Plain text files are NOT attachments: see `ChatTextFile`.
func attachmentCheck(mime: String?, byteCount: Int, name: String? = nil) -> AttachmentCheck {
    let type = ChatAttachmentLimits.normalizedMime(mime, name: name)
    if ChatAttachmentLimits.imageMimes.contains(type) { return .ok(.image) }
    let kind: ChatAttachmentKind
    switch type {
    case ChatAttachmentLimits.pdfMime: kind = .pdf
    case ChatAttachmentLimits.docxMime: kind = .word
    case ChatAttachmentLimits.xlsxMime: kind = .excel
    default: return .unsupported
    }
    return byteCount > ChatAttachmentLimits.pdfBytes ? .pdfTooLarge : .ok(kind)
}

/// Can one more file of `kind` and `byteCount` join the ones already chosen? nil = yes; otherwise the refusal. Pure (web `checkAddition`).
func attachmentRoom(current: [ChatAttachment], kind: ChatAttachmentKind, byteCount: Int) -> AttachmentCheck? {
    let documents = current.filter { $0.kind.isDocument }.count
    let images = current.count - documents
    if kind.isDocument, documents >= ChatAttachmentLimits.maxDocuments { return .tooManyDocuments }
    if !kind.isDocument, images >= ChatAttachmentLimits.maxImages { return .tooManyImages }
    if current.reduce(0, { $0 + $1.byteCount }) + byteCount > ChatAttachmentLimits.totalBytes { return .tooBig }
    return nil
}

/// A picture or document on a question, with its bytes (held in memory for the session: a retry sends the question again).
struct ChatAttachment: Equatable, Sendable, Identifiable {
    let id: String
    let kind: ChatAttachmentKind
    /// The file's name as the person knows it (a document's name is what the bubble and the server show).
    let name: String
    /// The type the data URL declares: a document's type or one of the four picture types.
    let mime: String
    let data: Data
    /// Where the server keeps this picture once it was uploaded for the saved conversation (`POST /api/chat-media` → `media.path`). Nil until then.
    /// A picture that came back with a reopened conversation has a path and NO bytes.
    var remotePath: String?
    /// The signed link the server gave for a picture of a reopened conversation (valid about 6 hours, new at every read). Never saved.
    var remoteURL: URL?
    /// A picture the server no longer has (a reopened conversation whose picture is gone): drawn as a quiet placeholder.
    var isGone: Bool = false

    init(id: String = UUID().uuidString, kind: ChatAttachmentKind, name: String, mime: String, data: Data,
         remotePath: String? = nil, remoteURL: URL? = nil, isGone: Bool = false) {
        self.id = id
        self.remotePath = remotePath
        self.remoteURL = remoteURL
        self.isGone = isGone
        self.kind = kind
        let trimmed = name.trimmingCharacters(in: .whitespacesAndNewlines)
        // The server's own fallback for a nameless document (clientInput.ts); a nameless picture is just a photo.
        let fallback: String
        switch kind {
        case .pdf: fallback = "tai-lieu.pdf"
        case .word: fallback = "tai-lieu.docx"
        case .excel: fallback = "bang-tinh.xlsx"
        case .image: fallback = "photo.jpg"
        }
        self.name = trimmed.isEmpty ? fallback : trimmed
        self.mime = mime
        self.data = data
    }

    var byteCount: Int { data.count }

    /// `data:<type>;base64,...` - the type must be the one the attachment declares (the server rejects a mismatch).
    var dataURL: String { "data:\(mime);base64,\(data.base64EncodedString())" }

    /// One entry of the request's `experimental_attachments` (the AI SDK's shape: `url`, `contentType`, `name`).
    var wireObject: [String: String] { ["url": dataURL, "contentType": mime, "name": name] }

    /// Compared without the bytes: a message list diffed on every streamed character must not compare megabytes.
    static func == (lhs: ChatAttachment, rhs: ChatAttachment) -> Bool {
        lhs.id == rhs.id && lhs.kind == rhs.kind && lhs.name == rhs.name && lhs.mime == rhs.mime && lhs.data.count == rhs.data.count
            && lhs.remotePath == rhs.remotePath && lhs.remoteURL == rhs.remoteURL && lhs.isGone == rhs.isGone
    }
}

extension MessagePayload {
    /// The words that stand for an attachment where only text can go (an earlier question in the history, a saved conversation).
    static func attachmentNote(_ attachment: ChatAttachment) -> String {
        attachmentNote([attachment])
    }

    /// The same for all the files of one question: documents by name, pictures as «photo»: `[Attached with this message: a.pdf, photo]`.
    static func attachmentNote(_ attachments: [ChatAttachment]) -> String {
        let names = attachments.map { $0.kind.isDocument ? $0.name : "photo" }
        return "[Attached with this message: \(names.joined(separator: ", "))]"
    }

    /// What a saved conversation holds: the text alone. A question that was only files is saved as the note naming them, so it is not an empty message.
    static func saved(from messages: [ChatMessage]) -> [MessagePayload] {
        messages.map { message in
            // The pictures the server already holds (uploaded for this save, or brought back by a reopened conversation) go as REFERENCES: the
            // server keeps only the ones it is sent again, so every save repeats them for the old messages too.
            let refs = message.attachments.compactMap { attachment -> StoredAttachmentRef? in
                guard attachment.kind == .image, let path = attachment.remotePath else { return nil }
                return StoredAttachmentRef(path: path, contentType: attachment.mime, name: attachment.name)
            }
            // A reply's pictures and place cards are sent back as received (web 6c060e3): the save replaces the whole row.
            let media = message.role == .assistant ? message.storedMedia : []
            guard !message.attachments.isEmpty,
                  message.content.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else {
                return MessagePayload(role: message.role.rawValue, content: message.content, refs: refs, media: media)
            }
            return MessagePayload(role: message.role.rawValue, content: attachmentNote(message.attachments), refs: refs, media: media)
        }
    }

    /// A saved question that was only files reads back as the note naming them; with its pictures on screen the note is redundant.
    static func isAttachmentNote(_ text: String) -> Bool {
        let t = text.trimmingCharacters(in: .whitespacesAndNewlines)
        return t.hasPrefix("[Attached with this message:") && t.hasSuffix("]")
    }

    /// The history one request sends. The latest question carries its files; an earlier one is NOT sent again (it would resend
    /// megabytes every turn): its text names the files instead, as Android's history compaction and the web's note do.
    static func history(from messages: [ChatMessage]) -> [MessagePayload] {
        let lastUser = messages.lastIndex(where: { $0.isUser })
        return messages.enumerated().map { index, message in
            guard !message.attachments.isEmpty else {
                return MessagePayload(role: message.role.rawValue, content: message.content)
            }
            // A picture of a reopened conversation has no bytes on the phone: it goes as its note, never as an empty data URL.
            if index == lastUser, message.attachments.allSatisfy({ !$0.data.isEmpty }) {
                return MessagePayload(role: message.role.rawValue, content: message.content, attachments: message.attachments)
            }
            let note = attachmentNote(message.attachments)
            let text = message.content.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? note : "\(message.content)\n\(note)"
            return MessagePayload(role: message.role.rawValue, content: text)
        }
    }
}
