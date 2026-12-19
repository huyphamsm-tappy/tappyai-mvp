import XCTest
@testable import TappyAI

/// Unified Response Renderer, step 1: a presentation block that is not drawn is never dropped silently. `decode` says what was left out and why,
/// keeps the server's type, id and raw payload, and the disk / log line carries only allowlisted words.
final class PresentationDropTests: XCTestCase {

    private func item(_ blocks: String, links: String = "{}", v: String = "1") throws -> [String: Any] {
        let json = #"{"kind":"tappy.presentation.v1","v":\#(v),"presentation":{"v":1,"blocks":\#(blocks)},"links":\#(links)}"#
        return try XCTUnwrap(try JSONSerialization.jsonObject(with: Data(json.utf8)) as? [String: Any])
    }

    private let compare = #"{"id":"c1","type":"compare","columns":["A","B"],"rows":[{"label":"Giá","cells":["1","2"]}]}"#
    private let ask = #"{"id":"a1","type":"ask","questions":[{"text":"Bạn đi mấy người?","options":["2","4"]}]}"#

    // MARK: what is drawn does not change

    func testFrameStillGivesTheSameBlocks() throws {
        let object = try item("[\(compare),\(ask)]")
        let decoded = PresentationFrames.decode(object)
        XCTAssertEqual(decoded.frame, PresentationFrames.frame(object))
        XCTAssertEqual(decoded.keptTypes, ["compare", "ask"])
        XCTAssertTrue(decoded.drops.isEmpty)
    }

    func testAnotherAnnotationKindReportsNothing() throws {
        let decoded = PresentationFrames.decode(["kind": "tappy.places.v1", "v": 1])
        XCTAssertNil(decoded.frame)
        XCTAssertTrue(decoded.drops.isEmpty)
    }

    // MARK: every refusal has a reason and keeps the raw payload

    func testAnUnknownTypeIsKeptWithItsRawPayload() throws {
        let unknown = #"{"id":"f1","type":"metrics","title":"Giá vàng","items":[{"label":"SJC","value":"80 triệu/lượng"}]}"#
        let decoded = PresentationFrames.decode(try item("[\(compare),\(unknown)]"))
        XCTAssertEqual(decoded.frame?.blocks.count, 1, "the known block is still drawn")
        let drop = try XCTUnwrap(decoded.drops.first)
        XCTAssertEqual(decoded.drops.count, 1)
        XCTAssertEqual(drop.reason, .unknownType)
        XCTAssertEqual(drop.rawType, "metrics")
        XCTAssertEqual(drop.blockId, "f1")
        let raw = try XCTUnwrap(drop.raw)
        XCTAssertTrue(raw.contains("80 triệu/lượng"), "the payload is kept whole, not summarised")
        XCTAssertFalse(drop.rawTruncated)
    }

