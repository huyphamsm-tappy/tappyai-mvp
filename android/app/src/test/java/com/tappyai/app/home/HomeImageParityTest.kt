package com.tappyai.app.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.random.Random

/**
 * Home image parity: the Home sections that carry visual assets on the web carry the SAME assets on Android.
 *
 *  · "Hỏi Tappy thử" — five cards drawn the web's way (29/11, iOS `HomeSuggestionsSection`): `getDynamicPrompts`
 *    for the hour and weekday in Vietnam time, then `assignCardArt` over the web's photographs
 *    (the `public/home/inspire` and `public/home/topics` folders) and the Tappy poses.
 *  · "Ưu đãi hôm nay" — the web Deals card's `BrandLogo`, through the `PartnerMark` the Deals screen already draws.
 *
 * The assignment rule and the prompt engine run for real (ports of the web's, with the web's own cases); the
 * assets are compared byte-for-byte with the web files and the prompt wording with `suggestedPrompts.ts`; the
 * cards are pinned by source.
 */
class HomeImageParityTest {

    private fun root(): File = generateSequence(File(".").absoluteFile) { it.parentFile }
        .first { File(it, "app/src/main/java/com/tappyai/app").isDirectory }
    private fun src(rel: String): String = File(root(), rel).readText().replace(Regex("(?m)^\\s*//.*$"), "")
    private fun repo(rel: String): File = File(root().parentFile, rel)

    private val home get() = src("app/src/main/java/com/tappyai/app/home/HomeScreen.kt")

    // ── the art rule is the web's (port of `assignCardArt`, the same cases iOS pins) ──

    private fun card(category: String, topic: String? = null) = HomeCardArt.Card(category, topic)

    @Test
    fun `a photograph card gets its category's own scene first, a duplicate category its next variant`() {
        val out = HomeCardArt.assign(listOf(card("food"), card("entertainment"), card("food"), card("travel"), card("shopping")))
        assertEquals("/home/inspire/food.webp", out[0])
        assertEquals("/home/inspire/entertainment.webp", out[1])
        assertEquals("second food card: another food photograph, never the same picture", "/home/inspire/food-2.webp", out[2])
        assertEquals("/home/inspire/travel.webp", out[3])
        assertEquals("/home/inspire/shopping.webp", out[4])
        assertEquals("every card a different picture", 5, out.toSet().size)
    }

    @Test
    fun `any-topic cards take their topic photograph, then a neutral mascot pose rotated by position`() {
        val out = HomeCardArt.assign(listOf(card("general", "money"), card("general", "money"), card("general", "money"), card("general", "tech"), card("general", "tech")))
        assertEquals("/home/topics/money.webp", out[0])
        assertEquals("/home/topics/money-2.webp", out[1])
        assertEquals("topic exhausted: a mascot pose, not a repeat", "/tappy/thinking.png", out[2])
        assertEquals("/home/topics/tech.webp", out[3])
        assertEquals("/tappy/speaking.png", out[4])
        assertTrue(HomeCardArt.isMascot(out[2]) && !HomeCardArt.isMascot(out[0]))
    }

    @Test
    fun `an unknown category takes the next free pool scene from its position, and an empty list is empty`() {
        val out = HomeCardArt.assign(listOf(card("travel"), card("mystery"), card("food")))
        assertEquals("/home/inspire/travel.webp", out[0])
        assertEquals(3, out.toSet().size)
        assertEquals(emptyList<String>(), HomeCardArt.assign(emptyList()))
        assertEquals("the pool is the web's ART_POOL: food, travel, shopping, spa, entertainment, three each", 15, HomeCardArt.pool.size)
        assertEquals("/home/inspire/food.webp", HomeCardArt.pool.first())
    }

    @Test
    fun `every art id the rule can hand out has a bundled drawable`() {
        val ids = HomeCardArt.pool + HomeCardArt.topicArt.values.flatten() + HomeCardArt.neutralMascot
        assertEquals(15 + 14 + 5, ids.size)
        assertEquals("a drawable for each id", ids, ids.filter { homeCardArtRes(it) != null })
    }

    // ── the assets are the web's ──

    @Test
    fun `the home photographs are byte-identical copies of public home inspire and topics`() {
        val android = File(root(), "app/src/main/res/drawable-nodpi")
        for (id in HomeCardArt.pool + HomeCardArt.topicArt.values.flatten()) {
            val web = repo("public$id")
            val name = id.removePrefix("/home/").replace("inspire/", "home_inspire_").replace("topics/", "home_topic_").replace('-', '_')
            val file = File(android, name)
            assertTrue("$id exists on the web", web.isFile)
            assertTrue("$name exists on Android", file.isFile)
            assertTrue("$name is the web file, byte for byte", web.readBytes().contentEquals(file.readBytes()))
        }
    }

