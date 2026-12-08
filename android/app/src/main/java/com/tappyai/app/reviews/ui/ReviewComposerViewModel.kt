package com.tappyai.app.reviews.ui

import android.content.Context
import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tappyai.app.R
import com.tappyai.app.reviews.data.LinkAttachment
import com.tappyai.app.reviews.data.ReviewErrorMessages
import com.tappyai.app.reviews.data.ReviewsRepository
import com.tappyai.app.reviews.video.ClipCodecEvent
import com.tappyai.app.reviews.video.ClipCompression
import com.tappyai.app.reviews.video.ExploreVideoRemote
import com.tappyai.app.reviews.video.ExploreVideoState
import com.tappyai.app.reviews.video.ExploreVideoUploader
import com.tappyai.app.reviews.video.PollResult
import com.tappyai.app.reviews.video.UploadFailure
import com.tappyai.app.reviews.video.UploadResult
import com.tappyai.app.reviews.video.VIDEO_CONSENT_VERSION
import com.tappyai.app.reviews.video.VideoPhase
import com.tappyai.app.reviews.video.canPublish
import com.tappyai.app.reviews.video.phaseOf
import com.tappyai.app.reviews.video.publishFailureMessageFor
import com.tappyai.app.reviews.video.shouldKeepPolling
import kotlinx.coroutines.Job
import java.io.IOException
import com.tappyai.core.logging.LoggerProvider
import com.tappyai.core.network.NetworkError
import com.tappyai.core.network.NetworkResult
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** One-shot outcome of a submit, delivered once to the screen (Toast + navigate on success). */
sealed interface ComposerEvent {
    data object Posted : ComposerEvent

    /**
     * The row was stored but the safety gate did not publish it.
     *
     * 🚨 A THIRD OUTCOME, not a flavour of [Posted] and not a flavour of [Failed]. Nothing went
     * wrong — the request succeeded, the post exists, it belongs to the author and it is in their
     * profile — but it is not public, and saying "posted!" would be a lie the author only
     * discovers by noticing their video never appears. Nor is it a failure: telling someone their
     * upload failed when it did not is equally untrue, and would invite them to post it again.
     *
     * [title] and [detail] are the server's own words, already in the request language. They are
     * rendered verbatim; see [com.tappyai.app.reviews.data.ReviewModeration] for why there is no
     * string resource for them here.
     */
    data class Held(val title: String, val detail: String, val assertsViolation: Boolean) : ComposerEvent

    data class Failed(val message: String) : ComposerEvent
}

data class ReviewComposerUiState(
    val isPosting: Boolean = false,
    /** Public Blob URLs of photos already uploaded for this draft (max [MAX_PHOTOS]). */
    val photoUrls: List<String> = emptyList(),
    /** True while at least one picked photo is still uploading. */
    val isUploadingPhoto: Boolean = false,
    /** Raw text in the Link tab's URL field. */
    val linkUrl: String = "",
    /** Detected provider for [linkUrl], or null when it is not one the backend accepts. */
    val linkSourceType: String? = null,
    /** Best-effort poster frame for the link (YouTube: derived from the video id, no network). */
    val linkThumbnailUrl: String? = null,
    /** True while a poster lookup is in flight. */
    val isFetchingLinkMeta: Boolean = false,
    /** The uploaded clip (Video tab), once `/api/upload/video` completed. */
    val video: com.tappyai.app.reviews.data.UploadedVideo? = null,
    /** The poster shown while / after uploading (local file uri until the server one exists). */
    val videoPreview: String? = null,
    val isUploadingVideo: Boolean = false,
    /** True while a heavy clip (> 50 MB) is being shrunk on the phone, before any byte is sent. */
    val isCompressingVideo: Boolean = false,
    /** 0..100 while [isCompressingVideo]. */
    val compressProgress: Int = 0,
    /** 0..100 while the clip's bytes are being sent. */
    val videoProgress: Int = 0,
    /** The Explore-video pipeline's view of the picked clip (empty on the legacy path). */
    val explore: ExploreVideoUi = ExploreVideoUi(),
)

/**
 * Explore-video (server-side transcode + moderation) state of the picked clip. [assetId] null = the legacy clip path or
 * nothing picked. The author sees [phaseOf]([state]); only a `ready` video may be posted.
 */
