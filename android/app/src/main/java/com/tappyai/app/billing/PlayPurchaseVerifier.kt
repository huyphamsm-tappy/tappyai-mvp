package com.tappyai.app.billing

import kotlinx.coroutines.CancellationException
import kotlinx.serialization.Serializable
import retrofit2.HttpException
import retrofit2.http.Body
import retrofit2.http.POST
import javax.inject.Inject
import javax.inject.Singleton

/**
 * PROPOSED contract (the web server does not have this endpoint yet; see docs/WEB-REQUEST-GOOGLE-PLAY-BILLING-20261129.md):
 * `POST /api/iap/google`, bearer of the signed-in account. The server checks the token with the Google Play
 * Developer API and answers with the plan it activated.
 */
@Serializable
data class GoogleVerifyRequest(
    val productId: String,
    val purchaseToken: String,
    val orderId: String? = null,
)

@Serializable
data class GoogleVerifyResponse(
    /** The web plan id the account is now on (e.g. "coco", "tappy"); null when the server did not say. */
    val plan: String? = null,
    val isPro: Boolean = false,
    /** True when the server already acknowledged the purchase with Google; the app then does not. */
    val acknowledged: Boolean = false,
)

interface GooglePlayApi {
    @POST("api/iap/google")
    suspend fun verify(@Body body: GoogleVerifyRequest): GoogleVerifyResponse
}

sealed interface VerifyResult {
    /** The server verified the purchase and the plan is active. [serverAcknowledged] = nothing left for the app to acknowledge. */
    data class Granted(val plan: String?, val serverAcknowledged: Boolean) : VerifyResult

    /** The server said no (a purchase it does not accept). Nothing is acknowledged, so Play refunds it in time. */
    data object Rejected : VerifyResult

    /** No answer we can trust (offline, 5xx, endpoint not live, sign-in expired): try again later, acknowledge nothing. */
    data object Retry : VerifyResult
}

interface PurchaseVerifier {
    suspend fun verify(purchase: PlayPurchase): VerifyResult
}

/** Pure: how an answer from the server is read. */
object VerifyOutcome {
    /** HTTP status of a failed call. 401 (sign-in expired), 404 (endpoint not live yet), 408, 429 and 5xx are retryable; other 4xx are a refusal. */
    fun forHttpStatus(code: Int): VerifyResult = when {
        code == 401 || code == 404 || code == 408 || code == 429 || code >= 500 -> VerifyResult.Retry
        code in 400..499 -> VerifyResult.Rejected
        else -> VerifyResult.Retry
    }

    /** A 2xx answer only counts as a grant when it says the account is on a plan; anything vaguer is retried, never acknowledged. */
    fun forResponse(response: GoogleVerifyResponse): VerifyResult =
        if (response.isPro || !response.plan.isNullOrBlank()) VerifyResult.Granted(response.plan, response.acknowledged) else VerifyResult.Retry
}

@Singleton
class PlayPurchaseVerifier @Inject constructor(private val api: GooglePlayApi) : PurchaseVerifier {
    override suspend fun verify(purchase: PlayPurchase): VerifyResult = try {
        VerifyOutcome.forResponse(
            api.verify(GoogleVerifyRequest(productId = purchase.productId, purchaseToken = purchase.purchaseToken, orderId = purchase.orderId)),
        )
    } catch (e: CancellationException) {
        throw e
    } catch (e: HttpException) {
        VerifyOutcome.forHttpStatus(e.code())
    } catch (e: Exception) {
        VerifyResult.Retry
    }
}
