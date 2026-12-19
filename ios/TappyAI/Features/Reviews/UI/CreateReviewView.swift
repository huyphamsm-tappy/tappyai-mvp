import SwiftUI
import PhotosUI

struct CreateReviewView: View {
    @AppStateObject private var vm: CreateReviewViewModel
    @Environment(\.dismiss) private var dismiss
    @State private var photoSelection: [PhotosPickerItem] = []
    @State private var videoSelection: PhotosPickerItem?
    /// First post asks for the Terms (App Store 1.2).
    @State private var askTerms = false
    private let consent = TermsConsent()

    private let preselectedSoundId: String?
    private let prefilledPlaceId: String?
    private let prefilledPlaceName: String?

    init(deps: AppDependencies, preselectedSoundId: String? = nil, prefilledPlaceId: String? = nil, prefilledPlaceName: String? = nil) {
        self.preselectedSoundId = preselectedSoundId
        self.prefilledPlaceId = prefilledPlaceId
        self.prefilledPlaceName = prefilledPlaceName
        let service = CreateReviewService(api: deps.api, consent: deps.aiConsent)
        _vm = AppStateObject(wrappedValue: CreateReviewViewModel(
            service: service, session: deps.session, config: deps.configService,
            prefilledPlaceId: prefilledPlaceId, prefilledPlaceName: prefilledPlaceName,
            explore: ExploreVideoUploader.make(api: deps.api)
        ))
    }

    var body: some View {
        if let notice = vm.moderationNotice {
            // 🚨 CHECKED BEFORE `success`, and the two can never both be shown. The post was
            // stored but the safety gate did not publish it, and the success screen would tell
            // the author the opposite — a confirmation they only discover to be false when the
            // video never appears on Explore.
            moderationScreen(notice)
        } else if vm.success {
            successScreen
        } else {
            composerScreen
        }
    }

    // MARK: - Held by the safety gate

