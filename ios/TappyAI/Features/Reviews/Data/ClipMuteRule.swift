import Foundation

/// What the clip's own speaker button does, as one pure rule (so it can be tested without a player).
///
/// The button flips the sound the clip REALLY has now: sound on -> muted by the person (`userMuted`), muted -> sound on. It never reads
/// the «the person muted this clip» flag to decide, because a clip that starts muted for autoplay has that flag off.
enum ClipMuteRule {
    static func toggled(isMuted: Bool) -> (userMuted: Bool, muted: Bool) {
        isMuted ? (userMuted: false, muted: false) : (userMuted: true, muted: true)
    }
}
