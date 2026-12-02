package com.tappyai.app.chat

import android.net.Uri
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tappyai.app.R
import com.tappyai.app.chat.data.ChatException
import com.tappyai.app.chat.data.GuestAgeStore
import com.tappyai.app.chat.data.ChatRepository
import com.tappyai.app.chat.data.CommerceHandoffReporter
import com.tappyai.core.analytics.AnalyticsProvider
import com.tappyai.app.chat.data.ChatStreamEvent
import com.tappyai.app.chat.data.DocMediaItem
import com.tappyai.app.chat.data.ResearchChart
import com.tappyai.app.chat.data.ResearchStatus
import com.tappyai.app.chat.data.MessageFeedback
import com.tappyai.app.chat.data.MessageFeedbackRepository
import com.tappyai.app.chat.data.PublishedShare
import com.tappyai.app.chat.data.SharePreview
import com.tappyai.app.chat.data.ShareOutcome
import com.tappyai.app.chat.data.SharedResultRepository
import com.tappyai.app.chat.data.MessageLanguage
import com.tappyai.app.chat.data.SuggestedPromptsRepository
import com.tappyai.app.chat.data.VoiceLanguageRepository
import com.tappyai.app.history.AnswerMedia
import com.tappyai.app.history.MediaUploadFailure
import com.tappyai.app.history.MediaUploadOutcome
import com.tappyai.app.history.SavedAttachments
import com.tappyai.app.history.StoredChatMessage
import com.tappyai.app.history.data.ChatHistoryRepository
import com.tappyai.app.maps.data.MapsRepository
import com.tappyai.app.language.AppLanguage
import com.tappyai.app.language.LanguageManager
import com.tappyai.core.common.StringProvider
import com.tappyai.core.designsystem.component.TappyChatRole
import com.tappyai.core.logging.LoggerProvider
import com.tappyai.core.network.NetworkResult
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.Locale
import javax.inject.Inject

