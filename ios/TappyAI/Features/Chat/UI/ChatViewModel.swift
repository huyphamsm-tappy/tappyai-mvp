import Foundation
import Combine
import PhotosUI
import SwiftUI

@MainActor
final class ChatViewModel: AppObservableObject {

    // MARK: - Published state

    @AppPublished var messages: [ChatMessage] = []
    @AppPublished var inputText: String = ""
    @AppPublished var isStreaming: Bool = false
    @AppPublished var isLoadingConversation: Bool = false
    @AppPublished var error: ChatError? = nil
    /// How the last reply ended when it was not a clean finish (cut stream, server turn status, `3:` part).
    /// A line under the reply; never part of the answer text. Cleared when a new turn starts.
    @AppPublished var endNotice: ChatEndNotice? = nil
    /// The day the monthly Deep Research reports come back (`yyyy-MM-dd`), set when the last question asked for a report with none left and the
    /// server answered it as Thinking (header `x-tappy-deep-reset`, web `deepResetOn`). Drawn as one fixed note under the reply; cleared when a new turn starts.
    @AppPublished var deepResetOn: String? = nil
    /// What the pipeline is doing right now, as the server wrote it (`tappy.progress.v1`); shown in the
    /// thinking indicator until the answer starts. Never text of the answer, never persisted.
    @AppPublished var progressHint: String? = nil
    /// The turn that is running RIGHT NOW: its Deep Research card, its charts and its section pictures, as they arrive, for the card to draw
    /// live (web `ChatInterface`; Android `_streamingResearch`). Each is also held on the reply bubble, which keeps them when the turn ends,
    /// is stopped or drops after some text; these are cleared when a turn starts and when it ends. Never text, never saved.
    @AppPublished private(set) var liveResearch: ResearchStatus? = nil
    @AppPublished private(set) var liveCharts: [ResearchChart] = []
    @AppPublished private(set) var liveDocMedia: [DocMediaItem] = []
    @AppPublished var thinkHintIndex: Int = 0
    @AppPublished var activeTool: String? = nil
    @AppPublished var conversationId: String? = nil
    /// R14: the chat's server-side consult-state key. Made once at init (or restored for a chat
    /// reopened from history) and sent on every turn.
    let chatSessionId: String
    private let sessionIdStore = ChatSessionIdStore()
    @AppPublished var hasMemory: Bool = false
    @AppPublished var showOnboarding: Bool = false
    @AppPublished var userPreferences: [String] = []
    @AppPublished var zoomedImageUrl: String? = nil
    @AppPublished var pendingSend: Bool = false

    let tts = TTSManager()
    let voice = VoiceInputManager()

    /// Gives the TTS manager a way to ask the backend for a reply's language without knowing about
    /// networking itself. Set once in `init`; see `TTSManager.resolveLanguage`.
    private func wireReadAloudLanguage() {
        tts.resolveLanguage = { [weak self] text in
            guard let self else { return .failed }
            return await self.service.messageLanguage(text: text)
        }
    }

    // MARK: - Configuration

    let category: String
    let service: ChatService
    private let session: SessionStore
    private let locationCoordinator = LocationCoordinator()
    private var cachedLocation: [String: Double]?

    /// DD-011 — whether the user's location may accompany a request.
    ///
    /// The location was already attached to every turn and shown nowhere, which is a trust problem
    /// twice over: you cannot tell why an answer came out the way it did, and you cannot correct it
    /// without guessing. The chip above the composer states that it is in use and this flag is what
    /// the × clears. Nothing about the permission model changes — an existing input simply became
    /// legible and refusable.
    @Published var locationContextEnabled = true

    /// The location actually sent, or nil once the user has switched it off.
    var activeLocation: [String: Double]? { locationContextEnabled ? cachedLocation : nil }

    /// Whether there is a location to disclose. The chip is shown only when one was actually
    /// captured — announcing context the app does not have would be its own small dishonesty.
    ///
    /// Stored and @Published rather than computed from `cachedLocation`: that property is a
    /// plain var, so a view reading through it would not re-render when the location finally
    /// arrives, and the chip would stay hidden for the rest of the session.
    @Published private(set) var hasLocationContext = false
    private var streamTask: Task<Void, Never>?
    /// The current turn, or nil when none is running (Stop clears it). A turn's task checks it before it changes any state.
    private var turnToken: UUID?
    /// ADR-024. The latest decision-evidence key for THIS conversation, echoed on the next turn so a shopping
    /// follow-up is grounded in the frozen listing facts. Instance-scoped: a new conversation gets a new view
    /// model and therefore no key. Not persisted, so a reopened conversation starts without one until its next
    /// shopping turn (see Phase L report).
    private var decisionEvidenceId: String?
    private var thinkTimer: AnyCancellable?
    private var autoSendTask: Task<Void, Never>?
    private let log = AppLogger.chat

    private static let onboardedKey = "tappy_onboarded"
    private static let pendingChatKey = "tappy_pending_chat"

    // MARK: - Init

    /// Publishes a plan for sharing (`POST /api/plans/share`). Nil only in tests that never share.
    let planShare: PlanSharing?

    /// Saves a signed-in user's date of birth (`PATCH /api/profile`) and returns the server's
    /// `ageStatus` / `canCorrectAge`. Nil only where no account flow exists (tests that never hit the gate).
    typealias DateOfBirthSaver = @Sendable (String) async throws -> DateOfBirthUpdateResponse
    /// Reads the account's `ageStatus` / `canCorrectAge` (`GET /api/profile`).
    typealias AgeStatusLoader = @Sendable () async throws -> DateOfBirthUpdateResponse
    /// Records a signed-in account's one-button 18+ answer (`POST /api/age-declaration`) and returns the verdict read back from the server.
    typealias AgeDeclarer = @Sendable (Bool) async throws -> DateOfBirthUpdateResponse
    private let saveDateOfBirth: DateOfBirthSaver?
    private let declareAgeRequest: AgeDeclarer?
    private let loadAgeStatus: AgeStatusLoader?
    private let guestAge: GuestAgeStore

    /// Set while the date of birth is being saved; the form shows its "Saving…" state.
    @AppPublished var ageSubmitting: Bool = false
    /// The form's inline error (invalid date, save failed, correction already used).
    @AppPublished var ageFormError: String? = nil
    /// Blocked account: whether "I entered the wrong date" is offered (server `canCorrectAge`).
    @AppPublished var canCorrectAge: Bool = true
    /// Blocked account: the correction form is open.
    @AppPublished var ageCorrecting: Bool = false

    // MARK: - Answer mode (the composer's "+" menu)

    /// The mode the next question is sent in. Auto unless the person picked Deep Research; it goes back to Auto when that
    /// question's stream opens (web `onResponse`), never when it is sent.
    @AppPublished private(set) var mode: ChatMode = .auto
    /// The modes the "+" menu offers: the fixed Deep-only menu.
    let menuModes: [ChatMode] = ChatMode.menu

    /// The menu's choice: ignored when the mode is not on offer; the mode in use, picked again, goes back to Auto.
    func selectMode(_ choice: ChatMode) {
        guard menuModes.contains(choice) else { return }
        mode = mode.picked(choice)
    }

    /// The chip's ×: back to Auto.
    func clearMode() {
        mode = .auto
    }

