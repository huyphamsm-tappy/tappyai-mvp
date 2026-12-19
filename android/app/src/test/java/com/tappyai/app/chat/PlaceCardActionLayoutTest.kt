package com.tappyai.app.chat

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** iOS 79b5485 / 6d63cf0: what the place card's button area draws, from the server's ordered actions. */
class PlaceCardActionLayoutTest {
    private fun a(kind: String, urlKind: String = "direct", attributed: Boolean? = null, url: String = "https://example.com/$kind") =
        PlaceCardAction(kind = kind, urlKind = urlKind, url = url, labelKey = "k", attributed = attributed)

    private fun stay(url: String?) = StayOffer("Agoda", 1_200_000.0, "VND", "per_night", null, null, "2026-11-20T02:30:00Z", url)

    @Test
    fun `a keyword search is never the lead, a direct booking is`() {
        assertTrue(!isLeadAction(a("delivery", urlKind = "search")))
        assertTrue(!isLeadAction(a("booking", urlKind = "search")))
        assertTrue(isLeadAction(a("delivery", urlKind = "direct")))
        assertTrue(isLeadAction(a("booking")))
    }

    @Test
    fun `a search action first means no lead, and it still shows as an outline booking button`() {
        val search = a("delivery", urlKind = "search")
        val l = cardActionLayout(listOf(search, a("maps"), a("call")), null)
        assertNull(l.lead)
        assertEquals(listOf(search), l.moreBooks)
    }

    @Test
    fun `the hotel's own booking page draws when no lead leads, and only with an https address`() {
        val l = cardActionLayout(listOf(a("maps"), a("website")), stay("https://www.agoda.com/h1"))
        assertEquals("https://www.agoda.com/h1", l.stayBookUrl)
        assertEquals("Agoda", l.stayBookPlatform)
        assertNull(cardActionLayout(listOf(a("maps")), stay(null)).stayBookUrl)
        assertNull(cardActionLayout(listOf(a("maps")), null).stayBookUrl)
        // a direct booking action leads instead: one booking button per card
        assertNull(cardActionLayout(listOf(a("booking"), a("maps")), stay("https://www.agoda.com/h1")).stayBookUrl)
    }

    @Test
    fun `reviews only when the server vouches for them, or the place's own social page`() {
        val ok = a("review", attributed = true)
        val search = a("review", attributed = false)
        val unknown = a("review")
        val social = a("social")
        val socialSearch = a("social", urlKind = "search")
        val l = cardActionLayout(listOf(a("maps"), search, ok, unknown, social, socialSearch), null)
        assertEquals(listOf(ok, social), l.reviews)
    }

    @Test
    fun `the utility row takes maps website and call, the first of each`() {
        val maps = a("directions")
        val web = a("website")
        val call = a("call")
        val l = cardActionLayout(listOf(web, a("website"), call, maps), null)
        assertEquals(maps, l.maps)
        assertEquals(web, l.website)
        assertEquals(call, l.call)
        assertNull(l.lead)
    }

    @Test
    fun `a lead keeps out of the website slot and extra bookings keep their own buttons`() {
        val lead = a("order")
        val more = a("ticket")
        val l = cardActionLayout(listOf(lead, a("website"), more), null)
        assertEquals(lead, l.lead)
        assertEquals(listOf(more), l.moreBooks)
        assertEquals("website", l.website?.kind)
    }

    @Test
    fun `the offer reads the https url of THIS hotel and drops anything else`() {
        val json = Json { ignoreUnknownKeys = true }
        fun read(url: String) = readStayOffer(json.parseToJsonElement("""{"platform":"Agoda","amount":1,"currency":"VND","unit":"total","checkedAt":"2026-11-20T02:30:00Z","url":$url}"""))
        assertEquals("https://www.agoda.com/h", read("\"https://www.agoda.com/h\"")!!.url)
        assertNull(read("\"http://www.agoda.com/h\"")!!.url)
        assertNull(read("\"javascript:alert(1)\"")!!.url)
        assertNull(read("5")!!.url)
    }
}
