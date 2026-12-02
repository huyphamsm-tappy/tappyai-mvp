package com.tappyai.app.history.data

import com.tappyai.app.history.AnswerMedia
import com.tappyai.app.history.Conversation
import com.tappyai.app.history.SavedAttachment
import com.tappyai.app.history.SavedAttachments
import com.tappyai.app.history.StoredChatMessage
import com.tappyai.app.history.StoredDocument
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.decodeFromJsonElement
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneOffset

/**
 * Wire DTOs for `GET /api/conversations` — a bare JSON array of rows (snake_case). The endpoint
 * returns the full `messages` jsonb array (not a count), so [messageCount] is derived from its size.
 * `messages` is typed as a raw [JsonElement] so it deserializes regardless of the per-message shape
 * (and a non-array value degrades to count 0 rather than failing the whole list). Domain model
 * [Conversation] is unchanged — the ISO→millis + count mapping lives here.
 */
@Serializable
data class ConversationDto(
    val id: String = "",
    val title: String? = null,
    val category: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
    val messages: JsonElement? = null,
    @SerialName("is_pinned") val isPinned: Boolean? = null,
    @SerialName("is_archived") val isArchived: Boolean? = null,
)

/** `PUT /api/conversations` that only flips the pin / archive flag (web `applyChange`): no title, no messages, so nothing else is rewritten. A null flag is left out of the body. */
@Serializable
data class ConversationFlagsRequestDto(
    val id: String,
    val pinned: Boolean? = null,
    val archived: Boolean? = null,
)

@Serializable
data class OkResponseDto(val ok: Boolean = false)

/**
 * `POST /api/conversations` body. [category] is the chat's [com.tappyai.app.chat.ChatCategory] as a
 * lowercase wire value, matching the web's `?category=` query param values. The backend caps
 * [messages] at 200 rows / 512 KB and defaults a blank [title].
 */
@Serializable
data class CreateConversationRequestDto(
    val title: String,
    val category: String,
    val messages: List<StoredMessageDto>,
)

/** `PUT /api/conversations` body — replaces the row's title+messages wholesale (the backend also
 *  refreshes `updated_at`). The web sends the full array every save rather than a delta; matching
 *  that keeps the two clients' write semantics identical. */
@Serializable
data class UpdateConversationRequestDto(
    val id: String,
    val title: String,
    val messages: List<StoredMessageDto>,
)

/**
 * One stored turn inside a conversation's `messages` jsonb array. Field names/role values match
 * exactly what the web writes and reads (`src/components/ChatInterface.tsx`'s `onSave` maps each
 * AI-SDK message to `{role, content}` before POST/PUT; `src/app/chat/[id]/ChatConversation.tsx`
 * types the read-back the same way) — richer AI-SDK fields (id/createdAt/toolInvocations) are
 * never persisted, so there is nothing else to carry here.
 */
@Serializable
data class StoredMessageDto(
    val role: String = "",
    val content: String = "",
    /** Pictures of a user turn, as references (30/11, web `lib/chat/aiMedia.ts`). Omitted from the body when empty (encodeDefaults=false). */
    val attachments: List<SavedAttachmentDto> = emptyList(),
    /**
     * READ only (web 01/12, `lib/chat/documentMeta.ts`): the server marks a reply that is a finished report. It is computed from [content] on every read,
     * so a save never needs to send it back (the whole report text is what is saved); [toDto] leaves it null, which keeps it out of the body.
     */
    val document: DocumentMetaDto? = null,
    /**
     * The pictures and place cards of an assistant reply (web `answerMedia`): read on GET and SENT BACK on every save (a save replaces the whole row). Kept as raw JSON, the
     * three known kinds re-validated by [AnswerMedia]; null (omitted from the body) when the reply has none.
     */
    val media: JsonElement? = null,
)

@Serializable
data class DocumentMetaDto(val kind: String = "", val title: String = "", val sourceCount: Int = 0)

/** A kept picture's reference. On a save only [path], [contentType], [name], [width], [height] are sent ([url] stays null, so it is not in the body); on a read [url] is the signed link. */
@Serializable
data class SavedAttachmentDto(
    val path: String = "",
    val contentType: String = "",
    val name: String? = null,
    val width: Int? = null,
    val height: Int? = null,
    val url: String? = null,
)

fun SavedAttachmentDto.toDomain(): SavedAttachment =
    SavedAttachment(path = path, contentType = contentType, name = name, width = width, height = height, url = url?.takeIf { it.isNotBlank() })

/** For a save: the references only, never a link (see [SavedAttachments.forSave]). */
fun SavedAttachment.toWriteDto(): SavedAttachmentDto =
    SavedAttachmentDto(path = path, contentType = contentType, name = name, width = width, height = height)

fun StoredMessageDto.toDomain(): StoredChatMessage =
    StoredChatMessage(
        role = role, content = content, attachments = attachments.map { it.toDomain() }.filter { it.path.isNotBlank() },
        document = document?.takeIf { it.kind.isNotBlank() }?.let { StoredDocument(it.kind, it.title, it.sourceCount.coerceAtLeast(0)) },
        media = if (role == "assistant") AnswerMedia.readStored(media) else emptyList(),
    )

fun StoredChatMessage.toDto(): StoredMessageDto =
    StoredMessageDto(
        role = role, content = content, attachments = SavedAttachments.forSave(attachments).map { it.toWriteDto() },
        media = media.takeIf { it.isNotEmpty() }?.let { JsonArray(it) },
    )

/** `POST /api/chat-media` answer: `{ media: { path, type, contentType, width, height } }`. */
@Serializable
data class ChatMediaResponseDto(val media: ChatMediaDto? = null)

@Serializable
data class ChatMediaDto(
    val path: String = "",
    val type: String = "image",
    val contentType: String = "",
    val width: Int? = null,
    val height: Int? = null,
)

/** Decodes [ConversationDto.messages] into typed rows; a malformed/absent payload degrades to an
 *  empty list rather than failing the whole conversation load. */
fun ConversationDto.decodeMessages(json: Json): List<StoredMessageDto> {
    val array = messages as? JsonArray ?: return emptyList()
    return try {
        array.map { json.decodeFromJsonElement<StoredMessageDto>(it) }
    } catch (_: Exception) {
        emptyList()
    }
}

fun ConversationDto.toDomain(): Conversation = Conversation(
    id = id,
    title = title?.takeIf { it.isNotBlank() } ?: "Untitled",
    category = category ?: "general",
    updatedAtMillis = parseTimestampMillis(updatedAt) ?: 0L,
    messageCount = (messages as? JsonArray)?.size ?: 0,
    isPinned = isPinned == true,
    isArchived = isArchived == true,
    updatedAtRaw = updatedAt.orEmpty(),
)

/** Parses a Postgres/ISO-8601 timestamp to epoch millis; null/unparseable → null. */
private fun parseTimestampMillis(iso: String?): Long? {
    if (iso.isNullOrBlank()) return null
    val normalized = iso.trim().replace(' ', 'T')
    return try {
        OffsetDateTime.parse(normalized).toInstant().toEpochMilli()
    } catch (_: Exception) {
        try {
            LocalDateTime.parse(normalized).toInstant(ZoneOffset.UTC).toEpochMilli()
        } catch (_: Exception) {
            null
        }
    }
}