    // MARK: - Attachments (the composer's "+" -> photos, PDF / Word / Excel, text files)

    /// The pictures and documents chosen for the next question (up to 5 pictures and 3 documents, 3 MB together); sent with it (even with no text) and then cleared.
    @AppPublished private(set) var stagedAttachments: [ChatAttachment] = []
    /// The first of them (a question used to carry one).
    var stagedAttachment: ChatAttachment? { stagedAttachments.first }
    /// Why the last chosen file was not taken (the web's `attachError`), in the app's language; nil when there is nothing to say.
    @AppPublished private(set) var attachError: String? = nil

    /// Offers a chosen file to the composer. `attachmentCheck` decides by type and size, `attachmentRoom` by what is already chosen; a refusal says why
    /// and stages nothing, and a file that passed but could not be read says so. `data` may be nil only for a file refused by its size alone.
    func attach(mime: String?, name: String, byteCount: Int, data: Data?) {
        let check = attachmentCheck(mime: mime, byteCount: byteCount, name: name)
        guard case .ok(let kind) = check else {
            attachError = NSLocalizedString(check.errorKey ?? "chat.attach.unsupported", comment: "")
            return
        }
        guard let data else {
            attachError = NSLocalizedString("chat.attach.readFailed", comment: "")
            return
        }
        if let refusal = attachmentRoom(current: stagedAttachments, kind: kind, byteCount: data.count) {
            attachError = NSLocalizedString(refusal.errorKey ?? "chat.attach.tooBig", comment: "")
            return
        }
        attachError = nil
        stagedAttachments.append(ChatAttachment(kind: kind, name: name, mime: ChatAttachmentLimits.normalizedMime(mime, name: name), data: data))
    }

    /// A photo from the photo library: read, turned into a JPEG within the server's bounds, then offered as any file.
    func attachPhoto(from item: PhotosPickerItem) async {
        guard let raw = try? await item.loadTransferable(type: Data.self) else {
            attachError = NSLocalizedString("chat.attach.readFailed", comment: "")
            return
        }
        guard let jpeg = await AttachmentPreparer.prepareJPEG(raw) else {
            attachError = NSLocalizedString("chat.attach.unsupported", comment: "")
            return
        }
        attach(mime: "image/jpeg", name: "", byteCount: jpeg.count, data: jpeg)
    }

    /// Several photos chosen at once, in the order picked; each is checked against the room left, so the last ones past the limit say why.
    func attachPhotos(from items: [PhotosPickerItem]) async {
        for item in items { await attachPhoto(from: item) }
    }

    /// Files from the Files picker (`fileImporter`'s result, several allowed): read with their security scope. A text file goes into the message box;
    /// a picture becomes a JPEG within the server's bounds like a library photo; a PDF / Word / Excel file goes through the type and size check.
    func attachFiles(from result: Result<[URL], Error>) async {
        guard case .success(let urls) = result, !urls.isEmpty else {
            // The person cancelled, or the picker failed: only a failure is worth a sentence.
            if case .failure = result { attachError = NSLocalizedString("chat.attach.readFailed", comment: "") }
            return
        }
        // At most 12 looked at (the web's `attachableList`), readable ones first so a refused file does not hide the good ones.
        for url in urls.prefix(12) {
            await attachOneFile(at: url)
        }
    }

    private func attachOneFile(at url: URL) async {
        guard let picked = await AttachmentPreparer.readPickedFile(at: url) else {
            attachError = NSLocalizedString("chat.attach.readFailed", comment: "")
            return
        }
        if ChatTextFile.isTextFile(name: picked.name) {
            attachTextFile(name: picked.name, data: picked.data)
            return
        }
        // A picture chosen in Files (any format the system reads: HEIC, TIFF, …) is brought to a JPEG within the
        // server's bounds exactly like a library photo; everything else (a document) goes through the type and size check.
        if let mime = picked.mime, mime.hasPrefix("image/"), let raw = picked.data {
            guard let jpeg = await AttachmentPreparer.prepareJPEG(raw) else {
                attachError = NSLocalizedString("chat.attach.unsupported", comment: "")
                return
            }
            attach(mime: "image/jpeg", name: "", byteCount: jpeg.count, data: jpeg)
            return
        }
        attach(mime: picked.mime, name: picked.name, byteCount: picked.byteCount, data: picked.data)
    }

    /// A plain text file: its text is put into the message box as a fenced block after what the person typed (nothing is uploaded).
    func attachTextFile(name: String, data: Data?) {
        guard let data else {
            attachError = NSLocalizedString("chat.attach.textUnreadable", comment: "")
            return
        }
        let room = ChatTextFile.messageLimit - ChatTextFile.reservedForTyping - inputText.count
        switch ChatTextFile.read(data: data, name: name, room: room) {
        case .unreadable:
            attachError = NSLocalizedString("chat.attach.textUnreadable", comment: "")
        case .noRoom:
            attachError = NSLocalizedString("chat.attach.textNoRoom", comment: "")
        case .ok(let block, let truncated):
            inputText += block
            attachError = truncated ? NSLocalizedString("chat.attach.textTruncated", comment: "") : nil
        }
    }

    /// A photo taken with the camera: the same JPEG preparation as a library photo.
    func attachCameraPhoto(_ image: UIImage?) async {
        guard let image else { return }   // cancelled
        guard let raw = image.jpegData(compressionQuality: 0.9),
              let jpeg = await AttachmentPreparer.prepareJPEG(raw) else {
            attachError = NSLocalizedString("chat.attach.readFailed", comment: "")
            return
        }
        attach(mime: "image/jpeg", name: "", byteCount: jpeg.count, data: jpeg)
    }

    /// The preview card's ×: takes that one file off (the others stay).
    func removeAttachment(id: String) {
        stagedAttachments.removeAll { $0.id == id }
        attachError = nil
    }

    /// Takes every chosen file off.
    func removeAttachment() {
        stagedAttachments = []
        attachError = nil
    }

    init(service: ChatService, session: SessionStore, category: String = "general",
         conversationId: String? = nil, savedMessages: [Conversation.ConversationMessage]? = nil,
         planShare: PlanSharing? = nil, saveDateOfBirth: DateOfBirthSaver? = nil,
         loadAgeStatus: AgeStatusLoader? = nil,
         declareAge: AgeDeclarer? = nil,
         guestAge: GuestAgeStore = GuestAgeStore(),
         consent: AIConsentCoordinator? = nil) {
        self.consent = consent
        self.declareAgeRequest = declareAge
        self.service = service
        self.session = session
        self.planShare = planShare
        self.saveDateOfBirth = saveDateOfBirth
        self.loadAgeStatus = loadAgeStatus
        self.guestAge = guestAge
        self.category = category
        self.conversationId = conversationId
        self.chatSessionId = ChatSessionId.resolve(historyRowId: conversationId)
        wireReadAloudLanguage()

        if let saved = savedMessages {
            self.messages = saved.enumerated().map { idx, m in m.chatMessage(id: String(idx)) }
        }

        voice.onTranscript = { [weak self] text in
            self?.inputText = text
        }
        voice.onFinished = { [weak self] text in
            guard let self, !text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else { return }
            self.inputText = text
            self.pendingSend = true
            self.autoSendTask = Task { @MainActor [weak self] in
                try? await Task.sleep(for: .seconds(2))
                guard let self, !Task.isCancelled else { return }
                self.pendingSend = false
                self.autoSendTask = nil
                guard !self.inputText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty,
                      !self.isStreaming else { return }
                self.send()
            }
        }
    }

