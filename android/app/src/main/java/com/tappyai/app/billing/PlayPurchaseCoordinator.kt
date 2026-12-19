package com.tappyai.app.billing

import android.app.Activity
import androidx.annotation.StringRes
import com.android.billingclient.api.BillingClient.BillingResponseCode
import com.tappyai.app.R
import com.tappyai.app.config.ProductFlagsRepository
import com.tappyai.app.membership.PlanRow
import com.tappyai.features.auth.data.AuthRepository
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import retrofit2.Retrofit
import javax.inject.Inject
import javax.inject.Singleton

/** What the Plans screen should tell the person after a purchase step; [message] null = nothing to say. */
data class PurchaseOutcome(@StringRes val message: Int?, val activated: Boolean)

/**
 * Glue between Google Play and the server. It starts the purchase sheet, listens for what Play reports, sends
 * verified-able purchases to the server (only while `flags.googlePlayPurchases` is on and the account is
 * signed in) and restores purchases the app has not yet confirmed. Grants nothing itself (see [PurchaseProcessor]).
 */
@Singleton
class PlayPurchaseCoordinator @Inject constructor(
    private val client: PlayBillingClient,
    verifier: PurchaseVerifier,
    private val flags: ProductFlagsRepository,
    private val auth: AuthRepository,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val processor = PurchaseProcessor(verifier) { client.acknowledge(it) }

    private val _outcomes = MutableSharedFlow<PurchaseOutcome>(extraBufferCapacity = 4)
    val outcomes: SharedFlow<PurchaseOutcome> = _outcomes.asSharedFlow()

    init {
        scope.launch {
            client.purchaseUpdates.collect { update ->
                when {
                    update.responseCode == BillingResponseCode.OK && update.purchases.isNotEmpty() -> handle(update.purchases)
                    update.responseCode == BillingResponseCode.OK && update.pending ->
                        _outcomes.tryEmit(PurchaseOutcome(R.string.billing_pending, activated = false))
                    update.responseCode == BillingResponseCode.ITEM_ALREADY_OWNED -> {
                        _outcomes.tryEmit(PurchaseOutcome(R.string.billing_error_already_owned, activated = false))
                        restore()
                    }
                    else -> BillingMessages.forResponseCode(update.responseCode)?.let {
                        _outcomes.tryEmit(PurchaseOutcome(it, activated = false))
                    }
                }
            }
        }
    }

    /** Refreshes the store prices (connects to Play on first use). */
    suspend fun loadProducts() = client.refreshProducts()

    /** Opens Google Play's sheet for [plan]. A launch failure is reported through [outcomes]. */
    suspend fun buy(activity: Activity, plan: PlanRow) {
        val accountId = auth.currentUserId()
        if (accountId.isNullOrBlank() || !signedIn()) return
        val code = client.launchPurchase(activity, PlayProducts.productIdFor(plan), PlayProducts.obfuscatedAccountId(accountId))
        if (code != BillingResponseCode.OK) {
            BillingMessages.forResponseCode(code)?.let { _outcomes.tryEmit(PurchaseOutcome(it, activated = false)) }
        }
    }

    /** Asks Play what the account owns and confirms it with the server. Does nothing while the server flag is off. */
    suspend fun restore() {
        if (!flags.googlePlayPurchases.value || !signedIn()) return
        val owned = client.queryOwnedPurchases() ?: return
        // Quiet: a restore of purchases that are already active says nothing; only a failure is worth a line.
        val results = owned.map { processor.process(it, flagOn = true) }
        if (results.any { it == ProcessResult.Activated }) _outcomes.tryEmit(PurchaseOutcome(null, activated = true))
        if (results.any { it == ProcessResult.NotActivated }) _outcomes.tryEmit(PurchaseOutcome(R.string.billing_verify_failed, activated = false))
    }

    private suspend fun handle(purchases: List<PlayPurchase>) {
        if (!signedIn()) return
        val flagOn = flags.googlePlayPurchases.value
        val results = purchases.map { processor.process(it, flagOn) }
        when {
            results.any { it == ProcessResult.Activated } -> _outcomes.tryEmit(PurchaseOutcome(R.string.billing_success, activated = true))
            results.any { it == ProcessResult.NotActivated } -> _outcomes.tryEmit(PurchaseOutcome(R.string.billing_verify_failed, activated = false))
        }
    }

    private fun signedIn(): Boolean = auth.hasSession() && !auth.isAnonymous()
}

@Module
@InstallIn(SingletonComponent::class)
object PlayBillingModule {
    @Provides
    @Singleton
    fun provideGooglePlayApi(retrofit: Retrofit): GooglePlayApi = retrofit.create(GooglePlayApi::class.java)

    @Provides
    @Singleton
    fun providePurchaseVerifier(impl: PlayPurchaseVerifier): PurchaseVerifier = impl
}
