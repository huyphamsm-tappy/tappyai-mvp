package com.tappyai.app.history

import com.tappyai.app.chat.AttachKind
import com.tappyai.app.chat.ChatAttachment

// Pictures the person sent, KEPT with the saved conversation (web 30/11/2026: `lib/chat/aiMedia.ts`, `savedAttachments.ts`, POST /api/chat-media, /api/conversations).
//
// A saved user turn carries a REFERENCE per picture ({ path, contentType, name?, width?, height? }), never a data URL and never a link. Reading the history gives each
// reference a fresh signed `url` (valid 6 hours, made again on every read): the app SHOWS `url` and SAVES only `path`. A reference whose picture is gone has no `url`
// (the bubble shows "picture no longer available"), but its path is still sent back on the next save so the server does not drop it. Everything here is pure.

/** One kept picture. [url] exists only on a read, and is only for drawing it; it is never sent back. */
data class SavedAttachment(
    val path: String,
    val contentType: String,
    val name: String? = null,
    val width: Int? = null,
    val height: Int? = null,
    val url: String? = null,
)

/** Why one upload to POST /api/chat-media did not give a reference, and whether trying again on a later save can help. */
enum class MediaUploadFailure(val retryable: Boolean) {
    /** The server saw no `file` part (error `file_not_found`). Retrying the same bytes cannot help. */
    FileNotFound(false),
    /** Over 5 MB (error `image_too_large`). */
    ImageTooLarge(false),
    /** Not a JPEG, PNG or WebP picture, or one the server could not decode (error `bad_image_type`). */
    BadImageType(false),
    /** More than 20 pictures a minute (error `rate_limit`, HTTP 429): the next save is later. */
    RateLimit(true),
    /** The server could not store it (error `upload_failed`, HTTP 5xx). */
    UploadFailed(true),
    /** No network, a timeout, or a session that is not signed in: the text is saved as before, the picture waits for the next save. */
    Network(true),
}

/** The result of one upload: the reference, or why not. */
sealed interface MediaUploadOutcome {
    data class Uploaded(val ref: SavedAttachment) : MediaUploadOutcome
    data class Failed(val failure: MediaUploadFailure) : MediaUploadOutcome
}

object SavedAttachments {
    /** The most pictures one saved message keeps (the server drops the rest). */
    const val MAX_PER_MESSAGE = 4
    const val JPEG = "image/jpeg"
    const val PNG = "image/png"
    const val WEBP = "image/webp"
    /** The only types the server keeps (a GIF is refused). */
    val keptTypes: Set<String> = setOf(JPEG, PNG, WEBP)
    /** A link is made for 6 hours; the app never holds one that long (it asks again on every read). */
    const val URL_TTL_MILLIS = 6L * 60 * 60 * 1000

    /** The wire keys of the server's error answer (`{ error: ... }`), by failure. */
    private val errorKeys = mapOf(
        "file_not_found" to MediaUploadFailure.FileNotFound,
        "image_too_large" to MediaUploadFailure.ImageTooLarge,
        "bad_image_type" to MediaUploadFailure.BadImageType,
        "rate_limit" to MediaUploadFailure.RateLimit,
        "upload_failed" to MediaUploadFailure.UploadFailed,
    )

    /**
     * The failure of a non-2xx answer: the `error` key of the body when it is one the server documents, otherwise by the status
     * (429 rate limit, 5xx could not store, 401/403/408 and the rest: try again on a later save, 413 too large, other 4xx the server refused the file).
     */
    fun failureOf(httpCode: Int, errorKey: String?): MediaUploadFailure {
        errorKeys[errorKey]?.let { return it }
        return when {
            httpCode == 429 -> MediaUploadFailure.RateLimit
            httpCode == 413 -> MediaUploadFailure.ImageTooLarge
            httpCode >= 500 -> MediaUploadFailure.UploadFailed
            httpCode == 400 -> MediaUploadFailure.BadImageType
            else -> MediaUploadFailure.Network
        }
    }

    /** The `error` string of an error body `{"error":"..."}`, or null. */
    fun errorKeyOf(body: String?): String? {
        if (body.isNullOrBlank()) return null
        return Regex("\"error\"\\s*:\\s*\"([a-z_]+)\"").find(body)?.groupValues?.get(1)
    }

    /** The real type of a picture, by its leading bytes (the server does the same): JPEG, PNG or WebP; null for anything else (a GIF too). */
    fun sniffType(bytes: ByteArray): String? = when {
        bytes.size >= 3 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() && bytes[2] == 0xFF.toByte() -> JPEG
        bytes.size >= 8 && bytes[0] == 0x89.toByte() && bytes[1] == 'P'.code.toByte() && bytes[2] == 'N'.code.toByte() && bytes[3] == 'G'.code.toByte() -> PNG
        bytes.size >= 12 && String(bytes, 0, 4, Charsets.ISO_8859_1) == "RIFF" && String(bytes, 8, 4, Charsets.ISO_8859_1) == "WEBP" -> WEBP
        else -> null
    }

    /** Is this file one the person's picture list should upload: a picture with bytes the server will take, not yet uploaded, not refused for good. */
    fun needsUpload(attachment: ChatAttachment, uploaded: Map<String, SavedAttachment>, refusedForGood: Set<String>): Boolean =
        attachment.kind == AttachKind.Image &&
            attachment.id !in uploaded &&
            attachment.id !in refusedForGood &&
            sniffType(attachment.bytes) != null

    /** What a failed upload changes: a failure that cannot be cured by trying again is remembered (never retried), the others are tried on the next save. */
    fun refusedForGood(failure: MediaUploadFailure): Boolean = !failure.retryable

    /**
     * What a saved user turn carries: the references only (never a url), only picture types the server keeps, each path once, no more than
     * [MAX_PER_MESSAGE]. An empty list means the message is saved without an `attachments` field.
     */
    fun forSave(refs: List<SavedAttachment>): List<SavedAttachment> =
        refs.asSequence()
            .filter { it.path.isNotBlank() && it.contentType in keptTypes }
            .distinctBy { it.path }
            .take(MAX_PER_MESSAGE)
            .map { SavedAttachment(path = it.path, contentType = it.contentType, name = it.name?.takeIf(String::isNotBlank), width = it.width, height = it.height) }
            .toList()

    /**
     * The references of one user turn at save time: those the turn already carries from the history (so a re-save never loses an old picture),
     * then those this session uploaded for its live pictures ([uploaded], by attachment id). A live picture still without a path is simply absent
     * (saved as text, tried again on the next save).
     */
    fun refsForTurn(restored: List<SavedAttachment>, live: List<ChatAttachment>, uploaded: Map<String, SavedAttachment>): List<SavedAttachment> =
        forSave(restored + live.filter { it.kind == AttachKind.Image }.mapNotNull { uploaded[it.id] })

    /** The width / height ratio to reserve for a kept picture, or null when the server did not record a size. */
    fun aspectOf(ref: SavedAttachment): Float? {
        val w = ref.width ?: return null
        val h = ref.height ?: return null
        return if (w > 0 && h > 0) w.toFloat() / h else null
    }
}
