package com.tappyai.app.billing

import android.app.Activity
import android.content.Context
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClient.BillingResponseCode
import com.android.billingclient.api.BillingClient.ProductType
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import com.android.billingclient.api.acknowledgePurchase
import com.android.billingclient.api.queryProductDetails
import com.android.billingclient.api.queryPurchasesAsync
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

/** One Play purchase, reduced to what the app and the server need. [purchased] is false while the payment is pending. */
data class PlayPurchase(
    val productId: String,
    val purchaseToken: String,
    val orderId: String?,
    val purchased: Boolean,
    val acknowledged: Boolean,
)

/** What Play reported after a purchase flow: a response code and the purchases it produced (empty on cancel/error). */
data class PurchaseUpdate(val responseCode: Int, val purchases: List<PlayPurchase>, val pending: Boolean = false)

/**
 * A thin wrapper over Google Play's `BillingClient`. It connects lazily (first use) and reconnects by itself
 * (every call checks the connection first). It does NOT grant anything and does NOT acknowledge on its own:
 * [PlayPurchaseCoordinator] decides, after the server has verified a purchase.
 *
 * Cannot be exercised by a debug build (Play needs a build installed from Play); see the plan.
 */
@Singleton
class PlayBillingClient @Inject constructor(@ApplicationContext context: Context) {

    private val _updates = MutableSharedFlow<PurchaseUpdate>(extraBufferCapacity = 8)

    /** Results of purchase flows (user-initiated), including a cancel or an error. */
    val purchaseUpdates: SharedFlow<PurchaseUpdate> = _updates.asSharedFlow()

    private val _prices = MutableStateFlow<Map<String, String>>(emptyMap())

    /** productId -> price already formatted by Google Play for the account's country. Empty until queried. */
    val formattedPrices: StateFlow<Map<String, String>> = _prices.asStateFlow()

    private val details = ConcurrentHashMap<String, ProductDetails>()
    private val connectLock = Mutex()

    private val client: BillingClient = BillingClient.newBuilder(context)
        .setListener { result, purchases ->
            val mapped = purchases.orEmpty().flatMap(::toPlayPurchases)
            _updates.tryEmit(
                PurchaseUpdate(
                    responseCode = result.responseCode,
                    purchases = mapped.filter { it.purchased },
                    pending = mapped.any { !it.purchased },
                ),
            )
        }
        .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
        .build()

    /** True once connected; reconnects when the service dropped. */
    suspend fun ensureConnected(): Boolean = connectLock.withLock {
        if (client.isReady) return@withLock true
        suspendCancellableCoroutine { cont ->
            client.startConnection(object : BillingClientStateListener {
                override fun onBillingSetupFinished(result: BillingResult) {
                    if (cont.isActive) cont.resume(result.responseCode == BillingResponseCode.OK)
                }

                override fun onBillingServiceDisconnected() {
                    // A pending connect that drops answers false; later calls simply connect again.
                    if (cont.isActive) cont.resume(false)
                }
            })
        }
    }

    /** Asks Play for the 4 subscriptions and the 1 one-time product, and publishes their formatted prices. */
    suspend fun refreshProducts() {
        if (!ensureConnected()) return
        val prices = mutableMapOf<String, String>()
        for ((type, ids) in listOf(ProductType.SUBS to PlayProducts.subsIds, ProductType.INAPP to PlayProducts.inAppIds)) {
            val params = QueryProductDetailsParams.newBuilder()
                .setProductList(
                    ids.map {
                        QueryProductDetailsParams.Product.newBuilder().setProductId(it).setProductType(type).build()
                    },
                )
                .build()
            val result = client.queryProductDetails(params)
            if (result.billingResult.responseCode != BillingResponseCode.OK) continue
            for (d in result.productDetailsList.orEmpty()) {
                details[d.productId] = d
                formattedPriceOf(d)?.let { prices[d.productId] = it }
            }
        }
        _prices.value = prices
    }

    /** Opens Google Play's purchase sheet. Returns the response code of the launch itself (OK = sheet shown). Needs the Activity. */
    suspend fun launchPurchase(activity: Activity, productId: String, obfuscatedAccountId: String): Int {
        if (!ensureConnected()) return BillingResponseCode.SERVICE_DISCONNECTED
        val d = details[productId] ?: return BillingResponseCode.ITEM_UNAVAILABLE
        val item = BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(d)
        if (d.productType == ProductType.SUBS) {
            val token = PlayProducts.pickOfferToken(d.subscriptionOfferDetails?.map { it.offerToken })
                ?: return BillingResponseCode.ITEM_UNAVAILABLE
            item.setOfferToken(token)
        }
        val params = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(listOf(item.build()))
            .setObfuscatedAccountId(obfuscatedAccountId)
            .build()
        return client.launchBillingFlow(activity, params).responseCode
    }

    /** Purchases the account owns now (subscriptions and the one-time product); null when Play could not be asked. */
    suspend fun queryOwnedPurchases(): List<PlayPurchase>? {
        if (!ensureConnected()) return null
        val out = mutableListOf<PlayPurchase>()
        for (type in listOf(ProductType.SUBS, ProductType.INAPP)) {
            val result = client.queryPurchasesAsync(QueryPurchasesParams.newBuilder().setProductType(type).build())
            if (result.billingResult.responseCode != BillingResponseCode.OK) return null
            out += result.purchasesList.flatMap(::toPlayPurchases)
        }
        return out
    }

    /** Acknowledges a purchase. Called ONLY after the server verified it (Play refunds an unacknowledged one after 3 days). */
    suspend fun acknowledge(purchaseToken: String): Int {
        if (!ensureConnected()) return BillingResponseCode.SERVICE_DISCONNECTED
        return client.acknowledgePurchase(AcknowledgePurchaseParams.newBuilder().setPurchaseToken(purchaseToken).build()).responseCode
    }

    private fun formattedPriceOf(d: ProductDetails): String? =
        if (d.productType == ProductType.SUBS) {
            val offers = d.subscriptionOfferDetails.orEmpty()
            val offer = offers.firstOrNull { !it.offerToken.isNullOrBlank() }
            PlayProducts.recurringFormattedPrice(offer?.pricingPhases?.pricingPhaseList?.map { it.formattedPrice })
        } else {
            d.oneTimePurchaseOfferDetails?.formattedPrice?.takeIf { it.isNotBlank() }
        }

    private fun toPlayPurchases(p: Purchase): List<PlayPurchase> =
        p.products.map {
            PlayPurchase(
                productId = it,
                purchaseToken = p.purchaseToken,
                orderId = p.orderId,
                purchased = p.purchaseState == Purchase.PurchaseState.PURCHASED,
                acknowledged = p.isAcknowledged,
            )
        }
}
