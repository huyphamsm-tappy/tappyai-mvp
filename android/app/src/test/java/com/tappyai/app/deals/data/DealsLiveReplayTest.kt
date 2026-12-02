package com.tappyai.app.deals.data

import com.tappyai.app.deals.PromoCountdown
import com.tappyai.app.deals.dealsForGrid
import com.tappyai.app.deals.distinctPartners
import com.tappyai.app.deals.promoCountdown
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.Instant

/**
 * Replays the REAL responses of `GET https://www.tappyai.com/api/deals?lang=vi` and
 * `/api/deals/partners?lang=vi` captured 2026-12-02 (public, no login, no personal data) through the
 * same DTO -> allowlist -> grid path the screen uses.
 *
 * What it pins: the live feed has 11 rows; the allowlist (same as the web's) keeps Shopee's generic row,
 * Agoda and the four real Accesstrade-Shopee offers (voucher code + discount label + banner + end date);
 * all of them reach the grid (an `isFeatured` filter used to hide the four real offers), the platform
 * rail has one Shopee tile, and the numeric-offset end date `+00:00` yields a countdown.
 */
class DealsLiveReplayTest {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private fun res(name: String) =
        File(javaClass.classLoader!!.getResource("deals-live/$name")!!.toURI()).readText()

    private val deals = json.decodeFromString<DealsResponseDto>(res("deals-20261202.json"))
        .deals.map { it.toDomain() }
    private val shown = onlyAllowedPartners(deals)

    @Test
    fun `live feed decodes with every field and the allowlist keeps Shopee Agoda and the real offers`() {
        assertEquals(11, deals.size)
        assertTrue(deals.all { it.id.isNotBlank() && it.officialUrl.startsWith("https://") && it.partnerName.isNotBlank() })
        // "ShopeeFood" stays: the rule is "begins with" (same on the web), so it rides with Shopee.
        assertEquals(listOf("Shopee", "ShopeeFood", "Agoda", "Shopee", "Shopee", "Shopee", "Shopee"), shown.map { it.partnerName })
        // TikTok Shop, Grab, Be and Booking.com are not on the owner's list (same on web and iOS).
        assertFalse(shown.any { it.partnerName in setOf("TikTok Shop", "Grab", "Be", "Booking.com") })
    }

    @Test
    fun `every real offer reaches the grid with its code label and end date`() {
        val grid = dealsForGrid(shown)
        assertEquals(shown.size, grid.size)
        val offers = grid.filter { it.voucherCode != null }
        assertEquals(listOf("LINLY21", "LINLY61", "WMFODL121", "THOIN12X"), offers.map { it.voucherCode })
        assertTrue(offers.all { !it.discountLabel.isNullOrBlank() && !it.endAt.isNullOrBlank() && !it.bannerImage.isNullOrBlank() })
        assertFalse("the real offers are not featured, so a featured-only grid would hide them", offers.any { it.isFeatured })
    }

    @Test
    fun `the platform rail has one tile per partner not one per offer`() {
        assertEquals(listOf("Shopee", "ShopeeFood", "Agoda"), distinctPartners(shown).map { it.partnerName })
    }

    @Test
    fun `the numeric offset end date of a real offer gives a countdown`() {
        val offer = shown.first { it.voucherCode == "LINLY21" }
        assertEquals("2026-12-04T16:59:59+00:00", offer.endAt)
        val twoDaysBefore = Instant.parse("2026-12-02T16:59:59Z").toEpochMilli()
        assertEquals(PromoCountdown.Days(2), promoCountdown(offer.endAt, twoDaysBefore))
        assertEquals(PromoCountdown.Soon, promoCountdown(offer.endAt, Instant.parse("2026-12-04T10:00:00Z").toEpochMilli()))
        assertEquals(PromoCountdown.None, promoCountdown(offer.endAt, Instant.parse("2026-12-05T00:00:00Z").toEpochMilli()))
        assertEquals(PromoCountdown.Days(2), promoCountdown("2026-12-04T16:59:59Z", twoDaysBefore))
    }

    @Test
    fun `live partner cards keep Vexere Agoda and Lazada with https links and drop Traveloka`() {
        val dtos = json.decodeFromString<DealPartnersResponseDto>(res("partners-20261202.json")).partners
        assertEquals(4, dtos.size)
        val cards = partnerCardsFrom(dtos, "https://www.tappyai.com")
        assertEquals(listOf("vexere", "agoda", "lazada"), cards.map { it.providerId })
        cards.forEach { assertNotNull(it.url); assertTrue(it.url!!.startsWith("https://")) }
        assertTrue(cards.all { it.descriptionKey.startsWith("deals.partner.") })
    }
}