    deinit {
        streamTask?.cancel()
    }

    var isAuthenticated: Bool { session.state.isAuthenticated }

    /// Whether `/api/chat` treats this request as a guest (`!user || user.is_anonymous`): no
    /// session or an anonymous one. `.onboarding` is a real account server-side.
    var isGuest: Bool {
        switch session.state {
        case .authenticated, .onboarding: return false
        case .unknown, .anonymous: return true
        }
    }

    // MARK: - 18+ gate

    /// The guest answered the inline prompt (`18plus` or a birth year): store it — under 18
    /// included, the server decides — and resend the same turn, as Android's `onDeclareAge` does.
    func declareGuestAge(_ value: String) {
        guard !isStreaming else { return }
        guestAge.save(value)
        retry()
    }

    /// The one-button 18+ screen (web 18/11/2026): a guest's answer rides on the next request as `18plus` / `under18` and the turn is resent;
    /// an account's answer is recorded on the account and the server's verdict decides (eligible → resend, under 18 → the blocked state).
    func declareAge(adult: Bool) async {
        guard !ageSubmitting, !isStreaming else { return }
        if isGuest {
            declareGuestAge(adult ? GuestAgeDeclaration.adult : "under18")
            return
        }
        guard let declareAgeRequest else {
            ageFormError = NSLocalizedString("chat.age.error.failed", comment: "")
            return
        }
        ageSubmitting = true
        defer { ageSubmitting = false }
        let result: Result<DateOfBirthUpdateResponse, Error>
        do { result = .success(try await declareAgeRequest(adult)) } catch { result = .failure(error) }
        apply(AgeCorrectionOutcome.from(result))
    }

    /// The signed-in user entered (or corrected) a date of birth: save it, then resend the turn if
    /// the server now says eligible. Under 18 → the blocked state; nothing is resent.
    func submitDateOfBirth(day: String, month: String, year: String) async {
        guard !ageSubmitting, !isStreaming else { return }
        guard let iso = DateOfBirthInput.iso(day: day, month: month, year: year) else {
            ageFormError = NSLocalizedString("chat.age.error.invalid", comment: "")
            return
        }
        guard let saveDateOfBirth else {
            ageFormError = NSLocalizedString("chat.age.error.failed", comment: "")
            return
        }
        ageSubmitting = true
        defer { ageSubmitting = false }
        let result: Result<DateOfBirthUpdateResponse, Error>
        do { result = .success(try await saveDateOfBirth(iso)) } catch { result = .failure(error) }
        apply(AgeCorrectionOutcome.from(result))
    }

    private func apply(_ outcome: AgeCorrectionOutcome) {
        switch outcome {
        case .resend:
            ageFormError = nil
            ageCorrecting = false
            retry()
        case .blocked(let canCorrect):
            ageFormError = nil
            ageCorrecting = false
            canCorrectAge = canCorrect
            error = .ageIneligible(message: nil)
        case .correctionExhausted:
            ageFormError = nil
            ageCorrecting = false
            canCorrectAge = false
            error = .ageIneligible(message: nil)
        case .formError(let text):
            ageFormError = text
        }
    }

    /// Blocked account taps "I entered the wrong date" (web `AgeCheckView`): open the form. The
    /// server decides whether the correction is allowed (409 `age_correction_exhausted`).
    func startAgeCorrection() {
        guard !isGuest, canCorrectAge else { return }
        ageFormError = nil
        ageCorrecting = true
    }

    func cancelAgeCorrection() {
        ageFormError = nil
        ageCorrecting = false
    }

    /// The server refused an account as under 18: ask it whether a correction is still allowed,
    /// so the button is not offered to someone who has used theirs (web reads `GET /api/profile`).
    private func refreshAgeCorrection() {
        guard !isGuest, let loadAgeStatus else { return }
        Task { [weak self] in
            guard let status = try? await loadAgeStatus() else { return }
            self?.canCorrectAge = status.mayCorrect
        }
    }

    nonisolated static func dateOfBirthErrorText(_ error: Error) -> String {
        switch error as? AppError {
        case .validation(let message)?:
            return message   // the server's localized `age.invalidDate`
        case .network(_, let code?)? where code == "age_correction_exhausted":
            return NSLocalizedString("chat.age.error.correctionExhausted", comment: "")
        default:
            return NSLocalizedString("chat.age.error.failed", comment: "")
        }
    }

    // MARK: - Load existing conversation

    func loadConversation() async {
        guard let id = conversationId, messages.isEmpty else { return }
        isLoadingConversation = true
        do {
            let conversation = try await service.loadConversation(id: id)
            let history = conversation.messages.enumerated().map { idx, m in m.chatMessage(id: String(idx)) }
            DiagnosticSnapshot.shared.record("chat history loaded messages=\(history.count) pictures=\(history.reduce(0) { $0 + $1.attachments.count }) withLink=\(history.reduce(0) { $0 + $1.attachments.filter { !$0.isGone }.count }) reports=\(history.filter { $0.reportDocument != nil }.count) media=\(Self.mediaSummary(conversation.messages.flatMap(\.media))) drawnDocMedia=\(history.filter { !$0.docMedia.isEmpty }.count) drawnPlaces=\(history.filter { $0.livePlaces != nil }.count)")
            // The stored history goes IN FRONT of whatever is already on screen: a question sent while it
            // was loading must not be overwritten when it arrives.
            messages = history + messages
        } catch where Task.isCancelled || (error as? AppError) == .cancellation {
            // 03/11: leaving the screen cancelled the load; that is not a failed history. Keep the id so the next appearance loads it again
            // (before, it turned the chat into a new one and the person came back to an empty screen).
            log.debug("load conversation cancelled")
        } catch {
            // Saving is a PUT that replaces the whole stored list. A chat that could not load its history
            // and kept this id would overwrite the stored conversation with the new messages only: it is a
            // new chat now.
            conversationId = nil
            self.error = Self.mapError(error, isGuest: isGuest)
            log.error("load conversation failed: \(error.diagnosticTag)")
        }
        isLoadingConversation = false
    }

    // MARK: - Initial data fetch (memory + preferences + onboarding)

    func fetchInitialData() async {
        async let memoryCheck: Bool = service.checkMemory()
        async let prefsCheck: [String]? = service.fetchPreferences()

        hasMemory = await memoryCheck

        if let prefs = await prefsCheck {
            userPreferences = prefs
            if !UserDefaults.standard.bool(forKey: Self.onboardedKey) {
                showOnboarding = true
            }
        }

        if let loc = await locationCoordinator.requestOnce() {
            cachedLocation = ["lat": loc.coordinate.latitude, "lng": loc.coordinate.longitude]
            hasLocationContext = true
        }
    }

