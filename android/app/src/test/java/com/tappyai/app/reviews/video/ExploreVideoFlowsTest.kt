package com.tappyai.app.reviews.video

import com.tappyai.app.reviews.video.overlay.OverlayDoc
import com.tappyai.app.reviews.video.overlay.OverlayLoad
import com.tappyai.app.reviews.video.overlay.OverlayRepository
import com.tappyai.app.reviews.video.overlay.OverlaySave
import com.tappyai.app.reviews.video.overlay.defaultTextLayer
import com.tappyai.app.reviews.video.overlay.overlayLoadFor
import com.tappyai.app.reviews.video.overlay.overlaySaveFor
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException

private fun http(status: Int, json: String? = null) = VideoHttp(status, parseJsonObject(json))

/** A scriptable server. Each list is consumed front to back; the last answer repeats. */
class FakeRemote : ExploreVideoRemote {
    val calls = mutableListOf<String>()
    val keys = mutableListOf<String>()
    var create = mutableListOf(http(200, """{"assetId":"A","state":"uploading","uploadUrl":"https://storage.example/s","contentType":"video/mp4"}"""))
    var putStatus = 200
    var complete = mutableListOf(http(200, """{"assetId":"A","state":"processing"}"""))
    var status = mutableListOf(http(200, """{"assetId":"A","state":"ready"}"""))
    var consent = http(200, """{"accepted":true,"version":1}""")
    var consentVersionSent: Int? = null
    var startDl = http(200, """{"status":"rendering"}""")
    var dlStatus = mutableListOf(http(200, """{"status":"ready"}"""))
    var file = http(200)
    var overlayGet = http(200, """{"version":0,"doc":{"schema_version":1,"layers":[]}}""")
    var overlayPut = http(200, """{"version":1}""")
    var throwOn: String? = null
    var lastOverlayBody: String? = null

    private fun <T> next(l: MutableList<T>) = if (l.size > 1) l.removeAt(0) else l[0]
    private fun hit(name: String) { calls += name; if (throwOn == name) throw IOException("offline") }

    override suspend fun createUpload(idempotencyKey: String, contentType: String, size: Long): VideoHttp { hit("create"); keys += idempotencyKey; return next(create) }
    override suspend fun putBytes(uploadUrl: String, file: File, contentType: String, onProgress: (Int) -> Unit): Int { hit("put"); onProgress(100); return putStatus }
    override suspend fun completeUpload(assetId: String): VideoHttp { hit("complete"); return next(complete) }
    override suspend fun uploadStatus(assetId: String): VideoHttp { hit("status"); return next(status) }
    override suspend fun acceptVideoConsent(version: Int): VideoHttp { hit("consent"); consentVersionSent = version; return consent }
    override suspend fun playback(assetId: String): VideoHttp { hit("playback"); return http(404) }
    override suspend fun getOverlay(assetId: String): VideoHttp { hit("getOverlay"); return overlayGet }
    override suspend fun putOverlay(assetId: String, body: String): VideoHttp { hit("putOverlay"); lastOverlayBody = body; return overlayPut }
    override suspend fun startDownload(assetId: String): VideoHttp { hit("startDl"); return startDl }
    override suspend fun downloadStatus(assetId: String): VideoHttp { hit("dlStatus"); return next(dlStatus) }
    override suspend fun downloadFile(assetId: String, target: File, onProgress: (Int) -> Unit): VideoHttp { hit("file"); onProgress(50); return file }
}

class ExploreVideoFlowsTest {
    private val clip = File.createTempFile("clip", ".mp4").apply { writeBytes(ByteArray(10)); deleteOnExit() }
    private var neutralized = 0
    private val slept = mutableListOf<Long>()
    private fun uploader(r: FakeRemote, gate: CapabilityGate = CapabilityGate()) =
        ExploreVideoUploader(r, neutralize = { neutralized++ }, sleep = { slept += it }, gate = gate, nowMs = { 0L })

    @Test fun `happy path neutralizes first then create put complete`() = runBlocking {
        val r = FakeRemote()
        var pct = -1
        val res = uploader(r).upload(clip, "video/mp4") { pct = it }
        assertEquals(UploadResult.Uploaded("A", ExploreVideoState.Processing), res)
        assertEquals(listOf("create", "put", "complete"), r.calls)
        assertEquals(1, neutralized)
        assertEquals(100, pct)
    }

