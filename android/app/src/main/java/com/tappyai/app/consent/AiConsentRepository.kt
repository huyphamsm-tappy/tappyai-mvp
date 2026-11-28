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
import retrofit2.http.POST
import javax.inject.Inject
import javax.inject.Singleton

internal interface AiConsentApi {
    /** `{granted, version, decision?}` -> `{ok:true, version}`; 400 on a version other than the current one, 401/403 without an account. */
    @POST("api/ai-consent")
    suspend fun record(@Body body: RequestBody): Response<ResponseBody>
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

    /** @return true when the server accepted [granted] (and it is now stored); false on any failure (nothing stored). */
    suspend fun submit(granted: Boolean, withdrawing: Boolean = false, nowMs: Long = System.currentTimeMillis()): Boolean {
        val ok = try {
            api.record(aiConsentBody(granted, withdrawing).toRequestBody("application/json".toMediaType())).isSuccessful
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
        if (ok) preferences.setString(KEY, AiConsentRecord(AI_CONSENT_VERSION, granted, decisionFor(granted, withdrawing), nowMs).encode())
        return ok
    }

    companion object {
        const val KEY = "ai_data_consent_record"
    }
}
