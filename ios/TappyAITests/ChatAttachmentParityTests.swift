import XCTest
@testable import TappyAI

/// Owner UAT 29/11: «Tappy hiện không nhận hình ảnh và file như web». The web takes SEVERAL files per message (5 pictures, 3 documents, 3 MB together),
/// Word and Excel next to PDF, and plain text files read into the message (`composerAttachment.ts`, `textFile.ts`, `clientInput.ts`).
final class ChatAttachmentParityRulesTests: XCTestCase {

    // MARK: - Word and Excel are documents like a PDF

    func testWordAndExcelAreAcceptedAsDocuments() {
        XCTAssertEqual(attachmentCheck(mime: ChatAttachmentLimits.docxMime, byteCount: 2_000_000), .ok(.word))
        XCTAssertEqual(attachmentCheck(mime: ChatAttachmentLimits.xlsxMime, byteCount: 2_000_000), .ok(.excel))
        XCTAssertTrue(ChatAttachmentKind.word.isDocument)
        XCTAssertTrue(ChatAttachmentKind.excel.isDocument)
        XCTAssertFalse(ChatAttachmentKind.image.isDocument)
    }

    func testADocumentOverThreeMillionBytesIsTooLargeWhateverItsKind() {
        XCTAssertEqual(attachmentCheck(mime: ChatAttachmentLimits.docxMime, byteCount: 3_000_001), .pdfTooLarge)
        XCTAssertEqual(attachmentCheck(mime: ChatAttachmentLimits.xlsxMime, byteCount: 3_000_001), .pdfTooLarge)
    }

    func testAnOfficeFileWithNoTypeIsToldByItsExtension() {
        XCTAssertEqual(attachmentCheck(mime: nil, byteCount: 10, name: "Bao cao.docx"), .ok(.word))
        XCTAssertEqual(attachmentCheck(mime: "application/octet-stream", byteCount: 10, name: "so lieu.XLSX"), .ok(.excel))
        XCTAssertEqual(ChatAttachmentLimits.normalizedMime(nil, name: "a.docx"), ChatAttachmentLimits.docxMime)
        // an extension never turns an unknown file into a document
        XCTAssertEqual(attachmentCheck(mime: nil, byteCount: 10, name: "a.zip"), .unsupported)
        XCTAssertEqual(attachmentCheck(mime: "application/msword", byteCount: 10, name: "old.doc"), .unsupported)
    }

    func testANamelessDocumentGetsTheServersOwnName() {
        XCTAssertEqual(ChatAttachment(kind: .word, name: " ", mime: ChatAttachmentLimits.docxMime, data: Data([1])).name, "tai-lieu.docx")
        XCTAssertEqual(ChatAttachment(kind: .excel, name: "", mime: ChatAttachmentLimits.xlsxMime, data: Data([1])).name, "bang-tinh.xlsx")
        XCTAssertEqual(ChatAttachment(kind: .pdf, name: "", mime: "application/pdf", data: Data([1])).name, "tai-lieu.pdf")
    }

    // MARK: - Several files, within the server's counts and size

    private func photo(_ bytes: Int = 100) -> ChatAttachment {
        ChatAttachment(kind: .image, name: "", mime: "image/jpeg", data: Data(count: bytes))
    }

    private func document(_ bytes: Int = 100) -> ChatAttachment {
        ChatAttachment(kind: .pdf, name: "a.pdf", mime: "application/pdf", data: Data(count: bytes))
    }

    func testUpToFivePicturesAndThreeDocumentsAreAllowed() {
        XCTAssertNil(attachmentRoom(current: [], kind: .image, byteCount: 10))
        XCTAssertNil(attachmentRoom(current: Array(repeating: photo(), count: 4), kind: .image, byteCount: 10))
        XCTAssertNil(attachmentRoom(current: Array(repeating: document(), count: 2), kind: .word, byteCount: 10))
    }

    func testASixthPictureIsRefused() {
        XCTAssertEqual(attachmentRoom(current: Array(repeating: photo(), count: 5), kind: .image, byteCount: 10), .tooManyImages)
        XCTAssertEqual(AttachmentCheck.tooManyImages.errorKey, "chat.attach.tooManyImages")
    }

