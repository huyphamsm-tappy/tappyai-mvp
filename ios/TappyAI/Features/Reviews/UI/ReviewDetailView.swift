import SwiftUI

/// A single review, on its own screen — the native counterpart of the web's `/reviews/[id]`.
///
/// ============================================================================
/// ONE VIEWER: THIS IS THE EXPLORE POST, SHOWING ONE REVIEW
/// ============================================================================
/// The Web's `/reviews/[id]` mounts the app's ONE clip viewer (`ReviewClipView.tsx` → `ClipViewer`, the same
/// component Explore, the profile grid and the Inbox use) with exactly the one review the URL names: "no second viewer,
/// no copy of the rail, no visual change". This screen does the same: it draws `ReviewPostView` — the Explore page —
/// for that one review, so a clip opened from a profile or a shared link looks and acts like it does in Explore
/// (full-bleed media, creator row, place chip, caption, like / comment / save / share rail, follow, report).
/// There is deliberately no second layout here. What stays specific to this screen is the loading, "not available"
/// and error states, and fetching the review by id (a shared link opens cold: nothing has populated a cache).
struct ReviewDetailView: View {
    @AppStateObject private var vm: ReviewDetailViewModel
    @AppStateObject private var videoPlayer = FeedVideoPlayer()
    @AppEnvironmentState private var router: AppRouter
    @Environment(\.scenePhase) private var scenePhase

    private let baseURL: String
    @ObservedObject private var safety: SafetyStore
    @State private var safetyTarget: SafetyTarget?
    @State private var likersReviewId: StringIdentifiable?
    private let reviewsService: ReviewsService

    init(deps: AppDependencies, reviewId: String) {
        reviewsService = ReviewsService(api: deps.api)
        _safety = ObservedObject(wrappedValue: deps.safety)
        _vm = AppStateObject(wrappedValue: ReviewDetailViewModel(
            reviewId: reviewId,
            service: ReviewsService(api: deps.api),
            session: deps.session
        ))
        self.baseURL = deps.env.apiBaseURL.absoluteString
    }

    var body: some View {
        ZStack {
            // The Explore ground: the same background token as the feed.
            TappyColor.feedBackground.ignoresSafeArea()

            switch vm.state {
            case .loading:
                VStack(spacing: Spacing.md) {
                    TappySkeleton().frame(height: 240)
                    TappySkeleton().frame(height: 20)
                    TappySkeleton().frame(height: 80)
                }
                .padding(Spacing.md)

            case .notFound:
                // Deleted, hidden by its author, or held by the safety gate. All three are "this
                // is not available", and none of them is retriable — offering a Retry button here
                // would invite the user to press it forever.
                TappyEmptyState(
                    systemImage: "eye.slash",
                    title: "reviewDetail.unavailable.title",
                    message: "reviewDetail.unavailable.message"
                )

            case .failed(let error):
                TappyErrorState(presentation: ErrorPresenter.present(error)) {
                    Task { await vm.load() }
                }

            case .loaded:
                if let review = vm.review {
                    // App Review 1.2: a post by someone the person has blocked is hidden at once, not on the next fetch.
                    if safety.isBlocked(review.userId) {
                        TappyEmptyState(systemImage: "hand.raised.fill", title: "safety.blockedContent.title", message: "safety.blockedContent.message")
                    .accessibilityIdentifier("blocked-unavailable")
                    } else {
                        post(review)
                    }
                }
            }

            // Back, in the row Explore keeps its feed tabs and «+» in (top of the screen, same inset).
            VStack {
                HStack {
                    Button { router.pop() } label: {
                        Image(systemName: "chevron.left")
                            .font(.system(size: 17, weight: .semibold))
                            .foregroundStyle(.white)
                            .frame(width: 38, height: 38)
                            .background(Color.black.opacity(0.35))
                            .clipShape(Circle())
                    }
                    .buttonStyle(.plain)
                    .minimumTapTarget()
                    .contentShape(Rectangle())
                    .accessibilityLabel(Text("common.back"))
                    .accessibilityIdentifier("review-back")
                    Spacer()
                }
                .padding(.top, Spacing.xxl - 4)
                .padding(.leading, Spacing.md)
                Spacer()
            }
        }
        // Same chrome as Explore: no navigation bar and no status bar, so the picture runs to the very top
        // (a transparent bar still reserves its height — the black band seen in CI run 37123663536).
        .ignoresSafeArea(edges: .top)
        .toolbar(.hidden, for: .navigationBar)
        .statusBarHidden(true)
        // This screen owns a player of its own (a shared clip opens cold). Leaving it, or the app going to the background, stops every clip;
        // coming back, the page on screen re-activates itself (`ReviewPostView.onAppear` / scenePhase). Same rule as Explore (`ReviewsFeedView`).
        .onDisappear { FeedVideoPlayer.pauseAll() }
        .onChange(of: scenePhase) { if $0 != .active { FeedVideoPlayer.pauseAll() } }
        .sheet(item: $safetyTarget) { target in
            SafetySheet(target: target, safety: safety) { safetyTarget = nil }
                .presentationDetents([.large])
        }
        .task { await vm.load() }
        .sheet(item: $likersReviewId) { wrapper in
            ReviewLikersSheet(service: reviewsService, reviewId: wrapper.id) { uid in
                router.push(ReviewsDestination.userProfile(id: uid))
            }
            .presentationDetents([.medium, .large])
        }
        .sheet(isPresented: Binding(get: { vm.showComments }, set: { if !$0 { vm.closeComments() } })) {
            ReviewCommentSheet(
                comments: vm.comments,
                count: vm.commentCount,
                isLoading: vm.isLoadingComments,
                isPosting: vm.isPostingComment,
                isAuthenticated: vm.isAuthenticated,
                currentUserId: vm.currentUserId,
                errorMessage: vm.commentError,
                safety: safety,
                text: Binding(get: { vm.commentText }, set: { vm.commentText = $0 }),
                onPost: { vm.postComment() },
                onDelete: { vm.deleteComment(commentId: $0) },
                replyingTo: vm.replyingTo,
                onReply: { vm.replyingTo = $0 },
                onReact: { vm.react(to: $0, with: $1) },
                isPostOwner: vm.isPostOwner,
                onHide: { vm.setCommentHidden($0, hidden: $1) },
                onDismiss: { vm.closeComments() }
            )
        }
        .sheet(isPresented: Binding(get: { vm.showShare }, set: { vm.showShare = $0 })) {
            if let review = vm.review {
                ReviewShareSheet(
                    review: review,
                    baseURL: baseURL,
                    onDismiss: { vm.showShare = false }
                )
                .presentationDetents([.large])
            }
        }
    }