    func testAFrameWithOnlyUnknownBlocksDrawsNothingButReportsEveryBlock() throws {
        let decoded = PresentationFrames.decode(try item(#"[{"id":"x","type":"timeline","events":[]},{"id":"y","type":"metrics"}]"#))
        XCTAssertNil(decoded.frame)
        XCTAssertEqual(decoded.drops.map(\.reason), [.unknownType, .unknownType])
        XCTAssertEqual(decoded.drops.map(\.rawType), ["timeline", "metrics"])
    }

    func testMissingIdAndTypeAreNamed() throws {
        let decoded = PresentationFrames.decode(try item(#"[{"type":"ask"},{"id":"k"}]"#))
        XCTAssertEqual(decoded.drops.map(\.reason), [.missingRequired("id"), .missingRequired("type")])
    }

    func testInvalidFieldsAreNamedFromAClosedList() throws {
        let badPick = #"{"id":"c","type":"compare","columns":["A","B"],"rows":[{"label":"x","cells":["1","2"]}],"pick":2}"#
        let oneColumn = #"{"id":"c2","type":"compare","columns":["A"],"rows":[]}"#
        let noPoints = #"{"id":"p","type":"profiles","items":[{"name":"X","points":[]}]}"#
        let badKind = #"{"id":"b","type":"booking","kind":"cruise","title":"t","ref":"r1"}"#
        let decoded = PresentationFrames.decode(try item("[\(badPick),\(oneColumn),\(noPoints),\(badKind)]"))
        XCTAssertEqual(decoded.drops.map(\.reason),
                       [.invalidField("pick"), .invalidField("columns"), .invalidField("items.points"), .invalidField("kind")])
    }

    func testTheThirteenthBlockIsOverTheLimitAndKept() throws {
        let many = (1...13).map { #"{"id":"a\#($0)","type":"ask","questions":[{"text":"q","options":["1","2"]}]}"# }.joined(separator: ",")
        let decoded = PresentationFrames.decode(try item("[\(many)]"))
        XCTAssertEqual(decoded.frame?.blocks.count, 12)
        XCTAssertEqual(decoded.drops.map(\.reason), [.overLimit])
        XCTAssertEqual(decoded.drops.first?.blockId, "a13")
    }

    func testABookingWithoutItsLinkIsReportedNotSilent() throws {
        let booking = #"{"id":"b1","type":"booking","kind":"hotel","title":"Đặt phòng","ref":"r1"}"#
        let decoded = PresentationFrames.decode(try item("[\(compare),\(booking)]"))
        XCTAssertEqual(decoded.frame?.blocks.count, 1)
        XCTAssertEqual(decoded.drops.map(\.reason), [.bookingNoLink])
        XCTAssertEqual(decoded.drops.first?.rawType, "booking")
    }

    func testAWrongVersionAndAMalformedFrameAreReported() throws {
        let wrong = PresentationFrames.decode(try item("[\(compare)]", v: "2"))
        XCTAssertNil(wrong.frame)
        XCTAssertEqual(wrong.drops.map(\.reason), [.unsupportedVersion(2)])
        let malformed = PresentationFrames.decode(["kind": "tappy.presentation.v1", "v": 1])
        XCTAssertNil(malformed.frame)
        XCTAssertEqual(malformed.drops.map(\.reason), [.malformedFrame])
    }

    func testARawPayloadOverTheLimitIsCutAndSaysSo() {
        let big = ["id": "z", "type": "metrics", "blob": String(repeating: "x", count: PresentationDrop.rawLimit + 100)]
        let drop = PresentationDrop.make(blockId: "z", rawType: "metrics", reason: .unknownType, raw: big)
        XCTAssertTrue(drop.rawTruncated)
        XCTAssertGreaterThan(drop.rawBytes, PresentationDrop.rawLimit)
        XCTAssertLessThanOrEqual(drop.raw?.utf8.count ?? 0, PresentationDrop.rawLimit + 4)
    }

    // MARK: the drops stay with the message (step 5)

    func testTheCarriedFrameHoldsTheBlocksAndTheDropsOfTheReply() throws {
        let unknown = #"{"id":"f1","type":"metrics","title":"Giá vàng"}"#
        let decoded = PresentationFrames.decode(try item("[\(compare),\(unknown)]"))
        let carried = try XCTUnwrap(decoded.carried)
        XCTAssertEqual(carried.blocks, decoded.frame?.blocks, "the blocks are exactly the ones the old drawing draws")
        XCTAssertEqual(carried.links, decoded.frame?.links)
        XCTAssertEqual(carried.drops, decoded.drops)
        XCTAssertTrue(carried.hasBlocks)
    }

    func testAReplyWhoseEveryBlockWasRefusedStillCarriesItsDrops() throws {
        let decoded = PresentationFrames.decode(try item(#"[{"id":"x","type":"metrics","title":"Giá vàng"}]"#))
        XCTAssertNil(decoded.frame, "the old drawing still sees no frame")
        let carried = try XCTUnwrap(decoded.carried)
        XCTAssertFalse(carried.hasBlocks, "and nothing for it to draw")
        XCTAssertEqual(carried.drops.map(\.rawType), ["metrics"])
    }

    func testNothingIsCarriedWhenNothingWasDroppedAndNothingIsDrawable() {
        XCTAssertNil(PresentationFrames.decode(["kind": "tappy.places.v1", "v": 1]).carried)
    }

    func testAFrameWithNoDropsCarriesNone() throws {
        let carried = try XCTUnwrap(PresentationFrames.decode(try item("[\(compare)]")).carried)
        XCTAssertTrue(carried.drops.isEmpty)
        XCTAssertEqual(carried, PresentationFrames.frame(try item("[\(compare)]")), "a clean frame is the same value as before")
    }

    func testTheStreamHandsOverTheDropsWithTheFrame() throws {
        let unknown = #"{"id":"f1","type":"metrics","title":"Giá vàng"}"#
        let line = "8:" + String(decoding: try JSONSerialization.data(withJSONObject: [try item("[\(compare),\(unknown)]")]), as: UTF8.self)
        guard case .presentation(let frame)? = DataStreamLineParser.frames(line: line).first else { return XCTFail("a presentation frame") }
        XCTAssertEqual(frame.blocks.count, 1)
        XCTAssertEqual(frame.drops.map(\.rawType), ["metrics"])
    }

    // MARK: what one message keeps is bounded (overflow)

    private func unknownBlock(_ id: Int, padding: Int = 0) -> String {
        #"{"id":"u\#(id)","type":"metrics","title":"Khối \#(id)","note":"\#(String(repeating: "x", count: padding))"}"#
    }

    private func carriedBytes(_ frame: PresentationFrame?) -> Int {
        (frame?.drops ?? []).reduce(0) { $0 + ($1.raw?.utf8.count ?? 0) }
    }

    func testAMessageKeepsAtMostSixUnknownBlocksWhateverTheServerSends() throws {
        let hundred = (1...100).map { unknownBlock($0) }.joined(separator: ",")
        let decoded = PresentationFrames.decode(try item("[\(hundred)]"))
        XCTAssertEqual(decoded.drops.count, 100, "the diagnostics still see every one")
        let carried = try XCTUnwrap(decoded.carried)
        XCTAssertEqual(carried.drops.count, PresentationDecode.maxCarriedDrops)
        XCTAssertEqual(carried.drops.map(\.blockId), ["u1", "u2", "u3", "u4", "u5", "u6"], "the first ones, in the server's order")
    }

    func testTheCarriedPayloadsOfOneMessageStayWithinTheTotalCap() throws {
        // ten blocks of about 12 KB each: each one is allowed alone, together they are not
        let big = (1...10).map { unknownBlock($0, padding: 12 * 1024) }.joined(separator: ",")
        let carried = try XCTUnwrap(PresentationFrames.decode(try item("[\(big)]")).carried)
        XCTAssertLessThanOrEqual(carriedBytes(carried), PresentationDecode.maxCarriedTotalBytes)
        XCTAssertEqual(carried.drops.count, 3, "3 x about 12 KB fit in 48 KB, the fourth does not")
    }

    func testABlockOverThePerBlockCapIsNotKeptAndOneThatIsCutOffNeitherButTheNextIs() throws {
        let over = unknownBlock(1, padding: PresentationDecode.maxCarriedRawBytes + 10)
        let huge = unknownBlock(2, padding: PresentationDrop.rawLimit + 10)
        let small = unknownBlock(3)
        let decoded = PresentationFrames.decode(try item("[\(over),\(huge),\(small)]"))
        XCTAssertEqual(decoded.drops.count, 3)
        XCTAssertTrue(decoded.drops[1].rawTruncated)
        XCTAssertEqual(try XCTUnwrap(decoded.carried).drops.map(\.blockId), ["u3"])
    }

    func testTheWorstCaseOfOneMessageIsTheTotalCapNotSixtyFourKilobytesPerBlock() throws {
        // 50 blocks of 15 KB: the largest allowed one each
        let blocks = (1...50).map { unknownBlock($0, padding: 15 * 1024) }.joined(separator: ",")
        let carried = try XCTUnwrap(PresentationFrames.decode(try item("[\(blocks)]")).carried)
        XCTAssertLessThanOrEqual(carried.drops.count, PresentationDecode.maxCarriedDrops)
        XCTAssertLessThanOrEqual(carriedBytes(carried), PresentationDecode.maxCarriedTotalBytes)
    }

    func testDropsThatCanNeverBecomeACardAreNotKeptWithTheMessage() throws {
        let booking = #"{"id":"b1","type":"booking","kind":"hotel","title":"Đặt phòng","ref":"r1"}"#
        let decoded = PresentationFrames.decode(try item("[\(compare),\(booking)]"))
        XCTAssertEqual(decoded.drops.map(\.reason), [.bookingNoLink], "reported to the diagnostics")
        XCTAssertTrue(try XCTUnwrap(decoded.carried).drops.isEmpty, "but nothing of it stays with the message")
        XCTAssertNil(PresentationFrames.decode(try item("[\(compare)]", v: "2")).carried)
        XCTAssertNil(PresentationFrames.decode(["kind": "tappy.presentation.v1", "v": 1]).carried)
    }

    func testTheLogLineOfABigFrameStillHasNoPayloadAndTheStoreIsStillCapped() throws {
        let blocks = (1...30).map { unknownBlock($0, padding: 5000) }.joined(separator: ",")
        let decoded = PresentationFrames.decode(try item("[\(blocks)]"))
        XCTAssertFalse(PresentationDiagnostics.logLine(decoded).contains("xxxx"), "a log line never carries a payload")
        let store = PresentationDropStore()
        PresentationDiagnostics.record(decoded, store: store, log: { _ in })
        XCTAssertEqual(store.all.count, PresentationDropStore.capacity)
    }

    // MARK: the log line carries only allowlisted words

    func testTheLogLineHasNoServerWordsAndNamesAnUnknownTypeAsOther() throws {
        let unknown = #"{"id":"secret-id","type":"my-secret-kind","title":"Nội dung riêng tư"}"#
        let decoded = PresentationFrames.decode(try item("[\(compare),\(unknown)]"))
        let line = PresentationDiagnostics.logLine(decoded)
        XCTAssertEqual(line.hasPrefix("presentation frame kept=compare dropped=1 reasons=other:unknownType rawBytes="), true, line)
        XCTAssertFalse(line.contains("secret"))
        XCTAssertFalse(line.contains("riêng tư"))
    }

    func testRecordLogsOnceAndKeepsTheRawInTheStore() throws {
        let store = PresentationDropStore()
        var lines: [String] = []
        let unknown = #"{"id":"f1","type":"metrics","title":"Giá vàng"}"#
        PresentationDiagnostics.record(PresentationFrames.decode(try item("[\(compare),\(unknown)]")), store: store, log: { lines.append($0) })
        XCTAssertEqual(lines.count, 1)
        XCTAssertEqual(store.all.count, 1)
        XCTAssertTrue(store.all[0].raw?.contains("Giá vàng") == true)
        // nothing to say about an annotation of another kind
        PresentationDiagnostics.record(PresentationFrames.decode(["kind": "tappy.places.v1"]), store: store, log: { lines.append($0) })
        XCTAssertEqual(lines.count, 1)
    }

    func testTheRawSectionIsOnlyForAnInternalBuild() throws {
        let store = PresentationDropStore()
        let unknown = #"{"id":"f1","type":"metrics","title":"Giá vàng"}"#
        store.add(PresentationFrames.decode(try item("[\(unknown)]")).drops)
        XCTAssertTrue(store.rawSection(enabled: false).isEmpty, "an App Store build copies no raw payload")
        let text = store.rawSection(enabled: true).joined(separator: "\n")
        XCTAssertTrue(text.contains("type=metrics id=f1 reason=unknownType"))
        XCTAssertTrue(text.contains("Giá vàng"))
    }

    func testTheStoreKeepsOnlyTheLatestDrops() {
        let store = PresentationDropStore()
        for i in 0..<(PresentationDropStore.capacity + 5) {
            store.add([PresentationDrop.make(blockId: "id\(i)", rawType: "x", reason: .unknownType, raw: ["i": i])])
        }
        XCTAssertEqual(store.all.count, PresentationDropStore.capacity)
        XCTAssertEqual(store.all.first?.blockId, "id5")
        store.clear()
        XCTAssertTrue(store.all.isEmpty)
    }
}
