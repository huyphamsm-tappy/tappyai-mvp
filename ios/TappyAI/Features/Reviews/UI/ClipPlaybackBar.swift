import AVFoundation
import SwiftUI

/// The playback pill under a feed clip, like the web's `v3-xp-bar`: play / pause, scrubber, time, speaker + volume, full screen.
/// The page shows it for a few seconds after a tap (and while the clip is paused); every control is its own Button / Slider, so a touch on
/// the pill never reaches the clip's tap (pause) or double-tap (like) gestures.
struct ClipPlaybackBar: View {
    @ObservedObject var player: FeedVideoPlayer
    /// Called on every touch, so the page keeps the bar up.
    let onInteract: () -> Void
    let onFullScreen: () -> Void

    var body: some View {
        HStack(spacing: 6) {
            Button {
                onInteract()
                player.togglePlay()
            } label: {
                Image(systemName: player.userPaused ? "play.fill" : "pause.fill")
                    .font(.system(size: 14, weight: .semibold))
                    .foregroundStyle(.white)
                    .frame(width: 28, height: 28)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel(Text(player.userPaused ? "clip.bar.play" : "clip.bar.pause"))
            .accessibilityIdentifier("feed-clip-play")

            ClipScrubberBar(
                position: player.positionSeconds,
                duration: player.durationSeconds,
                onSeek: { player.seek(toSeconds: $0) },
                onInteract: onInteract
            )

            Button {
                onInteract()
                player.toggleClipMute()
            } label: {
                Image(systemName: player.isMuted ? "speaker.slash.fill" : "speaker.wave.2.fill")
                    .font(.system(size: 14, weight: .semibold))
                    .foregroundStyle(.white)
                    .frame(width: 28, height: 28)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel(Text(player.isMuted ? "clip.bar.unmute" : "clip.bar.mute"))
            .accessibilityIdentifier("feed-clip-mute")

            Slider(
                value: Binding(
                    get: { ClipVolume.shown(volume: player.volumeLevel, isMuted: player.isMuted) },
                    set: { onInteract(); player.setClipVolume($0) }
                ),
                in: 0...1
            )
            .tint(.white)
            .frame(width: 56)
            .accessibilityLabel(Text("clip.bar.volume"))
            .accessibilityIdentifier("feed-clip-volume")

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
