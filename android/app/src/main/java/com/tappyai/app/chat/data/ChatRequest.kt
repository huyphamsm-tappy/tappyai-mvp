package com.tappyai.app.chat.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

@Serializable
data class ChatRequest(
    val messages: List<ChatMessageDto>,
    /**
     * The device's position, when the user granted it (`src/app/api/chat/route.ts` reads
     * `userLocation {lat, lng}`; non-numbers are dropped server-side). Absent = no bias, exactly
     * as before: the search is centred on the destination the user named. With it, rows carry
     * `distance_km` and "gần đây" means near the phone (BUG-011 D2).
     */
    val userLocation: UserLocationDto? = null,
    /**
     * This chat's id for the server-side consultation state (ANDROID-REQUESTS R14): a UUID v4 made
     * once per chat and sent on every turn — see [com.tappyai.app.chat.ChatSessionId].
     */
    val chatSessionId: String? = null,
    /**
     * The answer mode the person picked ([com.tappyai.app.chat.ChatMode.wire]); always sent (null default, so encodeDefaults=false
     * still writes a set value). Absent = the server's `chat`.
     */
    val mode: String? = null,
    /** The tone/length chosen in "Tappy biết" (`route.ts` reads an object `{tone, length}`). Null = nothing chosen = no field. */
    val responseStyle: ResponseStyleDto? = null,
)

@Serializable
data class UserLocationDto(val lat: Double, val lng: Double)

/**
 * [content] is [JsonElement] rather than `String` because `/api/chat` accepts two shapes on the
 * wire (`src/app/api/chat/route.ts`'s own `Array.isArray(rawContent)` branch): a plain string for
 * text-only turns, or a content-parts array (`[{type:"text",...}, {type:"image",...}]`) for a
 * turn with a vision attachment — confirmed live against the real endpoint (a solid-red test JPEG
 * sent as `{"type":"image","image":"data:image/jpeg;base64,..."}` came back correctly identified
 * as "Red"). [textContent]/[textAndImageContent] are the only two ways to build one.
 */
@Serializable
data class ChatMessageDto(
    val role: String,
    val content: JsonElement,
    /**
     * 02/11: a PDF, as the web sends it (useChat's attachments; the server's clientInput.validateAttachment reads the PDF's text). Null =
     * no field on the wire (encodeDefaults=false). A photo keeps the vision part in [content].
     */
    @Suppress("PropertyName") val experimental_attachments: List<AttachmentDto>? = null,
)

/** One attachment: a data URL whose type matches [contentType], and the file's name. */
@Serializable
data class AttachmentDto(val url: String, val contentType: String, val name: String)

const val PDF_MIME = "application/pdf"

fun pdfAttachment(dataUrl: String, name: String): AttachmentDto = AttachmentDto(dataUrl, PDF_MIME, name.ifBlank { "tai-lieu.pdf" })

fun textContent(text: String): JsonElement = JsonPrimitive(text)

fun textAndImageContent(text: String, imageDataUrl: String): JsonElement = buildJsonArray {
    add(buildJsonObject { put("type", "text"); put("text", text) })
    add(buildJsonObject { put("type", "image"); put("image", imageDataUrl) })
}

/**
 * Error envelope returned in the body for all non-2xx responses from `/api/chat`.
 * The [error] field is either a machine-readable code ("free_limit_reached") or a user-facing
 * sentence (the per-minute IP rate-limit message). [message], when present, is always human text.
 */
@Serializable
internal data class ChatErrorDto(
    val error: String? = null,
    val message: String? = null,
)
