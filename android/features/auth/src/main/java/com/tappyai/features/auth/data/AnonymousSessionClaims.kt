package com.tappyai.features.auth.data

import com.tappyai.core.security.JwtDecoder
import java.io.IOException

/**
 * Whether an access token belongs to a Supabase Anonymous Sign-ins session.
 *
 * Kept as a free function rather than a private method on [AuthRepository] so the branch that
 * decides Anonymous-vs-Authenticated can be unit-tested on the JVM without constructing the
 * Supabase client. [AuthRepository.sessionState] is the only production caller.
 *
 * Fails toward "not anonymous": a malformed token, a missing claim, or anything the decoder
 * cannot read yields false. Mistaking a real account for anonymous would strand a paying-tier
 * user in the 5/day anonymous quota, whereas the opposite mistake is caught immediately by the
 * server, which re-derives everything from the verified token.
 */
internal fun isAnonymousSession(accessToken: String?): Boolean {
    if (accessToken.isNullOrBlank()) return false
    return JwtDecoder.decode(accessToken)?.isAnonymous == true
}

/**
 * After a failed cold-start restore: true when the stored token belonged to a real account (so the
 * app must show a notice instead of silently becoming a guest). A guest token, or no readable
 * token, gives false and the normal guest bootstrap runs. A token that decodes but is not
 * anonymous counts as a real account.
 */
internal fun shouldNotifySessionLost(storedAccessToken: String?): Boolean {
    if (storedAccessToken.isNullOrBlank()) return false
    val claims = JwtDecoder.decode(storedAccessToken) ?: return false
    return !claims.isAnonymous
}

/** Why a saved real-account session did not come back at launch. */
enum class SessionNotice {
    /** The server refused the saved session: sign in again (tokens are cleared). */
    Expired,

    /** The app could not reach the server: the saved session is KEPT, try again with a connection. */
    Offline,
}

/**
 * True when a restore failure is only a connectivity problem (no network, DNS, timeout), anywhere in
 * the cause chain. Such a failure must not delete the saved session: the server never said no.
 */
fun isTransientNetworkFailure(e: Throwable): Boolean {
    var cur: Throwable? = e
    var depth = 0
    while (cur != null && depth < 8) {
        if (cur is IOException) return true
        val name = cur.javaClass.simpleName
        if (name == "HttpRequestException" || name == "HttpRequestTimeoutException") return true
        cur = cur.cause
        depth++
    }
    return false
}
