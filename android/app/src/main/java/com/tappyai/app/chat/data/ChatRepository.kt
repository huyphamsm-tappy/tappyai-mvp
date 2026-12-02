package com.tappyai.app.chat.data

import com.tappyai.app.chat.ChatMessage
import com.tappyai.app.chat.ChatMode
import com.tappyai.app.chat.PlacesLiveView
import kotlinx.coroutines.flow.Flow

/**
 * Repository contract for the Chat AI feature.
 *
 * [streamReply] connects to `/api/chat` and emits [ChatStreamEvent]s as they arrive from the
 * Vercel AI SDK data stream. The Flow completes normally at end-of-stream and throws
 * [ChatException] on API-level errors (rate limit, daily cap, etc.) or [java.io.IOException]
 * on network failure. Cancelling the collecting coroutine (user taps Stop) immediately cancels
 * the underlying HTTP call — no waiting for a 30-second timeout.
 *
 * Follow-up chips come from the reply itself ([FOLLOWUPS]); A7 (02/11) removed the app's own per-domain fallback (the web has none).
 */
/**
 * One thing the stream said.
 *
 * 🚨 THE STREAM WAS NEVER TEXT-ONLY — ANDROID JUST READ IT THAT WAY. `/api/chat` is a Vercel AI
 * SDK data stream of `{partType}:{json}` lines, and the server has been sending the turn's place
 * decision on the `8:` ANNOTATION part for as long as web has rendered a place card. Android
 * returned `Flow<String>` and discarded every non-`0:` line, so the same reply produced a rich
 * decision card in the browser and bare prose on the phone. Nothing about the server contract
 * changes to fix that — the frame was always there; this type is what lets it be carried.
 */
sealed interface ChatStreamEvent {
    /** A text delta (`0:`) — the assistant's prose, markers included. */
    data class Text(val delta: String) : ChatStreamEvent

    /**
     * The turn's LIVE place decision (`8:`). Session-only by design: it is never persisted, so
     * the durable `[TAPPY_PLACES]` block in the text is what survives a reload.
     */
    data class Places(val view: PlacesLiveView, val raw: kotlinx.serialization.json.JsonObject? = null) : ChatStreamEvent

    /**
     * The pictures the server found for the subject cards, the gallery and itinerary stops (`8:` tappy.subject_images.v1), re-validated. The app does not draw them yet; it keeps
     * them on the reply and sends them back on every save (web `answerMedia`), so a chat reopened on the web or later in the app still has them.
     */
    data class SubjectImages(val raw: kotlinx.serialization.json.JsonObject) : ChatStreamEvent

    /**
     * What the pipeline is doing right now (`8:`, kind `tappy.progress.v1`, A1(b)): the row count
     * the search returned, the reply being checked and photos fetched. `text` is written by the
     * server in the turn's language; the client shows it in place of the rotating generic hint.
     * Never text, never persisted. Web parity: `progressAnnotation.ts`.
     */
    data class Progress(val stage: String, val text: String) : ChatStreamEvent

    /**
     * The body closed cleanly WITHOUT its finish frame (`d:`) or an error frame (`3:`) — a proxy or
     * function cut the reply half-way. The route always ends a data stream with one of the two, so the
     * text received is half an answer, not a normal one: the screen offers «answer again» (web parity:
     * `src/lib/chat/streamCut.ts`, 56a26ae). Sent last, after every other event of the turn.
     */
    data object Cut : ChatStreamEvent

    // A3 (02/11): the one-brain stream (see OneBrainFrames). Live-only, like the place view: never part of the text, never persisted.
    /** The Deep Research card (`8:` tappy.research.v1); the latest one is the card. */
    data class Research(val status: ResearchStatus) : ChatStreamEvent
    /** The report's charts (`8:` tappy.research_charts.v1), re-checked. */
    data class Charts(val charts: List<ResearchChart>) : ChatStreamEvent
    /** The blocks the model declared for its answer (`8:` tappy.presentation.v1): comparison table, subject cards, choices, booking. Live-only. */
    data class Presentation(val frame: PresentationFrame) : ChatStreamEvent
    /** The answer's pictures, each under the heading it names (`8:` tappy.doc_media.v1). */
    data class DocMedia(val items: List<DocMediaItem>) : ChatStreamEvent
    /** The server says the answer is `incomplete` or was `interrupted` (`8:` tappy.turn_status.v1): a line under it, not part of it. */
    data class TurnStatus(val status: String) : ChatStreamEvent
    /** The emergency hotlines (`8:` tappy.safety.v1): drawn as a card with a one-tap dial button each. Live-only. */
    data class Safety(val cards: List<EmergencyCardItem>) : ChatStreamEvent
    /** The day (`yyyy-MM-dd`) the Deep Research reports come back, from the `x-tappy-deep-reset` header of a turn the server ran as Thinking. */
    data class DeepReset(val date: String) : ChatStreamEvent
    /** A tool the model called (`9:`): what Tappy is doing right now (the web's tool hint). */
    data class ToolCall(val id: String, val name: String) : ChatStreamEvent
    /** That tool's result arrived (`a:`). */
    data class ToolResult(val id: String) : ChatStreamEvent
}

interface ChatRepository {
    fun streamReply(messages: List<ChatMessage>, chatSessionId: String? = null, mode: ChatMode = ChatMode.Default): Flow<ChatStreamEvent>
}
// The V3 share artifact used to read the `8:` frame through a `takeLatestPlacesView()` side
// channel; it now takes it from [ChatStreamEvent.Places] like the card does (see
// `PlacesLiveView.toShareView`). One frame, one parse, two consumers.
