import Foundation

/// The clip's volume slider. One value for the whole session (see `FeedVideoPlayer.sharedVolume`); a muted clip shows 0.
enum ClipVolume {
    static let `default`: Double = 1

    /// Always in 0...1; a value that is not a number falls back to full volume.
    static func clamp(_ value: Double) -> Double {
        guard value.isFinite else { return `default` }
        return min(max(0, value), 1)
    }

    /// What the slider shows: nothing while the clip is muted.
    static func shown(volume: Double, isMuted: Bool) -> Double {
        isMuted ? 0 : clamp(volume)
    }
}

/// The «m:ss / m:ss» text of the playback pill (web: `formatClock`).
enum ClipClock {
    /// `m:ss`; anything that is not a positive number is `0:00`.
    static func text(_ seconds: Double) -> String {
        guard seconds.isFinite, seconds > 0 else { return "0:00" }
        let total = Int(min(seconds, 359_999))
        return String(format: "%d:%02d", total / 60, total % 60)
    }

    static func pair(position: Double, duration: Double) -> String {
        "\(text(position)) / \(text(duration))"
    }
}
