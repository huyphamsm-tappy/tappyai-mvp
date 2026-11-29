import SwiftUI
import PhotosUI
import UniformTypeIdentifiers

/// The Chat tab root. New conversation (empty messages) or existing conversation (loaded messages).
struct ChatView: View {
    @AppStateObject private var vm: ChatViewModel
    @AppEnvironmentState private var router: AppRouter
    @AppEnvironmentState private var localization: LocalizationManager
    @State private var ageScreen = false
    @State private var showVoice = false
    // The "+" menu's three attach items (camera, photo library, Files). Each picker hangs on its OWN view below: three
    // presentations on one view lost the photo picker (owner UAT: only a PDF could be added).
    @State private var showCamera = false
    @State private var showPhotoPicker = false
    @State private var showPdfPicker = false
    /// Photos chosen in the library, several at once (the web takes up to 5 pictures per message).
    @State private var pickedPhotos: [PhotosPickerItem] = []
    /// The given name for the opening greeting («Huy ơi, chào buổi sáng!»): the last word of the profile's name, when signed in.
    @State private var givenName: String?
    private let profileService: ProfileService
    private let isSignedIn: () -> Bool

    init(deps: AppDependencies, category: String = "general",
         conversationId: String? = nil, savedMessages: [Conversation.ConversationMessage]? = nil) {
        let service = ChatService(api: deps.api, streaming: deps.streaming)
        let session = deps.session
        profileService = ProfileService(api: deps.api)
        isSignedIn = { session.state.isAuthenticated }
        _vm = AppStateObject(wrappedValue: ChatViewModel(
            service: service, session: session,
            category: category, conversationId: conversationId,
            savedMessages: savedMessages,
            planShare: PlanShareService(api: deps.api, isAuthenticated: { session.state.isAuthenticated }),
            saveDateOfBirth: { [api = deps.api] iso in
                try await ProfileService(api: api).updateDateOfBirth(iso)
            },
            loadAgeStatus: { [api = deps.api] in
                try await ProfileService(api: api).fetchAgeStatus()
            },
            declareAge: { [api = deps.api] adult in
                try await ProfileService(api: api).declareAge(adult: adult)
            },
            consent: deps.aiConsent
        ))
    }

