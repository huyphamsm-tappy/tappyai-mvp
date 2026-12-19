import AVFoundation
import SwiftUI

/// The playback pill under a feed clip, like the web's `v3-xp-bar`: play / pause, scrubber, time, speaker + volume, full screen.
/// The page shows it for a few seconds after a tap (and while the clip is paused); every control is its own Button / Slider, so a touch on
/// the pill never reaches the clip's tap (pause) or double-tap (like) gestures.
struct ClipPlaybackBar: View {
    let isPaused: Bool
    let position: Double
    let duration: Double
    let isMuted: Bool
    let volume: Double
    let onTogglePlay: () -> Void
    let onSeek: (Double) -> Void
    let onToggleMute: () -> Void
    let onVolume: (Double) -> Void
    /// Called on every touch, so the page keeps the bar up.
    let onInteract: () -> Void
    /// nil = no full-screen button (the in-app YouTube player has none).
    let onFullScreen: (() -> Void)?

    /// The bar of an uploaded clip (an AVPlayer).
    init(player: FeedVideoPlayer, onInteract: @escaping () -> Void, onFullScreen: @escaping () -> Void) {
        isPaused = player.userPaused
        position = player.positionSeconds
        duration = player.durationSeconds
        isMuted = player.isMuted
        volume = player.volumeLevel
        onTogglePlay = { player.togglePlay() }
        onSeek = { player.seek(toSeconds: $0) }
        onToggleMute = { player.toggleClipMute() }
        onVolume = { player.setClipVolume($0) }
        self.onInteract = onInteract
        self.onFullScreen = onFullScreen
    }

    /// The same bar for a YouTube clip (the in-app web player).
    init(youTube controller: YouTubePlayerController, onInteract: @escaping () -> Void) {
        isPaused = controller.isPaused
        position = controller.positionSeconds
        duration = controller.durationSeconds
        isMuted = controller.isMuted
        volume = controller.volume
        onTogglePlay = { controller.togglePause() }
        onSeek = { controller.seek(toSeconds: $0) }
        onToggleMute = { controller.setMuted(!controller.isMuted) }
        onVolume = { controller.setVolume($0) }
        self.onInteract = onInteract
        onFullScreen = nil
    }

    var body: some View {
        HStack(spacing: 6) {
            Button {
                onInteract()
                onTogglePlay()
            } label: {
                Image(systemName: isPaused ? "play.fill" : "pause.fill")
                    .font(.system(size: 14, weight: .semibold))
                    .foregroundStyle(.white)
                    .frame(width: 28, height: 28)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel(Text(isPaused ? "clip.bar.play" : "clip.bar.pause"))
            .accessibilityIdentifier("feed-clip-play")

            ClipScrubberBar(
                position: position,
                duration: duration,
                onSeek: { onSeek($0) },
                onInteract: onInteract
            )

            Button {
                onInteract()
                onToggleMute()
            } label: {
                Image(systemName: isMuted ? "speaker.slash.fill" : "speaker.wave.2.fill")
                    .font(.system(size: 14, weight: .semibold))
                    .foregroundStyle(.white)
                    .frame(width: 28, height: 28)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel(Text(isMuted ? "clip.bar.unmute" : "clip.bar.mute"))
            .accessibilityIdentifier("feed-clip-mute")

            Slider(
                value: Binding(
                    get: { ClipVolume.shown(volume: volume, isMuted: isMuted) },
                    set: { onInteract(); onVolume($0) }
                ),
                in: 0...1
            )
            .tint(.white)
            .frame(width: 56)
            .accessibilityLabel(Text("clip.bar.volume"))
            .accessibilityIdentifier("feed-clip-volume")

            if let onFullScreen {
                Button {
                    onInteract()
                    onFullScreen()
                } label: {
                    Image(systemName: "arrow.up.left.and.arrow.down.right")
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(.white)
                        .frame(width: 28, height: 28)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel(Text("clip.bar.fullscreen"))
                .accessibilityIdentifier("feed-clip-fullscreen")
            }
        }
        .padding(.horizontal, 6)
        .frame(height: 32)
        .background(.black.opacity(0.45), in: Capsule())
        .contentShape(Capsule())
        // A touch on the pill's gaps is swallowed here: it must not pause the clip or like it.
        .onTapGesture(count: 2) {}
        .onTapGesture {}
    }
}

/// The clip in full screen: the same player, the whole picture fitted (`.resizeAspect`), a close button, a tap anywhere closes.
/// The app is portrait-only on iPhone (Info.plist), so the cover is portrait there; it follows the device on iPad.
struct ClipFullScreenView: View {
    let player: AVPlayer
    let onClose: () -> Void

    var body: some View {
        ZStack(alignment: .topLeading) {
            Color.black.ignoresSafeArea()
            FeedVideoView(player: player, gravity: .resizeAspect)
                .ignoresSafeArea()
                .contentShape(Rectangle())
                .onTapGesture { onClose() }
                .accessibilityIdentifier("feed-clip-fullscreen-video")
            Button { onClose() } label: {
                Image(systemName: "xmark")
                    .font(.system(size: 15, weight: .semibold))
                    .foregroundStyle(.white)
                    .frame(width: 40, height: 40)
                    .background(.black.opacity(0.45), in: Circle())
            }
            .buttonStyle(.plain)
            .padding(Spacing.md)
            .accessibilityLabel(Text("common.close"))
            .accessibilityIdentifier("feed-clip-fullscreen-close")
        }
    }
}
