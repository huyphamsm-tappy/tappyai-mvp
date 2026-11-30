package com.tappyai.app.chat

import org.junit.Assert.assertTrue
import org.junit.Test

/** 30/11 (20-question run on a Samsung): a .csv was greyed out in the system picker because the types the app offered did not include the one the device lists it as. */
class AttachablePickerTypesTest {
    private val offered = ATTACHABLE_TYPES.toSet()

    @Test
    fun `a csv is selectable whichever type the device files it under`() {
        for (type in listOf("text/csv", "text/comma-separated-values", "application/csv", "application/vnd.ms-excel", "text/tab-separated-values")) {
            assertTrue("the picker must offer $type", type in offered)
        }
        assertTrue("any text/* file", "text/*" in offered)
    }

    @Test
    fun `the earlier types stay`() {
        for (type in listOf("image/*", "application/pdf", AttachLimits.DOCX_MIME, AttachLimits.XLSX_MIME, "text/plain", "text/markdown", "application/json")) {
            assertTrue(type in offered)
        }
    }

    @Test
    fun `a csv is read as a text file by its extension`() {
        assertTrue(ChatTextFile.isTextFile("doanh-thu-4-quy.csv"))
    }
}
