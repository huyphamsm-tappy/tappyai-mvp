package com.tappyai.app.chat

import java.util.Calendar

/**
 * The one line the empty chat opens with — the web's `homeGreeting.ts` + `home.greet.*` (owner 20/11: a greeting
 * by the time the person has, never a menu of moods or questions), as iOS `ChatGreeting` carries it. Pure: the
 * screen gives it the device's clock and the name. Same day parts, same weekend rule, same variant pick, same
 * words as the web dictionary (`presentation.ts` 217-235).
 */
internal object ChatGreeting {
    enum class DayPart { Dawn, Noon, Afternoon, Evening, Night, Weekend }

    private const val VARIANTS = 3

    /** Morning 5-10, midday 11-13, afternoon 14-17, evening 18-22, night 23-4 (local hours). */
    fun dayPart(hour: Int): DayPart = when (((hour % 24) + 24) % 24) {
        in 5..10 -> DayPart.Dawn
        in 11..13 -> DayPart.Noon
        in 14..17 -> DayPart.Afternoon
        in 18..22 -> DayPart.Evening
        else -> DayPart.Night
    }

    /** Saturday and Sunday, until the evening, use the weekend lines. [weekday] is 1 (Sunday) … 7 (Saturday); the variant is chosen by the date so the line does not flicker on every visit. */
    fun key(hour: Int, weekday: Int, dayOfYear: Int): Pair<DayPart, Int> {
        val part = dayPart(hour)
        val weekend = (weekday == 1 || weekday == 7) && part != DayPart.Evening && part != DayPart.Night
        return (if (weekend) DayPart.Weekend else part) to ((dayOfYear + hour) % VARIANTS)
    }

    fun line(now: Calendar = Calendar.getInstance(), english: Boolean, name: String?): String {
        val (part, variant) = key(now.get(Calendar.HOUR_OF_DAY), now.get(Calendar.DAY_OF_WEEK), now.get(Calendar.DAY_OF_YEAR))
        val text = (if (english) en else vi).getValue(part)[variant]
        return withName(text, name, english)
    }

    /** The name to greet by: the LAST word of the profile's name ("Nguyễn Văn An" → "An"). Nothing when there is no name, when it looks like an address or holds digits or symbols, or when the word is very long. */
    fun givenName(full: String?): String? {
        val trimmed = full?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        if (trimmed.any { it in "@_/\\<>{}[]|" || it.isDigit() }) return null
        val last = trimmed.split(Regex("\\s+")).lastOrNull() ?: return null
        return last.takeIf { it.length in 1..20 }
    }

    /** "Huy ơi, chào buổi sáng! …": the first letter of the line goes to lower case after the name. */
    fun withName(line: String, name: String?, english: Boolean): String {
        if (name.isNullOrEmpty() || line.isEmpty()) return line
        val lowered = line.first().lowercase() + line.drop(1)
        return if (english) "$name, $lowered" else "$name ơi, $lowered"
    }

    // The web's words (presentation.ts:218-235).
    private val vi: Map<DayPart, List<String>> = mapOf(
        DayPart.Dawn to listOf("Chào buổi sáng! Hôm nay mình giúp gì được cho bạn?", "Buổi sáng tốt lành, hôm nay bắt đầu từ đâu nhỉ?", "Cà phê sáng cùng Tappy nhé?"),
        DayPart.Noon to listOf("Trưa rồi, bạn ăn gì chưa nào?", "Giờ nghỉ trưa, bạn muốn hỏi mình điều gì không?", "Chào buổi trưa! Hôm nay mình giúp gì được đây?"),
        DayPart.Afternoon to listOf("Chiều rồi, bạn cần mình giúp gì không?", "Trà chiều cùng Tappy nhé?", "Chào buổi chiều! Bạn đang nghĩ đến chuyện gì?"),
        DayPart.Evening to listOf("Tối rồi, hôm nay của bạn thế nào?", "Chào buổi tối! Tối nay mình làm gì cho vui nhỉ?", "Buổi tối thư thả, bạn muốn trò chuyện về điều gì?"),
        DayPart.Night to listOf("Khuya rồi, bạn vẫn còn thức à? Mình ở đây.", "Đêm khuya rồi, kể mình nghe chuyện gì nào?", "Chào cú đêm! Mình giúp gì được cho bạn?"),
        DayPart.Weekend to listOf("Cuối tuần rồi, hôm nay bạn định làm gì?", "Cuối tuần thư thả, mình cùng tìm chỗ nào hay ho nhé?", "Chào cuối tuần! Bạn muốn nghỉ ngơi hay đi chơi?"),
    )

    private val en: Map<DayPart, List<String>> = mapOf(
        DayPart.Dawn to listOf("Good morning! What can I help with today?", "A good morning to you. Where shall we start today?", "Morning coffee with Tappy?"),
        DayPart.Noon to listOf("It is midday. Have you eaten yet?", "Lunch break. Anything you would like to ask?", "Good midday! What can I do for you?"),
        DayPart.Afternoon to listOf("Good afternoon. Is there something I can help with?", "Afternoon tea with Tappy?", "Good afternoon! What is on your mind?"),
        DayPart.Evening to listOf("Good evening. How was your day?", "Good evening! What shall we do tonight?", "A calm evening. What would you like to talk about?"),
        DayPart.Night to listOf("It is late. Still up? I am here.", "Late at night. What is on your mind?", "Hello, night owl! How can I help?"),
        DayPart.Weekend to listOf("It is the weekend. What are you up to today?", "A slow weekend. Shall we find somewhere nice?", "Happy weekend! Rest or go out?"),
    )
}
