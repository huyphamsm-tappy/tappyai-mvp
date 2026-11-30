package com.tappyai.app.chat

import com.tappyai.app.config.ProductFlagsDto
import com.tappyai.app.membership.data.SubscriptionDto
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The Pro note under a finished answer (web ProUpsellNote, 17/11/2026): drawn only for a Free account or an anonymous visitor, and
 * only while plans are on sale. Pure checks - no Compose.
 */
class ProUpsellNoteTest {
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }

    @Test
    fun `Free and a visitor see it while plans are on sale`() {
        assertTrue(shouldShowProNote(subscriptionsOnSale = true, plan = "free"))
        assertTrue("an anonymous session is reported as the free tier", shouldShowProNote(true, "guest"))
    }

    @Test
    fun `plans not on sale draws nothing, whatever the plan`() {
        assertFalse(shouldShowProNote(subscriptionsOnSale = false, plan = "free"))
        assertFalse(shouldShowProNote(false, "guest"))
    }

    @Test
    fun `a paid plan never sees it`() {
        for (paid in listOf("pip", "coco", "tappy", "sunny", "pro", "momo")) assertFalse(paid, shouldShowProNote(true, paid))
    }

    @Test
    fun `an unknown or failed plan read draws nothing - the note is an offer, never a guess`() {
        assertFalse(shouldShowProNote(true, null))
        assertFalse(shouldShowProNote(true, ""))
        assertFalse(shouldShowProNote(true, "Free")) // exact server word only
    }

    @Test
    fun `the sale flag reads from config flags and fails closed`() {
        assertTrue(json.decodeFromString<ProductFlagsDto>("""{"flags":{"publicShare":false,"subscriptions":true,"other":1}}""").flags.subscriptions)
        assertFalse(json.decodeFromString<ProductFlagsDto>("""{"flags":{"publicShare":true}}""").flags.subscriptions)
        assertFalse(json.decodeFromString<ProductFlagsDto>("""{}""").flags.subscriptions)
    }

    @Test
    fun `the plan word comes from GET api-subscription`() {
        assertEquals("free", json.decodeFromString<SubscriptionDto>("""{"plan":"free","isPro":false,"isAnonymous":true}""").plan)
        assertEquals(null, json.decodeFromString<SubscriptionDto>("""{"isPro":true}""").plan)
    }

    @Test
    fun `the copy is the web's pres proNote, in both languages`() {
        fun read(path: String) = Regex("""<string name="([^"]+)"[^>]*>(.*?)</string>""").findAll(File(path).readText())
            .associate { it.groupValues[1] to it.groupValues[2] }
        val vi = read("src/main/res/values-vi/strings_chat.xml")
        val en = read("src/main/res/values/strings_chat.xml")
        assertEquals("Dùng gói Pro để có câu trả lời thông minh hơn và dữ liệu chính xác hơn.", vi["pres_pro_note"])
        assertEquals("Xem gói Pro", vi["pres_pro_note_cta"])
        assertEquals("Use the Pro plan for smarter answers and more accurate data.", en["pres_pro_note"])
        assertEquals("See the Pro plan", en["pres_pro_note_cta"])
    }

    @Test
    fun `the note sits under finished answers only and the Plans route opens from chat`() {
        val chat = File("src/main/java/com/tappyai/app/chat/ChatScreen.kt").readText()
        assertTrue(chat.contains("if (showProNote && !isResponding && !message.isError)"))
        val shell = File("src/main/java/com/tappyai/app/home/HomeShellScreen.kt").readText()
        assertTrue(shell.contains("onOpenMembership = { navController.navigate(HomeRoute.Membership) }"))
        assertTrue(shell.contains("composable<HomeRoute.Membership>"))
        // 30/11/2026: the Profile entry is no longer a hidden constant; it is the plan card, which draws only while `flags.subscriptions` is on
        val profile = File("src/main/java/com/tappyai/app/profile/ProfileScreen.kt").readText()
        assertTrue(!profile.contains("SHOW_PRO_UPGRADE ="))
        assertTrue(profile.contains("ProfilePlanCard(state = planViewModel.card, onOpen = onOpenMembership)"))
    }
}
