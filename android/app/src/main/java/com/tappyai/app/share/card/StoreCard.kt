package com.tappyai.app.share.card

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import kotlin.math.max

/** The two public store pages of TappyAI (owner 02/12; the same pages iOS `TappyStoreLinks` points at). */
object StoreLinks {
    const val APP_STORE = "https://apps.apple.com/vn/app/tappyai/id6816654420"
    const val GOOGLE_PLAY = "https://play.google.com/store/apps/details?id=com.tappyai.app"
}

/**
 * The "Get the app" panel of the QR card (iOS `StoreApps`): a title, then for each store its platform logo chip, its name and ITS OWN QR code (a
 * person who scans the one under their phone's logo lands on that store's TappyAI page), then "Or visit the website".
 */
data class StoreApps(
    val title: String,
    val googlePlayLabel: String,
    val appStoreLabel: String,
    val googlePlayUrl: String,
    val appStoreUrl: String,
    val orWebsite: String,
)

internal object StoreCardLogic {
    /** The module size in pixels so that a code with [modules] modules and a [quiet] zone fits a [box] square; at least 1. */
    fun modulePx(box: Int, modules: Int, quiet: Int = 4): Int = max(1, box / (modules + quiet * 2))
}

private const val CHIP = 46f
private const val CHIP_GAP = 14f
private const val ANDROID_GREEN = "#3DDC84"
private const val ANDROID_INK = "#0B3D22"
private const val APPLE_BLACK = "#111111"

/** The Android robot head on a green rounded chip, or the Apple mark on a black one (iOS `PlatformLogo`, Web `drawPlatformLogo`). */
internal fun Canvas.drawPlatformChip(apple: Boolean, x: Float, y: Float, s: Float = CHIP) {
    val bg = Color.parseColor(if (apple) APPLE_BLACK else ANDROID_GREEN)
    drawPath(roundRectPath(x, y, s, s, s * 0.24f), fillPaint(bg))
    fun px(f: Float) = x + f * s
    fun py(f: Float) = y + f * s
    if (!apple) {
        val ink = Color.parseColor(ANDROID_INK)
        // dome: half-disc of radius 0.28 centred at (0.5, 0.64), flat side down
        drawPath(Path().apply { arcTo(RectF(px(0.22f), py(0.36f), px(0.78f), py(0.92f)), 180f, 180f); close() }, fillPaint(ink))
        val ant = strokePaint(ink, max(2f, s * 0.05f)).apply { strokeCap = Paint.Cap.ROUND }
        drawLine(px(0.34f), py(0.4f), px(0.27f), py(0.27f), ant)
        drawLine(px(0.66f), py(0.4f), px(0.73f), py(0.27f), ant)
        for (ex in listOf(0.38f, 0.62f)) drawCircle(px(ex), py(0.54f), 0.04f * s, fillPaint(Color.parseColor(ANDROID_GREEN)))
    } else {
        val white = fillPaint(Color.WHITE)
        drawPath(Path().apply {
            moveTo(px(0.5f), py(0.33f))
            cubicTo(px(0.40f), py(0.27f), px(0.22f), py(0.30f), px(0.22f), py(0.52f))
            cubicTo(px(0.22f), py(0.70f), px(0.34f), py(0.84f), px(0.42f), py(0.84f))
            cubicTo(px(0.46f), py(0.84f), px(0.48f), py(0.82f), px(0.5f), py(0.82f))
            cubicTo(px(0.52f), py(0.82f), px(0.54f), py(0.84f), px(0.58f), py(0.84f))
            cubicTo(px(0.66f), py(0.84f), px(0.78f), py(0.70f), px(0.78f), py(0.52f))
            cubicTo(px(0.78f), py(0.30f), px(0.60f), py(0.27f), px(0.5f), py(0.33f))
            close()
        }, white)
        // the leaf and the bite
        drawPath(Path().apply {
            moveTo(px(0.52f), py(0.30f))
            cubicTo(px(0.52f), py(0.20f), px(0.58f), py(0.14f), px(0.66f), py(0.13f))
            cubicTo(px(0.66f), py(0.22f), px(0.60f), py(0.28f), px(0.52f), py(0.30f))
            close()
        }, white)
        drawCircle(px(0.82f), py(0.46f), 0.09f * s, fillPaint(bg))
    }
}

/** One store: its own QR code (to that store's TappyAI page) in a white bordered box, with the platform chip and the name under it. Returns nothing; [cx] is the cell centre. */
internal fun Canvas.drawStoreCell(apple: Boolean, label: String, url: String, cx: Float, top: Float, box: Float) {
    val boxX = cx - box / 2f
    val frame = roundRectPath(boxX, top, box, box, 16f)
    drawPath(frame, fillPaint(Color.WHITE))
    drawPath(frame, strokePaint(Light.panelBorder, 2f))
    val m = qrMatrix(url)
    val n = m.size
    val quiet = 3
    val modulePx = max(1f, ((box - 8f) / (n + quiet * 2)).toInt().toFloat())
    val side = modulePx * n
    val qx = boxX + (box - side) / 2f
    val qy = top + (box - side) / 2f
    val black = Paint().apply { color = Color.BLACK }
    for (r in 0 until n) for (c in 0 until n) if (m[r][c]) drawRect(qx + c * modulePx, qy + r * modulePx, qx + (c + 1) * modulePx, qy + (r + 1) * modulePx, black)
    val lp = font(700, 26f, Light.ink)
    val labelW = minOf(lp.measureText(label), box - CHIP - CHIP_GAP)
    val rowW = CHIP + CHIP_GAP + labelW
    val rowX = cx - rowW / 2f
    val rowY = top + box + 14f
    drawPlatformChip(apple, rowX, rowY)
    text(label, rowX + CHIP + CHIP_GAP, rowY + CHIP / 2f, lp, baseline = Baseline.MIDDLE, maxWidth = labelW)
}

/** The panel's left column: the title, then Google Play and the App Store side by side, each with its own QR code. */
internal fun Canvas.drawStoresColumn(apps: StoreApps, x: Float, top: Float, w: Float) {
    val title = font(800, 32f, Light.ink)
    text(apps.title, x + w / 2f, top + 54f, title, Align.CENTER, Baseline.MIDDLE, w - 24f)
    val box = 200f
    val gap = 28f
    val cellsW = box * 2 + gap
    val startCx = x + (w - cellsW) / 2f + box / 2f
    val cellTop = top + 54f + 28f
    drawStoreCell(apple = false, label = apps.googlePlayLabel, url = apps.googlePlayUrl, cx = startCx, top = cellTop, box = box)
    drawStoreCell(apple = true, label = apps.appStoreLabel, url = apps.appStoreUrl, cx = startCx + box + gap, top = cellTop, box = box)
}
