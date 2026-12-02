package com.tappyai.app.chat

import android.app.Activity
import android.content.ActivityNotFoundException
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import android.net.Uri
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.StartOffset
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Mood
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.booleanResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.tappyai.app.R
import com.tappyai.core.designsystem.component.TappyButton
import com.tappyai.core.designsystem.component.TappyButtonSize
import com.tappyai.core.designsystem.component.TappyButtonVariant
import com.tappyai.core.designsystem.component.TappyChatBubble
import com.tappyai.core.designsystem.component.TappyChatRole
import com.tappyai.core.designsystem.component.TappyImage
import com.tappyai.core.designsystem.component.TappyLoadingIndicator
import com.tappyai.app.chat.reader.ReaderLinkScope
import com.tappyai.app.chat.report.ReportSummaryCard
import com.tappyai.core.designsystem.component.TappyMarkdown
import com.tappyai.core.designsystem.component.TappyTextField
import com.tappyai.core.designsystem.theme.TappyContainers
import com.tappyai.core.designsystem.theme.TappyShapes
import com.tappyai.core.designsystem.theme.TappySpacing
import com.tappyai.app.chat.data.DeepResetHeader
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.isActive
import java.util.Locale
import kotlin.math.ceil

@Composable
fun ChatScreen(
    viewModel: ChatViewModel = hiltViewModel(),
    /**
     * Reports whether the chat is currently IMMERSIVE — the full-screen listening UI owns the whole
     * viewport, so the shell that hosts this screen hides its own chrome (app bar, bottom nav)
     * while it is up. Always reset to false when this screen leaves composition.
     */
    onImmersiveChanged: (Boolean) -> Unit = {},
    /**
     * Opens the app's sign-in flow. An `auth_required` / `anon_limit_reached` refusal renders a
     * bubble with a TAPPABLE sign-in (owner decision 2026-09-17) instead of a dead error line.
     */
    onSignIn: () -> Unit = {},
    /** Opens the Plans screen (the "See the Pro plan" button under a Free answer). */
    onOpenMembership: () -> Unit = {},
) {
    // Location (UAT3, 2026-09-27 — see LocationPrompt): a send asks for coarse location at most ONCE
    // per install and the 📍 chip asks whenever it is missing. Granted → the repository sends the
    // last known position with every turn (ChatLocationSource); denied → the turn goes out anyway
    // and the server asks for the area in the chat. 🚨 While the system dialog is up, the send WAITS
    // — the action runs from the launcher callback — so the composer keeps its text and nothing typed
    // is lost; it used to send first and let the dialog cover the composer.
    val context = LocalContext.current
    var afterLocationPrompt by remember { mutableStateOf<(() -> Unit)?>(null) }
    val locationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        val action = afterLocationPrompt
        afterLocationPrompt = null
        action?.invoke()
    }
    val withLocationPrompt: (explicit: Boolean, action: () -> Unit) -> Unit = { explicit, action ->
        val has = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (LocationPrompt.shouldAsk(hasPermission = has, explicit = explicit, askedBefore = LocationPrompt.askedBefore(context))) {
            LocationPrompt.markAsked(context)
            afterLocationPrompt = action
            locationLauncher.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION))
        } else {
            action()
        }
    }
    // Lifecycle-aware: an AI reply streams a token at a time, and plain collectAsState() keeps
    // recomposing this (invisible) tree on every token while the app is backgrounded. Pausing at
    // STOPPED stops that churn; the ViewModel's own stream is unaffected either way.
    val messages by viewModel.messages.collectAsStateWithLifecycle()
    val publicShareEnabled by viewModel.publicShareEnabled.collectAsStateWithLifecycle()
    val showProNote by viewModel.showProNote.collectAsStateWithLifecycle()
    val isResponding by viewModel.isAssistantResponding.collectAsStateWithLifecycle()
    val chatMode by viewModel.mode.collectAsStateWithLifecycle()
    val menuModes by viewModel.menuModes.collectAsStateWithLifecycle()
    val streamCut by viewModel.streamCut.collectAsStateWithLifecycle()
    val deepResetOn by viewModel.deepResetOn.collectAsStateWithLifecycle()
    val streamingText by viewModel.streamingText.collectAsStateWithLifecycle()
    val streamingHint by viewModel.streamingHint.collectAsStateWithLifecycle()
    val streamingResearch by viewModel.streamingResearch.collectAsStateWithLifecycle()
    val streamingPlaces by viewModel.streamingPlaces.collectAsStateWithLifecycle()
    val sharePublic by viewModel.sharePublic.collectAsStateWithLifecycle()
    // G1 share-out dialog — rendered at the screen level so it survives list recomposition.
    SharePublicDialog(
        state = sharePublic,
        onTitleChange = viewModel::onSharePublicTitleChange,
        onConfirm = viewModel::onConfirmSharePublic,
        onDismiss = viewModel::onDismissSharePublic,
    )
    val isLoadingConversation by viewModel.isLoadingConversation.collectAsStateWithLifecycle()
    val speakingMessageId = viewModel.speakingMessageId
    val feedback by viewModel.feedback.collectAsStateWithLifecycle()
    val dynamicPrompts by viewModel.dynamicPrompts.collectAsStateWithLifecycle()
    val reportedMessageIds by viewModel.reportedMessageIds.collectAsStateWithLifecycle()
    val isListening by viewModel.isListening.collectAsStateWithLifecycle()
    val voiceLevel by viewModel.voiceLevel.collectAsStateWithLifecycle()

    // Keyed on the language the RESOURCES resolved to, so switching language reloads the welcome
    // prompts in the new one instead of leaving the old language's prompts on screen. See
    // [ChatViewModel.loadDynamicPrompts] — this used to run once in the ViewModel's init.
    // The composer chip and the decision card must ask for a price watch in the SAME words, or
    // the model sees two different requests for one feature. Read once, used by both.
    val pricePrefill = stringResource(R.string.chat_chip_price_watch_prefill)
    // Commerce actions (CCP) report their render and their tap through the ViewModel's reporter;
    // onCardTap fires the GA4 recommendation_click (the vertical only).
    val commerceCallbacks = remember(viewModel) {
        CommerceActionCallbacks(onRendered = viewModel::onCommerceActionRendered, onHandoff = viewModel::onCommerceHandoff, onCardTap = viewModel::onRecommendationClick, onSearchLinkTap = viewModel::onShoppingSearchClick)
    }
    val promptsInEnglish = booleanResource(R.bool.resources_are_english)
    LaunchedEffect(promptsInEnglish) { viewModel.loadDynamicPrompts(promptsInEnglish) }

    // Read-aloud problems surface through the app's existing Toast pattern (AccountEditScreen,
    // GroupDetailScreen, SoundDetailScreen all use it) rather than a second error system.
    //
    // The ViewModel has already turned the outcome into a localized sentence, so nothing technical
    // reaches the user: no status code, no provider, no endpoint. Stopping or cancelling playback
    // sets no error at all, so nothing appears — silence is the correct feedback for "you pressed
    // stop". Cleared immediately after showing, so rotating the device does not replay it.
    val ttsToastContext = LocalContext.current
    val ttsError = viewModel.ttsError
    LaunchedEffect(ttsError) {
        ttsError?.let { message ->
            Toast.makeText(ttsToastContext, message, Toast.LENGTH_LONG).show()
            viewModel.clearTtsError()
        }
    }

    // The listening screen replaces the whole chat while the mic is open. The shell is told so it
    // can drop its chrome, and told again — unconditionally — when this screen goes away, so a
    // navigation mid-listen cannot leave the shell stuck in immersive mode. Placed after the
    // effects above so a voice turn neither reloads the prompts nor drops a pending TTS toast.
    LaunchedEffect(isListening) { onImmersiveChanged(isListening) }
    DisposableEffect(Unit) { onDispose { onImmersiveChanged(false) } }
    if (isListening) {
        VoiceListeningScreen(
            transcript = viewModel.input,
            voiceLevel = voiceLevel,
            onCancel = viewModel::cancelVoiceInput,
            onSend = {
                viewModel.stopVoiceInput()
                viewModel.onSend()
            },
        )
        return
    }

    val listState = rememberLazyListState()
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    LaunchedEffect(messages.size, isResponding, streamCut) {
        // the "stream cut" card is the last item when the stream ended cut (it used to be left below the screen)
        val itemCount = messages.size + (if (isResponding) 1 else 0) + (if (streamCut && !isResponding) 1 else 0)
        if (itemCount > 0) listState.animateScrollToItem(itemCount - 1)
    }

    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
    Column(
        modifier = Modifier
            .widthIn(max = TappyContainers.content)
            .fillMaxWidth()
            .fillMaxHeight()
            .imePadding(),
    ) {
        if (isLoadingConversation) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                TappyLoadingIndicator()
            }
        } else if (messages.isEmpty() && !isResponding) {
            // 29/11 (iOS `ChatEmptyState`, web `HomeGreeting`): the mascot and ONE greeting line for the time the person has —
            // no mood buttons, no suggested questions (owner UAT 25/11). The name is read after the first paint; without it the line is said plainly.
            val greetingModel: ChatGreetingViewModel = hiltViewModel()
            val givenName by greetingModel.givenName.collectAsStateWithLifecycle()
            ChatEmptyState(
                greeting = ChatGreeting.line(english = promptsInEnglish, name = givenName),
                modifier = Modifier.weight(1f).fillMaxWidth(),
            )
        } else {
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(
                state = listState,
                // The rows are held to the screen's width: nothing in the list may ask for more (iOS ChatLayoutUITests; see ChatListWidthTest)
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(TappySpacing.xl),
                // Web parity: message list vertical rhythm is space-y-6 = 24px.
                verticalArrangement = Arrangement.spacedBy(TappySpacing.xxxl),
            ) {
                items(items = messages, key = { it.id }) { message ->
                    val isLast = message.id == messages.lastOrNull()?.id
                    when (message.role) {
                        // User bubbles slide up on entry (web: animate-slide-up). Assistant replies
                        // are NOT re-animated on commit — they take over the streaming row's exact
                        // position seamlessly (only the cursor drops + actions/CTA fade in).
                        TappyChatRole.User -> Column(modifier = Modifier.fillMaxWidth().messageAppear(), horizontalAlignment = Alignment.End) {
                            TappyChatBubble(role = TappyChatRole.User) {
                            Column(verticalArrangement = Arrangement.spacedBy(TappySpacing.xs)) {
                                // 29/11: every file of the question, in the order chosen — a picture as itself, a document as its icon and name
                                UserAttachments(message.attachments)
                                SavedPictures(message.savedAttachments)
                                if (message.text.isNotBlank()) Text(message.text)
                            }
                            }
                            // 01/11 (web UserMessageCopy): a copy button under every question the person sent, copying it exactly as typed
                            UserMessageCopyButton(message.text)
                        }
                        TappyChatRole.Assistant -> Row(
                            modifier = Modifier.fillMaxWidth(),
                            // iOS AssistantBubble: HStack(spacing: Spacing.xs) = 8 dp between the avatar and the answer.
                            horizontalArrangement = Arrangement.spacedBy(TappySpacing.md),
                        ) {
                          // Per-message mascot avatar (iOS TappyAvatar: the mascot cropped to the top in a round badge, primary at 12 %).
                          Image(
                              painter = painterResource(ChatCategory.General.mascot), // A7: the general Tappy
                              contentDescription = null,
                              contentScale = ContentScale.Crop,
                              alignment = Alignment.TopCenter,
                              modifier = Modifier
                                  .size(32.dp)
                                  .clip(CircleShape)
                                  .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
                          )
                          Column(modifier = Modifier.weight(1f)) {
                            // ONE bubble whose content interleaves markdown and inline photo
                            // galleries in stream order (web parity: formatMessage renders each run
                            // of image lines as a strip AT ITS POSITION, inside the bubble — a
                            // recommendation's photos belong to its block, never appended after the
                            // whole text). A RESTORED turn now has segments too — the stored content
                            // is the raw reply and the restore path parses it, so reopening a chat
                            // rebuilds the galleries and cards instead of showing flat prose. Error
                            // bubbles still have none, and fall back to plain text.
                            val segments = message.segments.ifEmpty {
                                if (message.text.isNotBlank()) listOf(ReplySegment.Text(message.text)) else emptyList()
                            }
                            // A5: the Deep Research card above its report (web: ResearchCard before the message content)
                            message.research?.let { research -> ResearchCard(status = research, report = message.text, charts = message.charts) }
                            // iOS ReportSummaryCard: a finished report shows as a summary card (title, excerpt, sources, full page / PDF / share); the full text
                            // opens from it in a four-tab page. The progress card above keeps the Markdown / PDF / Word / HTML downloads. While it is still being
                            // written, or when the research failed, the text is drawn as before.
                            val finishedReport = message.research?.takeIf { it.phase == "done" && !isResponding && !message.isError && message.text.isNotBlank() }
                            if (finishedReport != null) {
                                ReportSummaryCard(
                                    report = message.text, title = finishedReport.title, links = finishedReport.links, charts = message.charts,
                                    lang = if (java.util.Locale.getDefault().language == "vi") "vi" else "en",
                                )
                            } else if (segments.isNotEmpty()) {
                                TappyChatBubble(role = TappyChatRole.Assistant) {
                                    Column(verticalArrangement = Arrangement.spacedBy(TappySpacing.xs)) {
                                        // A4: the answer's pictures and charts under the sections they name (web article layout)
                                        // The server's "🔗 Liên kết đối tác:" / "📎 Tham khảo thêm:" lines leave the prose and draw as cells + chips below it
                                        val (parts, partnerRows) = remember(message) {
                                            val placer = ArticlePlacer(message.docMedia, message.charts)
                                            val partners = mutableListOf<PartnerLink>()
                                            val more = mutableListOf<PartnerLink>()
                                            val placed: List<Any> = segments.flatMap { s ->
                                                if (s is ReplySegment.Text) {
                                                    val r = extractPartnerRows(s.markdown)
                                                    partners += r.partners
                                                    more += r.more
                                                    if (r.text.isBlank() && !r.isEmpty) emptyList() else placer.place(r.text)
                                                } else listOf(s)
                                            }
                                            placed to PartnerRows("", partners.sortedBy { partnerRank(it.name) }, more.distinctBy { it.url })
                                        }
                                        parts.forEach { part ->
                                            when (part) {
                                                is ReplySegment.Images -> ChatImageCarousel(part.urls)
                                                is ArticlePart.Markdown -> ReaderLinkScope { TappyMarkdown(part.text) }
                                                is ArticlePart.Picture -> ArticlePicture(part.item)
                                                is ArticlePart.Chart -> ResearchChartView(part.chart)
                                            }
                                        }
                                        PartnerRowsView(partnerRows)
                                    }
                                }
                            }
                            // The server's media block ([TAPPY_MEDIA]): news pictures, Wikipedia subject cards, option cards, topic banner. The subject cards the model
                            // declared (presentation profiles) replace the server's own subject row: one look, never both (web `entities && !profilesNode`).
                            if (message.mediaBlocks.isNotEmpty() && !isResponding && !message.isError) {
                                val hasProfiles = message.presentation?.blocks?.any { it is com.tappyai.app.chat.data.PresentationBlock.Profiles } == true
                                val shown = if (hasProfiles) message.mediaBlocks.filterNot { it is MediaBlock.Entities } else message.mediaBlocks
                                if (shown.isNotEmpty()) MediaBlocksView(shown, modifier = Modifier.padding(top = 4.dp))
                            }
                            // "Sources · N": the links the answer cites, once it is finished; a deep-research report keeps its own list in the card
                            if (!isResponding && !message.isError && message.research == null) ReaderLinkScope { SourcesFooter(message.text) }
                            message.turnStatus?.let { TurnStatusLine(it) }
                            // the pictures the server found for subjects, gallery and plan stops (tappy.subject_images.v1), live and on a reopened chat
                            val subjectFrame = remember(message.media) { com.tappyai.app.chat.subject.SubjectImages.of(message.media) }
                            message.plan?.let { plan -> TripPlanCard(plan, planJson = message.planJson, stopPictures = subjectFrame?.stops.orEmpty()) }
                            // The place decision. Rendered only once generation is done, like every
                            // other structured block: a half-arrived card is not a card, and showing
                            // one mid-stream is how partial JSON reached users before.
                            //
                            // 🔑 LIVE FIRST, DURABLE AS THE FALLBACK — and never both, or the turn
                            // would show the same places twice. The live annotation is the richer
                            // projection and is present for the session that produced the turn; it
                            // is never persisted, so a reopened conversation has only the durable
                            // block, which is exactly what that block exists for.
                            //
                            // 02/11 (owner: no client filter the web does not have): the server's places are shown as it sent them,
                            // also on a plan turn - the old client-side itinerary filter (TravelPlaceFilter) is gone, as on the web.
                            //
                            // Web parity (`ChatInterface.tsx`): a turn that carries a SHOPPING
                            // decision shows that card and not the places, and any model-written
                            // CTA button that points at a page a place card already offers is a
                            // duplicate and is dropped — at render, the message keeps every button.
                            val placeCards = if (message.shopping == null) {
                                // Item 2: the model's picks first (renderOrder), engine order after.
                                message.livePlaces?.renderOrder()
                                    ?.map { it.toCardView() }
                                    ?: message.places.mapNotNull { it.toCardView() }
                            } else emptyList()
                            val placesMapsUrl = message.livePlaces?.mapsSearchUrl
                            if (!isResponding) {
                                PlaceDecisionSection(
                                    places = placeCards,
                                    // The durable block never carries `ranked`: it is written only
                                    // from a ranked decision, so its order is a ranking.
                                    ranked = message.livePlaces?.positionsRanked() != false,
                                    mapsSearchUrl = placesMapsUrl,
                                    commerce = commerceCallbacks,
                                    // Item 2: three above the fold when the server says so.
                                    shown = message.livePlaces?.shown,
                                )
                            }
                            // D1 — the shopping DECISION. Rendered only once generation is done,
                            // like every other structured block: a half-arrived decision is not a
                            // decision, and showing one mid-stream is how partial JSON reached
                            // users in the first place.
                            message.shopping?.let { view ->
                                if (!isResponding) {
                                    ShoppingDecisionCard(
                                        view = view,
                                        // Same prefill the composer chip uses, so the two entry
                                        // points cannot phrase the request differently.
                                        onPriceWatch = { name ->
                                            viewModel.onInputChange(pricePrefill + name)
                                        },
                                        commerce = commerceCallbacks,
                                    )
                                    // Comparison (DD-005), derived from the SAME payload the card
                                    // above renders — no extra request, nothing inferred. Opens in
                                    // a bottom sheet: a four-column grid is unreadable inline on a
                                    // phone, so the container differs while the data does not.
                                    val labels = comparisonLabels()
                                    val comparison = remember(view) { shoppingComparisonFrom(view, labels) }
                                    if (comparison != null) {
                                        var showComparison by rememberSaveable(message.id) { mutableStateOf(false) }
                                        TappyButton(
                                            text = stringResource(R.string.comparison_open, comparison.entities.size),
                                            onClick = { showComparison = true },
                                            variant = TappyButtonVariant.Secondary,
                                            size = TappyButtonSize.Small,
                                        )
                                        if (showComparison) {
                                            ShoppingComparisonSheet(
                                                comparison = comparison,
                                                onDismiss = { showComparison = false },
                                            )
                                        }
                                    }
                                }
                            }
                            // Free (visitor included) and plans on sale: one line under every finished answer (web ProUpsellNote).
                            if (showProNote && !isResponding && !message.isError) {
                                ProUpsellNote(onOpenPlans = onOpenMembership)
                            }
                            // The blocks the model declared (tappy.presentation.v1): comparison table, subject cards, choices, booking. Choices only work on the last answer.
                            message.presentation?.let { frame ->
                                if (!isResponding && !message.isError) {
                                    PresentationBlocksView(frame = frame, enabled = isLast, onSend = viewModel::onFollowupSelected, modifier = Modifier.padding(top = 4.dp), subject = subjectFrame)
                                }
                            }
                            // The emergency hotlines, one tap each (web: the safety card under the reply; iOS EmergencyCardView)
                            if (message.safetyCards.isNotEmpty() && !isResponding && !message.isError) {
                                EmergencyCardView(message.safetyCards, modifier = Modifier.padding(top = 4.dp))
                            }
                            if (!isResponding && !message.isError) {
                                Box(modifier = Modifier.fadeIn()) {
                                    MessageActionBar(
                                        text = message.text,
                                        messageId = message.id,
                                        isLastMessage = isLast,
                                        isSpeaking = speakingMessageId == message.id,
                                        feedback = feedback[message.id],
                                        isReported = message.id in reportedMessageIds,
                                        onToggleSpeak = { spokenText -> viewModel.onToggleSpeak(message.id, spokenText) },
                                        onToggleFeedback = { type -> viewModel.onToggleFeedback(message.id, type) },
                                        onReport = { viewModel.onReportMessage(message.id) },
                                        onRegenerate = viewModel::onRegenerate,
                                        placesView = message.placesView,
                                        plan = message.plan,
                                        planJson = message.planJson,
                                        shareSubject = shareSubjectFor(messages, message),
                                        onSharePublic = { viewModel.onSharePublic(message.id) },
                                        publicShareEnabled = publicShareEnabled,
                                    )
                                }
                            }
                            // TTS player bar (web parity): the scrubber shown while THIS message reads
                            // aloud — play/pause, ±15s skip, elapsed + progress, speed, close.
                            if (speakingMessageId == message.id) {
                                TtsPlayerBar(
                                    mascot = ChatCategory.General.mascot,
                                    isPaused = viewModel.ttsIsPaused,
                                    speed = viewModel.ttsSpeed,
                                    elapsedSec = viewModel.ttsElapsedSec,
                                    progress = viewModel.ttsProgress,
                                    onPauseResume = viewModel::onTtsPauseResume,
                                    onSkip = viewModel::onTtsSkip,
                                    onCycleSpeed = viewModel::onTtsCycleSpeed,
                                    onClose = viewModel::onStopSpeak,
                                )
                            }
                            // Save-place affordance (web SavePlaceButton) — appears when the reply
                            // mentions a place (the web's replyHasSavablePlace); saves it to favorites.
                            if (!isResponding && !message.isError && replyHasSavablePlace(message.text, message.ctaButtons, placeCards.isNotEmpty())) {
                                SavePlaceButton(
                                    text = message.text,
                                    buttons = message.ctaButtons,
                                    onSaveFavorite = viewModel::addFavorite,
                                )
                            }
                            // An error bubble hides the full action bar above (like/dislike/report
                            // make no sense for a failed generation), but still needs a way back in —
                            // onRegenerate() already handles "last message is an error" correctly
                            // (drops it and re-sends the same history), this was just never reachable.
                            if (!isResponding && message.isError && isLast) {
                                when (message.errorAction) {
                                    // The remedy the server named, as a tap target — never a dead line.
                                    ChatErrorAction.SignIn -> TappyButton(
                                        text = stringResource(R.string.chat_error_sign_in_cta),
                                        onClick = onSignIn,
                                        size = TappyButtonSize.Small,
                                        modifier = Modifier.testTag("chat-error-sign-in"),
                                    )
                                    // The web sends the visitor to /age-check (D:/redesign 18+ screen);
                                    // here the same screen opens over the chat, once on its own, and
                                    // this button reopens it if it was dismissed.
                                    ChatErrorAction.DeclareAge, ChatErrorAction.VerifyAge -> {
                                        var ageOpen by rememberSaveable(message.id) { mutableStateOf(true) }
                                        TappyButton(
                                            text = stringResource(R.string.age_open_cta),
                                            onClick = { ageOpen = true },
                                            size = TappyButtonSize.Small,
                                            modifier = Modifier.testTag("chat-age-open"),
                                        )
                                        if (ageOpen) {
                                            com.tappyai.app.age.AgeCheckDialog(
                                                guest = message.errorAction == ChatErrorAction.DeclareAge,
                                                onEligible = { ageOpen = false; viewModel.onAgeConfirmed() },
                                                onDismiss = { ageOpen = false },
                                            )
                                        }
                                    }
                                    // 403 ai_consent_required: the consent sheet opens once on its own (like the 18+ screen) and this
                                    // button reopens it. Agree -> the turn is sent again; "don't allow" -> nothing is sent.
                                    ChatErrorAction.AllowAi -> {
                                        var consentOpen by rememberSaveable(message.id) { mutableStateOf(true) }
                                        TappyButton(
                                            text = stringResource(R.string.ai_consent_open_cta),
                                            onClick = { consentOpen = true },
                                            size = TappyButtonSize.Small,
                                            modifier = Modifier.testTag("chat-ai-consent-open"),
                                        )
                                        if (consentOpen) {
                                            com.tappyai.app.consent.AiConsentDialog(onDecided = { granted ->
                                                consentOpen = false
                                                if (granted) viewModel.onAiConsentGranted() else viewModel.onAiConsentDeclined()
                                            })
                                        }
                                    }
                                    null -> TappyButton(
                                        text = stringResource(R.string.chat_action_regenerate),
                                        onClick = viewModel::onRegenerate,
                                        variant = TappyButtonVariant.Ghost,
                                        size = TappyButtonSize.Small,
                                        leadingIcon = { Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                    )
                                }
                            }
                            // CTA buttons (maps/call/booking/internal_booking…) — web parity, shown
                            // under the reply once generation is done.
                            val ctaButtons = ctaButtonsOutsideCards(message.ctaButtons, placeCards, placesMapsUrl)
                            if (ctaButtons.isNotEmpty() && !isResponding) {
                                Box(modifier = Modifier.fadeIn()) {
                                    ChatCtaButtons(
                                        buttons = ctaButtons,
                                        onSaveFavorite = viewModel::addFavorite,
                                        onRemoveFavorite = viewModel::removeFavorite,
                                    )
                                }
                            }
                            // Consult V2 ASK turn: one chip group per question + "Gửi" (web AskCard).
                            // It replaces the generic follow-up chips for that turn.
                            if (message.ask.isNotEmpty() && isLast && !isResponding) {
                                AskCard(
                                    questions = message.ask,
                                    onSend = viewModel::onFollowupSelected,
                                )
                            } else if (message.followups.isNotEmpty() && isLast && !isResponding) {
                                FollowupChips(
                                    followups = message.followups,
                                    onSelect = viewModel::onFollowupSelected,
                                )
                            }
                          }
                        }
                    }
                }
                if (isResponding) {
                    item(key = "assistant-responding") {
                        Column {
                        // A5: the research card while the run streams (its steps tick as they finish)
                        streamingResearch?.let { live -> ResearchCard(status = live, report = null, charts = emptyList(), modifier = Modifier.padding(start = 44.dp)) }
                        AssistantStreamingRow(
                            mascot = ChatCategory.General.mascot,
                            streamingText = streamingText,
                            hint = streamingHint,
                            places = streamingPlaces,
                            commerce = commerceCallbacks,
                        )
                        }
                    }
                }
                // A reply whose stream closed without its finish frame is half an answer: say so and offer to answer
                // again (web ChatInterface `data-testid="stream-cut"`, same words as `chat.streamCut`/`chat.streamCutRetry`).
                // Web `chat.deepExhausted` (iOS `deep-exhausted-note`): a report asked for with none left ran as Thinking - one fixed sentence with the
                // day the server named, under the reply; never the model's words, no count.
                deepResetOn?.takeIf { !isResponding }?.let { day ->
                    item(key = "deep-exhausted-note") {
                        Text(
                            text = stringResource(R.string.chat_deep_exhausted, DeepResetHeader.displayDate(day)),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 44.dp).testTag("deep-exhausted-note"),
                        )
                    }
                }
                if (streamCut && !isResponding) {
                    item(key = "stream-cut") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .padding(TappySpacing.lg),
                            verticalArrangement = Arrangement.spacedBy(TappySpacing.sm),
                        ) {
                            Text(
                                text = stringResource(R.string.chat_stream_cut),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            TappyButton(
                                text = stringResource(R.string.chat_stream_cut_retry),
                                onClick = viewModel::onRegenerate,
                                variant = TappyButtonVariant.Ghost,
                                size = TappyButtonSize.Small,
                                leadingIcon = { Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            )
                        }
                    }
                }
            }
            // iOS ChatScrollMarks / jumpButtons: the up arrow while the first row is off screen, the down arrow while the last one is
            ChatJumpButtons(
                canScrollUp = listState.canScrollBackward,
                canScrollDown = listState.canScrollForward,
                onTop = { scope.launch { listState.animateScrollToItem(0) } },
                onBottom = { scope.launch { listState.animateScrollToItem((listState.layoutInfo.totalItemsCount - 1).coerceAtLeast(0)) } },
                modifier = Modifier.align(Alignment.BottomEnd),
            )
            }
        }

        val context = LocalContext.current
        // In-app voice input (mirrors the web mic): request RECORD_AUDIO, then the ViewModel's
        // SpeechRecognizer drives live transcript + auto-send.
        val audioPermission = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.RequestPermission(),
        ) { granted -> if (granted) viewModel.startVoiceInput(deferAutoSend = true) }

        // 29/11: the "+" menu's «Thêm ảnh & tệp» (web parity, several files at once); each file's type, name and size come from the system, checked before staging
        val attachPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            if (uris.isNotEmpty()) {
                val resolver = context.contentResolver
                viewModel.onFilesPicked(
                    uris.map { uri ->
                        var name: String? = null
                        var size: Long? = null
                        runCatching {
                            resolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME, android.provider.OpenableColumns.SIZE), null, null, null)?.use { c ->
                                if (c.moveToFirst()) { name = c.getString(0); size = if (c.isNull(1)) null else c.getLong(1) }
                            }
                        }
                        ChatViewModel.PickedFile(uri, resolver.getType(uri), name, size)
                    },
                )
            }
        }
        // The chosen photos and documents, side by side and scrolling when they do not fit, each with a button to take it off again.
        if (viewModel.stagedAttachments.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = TappySpacing.md, vertical = TappySpacing.sm),
                horizontalArrangement = Arrangement.spacedBy(TappySpacing.md),
                verticalAlignment = Alignment.Top,
            ) {
                viewModel.stagedAttachments.forEach { file ->
                    StagedAttachmentCard(file = file, onRemove = { viewModel.onRemoveAttachment(file.id) })
                }
            }
        }
        viewModel.attachError?.let { why ->
            Text(why, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(horizontal = TappySpacing.md))
        }

        // The row of action chips (Gần bạn / Tối nay / Lên kế hoạch / Theo dõi giá) is not drawn any more: the web hides it
        // (ChatInterface `ACTION_CHIPS_VISIBLE`, owner 19/11) and iOS dropped it (owner UAT 25/11: a bigger chat area, no
        // suggested questions). [ChatActionChips] stays defined, as the callbacks do on iOS.

        ChatComposer(
            input = viewModel.input,
            isResponding = isResponding,
            hasPendingImage = viewModel.stagedAttachments.isNotEmpty(),
            onInputChange = viewModel::onInputChange,
            onEmojiPicked = viewModel::onEmojiPicked,
            onSend = { withLocationPrompt(false) { viewModel.onSend() } },
            onStop = viewModel::onStop,
            mode = chatMode,
            menuModes = menuModes,
            onModePicked = viewModel::onModeSelected,
            onModeCleared = viewModel::onModeCleared,
            onAttach = { attachPicker.launch(ATTACHABLE_TYPES) },
            isListening = isListening,
            onVoice = {
                if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO)
                    == PackageManager.PERMISSION_GRANTED
                ) {
                    viewModel.startVoiceInput(deferAutoSend = true)
                } else {
                    audioPermission.launch(Manifest.permission.RECORD_AUDIO)
                }
            },
        )
        // Web final 2a276ad (Phase 7 CP7): the global AI disclaimer is a UI contract rendered by the product itself, under the
        // chat composer (`<AiDisclaimer className="mt-1.5" />` after the form) — never left to the model to say.
        Text(
            text = stringResource(R.string.chat_ai_disclaimer),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = TappySpacing.xl)
                .padding(top = 6.dp, bottom = TappySpacing.sm),
        )
    }
    }

}

