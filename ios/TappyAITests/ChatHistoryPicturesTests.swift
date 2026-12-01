import XCTest
@testable import TappyAI

/// Pictures in the saved conversation (web release fd146e1): saved as REFERENCES from `POST /api/chat-media`, read back as signed links.
final class ChatHistoryPicturesTests: XCTestCase {
    private func decode(_ json: String) throws -> Conversation.ConversationMessage {
        try JSONDecoder().decode(Conversation.ConversationMessage.self, from: Data(json.utf8))
    }

    func testAMessageWithoutPicturesDecodesAsBefore() throws {
        let m = try decode(#"{"role":"user","content":"hi"}"#)
        XCTAssertTrue(m.attachments.isEmpty)
        XCTAssertEqual(m.chatMessage(id: "0").content, "hi")
    }

    func testPicturesComeBackWithTheirSignedLink() throws {
        let m = try decode(#"{"role":"user","content":"Look","attachments":[{"path":"u1/a.jpg","contentType":"image/jpeg","url":"https://x.example/a?sig=1"},{"path":"u1/b.jpg","contentType":"image/jpeg"}]}"#)
        let shown = m.chatMessage(id: "3")
        XCTAssertEqual(shown.attachments.count, 2)
        XCTAssertEqual(shown.attachments[0].remotePath, "u1/a.jpg")
        XCTAssertEqual(shown.attachments[0].remoteURL?.absoluteString, "https://x.example/a?sig=1")
        XCTAssertFalse(shown.attachments[0].isGone)
        XCTAssertTrue(shown.attachments[1].isGone, "a picture without a link is gone")
    }

    func testTheSavedNoteIsHiddenWhenThePicturesAreOnScreen() throws {
        let m = try decode(#"{"role":"user","content":"[Attached with this message: photo]","attachments":[{"path":"u1/a.jpg","url":"https://x.example/a"}]}"#)
        XCTAssertEqual(m.chatMessage(id: "0").content, "")
        let lost = try decode(#"{"role":"user","content":"[Attached with this message: photo]"}"#)
        XCTAssertEqual(lost.chatMessage(id: "0").content, "[Attached with this message: photo]", "no pictures: the note stays")
    }

    func testASaveCarriesPathsNotBytesOrLinks() throws {
        let uploaded = ChatAttachment(kind: .image, name: "p.jpg", mime: "image/jpeg", data: Data([1, 2, 3]), remotePath: "u1/p.jpg")
        let notYet = ChatAttachment(kind: .image, name: "q.jpg", mime: "image/jpeg", data: Data([4]))
        let messages = [ChatMessage(role: .user, content: "see", attachments: [uploaded, notYet]), ChatMessage(role: .assistant, content: "ok")]
        let payloads = MessagePayload.saved(from: messages)
        let json = String(decoding: try JSONEncoder().encode(payloads), as: UTF8.self)
        XCTAssertTrue(json.contains(#""path":"u1\/p.jpg""#) || json.contains(#""path":"u1/p.jpg""#), json)
        XCTAssertFalse(json.contains("q.jpg"), "a picture the server does not hold yet is not referenced")
        XCTAssertFalse(json.contains("base64"))
        XCTAssertFalse(json.contains("url"))
        // The reply has no `attachments` key at all.
        let reply = String(decoding: try JSONEncoder().encode(payloads[1]), as: UTF8.self)
        XCTAssertFalse(reply.contains("attachments"), reply)
    }

    /// Owner UAT 1/12 (build 340): the pictures were gone from the history because the app's shared encoder writes `content_type`, and the
    /// server reads `contentType`. The encoder a saved conversation goes through must keep the key as written.
    func testTheSavedConversationKeepsContentTypeAsWritten() throws {
        let uploaded = ChatAttachment(kind: .image, name: "p.jpg", mime: "image/jpeg", data: Data([1]), remotePath: "u1/p.jpg")
        let payloads = MessagePayload.saved(from: [ChatMessage(role: .user, content: "see", attachments: [uploaded])])
        let save = String(decoding: try ChatService.plainEncoder.encode(SaveConversationRequest(title: "t", category: "general", messages: payloads)), as: UTF8.self)
        XCTAssertTrue(save.contains("\"contentType\""), save)
        XCTAssertFalse(save.contains("content_type"), save)
        let update = String(decoding: try ChatService.plainEncoder.encode(UpdateConversationRequest(id: "1", messages: payloads)), as: UTF8.self)
        XCTAssertTrue(update.contains("\"contentType\""), update)
        XCTAssertFalse(update.contains("content_type"), update)
    }

    func testAnOldMessageIsSentAgainWithItsPictures() throws {
        // A reopened conversation is saved again: the old question's picture (path, no bytes) must go again or the server drops it.
        let m = try decode(#"{"role":"user","content":"old","attachments":[{"path":"u1/a.jpg","contentType":"image/jpeg","url":"https://x.example/a"}]}"#)
        let payloads = MessagePayload.saved(from: [m.chatMessage(id: "0")])
        let json = String(decoding: try JSONEncoder().encode(payloads[0]), as: UTF8.self)
        XCTAssertTrue(json.contains("u1") && json.contains("a.jpg"), json)
    }

    func testAStoredReportKeepsItsDocumentMark() throws {
        let m = try decode(##"{"role":"assistant","content":"# Báo cáo\n## A","document":{"kind":"report","title":"Thị trường xe","sourceCount":7}}"##)
        let shown = m.chatMessage(id: "1")
        XCTAssertEqual(shown.reportDocument?.title, "Thị trường xe")
        XCTAssertEqual(shown.reportDocument?.sourceCount, 7)
        XCTAssertEqual(shown.content, "# Báo cáo\n## A", "the stored text is unchanged")
        let plain = try decode(#"{"role":"assistant","content":"hi"}"#)
        XCTAssertNil(plain.chatMessage(id: "2").reportDocument)
        let other = try decode(#"{"role":"assistant","content":"x","document":{"kind":"other","title":"t","sourceCount":0}}"#)
        XCTAssertNil(other.chatMessage(id: "3").reportDocument, "only kind report is a report")
    }

    func testAPictureWithoutBytesIsNotSentToTheModelAgain() {
        let gone = ChatAttachment(kind: .image, name: "p.jpg", mime: "image/jpeg", data: Data(), remotePath: "u1/p.jpg", remoteURL: nil)
        let history = MessagePayload.history(from: [ChatMessage(role: .user, content: "q", attachments: [gone])])
        XCTAssertTrue(history[0].attachments.isEmpty)
        XCTAssertTrue(history[0].content.contains("[Attached with this message"))
    }
}
