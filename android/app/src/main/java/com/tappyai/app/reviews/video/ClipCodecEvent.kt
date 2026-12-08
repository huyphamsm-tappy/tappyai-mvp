package com.tappyai.app.reviews.video

/**
 * The usage measurement for clip codecs (08/12): which picture codec the clips people bring really have, and what became of them on this phone. It answers one question with
 * real numbers before anything is built for it: how often does a clip arrive in a codec the server's transcoder cannot decode (AV1, VP9), and how often can the phone convert it?
 *
 * Privacy: ONLY a closed vocabulary is sent - a codec label, an outcome and a size bucket. No file name, no exact size, no clip content. Same keys as the web event
 * (`feature_use` / `clip_codec`), so one query reads both.
 */
object ClipCodecEvent {
    const val EVENT = "feature_use"
    const val FEATURE = "clip_codec"

    enum class Outcome(val wire: String) {
        /** No conversion needed (H.264, HEVC, unknown): uploaded as it is. */
        AsIs("as_is"),

        /** An AV1 / VP9 clip this phone converted to H.264. */
        Converted("converted"),

        /** An AV1 / VP9 clip this phone could not convert: the person was told so. */
        Unsupported("unsupported"),
    }

    /** A fixed label for the picture MIME (MediaFormat), never the raw value. */
    fun codecLabel(videoMime: String?): String = when (videoMime?.lowercase()) {
        null -> "unknown"
        "video/avc" -> "h264"
        "video/hevc" -> "hevc"
        "video/av01" -> "av1"
        "video/x-vnd.on2.vp9" -> "vp9"
        else -> "other"
    }

    private const val MB = 1024L * 1024L

    fun sizeBucket(bytes: Long): String = when {
        bytes < 10 * MB -> "lt10mb"
        bytes < 50 * MB -> "10to50mb"
        bytes <= 150 * MB -> "50to150mb"
        else -> "gt150mb"
    }

    /** The properties of the event: a closed vocabulary only. */
    fun properties(videoMime: String?, outcome: Outcome, sizeBytes: Long): Map<String, String> = mapOf(
        "feature" to FEATURE,
        "codec" to codecLabel(videoMime),
        "outcome" to outcome.wire,
        "size" to sizeBucket(sizeBytes),
        "platform" to "android",
    )
}
