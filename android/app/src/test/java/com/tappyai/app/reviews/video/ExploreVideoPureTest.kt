package com.tappyai.app.reviews.video

import com.tappyai.app.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** State mapping, error mapping, request building and playback timing — the pure pieces of the Explore-video upload/playback. */
class ExploreVideoPureTest {
    private fun http(status: Int, json: String? = null) = VideoHttp(status, parseJsonObject(json))

    // ---- state mapping (contract §1)
    @Test fun `working states show Processing`() {
        for (s in listOf("draft", "uploading", "uploaded", "processing", "moderating")) {
            assertEquals(s, VideoPhase.Processing, phaseOf(ExploreVideoState.fromWire(s)))
            assertTrue(s, shouldKeepPolling(ExploreVideoState.fromWire(s)))
        }
    }

    @Test fun `an unknown state is treated as still working`() {
        assertNull(ExploreVideoState.fromWire("something_new"))
        assertEquals(VideoPhase.Processing, phaseOf(null))
        assertTrue(shouldKeepPolling(null))
    }

    @Test fun `settled states stop polling and map to their own phase`() {
        assertEquals(VideoPhase.PendingReview, phaseOf(ExploreVideoState.ReviewRequired))
        assertEquals(VideoPhase.Ready, phaseOf(ExploreVideoState.Ready))
        assertEquals(VideoPhase.Published, phaseOf(ExploreVideoState.Published))
        for (s in listOf(ExploreVideoState.Rejected, ExploreVideoState.Failed, ExploreVideoState.Deleted)) {
            assertEquals(VideoPhase.Rejected, phaseOf(s))
        }
        for (s in ExploreVideoState.entries.filter { phaseOf(it) != VideoPhase.Processing }) assertFalse(s.name, shouldKeepPolling(s))
    }

    @Test fun `only ready may be posted and only ready or published downloaded`() {
        assertTrue(canPublish(ExploreVideoState.Ready))
        for (s in ExploreVideoState.entries.filter { it != ExploreVideoState.Ready }) assertFalse(s.name, canPublish(s))
        assertFalse(canPublish(null))
        assertTrue(isApproved(ExploreVideoState.Published))
        assertFalse(isApproved(ExploreVideoState.ReviewRequired))
    }

    @Test fun `poll delay backs off and the session is bounded`() {
        assertEquals(2_000L, pollDelayMs(0))
        assertEquals(4_000L, pollDelayMs(10))
        assertEquals(8_000L, pollDelayMs(25))
        var total = 0L
        for (i in 0 until MAX_POLL_ATTEMPTS) total += pollDelayMs(i)
        assertTrue("about ten minutes", total in 540_000L..700_000L)
    }

    // ---- error mapping (contract §2)
    @Test fun `create step errors`() {
        assertEquals(UploadFailure.TooLarge, uploadFailureFor(UploadStep.Create, 413, null))
        assertEquals(UploadFailure.UnsupportedFormat, uploadFailureFor(UploadStep.Create, 415, null))
        assertEquals(UploadFailure.AgeRequired, uploadFailureFor(UploadStep.Create, 403, null))
        assertEquals(UploadFailure.AssetFailed, uploadFailureFor(UploadStep.Create, 409, "asset_failed"))
        assertEquals(UploadFailure.AssetFailed, uploadFailureFor(UploadStep.Create, 409, "asset_deleted"))
        assertEquals(UploadFailure.RateLimited, uploadFailureFor(UploadStep.Create, 429, null))
        assertEquals(UploadFailure.Unavailable, uploadFailureFor(UploadStep.Create, 503, "video_unavailable"))
        assertEquals(UploadFailure.SessionExpired, uploadFailureFor(UploadStep.Create, 401, null))
        assertEquals(UploadFailure.Generic, uploadFailureFor(UploadStep.Create, 400, "invalid_idempotency_key"))
    }

    @Test fun `ai_consent_required is its own final refusal, not the clip-conditions dialog`() {
        val f = uploadFailureFor(UploadStep.Create, 403, "ai_consent_required")
        assertEquals(UploadFailure.AiConsentRefused, f)
        assertEquals(UploadFailure.Retry.None, f.retry)
        assertNotEquals(UploadFailure.AgeRequired, f)
    }

    private fun assertNotEquals(a: Any, b: Any) = assertTrue(a != b)