    @Test fun `every attempt uses a new idempotency key`() = runBlocking {
        val r = FakeRemote()
        val u = uploader(r)
        u.upload(clip, "video/mp4"); u.upload(clip, "video/mp4")
        assertEquals(2, r.keys.toSet().size)
        assertTrue(r.keys.all { isValidIdempotencyKey(it) })
    }

    @Test fun `first call 404 means the feature is off - legacy path, nothing else called`() = runBlocking {
        val r = FakeRemote().apply { create = mutableListOf(http(404, """{"error":"not_found"}""")) }
        val gate = CapabilityGate()
        val u = uploader(r, gate)
        assertEquals(UploadResult.NotAvailable, u.upload(clip, "video/mp4"))
        assertEquals(listOf("create"), r.calls)
        assertTrue(u.knownUnavailable())
    }

    @Test fun `video_consent_required asks for the clip conditions`() = runBlocking {
        val r = FakeRemote().apply { create = mutableListOf(http(403, """{"error":"video_consent_required"}""")) }
        assertEquals(UploadResult.NeedsConsent, uploader(r).upload(clip, "video/mp4"))
        assertEquals(listOf("create"), r.calls)
    }

    @Test fun `ai_consent_required is a final error and never reopens the dialog`() = runBlocking {
        val r = FakeRemote().apply { create = mutableListOf(http(403, """{"error":"ai_consent_required"}""")) }
        assertEquals(UploadResult.Failed(UploadFailure.AiConsentRefused), uploader(r).upload(clip, "video/mp4"))
    }

    @Test fun `consent route is the video one and carries version 1`() = runBlocking {
        val r = FakeRemote()
        r.acceptVideoConsent(VIDEO_CONSENT_VERSION)
        assertEquals(1, r.consentVersionSent)
        // the production client posts to /api/video/consent, never /api/ai-consent
        val src = File("src/main/java/com/tappyai/app/reviews/video/ExploreVideoClient.kt").readText()
        assertTrue(src.contains("\"/api/video/consent\""))
        assertFalse(src.contains("post(\"/api/ai-consent\""))
    }

    @Test fun `create errors map to failures and send no bytes`() = runBlocking {
        for ((status, expected) in listOf(413 to UploadFailure.TooLarge, 415 to UploadFailure.UnsupportedFormat, 429 to UploadFailure.RateLimited, 503 to UploadFailure.Unavailable)) {
            val r = FakeRemote().apply { create = mutableListOf(http(status, null)) }
            assertEquals(UploadResult.Failed(expected), uploader(r).upload(clip, "video/mp4"))
            assertFalse(r.calls.contains("put"))
        }
    }

    @Test fun `reused asset skips the PUT`() = runBlocking {
        val r = FakeRemote().apply { create = mutableListOf(http(200, """{"assetId":"A","state":"processing","reused":true}""")) }
        assertEquals(UploadResult.Uploaded("A", ExploreVideoState.Processing), uploader(r).upload(clip, "video/mp4"))
        assertEquals(listOf("create"), r.calls)
    }

    @Test fun `a failed PUT is reported and complete is not called`() = runBlocking {
        val r = FakeRemote().apply { putStatus = 500 }
        assertEquals(UploadResult.Failed(UploadFailure.PutFailed), uploader(r).upload(clip, "video/mp4"))
        assertFalse(r.calls.contains("complete"))
    }

    @Test fun `complete retries a transient upload_incomplete then succeeds`() = runBlocking {
        val r = FakeRemote().apply {
            complete = mutableListOf(http(422, """{"error":"upload_incomplete"}"""), http(502, """{"error":"storage_unavailable"}"""), http(200, """{"assetId":"A","state":"processing"}"""))
        }
        assertTrue(uploader(r).upload(clip, "video/mp4") is UploadResult.Uploaded)
        assertEquals(3, r.calls.count { it == "complete" })
        assertEquals(2, slept.size)
    }

    @Test fun `complete gives up after the retries and a hard 422 is not retried`() = runBlocking {
        val r = FakeRemote().apply { complete = mutableListOf(http(422, """{"error":"upload_incomplete"}""")) }
        assertEquals(UploadResult.Failed(UploadFailure.UploadIncomplete), uploader(r).upload(clip, "video/mp4"))
        assertEquals(1 + ExploreVideoUploader.COMPLETE_RETRIES, r.calls.count { it == "complete" })
        val r2 = FakeRemote().apply { complete = mutableListOf(http(422, """{"error":"video_too_long","message":"x"}""")) }
        assertEquals(UploadResult.Failed(UploadFailure.TooLong), uploader(r2).upload(clip, "video/mp4"))
        assertEquals(1, r2.calls.count { it == "complete" })
    }

