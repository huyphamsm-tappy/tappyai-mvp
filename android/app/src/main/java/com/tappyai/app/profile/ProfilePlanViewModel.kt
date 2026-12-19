package com.tappyai.app.profile

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tappyai.app.config.ProductFlagsRepository
import com.tappyai.app.membership.data.MembershipRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Feeds the plan card of the Tôi tab. Plans on sale = `GET /api/config` -> `flags.subscriptions`
 * ([ProductFlagsRepository.subscriptions], closed until the server says so); the plan itself =
 * `GET /api/payments/me`. Re-read on every resume of the tab, so a plan bought on the Plans screen
 * shows when the person comes back.
 */
@HiltViewModel
class ProfilePlanViewModel @Inject constructor(
    private val flags: ProductFlagsRepository,
    private val membership: MembershipRepository,
) : ViewModel() {

    internal var card by mutableStateOf<PlanCardState>(PlanCardState.Hidden)
        private set

    private var job: Job? = null

    fun refresh() {
        if (job?.isActive == true) return
        job = viewModelScope.launch {
            flags.refresh()
            val onSale = flags.subscriptions.value
            card = if (onSale) planCardState(true, membership.getMyPlanSummary()) else PlanCardState.Hidden
        }
    }
}
