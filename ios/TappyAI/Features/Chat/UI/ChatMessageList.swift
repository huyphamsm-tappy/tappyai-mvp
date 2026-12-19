import SwiftUI

/// Scrollable message list — renders user and assistant bubbles matching Web layout.
struct ChatMessageList: View {
    let messages: [ChatMessage]
    let isStreaming: Bool
    let activeTool: String?
    let thinkHintIndex: Int
    let error: ChatError?
    let isAuthenticated: Bool
    let locale: String
    let conversationId: String?
    let hasMemory: Bool
    let tts: TTSManager
    let onRegenerate: () -> Void
    let onRetry: () -> Void
    let onFollowup: (String) -> Void
    let onCopy: (String) -> Void
    /// Share by message INDEX (not text): the share artifact needs the turn's structured data.
    let onShare: (Int) -> Void
    let onLogin: () -> Void
    let onLike: (Int, Bool) -> Void
    let onDislike: (Int, Bool) -> Void
    let onReport: (Int) -> Void
    let onSavePlaceManual: (String) -> Void
    let onSavePlaceFavorite: (String, String, String, String) -> Void
    let onZoomImage: (String) -> Void
    /// 18+ gate (see `ChatViewModel.declareGuestAge` / `submitDateOfBirth`).
    var ageSubmitting: Bool = false
    var ageFormError: String? = nil
    var onDeclareAge: (String) -> Void = { _ in }
    var onSubmitDateOfBirth: (_ day: String, _ month: String, _ year: String) -> Void = { _, _, _ in }
    var onEditDateOfBirth: () -> Void = {}
    var ageBlocked = AgeBlockedState()
    var onStartAgeCorrection: () -> Void = {}
    var onCancelAgeCorrection: () -> Void = {}
    /// `403 ai_consent_required` bubble: opens the AI-sharing consent sheet (see `ChatViewModel.reviewAIConsent`).
    var onReviewAIConsent: () -> Void = {}
    /// How the last reply ended when it was not a clean finish (see `ChatEndNotice`); nil = clean.
    var endNotice: ChatEndNotice? = nil
    /// «Tải câu trả lời» of a reply the connection lost or cut: reads the stored answer back.
    var onRecover: () -> Void = {}
    var recovering = false
    var recoverFailed = false
    /// The day the Deep Research reports come back (`yyyy-MM-dd`) when the last question ran as Thinking because none were left; nil otherwise.
    var deepResetOn: String? = nil
    /// The server's progress sentence for the thinking indicator (see `ThinkingIndicator.progressHint`).
    var progressHint: String? = nil
    /// Publishes a plan for «Xem kế hoạch đầy đủ trên Tappy» on the plan card (nil = the button stays inert).
    var planShare: PlanSharing? = nil
    /// The running turn's Deep Research card (`ChatViewModel.liveResearch`). The reply bubble being built carries the same card; this is
    /// the fallback for the one frame where the bubble has none yet, and it is never drawn next to the bubble's own.
    var liveResearch: ResearchStatus? = nil
    /// The running turn's charts (`ChatViewModel.liveCharts`), with the same fallback rule as `liveResearch`.
    var liveCharts: [ResearchChart] = []

    /// What the parser made of each reply (see `ParsedContentCache`); a reference, so reading it in `body` costs no redraw.
    @State private var parseCache = ParsedContentCache()
    /// Bumped to draw again when a streaming reply's last words were held back by the parse throttle.
    @State private var parseTick = 0
    /// How many of the latest messages the list draws; «Xem tin cũ hơn» adds `ChatListMode.window` more.
    @State private var shownRows = ChatListMode.window
    /// Whether the first and the last row are on screen: they drive the up / down arrows (web: the same jump buttons).
    @State private var atTop = true
    @State private var atBottom = true
    @State private var viewportHeight: CGFloat = 10_000
    /// Starts at the screen's width, not 0: with 0 the rows were laid out UNCLAMPED in the first pass (a reopened chat draws every row at once) and
    /// a wide row (a long trip plan) widened the whole stack before the real width arrived (owner UAT 05/12, a reopened chat).
    @State private var viewportWidth: CGFloat = UIScreen.main.bounds.width
    /// When the person last swiped the list and when it last followed the streaming text. A reference, so writing it draws nothing again.
    @State private var scrollClock = ScrollClock()

