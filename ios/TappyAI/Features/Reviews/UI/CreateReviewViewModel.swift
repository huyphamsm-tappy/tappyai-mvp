import Foundation
import PhotosUI
import AVFoundation
import SwiftUI
import Combine

@MainActor
final class CreateReviewViewModel: AppObservableObject {
    // MARK: - Published state

    @AppPublished var mediaMode: MediaMode = .photo
    @AppPublished var body: String = ""
    @AppPublished var rating: Int = 0
    @AppPublished var placeName: String = ""
    @AppPublished var showPlaceInput = false
    @AppPublished var prefilledPlaceId: String?
    @AppPublished var showRating = false
    @AppPublished var error: String?
    @AppPublished var submitting = false
    @AppPublished var success = false
    /// Set when the safety gate stored the post but did not publish it. Mutually exclusive with
    /// `success` — the composer must never show both, because "posted" and "not public" cannot
    /// both be true of the same upload.
    @AppPublished var moderationNotice: ReviewModeration?

    // Photo
    @AppPublished var photoURLs: [String] = []
    @AppPublished var photoUploading = false

    // Video
    @AppPublished var uploadStep: UploadStep = .idle
    @AppPublished var thumbPreview: UIImage?
    @AppPublished var videoDuration: Double = 0
    @AppPublished var aiHashtags: [String] = []
    /// Explore video pipeline: the server-owned clip behind this draft, and where it stands. Both nil on the legacy path.
    @AppPublished var videoAssetId: String?
    @AppPublished var videoPhase: ExploreVideoPhase?
    @AppPublished var overlayEditorOpen = false
    /// Text typed in the overlay editor that never reached the server (closed without saving, or the save failed): blocks the post.
    @AppPublished var overlayUnsaved = false

    // URL
    @AppPublished var sourceURL: String = ""
    @AppPublished var sourceType: ExternalSource = .youtube
    /// The providers the composer offers, from `/api/config` `video.linkProviders` — the SINGLE
    /// point gating the selector, so no provider list is hardcoded in the UI. Seeded with the V1
    /// contract so the Link tab works before the fetch lands; a failed fetch leaves it narrowed
    /// rather than widening it, since widening is what produced the drift this replaces.
    @AppPublished var supportedSources: [ExternalSource] = [.youtube]
    @AppPublished var urlMeta: OEmbedResponse?
    @AppPublished var fetchingMeta = false

    // Music
    @AppPublished var music: MusicSelection?
    @AppPublished var musicPickerOpen = false
    @AppPublished var selectedMusicTrack: MusicTrack?

    // Music picker state
    @AppPublished var musicTracks: [MusicTrack] = []
    @AppPublished var musicCategories: [MusicCategory] = []
    @AppPublished var musicSearchQuery: String = ""
    @AppPublished var musicSearchResults: [MusicTrack] = []
    @AppPublished var musicLoading = false
    @AppPublished var musicHasMore = false
    @AppPublished var musicActiveCategoryId: String?
    @AppPublished var musicSearchLoading = false
    @AppPublished var musicPage = 0

    private let service: CreateReviewService
    private let session: SessionStore
    private let config: AppConfigService
    private let log = AppLogger.reviews
    private var uploadTask: Task<Void, Never>?
    private var searchDebounceTask: Task<Void, Never>?
    /// nil = the Explore video pipeline is not wired (tests, previews): the legacy upload is used.
    private let explore: ExploreVideoUploader?
    /// The ceiling on the file that is sent, set from `/api/config` `upload.maxVideoSizeMb` when a clip is picked (the app's default until then).
    private var maxUploadBytes = UploadLimits.maxVideoSizeBytes
    /// True while the composer follows a server-owned clip; the view leaving the screen stops this and nothing else.
    private var isPollingExplore = false

    var isAuthenticated: Bool { session.state.isAuthenticated }

    var exploreAPI: ExploreVideoAPI? { explore?.api }

