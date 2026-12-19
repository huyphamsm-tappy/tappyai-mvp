import XCTest
@testable import TappyAI

/// Contract §8 items 5 and 9: the 404 memory of the video pipeline, and «chữ chèn chưa lưu thì chưa đăng».
@MainActor
final class ClipPostGuardsTests: XCTestCase {

    // MARK: 404 memory (ten minutes)

    func testAFlagFromTheServerAlwaysWins() {
        typealias G = ExploreVideoCapabilityGate
        XCTAssertFalse(G.usesPipeline(flag: false, hasUploader: true, rememberedOff: false), "off = never the pipeline")
        XCTAssertTrue(G.usesPipeline(flag: true, hasUploader: true, rememberedOff: true), "an explicit true is always tried")
        XCTAssertFalse(G.usesPipeline(flag: true, hasUploader: false, rememberedOff: false), "no uploader wired (tests, previews)")
    }

    func testWithoutAFlagTheRememberedNotFoundSkipsTheCall() {
        typealias G = ExploreVideoCapabilityGate
        XCTAssertTrue(G.usesPipeline(flag: nil, hasUploader: true, rememberedOff: false))
        XCTAssertFalse(G.usesPipeline(flag: nil, hasUploader: true, rememberedOff: true))
    }

    func testTheMemoryLastsTenMinutesThenTheServerIsAskedAgain() {
        var clock = Date(timeIntervalSince1970: 1_000_000)
        let gate = ExploreVideoCapabilityGate(now: { clock })
        XCTAssertFalse(gate.isRememberedOff())

        gate.markOff()
        clock = clock.addingTimeInterval(9 * 60 + 59)
        XCTAssertTrue(gate.isRememberedOff(), "still remembered just before ten minutes")

        clock = clock.addingTimeInterval(2)
        XCTAssertFalse(gate.isRememberedOff(), "forgotten after ten minutes")
    }

    // MARK: Overlay text not saved

    private final class OverlayAPI: ExploreVideoAPI, @unchecked Sendable {
        var saveShouldFail = false
        func openUpload(idempotencyKey: String, contentType: String, size: Int) async throws -> VideoUploadSession { throw AppError.unexpected(message: "unused") }
        func completeUpload(assetId: String) async throws -> VideoStatusResponse { throw AppError.unexpected(message: "unused") }
        func uploadStatus(assetId: String) async throws -> VideoStatusResponse { throw AppError.unexpected(message: "unused") }
        func playback(assetId: String) async throws -> VideoPlaybackGrant { throw AppError.unexpected(message: "unused") }
        func startDownload(assetId: String) async throws -> VideoDownloadStatusResponse { throw AppError.unexpected(message: "unused") }
        func downloadStatus(assetId: String) async throws -> VideoDownloadStatusResponse { throw AppError.unexpected(message: "unused") }
        func downloadFile(assetId: String) async throws -> URL { throw AppError.unexpected(message: "unused") }
        func recordVideoConsent(version: Int) async throws {}
        func overlay(assetId: String) async throws -> OverlayEnvelope { OverlayEnvelope(version: 3, doc: .empty) }
        func saveOverlay(assetId: String, version: Int, doc: OverlayDocument) async throws -> OverlaySaveResult {
            if saveShouldFail { throw AppError.network(status: 500, code: "boom") }
            return OverlaySaveResult(version: version + 1, hasUnsupportedChars: false)
        }
    }

    private let assetId = "a1b2c3d4-0000-4000-8000-000000000001"

    private final class Reports: @unchecked Sendable { var values: [Bool] = [] }

    func testAnEditNeverSavedIsReportedAsUnsavedWhenTheEditorCloses() async {
        let reports = Reports()
        let model = OverlayEditorViewModel(api: OverlayAPI(), assetId: assetId, durationMs: 10_000, thumbnail: nil,
                                           onUnsavedChange: { reports.values.append($0) })
        await model.load()
        model.reportUnsaved()
        XCTAssertEqual(reports.values, [false], "nothing typed = nothing to lose")

        model.addLayer()
        XCTAssertTrue(model.hasUnsavedEdits)
        model.reportUnsaved()
        XCTAssertEqual(reports.values, [false, true], "closed with text the server never got")
    }

    func testASuccessfulSaveClearsTheUnsavedState() async {
        let reports = Reports()
        let model = OverlayEditorViewModel(api: OverlayAPI(), assetId: assetId, durationMs: 10_000, thumbnail: nil,
                                           onUnsavedChange: { reports.values.append($0) })
        await model.load()
        model.addLayer()
        await model.save()

        XCTAssertFalse(model.hasUnsavedEdits)
        model.reportUnsaved()
        XCTAssertEqual(reports.values, [false])
    }

    func testAFailedSaveStaysUnsaved() async {
        let api = OverlayAPI()
        api.saveShouldFail = true
        let reports = Reports()
        let model = OverlayEditorViewModel(api: api, assetId: assetId, durationMs: 10_000, thumbnail: nil,
                                           onUnsavedChange: { reports.values.append($0) })
        await model.load()
        model.addLayer()
        await model.save()

        XCTAssertTrue(model.hasUnsavedEdits, "the save failed, so the text is still only on this phone")
        model.reportUnsaved()
        XCTAssertEqual(reports.values, [true])
    }
}