/**
 * The empty chat — iOS `ChatEmptyState`: Tappy's round avatar (112dp, the mascot on a light-blue badge) and ONE greeting
 * line in the web's gold (a deeper amber on light so it can be read). Nothing else: no moods, no suggested questions.
 */
@Composable
private fun ChatEmptyState(greeting: String, modifier: Modifier = Modifier) {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    Column(
        modifier = modifier.verticalScroll(rememberScrollState()).padding(bottom = TappySpacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(TappySpacing.xl, Alignment.CenterVertically),
    ) {
        Image(
            painter = painterResource(R.drawable.tappy_wave),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            alignment = Alignment.TopCenter,
            modifier = Modifier
                .size(112.dp)
                .clip(CircleShape)
                .background(Color(0xFF007AFF).copy(alpha = 0.12f)),
        )
        Text(
            text = greeting,
            fontSize = 24.sp,
            lineHeight = 30.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (dark) Color(0xFFFFC83D) else Color(0xFFB45309),
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = TappySpacing.md).testTag("home-greeting-line"),
        )
    }
}

@Composable
private fun WelcomeState(
    category: ChatCategory,
    onMoodSelected: (MoodChip) -> Unit,
    onQuickPromptSelected: (String) -> Unit,
    modifier: Modifier = Modifier,
    dynamicPrompts: List<String> = emptyList(),
) {
    // General category shows the backend's dynamic, time/memory-aware prompts when available;
    // specific categories (and the general fallback) use the static starter prompts.
    val prompts = if (category == ChatCategory.General && dynamicPrompts.isNotEmpty()) {
        dynamicPrompts
    } else {
        quickPrompts(category)
    }

    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(TappySpacing.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(TappySpacing.lg),
    ) {
        item {
            Spacer(Modifier.height(48.dp))
        }
        // Hero mascot — the owner's Otter pose for this category (mirrors the web welcome hero's
        // <TappyMascot pose={getTappyPose({category})} size={80} />). Art lives in res/drawable-nodpi.
        item {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(TappySpacing.sm),
            ) {
                Image(
                    painter = painterResource(category.mascot),
                    contentDescription = category.label(),
                    modifier = Modifier.size(96.dp),
                )
                Text(
                    text = category.label(),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = stringResource(R.string.chat_welcome_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // Mood chips
        item {
            MoodChipsRow(onMoodSelected = onMoodSelected)
        }

        // Quick prompts
        item {
            Column(verticalArrangement = Arrangement.spacedBy(TappySpacing.sm)) {
                prompts.forEach { prompt ->
                    QuickPromptCard(
                        text = prompt,
                        onClick = { onQuickPromptSelected(prompt) },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MoodChipsRow(onMoodSelected: (MoodChip) -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(TappySpacing.sm),
    ) {
        Text(
            text = stringResource(R.string.chat_mood_prompt_header),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(TappySpacing.sm, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(TappySpacing.sm),
            modifier = Modifier.fillMaxWidth(),
        ) {
            moodChips().forEach { mood ->
                Column(
                    modifier = Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { onMoodSelected(mood) }
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                        .padding(horizontal = TappySpacing.md, vertical = TappySpacing.sm),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(text = mood.emoji, fontSize = 24.sp)
                    Text(
                        text = mood.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun QuickPromptCard(text: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
            .clickable(onClick = onClick)
            .padding(horizontal = TappySpacing.md, vertical = TappySpacing.md),
        horizontalArrangement = Arrangement.spacedBy(TappySpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Filled.AutoAwesome,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(16.dp),
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

// Web parity: follow-up chips are fully-rounded gray pills that WRAP (flex-wrap), pop in with a
// 70ms-per-index stagger, and immediately send on tap. (Web: bg-gray-100 border-gray-200
// text-gray-600 rounded-full text-xs font-medium px-3 py-1.5, animate-pop-in.)
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FollowupChips(
    followups: List<String>,
    onSelect: (String) -> Unit,
) {
    FlowRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = TappySpacing.lg), // mt-3 = 12px
        horizontalArrangement = Arrangement.spacedBy(TappySpacing.md), // gap-2 = 8px
        verticalArrangement = Arrangement.spacedBy(TappySpacing.md),
    ) {
        followups.forEachIndexed { index, chip ->
            FollowupChip(text = chip, index = index, onClick = { onSelect(chip) })
        }
    }
}

private val PopInEasing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

@Composable
private fun FollowupChip(text: String, index: Int, onClick: () -> Unit) {
    // pop-in: scale(0.92) translateY(4px) opacity0 -> scale(1) translateY(0) opacity1, staggered.
    var appeared by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(index * 70L)
        appeared = true
    }
    val progress by animateFloatAsState(
        targetValue = if (appeared) 1f else 0f,
        animationSpec = tween(durationMillis = 280, easing = PopInEasing),
        label = "chip-pop$index",
    )
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.Medium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .graphicsLayer {
                val s = 0.92f + 0.08f * progress
                scaleX = s
                scaleY = s
                translationY = (1f - progress) * 4.dp.toPx()
                alpha = progress
            }
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = TappySpacing.lg, vertical = TappySpacing.sm), // px-3 py-1.5 = 12/6
    )
}

/** The files of a question inside its bubble: the pictures side by side (one alone is larger), then each document as its icon and name. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun UserAttachments(files: List<ChatAttachment>) {
    if (files.isEmpty()) return
    val images = files.filter { it.kind == AttachKind.Image }
    if (images.isNotEmpty()) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(TappySpacing.md), verticalArrangement = Arrangement.spacedBy(TappySpacing.md)) {
            images.forEach { file ->
                TappyImage(
                    url = file.uri?.toString().orEmpty(),
                    contentDescription = stringResource(R.string.chat_attach_image_a11y),
                    modifier = Modifier
                        .size(if (images.size == 1) 200.dp else 110.dp)
                        .clip(TappyShapes.card),
                )
            }
        }
    }
    files.filter { it.kind.isDocument }.forEach { file ->
        Text("${file.kind.docIcon} ${file.name}", style = MaterialTheme.typography.labelLarge)
    }
}

/**
 * The pictures a reopened question kept (30/11, web saved attachments): each drawn from its fresh signed link (made on every read, never cached
 * beyond the open chat); a picture the server no longer has (no link) is a small "Picture no longer available" tile, as on the web.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SavedPictures(refs: List<com.tappyai.app.history.SavedAttachment>) {
    if (refs.isEmpty()) return
    FlowRow(horizontalArrangement = Arrangement.spacedBy(TappySpacing.md), verticalArrangement = Arrangement.spacedBy(TappySpacing.md)) {
        refs.forEach { ref ->
            val size = if (refs.size == 1) 200.dp else 110.dp
            val gone = ref.url.isNullOrBlank()
            if (gone) {
                Box(
                    modifier = Modifier.size(size).clip(TappyShapes.card).background(MaterialTheme.colorScheme.surfaceVariant).padding(TappySpacing.md),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        stringResource(R.string.chat_saved_picture_gone),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                TappyImage(
                    url = ref.url,
                    contentDescription = stringResource(R.string.chat_attach_image_a11y),
                    modifier = Modifier.size(size).clip(TappyShapes.card),
                )
            }
        }
    }
}

/** The icon of a document chip (the web's `docIcon`: 📄 PDF, 📝 Word, 📊 Excel). */
private val AttachKind.docIcon: String
    get() = when (this) {
        AttachKind.Word -> "📝"
        AttachKind.Excel -> "📊"
        AttachKind.Pdf, AttachKind.Image -> "📄"
    }

/** The chosen file above the box: a small picture, or a document's icon and name, with a button to take it off again (iOS `StagedAttachmentCard`). */
@Composable
private fun StagedAttachmentCard(file: ChatAttachment, onRemove: () -> Unit) {
    val remove = stringResource(R.string.chat_clear_pending_image)
    if (file.kind == AttachKind.Image) {
        Box {
            TappyImage(
                url = file.uri?.toString().orEmpty(),
                contentDescription = stringResource(R.string.chat_attach_image_a11y),
                modifier = Modifier
                    .size(64.dp)
                    .clip(TappyShapes.card),
            )
            // Not an IconButton: its 48dp touch box draws far outside a 64dp thumbnail.
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(3.dp)
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.6f))
                    .clickable(onClickLabel = remove, onClick = onRemove),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.Close, contentDescription = remove, tint = Color.White, modifier = Modifier.size(14.dp))
            }
        }
    } else {
        Row(
            modifier = Modifier
                .clip(TappyShapes.card)
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .padding(start = TappySpacing.md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(TappySpacing.sm),
        ) {
            Text(file.kind.docIcon, fontSize = 14.sp)
            Text(
                text = file.name,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 220.dp),
            )
            IconButton(onClick = onRemove, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Filled.Close, contentDescription = remove, modifier = Modifier.size(16.dp))
            }
        }
    }
}

@Composable
private fun ChatComposer(
    input: String,
    isResponding: Boolean,
    hasPendingImage: Boolean,
    isListening: Boolean,
    onInputChange: (String) -> Unit,
    onEmojiPicked: (String) -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit,
    onVoice: () -> Unit,
    mode: ChatMode = ChatMode.Default,
    menuModes: List<ChatMode> = ChatMode.menu,
    onModePicked: (ChatMode) -> Unit = {},
    onModeCleared: () -> Unit = {},
    onAttach: (() -> Unit)? = null,
) {
    val canSend = input.isNotBlank() || hasPendingImage
    // 29/11 (iOS `ChatInputBar`, owner UAT 25/11 «làm giống ChatGPT»): ONE capsule — "+", the text, the microphone and the
    // round send button inside a single rounded field, taller and nearly full width. The emoji button and its panel are gone
    // (the phone keyboard has its own emoji key).
    val capsule = RoundedCornerShape(30.dp)
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    Column {
        HorizontalDivider()
        ChatModeChip(
            mode = mode,
            onClear = onModeCleared,
            modifier = Modifier.padding(start = TappySpacing.md, top = TappySpacing.sm),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp)
                .padding(top = 4.dp, bottom = 2.dp)
                .heightIn(min = 60.dp)
                .clip(capsule)
                .background(MaterialTheme.colorScheme.surface)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, capsule)
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            // 02/11: attaching is the "+" menu's first item, as on the web (a photo or a PDF; pendingImageUri → preview → send).
            // ── Vietnamese IME composition ───────────────────────────────────────────
            // The value lives HERE as a TextFieldValue, not as the ViewModel's String.
            //
            // A String-valued field cannot hold an IME composing region: Compose rebuilds its
            // internal TextFieldValue from the String it is handed, collapsing the selection and
            // dropping the composition, so every keystroke that round-trips through hoisted state
            // cancels what the keyboard was assembling. ASCII survives because each key commits on
            // its own. Telex does not — "q-u-a-n-s" must stay composing across five keystrokes to
            // become "quán", so the tone mark never lands.
            //
            // Committed text is still pushed straight to the ViewModel, so send, voice, prefill and
            // persistence all keep reading exactly what they read before.
            // A2: "+" opens the mode menu (web: the composer's "+" left of the textarea; attaching stays hidden, as above)
            ChatModeMenuButton(
                mode = mode,
                modes = menuModes,
                enabled = !isResponding,
                container = Color.Transparent, // inside the capsule: no box of its own (iOS)
                onPick = onModePicked,
                onAttach = onAttach,
            )
            var field by remember { mutableStateOf(TextFieldValue(input)) }
            // Only an EXTERNAL change resets the field — a voice transcript, a prefill, or the clear
            // after send. Comparing text (not the whole value) is what keeps this from stamping on
            // the user's own cursor and composing region while they type.
            if (field.text != input) {
                field = TextFieldValue(text = input, selection = TextRange(input.length))
            }
            TappyTextField(
                value = field,
                onValueChange = {
                    field = it
                    onInputChange(it.text)
                },
                placeholder = stringResource(R.string.chat_composer_placeholder),
                singleLine = false,
                maxLines = 6,
                modifier = Modifier.weight(1f),
                bare = true, // the capsule paints the surface; the field is just text inside it
                // Enter sends, exactly as the send arrow does and under the same gate — web
                // parity (Enter sends, Shift+Enter breaks the line). While a reply is still
                // arriving Enter does nothing, like the arrow that is a Stop button then.
                onSubmit = { if (canSend && !isResponding) onSend() },
            )
            // Mic: while listening, it pulses red so the user can clearly tell recording is active
            // (mirrors the web's `isListening` state); tapping again stops.
            val micPulse by rememberInfiniteTransition(label = "mic").animateFloat(
                initialValue = 1f,
                targetValue = 1.3f,
                animationSpec = infiniteRepeatable(tween(600), RepeatMode.Reverse),
                label = "mic-scale",
            )
            // iOS: a 44dp round button, the orange mic; listening = a white mic on an orange fill.
            ComposerRoundButton(onClick = onVoice, container = if (isListening) WebAccent500 else Color.Transparent) {
                Icon(
                    imageVector = Icons.Filled.Mic,
                    contentDescription = stringResource(
                        if (isListening) R.string.chat_action_voice_stop else R.string.chat_action_voice_input,
                    ),
                    tint = if (isListening) Color.White else WebAccent500,
                    modifier = Modifier.size(18.dp).then(if (isListening) Modifier.scale(micPulse) else Modifier),
                )
            }
            if (isResponding) {
                // iOS: the stop square in the text colour on a round fill of the opposite tone.
                ComposerRoundButton(onClick = onStop, container = MaterialTheme.colorScheme.onSurface) {
                    Icon(
                        imageVector = Icons.Filled.Stop,
                        contentDescription = stringResource(R.string.chat_action_stop),
                        tint = MaterialTheme.colorScheme.background,
                        modifier = Modifier.size(16.dp),
                    )
                }
            } else {
                // iOS: a round `--v3-interactive` (#0062CC) button, an up arrow, 40% until there is something to send.
                ComposerRoundButton(onClick = onSend, enabled = canSend, container = WebInteractiveBlue) {
                    Icon(
                        imageVector = Icons.Filled.ArrowUpward,
                        contentDescription = stringResource(R.string.chat_action_send),
                        tint = Color.White,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

/**
 * The web action-chip palettes, verbatim from `ChatInterface.tsx` @ Web final a43948d. Light: chip 1 primary-50/600/200
 * (tailwind.config.ts custom palette), chip 2 accent-50/600/200, chips 3–4 tailwind default blue/green 50/600/200.
 * Dark (`dark:bg-X-900/30 dark:text-X-400 dark:border-X-800`): the app is dark by default, and the light pastel chips on a dark
 * chat were the one place the Android composer area did not look like the Web one (05/10 screenshot audit) — so the dark
 * variants ARE ported now.
 */
private data class ChipColors(val bg: Color, val fg: Color, val border: Color)

private data class ChipPalette(val light: ChipColors, val dark: ChipColors) {
    fun forTheme(isDark: Boolean) = if (isDark) dark else light
}

private val ChipNearbyColors = ChipPalette(
    light = ChipColors(Color(0xFFE5F1FF), Color(0xFF0062CC), Color(0xFF99C8FF)),
    dark = ChipColors(Color(0xFF001833).copy(alpha = 0.30f), Color(0xFF3391FF), Color(0xFF003166)),
)
private val ChipTonightColors = ChipPalette(
    light = ChipColors(Color(0xFFFFF4E5), Color(0xFFCC7700), Color(0xFFFFD399)),
    dark = ChipColors(Color(0xFF331E00).copy(alpha = 0.30f), Color(0xFFFFA733), Color(0xFF663C00)),
)
private val ChipTripColors = ChipPalette(
    light = ChipColors(Color(0xFFEFF6FF), Color(0xFF2563EB), Color(0xFFBFDBFE)),
    dark = ChipColors(Color(0xFF1E3A8A).copy(alpha = 0.30f), Color(0xFF60A5FA), Color(0xFF1E40AF)),
)
private val ChipPriceColors = ChipPalette(
    light = ChipColors(Color(0xFFF0FDF4), Color(0xFF16A34A), Color(0xFFBBF7D0)),
    dark = ChipColors(Color(0xFF14532D).copy(alpha = 0.30f), Color(0xFF4ADE80), Color(0xFF166534)),
)

/**
 * The 4 static quick-prompt chips above the composer — a 1:1 port of the web's "Action chips" row
 * (ChatInterface.tsx; the web hardcodes these 4 buttons, there is no shared dynamic source):
 *  1. 📍 Nearby   → SENDS the nearby prompt. Web first best-effort resolves GPS and stores it for
 *     the request's location context; the Android chat request carries no location field yet, so
 *     here the chip sends the same prompt without a GPS lookup (gap noted for the location epic).
 *  2. 🌙 Tonight  → SENDS the full "plan my evening" prompt.
 *  3. ✈️ Trip     → PREFILLS the input with "Lịch trình ".
 *  4. 🎯 Price    → PREFILLS the input with "Tappy theo dõi ".
 * Row scrolls horizontally (web overflow-x-auto), chips are pills with per-chip tinted palettes,
 * and everything disables at 40% opacity while a reply streams (web disabled:opacity-40).
 */
@Composable
private fun ChatActionChips(
    isResponding: Boolean,
    onSend: (String) -> Unit,
    onPrefill: (String) -> Unit,
) {
    val chips = listOf(
        Triple(R.string.chat_chip_nearby, ChipNearbyColors, stringResource(R.string.chat_chip_nearby_prompt) to true),
        Triple(R.string.chat_chip_tonight, ChipTonightColors, stringResource(R.string.chat_chip_tonight_prompt) to true),
        Triple(R.string.chat_chip_trip, ChipTripColors, stringResource(R.string.chat_chip_trip_prefill) to false),
        Triple(R.string.chat_chip_price_watch, ChipPriceColors, stringResource(R.string.chat_chip_price_watch_prefill) to false),
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = TappySpacing.md, vertical = TappySpacing.sm),
        horizontalArrangement = Arrangement.spacedBy(TappySpacing.md), // web gap-2 = 8px
    ) {
        val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
        chips.forEach { (labelRes, palette, action) ->
            val colors = palette.forTheme(isDark)
            val (text, sends) = action
            Box(
                modifier = Modifier
                    .alpha(if (isResponding) 0.4f else 1f) // web disabled:opacity-40
                    .clip(CircleShape) // web rounded-full
                    .background(colors.bg)
                    .border(1.dp, colors.border, CircleShape)
                    .clickable(enabled = !isResponding) { if (sends) onSend(text) else onPrefill(text) }
                    .padding(horizontal = 12.dp, vertical = 6.dp), // web px-3 py-1.5
            ) {
                Text(
                    text = stringResource(labelRes),
                    fontSize = 12.sp, // web text-xs
                    fontWeight = FontWeight.Medium,
                    color = colors.fg,
                    maxLines = 1,
                )
            }
        }
    }
}

// Web composer tokens (tailwind.config.ts / globals.css @ a43948d): gray-100/200/700/800, accent-100/500/900, --interactive.
private val WebGray100 = Color(0xFFF3F4F6)
private val WebGray200 = Color(0xFFE5E7EB)
private val WebGray700 = Color(0xFF374151)
private val WebGray800 = Color(0xFF1F2937)
private val WebAccent100 = Color(0xFFFFE9CC)
private val WebAccent500 = Color(0xFFFF9500)
private val WebAccent900 = Color(0xFF331E00)
private val WebInteractiveBlue = Color(0xFF0062CC)

/** iOS composer button: a 44dp circle on a filled (or clear) container; disabled = 40%. */
@Composable
private fun ComposerRoundButton(
    onClick: () -> Unit,
    container: Color,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(44.dp)
            .alpha(if (enabled) 1f else 0.4f)
            .clip(CircleShape)
            .background(container)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { content() }
}

/** Web composer button: `w-11 h-11 rounded-2xl` (44dp, 16dp corners) on a filled container; disabled = `opacity-40`. */
@Composable
private fun ComposerSquareButton(
    onClick: () -> Unit,
    container: Color,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(44.dp)
            .alpha(if (enabled) 1f else 0.4f)
            .clip(RoundedCornerShape(16.dp))
            .background(container)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { content() }
}

/**
 * The 30 composer emojis — byte-identical to the web `EMOJIS` list (ChatInterface.tsx), in the
 * same 6-per-row order. Any edit must land on both platforms in the same change.
 */
private val COMPOSER_EMOJIS = listOf(
    "😀", "😄", "😂", "🤣", "😊", "😍",
    "🥰", "😘", "😎", "🤩", "😋", "😅",
    "😳", "😬", "🙈", "🤭", "🤔", "😏",
    "😢", "😭", "😞", "😤", "😡", "😱",
    "👍", "❤️", "🙏", "🎉", "🔥", "💯",
)

/**
 * The web emoji panel (ChatInterface "Chọn biểu cảm" card): header + a 6-column grid of
 * [COMPOSER_EMOJIS]; tapping one inserts it and closes the panel. Web floats a w-64 card above
 * the composer; here the same card renders in-flow right above the input row, end-aligned.
 */
@Composable
private fun EmojiPanel(onPick: (String) -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = TappySpacing.md, vertical = TappySpacing.sm),
        contentAlignment = Alignment.CenterEnd,
    ) {
        Column(
            modifier = Modifier
                .width(256.dp) // web w-64
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surface)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
                .padding(TappySpacing.lg), // web p-3
        ) {
            Text(
                text = stringResource(R.string.chat_emoji_panel_title).uppercase(),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 1.sp, // web tracking-wide
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = TappySpacing.md), // web mb-2
            )
            COMPOSER_EMOJIS.chunked(6).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(TappySpacing.xs)) { // web gap-1
                    row.forEach { emoji ->
                        Box(
                            modifier = Modifier
                                .size(36.dp) // web w-9 h-9
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onPick(emoji) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(text = emoji, fontSize = 20.sp) // web text-xl
                        }
                    }
                }
            }
        }
    }
}

/**
 * Read-aloud scrubber shown while a message speaks — web parity `MessageActionBar` TTS player.
 * mascot · play/pause · «15 / 15» skip · elapsed · progress · speed(1/1.5/2×) · close.
 */
@Composable
private fun TtsPlayerBar(
    mascot: Int,
    isPaused: Boolean,
    speed: Float,
    elapsedSec: Int,
    progress: Float,
    onPauseResume: () -> Unit,
    onSkip: (Int) -> Unit,
    onCycleSpeed: () -> Unit,
    onClose: () -> Unit,
) {
    val onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = TappySpacing.md) // mt-2 = 8px
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
            .padding(horizontal = TappySpacing.lg, vertical = TappySpacing.md), // px-3 py-2
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(TappySpacing.sm), // gap-1.5 = 6px
    ) {
        val ttsBack = stringResource(R.string.chat_tts_back)
        val ttsForward = stringResource(R.string.chat_tts_forward)
        val ttsSpeed = stringResource(R.string.chat_tts_speed)
        Image(painter = painterResource(mascot), contentDescription = null, modifier = Modifier.size(24.dp))
        IconButton(onClick = onPauseResume, modifier = Modifier.size(28.dp)) {
            Icon(
                imageVector = if (isPaused) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                contentDescription = stringResource(if (isPaused) R.string.chat_tts_play else R.string.chat_tts_pause),
                modifier = Modifier.size(16.dp),
                tint = MaterialTheme.colorScheme.onSurface,
            )
        }
        Text(
            text = "«15",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = onSurfaceVariant,
            modifier = Modifier.clip(RoundedCornerShape(6.dp))
                .semantics { contentDescription = ttsBack }
                .clickable(role = Role.Button) { onSkip(-15) }.padding(2.dp),
        )
        Text(
            text = "15»",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = onSurfaceVariant,
            modifier = Modifier.clip(RoundedCornerShape(6.dp))
                .semantics { contentDescription = ttsForward }
                .clickable(role = Role.Button) { onSkip(15) }.padding(2.dp),
        )
        Text(
            text = formatMinSec(elapsedSec),
            style = MaterialTheme.typography.bodySmall,
            color = onSurfaceVariant,
            modifier = Modifier.widthIn(min = 32.dp),
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .height(4.dp)
                .clip(CircleShape)
                .background(onSurfaceVariant.copy(alpha = 0.3f)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(progress.coerceIn(0f, 1f))
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
            )
        }
        Text(
            text = speedLabel(speed) + "x",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .semantics { contentDescription = ttsSpeed }
                .clickable(role = Role.Button) { onCycleSpeed() }
                .padding(horizontal = TappySpacing.sm, vertical = 2.dp)
                .widthIn(min = 28.dp),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        IconButton(onClick = onClose, modifier = Modifier.size(24.dp)) {
            Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.chat_action_stop_read_aloud), modifier = Modifier.size(14.dp), tint = onSurfaceVariant)
        }
    }
}

/**
 * The share subject for an assistant turn is the user's question that produced it (≤80 chars),
 * exactly like the web ChatInterface passes `subject` — so the brochure header reads
 * "TappyAI gợi ý: <what was asked>". Null when there is no preceding user turn.
 */
private fun shareSubjectFor(messages: List<ChatMessage>, message: ChatMessage): String? {
    val idx = messages.indexOfFirst { it.id == message.id }
    if (idx <= 0) return null
    val prev = messages.subList(0, idx).lastOrNull { it.role == TappyChatRole.User } ?: return null
    return prev.text.trim().replace(Regex("\\s+"), " ").take(80).ifBlank { null }
}

private fun formatMinSec(totalSec: Int): String {
    val s = totalSec.coerceAtLeast(0)
    return "%d:%02d".format(s / 60, s % 60)
}

private fun speedLabel(speed: Float): String = when (speed) {
    1.5f -> "1.5"
    2f -> "2"
    else -> "1"
}

/**
 * The in-flight assistant reply. Mirrors the real assistant Row (mascot avatar + text column) so the
 * committed message takes over its exact position seamlessly. Before the first token it shows the
 * thinking dots + a hint (web parity — no skeleton); once text arrives it renders the smooth
 * typewriter reveal + a blinking cursor.
 *
 * A1 (2026-09-20): the hint is the SERVER's progress sentence when the turn has sent one ("Đã có
 * 10 chỗ phù hợp — đang chọn cho bạn…"), the rotating generic one otherwise; and the place set the
 * turn has sent so far — the engine's `preliminary` fold the moment the rows land, the decision
 * once the prose is done — renders under the bubble, so a place turn is never a blank for the
 * 6–10 s its prose takes. The preliminary set is unranked and carries no pick; the section shows
 * it exactly so (no badge, no "Vì sao").
 */
@Composable
private fun AssistantStreamingRow(
    mascot: Int,
    streamingText: String,
    hint: String? = null,
    places: PlacesLiveView? = null,
    commerce: CommerceActionCallbacks = CommerceActionCallbacks(),
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .messageAppear(),
        horizontalArrangement = Arrangement.spacedBy(TappySpacing.lg), // gap-3 = 12px
    ) {
        Image(
            painter = painterResource(mascot),
            contentDescription = null,
            modifier = Modifier
                .padding(top = 2.dp)
                .size(32.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
            val smooth = rememberSmoothText(streamingText, active = true)
            if (smooth.isEmpty()) {
                Row(
                    modifier = Modifier.height(28.dp), // web h-7
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(TappySpacing.md), // gap-2 = 8px
                ) {
                    TypingDots()
                    Text(
                        text = hint ?: rememberRotatingHint(),
                        style = MaterialTheme.typography.bodySmall, // text-xs
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("turn-progress"),
                    )
                }
            } else {
                StreamingMarkdown(smooth)
            }
            places?.let { view ->
                PlaceDecisionSection(
                    places = view.renderOrder().map { it.toCardView() },
                    ranked = view.positionsRanked(),
                    mapsSearchUrl = view.mapsSearchUrl,
                    commerce = commerce,
                    shown = view.shown,
                    modifier = Modifier.testTag(if (view.preliminary) "place-decision-preliminary" else "place-decision-live"),
                )
            }
        }
    }
}

/**
 * The streaming reply rendered live (same bubble/typography as the final message) with a blinking ▋
 * cursor — web parity `streaming-cursor`. The snapshot is segmented every frame, so each
 * recommendation's photo gallery appears inline AT ITS POSITION while later text is still
 * streaming below it (web: formatMessage over the accumulated stream). A half-arrived trailing
 * `![…](…` is hidden until complete so raw URLs never flash mid-typewriter; the cursor rides the
 * last text segment (or stands alone right after a gallery).
 */
@Composable
private fun StreamingMarkdown(text: String) {
    val cursorOn = rememberCursorBlink()
    val segments = ChatResponseParser.segment(ChatResponseParser.trimPartialImage(text))
    TappyChatBubble(role = TappyChatRole.Assistant) {
        Column(verticalArrangement = Arrangement.spacedBy(TappySpacing.xs)) {
            if (segments.isEmpty()) {
                TappyMarkdown(if (cursorOn) "▋" else "")
            } else {
                segments.forEachIndexed { index, segment ->
                    val isLast = index == segments.lastIndex
                    when (segment) {
                        is ReplySegment.Text ->
                            TappyMarkdown(if (isLast && cursorOn) "${segment.markdown}▋" else segment.markdown)
                        is ReplySegment.Images -> {
                            ChatImageCarousel(segment.urls)
                            if (isLast) TappyMarkdown(if (cursorOn) "▋" else "")
                        }
                    }
                }
            }
        }
    }
}

/**
 * Web parity: `useSmoothText`. Reveals [target] a few chars per frame — `max(2, ceil(backlog/8))` —
 * so bursty network chunks turn into a smooth typewriter instead of jumping in blocks. Snaps to the
 * full text when [active] becomes false; resets to empty when the target shrinks (new message).
 */
@Composable
private fun rememberSmoothText(target: String, active: Boolean): String {
    val latestTarget = rememberUpdatedState(target)
    var shown by remember { mutableStateOf(if (active) "" else target) }
    LaunchedEffect(active) {
        if (!active) {
            shown = latestTarget.value
            return@LaunchedEffect
        }
        while (isActive) {
            val t = latestTarget.value
            shown = when {
                shown.length > t.length -> ""
                shown.length < t.length -> {
                    val gap = t.length - shown.length
                    val step = maxOf(2, ceil(gap / 8.0).toInt())
                    t.substring(0, minOf(t.length, shown.length + step))
                }
                else -> shown
            }
            withFrameNanos { }
        }
    }
    return shown
}

/** Rotating "thinking" hint, cycled every 1800ms (web parity THINK_HINTS). */
@Composable
private fun rememberRotatingHint(): String {
    val hints = listOf(
        stringResource(R.string.chat_think_hint_1),
        stringResource(R.string.chat_think_hint_2),
        stringResource(R.string.chat_think_hint_3),
    )
    var index by remember { mutableStateOf(0) }
    LaunchedEffect(Unit) {
        while (isActive) {
            delay(1800L)
            index = (index + 1) % hints.size
        }
    }
    return hints[index]
}

/** 1s step-end blink for the streaming cursor (web `@keyframes blink`). */
@Composable
private fun rememberCursorBlink(): Boolean {
    var on by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        while (isActive) {
            delay(500L)
            on = !on
        }
    }
    return on
}

