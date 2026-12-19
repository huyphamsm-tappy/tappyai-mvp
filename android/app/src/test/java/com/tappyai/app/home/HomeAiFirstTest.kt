package com.tappyai.app.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File

/**
 * The AI-first Home on Android — the V3 contract (approved master mockup, 2026-09-06), carrying
 * forward the limits the owner put on Home at P4-11 (DD-002 / OD-1).
 *
 * Three rules, unchanged since P4-11:
 *   1. asking Tappy is the primary action and comes FIRST;
 *   2. Home is NOT Chat — it renders no thread and streams nothing; every entry navigates;
 *   3. no tool was removed to make either of those true.
 *
 * What changed at V3 is the SHAPE those rules take. The hero is `V3HeroSection` + `V3AskBar`
 * (not `HomeHero`); the tools that P4-11 kept as separate sections (Scan, Content Writer, Music,
 * Tappy Together) are now TILES of one `SmartToolsSection` at the foot of the page; and Fortune
 * (2026-09-14) is a Smart Tools destination rather than a Home section. So this test asserts the
 * rules against the V3 sections and the V3 order, and no longer looks for the P4-11 section names.
 *
 * Asserted against the composable's source rather than through a Compose UI test, for the same
 * reason the web wiring test does: `HomeScreen` is wired to a Hilt ViewModel, resource resolution
 * and a nested NavController, and a Robolectric harness for it would mostly exercise the mocks.
 * This project has been bitten by Robolectric false-greens before. Section ORDER and section
 * INVENTORY are exactly what a source read can establish honestly.
 */
class HomeAiFirstTest {

    private val source: String by lazy {
        var dir: File? = File(".").absoluteFile
        while (dir != null) {
            val f = File(dir, "app/src/main/java/com/tappyai/app/home/HomeScreen.kt")
            // Normalize CRLF → LF: on Windows worktrees the file is checked out with \r\n, and the
            // raw-source scans below (`indexOf("\n}\n", …)`) key off bare LF.
            if (f.isFile) return@lazy f.readText().replace("\r\n", "\n")
            dir = dir.parentFile
        }
        fail("HomeScreen.kt not found above ${File(".").absolutePath}")
        error("unreachable")
    }

    /**
     * The body of the `HomeScreen` composable only — the call sites, in render order. Reading the
     * whole file would also match each section's DEFINITION further down, which says nothing about
     * where it renders.
     */
    private val body: String by lazy {
        val start = source.indexOf("fun HomeScreen(")
        assertTrue("HomeScreen composable must exist", start >= 0)
        val end = source.indexOf("\n}\n", start)
        assertTrue("HomeScreen composable must close", end > start)
        source.substring(start, end)
    }

    /** Index of a section CALL in the composable body, or -1. Whole-name match, so `ToolsSection` cannot hit `SmartToolsSection`. */
    private fun at(section: String): Int =
        Regex("""(?<![A-Za-z0-9_])${Regex.escape(section)}\(""").find(body)?.range?.first ?: -1

    /** Every section call in the body, in render order. */
    private fun renderOrder(): List<String> =
        Regex("""(?<![A-Za-z0-9_])([A-Z][A-Za-z0-9]*(?:Section|Bar|Banner))\(""").findAll(body)
            .map { it.groupValues[1] }.toList()

    /** The source of one private section composable (its definition, not its call). */
    private fun definitionOf(section: String): String {
        val start = source.indexOf("private fun $section(")
        assertTrue("$section must be defined in HomeScreen.kt", start >= 0)
        val end = source.indexOf("\n}\n", start)
        return source.substring(start, if (end > start) end else source.length)
    }

    // ── Rule 1: asking Tappy comes first ────────────────────────────────────────────────────

    @Test
    fun `asking Tappy is the first thing on Home`() {
        val hero = at("V3HeroSection")
        val ask = at("V3AskBar")

        assertTrue("the V3 hero must exist", hero >= 0)
        assertTrue("the ask bar must exist", ask >= 0)
        // The primary AI block, in the mockup's order: greeting, then the ask box.
        assertTrue("the hero comes first", hero < ask)
        // 2026-10-03: "Gợi ý nhanh", "Gợi ý dành cho bạn" and "Ưu đãi hôm nay" were removed from Home.
        for (removed in listOf("V3QuickSuggestionsSection", "V3RecommendationsSection", "V3DealsSection")) {
            assertEquals("$removed is no longer on Home", -1, at(removed))
            assertTrue("$removed is no longer defined", !source.contains("private fun $removed("))
        }
        // Nothing renders above the hero.
        assertEquals("the hero is the first section rendered", "V3HeroSection", renderOrder().first())
    }

    @Test
    fun `the tools sit directly under the ask bar, above "Hoi Tappy thu" (owner's iOS order 2026-11-28)`() {
        // Changed from "the tool drawer closes the page" on purpose: the owner chose ask box → Smart
        // Tools → "Hỏi Tappy thử" on iOS (handoff 4.9) and asked Android to follow. The AI block is
        // still first and the tools are still on Home; only their place moved up.
        val tools = at("SmartToolsSection")
        assertTrue("the tools must still be on Home", tools >= 0)
        val order = renderOrder()
        assertEquals("the tool drawer follows the ask bar", order.indexOf("V3AskBar") + 1, order.indexOf("SmartToolsSection"))
        // Every other content section — the suggestions and Continue — sits below the drawer.
        for (section in listOf("SuggestionsSection", "RecentActivitySection")) {
            val index = at(section)
            assertTrue("$section must exist", index >= 0)
            assertTrue("$section must sit below the tool drawer", index > tools)
        }
    }