    func testAFourthDocumentIsRefused() {
        XCTAssertEqual(attachmentRoom(current: Array(repeating: document(), count: 3), kind: .excel, byteCount: 10), .tooManyDocuments)
        XCTAssertEqual(AttachmentCheck.tooManyDocuments.errorKey, "chat.attach.tooManyDocuments")
        // pictures are counted apart from documents
        XCTAssertNil(attachmentRoom(current: Array(repeating: document(), count: 3), kind: .image, byteCount: 10))
    }

    func testFilesTogetherOverThreeMillionBytesAreRefused() {
        let held = [document(2_000_000)]
        XCTAssertNil(attachmentRoom(current: held, kind: .image, byteCount: 1_000_000))
        XCTAssertEqual(attachmentRoom(current: held, kind: .image, byteCount: 1_000_001), .tooBig)
        XCTAssertEqual(AttachmentCheck.tooBig.errorKey, "chat.attach.tooBig")
    }

    func testTheNoteNamesEveryFileOfAQuestion() {
        XCTAssertEqual(MessagePayload.attachmentNote([document(), photo()]), "[Attached with this message: a.pdf, photo]")
        XCTAssertEqual(MessagePayload.attachmentNote(document()), "[Attached with this message: a.pdf]")
    }

    func testAPreparedPictureCanNeverPushTheRequestPastTheServersBodyCeiling() {
        // The server refuses a body over 4 500 000 bytes (413 body_too_large); the picture bound alone (8 000 000 characters) was above it.
        XCTAssertLessThanOrEqual(AttachmentPreparer.maxPreparedDataURLChars, 4_000_000)
        XCTAssertLessThan(AttachmentPreparer.maxPreparedDataURLChars, 4_500_000)
        XCTAssertLessThanOrEqual(AttachmentPreparer.maxPreparedDataURLChars, AttachmentPreparer.maxImageDataURLChars)
    }

    func testANetworkErrorTagCarriesTheStatusAndTheServersCode() {
        XCTAssertEqual(AppError.network(status: 413, code: "body_too_large").diagnosticTag, "AppError.network(status=413 code=body_too_large)")
        XCTAssertEqual(AppError.network(status: 400, code: "invalid_content").diagnosticTag, "AppError.network(status=400 code=invalid_content)")
        XCTAssertEqual(AppError.network(status: 500, code: nil).diagnosticTag, "AppError.network(status=500)")
        XCTAssertEqual(AppError.network(status: nil, code: nil).diagnosticTag, "AppError.network")
        // a code that is not a short identifier (it could be user text) is left out
        XCTAssertEqual(AppError.network(status: 400, code: "a message with spaces").diagnosticTag, "AppError.network(status=400)")
    }

    func testTheLatestQuestionCarriesAllItsFilesAnEarlierOneOnlyNamesThem() {
        let first = ChatMessage(role: .user, content: "Đọc giúp", attachments: [document(), photo()])
        let reply = ChatMessage(role: .assistant, content: "Xong")
        let second = ChatMessage(role: .user, content: "Còn cái này", attachments: [photo(), photo()])
        let payloads = MessagePayload.history(from: [first, reply, second])
        XCTAssertEqual(payloads[0].content, "Đọc giúp\n[Attached with this message: a.pdf, photo]")
        XCTAssertTrue(payloads[0].attachments.isEmpty)
        XCTAssertEqual(payloads[2].attachments.count, 2)
    }
}

/// The composer's staged files in the view model, several at once.
@MainActor
final class ChatAttachmentParityStateTests: XCTestCase {

    private func makeViewModel(_ streaming: StreamingClient = SequencedChatStreaming([])) -> ChatViewModel {
        let session = SessionStore(storage: InMemoryTokenStorage())
        session.bootstrap()
        return ChatViewModel(service: ChatService(api: MockAPIClient(), streaming: streaming), session: session)
    }

