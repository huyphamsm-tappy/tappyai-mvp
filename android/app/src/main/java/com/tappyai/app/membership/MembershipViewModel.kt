package com.tappyai.app.membership

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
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
 */
data class MembershipUiState(
    val signedIn: Boolean = false,
    val isPro: Boolean = false,
    val pipUsed: Boolean = true,
)

@HiltViewModel
class MembershipViewModel @Inject constructor(
    private val repository: MembershipRepository,
    private val authRepository: AuthRepository,
    private val productFlags: ProductFlagsRepository,
    val prices: PlanPriceProvider,
    private val logger: LoggerProvider,
) : ViewModel() {

    private val _uiState = MutableStateFlow(MembershipUiState())
    val uiState: StateFlow<MembershipUiState> = _uiState.asStateFlow()

    /** `flags.subscriptions`: plans are on sale. Closed until the server says so. */
    val subscriptionsOnSale: StateFlow<Boolean> = productFlags.subscriptions

    init { load() }

    fun load() {
        viewModelScope.launch { productFlags.refresh() }
        viewModelScope.launch {
            val signedIn = withContext(Dispatchers.IO) { authRepository.hasSession() && !authRepository.isAnonymous() }
            _uiState.update { it.copy(signedIn = signedIn) }
            if (!signedIn) return@launch
            when (val result = repository.getStatus()) {
                is NetworkResult.Success -> _uiState.update {
                    it.copy(isPro = result.data.isPro, pipUsed = result.data.pipUsed)
                }
                is NetworkResult.Error -> logger.e(TAG, "Subscription load failed: ${result.error}")
            }
        }
    }

    private companion object {
        const val TAG = "MembershipViewModel"
    }
}
