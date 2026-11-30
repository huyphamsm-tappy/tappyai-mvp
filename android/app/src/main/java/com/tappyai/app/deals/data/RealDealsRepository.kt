package com.tappyai.app.deals.data

import com.tappyai.app.deals.Deal
import com.tappyai.app.language.LanguageManager
import com.tappyai.core.network.NetworkResult
import com.tappyai.core.network.safeApiCall
import com.tappyai.app.deals.DealPartnerCard
import kotlinx.coroutines.CancellationException
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton

/** Backend-backed [DealsRepository]. Goes through core:network's [safeApiCall] for uniform
 *  error mapping, same as every other feature's Real*Repository. */
@Singleton
class RealDealsRepository @Inject constructor(
    private val api: DealsApi,
    private val languageManager: LanguageManager,
    @Named("baseUrl") private val baseUrl: String,
) : DealsRepository {

    /**
     * The language the UI is ACTUALLY rendering in, read at call time.
     *
     * The resolution itself moved to [LanguageManager.currentLanguageTag] — it used to be spelled
     * out here, and the next endpoint that needed the same answer (`POST /api/reviews`, for the
     * author-facing safety notice) did not know to look in the Deals repository and shipped
     * without it. This stays as a named function because the explicit `?lang=` is part of the
     * Deals endpoint's contract and worth reading at the call site.
     */
    private fun languageTag(): String = languageManager.currentLanguageTag()

    override suspend fun getDeals(): NetworkResult<List<Deal>> =
        // Web parity (owner 2026-11-20): only Accesstrade, Lazada, Agoda and Vexere cards are shown.
        safeApiCall { onlyAllowedPartners(api.getDeals(languageTag()).deals.map { it.toDomain() }) }

    override suspend fun getPartnerCards(): List<DealPartnerCard> =
        try {
            partnerCardsFrom(api.getPartners(languageTag()).partners, baseUrl)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyList()
        }

    // Deliberately NOT safeApiCall: that maps failures into a NetworkResult the caller is expected
    // to react to, and there is nothing to react to here. The counter is best-effort and must never
    // reach the UI or delay the link — same posture as the web's `.catch(() => {})` and as the route
    // itself, which swallows its own errors and still answers 200.
    override suspend fun recordClick(dealId: String) {
        runCatching { api.postDealClick(dealId) }
    }
}
