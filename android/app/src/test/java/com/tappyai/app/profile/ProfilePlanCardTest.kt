package com.tappyai.app.profile

import com.tappyai.app.R
import com.tappyai.app.membership.data.MyPlanDto
import com.tappyai.app.membership.data.MySubscriptionDto
import com.tappyai.app.membership.data.MyPlanIdDto
import com.tappyai.app.membership.data.MyPlanSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The Tôi tab's way into the Plans screen (owner UAT 30/11/2026: "no way to upgrade, unlike iOS"). The web's
 * `AccountPlanCard`: nothing unless plans are on sale AND the server answered; "Nâng cấp Tappy" without a
 * live plan (a visitor included); the plan's name, "Đang hoạt động" and the end date with one.
 */
class ProfilePlanCardTest {

    private fun sum(state: String?, name: String? = null, end: String? = null) = MyPlanSummary(state, name, end)

    @Test
    fun `plans off or an unknown answer draws nothing`() {
        assertEquals(PlanCardState.Hidden, planCardState(onSale = false, summary = sum("ACTIVE", "Coco")))
        assertEquals(PlanCardState.Hidden, planCardState(onSale = false, summary = null))
        assertEquals(PlanCardState.Hidden, planCardState(onSale = true, summary = null))
    }

    @Test
    fun `no live plan offers the upgrade, a visitor included`() {
        for (state in listOf("NONE", "EXPIRED", "CANCELLED", "PENDING", null)) {
            assertEquals(state, PlanCardState.Upgrade, planCardState(true, sum(state)))
        }
        // ACTIVE without a plan name cannot say which plan: it offers the upgrade rather than an empty card
        assertEquals(PlanCardState.Upgrade, planCardState(true, sum("ACTIVE", " ")))
    }

    @Test
    fun `a live plan shows its name and end`() {
        assertEquals(
            PlanCardState.Active("Coco", "2026-12-30T10:00:00Z"),
            planCardState(true, sum("ACTIVE", "Coco", "2026-12-30T10:00:00Z")),
        )
    }

    @Test
    fun `the mascot follows the plan name and any other plan shows Tappy`() {
        assertEquals(R.drawable.plan_momo, planArtFor("MoMo"))
        assertEquals(R.drawable.plan_coco, planArtFor("Coco"))
        assertEquals(R.drawable.plan_tappy, planArtFor("Tappy"))
        assertEquals(R.drawable.plan_tappy, planArtFor("Milo"))
    }

    @Test
    fun `the end date is day-month-year in Vietnam time`() {
        assertEquals("30/12/2026", formatPlanDay("2026-12-30T10:00:00Z"))
        // 20:00 UTC on the 30th is already the 31st in Vietnam (UTC+7)
        assertEquals("31/12/2026", formatPlanDay("2026-12-30T20:00:00Z"))
        assertEquals("05/01/2027", formatPlanDay("2027-01-05T03:00:00.000+00:00"))
        assertNull(formatPlanDay(null))
        assertNull(formatPlanDay(""))
        assertNull(formatPlanDay("not a date"))
    }

    @Test
    fun `the payments-me answer is read into the summary fields the card uses`() {
        val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
        val dto = json.decodeFromString<MyPlanDto>(
            """{"signedIn":true,"subscription":{"state":"ACTIVE","plan":{"id":"momo","name":"Coco"},"periodEnd":"2026-12-30T10:00:00Z","channel":"web","autoRenew":false},"quota":{"limit":30}}""",
        )
        assertEquals(MySubscriptionDto("ACTIVE", MyPlanIdDto("momo", "Coco"), "2026-12-30T10:00:00Z"), dto.subscription)
    }

    @Test
    fun `the card is wired to the plans flag and the Plans screen, and no compile-time gate is left`() {
        val screen = File("src/main/java/com/tappyai/app/profile/ProfileScreen.kt").readText()
        assertTrue(screen.contains("ProfilePlanCard(state = planViewModel.card, onOpen = onOpenMembership)"))
        assertTrue(screen.contains("planViewModel.refresh()"))
        val vm = File("src/main/java/com/tappyai/app/profile/ProfilePlanViewModel.kt").readText()
        assertTrue(vm.contains("flags.subscriptions.value"))
        assertTrue(vm.contains("membership.getMyPlanSummary()"))
        assertTrue(!screen.contains("SHOW_PRO_UPGRADE ="))
    }

    @Test
    fun `the card words say what the web says in both languages`() {
        val vi = File("src/main/res/values-vi/strings_membership.xml").readText()
        val en = File("src/main/res/values/strings_membership.xml").readText()
        for (s in listOf("Nâng cấp Tappy", "Mở khóa nhiều trải nghiệm hơn", "Đang hoạt động", "Hạn: %1\$s")) assertTrue(s, vi.contains(s))
        for (s in listOf("Upgrade Tappy", "Unlock more experiences", "Active", "Valid until %1\$s")) assertTrue(s, en.contains(s))
    }
}