    func testSeveralFilesAreStagedAndOneCanBeTakenOff() {
        let vm = makeViewModel()
        vm.attach(mime: "application/pdf", name: "a.pdf", byteCount: 10, data: Data(count: 10))
        vm.attach(mime: ChatAttachmentLimits.docxMime, name: "b.docx", byteCount: 10, data: Data(count: 10))
        vm.attach(mime: "image/jpeg", name: "", byteCount: 10, data: Data(count: 10))
        XCTAssertEqual(vm.stagedAttachments.map(\.kind), [.pdf, .word, .image])
        XCTAssertNil(vm.attachError)
        let id = vm.stagedAttachments[1].id
        vm.removeAttachment(id: id)
        XCTAssertEqual(vm.stagedAttachments.map(\.kind), [.pdf, .image])
    }

    func testAnOfficeFileWithNoTypeIsStagedWithTheTypeItsExtensionNames() {
        let vm = makeViewModel()
        vm.attach(mime: nil, name: "so lieu.xlsx", byteCount: 10, data: Data(count: 10))
        XCTAssertEqual(vm.stagedAttachment?.kind, .excel)
        XCTAssertEqual(vm.stagedAttachment?.mime, ChatAttachmentLimits.xlsxMime)
    }

    func testTheFourthDocumentIsRefusedWithTheSentenceAndTheOthersStay() {
        let vm = makeViewModel()
        for i in 1...3 { vm.attach(mime: "application/pdf", name: "\(i).pdf", byteCount: 10, data: Data(count: 10)) }
        vm.attach(mime: "application/pdf", name: "4.pdf", byteCount: 10, data: Data(count: 10))
        XCTAssertEqual(vm.stagedAttachments.count, 3)
        XCTAssertEqual(vm.attachError, NSLocalizedString("chat.attach.tooManyDocuments", comment: ""))
    }

    func testFilesPastTheTotalSizeAreRefused() {
        let vm = makeViewModel()
        vm.attach(mime: "application/pdf", name: "a.pdf", byteCount: 2_000_000, data: Data(count: 2_000_000))
        vm.attach(mime: "image/jpeg", name: "", byteCount: 1_500_000, data: Data(count: 1_500_000))
        XCTAssertEqual(vm.stagedAttachments.count, 1)
        XCTAssertEqual(vm.attachError, NSLocalizedString("chat.attach.tooBig", comment: ""))
    }

    func testAllStagedFilesGoOutWithTheQuestionAndAreThenCleared() async throws {
        let streaming = SequencedChatStreaming([.init(lines: ["0:\"Xong\"", "d:{\"finishReason\":\"stop\"}"])])
        let vm = makeViewModel(streaming)
        vm.attach(mime: "application/pdf", name: "a.pdf", byteCount: 8, data: Data("%PDF-1.4".utf8))
        vm.attach(mime: ChatAttachmentLimits.xlsxMime, name: "b.xlsx", byteCount: 3, data: Data([1, 2, 3]))
        vm.inputText = "Xem giúp"
        vm.send()
        await waitUntil { !vm.isStreaming && streaming.sentEndpoints.count == 1 }
        XCTAssertTrue(vm.stagedAttachments.isEmpty)
        XCTAssertEqual(vm.messages.first?.attachments.count, 2)
        let body = try XCTUnwrap(streaming.sentEndpoints[0].body)
        let object = try XCTUnwrap(JSONSerialization.jsonObject(with: body) as? [String: Any])
        let rows = try XCTUnwrap(object["messages"] as? [[String: Any]])
        let list = try XCTUnwrap(rows[0]["experimental_attachments"] as? [[String: String]])
        XCTAssertEqual(list.map { $0["name"] }, ["a.pdf", "b.xlsx"])
        XCTAssertEqual(list[1]["contentType"], ChatAttachmentLimits.xlsxMime)
    }