    var body: some View {
        ScrollViewReader { proxy in
            ScrollView {
                ChatRowsContainer(eager: ChatListMode.eagerRows(messageCount: messages.count)) {
                    Color.clear.frame(height: 1).id("top")
                        .background(GeometryReader { g in
                            Color.clear.preference(key: ChatTopMarkKey.self, value: g.frame(in: .named("chatScroll")).minY)
                        })

                    // Memory indicator while chatting
                    if hasMemory && !messages.isEmpty {
                        HStack(spacing: 4) {
                            Text("🧠")
                                .font(.system(size: 10))
                            Text(locale == "en"
                                 ? "Tappy is using your memory to answer"
                                 : "Tappy đang dùng trí nhớ của bạn để trả lời")
                                .font(.system(size: 11))
                                .foregroundStyle(TappyColor.textSecondary)
                        }
                        .padding(.bottom, Spacing.xs)
                    }

                    // A long conversation: only the latest rows are on the screen's list (all of them laid out, none lazily); the older ones
                    // come back with one tap. The list never has to estimate rows it has not drawn (the lazy list hung on that, 27/11).
                    if messages.count > shownRows {
                        Button {
                            shownRows += ChatListMode.window
                        } label: {
                            Text(verbatim: LocalizationManager.currentLanguageCode == "en" ? "Show earlier messages" : "Xem tin cũ hơn")
                                .font(TappyFont.footnote.weight(.medium))
                                .foregroundStyle(TappyColor.primary)
                                .frame(maxWidth: .infinity)
                                .padding(.vertical, Spacing.xs)
                        }
                        .buttonStyle(.plain)
                        .accessibilityIdentifier("chat-show-earlier")
                    }

                    ForEach(Array(messages.enumerated()).suffix(shownRows), id: \.element.id) { index, msg in
                        if msg.isUser {
                            UserBubble(content: msg.content, attachments: msg.attachments)
                        } else if isStreaming && index == messages.count - 1 && msg.content.isEmpty {
                            // The reply being written has no text yet: the thinking indicator below stands for it. An empty bubble here
                            // was the blank screen while Tappy thought (a second question showed nothing but an avatar).
                            EmptyView()
                        } else {
                            let isLast = index == messages.count - 1
                            // Parsed once per finished reply; the reply being written at most every ~50 ms (`ParsedContentCache`), so a long
                            // streaming report does not re-parse the whole conversation on every token. `parseTick` is read so a throttled
                            // pass is drawn again once the words pause.
                            let _ = parseTick
                            let parsed = parseCache.parsed(id: msg.id, content: msg.content, isStreaming: isStreaming && isLast,
                                                           now: ProcessInfo.processInfo.systemUptime)
                            // The partner and «more» link lines leave the text and come back as tiles under the answer.
                            let partner = PartnerLinks.extract(parsed.text)
                            AssistantBubble(
                                msgId: msg.id,
                                messageIndex: index,
                                conversationId: conversationId,
                                content: partner.text,
                                partnerLinks: partner.partners,
                                moreLinks: partner.more,
                                images: parsed.images,
                                // the Deep Research card: the reply's own, or the running turn's while this is the reply being built
                                research: msg.research ?? (isLast && isStreaming ? liveResearch : nil),
                                reportDocument: msg.reportDocument,
                                charts: msg.charts.isEmpty && isLast && isStreaming ? liveCharts : msg.charts,
                                docMedia: msg.docMedia,
                                safetyCards: msg.safetyCards,
                                presentation: msg.presentation,
                                subjectImages: msg.subjectImages,
                                segments: parsed.segments,
                                chartLang: locale == "vi" ? "vi" : "en",
                                isStreaming: isStreaming && isLast,
                                status: msg.status,
                                ctaButtons: parsed.ctaButtons,
                                plan: parsed.plan,
                                planJSON: parsed.planJSON,
                                planShare: planShare,
                                shopping: parsed.shopping,
                                // LIVE first, DURABLE as the fallback — and never both, or the
                                // turn would show the same places twice. The live annotation is
                                // the richer projection and exists for the session that produced
                                // the turn; it is never persisted, so a reopened conversation has
                                // only the durable block, which is what that block is for.
                                // The server's places show as sent: the web draws them all (it has no itinerary filter).
                                places: msg.livePlaces.map { $0.renderOrder().map { $0.toCardView() } }
                                    ?? parsed.places.compactMap { $0.toCardView() },
                                placesMapsURL: msg.livePlaces?.mapsSearchUrl,
                                placesShown: msg.livePlaces?.shown,
                                placesDomain: msg.livePlaces?.domain,
                                hasRawText: !msg.content.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty,
                                followups: isLast && !isStreaming ? parsed.followups : [],
                                media: parsed.media,
                                isLastMessage: isLast,
                                tts: tts,
                                onRegenerate: isLast ? onRegenerate : nil,
                                onFollowup: onFollowup,
                                onCopy: { onCopy(parsed.text) },
                                onShare: { onShare(index) },
                                onLike: { onLike(index, $0) },
                                onDislike: { onDislike(index, $0) },
                                onReport: { onReport(index) },
                                onSavePlaceManual: onSavePlaceManual,
                                onSavePlaceFavorite: onSavePlaceFavorite,
                                onZoomImage: onZoomImage
                            )
                            // Drawing marks for the diagnostics (lengths only): a frozen screen leaves the last mark it reached.
                            .onAppear {
                                DiagnosticSnapshot.shared.record("chat list: reply drawn index=\(index) chars=\(msg.content.count) streaming=\(isStreaming && isLast)")
                            }
                        }
                    }

                    // Thinking indicator
                    if isStreaming && waitingForReply {
                        ThinkingIndicator(
                            activeTool: activeTool,
                            thinkHintIndex: thinkHintIndex,
                            locale: locale,
                            progressHint: progressHint
                        )
                    }

                    // Error state
                    if let error, !isStreaming {
                        ChatErrorBanner(
                            error: error,
                            isAuthenticated: isAuthenticated,
                            onRetry: onRetry,
                            onLogin: onLogin,
                            ageSubmitting: ageSubmitting,
                            ageFormError: ageFormError,
                            onDeclareAge: onDeclareAge,
                            onSubmitDateOfBirth: onSubmitDateOfBirth,
                            onEditDateOfBirth: onEditDateOfBirth,
                            ageBlocked: ageBlocked,
                            onStartAgeCorrection: onStartAgeCorrection,
                            onCancelAgeCorrection: onCancelAgeCorrection,
                            onReviewAIConsent: onReviewAIConsent
                        )
                    }

                    // A reply that did not finish cleanly says so under itself (web `chat.streamCut` /
                    // `chat.turnIncomplete` / `chat.turnInterrupted`); a cut reply also offers «answer again».
                    if let endNotice, error == nil, !isStreaming {
                        ChatEndNoticeView(notice: endNotice, onRegenerate: onRegenerate,
                                          onRecover: onRecover, recovering: recovering, recoverFailed: recoverFailed)
                    }

                    // Web `chat.deepExhausted`: a report asked for with none left this month ran as Thinking. One fixed sentence, never the model's.
                    if let deepResetOn, error == nil, !isStreaming {
                        Text(String(format: NSLocalizedString("chat.deepExhausted", comment: ""), DeepResetHeader.displayDate(deepResetOn)))
                            .font(.system(size: 12)).foregroundStyle(TappyColor.textSecondary)
                            .padding(.leading, 44)
                            .accessibilityIdentifier("deep-exhausted-note")
                    }

                    // Read-aloud notice. Deliberately NOT folded into ChatErrorBanner: that models
                    // chat/auth failures with retry and login actions, and read-aloud has neither —
                    // the reply is already on screen and the only thing that failed is the audio.
                    // Stopping playback sets no message, so pressing stop shows nothing.
                    if let ttsNotice = tts.errorMessage {
                        Text(ttsNotice)
                            .font(.footnote)
                            .foregroundColor(.secondary)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .padding(.vertical, Spacing.xs)
                    }

                    Color.clear.frame(height: 1).id("bottom")
                        .background(GeometryReader { g in
                            Color.clear.preference(key: ChatBottomMarkKey.self, value: g.frame(in: .named("chatScroll")).maxY)
                        })
                }
                // The rows are held to the phone's width, whatever any one of them asks for. A row that wants more than it is offered (a
                // chip row, a carousel, a table, a long unbreakable line) used to widen the whole non-lazy stack, so every answer was laid
                // out wider than the screen and cut off on both sides (owner UAT 30/11, a reopened chat). One rule here covers every kind of
                // answer; what is still wider than the column is clipped at the column's edge, never allowed to move the rest.
                .frame(width: viewportWidth > 0 ? max(0, viewportWidth - Spacing.md * 2) : nil, alignment: .leading)
                .clipped()
                .padding(.horizontal, Spacing.md)
                .padding(.vertical, Spacing.md)
            }
            // The arrows follow where the first and last row really are, measured in the scroll view's own space. onAppear/onDisappear
            // cannot tell: a non-lazy list (the freeze mitigation of 27/11, `eager`) "appears" every row at once and never disappears one, so
            // atBottom stayed true and the down arrow vanished in a long chat. A row that is not built reports nothing (nil) = not on screen.
            .coordinateSpace(name: "chatScroll")
            .background(GeometryReader { g in
                Color.clear
                    .onAppear { viewportHeight = g.size.height; viewportWidth = g.size.width }
                    .onChange(of: g.size.height) { viewportHeight = $0 }
                    .onChange(of: g.size.width) { viewportWidth = $0 }
            })
            .onPreferenceChange(ChatTopMarkKey.self) { y in
                let value = y.map { $0 > -40 } ?? false
                if value != atTop { atTop = value }
            }
            .onPreferenceChange(ChatBottomMarkKey.self) { y in
                let value = y.map { $0 < viewportHeight + 80 } ?? false
                if value != atBottom { atBottom = value }
            }
            .onChange(of: messages.count) { _ in
                // No animation and not inside this layout pass: an animated jump to a not-yet-measured row of the lazy list, started in the
                // same pass that adds the row, is the suspected cause of the list freezing when the second question is sent (diagnostics
                // 27/11: main thread stalled at the start of turn 2 and never came back). The down arrow below keeps its own animated jump.
                DiagnosticSnapshot.shared.record("chat list: message count changed, scrolling to the bottom")
                DispatchQueue.main.async {
                    proxy.scrollTo("bottom", anchor: .bottom)
                    DiagnosticSnapshot.shared.record("chat list: scrolled to the bottom")
                }
            }
            // The error card is not a message: bring it into view when it appears (it sat below the fold, behind the keyboard).
            .onChange(of: error) { newError in
                if newError != nil {
                    withAnimation(.easeOut(duration: 0.2)) { proxy.scrollTo("bottom", anchor: .bottom) }
                }
            }
            .onChange(of: isStreaming) { streaming in
                DiagnosticSnapshot.shared.record("chat list: streaming=\(streaming), messages=\(messages.count)")
            }
            .scrollDismissesKeyboard(.interactively)
            // The parse throttle holds back words that arrived inside its interval; when the tokens pause, draw once more so they show.
            .task(id: messages.last?.content.utf8.count ?? 0) { @MainActor in
                try? await Task.sleep(nanoseconds: 80_000_000)
                if parseCache.hasPendingRefresh { parseTick &+= 1 }
            }
            .onChange(of: messages.last?.content) { _ in
                guard isStreaming else { return }
                let now = Date()
                // The person is reading (a swipe in the last 3 s) away from the bottom: the list is not pulled back under their finger.
                // Before, every word jumped the list to the bottom, so swiping up to read a streaming answer fought the app and looked frozen.
                if now.timeIntervalSince(scrollClock.lastDrag) < 3, !atBottom { return }
                // At most ~6 jumps a second: each one lays out the whole list.
                guard now.timeIntervalSince(scrollClock.lastAuto) > 0.16 else { return }
                scrollClock.lastAuto = now
                proxy.scrollTo("bottom", anchor: .bottom)
            }
            .simultaneousGesture(DragGesture(minimumDistance: 8).onChanged { _ in scrollClock.lastDrag = Date() })
            .overlay(alignment: .bottomTrailing) { jumpButtons(proxy: proxy) }
        }
    }

