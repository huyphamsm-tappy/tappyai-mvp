package com.tappyai.app.membership

import com.tappyai.app.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** iOS `sub.change.title` + `sub.manage`: a subscriber can change plan and is sent to the store's own subscription page. */
class ManagePlanTest {
    @Test
    fun `a subscriber sees the change title, others the choose title`() {
        assertEquals(R.string.membership_change_title, planBlockTitleRes(true))
        assertEquals(R.string.membership_choose_title, planBlockTitleRes(false))
    }

    @Test
    fun `manage opens google play subscriptions`() {
        assertEquals("https://play.google.com/store/account/subscriptions", PLAY_SUBSCRIPTIONS_URL)
        val src = File("src/main/java/com/tappyai/app/membership/MembershipScreen.kt").readText()
        assertTrue(src.contains("if (state.signedIn && state.isPro) ManagePlanRow()"))
    }

    @Test
    fun `strings in vi and en`() {
        for (d in listOf("values", "values-vi")) {
            val x = File("src/main/res/$d/strings_membership.xml").readText()
            assertTrue(x.contains("name=\"membership_change_title\"") && x.contains("name=\"membership_manage\""))
        }
    }
}