    // MARK: Clip conditions sheet (contract §6; NOT the AI consent sheet)

    @AppPublished var showVideoConsent = false
    private var videoConsentContinuation: CheckedContinuation<Bool, Never>?

    /// Shows the clip-conditions sheet and waits for «Đồng ý» / «Để sau».
    func askVideoConsent() async -> Bool {
        await withCheckedContinuation { continuation in
            videoConsentContinuation = continuation
            showVideoConsent = true
        }
    }

    func answerVideoConsent(_ accepted: Bool) {
        showVideoConsent = false
        let pending = videoConsentContinuation
        videoConsentContinuation = nil
        pending?.resume(returning: accepted)
    }

    /// The composer went off screen: stop following the clip (the server keeps it; nothing is lost).
    func viewDisappeared() {
        guard isPollingExplore else { return }
        if videoConsentContinuation != nil { answerVideoConsent(false) }
        uploadTask?.cancel()
        uploadTask = nil
        resetVideoState()
    }

    /// Applies the backend-owned provider list to the selector. A provider is offered only if the
    /// backend lists it AND this client has a case for it, so an id we cannot parse is dropped
    /// rather than rendered as a button that does nothing. On failure the seeded V1 default stands.
    func loadSupportedProviders() async {
        do {
            let ids = try await config.supportedLinkProviders()
            let mapped = ids.compactMap(ExternalSource.init(rawValue:))
            if !mapped.isEmpty {
                supportedSources = mapped
                if !mapped.contains(sourceType) { sourceType = mapped[0] }
            }
        } catch {
            log.info("link provider config load failed; keeping \(self.supportedSources)")
        }
    }

    init(service: CreateReviewService, session: SessionStore, config: AppConfigService, prefilledPlaceId: String? = nil, prefilledPlaceName: String? = nil,
         explore: ExploreVideoUploader? = nil) {
        self.service = service
        self.explore = explore
        self.session = session
        self.config = config
        if let id = prefilledPlaceId, !id.isEmpty {
            self.prefilledPlaceId = id
        }
        if let name = prefilledPlaceName, !name.isEmpty {
            self.placeName = name
            self.showPlaceInput = true
        }
    }

    // MARK: - Computed

    var canPost: Bool {
        switch mediaMode {
        case .photo:
            return !body.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty || !photoURLs.isEmpty
        case .video:
            return uploadStep.isDone
        case .url:
            let trimmed = sourceURL.trimmingCharacters(in: .whitespacesAndNewlines)
            return !trimmed.isEmpty && ExternalSource.detect(url: trimmed) != nil
        }
    }

    var isUploading: Bool { uploadStep.isActive }

    // MARK: - Photo handling

    func handlePhotoItems(_ items: [PhotosPickerItem]) {
        guard !items.isEmpty else { return }
        let remaining = UploadLimits.maxPhotosPerReview - photoURLs.count
        guard remaining > 0 else {
            error = "Tối đa \(UploadLimits.maxPhotosPerReview) ảnh"
            return
        }
        let toProcess = Array(items.prefix(remaining))
        photoUploading = true
        error = nil

        Task {
            var uploaded: [String] = []
            for item in toProcess {
                do {
                    guard let data = try await item.loadTransferable(type: Data.self) else { continue }
                    // Decoding and re-encoding a full-size photo is off the main actor (it froze the form).
                    // I-08: a photo that cannot be decoded is NOT sent as it came - the original bytes keep their EXIF (GPS included).
                    let reencoded = await Task.detached(priority: .userInitiated) {
                        Self.reencodedPhoto(data)
                    }.value
                    guard let compressed = reencoded else {
                        self.error = NSLocalizedString("review.error.photoUpload", comment: "")
                        continue
                    }
                    let url = try await service.uploadPhoto(data: compressed, filename: "photo_\(Int(Date().timeIntervalSince1970 * 1000)).jpg")
                    uploaded.append(url)
                } catch {
                    // Web 03/12: a picture the moderation gate refuses comes back with its own sentence.
                    self.error = ServerSentence.of(error, else: NSLocalizedString("review.error.photoUpload", comment: ""))
                    log.error("photo upload failed: \(error)")
                }
            }
            photoURLs.append(contentsOf: uploaded)
            photoUploading = false
        }
    }

