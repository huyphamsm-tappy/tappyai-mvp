package com.tappyai.app.deals.data

import com.tappyai.app.deals.Deal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Web parity: `src/lib/deals/partnerAllowlist.ts` (owner 2026-11-20). */
class DealPartnerAllowlistTest {

    private fun deal(partner: String) = Deal(
        id = partner, partnerName = partner, category = "c", categoryKey = "k", title = "t", description = null,
        officialUrl = "https://example.com", logoImage = null, discountLabel = null, voucherCode = null, endAt = null,
    )

    @Test
    fun `the four partners match, by prefix and ignoring case and punctuation`() {
        for (n in listOf("Accesstrade", "Accesstrade VN", "Lazada", "lazada.vn", "Agoda", "AGODA", "Vexere", "VeXeRe")) {
            assertTrue(n, isAllowedDealPartner(n))
        }
    }

    @Test
    fun `everything else is dropped, including a name that only contains one of the four`() {
        for (n in listOf("Shopee", "ShopeeFood", "TikTok Shop", "Grab", "Be", "Booking.com", "notagoda", "", "   ")) {
            assertFalse(n, isAllowedDealPartner(n))
        }
        assertFalse(isAllowedDealPartner(null))
    }

    @Test
    fun `the list is filtered in feed order`() {
        val out = onlyAllowedPartners(listOf(deal("Shopee"), deal("Agoda"), deal("Grab"), deal("Lazada"), deal("Accesstrade")))
        assertEquals(listOf("Agoda", "Lazada", "Accesstrade"), out.map { it.partnerName })
    }

    @Test
    fun `the repository applies the allowlist to the feed`() {
        val src = File("src/main/java/com/tappyai/app/deals/data/RealDealsRepository.kt").readText()
        assertTrue(src.contains("onlyAllowedPartners(api.getDeals(languageTag()).deals.map { it.toDomain() })"))
    }
}
