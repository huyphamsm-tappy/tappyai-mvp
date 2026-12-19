package com.tappyai.app.reviews.video.overlay

import androidx.annotation.StringRes
import com.tappyai.app.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Web `video.overlay.unsavedBlocksPost` (iOS adbd3ef): a clip post must not go out without the text the person put on it.
 * True when the post is a clip, the clip has an asset, and the editor holds edits the server does not have.
 */
fun overlayBlocksPost(isVideoPost: Boolean, assetId: String?, unsavedEdits: Boolean): Boolean =
    isVideoPost && assetId != null && unsavedEdits

data class OverlayEditorState(
    val loading: Boolean = true,
    val loadFailed: Boolean = false,
    /** The version the server had when we loaded (0 = never saved); sent back on save for the conflict check. */
    val version: Int = 0,
    val doc: OverlayDoc = OverlayDoc.EMPTY,
    val selectedId: String? = null,
    /** Scrub position of the preview, in ms on the clip's clock. */
    val previewMs: Long = 0,
    val durationMs: Long = 0,
    val saving: Boolean = false,
    val dirty: Boolean = false,
    /** A one-line message for the author (error or "saved"), as a string resource. */
    @StringRes val message: Int? = null,
    /** Characters the DOWNLOAD font cannot draw (the save still succeeded). */
    val unsupportedChars: List<String> = emptyList(),
    /** Set on 409 `version_conflict`: the server's current version. The dialog offers "load new" or "overwrite". */
    val conflictVersion: Int? = null,
    /** Fields the server (or the local check) refused, e.g. `layers.0.text`. */
    val invalidFields: List<String> = emptyList(),
) {
    val selected: OverlayLayer? get() = doc.layers.firstOrNull { it.id == selectedId }
}

/**
 * The text editor's brain (pure + coroutines, no Android): load, edit with [OverlayEditorOps], save with the version check,
 * and the two ways out of a conflict. The screen only renders [state] and forwards taps.
 */
class OverlayEditorSession(
    private val repo: OverlayRepository,
    private val assetId: String,
    private val durationMs: Long,
    private val newId: () -> String = { newLayerId() },
) {
    private val _state = MutableStateFlow(OverlayEditorState(durationMs = durationMs))
    val state: StateFlow<OverlayEditorState> = _state.asStateFlow()

    suspend fun load() {
        _state.update { it.copy(loading = true, loadFailed = false, conflictVersion = null, message = null) }
        when (val r = repo.load(assetId)) {
            is OverlayLoad.Loaded -> _state.update {
                val doc = OverlayEditorOps.fitToDuration(r.doc, durationMs)
                it.copy(loading = false, version = r.version, doc = doc, selectedId = doc.layers.firstOrNull()?.id, dirty = false)
            }
            is OverlayLoad.NotFound, is OverlayLoad.Failed -> _state.update { it.copy(loading = false, loadFailed = true, message = R.string.explore_video_overlay_load_failed) }
        }
    }

    fun select(id: String) = _state.update { it.copy(selectedId = id) }

    fun scrub(ms: Long) = _state.update { it.copy(previewMs = ms.coerceIn(0, maxOf(0, durationMs))) }

    fun addLayer() {
        val s = _state.value
        if (!OverlayEditorOps.canAddLayer(s.doc)) { _state.update { it.copy(message = R.string.explore_video_overlay_max) }; return }
        val layer = defaultTextLayer(newId(), durationMs = if (durationMs > 0) durationMs else 3000L).let {
            // visible around the playhead, not necessarily from 0
            OverlayEditorOps.setTiming(it, s.previewMs, s.previewMs + 3000, if (durationMs > 0) durationMs else it.endMs)
        }
        _state.update { it.copy(doc = OverlayEditorOps.addLayer(it.doc, layer), selectedId = layer.id, dirty = true, message = null) }
    }

    fun removeSelected() = _state.update { st ->
        val id = st.selectedId ?: return@update st
        val doc = OverlayEditorOps.removeLayer(st.doc, id)
        st.copy(doc = doc, selectedId = doc.layers.lastOrNull()?.id, dirty = true)
    }

    /** Applies [change] to the selected layer (clamped into the schema's bounds). */
    fun edit(change: (OverlayLayer) -> OverlayLayer) = _state.update { st ->
        val id = st.selectedId ?: return@update st
        st.copy(doc = OverlayEditorOps.updateLayer(st.doc, id, change), dirty = true, message = null, invalidFields = emptyList())
    }

    /** One pinch/drag/rotate frame on the selected layer. */
    fun transform(panX: Float, panY: Float, zoom: Float, rotation: Float, frameW: Float, frameH: Float) =
        edit { OverlayEditorOps.transform(it, panX, panY, zoom, rotation, frameW, frameH) }

    fun clearMessage() = _state.update { it.copy(message = null) }

    suspend fun save() = saveWith(_state.value.version)

    private suspend fun saveWith(version: Int) {
        val s = _state.value
        if (s.saving) return
        _state.update { it.copy(saving = true, message = null, conflictVersion = null, invalidFields = emptyList(), unsupportedChars = emptyList()) }
        val doc = OverlayEditorOps.fitToDuration(s.doc, durationMs)
        when (val r = repo.save(assetId, version, doc, durationMs.takeIf { it > 0 })) {
            is OverlaySave.Saved -> _state.update {
                it.copy(saving = false, version = r.version, doc = doc, dirty = false, message = R.string.explore_video_overlay_saved, unsupportedChars = r.unsupportedChars)
            }
            is OverlaySave.Conflict -> _state.update { it.copy(saving = false, conflictVersion = r.currentVersion) }
            is OverlaySave.Invalid -> _state.update { it.copy(saving = false, message = R.string.explore_video_overlay_invalid, invalidFields = r.fields) }
            is OverlaySave.TooLarge -> _state.update { it.copy(saving = false, message = R.string.explore_video_overlay_too_large) }
            is OverlaySave.Deleted -> _state.update { it.copy(saving = false, message = R.string.explore_video_overlay_deleted) }
            is OverlaySave.NotFound, is OverlaySave.Failed -> _state.update { it.copy(saving = false, message = R.string.explore_video_overlay_save_failed) }
        }
    }

    /** Conflict, "Ghi đè": save OUR document against the server's current version. */
    suspend fun overwrite() {
        val v = _state.value.conflictVersion ?: return
        saveWith(v)
    }

    /** Conflict, "Tải bản mới": drop our edits and load what the server has. */
    suspend fun reloadFromServer() = load()
}
