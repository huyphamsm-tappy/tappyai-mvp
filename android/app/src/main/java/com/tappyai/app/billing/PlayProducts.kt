package com.tappyai.app.billing

import com.tappyai.app.membership.PlanRow
import java.security.MessageDigest

/**
 * Google Play product ids of the five plans. They are the SAME ids as the iOS ones (the web maps both
 * stores' ids with one table). Pure data and pure functions: nothing here talks to Google Play, so it is
 * covered by plain unit tests.
 *
 *  - `tappy_pip_1w`   MoMo, 7 days: INAPP, bought once, never renews (and is acknowledged, never consumed,
 *                     so Play itself refuses a second purchase of it)
 *  - the other four   SUBS (auto-renewing 1 or 3 months)
 */
object PlayProducts {
    const val PIP_1W = "tappy_pip_1w"
    const val COCO_1M = "tappy_momo_1m"
    const val TAPPY_1M = "tappy_promax_1m"
    const val COCO_3M = "tappy_coco_3m"
    const val TAPPY_3M = "tappy_promax_3m"

    /** The four auto-renewing plans (queried as SUBS). */
    val subsIds: List<String> = listOf(COCO_1M, TAPPY_1M, COCO_3M, TAPPY_3M)

    /** The one non-renewing plan (queried as INAPP). */
    val inAppIds: List<String> = listOf(PIP_1W)

    fun productIdFor(plan: PlanRow): String = when (plan) {
        PlanRow.Momo -> PIP_1W
        PlanRow.Coco1m -> COCO_1M
        PlanRow.Tappy1m -> TAPPY_1M
        PlanRow.Coco3m -> COCO_3M
        PlanRow.Tappy3m -> TAPPY_3M
    }

    /** The plan row of a Play product id; null for an id the app does not sell. */
    fun planFor(productId: String): PlanRow? = PlanRow.entries.firstOrNull { productIdFor(it) == productId }

    /** True when the plan is the non-renewing INAPP product. */
    fun isInApp(plan: PlanRow): Boolean = productIdFor(plan) in inAppIds

    /** A subscription can carry several offers (base plan, intro, promo): the first usable token is used. */
    fun pickOfferToken(tokens: List<String?>?): String? = tokens?.firstOrNull { !it.isNullOrBlank() }

    /**
     * The price a plan row shows: the LAST pricing phase of the chosen offer is the recurring price (a free
     * trial or intro phase comes first), already formatted by Google Play for the account's country.
     * Null when no phase has a formatted price.
     */
    fun recurringFormattedPrice(phaseFormattedPrices: List<String?>?): String? =
        phaseFormattedPrices?.lastOrNull { !it.isNullOrBlank() }

    /**
     * What goes in Play's `obfuscatedAccountId`: the SHA-256 (lowercase hex, 64 characters = Play's limit) of the
     * signed-in account id. Never an email or the raw id. The server computes the same hash from the bearer's
     * account to check the purchase belongs to the caller.
     */
    fun obfuscatedAccountId(accountId: String): String =
        MessageDigest.getInstance("SHA-256").digest(accountId.trim().lowercase().toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
}

/**
 * Whether a plan row's button buys. Closed unless EVERY condition holds: the server says Google Play purchases
 * are verified (`flags.googlePlayPurchases`), plans are on sale, the account is signed in, the store has a
 * price for the product (so it can be launched), and, for the 7-day plan, it was not used yet.
 * A visitor never buys: tapping opens sign-in instead.
 */
object PurchaseGate {
    fun canBuy(
        flagOn: Boolean,
        onSale: Boolean,
        signedIn: Boolean,
        pipUsed: Boolean,
        plan: PlanRow,
        storePrice: String?,
    ): Boolean {
        if (!flagOn || !onSale || !signedIn || storePrice.isNullOrBlank()) return false
        if (plan.oneTimeTrial && pipUsed) return false
        return true
    }
}
