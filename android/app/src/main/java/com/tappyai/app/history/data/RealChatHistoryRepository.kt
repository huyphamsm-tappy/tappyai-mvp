package com.tappyai.app.history.data

import com.tappyai.app.history.Conversation
import com.tappyai.app.history.ConversationWithMessages
import com.tappyai.app.history.StoredChatMessage
import com.tappyai.core.network.NetworkResult
import com.tappyai.core.network.safeApiCall
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Backend-backed [ChatHistoryRepository]. Every call goes through core:network's [safeApiCall],
 * which maps HttpException/IOException/timeout/serialization into [NetworkResult.Error] and rethrows
 * CancellationException so coroutine cancellation keeps working. DTO→domain mapping happens here.
 */
@Singleton
class RealChatHistoryRepository @Inject constructor(
    private val api: ChatHistoryApi,
    private val json: Json,
) : ChatHistoryRepository {

    override suspend fun getConversations(before: String?): NetworkResult<List<Conversation>> =
        safeApiCall { api.getConversations(before).map { it.toDomain() } }

    override suspend fun setConversationFlags(id: String, pinned: Boolean?, archived: Boolean?): NetworkResult<Unit> =
        safeApiCall {
            api.setConversationFlags(ConversationFlagsRequestDto(id = id, pinned = pinned, archived = archived))
            Unit
        }

    override suspend fun deleteConversation(id: String): NetworkResult<Unit> =
        safeApiCall {
            api.deleteConversation(id)
            Unit
        }

    override suspend fun getConversationMessages(id: String): NetworkResult<List<StoredChatMessage>> =
        safeApiCall {
            // The list is paged (40 per page): a conversation opened from "load more" is not on the first page, so older pages are asked for until it turns up.
            var before: String? = null
            var match: ConversationDto? = null
            var pages = 0
            while (match == null && pages < MAX_PAGES_TO_FIND) {
                val page = api.getConversations(before)
                match = page.firstOrNull { it.id == id }
                before = com.tappyai.app.history.HistoryFilter.nextCursorRaw(page.size, page.lastOrNull()?.updatedAt)
                if (before == null) break
                pages++
            }
            match?.decodeMessages(json)?.map { it.toDomain() }
                ?: emptyList()
        }

    override suspend fun getConversationsWithMessages(): NetworkResult<List<ConversationWithMessages>> =
        safeApiCall {
            api.getConversations().map { dto ->
                ConversationWithMessages(
                    conversation = dto.toDomain(),
                    messages = dto.decodeMessages(json).map { it.toDomain() },
                )
            }
        }

    override suspend fun createConversation(
        title: String,
        category: String,
        messages: List<StoredChatMessage>,
    ): NetworkResult<String> = safeApiCall {
        api.createConversation(
            CreateConversationRequestDto(
                title = title,
                category = category,
                messages = messages.toDtos(),
            ),
        ).id
    }

    override suspend fun updateConversation(
        id: String,
        title: String,
        messages: List<StoredChatMessage>,
    ): NetworkResult<Unit> = safeApiCall {
        api.updateConversation(
            UpdateConversationRequestDto(id = id, title = title, messages = messages.toDtos()),
        )
        Unit
    }

    private fun List<StoredChatMessage>.toDtos(): List<StoredMessageDto> =
        map { it.toDto() }

    private companion object {
        const val MAX_PAGES_TO_FIND = 12
    }
}
