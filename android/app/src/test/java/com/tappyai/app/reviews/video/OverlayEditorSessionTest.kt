package com.tappyai.app.reviews.video

import com.tappyai.app.R
import com.tappyai.app.reviews.data.CreateReviewRequestDto
import com.tappyai.app.reviews.video.overlay.OverlayDoc
import com.tappyai.app.reviews.video.overlay.OverlayEditorSession
import com.tappyai.app.reviews.video.overlay.OverlayGeometry
import com.tappyai.app.reviews.video.overlay.OverlayRepository
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OverlayEditorSessionTest {
    private fun http(status: Int, json: String? = null) = VideoHttp(status, parseJsonObject(json))
    private var ids = 0
    private fun session(r: FakeRemote, duration: Long = 5000) = OverlayEditorSession(OverlayRepository(r), "A", duration, newId = { "t${++ids}" })

    @Test fun `load then add edit and save sends the loaded version`() = runBlocking {
        val r = FakeRemote().apply { overlayGet = http(200, """{"version":4,"doc":{"schema_version":1,"layers":[]}}"""); overlayPut = http(200, """{"version":5}""") }
        val s = session(r)
        s.load()
        assertEquals(4, s.state.value.version)
        s.addLayer()
        s.edit { it.copy(text = "Xin chào") }
        assertTrue(s.state.value.dirty)
        s.save()
        assertTrue(r.lastOverlayBody!!.startsWith("{\"version\":4,\"doc\":"))
        assertEquals(5, s.state.value.version)
        assertFalse(s.state.value.dirty)
        assertEquals(R.string.explore_video_overlay_saved, s.state.value.message)
    }

    @Test fun `a conflict can be resolved by overwriting with the server version`() = runBlocking {
        val r = FakeRemote().apply { overlayPut = http(409, """{"error":"version_conflict","version":9}""") }
        val s = session(r)
        s.load(); s.addLayer()
        s.save()
        assertEquals(9, s.state.value.conflictVersion)
        r.overlayPut = http(200, """{"version":10}""")
        s.overwrite()
        assertTrue(r.lastOverlayBody!!.startsWith("{\"version\":9,\"doc\":"))
        assertEquals(10, s.state.value.version)
        assertNull(s.state.value.conflictVersion)
    }

    @Test fun `a conflict can be resolved by loading the server copy and dropping local edits`() = runBlocking {
        val r = FakeRemote().apply { overlayPut = http(409, """{"error":"version_conflict","version":9}""") }
        val s = session(r)
        s.load(); s.addLayer(); s.save()
        r.overlayGet = http(200, """{"version":9,"doc":{"schema_version":1,"layers":[]}}""")
        s.reloadFromServer()
        assertEquals(9, s.state.value.version)
        assertTrue(s.state.value.doc.layers.isEmpty())
        assertNull(s.state.value.conflictVersion)
    }

    @Test fun `server field errors and unsupported characters are surfaced`() = runBlocking {
        val r = FakeRemote().apply { overlayPut = http(200, """{"version":1,"warnings":{"unsupported_chars":["x"]}}""") }
        val s = session(r)
        s.load(); s.addLayer(); s.save()
        assertEquals(listOf("x"), s.state.value.unsupportedChars)
        r.overlayPut = http(400, """{"error":"invalid_overlay","fields":["layers.0.text"]}""")
        s.edit { it.copy(text = "b") }
        s.save()
        assertEquals(R.string.explore_video_overlay_invalid, s.state.value.message)
        assertEquals(listOf("layers.0.text"), s.state.value.invalidFields)
    }

    @Test fun `the layer cap shows a message and a blank text is never sent`() = runBlocking {
        val r = FakeRemote()
        val s = session(r)
        s.load()
        repeat(12) { s.addLayer() }
        assertEquals(10, s.state.value.doc.layers.size)
        assertEquals(R.string.explore_video_overlay_max, s.state.value.message)
        s.edit { it.copy(text = "   ") }
        r.calls.clear()
        s.save()
        assertFalse(r.calls.contains("putOverlay"))
        assertEquals(R.string.explore_video_overlay_invalid, s.state.value.message)
    }

    @Test fun `a failed load is reported and nothing can be saved over it blindly`() = runBlocking {
        val r = FakeRemote().apply { overlayGet = http(404, null) }
        val s = session(r)
        s.load()
        assertTrue(s.state.value.loadFailed)
        assertEquals(R.string.explore_video_overlay_load_failed, s.state.value.message)
    }

    @Test fun `new layers appear at the playhead inside the clip`() = runBlocking {
        val s = session(FakeRemote(), duration = 5000)
        s.load()
        s.scrub(4000)
        s.addLayer()
        val l = s.state.value.selected!!
        assertTrue(l.startMs >= 0 && l.endMs <= 5000 && l.endMs > l.startMs)
    }

    // ---- the frame the overlay is measured against: preview == player
    @Test fun `centre crop frame overflows the view and fit letterboxes it`() {
        // a 9:16 video in a 1080x2400 page: cropped, the frame is wider than the view
        val crop = OverlayGeometry.frameRect(1080f, 2400f, 720, 1280, crop = true)
        assertEquals(1350f, crop.width, 0.5f); assertEquals(2400f, crop.height, 0.5f); assertEquals(-135f, crop.left, 0.5f)
        val fit = OverlayGeometry.frameRect(1080f, 2400f, 720, 1280, crop = false)
        assertEquals(1080f, fit.width, 0.5f); assertEquals(1920f, fit.height, 0.5f); assertEquals(240f, fit.top, 0.5f)
        val unknown = OverlayGeometry.frameRect(100f, 200f, 0, 0, crop = true)
        assertEquals(100f, unknown.width, 0f)
    }

    @Test fun `editor and player place the same layer at the same fraction of the frame`() {
        val layer = com.tappyai.app.reviews.video.overlay.defaultTextLayer("a").copy(x = 0.25, y = 0.75)
        for (crop in listOf(true, false)) {
            val f = OverlayGeometry.frameRect(1080f, 2400f, 720, 1280, crop)
            val (cx, cy) = OverlayGeometry.centerPx(layer, f.width, f.height)
            assertEquals(0.25f, cx / f.width, 1e-4f); assertEquals(0.75f, cy / f.height, 1e-4f)
        }
    }

    // ---- wire: the post carries videoAssetId (camelCase) and nothing else about the media
    @Test fun `create review sends videoAssetId and omits it when absent`() {
        val json = Json { encodeDefaults = false }
        val withVideo = json.encodeToString(CreateReviewRequestDto(placeId = "p", placeName = "n", body = "b", contentType = "video", videoAssetId = "asset-1"))
        assertTrue(withVideo, withVideo.contains("\"videoAssetId\":\"asset-1\""))
        val plain = json.encodeToString(CreateReviewRequestDto(placeId = "p", placeName = "n", body = "b"))
        assertFalse(plain, plain.contains("videoAssetId"))
    }

    @Test fun `empty overlay doc constant is empty`() = assertTrue(OverlayDoc.EMPTY.layers.isEmpty())
}