    /// The photo as a fresh JPEG (drawn from the decoded image, so the original's metadata - location, camera - does not travel), or nil
    /// when the bytes are not an image the system can decode.
    nonisolated static func reencodedPhoto(_ raw: Data) -> Data? {
        UIImage(data: raw)?.jpegData(compressionQuality: 0.85)
    }

    func removePhoto(at index: Int) {
        guard photoURLs.indices.contains(index) else { return }
        photoURLs.remove(at: index)
    }

    // MARK: - Video handling

    func handleVideoItem(_ item: PhotosPickerItem) {
        error = nil
        uploadTask?.cancel()

        uploadTask = Task {
            do {
                let videoURL = try await loadVideoURL(from: item)
                // 03/11: the picked clip's temp copy stayed on disk when the person cancelled, the clip was too long/large, or the upload failed.
                defer { try? FileManager.default.removeItem(at: videoURL) }
                try await processVideo(url: videoURL)
            } catch is CancellationError {
                // user cancelled
            } catch {
                // Storage service down: nothing was saved and a retry cannot work (Web `reviewNew.videoUploadUnavailable`).
                self.error = UploadUnavailable.matches(error)
                    ? NSLocalizedString("review.error.videoUploadUnavailable", comment: "")
                    : NSLocalizedString("review.error.videoUpload", comment: "")
                resetVideoState()
            }
        }
    }

    private func loadVideoURL(from item: PhotosPickerItem) async throws -> URL {
        guard let movie = try await item.loadTransferable(type: VideoTransferable.self) else {
            throw AppError.unexpected(message: "Cannot load video")
        }
        return movie.url
    }

