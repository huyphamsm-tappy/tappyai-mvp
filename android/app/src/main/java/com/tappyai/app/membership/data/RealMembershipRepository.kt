package com.tappyai.app.membership.data

import com.tappyai.core.network.NetworkResult
import com.tappyai.core.network.safeApiCall
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class RealMembershipRepository @Inject constructor(
    private val api: MembershipApi,
) : MembershipRepository {

    override suspend fun getStatus(): NetworkResult<MembershipStatus> = safeApiCall {
        val dto = api.getSubscription()
        MembershipStatus(
            isPro = dto.isPro,
            pipUsed = dto.pipUsed,
        )
    }

    override suspend fun getPlanName(): String? =
        when (val result = safeApiCall { api.getSubscription() }) {
            is NetworkResult.Success -> result.data.plan?.takeIf { it.isNotBlank() }
            is NetworkResult.Error -> null
        }

    override suspend fun getMyPlanSummary(): MyPlanSummary? =
        when (val result = safeApiCall { api.getMyPlan() }) {
            is NetworkResult.Success -> result.data.subscription?.let {
                MyPlanSummary(state = it.state, planName = it.plan?.name?.takeIf { n -> n.isNotBlank() }, periodEnd = it.periodEnd)
            }
            is NetworkResult.Error -> null
        }

    override suspend fun getPlanAccess(): PlanAccess? =
        when (val result = safeApiCall { api.getMyPlan() }) {
            is NetworkResult.Success -> PlanAccess(
                signedIn = result.data.signedIn,
                state = result.data.subscription?.state,
                planId = result.data.subscription?.plan?.id,
            )
            is NetworkResult.Error -> null
        }
}
