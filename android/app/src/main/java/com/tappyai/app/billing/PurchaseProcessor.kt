package com.tappyai.app.billing

import com.android.billingclient.api.BillingClient.BillingResponseCode

/** What happened to one purchase. */
enum class ProcessResult {
    /** Nothing was done: the server flag is off, the payment is pending, or the product is not one the app sells. NOTHING was sent or acknowledged. */
    Skipped,

    /** The server verified it and the plan is active (acknowledged by the server or by the app). */
    Activated,

    /** The server refused, or could not answer: nothing granted, nothing acknowledged. A later restore tries again. */
    NotActivated,
}

/**
 * The rule of a purchase, free of Android and Play types so it is unit-tested: the app never grants and never
 * acknowledges by itself. Only a purchase the SERVER verified is acknowledged (and only when the server did not
 * already). With the server flag off nothing leaves the device.
 */
class PurchaseProcessor(
    private val verifier: PurchaseVerifier,
    private val acknowledge: suspend (purchaseToken: String) -> Int,
) {
    suspend fun process(purchase: PlayPurchase, flagOn: Boolean): ProcessResult {
        if (!flagOn || !purchase.purchased || PlayProducts.planFor(purchase.productId) == null) return ProcessResult.Skipped
        return when (val result = verifier.verify(purchase)) {
            is VerifyResult.Granted -> {
                if (!purchase.acknowledged && !result.serverAcknowledged) {
                    // A failed acknowledge is not fatal: the plan is already active server-side and the next restore acknowledges.
                    val code = acknowledge(purchase.purchaseToken)
                    if (code != BillingResponseCode.OK) return ProcessResult.Activated
                }
                ProcessResult.Activated
            }
            VerifyResult.Rejected, VerifyResult.Retry -> ProcessResult.NotActivated
        }
    }
}