    /// The Explore page for this one review: the same view and the same actions the feed wires
    /// (`ReviewsFeedView`), against this screen's own state.
    ///
    /// It is hosted the way Explore hosts it — `VerticalPagingView` with ONE page, the Web's `ClipViewer posts={[review]}` —
    /// because that container is where the top safe-area inset is cancelled (`IndexedHostingController`, CI run
    /// 37000177700 / 37126636976): drawn directly in this screen the picture still started 62 pt down (run 37126636976,
    /// `60-review-detail`).
    private func post(_ review: Review) -> some View {
        VerticalPagingView(pageCount: 1, currentPage: .constant(0), onPageChange: { _ in }, onNearEnd: {}) { _ in
            ReviewPostView(
                review: review,
                isActive: true,
                isNeighbor: true,
                isAuthenticated: vm.isAuthenticated,
                isOwnPost: review.userId != nil && review.userId == vm.currentUserId,
                isFollowing: review.userId.map { vm.followedAuthors.contains($0) } ?? false,
                videoPlayer: videoPlayer,
                onLike: { vm.toggleLike() },
                onDoubleTapLike: { if !review.likedByMe { vm.toggleLike() } },
                onSave: { vm.toggleSave() },
                onComment: { vm.openComments() },
                onShare: { vm.showShare = true },
                onShowLikers: { likersReviewId = StringIdentifiable(id: review.id) },
                onFollow: { if let uid = review.userId { vm.toggleFollow(userId: uid) } },
                onDelete: { vm.deleteReview { router.pop() } },
                onHide: { vm.hideReview { router.pop() } },
                onCreatorTap: {
                    if let uid = review.userId { router.push(ReviewsDestination.userProfile(id: uid)) }
                },
                // Report / block (App Store 1.2): signed-in, not your own post, and only while a server safety flag is on.
                onSafety: safety.flags.anyEnabled ? {
                    safetyTarget = SafetyTarget(kind: .review, targetId: review.id, authorId: review.userId,
                                                authorName: review.profiles?.fullName, summary: review.placeName ?? review.body)
                } : nil
            )
        }
        .ignoresSafeArea()
    }
}