    private func processVideo(url: URL) async throws {
        let asset = AVURLAsset(url: url)
        let duration = try await asset.load(.duration)
        let durationSec = CMTimeGetSeconds(duration)

        // Same rule as Web `isAcceptableVideoDuration`: rejects past the 305s ceiling, and also
        // rejects 0/NaN, which mean "AVFoundation could not read this", not "this clip is short".
        // The ceilings the server advertises (`upload.*`), with the app's defaults when it does not say.
        let limits = await config.videoLimits()
        let pipelineOn = await config.exploreVideoPipelineFlag()
        let usesPipeline = ExploreVideoCapabilityGate.usesPipeline(
            flag: pipelineOn, hasUploader: explore != nil, rememberedOff: ExploreVideoCapabilityGate.shared.isRememberedOff())
        guard UploadLimits.isAcceptableVideoDuration(durationSec, acceptSec: limits.acceptSec) else {
            error = String(localized: "review.video.tooLong")
            return
        }

        // Through the pipeline the size is checked AFTER the clip is made smaller, on the file that is really sent (`runExploreUpload`): an
        // original of 200 MB that comes down to 90 MB is accepted. The older path sends the original as it is, so it is checked here.
        let fileSize = try FileManager.default.attributesOfItem(atPath: url.path)[.size] as? Int ?? 0
        if !usesPipeline {
            guard fileSize <= limits.maxBytes else {
                error = String(localized: "review.video.tooLarge")
                return
            }
        }
        maxUploadBytes = limits.maxBytes

        resetVideoState()
        videoDuration = durationSec

        // 1. Generate thumbnail
        uploadStep = .thumbnail
        var thumbnailURL = ""
        do {
            let generator = AVAssetImageGenerator(asset: asset)
            generator.appliesPreferredTrackTransform = true
            generator.maximumSize = CGSize(width: 1280, height: 1280)
            let time = CMTime(seconds: min(0.1, durationSec / 2), preferredTimescale: 600)
            let cgImage = try await generator.image(at: time).image
            let thumbnail = UIImage(cgImage: cgImage)
            thumbPreview = thumbnail

            if let jpegData = thumbnail.jpegData(compressionQuality: 0.82) {
                // No Exif/XMP: the server refuses a thumbnail that carries either.
                thumbnailURL = try await service.uploadThumbnail(data: ClipMetadata.stripJPEGMetadata(jpegData))
            }
        } catch {
            log.error("thumbnail generation/upload failed (continuing): \(error)")
        }

        try Task.checkCancellation()

        // 2a. Explore video pipeline (server-owned upload, processing and review). A 404 from the server = the feature is off:
        // `runExploreUpload` answers false and the legacy upload below runs exactly as before.
        // The server's own switch decides (flags.exploreVideoPipeline): false = the older path, no call to the pipeline routes at all;
        // true or not sent = the pipeline, which still falls back on a 404.
        if usesPipeline, let explore, try await runExploreUpload(explore, sourceURL: url, thumbnailURL: thumbnailURL) { return }

        // 2. Upload video
        uploadStep = .uploading(progress: 0)
        // GPS location, device and creation times removed before the bytes leave the phone — the
        // server refuses a clip that still carries them (422 identifying_metadata).
        // 03/11: this ran on the main actor: reading a clip of up to hundreds of MB and walking its boxes froze the screen (and the cancel button).
        let videoData = try await Task.detached(priority: .userInitiated) {
            ClipMetadata.neutralize(try Data(contentsOf: url))
        }.value
        let ext = url.pathExtension.isEmpty ? "mp4" : url.pathExtension.lowercased()
        let result = try await service.uploadVideoFile(data: videoData, ext: ext)

        try Task.checkCancellation()

        // 3. AI processing (non-blocking)
        uploadStep = .processing
        do {
            let ai = try await service.processContent(
                thumbnailUrl: thumbnailURL.isEmpty ? nil : thumbnailURL,
                caption: body.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? nil : body
            )
            if let tags = ai.hashtags, !tags.isEmpty { aiHashtags = tags }
            if body.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty,
               let caption = ai.caption, !caption.isEmpty {
                body = caption
            }
        } catch {
            log.error("AI processing failed (non-blocking): \(error)")
        }

        uploadStep = .done(mediaURL: result.mediaURL, thumbnailURL: thumbnailURL)

        try? FileManager.default.removeItem(at: url)
    }

    // MARK: - Explore video pipeline

    private func setUploadProgress(_ p: Double) {
        if case .uploading = uploadStep { uploadStep = .uploading(progress: p) }
    }

    private func failExplore(_ key: String) {
        error = NSLocalizedString(key, comment: "")
        resetVideoState()
    }