    @Test
    fun `Home is exactly the AI block, the tools, the suggestions and Continue (iOS HomeView 29-11)`() {
        // Changed on purpose, 29/11: the owner asked for Home to follow the latest iOS Home, whose
        // body draws only these five blocks. The discovery banner, the Scam Shield section, the
        // community videos and the category row are no longer drawn there (their views stay in
        // the file on both platforms; Scam Shield stays reachable from Smart Tools).
        assertEquals(
            listOf("V3HeroSection", "V3AskBar", "SmartToolsSection", "SuggestionsSection", "RecentActivitySection"),
            renderOrder(),
        )
        for (gone in listOf("V3DiscoverBanner", "V3ScamShieldSection", "CommunityVideosSection", "CategoryChipsSection")) {
            assertEquals("$gone is not drawn on Home any more", -1, at(gone))
        }
    }

    @Test
    fun `Fortune is a Smart Tools destination, not a Home section - Home flows from the categories into the suggestions`() {
        // 2026-09-14: the "Xem bói hôm nay" tiles were removed from Home because the Fortune hub
        // is already a Smart Tools destination; nothing on Home renders it any more.
        assertEquals("no Fortune section call", -1, at("FortuneSection"))
        assertTrue("no Fortune section definition", !source.contains("fun FortuneSection(") && !source.contains("class FortuneEntry("))
        assertTrue("HomeScreen takes no Fortune callbacks", !Regex("""onOpen(Tarot|TuVi|Zodiac)""").containsMatchIn(source))
        val order = renderOrder()
        assertEquals("the tools lead straight into the suggestions", order.indexOf("SmartToolsSection") + 1, order.indexOf("SuggestionsSection"))

        // It is still reachable: the registry lists it, and the Home tab hosts the hub and its
        // three readings on the same routes as before.
        val registry = readSibling("SmartTools.kt")
        assertTrue("the registry still exposes Fortune", registry.contains("SmartTool(SmartToolId.Fortune,"))
        val host = readSibling("HomeTabHost.kt")
        assertTrue("Smart Tools → Fortune hub", host.contains("SmartToolId.Fortune -> navController.navigate(FortuneRoute.Hub)"))
        for (route in listOf("Hub", "Tarot", "TuVi", "Zodiac")) assertTrue("FortuneRoute.$route is hosted", host.contains("composable<FortuneRoute.$route>"))
        assertTrue("the Home tab no longer wires the removed callbacks", !Regex("""onOpen(Tarot|TuVi|Zodiac) = \{ navController\.navigate\(FortuneRoute\.\w+\) \},\s*onOpenTranslate""").containsMatchIn(host))
    }

    private fun readSibling(name: String): String {
        var dir: File? = File(".").absoluteFile
        while (dir != null) {
            val f = File(dir, "app/src/main/java/com/tappyai/app/home/$name")
            if (f.isFile) return f.readText()
            dir = dir.parentFile
        }
        error("$name not found")
    }

    // ── Rule 3: no tool was removed ─────────────────────────────────────────────────────────

    @Test
    fun `no tool was removed to make Home AI-first`() {
        // DD-002: the tools P4-11 kept as their own sections now live as tiles of one drawer. The
        // inventory is the same; a tidy-up that drops one fails here rather than in production.
        // 2026-09-13: the drawer previews the registry's cards (SmartTools.kt), so a tool is named
        // by its registry id here rather than by a string key — the inventory rule is unchanged.
        val drawer = definitionOf("SmartToolsSection")
        val required = mapOf(
            "Scan" to "SmartToolId.Scan",
            "Content Writer" to "SmartToolId.Captions",
            // Music reuse retired (backend endpoints 410) — the Music tile is removed from Home, not de-emphasised.
            "Tappy Together" to "SmartToolId.Together",
            // Canonical since D-series: Home is the entry to Scam Shield, and it must stay one.
            "Scam Shield" to "SmartToolId.Safety",
        )
        val missing = required.filter { (_, key) -> !drawer.contains(key) }.keys.toList()
        assertEquals("DD-002: tools are de-emphasised, never removed", emptyList<String>(), missing)

        // The category row P4-11 also promised to keep left Home on 29/11 (iOS parity, owner): the
        // composable stays defined — nothing was deleted — it is just not drawn.
        assertTrue("the category row's view is kept", source.contains("private fun CategoryChipsSection("))
    }

    // ── Rule 2: Home is not Chat ────────────────────────────────────────────────────────────

    @Test
    fun `Home is not Chat — it navigates rather than rendering a thread`() {
        // Changed 29/11 (iOS `HomeAskBar`): the ask bar is a real field, but it still never answers in place —
        // sending hands the question to Chat (sent there), "+ → attach" opens Chat, "+ → Deep Research" opens Chat in that mode.
        assertTrue(
            "the ask bar must hand the question to Chat, never answer it",
            body.contains("onSend = onOpenChatWithPrefill,") && body.contains("onAttach = { onNavigateToTab(HomeTab.Chat) },") && body.contains("onDeepResearch = onOpenChatDeep,"),
        )
        // None of the chat rendering surfaces belong on Home.
        for (forbidden in listOf("TappyChatBubble", "ChatResponseParser", "streamingText", "TypingIndicator")) {
            assertTrue(
                "Home must not render the conversation itself (found $forbidden)",
                !source.contains(forbidden),
            )
        }
    }

    @Test
    fun `For You is absent rather than empty`() {
        // ND-001: when no existing source can fill the section it is HIDDEN, never padded with
        // placeholder or invented content. Android has no source wired, so there must be no
        // section — and in particular no hard-coded sample items.
        assertTrue(
            "an unbacked For You section must not be rendered at all",
            !source.contains("ForYouSection("),
        )
    }
}
