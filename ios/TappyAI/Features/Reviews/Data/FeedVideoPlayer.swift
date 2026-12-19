import AVFoundation
import Combine

@MainActor
final class FeedVideoPlayer: AppObservableObject {
    @AppPublished private(set) var isPlaying = false
    /// A player is born muted; `setActive(true)` turns the sound on at once while `feedAudioUnlocked` (now the default).
    @AppPublished private(set) var isMuted = true
    @AppPublished var userPaused = false
    /// True from the moment a clip is asked for until it is really playing (the cover and a spinner show meanwhile).
    @AppPublished private(set) var isBuffering = false
    /// The item could not be loaded (network, bad file). The cell shows «try again» instead of a silent black area.
    @AppPublished private(set) var failed = false
    private var itemCancellables = Set<AnyCancellable>()

    /// Called on deactivation or loop-back with (watchSeconds, completionRate).
    var onInteract: ((Int, Double) -> Void)?

    let player = AVPlayer()
    private var watchdogTimer: AnyCancellable?
    private var currentURL: URL?
    private var endObserver: Any?
    private var watchStart: Date?

    /// Sound is ON from the first clip (owner UAT: «clip phải chạm thêm mới nghe tiếng»; Android plays with sound since 20/07).
    /// The web starts muted only because a browser forbids autoplay with sound; a native AVPlayer is not bound by that rule and
    /// the audio session is `.playback`, so the phone's volume decides. The person can still mute (setMuted(true) turns it off).
    static var feedAudioUnlocked = true

    /// Clips the person muted with their OWN speaker button, by manifest URL. Kept only while the app runs (never saved): a clip muted here stays
    /// muted when the person swipes away and back, and every other clip keeps its sound.
    private static var clipMutedURLs = Set<URL>()
    /// This clip is muted by its own button (not by the feed's sound setting).
    @AppPublished private(set) var userMuted = false

    /// The volume slider's value (0...1), one for the whole session: every clip plays at it while it is not muted. Never saved.
    static var sharedVolume: Double = ClipVolume.default
    /// This player's copy of `sharedVolume`, published so the slider redraws.
    @AppPublished private(set) var volumeLevel: Double = ClipVolume.default

    /// The slider. Above 0 it sets the session volume (and turns the sound on if the clip was muted); at 0 it mutes THIS clip, like its speaker button.
    func setClipVolume(_ value: Double) {
        let level = ClipVolume.clamp(value)
        if level <= 0 {
            if !isMuted { toggleClipMute() }
            return
        }
        Self.sharedVolume = level
        volumeLevel = level
        if isMuted { toggleClipMute() } else { player.volume = Float(level) }
    }

    // MARK: - One coherent lifecycle (the invariant: ONLY THE ACTIVE CLIP MAY PLAY)
    //
    // Every player the feed, a profile's clip viewer or a single shared clip creates is registered here. Two guarantees hang off it:
    //  • `setActive(true)` first deactivates whichever clip was active before, so two clips can never play together;
    //  • `pauseAll()` stops every live player and releases the audio session — called when Explore (or the viewer) goes away.
    // UAT build 129: the clip the person swiped away from kept playing, and kept playing after leaving Explore, because the only
    // thing that paused a clip was an `isActive` change that a page controller never delivers to a page that is no longer on screen.
    private static let live = NSHashTable<FeedVideoPlayer>.weakObjects()
    private static weak var activePlayer: FeedVideoPlayer?

    /// Stops every clip and gives the audio session back (so other apps' audio can resume). Idempotent.
    static func pauseAll() {
        for p in live.allObjects { p.deactivate() }
        YouTubePlayerController.stopAll()
        activePlayer = nil
        try? AVAudioSession.sharedInstance().setActive(false, options: .notifyOthersOnDeactivation)
    }

    /// The clip that is on screen stops NOW because the page changed. Unlike `pauseAll` it keeps the audio session: the next page is about to
    /// play. 03/11: a swipe from a clip to a photo or an external-link post activated no player at all, so nothing stopped the clip that was left
    /// (the previous clip's sound kept playing); the feed calls this the moment a page change completes, whatever the next post is.
    static func deactivateActive() { activePlayer?.deactivate() }

    /// Players that are currently producing sound or moving pictures (a test pins this to «at most one»).
    static var playingCount: Int { live.allObjects.filter { $0.player.timeControlStatus != .paused }.count }

    /// The clip's clock for the scrubber under it (seconds). `durationSeconds` stays 0 until the clip's length is known.
    @AppPublished private(set) var positionSeconds: Double = 0
    @AppPublished private(set) var durationSeconds: Double = 0
    private var clockObserver: Any?