    /// What the author is told when their post was stored but not published.
    ///
    /// 🚨 The title and body are the SERVER's words, already in the request language, and are
    /// rendered verbatim. Nothing here re-words them and nothing here decides what they mean —
    /// the notice has to describe the row that was actually stored, and a client-side
    /// code-to-string map is a second opinion that will eventually disagree with it. The web and
    /// Android composers make the same choice for the same reason.
    ///
    /// No auto-dismiss, unlike the success screen: this needs to be read, and it is the one
    /// moment the author is told at upload time. It stays until they acknowledge it.
    private func moderationScreen(_ notice: ReviewModeration) -> some View {
        VStack(spacing: Spacing.md) {
            Spacer()
            Image(systemName: "exclamationmark.triangle.fill")
                .font(.system(size: 56))
                .foregroundStyle(TappyColor.warning)
            Text(notice.title)
                .font(TappyFont.title)
                .foregroundStyle(TappyColor.textPrimary)
                .multilineTextAlignment(.center)
            Text(notice.detail)
                .font(TappyFont.callout)
                .foregroundStyle(TappyColor.textSecondary)
                .multilineTextAlignment(.center)
                .padding(.horizontal, Spacing.lg)
            Spacer()
            Button {
                vm.moderationNotice = nil
                dismiss()
            } label: {
                Text("review.moderation.acknowledge")
                    .font(TappyFont.body)
                    .frame(maxWidth: .infinity)
            }
            .buttonStyle(.borderedProminent)
            .padding(.horizontal, Spacing.lg)
            .padding(.bottom, Spacing.lg)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background(TappyColor.background.ignoresSafeArea())
    }

    // MARK: - Success screen

    private var successScreen: some View {
        VStack(spacing: Spacing.md) {
            Spacer()
            Image(systemName: "checkmark.circle.fill")
                .font(.system(size: 64))
                .foregroundStyle(TappyColor.success)
            Text("review.posted.title")
                .font(TappyFont.title)
                .foregroundStyle(TappyColor.textPrimary)
            Text("review.posted.subtitle")
                .font(TappyFont.callout)
                .foregroundStyle(TappyColor.textSecondary)
            Spacer()
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background(TappyColor.background.ignoresSafeArea())
        .task {
            try? await Task.sleep(nanoseconds: 1_500_000_000)
            dismiss()
        }
    }

    // MARK: - Composer

    private var composerScreen: some View {
        NavigationStack {
            ScrollView {
                VStack(spacing: Spacing.md) {
                    mediaModeTabs
                    mediaSection
                    hashtagChips
                    bodyInput
                    Divider().foregroundStyle(TappyColor.border)
                    placeSection
                    ratingSection
                    // Music hidden by default — `musicSection` self-gates on `ProductFlags.showMusic`
                    // (owner decision 2026-09-24). One flag, wired to native via /api/config.
                    musicSection
                    errorBanner
                    Spacer().frame(height: Spacing.xxl)
                }
                .padding(.horizontal, Spacing.md)
                .padding(.top, Spacing.sm)
            }
            .background(TappyColor.background.ignoresSafeArea())
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .navigationBarLeading) {
                    Button { dismiss() } label: {
                        Image(systemName: "xmark")
                            .foregroundStyle(TappyColor.textSecondary)
                    }
                }
                ToolbarItem(placement: .principal) {
                    Text("review.new.title")
                        .font(TappyFont.bodyEmphasis)
                        .foregroundStyle(TappyColor.textPrimary)
                }
                ToolbarItem(placement: .navigationBarTrailing) {
                    Button { consent.postOrAsk(ask: { askTerms = true }, post: { vm.submit() }) } label: {
                        if vm.submitting {
                            ProgressView()
                                .tint(.white)
                                .frame(width: 50, height: 32)
                                .background(TappyColor.primary.opacity(0.6))
                                .clipShape(Capsule())
                        } else {
                            Text("review.post")
                                .font(.system(size: 14, weight: .semibold))
                                .foregroundStyle(.white)
                                .padding(.horizontal, Spacing.lg)
                                .padding(.vertical, Spacing.xs)
                                .background(vm.canPost && !vm.isUploading ? TappyColor.primary : TappyColor.textSecondary.opacity(0.3))
                                .clipShape(Capsule())
                        }
                    }
                    .disabled(!vm.canPost || vm.submitting || vm.isUploading)
                }
            }
            // Nothing can set `musicPickerOpen` while Music is hidden — the button is gone — and
            // the binding is refused here as well so a deep link or a restored state cannot open it.
            .sheet(isPresented: Binding(
                get: { ProductFlags.showMusic && vm.musicPickerOpen },
                set: { vm.musicPickerOpen = $0 }
            )) {
                MusicPickerView(vm: vm)
            }
            .sheet(isPresented: $askTerms) {
                TermsConsentSheet(
                    onAccept: {
                        consent.accept()
                        askTerms = false
                        vm.submit()
                    },
                    onCancel: { askTerms = false }
                )
            }
            // Clip conditions (Explore video, contract §6). A swipe-away counts as «Để sau».
            .sheet(isPresented: Binding(
                get: { vm.showVideoConsent },
                set: { if !$0 && vm.showVideoConsent { vm.answerVideoConsent(false) } }
            )) {
                VideoConsentSheet(
                    onAccept: { vm.answerVideoConsent(true) },
                    onLater: { vm.answerVideoConsent(false) }
                )
            }
            .sheet(isPresented: $vm.overlayEditorOpen) {
                if let api = vm.exploreAPI, let assetId = vm.videoAssetId {
                    OverlayEditorView(
                        model: OverlayEditorViewModel(api: api, assetId: assetId,
                                                      durationMs: Int(vm.videoDuration * 1000), thumbnail: vm.thumbPreview,
                                                      onUnsavedChange: { vm.overlayUnsaved = $0 })
                    )
                }
            }
            .onDisappear { vm.viewDisappeared() }
            .onAppear {
                // The Explore feed stays alive under this full-screen cover (it never "disappears"), so its clip kept playing while the person
                // wrote a post. Owner UAT 26/11: «lúc đăng clip vẫn có âm thanh của clip khác trong mục khám phá».
                FeedVideoPlayer.pauseAll()
                if let soundId = preselectedSoundId {
                    vm.selectMusic(MusicSelection(trackId: soundId, startSec: 0, volume: 1.0))
                }
            }
            .task { await vm.loadSupportedProviders() }
            .onChange(of: photoSelection) { newValue in
                guard !newValue.isEmpty else { return }
                vm.handlePhotoItems(newValue)
                photoSelection = []
            }
            .onChange(of: videoSelection) { newValue in
                guard let item = newValue else { return }
                vm.handleVideoItem(item)
                videoSelection = nil
            }
        }
    }

