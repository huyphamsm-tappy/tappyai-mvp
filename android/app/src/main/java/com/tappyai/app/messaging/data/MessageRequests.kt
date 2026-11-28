package com.tappyai.app.messaging.data

import com.tappyai.core.network.NetworkError
import com.tappyai.core.network.NetworkResult
import com.tappyai.core.network.safeApiCall
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import retrofit2.HttpException

/**
 * "Tin nhan cho" (message requests) - `docs/api/MESSAGE-REQUESTS-CONTRACT.md`, migration 20261210. Two people who do not follow each other may still write: the thread is a
 * waiting REQUEST on the recipient's side. The sender may send 3 text messages (no pictures) until the recipient replies; a reply makes it an ordinary conversation, "ignore"
 * (`POST .../decline`) stops the sender WITHOUT telling them. Every rule lives in the database, so nothing here counts or decides - it only reads what the server answered.
 * There is NO push for a request; the only signal is a dot on the tab.
 */
enum class RequestDirection { Incoming, Outgoing }

/** One element of `GET /api/messaging/requests`: a thread summary plus what only a request has. */
data class MessageRequest(
    val thread: ChatThreadSummary,
    val direction: RequestDirection,
    /** How many of the 3 messages the sender may still send (0-3); meaningful for [RequestDirection.Outgoing]. */
    val remaining: Int,
    val startedAt: String,
)

fun MessageRequestDto.toDomain(): MessageRequest = MessageRequest(
    thread = ChatThreadSummary(
        id = id,
        kind = ThreadKind.Direct,
        title = title,
        lastMessageAt = lastMessageAt,
        lastMessage = lastMessage?.let { LastMessage(body = it.body, senderId = it.senderId, createdAt = it.createdAt) },
        unreadCount = unreadCount,
        participants = participants.map { ChatParticipant(userId = it.userId, fullName = it.fullName, avatarUrl = it.avatarUrl) },
    ),
    direction = if (direction == "outgoing") RequestDirection.Outgoing else RequestDirection.Incoming,
    remaining = remaining.coerceIn(0, MESSAGE_REQUEST_LIMIT),
    startedAt = startedAt,
)

/** The 3-message ceiling of a waiting request - shown nowhere as a number (the web text carries it); kept only to clamp what the server answers. */
const val MESSAGE_REQUEST_LIMIT = 3

/** The named reasons the server puts in `error` of a 403 / 429 for requests (`messages/route.ts`, `threads/route.ts`). */
object RequestReason {
    const val LIMIT = "request_limit"
    const val TEXT_ONLY = "request_text_only"
    const val DAILY_LIMIT = "request_daily_limit"
}

private val reasonJson = Json { ignoreUnknownKeys = true; isLenient = true }

/** The `error` field of an error body, or null when the body is empty / not JSON / has none. Pure. */
fun refusalReason(body: String?): String? {
    if (body.isNullOrBlank()) return null
    return try {
        (reasonJson.parseToJsonElement(body) as? JsonObject)?.get("error")?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
    } catch (_: Exception) {
        null
    }
}

/** The named reason a failed call carried (kept in [NetworkError.Http.message] by [reasonedApiCall]), or null. */
fun NetworkError.requestReason(): String? = (this as? NetworkError.Http)?.message?.takeIf {
    it == RequestReason.LIMIT || it == RequestReason.TEXT_ONLY || it == RequestReason.DAILY_LIMIT
}

/**
 * [safeApiCall], except that an HTTP error of 403 / 429 keeps the server's NAMED reason (`error` in the body) in `Http.message` - the plain mapper keeps only the status line, and
 * the request rules answer with the same 403 for two different reasons. Every other failure is mapped exactly as [safeApiCall] does.
 */
suspend fun <T> reasonedApiCall(call: suspend () -> T): NetworkResult<T> =
    try {
        NetworkResult.Success(call())
    } catch (e: HttpException) {
        val reason = if (e.code() == 403 || e.code() == 429) refusalReason(runCatching { e.response()?.errorBody()?.string() }.getOrNull()) else null
        NetworkResult.Error(NetworkError.Http(code = e.code(), message = reason ?: e.message()))
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        safeApiCall<T> { throw e }
    }

/** What the writing area of a conversation does while it is (or may be) a message request. */
enum class RequestComposer {
    /** An ordinary conversation, or a request addressed to ME (a reply accepts it): everything is allowed. */
    Open,
    /** I am the sender of a waiting request: text only - no picture can be attached. */
    TextOnly,
    /** I am the sender and the 3 messages are used (or it was ignored): the area is replaced by "wait for them to reply". */
    Waiting,
}

/** Pure. [request] is this thread's entry in the request list, or null when it is an ordinary conversation. */
fun requestComposer(request: MessageRequest?): RequestComposer = when {
    request == null || request.direction == RequestDirection.Incoming -> RequestComposer.Open
    request.remaining <= 0 -> RequestComposer.Waiting
    else -> RequestComposer.TextOnly
}

/** The requests addressed to me - the only ones the "Tin nhan cho" tab lists (the ones I sent already sit in the main list). Newest first. Pure. */
fun incomingRequests(all: List<MessageRequest>): List<ChatThreadSummary> =
    all.filter { it.direction == RequestDirection.Incoming }.sortedByDescending { it.thread.lastMessageAt }.map { it.thread }

/** The dot on the tab: there is at least one request waiting for me. Pure. */
fun hasRequestDot(all: List<MessageRequest>): Boolean = all.any { it.direction == RequestDirection.Incoming }

/** The tab strip appears only when there is something to show (the web: `requests.length > 0 || showRequests`). Pure. */
fun showRequestTabs(incomingCount: Int, requestsOpen: Boolean): Boolean = incomingCount > 0 || requestsOpen

/** After one more message of mine in a waiting request: one fewer is left. Pure. */
fun MessageRequest.afterSend(): MessageRequest =
    if (direction == RequestDirection.Outgoing) copy(remaining = (remaining - 1).coerceAtLeast(0)) else this
