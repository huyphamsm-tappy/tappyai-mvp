package com.tappyai.app.membership

import android.app.Activity
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tappyai.app.billing.PlayPurchaseCoordinator
import com.tappyai.app.config.ProductFlagsRepository
import com.tappyai.app.membership.data.MembershipRepository
import com.tappyai.core.logging.LoggerProvider
import com.tappyai.core.network.NetworkResult
import com.tappyai.features.auth.data.AuthRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * What the Plans screen needs: whether the account is signed in (a visitor is not), whether it is already
 * on a paid plan, and whether the 7-day one-time plan was used. Defaults are the closed answers: visitor,
 * not paid, trial used, so nothing is offered until the server has said otherwise.
 *
 * [prices] holds the store price per plan once Google Play has answered (formatted by Google for the account's
 * country); a plan with no entry has no price yet. [message] is a one-line notice (string resource) after a purchase step.
 */
data class MembershipUiState(
    val signedIn: Boolean = false,
    val isPro: Boolean = false,
    val pipUsed: Boolean = true,
    val prices: Map<PlanRow, String> = emptyMap(),
    @StringRes val message: Int? = null,
)

@HiltViewModel
class MembershipViewModel @Inject constructor(
    private val repository: MembershipRepository,
    private val authRepository: AuthRepository,
    private val productFlags: ProductFlagsRepository,
    private val priceProvider: PlanPriceProvider,
    private val purchases: PlayPurchaseCoordinator,
    private val logger: LoggerProvider,
) : ViewModel() {

    private val _uiState = MutableStateFlow(MembershipUiState())
    val uiState: StateFlow<MembershipUiState> = _uiState.asStateFlow()

    /** `flags.subscriptions`: plans are on sale. Closed until the server says so. */
    val subscriptionsOnSale: StateFlow<Boolean> = productFlags.subscriptions

    /** `flags.googlePlayPurchases`: the server verifies Google Play purchases. Closed (buy buttons off) until it says so. */
    val purchasesEnabled: StateFlow<Boolean> = productFlags.googlePlayPurchases

    init {
        load()
        viewModelScope.launch {
            priceProvider.updates.collect { publishPrices() }
        }
        viewModelScope.launch {
            purchases.outcomes.collect { outcome ->
                _uiState.update { it.copy(message = outcome.message) }
                if (outcome.activated) refreshStatus()
            }
        }
        viewModelScope.launch {
            purchases.loadProducts()
            publishPrices()
        }
    }

    fun load() {
        viewModelScope.launch {
            productFlags.refresh()
            // Restore only runs once the flag is known (it does nothing while the server flag is off).
            purchases.restore()
        }
        viewModelScope.launch { refreshStatus() }
    }

    /** Opens Google Play's purchase sheet for [plan]. The caller passes its Activity (Play needs one). */
    fun buy(plan: PlanRow, activity: Activity) {
        _uiState.update { it.copy(message = null) }
        viewModelScope.launch { purchases.buy(activity, plan) }
    }

    private fun publishPrices() {
        val map = PlanRow.entries.mapNotNull { plan -> priceProvider.priceFor(plan)?.let { plan to it } }.toMap()
        _uiState.update { it.copy(prices = map) }
    }

    private suspend fun refreshStatus() {
        val signedIn = withContext(Dispatchers.IO) { authRepository.hasSession() && !authRepository.isAnonymous() }
        _uiState.update { it.copy(signedIn = signedIn) }
        if (!signedIn) return
        when (val result = repository.getStatus()) {
            is NetworkResult.Success -> _uiState.update {
                it.copy(isPro = result.data.isPro, pipUsed = result.data.pipUsed)
            }
            is NetworkResult.Error -> logger.e(TAG, "Subscription load failed: ${result.error}")
        }
    }

    private companion object {
        const val TAG = "MembershipViewModel"
    }
}
