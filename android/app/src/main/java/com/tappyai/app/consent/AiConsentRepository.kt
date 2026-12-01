package com.tappyai.app.consent

import com.tappyai.core.datastore.PreferencesDataSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

internal interface AiConsentApi {
    /** `{granted, version, decision?}` -> `{ok:true, version}`; 400 on a version other than the current one, 401/403 without an account. */
    @POST("api/ai-consent")
    suspend fun record(@Body body: RequestBody): Response<ResponseBody>

    /** `{state, granted, decision, version, currentVersion}`; 401/403 for a visitor, 404 on a server without the route. */
    @GET("api/ai-consent")
    suspend fun read(): Response<ResponseBody>
}

/**
 * Sends the person's answer to the server and remembers it on this device. The answer is stored ONLY after the server accepted it:
 * a "yes" the server never heard would leave the next request refused again, with the app believing it had been allowed.
 */
@Singleton
class AiConsentRepository @Inject constructor(
    retrofit: Retrofit,
    private val preferences: PreferencesDataSource,
) {
    private val api = retrofit.create(AiConsentApi::class.java)

    /** The stored answer as a state (an answer to an older disclosure counts as undecided). */
    val state: Flow<AiConsentState> = preferences.getString(KEY).map { aiConsentStateOf(decodeAiConsentRecord(it)) }

    suspend fun currentState(): AiConsentState = state.first()

    private val _server = MutableStateFlow<AiConsentState?>(null)

    /** The server's own state (`GET /api/ai-consent`), or null until it was read / when it cannot be (visitor 401/403, offline, old server). */
    val serverState: StateFlow<AiConsentState?> = _server.asStateFlow()

    /**
     * The disclosure version the server enforces now (`currentVersion`), or null until read. Informational only: the answer the app
     * POSTs is always for [AI_CONSENT_VERSION], the text this build shows - never a version whose text the person has not seen.
     */
    @Volatile
    var serverVersion: Int? = null
        private set

    /** The account changed (iOS c662e4a): what the server said about the PREVIOUS account is dropped (the device's own answer stays). */
    fun clearAccountData() {
        _server.value = null
        serverVersion = null
    }

    /** Reads the account's state; any failure keeps what was known (the Settings row then shows the device's answer). */
    suspend fun refresh() {
        try {
            val r = api.read()
            if (!r.isSuccessful) { if (r.code() == 401 || r.code() == 403) _server.value = null; return }
            val parsed = parseServerAiConsent(r.body()?.string()) ?: return
            _server.value = parsed.state
            serverVersion = parsed.currentVersion
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
    }

    /** @return true when the server accepted [granted] (and it is now stored); false on any failure (nothing stored). */
    suspend fun submit(granted: Boolean, withdrawing: Boolean = false, nowMs: Long = System.currentTimeMillis()): Boolean {
        val ok = try {
            api.record(aiConsentBody(granted, withdrawing).toRequestBody("application/json".toMediaType())).isSuccessful
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
        if (ok) {
            preferences.setString(KEY, AiConsentRecord(AI_CONSENT_VERSION, granted, decisionFor(granted, withdrawing), nowMs).encode())
            // The server now holds this answer (and marks the account as having used a native app): the row follows it.
            _server.value = if (granted) AiConsentState.Granted else if (withdrawing) AiConsentState.Withdrawn else AiConsentState.Refused
        }
        return ok
    }

    companion object {
        const val KEY = "ai_data_consent_record"
    }
}
