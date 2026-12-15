import SwiftUI

/// The middle of the playback pill (see `ClipPlaybackBar`): the draggable scrubber and «m:ss / m:ss» (web: `v3-xp-bar`).
/// Presentation only; the pill around it decides when it shows.
struct ClipScrubberBar: View {
    let position: Double
    let duration: Double
    let onSeek: (Double) -> Void
    /// Called while the person drags, so the page keeps the bar up.
    let onInteract: () -> Void

    var body: some View {
        HStack(spacing: 6) {
            Slider(
                value: Binding(
                    get: { min(max(0, position), max(duration, 0.1)) },
                    set: { onInteract(); onSeek($0) }
                ),
                in: 0...max(duration, 0.1)
            )
            .tint(.white)
            .accessibilityIdentifier("feed-clip-scrubber")
            Text(ClipClock.pair(position: position, duration: duration))
                .font(.system(size: 11).monospacedDigit())
                .foregroundStyle(.white)
                .lineLimit(1)
                .minimumScaleFactor(0.8)
                .fixedSize(horizontal: true, vertical: false)
        }
    }

    /// `m:ss`.
    static func clock(_ seconds: Double) -> String { ClipClock.text(seconds) }
}
