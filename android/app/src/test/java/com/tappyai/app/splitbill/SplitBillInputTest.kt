package com.tappyai.app.splitbill

import com.tappyai.app.tools.segmentIsOneWord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 02/12 Samsung: the custom tip box showed "-5" while the sum used 0; the "Không" segment broke as "Khôn/g". */
class SplitBillInputTest {
    @Test fun `a minus sign never stays in the tip box`() {
        assertEquals("5", SplitBillMath.cleanTipInput("-5"))
        assertEquals("", SplitBillMath.cleanTipInput("-"))
        assertEquals("12.5", SplitBillMath.cleanTipInput("1a2.5%"))
        assertEquals("2,5", SplitBillMath.cleanTipInput("2,5"))
        assertEquals("2.57", SplitBillMath.cleanTipInput("2.5.7"))
        assertEquals(0.0, SplitBillMath.activeTip(SplitBillMath.cleanTipInput("-"), -1), 0.0)
    }

    @Test fun `a one-word segment label is kept on one line, a phrase may wrap between words`() {
        assertTrue(segmentIsOneWord("Không"))
        assertTrue(segmentIsOneWord("None"))
        assertTrue(segmentIsOneWord("10%"))
        assertFalse(segmentIsOneWord("Chia theo món"))
        assertFalse(segmentIsOneWord("  "))
    }
}
