import Foundation

/// What the server accepts as the picture / video / link of a review post (web `src/lib/reviews/postMediaFields.ts`, 03/12): our own storage,
/// our video host, a YouTube poster or watch address, or one of our static placeholders. Anything else is refused with `review.invalidMedia`
/// (`POST /api/reviews`) or dropped without a word (`POST /api/explore/process`), so the app does not send it.
enum ReviewMediaPolicy {

    /// A pasted link as the server needs it: trimmed, with `https://` when the person left the scheme out («youtu.be/…»).
    static func withScheme(_ s: String) -> String {
        let t = s.trimmingCharacters(in: .whitespacesAndNewlines)
        return t.contains("://") ? t : "https://" + t
    }

    /// The host of a YouTube link: youtube.com, a subdomain of it, or youtu.be (never a look-alike path or query).
    static func isYouTubeURL(_ s: String) -> Bool {
        guard let host = URL(string: withScheme(s))?.host?.lowercased() else { return false }
        return host == "youtu.be" || host == "www.youtu.be" || host == "youtube.com" || host.hasSuffix(".youtube.com")
            || host == "youtube-nocookie.com" || host.hasSuffix(".youtube-nocookie.com")
    }

    /// Empty is fine (nothing sent). Otherwise an https address of a public host that is ours or a YouTube poster / watch page.
    static func isOwnedMediaURL(_ s: String) -> Bool {
        if s.isEmpty { return true }
        guard s == s.trimmingCharacters(in: .whitespacesAndNewlines) else { return false }
        if s.range(of: #"^/placeholders/[A-Za-z0-9._-]+$"#, options: .regularExpression) != nil { return true }
        guard let url = safeImageURL(s), let host = url.host?.lowercased() else { return false }
        if host == "storage.googleapis.com" { return url.path.hasPrefix("/tappyai-media-prod/") }
        // No Vercel Blob host: the Blob write path is deleted (web #56), so a mobile client must not know that vendor at all.
        if host == "media.tappyai.com" { return true }
        if host == "i.ytimg.com" || host == "img.youtube.com" { return true }
        return isYouTubeURL(s)
    }

    /// The thumbnail to send with a post or to the caption helper: the address when the server would accept it, else nothing.
    static func sendableThumbnail(_ s: String?) -> String? {
        guard let s, !s.isEmpty, isOwnedMediaURL(s) else { return nil }
        return s
    }
}