    /// Moves the playhead (the scrubber's drag). Exact, so the picture is the frame that was asked for.
    func seek(toSeconds seconds: Double) {
        guard durationSeconds > 0 else { return }
        let target = min(max(0, seconds), durationSeconds)
        positionSeconds = target
        player.seek(to: CMTime(seconds: target, preferredTimescale: 600), toleranceBefore: .zero, toleranceAfter: .zero)
    }

    init() {
        player.isMuted = true
        player.volume = Float(Self.sharedVolume)
        volumeLevel = Self.sharedVolume
        player.automaticallyWaitsToMinimizeStalling = true
        configureAudioSession()
        Self.live.add(self)
        // One observer for the life of this player (it outlives every item it plays): position and length, four times a second.
        clockObserver = player.addPeriodicTimeObserver(forInterval: CMTime(seconds: 0.25, preferredTimescale: 600), queue: .main) { [weak self] time in
            Task { @MainActor in
                guard let self else { return }
                let length = self.player.currentItem?.duration.seconds ?? 0
                let known = length.isFinite && length > 0 ? length : 0
                if abs(known - self.durationSeconds) > 0.01 { self.durationSeconds = known }
                if time.seconds.isFinite, abs(time.seconds - self.positionSeconds) > 0.01 { self.positionSeconds = max(0, time.seconds) }
            }
        }
    }

    deinit {
        if let obs = clockObserver { player.removeTimeObserver(obs) }
        player.pause()
        watchdogTimer?.cancel()
        if let obs = endObserver {
            NotificationCenter.default.removeObserver(obs)
        }
    }

    // MARK: - Load

    func load(url: URL) {
        guard url != currentURL else { return }
        currentURL = url
        userPaused = false
        watchStart = nil
        cancelExplore()
        recoveries = 0
        recoveryAsset = nil

        // Explore HLS clip (private CDN): the playback grant and its cookie come first. Old MP4 / other links go straight on.
        if let assetId = ExploreVideoPlayback.assetId(fromManifestURL: url), let service = ExploreVideoRuntime.service {
            recoveryAsset = (assetId, service)
            beginExploreLoad(assetId: assetId, service: service)
            return
        }

        install(item: AVPlayerItem(url: url))
    }

    // MARK: - Explore video (contract §5)

    /// The post's text overlay, only when it passed the validator. Drawn above the video by `OverlayLayersView`.
    @AppPublished private(set) var overlayDoc: OverlayDocument?
    @AppPublished private(set) var playheadMs: Int = 0
    @AppPublished private(set) var videoSize: CGSize = .zero
    private var exploreTask: Task<Void, Never>?
    private var refreshTask: Task<Void, Never>?
    private var timeObserver: Any?

    private func cancelExplore() {
        exploreTask?.cancel()
        exploreTask = nil
        refreshTask?.cancel()
        refreshTask = nil
        if let obs = timeObserver { player.removeTimeObserver(obs); timeObserver = nil }
        overlayDoc = nil
        playheadMs = 0
        videoSize = .zero
    }

    private func beginExploreLoad(assetId: String, service: ExploreVideoService) {
        failed = false
        isBuffering = true
        exploreTask = Task { [weak self] in
            do {
                let grant = try await service.playback(assetId: assetId)
                try Task.checkCancellation()
                guard let self else { return }
                // 404 or an unusable grant = do not play.
                guard let prepared = ExploreVideoPlayback.prepare(grant) else {
                    DiagnosticSnapshot.shared.record("clip playback grant unusable asset=\(assetId.prefix(8))", isError: true)
                    self.failed = true
                    self.isBuffering = false
                    return
                }
                self.install(item: AVPlayerItem(asset: ExploreVideoPlayback.makeAsset(prepared)))
                self.applyOverlay(prepared.overlay)
                self.scheduleRefresh(assetId: assetId, service: service, after: prepared.refreshAfter)
            } catch is CancellationError {
                // replaced by another clip
            } catch {
                guard let self else { return }
                // Which refusal it was (404 = the server will not play it), never any text of the post.
                DiagnosticSnapshot.shared.record("clip playback request failed asset=\(assetId.prefix(8)) \(error.diagnosticTag)", isError: true)
                self.failed = true
                self.isBuffering = false
            }
        }
    }

    /// How many times a failed Explore clip is re-requested before the error shows (contract §2.9). Reset when a clip plays or the person retries.
    static let maxRecoveries = 3
    private var recoveries = 0
    private var recoveryAsset: (id: String, service: ExploreVideoService)?

