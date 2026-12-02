package com.tappyai.app.history

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.tappyai.app.R

/**
 * A chat conversation summary — mirrors the web `/api/conversations` row the history list renders
 * (`id, title, category, updated_at, messages`), reduced to what the row shows.
 */
data class Conversation(
    val id: String,
    val title: String,
    val category: String,
    val updatedAtMillis: Long,
    val messageCount: Int,
    /** Web chat workspace (`is_pinned` / `is_archived`). A missing or null value (an older server) reads as false. */
    val isPinned: Boolean = false,
    val isArchived: Boolean = false,
    /** `updated_at` exactly as the server wrote it: the cursor of the next, older page (`?before=`) must not lose its microseconds. */
    val updatedAtRaw: String = "",
)

/** One stored turn, used only when resuming a conversation into Chat (see `ChatHistoryRepository.getConversationMessages`). */
data class StoredChatMessage(
    val role: String,
    val content: String,
    val attachments: List<SavedAttachment> = emptyList(),
    /** 01/12: set by the server on a READ when this reply is a finished report. Never sent back (the server derives it from [content]). */
    val document: StoredDocument? = null,
    /** 02/12 (web `answerMedia`): the pictures and place cards of an assistant reply (see [AnswerMedia]); sent back on every save. */
    val media: List<kotlinx.serialization.json.JsonObject> = emptyList(),
)

/** `document: { kind: 'report', title, sourceCount }` of GET /api/conversations (web `lib/chat/documentMeta.ts`). */
data class StoredDocument(val kind: String, val title: String, val sourceCount: Int)

/** One conversation row together with its stored turns — what the AI Planner derives plans from. */
data class ConversationWithMessages(val conversation: Conversation, val messages: List<StoredChatMessage>)

/** Category → emoji, mirroring the web `CATEGORIES` map (fallback 💬), for the left tile. */
fun emojiForCategory(category: String): String = when (category) {
    "food" -> "🍜"
    "shopping" -> "🛍️"
    "entertainment" -> "🎭"
    "travel" -> "✈️"
    "spa" -> "💆"
    else -> "💬"
}

/**
 * Localized relative time, mirroring the web `formatRelativeTime`. Only ever called from
 * [ConversationRow] (a Composable), so it resolves strings directly via [stringResource] rather
 * than needing a [com.tappyai.core.common.StringProvider]-backed class.
 */
@Composable
fun formatRelativeTime(pastMillis: Long, nowMillis: Long): String {
    val minutes = ((nowMillis - pastMillis).coerceAtLeast(0)) / 60_000L
    return when {
        minutes < 1 -> stringResource(R.string.history_time_just_now)
        minutes < 60 -> stringResource(R.string.history_time_minutes_ago, minutes)
        minutes < 1_440 -> stringResource(R.string.history_time_hours_ago, minutes / 60)
        else -> {
            val days = minutes / 1_440
            if (days == 1L) {
                stringResource(R.string.history_time_day_ago, days)
            } else {
                stringResource(R.string.history_time_days_ago, days)
            }
        }
    }
}
