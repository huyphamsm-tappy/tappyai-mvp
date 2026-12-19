package com.tappyai.app.config

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The soft update suggestion: offered when /api/config asks for a newer build, at most once in 24 h per minimum, and never a block. */
class SoftUpdateTest {
    private val day = SoftUpdate.SNOOZE_MILLIS
    private fun suggest(min: String?, name: String = "1.0.0", code: Int = 10, snoozedMin: String? = null, at: Long = 0, now: Long = 100 * day) =
        SoftUpdate.shouldSuggest(min, code, name, snoozedMin, at, now)

    @Test
    fun `a minimum newer than the installed version is suggested`() {
        assertTrue(suggest("1.0.1"))
        assertTrue(suggest("1.1"))
        assertTrue(suggest("11", code = 10))
    }

    @Test
    fun `an equal or older minimum, or no usable flag, suggests nothing (fail-open)`() {
        assertFalse(suggest("1.0.0"))
        assertFalse(suggest("0.9"))
        assertFalse(suggest("10", code = 10))
        assertFalse(suggest(null))
        assertFalse(suggest(""))
        assertFalse(suggest("soon"))
        // a debug suffix on the installed name is ignored
        assertFalse(suggest("1.0.0", name = "1.0.0-debug"))
    }

    @Test
    fun `later silences that minimum for 24 hours, then it is offered again`() {
        val at = 50 * day
        assertFalse(suggest("1.2.0", snoozedMin = "1.2.0", at = at, now = at + day - 1))
        assertTrue(suggest("1.2.0", snoozedMin = "1.2.0", at = at, now = at + day))
        assertTrue(suggest("1.2.0", snoozedMin = "1.2.0", at = at, now = at + 3 * day))
    }

    @Test
    fun `a newer minimum than the snoozed one is offered at once`() {
        val at = 50 * day
        assertTrue(suggest("1.3.0", snoozedMin = "1.2.0", at = at, now = at + 1000))
    }

    @Test
    fun `a clock that went backwards does not hide the suggestion for ever`() {
        val at = 50 * day
        assertTrue(suggest("1.2.0", snoozedMin = "1.2.0", at = at, now = at - 5 * day))
    }

    @Test
    fun `the app shows a dialog, not the blocking screen, and Later keeps the app usable`() {
        var dir: File? = File(".").absoluteFile
        var main: String? = null
        while (dir != null && main == null) {
            val f = File(dir, "app/src/main/java/com/tappyai/app/MainActivity.kt")
            if (f.isFile) main = f.readText()
            dir = dir.parentFile
        }
        val src = main!!
        assertTrue(src.contains("SoftUpdateDialog("))
        assertFalse("the full-screen gate is not shown from MainActivity", src.contains("UpdateRequiredScreen()"))
        assertTrue("Later is remembered", src.contains("softMemory.snooze("))
        // AppNavHost is always composed: the dialog sits on top of it
        assertTrue(src.indexOf("AppNavHost(") in 0 until src.indexOf("SoftUpdateDialog("))
    }
}