    @Test fun `no network becomes a retryable Network failure`() = runBlocking {
        val r = FakeRemote().apply { throwOn = "put" }
        assertEquals(UploadResult.Failed(UploadFailure.Network), uploader(r).upload(clip, "video/mp4"))
    }

    @Test fun `an unsupported container is refused before anything is sent`() = runBlocking {
        val r = FakeRemote()
        assertEquals(UploadResult.Failed(UploadFailure.UnsupportedFormat), uploader(r).upload(clip, "video/webm"))
        assertTrue(r.calls.isEmpty()); assertEquals(0, neutralized)
    }

    // ---- polling
    @Test fun `poll runs until the state settles and reports every state`() = runBlocking {
        val r = FakeRemote().apply {
            status = mutableListOf(http(200, """{"state":"processing"}"""), http(200, """{"state":"moderating"}"""), http(200, """{"state":"ready"}"""))
        }
        val seen = mutableListOf<ExploreVideoState?>()
        val res = uploader(r).poll("A", ExploreVideoState.Processing) { seen += it }
        assertEquals(PollResult.Settled(ExploreVideoState.Ready), res)
        assertEquals(listOf(ExploreVideoState.Processing, ExploreVideoState.Moderating, ExploreVideoState.Ready), seen)
        assertEquals(3, r.calls.count { it == "status" })
    }

    @Test fun `poll does not call the server when the video is already settled`() = runBlocking {
        val r = FakeRemote()
        assertEquals(PollResult.Settled(ExploreVideoState.ReviewRequired), uploader(r).poll("A", ExploreVideoState.ReviewRequired) {})
        assertTrue(r.calls.isEmpty())
    }

    @Test fun `poll ends with a failure on 404 and tolerates a few transient errors`() = runBlocking {
        val r = FakeRemote().apply { status = mutableListOf(http(404, null)) }
        assertEquals(PollResult.Failed(UploadFailure.NotFound), uploader(r).poll("A", ExploreVideoState.Processing) {})
        val r2 = FakeRemote().apply {
            status = mutableListOf(http(503, null), http(503, null), http(200, """{"state":"rejected"}"""))
        }
        assertEquals(PollResult.Settled(ExploreVideoState.Rejected), uploader(r2).poll("A", ExploreVideoState.Processing) {})
    }

    @Test fun `poll is bounded`() = runBlocking {
        val r = FakeRemote().apply { status = mutableListOf(http(200, """{"state":"processing"}""")) }
        assertEquals(PollResult.TimedOut, uploader(r).poll("A", ExploreVideoState.Processing) {})
        assertEquals(MAX_POLL_ATTEMPTS, r.calls.count { it == "status" })
    }

    // ---- download
    private fun downloader(r: FakeRemote) = ExploreVideoDownloader(r, sleep = {})
    private val target get() = File.createTempFile("dlfile", ".mp4").apply { deleteOnExit() }

    @Test fun `download renders polls then streams the file`() = runBlocking {
        val r = FakeRemote().apply { dlStatus = mutableListOf(http(200, """{"status":"rendering"}"""), http(200, """{"status":"ready"}""")) }
        val ui = mutableListOf<DownloadUi>()
        val t = target
        val res = downloader(r).download("A", t) { ui += it }
        assertEquals(DownloadUi.Finished(t), res)
        assertEquals(listOf("startDl", "dlStatus", "dlStatus", "file"), r.calls)
        assertTrue(ui.first() is DownloadUi.Rendering && ui.any { it is DownloadUi.Receiving })
    }

    @Test fun `a cached render goes straight to the file`() = runBlocking {
        val r = FakeRemote().apply { startDl = http(200, """{"status":"ready"}""") }
        assertTrue(downloader(r).download("A", target) {} is DownloadUi.Finished)
        assertEquals(listOf("startDl", "file"), r.calls)
    }