data class ExploreVideoUi(
    val assetId: String? = null,
    val state: ExploreVideoState? = null,
    val failure: UploadFailure? = null,
    /** About ten minutes of polling without a verdict. */
    val timedOut: Boolean = false,
    /** 403 `video_consent_required`: the clip-conditions dialog is showing. */
    val needsConsent: Boolean = false,
    val durationMs: Long? = null,
) {
    val active: Boolean get() = assetId != null
    val phase: VideoPhase? get() = if (assetId != null) phaseOf(state) else null
    val isWorking: Boolean get() = assetId != null && phaseOf(state) == VideoPhase.Processing && failure == null && !timedOut
    val canPost: Boolean get() = assetId != null && canPublish(state)
    val canEditText: Boolean get() = assetId != null && phase != VideoPhase.Rejected && phase != VideoPhase.Published
}

/** The web's place fallback for a post with no place typed: "Chia sẻ" (`placeName.trim() || 'Chia sẻ'`). */
internal fun composerPlaceName(placeName: String): String = placeName.trim().ifEmpty { "Chia sẻ" }

/**
 * The web's place id: a photo post WITH a place → `community_<slug>`; anything else →
 * `${mediaMode}_${Date.now()}` (src/app/(app)/reviews/new/page.tsx).
 */
internal fun composerPlaceId(mode: ComposerMediaMode, placeName: String, nowMs: Long = System.currentTimeMillis()): String =
    if (mode == ComposerMediaMode.Photo && placeName.isNotBlank()) {
        "community_" + placeName.trim().lowercase().replace(Regex("\\s+"), "_")
    } else {
        mode.name.lowercase() + "_" + nowMs
    }