    @Test fun `complete step errors`() {
        assertEquals(UploadFailure.UploadIncomplete, uploadFailureFor(UploadStep.Complete, 422, "upload_incomplete"))
        assertEquals(UploadFailure.Unreadable, uploadFailureFor(UploadStep.Complete, 422, "unreadable_video"))
        assertEquals(UploadFailure.TooLong, uploadFailureFor(UploadStep.Complete, 422, "video_too_long"))
        assertEquals(UploadFailure.IdentifyingMetadata, uploadFailureFor(UploadStep.Complete, 422, "identifying_metadata"))
        assertEquals(UploadFailure.UnsupportedFormat, uploadFailureFor(UploadStep.Complete, 422, "unsupported_format"))
        assertEquals(UploadFailure.UploadIncomplete, uploadFailureFor(UploadStep.Complete, 502, "storage_unavailable"))
        assertEquals(UploadFailure.NotFound, uploadFailureFor(UploadStep.Complete, 404, null))
        assertTrue(isTransientComplete(422, "upload_incomplete"))
        assertTrue(isTransientComplete(502, "storage_unavailable"))
        assertFalse(isTransientComplete(422, "unreadable_video"))
    }

    @Test fun `a bad clip asks for another one, a transient error for the same one`() {
        assertEquals(UploadFailure.Retry.PickNew, UploadFailure.TooLong.retry)
        assertEquals(UploadFailure.Retry.PickNew, UploadFailure.Unreadable.retry)
        assertEquals(UploadFailure.Retry.Again, UploadFailure.Network.retry)
        assertEquals(UploadFailure.Retry.Again, UploadFailure.PutFailed.retry)
    }

    @Test fun `every failure has its own message resource`() {
        val res = UploadFailure.entries.map { it.message }
        assertEquals(res.size, res.toSet().size)
        assertNotEquals(0, res.first())
    }

    @Test fun `download errors`() {
        assertEquals(DownloadFailure.NotReady, downloadFailureFor(409, "not_ready"))
        assertEquals(DownloadFailure.OverlayInvalid, downloadFailureFor(422, "overlay_invalid"))
        assertEquals(DownloadFailure.UnsupportedGlyph, downloadFailureFor(422, "unsupported_glyph"))
        assertEquals(DownloadFailure.Unavailable, downloadFailureFor(503, null))
        assertEquals(DownloadFailure.UnsupportedGlyph, downloadFailureForRender("unsupported_glyph"))
        assertEquals(DownloadFailure.RenderFailed, downloadFailureForRender("whatever"))
    }

    @Test fun `publish errors read the server code first`() {
        assertEquals(R.string.explore_video_pub_err_not_found, publishFailureMessageFor(404, "video_not_found"))
        assertEquals(R.string.explore_video_pub_err_not_ready, publishFailureMessageFor(409, "video_not_ready"))
        assertEquals(R.string.explore_video_pub_err_in_use, publishFailureMessageFor(409, "video_in_use"))
        assertEquals(R.string.explore_video_pub_err_promoting, publishFailureMessageFor(503, "video_promoting"))
        assertEquals(R.string.explore_video_pub_err_unavailable, publishFailureMessageFor(503, "video_unavailable"))
        // 409 already_reviewed is not about the video: the ordinary post messages apply.
        assertNull(publishFailureMessageFor(409, "already_reviewed"))
    }

    // ---- request building / wire
    @Test fun `idempotency keys are valid and fresh every time`() {
        val keys = (1..50).map { newIdempotencyKey() }
        assertTrue(keys.all { isValidIdempotencyKey(it) })
        assertEquals(50, keys.toSet().size)
        assertFalse(isValidIdempotencyKey("short"))
        assertFalse(isValidIdempotencyKey("has space in it"))
        assertFalse(isValidIdempotencyKey("a".repeat(129)))
    }

    @Test fun `create body carries exactly key, type and size`() {
        val o = parseJsonObject(createUploadBody("abcdefgh12", "video/mp4", 1234))!!
        assertEquals(setOf("idempotencyKey", "contentType", "size"), o.keys)
        assertEquals("abcdefgh12", o.str("idempotencyKey"))
        assertEquals(1234, o.int("size"))
    }

    @Test fun `only mp4 and mov are accepted`() {
        assertTrue(isAcceptedVideoType("video/mp4"))
        assertTrue(isAcceptedVideoType("video/quicktime"))
        assertFalse(isAcceptedVideoType("video/webm"))
        assertFalse(isAcceptedVideoType(null))
    }

    @Test fun `created upload parses both a new session and a reused asset`() {
        val fresh = parseCreatedUpload(http(200, """{"assetId":"a1","state":"uploading","uploadUrl":"https://storage.example/s","contentType":"video/mp4"}"""))!!
        assertEquals("a1", fresh.assetId); assertEquals("https://storage.example/s", fresh.uploadUrl); assertFalse(fresh.reused)
        val reused = parseCreatedUpload(http(200, """{"assetId":"a1","state":"processing","reused":true}"""))!!
        assertNull(reused.uploadUrl); assertTrue(reused.reused); assertEquals(ExploreVideoState.Processing, reused.state)
        assertNull(parseCreatedUpload(http(403, """{"error":"video_consent_required"}""")))
    }

