package com.tappyai.app.scan.data

import com.tappyai.app.ProductFlags
import com.tappyai.core.network.NetworkError
import com.tappyai.core.network.NetworkResult
import com.tappyai.core.network.safeApiCall
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Backend-backed [ScanRepository]. Goes through core:network's [safeApiCall], which maps
 * HttpException/IOException/timeout/serialization into [NetworkResult.Error] and rethrows
 * CancellationException so coroutine cancellation keeps working.
 *
 * Quét is hidden ([ProductFlags.SHOW_SCAN], web `SHOW_SCAN = false`): while [enabled] is false
 * nothing is sent and the answer is the same 404 `not_available` the server gives. Hilt uses the
 * secondary constructor, so the product flag decides; a test passes [enabled] directly.
 */
@Singleton
class RealScanRepository internal constructor(
    private val api: ScanApi,
    private val enabled: Boolean,
) : ScanRepository {

    @Inject
    constructor(api: ScanApi) : this(api, ProductFlags.SHOW_SCAN)

    override suspend fun scan(imageBase64: String, mimeType: String): NetworkResult<String> {
        if (!enabled) return NetworkResult.Error(NetworkError.Http(code = 404, message = "not_available"))
        return safeApiCall {
            api.scan(ScanRequestDto(imageBase64 = imageBase64, mimeType = mimeType)).text
        }
    }
}