    // MARK: - Media mode tabs

    private var mediaModeTabs: some View {
        HStack(spacing: Spacing.xxs) {
            mediaTab(NSLocalizedString("review.tab.photo", comment: ""), icon: "camera", mode: .photo)
            mediaTab("Video", icon: "video", mode: .video)
            mediaTab("Link", icon: "link", mode: .url)
        }
        .padding(Spacing.xxs)
        .background(TappyColor.surface)
        .clipShape(RoundedRectangle(cornerRadius: Radius.lg))
    }

    private func mediaTab(_ title: String, icon: String, mode: MediaMode) -> some View {
        Button {
            vm.switchMediaMode(mode)
        } label: {
            HStack(spacing: Spacing.xxs) {
                Image(systemName: icon)
                    .font(.system(size: 13))
                Text(title)
                    .font(.system(size: 13, weight: .semibold))
            }
            .frame(maxWidth: .infinity)
            .padding(.vertical, Spacing.sm)
            .background(vm.mediaMode == mode ? TappyColor.background : Color.clear)
            .foregroundStyle(vm.mediaMode == mode ? TappyColor.textPrimary : TappyColor.textSecondary)
            .clipShape(RoundedRectangle(cornerRadius: Radius.md))
            .shadow(color: vm.mediaMode == mode ? .black.opacity(0.05) : .clear, radius: 2, y: 1)
        }
        .buttonStyle(.plain)
        .disabled(vm.isUploading)
    }

    // MARK: - Media sections

    @ViewBuilder
    private var mediaSection: some View {
        switch vm.mediaMode {
        case .photo: photoSection
        case .video: videoSection
        case .url: urlSection
        }
    }

    // MARK: - Photo section

    private var photoSection: some View {
        VStack(spacing: Spacing.sm) {
            if vm.photoURLs.isEmpty {
                PhotosPicker(
                    selection: $photoSelection,
                    maxSelectionCount: UploadLimits.maxPhotosPerReview,
                    matching: .images
                ) {
                    VStack(spacing: Spacing.sm) {
                        if vm.photoUploading {
                            ProgressView()
                                .tint(TappyColor.primary)
                        } else {
                            Image(systemName: "camera")
                                .font(.system(size: 36))
                                .foregroundStyle(TappyColor.textSecondary)
                            Text("review.addPhoto")
                                .font(TappyFont.callout)
                                .foregroundStyle(TappyColor.textSecondary)
                            Text("Tối đa \(UploadLimits.maxPhotosPerReview) ảnh")
                                .font(TappyFont.caption)
                                .foregroundStyle(TappyColor.textSecondary.opacity(0.6))
                        }
                    }
                    .frame(maxWidth: .infinity)
                    .frame(height: 200)
                    .background(
                        RoundedRectangle(cornerRadius: Radius.xl)
                            .strokeBorder(style: StrokeStyle(lineWidth: 2, dash: [8]))
                            .foregroundStyle(TappyColor.border)
                    )
                }
                .disabled(vm.photoUploading)
            } else {
                photoGrid
            }
        }
    }

