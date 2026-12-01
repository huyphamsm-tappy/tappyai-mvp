package com.tappyai.app.config

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import retrofit2.Retrofit
import retrofit2.http.GET
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The server-owned product flags of `GET /api/config` (`flags` block) that change what Android
 * shows. Today: `publicShare` — the web's SHOW_PUBLIC_SHARE, which hides the "public link" share row.
 *
 * FAIL-CLOSED: every flag reads `false` until the server says otherwise, and stays `false` when the
 * config cannot be fetched — a switched-off sharing control must never reappear because a request
 * failed.
 */
@Serializable
data class ProductFlagsDto(val flags: FlagsDto = FlagsDto(), val upload: UploadLimitsDto = UploadLimitsDto())

/** `/api/config` → `upload`: the clip ceilings the server applies (MAX_VIDEO_SIZE_MB, MAX_VIDEO_DURATION_ACCEPT_SEC). Absent = the built-in defaults. */
@Serializable
data class UploadLimitsDto(val maxVideoSizeMb: Int? = null, val maxVideoDurationAcceptSec: Int? = null)

/** What the composer checks a picked clip against before any byte leaves the phone. */
data class VideoLimits(val maxSizeMb: Int = DEFAULT_MAX_SIZE_MB, val maxDurationSec: Int = DEFAULT_MAX_DURATION_ACCEPT_SEC) {
    companion object {
        const val DEFAULT_MAX_SIZE_MB = 150
        const val DEFAULT_MAX_DURATION_ACCEPT_SEC = 305

        /** A missing, zero or negative value keeps the default: a broken config must never make every clip "too big". */
        fun from(dto: UploadLimitsDto?): VideoLimits = VideoLimits(
            maxSizeMb = dto?.maxVideoSizeMb?.takeIf { it > 0 } ?: DEFAULT_MAX_SIZE_MB,
            maxDurationSec = dto?.maxVideoDurationAcceptSec?.takeIf { it > 0 } ?: DEFAULT_MAX_DURATION_ACCEPT_SEC,
        )
    }
}

@Serializable
data class FlagsDto(
    val publicShare: Boolean = false,
    /** The web's `subscriptionsEnabled()`: plans are on sale. Off, there is no Pro to point to. */
    val subscriptions: Boolean = false,
    /**
     * Google Play purchases are verified by the server (`POST /api/iap/google` exists and is on). NOT served by the
     * web yet; absent or false = the buy buttons stay off (prices may still show). Fail-closed.
     */
    val googlePlayPurchases: Boolean = false,
    /**
     * Minimum app version (number = versionCode, "1.0.2" = versionName). NOT served by the web yet
     * (it has `iosMinVersion` only); read when present, fail-open when absent. See [MinimumVersion].
     */
    val androidMinVersion: JsonElement? = null,
    /**
     * Web `flags.exploreVideoPipeline` (EXPLORE_VIDEO_PIPELINE_ENABLED): the server-side clip pipeline
     * (`/api/video/uploads`) is on. null = the field is absent: the app keeps probing with the 404 on the first call.
     */
    val exploreVideoPipeline: Boolean? = null,
)

/** Which clip path the composer takes, decided from the server flag and the "404 a moment ago" memory. Pure. */
enum class ClipPath { Pipeline, Legacy }

object ExploreVideoRoute {
    /**
     * @param flag `flags.exploreVideoPipeline`: true = pipeline, false = legacy straight away (no call to `/api/video/uploads`),
     *   null (absent / config unreadable) = the old probe: pipeline unless a 404 was seen recently ([knownOff]).
     */
    fun decide(flag: Boolean?, knownOff: Boolean): ClipPath = when (flag) {
        false -> ClipPath.Legacy
        true -> ClipPath.Pipeline
        null -> if (knownOff) ClipPath.Legacy else ClipPath.Pipeline
    }
}

interface ProductFlagsApi {
    @GET("api/config")
    suspend fun getConfig(): ProductFlagsDto
}

@Singleton
class ProductFlagsRepository @Inject constructor(retrofit: Retrofit) {
    private val api = retrofit.create(ProductFlagsApi::class.java)
    private val _publicShare = MutableStateFlow(false)
    val publicShare: StateFlow<Boolean> = _publicShare.asStateFlow()
    private val _subscriptions = MutableStateFlow(false)
    val subscriptions: StateFlow<Boolean> = _subscriptions.asStateFlow()
    private val _videoLimits = MutableStateFlow(VideoLimits())

    /** The server's clip ceilings (`upload.maxVideoSizeMb` / `maxVideoDurationAcceptSec`); the web's current numbers until the config is read. */
    val videoLimits: StateFlow<VideoLimits> = _videoLimits.asStateFlow()
    private val _googlePlayPurchases = MutableStateFlow(false)

    /** `flags.googlePlayPurchases`: the server can verify a Google Play purchase. Closed until the server says so. */
    val googlePlayPurchases: StateFlow<Boolean> = _googlePlayPurchases.asStateFlow()
    private val _androidMinVersion = MutableStateFlow<String?>(null)

    /** The server's minimum app version, or null while it is absent/unreadable (nobody is blocked). */
    val androidMinVersion: StateFlow<String?> = _androidMinVersion.asStateFlow()

    private val _exploreVideoPipeline = MutableStateFlow<Boolean?>(null)

    /** `flags.exploreVideoPipeline`; null while absent/unreadable (the composer then probes with the 404 as before). */
    val exploreVideoPipeline: StateFlow<Boolean?> = _exploreVideoPipeline.asStateFlow()

    /** Re-reads the flags; a failure keeps the last known (initially closed) values. */
    suspend fun refresh() {
        runCatching { api.getConfig() }.onSuccess {
            _videoLimits.value = VideoLimits.from(it.upload)
            _publicShare.value = it.flags.publicShare
            _subscriptions.value = it.flags.subscriptions
            _googlePlayPurchases.value = it.flags.googlePlayPurchases
            _androidMinVersion.value = MinimumVersion.readRaw(it.flags.androidMinVersion)
            _exploreVideoPipeline.value = it.flags.exploreVideoPipeline
        }
    }
}