    /// Starts a recovery of the current Explore clip when one is left; false when there is none to start (an old MP4, no recoveries left).
    private func recoverExploreClip() -> Bool {
        guard let recovery = recoveryAsset, recoveries < Self.maxRecoveries else { return false }
        recoveries += 1
        DiagnosticSnapshot.shared.record("clip playback recovery \(recoveries)/\(Self.maxRecoveries) asset=\(recovery.id.prefix(8))")
        exploreTask?.cancel()
        let position = player.currentTime()
        exploreTask = Task { [weak self] in
            do {
                let grant = try await recovery.service.playback(assetId: recovery.id)
                try Task.checkCancellation()
                guard let self else { return }
                guard let prepared = ExploreVideoPlayback.prepare(grant) else {
                    self.failed = true
                    self.isBuffering = false
                    return
                }
                self.install(item: AVPlayerItem(asset: ExploreVideoPlayback.makeAsset(prepared)))
                if position.isValid, position.seconds > 0 { self.player.seek(to: position, completionHandler: { _ in }) }
                self.applyOverlay(prepared.overlay)
                self.scheduleRefresh(assetId: recovery.id, service: recovery.service, after: prepared.refreshAfter)
                if !self.userPaused { self.player.play() }
            } catch is CancellationError {
            } catch {
                guard let self else { return }
                DiagnosticSnapshot.shared.record("clip playback recovery failed asset=\(recovery.id.prefix(8)) \(error.diagnosticTag)", isError: true)
                self.failed = true
                self.isBuffering = false
            }
        }
        return true
    }

    private func applyOverlay(_ doc: OverlayDocument?) {
        overlayDoc = doc
        if let obs = timeObserver { player.removeTimeObserver(obs); timeObserver = nil }
        guard doc != nil else { return }
        timeObserver = player.addPeriodicTimeObserver(forInterval: CMTime(seconds: 0.1, preferredTimescale: 600), queue: .main) { [weak self] time in
            Task { @MainActor in
                guard let self else { return }
                let ms = Int(max(0, time.seconds) * 1000)
                if ms != self.playheadMs { self.playheadMs = ms }
                if let size = self.player.currentItem?.presentationSize, size != self.videoSize { self.videoSize = size }
            }
        }
    }

    /// Renews the CDN cookie at ~80% of its lifetime. AVURLAsset fixes its cookies when it is made, so the renewal builds a new
    /// asset and swaps it in at the same position (a short hiccup every ~8 minutes). Revoked (404) = stop; other errors = retry later.
    private func scheduleRefresh(assetId: String, service: ExploreVideoService, after seconds: TimeInterval) {
        refreshTask?.cancel()
        refreshTask = Task { [weak self] in
            try? await Task.sleep(nanoseconds: UInt64(max(1, seconds) * 1_000_000_000))
            guard !Task.isCancelled else { return }
            do {
                let grant = try await service.playback(assetId: assetId)
                guard !Task.isCancelled, let self else { return }
                guard let prepared = ExploreVideoPlayback.prepare(grant) else { return }
                let position = self.player.currentTime()
                self.install(item: AVPlayerItem(asset: ExploreVideoPlayback.makeAsset(prepared)))
                self.player.seek(to: position, completionHandler: { _ in })
                self.scheduleRefresh(assetId: assetId, service: service, after: prepared.refreshAfter)
            } catch {
                guard !Task.isCancelled, let self else { return }
                if ExploreVideoIssue.from(error) == .notFound {
                    self.player.pause()
                    self.failed = true
                    self.isBuffering = false
                } else {
                    self.scheduleRefresh(assetId: assetId, service: service, after: ExploreVideoPlayback.retryAfterFailure)
                }
            }
        }
    }

