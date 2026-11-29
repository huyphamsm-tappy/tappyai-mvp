package com.tappyai.app.billing

import com.tappyai.app.membership.PlanPriceProvider
import com.tappyai.app.membership.PlanRow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The prices Google Play reports for the account's country, already formatted by Google (`formattedPrice`:
 * currency, symbol and separators as the store writes them). No amount is ever written in the app: null
 * until Play has answered, or when Play has no price for that product.
 */
class PlayStorePriceProvider(
    private val formatted: () -> Map<String, String>,
    override val updates: Flow<Unit>,
) : PlanPriceProvider {
    @Inject constructor(client: PlayBillingClient) : this({ client.formattedPrices.value }, client.formattedPrices.map { })

    override fun priceFor(plan: PlanRow): String? = formatted()[PlayProducts.productIdFor(plan)]?.takeIf { it.isNotBlank() }
}