    /// Returns true when the pipeline handled the clip (success OR a shown error), false when the server says the feature is off
    /// (or the file type is not one the new route takes) and the legacy upload must run.
    private func runExploreUpload(_ explore: ExploreVideoUploader, sourceURL: URL, thumbnailURL: String) async throws -> Bool {
        // A big clip is made smaller first (best effort, 720p): the upload over the phone's network was the long wait (owner UAT 26/11).
        // The step stays «processing the video» while it is exported.
        let smaller = await ClipTranscoder.smallerCopy(of: sourceURL)
        defer { if let smaller { try? FileManager.default.removeItem(at: smaller) } }
        try Task.checkCancellation()
        // An AV1 / VP9 clip (typical of one saved from Facebook) that this phone could not convert to H.264 is NOT uploaded as it is: the server's transcoder cannot decode it
        // and the clip would sit in «processing» until it failed. The person is told what to do instead.
        if smaller == nil, await ClipTranscoder.needsH264Copy(of: sourceURL) {
            failExplore("review.video.codecUnsupported")
            return true
        }
        let source = smaller ?? sourceURL
        let ext = source.pathExtension.isEmpty ? "mp4" : source.pathExtension.lowercased()
        guard let contentType = ExploreVideoUploadRules.contentType(forExtension: ext) else { return false }

        // Location, device and creation times are removed before the bytes leave the phone (the server refuses a clip that keeps them),
        // then the neutral copy is a temporary FILE that the PUT streams from.
        // 🚨 On disk, not in memory: only the few metadata boxes are read and blanked, the media data (up to 150 MB) is never loaded,
        // and the work is off the main actor (a big clip froze the screen when it ran here).
        let prepared = FileManager.default.temporaryDirectory.appendingPathComponent("explore-\(UUID().uuidString).\(ext)")
        defer { try? FileManager.default.removeItem(at: prepared) }
        let neutralSize = try await Task.detached(priority: .userInitiated) {
            try ClipMetadata.neutralizeFile(at: source, to: prepared)
        }.value
        try Task.checkCancellation()
        // The file that will really go up (after the smaller copy): over the server's ceiling it is refused HERE, not by a 413 after the wait.
        if neutralSize > maxUploadBytes {
            failExplore(smaller != nil ? "review.video.tooLargeCompressed" : "review.video.tooLarge")
            return true
        }

        uploadStep = .uploading(progress: 0)
        isPollingExplore = true
        defer { isPollingExplore = false }
        do {
            let outcome = try await explore.upload(
                fileURL: prepared, contentType: contentType, size: neutralSize,
                askConsent: { await self.askVideoConsent() },
                onProgress: { [weak self] p in Task { @MainActor in self?.setUploadProgress(p) } }
            )
            guard case .uploaded(let assetId, let state) = outcome else {
                ExploreVideoCapabilityGate.shared.markOff()   // 404 = the server has the pipeline off: remember it for ten minutes
                return false
            }

            try Task.checkCancellation()
            videoAssetId = assetId
            uploadStep = .processing
            let phase = try await explore.poll(assetId: assetId, initial: state, onPhase: { self.videoPhase = $0 })
            try Task.checkCancellation()

            switch phase {
            case .ready:
                await applyAISuggestions(thumbnailURL: thumbnailURL)
                uploadStep = .done(mediaURL: "", thumbnailURL: thumbnailURL)
                try? FileManager.default.removeItem(at: sourceURL)
            case .rejected:
                failExplore("video.status.rejected")
            case .failed:
                failExplore("video.status.failed")
            case .published:
                failExplore("video.error.inUse")
            case .awaitingReview:
                failExplore("video.status.awaitingReview")
            case .processing:
                failExplore("video.error.stillProcessing")
            }
            return true
        } catch let cancelled as CancellationError {
            throw cancelled
        } catch {
            let issue = ExploreVideoIssue.from(error)
            if issue == .cancelled { throw CancellationError() }
            log.error("explore upload failed: \(error)")
            failExplore(issue.messageKey)
            return true
        }
    }

    /// The same non-blocking caption/hashtag suggestion the legacy path asks for (it needs the legacy thumbnail URL).
    private func applyAISuggestions(thumbnailURL: String) async {
        guard !thumbnailURL.isEmpty else { return }
        do {
            let ai = try await service.processContent(
                thumbnailUrl: thumbnailURL,
                caption: body.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? nil : body
            )
            if let tags = ai.hashtags, !tags.isEmpty { aiHashtags = tags }
            if body.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty,
               let caption = ai.caption, !caption.isEmpty {
                body = caption
            }
        } catch {
            log.error("AI processing failed (non-blocking): \(error)")
        }
    }

    func cancelUpload() {
        uploadTask?.cancel()
        uploadTask = nil
        resetVideoState()
        error = NSLocalizedString("review.upload.cancelled", comment: "")
    }

    func removeVideo() {
        resetVideoState()
    }

    private func resetVideoState() {
        uploadStep = .idle
        thumbPreview = nil
        videoDuration = 0
        aiHashtags = []
        videoAssetId = nil
        videoPhase = nil
        overlayUnsaved = false
    }