    /// Puts an item on the player and wires its status / buffering / end-of-clip observers (shared by every kind of clip).
    private func install(item: AVPlayerItem) {
        if let obs = endObserver {
            NotificationCenter.default.removeObserver(obs)
            endObserver = nil
        }

        // Start small: a feed clip needs a first frame fast, not a deep buffer (less to download before it shows).
        item.preferredForwardBufferDuration = 4
        player.replaceCurrentItem(with: item)
        failed = false
        isBuffering = true
        itemCancellables.removeAll()
        item.publisher(for: \.status)
            .sink { [weak self] status in
                Task { @MainActor in
                    if status == .failed {
                        // The clip's own error: the CoreMedia code and, when the CDN answered, its HTTP status (a 403 = the cookie was not sent).
                        let ns = item.error as NSError?
                        let http = item.errorLog()?.events.last?.errorStatusCode ?? 0
                        DiagnosticSnapshot.shared.record("clip player failed \(ns?.domain ?? "?")#\(ns?.code ?? 0) http=\(http)", isError: true)
                        // An Explore clip whose cookie the CDN refused (403) or whose connection dropped: ask the server for a fresh playback
                        // grant and start again, up to three times (web MAX_NETWORK_RECOVERIES = 3), before the error and «Thử lại» show.
                        if let self, self.recoverExploreClip() { return }
                        self?.failed = true
                        self?.isBuffering = false
                    }
                }
            }
            .store(in: &itemCancellables)
        player.publisher(for: \.timeControlStatus)
            .sink { [weak self] status in
                Task { @MainActor in
                    guard let self, !self.failed else { return }
                    if status == .playing { self.recoveries = 0 }
                    self.isBuffering = status != .playing && !self.userPaused
                }
            }
            .store(in: &itemCancellables)

        endObserver = NotificationCenter.default.addObserver(
            forName: .AVPlayerItemDidPlayToEndTime,
            object: item,
            queue: .main
        ) { [weak self] _ in
            Task { @MainActor in
                guard let self else { return }
                self.fireInteract(completionRate: 1.0)
                self.player.seek(to: .zero)
                self.player.play()
            }
        }
    }

    /// Gives the clip's memory back: stops it and drops its item (decoder and buffer). 03/11: every clip ever shown kept its AVPlayerItem for the
    /// life of the feed, so a long session grew until iOS ended the app. A page that needs the clip again loads it again.
    func release() {
        if Self.activePlayer === self { Self.activePlayer = nil }
        pause(byUser: false)
        itemCancellables.removeAll()
        if let obs = endObserver { NotificationCenter.default.removeObserver(obs); endObserver = nil }
        player.replaceCurrentItem(with: nil)
        currentURL = nil
        isBuffering = false
        watchStart = nil
    }

    /// «Try again» after a failed load: the same URL, from scratch.
    func retry() {
        guard let url = currentURL else { return }
        currentURL = nil
        load(url: url)
        if !userPaused { ensurePlaying() }
    }

    // MARK: - Active-driven playback (matches Web's `active` prop)

    func setActive(_ active: Bool) {
        if active {
            // Only one clip at a time: whatever was active before stops NOW, before this one starts.
            if let previous = Self.activePlayer, previous !== self { previous.deactivate() }
            Self.activePlayer = self
            watchStart = Date()
            player.volume = Float(Self.sharedVolume)
            volumeLevel = Self.sharedVolume
            // A clip the person muted with its own button stays muted; the feed's sound setting only decides the clips they did not mute.
            userMuted = currentURL.map { Self.clipMutedURLs.contains($0) } ?? false
            if userMuted {
                applyMute(true)
            } else if Self.feedAudioUnlocked {
                setMuted(false)
            }
            if !userPaused {
                ensurePlaying()
            }
        } else {
            deactivate()
        }
    }

    /// The clip is no longer the one on screen: bank the watch time, stop it, forget it as the active one.
    private func deactivate() {
        if Self.activePlayer === self { Self.activePlayer = nil }
        fireInteract(completionRate: nil)
        pause(byUser: false)
    }

    // MARK: - Gesture: single tap

    /// One tap, one meaning (Web `feedShared.tsx` `onPointerUp` / `isFeedAudioUnlocked`): while sound is still locked the tap
    /// UNLOCKS it and the clip keeps playing; only once sound is on does a tap pause or resume. Before, the first tap both paused the clip and
    /// unmuted it, so the person had to tap twice — pause, then resume — before hearing anything.
    func handleTap() {
        // A clip the person muted with its own button is not unmuted by a tap elsewhere on it: only its button turns it back on.
        if isMuted && !userMuted {
            setMuted(false)
            userPaused = false
            ensurePlaying()
        } else {
            togglePlay()
        }
    }

    func togglePlay() {
        if isPlaying {
            pause(byUser: true)
        } else {
            userPaused = false
            ensurePlaying()
        }
    }

    // MARK: - Audio unlock (first user tap anywhere in feed)

    func unlockAudio() {
        guard !userMuted, !Self.feedAudioUnlocked || isMuted else { return }
        setMuted(false)
    }

