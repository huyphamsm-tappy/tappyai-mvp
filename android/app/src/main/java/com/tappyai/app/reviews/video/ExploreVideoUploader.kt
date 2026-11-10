package com.tappyai.app.reviews.video

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import java.io.File
import java.io.IOException

/** The version of the clip-conditions text the server currently accepts (`GET /api/video/consent` gives version 1). */
const val VIDEO_CONSENT_VERSION = 1

/** How the three-step upload ended. */
sealed interface UploadResult {
    /** Bytes are on the server and the video is on its way: poll [assetId] from [state]. */
    data class Uploaded(val assetId: String, val state: ExploreVideoState?) : UploadResult

    /** The first call answered 404: the feature is off on the server. Use the legacy clip upload, unchanged. */
    data object NotAvailable : UploadResult

    /**
     * 403 `video_consent_required`: show the clip-conditions dialog, record it (`POST /api/video/consent`), then upload again
     * with a NEW key. (403 `ai_consent_required` is a DIFFERENT gate: [UploadFailure.AiConsentRefused], never this dialog.)
     */
    data object NeedsConsent : UploadResult
    data class Failed(val failure: UploadFailure) : UploadResult
}

/** How polling ended. */
sealed interface PollResult {
    data class Settled(val state: ExploreVideoState?) : PollResult

    /** About ten minutes without a verdict: "still processing — check back later". */
    data object TimedOut : PollResult
    data class Failed(val failure: UploadFailure) : PollResult
}

/**
 * Remembers for a while that the server answered 404 (feature off) so the composer does not make a pointless call for
 * every clip; after [ttlMs] it asks again (the flag may have been turned on). Pure: the clock is passed in.
 */
class CapabilityGate(private val ttlMs: Long = 10 * 60_000L) {
    private var offUntil = 0L
    fun isKnownOff(nowMs: Long): Boolean = nowMs < offUntil
    fun markOff(nowMs: Long) { offUntil = nowMs + ttlMs }
    fun markOn() { offUntil = 0L }
}

/**
 * Contract §2 as one function: create (NEW idempotency key every attempt) → PUT the bytes → complete → (caller polls).
 *
 * The clip's identifying metadata is stripped BEFORE the PUT ([neutralize], [com.tappyai.app.reviews.data.ClipMetadata] in
 * production) — the server refuses the upload at `complete` otherwise. No app auth header ever goes to the storage host
 * (that is the shared client's host-scoped interceptors, exercised by [ExploreVideoRemote.putBytes]).
 */
class ExploreVideoUploader(
    private val remote: ExploreVideoRemote,
    private val neutralize: (File) -> Unit,
    private val newKey: () -> String = ::newIdempotencyKey,
    private val sleep: suspend (Long) -> Unit = { delay(it) },
    private val gate: CapabilityGate = CapabilityGate(),
    private val nowMs: () -> Long = System::currentTimeMillis,
) {
    /** True when the server recently answered 404 — the caller goes straight to the legacy path. */
    fun knownUnavailable(): Boolean = gate.isKnownOff(nowMs())

    suspend fun upload(file: File, contentType: String, onProgress: (Int) -> Unit = {}): UploadResult {
        if (!isAcceptedVideoType(contentType)) return UploadResult.Failed(UploadFailure.UnsupportedFormat)
        return try {
            neutralize(file)
            val created = remote.createUpload(newKey(), contentType, file.length())
            when {
                created.status == 404 -> { gate.markOff(nowMs()); return UploadResult.NotAvailable }
                created.status == 403 && created.code == "video_consent_required" -> return UploadResult.NeedsConsent
                !created.ok -> return UploadResult.Failed(uploadFailureFor(UploadStep.Create, created.status, created.code))
            }
            gate.markOn()
            val upload = parseCreatedUpload(created) ?: return UploadResult.Failed(UploadFailure.Generic)
            // Past the upload step already (`reused`): nothing to send, the video just needs polling.
            val uploadUrl = upload.uploadUrl ?: return UploadResult.Uploaded(upload.assetId, upload.state)

            val putStatus = remote.putBytes(uploadUrl, file, upload.contentType ?: contentType, onProgress)
            if (putStatus !in 200..299) return UploadResult.Failed(uploadFailureFor(UploadStep.Put, putStatus, null))

            completeWithRetry(upload.assetId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            UploadResult.Failed(UploadFailure.Network)
        }
    }

    private suspend fun completeWithRetry(assetId: String): UploadResult {
        var attempt = 0
        while (true) {
            val r = remote.completeUpload(assetId)
            if (r.ok) {
                val state = parseState(r)
                return UploadResult.Uploaded(assetId, state)
            }
            if (isTransientComplete(r.status, r.code) && attempt < COMPLETE_RETRIES) {
                attempt++
                sleep(COMPLETE_RETRY_DELAY_MS)
                continue
            }
            return UploadResult.Failed(uploadFailureFor(UploadStep.Complete, r.status, r.code))
        }
    }

    /**
     * Polls `GET /api/video/uploads/{id}` until the video leaves "still working" (the poll is also what pushes the video one
     * step on the server). Cancel the calling coroutine to stop (the screen left); a few transient errors are tolerated.
     * [onState] is told every state seen.
     */
    suspend fun poll(assetId: String, from: ExploreVideoState?, onState: (ExploreVideoState?) -> Unit): PollResult {
        var state = from
        var failures = 0
        var attempt = 0
        while (shouldKeepPolling(state)) {
            if (attempt >= MAX_POLL_ATTEMPTS) return PollResult.TimedOut
            sleep(pollDelayMs(attempt))
            attempt++
            try {
                val r = remote.uploadStatus(assetId)
                if (r.ok) {
                    failures = 0
                    state = parseState(r)
                    onState(state)
                } else if (r.status == 401 || r.status == 404) {
                    return PollResult.Failed(uploadFailureFor(UploadStep.Poll, r.status, r.code))
                } else if (++failures >= MAX_POLL_FAILURES) {
                    return PollResult.Failed(uploadFailureFor(UploadStep.Poll, r.status, r.code))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                if (++failures >= MAX_POLL_FAILURES) return PollResult.Failed(UploadFailure.Network)
            }
        }
        return PollResult.Settled(state)
    }

    companion object {
        const val COMPLETE_RETRIES = 3
        const val COMPLETE_RETRY_DELAY_MS = 1_500L
        const val MAX_POLL_FAILURES = 5
    }
}