    private var photoGrid: some View {
        let columns = vm.photoURLs.count == 1
            ? [GridItem(.flexible())]
            : vm.photoURLs.count == 2
                ? [GridItem(.flexible()), GridItem(.flexible())]
                : [GridItem(.flexible()), GridItem(.flexible()), GridItem(.flexible())]

        return VStack(spacing: Spacing.xs) {
            LazyVGrid(columns: columns, spacing: Spacing.xs) {
                ForEach(Array(vm.photoURLs.enumerated()), id: \.offset) { index, url in
                    ZStack(alignment: .topTrailing) {
                        AsyncImage(url: safeImageURL(url)) { phase in
                            switch phase {
                            case .success(let image):
                                image.resizable().aspectRatio(contentMode: .fill)
                            default:
                                TappyColor.surface
                            }
                        }
                        .frame(minHeight: 100)
                        .aspectRatio(1, contentMode: .fill)
                        .clipShape(RoundedRectangle(cornerRadius: Radius.md))

                        Button { vm.removePhoto(at: index) } label: {
                            Image(systemName: "xmark")
                                .font(.system(size: 10, weight: .bold))
                                .foregroundStyle(.white)
                                .frame(width: 22, height: 22)
                                .background(.black.opacity(0.6))
                                .clipShape(Circle())
                        }
                        .padding(Spacing.xxs)
                    }
                }

                if vm.photoURLs.count < UploadLimits.maxPhotosPerReview {
                    PhotosPicker(
                        selection: $photoSelection,
                        maxSelectionCount: UploadLimits.maxPhotosPerReview - vm.photoURLs.count,
                        matching: .images
                    ) {
                        VStack {
                            if vm.photoUploading {
                                ProgressView().tint(TappyColor.primary)
                            } else {
                                Image(systemName: "plus")
                                    .font(.system(size: 22))
                                    .foregroundStyle(TappyColor.textSecondary)
                            }
                        }
                        .frame(maxWidth: .infinity)
                        .aspectRatio(1, contentMode: .fill)
                        .background(
                            RoundedRectangle(cornerRadius: Radius.md)
                                .strokeBorder(style: StrokeStyle(lineWidth: 2, dash: [6]))
                                .foregroundStyle(TappyColor.border)
                        )
                    }
                    .disabled(vm.photoUploading)
                }
            }
        }
    }

    // MARK: - Video section

    private var videoSection: some View {
        VStack(spacing: Spacing.sm) {
            switch vm.uploadStep {
            case .idle:
                PhotosPicker(selection: $videoSelection, matching: .videos) {
                    VStack(spacing: Spacing.sm) {
                        Image(systemName: "video")
                            .font(.system(size: 36))
                            .foregroundStyle(TappyColor.textSecondary)
                        Text("review.pickVideo")
                            .font(TappyFont.callout)
                            .foregroundStyle(TappyColor.textSecondary)
                        Text("review.video.limitHint")
                            .font(TappyFont.caption)
                            .foregroundStyle(TappyColor.textSecondary.opacity(0.6))
                        Text("review.video.formatHint")
                            .font(TappyFont.caption)
                            .foregroundStyle(TappyColor.textSecondary.opacity(0.6))
                    }
                    .frame(maxWidth: .infinity)
                    .frame(height: 200)
                    .background(
                        RoundedRectangle(cornerRadius: Radius.xl)
                            .strokeBorder(style: StrokeStyle(lineWidth: 2, dash: [8]))
                            .foregroundStyle(TappyColor.border)
                    )
                }

            case .thumbnail, .uploading, .processing:
                uploadingView

            case .done:
                doneView

            case .failed(let message):
                VStack(spacing: Spacing.sm) {
                    Image(systemName: "exclamationmark.triangle")
                        .font(.system(size: 36))
                        .foregroundStyle(TappyColor.danger)
                    Text(message)
                        .font(TappyFont.callout)
                        .foregroundStyle(TappyColor.danger)
                }
                .frame(maxWidth: .infinity)
                .frame(height: 200)
                .background(TappyColor.surface)
                .clipShape(RoundedRectangle(cornerRadius: Radius.xl))
            }
        }
    }

