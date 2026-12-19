package com.tappyai.app.recommendations.data

import com.tappyai.app.ProductFlags
import com.tappyai.app.recommendations.Recommendation
import com.tappyai.app.recommendations.Recommendations
import com.tappyai.core.network.NetworkError
import com.tappyai.core.network.NetworkResult
import com.tappyai.core.network.safeApiCall
import javax.inject.Inject
import javax.inject.Singleton

/** Abstraction over `GET api/recommendations`. The screen depends on this + domain types only. */
interface RecommendationsRepository {

    suspend fun getRecommendations(): NetworkResult<Recommendations>
}

/**
 * "Gợi ý cho bạn" (the personalised-places page) is hidden ([ProductFlags.SHOW_RECOMMENDATIONS], web
 * `SHOW_RECOMMENDATIONS = false`, owner decision 2026-11-20): while [enabled] is false nothing is
 * sent and the answer is the 404 `not_available` the web route gives.
 */
@Singleton
class RealRecommendationsRepository internal constructor(
    private val api: RecommendationsApi,
    private val enabled: Boolean,
) : RecommendationsRepository {

    @Inject
    constructor(api: RecommendationsApi) : this(api, ProductFlags.SHOW_RECOMMENDATIONS)

    override suspend fun getRecommendations(): NetworkResult<Recommendations> {
        if (!enabled) return NetworkResult.Error(NetworkError.Http(code = 404, message = "not_available"))
        return fetch()
    }

    private suspend fun fetch(): NetworkResult<Recommendations> = safeApiCall {
        val dto = api.getRecommendations()
        Recommendations(
            items = dto.recommendations.map { r ->
                Recommendation(
                    placeId = r.placeId,
                    placeName = r.placeName,
                    matchedSignals = r.matchedSignals,
                    address = r.address?.takeIf { it.isNotBlank() },
                    photoUrl = r.photoUrl?.takeIf { it.isNotBlank() },
                    averageRating = r.averageRating?.takeIf { it > 0 },
                    reviewCount = r.reviewCount,
                    latestReviewAt = r.latestReviewAt,
                )
            },
            explanation = dto.explanation,
            personalized = dto.personalized,
        )
    }
}