@HiltViewModel
class ChatViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val chatRepository: ChatRepository,
    private val chatHistoryRepository: ChatHistoryRepository,
    private val chatMediaRepository: com.tappyai.app.history.data.ChatMediaRepository,
    private val messageFeedbackRepository: MessageFeedbackRepository,
    private val sharedResultRepository: SharedResultRepository,
    private val suggestedPromptsRepository: SuggestedPromptsRepository,
    private val mapsRepository: MapsRepository,
    private val voiceLanguageRepository: VoiceLanguageRepository,
    private val commerceHandoffReporter: CommerceHandoffReporter,
    private val analytics: AnalyticsProvider,
    private val guestAgeStore: GuestAgeStore,
    private val languageManager: LanguageManager,
    private val logger: LoggerProvider,
    private val stringProvider: StringProvider,
    @ApplicationContext private val context: android.content.Context,
    private val productFlags: com.tappyai.app.config.ProductFlagsRepository,
    private val membershipRepository: com.tappyai.app.membership.data.MembershipRepository,
) : ViewModel() {

    /** The web's SHOW_PUBLIC_SHARE (`/api/config` flags.publicShare); false until the server says on. */
    val publicShareEnabled: kotlinx.coroutines.flow.StateFlow<Boolean> = productFlags.publicShare

    /** The plan word the server gave (null until it answers or when the read fails). */
    private val planName = MutableStateFlow<String?>(null)

    /** Free (or visitor) account AND plans on sale: the Pro note under every finished answer (web ProUpsellNote). */
    val showProNote: StateFlow<Boolean> = kotlinx.coroutines.flow.combine(productFlags.subscriptions, planName, ::shouldShowProNote)
        .stateIn(viewModelScope, kotlinx.coroutines.flow.SharingStarted.Eagerly, false)

    val category: ChatCategory = savedStateHandle.get<String>("category")
        ?.let { name -> ChatCategory.entries.find { it.name.equals(name, ignoreCase = true) } }
        ?: ChatCategory.General

    /**
     * The BCP-47 tag for both speech-to-text (this file's [onToggleSpeak]) and text-to-speech
     * (`ChatScreen`'s voice-input `RecognizerIntent`) — previously both hardcoded to "vi-VN"
     * regardless of the user's selected app language (see [LanguageManager]), so an English-mode
     * user's voice input was recognized against a Vietnamese speech model and replies were read
     * back in a Vietnamese TTS voice. Falls back to Vietnamese when unset, matching the app's
     * existing default before an explicit language choice exists.
     */
    val speechLocaleTag: String
        get() = if (languageManager.current == AppLanguage.English) "en-US" else "vi-VN"

    /**
     * The server id of the conversation this chat is persisted as. Non-null on entry only when
     * resuming an existing conversation from Chat history; for a fresh chat it stays null until the
     * first save creates the row (see [persistConversation]), then holds the new id so every later
     * save updates in place. Mirrors the web exactly: `/chat` POSTs and routes to `/chat/{id}`,
     * `/chat/[id]` PUTs thereafter.
     */
    var conversationId: String? = savedStateHandle.get<String>("conversationId")
        private set

    // R14: one id per chat, on every turn (a reopened chat reuses the one stored with its row).
    private val sessionIdStore = ChatSessionIdStore(context)
    private val chatSessionId: String = ChatSessionId.resolve(
        saved = savedStateHandle.get<String>(ChatSessionId.SAVED_KEY),
        historyRowId = conversationId,
        stored = sessionIdStore::get,
    ).also { id ->
        savedStateHandle[ChatSessionId.SAVED_KEY] = id
        conversationId?.let { sessionIdStore.put(it, id) }
    }

    /**
     * A message to auto-send once on entry — the native equivalent of the web's `/chat?q=…`
     * (see `ChatInterface`'s `initialMessage` effect). Set only when arriving from an "ask Tappy
     * about this" shortcut (e.g. a recommendation); null for a normal new/resumed chat. Consumed
     * in [init].
     */
    private val prefill: String? = savedStateHandle.get<String>("prefill")

    private val _messages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val messages: StateFlow<List<ChatMessage>> = _messages.asStateFlow()

    private val _isAssistantResponding = MutableStateFlow(false)
    val isAssistantResponding: StateFlow<Boolean> = _isAssistantResponding.asStateFlow()

    // Declared BEFORE init: a prefilled question starts its turn from init, on Main.immediate, and the property initializers below init
    // would otherwise reset these to null right after the turn assigned them (Stop would keep nothing).
    /** The reply streaming right now (A6: kept on Stop); null when none is, or once it was built. */
    private var currentReply: StringBuilder? = null

    /** The research card, charts and pictures the streaming turn has sent so far (kept on Stop and on a drop after text, like the text). */
    private var currentAnnotations: TurnAnnotations? = null

    // The answer mode sent with the next turn (web parity, 02/11: the one-brain modes; the web starts on Auto).
    // 29/11 (iOS `chatWantsDeep`): the Home ask box's "+ → Deep Research" opens Chat with the next question set to Deep Research.
    private val _mode = MutableStateFlow(if (savedStateHandle.get<Boolean>("deep") == true) ChatMode.Deep else ChatMode.Default)
    val mode: StateFlow<ChatMode> = _mode.asStateFlow()
    fun onModeSelected(mode: ChatMode) {
        if (mode !in _menuModes.value) return
        _mode.value = _mode.value.picked(mode)
    }
    fun onModeCleared() { _mode.value = ChatMode.Auto }

    // The modes the "+" menu offers for this account's plan (web tiers.ts; the server enforces it). The whole menu until /api/payments/me
    // answers, and for good when it cannot (plans not on sale answers 404): the app never takes a mode away on doubt.
    private val _menuModes = MutableStateFlow(ChatMode.menu)
    val menuModes: StateFlow<List<ChatMode>> = _menuModes.asStateFlow()

    // The last reply's stream closed without its finish frame (ChatStreamEvent.Cut): the screen says so and
    // offers «answer again». Cleared as soon as a new turn starts. Web parity: ChatInterface `streamCut`.
    private val _streamCut = MutableStateFlow(false)
    val streamCut: StateFlow<Boolean> = _streamCut.asStateFlow()

    // The day (yyyy-MM-dd) the Deep Research reports come back, when the server ran the last question as Thinking because none were left
    // (header x-tappy-deep-reset, web `deepResetOn`, iOS `deepResetOn`). One fixed note under the reply; cleared when a new turn starts.
    private val _deepResetOn = MutableStateFlow<String?>(null)
    val deepResetOn: StateFlow<String?> = _deepResetOn.asStateFlow()

    // The reply text revealed AS IT STREAMS (structured blocks stripped, image markdown KEPT — the
    // UI segments it live so photo galleries appear inline mid-stream, matching the committed
    // message's segments). Empty until the first token arrives — the UI shows the thinking dots +
    // rotating hint until then, then the smooth typewriter reveal. Web parity: ChatInterface
    // streams the last assistant message's text live via useSmoothText + formatMessage.
    private val _streamingText = MutableStateFlow("")
    val streamingText: StateFlow<String> = _streamingText.asStateFlow()

    // A1 (2026-09-20): what the in-flight turn has said about itself so far. The server's own
    // progress sentence (`tappy.progress.v1`) replaces the rotating generic hint while it is
    // present, and the place set it sent (the engine's `preliminary` fold, then the decision) is
    // rendered under the streaming bubble instead of a blank. Both are reset with the stream.
    private val _streamingHint = MutableStateFlow<String?>(null)
    val streamingHint: StateFlow<String?> = _streamingHint.asStateFlow()
    private val _streamingPlaces = MutableStateFlow<PlacesLiveView?>(null)
    val streamingPlaces: StateFlow<PlacesLiveView?> = _streamingPlaces.asStateFlow()
    // A3: the Deep Research card while the run streams (drawn by A5); kept on the reply once it is built.
    private val _streamingResearch = MutableStateFlow<ResearchStatus?>(null)
    val streamingResearch: StateFlow<ResearchStatus?> = _streamingResearch.asStateFlow()

    // True only while a resumed conversation's history is still loading, so the Welcome state
    // doesn't flash before the real messages arrive (see init{} below). Chats started fresh
    // (conversationId == null) never enter this state.
    private val _isLoadingConversation = MutableStateFlow(conversationId != null)
    val isLoadingConversation: StateFlow<Boolean> = _isLoadingConversation.asStateFlow()

    var input by mutableStateOf("")
        private set

    /** The pictures and documents chosen for the next outgoing turn, staged until send — mirrors the web's
     *  `experimental_attachments` preview-before-send UX (several at once since 29/11, as on the web and iOS). */
    var stagedAttachments by mutableStateOf<List<ChatAttachment>>(emptyList())
        private set

    /**
     * Which feedback the user has applied to each message, keyed by [ChatMessage.id]. Held here
     * rather than as `remember` state inside the action bar so it survives the row scrolling out of
     * the LazyColumn and back (local state would silently reset the thumb, making it look like the
     * feedback was lost). Only ever holds [MessageFeedback.Like]/[MessageFeedback.Dislike] — Report
     * is a fire-and-forget action with its own [reportedMessageIds] latch, not a toggle.
     */
    private val _feedback = MutableStateFlow<Map<Long, MessageFeedback>>(emptyMap())
    val feedback: StateFlow<Map<Long, MessageFeedback>> = _feedback.asStateFlow()

    /** Messages already reported, so the More menu can disable the row — mirrors the web's
     *  `reportState === 'reported'` disabling its own report button. */
    private val _reportedMessageIds = MutableStateFlow<Set<Long>>(emptySet())
    val reportedMessageIds: StateFlow<Set<Long>> = _reportedMessageIds.asStateFlow()

    /** Dynamic starter prompts (GET /api/suggested-prompts) for the general-category welcome. Empty
     *  until loaded / on failure, in which case the screen keeps the static [quickPrompts]. */
    private val _dynamicPrompts = MutableStateFlow<List<String>>(emptyList())
    val dynamicPrompts: StateFlow<List<String>> = _dynamicPrompts.asStateFlow()

    /**
     * Loads the general-category welcome's dynamic, time/memory-aware prompts (the web's
     * /api/suggested-prompts); specific categories keep their static starter prompts. Best-effort —
     * a failure leaves the static fallback in place.
     *
     * 🚨 [english] is a parameter, and this is called from the screen rather than from `init`. Both
     * are deliberate. It used to read `languageManager.current` inside `init`, which fixes the
     * language at the moment the ViewModel is built — and below API 33 a language switch
     * re-resolves resources without recreating the ViewModel, so the welcome kept offering prompts
     * in the language the user had just left. The Home hero had the identical defect and was the
     * one the owner reported. The caller passes `booleanResource(R.bool.resources_are_english)` and
     * re-invokes on change, so the prompts follow the language the screen is actually rendering.
     */
    fun loadDynamicPrompts(english: Boolean) {
        if (category != ChatCategory.General) return
        promptsJob?.cancel()
        promptsJob = viewModelScope.launch {
            when (val result = suggestedPromptsRepository.getPrompts(english)) {
                is NetworkResult.Success -> _dynamicPrompts.value = result.data
                is NetworkResult.Error ->
                    logger.e("ChatViewModel", "Suggested prompts load failed: ${result.error}")
            }
        }
    }

    private var promptsJob: Job? = null

    private var nextId = 0L
    private var respondingJob: Job? = null

    private var textToSpeech: TextToSpeech? = null

    private var speechRecognizer: SpeechRecognizer? = null
    private val _isListening = MutableStateFlow(false)

    /**
     * How loud the microphone is right now, 0..1.
     *
     * [SpeechRecognizer] already delivers this through `onRmsChanged` on every voice turn; the
     * callback was simply empty, so the value was measured and thrown away. Surfacing it drives a
     * waveform that moves with the user's actual voice instead of an animation pretending to.
     * NOT a new audio pipeline — no recorder, no buffer, no permission beyond the RECORD_AUDIO the
     * mic already asks for.
     */
    private val _voiceLevel = MutableStateFlow(0f)
    val voiceLevel: StateFlow<Float> = _voiceLevel.asStateFlow()

    /**
     * True while the full-screen listening UI owns the turn.
     *
     * The inline composer mic auto-sends the moment recognition finishes — web parity, and it stays
     * exactly that way. The listening screen shows an explicit "Gửi", and a button that sends a
     * message the app already sent is not a button. So the auto-send is deferred for that entry
     * point only, and the recognised text waits in [input] until the user taps send or cancel.
     */
    private var deferVoiceAutoSend = false

    /** The draft as it was when listening started, so a cancelled voice turn restores it. */
    private var voiceInputBase: String? = null
    /** True while the in-app voice recogniser is actively listening — drives the mic recording
     *  animation (mirrors the web chat's `isListening`). */
    val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

    /** False until the device's TTS engine finishes initializing successfully — mirrors the
     *  web's `!window.speechSynthesis` guard; [onToggleSpeak] silently no-ops while false. */
    var ttsAvailable by mutableStateOf(false)
        private set

    /** BCP-47 tag for the message currently being read, as decided by the backend. Null until a
     *  decision arrives, and [speakFromOffset] refuses to speak while it is null. */
    var ttsLocaleTag by mutableStateOf<String?>(null)
        private set

    /** Localized reason read-aloud could not start. Null when there is nothing to report. */
    var ttsError by mutableStateOf<String?>(null)
        private set

    /** Dismisses the read-aloud notice once the UI has shown it. */
    fun clearTtsError() { ttsError = null }

    /** The message currently being read aloud, or null. Only one message speaks at a time,
     *  matching the web's single `speakingId` in `useTTS` — mirrors [TranslateViewModel]'s
     *  own on-device [TextToSpeech] wrapper, adapted for a list of independently toggleable
     *  messages instead of one single result. */
    var speakingMessageId by mutableStateOf<Long?>(null)
        private set

    // ── TTS player-bar state (web parity: the scrubber shown while a message reads aloud) ──
    // Native TextToSpeech has no pause/seek, so play/pause/skip/speed are implemented by stopping and
    // re-speaking from a character offset; onRangeStart drives the live progress. CPS matches the web.
    var ttsSpeed by mutableStateOf(1f)
        private set
    var ttsIsPaused by mutableStateOf(false)
        private set
    var ttsProgress by mutableStateOf(0f) // 0..1
        private set
    var ttsElapsedSec by mutableStateOf(0)
        private set
    var ttsTotalSec by mutableStateOf(0)
        private set
    private var ttsText: String = ""
    private var ttsBaseOffset: Int = 0 // char index the current utterance started at
    private var ttsCurrentOffset: Int = 0
    // Set true when WE stop TTS on purpose (pause/skip/speed change) so the engine's onDone/onError
    // callback doesn't tear the player down — only a natural finish or the user's Stop should.
    private var ttsIntentionalStop = false

    init {
        viewModelScope.launch { productFlags.refresh() }
        viewModelScope.launch { planName.value = membershipRepository.getPlanName() }
        viewModelScope.launch {
            _menuModes.value = ChatMode.menuFor(membershipRepository.getPlanAccess())
            // a mode picked before the answer came, that the plan does not have, goes back to Auto
            if (_mode.value != ChatMode.Auto && _mode.value !in _menuModes.value) _mode.value = ChatMode.Auto
        }
        val id = conversationId
        // chat_opened (RUNBOOK §3.19) — fires once when a fresh main chat opens. A
        // resumed conversation (conversationId != null) is a continuation, matching
        // web's !isContinuation gate; the ViewModel is created once per screen open.
        if (id == null) analytics.track("chat_opened")
        if (id != null) {
            viewModelScope.launch {
                when (val result = chatHistoryRepository.getConversationMessages(id)) {
                    is NetworkResult.Success -> {
                        val loaded = result.data.map { stored ->
                            val isUser = stored.role == "user"
                            // 🚨 A REOPENED CONVERSATION USED TO LOSE EVERY STRUCTURED CARD.
                            // The stored content is the raw reply, markers and all, so the plan,
                            // the CTA buttons, the shopping decision and the inline photo galleries
                            // are all still in there — they just were never decoded on this path.
                            // The message was built with `text = stored.content`, which both showed
                            // the raw marker text and rendered no cards. Running the SAME parser
                            // the live path runs is what makes a restored turn identical to the
                            // turn the user originally received, which is what web and iOS do.
                            val parsed = if (isUser) null else ChatResponseParser.parse(stored.content)
                            ChatMessage(
                                id = nextId++,
                                role = if (isUser) TappyChatRole.User else TappyChatRole.Assistant,
                                text = parsed?.text ?: stored.content,
                                plan = parsed?.plan,
                                // The share payload too — without it a plan reopened from history
                                // could not be shared ("Không chia sẻ được kế hoạch này từ đây",
                                // e2e share-plan 2026-09-29); web shares it.
                                planJson = parsed?.planJson,
                                ctaButtons = parsed?.ctaButtons ?: emptyList(),
                                followups = parsed?.followups ?: emptyList(),
                                ask = parsed?.ask ?: emptyList(),
                                mediaBlocks = parsed?.mediaBlocks ?: emptyList(),
                                shopping = parsed?.shopping,
                                places = parsed?.places ?: emptyList(),
                                segments = parsed?.segments ?: emptyList(),
                                // 01/12: a stored deep-research report comes back as the finished research card with its downloads
                                research = if (isUser) null else RestoredReport.statusFor(stored.document, parsed?.text ?: stored.content),
                                // 02/12 (web answerMedia): the pictures and place cards saved with the reply come back through the readers the live chat uses;
                                // the stored list rides on the message so the next save sends it back (every save replaces the whole row)
                                docMedia = AnswerMedia.docMediaOf(stored.media),
                                livePlaces = AnswerMedia.placesOf(stored.media),
                                placesView = AnswerMedia.placesOf(stored.media)?.toShareView(),
                                media = stored.media,
                                raw = if (isUser) "" else stored.content,
                                // the kept pictures of a user turn (fresh signed urls; the paths go back on the next save)
                                savedAttachments = if (isUser) stored.attachments else emptyList(),
                            )
                        }
                        // the history goes first; a question sent while it was loading stays after it (it used to be overwritten)
                        _messages.update { loaded + it }
                    }
                    is NetworkResult.Error -> {
                        // Resume is best-effort: an id that fails to load (deleted, network error)
                        // just falls back to a fresh chat rather than blocking the screen. A FRESH chat has no id: keeping the old one made the
                        // next save replace the stored history (a PUT of the whole list) with the new messages only.
                        logger.e(TAG, "Failed to load conversation $id: ${result.error}")
                        conversationId = null
                    }
                }
                _isLoadingConversation.value = false
            }
        } else if (!prefill.isNullOrBlank()) {
            // Fresh chat opened from an "ask Tappy about this" shortcut: fire the prompt once, the
            // same as the web auto-submitting a lingering `?q=` when the transcript is empty.
            sendUserMessage(prefill)
        }

        textToSpeech = TextToSpeech(context) { status ->
            ttsAvailable = status == TextToSpeech.SUCCESS
            if (status != TextToSpeech.SUCCESS) {
                logger.w(TAG, "TextToSpeech init failed (status=$status) — read-aloud disabled")
            }
        }
        textToSpeech?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            // Live progress: `start` is the char index within the CURRENT (offset) utterance; add the
            // base to get the absolute position, then derive progress + elapsed (web CPS = 13).
            override fun onRangeStart(utteranceId: String?, start: Int, end: Int, frame: Int) {
                val abs = (ttsBaseOffset + start).coerceIn(0, ttsText.length)
                ttsCurrentOffset = abs
                val len = ttsText.length.coerceAtLeast(1)
                ttsProgress = abs.toFloat() / len
                ttsElapsedSec = (abs / (TTS_CPS * ttsSpeed)).toInt()
                ttsTotalSec = (len / (TTS_CPS * ttsSpeed)).toInt()
            }
            override fun onDone(utteranceId: String?) {
                if (ttsIntentionalStop) { ttsIntentionalStop = false; return }
                stopTtsPlayback()
            }
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                if (ttsIntentionalStop) { ttsIntentionalStop = false; return }
                stopTtsPlayback()
            }
            override fun onError(utteranceId: String?, errorCode: Int) {
                if (ttsIntentionalStop) { ttsIntentionalStop = false; return }
                stopTtsPlayback()
            }
        })
    }

    fun onInputChange(value: String) { input = value }

    /** Appends a picked emoji to the draft (web `insertEmoji`; the composer's String-based field
     *  has no cursor access, so Android appends at the end — the common typing-then-emoji flow). */
    fun onEmojiPicked(emoji: String) { input += emoji }

    /**
     * Starts in-app voice input via [SpeechRecognizer] (mirrors the web chat's Web Speech API mic):
     * a live partial transcript flows into the input as the user speaks, and on a final result the
     * recognised text is appended and the message is AUTO-SENT — the same behaviour as web (no extra
     * manual tap). Toggling while already listening stops it. RECORD_AUDIO is requested by the screen.
     *
     * [deferAutoSend] is the full-screen listening UI's entry point: recognition still runs the
     * same way, but the final text waits in [input] for an explicit send (see [deferVoiceAutoSend]).
     */
    fun startVoiceInput(deferAutoSend: Boolean = false) {
        if (_isListening.value) { stopVoiceInput(); return }
        if (!SpeechRecognizer.isRecognitionAvailable(context)) return
        deferVoiceAutoSend = deferAutoSend
        val base = input
        voiceInputBase = base
        val recognizer = SpeechRecognizer.createSpeechRecognizer(context)
        speechRecognizer = recognizer
        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { _isListening.value = true }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {
                // SpeechRecognizer reports roughly -2..10 dB; fold that onto 0..1 for the waveform.
                _voiceLevel.value = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
            }
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() { _isListening.value = false }
            override fun onError(error: Int) {
                _isListening.value = false
                recognizer.destroy(); speechRecognizer = null
            }
            override fun onPartialResults(partialResults: Bundle?) {
                partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                    ?.takeIf { it.isNotBlank() }
                    ?.let { input = if (base.isBlank()) it else "$base $it" }
            }
            override fun onResults(results: Bundle?) {
                _isListening.value = false
                recognizer.destroy(); speechRecognizer = null
                val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (!text.isNullOrBlank()) {
                    input = if (base.isBlank()) text else "$base $text"
                    // Web parity: auto-send once recognition completes — unless the full-screen
                    // listening UI owns this turn, in which case its own send button does.
                    if (!deferVoiceAutoSend) onSend()
                }
            }
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        _isListening.value = true // optimistic instant feedback (web parity)
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, speechLocaleTag)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        }
        runCatching { recognizer.startListening(intent) }.onFailure { _isListening.value = false }
    }

    /** Stops/cancels in-app voice input and clears the listening state. */
    fun stopVoiceInput() {
        speechRecognizer?.let { runCatching { it.stopListening() }; runCatching { it.destroy() } }
        speechRecognizer = null
        _isListening.value = false
        _voiceLevel.value = 0f
        deferVoiceAutoSend = false
    }

    /**
     * The listening screen's cancel: stops recognition AND restores the draft to what it was
     * before listening began, so a half-recognised sentence does not stay in the composer as if
     * the user had typed it.
     */
    fun cancelVoiceInput() {
        val base = voiceInputBase
        stopVoiceInput()
        if (base != null) input = base
        voiceInputBase = null
    }

    /** One file the picker returned: where it is, and what the system says of its type, name and size (any of them may be missing). */
    class PickedFile(val uri: Uri, val mime: String?, val name: String?, val sizeBytes: Long?)

    /**
     * 29/11 (web parity and iOS `attachFiles`: «Thêm ảnh & tệp», several files at once): each picked file goes through the web's checks in turn.
     * A plain text file is read into the message box; a picture is shrunk to a JPEG within the server's bounds; a PDF, Word or Excel file goes
     * through the type and size check. [attachmentRoom] then says whether it still fits beside the files already chosen (5 pictures, 3 documents,
     * 3 MB together). A refused file says why (the web's words) and stages nothing; the others still go in.
     */
    fun onFilesPicked(files: List<PickedFile>) {
        viewModelScope.launch {
            // At most 12 looked at (the web's `attachableList`).
            for (file in files.take(AttachLimits.MAX_PICKED_AT_ONCE)) attachOne(file)
        }
    }

    private fun refuse(res: Int) { attachError = stringProvider.get(res) }

    private suspend fun attachOne(file: PickedFile) {
        val name = file.name.orEmpty()
        val resolver = context.contentResolver
        if (ChatTextFile.isTextFile(name)) {
            val bytes = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { AttachmentPreparer.readBytes(resolver, file.uri, ChatTextFile.MAX_READ_BYTES.toLong()) }
            if (bytes == null) { refuse(R.string.chat_attach_text_unreadable); return }
            val room = ChatTextFile.MESSAGE_LIMIT - ChatTextFile.RESERVED_FOR_TYPING - input.length
            when (val read = ChatTextFile.read(bytes, name, room)) {
                ChatTextFile.Result.Unreadable -> refuse(R.string.chat_attach_text_unreadable)
                ChatTextFile.Result.NoRoom -> refuse(R.string.chat_attach_text_no_room)
                is ChatTextFile.Result.Ok -> {
                    input += read.block
                    attachError = if (read.truncated) stringProvider.get(R.string.chat_attach_text_truncated) else null
                }
            }
            return
        }
        val mime = AttachLimits.normalizedMime(file.mime ?: resolver.getType(file.uri), name)
        // A picture (any format the system reads: HEIC, BMP, …) becomes a JPEG within the server's bounds, like a library photo.
        if (mime.startsWith("image/")) {
            val jpeg = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                AttachmentPreparer.readBytes(resolver, file.uri, MAX_PICTURE_BYTES)?.let { AttachmentPreparer.jpegForSending(it) }
            }
            if (jpeg == null) { refuse(R.string.chat_attach_unsupported); return }
            stage(AttachKind.Image, name = "", mime = "image/jpeg", bytes = jpeg, uri = file.uri)
            return
        }
        val verdict = attachmentCheck(mime, file.sizeBytes, name)
        val kind = (verdict as? AttachVerdict.Ok)?.kind
        if (kind == null) { refuse(verdict.errorRes ?: R.string.chat_attach_unsupported); return }
        val bytes = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { AttachmentPreparer.readBytes(resolver, file.uri, AttachLimits.DOCUMENT_BYTES) }
        if (bytes == null) { refuse(R.string.chat_attach_read_failed); return }
        // A provider that reported no size is measured from what was read.
        if (bytes.size > AttachLimits.DOCUMENT_BYTES) { refuse(R.string.chat_attach_pdf_too_large); return }
        stage(kind, name, mime, bytes, file.uri)
    }

    private fun stage(kind: AttachKind, name: String, mime: String, bytes: ByteArray, uri: Uri?) {
        attachmentRoom(stagedAttachments, kind, bytes.size.toLong())?.let { refusal ->
            refuse(refusal.errorRes ?: R.string.chat_attach_too_big)
            return
        }
        attachError = null
        stagedAttachments = stagedAttachments + ChatAttachment(id = java.util.UUID.randomUUID().toString(), kind = kind, name = name, mime = mime, bytes = bytes, uri = uri)
    }

    /** The preview card's ×: takes that one file off (the others stay). */
    fun onRemoveAttachment(id: String) { stagedAttachments = stagedAttachments.filterNot { it.id == id }; attachError = null }

    /** Takes every chosen file off. */
    fun onClearAttachments() { stagedAttachments = emptyList(); attachError = null }

    /** Why the last pick was refused, or null. */
    var attachError by mutableStateOf<String?>(null)
        private set

    fun onSend() {
        val text = input.trim()
        val files = stagedAttachments
        // Staged files are a question by themselves (the web sends them with an empty box).
        if (text.isEmpty() && files.isEmpty()) return
        // the text send is locked while a reply streams, but the voice screen and the recognizer's auto-send come here too: sending now
        // would cancel the reply with nothing kept; the transcript stays in the field to send once the reply is done
        if (_isAssistantResponding.value) return
        sendUserMessage(text, files)
        stagedAttachments = emptyList()
        attachError = null
    }

    fun onMoodSelected(mood: MoodChip) = sendUserMessage(mood.prompt)

    /**
     * The 18+ screen said "eligible" (it already stored the guest's declaration, or PATCHed the
     * account's date of birth): drop the refusal bubble and re-send the interrupted turn.
     */
    fun onAgeConfirmed() {
        val current = _messages.value
        val lastAssistantIndex = current.indexOfLast { it.role == TappyChatRole.Assistant }
        val history = if (lastAssistantIndex != -1 && current[lastAssistantIndex].isError) current.take(lastAssistantIndex) else current
        _messages.value = history
        if (history.lastOrNull()?.role == TappyChatRole.User) streamAssistantReply(history)
    }

    /** The AI consent sheet was agreed to (the server has recorded it): the refusal bubble goes and the waiting turn is sent again. */
    fun onAiConsentGranted() = onAgeConfirmed()

    /**
     * The sheet was answered "Don't allow": nothing is sent. The refusal bubble says so (and keeps its "Review and decide" button),
     * and no stream is started.
     */
    fun onAiConsentDeclined() {
        _messages.update { msgs ->
            val i = msgs.indexOfLast { it.role == TappyChatRole.Assistant }
            if (i == -1 || !msgs[i].isError || msgs[i].errorAction != ChatErrorAction.AllowAi) msgs
            else msgs.toMutableList().also { it[i] = msgs[i].copy(text = stringProvider.get(R.string.ai_consent_refusal)) }
        }
    }

    fun onQuickPromptSelected(prompt: String) = sendUserMessage(prompt)

    fun onFollowupSelected(followup: String) = sendUserMessage(followup)

    fun onStop() {
        // A6 (02/11): what already arrived stays as the reply (web useChat keeps the streamed text on stop). Read before the cancel; null
        // once the reply was built (both run on the main thread, so the finished reply and this one never both land).
        val partial = currentReply?.toString().orEmpty()
        currentReply = null
        respondingJob?.cancel()
        respondingJob = null
        _isAssistantResponding.value = false
        partialReplyMessage(nextId++, partial, interrupted = false, currentAnnotations)?.let { kept ->
            _messages.update { it + kept }
            viewModelScope.launch { persistConversation() }
        }
        currentAnnotations = null
    }

    /**
     * Regenerates the last assistant reply — mirrors the web's `reload()` (Vercel AI SDK):
     * drops the last assistant message and re-sends the same history (ending in the same last
     * user message) to get a fresh reply in its place, rather than appending a second one.
     * Only ever called for the last assistant message (the composer/action bar gates this).
     */
    fun onRegenerate() {
        val current = _messages.value
        val lastAssistantIndex = current.indexOfLast { it.role == TappyChatRole.Assistant }
        if (lastAssistantIndex == -1) return
        val historyWithoutReply = current.take(lastAssistantIndex)
        _messages.value = historyWithoutReply
        streamAssistantReply(historyWithoutReply)
    }

    /** Toggles on-device read-aloud for message [id] — stops if [id] is already speaking
     *  (matching the web's single-speaker toggle), else stops any other message and starts
     *  this one. No-ops if the device has no working TTS engine. */
    fun onToggleSpeak(id: Long, text: String) {
        if (textToSpeech == null || !ttsAvailable) return
        if (speakingMessageId == id) { stopTtsPlayback(); return }
        // Start fresh on a new message (reset the scrubber; keep no residual speed).
        speakingMessageId = id
        ttsText = text
        ttsSpeed = 1f
        ttsProgress = 0f
        ttsElapsedSec = 0
        ttsTotalSec = (text.length.coerceAtLeast(1) / (TTS_CPS * ttsSpeed)).toInt()
        ttsError = null

        // The reply's language comes from the backend, never from a local guess — see
        // [VoiceLanguageRepository]. Asked ONCE per playback: speakFromOffset() is also used by
        // resume/skip/speed, and re-asking on every scrub would spend a request per drag.
        viewModelScope.launch {
            when (val decided = voiceLanguageRepository.messageLanguage(text)) {
                is MessageLanguage.Speakable -> {
                    // The user may have pressed stop, or started another message, while we waited.
                    if (speakingMessageId != id) return@launch
                    ttsLocaleTag = decided.localeTag
                    speakFromOffset(0)
                }
                MessageLanguage.NotSpeakable -> {
                    ttsError = stringProvider.get(R.string.chat_tts_language_unsupported)
                    stopTtsPlayback()
                }
                MessageLanguage.Failed -> {
                    ttsError = stringProvider.get(R.string.chat_tts_language_failed)
                    stopTtsPlayback()
                }
            }
        }
    }

    /** (Re)speak [ttsText] from [offset] chars in, at the current [ttsSpeed]. Backs resume/skip/speed. */
    private fun speakFromOffset(offset: Int) {
        val tts = textToSpeech ?: return
        ttsBaseOffset = offset.coerceIn(0, ttsText.length)
        ttsCurrentOffset = ttsBaseOffset
        ttsIsPaused = false
        tts.setSpeechRate(ttsSpeed)
        // The MESSAGE language decided by the backend — not [speechLocaleTag], which is the APP
        // language and belongs to voice input. An English-mode user receiving a Vietnamese reply
        // hears Vietnamese. Null means nothing decided it, so refuse rather than guess.
        val tag = ttsLocaleTag ?: run {
            stopTtsPlayback()
            return
        }
        tts.language = Locale.forLanguageTag(tag)
        val remainder = ttsText.substring(ttsBaseOffset)
        tts.speak(remainder, TextToSpeech.QUEUE_FLUSH, null, "chat-utterance-$speakingMessageId")
    }

    /** Fully stops read-aloud and hides the player (natural finish, Stop tap, or error). */
    private fun stopTtsPlayback() {
        ttsIntentionalStop = false
        textToSpeech?.stop()
        speakingMessageId = null
        ttsIsPaused = false
        ttsProgress = 0f
    }

    /** Player Stop/close — same as tapping the speaking message's read-aloud again. */
    fun onStopSpeak() = stopTtsPlayback()

    /** Player play/pause. Pause = stop but keep the offset; play = resume from that offset. */
    fun onTtsPauseResume() {
        if (speakingMessageId == null) return
        if (ttsIsPaused) {
            speakFromOffset(ttsCurrentOffset)
        } else {
            ttsIntentionalStop = true
            textToSpeech?.stop()
            ttsIsPaused = true
        }
    }

    /** Skip [seconds] (±) — jump the char offset by seconds×CPS×speed and re-speak from there. */
    fun onTtsSkip(seconds: Int) {
        if (speakingMessageId == null) return
        val delta = (seconds * TTS_CPS * ttsSpeed).toInt()
        val target = (ttsCurrentOffset + delta).coerceIn(0, ttsText.length)
        if (target >= ttsText.length) { stopTtsPlayback(); return }
        ttsIntentionalStop = true
        speakFromOffset(target)
    }

    /** Cycle read-aloud speed 1× → 1.5× → 2× → 1× (web parity), re-speaking from the current spot. */
    fun onTtsCycleSpeed() {
        if (speakingMessageId == null) return
        ttsSpeed = when (ttsSpeed) {
            1f -> 1.5f
            1.5f -> 2f
            else -> 1f
        }
        if (!ttsIsPaused) {
            ttsIntentionalStop = true
            speakFromOffset(ttsCurrentOffset)
        }
    }

    /** Saves a place to favorites (web SavePlaceButton / FavoriteToggle). Returns true on success. */
    suspend fun addFavorite(placeId: String, placeName: String, placeAddress: String, placeType: String): Boolean =
        mapsRepository.addFavorite(placeId, placeName, placeAddress, placeType) is NetworkResult.Success

    /** Removes a favorite place by id. Returns true on success. */
    suspend fun removeFavorite(placeId: String): Boolean =
        mapsRepository.removeFavorite(placeId) is NetworkResult.Success

    /**
     * A Commerce Link was drawn / followed (CCP event 6, web `reportCommerceHandoff`). The card has
     * already fired the merchant intent; this only reports the opaque ids and the analytics event.
     */
    fun onCommerceActionRendered(commerce: LiveCommerceFacts) = commerceHandoffReporter.rendered(commerce)
    fun onCommerceHandoff(commerce: LiveCommerceFacts, opened: Boolean) = commerceHandoffReporter.tapped(commerce, opened)

    /**
     * recommendation_click (RUNBOOK §3.19) — the user tapped a recommended place / product card.
     * The vertical only (the per-place `domain`, or the chat category when a card carries none);
     * never the place or product.
     */
    fun onRecommendationClick(domain: String) {
        analytics.track("recommendation_click", mapOf("domain" to domain.ifBlank { category.name.lowercase() }))
    }

    /**
     * shopping_search_click — a tap on a shopping offer's "Xem/Tìm trên …" search-redirect
     * link (a demand signal while real buy buttons are sparse). Separate from affiliate_click.
     * [platform] is the marketplace enum only (see sellerPlatform); the seller string, product
     * name and URL are never sent.
     */
    fun onShoppingSearchClick(platform: String) {
        analytics.track("shopping_search_click", mapOf("domain" to "shopping", "platform" to platform))
    }

    private fun sendUserMessage(text: String, attachments: List<ChatAttachment> = emptyList()) {
        _messages.update { it + ChatMessage(id = nextId++, role = TappyChatRole.User, text = text, attachments = attachments) }
        input = ""
        streamAssistantReply(_messages.value)
    }

    private fun streamAssistantReply(history: List<ChatMessage>) {
        respondingJob?.cancel()
        // Explicitly reset before the new job starts so any in-flight finally{} from the
        // cancelled job can't race with the new job's true state.
        _isAssistantResponding.value = false
        respondingJob = viewModelScope.launch {
            _isAssistantResponding.value = true
            _streamCut.value = false
            _deepResetOn.value = null
            _streamingText.value = ""
            _streamingHint.value = null
            _streamingPlaces.value = null

            val reply = StringBuilder()
            currentReply = reply
            val annotations = TurnAnnotations()
            currentAnnotations = annotations
            try {
                // The turn's LIVE place decision, if the stream carried one. It arrives on its own
                // `8:` frame, usually before the prose finishes, and is held here until the message
                // is built — it is never appended to the text, which is why it cannot leak into the
                // reply, into TTS, or into what gets persisted.
                var livePlaces: PlacesLiveView? = null
                // A3: the one-brain turn's live annotations, kept on the reply when it is built (never in its text)
                var research: ResearchStatus? = null
                var charts: List<ResearchChart> = emptyList()
                var docMedia: List<DocMediaItem> = emptyList()
                // 02/12: the raw frames kept to be saved with the reply (AnswerMedia)
                var placesRaw: kotlinx.serialization.json.JsonObject? = null
                var subjectImagesRaw: kotlinx.serialization.json.JsonObject? = null
                var turnStatus: String? = null
                var presentation: com.tappyai.app.chat.data.PresentationFrame? = null
                var safetyCards: List<com.tappyai.app.chat.data.EmergencyCardItem> = emptyList()
                var serverSaidProgress = false
                var lastParseAt = 0L
                val turnMode = _mode.value
                var modeSpent = false
                chatRepository.streamReply(history, chatSessionId, turnMode).collect { event ->
                    // web (onResponse): Deep Research is for one question, spent once the request was ACCEPTED - a refused or dropped
                    // request keeps it, so "try again" is the same question
                    if (!modeSpent) {
                        modeSpent = true
                        _mode.value = turnMode.afterSend()
                    }
                    val token = when (event) {
                        is ChatStreamEvent.Text -> event.delta
                        // The last place frame is the turn's view (the preliminary set is replaced
                        // by the decision); both are shown live as they arrive.
                        is ChatStreamEvent.Places -> { livePlaces = event.view; placesRaw = event.raw; _streamingPlaces.value = event.view; return@collect }
                        is ChatStreamEvent.SubjectImages -> { subjectImagesRaw = event.raw; return@collect }
                        is ChatStreamEvent.Progress -> { serverSaidProgress = true; _streamingHint.value = event.text; return@collect }
                        // Last event of a reply that closed without `d:`/`3:`: the half answer stays, with an «answer again» notice.
                        ChatStreamEvent.Cut -> { _streamCut.value = true; return@collect }
                        is ChatStreamEvent.Research -> { research = event.status; annotations.research = event.status; _streamingResearch.value = event.status; return@collect }
                        is ChatStreamEvent.Charts -> { charts = event.charts; annotations.charts = event.charts; return@collect }
                        is ChatStreamEvent.DocMedia -> { docMedia = event.items; annotations.docMedia = event.items; return@collect }
                        is ChatStreamEvent.TurnStatus -> { turnStatus = event.status; return@collect }
                        // the last presentation frame is the turn's declared blocks (the web reads the last one too)
                        is ChatStreamEvent.Presentation -> { presentation = event.frame; return@collect }
                        // the emergency hotlines: held on the reply (never in its text), drawn as a card with dial buttons
                        is ChatStreamEvent.Safety -> { safetyCards = event.cards; return@collect }
                        is ChatStreamEvent.DeepReset -> { _deepResetOn.value = event.date; return@collect }
                        // Web parity (TOOL_HINTS): say which tool runs; the server's own progress line, when it sent one, wins.
                        is ChatStreamEvent.ToolCall -> { toolHint(event.name)?.takeIf { !serverSaidProgress }?.let { _streamingHint.value = it }; return@collect }
                        is ChatStreamEvent.ToolResult -> return@collect
                    }
                    reply.append(token)
                    // Surface the running text with structured blocks stripped but image markdown
                    // RETAINED — the UI segments it live, so each recommendation's photos render
                    // inline at their position during the stream (web parity: formatMessage runs
                    // on the accumulated stream every frame; images are never deferred to the end).
                    // A7: at most every 50 ms or at a line break - a long report re-read the whole text on every token.
                    val now = System.currentTimeMillis()
                    if (reparseDue(lastParseAt, now, token)) {
                        lastParseAt = now
                        _streamingText.value = ChatResponseParser.parse(reply.toString()).streamText
                    }
                }
                // the last tokens since the last re-read are on screen until the reply below replaces the live text
                _streamingText.value = ChatResponseParser.parse(reply.toString()).streamText

                // Parse the structured blocks the model may append (plan/CTA/followups) and strip
                // them from the visible text — web parity (see ChatResponseParser). Follow-ups are the
                // reply's own; A7 (02/11) dropped the app's per-domain fallback chips (web has none).
                // UAT3: one reply, not two — a reply that streamed the same answer twice is kept as
                // its last version, on screen AND in what is saved (ReplyRepeat, web parity).
                currentReply = null // built below: Stop no longer keeps a partial copy
                currentAnnotations = null
                val finalReply = ReplyRepeat.cleanRepeats(reply.toString())
                val parsed = ChatResponseParser.parse(finalReply)
                val followups = parsed.followups
                _messages.update { msgs ->
                    msgs + ChatMessage(
                        id = nextId++,
                        role = TappyChatRole.Assistant,
                        text = parsed.text,
                        plan = parsed.plan,
                        planJson = parsed.planJson,
                        ctaButtons = parsed.ctaButtons,
                        segments = parsed.segments,
                        followups = followups,
                        ask = parsed.ask,
                        mediaBlocks = parsed.mediaBlocks,
                        // D1 — the decision the block carries, which Android used to discard.
                        shopping = parsed.shopping,
                        places = parsed.places,
                        livePlaces = livePlaces,
                        // Share parity (V3): the same `8:` decision projected for the share sheet.
                        placesView = livePlaces?.toShareView(),
                        // What gets SAVED. See [ChatMessage.raw]: the stripped text cannot rebuild
                        // a card, so the unstripped reply is carried alongside it.
                        raw = finalReply,
                        research = research,
                        charts = charts,
                        docMedia = docMedia,
                        media = AnswerMedia.forLive(docMedia, subjectImagesRaw, placesRaw, placesFinal = livePlaces?.preliminary == false),
                        turnStatus = turnStatus,
                        presentation = presentation,
                        safetyCards = safetyCards,
                    )
                }
                // The reply is final: the live bubble, its research card and the Stop button go now. Saving is a network call that must
                // not keep them on screen (a second copy of the reply, a locked input) nor be cancelled by Stop - it runs on its own.
                _isAssistantResponding.value = false
                _streamingText.value = ""
                _streamingHint.value = null
                _streamingPlaces.value = null
                _streamingResearch.value = null
                viewModelScope.launch { persistConversation() }
                // chat_response (RUNBOOK §3.19) — one hit per completed AI answer; feature
                // is the domain enum (matches web's `feature`), never the reply text.
                analytics.track("chat_response", mapOf("feature" to category.name.lowercase()))
            } catch (e: CancellationException) {
                // User tapped Stop — suppress the indicator via onStop(); just rethrow.
                throw e
            } catch (e: ChatException) {
                // A refusal with a remedy renders as a bubble the user can act on (never a dead
                // error line): sign in, or declare 18+ on this device. Everything else keeps the
                // server's sentence as before.
                val action = when (e) {
                    is ChatException.AuthRequired, is ChatException.AnonLimitReached -> ChatErrorAction.SignIn
                    is ChatException.AgeDeclarationRequired -> ChatErrorAction.DeclareAge
                    // 403 ai_consent_required: the consent sheet opens; "agree" sends this turn again, "no" sends nothing.
                    is ChatException.AiConsentRequired -> ChatErrorAction.AllowAi
                    // A signed-in account with no date of birth: the same 18+ screen (web /age-check).
                    is ChatException.AgeGate -> if (e.code == "age_verification_required") ChatErrorAction.VerifyAge else null
                    else -> null
                }
                // A6: the turn failed after text (a `3:` frame) - what arrived stays, marked interrupted (web), instead of an error bubble
                if (keepInterrupted(reply)) return@launch
                _messages.update { msgs ->
                    msgs + ChatMessage(
                        id = nextId++,
                        role = TappyChatRole.Assistant,
                        text = if (e is ChatException.AiConsentRequired) stringProvider.get(R.string.ai_consent_chat_needed)
                        else e.message?.takeIf { it.isNotBlank() } ?: stringProvider.get(R.string.chat_error_generic),
                        isError = true,
                        errorAction = action,
                    )
                }
            } catch (e: Exception) {
                logger.e(TAG, "Chat stream failed", e)
                // A6: the connection dropped after text - the same: what arrived stays, marked interrupted
                if (keepInterrupted(reply)) return@launch
                _messages.update { msgs ->
                    msgs + ChatMessage(
                        id = nextId++,
                        role = TappyChatRole.Assistant,
                        text = stringProvider.get(
                            // Phone online + the call failed = the server did not answer, not "no internet".
                            if (com.tappyai.core.network.NetworkAvailability.isOnline()) R.string.network_error_server_unreachable
                            else R.string.chat_error_connection,
                        ),
                        isError = true,
                    )
                }
            } finally {
                _isAssistantResponding.value = false
                _streamingText.value = ""
                _streamingHint.value = null
                _streamingPlaces.value = null
                _streamingResearch.value = null
                if (currentReply === reply) currentReply = null
                if (currentAnnotations === annotations) currentAnnotations = null
            }
        }
    }

    /** A6: the reply that failed after text, kept and marked interrupted; false when nothing arrived (the caller shows its error bubble). */
    private suspend fun keepInterrupted(reply: StringBuilder): Boolean {
        val kept = partialReplyMessage(nextId++, reply.toString(), interrupted = true, currentAnnotations) ?: return false
        _messages.update { it + kept }
        viewModelScope.launch { persistConversation() }
        return true
    }

    /** What a tool call means to the person (the web's TOOL_HINTS, same tools and words); an unmapped tool keeps the current hint. */
    private fun toolHint(name: String): String? = when (name) {
        "search_places" -> R.string.chat_tool_search_places
        "search_products" -> R.string.chat_tool_search_products
        "get_weather", "get_weather_forecast" -> R.string.chat_tool_weather
        "get_gold_price" -> R.string.chat_tool_gold
        "get_flight_prices" -> R.string.chat_tool_flights
        "get_hotel_prices" -> R.string.chat_tool_hotels
        "get_transport_options" -> R.string.chat_tool_transport
        "get_news" -> R.string.chat_tool_news
        "web_search" -> R.string.chat_tool_web_search
        "save_price_watch" -> R.string.chat_tool_price_watch
        else -> null
    }?.let(stringProvider::get)

    /**
     * The message's index in the **persisted** `messages` array — which is what
     * `/api/message-feedback`'s `messageIndex` refers to. Error bubbles are stripped before saving
     * (see [persistConversation]), so this counts position among non-error messages rather than
     * using the raw list index: after any failed turn the two diverge, and using the raw index
     * would attach feedback to the wrong message server-side. The web has no such skew (it never
     * stores error turns at all), so this arithmetic is what keeps the two clients equivalent.
     * Null for an error bubble itself, which is never persisted and so can't carry feedback.
     */
    private fun persistedIndexOf(messageId: Long): Int? {
        var index = 0
        for (message in _messages.value) {
            if (message.isError) continue
            if (message.id == messageId) return index
            index++
        }
        return null
    }

    /**
     * Toggles like/dislike on a message — same rules as the web's `handleLike`/`handleDislike`:
     * tapping the active one clears it (DELETE); tapping the other switches, clearing the opposite
     * first (DELETE) before recording the new one (POST), since they're mutually exclusive.
     *
     * The optimistic UI flip happens even with no [conversationId] (an unsaved chat), exactly as
     * the web does — its `saveFeedback` early-returns on `!conversationId` while its `setLiked` has
     * already run. In practice the id exists by now: the first save completes when the reply does,
     * and the action bar only renders on a finished reply.
     */
    fun onToggleFeedback(messageId: Long, type: MessageFeedback) {
        val previous = _feedback.value[messageId]
        val isClearing = previous == type
        _feedback.update { current ->
            if (isClearing) current - messageId else current + (messageId to type)
        }

        val id = conversationId ?: return
        val index = persistedIndexOf(messageId) ?: return
        viewModelScope.launch {
            if (isClearing) {
                messageFeedbackRepository.deleteFeedback(id, index, type)
            } else {
                // Clear the opposite thumb server-side too, or the row would keep both.
                previous?.let { messageFeedbackRepository.deleteFeedback(id, index, it) }
                messageFeedbackRepository.saveFeedback(id, index, type)
            }
        }
    }

    // ── G1 share-out: a turn → public result page (parity with the web's SharePreviewDialog) ──

    private val _sharePublic = MutableStateFlow<SharePublicState>(SharePublicState.Idle)
    val sharePublic: StateFlow<SharePublicState> = _sharePublic.asStateFlow()

    /** The share language: the app's language, which is also what the server would infer. */
    private val shareLocale: String
        get() = if (languageManager.current == AppLanguage.English) "en" else "vi"

    /**
     * Opens the preview for a finished, PERSISTED assistant turn. Returns false when the turn
     * cannot be shared publicly yet (unsaved chat or an error bubble) so the caller falls back to
     * the plain-text share — the same branch the web takes on `!conversationId`.
     */
    fun onSharePublic(messageId: Long): Boolean {
        val id = conversationId ?: return false
        val index = persistedIndexOf(messageId) ?: return false
        _sharePublic.value = SharePublicState.Loading
        shareJob?.cancel()
        shareJob = viewModelScope.launch {
            _sharePublic.value = when (val outcome = sharedResultRepository.preview(id, index, shareLocale)) {
                is ShareOutcome.Success -> SharePublicState.Preview(id, index, outcome.data, outcome.data.title)
                else -> SharePublicState.Failed(outcome.toFailure())
            }
        }
        return true
    }

    fun onSharePublicTitleChange(title: String) {
        val current = _sharePublic.value as? SharePublicState.Preview ?: return
        _sharePublic.value = current.copy(title = title.take(120))
    }

    fun onConfirmSharePublic() {
        val current = _sharePublic.value as? SharePublicState.Preview ?: return
        _sharePublic.value = SharePublicState.Publishing
        shareJob?.cancel()
        shareJob = viewModelScope.launch {
            _sharePublic.value = when (val outcome = sharedResultRepository.publish(current.conversationId, current.messageIndex, current.title, shareLocale)) {
                is ShareOutcome.Success -> SharePublicState.Published(outcome.data)
                else -> SharePublicState.Failed(outcome.toFailure())
            }
        }
    }

    // The pending preview/publish call: closing the dialog cancels it, so its answer cannot reopen the dialog.
    private var shareJob: Job? = null

    fun onDismissSharePublic() {
        shareJob?.cancel()
        shareJob = null
        _sharePublic.value = SharePublicState.Idle
    }

    private fun ShareOutcome<*>.toFailure(): SharePublicFailure = when (this) {
        is ShareOutcome.AccountRequired -> SharePublicFailure.AccountRequired
        is ShareOutcome.RateLimited -> SharePublicFailure.RateLimited
        is ShareOutcome.NotShareable -> SharePublicFailure.NotShareable
        else -> SharePublicFailure.Network
    }

    /** Reports a message — matches the web's `saveFeedback('report', 'user_reported')`; one-way,
     *  no un-report affordance on either platform. */
    fun onReportMessage(messageId: Long) {
        if (messageId in _reportedMessageIds.value) return
        _reportedMessageIds.update { it + messageId }

        val id = conversationId ?: return
        val index = persistedIndexOf(messageId) ?: return
        viewModelScope.launch {
            messageFeedbackRepository.saveFeedback(id, index, MessageFeedback.Report, REPORT_REASON)
            // report_submitted (F-031 / RUNBOOK §3.19) — the fixed reason enum only,
            // never the reported message id, author or text.
            analytics.track("report_submitted", mapOf("reason" to REPORT_REASON))
        }
    }

    /**
     * Saves the conversation after a reply completes — the web fires the identical save from
     * `useChat`'s `onFinish` (`src/components/ChatInterface.tsx`), so the two clients write on the
     * same trigger. First save POSTs and captures the new id; every later one PUTs that id.
     *
     * Best-effort by design, matching the web (its `handleSave` only `console.error`s a failure):
     * a save failure must never surface an error bubble over a reply the user did receive, and the
     * next reply retries the whole array anyway since each save sends full state, not a delta.
     * Error bubbles are filtered out — they're a UI artifact the web has no equivalent of (it
     * surfaces failures via `useChat`'s `error`, never as a stored message), so persisting them
     * would corrupt both the history list and any later resume of this conversation.
     */
    // One save at a time: the first save of a chat creates the conversation and sets conversationId; a second one that started before it
    // answered would create a duplicate. The messages are read inside the lock, so a save always writes the latest list.
    private val persistLock = Mutex()

    /** 30/11: the reference of each live picture already uploaded, by [ChatAttachment.id] (so a later save uploads nothing again), and those the server refused for good (never retried). */
    private val uploadedPictures = mutableMapOf<String, com.tappyai.app.history.SavedAttachment>()
    private val refusedPictures = mutableSetOf<String>()

    private suspend fun persistConversation() = persistLock.withLock {
        persistLocked()
    }

    private suspend fun persistLocked() {
        val live = _messages.value.filterNot { it.isError }
        // 30/11: every picture of a user turn that has no path yet goes up ONCE (a failure is not fatal: the text is saved as before and the
        // picture is tried again on the next save); a turn reopened from the history sends its old paths again, or the server would drop them.
        for (message in live) {
            if (message.role != TappyChatRole.User) continue
            for (file in message.attachments) {
                if (!SavedAttachments.needsUpload(file, uploadedPictures, refusedPictures)) continue
                when (val outcome = chatMediaRepository.upload(file.bytes, file.name)) {
                    is MediaUploadOutcome.Uploaded -> uploadedPictures[file.id] = outcome.ref
                    is MediaUploadOutcome.Failed -> {
                        logger.w(TAG, "Picture upload failed: ${outcome.failure}")
                        if (SavedAttachments.refusedForGood(outcome.failure)) refusedPictures += file.id
                        // a rate limit: the rest of this save would meet the same, so the pictures wait for the next save
                        if (outcome.failure == MediaUploadFailure.RateLimit) break
                    }
                }
            }
        }
        val stored = live
            // 🚨 `raw`, NOT `text`. `text` has had every structured block decoded and REMOVED, so
            // saving it threw away the plan, the CTA buttons and the shopping decision — the
            // reopened conversation could never show them again because the data was gone from
            // storage, not merely undecoded. Web and iOS both save the unstripped content for this
            // exact reason. `ifBlank` covers user turns, which have no raw form and need none.
            // A question that was only files is saved as the words naming them (29/11, iOS `saved(from:)`), so it is not an empty message.
            .map {
                StoredChatMessage(
                    role = if (it.role == TappyChatRole.User) "user" else "assistant",
                    content = it.raw.ifBlank { it.text.ifBlank { if (it.attachments.isNotEmpty()) attachmentNote(it.attachments) else "" } },
                    // 30/11: a user turn's pictures as references (path only). Every turn that has pictures sends them, the reopened ones too.
                    attachments = if (it.role == TappyChatRole.User) SavedAttachments.refsForTurn(it.savedAttachments, it.attachments, uploadedPictures) else emptyList(),
                )
            }
        if (stored.isEmpty()) return

        // 02/12 (web applyMediaBudget): the pictures and place cards of the assistant replies go with the save, the OLD ones too (a save replaces the whole row);
        // held to the server's caps (24 KB of pictures and 32 KB of place cards per reply, 256 KB in all) so media is never the reason a save is refused
        val textBytes = stored.sumOf { it.content.length + 32 }
        val fitted = AnswerMedia.budget(live.map { if (it.role == TappyChatRole.Assistant) it.media else emptyList() }, textBytes)
        val toSave = stored.mapIndexed { i, m -> m.copy(media = fitted[i]) }

        // Same title rule as the web: first message's text, capped at 50 chars.
        val title = stored.first().content.take(TITLE_MAX_CHARS).ifBlank { DEFAULT_TITLE }
        val id = conversationId
        if (id == null) {
            when (val result = chatHistoryRepository.createConversation(
                title = title,
                category = category.name.lowercase(),
                messages = toSave,
            )) {
                is NetworkResult.Success -> {
                    conversationId = result.data
                    // Reopening this chat from history later keeps the same chatSessionId (R14).
                    sessionIdStore.put(result.data, chatSessionId)
                }
                is NetworkResult.Error -> logger.w(TAG, "Conversation create failed: ${result.error}")
            }
        } else {
            when (val result = chatHistoryRepository.updateConversation(id = id, title = title, messages = toSave)) {
                is NetworkResult.Success -> Unit
                is NetworkResult.Error -> logger.w(TAG, "Conversation update failed: ${result.error}")
            }
        }
    }

    override fun onCleared() {
        textToSpeech?.stop()
        textToSpeech?.shutdown()
        textToSpeech = null
        speechRecognizer?.destroy()
        speechRecognizer = null
        super.onCleared()
    }

    private companion object {
        const val TAG = "ChatViewModel"
        /** The most of a picture read before it is shrunk (a phone photo is a few MB; this only stops a huge file being read whole). */
        const val MAX_PICTURE_BYTES = 30_000_000L
        /** Read-aloud chars-per-second estimate — matches the web useTTS `CPS = 13` for progress/skip. */
        const val TTS_CPS = 13f
        /** Matches the web's `all[0]?.content?.slice(0, 50)` title rule. */
        const val TITLE_MAX_CHARS = 50
        /** Matches the web's `|| 'Chat'` fallback for a blank first message. */
        const val DEFAULT_TITLE = "Chat"
        /** The web sends this exact literal as the report's `reason`. */
        const val REPORT_REASON = "user_reported"
    }
}

/** The share-out flow, mirrored from the web dialog's stages: loading → preview → publishing → published. */
sealed interface SharePublicState {
    data object Idle : SharePublicState
    data object Loading : SharePublicState
    data class Preview(val conversationId: String, val messageIndex: Int, val preview: SharePreview, val title: String) : SharePublicState
    data object Publishing : SharePublicState
    data class Published(val share: PublishedShare) : SharePublicState
    data class Failed(val reason: SharePublicFailure) : SharePublicState
}

enum class SharePublicFailure { AccountRequired, RateLimited, NotShareable, Network }
