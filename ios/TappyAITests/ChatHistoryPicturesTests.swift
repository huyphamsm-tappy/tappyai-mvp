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

    // MARK: - Pictures and place cards of a reply (web 6c060e3)

    func testAReplysMediaIsReadBackAndDrawnThroughTheLiveReaders() throws {
        let json = ##"{"role":"assistant","content":"Gợi ý","media":[{"kind":"tappy.doc_media.v1","v":1,"items":[{"title":"Hội An","src":"https://img.example/a.jpg","source":"wikipedia"}]},{"kind":"tappy.subject_images.v1","v":1,"images":[{"name":"Hội An","src":"https://img.example/b.jpg"}]},{"kind":"something.new","v":9}]}"##
        let message = try decode(json).chatMessage(id: "1")
        XCTAssertEqual(message.docMedia.count, 1)
        XCTAssertEqual(message.docMedia.first?.src, "https://img.example/a.jpg")
        XCTAssertNotNil(message.subjectImages)
        XCTAssertEqual(message.storedMedia.count, 3, "every element is kept to be sent back, known or not")
    }

    func testTheMediaIsSentBackOnEverySaveUnchanged() throws {
        let json = ##"{"role":"assistant","content":"x","media":[{"kind":"tappy.places.v1","v":1,"domain":"food","items":[],"shown":3,"rank":1}]}"##
        let message = try decode(json).chatMessage(id: "1")
        let payload = MessagePayload.saved(from: [message])[0]
        let sent = String(decoding: try ChatService.plainEncoder.encode(payload), as: UTF8.self)
        XCTAssertTrue(sent.contains("\"media\""), sent)
        XCTAssertTrue(sent.contains("tappy.places.v1"), sent)
        XCTAssertTrue(sent.contains("\"shown\":3"), "a whole number stays a whole number: \(sent)")
        XCTAssertFalse(sent.contains("3.0"), sent)
        // A reply with no media, and a question, carry no `media` key.
        let plain = MessagePayload.saved(from: [ChatMessage(role: .assistant, content: "hi"), ChatMessage(role: .user, content: "q")])
        for p in plain { XCTAssertFalse(String(decoding: try ChatService.plainEncoder.encode(p), as: UTF8.self).contains("media")) }
    }

    /// Owner UAT 03/12 (build 381): the server keeps a place card cut down (an action is only {kind,url}, the view has no picked/pickUnmatched,
    /// a card has only the rows it had). The strict decoder failed the whole view and a reopened chat lost its cards.
    func testAStoredPlaceCardWithOnlyTheKeysTheServerKeepsComesBackAndIsDrawn() throws {
        let json = ##"{"role":"assistant","content":"Gợi ý","media":[{"kind":"tappy.places.v1","v":1,"domain":"food","ranked":true,"shown":5,"items":[{"id":"p1","name":"Gà Hấp Muối Lão Mã","image":"https://img.example/a.jpg","address":"418/3E Trần Phú","rating":4.5,"actions":[{"kind":"maps","url":"https://maps.example/x"},{"kind":"call","url":"tel:+84901234567"}]},{"name":"Quán B","actions":[]}]}]}"##
        let message = try decode(json).chatMessage(id: "1")
        let view = try XCTUnwrap(message.livePlaces, "the stored cards must come back")
        XCTAssertEqual(view.items.count, 2)
        XCTAssertEqual(view.items[0].name, "Gà Hấp Muối Lão Mã")
        XCTAssertEqual(view.items[0].actions.map(\.kind), ["maps", "call"])
        XCTAssertEqual(view.items[0].actions.first?.url, "https://maps.example/x")
        XCTAssertEqual(view.shown, 5)
        XCTAssertEqual(view.renderOrder().count, 2)
    }

    func testAStoredPlaceViewWithOneBadCardKeepsTheOthers() throws {
        let json = ##"{"role":"assistant","content":"x","media":[{"kind":"tappy.places.v1","v":1,"items":[{"id":"a","name":"A","rating":"not a number","actions":"oops"},{"id":"b","name":"B"}]}]}"##
        let view = try XCTUnwrap(try decode(json).chatMessage(id: "1").livePlaces)
        XCTAssertEqual(view.items.map(\.name), ["A", "B"])
        XCTAssertNil(view.items[0].rating)
        XCTAssertTrue(view.items[0].actions.isEmpty)
    }

    func testTheDiagnosticLineNamesTheKindsWithoutAnyContent() {
        let docs = JSONValue.object(["kind": .string("tappy.doc_media.v1"), "secret": .string("SECRET")])
        let places = JSONValue.object(["kind": .string("tappy.places.v1")])
        XCTAssertEqual(ChatViewModel.mediaSummary([docs, places, places]), "doc_media:1,places:2")
        XCTAssertEqual(ChatViewModel.mediaSummary([]), "none")
        XCTAssertFalse(ChatViewModel.mediaSummary([docs]).contains("SECRET"))
    }

    func testTheLatestElementOfAKindWinsAndAnEmptyPlaceDecisionRemovesIt() {
        var message = ChatMessage(role: .assistant, content: "x")
        let first = JSONValue.object(["kind": .string("tappy.places.v1"), "v": .number(1), "shown": .number(1)])
        let second = JSONValue.object(["kind": .string("tappy.places.v1"), "v": .number(1), "shown": .number(2)])
        message.recordMedia(kind: "tappy.places.v1", value: first)
        message.recordMedia(kind: "tappy.places.v1", value: second)
        XCTAssertEqual(message.storedMedia, [second])
        message.recordMedia(kind: "tappy.places.v1", value: .object(["kind": .string("tappy.places.v1"), "cleared": .bool(true)]))
        XCTAssertTrue(message.storedMedia.isEmpty)
    }

    func testAStreamedMediaAnnotationAlsoGivesItsRecord() {
        let line = ##"8:[{"kind":"tappy.doc_media.v1","v":1,"items":[{"title":"A","src":"https://img.example/a.jpg","source":"web"}]}]"##
        // `frames(line:)` keeps giving exactly what the screens draw; the records come from their own function.
        XCTAssertEqual(DataStreamLineParser.frames(line: line).count, 1)
        let records = DataStreamLineParser.mediaRecords(line: line)
        XCTAssertEqual(records.count, 1)
        if case .mediaRecord(let kind, _) = records[0] { XCTAssertEqual(kind, "tappy.doc_media.v1") } else { XCTFail("a record") }
        XCTAssertTrue(DataStreamLineParser.mediaRecords(line: "0:\"hello\"").isEmpty)
        XCTAssertTrue(DataStreamLineParser.mediaRecords(line: #"8:[{"kind":"tappy.progress.v1","text":"x"}]"#).isEmpty, "only the saved kinds")
    }

    func testAPictureWithoutBytesIsNotSentToTheModelAgain() {
        let gone = ChatAttachment(kind: .image, name: "p.jpg", mime: "image/jpeg", data: Data(), remotePath: "u1/p.jpg", remoteURL: nil)
        let history = MessagePayload.history(from: [ChatMessage(role: .user, content: "q", attachments: [gone])])
        XCTAssertTrue(history[0].attachments.isEmpty)
        XCTAssertTrue(history[0].content.contains("[Attached with this message"))
    }
}
