package com.tappyai.app.chat

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Test

/** iOS 02/12: the shared text of a place card says the ranking reasons in the reader's language, and not the rating facts the shared line already has. */
class ShareReasonTest {

    private val vi = PlaceCardCopy(
        lang = "vi", reasonRating = "đánh giá %s", reasonReviewCount = "%s lượt đánh giá", reasonPrice = "giá %s", reasonDistance = "cách %s km",
        reasonStars = "%s sao", reasonEta = "đón sau %s phút", reasonDirectPage = "trang đặt trực tiếp", bandUnder = "", bandOver = "", bandRange = "",
    )

    private fun params(json: String) = Json.parseToJsonElement(json) as JsonObject

    private fun view(rating: Double?) = PlacesLiveView(
        domain = "food",
        items = listOf(
            LivePlace(
                id = "p1", name = "Quán A", rating = rating,
                reasons = listOf(
                    LivePlaceReason("rating", "rated 4.3", params("""{"value":4.3}""")),
                    LivePlaceReason("distance", "1.5 km away", params("""{"km":1.5}""")),
                ),
            ),
        ),
    )

    @Test
    fun `the shared reasons are Vietnamese from their params and drop the rating when the line has stars`() {
        assertEquals(listOf("cách 1.5 km"), view(4.3).toShareView(vi).items.single().reasons)
        assertEquals(listOf("đánh giá 4.3", "cách 1.5 km"), view(null).toShareView(vi).items.single().reasons)
    }

    @Test
    fun `without a copy the evidence is passed through as before`() {
        assertEquals(listOf("rated 4.3", "1.5 km away"), view(null).toShareView().items.single().reasons)
    }
}
