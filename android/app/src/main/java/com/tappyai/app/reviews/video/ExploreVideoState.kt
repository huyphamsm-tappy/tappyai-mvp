package com.tappyai.app.reviews.video

import androidx.annotation.StringRes
import com.tappyai.app.R

/**
 * The server's lifecycle of one Explore video (contract §1):
 * `draft → uploading → uploaded → processing → moderating → ready | review_required | rejected → published`,
 * plus `failed` and `deleted`. The app NEVER derives a moderation outcome itself — it only maps what the
 * server says to what the author sees ([phaseOf]).
 */
enum class ExploreVideoState(val wire: String) {
    Draft("draft"),
    Uploading("uploading"),
    Uploaded("uploaded"),
    Processing("processing"),
    Moderating("moderating"),
    Ready("ready"),
    ReviewRequired("review_required"),
    Rejected("rejected"),
    Published("published"),
    Failed("failed"),
    Deleted("deleted"),
    ;

    companion object {
        /** Null for a state this build does not know (a newer server) — callers treat it as "still working". */
        fun fromWire(value: String?): ExploreVideoState? = entries.firstOrNull { it.wire == value }
    }
}

/** What the author sees (contract §1): four words plus the neutral failure. */
enum class VideoPhase(@StringRes val label: Int) {
    /** uploading / uploaded / processing / moderating (and any state we do not know). */
    Processing(R.string.explore_video_phase_processing),
    PendingReview(R.string.explore_video_phase_pending_review),
    Ready(R.string.explore_video_phase_ready),
    Published(R.string.explore_video_phase_published),

    /** rejected / failed / deleted — one neutral message; the author may start a NEW clip with a NEW key. */
    Rejected(R.string.explore_video_phase_rejected),
}

fun phaseOf(state: ExploreVideoState?): VideoPhase = when (state) {
    null,
    ExploreVideoState.Draft,
    ExploreVideoState.Uploading,
    ExploreVideoState.Uploaded,
    ExploreVideoState.Processing,
    ExploreVideoState.Moderating,
    -> VideoPhase.Processing
    ExploreVideoState.ReviewRequired -> VideoPhase.PendingReview
    ExploreVideoState.Ready -> VideoPhase.Ready
    ExploreVideoState.Published -> VideoPhase.Published
    ExploreVideoState.Rejected, ExploreVideoState.Failed, ExploreVideoState.Deleted -> VideoPhase.Rejected
}

/** Polling goes on only while the video is still being worked on. */
fun shouldKeepPolling(state: ExploreVideoState?): Boolean = phaseOf(state) == VideoPhase.Processing

/** Only a `ready` video may be posted (a published one is already a post). */
fun canPublish(state: ExploreVideoState?): Boolean = state == ExploreVideoState.Ready

/** Download and the text editor's "save" need an approved video (`ready` or `published`). */
fun isApproved(state: ExploreVideoState?): Boolean = state == ExploreVideoState.Ready || state == ExploreVideoState.Published

/**
 * Seconds between two status polls: the poll itself pushes the video one step on the server, so it starts
 * brisk and backs off (2 s ×10, then 4 s ×10, then 8 s).
 */
fun pollDelayMs(attempt: Int): Long = when {
    attempt < 10 -> 2_000L
    attempt < 20 -> 4_000L
    else -> 8_000L
}

/** Upper bound on one polling session (about ten minutes); afterwards the UI says "still processing, check back later". */
const val MAX_POLL_ATTEMPTS = 90