    private var uploadingView: some View {
        VStack(spacing: 0) {
            if let thumb = vm.thumbPreview {
                ZStack {
                    Image(uiImage: thumb)
                        .resizable()
                        .aspectRatio(contentMode: .fill)
                        .frame(height: 200)
                        .clipped()
                        .opacity(0.5)
                    ProgressView()
                        .tint(.white)
                        .scaleEffect(1.5)
                }
                .frame(maxWidth: .infinity)
                .frame(height: 200)
                .clipShape(RoundedRectangle(cornerRadius: Radius.xl, style: .continuous))
            }

            VStack(spacing: Spacing.sm) {
                HStack {
                    Text(uploadStepLabel)
                        .font(TappyFont.callout)
                        .foregroundStyle(TappyColor.textSecondary)
                    Spacer()
                    if case .uploading(let progress) = vm.uploadStep {
                        Text("\(Int(progress * 100))%")
                            .font(.system(size: 14, weight: .bold))
                            .foregroundStyle(TappyColor.primary)
                    }
                }

                if case .uploading(let progress) = vm.uploadStep {
                    ProgressView(value: progress)
                        .tint(TappyColor.primary)
                }

                if case .thumbnail = vm.uploadStep {
                    Button { vm.cancelUpload() } label: {
                        HStack(spacing: Spacing.xxs) {
                            Image(systemName: "xmark.circle")
                                .font(.system(size: 14))
                            Text("common.cancel")
                                .font(TappyFont.caption)
                        }
                        .foregroundStyle(TappyColor.textSecondary)
                    }
                    .buttonStyle(.plain)
                } else if case .uploading = vm.uploadStep {
                    Button { vm.cancelUpload() } label: {
                        HStack(spacing: Spacing.xxs) {
                            Image(systemName: "xmark.circle")
                                .font(.system(size: 14))
                            Text("common.cancel")
                                .font(TappyFont.caption)
                        }
                        .foregroundStyle(TappyColor.textSecondary)
                    }
                    .buttonStyle(.plain)
                }
            }
            .padding(Spacing.md)
        }
        .background(TappyColor.surface)
        .clipShape(RoundedRectangle(cornerRadius: Radius.xl))
    }

    private var uploadStepLabel: String {
        switch vm.uploadStep {
        case .thumbnail: return NSLocalizedString("review.progress.thumbnail", comment: "")
        case .uploading: return NSLocalizedString("review.progress.uploading", comment: "")
        case .processing:
            // Explore pipeline: «Đang xử lý» / «Đang chờ duyệt» from the server's state; the legacy path keeps its own label.
            if let phase = vm.videoPhase { return NSLocalizedString(phase.labelKey, comment: "") }
            return NSLocalizedString("review.progress.analyzing", comment: "")
        default: return ""
        }
    }

    private var doneView: some View {
        VStack(spacing: 0) {
            if let thumb = vm.thumbPreview {
                ZStack {
                    Image(uiImage: thumb)
                        .resizable()
                        .aspectRatio(contentMode: .fill)
                        .frame(height: 200)
                        .clipped()
                    Color.black.opacity(0.3)
                    Image(systemName: "video.fill")
                        .font(.system(size: 28))
                        .foregroundStyle(.white)
                        .padding(Spacing.md)
                        .background(.white.opacity(0.2))
                        .clipShape(Circle())
                }
                .frame(maxWidth: .infinity)
                .frame(height: 200)
                .clipShape(RoundedRectangle(cornerRadius: Radius.xl, style: .continuous))
            }
            HStack {
                Text("review.video.uploaded")
                    .font(TappyFont.caption)
                    .foregroundStyle(TappyColor.textSecondary)
                Spacer()
                if vm.videoAssetId != nil, vm.exploreAPI != nil {
                    Button("video.overlay.open") { vm.overlayEditorOpen = true }
                        .font(TappyFont.caption)
                        .foregroundStyle(TappyColor.primary)
                        .padding(.trailing, Spacing.sm)
                }
                Button("common.delete") { vm.removeVideo() }
                    .font(TappyFont.caption)
                    .foregroundStyle(TappyColor.danger)
            }
            .padding(.horizontal, Spacing.md)
            .padding(.vertical, Spacing.sm)
        }
        .background(TappyColor.surface)
        .clipShape(RoundedRectangle(cornerRadius: Radius.xl))
    }

    // MARK: - URL section

