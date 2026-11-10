package com.tappyai.app.reviews.video.overlay

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

@HiltViewModel
class OverlayEditorViewModel @Inject constructor(
    private val repo: OverlayRepository,
) : ViewModel() {
    private val sessionFlow = MutableStateFlow<OverlayEditorSession?>(null)
    private var started: String? = null

    /** Poster frame dimensions (the preview's frame); 0 when unknown. */
    private val _poster = MutableStateFlow(0 to 0)
    val posterSize: StateFlow<Pair<Int, Int>> = _poster.asStateFlow()

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val state: StateFlow<OverlayEditorState> = sessionFlow
        .flatMapLatest { it?.state ?: MutableStateFlow(OverlayEditorState()) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, OverlayEditorState())

    /** Idempotent per asset: reopening the editor for the same video keeps the unsaved draft. */
    fun start(assetId: String, durationMs: Long, posterUri: String?) {
        if (started == assetId) return
        started = assetId
        val s = OverlayEditorSession(repo, assetId, durationMs)
        sessionFlow.value = s
        viewModelScope.launch { s.load() }
        if (posterUri != null) viewModelScope.launch {
            val size = withContext(Dispatchers.IO) {
                runCatching {
                    val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    val path = Uri.parse(posterUri).path ?: return@runCatching 0 to 0
                    BitmapFactory.decodeFile(path, o)
                    o.outWidth to o.outHeight
                }.getOrDefault(0 to 0)
            }
            _poster.value = size
        }
    }

    private fun session() = sessionFlow.value
    fun select(id: String) { session()?.select(id) }
    fun scrub(ms: Long) { session()?.scrub(ms) }
    fun addLayer() { session()?.addLayer() }
    fun removeSelected() { session()?.removeSelected() }
    fun edit(change: (OverlayLayer) -> OverlayLayer) { session()?.edit(change) }
    fun transform(panX: Float, panY: Float, zoom: Float, rotation: Float, frameW: Float, frameH: Float) { session()?.transform(panX, panY, zoom, rotation, frameW, frameH) }
    fun clearMessage() { session()?.clearMessage() }
    fun save() { session()?.let { s -> viewModelScope.launch { s.save() } } }
    fun overwrite() { session()?.let { s -> viewModelScope.launch { s.overwrite() } } }
    fun reload() { session()?.let { s -> viewModelScope.launch { s.reloadFromServer() } } }
}
