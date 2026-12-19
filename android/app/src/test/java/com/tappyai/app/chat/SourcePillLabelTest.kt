package com.tappyai.app.chat

import com.tappyai.core.designsystem.component.isSourcePillLabel
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** iOS 4a70506: a link label of at most 26 characters and three words is a source pill; a sentence stays a plain link. */
class SourcePillLabelTest {
    @Test
    fun `source names are pills`() {
        assertTrue(isSourcePillLabel("NVIDIA"))
        assertTrue(isSourcePillLabel("Britannica"))
        assertTrue(isSourcePillLabel("Google Maps"))
        assertTrue(isSourcePillLabel("The Global Economy"))
    }

    @Test
    fun `a sentence or a long name is not a pill`() {
        assertFalse(isSourcePillLabel("Xem thêm chi tiết tại đây nhé"))
        assertFalse(isSourcePillLabel("Một nguồn có cái tên thật là dài"))
        assertFalse(isSourcePillLabel("Bốn chữ trong nhãn"))
        assertFalse(isSourcePillLabel("  "))
    }
}
