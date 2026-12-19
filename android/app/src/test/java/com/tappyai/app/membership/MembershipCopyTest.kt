package com.tappyai.app.membership

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The Plans screen copy rules (owner decisions 28 Nov, after the iOS screen): no per-day question count,
 * no "unlimited", none of the words the stores object to, the same keys in Vietnamese and English, the
 * five plans in the fixed order, and the 7-day trial never offered to a visitor.
 */
class MembershipCopyTest {

    private fun root(): File {
        var dir: File? = File(System.getProperty("user.dir")!!).absoluteFile
        while (dir != null && !File(dir, "app/src/main").exists()) dir = dir.parentFile
        return File(dir!!, "app/src/main")
    }

    private fun strings(path: String): Map<String, String> =
        Regex("""<string name="([^"]+)"[^>]*>(.*?)</string>""", RegexOption.DOT_MATCHES_ALL)
            .findAll(File(root(), path).readText())
            .associate { it.groupValues[1] to it.groupValues[2] }

    private val vi get() = strings("res/values-vi/strings_membership.xml")
    private val en get() = strings("res/values/strings_membership.xml")

    @Test fun `the five plans come in the fixed order`() {
        assertEquals(listOf("momo_7d", "coco_1m", "tappy_1m", "coco_3m", "tappy_3m"), PlanRow.entries.map { it.key })
        assertEquals(listOf(PlanRow.Momo), PlanRow.entries.filter { it.oneTimeTrial })
    }

    @Test fun `the 7-day plan shows only for a signed-in account that has not used it`() {
        assertEquals(PlanRow.entries, visiblePlanRows(signedIn = true, pipUsed = false))
        // a visitor: the server reports pipUsed = true, and even a wrong false must not sell it to a visitor
        assertEquals(PlanRow.entries.drop(1), visiblePlanRows(signedIn = false, pipUsed = true))
        assertEquals(PlanRow.entries.drop(1), visiblePlanRows(signedIn = false, pipUsed = false))
        assertEquals(PlanRow.entries.drop(1), visiblePlanRows(signedIn = true, pipUsed = true))
    }

    @Test fun `there is no store price yet, and the default state reads closed`() {
        for (plan in PlanRow.entries) assertNull(NoStorePrices.priceFor(plan))
        val closed = MembershipUiState()
        assertFalse(closed.signedIn)
        assertTrue(closed.pipUsed)
        assertFalse(visiblePlanRows(closed.signedIn, closed.pipUsed).any { it.oneTimeTrial })
    }

    @Test fun `Vietnamese and English carry exactly the same keys`() {
        assertTrue(vi.isNotEmpty())
        assertEquals(en.keys, vi.keys)
        for ((k, v) in vi + en) assertTrue("$k is empty", v.isNotBlank())
    }

    @Test fun `no word the stores object to, no daily count, no unlimited, in either language`() {
        val banned = listOf(
            "web", "trang web", "trình duyệt", "browser", "stripe", "sepay", "vietqr", "momo", "bank", "ngân hàng",
            "chuyển khoản", "tappyai.com", "cheaper", "rẻ hơn", "unlimited", "không giới hạn", "welcome guest",
            "5 câu", "apple", "app store",
        )
        for ((locale, table) in listOf("vi" to vi, "en" to en)) {
            for ((key, value) in table) {
                // The plan's own name "MoMo" is allowed on its row; nowhere else.
                if (key == "membership_plan_momo_name") continue
                val text = value.lowercase()
                for (word in banned) assertFalse("$locale/$key contains \"$word\"", text.contains(word))
                assertFalse(
                    "$locale/$key states a per-day count",
                    Regex("""\d+\s*(tin nhắn|câu hỏi|câu|messages?|questions?)\b[^.]*?(/|mỗi|each|per|a)\s*(ngày|day)""").containsMatchIn(text),
                )
            }
            assertEquals("MoMo", table.getValue("membership_plan_momo_name"))
        }
    }

    @Test fun `auto-renewal is stated for Google Play, the trial once and without renewal`() {
        val viNote = vi.getValue("membership_renewal_note")
        val enNote = en.getValue("membership_renewal_note")
        assertTrue(viNote.contains("Google Play") && viNote.contains("24 giờ") && viNote.contains("1 hoặc 3 tháng"))
        assertTrue(enNote.contains("Google Play") && enNote.contains("24 hours") && enNote.contains("1 or 3 months"))
        assertTrue(vi.getValue("membership_trial_note").contains("một lần") && vi.getValue("membership_trial_note").contains("không tự gia hạn"))
        assertTrue(en.getValue("membership_trial_note").contains("once") && en.getValue("membership_trial_note").contains("not renew"))
        assertEquals("Dùng thử 1 lần · không tự gia hạn", vi.getValue("membership_plan_momo_badge"))
        // the paid tools line: 15 runs for Coco/MoMo, 30 for Tappy
        assertTrue(vi.getValue("membership_tools_standard").contains("15 lượt Nghiên cứu sâu mỗi tháng"))
        assertTrue(vi.getValue("membership_tools_tappy").contains("30 lượt Nghiên cứu sâu mỗi tháng"))
        for (plan in PlanRow.entries) {
            val expected = if (plan.key.startsWith("tappy")) com.tappyai.app.R.string.membership_tools_tappy else com.tappyai.app.R.string.membership_tools_standard
            assertEquals(plan.key, expected, plan.toolsRes)
        }
    }

    @Test fun `the screen writes no amount and no coming-soon sheet`() {
        for (file in listOf("MembershipScreen.kt", "MembershipContent.kt", "PlanCatalog.kt", "MembershipViewModel.kt")) {
            val src = File(root(), "java/com/tappyai/app/membership/$file").readText()
            assertFalse("$file keeps a coming-soon sheet", src.contains("ComingSoon"))
            assertFalse("$file keeps PRO_PRICE", src.contains("PRO_PRICE"))
            assertFalse("$file writes an amount", Regex(""""[^"\n]*\d+\s*(K|k|₫|đ|\$|USD|VND)\b[^"\n]*"""").containsMatchIn(src))
        }
        // the old FAQ ("coming soon" payment answer) is gone from the strings
        assertFalse(en.keys.any { it.startsWith("membership_faq") })
    }
}
