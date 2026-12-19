package com.tappyai.app.chat

import org.junit.Assert.assertEquals
import org.junit.Test

/** iOS `ItineraryBlock` rules, ported (07/12): tab choice, tab and header labels, the tips list. */
class PlanItineraryTabsTest {
    @Test fun `a many-day plan opens on Tat ca, a one-day plan on its day, a budget-only plan on the budget`() {
        assertEquals(-1, effectiveTab(-1, 3, true))
        assertEquals(0, effectiveTab(-1, 1, true))
        assertEquals(-2, effectiveTab(-1, 0, true))
    }

    @Test fun `a chosen tab the plan no longer has falls back to the first tab`() {
        assertEquals(-1, effectiveTab(5, 2, false))
        assertEquals(-1, effectiveTab(-2, 2, false))
        assertEquals(1, effectiveTab(1, 2, true))
        assertEquals(-2, effectiveTab(-2, 2, true))
    }

    @Test fun `the tab carries the day number and the header carries the title`() {
        assertEquals("Ngày 1", dayTabLabel("Ngày 1 — Vào phố"))
        assertEquals("Ngày 2", dayTabLabel("Ngày 2: Hội An"))
        assertEquals("Buổi tối", dayTabLabel("Buổi tối"))
        assertEquals("Ngày 1 — Vào phố", dayHeader("Ngày 1", "Vào phố"))
        assertEquals("Ngày 1 — Vào phố", dayHeader("Ngày 1 — Vào phố", "Vào phố"))
        assertEquals("Ngày 1", dayHeader("Ngày 1", null))
    }
}
