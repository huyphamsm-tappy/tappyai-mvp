package com.tappyai.app.config

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class VideoLimitsTest {
    @Test fun `no upload block keeps the web defaults`() {
        assertEquals(VideoLimits(150, 305), VideoLimits.from(null))
        assertEquals(VideoLimits(150, 305), VideoLimits.from(UploadLimitsDto()))
    }

    @Test fun `server values win and a broken value keeps the default`() {
        assertEquals(VideoLimits(80, 120), VideoLimits.from(UploadLimitsDto(80, 120)))
        assertEquals(VideoLimits(150, 305), VideoLimits.from(UploadLimitsDto(0, -5)))
    }

    @Test fun `the real config body parses with the upload block among other keys`() {
        val body = """{"flags":{"publicShare":true},"upload":{"maxPhotosPerReview":6,"maxPhotoSizeMb":5,"maxVideoSizeMb":150,"maxVideoDurationSec":300,"maxVideoDurationAcceptSec":305},"video":{"linkProviders":["youtube"]}}"""
        val dto = Json { ignoreUnknownKeys = true }.decodeFromString(ProductFlagsDto.serializer(), body)
        assertEquals(VideoLimits(150, 305), VideoLimits.from(dto.upload))
    }
}
