package com.tappyai.app.billing

import androidx.annotation.StringRes
import com.android.billingclient.api.BillingClient.BillingResponseCode
import com.tappyai.app.R

/**
 * Maps a Google Play Billing response code to a sentence the person can read (Vietnamese and English
 * resources). The code itself, the debug message and any internal id are never shown. A cancelled purchase
 * has no message: the person chose it.
 */
object BillingMessages {
    /** Null = say nothing (the person cancelled). */
    @StringRes
    fun forResponseCode(code: Int): Int? = when (code) {
        BillingResponseCode.OK -> null
        BillingResponseCode.USER_CANCELED -> null
        BillingResponseCode.SERVICE_UNAVAILABLE,
        BillingResponseCode.SERVICE_DISCONNECTED,
        BillingResponseCode.NETWORK_ERROR,
        BillingResponseCode.SERVICE_TIMEOUT -> R.string.billing_error_unavailable
        BillingResponseCode.BILLING_UNAVAILABLE,
        BillingResponseCode.FEATURE_NOT_SUPPORTED -> R.string.billing_error_not_supported
        BillingResponseCode.ITEM_UNAVAILABLE -> R.string.billing_error_item
        BillingResponseCode.ITEM_ALREADY_OWNED -> R.string.billing_error_already_owned
        else -> R.string.billing_error_generic
    }
}
