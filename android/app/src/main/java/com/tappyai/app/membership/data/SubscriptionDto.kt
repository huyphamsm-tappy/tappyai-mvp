package com.tappyai.app.membership.data

import kotlinx.serialization.Serializable

/**
 * GET /api/subscription response. Keys are camelCase on the wire (unlike the snake_case reviews
 * endpoints), so no @SerialName mapping is needed. Every field has a default so a partial/errored
 * shape still deserializes under the shared lenient Json.
 */
@Serializable
data class SubscriptionDto(
    val isPro: Boolean = false,
    /** The server's plan word ("free" for Free and for an anonymous visitor); null when the server did not say. */
    val plan: String? = null,
    val status: String? = null,
    val currentPeriodEnd: String? = null,
    val freeDailyLimit: Int = 0,
    val todayMessageCount: Int = 0,
    val remaining: Int = 0,
    /** The 7-day one-time plan was already taken; the server says true for a visitor. Unknown reads as used (fail closed). */
    val pipUsed: Boolean = true,
)

/** GET /api/payments/me: only what the app reads (the rest — quota, period end, channel — is ignored by the lenient Json). */
@Serializable
data class MyPlanDto(
    val signedIn: Boolean = false,
    val subscription: MySubscriptionDto? = null,
)

@Serializable
data class MySubscriptionDto(
    /** ACTIVE | CANCELLED | EXPIRED | PENDING | NONE */
    val state: String? = null,
    val plan: MyPlanIdDto? = null,
    /** ISO-8601 end of the running period (null with no plan). */
    val periodEnd: String? = null,
)

@Serializable
data class MyPlanIdDto(
    val id: String? = null,
    /** The plan's own label (MoMo / Coco / Tappy), as the web's `planConfig` names it. */
    val name: String? = null,
)

/** What the composer needs to know about the account's plan: whether it has a live plan, and which. */
data class PlanAccess(val signedIn: Boolean, val state: String?, val planId: String?)

/** What the profile's plan card reads from `GET /api/payments/me` (web `AccountPlanCard`). */
data class MyPlanSummary(val state: String?, val planName: String?, val periodEnd: String?)
