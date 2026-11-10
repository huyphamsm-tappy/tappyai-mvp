package com.tappyai.app.reviews.video.overlay

/**
 * Pure editing operations on an [OverlayDoc] (no Android, no Compose), so each rule — bounds, clamping, the layer cap —
 * is unit-tested. Every result stays inside what the validator accepts; the server remains the authority.
 */
object OverlayEditorOps {
    private const val SIZE_MIN = 0.02
    private const val SIZE_MAX = 0.2
    private const val WIDTH_MIN = 0.1
    private const val WIDTH_MAX = 1.0

    /** The cap is the schema's. Returns the document unchanged (and `null` id) when it is full. */
    fun addLayer(doc: OverlayDoc, layer: OverlayLayer): OverlayDoc =
        if (doc.layers.size >= MAX_LAYERS) doc else OverlayDoc(doc.layers + layer)

    fun canAddLayer(doc: OverlayDoc): Boolean = doc.layers.size < MAX_LAYERS

    fun removeLayer(doc: OverlayDoc, id: String): OverlayDoc = OverlayDoc(doc.layers.filterNot { it.id == id })

    fun updateLayer(doc: OverlayDoc, id: String, change: (OverlayLayer) -> OverlayLayer): OverlayDoc =
        OverlayDoc(doc.layers.map { if (it.id == id) clamp(change(it)) else it })

    /** Moves the centre by a drag of ([dxPx], [dyPx]) on a frame of [frameWidth] × [frameHeight] pixels; the centre never leaves the frame. */
    fun move(layer: OverlayLayer, dxPx: Float, dyPx: Float, frameWidth: Float, frameHeight: Float): OverlayLayer {
        if (frameWidth <= 0f || frameHeight <= 0f) return layer
        return layer.copy(
            x = (layer.x + dxPx / frameWidth).coerceIn(0.0, 1.0),
            y = (layer.y + dyPx / frameHeight).coerceIn(0.0, 1.0),
        )
    }

    /** Pinch: multiplies the font size (a fraction of the frame width), kept within the schema's range. */
    fun scale(layer: OverlayLayer, factor: Float): OverlayLayer =
        if (factor <= 0f || !factor.isFinite()) layer else layer.copy(size = (layer.size * factor).coerceIn(SIZE_MIN, SIZE_MAX))

    /** Rotates by [deltaDegrees] (clockwise), wrapped into −180..180. */
    fun rotate(layer: OverlayLayer, deltaDegrees: Float): OverlayLayer =
        if (!deltaDegrees.isFinite()) layer else layer.copy(rotation = wrapDegrees(layer.rotation + deltaDegrees))

    /** One gesture frame: pan + zoom + rotation together, as `detectTransformGestures` reports them. */
    fun transform(layer: OverlayLayer, panX: Float, panY: Float, zoom: Float, rotationDelta: Float, frameWidth: Float, frameHeight: Float): OverlayLayer =
        rotate(scale(move(layer, panX, panY, frameWidth, frameHeight), zoom), rotationDelta)

    fun wrapDegrees(deg: Double): Double {
        var d = deg % 360.0
        if (d > 180.0) d -= 360.0
        if (d < -180.0) d += 360.0
        return d
    }

    /** Sets when the layer is on screen; both ends stay inside the clip and `end > start` (≥ 100 ms where the clip allows). */
    fun setTiming(layer: OverlayLayer, startMs: Long, endMs: Long, durationMs: Long): OverlayLayer {
        val maxEnd = maxOf(1L, durationMs)
        val s = startMs.coerceIn(0L, maxEnd - 1)
        val e = endMs.coerceIn(s + 1, maxEnd)
        return layer.copy(startMs = s, endMs = e)
    }

    fun setText(layer: OverlayLayer, text: String): OverlayLayer = layer.copy(text = text.take(MAX_TEXT_LENGTH * 2).lines().take(MAX_TEXT_LINES).joinToString("\n"))

    /** Pulls every numeric field back inside the schema's bounds (used after any edit). */
    fun clamp(l: OverlayLayer): OverlayLayer = l.copy(
        x = l.x.coerceIn(0.0, 1.0),
        y = l.y.coerceIn(0.0, 1.0),
        width = l.width.coerceIn(WIDTH_MIN, WIDTH_MAX),
        size = l.size.coerceIn(SIZE_MIN, SIZE_MAX),
        rotation = wrapDegrees(l.rotation),
        background = l.background?.copy(opacity = l.background.opacity.coerceIn(0.0, 1.0)),
        outline = l.outline?.copy(width = l.outline.width.coerceIn(0.0, 0.2)),
    )

    /**
     * Fits every layer's times to a clip of [durationMs] (a document saved against a longer clip, or a default layer of
     * 3 s on a 2 s clip) so the first save is not refused with `invalid_overlay` for a timing the author never chose.
     */
    fun fitToDuration(doc: OverlayDoc, durationMs: Long): OverlayDoc =
        if (durationMs <= 0) doc else OverlayDoc(doc.layers.map { setTiming(it, it.startMs, it.endMs, durationMs) })
}
