package com.tappyai.app.membership.data

import com.tappyai.core.network.NetworkResult

/** The subset of subscription data the Plans screen reads — paid or not, and whether the 7-day
 *  one-time plan was already taken. No daily quota: the screen states no per-day numbers. */
data class MembershipStatus(
    val isPro: Boolean,
    val pipUsed: Boolean = true,
)

interface MembershipRepository {
    /** Reads GET /api/subscription. Errors (incl. 401 when signed out) surface as a typed error so
     *  the screen can fall back to the static Free presentation. */
    suspend fun getStatus(): NetworkResult<MembershipStatus>

    /** Reads GET /api/payments/me. Null = unknown (plans not on sale: 404, offline, any failure): the caller must not take anything away. */
    suspend fun getPlanAccess(): PlanAccess?

    /** Reads GET /api/payments/me for the profile's plan card (web `AccountPlanCard`). Null = unknown (404 while plans are off, offline, any failure): the card then draws nothing. */
    suspend fun getMyPlanSummary(): MyPlanSummary? = null

    /** The `plan` word of GET /api/subscription ("free" for Free and for an anonymous visitor); null = unknown (any failure). */
    suspend fun getPlanName(): String? = null
}