    // MARK: - URL source

    func handleURLChange(_ url: String) {
        sourceURL = url
        urlMeta = nil
        aiHashtags = []
        let trimmed = url.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return }

        guard let detected = ExternalSource.detect(url: trimmed) else { return }
        sourceType = detected

        if detected == .youtube {
            if let id = ExternalSource.extractYouTubeId(trimmed) {
                // `hqdefault` mirrors the web's `youTubeThumbnail` (src/lib/links/platforms.ts): it
                // exists for EVERY public video, while `maxresdefault` 404s for many videos and most
                // Shorts — and nothing here would notice, since the poster is never fetched.
                let thumb = "https://i.ytimg.com/vi/\(id)/hqdefault.jpg"
                urlMeta = OEmbedResponse(thumbnailUrl: thumb, title: nil, authorName: nil)
                triggerURLAI(thumbnailUrl: thumb, title: nil)
            }
            return
        }

        fetchingMeta = true
        Task {
            do {
                let meta = try await service.fetchOEmbed(url: trimmed)
                urlMeta = meta
                triggerURLAI(thumbnailUrl: meta.thumbnailUrl, title: meta.title)
            } catch {
                urlMeta = OEmbedResponse(thumbnailUrl: nil, title: nil, authorName: nil)
            }
            fetchingMeta = false
        }
    }

    private func triggerURLAI(thumbnailUrl: String?, title: String?) {
        guard thumbnailUrl != nil || title != nil else { return }
        Task {
            do {
                let ai = try await service.processContent(
                    thumbnailUrl: thumbnailUrl,
                    caption: body.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? title : body
                )
                if let tags = ai.hashtags, !tags.isEmpty { aiHashtags = tags }
                if body.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty,
                   let caption = ai.caption, !caption.isEmpty {
                    body = caption
                }
            } catch { /* non-blocking */ }
        }
    }

    // MARK: - Tab switching

    func switchMediaMode(_ mode: MediaMode) {
        guard !isUploading else { return }
        mediaMode = mode
        error = nil
    }

    // MARK: - Rating

    func setRating(_ value: Int) {
        rating = value
        showRating = false
    }

    func clearRating() {
        rating = 0
    }

    func toggleRating() {
        if showRating { rating = 0 }
        showRating.toggle()
    }

    // MARK: - Place

    func togglePlace() {
        showPlaceInput.toggle()
        if !showPlaceInput { placeName = "" }
    }

    func clearPlace() {
        placeName = ""
        showPlaceInput = false
    }

    // MARK: - Music picker

    func openMusicPicker() {
        musicPickerOpen = true
        loadMusicCategories()
        loadMusicTracks()
    }

    func closeMusicPicker() {
        musicPickerOpen = false
        musicSearchQuery = ""
        musicSearchResults = []
    }

    func selectMusic(_ selection: MusicSelection) {
        music = selection
        musicPickerOpen = false
        Task {
            do {
                selectedMusicTrack = try await service.getTrack(id: selection.trackId)
            } catch {
                log.error("load selected track failed: \(error)")
            }
        }
    }

    func removeMusic() {
        music = nil
        selectedMusicTrack = nil
    }

    func loadMusicCategories() {
        Task {
            do {
                musicCategories = try await service.getCategories()
            } catch {
                log.error("load music categories failed: \(error)")
            }
        }
    }

    func loadMusicTracks() {
        musicLoading = true
        musicPage = 0
        Task {
            do {
                let page = try await service.browseTracks(categoryId: musicActiveCategoryId, page: 0)
                musicTracks = page.tracks
                musicHasMore = page.hasMore
                musicPage = 1
            } catch {
                log.error("load music tracks failed: \(error)")
            }
            musicLoading = false
        }
    }

    func loadMoreMusic() {
        guard !musicLoading, musicHasMore else { return }
        musicLoading = true
        Task {
            do {
                let page = try await service.browseTracks(categoryId: musicActiveCategoryId, page: musicPage)
                musicTracks.append(contentsOf: page.tracks)
                musicHasMore = page.hasMore
                musicPage += 1
            } catch {
                log.error("load more music failed: \(error)")
            }
            musicLoading = false
        }
    }

    func selectMusicCategory(_ id: String?) {
        musicActiveCategoryId = id
        loadMusicTracks()
    }

    func searchMusic(_ query: String) {
        musicSearchQuery = query
        searchDebounceTask?.cancel()
        let trimmed = query.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else {
            musicSearchResults = []
            musicSearchLoading = false
            return
        }
        musicSearchLoading = true
        searchDebounceTask = Task {
            try? await Task.sleep(nanoseconds: 300_000_000)
            guard !Task.isCancelled else { return }
            do {
                let page = try await service.searchTracks(query: trimmed)
                guard !Task.isCancelled else { return }
                musicSearchResults = page.tracks
            } catch {
                guard !Task.isCancelled else { return }
                log.error("music search failed: \(error)")
            }
            musicSearchLoading = false
        }
    }

    // MARK: - Submit

    func submit() {
        guard canPost, !submitting, !isUploading else { return }
        guard isAuthenticated else {
            error = NSLocalizedString("review.error.signInRequired", comment: "")
            return
        }
        if mediaMode == .video, videoAssetId != nil, overlayUnsaved {
            error = NSLocalizedString("video.overlay.unsavedBlocksPost", comment: "")
            return
        }
        error = nil
        submitting = true

        Task {
            do {
                let trimmedPlace = placeName.trimmingCharacters(in: .whitespacesAndNewlines)
                let trimmedBody = body.trimmingCharacters(in: .whitespacesAndNewlines)

                let placeId: String
                if let prefilled = prefilledPlaceId, !prefilled.isEmpty {
                    placeId = prefilled
                } else if mediaMode == .photo && !trimmedPlace.isEmpty {
                    placeId = "community_" + trimmedPlace.lowercased().replacingOccurrences(of: " ", with: "_")
                } else {
                    placeId = "\(mediaMode.rawValue)_\(Int(Date().timeIntervalSince1970 * 1000))"
                }

                var musicPayload: MusicPayload?
                if let m = music {
                    musicPayload = MusicPayload(trackId: m.trackId, startSec: m.startSec, volume: m.volume)
                }

                var payload = CreateReviewPayload(
                    placeId: placeId,
                    placeName: trimmedPlace.isEmpty ? NSLocalizedString("review.defaultPlaceName", comment: "") : trimmedPlace,
                    placeAddress: "",
                    rating: rating,
                    body: trimmedBody,
                    photos: nil,
                    contentType: nil,
                    mediaUrl: nil,
                    thumbnail: nil,
                    sourceType: nil,
                    sourceUrl: nil,
                    hashtags: nil,
                    music: musicPayload,
                    duration: nil
                )

                switch mediaMode {
                case .photo:
                    payload = CreateReviewPayload(
                        placeId: placeId,
                        placeName: payload.placeName,
                        placeAddress: "",
                        rating: rating,
                        body: trimmedBody,
                        photos: photoURLs.isEmpty ? nil : photoURLs,
                        contentType: "photo",
                        mediaUrl: nil,
                        thumbnail: nil,
                        sourceType: nil,
                        sourceUrl: nil,
                        hashtags: nil,
                        music: musicPayload,
                        duration: nil
                    )
                case .video:
                    if case .done(let mediaURL, let thumbnailURL) = uploadStep {
                        payload = CreateReviewPayload(
                            placeId: placeId,
                            placeName: payload.placeName,
                            placeAddress: "",
                            rating: rating,
                            body: trimmedBody,
                            photos: nil,
                            contentType: "video",
                            // Explore pipeline: the server derives the media URL from the asset, the app sends only the asset id.
                            mediaUrl: videoAssetId == nil ? mediaURL : nil,
                            thumbnail: thumbnailURL,
                            sourceType: "upload",
                            sourceUrl: nil,
                            hashtags: aiHashtags.isEmpty ? nil : aiHashtags,
                            music: musicPayload,
                            duration: videoDuration,
                            videoAssetId: videoAssetId
                        )
                    }
                case .url:
                    payload = CreateReviewPayload(
                        placeId: placeId,
                        placeName: payload.placeName,
                        placeAddress: "",
                        rating: rating,
                        body: trimmedBody,
                        photos: nil,
                        contentType: "video",
                        // 03/12: the server keeps only addresses of its own storage, a YouTube poster or a YouTube link (`ReviewMediaPolicy`).
                        mediaUrl: ReviewMediaPolicy.withScheme(sourceURL),
                        thumbnail: ReviewMediaPolicy.sendableThumbnail(urlMeta?.thumbnailUrl) ?? "",
                        sourceType: sourceType.rawValue,
                        sourceUrl: ReviewMediaPolicy.withScheme(sourceURL),
                        hashtags: aiHashtags.isEmpty ? nil : aiHashtags,
                        music: musicPayload,
                        duration: nil
                    )
                }

                let response = try await service.createReview(payload: payload)
                if let err = response.error, !err.isEmpty {
                    self.error = err
                } else if let moderation = response.moderation, !moderation.state.isPublished {
                    // 🚨 A THIRD OUTCOME — neither success nor failure.
                    //
                    // Nothing went wrong: the request succeeded, the post exists, it belongs to
                    // the author and it is in their profile. But it is NOT public, and setting
                    // `success` would dismiss the composer with a confirmation the author only
                    // discovers to be false when their video never appears. Setting `error` would
                    // be equally untrue and would invite them to post it again.
                    //
                    // The server decides this; nothing here computes it. The wording comes from
                    // the response, so this screen cannot disagree with the row that was stored.
                    self.moderationNotice = moderation
                } else {
                    success = true
                }
            } catch let appError as AppError {
                if videoAssetId != nil, mediaMode == .video, let key = ExploreVideoIssue.publishMessageKey(for: appError) {
                    self.error = NSLocalizedString(key, comment: "")
                } else {
                    switch appError {
                    case .network(status: let s, code: _) where s == 409:
                        self.error = NSLocalizedString("review.error.alreadyReviewed", comment: "")
                    case .validation where ReviewPostMessage.serverSentence(appError) != nil:
                        // Web 02/12: a picture or video that is not from our own store is refused with 400 `invalid_media` and a sentence.
                        self.error = ReviewPostMessage.serverSentence(appError)
                    default:
                        self.error = NSLocalizedString("review.error.post", comment: "")
                    }
                }
                log.error("submit review failed: \(appError)")
            } catch {
                self.error = NSLocalizedString("review.error.post", comment: "")
                log.error("submit review failed: \(error)")
            }
            submitting = false
        }
    }
}

/// The server's own sentence for a refused post (400 with a `message`), shown as it is; nil when the refusal carries none (then the generic line).
enum ReviewPostMessage {
    /// `APIClient.mapHTTP` gives a 400 without a message the text "Invalid request": that is not a sentence for a person.
    static func serverSentence(_ error: AppError) -> String? { ServerSentence.of(error) }
}

// MARK: - Video Transferable for PhotosPicker

struct VideoTransferable: Transferable {
    let url: URL

    static var transferRepresentation: some TransferRepresentation {
        FileRepresentation(contentType: .movie) { video in
            SentTransferredFile(video.url)
        } importing: { received in
            let temp = FileManager.default.temporaryDirectory
                .appendingPathComponent("\(UUID().uuidString).\(received.file.pathExtension)")
            try FileManager.default.copyItem(at: received.file, to: temp)
            return Self(url: temp)
        }
    }
}
