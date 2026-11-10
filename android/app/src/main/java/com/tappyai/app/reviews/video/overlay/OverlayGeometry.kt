package com.tappyai.app.reviews.video.overlay

import kotlin.math.roundToInt

/**
 * ONE geometry rule for text overlays — the Android twin of the web's `layout.ts`, shared by the editor preview and the
 * playback layer, so what the author sees while editing is what viewers see (and what the server burns into the download).
 * Everything derives from the layer's normalised numbers and the frame WIDTH in pixels; glyph rasterisation is the only thing
 * that may differ by a pixel or so.
 */
object OverlayGeometry {
    /** Horizontal / vertical padding inside the box, in em. Always reserved (a layer without a background wraps the same). */
    const val PADDING_X_EM = 0.4f
    const val PADDING_Y_EM = 0.2f

    /** The fixed look of `shadow = true`, in em of the font size. */
    const val SHADOW_DX = 0.04f
    const val SHADOW_DY = 0.06f
    const val SHADOW_BLUR = 0.08f
    const val SHADOW_OPACITY = 0.6f

    /** Font size in pixels: `size` is a fraction of the frame WIDTH (never below 6 px). */
    fun fontPx(layer: OverlayLayer, frameWidth: Float): Int = maxOf(6, (layer.size * frameWidth).roundToInt())

    /** The layer's wrap width in pixels (`width` is a fraction of the frame width; never below 8 px). */
    fun boxWidthPx(layer: OverlayLayer, frameWidth: Float): Int = maxOf(8, (layer.width * frameWidth).roundToInt())

    /** The layer's CENTRE in frame pixels: `x`,`y` are fractions of the frame. */
    fun centerPx(layer: OverlayLayer, frameWidth: Float, frameHeight: Float): Pair<Float, Float> =
        (layer.x * frameWidth).toFloat() to (layer.y * frameHeight).toFloat()

    /** On screen from its start (inclusive) to its end (exclusive). */
    fun isVisible(layer: OverlayLayer, timeMs: Long): Boolean = timeMs >= layer.startMs && timeMs < layer.endMs

    /** Outline thickness of the DRAWN stroke in px: the glyph grows by `width × fontSize` on every side. */
    fun outlinePx(layer: OverlayLayer, frameWidth: Float): Float = ((layer.outline?.width ?: 0.0) * fontPx(layer, frameWidth)).toFloat()

    /** Where the video FRAME sits inside its view, in view pixels. The normalised numbers are fractions of THIS rectangle. */
    data class FrameRect(val left: Float, val top: Float, val width: Float, val height: Float)

    /**
     * The frame rectangle for a [videoW]x[videoH] picture shown in a [viewW]x[viewH] view: [crop] = centre-crop (the feed fills
     * the page; the frame then overflows the view and the overlay is cropped with it, exactly like the picture), otherwise
     * fit (the editor preview; letterboxed). Unknown video size gives the whole view.
     */
    fun frameRect(viewW: Float, viewH: Float, videoW: Int, videoH: Int, crop: Boolean): FrameRect {
        if (videoW <= 0 || videoH <= 0 || viewW <= 0f || viewH <= 0f) return FrameRect(0f, 0f, viewW, viewH)
        val sx = viewW / videoW
        val sy = viewH / videoH
        val s = if (crop) maxOf(sx, sy) else minOf(sx, sy)
        val w = videoW * s
        val h = videoH * s
        return FrameRect((viewW - w) / 2f, (viewH - h) / 2f, w, h)
    }

    /** `#rrggbb` → opaque ARGB int (the validator guarantees the shape; anything else falls back to black). */
    fun argb(hex: String, alpha: Double = 1.0): Int {
        val rgb = if (hex.length == 7 && hex[0] == '#') hex.substring(1).toIntOrNull(16) ?: 0 else 0
        val a = (alpha.coerceIn(0.0, 1.0) * 255).roundToInt()
        return (a shl 24) or rgb
    }
}