    /// Asks the phone for a NEW fix (up to 10 s). Success replaces the kept one; failure (no permission, no answer) clears it, so this question
    /// goes out without a location and the next one cannot reuse a position that may be hours or days old.
    private func freshLocation() async -> [String: Double]? {
        guard let loc = await locationCoordinator.requestOnce(timeout: 10) else {
            cachedLocation = nil
            hasLocationContext = false
            return nil
        }
        let fix = ["lat": loc.coordinate.latitude, "lng": loc.coordinate.longitude]
        cachedLocation = fix
        hasLocationContext = true
        return fix
    }

    func completeOnboarding(prefs: [String]) {
        showOnboarding = false
        UserDefaults.standard.set(true, forKey: Self.onboardedKey)
        if !prefs.isEmpty {
            userPreferences = prefs
            Task { await service.savePreferences(prefs) }
        }
    }

    // MARK: - Send message

    /// Under 18 (`age_ineligible`): the chat input is locked and nothing is sent — the server would
    /// only refuse again. (Correction of a wrong date is the account's own flow.)
    var isAgeBlocked: Bool { error?.locksInput ?? false }

    /// The user is editing the date again: an error about the previous attempt no longer applies.
    func clearAgeFormError() {
        if ageFormError != nil { ageFormError = nil }
    }

    func send() {
        cancelAutoSend()
        let text = inputText.trimmingCharacters(in: .whitespacesAndNewlines)
        let attachments = stagedAttachments
        // Staged photos or documents are a question by themselves (the web sends them with an empty box).
        guard !text.isEmpty || !attachments.isEmpty, !isStreaming, !isAgeBlocked, !isAwaitingConsent else { return }
        inputText = ""
        error = nil
        stagedAttachments = []
        attachError = nil

        let userMsg = ChatMessage(role: .user, content: text, status: .complete, attachments: attachments)
        messages.append(userMsg)
        AppAnalytics.log(.chatSent(hasAttachment: !attachments.isEmpty))   // never the text

        startStreaming()
    }

    func sendQuickPrompt(_ text: String) {
        guard !isStreaming, !isAgeBlocked, !isAwaitingConsent else { return }
        // 03/11: the box is NOT cleared here. A suggestion chip sends its own text; wiping what the person was typing lost their draft.
        error = nil

        let userMsg = ChatMessage(role: .user, content: text, status: .complete)
        messages.append(userMsg)
        AppAnalytics.log(.chatSent(hasAttachment: false))

        startStreaming()
    }

    // MARK: - Stop / Cancel

    func stop() {
        // The token goes first: the cancelled turn's own task may still run its tail, and must find the turn gone.
        turnToken = nil
        streamTask?.cancel()
        streamTask = nil
        stopThinkTimer()
        isStreaming = false
        activeTool = nil
        // The reply bubble keeps the card, the charts and the pictures that had arrived (like its text).
        clearLiveAnnotations()

        if let last = messages.last, last.isAssistant, last.status == .streaming {
            if last.content.isEmpty, last.research == nil, last.charts.isEmpty, last.docMedia.isEmpty {
                // Nothing had arrived: an empty reply bubble would only enter the next turn's history.
                messages.removeLast()
            } else {
                messages[messages.count - 1].status = .complete
                // What was shown stays, and is stored (the turn's own Task no longer saves a stopped turn).
                scheduleSave()
            }
        }
    }

    // MARK: - Regenerate

    func regenerate() {
        guard !isStreaming, !isAgeBlocked, !isAwaitingConsent else { return }
        if let last = messages.last, last.isAssistant {
            messages.removeLast()
        }
        error = nil
        startStreaming()
    }

    // MARK: - AI-sharing agreement

    /// «Review AI data sharing» on a `403 ai_consent_required` bubble: the same sheet as Settings. The
    /// person's answer is recorded and synced by the consent store; nothing is resent from here.
    func reviewAIConsent() {
        consent?.requestFromSettings()
    }

    // MARK: - Resume after login

    /// Whether the held message should be resent once the person has signed in: the turn stopped on a
    /// «sign in» error and the last message is still the user's.
    nonisolated static func shouldResumeAfterLogin(error: ChatError?, lastIsUser: Bool, isStreaming: Bool, signedIn: Bool) -> Bool {
        guard signedIn, lastIsUser, !isStreaming else { return false }
        return error == .authRequired || error == .anonLimitReached
    }

    func resumeAfterLogin() {
        guard Self.shouldResumeAfterLogin(error: error, lastIsUser: messages.last?.isUser == true,
                                          isStreaming: isStreaming, signedIn: isAuthenticated) else { return }
        retry()
    }

    // MARK: - Retry after error

    func retry() {
        guard !isStreaming, !isAwaitingConsent else { return }
        // A reply that broke half way stays on screen marked as failed; the new attempt replaces it. Left in place it
        // would be doubled, and the history sent would end with the assistant's half answer instead of the question.
        if let last = messages.last, last.isAssistant, last.status == .failed {
            messages.removeLast()
        }
        error = nil
        startStreaming()
    }

    // MARK: - Share

    /// The artifact the TappyAI share sheet is showing, or nil. Set by `share(messageIndex:)`.
    @AppPublished var shareArtifact: ShareArtifact? = nil

    /// Share one assistant turn as the branded brochure (web parity: one canonical artifact
    /// + the TappyAI share sheet). Sources in priority order: the structured recommendation
    /// (`8:` annotation) → the plan → the prose. The system sheet stays reachable as "More apps".
    func share(messageIndex: Int, lang: String) {
        guard messages.indices.contains(messageIndex) else { return }
        let msg = messages[messageIndex]
        let subject = messages[..<messageIndex].last(where: { $0.isUser })?.content
            .trimmingCharacters(in: .whitespacesAndNewlines)
            .replacingOccurrences(of: "\\s+", with: " ", options: .regularExpression)
            .prefix(80).description
        let title = (subject?.isEmpty == false) ? subject! : "TappyAI"
        let parsed = ContentParser.parse(msg.content)
        if let view = msg.placesView, !view.items.isEmpty {
            shareArtifact = ShareArtifactBuilder.buildPlacesArtifact(view, title: title, lang: lang)
        } else if let plan = parsed.plan, !plan.days.isEmpty {
            // The block rides along: the share sheet publishes it and delivers the plan's page.
            shareArtifact = ShareArtifactBuilder.buildPlanArtifact(plan, title: title, lang: lang, planJSON: parsed.planJSON)
        } else {
            shareArtifact = ShareArtifactBuilder.buildProseArtifact(subject: title, prose: parsed.text)
        }
    }

    // MARK: - Feedback (like/dislike/report)

    func likeFeedback(messageIndex: Int, isActive: Bool) {
        guard let cid = conversationId else { return }
        if isActive {
            Task { await service.saveFeedback(conversationId: cid, messageIndex: messageIndex, type: "like") }
        } else {
            Task { await service.deleteFeedback(conversationId: cid, messageIndex: messageIndex, type: "like") }
        }
    }

    func dislikeFeedback(messageIndex: Int, isActive: Bool) {
        guard let cid = conversationId else { return }
        if isActive {
            Task { await service.saveFeedback(conversationId: cid, messageIndex: messageIndex, type: "dislike") }
        } else {
            Task { await service.deleteFeedback(conversationId: cid, messageIndex: messageIndex, type: "dislike") }
        }
    }

    func reportFeedback(messageIndex: Int) {
        guard let cid = conversationId else { return }
        Task { await service.saveFeedback(conversationId: cid, messageIndex: messageIndex, type: "report") }
    }