    var body: some View {
        ZStack {
            VStack(spacing: 0) {
                if vm.isLoadingConversation {
                    Spacer()
                    TappyLoadingIndicator()
                    Spacer()
                } else if vm.messages.isEmpty && vm.error == nil {
                    ChatEmptyState(
                        greeting: ChatGreeting.line(at: Date(), english: localization.language.rawValue != "vi", name: givenName),
                        locale: localization.language.rawValue,
                        hasMemory: vm.hasMemory,
                        onQuickPrompt: { vm.sendQuickPrompt($0) }
                    )
                    .task {
                        // Read after the first paint, like the web: a signed-in person is greeted by name; a failure just leaves the plain line.
                        guard isSignedIn(), givenName == nil else { return }
                        givenName = ChatGreeting.givenName(of: (try? await profileService.fetchProfile())?.fullName)
                    }
                } else {
                    ChatMessageList(
                        messages: vm.messages,
                        isStreaming: vm.isStreaming,
                        activeTool: vm.activeTool,
                        thinkHintIndex: vm.thinkHintIndex,
                        error: vm.error,
                        isAuthenticated: vm.isAuthenticated,
                        locale: localization.language.rawValue,
                        conversationId: vm.conversationId,
                        hasMemory: vm.hasMemory,
                        tts: vm.tts,
                        onRegenerate: { vm.regenerate() },
                        onRetry: { vm.retry() },
                        onFollowup: { vm.sendQuickPrompt($0) },
                        onCopy: { UIPasteboard.general.string = $0 },
                        onShare: { vm.share(messageIndex: $0, lang: localization.language.rawValue) },
                        onLogin: { router.requestLogin() },
                        onLike: { vm.likeFeedback(messageIndex: $0, isActive: $1) },
                        onDislike: { vm.dislikeFeedback(messageIndex: $0, isActive: $1) },
                        onReport: { vm.reportFeedback(messageIndex: $0) },
                        onSavePlaceManual: { vm.savePlaceManual(name: $0) },
                        onSavePlaceFavorite: { vm.savePlaceFavorite(placeId: $0, name: $1, address: $2, type: $3) },
                        onZoomImage: { vm.zoomedImageUrl = $0 },
                        ageSubmitting: vm.ageSubmitting,
                        ageFormError: vm.ageFormError,
                        onDeclareAge: { vm.declareGuestAge($0) },
                        onSubmitDateOfBirth: { d, m, y in Task { await vm.submitDateOfBirth(day: d, month: m, year: y) } },
                        onEditDateOfBirth: { vm.clearAgeFormError() },
                        ageBlocked: AgeBlockedState(isGuest: vm.isGuest, canCorrect: vm.canCorrectAge,
                                                    correcting: vm.ageCorrecting),
                        onStartAgeCorrection: { vm.startAgeCorrection() },
                        onCancelAgeCorrection: { vm.cancelAgeCorrection() },
                        onReviewAIConsent: { vm.reviewAIConsent() },
                        endNotice: vm.endNotice,
                        onRecover: { Task { await vm.recoverReply() } },
                        recovering: vm.recovering,
                        recoverFailed: vm.recoverFailed,
                        deepResetOn: vm.deepResetOn,
                        progressHint: vm.progressHint,
                        planShare: vm.planShare,
                        liveResearch: vm.liveResearch,
                        liveCharts: vm.liveCharts
                    )
                }

                // DD-011 — device context, visible and revocable (now drawn INSIDE the input bar, next to the
                // box). It requests nothing and grants nothing: the permission model is untouched.
                if !vm.isLoadingConversation {
                    ChatInputBar(
                        text: $vm.inputText,
                        isStreaming: vm.isStreaming,
                        isListening: vm.voice.isListening,
                        pendingSend: vm.pendingSend,
                        voiceError: vm.voice.error,
                        locale: localization.language.rawValue,
                        onSend: { vm.send() },
                        onStop: { vm.stop() },
                        onToggleVoice: { showVoice = true },
                        onCancelAutoSend: { vm.cancelAutoSend() },
                        onInsertEmoji: { vm.insertEmoji($0) },
                        onNearby: { vm.nearbySearch() },
                        onTonight: { vm.sendQuickPrompt(
                            ChatWelcome.text("chat.chip.tonightPrompt", language: localization.language.rawValue)
                        ) },
                        onTripPrefill: {
                            vm.inputText = ChatWelcome.text("chat.chip.tripPrefill", language: localization.language.rawValue)
                        },
                        onPriceWatchPrefill: {
                            vm.inputText = ChatWelcome.text("chat.chip.priceWatchPrefill", language: localization.language.rawValue)
                        },
                        showNearYou: vm.locationContextEnabled && vm.hasLocationContext,
                        onRemoveNearYou: { vm.locationContextEnabled = false },
                        mode: vm.mode,
                        menuModes: vm.menuModes,
                        onSelectMode: { vm.selectMode($0) },
                        onClearMode: { vm.clearMode() },
                        onAttach: { source in
                            switch source {
                            case .camera: showCamera = true
                            case .photo: showPhotoPicker = true
                            case .file: showPdfPicker = true
                            }
                        },
                        stagedAttachments: vm.stagedAttachments,
                        attachError: vm.attachError,
                        onRemoveAttachment: { vm.removeAttachment(id: $0) }
                    )
                    // Blocked under 18, or a turn held for the AI-sharing sheet: the input is locked (and send() refuses too).
                    .disabled(vm.isAgeBlocked || vm.isAwaitingConsent)
                    .opacity(vm.isAgeBlocked ? 0.4 : 1)
                    .accessibilityHint(vm.isAgeBlocked ? Text("chat.age.blocked.title") : Text(verbatim: ""))
                }
            }
            .background(ChatTheme.background.ignoresSafeArea())

            // Image zoom lightbox
            if let url = vm.zoomedImageUrl {
                ImageZoomView(url: url) {
                    vm.zoomedImageUrl = nil
                }
                .transition(.opacity)
            }
        }
        // The chat follows the app's appearance (Cài đặt → Giao diện: theo hệ thống / sáng / tối); `ChatTheme` colors are
        // adaptive, dark = the web's chat. (It used to be forced dark; the owner asked to be able to switch.)
        .toolbarBackground(ChatTheme.background, for: .navigationBar)
        .toolbarBackground(.visible, for: .navigationBar)
        .navigationBarTitleDisplayMode(.inline)
        // One presentation per anchor view.
        // Photos: up to the room left of the 5 pictures a message may carry (at least 1, so the picker still opens and the refusal says why).
        .background(Color.clear.photosPicker(isPresented: $showPhotoPicker, selection: $pickedPhotos,
                                             maxSelectionCount: max(1, ChatAttachmentLimits.maxImages - vm.stagedAttachments.filter { $0.kind == .image }.count),
                                             matching: .images))
        .onChange(of: pickedPhotos) { items in
            guard !items.isEmpty else { return }
            pickedPhotos = []
            Task { await vm.attachPhotos(from: items) }
        }
        // Files, as on the web: PDF, Word, Excel, any picture, and plain text files (their text goes into the message box). Several at once.
        .background(Color.clear.fileImporter(isPresented: $showPdfPicker, allowedContentTypes: ChatFilePicker.contentTypes, allowsMultipleSelection: true) { result in
            Task { await vm.attachFiles(from: result) }
        })
        .fullScreenCover(isPresented: $showCamera) {
            CameraPicker { image in
                showCamera = false
                Task { await vm.attachCameraPhoto(image) }
            }
            .ignoresSafeArea()
        }
        .sheet(item: $vm.shareArtifact) { artifact in
            TappyShareSheet(artifact: artifact, lang: localization.language.rawValue, planShare: vm.planShare) {
                vm.shareArtifact = nil
            }
            .presentationDetents([.large])
        }
        // The 18+ gate as its own screen (mockup "Xác nhận bạn đủ 18 tuổi"). Closing it leaves the
        // inline prompt in the message list, which still offers the same fields (and, for a blocked
        // account, the one-time correction).
        // Another screen asked the chat to send something (recommendation "Hỏi Tappy về chỗ này").
        .onChange(of: router.chatSeed) { seed in
            guard let seed, !vm.isStreaming else { return }
            router.chatSeed = nil
            vm.sendQuickPrompt(seed)
        }
        // The home ask bar's "+" → Nghiên cứu sâu: the mode is set for the next question (picking it again goes back to Auto, as the menu does).
        .onChange(of: router.chatWantsDeep) { wants in
            guard wants else { return }
            router.chatWantsDeep = false
            if vm.mode != .deep { vm.selectMode(.deep) }
        }
        // Back from the background with a reply left unfinished: the stored answer is read back (the stream cannot have continued).
        .onReceive(NotificationCenter.default.publisher(for: UIApplication.willEnterForegroundNotification)) { _ in
            vm.recoverIfInterrupted()
        }
        // Signed in from the «sign in to continue» card: the held message goes out now, in place.
        .onChange(of: router.loginCompleted) { _ in vm.resumeAfterLogin() }
        .onChange(of: vm.error) { newError in
            ageScreen = newError?.isAgeGate ?? false
        }
        .fullScreenCover(isPresented: $ageScreen) {
            AgeCheckView(
                isGuest: vm.isGuest,
                blocked: vm.isAgeBlocked,
                submitting: vm.ageSubmitting,
                formError: vm.ageFormError,
                onDeclare: { adult in Task { await vm.declareAge(adult: adult) } },
                onClose: { ageScreen = false }
            )
        }
        .sheet(isPresented: $vm.showOnboarding) {
            OnboardingSheet { prefs in
                vm.completeOnboarding(prefs: prefs)
            }
            .presentationDetents([.large])
        }
        .fullScreenCover(isPresented: $showVoice) {
            // The listening screen owns its own recogniser. «Gửi» hands over the RECOGNISED text only; while a reply is
            // still streaming it goes into the box instead, so it is never lost and never sent over a running reply.
            VoiceListeningView(
                voice: VoiceInputManager(),
                sendText: { text in
                    if vm.isStreaming { vm.inputText = text } else { vm.sendQuickPrompt(text) }
                },
                close: { showVoice = false }
            )
        }
        .task {
            vm.restorePendingChat()
            if vm.conversationId != nil && vm.messages.isEmpty {
                await vm.loadConversation()
            }
            await vm.fetchInitialData()
            if let seed = router.chatSeed, !vm.isStreaming {
                router.chatSeed = nil
                vm.sendQuickPrompt(seed)
            }
        }
        .onDisappear {
            vm.tts.stop()
            // Leaving the screen releases the microphone but does NOT hand the text on: nothing is auto-sent after the person has left.
            vm.voice.cancelListening()
        }
    }
}