    func testATextFileGoesIntoTheMessageBoxAndIsNotAnAttachment() {
        let vm = makeViewModel()
        vm.inputText = "Tóm tắt giúp"
        vm.attachTextFile(name: "ghi chu.txt", data: Data("Xin chào Tappy".utf8))
        XCTAssertTrue(vm.stagedAttachments.isEmpty)
        XCTAssertTrue(vm.inputText.hasPrefix("Tóm tắt giúp"))
        XCTAssertTrue(vm.inputText.contains("📎 ghi chu.txt"))
        XCTAssertTrue(vm.inputText.contains("Xin chào Tappy"))
        XCTAssertNil(vm.attachError)
    }

    func testAnEmptyTextFileSaysItCannotBeRead() {
        let vm = makeViewModel()
        vm.attachTextFile(name: "rong.txt", data: Data())
        XCTAssertEqual(vm.inputText, "")
        XCTAssertEqual(vm.attachError, NSLocalizedString("chat.attach.textUnreadable", comment: ""))
    }
}

/// The plain text files (web `textFile.ts`).
final class ChatTextFileTests: XCTestCase {

    func testTheTextExtensionsAreTheWebs() {
        for name in ["a.txt", "b.MD", "c.markdown", "d.csv", "e.tsv", "f.json", "g.log", "h.text"] {
            XCTAssertTrue(ChatTextFile.isTextFile(name: name), name)
        }
        for name in ["a.pdf", "b.docx", "c.jpg", "noext", "d.txt.exe"] {
            XCTAssertFalse(ChatTextFile.isTextFile(name: name), name)
        }
    }

    func testUtf8WithAndWithoutAMarkAndUtf16AreDecoded() {
        XCTAssertEqual(ChatTextFile.decode(Data("Việt Nam".utf8)), "Việt Nam")
        XCTAssertEqual(ChatTextFile.decode(Data([0xEF, 0xBB, 0xBF] + Array("Việt".utf8))), "Việt")
        let utf16 = Data([0xFF, 0xFE]) + "Việt".data(using: .utf16LittleEndian)!
        XCTAssertEqual(ChatTextFile.decode(utf16), "Việt")
    }

    func testAFileCutInTheMiddleOfACharacterIsStillUtf8() {
        let whole = Array("ăn phở".utf8)
        XCTAssertEqual(ChatTextFile.decode(Data(whole.dropLast(1))), "ăn ph")
    }

    func testTheBlockHasTheNameAndAFenceLongerThanAnyRunInTheText() {
        let block = ChatTextFile.block(name: "m.md", content: "a ``` b", truncated: false)
        XCTAssertTrue(block.contains("📎 m.md"))
        XCTAssertTrue(block.contains("\n````\na ``` b\n````\n"))
        XCTAssertTrue(ChatTextFile.block(name: "m.md", content: "x", truncated: true).contains("(truncated)"))
    }

    func testAShortFileIsReadWhole() {
        guard case .ok(let block, let truncated) = ChatTextFile.read(data: Data("một hai ba".utf8), name: "a.txt", room: 5_000) else {
            return XCTFail("expected a readable file")
        }
        XCTAssertFalse(truncated)
        XCTAssertTrue(block.contains("một hai ba"))
    }

    func testALongFileIsCutToTheRoomLeft() {
        let long = String(repeating: "a", count: 30_000)
        guard case .ok(let block, let truncated) = ChatTextFile.read(data: Data(long.utf8), name: "a.txt", room: 1_000) else {
            return XCTFail("expected a cut file")
        }
        XCTAssertTrue(truncated)
        XCTAssertLessThan(block.count, 1_100, "cut to what still fits")
    }

    func testNoRoomLeftIsARefusal() {
        XCTAssertEqual(ChatTextFile.read(data: Data("abc".utf8), name: "a.txt", room: 300), .noRoom)
    }

    func testAnEmptyOrBinaryFileCannotBeRead() {
        XCTAssertEqual(ChatTextFile.read(data: Data(), name: "a.txt", room: 5_000), .unreadable)
        XCTAssertEqual(ChatTextFile.read(data: Data([0x50, 0x4B, 0x00, 0x03, 0x04]), name: "a.txt", room: 5_000), .unreadable)
        XCTAssertEqual(ChatTextFile.read(data: Data("   \n ".utf8), name: "a.txt", room: 5_000), .unreadable)
    }
}
