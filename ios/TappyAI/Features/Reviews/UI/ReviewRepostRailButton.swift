import SwiftUI

/// One-tap repost on a clip's action rail (web: the Repeat icon between share and save).
/// Tap reposts to the viewer's profile, a second tap removes it. The state starts "not reposted" for every clip.
struct ReviewRepostRailButton: View {
    let reviewId: String

    @EnvironmentObject private var deps: AppDependencies
    @State private var repost = RepostState()
    @State private var failure: String?
    @State private var showFailure = false

    var body: some View {
        Button { tap() } label: {
            Image(systemName: "arrow.2.squarepath")
                .font(.system(size: 26))
                .foregroundStyle(repost.isReposted ? TappyColor.success : TappyColor.feedTextPrimary)
        }
        .buttonStyle(.plain)
        .minimumTapTarget()
        .disabled(repost.isBusy)
        .opacity(repost.isBusy ? 0.5 : 1)
        .accessibilityLabel(Text(LocalizedStringKey(repost.isReposted ? "review.repost.done" : "review.repost.title")))
        .accessibilityIdentifier("review-rail-repost")
        .alert(failure ?? "", isPresented: $showFailure) {
            Button(NSLocalizedString("common.close", comment: ""), role: .cancel) {}
        }
    }

    private func tap() {
        guard let action = repost.tap() else { return }
        let service = ReviewsService(api: deps.api)
        let id = reviewId
        Task { @MainActor in
            do {
                if action == .add { try await service.repost(reviewId: id) } else { try await service.removeRepost(reviewId: id) }
                repost.finish(action, success: true)
                if action == .add { AppAnalytics.log(.repost()) }
            } catch {
                let message = RepostPolicy.failureMessage(error)
                repost.finish(action, success: false, message: message)
                failure = message
                showFailure = true
            }
        }
    }
}
