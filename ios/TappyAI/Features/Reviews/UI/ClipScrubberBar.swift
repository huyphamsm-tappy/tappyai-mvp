import SwiftUI

/// The pill under a feed clip, like the iOS player: time, a draggable scrubber, length.
/// Presentation only. It is shown by the page for a few seconds (see `ReviewPostView`), never all the time.
struct ClipScrubberBar: View {
    let position: Double
    let duration: Double
    let onSeek: (Double) -> Void
    /// Called while the person drags, so the page keeps the bar up.
    let onInteract: () -> Void

    var body: some View {
        HStack(spacing: Spacing.xs) {
            Text(Self.clock(position))
                .font(.system(size: 12).monospacedDigit())
                .foregroundStyle(.white)
                .frame(width: 36, alignment: .leading)
            Slider(
                value: Binding(
                    get: { min(max(0, position), max(duration, 0.1)) },
                    set: { onInteract(); onSeek($0) }
                ),
                in: 0...max(duration, 0.1)
            )
            .tint(.white)
            .accessibilityIdentifier("feed-clip-scrubber")
            Text(Self.clock(duration))
                .font(.system(size: 12).monospacedDigit())
                .foregroundStyle(.white)
                .frame(width: 36, alignment: .trailing)
        }
        .padding(.horizontal, Spacing.sm)
        .frame(height: 28)
        .background(.black.opacity(0.45), in: Capsule())
    }

    /// `m:ss`.
    static func clock(_ seconds: Double) -> String {
        guard seconds.isFinite, seconds > 0 else { return "0:00" }
        let total = Int(seconds)
        return String(format: "%d:%02d", total / 60, total % 60)
    }
}
