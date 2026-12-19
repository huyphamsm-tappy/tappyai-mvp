package com.tappyai.app.chat.data

import com.tappyai.app.chat.ChatSessionId
import com.tappyai.app.consent.isAiConsentRequired
import android.content.Context
import android.util.Base64
import com.tappyai.app.R
import com.tappyai.app.chat.ChatMessage
import com.tappyai.app.chat.ChatMode
import com.tappyai.core.common.StringProvider
import com.tappyai.core.designsystem.component.TappyChatRole
import com.tappyai.core.logging.LoggerProvider
import com.tappyai.core.security.JwtDecoder
import com.tappyai.core.security.TokenProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton

@Singleton
class RealChatRepository @Inject constructor(
    private val okHttpClient: OkHttpClient,
    @Named("baseUrl") private val baseUrl: String,
    private val json: Json,
    private val logger: LoggerProvider,
    private val stringProvider: StringProvider,
    @ApplicationContext private val context: Context,
    private val tokenProvider: TokenProvider,
    private val guestAge: GuestAgeStore,
    private val location: ChatLocationSource,
    private val responseStyle: ResponseStyleStore,
) : ChatRepository {

    /** A visitor with no account: no session at all, or a Supabase anonymous session. */
    private fun isGuest(): Boolean {
        val token = tokenProvider.getAccessToken()
        if (token.isNullOrBlank()) return true
        return JwtDecoder.decode(token)?.isAnonymous == true
    }

    override fun streamReply(messages: List<ChatMessage>, chatSessionId: String?, mode: ChatMode): Flow<ChatStreamEvent> = callbackFlow {
        // Error bubbles (isError) are a UI artifact, not real model output. They live in the
        // ViewModel's message list with role=Assistant, so without this filter a prior failed
        // turn's error text (e.g. a connection-error message) would be replayed to the backend as a genuine
        // assistant turn — corrupting the model's context AND the server-side memory the
        // /api/chat onFinish step extracts from the conversation. Strip them at the wire.
        //
        // Reading+base64-encoding an attached photo is real file I/O, so this whole build step
        // runs off the main thread — matches the shape confirmed live against /api/chat: a
        // text-only turn sends `content` as a plain string, a turn with an image sends it as
        // `[{type:"text",...},{type:"image",...}]` (see ChatRequest.kt's doc).
        val dtoMessages = withContext(Dispatchers.IO) {
            compactHistory(messages.filterNot { it.isError }).map { msg -> msg.toDto() }
        }
        // The device's last known position rides along when the user granted it (see
        // ChatLocationSource); a guest's 18+ declaration rides as a header (see GuestAgeStore).
        // iOS `freshLocation`: a "near me" question asks the phone for a NEW fix (one request, up to 10 s, the last known one when it cannot);
        // any other question keeps sending the last known position.
        val asked = messages.lastOrNull { it.role == com.tappyai.core.designsystem.component.TappyChatRole.User }?.text.orEmpty()
        val userLocation = if (NearMeRequest.matches(asked)) location.fresh() else location.lastKnown()
        val body = json.encodeToString(ChatRequest(dtoMessages, userLocation = userLocation, chatSessionId = chatSessionId?.takeIf(ChatSessionId::isValid), mode = mode.wire, responseStyle = responseStyle.current()))
            .toRequestBody("application/json".toMediaType())

        val request = chatRequest(baseUrl, body, ageDeclared = if (isGuest()) guestAge.declared() else null)

        // The shared client's 30s readTimeout is an inter-byte idle limit — fine for normal
        // request/response, but too aggressive here. Before the first token, /api/chat runs
        // slow server-side tool steps (place/web search, OSM/Overpass) that emit no stream
        // bytes, so the socket sits idle; a single slow tool can exceed 30s and trip a false
        // "network error" on a request the backend is still processing (its own ceiling is
        // maxDuration=60s). Align this call's read timeout with that ceiling. newBuilder()
        // shares the connection pool and interceptors — this is a cheap per-call override.
        // 02/11: the one-brain route allows a turn 110 s and Deep Research 300 s, with silent stretches (thinking, a research
        // step) — see [streamReadTimeoutSeconds]; it is still a silence limit, not a cap on the whole reply.
        val streamingClient = okHttpClient.newBuilder()
            .readTimeout(streamReadTimeoutSeconds(mode), TimeUnit.SECONDS)
            .build()
        val call = streamingClient.newCall(request)

        launch(Dispatchers.IO) {
            // iOS `StreamWatchdog`: once words have arrived, 25 s without a byte ends the stream as stalled (not the 130/320 s of the
            // thinking stretch before the first words).
            var sawText = false
            try {
                val response = call.execute()
                if (!response.isSuccessful) {
                    close(parseChatError(response.code, response.body?.string()))
                    return@launch
                }

                val source = response.body?.source()
                if (source == null) {
                    close()
                    return@launch
                }

                // The day the monthly Deep Research reports come back, when the server ran a report question as Thinking (a header, before the body)
                DeepResetHeader.date(response.header(DeepResetHeader.NAME))?.let { trySend(ChatStreamEvent.DeepReset(it)) }

                val end = ChatStreamEnd()
                while (!source.exhausted()) {
                    val line = source.readUtf8Line() ?: break
                    end.feed(line)
                    if (ChatStreamFrames.errorFrame(line) != null) {
                        // Localized generic text in the VM (a blank message), never the SDK's English one.
                        close(ChatException.AiError(""))
                        return@launch
                    }
                    if (!sawText && line.startsWith("0:")) {
                        sawText = true
                        source.timeout().timeout(STALL_AFTER_TEXT_SECONDS, TimeUnit.SECONDS)
                    }
                    ChatStreamFrames.events(line).forEach { trySend(it) }
                }
                // Closed cleanly with no `d:`/`3:` frame: half an answer (web streamCut.ts) — say so.
                if (end.cut) trySend(ChatStreamEvent.Cut)
                close()
            } catch (e: IOException) {
                // A cancelled call throws IOException — close cleanly rather than as an error.
                if (call.isCanceled()) close()
                else if (isStreamStall(e, sawText)) {
                    // The words already shown stay and the person is told the answer was cut (same as a body that closed early).
                    logger.e(TAG, "Chat stream stalled after the first words", e)
                    trySend(ChatStreamEvent.Cut)
                    close()
                } else {
                    logger.e(TAG, "Chat stream IO error", e)
                    close(e)
                }
            } catch (e: Exception) {
                logger.e(TAG, "Chat stream unexpected error", e)
                close(e)
            }
        }

        // awaitClose { block } is the idiomatic callbackFlow pattern: the block fires when
        // the flow is cancelled (e.g. user taps Stop), immediately closing the socket so
        // readUtf8Line() unblocks without waiting for the 30-second read timeout.
        // Do NOT use invokeOnClose — callbackFlow's internals already use it and calling it
        // again throws "Another handler is already registered".
        awaitClose { call.cancel() }
    }
        // callbackFlow's default buffer is 64 events and trySend drops the rest when it is full (Main re-reads the whole text every 50 ms):
        // a burst lost words, research cards, charts or the "cut" notice. Nothing in the stream may be dropped.
        .buffer(Channel.UNLIMITED)

    /** Decodes a failed response body and classifies it — see [chatErrorFor] for the rules. */
    private fun parseChatError(code: Int, body: String?): ChatException {
        val dto = body?.let {
            try { json.decodeFromString<ChatErrorDto>(it) } catch (_: Exception) { null }
        }
        return chatErrorFor(code, dto, stringProvider)
    }

    /** Text-only turns send `content` as a plain string. A turn with [ChatMessage.attachments] sends the text as `content` and every
     *  picture and document as `experimental_attachments` (data URL, type, name) — what the web's useChat sends and iOS now sends
     *  (29/11); the files were read and, for a picture, shrunk when the person chose them, so there is no file I/O left here. */
    private fun ChatMessage.toDto(): ChatMessageDto {
        val role = if (this.role == TappyChatRole.User) "user" else "assistant"
        // An assistant turn goes back AS IT ARRIVED, markers included — what web's useChat sends. The
        // server reads them (consultBrain.wasAskReply: [TAPPY_ASK]; the accepted "Lên kế hoạch chi
        // tiết" offer in [FOLLOWUPS]) and strips them itself before the model sees the history
        // (sanitizePriorAssistantContent). Sending the reader-facing [text] lost that state: after
        // "Lên kế hoạch chi tiết" the server asked "Bạn muốn đi đâu?" on Android (UAT 2026-09-29).
        val body = historyBody(role, text, raw)
        if (attachments.isEmpty()) return ChatMessageDto(role = role, content = textContent(body))
        return ChatMessageDto(
            role = role,
            content = textContent(body),
            experimental_attachments = attachments.map { AttachmentDto(url = "data:${it.mime};base64,${Base64.encodeToString(it.bytes, Base64.NO_WRAP)}", contentType = it.mime, name = it.name) },
        )
    }

    private companion object {
        const val TAG = "RealChatRepository"
    }
}