@HiltViewModel
class ReviewComposerViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repository: ReviewsRepository,
    private val logger: LoggerProvider,
    private val reviewErrorMessages: ReviewErrorMessages,
    @ApplicationContext private val context: Context,
    private val videoUploader: com.tappyai.app.reviews.data.VideoUploader,
    private val exploreUploader: ExploreVideoUploader,
    private val exploreRemote: ExploreVideoRemote,
    private val videoCompressor: com.tappyai.app.reviews.video.VideoCompressor,
    private val productFlags: com.tappyai.app.config.ProductFlagsRepository,
    private val analytics: com.tappyai.core.analytics.AnalyticsProvider,
) : ViewModel() {

    /**
     * Set only when reached via [com.tappyai.app.navigation.AppRoute.ComposerForPlace] (a past
     * booking's Review button). When present, [submit] sends this real `place_id` instead of
     * slugifying the typed name, and [prefilledPlaceName] seeds the place field.
     */
    private val presetPlaceId: String? = savedStateHandle["placeId"]
    val prefilledPlaceName: String? = savedStateHandle["placeName"]

    private val _uiState = MutableStateFlow(ReviewComposerUiState())
    val uiState: StateFlow<ReviewComposerUiState> = _uiState.asStateFlow()

    private val _events = Channel<ComposerEvent>(Channel.BUFFERED)
    val events: Flow<ComposerEvent> = _events.receiveAsFlow()

    /**
     * The platforms a user may attach a video link from. The backend owns this list
     * (`GET /api/config` → `video.linkProviders`, from web `LINK_VIDEO_PROVIDERS`) and it is the
     * SINGLE point gating [detectSource] — no provider list is hardcoded in the detection logic.
     *
     * Seeded with the V1 contract so the Link tab works before the fetch lands, and deliberately
     * left untouched when the fetch fails: falling back to "everything" would restore exactly the
     * drift this replaces. Narrowing is the only safe failure direction.
     */
    private var supportedLinkProviders: Set<String> = DEFAULT_LINK_PROVIDERS

    init {
        viewModelScope.launch {
            when (val result = repository.getLinkProviders()) {
                is NetworkResult.Success -> {
                    val providers = result.data.filter { it.isNotBlank() }.toSet()
                    if (providers.isNotEmpty()) supportedLinkProviders = providers
                }
                is NetworkResult.Error -> logger.w(TAG, "link providers fetch failed; keeping $supportedLinkProviders")
            }
        }
    }

    /**
     * Submits a text review via POST /api/reviews. The current composer UI collects only body,
     * rating and a free-text place name — it has no structured place picker or media picker — so
     * [placeId] is derived as a slug of [placeName]. The backend requires a place, so a blank
     * place name yields a 400 which we surface as a Toast (leaving validation to the backend,
     * which owns that business rule).
     */
    fun submit(body: String, rating: Int, placeName: String, mode: ComposerMediaMode = ComposerMediaMode.Photo) {
        // Block posting while a photo or the clip is still uploading, so the created review can't
        // miss a URL that is a moment away from being ready.
        val s = _uiState.value
        if (s.isPosting || s.isUploadingPhoto || s.isUploadingVideo) return
        // A clip is postable when the legacy upload finished OR the Explore video is `ready` (never earlier).
        if (mode == ComposerMediaMode.Video && s.video == null && !s.explore.canPost) return
        val exploreAssetId = s.explore.assetId?.takeIf { mode == ComposerMediaMode.Video && s.explore.canPost }
        _uiState.update { it.copy(isPosting = true) }
        viewModelScope.launch {
            val result = repository.createReview(
                // A booking-sourced review carries the venue's real place_id; a free-text place
                // has none, so it falls back to a slug of the typed name as before.
                placeId = presetPlaceId ?: composerPlaceId(mode, placeName),
                placeName = composerPlaceName(placeName),
                body = body.trim(),
                rating = rating.takeIf { it in 1..5 },
                // Each tab posts its own media only, like the web's three payloads.
                photos = s.photoUrls.takeIf { it.isNotEmpty() && mode == ComposerMediaMode.Photo },
                link = currentLinkAttachment()?.takeIf { mode == ComposerMediaMode.Link },
                video = s.video?.takeIf { mode == ComposerMediaMode.Video },
                videoAssetId = exploreAssetId,
            )
            _uiState.update { it.copy(isPosting = false) }
            when (result) {
                is NetworkResult.Success -> {
                    // The SERVER decides whether this was published. Saving the row is not the
                    // same as publishing it, and reporting success for content the gate has just
                    // refused is the one thing this screen must never do — the web composer's
                    // comment says the same, and this is the half that was missing.
                    //
                    // 🔑 This renders the server's outcome; it does not compute one. There is no
                    // second moderation engine in the client. A null moderation means the gate is
                    // inactive, which must behave exactly as it did before the gate existed.
                    val moderation = result.data
                    if (moderation != null && !moderation.state.isPublished) {
                        _events.send(
                            ComposerEvent.Held(
                                title = moderation.title,
                                detail = moderation.detail,
                                assertsViolation = moderation.assertsViolation,
                            ),
                        )
                    } else {
                        _events.send(ComposerEvent.Posted)
                    }
                }
                is NetworkResult.Error -> {
                    logger.e(TAG, "Create review failed: ${result.error}")
                    // An Explore-video post can fail for reasons only the server's code tells apart (same 409).
                    val videoMessage = (result.error as? NetworkError.Http)?.takeIf { exploreAssetId != null }
                        ?.let { publishFailureMessageFor(it.code, it.message) }
                    _events.send(ComposerEvent.Failed(videoMessage?.let { context.getString(it) } ?: reviewErrorMessages.toPostFailureMessage(result.error)))
                }
            }
        }
    }

    /**
     * Stable per-place key from a free-text display name — byte-for-byte the web's own algorithm
     * for the identical case (`src/app/reviews/new/page.tsx`: `'community_' + placeName.trim()
     * .toLowerCase().replace(/\s+/g, '_')`). Must match exactly: this is the join key two reviews
     * of the same real-world place group under, and a divergent algorithm here would silently
     * fragment the same place into separate placeIds depending on which platform posted first.
     */
    private fun slugify(name: String): String = "community_" + name.trim().lowercase().replace(Regex("\\s+"), "_")

    /**
     * Reads each picked [uris] photo and uploads it via [ReviewsRepository.uploadReviewPhoto],
     * appending the returned Blob URL to [ReviewComposerUiState.photoUrls]. Mirrors the web's
     * upload-on-select flow. Enforces the same limits the backend does — max [MAX_PHOTOS] total
     * and [MAX_PHOTO_BYTES] per file — and validates the MIME is an image before hitting the
     * network (the server re-sniffs the bytes regardless). The byte read runs on [Dispatchers.IO]
     * since a photo-picker Uri may be backed by slow storage; blocking the main thread there
     * stalls the UI. Per-file failures are surfaced as a Toast and skip only that file.
     */
    fun onPhotosPicked(uris: List<Uri>) {
        if (uris.isEmpty() || _uiState.value.isUploadingPhoto) return
        val remaining = MAX_PHOTOS - _uiState.value.photoUrls.size
        if (remaining <= 0) {
            viewModelScope.launch {
                _events.send(ComposerEvent.Failed(context.getString(R.string.reviews_composer_photo_max, MAX_PHOTOS)))
            }
            return
        }
        val toUpload = uris.take(remaining)
        _uiState.update { it.copy(isUploadingPhoto = true) }
        viewModelScope.launch {
            for (uri in toUpload) {
                val bytes = try {
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    }
                } catch (e: Exception) {
                    logger.e(TAG, "Failed to read picked photo", e)
                    null
                }
                if (bytes == null) {
                    _events.send(ComposerEvent.Failed(context.getString(R.string.reviews_composer_photo_read_failed)))
                    continue
                }
                if (bytes.size > MAX_PHOTO_BYTES) {
                    _events.send(ComposerEvent.Failed(context.getString(R.string.reviews_composer_photo_too_large)))
                    continue
                }
                val mimeType = context.contentResolver.getType(uri)
                if (mimeType == null || !mimeType.startsWith("image/")) {
                    _events.send(ComposerEvent.Failed(context.getString(R.string.reviews_composer_photo_invalid_type)))
                    continue
                }
                when (val result = repository.uploadReviewPhoto(bytes, mimeType)) {
                    is NetworkResult.Success ->
                        _uiState.update { it.copy(photoUrls = it.photoUrls + result.data) }
                    is NetworkResult.Error -> {
                        logger.e(TAG, "Photo upload failed: ${result.error}")
                        _events.send(ComposerEvent.Failed(reviewErrorMessages.toUserMessage(result.error)))
                    }
                }
            }
            _uiState.update { it.copy(isUploadingPhoto = false) }
        }
    }

    /**
     * The Video tab — the web composer's clip lane: MP4/MOV only, ≤ [MAX_VIDEO_SIZE_MB], ≤
     * [MAX_VIDEO_DURATION_ACCEPT_SEC]; a poster frame first (best-effort, a JPEG with no EXIF), then
     * the clip itself, both through [com.tappyai.app.reviews.data.VideoUploader] (the web's
     * three-step media session, with the clip's metadata neutralised before the PUT).
     */
    fun onVideoPicked(uri: Uri) {
        if (_uiState.value.isUploadingVideo) return
        // Set NOW, not inside the coroutine: two quick picks would otherwise both pass the guard above and run two uploads.
        _uiState.update { it.copy(isUploadingVideo = true, videoProgress = 0, video = null) }
        videoPrepJob = viewModelScope.launch {
            val fail: suspend (Int) -> Unit = { res ->
                _uiState.update { it.copy(isUploadingVideo = false, videoProgress = 0, videoPreview = null, video = null) }
                _events.send(ComposerEvent.Failed(context.getString(res)))
            }
            val mime = context.contentResolver.getType(uri)
            if (mime !in VIDEO_TYPES) return@launch fail(R.string.reviews_composer_video_unsupported)
            _uiState.update { it.copy(isUploadingVideo = true, videoProgress = 0, video = null) }
            val local = withContext(Dispatchers.IO) {
                runCatching {
                    val f = java.io.File(context.cacheDir, "composer-clip-${System.currentTimeMillis()}." + (if (mime == "video/quicktime") "mov" else "mp4"))
                    context.contentResolver.openInputStream(uri)!!.use { input -> f.outputStream().use { input.copyTo(it) } }
                    f
                }.getOrNull()
            } ?: return@launch fail(R.string.reviews_composer_video_read_error)
            // The ceilings come from the server (`/api/config` → upload.*), so a server change needs no app update; the web's numbers are the fallback.
            val limits = productFlags.videoLimits.value
            val (durationSec, poster) = withContext(Dispatchers.IO) {
                val r = android.media.MediaMetadataRetriever()
                try {
                    r.setDataSource(local.absolutePath)
                    val d = r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?.div(1000.0)
                    val frame = r.getFrameAtTime(0)
                    val jpg = frame?.let { bmp ->
                        java.io.File(context.cacheDir, "composer-poster-${System.currentTimeMillis()}.jpg").also { out ->
                            out.outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, it) }
                        }
                    }
                    d to jpg
                } catch (e: Exception) {
                    null to null
                } finally {
                    r.release()
                }
            }
            if (durationSec == null) { local.delete(); poster?.delete(); return@launch fail(R.string.reviews_composer_video_read_error) }
            if (ClipCompression.durationVerdict(durationSec, limits) == ClipCompression.Verdict.TooLong) {
                local.delete(); poster?.delete()
                _uiState.update { it.copy(isUploadingVideo = false, videoProgress = 0, videoPreview = null, video = null) }
                return@launch _events.send(ComposerEvent.Failed(context.getString(R.string.reviews_composer_video_too_long, limits.maxDurationSec / 60, limits.maxDurationSec % 60)))
            }
            _uiState.update { it.copy(videoPreview = poster?.let { f -> Uri.fromFile(f).toString() }) }
            // A heavy clip (> 50 MB) is shrunk on the phone first (720p H.264/AAC); a failure or a copy that is not smaller keeps
            // the original. The server's size ceiling is then checked on the file that will actually be sent.
            val originalBytes = local.length()
            var clipFile = local
            var clipMime = mime!!
            var compressionTried = false
            // An AV1 / VP9 clip (typical of one saved from Facebook) is converted whatever its size: the server's transcoder cannot decode it.
            val pictureMime = withContext(Dispatchers.IO) { videoCompressor.videoMimeOf(local) }
            val mustConvert = ClipCompression.mustConvert(pictureMime)
            // The usage measurement (ClipCodecEvent): a closed vocabulary, best effort. A clip that needs no conversion is reported now; an AV1 / VP9 one once its outcome is known.
            fun reportCodec(outcome: ClipCodecEvent.Outcome) {
                runCatching { analytics.track(ClipCodecEvent.EVENT, ClipCodecEvent.properties(pictureMime, outcome, originalBytes)) }
            }
            if (!mustConvert) reportCodec(ClipCodecEvent.Outcome.AsIs)
            if (ClipCompression.shouldCompress(originalBytes, mustConvert)) {
                compressionTried = true
                preparingFile = local
                _uiState.update { it.copy(isCompressingVideo = true, compressProgress = 0) }
                val squeezed = try {
                    videoCompressor.compress(Uri.fromFile(local), originalBytes, mustConvert) { pct -> _uiState.update { it.copy(compressProgress = pct) } }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    local.delete()
                    preparingFile = null
                    _uiState.update { it.copy(isCompressingVideo = false, compressProgress = 0, isUploadingVideo = false, videoProgress = 0, videoPreview = null, video = null) }
                    throw e
                }
                preparingFile = null
                _uiState.update { it.copy(isCompressingVideo = false, compressProgress = 100) }
                if (squeezed != null && ClipCompression.pickUpload(originalBytes, squeezed.length(), mustConvert) == ClipCompression.Pick.Compressed) {
                    logger.i(TAG, "clip compressed fromBytes=$originalBytes toBytes=${squeezed.length()} mustConvert=$mustConvert")
                    local.delete()
                    clipFile = squeezed
                    clipMime = "video/mp4"
                    if (mustConvert) reportCodec(ClipCodecEvent.Outcome.Converted)
                } else {
                    logger.i(TAG, "clip compression skipped, original kept (bytes=$originalBytes)")
                    squeezed?.delete()
                    if (mustConvert) {
                        // The original cannot be used by the server and this phone could not convert it: say so instead of uploading a clip that would never finish.
                        reportCodec(ClipCodecEvent.Outcome.Unsupported)
                        local.delete(); poster?.delete()
                        _uiState.update { it.copy(isUploadingVideo = false, videoProgress = 0, videoPreview = null, video = null) }
                        return@launch _events.send(ComposerEvent.Failed(context.getString(R.string.reviews_composer_video_codec_unsupported)))
                    }
                }
            }
            if (ClipCompression.sizeVerdict(clipFile.length(), limits) == ClipCompression.Verdict.TooLarge) {
                clipFile.delete(); poster?.delete()
                _uiState.update { it.copy(isUploadingVideo = false, videoProgress = 0, videoPreview = null, video = null) }
                val msg = if (compressionTried) R.string.reviews_composer_video_too_large_compressed else R.string.reviews_composer_video_too_large
                return@launch _events.send(ComposerEvent.Failed(context.getString(msg, limits.maxSizeMb)))
            }
            // The Explore-video pipeline first. A 404 on its first call means the server flag is off: fall through to the
            // legacy clip upload below, byte for byte what it was before.
            if (com.tappyai.app.config.ExploreVideoRoute.decide(productFlags.exploreVideoPipeline.value, exploreUploader.knownUnavailable()) == com.tappyai.app.config.ClipPath.Pipeline) {
                pendingClip = PendingClip(clipFile, clipMime, durationSec)
                if (runExploreUpload()) return@launch
                pendingClip = null
            }
            // 1. Poster — best-effort: a clip must still upload and play without one (web does the same).
            val thumbUrl = poster?.let { f -> runCatching { videoUploader.upload("videoThumbnail", f, "image/jpeg") }.getOrNull() }
            // 2. The clip, with progress.
            val result = runCatching {
                videoUploader.upload("video", clipFile, clipMime) { pct -> _uiState.update { it.copy(videoProgress = pct) } }
            }
            clipFile.delete()
            // A cancel (leaving the screen) is not an upload failure: let it stop this job instead of showing an error.
            result.exceptionOrNull()?.let { if (it is kotlinx.coroutines.CancellationException) throw it }
            result.fold(
                onSuccess = { url ->
                    _uiState.update { it.copy(isUploadingVideo = false, videoProgress = 100, video = com.tappyai.app.reviews.data.UploadedVideo(url, thumbUrl, durationSec)) }
                },
                onFailure = { e ->
                    logger.e(TAG, "Video upload failed", e)
                    val code = (e as? com.tappyai.app.reviews.data.VideoUploadException)?.code
                    fail(if (code == "unsupported_format") R.string.reviews_composer_video_unsupported else R.string.reviews_composer_video_upload_error)
                },
            )
        }
    }

    /** The picked clip's local copy while it is being compressed (deleted if the author cancels). */
    private var preparingFile: java.io.File? = null
    private var videoPrepJob: Job? = null

    /** "Hủy" during "Đang nén clip…": stops the export, deletes the partial copy and the local copy, and returns to the empty picker. */
    fun onCancelCompress() {
        if (!_uiState.value.isCompressingVideo) return
        videoPrepJob?.cancel(); videoPrepJob = null
        preparingFile?.delete(); preparingFile = null
        _uiState.update { it.copy(isCompressingVideo = false, compressProgress = 0, isUploadingVideo = false, videoProgress = 0, videoPreview = null, video = null) }
    }

    fun onRemoveVideo() {
        if (_uiState.value.isUploadingVideo) return
        pollJob?.cancel(); pollJob = null
        pendingClip?.file?.delete(); pendingClip = null
        _uiState.update { it.copy(video = null, videoPreview = null, videoProgress = 0, explore = ExploreVideoUi()) }
    }

    // ---- Explore video (server-side pipeline) -------------------------------------------------------

    /** The local copy of the picked clip, kept while an upload may still be retried (consent given, network back). */
    private data class PendingClip(val file: java.io.File, val mime: String, val durationSec: Double)

    private var pendingClip: PendingClip? = null
    private var pollJob: Job? = null

    /**
     * create → PUT → complete, then polling. Returns false ONLY when the server said 404 (feature off) so the caller uses the
     * legacy path; true when the new flow took over (success, consent dialog or an error shown to the author).
     */
    private suspend fun runExploreUpload(): Boolean {
        val clip = pendingClip ?: return true
        _uiState.update { it.copy(isUploadingVideo = true, videoProgress = 0, explore = ExploreVideoUi(durationMs = (clip.durationSec * 1000).toLong())) }
        val result = exploreUploader.upload(clip.file, clip.mime) { pct -> _uiState.update { it.copy(videoProgress = pct) } }
        when (result) {
            is UploadResult.NotAvailable -> return false
            is UploadResult.NeedsConsent -> _uiState.update { it.copy(isUploadingVideo = false, explore = it.explore.copy(needsConsent = true)) }
            is UploadResult.Failed -> {
                // AiConsentRefused keeps the clip too: the author can answer the AI consent sheet and the same file goes again.
                if (result.failure.retry != UploadFailure.Retry.Again && result.failure != UploadFailure.AiConsentRefused) { clip.file.delete(); pendingClip = null }
                _uiState.update { it.copy(isUploadingVideo = false, explore = it.explore.copy(failure = result.failure)) }
            }
            is UploadResult.Uploaded -> {
                clip.file.delete(); pendingClip = null
                _uiState.update { it.copy(isUploadingVideo = false, videoProgress = 100, explore = it.explore.copy(assetId = result.assetId, state = result.state)) }
                startPolling()
            }
        }
        return true
    }

    /** (Re)starts polling the picked video's status while it is still being worked on. Cancelled by [stopPolling]. */
    fun startPolling() {
        val e = _uiState.value.explore
        val id = e.assetId ?: return
        if (pollJob?.isActive == true || !shouldKeepPolling(e.state) || e.failure != null) return
        _uiState.update { it.copy(explore = it.explore.copy(timedOut = false)) }
        pollJob = viewModelScope.launch {
            when (val r = exploreUploader.poll(id, e.state) { s -> _uiState.update { it.copy(explore = it.explore.copy(state = s)) } }) {
                is PollResult.Settled -> _uiState.update { it.copy(explore = it.explore.copy(state = r.state)) }
                is PollResult.TimedOut -> _uiState.update { it.copy(explore = it.explore.copy(timedOut = true)) }
                is PollResult.Failed -> _uiState.update { it.copy(explore = it.explore.copy(failure = r.failure)) }
            }
        }
    }

    /** The screen left (or went to the background): stop polling; [startPolling] resumes when it is back. */
    fun stopPolling() { pollJob?.cancel(); pollJob = null }

    override fun onCleared() {
        pollJob?.cancel()
        videoPrepJob?.cancel()
        preparingFile?.delete()
        pendingClip?.file?.delete()
        super.onCleared()
    }

    /** "Thử lại" after a retryable failure: the same file, a NEW idempotency key (the uploader makes one per attempt). */
    fun onRetryExploreUpload() {
        if (_uiState.value.isUploadingVideo) return
        val clip = pendingClip
        if (clip == null) { // nothing to resend: a polling failure — just poll again
            _uiState.update { it.copy(explore = it.explore.copy(failure = null)) }
            startPolling()
            return
        }
        viewModelScope.launch { runExploreUpload() }
    }

    /** "Đồng ý" in the clip-conditions dialog: record it (`POST /api/video/consent`), then upload again with a new key. */
    fun onVideoConsentAccepted() {
        val clip = pendingClip ?: return
        _uiState.update { it.copy(isUploadingVideo = true, explore = it.explore.copy(needsConsent = false)) }
        viewModelScope.launch {
            val ok = try { exploreRemote.acceptVideoConsent(VIDEO_CONSENT_VERSION).ok } catch (e: IOException) { false }
            if (!ok) {
                _uiState.update { it.copy(isUploadingVideo = false, explore = it.explore.copy(failure = UploadFailure.Generic)) }
                return@launch
            }
            if (!runExploreUpload()) {
                // The feature went off between the two calls: behave as if it never existed — legacy upload cannot resume here, so ask to pick again.
                clip.file.delete(); pendingClip = null
                _uiState.update { it.copy(isUploadingVideo = false, explore = ExploreVideoUi(failure = UploadFailure.Unavailable)) }
            }
        }
    }

    /** "Không đồng ý": nothing is recorded and nothing is posted; the author can still watch everything. */
    fun onVideoConsentDeclined() {
        pendingClip?.file?.delete(); pendingClip = null
        _uiState.update { it.copy(videoPreview = null, isUploadingVideo = false, explore = ExploreVideoUi(failure = UploadFailure.ConsentDeclined)) }
    }

    /** Drops one already-uploaded photo from the draft (removes its URL; no server call needed). */
    fun onRemovePhoto(url: String) {
        _uiState.update { it.copy(photoUrls = it.photoUrls - url) }
    }

    /**
     * Handles every keystroke in the Link tab's URL field. Detects the provider like the web's
     * `detectSource`, then derives the YouTube poster from the video id with no network call.
     * An unrecognized URL leaves [ReviewComposerUiState.linkSourceType] null, which is what stops
     * the post — see [currentLinkAttachment].
     */
    fun onLinkUrlChanged(url: String) {
        val trimmed = url.trim()
        val source = detectSource(trimmed)
        _uiState.update {
            it.copy(linkUrl = url, linkSourceType = source, linkThumbnailUrl = null, isFetchingLinkMeta = false)
        }
        if (source == "youtube") {
            extractYoutubeId(trimmed)?.let { id ->
                // `hqdefault` mirrors the web's `youTubeThumbnail` (src/lib/links/platforms.ts): it
                // exists for EVERY public video, while `maxresdefault` 404s for many videos and most
                // Shorts — and nothing here would notice, since the poster is never fetched.
                _uiState.update { it.copy(linkThumbnailUrl = "https://i.ytimg.com/vi/$id/hqdefault.jpg") }
            }
        }
    }

    /** The current Link tab state as a [LinkAttachment], or null if no recognized URL is entered. */
    private fun currentLinkAttachment(): LinkAttachment? {
        val s = _uiState.value
        val type = s.linkSourceType ?: return null
        val u = s.linkUrl.trim().ifEmpty { return null }
        return LinkAttachment(sourceType = type, sourceUrl = u, thumbnailUrl = s.linkThumbnailUrl)
    }

    /**
     * Provider detection — mirrors the web's `detectSource` (src/lib/links/platforms.ts), including
     * its structure: a URL matcher per provider, intersected with the backend-owned list in
     * [supportedLinkProviders]. A provider is offered only when this client can parse it AND the
     * backend accepts it, so the composer can never attach something the backend will not serve.
     *
     * Returning null is what blocks the post: [currentLinkAttachment] yields no attachment, so the
     * review is never created with an unsupported source.
     */
    private fun detectSource(url: String): String? {
        val provider = LINK_MATCHERS.entries.firstOrNull { (_, matches) -> matches(url) }?.key
        return provider?.takeIf { it in supportedLinkProviders }
    }

    /** YouTube id extraction — mirrors the web's `extractYoutubeId` regex. */
    private fun extractYoutubeId(url: String): String? =
        Regex("(?:youtube\\.com/watch\\?v=|youtu\\.be/)([^&?/]+)").find(url)?.groupValues?.getOrNull(1)

    companion object {
        private const val TAG = "ReviewComposerViewModel"
        /** Web MAX_VIDEO_SIZE_MB / MAX_VIDEO_DURATION_ACCEPT_SEC (src/lib/config/product.ts); MP4/MOV only (F-102). */
        const val MAX_VIDEO_SIZE_MB = 150
        const val MAX_VIDEO_DURATION_ACCEPT_SEC = 305
        val VIDEO_TYPES = setOf("video/mp4", "video/quicktime")

        /**
         * The V1 backend contract (`LINK_VIDEO_PROVIDERS`), used until `GET /api/config` answers.
         * A default is required because the composer may be opened offline; it matches the backend
         * so the offline behaviour is the correct behaviour rather than a guess.
         */
        private val DEFAULT_LINK_PROVIDERS = setOf("youtube")

        /**
         * URL matchers for the providers this client can parse, mirroring the web's `MATCHERS`
         * (src/lib/links/platforms.ts). Being listed here is NOT permission to use a provider —
         * [detectSource] intersects these with the backend's list. Re-enabling a provider is a
         * coordinated change: its id in the backend's LINK_VIDEO_PROVIDERS, a resolver branch
         * server-side, and a matcher here.
         */
        private val LINK_MATCHERS: Map<String, (String) -> Boolean> = mapOf(
            "youtube" to { u: String -> isYoutubeUrl(u) },
        )

        /**
         * A YouTube address by its REAL host (web 03/12: the server now accepts source_url only on the provider's own host). The old test
         * `contains("youtube.com")` let `https://evil.com/?youtube.com` and `https://youtube.com.evil.com/` through the composer.
         */
        internal fun isYoutubeUrl(raw: String): Boolean {
            val u = runCatching { java.net.URI(raw.trim()) }.getOrNull() ?: return false
            if (u.scheme?.lowercase() !in setOf("https", "http") || u.rawUserInfo != null) return false
            val host = u.host?.lowercase()?.removePrefix("www.") ?: return false
            return host == "youtube.com" || host == "m.youtube.com" || host == "music.youtube.com" || host == "youtu.be"
        }
        // Matches the web's MAX_PHOTOS_PER_REVIEW (src/lib/config/product.ts) and the backend's
        // photos.slice(0, 6) cap; and the per-file limit the upload route enforces.
        //
        // Both numbers are served by GET /api/config as `upload.maxPhotosPerReview` and
        // `upload.maxPhotoSizeMb` (the size one was added in the Phase 7 RC pass — until then no
        // client could read it, which is how three platforms came to carry the same literal).
        // These stay as the offline fallback; binary megabytes, the same convention web uses.
        const val MAX_PHOTOS = 6
        const val MAX_PHOTO_SIZE_MB = 5
        const val MAX_PHOTO_BYTES = MAX_PHOTO_SIZE_MB * 1024 * 1024
    }
}
