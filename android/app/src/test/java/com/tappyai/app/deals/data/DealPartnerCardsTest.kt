package com.tappyai.app.deals.data

import com.tappyai.app.deals.partnerDescriptionRes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * `GET /api/deals/partners` -> the partner cards (iOS `DealPartnerCards.swift`, web `PartnerCard`).
 * The server returns four (Traveloka, Vexere, Agoda, Lazada); the web/iOS allowlist drops Traveloka.
 */
class DealPartnerCardsTest {

    private val base = "https://www.tappyai.com/"

    private fun dto(id: String, name: String, url: String = "https://example.com/x") =
        DealPartnerDto(providerId = id, partnerName = name, descriptionKey = "deals.partner.$id", url = url)

    private val serverFour = listOf(
        dto("traveloka", "Traveloka"), dto("vexere", "Vexere"), dto("agoda", "Agoda"), dto("lazada", "Lazada"),
    )

    @Test
    fun `the four server partners become Vexere, Agoda, Lazada in server order - Traveloka is dropped like on the web`() {
        val cards = partnerCardsFrom(serverFour, base)
        assertEquals(listOf("vexere", "agoda", "lazada"), cards.map { it.providerId })
        assertEquals(listOf("Vexere", "Agoda", "Lazada"), cards.map { it.partnerName })
    }

    @Test
    fun `one card per provider and none without an id or a name`() {
        val cards = partnerCardsFrom(
            listOf(dto("agoda", "Agoda"), dto("agoda", "Agoda"), dto("", "Lazada"), dto("lazada", "  ")), base,
        )
        assertEquals(listOf("agoda"), cards.map { it.providerId })
    }

    @Test
    fun `an absolute https link is kept, anything else opens nothing`() {
        assertEquals("https://vexere.com/vi-VN?aid=380", resolvePartnerLink(" https://vexere.com/vi-VN?aid=380 ", base))
        for (bad in listOf("", "   ", "http://vexere.com", "javascript:alert(1)", "tel:123", "intent://x#Intent;end", "https://", "//evil.com/x", "https://a b.com", "ftp://x.com", "vexere.com")) {
            assertNull(bad, resolvePartnerLink(bad, base))
        }
        assertNull(resolvePartnerLink(null, base))
    }

    @Test
    fun `a path on the server's own origin is resolved against the base and held to https`() {
        assertEquals("https://www.tappyai.com/go/at?p=1&s=abc", resolvePartnerLink("/go/at?p=1&s=abc", base))
        assertEquals("https://www.tappyai.com/go/at", resolvePartnerLink("/go/at", "https://www.tappyai.com"))
        // Not https once resolved (a debug loopback base): opens nothing.
        assertNull(resolvePartnerLink("/go/at", "http://localhost:3000/"))
        assertNull(resolvePartnerLink("/go/a t", base))
        assertNull(resolvePartnerLink("/go/at", "not a url"))
    }

    @Test
    fun `the card keeps the resolved link or null`() {
        val cards = partnerCardsFrom(listOf(dto("agoda", "Agoda", "javascript:x"), dto("lazada", "Lazada", "/go/at?x=1")), base)
        assertNull(cards[0].url)
        assertEquals("https://www.tappyai.com/go/at?x=1", cards[1].url)
    }

    @Test
    fun `every description key maps to a string, an unknown key to none`() {
        for (id in listOf("traveloka", "vexere", "agoda", "lazada")) assertNotNull(id, partnerDescriptionRes("deals.partner.$id"))
        assertNull(partnerDescriptionRes("deals.partner.unknown"))
        assertNull(partnerDescriptionRes(""))
    }

    private fun names(path: String): Set<String> =
        Regex("""<string name="([^"]+)"""").findAll(File(path).readText()).map { it.groupValues[1] }.toSet()

    @Test
    fun `the partner strings exist in both languages under the same names and say what the web says`() {
        val en = names("src/main/res/values/strings_deals.xml")
        val vi = names("src/main/res/values-vi/strings_deals.xml")
        assertEquals("the vi and en deal string names must match", en, vi)
        val partnerNames = listOf(
            "deals_partners_title", "deals_partners_hint", "deals_partner_cta",
            "deals_partner_traveloka", "deals_partner_vexere", "deals_partner_agoda", "deals_partner_lazada",
        )
        for (n in partnerNames) assertTrue(n, n in en)
        val vietnamese = File("src/main/res/values-vi/strings_deals.xml").readText()
        assertTrue(vietnamese.contains("Đặt chỗ qua đối tác của Tappy"))
        assertTrue(vietnamese.contains("Mở %1\$s"))
        val english = File("src/main/res/values/strings_deals.xml").readText()
        assertTrue(english.contains("Book through Tappy partners"))
        assertTrue(english.contains("Open %1\$s"))
    }
}