    @Test fun `download refusals and failed renders map to messages`() = runBlocking {
        assertEquals(DownloadUi.Failed(DownloadFailure.NotReady), downloader(FakeRemote().apply { startDl = http(409, """{"error":"not_ready"}""") }).download("A", target) {})
        assertEquals(DownloadUi.Failed(DownloadFailure.OverlayInvalid), downloader(FakeRemote().apply { startDl = http(422, """{"error":"overlay_invalid"}""") }).download("A", target) {})
        assertEquals(DownloadUi.Failed(DownloadFailure.UnsupportedGlyph), downloader(FakeRemote().apply { startDl = http(200, """{"status":"failed","code":"unsupported_glyph"}""") }).download("A", target) {})
        assertEquals(DownloadUi.Failed(DownloadFailure.Network), downloader(FakeRemote().apply { throwOn = "startDl" }).download("A", target) {})
        assertEquals(DownloadUi.Failed(DownloadFailure.NotReady), downloader(FakeRemote().apply { file = http(409, """{"status":"rendering"}""") }).download("A", target) {})
    }

    // ---- overlay load/save
    @Test fun `overlay load reads version and validates the doc, an invalid stored doc opens empty`() {
        val ok = overlayLoadFor(http(200, """{"version":4,"doc":{"schema_version":1,"layers":[]}}""")) as OverlayLoad.Loaded
        assertEquals(4, ok.version)
        val bad = overlayLoadFor(http(200, """{"version":4,"doc":{"schema_version":9,"layers":[]}}""")) as OverlayLoad.Loaded
        assertEquals(OverlayDoc.EMPTY, bad.doc); assertEquals(4, bad.version)
        assertEquals(OverlayLoad.NotFound, overlayLoadFor(http(404, null)))
        assertEquals(OverlayLoad.Failed, overlayLoadFor(http(500, null)))
    }

    @Test fun `overlay save outcomes`() {
        assertEquals(OverlaySave.Saved(2, listOf("😀")), overlaySaveFor(http(200, """{"version":2,"warnings":{"unsupported_chars":["😀"]}}""")))
        assertEquals(OverlaySave.Saved(2, emptyList()), overlaySaveFor(http(200, """{"version":2}""")))
        assertEquals(OverlaySave.Conflict(7), overlaySaveFor(http(409, """{"error":"version_conflict","version":7}""")))
        assertEquals(OverlaySave.Deleted, overlaySaveFor(http(409, """{"error":"asset_deleted"}""")))
        assertEquals(OverlaySave.Invalid(listOf("layers.0.text")), overlaySaveFor(http(400, """{"error":"invalid_overlay","fields":["layers.0.text"]}""")))
        assertEquals(OverlaySave.TooLarge, overlaySaveFor(http(413, null)))
        assertEquals(OverlaySave.NotFound, overlaySaveFor(http(404, null)))
        assertEquals(OverlaySave.Failed, overlaySaveFor(http(500, null)))
    }

    @Test fun `overlay save sends version and canonical doc, and never sends an invalid doc`() = runBlocking {
        val r = FakeRemote()
        val repo = OverlayRepository(r)
        val doc = OverlayDoc(listOf(defaultTextLayer("a1", 3000).copy(text = "Xin chào")))
        assertTrue(repo.save("A", 3, doc, 5000) is OverlaySave.Saved)
        assertTrue(r.lastOverlayBody!!.startsWith("{\"version\":3,\"doc\":{\"schema_version\":1,\"layers\":[{\"id\":\"a1\""))
        r.calls.clear()
        val blank = OverlayDoc(listOf(defaultTextLayer("a1", 3000).copy(text = "  ")))
        val bad = repo.save("A", 3, blank, 5000) as OverlaySave.Invalid
        assertEquals(listOf("layers.0.text"), bad.fields)
        // a layer that ends after the clip is refused locally too
        assertTrue(repo.save("A", 3, OverlayDoc(listOf(defaultTextLayer("a1", 9000))), 5000) is OverlaySave.Invalid)
        assertTrue(r.calls.isEmpty())
    }

    @Test fun `overlay conflict is passed through for the editor to resolve`() = runBlocking {
        val r = FakeRemote().apply { overlayPut = http(409, """{"error":"version_conflict","version":9}""") }
        assertEquals(OverlaySave.Conflict(9), OverlayRepository(r).save("A", 1, OverlayDoc(listOf(defaultTextLayer("a1", 1000))), 5000))
    }
}
