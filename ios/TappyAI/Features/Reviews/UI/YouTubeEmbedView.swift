import SwiftUI
import WebKit

/// In-app muted/looping YouTube embed for feed clips whose `sourceType == "youtube"`.
///
/// Matches Web's behavior (Production Knowledge Base §2/§11): YouTube-sourced reviews autoplay
/// in-app (muted, looping, no controls) while TikTok/Facebook — no longer even creatable, see
/// `ExternalSource` — stay external-link-only. `ReviewPostView` renders this only for `youtube`.
///
/// UNVERIFIED — no Simulator/device available in this environment. `WKWebView` autoplay of muted
/// video requires exactly the configuration below (`mediaTypesRequiringUserActionForPlayback = []`,
/// `allowsInlineMediaPlayback = true`); this is Apple's documented mechanism but has not been
/// runtime-confirmed here. Verify on first real device/Simulator run.
struct YouTubeEmbedView: UIViewRepresentable {
    let videoId: String
    /// Reloads the player when it becomes the active slide; a background/inactive slide is torn
    /// down to a blank page rather than left playing off-screen (mirrors the existing
    /// `FeedVideoPlayer` "only the active/neighbor clip loads media" rule).
    let isActive: Bool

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
    /// DIAGNOSTIC BUILD ONLY (1.1.10, TestFlight): the player's live state, printed on screen so a screenshot shows what YouTube does on a real iPhone. Remove before release.
    var onDiag: ((String) -> Void)?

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
        var onDiag: ((String) -> Void)?
        private var reported = false
        /// DIAGNOSTIC: what the web view itself did (Swift side), shown above what the page reported.
        var nav = "web view: not loaded yet"
        var js = ""
        func push() { DispatchQueue.main.async { [weak self] in guard let self else { return }; self.onDiag?(self.nav + "\n" + self.js) } }

        func webView(_ webView: WKWebView, didCommit navigation: WKNavigation!) { nav = "web view: committed"; push() }
        func webView(_ webView: WKWebView, didFinish navigation: WKNavigation!) { nav = "web view: finished loading"; push() }
        func webView(_ webView: WKWebView, didFail navigation: WKNavigation!, withError error: Error) { nav = "web view: FAILED \(error.localizedDescription)"; push() }
        func webView(_ webView: WKWebView, didFailProvisionalNavigation navigation: WKNavigation!, withError error: Error) { nav = "web view: FAILED to start \(error.localizedDescription)"; push() }
        func webViewWebContentProcessDidTerminate(_ webView: WKWebView) { nav = "web view: content process KILLED"; push() }

        func userContentController(_ userContentController: WKUserContentController, didReceive message: WKScriptMessage) {
            if message.name == "ytDiag", let text = message.body as? String {
                js = text; push()
                return
            }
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
        config.userContentController.add(context.coordinator, name: "ytDiag")
        context.coordinator.onFailure = onFailure
        context.coordinator.onDiag = onDiag
        let webView = WKWebView(frame: .zero, configuration: config)
        webView.navigationDelegate = context.coordinator
        webView.scrollView.isScrollEnabled = false
        webView.isOpaque = false
        webView.backgroundColor = .black
        webView.scrollView.backgroundColor = .black
        return webView
    }

    static func dismantleUIView(_ webView: WKWebView, coordinator: Coordinator) {
        webView.configuration.userContentController.removeScriptMessageHandler(forName: "ytError")
        webView.configuration.userContentController.removeScriptMessageHandler(forName: "ytDiag")
    }

    func updateUIView(_ webView: WKWebView, context: Context) {
        context.coordinator.onFailure = onFailure
        context.coordinator.onDiag = onDiag
        guard isActive else {
            if webView.url != nil { webView.loadHTMLString("", baseURL: nil) }
            return
        }
        guard webView.url == nil else { return }
        // Only a plain id is ever written into the page (see ExternalSource.isValidYouTubeId).
        guard ExternalSource.isValidYouTubeId(videoId) else { return }
        context.coordinator.nav = "web view: loading html"; context.coordinator.push()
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
        // DIAGNOSTIC: last lines of what the player did, shown on screen (consecutive repeats are counted, not repeated).
        var lines = [], t0 = Date.now();
        function dg(s) {
          var sec = Math.round((Date.now() - t0) / 1000) + 's ';
          var n = lines.length;
          if (n && lines[n - 1].txt === s) { lines[n - 1].c++; lines[n - 1].sec = sec; } else { lines.push({ txt: s, c: 1, sec: sec }); if (lines.length > 7) lines.shift(); }
          window.webkit.messageHandlers.ytDiag.postMessage(lines.map(function (l) { return l.sec + l.txt + (l.c > 1 ? ' x' + l.c : ''); }).join('\\n'));
        }
        dg('MSE=' + typeof MediaSource + ' MMS=' + typeof ManagedMediaSource + ' HLS=' + document.createElement('video').canPlayType('application/vnd.apple.mpegurl'));
        window.addEventListener('message', function (e) {
          try {
            var d = typeof e.data === 'string' ? JSON.parse(e.data) : e.data;
            if (!d) return;
            if (d.event) last = String(d.event) + (d.info !== undefined && typeof d.info !== 'object' ? ':' + d.info : '');
            if (d.event === 'infoDelivery' && d.info && d.info.playerState !== undefined) dg('state ' + d.info.playerState + ' t=' + d.info.currentTime);
            else if (d.event !== 'infoDelivery') dg(last);
            if (d.event === 'onError') { window.webkit.messageHandlers.ytError.postMessage(String(d.info)); }
            if (d.event === 'onStateChange' && d.info === 1) alive = true;
            if (d.event === 'infoDelivery' && d.info && d.info.playerState === 1) alive = true;
          } catch (_) {}
        });
        // A video that never starts (YouTube draws its own error box inside the frame) is treated as "cannot play here".
        setTimeout(function () { if (!alive) { dg('GAVE UP: never playing'); window.webkit.messageHandlers.ytError.postMessage('timeout|' + last); } }, 12000);
        var f = document.getElementById('yt');
        function listen() { try { f.contentWindow.postMessage(JSON.stringify({ event: 'listening', id: 1, channel: 'widget' }), '*'); } catch (_) {} }
        f.addEventListener('load', function () { listen(); setTimeout(listen, 800); });
        </script>
        </body></html>
        """
    }
}
