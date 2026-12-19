package com.tappyai.app.chat

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Test

/** iOS 9391ad6 / web `reasonText.ts`: a shopping reason is worded from its params in the app language, and a rating fact is not repeated under a rating line. */
class ShoppingReasonTest {

    private val vi = PlaceCardCopy(
        lang = "vi", reasonRating = "đánh giá %s", reasonReviewCount = "%s lượt đánh giá", reasonPrice = "giá %s", reasonDistance = "cách %s km",
        reasonStars = "%s sao", reasonEta = "đón sau %s phút", reasonDirectPage = "trang đặt trực tiếp", bandUnder = "", bandOver = "", bandRange = "",
    )

    private fun params(json: String): JsonObject = Json.parseToJsonElement(json) as JsonObject

    @Test
    fun `reasons are said in Vietnamese from their params, and fall back to the evidence`() {
        val reasons = listOf(
            ShoppingReason("price", "priced 15900000 VND", params("""{"priceVnd":15900000}""")),
            ShoppingReason("eta", "pickup in 5 min", params("""{"minutes":5}""")),
            ShoppingReason("wifi", "has wifi", null),
            ShoppingReason("distance", "1.5 km away", null),
        )
        assertEquals(listOf("giá 15,9 triệu", "đón sau 5 phút", "has wifi", "1.5 km away"), vi.shoppingReasonList(reasons, hasRatingLine = false))
    }

    @Test
    fun `rating and review count are left out when the card shows its rating line`() {
        val reasons = listOf(
            ShoppingReason("rating", "rated 4.3", params("""{"value":4.3}""")),
            ShoppingReason("reviewCount", "255 reviews", params("""{"count":255}""")),
            ShoppingReason("directPage", "direct booking page", null),
        )
        assertEquals(listOf("trang đặt trực tiếp"), vi.shoppingReasonList(reasons, hasRatingLine = true))
        assertEquals(listOf("đánh giá 4.3", "255 lượt đánh giá", "trang đặt trực tiếp"), vi.shoppingReasonList(reasons, hasRatingLine = false))
    }
}
