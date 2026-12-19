import CoreGraphics

/// Whether a clip is shown whole (fitted over a blurred copy of its cover) or fills the page (cropped).
/// A phone-shaped clip (about 9:16) keeps filling the page; a square or landscape clip, such as a TikTok or Facebook
/// re-upload, is fitted so no part of the picture is cut off. Same rule as the web (`src/lib/explore/clipFit.ts`).
enum ClipFit {
    /// 9:16 is 0.5625; anything wider than this (width / height) is fitted.
    static let aspectThreshold: CGFloat = 0.62

    /// A size that is not known yet (zero, not a number) keeps the old behaviour: fill.
    static func shouldFit(_ size: CGSize) -> Bool {
        guard size.width.isFinite, size.height.isFinite, size.width > 0, size.height > 0 else { return false }
        return size.width / size.height > aspectThreshold
    }
}