/**
 * The surface this app declares on `/api/chat`. The server reads `x-tappy-surface` to learn
 * whether the client draws the place/shopping decision as a card under the reply
 * (`src/lib/ai/decisionSurface.ts`); the web chat sends `web`. With it, the model is told the
 * card shows photo / rating / address / hours / actions so the prose must not repeat them, and
 * the per-place photo + `ShopeeFood · GrabFood · BeFood` block is not injected into the text.
 *
 * Measured on Pixel_8 (2026-09-12) before this header existed: the same query returned the same
 * `8:` annotation, but the prose carried three injected images and three provider rows, and
 * [com.tappyai.app.chat.PlaceDecisionSection] started on the third screen. Android renders that
 * section (and the shopping decision) from the annotation, so it declares itself.
 */
internal const val SURFACE_HEADER = "x-tappy-surface"
internal const val SURFACE_ANDROID = "android"

/**
 * The `/api/chat` request: the JSON body, the surface header and — for a GUEST that has declared
 * on this device — the `x-tappy-age-declared` header (`GuestAgeStore`). Everything else is the
 * shared client's (the Bearer, when there is a session, comes from its interceptor).
 */
/** Rendering capabilities this build declares to /api/chat (comma list). "ask" = [com.tappyai.app.chat.AskBlock]. */
internal const val CAPS_HEADER = "x-tappy-caps"
internal const val CAPS_ANDROID = "ask"