    @Test
    fun `the brand marks Android ships are the registry's nine, one per web brand asset`() {
        val web = repo("public/brands").listFiles()!!.filter { it.isFile }.map { it.nameWithoutExtension }.toSet()
        val android = File(root(), "app/src/main/assets/brands").listFiles()!!.map { it.nameWithoutExtension }.toSet()
        // Nine since d2276cd (21/11) added the official Vexere and Lazada marks on web and Android.
        assertEquals(setOf("agoda", "be", "booking", "grab", "lazada", "shopee", "shopeefood", "tiktok-shop", "vexere"), web)
        assertEquals("every web brand mark has its Android counterpart (PNG renditions of the SVGs)", web, android)
    }

    // ── the prompt engine is the web's ──

    @Test
    fun `every prompt Android carries is worded exactly as the web's suggestedPrompts`() {
        val web = repo("src/lib/suggestedPrompts.ts").readText()
        val all = with(HomeSuggestedPrompts) { witty + morning + lunch + afternoon + evening + night + weekday + thuFri + weekend + discovery + general }
        assertEquals("the web's pools, all of them", 12 + 9 + 8 + 9 + 9 + 9 + 4 + 5 + 8 + 8 + 16, all.size)
        for (item in all) {
            assertTrue("web has «${item.text}»", web.contains(item.text))
            assertTrue("web has «${item.textEn}»", web.contains(item.textEn))
        }
    }

    @Test
    fun `a draw is five cards, at least three of them any-topic, alternating from an any-topic card, with no repeated text`() {
        repeat(40) { seed ->
            val hour = seed % 24
            val day = seed % 7
            val cards = HomeSuggestedPrompts.get(hour, day, 5, Random(seed))
            assertEquals(5, cards.size)
            assertEquals("no repeated prompt", 5, cards.map { it.text }.toSet().size)
            assertTrue("the strip is at least half any-topic", cards.count { it.category == "general" } >= 3)
            assertEquals("any-topic first, then alternating", "general", cards[0].category)
            assertTrue("a general card carries its topic", cards.filter { it.category == "general" }.all { it.topic != null })
        }
        // Hour and weekday are Vietnam time: 17:00 UTC is midnight of the next day there.
        val (hour, day) = HomeSuggestedPrompts.vietnamHourAndDay(java.time.Instant.parse("2026-11-28T17:30:00Z").toEpochMilli())
        assertEquals(0, hour)
        assertEquals("29/11/2026 is a Sunday", 0, day)
    }

    // ── the cards ──

    @Test
    fun `the suggestion card is the web for-you tile - art, category badge, emoji badge, unclamped text - and five of them are drawn`() {
        val card = home.substring(home.indexOf("private fun SuggestionCard("), home.indexOf("private fun suggestionCategoryLabel("))
        assertTrue("the art box is 94dp like the web", card.contains(".height(94.dp)"))
        assertTrue("photos crop, a mascot pose is fitted with 8dp inside a deep-blue gradient", card.contains("ContentScale.Fit else ContentScale.Crop") && card.contains("padding(8.dp)") && card.contains("0xFF1B2A5E"))
        assertTrue("the category badge on the art", card.contains("suggestionCategoryLabel(suggestion.category)?.let") && card.contains("stringResource(labelRes).uppercase()"))
        assertTrue("the emoji is a small badge, not the picture", card.contains(".size(32.dp)") && card.contains("Text(text = suggestion.emoji, fontSize = 15.sp)"))
        assertFalse("the old 64dp emoji header is gone", card.contains("fontSize = 30.sp"))
        assertTrue("the tap sends the prompt, which is not clamped", card.contains(".clickable { onClick(text) }") && !card.contains("maxLines"))
        val section = home.substring(home.indexOf("private fun SuggestionsSection("), home.indexOf("private fun SuggestionCard("))
        assertTrue("drawn per appearance by the web engine, then the web art rule", section.contains("HomeSuggestedPrompts.get(") && section.contains("HomeCardArt.assign(") && section.contains("private const val SUGGESTION_COUNT = 5"))
    }

    @Test
    fun `the Deals screen draws the partner mark - registry logo, then the deal's image, then a monogram (Home no longer has a deals rail)`() {
        assertFalse("2026-10-03: Home has no deal card any more", home.contains("V3DealCard(") || home.contains("V3DealsSection("))
        val deals = src("app/src/main/java/com/tappyai/app/deals/DealsScreen.kt")
        val mark = deals.substring(deals.indexOf("internal fun PartnerMark("), deals.indexOf("internal fun PartnerMark(") + 1600)
        assertTrue("1. registry mark", mark.contains("if (hasBrandLogo(deal.partnerName)) {") && mark.contains("BrandLogo(partnerName = deal.partnerName, size = size, decorative = true)"))
        assertTrue("2. the deal's own image, with the monogram on a load failure", mark.contains("url = logo,") && mark.contains("onError = monogram,"))
        assertTrue("3. the monogram", mark.contains("deal.partnerName.trim().take(1).uppercase()"))
    }
}
