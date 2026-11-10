package com.tappyai.app.reviews.video

import androidx.annotation.StringRes
import com.tappyai.app.R

/**
 * Why an Explore-video upload stopped, as the AUTHOR should hear it (Vietnamese/English strings; never the raw
 * server text, never a bucket/object/job name — the server sends none and the app shows none).
 *
 * [retry] tells the screen what the "Thử lại" button may do:
 *  - [Retry.Again]   the same file may simply be sent again (always with a NEW idempotency key);
 *  - [Retry.PickNew] the clip itself is the problem (too long, unreadable…): choose another one;
 *  - [Retry.None]    nothing to retry (sign in again, wait for the feature).
 */
enum class UploadFailure(@StringRes val message: Int, val retry: Retry) {
    TooLarge(R.string.explore_video_err_too_large, Retry.PickNew),
    UnsupportedFormat(R.string.explore_video_err_unsupported, Retry.PickNew),
    AgeRequired(R.string.explore_video_err_age, Retry.None),
    ConsentDeclined(R.string.explore_video_err_consent_declined, Retry.None),

    /** 403 `ai_consent_required`: an account that declined AI processing on iOS. Accepting the clip conditions cannot lift it: only an error is shown. */
    AiConsentRefused(R.string.explore_video_err_ai_consent, Retry.None),
    SessionExpired(R.string.explore_video_err_session, Retry.None),
    AssetFailed(R.string.explore_video_err_asset_failed, Retry.Again),
    RateLimited(R.string.explore_video_err_rate_limited, Retry.Again),
    Unavailable(R.string.explore_video_err_unavailable, Retry.Again),
    Server(R.string.explore_video_err_server, Retry.Again),
    Network(R.string.explore_video_err_network, Retry.Again),
    PutFailed(R.string.explore_video_err_put_failed, Retry.Again),
    UploadIncomplete(R.string.explore_video_err_incomplete, Retry.Again),
    Unreadable(R.string.explore_video_err_unreadable, Retry.PickNew),
    TooLong(R.string.explore_video_err_too_long, Retry.PickNew),
    IdentifyingMetadata(R.string.explore_video_err_metadata, Retry.PickNew),
    NotFound(R.string.explore_video_err_not_found, Retry.Again),
    Generic(R.string.explore_video_err_generic, Retry.Again),
    ;

    enum class Retry { Again, PickNew, None }
}

/** Which of the upload's steps produced an HTTP answer. */
enum class UploadStep { Create, Put, Complete, Poll }

/**
 * Contract §2 error table, in one place. [code] is the server's `error` field. `video_consent_required` is NOT mapped
 * here: it is a request for consent, handled by the flow before this is reached. `ai_consent_required` IS mapped
 * (a different gate whose refusal is final).
 */
fun uploadFailureFor(step: UploadStep, status: Int, code: String?): UploadFailure = when (step) {
    UploadStep.Create -> when {
        status == 400 && code == "invalid_idempotency_key" -> UploadFailure.Generic
        status == 413 -> UploadFailure.TooLarge
        status == 415 -> UploadFailure.UnsupportedFormat
        status == 401 -> UploadFailure.SessionExpired
        status == 403 && code == "ai_consent_required" -> UploadFailure.AiConsentRefused
        status == 403 -> UploadFailure.AgeRequired
        status == 409 -> UploadFailure.AssetFailed // asset_failed / asset_deleted: start over with a new key
        status == 429 -> UploadFailure.RateLimited
        status == 503 -> UploadFailure.Unavailable // video_unavailable
        status in 500..599 -> UploadFailure.Server
        else -> UploadFailure.Generic
    }
    UploadStep.Put -> UploadFailure.PutFailed
    UploadStep.Complete -> when {
        status == 401 -> UploadFailure.SessionExpired
        status == 404 -> UploadFailure.NotFound
        status == 422 && code == "upload_incomplete" -> UploadFailure.UploadIncomplete
        status == 422 && code == "unreadable_video" -> UploadFailure.Unreadable
        status == 422 && code == "video_too_long" -> UploadFailure.TooLong
        status == 422 && (code == "identifying_metadata") -> UploadFailure.IdentifyingMetadata
        status == 422 && code == "unsupported_format" -> UploadFailure.UnsupportedFormat
        status == 502 || code == "storage_unavailable" -> UploadFailure.UploadIncomplete
        status == 429 -> UploadFailure.RateLimited
        status == 503 -> UploadFailure.Unavailable
        status in 500..599 -> UploadFailure.Server
        else -> UploadFailure.Generic
    }
    UploadStep.Poll -> when {
        status == 401 -> UploadFailure.SessionExpired
        status == 404 -> UploadFailure.NotFound
        else -> UploadFailure.Server
    }
}

/** `complete` may be retried by the flow itself (the bytes are there but not yet visible / storage hiccup). */
fun isTransientComplete(status: Int, code: String?): Boolean =
    (status == 422 && code == "upload_incomplete") || status == 502 || code == "storage_unavailable"

/** Why a download could not be produced (contract §4). */
enum class DownloadFailure(@StringRes val message: Int) {
    NotReady(R.string.explore_video_dl_err_not_ready),
    OverlayInvalid(R.string.explore_video_dl_err_overlay_invalid),
    UnsupportedGlyph(R.string.explore_video_dl_err_glyph),
    Unavailable(R.string.explore_video_dl_err_unavailable),
    NotFound(R.string.explore_video_dl_err_not_found),
    SessionExpired(R.string.explore_video_err_session),
    Network(R.string.explore_video_err_network),
    SaveFailed(R.string.explore_video_dl_err_save),
    RenderFailed(R.string.explore_video_dl_err_render),
}

fun downloadFailureFor(status: Int, code: String?): DownloadFailure = when {
    status == 401 -> DownloadFailure.SessionExpired
    status == 404 -> DownloadFailure.NotFound
    status == 409 -> DownloadFailure.NotReady
    status == 422 && code == "unsupported_glyph" -> DownloadFailure.UnsupportedGlyph
    status == 422 -> DownloadFailure.OverlayInvalid // overlay_invalid
    status in 500..599 -> DownloadFailure.Unavailable
    else -> DownloadFailure.RenderFailed
}

/** A render that finished as `failed`: its `code` says why (`unsupported_glyph` = the font cannot draw some character). */
fun downloadFailureForRender(code: String?): DownloadFailure =
    if (code == "unsupported_glyph") DownloadFailure.UnsupportedGlyph else DownloadFailure.RenderFailed

/**
 * What `POST /api/reviews` with a `videoAssetId` can answer beyond its ordinary errors (contract §5). The status is
 * ambiguous on its own (409 is also `already_reviewed`), so [code] — the server's `error` — decides first.
 * Returns null for an answer that is not about the video (the caller falls back to the ordinary post messages).
 */
@StringRes
fun publishFailureMessageFor(status: Int, code: String?): Int? = when {
    code == "video_not_found" || (status == 404 && code == null) -> R.string.explore_video_pub_err_not_found
    code == "video_not_ready" -> R.string.explore_video_pub_err_not_ready
    code == "video_in_use" -> R.string.explore_video_pub_err_in_use
    code == "video_promoting" -> R.string.explore_video_pub_err_promoting
    code == "video_unavailable" -> R.string.explore_video_pub_err_unavailable
    code == "invalid_video" -> R.string.explore_video_pub_err_not_found
    else -> null
}
