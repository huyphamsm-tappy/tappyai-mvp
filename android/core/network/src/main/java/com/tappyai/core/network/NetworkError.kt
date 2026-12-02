package com.tappyai.core.network

/** Every way an API call can fail, mapped from the raw exceptions [safeApiCall] catches —
 *  callers branch on this instead of catching `IOException`/`HttpException`/etc. themselves. */
sealed class NetworkError {
    /**
     * [message] is the HTTP reason phrase (or a code a caller put there). [serverCode] / [serverMessage] are the `error` / `message`
     * the server itself wrote in a JSON error body, when it wrote them: [serverMessage] is already worded for the person, in the
     * language the request asked for, so a screen may show it as it is (web 02/12: `invalid_media`, `content_blocked`, `moderation_*`).
     */
    data class Http(val code: Int, val message: String?, val serverCode: String? = null, val serverMessage: String? = null) : NetworkError()
    data object NoConnectivity : NetworkError()
    /** The phone HAS a network, but the TappyAI server could not be reached (refused, unreachable, dropped). */
    data object ServerUnreachable : NetworkError()
    data object Timeout : NetworkError()
    data class Serialization(val throwable: Throwable) : NetworkError()
    data class Unknown(val throwable: Throwable) : NetworkError()
}
