import SwiftUI
import AVKit

struct FeedVideoView: UIViewRepresentable {
    let player: AVPlayer
    /// The feed fills its page (`.resizeAspectFill`); the full-screen view fits the whole picture (`.resizeAspect`).
    var gravity: AVLayerVideoGravity = .resizeAspectFill

    func makeUIView(context: Context) -> PlayerUIView {
        PlayerUIView(player: player, gravity: gravity)
    }

    func updateUIView(_ uiView: PlayerUIView, context: Context) {
        uiView.playerLayer.player = player
        uiView.playerLayer.videoGravity = gravity
    }

    class PlayerUIView: UIView {
        let playerLayer = AVPlayerLayer()

        init(player: AVPlayer, gravity: AVLayerVideoGravity) {
            super.init(frame: .zero)
            playerLayer.player = player
            playerLayer.videoGravity = gravity
            layer.addSublayer(playerLayer)
            backgroundColor = .clear   // the cover image shows through until the first video frame
        }

        required init?(coder: NSCoder) { fatalError() }

        override func layoutSubviews() {
            super.layoutSubviews()
            playerLayer.frame = bounds
        }
    }
}