    /// The clip's own speaker button: mutes or unmutes THIS clip only. The feed's sound setting and the other clips do not change, and the clip
    /// does not pause (the button is not a play gesture).
    func toggleClipMute() {
        guard let url = currentURL else { return }
        // Decided from the sound the clip REALLY has (`isMuted`), not from the «I muted it» flag: a clip that starts muted (autoplay) has
        // `userMuted == false`, and flipping the flag left it silent while the icon claimed sound was on («bấm không có tác dụng», owner 2/12).
        let next = ClipMuteRule.toggled(isMuted: isMuted)
        userMuted = next.userMuted
        if next.userMuted { Self.clipMutedURLs.insert(url) } else { Self.clipMutedURLs.remove(url) }
        if next.muted { applyMute(true) } else { setMuted(false) }   // turning sound on also unlocks the feed's sound for the clips that follow
    }

    /// Mutes or unmutes the player only. Turning sound ON re-asserts the playback audio session, as `setMuted` does.
    private func applyMute(_ muted: Bool) {
        player.isMuted = muted
        player.volume = Float(Self.sharedVolume)
        volumeLevel = Self.sharedVolume
        isMuted = muted
        if !muted { configureAudioSession() }
    }

    /// One place decides sound. The person's choice is remembered for the clips that follow
    /// (`feedAudioUnlocked`), and turning sound ON re-asserts the playback audio session: the microphone
    /// screen leaves a record category behind, which plays through the earpiece or not at all.
    func setMuted(_ muted: Bool) {
        Self.feedAudioUnlocked = !muted
        player.isMuted = muted
        player.volume = Float(Self.sharedVolume)
        volumeLevel = Self.sharedVolume
        isMuted = muted
        if !muted { configureAudioSession() }
    }

    /// 🚨 Used to be `if isMuted { unlockAudio() }` with an unlock that returned early once any clip had
    /// unlocked: after muting, the speaker button could never turn sound back on.
    func toggleMute() { setMuted(!isMuted) }

    // MARK: - Private

    private func ensurePlaying() {
        if !isMuted { configureAudioSession() }   // after the mic screen, the session must be playback again
        player.play()
        isPlaying = true
        startWatchdog()
    }

    private func pause(byUser: Bool) {
        watchdogTimer?.cancel()
        watchdogTimer = nil
        player.pause()
        isPlaying = false
        if byUser { userPaused = true }
    }

    private func startWatchdog() {
        watchdogTimer?.cancel()
        watchdogTimer = Timer.publish(every: 0.3, on: .main, in: .common)
            .autoconnect()
            .sink { [weak self] _ in
                Task { @MainActor in
                    guard let self, !self.userPaused else { return }
                    if self.player.timeControlStatus == .paused {
                        self.player.play()
                        if !self.isMuted {
                            self.player.isMuted = false
                        }
                    }
                }
            }
    }

    private func configureAudioSession() {
        do {
            // `.playback` = plays with the silent switch on and through the speaker; no mix option, so this clip owns the audio.
            try AVAudioSession.sharedInstance().setCategory(.playback, mode: .moviePlayback, options: [])
            try AVAudioSession.sharedInstance().setActive(true)
        } catch {}
    }

    private func fireInteract(completionRate: Double?) {
        guard let start = watchStart, let callback = onInteract else { return }
        watchStart = nil
        let watchSeconds = max(0, Int(Date().timeIntervalSince(start)))
        guard watchSeconds > 0 else { return }

        let rate: Double
        if let r = completionRate {
            rate = r
        } else if let duration = player.currentItem?.duration,
                  duration.isValid, duration.seconds > 0,
                  let current = player.currentItem?.currentTime() {
            rate = min(1.0, current.seconds / duration.seconds)
        } else {
            rate = 0
        }

        callback(watchSeconds, rate)
    }
}

/// The feed's players, one per post, kept OUT of SwiftUI state: the feed asks for a player while it builds a page, and writing `@State` there
/// is a mutation during a view update (undefined behaviour). Only the posts around the one on screen keep a player; the rest are released.
@MainActor
final class FeedPlayerPool {
    private var players: [String: FeedVideoPlayer] = [:]

    var count: Int { players.count }

    /// The post's player, made on first ask by `make`.
    func player(for id: String, make: () -> FeedVideoPlayer) -> FeedVideoPlayer {
        if let existing = players[id] { return existing }
        let created = make()
        players[id] = created
        return created
    }

    /// Releases every player whose post is not in `keep` (stopped, item dropped, forgotten).
    func prune(keeping keep: Set<String>) {
        for (id, p) in players where !keep.contains(id) {
            p.release()
            players.removeValue(forKey: id)
        }
    }
}
