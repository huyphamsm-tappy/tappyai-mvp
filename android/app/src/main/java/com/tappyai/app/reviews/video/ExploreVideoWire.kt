package com.tappyai.app.reviews.video

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import com.tappyai.app.reviews.video.overlay.OverlayDoc
import com.tappyai.app.reviews.video.overlay.OverlayValidation
import com.tappyai.app.reviews.video.overlay.validateOverlayDoc
import java.util.UUID

/** One HTTP answer from the video routes: status + the JSON object body when it had one. */
data class VideoHttp(val status: Int, val body: JsonObject?) {
    /** The server's machine code (`{"error": "..."}`), when it sent one. */
    val code: String? get() = body.str("error")
    val ok: Boolean get() = status in 200..299
}

internal fun JsonObject?.str(key: String): String? = (this?.get(key) as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
internal fun JsonObject?.int(key: String): Int? = (this?.get(key) as? JsonPrimitive)?.intOrNull
internal fun JsonObject?.bool(key: String): Boolean? = (this?.get(key) as? JsonPrimitive)?.booleanOrNull

private val lenientJson = Json { ignoreUnknownKeys = true }

fun parseJsonObject(text: String?): JsonObject? =
    if (text.isNullOrBlank()) null else runCatching { lenientJson.parseToJsonElement(text).jsonObject }.getOrNull()

/**
 * Contract §2: `idempotencyKey` is 8..128 characters of `[A-Za-z0-9_-]` and is generated NEW for every attempt
 * (same key while uploading = same asset + a fresh upload session; a failed asset is never reused).
 */
fun newIdempotencyKey(): String = "a" + UUID.randomUUID().toString().replace("-", "")

private val KEY_RE = Regex("[A-Za-z0-9_-]{8,128}")
fun isValidIdempotencyKey(key: String): Boolean = KEY_RE.matches(key)

/** The two container types the server accepts. */
fun isAcceptedVideoType(contentType: String?): Boolean = contentType == "video/mp4" || contentType == "video/quicktime"

fun createUploadBody(idempotencyKey: String, contentType: String, size: Long): String = buildJsonObject {
    put("idempotencyKey", idempotencyKey)
    put("contentType", contentType)
    put("size", size)
}.toString()

fun playbackRequestBody(): String = buildJsonObject { put("client", "native") }.toString()

/** Answer of `POST /api/video/uploads`. [uploadUrl] is null when the video is already past the upload step (`reused`). */
data class CreatedUpload(val assetId: String, val state: ExploreVideoState?, val uploadUrl: String?, val contentType: String?, val reused: Boolean)

fun parseCreatedUpload(r: VideoHttp): CreatedUpload? {
    if (!r.ok) return null
    val id = r.body.str("assetId")?.takeIf { it.isNotBlank() } ?: return null
    return CreatedUpload(
        assetId = id,
        state = ExploreVideoState.fromWire(r.body.str("state")),
        uploadUrl = r.body.str("uploadUrl")?.takeIf { it.isNotBlank() },
        contentType = r.body.str("contentType"),
        reused = r.body.bool("reused") == true,
    )
}

/** Answer of `/complete` and `GET /api/video/uploads/{id}`: `{ assetId, state }`. */
fun parseState(r: VideoHttp): ExploreVideoState? = if (r.ok) ExploreVideoState.fromWire(r.body.str("state")) else null

/** Answer of `POST /api/video/playback/{assetId}` (contract §5). */
data class PlaybackGrant(
    val assetId: String,
    val manifestUrl: String,
    val ttlSeconds: Int,
    val cookieName: String,
    val cookieValue: String,
    /** `overlay.doc` validated against schema v1; null when absent, null in the answer, empty or INVALID (the video still plays, no text is drawn). */
    val overlay: OverlayDoc? = null,
    /** `overlay.version` (0 when none). */
    val overlayVersion: Int = 0,
)

/** Contract §5: the playback answer's `overlay: { version, doc } | null`. An invalid doc is dropped, never drawn. */
fun overlayOfPlayback(body: JsonObject?): OverlayDoc? {
    val o = body?.get("overlay") as? JsonObject ?: return null
    return (validateOverlayDoc(o["doc"]) as? OverlayValidation.Ok)?.doc?.takeIf { it.layers.isNotEmpty() }
}

fun parsePlaybackGrant(r: VideoHttp): PlaybackGrant? {
    if (!r.ok) return null
    val manifest = r.body.str("manifestUrl")?.takeIf { it.startsWith("https://") } ?: return null
    val cookie = r.body?.get("cookie") as? JsonObject ?: return null
    val name = cookie.str("name") ?: return null
    val value = cookie.str("value") ?: return null
    if (!isSafeCookiePart(name) || !isSafeCookiePart(value)) return null
    return PlaybackGrant(
        assetId = r.body.str("assetId") ?: "",
        manifestUrl = manifest,
        ttlSeconds = r.body.int("ttlSeconds")?.takeIf { it > 0 } ?: DEFAULT_PLAYBACK_TTL_SECONDS,
        cookieName = name,
        cookieValue = value,
        overlay = overlayOfPlayback(r.body),
        overlayVersion = (r.body?.get("overlay") as? JsonObject).int("version") ?: 0,
    )
}

/** A cookie name/value that cannot break out of its header: no control characters, `;`, `,` or whitespace. */
fun isSafeCookiePart(s: String): Boolean = s.isNotEmpty() && s.all { it.code in 0x21..0x7E && it != ';' && it != ',' }

/** Answer of `GET/POST .../download` (contract §4). */
enum class DownloadStatus(val wire: String) {
    None("none"), Rendering("rendering"), Ready("ready"), Failed("failed");

    companion object {
        fun fromWire(v: String?): DownloadStatus? = entries.firstOrNull { it.wire == v }
    }
}

data class DownloadInfo(val status: DownloadStatus, val code: String?)

fun parseDownloadInfo(r: VideoHttp): DownloadInfo? {
    if (!r.ok) return null
    val status = DownloadStatus.fromWire(r.body.str("status")) ?: return null
    return DownloadInfo(status, r.body.str("code"))
}

/** A JSON array of strings (used only to read `fields` from a 400 `invalid_overlay`). */
internal fun JsonObject?.strList(key: String): List<String> =
    (this?.get(key) as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content }.orEmpty()

const val DEFAULT_PLAYBACK_TTL_SECONDS = 600
