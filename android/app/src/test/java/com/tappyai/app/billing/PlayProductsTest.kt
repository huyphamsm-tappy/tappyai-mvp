package com.tappyai.app.billing

import com.tappyai.app.config.ProductFlagsDto
import com.tappyai.app.membership.PlanRow
import com.tappyai.app.membership.visiblePlanRows
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure rules of the Google Play layer: product ids, offer token, formatted prices, account hash, and the buy gate. */
class PlayProductsTest {

    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }

    @Test fun `each plan row maps to its Play product id and back`() {
        assertEquals("tappy_pip_1w", PlayProducts.productIdFor(PlanRow.Momo))
        assertEquals("tappy_momo_1m", PlayProducts.productIdFor(PlanRow.Coco1m))
        assertEquals("tappy_promax_1m", PlayProducts.productIdFor(PlanRow.Tappy1m))
        assertEquals("tappy_coco_3m", PlayProducts.productIdFor(PlanRow.Coco3m))
        assertEquals("tappy_promax_3m", PlayProducts.productIdFor(PlanRow.Tappy3m))
        for (plan in PlanRow.entries) assertEquals(plan, PlayProducts.planFor(PlayProducts.productIdFor(plan)))
        assertNull(PlayProducts.planFor("tappy_milo_6m"))
        assertNull(PlayProducts.planFor("com.tappyai.ios.pro.monthly"))
        assertNull(PlayProducts.planFor(""))
    }

    @Test fun `four subscriptions and one one-time product, no overlap, five distinct ids`() {
        assertEquals(4, PlayProducts.subsIds.size)
        assertEquals(listOf("tappy_pip_1w"), PlayProducts.inAppIds)
        assertEquals(5, (PlayProducts.subsIds + PlayProducts.inAppIds).toSet().size)
        assertEquals(PlanRow.entries.map { PlayProducts.productIdFor(it) }.toSet(), (PlayProducts.subsIds + PlayProducts.inAppIds).toSet())
        // the one-time plan is exactly the trial row
        assertEquals(PlanRow.entries.filter { it.oneTimeTrial }, PlanRow.entries.filter { PlayProducts.isInApp(it) })
    }

    @Test fun `a subscription uses the first usable offer token`() {
        assertEquals("a", PlayProducts.pickOfferToken(listOf("a", "b")))
        assertEquals("b", PlayProducts.pickOfferToken(listOf(null, "", "  ", "b", "c")))
        assertNull(PlayProducts.pickOfferToken(emptyList()))
        assertNull(PlayProducts.pickOfferToken(null))
        assertNull(PlayProducts.pickOfferToken(listOf(null, " ")))
    }

    @Test fun `the shown price is Google's formatted recurring price, or null`() {
        // a free-trial phase comes first; the recurring (last) phase is the price of the plan
        assertEquals("225.000 ₫", PlayProducts.recurringFormattedPrice(listOf("0 ₫", "225.000 ₫")))
        assertEquals("$9.99", PlayProducts.recurringFormattedPrice(listOf("$9.99")))
        assertNull(PlayProducts.recurringFormattedPrice(emptyList()))
        assertNull(PlayProducts.recurringFormattedPrice(null))
        assertNull(PlayProducts.recurringFormattedPrice(listOf(null, "")))
    }

    @Test fun `the store price provider returns null until Play answered and never invents an amount`() {
        val empty = PlayStorePriceProvider({ emptyMap() }, kotlinx.coroutines.flow.emptyFlow())
        for (plan in PlanRow.entries) assertNull(empty.priceFor(plan))
        val some = PlayStorePriceProvider({ mapOf("tappy_momo_1m" to "225.000 ₫", "tappy_promax_1m" to " ") }, kotlinx.coroutines.flow.emptyFlow())
        assertEquals("225.000 ₫", some.priceFor(PlanRow.Coco1m))
        assertNull("blank is no price", some.priceFor(PlanRow.Tappy1m))
        assertNull(some.priceFor(PlanRow.Coco3m))
    }

    @Test fun `the account id sent to Play is a 64-char SHA-256 hex, never the raw id`() {
        // SHA-256("abc")
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", PlayProducts.obfuscatedAccountId("abc"))
        assertEquals(PlayProducts.obfuscatedAccountId("ABC"), PlayProducts.obfuscatedAccountId(" abc "))
        val id = "8f14e45f-ceea-467f-a0e6-1d7a3b5c9e01"
        val hashed = PlayProducts.obfuscatedAccountId(id)
        assertEquals(64, hashed.length)
        assertTrue(Regex("^[0-9a-f]{64}$").matches(hashed))
        assertFalse(hashed.contains("8f14e45f"))
    }

    @Test fun `buying is closed unless the server flag, sale, sign-in and a store price all hold`() {
        fun gate(flag: Boolean = true, sale: Boolean = true, signedIn: Boolean = true, pipUsed: Boolean = false, plan: PlanRow = PlanRow.Coco1m, price: String? = "225.000 ₫") =
            PurchaseGate.canBuy(flag, sale, signedIn, pipUsed, plan, price)
        assertTrue(gate())
        assertFalse("flag absent/false", gate(flag = false))
        assertFalse("plans not on sale", gate(sale = false))
        assertFalse("visitor", gate(signedIn = false))
        assertFalse("no store price", gate(price = null))
        assertFalse("blank price", gate(price = " "))
    }

    @Test fun `the 7-day plan is offered and bought only for a signed-in account that has not used it`() {
        assertTrue(PlanRow.Momo in visiblePlanRows(signedIn = true, pipUsed = false))
        assertFalse(PlanRow.Momo in visiblePlanRows(signedIn = false, pipUsed = false))
        assertFalse(PlanRow.Momo in visiblePlanRows(signedIn = true, pipUsed = true))
        assertTrue(PurchaseGate.canBuy(true, true, true, false, PlanRow.Momo, "25.000 ₫"))
        assertFalse(PurchaseGate.canBuy(true, true, true, true, PlanRow.Momo, "25.000 ₫"))
        assertFalse(PurchaseGate.canBuy(true, true, false, false, PlanRow.Momo, "25.000 ₫"))
        // a paid plan does not depend on pipUsed
        assertTrue(PurchaseGate.canBuy(true, true, true, true, PlanRow.Tappy3m, "799.000 ₫"))
    }

    @Test fun `the server flag googlePlayPurchases is closed when absent, false, or unreadable`() {
        assertTrue(json.decodeFromString<ProductFlagsDto>("""{"flags":{"googlePlayPurchases":true}}""").flags.googlePlayPurchases)
        assertFalse(json.decodeFromString<ProductFlagsDto>("""{"flags":{"googlePlayPurchases":false}}""").flags.googlePlayPurchases)
        assertFalse("absent key", json.decodeFromString<ProductFlagsDto>("""{"flags":{"subscriptions":true}}""").flags.googlePlayPurchases)
        assertFalse("no flags block", json.decodeFromString<ProductFlagsDto>("""{}""").flags.googlePlayPurchases)
    }
}