    // MARK: - Save place

    func savePlaceManual(name: String) {
        let placeId = "manual_\(Int(Date().timeIntervalSince1970 * 1000))"
        Task { await service.savePlace(placeId: placeId, placeName: name, placeAddress: "", placeType: "saved") }
    }

    func savePlaceFavorite(placeId: String, name: String, address: String, type: String) {
        Task { await service.savePlace(placeId: placeId, placeName: name, placeAddress: address, placeType: type) }
    }

    // MARK: - Stash / restore pending chat (anonymous continuity across login)

    func stashPendingChat() {
        guard !messages.isEmpty else { return }
        let payload = messages.map { ["role": $0.role.rawValue, "content": $0.content] }
        if let data = try? JSONSerialization.data(withJSONObject: payload) {
            UserDefaults.standard.set(data, forKey: Self.pendingChatKey)
        }
    }

    func restorePendingChat() {
        guard conversationId == nil, messages.isEmpty,
              let data = UserDefaults.standard.data(forKey: Self.pendingChatKey),
              let arr = try? JSONSerialization.jsonObject(with: data) as? [[String: String]] else { return }
        UserDefaults.standard.removeObject(forKey: Self.pendingChatKey)
        messages = arr.enumerated().compactMap { idx, dict in
            guard let role = dict["role"], let content = dict["content"] else { return nil }
            return ChatMessage(id: String(idx), role: MessageRole(rawValue: role) ?? .user, content: content)
        }
    }

    // MARK: - Emoji insert

    func insertEmoji(_ emoji: String) {
        inputText += emoji
    }

    // MARK: - Cancel pending auto-send (voice grace window)

    func cancelAutoSend() {
        autoSendTask?.cancel()
        autoSendTask = nil
        pendingSend = false
    }

    // MARK: - Voice

    func toggleVoice() {
        if voice.isListening {
            voice.stopListening()
        } else {
            voice.startListening(existingText: inputText)
        }
    }

    // MARK: - Nearby search (action chip)

    func nearbySearch() {
        // Localized because this is sent AS THE USER'S MESSAGE, not shown as UI. An English user
        // tapping "Nearby" was silently sending Vietnamese on their behalf — it appears in their
        // own transcript in a language they did not write, and it steers the model's reply.
        sendQuickPrompt(NSLocalizedString("chat.quickPrompt.nearby", comment: ""))
    }

    // MARK: - Streaming

    /// «Share data with AI» (App Review 5.1.2(i)): asked once, before the first message goes out.
    private let consent: AIConsentCoordinator?
    /// A turn is held for the person's answer to the sharing sheet. Nothing else may be sent meanwhile (a second
    /// question would join the held turn), so `send()` refuses and the input bar is locked while this is true.
    @AppPublished private(set) var isAwaitingConsent: Bool = false

    /// Whether this turn must wait for the person's answer. When it must, the sheet is shown and the turn
    /// resumes on «Đồng ý»; on «Để sau» NOTHING is sent and the typed text goes back into the box.
    private func holdForConsent() -> Bool {
        guard let consent, !consent.isGranted else { return false }
        guard !isAwaitingConsent else { return true }
        isAwaitingConsent = true
        Task { @MainActor [weak self] in
            let agreed = await consent.ensure()
            guard let self else { return }
            self.isAwaitingConsent = false
            if agreed {
                self.startStreaming()
            } else if let last = self.messages.last, last.isUser {
                self.inputText = last.content
                self.stagedAttachments = last.attachments.filter { !$0.data.isEmpty }
                self.messages.removeLast()
            }
        }
        return true
    }