    // ---- playback (contract §5)
    private val grantJson = """{"assetId":"a1","manifestUrl":"https://cdn.example/vdel/o/a/manifest.m3u8","ttlSeconds":600,"cookie":{"name":"Cloud-CDN-Cookie","value":"URLPrefix=abc:Expires=1:KeyName=k:Signature=zz","domain":"cdn.example","path":"/"},"overlay":null}"""

    @Test fun `playback grant sends the Cookie header on every request`() {
        val g = parsePlaybackGrant(http(200, grantJson))!!
        assertEquals("Cloud-CDN-Cookie=URLPrefix=abc:Expires=1:KeyName=k:Signature=zz", cookieHeaderValue(g))
        assertEquals(mapOf("Cookie" to cookieHeaderValue(g)), playbackRequestProperties(g))
        assertNull(g.overlay)
    }

    @Test fun `a cookie that could break its header is refused`() {
        assertNull(parsePlaybackGrant(http(200, grantJson.replace("Signature=zz", "Signature=zz; Path=/x"))))
        assertFalse(isSafeCookiePart("a\r\nb"))
        assertNull(parsePlaybackGrant(http(200, grantJson.replace("https://cdn", "http://cdn"))))
    }

    @Test fun `refresh fires at 80 percent of the ttl`() {
        assertEquals(480_000L, refreshDelayMs(600))
        assertEquals(80_000L, refreshDelayMs(100))
        assertEquals(10_000L, refreshDelayMs(5))
        assertEquals(480_000L, refreshDelayMs(0))
    }

    @Test fun `404 means do not play`() {
        assertEquals(PlaybackAccess.NotAvailable, playbackAccessFor(http(404, """{"error":"not_found"}""")))
        assertEquals(PlaybackAccess.Failed, playbackAccessFor(http(503, null)))
        assertTrue(playbackAccessFor(http(200, grantJson)) is PlaybackAccess.Granted)
        assertEquals(PlaybackAccess.Failed, playbackAccessFor(http(200, """{"manifestUrl":"https://x/y.m3u8"}""")))
    }

    @Test fun `hls urls and asset ids`() {
        val u = "https://cdn.example/vdel/11111111-1111-1111-1111-111111111111/22222222-2222-2222-2222-222222222222/manifest.m3u8"
        assertTrue(isHlsUrl(u))
        assertEquals("22222222-2222-2222-2222-222222222222", videoAssetIdFromManifestUrl(u))
        assertFalse(isHlsUrl("https://x/video.mp4?note=a.m3u8"))
        assertFalse(isHlsUrl("https://www.youtube.com/watch?v=abcdefghijk"))
        assertNull(videoAssetIdFromManifestUrl("http://cdn.example/vdel/11111111-1111-1111-1111-111111111111/22222222-2222-2222-2222-222222222222/manifest.m3u8"))
        assertNull(videoAssetIdFromManifestUrl("https://cdn.example/other/manifest.m3u8"))
        assertNull(videoAssetIdFromManifestUrl(null))
    }

    @Test fun `playback overlay is drawn only when its doc validates`() {
        val doc = """{"schema_version":1,"layers":[{"id":"a1","type":"text","text":"Xin chào","x":0.5,"y":0.5,"width":0.8,"size":0.07,"rotation":0,"align":"center","font":"sans","weight":"bold","color":"#ffffff","background":null,"outline":null,"shadow":true,"start_ms":0,"end_ms":3000}]}"""
        val good = parsePlaybackGrant(http(200, grantJson.replace("\"overlay\":null", "\"overlay\":{\"version\":3,\"doc\":$doc}")))!!
        assertNotNull(good.overlay); assertEquals(3, good.overlayVersion); assertEquals("Xin chào", good.overlay!!.layers[0].text)
        // an unknown field makes the doc invalid: no text, but the video still plays
        val bad = parsePlaybackGrant(http(200, grantJson.replace("\"overlay\":null", "\"overlay\":{\"version\":3,\"doc\":${doc.replace("\"shadow\":true", "\"shadow\":true,\"evil\":1")}}")))!!
        assertNull(bad.overlay)
        val empty = parsePlaybackGrant(http(200, grantJson.replace("\"overlay\":null", "\"overlay\":{\"version\":0,\"doc\":{\"schema_version\":1,\"layers\":[]}}")))!!
        assertNull(empty.overlay)
    }

    @Test fun `capability gate remembers a 404 for a while`() {
        val g = CapabilityGate(ttlMs = 1000)
        assertFalse(g.isKnownOff(0))
        g.markOff(100)
        assertTrue(g.isKnownOff(1099)); assertFalse(g.isKnownOff(1100))
        g.markOff(0); g.markOn(); assertFalse(g.isKnownOff(1))
    }
}
