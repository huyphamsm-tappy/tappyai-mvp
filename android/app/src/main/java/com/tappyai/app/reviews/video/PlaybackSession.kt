package com.tappyai.app.reviews.video

import java.net.URI

/**
 * Pure rules of native HLS playback (contract §5). The signed CDN cookie is what authorises every manifest/playlist/segment
 * request; it lives [PlaybackGrant.ttlSeconds] (600) and must be renewed before it lapses or the stream dies mid-clip.
 */

/** True when the URL's PATH ends in `.m3u8` (a query that merely mentions it does not count) — the web's `isHlsUrl`. */
fun isHlsUrl(url: String?): Boolean {
    if (url.isNullOrBlank()) return false
    val path = runCatching { URI(url).path }.getOrNull() ?: return false
    return path.lowercase().endsWith(".m3u8")
}

private const val UUID = "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}"
private val MANIFEST_PATH = Regex("^/vdel/$UUID/($UUID)/manifest\\.m3u8$", RegexOption.IGNORE_CASE)

/** The asset id of a delivery manifest URL (`https://<cdn>/vdel/<owner>/<asset>/manifest.m3u8`), or null for anything else — the web's `videoAssetIdFromManifestUrl`. */
fun videoAssetIdFromManifestUrl(url: String?): String? {
    if (url.isNullOrBlank()) return null
    val uri = runCatching { URI(url) }.getOrNull() ?: return null
    if (uri.scheme != "https") return null
    return MANIFEST_PATH.matchEntire(uri.rawPath ?: return null)?.groupValues?.get(1)?.lowercase()
}

/** `Cookie` request header value for [grant]: `Cloud-CDN-Cookie=<value>`. */
fun cookieHeaderValue(grant: PlaybackGrant): String = "${grant.cookieName}=${grant.cookieValue}"

/** Request properties every data-source request of the player carries. */
fun playbackRequestProperties(grant: PlaybackGrant): Map<String, String> = mapOf("Cookie" to cookieHeaderValue(grant))

/** The refresh fires at 80 % of the TTL (≈480 s for 600 s), never sooner than 10 s so a tiny TTL cannot spin the network. */
fun refreshDelayMs(ttlSeconds: Int): Long {
    val ttl = if (ttlSeconds > 0) ttlSeconds else DEFAULT_PLAYBACK_TTL_SECONDS
    return (ttl * 1000L * 8 / 10).coerceAtLeast(10_000L)
}

/** What the surface shows while it asks for (and renews) playback. */
sealed interface PlaybackAccess {
    data object Loading : PlaybackAccess
    data class Granted(val grant: PlaybackGrant) : PlaybackAccess

    /** 404: not published / not approved / not for this viewer. Nothing plays. */
    data object NotAvailable : PlaybackAccess

    /** 503, network, anything else: nothing plays right now. */
    data object Failed : PlaybackAccess
}

/** Web parity (useVideoPlayback): a fatal player error is first treated as a lapsed/revoked cookie — ask again and restart, up to three times — before it becomes an error state with a retry. */
const val MAX_PLAYER_RECOVERIES = 3

fun shouldReaskAfterPlayerError(recoveriesSoFar: Int): Boolean = recoveriesSoFar < MAX_PLAYER_RECOVERIES

/** What a viewer sees in place of a clip that is not playing (never a bare black frame). */
enum class ClipStatus { Loading, Unavailable, Failed }

fun clipStatusFor(access: PlaybackAccess): ClipStatus = when (access) {
    PlaybackAccess.NotAvailable -> ClipStatus.Unavailable
    PlaybackAccess.Failed -> ClipStatus.Failed
    else -> ClipStatus.Loading
}

/** Only a failure that may be transient offers "Try again"; "not available" (404: unpublished/hidden/not for this viewer) does not, like the web. */
fun clipStatusOffersRetry(status: ClipStatus): Boolean = status == ClipStatus.Failed

fun playbackAccessFor(r: VideoHttp): PlaybackAccess = when {
    r.status == 404 -> PlaybackAccess.NotAvailable
    r.ok -> parsePlaybackGrant(r)?.let { PlaybackAccess.Granted(it) } ?: PlaybackAccess.Failed
    else -> PlaybackAccess.Failed
}
