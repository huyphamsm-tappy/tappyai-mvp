package com.tappyai.app.deals.data

import com.tappyai.app.deals.Deal
import com.tappyai.app.deals.DealPartnerCard
import com.tappyai.core.network.NetworkResult

/** Abstraction over the deals backend. The ViewModel depends on this and the domain [Deal]
 *  only — never on Retrofit/OkHttp or the DTO. */
interface DealsRepository {
    /**
     * The current active partner-deal pool (admin-managed `partner_deals`, filtered and ordered
     * server-side).
     *
     * Was documented as a "daily-rotating pool ... see `getShopeeDeals()`" — that function and the
     * hardcoded pool it described are gone; the feed has been admin-managed for some time.
     */
    suspend fun getDeals(): NetworkResult<List<Deal>>

    /**
     * The booking partners with a tracked link (`GET /api/deals/partners`), allowlisted and in the
     * server's order. A failure is an empty list, as on the web and iOS: the page then falls back to
     * whatever the deals feed gave.
     */
    suspend fun getPartnerCards(): List<DealPartnerCard> = emptyList()

    /** Records a click on [dealId] (popularity counter). Best-effort: never surfaces failures. */
    suspend fun recordClick(dealId: String)
}