    /// The up / down arrows of the web chat: shown only when the first or the last row is off screen.
    @ViewBuilder
    private func jumpButtons(proxy: ScrollViewProxy) -> some View {
        VStack(spacing: Spacing.xs) {
            if !atTop { jumpButton("chevron.up", id: "top", anchor: .top, proxy: proxy) }
            if !atBottom { jumpButton("chevron.down", id: "bottom", anchor: .bottom, proxy: proxy) }
        }
        .padding(.trailing, Spacing.xxs)
        .padding(.bottom, Spacing.xs)
    }

    private func jumpButton(_ symbol: String, id: String, anchor: UnitPoint, proxy: ScrollViewProxy) -> some View {
        Button {
            withAnimation(.easeOut(duration: 0.25)) { proxy.scrollTo(id, anchor: anchor) }
        } label: {
            Image(systemName: symbol)
                .font(.system(size: 12, weight: .bold))
                .foregroundStyle(TappyColor.primary)
                .frame(width: 30, height: 30)
                // Smaller and see-through: at 38 pt and solid the arrows hid the end of the answer's lines (owner UAT 02/12).
                .background(TappyColor.surface.opacity(0.82), in: Circle())
                .overlay(Circle().stroke(TappyColor.border.opacity(0.7), lineWidth: 1))
                .frame(width: 44, height: 44)   // the touch target stays finger-sized
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityIdentifier("chat-jump-\(id)")
    }

    private var waitingForReply: Bool {
        guard let last = messages.last else { return true }
        if last.role == .user { return true }
        return last.content.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
    }
}

// MARK: - User Bubble

private struct UserBubble: View {
    let content: String
    var attachments: [ChatAttachment] = []

    var body: some View {
        HStack {
            Spacer(minLength: Spacing.lg)   // was xxl: the person's own message gets more of the width
            VStack(alignment: .trailing, spacing: Spacing.xxs) {
                // The photos and documents sent with the question (web: above the text, which is hidden when empty).
                ForEach(attachments) { attachment in
                    switch attachment.kind {
                    case .image: AttachmentPhotoView(attachment: attachment)
                    case .pdf, .word, .excel: AttachmentPdfChip(name: attachment.name, symbol: attachment.kind.symbol)
                    }
                }
                if attachments.isEmpty || !content.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                    Text(content)
                        .font(TappyFont.body)
                        .foregroundStyle(.white)
                        .padding(.horizontal, Spacing.md)
                        .padding(.vertical, Spacing.sm)
                        // web: the person's bubble is #0062CC, all corners round except a nearly square bottom-right
                        .background(ChatTheme.userBubble)
                        .clipShape(UserBubbleShape(radius: ChatTheme.userBubbleRadius, squareCorner: ChatTheme.userBubbleSquareCorner))
                }
                // the answers have their action bar; the question has its copy button (web UserMessageCopy)
                UserMessageCopyButton(text: content)
            }
        }
    }
}

/// Rounded rectangle whose bottom-right corner has a small radius (iOS 16 has no UnevenRoundedRectangle).
private struct UserBubbleShape: Shape {
    var radius: CGFloat
    var squareCorner: CGFloat

    func path(in rect: CGRect) -> Path {
        let r = min(radius, min(rect.width, rect.height) / 2)
        let s = min(squareCorner, r)
        var p = Path()
        p.move(to: CGPoint(x: rect.minX + r, y: rect.minY))
        p.addLine(to: CGPoint(x: rect.maxX - r, y: rect.minY))
        p.addRelativeArc(center: CGPoint(x: rect.maxX - r, y: rect.minY + r), radius: r,
                         startAngle: .degrees(-90), delta: .degrees(90))
        p.addLine(to: CGPoint(x: rect.maxX, y: rect.maxY - s))
        p.addRelativeArc(center: CGPoint(x: rect.maxX - s, y: rect.maxY - s), radius: s,
                         startAngle: .degrees(0), delta: .degrees(90))
        p.addLine(to: CGPoint(x: rect.minX + r, y: rect.maxY))
        p.addRelativeArc(center: CGPoint(x: rect.minX + r, y: rect.maxY - r), radius: r,
                         startAngle: .degrees(90), delta: .degrees(90))
        p.addLine(to: CGPoint(x: rect.minX, y: rect.minY + r))
        p.addRelativeArc(center: CGPoint(x: rect.minX + r, y: rect.minY + r), radius: r,
                         startAngle: .degrees(180), delta: .degrees(90))
        p.closeSubpath()
        return p
    }
}

// MARK: - Assistant Bubble

