package com.tappyai.app.reviews.video.overlay

import com.tappyai.app.reviews.video.ExploreVideoRemote
import com.tappyai.app.reviews.video.VideoHttp
import com.tappyai.app.reviews.video.int
import com.tappyai.app.reviews.video.strList
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonObject
import java.io.IOException

/** `GET .../overlay` → `{ version, doc }` (version 0 + an empty doc when nothing was saved yet). */
sealed interface OverlayLoad {
    data class Loaded(val version: Int, val doc: OverlayDoc) : OverlayLoad

    /** 404 (not the owner / not found / feature off) — nothing to draw, nothing to edit. */
    data object NotFound : OverlayLoad
    data object Failed : OverlayLoad
}

/** `PUT .../overlay` outcome (contract §3). */
sealed interface OverlaySave {
    /** 200: [version] is the new version; [unsupportedChars] are characters the DOWNLOAD font cannot draw (the save still succeeded). */
    data class Saved(val version: Int, val unsupportedChars: List<String>) : OverlaySave

    /** 409 `version_conflict`: somebody (another device) saved first; [currentVersion] is what the server has now. */
    data class Conflict(val currentVersion: Int) : OverlaySave

    /** 400 `invalid_overlay`: [fields] are the offending paths, e.g. `layers.0.text`. */
    data class Invalid(val fields: List<String>) : OverlaySave
    data object TooLarge : OverlaySave
    data object Deleted : OverlaySave
    data object NotFound : OverlaySave
    data object Failed : OverlaySave
}

fun overlayLoadFor(r: VideoHttp): OverlayLoad {
    if (r.status == 404) return OverlayLoad.NotFound
    if (!r.ok) return OverlayLoad.Failed
    val version = r.body.int("version") ?: return OverlayLoad.Failed
    val docEl = r.body?.get("doc")
    // A stored document that no longer validates (older schema, corrupted row) opens as an empty one: the author can write
    // a fresh one over it, and the server's version check still protects against a concurrent save.
    val doc = (validateOverlayDoc(docEl) as? OverlayValidation.Ok)?.doc ?: OverlayDoc.EMPTY
    return OverlayLoad.Loaded(version, doc)
}

fun overlaySaveFor(r: VideoHttp): OverlaySave = when {
    r.ok -> {
        val warnings = (r.body?.get("warnings") as? JsonObject).strList("unsupported_chars")
        r.body.int("version")?.let { OverlaySave.Saved(it, warnings) } ?: OverlaySave.Failed
    }
    r.status == 409 && r.code == "version_conflict" -> r.body.int("version")?.let { OverlaySave.Conflict(it) } ?: OverlaySave.Failed
    r.status == 409 && r.code == "asset_deleted" -> OverlaySave.Deleted
    r.status == 400 && r.code == "invalid_overlay" -> OverlaySave.Invalid(r.body.strList("fields"))
    r.status == 413 -> OverlaySave.TooLarge
    r.status == 404 -> OverlaySave.NotFound
    else -> OverlaySave.Failed
}

class OverlayRepository(private val remote: ExploreVideoRemote) {
    suspend fun load(assetId: String): OverlayLoad = try {
        overlayLoadFor(remote.getOverlay(assetId))
    } catch (e: CancellationException) {
        throw e
    } catch (e: IOException) {
        OverlayLoad.Failed
    }

    /**
     * Validates locally first (a document the server will refuse is never sent — the author gets the field list at once),
     * then `PUT { version, doc }`. [durationMs] is the clip's own length.
     */
    suspend fun save(assetId: String, version: Int, doc: OverlayDoc, durationMs: Long?): OverlaySave {
        val local = validateOverlayDoc(com.tappyai.app.reviews.video.parseJsonObject(serializeOverlay(doc)), durationMs)
        if (local is OverlayValidation.Invalid) return OverlaySave.Invalid(local.errors)
        val body = overlaySaveBody(version, doc)
        if (body.length > MAX_OVERLAY_BYTES * 2) return OverlaySave.TooLarge
        return try {
            overlaySaveFor(remote.putOverlay(assetId, body))
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            OverlaySave.Failed
        }
    }
}
