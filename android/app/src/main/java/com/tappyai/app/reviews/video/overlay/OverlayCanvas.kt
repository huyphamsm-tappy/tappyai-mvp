package com.tappyai.app.reviews.video.overlay

import android.graphics.Paint
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas

/**
 * Draws [doc]'s text layers that are visible at [timeMs], over a frame of [videoWidth] x [videoHeight] shown in this view
 * ([crop] = centre-crop like the feed's player, otherwise fit like the editor preview). Every number comes from
 * [OverlayGeometry] — the one rule the editor and the player share — so the picture is the same in both places:
 * centre = (x, y) of the frame, wrap width = `width` of the frame width, font = `size` of the frame width.
 */
@Composable
fun OverlayCanvas(
    doc: OverlayDoc,
    timeMs: Long,
    videoWidth: Int,
    videoHeight: Int,
    crop: Boolean,
    modifier: Modifier = Modifier,
) {
    if (doc.layers.isEmpty()) return
    Canvas(modifier = modifier) {
        val frame = OverlayGeometry.frameRect(size.width, size.height, videoWidth, videoHeight, crop)
        drawIntoCanvas { c ->
            val nc = c.nativeCanvas
            for (layer in doc.layers) {
                if (!OverlayGeometry.isVisible(layer, timeMs)) continue
                nc.save()
                try {
                    OverlayLayerPainter.draw(nc, layer, frame)
                } finally {
                    nc.restore()
                }
            }
        }
    }
}

/** The native drawing of ONE layer (kept apart from Compose so it has a single, small surface). */
internal object OverlayLayerPainter {
    fun draw(canvas: android.graphics.Canvas, layer: OverlayLayer, frame: OverlayGeometry.FrameRect) {
        val fontPx = OverlayGeometry.fontPx(layer, frame.width).toFloat()
        val boxW = OverlayGeometry.boxWidthPx(layer, frame.width).toFloat()
        val padX = fontPx * OverlayGeometry.PADDING_X_EM
        val padY = fontPx * OverlayGeometry.PADDING_Y_EM
        val textW = maxOf(1, (boxW - 2 * padX).toInt())
        val face = Typeface.create(Typeface.SANS_SERIF, if (layer.weight == OverlayWeight.Bold) Typeface.BOLD else Typeface.NORMAL)
        val align = when (layer.align) {
            OverlayAlign.Left -> Layout.Alignment.ALIGN_NORMAL
            OverlayAlign.Center -> Layout.Alignment.ALIGN_CENTER
            OverlayAlign.Right -> Layout.Alignment.ALIGN_OPPOSITE
        }

        fun layoutFor(paint: TextPaint) = StaticLayout.Builder.obtain(layer.text, 0, layer.text.length, paint, textW)
            .setAlignment(align).setIncludePad(false).build()

        val fill = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = face; textSize = fontPx; color = OverlayGeometry.argb(layer.color)
            if (layer.shadow) setShadowLayer(
                OverlayGeometry.SHADOW_BLUR * fontPx, OverlayGeometry.SHADOW_DX * fontPx, OverlayGeometry.SHADOW_DY * fontPx,
                OverlayGeometry.argb("#000000", OverlayGeometry.SHADOW_OPACITY.toDouble()),
            )
        }
        val fillLayout = layoutFor(fill)
        var contentW = 0f
        for (i in 0 until fillLayout.lineCount) contentW = maxOf(contentW, fillLayout.getLineWidth(i))
        val boxH = fillLayout.height + 2 * padY

        // The layer's centre, then rotate about it, then lay the box out around the centre.
        val (cx, cy) = OverlayGeometry.centerPx(layer, frame.width, frame.height)
        canvas.translate(frame.left + cx, frame.top + cy)
        canvas.rotate(layer.rotation.toFloat())
        canvas.translate(-boxW / 2f, -boxH / 2f)

        // Background hugs the text (like the web's inline-block), placed by the alignment inside the box.
        layer.background?.takeIf { it.opacity > 0 }?.let { bg ->
            val w = minOf(boxW, contentW + 2 * padX)
            val left = when (layer.align) { OverlayAlign.Left -> 0f; OverlayAlign.Center -> (boxW - w) / 2f; OverlayAlign.Right -> boxW - w }
            val p = Paint().apply { color = OverlayGeometry.argb(bg.color, bg.opacity) }
            canvas.drawRect(left, 0f, left + w, boxH, p)
        }

        canvas.translate(padX, padY)
        // Outline under the fill. A centred stroke is twice the growth the renderer applies per side.
        val outlinePx = OverlayGeometry.outlinePx(layer, frame.width)
        if (layer.outline != null && outlinePx > 0f) {
            val stroke = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = face; textSize = fontPx; style = Paint.Style.STROKE; strokeWidth = 2 * outlinePx; strokeJoin = Paint.Join.ROUND
                color = OverlayGeometry.argb(layer.outline.color)
            }
            layoutFor(stroke).draw(canvas)
        }
        fillLayout.draw(canvas)
    }
}
