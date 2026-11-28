package com.tappyai.app.currency.data

import com.tappyai.app.ProductFlags
import com.tappyai.app.currency.Rates
import com.tappyai.core.network.NetworkError
import com.tappyai.core.network.NetworkResult
import com.tappyai.core.network.safeApiCall
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Backend-backed [RatesRepository]. Goes through core:network's [safeApiCall], which maps
 * HttpException/IOException/timeout/serialization into [NetworkResult.Error] and rethrows
 * CancellationException so coroutine cancellation keeps working.
 *
 * Tỷ giá is hidden ([ProductFlags.SHOW_CURRENCY], web `SHOW_CURRENCY = false`): while [enabled] is
 * false nothing is sent and the answer is the same 404 `not_available` the server gives. Hilt uses
 * the secondary constructor, so the product flag decides; a test passes [enabled] directly.
 */
@Singleton
class RealRatesRepository internal constructor(
    private val api: RatesApi,
    private val enabled: Boolean,
) : RatesRepository {

    @Inject
    constructor(api: RatesApi) : this(api, ProductFlags.SHOW_CURRENCY)

    override suspend fun getRates(): NetworkResult<Rates> {
        if (!enabled) return NetworkResult.Error(NetworkError.Http(code = 404, message = "not_available"))
        return safeApiCall {
            val dto = api.getRates()
            Rates(values = dto.rates, dateIso = dto.date, fallback = dto.fallback)
        }
    }
}