/** Pre-first-token dots — web `pulseDot`: 6px circles, scale 0↔1 over 1.4s, staggered 0.2s/0.4s. */
@Composable
private fun TypingDots() {
    val transition = rememberInfiniteTransition(label = "typing")
    Row(
        horizontalArrangement = Arrangement.spacedBy(TappySpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(3) { index ->
            val scale by transition.animateFloat(
                initialValue = 0f,
                targetValue = 0f,
                animationSpec = infiniteRepeatable(
                    animation = keyframes {
                        durationMillis = 1400
                        0f at 0
                        1f at 560
                        0f at 1120
                        0f at 1400
                    },
                    repeatMode = RepeatMode.Restart,
                    initialStartOffset = StartOffset(index * 200),
                ),
                label = "dot$index",
            )
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        alpha = 0.5f + 0.5f * scale
                    }
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.onSurfaceVariant),
            )
        }
    }
}

/** Web `animate-slide-up`: translateY(10px)→0 + fade, 0.3s ease-out, once on first appearance. */
@Composable
private fun Modifier.messageAppear(): Modifier {
    var appeared by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { appeared = true }
    val progress by animateFloatAsState(
        targetValue = if (appeared) 1f else 0f,
        animationSpec = tween(durationMillis = 300, easing = LinearOutSlowInEasing),
        label = "msg-appear",
    )
    return this.graphicsLayer {
        alpha = progress
        translationY = (1f - progress) * 10.dp.toPx()
    }
}

/** Web `animate-fade-in`: opacity 0→1 over 0.2s, once on first appearance. */
@Composable
private fun Modifier.fadeIn(): Modifier {
    var appeared by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { appeared = true }
    val a by animateFloatAsState(
        targetValue = if (appeared) 1f else 0f,
        animationSpec = tween(durationMillis = 200),
        label = "fade-in",
    )
    return this.graphicsLayer { alpha = a }
}
