package com.tappyai.app.reviews.video

import com.tappyai.app.config.VideoLimits

/**
 * The DECISIONS of on-device clip compression, pure (no Media3, no Android): whether a picked clip is worth re-encoding,
 * which of the two files is uploaded, what size the copy is scaled to, and whether the clip fits the server's ceilings.
 * Same rule as iOS (`ClipTranscoder`): a clip at or under 50 MB is sent untouched; a heavier one is exported at 720p;
 * a failed export, or a copy that is not smaller, falls back to the original — compression never blocks the author.
 */
object ClipCompression {
    /** A clip at or under this size is uploaded as it is (owner 26/11: 50 MB, same as iOS). */
    const val SKIP_BELOW_BYTES: Long = 50L * 1024 * 1024

    /** The short side of the exported copy (720p: 1280x720 landscape, 720x1280 portrait). */
    const val TARGET_SHORT_SIDE = 720

    fun shouldCompress(sizeBytes: Long): Boolean = sizeBytes > SKIP_BELOW_BYTES

    /** Which file goes up. */
    enum class Pick { Original, Compressed }

    /** The compressed copy is used only when it exists, has bytes and is strictly smaller than the original. */
    fun pickUpload(originalBytes: Long, compressedBytes: Long?): Pick =
        if (compressedBytes != null && compressedBytes > 0 && compressedBytes < originalBytes) Pick.Compressed else Pick.Original

    /**
     * The upright (rotation already applied) size to scale to, or null when the clip is already at or under 720p on its short
     * side (no upscaling: only the re-encode shrinks it). Sides are rounded to even numbers (H.264 needs them).
     * [rotationDegrees] is the container's rotation (90/270 swap width and height).
     */
    fun targetSize(width: Int, height: Int, rotationDegrees: Int): Pair<Int, Int>? {
        if (width <= 0 || height <= 0) return null
        val swap = rotationDegrees % 180 != 0
        val w = if (swap) height else width
        val h = if (swap) width else height
        val short = minOf(w, h)
        if (short <= TARGET_SHORT_SIDE) return null
        val scale = TARGET_SHORT_SIDE.toDouble() / short
        fun even(v: Double): Int = (Math.round(v).toInt() and 1.inv()).coerceAtLeast(2)
        return even(w * scale) to even(h * scale)
    }

    /** What the composer says about a clip that is going to be uploaded (after any compression). */
    enum class Verdict { Ok, TooLarge, TooLong }

    /** Duration is checked first: a too-long clip is refused before any time is spent compressing it. */
    fun durationVerdict(durationSec: Double, limits: VideoLimits): Verdict =
        if (durationSec > limits.maxDurationSec) Verdict.TooLong else Verdict.Ok

    /** Size is checked on the file that WOULD be uploaded: a 200 MB original that compresses to 90 MB is allowed. */
    fun sizeVerdict(uploadBytes: Long, limits: VideoLimits): Verdict =
        if (uploadBytes > limits.maxSizeMb * 1024L * 1024L) Verdict.TooLarge else Verdict.Ok
}