    private var urlSection: some View {
        VStack(spacing: Spacing.sm) {
            HStack(spacing: Spacing.xs) {
                ForEach(vm.supportedSources, id: \.self) { source in
                    Button {
                        vm.sourceType = source
                        vm.sourceURL = ""
                        vm.urlMeta = nil
                    } label: {
                        Label(source.displayLabel, systemImage: source.icon)
                            .font(.system(size: 12, weight: .semibold))
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, Spacing.sm)
                            .background(vm.sourceType == source ? TappyColor.textPrimary : TappyColor.surface)
                            .foregroundStyle(vm.sourceType == source ? TappyColor.background : TappyColor.textSecondary)
                            .clipShape(RoundedRectangle(cornerRadius: Radius.md))
                            .overlay(
                                RoundedRectangle(cornerRadius: Radius.md)
                                    .stroke(TappyColor.border, lineWidth: vm.sourceType == source ? 0 : 1)
                            )
                    }
                    .buttonStyle(.plain)
                }
            }

            TextField(
                "Dán link \(vm.sourceType.displayLabel)...",
                text: Binding(
                    get: { vm.sourceURL },
                    set: { vm.handleURLChange($0) }
                )
            )
            .font(TappyFont.callout)
            .padding(Spacing.sm)
            .background(TappyColor.surface)
            .clipShape(RoundedRectangle(cornerRadius: Radius.md))
            .overlay(
                RoundedRectangle(cornerRadius: Radius.md)
                    .stroke(TappyColor.border, lineWidth: 1)
            )
            .textInputAutocapitalization(.never)
            .autocorrectionDisabled()
            .keyboardType(.URL)

            if vm.fetchingMeta {
                HStack(spacing: Spacing.xs) {
                    ProgressView().tint(TappyColor.textSecondary)
                    Text("common.loading")
                        .font(TappyFont.caption)
                        .foregroundStyle(TappyColor.textSecondary)
                }
            }

            if let thumb = vm.urlMeta?.thumbnailUrl, let url = safeImageURL(thumb) {
                ZStack {
                    AsyncImage(url: url) { phase in
                        switch phase {
                        case .success(let image):
                            image.resizable().aspectRatio(contentMode: .fill)
                        default:
                            TappyColor.surface
                        }
                    }
                    .frame(height: 200)
                    .clipped()

                    Color.black.opacity(0.3)

                    Image(systemName: vm.sourceType.icon)
                        .font(.system(size: 28))
                        .foregroundStyle(.white)
                        .padding(Spacing.md)
                        .background(.white.opacity(0.2))
                        .clipShape(Circle())
                }
                .frame(maxWidth: .infinity)
                .frame(height: 200)
                .clipShape(RoundedRectangle(cornerRadius: Radius.xl))

                if let title = vm.urlMeta?.title, !title.isEmpty {
                    Text(title)
                        .font(TappyFont.caption)
                        .foregroundStyle(TappyColor.textSecondary)
                        .lineLimit(1)
                }
            }
        }
    }

    // MARK: - Hashtag chips

    @ViewBuilder
    private var hashtagChips: some View {
        if !vm.aiHashtags.isEmpty {
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: Spacing.xs) {
                    ForEach(vm.aiHashtags, id: \.self) { tag in
                        Text("#\(tag)")
                            .font(.system(size: 12, weight: .medium))
                            .foregroundStyle(TappyColor.primary)
                            .padding(.horizontal, Spacing.sm)
                            .padding(.vertical, Spacing.xxs)
                            .background(TappyColor.primary.opacity(0.1))
                            .clipShape(Capsule())
                    }
                }
            }
        }
    }

    // MARK: - Body input

    private var bodyInput: some View {
        VStack(alignment: .trailing, spacing: Spacing.xxs) {
            TextEditor(text: $vm.body)
                .font(TappyFont.body)
                .foregroundStyle(TappyColor.textPrimary)
                .frame(minHeight: 100)
                .scrollContentBackground(.hidden)
                .overlay(alignment: .topLeading) {
                    if vm.body.isEmpty {
                        Text("review.body.placeholder")
                            .font(TappyFont.body)
                            .foregroundStyle(TappyColor.textSecondary.opacity(0.6))
                            .padding(.top, 8)
                            .padding(.leading, 4)
                            .allowsHitTesting(false)
                    }
                }
                .onChange(of: vm.body) { newValue in
                    if newValue.count > UploadLimits.maxBodyLength {
                        vm.body = String(newValue.prefix(UploadLimits.maxBodyLength))
                    }
                }

            if !vm.body.isEmpty {
                Text("\(vm.body.count)/\(UploadLimits.maxBodyLength)")
                    .font(TappyFont.caption)
                    .foregroundStyle(TappyColor.textSecondary)
            }
        }
    }

    // MARK: - Place input

    private var placeSection: some View {
        VStack(alignment: .leading, spacing: Spacing.xs) {
            Button { vm.togglePlace() } label: {
                HStack(spacing: Spacing.xs) {
                    Image(systemName: "mappin")
                        .font(.system(size: 14))
                        .foregroundStyle(TappyColor.primary)
                    Text(vm.placeName.isEmpty ? NSLocalizedString("review.addPlace", comment: "") : vm.placeName)
                        .font(TappyFont.callout)
                        .foregroundStyle(TappyColor.primary)
                    if !vm.placeName.isEmpty {
                        Button { vm.clearPlace() } label: {
                            Image(systemName: "xmark")
                                .font(.system(size: 11))
                                .foregroundStyle(TappyColor.textSecondary)
                        }
                    }
                }
            }
            .buttonStyle(.plain)

            if vm.showPlaceInput {
                TextField(NSLocalizedString("review.placePlaceholder", comment: ""), text: $vm.placeName)
                    .font(TappyFont.callout)
                    .padding(Spacing.sm)
                    .background(TappyColor.surface)
                    .clipShape(RoundedRectangle(cornerRadius: Radius.md))
                    .overlay(
                        RoundedRectangle(cornerRadius: Radius.md)
                            .stroke(TappyColor.border, lineWidth: 1)
                    )
                    .onChange(of: vm.placeName) { newValue in
                        if newValue.count > UploadLimits.maxPlaceNameLength {
                            vm.placeName = String(newValue.prefix(UploadLimits.maxPlaceNameLength))
                        }
                    }
            }
        }
    }

    // MARK: - Rating

    private var ratingSection: some View {
        VStack(alignment: .leading, spacing: Spacing.xs) {
            Button { vm.toggleRating() } label: {
                HStack(spacing: Spacing.xs) {
                    Image(systemName: "star")
                        .font(.system(size: 14))
                        .foregroundStyle(TappyColor.primary)
                    if vm.rating > 0 {
                        Text("\(vm.rating) sao - \(UploadLimits.ratingLabels[vm.rating])")
                            .font(TappyFont.callout)
                            .foregroundStyle(TappyColor.primary)
                        Button { vm.clearRating() } label: {
                            Image(systemName: "xmark")
                                .font(.system(size: 11))
                                .foregroundStyle(TappyColor.textSecondary)
                        }
                    } else {
                        Text("review.addRating")
                            .font(TappyFont.callout)
                            .foregroundStyle(TappyColor.primary)
                    }
                }
            }
            .buttonStyle(.plain)

            if vm.showRating {
                HStack(spacing: Spacing.xs) {
                    ForEach(1...5, id: \.self) { i in
                        Button { vm.setRating(i) } label: {
                            Image(systemName: i <= vm.rating ? "star.fill" : "star")
                                .font(.system(size: 28))
                                .foregroundStyle(i <= vm.rating ? Color.amber : TappyColor.border)
                        }
                        .buttonStyle(.plain)
                    }
                }
            }
        }
    }

    // MARK: - Music

    // Music is hidden on every platform while its licensing is open (`ProductFlags.showMusic`).
    // The section collapses to nothing: no Add-music button, no selected-track card, and the
    // picker below is not attached either.
    @ViewBuilder
    private var musicSection: some View {
        if ProductFlags.showMusic {
            musicSectionBody
        }
    }

    private var musicSectionBody: some View {
        VStack(alignment: .leading, spacing: Spacing.xs) {
            if vm.music == nil {
                Button { vm.openMusicPicker() } label: {
                    HStack(spacing: Spacing.xs) {
                        Image(systemName: "music.note")
                            .font(.system(size: 14))
                            .foregroundStyle(TappyColor.primary)
                        Text("review.addMusic")
                            .font(TappyFont.callout)
                            .foregroundStyle(TappyColor.primary)
                    }
                }
                .buttonStyle(.plain)
            } else {
                SelectedMusicCard(
                    track: vm.selectedMusicTrack,
                    onReplace: { vm.openMusicPicker() },
                    onRemove: { vm.removeMusic() }
                )
            }
        }
    }

    // MARK: - Error

    @ViewBuilder
    private var errorBanner: some View {
        if let error = vm.error {
            Text(error)
                .font(TappyFont.callout)
                .foregroundStyle(TappyColor.danger)
                .padding(Spacing.sm)
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(TappyColor.danger.opacity(0.1))
                .clipShape(RoundedRectangle(cornerRadius: Radius.md))
        }
    }
}

// MARK: - Color extension for amber stars

private extension Color {
    static let amber = Color(red: 251/255, green: 191/255, blue: 36/255)
}