    private func startStreaming() {
        if holdForConsent() { return }
        // Trim history from the front to stay under the backend's 24 000-char input cap.
        // The latest question carries its photo or PDF; an earlier one only names it (`MessagePayload.history`).
        var payloads = MessagePayload.history(from: messages)
        let maxChars = 20_000
        var totalChars = payloads.reduce(0) { $0 + $1.content.count }
        while totalChars > maxChars && payloads.count > 1 {
            totalChars -= payloads[0].content.count
            payloads.removeFirst()
        }

        let assistantMsg = ChatMessage(role: .assistant, content: "", status: .streaming)
        messages.append(assistantMsg)
        // The bubble is found by ITS id, never by a position: a history that loads meanwhile goes in front and
        // moves every index.
        let assistantId = assistantMsg.id
        // This turn's token. Everything the turn does after it has been stopped or replaced is dropped, so a turn
        // that ends late cannot clear the state of the next one.
        let token = UUID()
        turnToken = token

        isStreaming = true
        activeTool = nil
        endNotice = nil
        deepResetOn = nil
        progressHint = nil
        clearLiveAnnotations()
        startThinkTimer()
        // The mode this question goes out in, read now: a later pick is for the next question.
        let sentMode = mode

        streamTask = Task { [weak self] in
            guard let self else { return }
            /// Edits this turn's reply bubble, if the turn is still the current one and the bubble is still there.
            @MainActor func edit(_ change: (inout ChatMessage) -> Void) {
                guard self.turnToken == token,
                      let index = self.messages.firstIndex(where: { $0.id == assistantId }) else { return }
                change(&self.messages[index])
            }
            @MainActor func reply() -> ChatMessage? {
                self.messages.first(where: { $0.id == assistantId })
            }
            // A "near me" question goes out with a NEW fix and never an older one (web Round 42: maximumAge 0, 10 s, and without a location
            // when it fails, so the server asks where the person is). Any other question keeps the fix taken when the chat opened.
            var sentLocation = self.activeLocation
            if self.locationContextEnabled, let asked = payloads.last(where: { $0.role == MessageRole.user.rawValue })?.content,
               NearMeRequest.matches(asked) {
                sentLocation = await self.freshLocation()
                // Stopped or replaced while the phone was locating: this turn does not start.
                guard !Task.isCancelled, self.turnToken == token else { return }
            }
            let stream = self.service.chatWithContext(
                messages: payloads,
                userPreferences: self.userPreferences.isEmpty ? nil : self.userPreferences,
                responseStyle: ResponseStyle.current(),
                userLocation: sentLocation,
                guestAgeDeclaration: self.isGuest ? self.guestAge.declaration : nil,
                chatSessionId: self.chatSessionId,
                decisionEvidenceId: self.decisionEvidenceId,
                mode: sentMode
            )

            var streamReportedError = false
            var sawDone = false
            var streamOpened = false
            do {
                for try await frame in stream {
                    guard !Task.isCancelled, self.turnToken == token else { break }
                    // The stream is open: Deep Research was for this question (web `onResponse`). A request that was refused
                    // or never connected sends no frame and keeps it. Only if the person has not picked another mode meanwhile.
                    if !streamOpened {
                        streamOpened = true
                        if self.mode == sentMode { self.mode = sentMode.afterSend() }
                    }
                    switch frame {
                    case .text(let delta):
                        edit { $0.content += delta }
                        self.activeTool = nil

                    case .toolCall(let data):
                        if let call = Self.parseToolCall(data) {
                            self.activeTool = call.toolName
                            let invocation = ToolInvocation(
                                id: call.id, toolName: call.toolName, state: .calling
                            )
                            edit { $0.toolInvocations.append(invocation) }
                        }

                    case .toolResult(let data):
                        if let result = Self.parseToolResult(data) {
                            edit { message in
                                if let idx = message.toolInvocations.firstIndex(where: { $0.id == result.id }) {
                                    message.toolInvocations[idx].state = .result(result.data)
                                }
                            }
                        }
                        self.activeTool = nil

                    case .places(let view):
                        // Held on the message, never appended to `content` — so it cannot leak into
                        // the reply, into TTS or into what gets persisted.
                        // Share parity: the same decision, projected for the share sheet.
                        edit {
                            $0.livePlaces = view
                            $0.placesView = SharePlacesView(from: view)
                        }

                    case .placesCleared:
                        // The turn's decision names no place: the card drawn earlier comes off, as the web's `cleared` does.
                        edit {
                            $0.livePlaces = nil
                            $0.placesView = nil
                        }

                    case .stepEnd:
                        self.activeTool = nil

                    // The server's own end state (incomplete / interrupted): a status line, never answer text.
                    case .turnStatus(let status):
                        self.endNotice = status == .interrupted ? .interrupted : .incomplete

                    // The server's sentence for the current stage: replaces the rotating generic hint.
                    case .progress(_, let text):
                        self.progressHint = text

                    // ADR-024: store the key; the next turn echoes it. Never the evidence facts.
                    case .decisionEvidenceId(let key):
                        self.decisionEvidenceId = key

                    // The reports ran out: the question was answered as Thinking, and the person is told when they come back.
                    case .deepResetOn(let date):
                        self.deepResetOn = date

                    case .done:
                        sawDone = true

                    // The AI SDK data stream reports a failed turn as an `3:` error part on a 200 response. It was ignored, so a failed
                    // turn finished as an empty "complete" reply and the person saw no answer and no error.
                    case .unknown(let prefix, let payload) where prefix == "3":
                        streamReportedError = true
                        // I-02: the payload is the server's own words (it can quote the person's text); only its size is logged.
                        self.log.error("server error part in the chat stream (\(payload.count) bytes)")

                    // The Deep Research card, its charts and the section pictures (read and checked by the parser). The latest
                    // of each is the turn's. They go on the reply bubble as they arrive - so a Stop, or a drop after some text,
                    // keeps them with the text - and are published for the card to draw live. Never appended to `content`.
                    case .research(let status):
                        edit { $0.research = status }
                        self.liveResearch = status

                    case .charts(let charts):
                        edit { $0.charts = charts }
                        self.liveCharts = charts

                    case .docMedia(let items):
                        edit { $0.docMedia = items }
                        self.liveDocMedia = items

                    // The emergency hotlines: held on the reply (never in `content`), drawn as a card with call buttons.
                    case .safety(let cards):
                        edit { $0.safetyCards = cards }

                    // The blocks the model declared: held on the reply (the latest frame is the answer's), never in `content`.
                    case .presentation(let frame):
                        edit { $0.presentation = frame }

                    // The pictures for those blocks (they can arrive before or after the blocks themselves).
                    case .subjectImages(let frame):
                        edit { $0.subjectImages = frame }

                    // The pictures and place cards of this reply as the server sent them: kept on the reply and saved with the conversation.
                    case .mediaRecord(let kind, let data):
                        if let value = try? JSONDecoder().decode(JSONValue.self, from: data) {
                            edit { $0.recordMedia(kind: kind, value: value) }
                        }

                    case .messageStart, .unknown:
                        break
                    }
                }

                // A turn that was stopped or replaced ends here: `stop()` / the next turn own the state now.
                guard !Task.isCancelled, self.turnToken == token else { return }

                // A stream that ends with nothing to show is a failure, never a reply: say so and offer a retry.
                if Self.streamProducedNothing(content: reply()?.content ?? "",
                                              hasPlaces: reply()?.livePlaces != nil) {
                    throw AppError.streaming(reason: streamReportedError ? "server reported an error" : "empty reply")
                }

                // Half an answer, said so: a `3:` error part after some text, or a body that closed without its finish
                // frame (web `streamCut.ts`). The server's own status, when it sent one, wins.
                if self.endNotice == nil {
                    if streamReportedError { self.endNotice = .interrupted }
                    else if !sawDone { self.endNotice = .cut }
                }

                edit { $0.status = .complete }
                self.isStreaming = false
                self.activeTool = nil
                self.clearLiveAnnotations()
                self.stopThinkTimer()
                self.hasMemory = true
                // A whole reply (not a cut one): the shell may now ask, once, for the notification permission (see NotificationAsk).
                if self.endNotice == nil { NotificationCenter.default.post(name: .chatAnswerCompleted, object: nil) }

                // The save is NOT this turn's work: it runs in its own Task, after the message is built, so
                // Stop cannot cancel it and the input is not locked while the network call is out. A turn
                // that was stopped is saved by `stop()` itself.
                if self.endNotice == .cut {
                    // Half an answer the server stored whole: it is read back first, then saved (recovery saves in every outcome).
                    self.startAutoRecovery(token: token)
                } else {
                    self.scheduleSave()
                }

            } catch {
                // Not this turn's any more (stopped or replaced): leave the current state alone.
                guard self.turnToken == token else { return }

                self.isStreaming = false
                self.activeTool = nil
                self.clearLiveAnnotations()
                self.stopThinkTimer()

                if error is CancellationError || (error as? AppError) == .cancellation {
                    edit { $0.status = .complete }
                    return
                }

                if Self.streamProducedNothing(content: reply()?.content ?? "",
                                              hasPlaces: reply()?.livePlaces != nil) {
                    // nothing the person could read: no empty bubble next to the error
                    self.messages.removeAll { $0.id == assistantId }
                    self.error = Self.mapError(error, isGuest: self.isGuest)
                } else if Self.isConnectionDrop(error) {
                    // Half an answer and a lost (or silent) connection: the text stays, the line says so, and the whole answer is read
                    // back from the conversation the server stored. The writing area is free again (`isStreaming` is already false).
                    edit { $0.status = .complete }
                    self.endNotice = .connectionLost
                    self.startAutoRecovery(token: token)
                } else {
                    edit { $0.status = .failed }
                    self.error = Self.mapError(error, isGuest: self.isGuest)
                }
                if case .ageIneligible? = self.error { self.refreshAgeCorrection() }
                self.log.error("stream error: \(error.diagnosticTag)")
            }
        }
    }

    // MARK: - Recovery of a reply the connection lost

    /// A lost, timed-out, offline or watchdog-ended stream (not a refusal by the server): half an answer may be on screen.
    nonisolated static func isConnectionDrop(_ error: Error) -> Bool {
        switch error as? AppError {
        case .offline?, .streaming?: return true
        case .network(let status, _)?: return status == nil
        default: return false
        }
    }

    /// The turn whose reply was already read back once on its own (a second drop of the same turn waits for the button).
    private var autoRecoveredToken: UUID?
    /// A recovery is running (the button shows a spinner).
    @AppPublished private(set) var recovering = false
    /// The last recovery found no stored answer yet (the button stays; the line says so).
    @AppPublished private(set) var recoverFailed = false