/**
 * How long the reply stream may stay silent before it counts as a network failure. Above the server's own limits (web route:
 * TURN_DEADLINE_MS 110 s, Deep Research maxDuration 300 s), so the server always ends a turn first and says why.
 */
internal fun streamReadTimeoutSeconds(mode: ChatMode): Long = if (mode == ChatMode.Deep) 320L else 130L

/** Seconds with no byte after the first text frame before the stream is ended as stalled (iOS `StreamWatchdog.idleAfterText`). */
internal const val STALL_AFTER_TEXT_SECONDS = 25L

/** A read timeout AFTER the first words is a stall; before them it is the server's silent thinking stretch (a real network error). */
internal fun isStreamStall(e: java.io.IOException, sawText: Boolean): Boolean = sawText && e is java.net.SocketTimeoutException

/** What a history turn sends as content: an assistant turn's raw reply (markers kept), else its text. */
internal fun historyBody(role: String, text: String, raw: String): String =
    if (role == "assistant" && raw.isNotBlank()) raw else text

internal fun chatRequest(baseUrl: String, body: RequestBody, ageDeclared: String? = null): Request = Request.Builder()
    .url("${baseUrl}api/chat")
    .header(SURFACE_HEADER, SURFACE_ANDROID)
    // What THIS build can render beyond the surface default (ANDROID-REQUESTS R10). The surface alone
    // cannot tell an old build (no [TAPPY_ASK] parser → raw JSON) from this one; a capability can.
    .header(CAPS_HEADER, CAPS_ANDROID)
    .apply { if (!ageDeclared.isNullOrBlank()) header(GuestAgeStore.HEADER, ageDeclared) }
    .post(body)
    .build()

/**
 * Is this string something a human wrote, or a machine code?
 *
 * Machine codes in this API are `lower_snake_case` throughout — `invalid_request`,
 * `anon_limit_reached`, `group_not_found`. A sentence has a space in it, or a capital, or
 * punctuation. Older routes did put real sentences in `error`, and those must keep working,
 * so this admits anything that is not unambiguously a code rather than the reverse.
 */
