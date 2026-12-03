import Foundation

/// The one door for an address the SERVER (or the model) wrote and the app is about to open or load: http or https with a host, and
/// never a page of another AI product (`AiSourcePolicy`). Anything else — `tel:`, `sms:`, `itms-apps:`, `javascript:`, `file:`,
/// `intent:`, a bare path — is nil, so a stored or forged link cannot make a tap do more than open a web page. Port of Android
/// `isOpenableLink`. Review 02/11 (iOS): markdown links, place cards, the seller line, media blocks and plan links opened whatever
/// scheme they carried.
/// The door for a picture the app FETCHES by itself (nobody taps it): https only, a public host, no credentials — `safeWebURL`'s
/// host rules without cleartext http. Every `AsyncImage` and card/PDF picture loader goes through it. Security review 02/12: an `AsyncImage` of a forged address leaks the device IP to its owner.
func safeImageURL(_ s: String?) -> URL? {
    guard let s, s.lowercased().hasPrefix("https://"), let url = safeWebURL(s), let host = url.host?.lowercased() else { return nil }
    // Same as Android (03/12): a real DNS name — at least one dot, not a home-network suffix.
    guard host.contains("."), !host.hasSuffix(".lan"), !host.hasSuffix(".home"), !host.hasSuffix(".corp") else { return nil }
    return url
}

/// The picture hosts whose real server-written addresses carry a query (`encrypted-tbn0.gstatic.com/images?q=tbn:…`, `images.unsplash.com/…?w=600`);
/// a model-written picture may keep its query only there. Same list as Android.
private let modelImageQueryHosts = ["gstatic.com", "googleusercontent.com", "ggpht.com", "unsplash.com", "wikimedia.org"]

/// A picture written by the MODEL in the answer text (`![](…)`). Beyond `safeImageURL` it carries no fragment and is short, and no query
/// string except on the known picture CDNs, because a prompt-injected model can smuggle the conversation out in `?d=…` of a picture the
/// app loads without a tap.
func safeModelImageURL(_ s: String) -> URL? {
    guard s.count <= 400, !s.contains("#"), let url = safeImageURL(s), let host = url.host?.lowercased() else { return nil }
    if s.contains("?") {
        guard modelImageQueryHosts.contains(where: { host == $0 || host.hasSuffix("." + $0) }) else { return nil }
    }
    return url
}

func safeWebURL(_ s: String) -> URL? {
    let trimmed = s.trimmingCharacters(in: .whitespacesAndNewlines)
    let lower = trimmed.lowercased()
    let isHttps = lower.hasPrefix("https://")
    guard isHttps || lower.hasPrefix("http://"),
          !AiSourcePolicy.isAiProductSource(trimmed),
          // The host door of the web's `isSafeHttpsUrl`: no credentials (`apple.com@evil.com`), no private or internal address.
          OneBrainFrames.isSafeHttpsUrl("https://" + trimmed.dropFirst(isHttps ? 8 : 7))
    else { return nil }
    if let url = URL(string: trimmed), let host = url.host, !host.isEmpty { return url }
    // iOS 16's `URL(string:)` refuses accented letters (a Vietnamese Wikipedia title): percent-encode what is not allowed, keep what is.
    var allowed = CharacterSet.urlQueryAllowed
    allowed.insert(charactersIn: "#%[]")
    guard let encoded = trimmed.addingPercentEncoding(withAllowedCharacters: allowed),
          let url = URL(string: encoded), let host = url.host, !host.isEmpty
    else { return nil }
    return url
}
