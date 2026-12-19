package com.tappyai.app.chat

import android.net.Uri
import com.tappyai.app.chat.data.DocMediaItem
import com.tappyai.app.chat.data.ResearchChart
import com.tappyai.app.chat.data.ResearchStatus
import com.tappyai.core.designsystem.component.TappyChatRole

/** One message in a conversation. [isError] flags backend error responses so the UI can
 *  suppress action buttons that don't apply to error text (copy, share, feedback, TTS).
 *  [attachments] are the pictures and documents attached to a user turn (mirrors the web's
 *  `experimental_attachments`); [ChatRepository] base64-encodes them at send time, and they are
 *  never persisted — a saved conversation keeps the words that name them. */
/** [DeclareAge] = a guest's 18+ gate, [VerifyAge] = an account without a date of birth; both open the 18+ screen. */
enum class ChatErrorAction { SignIn, DeclareAge, VerifyAge, AllowAi }

data class ChatMessage(
    val id: Long,
    val role: TappyChatRole,
    val text: String,
    val followups: List<String> = emptyList(),
    /** Consult V2 ASK questions of this turn (see [AskBlock]); shown as [AskCard] on the last reply. */
    val ask: List<AskQuestion> = emptyList(),
    /** The server's `[TAPPY_MEDIA]` blocks of this reply (news pictures, Wikipedia subject cards, option cards, topic banner); rebuilt from the stored text on reopen. */
    val mediaBlocks: List<MediaBlock> = emptyList(),
    // Structured cards parsed out of an assistant reply (web parity — see [ChatResponseParser]).
    val plan: TappyPlan? = null,
    // The plan block verbatim — the payload a plan share publishes (see ParsedAssistantReply.planJson).
    val planJson: String? = null,
    val ctaButtons: List<CtaButton> = emptyList(),
    // D1 — the shopping DECISION for this turn, when the reply carried one. Null on every other
    // turn. Android used to strip this block and render nothing, losing the whole decision.
    val shopping: ShoppingDecisionView? = null,
    // The DURABLE place cards this turn carried, best first (see [PersistedPlace]). Unlike the
    // live places rail these ride in the message TEXT, so they are rebuilt from storage on reload.
    val places: List<PersistedPlace> = emptyList(),
    // The LIVE place decision for this turn, from the `8:` annotation. Session-only: it is never
    // persisted, so a reopened conversation falls back to [places], which is. Preferred while it
    // is here because it is the richer of the two projections (see [PlacesLiveView]).
    val livePlaces: PlacesLiveView? = null,
    // Positional render list (text + inline photo galleries in stream order — web formatMessage
    // parity, see [ReplySegment]). Empty for user/error/restored messages → render [text] directly.
    val segments: List<ReplySegment> = emptyList(),
    // The same `8:` recommendation projected for the share artifact (V3 share parity). Derived
    // from [livePlaces] via [toShareView] when the turn is built — one frame, two consumers, one
    // parse. In memory for the session; NOT part of [StoredChatMessage] — Places data is
    // live-only and is never persisted.
    val placesView: com.tappyai.app.share.PlacesLiveView? = null,
    val isError: Boolean = false,
    /**
     * What an error bubble OFFERS, when the refusal has a remedy the user can tap
     * (owner decision 2026-09-17): sign in for `auth_required` / `anon_limit_reached`, the 18+
     * self-declaration step for `age_declaration_required`. Null = a plain error line.
     */
    val errorAction: ChatErrorAction? = null,
    /**
     * 29/11 (iOS `ChatMessage.attachments`, web `experimental_attachments`): the pictures and documents of a user turn — several per message
     * (5 pictures, 3 documents, 3 MB together), shown in the bubble and sent with the last question only; an earlier turn's are named in the history.
     */
    val attachments: List<ChatAttachment> = emptyList(),
    /**
     * 30/11 (web `savedAttachments.ts`): the pictures a REOPENED user turn carries from the history, as references ([com.tappyai.app.history.SavedAttachment]).
     * Drawn from their signed `url` (none = "picture no longer available"); a save sends their `path` again so the server does not drop them.
     * Empty on a live turn (its pictures are in [attachments], and their uploaded paths are kept by the ViewModel).
     */
    val savedAttachments: List<com.tappyai.app.history.SavedAttachment> = emptyList(),
    /**
     * The assistant's reply EXACTLY as it arrived, markers included.
     *
     * [text] is what the user reads: structured blocks decoded and stripped out. That makes it the
     * wrong thing to persist, and persisting it is what this field exists to stop. A marker is the
     * only channel that survives a save/reload round trip (see [ChatResponseParser]) — the server
     * puts the plan, the CTA buttons and the shopping decision IN THE TEXT precisely so a reopened
     * conversation can rebuild them. Android saved the stripped text instead, so every structured
     * card was silently destroyed at save time and a reopened chat showed prose where web and iOS
     * both show the cards. Both of those clients store the raw content and parse at render; this
     * field is Android joining them without changing when parsing happens.
     *
     * Empty for user turns and error bubbles, which have no markers and are not re-parsed.
     */
    val raw: String = "",
    // A3 (02/11): the one-brain turn's live annotations (session-only, like [livePlaces]; a reopened chat shows the text alone, as on the web).
    /** The Deep Research card of this turn (the last frame), or null. */
    val research: ResearchStatus? = null,
    /** The report's charts. */
    val charts: List<ResearchChart> = emptyList(),
    /** The answer's pictures, by heading. */
    val docMedia: List<DocMediaItem> = emptyList(),
    /** `incomplete` / `interrupted` from the server, or null. */
    val turnStatus: String? = null,
    /** The blocks the model declared (tappy.presentation.v1): live-only like [livePlaces], null on a reopened chat. */
    val presentation: com.tappyai.app.chat.data.PresentationFrame? = null,
    /** The emergency hotlines of this reply (tappy.safety.v1), drawn as a card with call buttons. In memory only; empty on every other reply. */
    val safetyCards: List<com.tappyai.app.chat.data.EmergencyCardItem> = emptyList(),
    /**
     * The answer's pictures and place cards as they are SAVED (`media` of a stored assistant message: tappy.doc_media.v1, tappy.subject_images.v1, tappy.places.v1), re-validated.
     * Every save replaces the whole row, so the ones of a reopened reply are sent back unchanged (web `answerMedia`).
     */
    val media: List<kotlinx.serialization.json.JsonObject> = emptyList(),
)