    /// Reads the stored answer back once, by itself, for the turn that just lost its connection.
    private func startAutoRecovery(token: UUID) {
        guard autoRecoveredToken != token else { return }
        autoRecoveredToken = token
        Task { @MainActor in
            // A guest has no stored conversation to read back: the reply is kept as it is on screen.
            guard self.session.state.isAuthenticated else { self.scheduleSave(); return }
            await self.recoverReply()
        }
    }

    /// Back in the foreground with an unfinished reply on screen: the same read-back.
    func recoverIfInterrupted() {
        guard endNotice?.isRecoverable == true, !recovering, !isStreaming else { return }
        Task { @MainActor in await self.recoverReply() }
    }

    /// The server stores the whole answer even when the phone's connection dropped (a stored conversation, newest first). This reads it back and
    /// puts the whole text in place of the unfinished one. It takes the stored answer only when the stored last question is the one asked here
    /// and its answer is longer than what is on screen. Saves the conversation in every outcome (a reply that was held back from the save).
    func recoverReply() async {
        guard !isStreaming, !recovering, session.state.isAuthenticated,
              let index = messages.lastIndex(where: { $0.role == .assistant }),
              let asked = messages[..<index].last(where: { $0.role == .user })?.content else { return }
        let targetId = messages[index].id
        let partial = messages[index].content
        recovering = true
        recoverFailed = false
        defer { recovering = false }
        let askedKey = asked.trimmingCharacters(in: .whitespacesAndNewlines)
        do {
            let found: Conversation?
            if let id = conversationId {
                found = try await service.loadConversation(id: id)
            } else {
                found = try await service.savedConversation(endingWith: askedKey)
            }
            guard let conversation = found,
                  conversation.messages.last(where: { $0.role == MessageRole.user.rawValue })?
                      .content.trimmingCharacters(in: .whitespacesAndNewlines) == askedKey,
                  let full = conversation.messages.last(where: { $0.role == MessageRole.assistant.rawValue })?.content,
                  full.count > partial.count,
                  let at = messages.firstIndex(where: { $0.id == targetId }) else {
                recoverFailed = true
                scheduleSave()
                return
            }
            messages[at].content = full
            messages[at].status = .complete
            endNotice = nil
            conversationId = conversation.id
            hasMemory = true
            scheduleSave()
        } catch {
            log.error("recover reply failed: \(error.diagnosticTag)")
            recoverFailed = true
            scheduleSave()
        }
    }

    /// True when a finished stream left nothing the person can read: no text and no place card.
    /// «Nothing» means nothing the reader can SEE: also a reply whose text is only marker blocks that decode to no card.
    nonisolated static func streamProducedNothing(content: String, hasPlaces: Bool) -> Bool {
        if hasPlaces { return false }
        if content.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty { return true }
        let p = ContentParser.parse(content)
        return p.text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
            && p.ctaButtons.isEmpty && p.plan == nil && p.followups.isEmpty && p.images.isEmpty
            && p.shopping == nil && p.places.isEmpty && p.media.isEmpty
    }

    /// The running turn's card, charts and pictures are gone from the live state (the reply bubble holds them).
    private func clearLiveAnnotations() {
        liveResearch = nil
        liveCharts = []
        liveDocMedia = []
    }

    // MARK: - Think timer

    private func startThinkTimer() {
        thinkHintIndex = 0
        thinkTimer = Timer.publish(every: 1.8, on: .main, in: .common)
            .autoconnect()
            .sink { [weak self] _ in
                self?.thinkHintIndex += 1
            }
        // A turn is streaming: the diagnostics will say if the main thread stops answering meanwhile (a frozen screen cannot report itself).
        stallWatch.start()
    }

    private func stopThinkTimer() {
        thinkTimer?.cancel()
        thinkTimer = nil
        thinkHintIndex = 0
        // Not stopped at once: the finished answer is drawn after the stream ends, and a hang there must leave a line too.
        stallWatch.stopLater(after: 90)
    }

    private let stallWatch = MainThreadStallWatch()

    // MARK: - Conversation persistence

    /// Kinds and counts of the media elements a save sends or a reopened chat brings (diagnostics only; no content): `doc_media:1,places:2`, or `none`.
    nonisolated static func mediaSummary(_ elements: [JSONValue]) -> String {
        var counts: [String: Int] = [:]
        for element in elements { counts[(element.kind ?? "?").replacingOccurrences(of: "tappy.", with: "").replacingOccurrences(of: ".v1", with: ""), default: 0] += 1 }
        return counts.isEmpty ? "none" : counts.sorted { $0.key < $1.key }.map { "\($0.key):\($0.value)" }.joined(separator: ",")
    }

    /// Asks for the conversation to be saved. The save runs in a Task of its own (not the turn's `streamTask`, which
    /// Stop cancels) and one save at a time: a request that comes while a save is out is folded into ONE more save
    /// that runs when it returns, so two quick turns never create two conversations and an older PUT never lands
    /// after a newer one.
    private func scheduleSave() {
        saveRequestedAgain = true
        guard saveTask == nil else { return }
        saveTask = Task { @MainActor in
            while self.saveRequestedAgain {
                self.saveRequestedAgain = false
                await self.persistConversation()
            }
            self.saveTask = nil
        }
    }

    private var saveTask: Task<Void, Never>?
    private var saveRequestedAgain = false

    /// One save, from the list as it is NOW (read when the request is built, not when the turn ended). A reply that
    /// is still streaming is not part of it.
    private func persistConversation() async {
        guard session.state.isAuthenticated else { return }
        // The pictures of the questions go to the server first (once each); a failed upload leaves the picture without a path and the save
        // carries the text as before: the next save tries again.
        await uploadPendingPictures()
        let stored = messages.filter { $0.status != .streaming }
        guard !stored.isEmpty else { return }
        // A picture is saved as a REFERENCE to the copy the server holds; a PDF or other document is not saved (a question that was only a
        // file is saved as the note naming it).
        let payloads = MessagePayload.saved(from: stored)
        DiagnosticSnapshot.shared.record("chat save messages=\(payloads.count) pictureRefs=\(payloads.reduce(0) { $0 + $1.refs.count }) media=\(Self.mediaSummary(payloads.flatMap(\.media)))")
        let title = payloads.first(where: { $0.role == MessageRole.user.rawValue })?.content.prefix(50).description ?? "Chat"

        do {
            if let id = conversationId {
                // Messages only: the server writes just what it is sent, so a title renamed elsewhere is not overwritten by the first 50 characters.
                try await service.updateConversation(id: id, messages: payloads)
            } else {
                let saved = try await service.saveConversation(
                    title: title, category: category, messages: payloads
                )
                conversationId = saved.id
            }
            // Reopening this chat from history later keeps the same chatSessionId (R14).
            if let id = conversationId { sessionIdStore.put(id, chatSessionId) }
        } catch {
            log.error("persist failed: \(error.diagnosticTag)")
        }
    }

    /// Uploads every picture of the person's questions that the server does not hold yet (`POST /api/chat-media`, at most 4 per question, one by
    /// one: the server allows 20 uploads a minute) and remembers each one's path on its message.
    private func uploadPendingPictures() async {
        for message in messages where message.role == .user {
            let pending = message.attachments.filter { $0.kind == .image && $0.remotePath == nil && !$0.data.isEmpty && $0.mime != "image/gif" }
            let held = message.attachments.filter { $0.remotePath != nil }.count
            for attachment in pending.prefix(max(0, 4 - held)) {
                guard let path = await service.uploadChatPicture(attachment),
                      let m = messages.firstIndex(where: { $0.id == message.id }),
                      let a = messages[m].attachments.firstIndex(where: { $0.id == attachment.id }) else { continue }
                messages[m].attachments[a].remotePath = path
            }
        }
    }

