package com.tappyai.app.reviews.video

import com.tappyai.core.network.NetworkError
import com.tappyai.core.network.NetworkResult
import com.tappyai.core.network.safeApiCall
import retrofit2.HttpException

/** The server's machine code from a Retrofit error body (`{"error":"video_not_ready"}`), or null. */
fun serverErrorCode(e: HttpException): String? = runCatching { parseJsonObject(e.response()?.errorBody()?.string()).str("error") }.getOrNull()

/**
 * [safeApiCall] that, when [keep] is true, puts the server's `error` code into [NetworkError.Http.message] of an HTTP failure
 * (core:network keeps only the reason phrase). Used by the one call whose failures differ by code with the SAME status:
 * `POST /api/reviews` with a `videoAssetId` (409 `video_not_ready` vs `video_in_use` vs `already_reviewed`).
 * Everything else behaves exactly like [safeApiCall].
 */
suspend fun <T> safeApiCallKeepingErrorCode(keep: Boolean, call: suspend () -> T): NetworkResult<T> {
    if (!keep) return safeApiCall(call)
    var coded: NetworkError.Http? = null
    val result = safeApiCall {
        try {
            call()
        } catch (e: HttpException) {
            val body = com.tappyai.core.network.ServerErrorBody.of(e)
            coded = NetworkError.Http(code = e.code(), message = body.code ?: e.message(), serverCode = body.code, serverMessage = body.message)
            throw e
        }
    }
    return coded?.let { NetworkResult.Error(it) } ?: result
}
