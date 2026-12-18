import SwiftUI
import WebKit

/// Drives the in-app YouTube player from native buttons (sound on/off, pause/play). The player lives in a web page, so
/// each command is posted to YouTube's IFrame API from inside that page (`cmd(...)`, defined in the embed HTML).
@MainActor
final class YouTubePlayerController: ObservableObject {
    /// Autoplay starts muted (the only way a browser lets a video start by itself); the person turns the sound on.
    @Published private(set) var isMuted = true
    @Published private(set) var isPaused = false
    fileprivate weak var webView: WKWebView?

    /// A fresh page was loaded: it starts muted and playing again.
    func reset() { isMuted = true; isPaused = false }

    func setMuted(_ muted: Bool) {
        isMuted = muted
        send(muted ? "mute" : "unMute")
        // iPhone volume is the side buttons' (a web page cannot set it): the player is only told "full".
        if !muted { send("setVolume", args: "100") }
    }

    func togglePause() {
        isPaused.toggle()
        send(isPaused ? "pauseVideo" : "playVideo")
    }

    private func send(_ function: String, args: String = "") {
        webView?.evaluateJavaScript("cmd('\(function)'\(args.isEmpty ? "" : ", [\(args)]"))", completionHandler: nil)
    }
}

/// In-app muted/looping YouTube embed for feed clips whose `sourceType == "youtube"`.
///
/// Matches Web's behavior (Production Knowledge Base §2/§11): YouTube-sourced reviews autoplay
/// in-app (muted, looping, no controls) while TikTok/Facebook — no longer even creatable, see
/// `ExternalSource` — stay external-link-only. `ReviewPostView` renders this only for `youtube`.
/// Sound and pause come from `YouTubePlayerController` (buttons and taps in `ReviewPostView`).
struct YouTubeEmbedView: UIViewRepresentable {
    let videoId: String
    /// True only while this slide is the one on screen AND the app is in front. Anything else tears the player down to a blank page,
    /// which is what stops its sound (a web page keeps playing when its slide is swiped away or the app goes to the background).
    let isActive: Bool
    let controller: YouTubePlayerController

    /// Security audit 04/11 (I-01): the page the player lives in may not navigate itself (or be navigated by the embed) anywhere but YouTube.
    /// Only the MAIN frame is held to it: the player is a sub-frame and loads whatever YouTube needs.
    static func allowsMainFrameNavigation(to url: URL?) -> Bool {
        guard let url else { return true }
        if url.scheme == "about" { return true }
        guard url.scheme == "https", let host = url.host?.lowercased() else { return false }
        // www.tappyai.com is the player page's own base address (loadHTMLString): without it the page's first navigation is
        // cancelled and the player never loads (1.1.8–1.1.10 showed a black clip for this reason).
        return host == "youtube.com" || host.hasSuffix(".youtube.com") || host == "www.tappyai.com"
    }

    /// Called once, on the main thread, when YouTube says the video cannot play in an embed (the owner switched
    /// embedding off, it is private/removed, or the player refused the page). The caller then drops the player and
    /// shows the cover with the "watch on YouTube" link, instead of YouTube's own grey error box.
    var onFailure: ((String) -> Void)?

    /// IFrame API error codes that mean "this video will not play here": 2 bad id, 5 HTML5 error, 100 removed/private,
    /// 101 / 150 embedding not allowed, 152 / 153 player configuration (missing referrer), and "timeout": the player never
    /// started in 12 s — YouTube's own «Mã lỗi: 152 - 4» box is drawn inside the frame and is NOT always reported as an error code.
    static func isPlaybackError(_ code: String) -> Bool {
        // A code may carry a diagnostic tail after "|" (e.g. "timeout|onReady"): only the head decides.
        let head = String(code.split(separator: "|", omittingEmptySubsequences: false).first ?? "")
        return ["2", "5", "100", "101", "150", "152", "153", "timeout"].contains(head)
    }

    final class Coordinator: NSObject, WKNavigationDelegate, WKScriptMessageHandler {
        var onFailure: ((String) -> Void)?
        private var reported = false
        /// Whether the player page is loaded (not blank). `webView.url` cannot tell: a blank page has a URL too.
        var loaded = false

        func userContentController(_ userContentController: WKUserContentController, didReceive message: WKScriptMessage) {
            guard message.name == "ytError", let code = message.body as? String,
                  YouTubeEmbedView.isPlaybackError(code), !reported else { return }
            reported = true
            DispatchQueue.main.async { [weak self] in self?.onFailure?(code) }
        }