private struct AssistantBubble: View {
    let msgId: String
    let messageIndex: Int
    let conversationId: String?
    let content: String
    /// The partner links (Vexere, Agoda, Lazada) and the other platforms the text carried, as tiles under the answer.
    var partnerLinks: [PartnerLink] = []
    var moreLinks: [PartnerLink] = []
    let images: [ParsedImage]
    /// The Deep Research card of this reply; drawn above its text (nil on every other reply).
    var research: ResearchStatus? = nil
    /// A stored reply the server calls a report (a reopened conversation): drawn as the report's summary card and full page, as when it was written.
    var reportDocument: ReportDocumentInfo? = nil
    /// The report's charts (empty on every other reply): each drawn under the section it names, the rest after the text (`ArticleLayout`).
    var charts: [ResearchChart] = []
    /// The pictures that go under the answer's headings / list items (`tappy.doc_media.v1`; empty on every other reply).
    var docMedia: [DocMediaItem] = []
    /// The emergency hotlines of this reply (`tappy.safety.v1`), drawn as a card with call buttons (empty on every other reply).
    var safetyCards: [EmergencyCardItem] = []
    /// The blocks the model declared (`tappy.presentation.v1`) and the pictures found for them (`tappy.subject_images.v1`); nil on every other reply.
    var presentation: PresentationFrame? = nil
    var subjectImages: SubjectImagesFrame? = nil
    /// The reply's prose and pictures in the order written (`ParsedContent.segments`).
    var segments: [ReplySegment] = []
    /// "vi" or "en": the language the charts' figures are written in.
    var chartLang: String = "en"
    let isStreaming: Bool
    let status: MessageStatus
    let ctaButtons: [CTAButton]

    /// The reply's buttons without the ones the place cards of this reply already carry.
    private var shownCTAButtons: [CTAButton] {
        PresentationRules.ctaButtonsNotOnPlaces(ctaButtons, placeURLs: places.flatMap { $0.actions.map(\.url) })
    }
    let plan: TappyPlan?
    /// The `[TAPPY_PLAN]` block verbatim and the publisher, for the plan card's full-plan button.
    var planJSON: String? = nil
    var planShare: PlanSharing? = nil
    /// D1 — the shopping decision for this turn, when the reply carried one.
    /// Defaulted so existing call sites keep compiling unchanged.
    var shopping: ShoppingDecisionView? = nil
    /// The turn's place cards, already projected from whichever payload was available.
    var places: [PlaceCardView] = []
    /// The «Xem tất cả trên bản đồ» link and the fold size, from the live annotation only.
    var placesMapsURL: String? = nil
    var placesShown: Int? = nil
    /// The live decision's domain («hotel», «food», ...): it names the section of a trip answer («Gợi ý chỗ ở»).
    var placesDomain: String? = nil
    /// The reply has text on the wire (before the markers are removed); with nothing visible left, the message says it cannot be shown.
    var hasRawText = false
    /// The page of a tapped link that opens in the quick-read sheet (web LinkDrawer); nil when no sheet is open.
    @State private var readerLink: ReaderTarget?
    /// The whole report of a finished Deep Research reply, opened from its summary card (web: the report card opens the full text).
    let followups: [String]
    /// The turn's news pictures / subject cards (`[TAPPY_MEDIA]`, already host-checked).
    var media: [MediaBlock] = []
    let isLastMessage: Bool
    let tts: TTSManager
    var onRegenerate: (() -> Void)?
    let onFollowup: (String) -> Void
    let onCopy: () -> Void
    let onShare: () -> Void
    let onLike: (Bool) -> Void
    let onDislike: (Bool) -> Void
    let onReport: () -> Void
    let onSavePlaceManual: (String) -> Void
    let onSavePlaceFavorite: (String, String, String, String) -> Void
    let onZoomImage: (String) -> Void

