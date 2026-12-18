import SwiftUI

struct ReviewPostView: View {
    let review: Review
    let isActive: Bool
    let isNeighbor: Bool
    let isAuthenticated: Bool
    let isOwnPost: Bool
    /// True once the viewer has followed this creator in this session (the server's answer to the follow tap): the «+» becomes a tick (Android parity).
    var isFollowing: Bool = false
    @ObservedObject var videoPlayer: FeedVideoPlayer
    let onLike: () -> Void
    let onDoubleTapLike: () -> Void
    let onSave: () -> Void
    let onComment: () -> Void
    let onShare: () -> Void
    /// Who likes this post (the like count's own tap target); nil = not offered.
    var onShowLikers: (() -> Void)?
    let onFollow: () -> Void
    let onDelete: () -> Void
    let onHide: () -> Void
    let onCreatorTap: () -> Void
    var onMusicTap: (() -> Void)?
    /// Report someone else's post (web: shown to a signed-in non-owner). Nil hides the menu.
    var onReport: ((ReviewReportReason) -> Void)?
    /// The Phase 8 safety sheet (report with the full reason list + block the author). When set it
    /// replaces the one-tap reason menu above; nil = the server has the safety flags off.
    var onSafety: (() -> Void)?

    @Environment(\.scenePhase) private var scenePhase
    @State private var showHeartBurst = false
    /// YouTube refused to play this video in an embed: the player is dropped and the cover + "watch on YouTube" link stay.
    @State private var youTubeCannotPlay = false
    /// Why the in-app player gave up (YouTube error code, or "timeout|<last event>"); shown next to the link so a screenshot says what failed.
    @State private var youTubeFailCode: String?
    /// Sound / pause of the in-app YouTube player.
    @StateObject private var youTubeController = YouTubePlayerController()
    /// True between onAppear and onDisappear. `isActive` alone goes stale for a page that left the screen (a page controller does not re-send it),
    /// which let an off-screen clip start again — with sound — when the app came back to the front.
    @State private var onScreen = false
    @State private var singleTapTask: Task<Void, Never>?
    /// When the last tap turned the sound on, so the deferred single-tap handler does not also treat that same tap as pause/resume.
    @State private var soundUnlockTapAt: Date?
    @State private var showOwnMenu = false
    @State private var showReportMenu = false
    @State private var showDownload = false
    /// The scrubber under the clip is not on screen all the time: it shows when the clip arrives and on any tap, and goes after 5 s (a paused clip keeps it).
    @State private var scrubberShown = false
    @State private var scrubberHideTask: Task<Void, Never>?
    /// The clip in full screen (from the pill's last button). While it is up the feed page is covered, which must not stop the clip.
    @State private var showClipFullScreen = false

    private func revealScrubber() {
        scrubberShown = true
        scrubberHideTask?.cancel()
        scrubberHideTask = Task { @MainActor in
            try? await Task.sleep(nanoseconds: 5_000_000_000)
            if !Task.isCancelled { scrubberShown = false }
        }
    }

    /// The asset id when this post is an Explore HLS clip, and only for its owner (downloads are owner-only).
    private var exploreAssetId: String? {
        guard isOwnPost, review.isVideo, !isExternalEmbed, let raw = review.mediaUrl, let url = URL(string: raw) else { return nil }
        return ExploreVideoPlayback.assetId(fromManifestURL: url)
    }

    private var canReport: Bool { !isOwnPost && isAuthenticated && (onReport != nil || onSafety != nil) }

