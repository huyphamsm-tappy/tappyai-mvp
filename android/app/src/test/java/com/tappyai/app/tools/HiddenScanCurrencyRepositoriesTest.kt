package com.tappyai.app.tools

import com.tappyai.app.currency.data.RatesApi
import com.tappyai.app.currency.data.RatesResponseDto
import com.tappyai.app.currency.data.RealRatesRepository
import com.tappyai.app.recommendations.data.RealRecommendationsRepository
import com.tappyai.app.recommendations.data.RecommendationsApi
import com.tappyai.app.recommendations.data.RecommendationsResponseDto
import com.tappyai.app.scan.data.RealScanRepository
import com.tappyai.app.scan.data.ScanApi
import com.tappyai.app.scan.data.ScanRequestDto
import com.tappyai.app.scan.data.ScanResponseDto
import com.tappyai.core.network.NetworkError
import com.tappyai.core.network.NetworkResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Quét, Tỷ giá and the Gợi ý cho bạn page are hidden (`SHOW_SCAN` / `SHOW_CURRENCY` /
 * `SHOW_RECOMMENDATIONS` = false, mirroring the web flags): while hidden no request may leave the
 * phone, and un-hiding must bring the call back (same guarantee as [HiddenToolRepositoriesTest]).
 */
class HiddenScanCurrencyRepositoriesTest {

    private class CountingScanApi : ScanApi {
        var calls = 0
        override suspend fun scan(body: ScanRequestDto): ScanResponseDto { calls++; return ScanResponseDto(text = "x") }
    }

    private class CountingRatesApi : RatesApi {
        var calls = 0
        override suspend fun getRates(): RatesResponseDto { calls++; return RatesResponseDto(rates = mapOf("USD" to 1.0)) }
    }

    private class CountingRecsApi : RecommendationsApi {
        var calls = 0
        override suspend fun getRecommendations(): RecommendationsResponseDto { calls++; return RecommendationsResponseDto() }
    }

    private fun assertNotAvailable(result: NetworkResult<*>) {
        val error = (result as NetworkResult.Error).error as NetworkError.Http
        assertEquals(404, error.code)
        assertEquals("not_available", error.message)
    }

    @Test
    fun `scan sends nothing while hidden and calls the backend once un-hidden`() = runBlocking {
        val hidden = CountingScanApi()
        assertNotAvailable(RealScanRepository(hidden, enabled = false).scan("abc", "image/jpeg"))
        assertEquals(0, hidden.calls)
        val shown = CountingScanApi()
        assertEquals("x", (RealScanRepository(shown, enabled = true).scan("abc", "image/jpeg") as NetworkResult.Success).data)
        assertEquals(1, shown.calls)
    }

    @Test
    fun `currency rates send nothing while hidden and call the backend once un-hidden`() = runBlocking {
        val hidden = CountingRatesApi()
        assertNotAvailable(RealRatesRepository(hidden, enabled = false).getRates())
        assertEquals(0, hidden.calls)
        val shown = CountingRatesApi()
        assertTrue(RealRatesRepository(shown, enabled = true).getRates() is NetworkResult.Success)
        assertEquals(1, shown.calls)
    }

    @Test
    fun `recommendations send nothing while hidden and call the backend once un-hidden`() = runBlocking {
        val hidden = CountingRecsApi()
        assertNotAvailable(RealRecommendationsRepository(hidden, enabled = false).getRecommendations())
        assertEquals(0, hidden.calls)
        val shown = CountingRecsApi()
        assertTrue(RealRecommendationsRepository(shown, enabled = true).getRecommendations() is NetworkResult.Success)
        assertEquals(1, shown.calls)
    }
}