    var body: some View {
        // Mockup v206: the mascot and «TappyAI» on a line of their own, the answer under it across the whole width (no avatar column on the left).
        VStack(alignment: .leading, spacing: Spacing.xs) {
            HStack(spacing: 6) {
                TappyAvatar(size: 26)
                    // The quick-read sheet of a tapped link, anchored here (outside the link scope, so the sheet's own "open the original" link is a
                    // plain link, never read again; and no extra row in the bubble).
                    .background(Color.clear.sheet(item: $readerLink) { LinkReaderSheet(target: $0).presentationDetents([.medium, .large]) })
                Text(verbatim: "TappyAI").font(.system(size: 12, weight: .bold)).foregroundStyle(BlockTheme.sky)
            }

            VStack(alignment: .leading, spacing: Spacing.xs) {
                // Deep Research: the card above its report (web: the card before the message content)
                if let research {
                    ResearchCardView(status: research, report: isStreaming ? nil : content, charts: charts, lang: chartLang,
                                     onOpenLink: { UIApplication.shared.open($0) },
                                     onRetry: onRegenerate)
                }

                if isUnreadable {
                    UnreadableMessageView(onRetry: onRegenerate, onCopy: onCopy)
                } else if research != nil || reportDocument != nil, !isStreaming, !content.isEmpty {
                    // web: a finished research report shows as a summary card; the full text opens from it. A reopened conversation draws
                    // the same card for a reply the server marked as a report.
                    ReportSummaryCard(report: content, title: research?.title ?? reportDocument?.title ?? "", links: research?.links ?? [],
                                      charts: charts, lang: chartLang)
                } else if let parts = articleParts {
                    // An answer with structure (heading, list, table, ...), charts or section pictures, or a picture in the middle of its text:
                    // drawn block by block, each chart / picture right under the section it names (web ArticleAnswer, Android ArticleViews)
                    // The cards the reply carries (subject pictures and cards, places, trip, products) stand right after its OPENING paragraph, as on
                    // the web (the lead, then the cards, then the rest of the text), not under the whole text. One rule for every reply.
                    ForEach(Array(parts.enumerated()), id: \.offset) { index, part in
                        if index == 0, case .blocks(let blocks) = part, let first = blocks.first, case .paragraph = first {
                            MarkdownBlocksView(blocks: [first], foldable: false).readerLinks { readerLink = $0 }
                            embeddedBlocks
                            if blocks.count > 1 {
                                MarkdownBlocksView(blocks: Array(blocks.dropFirst()), foldable: true).readerLinks { readerLink = $0 }
                            }
                        } else {
                            articlePartView(part).readerLinks { readerLink = $0 }
                        }
                    }
                    if !Self.leadPlaced(parts) { embeddedBlocks }
                } else {
                    // Message text: the opening paragraph, the cards, the rest.
                    let split = Self.splitLead(content)
                    if !content.isEmpty {
                        Text(ContentParser.renderMarkdown(split.lead))
                            .readerLinks { readerLink = $0 }
                            .font(TappyFont.body)
                            .foregroundStyle(ChatTheme.text)
                            .selectable(!isStreaming)
                            .fixedSize(horizontal: false, vertical: true)
                    }
                    if !split.rest.isEmpty || content.isEmpty { embeddedBlocks }
                    if !split.rest.isEmpty {
                        Text(ContentParser.renderMarkdown(split.rest))
                            .readerLinks { readerLink = $0 }
                            .font(TappyFont.body)
                            .foregroundStyle(ChatTheme.text)
                            .selectable(!isStreaming)
                            .fixedSize(horizontal: false, vertical: true)
                    }
                    if split.rest.isEmpty, !content.isEmpty { embeddedBlocks }

                    // Inline image strip
                    if !images.isEmpty {
                        ChatImageStrip(images: images, onZoom: onZoomImage)
                    }
                }

                // The partner links as tiles (owner UAT 27/11), once the reply is complete.
                if !isStreaming, !(partnerLinks.isEmpty && moreLinks.isEmpty) {
                    PartnerLinkTiles(partners: partnerLinks, more: moreLinks)
                }

                // "Nguồn · N": the pages the finished answer links to (web SourcesFooter). A research report lists its own sources on its card.
                if research == nil, reportDocument == nil, !isStreaming, status == .complete {
                    SourcesFooterView(sources: AnswerSources.of(content))
                        .readerLinks { readerLink = $0 }
                }

                // «Dùng gói Pro…» under a finished answer of a Free account, while the plans are on sale (web ProUpsellNote).
                if !isStreaming, status == .complete {
                    ProUpsellNote()
                }

                // The questions and the booking handoff the model declared (web `declaredNode`): under the answer, drawn once it is complete.
                if let other = otherPresentation, !isStreaming {
                    PresentationBlocksView(frame: other, onSend: { onFollowup($0) }, disabled: !isLastMessage,
                                           subjectImages: subjectImages?.images ?? [:], galleryImages: subjectImages?.gallery ?? [:])
                }

                // The emergency hotlines, one tap each (web: the safety card under the reply)
                if !safetyCards.isEmpty {
                    EmergencyCardView(cards: safetyCards)
                }

                // Full action bar (not streaming)
                if !isStreaming && !content.isEmpty {
                    MessageActionBar(
                        msgId: msgId,
                        messageIndex: messageIndex,
                        conversationId: conversationId,
                        text: content,
                        isSpeaking: tts.speakingMsgId == msgId,
                        isPaused: tts.isPaused,
                        ttsElapsed: tts.elapsed,
                        ttsTotal: tts.totalSecs,
                        ttsSpeed: tts.speed,
                        onCopy: onCopy,
                        onShare: onShare,
                        onSpeak: { tts.speakResolvingLanguage(msgId: msgId, text: content) },
                        onTTSPause: { tts.togglePause() },
                        onTTSStop: { tts.stop() },
                        onTTSSkipBack: { tts.skipBack() },
                        onTTSSkipForward: { tts.skipForward() },
                        onTTSSpeedChange: { tts.changeSpeed($0) },
                        onRegenerate: onRegenerate,
                        onLike: onLike,
                        onDislike: onDislike,
                        onReport: onReport
                    )
                }

                // Streaming cursor (blinking ▋ matching Web's streaming-cursor)
                if isStreaming && !content.isEmpty {
                    StreamingCursor()
                }

                // Save place button
                if !isStreaming, ContentParser.replyHasSavablePlace(text: content, buttons: ctaButtons, hasPlaceCards: !places.isEmpty) {
                    SavePlaceButton(
                        text: content,
                        buttons: ctaButtons,
                        onSave: onSavePlaceManual
                    )
                }

                // CTA buttons with favorite toggle
                // Buttons a place card already offers are not repeated under the answer (layout step 5, spec §5.1).
                if !shownCTAButtons.isEmpty {
                    ChatFlowLayout(spacing: Spacing.xs) {
                        ForEach(shownCTAButtons) { btn in
                            HStack(spacing: 4) {
                                CTAButtonView(button: btn)
                                if btn.type == "internal_booking",
                                   let place = ContentParser.parsePlaceFromUrl(btn.url) {
                                    FavoriteToggle(
                                        placeId: place.placeId,
                                        placeName: place.name,
                                        placeAddress: place.address,
                                        placeType: place.type,
                                        onToggle: onSavePlaceFavorite
                                    )
                                }
                            }
                        }
                    }
                }

                // Follow-up chips
                if !followups.isEmpty {
                    ChatFlowLayout(spacing: Spacing.xs) {
                        ForEach(Array(followups.enumerated()), id: \.offset) { _, f in
                            Button { onFollowup(f) } label: {
                                Text(f)
                                    .font(TappyFont.caption)
                                    .foregroundStyle(TappyColor.textSecondary)
                                    .padding(.horizontal, Spacing.sm)
                                    .padding(.vertical, Spacing.xxs)
                                    .background(TappyColor.surface)
                                    .clipShape(RoundedRectangle(cornerRadius: Radius.pill, style: .continuous))
                            }
                            .buttonStyle(.plain)
                        }
                    }
                }
            }
        }
    }

    // MARK: The cards that stand after the opening paragraph

    /// The model's declared frame as the page draws it (profiles are drawn by the subject / place cards, never a third time).
    private var framedPresentation: PresentationFrame? {
        guard let presentation, presentation.hasBlocks else { return nil }
        return AnswerBlockAssembly.frameWithoutProfiles(
            PresentationRules.framed(presentation, hasPlaces: !places.isEmpty, textHasTable: PresentationRules.textHasTable(content)))
    }

    /// The gallery and the comparison table of the frame: they open the answer, right after its first paragraph (web `subjectsNode`).
    private var subjectPresentation: PresentationFrame? {
        guard let frame = framedPresentation else { return nil }
        let kept = frame.blocks.filter { block in
            switch block {
            case .gallery, .compare: return true
            default: return false
            }
        }
        return kept.isEmpty ? nil : PresentationFrame(blocks: kept, links: frame.links)
    }

    /// The questions and the booking handoff: under the answer.
    private var otherPresentation: PresentationFrame? {
        guard let frame = framedPresentation else { return nil }
        // When the hotel cards carry their own «Đặt phòng» (the provider's page for THAT hotel), one more booking button at the bottom is a
        // duplicate that points at no hotel in particular (owner UAT 05/12).
        let cardsBook = placeEntries.contains { $0.place.stayOffer?.url != nil }
        let kept = frame.blocks.filter { block in
            switch block {
            case .gallery, .compare: return false
            case .booking(_, let kind, _, _, _, _): return !(cardsBook && kind == .hotel)
            default: return true
            }
        }
        return kept.isEmpty ? nil : PresentationFrame(blocks: kept, links: frame.links)
    }