internal fun looksLikeSentence(value: String): Boolean {
    val trimmed = value.trim()
    if (trimmed.isEmpty()) return false
    return !trimmed.matches(Regex("^[a-z0-9]+(_[a-z0-9]+)*$"))
}

/**
 * The [ChatException] for a failed `POST /api/chat`, from its status and decoded error body.
 *
 * `dto.message` is always human text. `dto.error` is NOT — it is a stable machine code, and
 * only some older routes ever put a sentence there.
 *
 * ============================================================================
 * 🚨 U07 — WHY `dto.error` IS NO LONGER A FALLBACK
 * ============================================================================
 * `POST /api/chat` answers a malformed request with `{"error":"invalid_request"}` and NO
 * `message`, deliberately: the server treats a bad request shape as a client bug and takes
 * the view that there is no sentence worth showing a user whose client sent something
 * impossible. That is a defensible server decision — but this method used to fall through
 * to `dto.error`, and `ChatViewModel` renders whatever it gets as an assistant chat
 * bubble. The user was shown a bubble reading, in full, `invalid_request`.
 *
 * The two sides now agree: a machine code is never prose. Anything that is not a real
 * sentence falls through to the localized generic message, which is also the only branch
 * that respects the app's language — a machine code has no translation.
 *
 * ============================================================================
 * 🚨 UAT-CHAT-001 — WHY 401 `auth_required` DOES NOT SHOW THE SERVER'S SENTENCE
 * ============================================================================
 * The product-access gate on `/api/chat` refuses a visitor without an account with
 * `{"error":"auth_required","message":…}`, and the sentence it attaches is the SOCIAL one —
 * `auth.accountRequired`, "Hãy đăng nhập để đăng bài, bình luận và theo dõi." — because the gate
 * shares that catalogue entry with every write surface it protects. Rendered verbatim in an
 * assistant bubble, the user was told to sign in to "post, comment and follow" after asking
 * Tappy about bún bò. The code is the contract here, not the prose: this client keeps the
 * server's sentence for every other state and substitutes its own Chat copy for this one.
 * `anon_limit_reached` is untouched — the server's sentence for it is already Chat copy.
 */
internal fun chatErrorFor(code: Int, dto: ChatErrorDto?, strings: StringProvider): ChatException {
    val serverSentence = dto?.message?.takeIf { it.isNotBlank() }
        ?: dto?.error?.takeIf { looksLikeSentence(it) }
    val message = serverSentence ?: strings.get(R.string.chat_error_generic_with_code, code)
    return when {
        // A6 (02/11): the plan's Deep Research runs per month are a limit of the plan too; the server's sentence names it.
        // (`pro_daily_limit_reached` stays a rate limit: it is the hidden anti-abuse ceiling, logged by the server as one.)
        code == 429 && dto?.error in setOf("free_limit_reached", "plan_limit_reached", "deep_research_limit_reached") ->
            ChatException.DailyLimitReached(message)
        code == 429 ->
            ChatException.RateLimited(message)
        code == 401 && dto?.error == "anon_limit_reached" ->
            ChatException.AnonLimitReached(message)
        // Web #357: a closed route says login_required (no session) / account_required (anonymous session); chat itself stays open,
        // but the same words mean "sign in" wherever they arrive (a shared result, a link opened from chat).
        (code == 401 && (dto?.error == "auth_required" || dto?.error == "login_required")) ||
            (code == 403 && dto?.error == "account_required") ->
            ChatException.AuthRequired(strings.get(R.string.chat_error_login_required))
        code == 403 && dto?.error == "age_declaration_required" ->
            ChatException.AgeDeclarationRequired(message)
        code == 403 && (dto?.error == "age_ineligible" || dto?.error == "age_verification_required") ->
            ChatException.AgeGate(dto.error, message)
        // Not a sign-in request (AccountRequiredInterceptor leaves it alone): the person must answer the AI data consent.
        isAiConsentRequired(code, dto?.error) ->
            ChatException.AiConsentRequired(message)
        code == 413 ->
            ChatException.MessageTooLong(strings.get(R.string.chat_error_message_too_long))
        code == 502 ->
            ChatException.AiError(strings.get(R.string.chat_error_ai_service_down))
        else ->
            ChatException.ServerError(code, message)
    }
}