    // MARK: - Parsing helpers

    struct ToolCallParsed { let id: String; let toolName: String }
    struct ToolResultParsed { let id: String; let data: Data }

    /// The one JSON object a `9:` / `a:` frame carries. The AI SDK v4 data stream sends an OBJECT
    /// (`{toolCallId, toolName, args}` / `{toolCallId, result}`); an array of them (first element wins) is read too.
    private nonisolated static func toolFrameObject(_ data: Data) -> [String: Any]? {
        let json = try? JSONSerialization.jsonObject(with: data)
        if let object = json as? [String: Any] { return object }
        if let array = json as? [[String: Any]] { return array.first }
        return nil
    }

    nonisolated static func parseToolCall(_ data: Data) -> ToolCallParsed? {
        guard let object = toolFrameObject(data),
              let id = object["toolCallId"] as? String,
              let name = object["toolName"] as? String else { return nil }
        return ToolCallParsed(id: id, toolName: name)
    }

    nonisolated static func parseToolResult(_ data: Data) -> ToolResultParsed? {
        guard let object = toolFrameObject(data),
              let id = object["toolCallId"] as? String else { return nil }
        // A result that is a bare string or number is a JSON fragment: encoding it as a top-level value needs the option
        // (without it Foundation raises instead of throwing).
        let result: Any = object["result"] ?? [String: Any]()
        let options: JSONSerialization.WritingOptions = JSONSerialization.isValidJSONObject(result) ? [] : [.fragmentsAllowed]
        let resultData = (try? JSONSerialization.data(withJSONObject: result, options: options)) ?? Data()
        return ToolResultParsed(id: id, data: resultData)
    }

    // MARK: - Error mapping

    /// [isGuest] matters for one code: `age_declaration_required` is the GUEST answer. A signed-in
    /// user only receives it when the server's identity lookup failed and it fell back to the guest
    /// check (`route.ts`, "UNMETERED MUST NEVER MEAN UNGATED"). Showing the guest birth-year form
    /// there loops — the account's request never carries the guest header — so it is a temporary
    /// failure: retriable, nothing to fill in.
    nonisolated static func mapError(_ error: Error, isGuest: Bool = true) -> ChatError {
        guard let appError = error as? AppError else {
            return .generic
        }
        switch appError {
        case .authentication(let reason):
            switch reason {
            case .anonLimitReached: return .anonLimitReached
            case .freeLimitReached: return .freeLimitReached
            case .planLimitReached(let message): return .planLimitReached(message: message)
            case .deepResearchLimitReached(let message): return .deepResearchLimit(message: message)
            case .proDailyLimitReached(let message): return .proDailyLimit(message: message)
            case .rateLimited(let message): return .rateLimited(message: message)
            // The server holds no current AI-sharing agreement: not a sign-in problem (that would send a
            // signed-in person to the login screen), the remedy is the consent sheet.
            case .aiConsentRequired(let message): return .aiConsentRequired(message: message)
            case .ageGate(let code, let message):
                switch AgeGateCode(rawValue: code) {
                case .declarationRequired:
                    return isGuest ? .ageDeclarationRequired(message: message) : .generic
                case .verificationRequired: return .ageVerificationRequired(message: message)
                case .ineligible: return .ageIneligible(message: message)
                case nil: return .authRequired
                }
            case .unauthenticated: return .authRequired
            default: return .authRequired
            }
        case .offline: return .offline
        case .streaming: return .generic
        default: return .generic
        }
    }
}

// MARK: - Reply end notice

/// How a reply that did not finish cleanly ended. A fixed line under the reply, in the app's language, and
/// never text of the answer; no billing claim is made (only the server decides about a refund).
enum ChatEndNotice: Equatable, Sendable {
    /// The body closed without its finish frame (`d:`): half an answer. Offers «answer again» and «load the answer».
    case cut
    /// Server turn status `incomplete`: the answer may be missing its end.
    case incomplete
    /// Server turn status `interrupted`, or a `3:` error part after some text.
    case interrupted
    /// The connection dropped, or went silent, after some text: the text stays and the whole answer can be read back from the saved
    /// conversation («Tải câu trả lời»).
    case connectionLost

    var messageKey: String {
        switch self {
        case .cut: return "chat.streamCut"
        case .incomplete: return "chat.turnIncomplete"
        case .interrupted: return "chat.turnInterrupted"
        case .connectionLost: return "chat.streamLost"
        }
    }

    /// The reply may be only a part of what the server wrote and stored: the whole one can be fetched.
    var isRecoverable: Bool { self == .cut || self == .connectionLost }
}

// MARK: - Chat error enum

enum ChatError: Equatable, Sendable {
    case generic
    case offline
    case authRequired
    case anonLimitReached
    case freeLimitReached
    /// 429 `plan_limit_reached` — a paid plan spent its daily questions; `message` is the server's sentence.
    case planLimitReached(message: String?)
    /// 429 `deep_research_limit_reached` — the plan's Deep Research reports for the month are spent.
    case deepResearchLimit(message: String?)
    /// 429 `pro_daily_limit_reached` — the hidden daily ceiling of a paid account.
    case proDailyLimit(message: String?)
    /// 429 `rate_limit` — too many requests in a minute.
    case rateLimited(message: String?)
    /// 403 `ai_consent_required` — no current AI-sharing agreement on the server; offers the consent sheet.
    case aiConsentRequired(message: String?)
    /// 18+ gate — guest must state their age (inline year / "I am 18 or older").
    case ageDeclarationRequired(message: String?)
    /// 18+ gate — account has no date of birth; collect it and save via `PATCH /api/profile`.
    case ageVerificationRequired(message: String?)
    /// 18+ gate — under 18. Blocked; no way around it from the client.
    case ageIneligible(message: String?)

    /// Under 18: nothing may be sent, so the chat input is locked. Every other state leaves the
    /// input usable (the age forms included — the user may still type while answering them).
    var locksInput: Bool {
        if case .ageIneligible = self { return true }
        return false
    }

    var isRetriable: Bool {
        switch self {
        case .generic, .offline: return true
        case .authRequired, .anonLimitReached, .freeLimitReached, .planLimitReached, .aiConsentRequired,
             .deepResearchLimit, .proDailyLimit, .rateLimited,
             .ageDeclarationRequired, .ageVerificationRequired, .ageIneligible: return false
        }
    }

    /// The sentence for a limit state: the server's own when it sent one (already in the request language), else the app's.
    /// Nil for every other state.
    var limitSentence: String? {
        switch self {
        case .deepResearchLimit(let message):
            return message ?? NSLocalizedString("chat.error.deepResearchLimit", comment: "")
        case .proDailyLimit(let message):
            return message ?? NSLocalizedString("chat.error.proDailyLimit", comment: "")
        case .rateLimited(let message):
            return message ?? NSLocalizedString("chat.error.rateLimited", comment: "")
        default:
            return nil
        }
    }
}