        func webView(_ webView: WKWebView, decidePolicyFor navigationAction: WKNavigationAction,
                     decisionHandler: @escaping (WKNavigationActionPolicy) -> Void) {
            let isMainFrame = navigationAction.targetFrame?.isMainFrame ?? true
            decisionHandler(!isMainFrame || YouTubeEmbedView.allowsMainFrameNavigation(to: navigationAction.request.url) ? .allow : .cancel)
        }
    }

    func makeCoordinator() -> Coordinator { Coordinator() }

    func makeUIView(context: Context) -> WKWebView {
        let config = WKWebViewConfiguration()
        config.allowsInlineMediaPlayback = true
        config.mediaTypesRequiringUserActionForPlayback = []
        config.userContentController.add(context.coordinator, name: "ytError")
        context.coordinator.onFailure = onFailure
        let webView = WKWebView(frame: .zero, configuration: config)
        webView.navigationDelegate = context.coordinator
        webView.scrollView.isScrollEnabled = false
        webView.isOpaque = false
        webView.backgroundColor = .black
        webView.scrollView.backgroundColor = .black
        controller.webView = webView
        return webView
    }

    static func dismantleUIView(_ webView: WKWebView, coordinator: Coordinator) {
        // Leaving the screen for good: stop the page (and its sound) before the web view goes.
        webView.loadHTMLString("", baseURL: nil)
        webView.configuration.userContentController.removeScriptMessageHandler(forName: "ytError")
    }

    func updateUIView(_ webView: WKWebView, context: Context) {
        context.coordinator.onFailure = onFailure
        controller.webView = webView
        guard isActive else {
            if context.coordinator.loaded {
                context.coordinator.loaded = false
                webView.loadHTMLString("", baseURL: nil)
            }
            return
        }
        guard !context.coordinator.loaded else { return }
        // Only a plain id is ever written into the page (see ExternalSource.isValidYouTubeId).
        guard ExternalSource.isValidYouTubeId(videoId) else { return }
        context.coordinator.loaded = true
        // A new page starts muted and playing; the buttons must say so (not during this view update).
        DispatchQueue.main.async { [controller] in controller.reset() }
        webView.loadHTMLString(Self.embedHTML(videoId: videoId), baseURL: URL(string: "https://www.tappyai.com"))
    }

    private static func embedHTML(videoId: String) -> String {
        """
        <!doctype html><html><head>
        <meta name="viewport" content="width=device-width, initial-scale=1, user-scalable=no">
        <style>html,body{margin:0;padding:0;background:#000;height:100%;overflow:hidden}
        iframe{position:absolute;top:0;left:0;width:100%;height:100%;border:0}</style>
        </head><body>
        <iframe id="yt" src="https://www.youtube.com/embed/\(videoId)?enablejsapi=1&origin=https%3A%2F%2Fwww.tappyai.com&autoplay=1&mute=1&loop=1&playlist=\(videoId)&controls=0&playsinline=1&modestbranding=1&rel=0"
        allow="autoplay; encrypted-media" playsinline></iframe>
        <script>
        // The IFrame API reports "cannot play here" (embedding off, removed, private) as an onError message.
        var alive = false, last = 'none';
        window.addEventListener('message', function (e) {
          try {
            var d = typeof e.data === 'string' ? JSON.parse(e.data) : e.data;
            if (!d) return;
            if (d.event) last = String(d.event) + (d.info !== undefined && typeof d.info !== 'object' ? ':' + d.info : '');
            if (d.event === 'onError') { window.webkit.messageHandlers.ytError.postMessage(String(d.info)); }
            if (d.event === 'onStateChange' && d.info === 1) alive = true;
            if (d.event === 'infoDelivery' && d.info && d.info.playerState === 1) alive = true;
          } catch (_) {}
        });
        // A video that never starts (YouTube draws its own error box inside the frame) is treated as "cannot play here".
        setTimeout(function () { if (!alive) { window.webkit.messageHandlers.ytError.postMessage('timeout|' + last); } }, 12000);
        var f = document.getElementById('yt');
        function listen() { try { f.contentWindow.postMessage(JSON.stringify({ event: 'listening', id: 1, channel: 'widget' }), '*'); } catch (_) {} }
        f.addEventListener('load', function () { listen(); setTimeout(listen, 800); });
        // Native buttons (sound, pause) call this.
        function cmd(fn, args) { try { f.contentWindow.postMessage(JSON.stringify({ event: 'command', func: fn, args: args || [] }), '*'); } catch (_) {} }
        </script>
        </body></html>
        """
    }
}
