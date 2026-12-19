package com.tappyai.app.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Calendar

/** The empty chat's one greeting line — the web's `homeGreeting.ts` through iOS `ChatGreeting` (29/11). */
class ChatGreetingTest {

    private fun at(year: Int, month: Int, day: Int, hour: Int): Calendar =
        Calendar.getInstance().apply { clear(); set(year, month - 1, day, hour, 0, 0) }

    @Test
    fun `day parts follow the local hour - morning 5-10, midday 11-13, afternoon 14-17, evening 18-22, night otherwise`() {
        assertEquals(ChatGreeting.DayPart.Dawn, ChatGreeting.dayPart(5))
        assertEquals(ChatGreeting.DayPart.Dawn, ChatGreeting.dayPart(10))
        assertEquals(ChatGreeting.DayPart.Noon, ChatGreeting.dayPart(11))
        assertEquals(ChatGreeting.DayPart.Afternoon, ChatGreeting.dayPart(17))
        assertEquals(ChatGreeting.DayPart.Evening, ChatGreeting.dayPart(18))
        assertEquals(ChatGreeting.DayPart.Night, ChatGreeting.dayPart(23))
        assertEquals(ChatGreeting.DayPart.Night, ChatGreeting.dayPart(4))
    }

    @Test
    fun `Saturday and Sunday use the weekend lines until the evening`() {
        assertEquals(ChatGreeting.DayPart.Weekend, ChatGreeting.key(hour = 9, weekday = 7, dayOfYear = 10).first)
        assertEquals(ChatGreeting.DayPart.Weekend, ChatGreeting.key(hour = 15, weekday = 1, dayOfYear = 10).first)
        assertEquals(ChatGreeting.DayPart.Evening, ChatGreeting.key(hour = 19, weekday = 7, dayOfYear = 10).first)
        assertEquals(ChatGreeting.DayPart.Dawn, ChatGreeting.key(hour = 9, weekday = 3, dayOfYear = 10).first)
        assertEquals("the variant is the date's, so the line does not flicker", (10 + 9) % 3, ChatGreeting.key(hour = 9, weekday = 3, dayOfYear = 10).second)
    }

    @Test
    fun `the name goes in front and the line's first letter drops to lower case, as on the web`() {
        assertEquals("Huy ơi, chào buổi sáng! Hôm nay mình giúp gì được cho bạn?", ChatGreeting.withName("Chào buổi sáng! Hôm nay mình giúp gì được cho bạn?", "Huy", english = false))
        assertEquals("Huy, good morning! What can I help with today?", ChatGreeting.withName("Good morning! What can I help with today?", "Huy", english = true))
        assertEquals("no name, the line as it is", "Trưa rồi, bạn ăn gì chưa nào?", ChatGreeting.withName("Trưa rồi, bạn ăn gì chưa nào?", null, english = false))
    }

    @Test
    fun `the given name is the last word of the profile name, and never an address, digits or a very long word`() {
        assertEquals("An", ChatGreeting.givenName("Nguyễn Văn An"))
        assertNull(ChatGreeting.givenName("huy@example.com"))
        assertNull(ChatGreeting.givenName("user_123"))
        assertNull(ChatGreeting.givenName("   "))
        assertNull(ChatGreeting.givenName(null))
        assertNull(ChatGreeting.givenName("A ${"x".repeat(21)}"))
    }

    @Test
    fun `a line is chosen from the web's words for the moment`() {
        val line = ChatGreeting.line(at(2026, 11, 29, 9), english = false, name = null) // a Sunday morning: weekend
        assertTrue(line, line in listOf("Cuối tuần rồi, hôm nay bạn định làm gì?", "Cuối tuần thư thả, mình cùng tìm chỗ nào hay ho nhé?", "Chào cuối tuần! Bạn muốn nghỉ ngơi hay đi chơi?"))
        val en = ChatGreeting.line(at(2026, 11, 25, 20), english = true, name = "Huy") // a Wednesday evening
        assertTrue(en, en.startsWith("Huy, ") && en.contains("evening", ignoreCase = true))
    }

    @Test
    fun `the words are the web's dictionary`() {
        val root = generateSequence(File(".").absoluteFile) { it.parentFile }.first { File(it, "src/lib/i18n/presentation.ts").isFile }
        val web = File(root, "src/lib/i18n/presentation.ts").readText()
        for (s in listOf("Chào buổi sáng! Hôm nay mình giúp gì được cho bạn?", "Cà phê sáng cùng Tappy nhé?", "Khuya rồi, bạn vẫn còn thức à? Mình ở đây.", "Happy weekend! Rest or go out?", "It is late. Still up? I am here.")) {
            assertTrue("web has «$s»", web.contains(s))
        }
    }
}