    var body: some View {
        GeometryReader { geo in
            ZStack {
                TappyColor.feedBackground
                    .ignoresSafeArea()

                mediaLayer(size: geo.size)

                gradientOverlay

                contentOverlay(size: geo.size)

                if showHeartBurst {
                    heartBurstEffect
                }
            }
            .contentShape(Rectangle())
            .onTapGesture(count: 2) {
                handleDoubleTap()
            }
            .onTapGesture(count: 1) {
                handleSingleTap()
            }
            // 03/11: the tap that turns the sound ON does it at once. The single tap above waits out SwiftUI's double-tap window AND this view's own
            // 300 ms, so sound came ~0.6 s late and the person tapped again (a second tap = a pause or a like). This gesture runs beside it.
            .simultaneousGesture(TapGesture().onEnded { unlockSoundNow(); revealScrubber() })
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        // Inside the page controller the hosted view still gets the status bar's safe-area inset, so the GeometryReader
        // above was 59 pt short and the picture started below a black band. The status bar is hidden in the feed: let the
        // picture run to the very top. (The caption sits at the bottom and is not affected.)
        .ignoresSafeArea(edges: .top)
        .onChange(of: isActive) { newValue in
            if newValue, (review.isVideo && !isExternalEmbed) || playsInline { revealScrubber() }
            if review.isVideo, !isExternalEmbed, let url = review.mediaUrl, let videoURL = URL(string: url) {
                if isActive || isNeighbor {
                    videoPlayer.load(url: videoURL)
                }
                videoPlayer.setActive(newValue)
            }
        }
        .onAppear {
            onScreen = true
            if isActive, playsInline { revealScrubber() }
            if review.isVideo, !isExternalEmbed, let url = review.mediaUrl, let videoURL = URL(string: url) {
                if isActive || isNeighbor {
                    videoPlayer.load(url: videoURL)
                }
                if isActive {
                    videoPlayer.setActive(true)
                }
            }
        }
        // The page is leaving the screen (swipe, other tab, pushed screen, sheet that covers it): its clip stops. A page controller
        // never re-sends `isActive` to a page that is no longer visible, so this is the only signal that always arrives.
        .onDisappear {
            // a tap that is still waiting out its double-tap window must not start this clip after it left the screen
            singleTapTask?.cancel()
            singleTapTask = nil
            onScreen = false
            // The full-screen cover hides this page without leaving the clip: the same player keeps playing under it.
            if review.isVideo, !isExternalEmbed, !showClipFullScreen { videoPlayer.setActive(false) }
        }
        .fullScreenCover(isPresented: $showClipFullScreen, onDismiss: { revealScrubber() }) {
            ClipFullScreenView(player: videoPlayer.player) { showClipFullScreen = false }
        }
        // Leaving the app (Zalo's share target, the lock screen) stops sound; coming back resumes the clip that is on screen.
        .onChange(of: scenePhase) { phase in
            guard review.isVideo, !isExternalEmbed else { return }
            if phase == .active { if isActive, onScreen { videoPlayer.setActive(true) } } else { videoPlayer.setActive(false) }
        }
        .sheet(isPresented: $showDownload) {
            if let assetId = exploreAssetId, let service = ExploreVideoRuntime.service {
                ExploreVideoDownloadView(assetId: assetId, api: service)
            }
        }
        .confirmationDialog("", isPresented: $showOwnMenu, titleVisibility: .hidden) {
            // Explore clips only (a private HLS manifest): the owner's watermarked copy for the Photos library.
            if exploreAssetId != nil, ExploreVideoRuntime.service != nil {
                Button(NSLocalizedString("video.download.action", comment: "")) { showDownload = true }
            }
            Button(NSLocalizedString("review.action.hide", comment: "")) { onHide() }
            Button(NSLocalizedString("review.action.delete", comment: ""), role: .destructive) { onDelete() }
            Button(NSLocalizedString("common.cancel", comment: ""), role: .cancel) {}
        }
        .confirmationDialog(NSLocalizedString("review.report.title", comment: ""),
                            isPresented: $showReportMenu, titleVisibility: .visible) {
            // Tapping a reason sends it at once, as on web — no second confirmation.
            ForEach(ReviewReportReason.allCases) { reason in
                Button(NSLocalizedString(reason.labelKey, comment: "")) { onReport?(reason) }
            }
            Button(NSLocalizedString("common.cancel", comment: ""), role: .cancel) {}
        }
    }

    // MARK: - Media

    private var isExternalEmbed: Bool {
        guard let st = review.sourceType else { return false }
        return ["youtube", "tiktok", "facebook"].contains(st)
    }

    @ViewBuilder
    private func mediaLayer(size: CGSize) -> some View {
        if review.isVideo, !isExternalEmbed, let url = review.mediaUrl, URL(string: url) != nil {
            if isActive || isNeighbor {
                // The cover is ALWAYS underneath: the video draws over it only once it has a frame, so there is
                // never a black rectangle. Spinner while it loads; a plain message + «try again» if it cannot.
                ZStack {
                    thumbnailView(size: size)
                    if clipFits {
                        // Square / landscape clip: shown whole over a blurred, enlarged copy of its cover instead of being cropped.
                        thumbnailView(size: size)
                            .scaleEffect(1.25)
                            .blur(radius: 30)
                            .overlay(Color.black.opacity(0.35))
                            .frame(width: size.width, height: size.height)
                            .clipped()
                    }
                    FeedVideoView(player: videoPlayer.player, gravity: clipFits ? .resizeAspect : .resizeAspectFill)
                        .frame(width: size.width, height: size.height)
                        .clipped()
                    // Explore clip text (already validated by the player; nil for every other clip).
                    if let doc = videoPlayer.overlayDoc {
                        OverlayLayersView(doc: doc, timeMs: videoPlayer.playheadMs, container: size,
                                          videoSize: videoPlayer.videoSize, fill: true)
                    }
                    if isActive, videoPlayer.failed {
                        VStack(spacing: Spacing.sm) {
                            Text("feed.video.failed").font(TappyFont.callout).foregroundStyle(.white)
                            Button { videoPlayer.retry() } label: {
                                Text("common.retry.action")
                                    .font(TappyFont.bodyEmphasis).foregroundStyle(.white)
                                    .padding(.horizontal, Spacing.lg).padding(.vertical, Spacing.xs)
                                    .background(TappyColor.primary).clipShape(Capsule())
                            }
                            .buttonStyle(.plain)
                            .accessibilityIdentifier("feed-video-retry")
                        }
                        .padding(Spacing.md)
                        .background(.black.opacity(0.55))
                        .clipShape(RoundedRectangle(cornerRadius: Radius.lg, style: .continuous))
                    } else if isActive, videoPlayer.isBuffering {
                        ProgressView().tint(.white).scaleEffect(1.3)
                    }
                    // The playback pill (play / pause, scrubber + time, this clip's speaker + volume, full screen) in the 32 pt under the
                    // caption row; faded, never removed, so nothing shifts. The speaker lives here now (no separate button top right).
                    if isActive, review.isVideo, !isExternalEmbed, !videoPlayer.failed, videoPlayer.durationSeconds > 0 {
                        VStack {
                            Spacer()
                            ClipPlaybackBar(
                                player: videoPlayer,
                                onInteract: { revealScrubber() },
                                onFullScreen: { showClipFullScreen = true }
                            )
                            .padding(.horizontal, Spacing.md)
                            .padding(.bottom, 16)
                            .opacity(scrubberShown || videoPlayer.userPaused ? 1 : 0)
                            .allowsHitTesting(scrubberShown || videoPlayer.userPaused)
                            .animation(.easeInOut(duration: 0.25), value: scrubberShown || videoPlayer.userPaused)
                        }
                    }
                    // Autoplay starts muted (the Web's policy); say so, and one tap turns the sound on without pausing.
                    if isActive, videoPlayer.isMuted, !videoPlayer.userMuted, videoPlayer.isPlaying, !videoPlayer.failed {
                        VStack {
                            Spacer()
                            HStack(spacing: Spacing.xs) {
                                Image(systemName: "speaker.slash.fill")
                                Text("feed.sound.tapToUnmute")
                            }
                            .font(TappyFont.caption).foregroundStyle(.white)
                            .padding(.horizontal, Spacing.sm).padding(.vertical, Spacing.xs)
                            .background(.black.opacity(0.55)).clipShape(Capsule())
                            .padding(.bottom, 140)
                            .accessibilityIdentifier("feed-sound-off")
                        }
                        .allowsHitTesting(false)
                    }
                }
                .frame(width: size.width, height: size.height)
            } else {
                thumbnailView(size: size)
            }
        } else if isExternalEmbed {
            externalEmbedView(size: size)
        } else if review.isPhoto, let photos = review.photos, !photos.isEmpty {
            ReviewPhotoCarousel(photos: photos)
                .frame(width: size.width, height: size.height)
                .clipped()
        } else {
            thumbnailView(size: size)
        }
    }

    @ViewBuilder
    private func externalEmbedView(size: CGSize) -> some View {
        ZStack {
            thumbnailView(size: size)

            // YouTube plays right here (muted, looping), like the Web. Only the active slide loads the player;
            // taps pass through so the feed keeps paging. A video that forbids embedding just shows the cover
            // and the "watch on YouTube" link below, which is always there.
            if review.sourceType == "youtube",
               let sourceUrl = review.sourceUrl,
               let videoId = ExternalSource.extractYouTubeId(sourceUrl),
               !youTubeCannotPlay {
                YouTubeEmbedView(videoId: videoId, isActive: isActive && onScreen && scenePhase == .active, controller: youTubeController,
                                 onFailure: { code in youTubeFailCode = code; youTubeCannotPlay = true })
                    .frame(width: size.width, height: size.height)
                    .allowsHitTesting(false)

                if isActive, !youTubeCannotPlay {
                    // The same playback pill as an uploaded clip (play / pause, scrubber, speaker + volume), same place, same fade.
                    VStack {
                        Spacer()
                        ClipPlaybackBar(youTube: youTubeController, onInteract: { revealScrubber() })
                            .padding(.horizontal, Spacing.md)
                            .padding(.bottom, 16)
                            .opacity(scrubberShown || youTubeController.isPaused ? 1 : 0)
                            .allowsHitTesting(scrubberShown || youTubeController.isPaused)
                            .animation(.easeInOut(duration: 0.25), value: scrubberShown || youTubeController.isPaused)
                    }
                }
            }

            // The link is the fallback: shown when the clip cannot play here (or is not a YouTube clip), not on top of a working player.
            if let sourceUrl = review.sourceUrl, let url = safeWebURL(sourceUrl), !playsInline || youTubeCannotPlay {
                VStack {
                    Spacer()
                    Link(destination: url) {
                        HStack(spacing: Spacing.xs) {
                            Image(systemName: "play.fill")
                            Text(externalLabel)
                        }
                        .font(TappyFont.bodyEmphasis)
                        .foregroundStyle(.white)
                        .padding(.horizontal, Spacing.lg)
                        .padding(.vertical, Spacing.sm)
                        .background(.ultraThinMaterial)
                        .clipShape(RoundedRectangle(cornerRadius: Radius.pill))
                    }
                    if playsInline {
                        // The video is playing behind: the link moves down above the caption instead of covering it.
                        Color.clear.frame(height: 150)
                    } else {
                        Spacer()
                    }
                }
            }
        }
    }

    /// True when this clip is a YouTube link with a usable id, i.e. the in-app player is shown.
    private var playsInline: Bool {
        guard review.sourceType == "youtube", let s = review.sourceUrl else { return false }
        return ExternalSource.extractYouTubeId(s) != nil
    }

    private var externalLabel: String {
        switch review.sourceType {
        case "youtube": return NSLocalizedString("review.watchOn.youtube", comment: "")
        case "tiktok": return NSLocalizedString("review.watchOn.tiktok", comment: "")
        case "facebook": return NSLocalizedString("review.watchOn.facebook", comment: "")
        // 🚨 Was the Vietnamese literal "Xem video". It survived the Vietnamese-only guard for one
        // reason: the guard detects DIACRITICS, and that phrase happens to have none. Vietnamese
        // without diacritics is still Vietnamese, and an English user read it.
        default: return NSLocalizedString("review.watchOn.generic", comment: "")
        }
    }

    @ViewBuilder
    private func thumbnailView(size: CGSize) -> some View {
        if let thumb = review.thumbnail, let url = safeImageURL(thumb) {
            AsyncImage(url: url) { phase in
                switch phase {
                case .success(let image):
                    image.resizable().aspectRatio(contentMode: .fill)
                default:
                    TappyColor.feedBackground
                }
            }
            .frame(width: size.width, height: size.height)
            .clipped()
        } else {
            TappyColor.feedBackground
        }
    }

    // MARK: - Gradient

    private var gradientOverlay: some View {
        VStack {
            Spacer()
            LinearGradient(
                colors: [.clear, .black.opacity(0.7)],
                startPoint: .top,
                endPoint: .bottom
            )
            .frame(height: 300)
        }
        // a fitted clip already sits on a dark blurred cover, and a YouTube clip fills the page itself: no extra dark foot
        .opacity(clipFits || (playsInline && !youTubeCannotPlay) ? 0 : 1)
        .allowsHitTesting(false)
    }

    /// An uploaded clip that is square or landscape (a TikTok / Facebook re-upload) is fitted, not cropped. Needs the real size, so
    /// it fills until the first frame is known.
    private var clipFits: Bool {
        review.isVideo && !isExternalEmbed && ClipFit.shouldFit(videoPlayer.videoSize)
    }

    // MARK: - Content overlay

    @ViewBuilder
    private func contentOverlay(size: CGSize) -> some View {
        VStack {
            Spacer()

            HStack(alignment: .bottom, spacing: Spacing.sm) {
                VStack(alignment: .leading, spacing: Spacing.xs) {
                    // Creator info
                    HStack(spacing: Spacing.xs) {
                        // Follow is a small «+» on the avatar, not a word beside the name: the word hid the creator's name (owner UAT 02/12).
                        creatorAvatar
                            .onTapGesture { onCreatorTap() }
                            .overlay(alignment: .bottomTrailing) {
                                if !isOwnPost && isAuthenticated {
                                    Button {
                                        onFollow()
                                    } label: {
                                        Image(systemName: isFollowing ? "checkmark" : "plus")
                                            .font(.system(size: 9, weight: .bold))
                                            .foregroundStyle(.white)
                                            .frame(width: 18, height: 18)
                                            .background(isFollowing ? TappyColor.success : TappyColor.primary, in: Circle())
                                            .overlay(Circle().stroke(.white, lineWidth: 1.5))
                                            .frame(width: 32, height: 32)   // a finger-sized target around the small badge
                                            .contentShape(Rectangle())
                                    }
                                    .buttonStyle(.plain)
                                    .offset(x: 8, y: 8)
                                    .accessibilityLabel(NSLocalizedString("profile.follow", comment: ""))
                                    .accessibilityIdentifier("review-follow")
                                }
                            }

                        Text(review.displayName)
                            .font(TappyFont.bodyEmphasis)
                            .foregroundStyle(TappyColor.feedTextPrimary)
                            .lineLimit(1)
                            .onTapGesture { onCreatorTap() }

                        Text(ago(review.createdAt))
                            .font(TappyFont.caption)
                            .foregroundStyle(TappyColor.feedTextSecondary)
                    }

                    // Place chip
                    if let placeName = review.placeName, !review.isShareOnly {
                        HStack(spacing: Spacing.xxs) {
                            Image(systemName: "mappin.circle.fill")
                                .font(.system(size: 12))
                                .foregroundStyle(TappyColor.secondary)
                            Text(placeName)
                                .font(TappyFont.footnote)
                                .foregroundStyle(TappyColor.feedTextPrimary)
                                .lineLimit(1)
                        }
                        .padding(.horizontal, Spacing.sm)
                        .padding(.vertical, Spacing.xxs)
                        .background(.ultraThinMaterial.opacity(0.4))
                        .clipShape(RoundedRectangle(cornerRadius: Radius.sm))
                    }

                    // Rating
                    if let rating = review.rating, rating > 0 {
                        HStack(spacing: 2) {
                            ForEach(1...5, id: \.self) { i in
                                Image(systemName: Double(i) <= rating ? "star.fill" : "star")
                                    .font(.system(size: 11))
                                    .foregroundStyle(Double(i) <= rating ? TappyColor.secondary : TappyColor.feedTextSecondary)
                            }
                        }
                    }

                    // Body text
                    if let body = review.body, !body.isEmpty {
                        Text(body)
                            .font(TappyFont.callout)
                            .foregroundStyle(TappyColor.feedTextPrimary)
                            .lineLimit(3)
                    }

                    // Own-post menu
                    if isOwnPost {
                        Button {
                            showOwnMenu = true
                        } label: {
                            HStack(spacing: Spacing.xxs) {
                                Image(systemName: "ellipsis")
                                    .font(.system(size: 14))
                                    .foregroundStyle(TappyColor.feedTextSecondary)
                            }
                        }
                        .buttonStyle(.plain)
                        .minimumTapTarget()
                        .contentShape(Rectangle())
                    } else if canReport {
                        Button {
                            if let onSafety { onSafety() } else { showReportMenu = true }
                        } label: {
                            Image(systemName: "ellipsis")
                                .font(.system(size: 14))
                                .foregroundStyle(TappyColor.feedTextSecondary)
                        }
                        .buttonStyle(.plain)
                        // The ⋯ glyph alone is 13 x 3 pt: the report / block entry (App Store 1.2) gets a real tap target.
                        .minimumTapTarget()
                        .contentShape(Rectangle())
                        .accessibilityLabel(Text("review.report.title"))
                        .accessibilityIdentifier("review-safety")
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading)

                // Action rail
                ReviewActionRail(
                    review: review,
                    isAuthenticated: isAuthenticated,
                    isPlaying: videoPlayer.isPlaying,
                    isOwnPost: isOwnPost,
                    onLike: onLike,
                    onComment: onComment,
                    onSave: onSave,
                    onShare: onShare,
                    onMusicTap: onMusicTap,
                    onShowLikers: onShowLikers
                )
            }
            .padding(.horizontal, Spacing.md)
            // 32 pt for the playback pill + 14 pt of air under it: the pill floats above the tab bar like the web's strip instead of lying on it
            .padding(.bottom, Spacing.xl + 14)
        }
    }

    // MARK: - Creator avatar

    private var creatorAvatar: some View {
        Group {
            if let url = review.profiles?.avatarUrl, let imageURL = safeImageURL(url) {
                AsyncImage(url: imageURL) { phase in
                    switch phase {
                    case .success(let image):
                        image.resizable().aspectRatio(contentMode: .fill)
                    default:
                        defaultAvatar
                    }
                }
            } else {
                defaultAvatar
            }
        }
        .frame(width: 36, height: 36)
        .clipShape(Circle())
    }

    private var defaultAvatar: some View {
        Circle()
            .fill(TappyColor.feedTextSecondary.opacity(0.3))
            .overlay(
                Image(systemName: "person.fill")
                    .font(.system(size: 16))
                    .foregroundStyle(TappyColor.feedTextPrimary)
            )
    }

    // MARK: - Heart burst

    private var heartBurstEffect: some View {
        Image(systemName: "heart.fill")
            .font(.system(size: 80))
            .foregroundStyle(.red)
            .scaleEffect(showHeartBurst ? 1.0 : 0.3)
            .opacity(showHeartBurst ? 1 : 0)
            .animation(.spring(response: 0.3, dampingFraction: 0.5), value: showHeartBurst)
            .allowsHitTesting(false)
    }

    // MARK: - Gestures

    /// A tap on a clip whose sound is still off turns it on straight away and keeps the clip playing (it never pauses on this tap).
    private func unlockSoundNow() {
        guard review.isVideo, !isExternalEmbed, isActive, videoPlayer.isMuted, !videoPlayer.userMuted else { return }
        videoPlayer.handleTap()
        soundUnlockTapAt = Date()
    }

    private func handleDoubleTap() {
        singleTapTask?.cancel()
        singleTapTask = nil
        soundUnlockTapAt = nil

        onDoubleTapLike()
        // A double tap is a gesture too: it unlocks sound for THIS clip as well (before it only set the flag, and this clip stayed muted).
        if review.isVideo, !isExternalEmbed, videoPlayer.isMuted, !videoPlayer.userMuted { videoPlayer.unlockAudio() }

        showHeartBurst = true
        let generator = UIImpactFeedbackGenerator(style: .medium)
        generator.impactOccurred()
        Task { @MainActor in
            try? await Task.sleep(nanoseconds: 800_000_000)
            showHeartBurst = false
        }
    }

    private func handleSingleTap() {
        singleTapTask?.cancel()
        singleTapTask = Task { @MainActor in
            try? await Task.sleep(nanoseconds: 300_000_000)
            guard !Task.isCancelled else { return }
            // this same tap already turned the sound on (unlockSoundNow): it is not also a pause
            if let at = soundUnlockTapAt, Date().timeIntervalSince(at) < 1.5 { soundUnlockTapAt = nil; return }
            if review.isVideo, !isExternalEmbed {
                videoPlayer.handleTap()
            } else if playsInline, !youTubeCannotPlay, isActive {
                // First tap turns the sound on (autoplay is muted); after that a tap pauses / resumes, like an uploaded clip.
                if youTubeController.isMuted { youTubeController.setMuted(false) } else { youTubeController.togglePause() }
            }
        }
    }
}
