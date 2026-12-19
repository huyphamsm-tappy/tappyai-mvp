package com.tappyai.app.chat

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

/**
 * Gets a picked photo ready for the chat request (iOS `AttachmentPreparer`, 29/11): a phone photo is 4000+ px and several megabytes, the model
 * needs far less, and the files of one message share 3 MB — so a picture is drawn no bigger than [MAX_PHOTO_SIDE] on its longer side, its
 * orientation applied, and compressed to a JPEG whose data URL fits the server's bound. Reading and compressing are real file I/O: call from IO.
 */
internal object AttachmentPreparer {
    /** A photo is drawn no bigger than this on its longer side before it goes. */
    const val MAX_PHOTO_SIDE = 1600
    private val JPEG_QUALITIES = intArrayOf(80, 60, 40)
    /** Longer sides tried in turn (iOS: 1600, then 1200, then 900). */
    val PHOTO_SIDES = intArrayOf(MAX_PHOTO_SIDE, 1200, 900)
    /** The longest data URL a picture may have so a whole request stays under the platform's 4.5 MB body (iOS `maxDataURLChars`). */
    const val MAX_SEND_DATA_URL_CHARS = 4_000_000

    /** Whether a JPEG of [byteCount] bytes makes a data URL short enough to send. Pure. */
    fun fitsRequestBody(byteCount: Int): Boolean = dataUrlLength(byteCount, "image/jpeg") <= MAX_SEND_DATA_URL_CHARS

    /** The length of `data:<mime>;base64,<bytes>` for [byteCount] bytes. Pure. */
    fun dataUrlLength(byteCount: Int, mime: String): Int = "data:$mime;base64,".length + 4 * ((byteCount + 2) / 3)

    /** The size a picture is drawn at so its longer side is at most [maxSide] (never enlarged). Pure. */
    fun fittedSize(width: Int, height: Int, maxSide: Int): Pair<Int, Int> {
        val longest = maxOf(width, height)
        if (longest <= maxSide || longest <= 0) return width to height
        val scale = maxSide.toDouble() / longest
        return maxOf(1, Math.round(width * scale).toInt()) to maxOf(1, Math.round(height * scale).toInt())
    }

    /** The file's bytes, at most [cap] + 1 of them (so a caller sees "over the limit" without reading a huge file whole). Null when it cannot be read. */
    fun readBytes(resolver: ContentResolver, uri: Uri, cap: Long): ByteArray? = runCatching {
        resolver.openInputStream(uri)?.use { input ->
            val out = ByteArrayOutputStream()
            val buf = ByteArray(8192)
            var total = 0L
            while (total <= cap) {
                val n = input.read(buf, 0, minOf(buf.size.toLong(), cap + 1 - total).toInt())
                if (n < 0) break
                out.write(buf, 0, n)
                total += n
            }
            out.toByteArray()
        }
    }.getOrNull()

    /**
     * A photo as a JPEG the server takes: orientation applied, shrunk to [MAX_PHOTO_SIDE], compressed until its data URL fits. Null when the
     * bytes are not a picture, or none of the qualities fits. (PNG and WEBP become JPEG on a white ground; a GIF becomes its first frame.)
     */
    fun jpegForSending(raw: ByteArray): ByteArray? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(raw, 0, raw.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        // Decode at a power-of-two reduction that stays at least as large as the target, then scale exactly.
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_PHOTO_SIDE) sample *= 2
        val decoded = BitmapFactory.decodeByteArray(raw, 0, raw.size, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        val turned = applyOrientation(decoded, raw)
        // iOS 4697761: the request body must fit the platform's 4.5 MB, so the data URL is held to 4.0M chars; when no quality fits at
        // 1600 px the smaller side is tried (1200, then 900) before giving up.
        for (side in PHOTO_SIDES) {
            val (w, h) = fittedSize(turned.width, turned.height, side)
            val scaled = if (w != turned.width || h != turned.height) Bitmap.createScaledBitmap(turned, w, h, true) else turned
            // A JPEG has no transparency: a transparent PNG (a screenshot, a logo) would come out black without a white ground.
            val flat = Bitmap.createBitmap(scaled.width, scaled.height, Bitmap.Config.ARGB_8888).also {
                Canvas(it).apply { drawColor(Color.WHITE); drawBitmap(scaled, 0f, 0f, null) }
            }
            for (quality in JPEG_QUALITIES) {
                val out = ByteArrayOutputStream()
                flat.compress(Bitmap.CompressFormat.JPEG, quality, out)
                val bytes = out.toByteArray()
                if (fitsRequestBody(bytes.size)) return bytes
            }
        }
        return null
    }

    private fun applyOrientation(bitmap: Bitmap, raw: ByteArray): Bitmap {
        val orientation = runCatching {
            ExifInterface(ByteArrayInputStream(raw)).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            else -> return bitmap
        }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }
}
