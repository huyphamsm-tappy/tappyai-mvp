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
data class ProductFlagsDto(val flags: FlagsDto = FlagsDto())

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
)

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
    private val _googlePlayPurchases = MutableStateFlow(false)

    /** `flags.googlePlayPurchases`: the server can verify a Google Play purchase. Closed until the server says so. */
    val googlePlayPurchases: StateFlow<Boolean> = _googlePlayPurchases.asStateFlow()
    private val _androidMinVersion = MutableStateFlow<String?>(null)

    /** The server's minimum app version, or null while it is absent/unreadable (nobody is blocked). */
    val androidMinVersion: StateFlow<String?> = _androidMinVersion.asStateFlow()

    /** Re-reads the flags; a failure keeps the last known (initially closed) values. */
    suspend fun refresh() {
        runCatching { api.getConfig() }.onSuccess {
            _publicShare.value = it.flags.publicShare
            _subscriptions.value = it.flags.subscriptions
            _googlePlayPurchases.value = it.flags.googlePlayPurchases
            _androidMinVersion.value = MinimumVersion.readRaw(it.flags.androidMinVersion)
        }
    }
}
