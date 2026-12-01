package com.tappyai.app.chat.data

/**
 * The `x-tappy-deep-reset` response header (server `src/lib/plans/deepResearchNotice.ts`; iOS `DeepResetHeader`, web `deepResetOn`): `yyyy-MM-dd`, the
 * first day of next month in Vietnam, sent when the last question asked for a Deep Research report with none left and ran as Thinking. The person is
 * told by ONE fixed sentence with that date (the model is told nothing). Anything that is not that shape is ignored: the sentence names a date, so a
 * stray value must never become one. The server states the day; the app shows no count of reports.
 */
object DeepResetHeader {
    const val NAME = "x-tappy-deep-reset"

    /** The header's value when it is a valid `yyyy-MM-dd` (digits, month 1-12, day 1-31), else null. */
    fun date(raw: String?): String? {
        val v = raw?.trim().orEmpty()
        if (v.length != 10) return null
        val parts = v.split("-")
        if (parts.size != 3 || parts[0].length != 4 || parts[1].length != 2 || parts[2].length != 2) return null
        if (!parts.all { p -> p.all { it in '0'..'9' } }) return null
        if (parts[1].toInt() !in 1..12 || parts[2].toInt() !in 1..31) return null
        return v
    }

    /** `2026-12-01` -> `01/12/2026` (day first, as the web's `displayResetDate`). */
    fun displayDate(iso: String): String {
        val p = iso.split("-")
        return if (p.size == 3) "${p[2]}/${p[1]}/${p[0]}" else iso
    }
}