    /// Everything the reply carries as cards, in the web's order: the gallery and table, the subject cards, the trip, the places, the news / option
    /// blocks, the products. Drawn once the reply is complete (a half-arrived card is not a card), the trip while it streams like before.
    @ViewBuilder private var embeddedBlocks: some View {
        if let subject = subjectPresentation, !isStreaming {
            PresentationBlocksView(frame: subject, onSend: { onFollowup($0) }, disabled: true,
                                   subjectImages: subjectImages?.images ?? [:], galleryImages: subjectImages?.gallery ?? [:])
        }
        // The subject cards (person, company, thing): the model's profile points joined with the Wikipedia entity of the same name, once.
        // None when place cards are on the page (their points are in those cards).
        if !isStreaming, !subjectEntries.isEmpty {
            EntityKnowledgeBlock(entries: subjectEntries, subjectImages: subjectImages?.images ?? [:], title: profilesTitle)
                .readerLinks { readerLink = $0 }
        }
        // The trip answer: overview, the days, the budget, the PDF; its places ride inside it once the reply is complete.
        if let plan {
            ItineraryBlock(plan: plan, stopImages: subjectImages?.stops ?? [:],
                           // A trip plan stands alone: the stops are in its days. The place cards that follow it were extra, unasked
                           // recommendations (owner UAT 05/12: asked for a day out, got a list of venues after the plan).
                           placeEntries: [], placesTitle: tripPlacesTitle,
                           mapsSearchURL: placesMapsURL, placesShown: placesShown)
        }
        // The place decision (a reply without a plan draws its places here).
        if !places.isEmpty, !isStreaming, plan == nil {
            PlaceBlockList(entries: placeEntries, mapsSearchURL: placesMapsURL, shown: placesShown)
                .environment(\.savePlaceAction, onSavePlaceFavorite)
        }
        // News pictures / option cards: only validated blocks, only once the reply is complete.
        if !shownMedia.isEmpty, !isStreaming {
            MediaBlocksView(blocks: shownMedia)
                .readerLinks { readerLink = $0 }
        }
        // The product list, «Nói gọn» and the comparison sheet: all from this one decision (`ProductListBlock`).
        if let shopping, !isStreaming {
            ProductListBlock(decision: shopping)
        }
    }

    /// The title the model gave its subject cards («Tin rao MacBook Pro cũ đáng xem»): the section's eyebrow.
    private var profilesTitle: String? {
        guard let presentation else { return nil }
        for block in presentation.blocks {
            if case .profiles(_, let title, _) = block, let title, !title.isEmpty { return title }
        }
        return nil
    }

    /// The first paragraph of a plain-text reply and the rest (split at the first blank line); the rest is empty for a one-paragraph reply.
    static func splitLead(_ text: String) -> (lead: String, rest: String) {
        guard let range = text.range(of: "\n\n") else { return (text, "") }
        let lead = String(text[..<range.lowerBound])
        let rest = String(text[range.upperBound...]).trimmingCharacters(in: .whitespacesAndNewlines)
        return (lead, rest)
    }

    /// Whether the laid-out answer opens with a paragraph the cards can follow (then `articleParts` places them there itself).
    static func leadPlaced(_ parts: [ArticlePart]) -> Bool {
        guard case .blocks(let blocks)? = parts.first, case .paragraph? = blocks.first else { return false }
        return true
    }

    /// The place cards with the points of the same-name profile merged in (`AnswerBlockAssembly`): one card per place, as the web draws it.
    private var placeEntries: [AnswerBlockAssembly.PlaceEntry] {
        AnswerBlockAssembly.entries(places: places, profiles: AnswerBlockAssembly.profileItems(presentation))
    }

    private var attributedContent: AttributedString {
        ContentParser.renderMarkdown(content)
    }

    /// The `[TAPPY_MEDIA]` blocks drawn under the answer: the subject cards the model declared replace the server's own subject row (web
    /// `entities && !profilesNode`): one look, never both.
    private var shownMedia: [MediaBlock] {
        // The subject entities are drawn by `EntityKnowledgeBlock` (joined with the model's profile of the same name), never here.
        media.filter { block in
            if case .entities = block { return false }
            return true
        }
    }

    /// The subject cards of this reply (`AnswerBlockAssembly.entities`).
    private var subjectEntries: [AnswerBlockAssembly.EntityEntry] {
        AnswerBlockAssembly.entities(profiles: AnswerBlockAssembly.profileItems(presentation), media: media, hasPlaces: !places.isEmpty)
    }

    /// Layout step 2 (spec §D): a reply that has text on the wire but nothing the phone can show (every part of it is a marker or a block that
    /// draws nothing) says so, with «Thử lại» and «Sao chép», instead of leaving an empty bubble. One message failing never breaks the others.
    private var isUnreadable: Bool {
        !isStreaming && hasRawText && content.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
            && plan == nil && places.isEmpty && !(presentation?.hasBlocks ?? false) && research == nil && media.isEmpty
            && safetyCards.isEmpty && shopping == nil && images.isEmpty && docMedia.isEmpty
    }

    /// The header of the places inside a trip answer, by what the decision is about; nil for a domain the app has no word for.
    private var tripPlacesTitle: String? {
        let domain = (placesDomain ?? "").lowercased()
        if ["hotel", "stay", "lodging", "accommodation"].contains(where: { domain.contains($0) }) { return NSLocalizedString("trip.places.stays", comment: "") }
        if ["food", "restaurant", "cafe", "eat"].contains(where: { domain.contains($0) }) { return NSLocalizedString("trip.places.food", comment: "") }
        return NSLocalizedString("trip.places.generic", comment: "")
    }

    /// The laid-out answer, or nil when the reply is plain prose (then the single text view above draws it, as it always did).
    private var articleParts: [ArticlePart]? {
        ArticleLayout.layout(segments: segments, media: docMedia, charts: charts)
    }

    @ViewBuilder
    private func articlePartView(_ part: ArticlePart) -> some View {
        switch part {
        case .blocks(let blocks):
            MarkdownBlocksView(blocks: blocks, foldable: true)
        case .chart(let chart):
            // Deep Research: the report's chart under the section it names
            ResearchChartView(chart: chart, lang: chartLang)
        case .picture(let item):
            ArticlePictureView(item: item, onZoom: onZoomImage)
        case .images(let pictures):
            ChatImageStrip(images: pictures, onZoom: onZoomImage)
        }
    }
}


/// Timestamps the message list reads while a reply streams (see `ChatMessageList.body`). Not published: changing them draws nothing.
private final class ScrollClock {
    var lastDrag = Date.distantPast
    var lastAuto = Date.distantPast
}

private extension View {
    /// Text selection adds layout work to every update of the text; it is on once the reply has finished, off while the words are arriving.
    ///
    /// 27/11: NOT toggled any more. The switch from disabled to enabled happened at the exact moment a reply finished, and that is where the screen
    /// froze for the owner (diagnostics: the stream finished, the answer was drawn, then silence; also a stall when the next turn began). Switching
    /// changes the view's identity, so the whole reply text is rebuilt with selection on, and selection on a long text with links is heavy. The text
    /// stays unselectable in this plain-text path (Copy under the reply copies it); a suspect change until the stall stack says otherwise.
    @ViewBuilder func selectable(_ on: Bool) -> some View {
        self.textSelection(.disabled)
    }
}

// MARK: - Thinking Indicator

private struct ThinkingIndicator: View {
    let activeTool: String?
    let thinkHintIndex: Int
    let locale: String
    /// The server's own sentence for what the pipeline is doing now (`tappy.progress.v1`), in the turn's
    /// language. Shown in place of the rotating generic hint while it is set.
    var progressHint: String? = nil

    var body: some View {
        HStack(alignment: .top, spacing: Spacing.xs) {
            TappyAvatar()

            HStack(spacing: Spacing.xs) {
                HStack(spacing: 3) {
                    ForEach(0..<3) { i in
                        Circle()
                            .fill(TappyColor.textSecondary)
                            .frame(width: 6, height: 6)
                            .opacity(0.6)
                            .animation(.easeInOut(duration: 0.6).repeatForever().delay(Double(i) * 0.2), value: thinkHintIndex)
                    }
                }

                Text(hintText)
                    .font(TappyFont.caption)
                    .foregroundStyle(TappyColor.textSecondary)
                    .animation(.easeIn(duration: 0.15), value: hintText)
            }
        }
    }

