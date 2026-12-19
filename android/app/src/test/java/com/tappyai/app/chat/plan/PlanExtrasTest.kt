package com.tappyai.app.chat.plan

import com.tappyai.app.chat.ChatResponseParser
import com.tappyai.app.chat.TappyPlan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Plan v2 sections (web `planV2.ts`, `planStaysDishes.ts`, `planMarkdown.ts`; iOS `TappyPlan`): read leniently, written to the PDF text. */
class PlanExtrasTest {
    private fun planOf(extra: String): TappyPlan {
        val reply = """Xin chao [TAPPY_PLAN]{"title":"Hoi An","days":[{"label":"Ngay 1","items":[{"time":"09:00","name":"Pho co"}]}],$extra}[/TAPPY_PLAN]"""
        return requireNotNull(ChatResponseParser.parse(reply).plan)
    }

    private val full = """
        "traveler":{"party":"Cap doi","pace":"Cham","interests":["Am thuc","Bien","a","b","c","d"]},
        "assumptions":["Di thang 6","https://x.vn la link","  ","A","B","C"],
        "stays":[{"name":"Khach san A","why":"Gan bien","price":"1.200.000d/dem","address":"1 Bach Dang","booking_link":"https://agoda.com/a"},
                 {"name":"","why":"khong ten"},{"name":"KS B","booking_link":"http://x.vn"},{"name":"KS C"},{"name":"KS D"}],
        "dishes":[{"dish":"Cao lau","venue":"Quan Ba Le","note":"Nen thu","price":"40.000d"},{"dish":"Mi Quang","note":"Sang"},{"dish":"Com ga"}]
    """

    @Test
    fun `traveler, assumptions, stays and dishes are read, bounded and cleaned`() {
        val e = planExtrasOf(planOf(full))
        assertEquals("Cap doi", e.traveler?.party)
        assertEquals("Cham", e.traveler?.pace)
        assertEquals(5, e.traveler?.interests?.size)
        assertEquals(listOf("Di thang 6", "A", "B", "C"), e.assumptions)
        assertEquals(listOf("Khach san A", "KS B", "KS C"), e.stays.map { it.name })
        assertEquals("https://agoda.com/a", e.stays[0].bookingLink)
        assertNull(e.stays[1].bookingLink)
        assertEquals("Quan Ba Le · Nen thu", e.dishes[0].line)
        assertEquals("Sang", e.dishes[1].line)
        assertNull(e.dishes[2].line)
    }

    @Test
    fun `a plan without them, or with wrong types, has none and still draws`() {
        assertTrue(planExtrasOf(planOf(""""type":"trip"""")).isEmpty)
        val odd = planExtrasOf(planOf(""""traveler":"x","assumptions":{"a":1},"stays":[1,"a",null],"dishes":7"""))
        assertTrue(odd.isEmpty)
        assertNotNull(planOf(""""stays":"oops""""))
    }

    @Test
    fun `text with a link or a protocol marker is dropped`() {
        val e = planExtrasOf(planOf(""""stays":[{"name":"KS www.x.vn"},{"name":"KS ok","why":"xem [TAPPY_PLAN] day"}]"""))
        assertEquals(listOf("KS ok"), e.stays.map { it.name })
        assertNull(e.stays[0].why)
    }

    private val labels = PlanMarkdownLabels("3 ngay", "Budget", "Item", "Cost", "Tips", "Total", "Stays", "Dishes")

    @Test
    fun `the PDF text carries the days, stays, dishes, budget and tips as the plan wrote them`() {
        val md = planMarkdown(planOf(full + ""","budget_total":"5.000.000d","cost_breakdown":{"An | uong":"1.000.000d"},"local_tips":[{"text":"Mang o","basis":"general"}]"""), labels)
        assertTrue(md.startsWith("# Hoi An\n\n3 ngay\n\n## Ngay 1\n\n- **09:00 - Pho co**"))
        assertTrue(md.contains("## Stays\n\n- **Khach san A** - Gan bien 1.200.000d/dem 1 Bach Dang"))
        assertTrue(md.contains("## Dishes\n\n- **Cao lau** - Quan Ba Le 40.000d Nen thu"))
        assertTrue(md.contains("| Item | Cost |\n| --- | --- |\n| An / uong | 1.000.000d |\n| Total | 5.000.000d |"))
        assertTrue(md.contains("## Tips\n\n- Mang o"))
        assertTrue(md.indexOf("## Stays") < md.indexOf("## Budget"))
    }

    @Test
    fun `without section headings, stays and dishes are not written`() {
        val md = planMarkdown(planOf(full), labels.copy(stays = null, dishes = null))
        assertFalse(md.contains("Khach san A"))
        assertFalse(md.contains("Cao lau"))
    }

    @Test
    fun `facts line carries only what the plan has`() {
        val p = planOf(""""people":3,"budget_total":"5tr"""")
        assertEquals("1 d · 1 s · 3 p · 5tr", planFactsLine(p, { "$it d" }, { "$it s" }, { "$it p" }))
        assertEquals("1 d · 1 s", planFactsLine(planOf(""""people":1"""), { "$it d" }, { "$it s" }, { "$it p" }))
    }
}
