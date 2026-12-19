package com.tappyai.app.splitbill

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Split bill: never a negative tip, a comma is a decimal mark, a half rounds up like the web (iOS 35ea275). */
class SplitBillMathTest {

    @Test fun `a tip is never negative`() {
        assertEquals("the no-preset marker", 0.0, SplitBillMath.activeTip("", -1), 0.0)
        assertEquals("an emptied custom field after a custom tip", 0.0, SplitBillMath.activeTip("", -1), 0.0)
        assertEquals("a typed negative", 0.0, SplitBillMath.activeTip("-5", -1), 0.0)
        assertEquals("a typed negative wins over a preset too, clamped", 0.0, SplitBillMath.activeTip("-0.5", 10), 0.0)
        assertEquals(10.0, SplitBillMath.activeTip("", 10), 0.0)
        assertEquals(0.0, SplitBillMath.activeTip("abc", 10), 0.0)
        assertEquals("a non-empty custom field wins over the preset", 7.0, SplitBillMath.activeTip("7", 10), 0.0)
    }

    @Test fun `a comma counts as the decimal mark`() {
        assertEquals(2.5, SplitBillMath.activeTip("2,5", -1), 0.0)
        assertEquals(12.0, SplitBillMath.activeTip("12abc", -1), 0.0)
        assertEquals(0.5, SplitBillMath.activeTip(".5", -1), 0.0)
    }

    @Test fun `the bill reads digits and dots only, like the web`() {
        assertEquals("a comma is not a digit or a dot, so it is dropped", 1.2505, SplitBillMath.total("1.250,5 đ"), 0.0)
        assertEquals(300000.0, SplitBillMath.total("300000"), 0.0)
        assertEquals(0.0, SplitBillMath.total(""), 0.0)
        assertEquals(0.0, SplitBillMath.total("abc"), 0.0)
        assertEquals(1.25, SplitBillMath.total("1.25đ"), 0.0)
    }

    @Test fun `parseLoose is parseFloat`() {
        assertEquals(12.0, SplitBillMath.parseLoose("12abc")!!, 0.0)
        assertEquals(-3.5, SplitBillMath.parseLoose(" -3.5")!!, 0.0)
        assertNull(SplitBillMath.parseLoose("abc"))
        assertNull(SplitBillMath.parseLoose(""))
        assertEquals(0.0, SplitBillMath.amount("x"), 0.0)
    }

    @Test fun `a half rounds up in whole dong, with Vietnamese grouping`() {
        val fmt = SplitBillMath.dongFormat()
        assertEquals("3", fmt.format(2.5))
        assertEquals("1", fmt.format(0.5))
        assertEquals("2", fmt.format(1.5))
        assertEquals("4", fmt.format(3.5))
        assertEquals("1.250.000", fmt.format(1_250_000.0))
        assertEquals("1.250.001", fmt.format(1_250_000.5))
    }

    @Test fun `the tip is added to the bill and to each person`() {
        assertEquals(110.0, SplitBillMath.withTip(100.0, 10.0), 1e-9)
        assertEquals(100.0, SplitBillMath.withTip(100.0, SplitBillMath.activeTip("", -1)), 1e-9)
    }

    @Test fun `the screen goes through the pure math, no raw toDoubleOrNull on the tip or the formatter default`() {
        val f = File("src/main/java/com/tappyai/app/splitbill/SplitBillScreen.kt").let { if (it.exists()) it else File("app/" + it.path) }.readText()
        assertTrue(f.contains("SplitBillMath.activeTip(customTip, tip)"))
        assertTrue(f.contains("SplitBillMath.dongFormat()"))
        assertTrue(!f.contains("customTip.toDoubleOrNull()"))
        assertTrue(f.contains("KeyboardType.Decimal"))
    }
}