    private var hintText: String {
        if let progressHint { return progressHint }
        if let tool = activeTool, let hint = ToolHints.hint(for: tool, locale: locale) {
            return hint
        }
        let hints = ToolHints.waitHints(locale: locale)
        return hints[thinkHintIndex % hints.count]
    }
}

// MARK: - End notice

private struct ChatEndNoticeView: View {
    let notice: ChatEndNotice
    let onRegenerate: () -> Void
    var onRecover: () -> Void = {}
    var recovering = false
    var recoverFailed = false

    var body: some View {
        VStack(alignment: .leading, spacing: Spacing.xs) {
            Text(LocalizedStringKey(notice.messageKey))
                .font(.footnote)
                .foregroundColor(.secondary)
            // The answer the server stored whole is read back: the text on screen may be only a part of it.
            if notice.isRecoverable {
                Button(action: onRecover) {
                    HStack(spacing: Spacing.xxs) {
                        if recovering { ProgressView().controlSize(.small) } else { Image(systemName: "arrow.down.circle").font(.caption) }
                        Text("chat.recover").font(TappyFont.caption)
                    }
                }
                .buttonStyle(.plain)
                .foregroundColor(TappyColor.primary)
                .disabled(recovering)
                .accessibilityIdentifier("chat-recover")
                if recoverFailed && !recovering {
                    Text("chat.recoverFailed").font(.footnote).foregroundColor(.secondary)
                }
            }
            // «Trả lời lại» for a cut reply and for a reply whose connection dropped (the layout spec, step 2 §D).
            if notice == .cut || notice == .connectionLost {
                Button(action: onRegenerate) {
                    HStack(spacing: Spacing.xxs) {
                        Image(systemName: "arrow.counterclockwise")
                            .font(.caption)
                        Text("chat.streamCutRetry")
                            .font(TappyFont.caption)
                    }
                }
                .buttonStyle(.plain)
                .foregroundColor(TappyColor.primary)
                .accessibilityIdentifier("chat-stream-cut-retry")
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(.vertical, Spacing.xs)
        .accessibilityIdentifier("chat-end-notice")
    }
}

// MARK: - Error Banner

private struct ChatErrorBanner: View {
    let error: ChatError
    let isAuthenticated: Bool
    let onRetry: () -> Void
    let onLogin: () -> Void
    let ageSubmitting: Bool
    let ageFormError: String?
    let onDeclareAge: (String) -> Void
    let onSubmitDateOfBirth: (String, String, String) -> Void
    let onEditDateOfBirth: () -> Void
    let ageBlocked: AgeBlockedState
    let onStartAgeCorrection: () -> Void
    let onCancelAgeCorrection: () -> Void
    let onReviewAIConsent: () -> Void

    var body: some View {
        HStack(alignment: .top, spacing: Spacing.xs) {
            TappyAvatar()

            VStack(alignment: .leading, spacing: Spacing.xs) {
                switch error {
                case .ageDeclarationRequired(let message):
                    GuestAgeDeclarationPrompt(serverMessage: message, onDeclare: onDeclareAge)

                case .ageVerificationRequired(let message):
                    DateOfBirthPrompt(serverMessage: message, submitting: ageSubmitting,
                                      formError: ageFormError, onSubmit: onSubmitDateOfBirth,
                                      onEdit: onEditDateOfBirth)

                case .ageIneligible(let message):
                    if ageBlocked.correcting {
                        DateOfBirthPrompt(serverMessage: nil, submitting: ageSubmitting,
                                          formError: ageFormError, onSubmit: onSubmitDateOfBirth,
                                          onEdit: onEditDateOfBirth,
                                          mode: .correction, onCancel: onCancelAgeCorrection)
                    } else {
                        AgeBlockedPanel(message: message, state: ageBlocked,
                                        onCorrect: onStartAgeCorrection)
                    }

                case .authRequired, .anonLimitReached:
                    VStack(alignment: .leading, spacing: Spacing.xs) {
                        Text(error == .anonLimitReached
                             ? NSLocalizedString("chat.error.anonLimit", comment: "")
                             : NSLocalizedString("chat.error.authRequired", comment: ""))
                            .font(TappyFont.callout)
                            .foregroundStyle(TappyColor.textPrimary)
                        Button(action: onLogin) {
                            Text("chat.signInToContinue")
                                .font(TappyFont.caption)
                                .foregroundStyle(.white)
                                .padding(.horizontal, Spacing.sm)
                                .padding(.vertical, Spacing.xs)
                                .background(TappyColor.primary)
                                .clipShape(RoundedRectangle(cornerRadius: Radius.md, style: .continuous))
                        }
                        .buttonStyle(.plain)
                        .accessibilityIdentifier("chat-signin")
                    }
                    .padding(Spacing.sm)
                    .background(TappyColor.primary.opacity(0.08))
                    .clipShape(RoundedRectangle(cornerRadius: Radius.md, style: .continuous))

                case .planLimitReached(let message):
                    // A paid plan that spent its day: the server's sentence, never «sign in» or «upgrade».
                    Text(message ?? NSLocalizedString("chat.planLimitReached", comment: ""))
                        .font(TappyFont.callout)
                        .foregroundStyle(TappyColor.secondary)
                        .padding(Spacing.sm)
                        .background(TappyColor.secondary.opacity(0.08))
                        .clipShape(RoundedRectangle(cornerRadius: Radius.md, style: .continuous))

                case .deepResearchLimit, .proDailyLimit, .rateLimited:
                    // A spent allowance or a burst limit: the server's sentence, no retry button (repeating changes nothing).
                    Text(error.limitSentence ?? "")
                        .font(TappyFont.callout)
                        .foregroundStyle(TappyColor.secondary)
                        .padding(Spacing.sm)
                        .background(TappyColor.secondary.opacity(0.08))
                        .clipShape(RoundedRectangle(cornerRadius: Radius.md, style: .continuous))

                case .aiConsentRequired(let message):
                    VStack(alignment: .leading, spacing: Spacing.xs) {
                        Text(message ?? NSLocalizedString("chat.error.aiConsentRequired", comment: ""))
                            .font(TappyFont.callout)
                            .foregroundStyle(TappyColor.textPrimary)
                        Button(action: onReviewAIConsent) {
                            Text("chat.error.reviewAIConsent")
                                .font(TappyFont.caption)
                                .foregroundStyle(.white)
                                .padding(.horizontal, Spacing.sm)
                                .padding(.vertical, Spacing.xs)
                                .background(TappyColor.primary)
                                .clipShape(RoundedRectangle(cornerRadius: Radius.md, style: .continuous))
                        }
                        .buttonStyle(.plain)
                        .accessibilityIdentifier("chat-review-ai-consent")
                    }
                    .padding(Spacing.sm)
                    .background(TappyColor.primary.opacity(0.08))
                    .clipShape(RoundedRectangle(cornerRadius: Radius.md, style: .continuous))

                case .freeLimitReached:
                    Text("chat.dailyLimitReached")
                        .font(TappyFont.callout)
                        .foregroundStyle(TappyColor.secondary)
                        .padding(Spacing.sm)
                        .background(TappyColor.secondary.opacity(0.08))
                        .clipShape(RoundedRectangle(cornerRadius: Radius.md, style: .continuous))

                case .generic, .offline:
                    VStack(alignment: .leading, spacing: Spacing.xs) {
                        Text(error == .offline
                             ? NSLocalizedString("chat.error.offline", comment: "")
                             : NSLocalizedString("chat.error.generic", comment: ""))
                            .font(TappyFont.callout)
                            .foregroundStyle(TappyColor.danger)
                        Button(action: onRetry) {
                            HStack(spacing: Spacing.xxs) {
                                Image(systemName: "arrow.counterclockwise")
                                    .font(.caption)
                                Text("common.retry.action")
                                    .font(TappyFont.caption)
                            }
                            .foregroundStyle(.white)
                            .padding(.horizontal, Spacing.sm)
                            .padding(.vertical, Spacing.xs)
                            .background(TappyColor.danger)
                            .clipShape(RoundedRectangle(cornerRadius: Radius.md, style: .continuous))
                        }
                        .buttonStyle(.plain)
                        .accessibilityIdentifier("chat-retry")
                    }
                    .padding(Spacing.sm)
                    .background(TappyColor.danger.opacity(0.08))
                    .clipShape(RoundedRectangle(cornerRadius: Radius.md, style: .continuous))
                }
            }
        }
    }
}

// MARK: - CTA Button

private struct CTAButtonView: View {
    let button: CTAButton

    var body: some View {
        Button {
            // tel / mailto / http(s) as the web allows; never another AI product's page or a stray scheme (itms-apps:, file:, intent:…)
            guard let url = ContentParser.ctaOpenURL(button.url) else { return }
            if button.type != "internal_booking" {
                UIApplication.shared.open(url)
            }
        } label: {
            Text(button.label)
                .font(TappyFont.caption)
                .foregroundStyle(button.primary ? .white : TappyColor.primary)
                .padding(.horizontal, Spacing.md)
                .padding(.vertical, Spacing.xs)
                .background(button.primary ? TappyColor.primary : Color.clear)
                .clipShape(RoundedRectangle(cornerRadius: Radius.md, style: .continuous))
                .overlay(
                    button.primary ? nil :
                    RoundedRectangle(cornerRadius: Radius.md, style: .continuous)
                        .stroke(TappyColor.primary.opacity(0.4), lineWidth: 1)
                )
        }
        .buttonStyle(.plain)
    }
}

// The trip plan card now lives in `ChatPlanCardView` (Features/Chat/UI/PlanCardView.swift, plan card v2).

// MARK: - Streaming Cursor

private struct StreamingCursor: View {
    @State private var visible = true

    var body: some View {
        Text("▋")
            .font(.system(size: 14))
            .foregroundStyle(TappyColor.textPrimary)
            .opacity(visible ? 0.7 : 0)
            .onAppear {
                withAnimation(.easeInOut(duration: 0.5).repeatForever(autoreverses: true)) {
                    visible.toggle()
                }
            }
    }
}

// MARK: - Rows container

/// The conversation's rows: lazy (the original) or eager. 27/11: on the simulator the main thread hung for over a minute inside
/// `LazyStack.measureEstimates` after a reply had been drawn (CI freeze hunt), so the freeze hunt runs both and the launch argument
/// `-uitest-eager-list` picks the eager one for that comparison.
enum ChatListMode {
    /// CI freeze hunt (27/11, runs 45970726700 and 45973249100): with the lazy list the main thread hung for over a minute inside
    /// `LazyStack.measureEstimates` after a reply was drawn (plain prose and an article, no place cards needed); with the eager list the same
    /// replies, two turns each, did not hang. So the conversation is held eagerly, up to `maxEagerMessages` rows; a very long conversation falls
    /// back to the lazy list (laying out hundreds of replies at once would be slow). `-uitest-lazy-list` forces the old behaviour for comparison.
    ///
    /// Owner 27/11: «a dùng cả 100 câu một ngày vẫn phải chạy». So the list is never lazy; instead it draws a WINDOW of the latest `window`
    /// messages (a message is one turn: a question or an answer) and the older ones come back with «Xem tin cũ hơn», `window` at a time.
    static let window = 60

    static func eagerRows(messageCount: Int) -> Bool {
        !ProcessInfo.processInfo.arguments.contains("-uitest-lazy-list")
    }
}

struct ChatRowsContainer<Content: View>: View {
    let eager: Bool
    let content: Content

    init(eager: Bool, @ViewBuilder content: () -> Content) {
        self.eager = eager
        self.content = content()
    }

    var body: some View {
        if eager {
            VStack(alignment: .leading, spacing: Spacing.lg) { content }
        } else {
            LazyVStack(alignment: .leading, spacing: Spacing.lg) { content }
        }
    }
}

// MARK: - ChatFlowLayout

struct ChatFlowLayout: Layout {
    var spacing: CGFloat = 8

    /// The measured size of every chip, taken ONCE per update of the subviews. 27/11: the main thread's own call stack, read while the screen was
    /// frozen after a reply with place cards, was inside `Text.sizeThatFits` reached through `LayoutProxy.explicitAlignment`: SwiftUI asks a
    /// layout for its size again and again while it works out the alignment of the stacks around it, and this layout re-measured every chip's text
    /// on each of those asks (cards × chips × nesting). Measured once, a repeated ask costs a loop over numbers.
    struct Cache {
        var sizes: [CGSize] = []
    }

    func makeCache(subviews: Subviews) -> Cache {
        Cache(sizes: subviews.map { $0.sizeThatFits(.unspecified) })
    }

    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout Cache) -> CGSize {
        let result = arrangeSubviews(proposal: proposal, sizes: cache.sizes)
        return result.size
    }

    func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout Cache) {
        let result = arrangeSubviews(proposal: proposal, sizes: cache.sizes)
        for (index, position) in result.positions.enumerated() where index < subviews.count {
            subviews[index].place(at: CGPoint(x: bounds.minX + position.x, y: bounds.minY + position.y),
                                   proposal: .unspecified)
        }
    }

    private struct ArrangeResult {
        let positions: [CGPoint]
        let size: CGSize
    }

    private func arrangeSubviews(proposal: ProposedViewSize, sizes: [CGSize]) -> ArrangeResult {
        let maxWidth = proposal.width ?? .infinity
        var positions: [CGPoint] = []
        var x: CGFloat = 0
        var y: CGFloat = 0
        var rowHeight: CGFloat = 0
        var maxX: CGFloat = 0

        for size in sizes {
            if x + size.width > maxWidth && x > 0 {
                x = 0
                y += rowHeight + spacing
                rowHeight = 0
            }
            positions.append(CGPoint(x: x, y: y))
            rowHeight = max(rowHeight, size.height)
            x += size.width + spacing
            maxX = max(maxX, x - spacing)
        }

        return ArrangeResult(positions: positions, size: CGSize(width: maxX, height: y + rowHeight))
    }
}
