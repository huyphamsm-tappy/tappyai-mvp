package com.tappyai.app.splitbill

import java.math.RoundingMode
import java.text.NumberFormat
import java.util.Locale

/**
 * The arithmetic of the Split bill tool, pure (web `split-bill/page.tsx`, iOS `SplitBillView` 35ea275):
 *  - the tip is NEVER negative (web `Math.max(0, …)`): `-1` is only the "no preset" marker of the screen and must not reach the sum, and a typed negative number is clamped to 0;
 *  - a comma typed as the decimal mark counts as a dot (`2,5` = 2.5 %);
 *  - amounts shown in whole dong round a half UP like JavaScript `toLocaleString('vi-VN', { maximumFractionDigits: 0 })`, where the JVM default is half-even (2.5 would show 2).
 */
object SplitBillMath {

    /** JS `parseFloat`: the leading number of the text (`"12abc"` = 12), anything else = null. */
    fun parseLoose(text: String): Double? {
        val m = Regex("""^\s*[+-]?(\d+(\.\d*)?|\.\d+)""").find(text) ?: return null
        return m.value.trim().toDoubleOrNull()?.takeIf { it.isFinite() }
    }

    /**
     * The tip percentage in use: a non-empty custom field wins over the presets; a preset below 0 (the "no preset" marker) is 0; never negative.
     * A comma in the custom field counts as the decimal mark.
     */
    fun activeTip(customTip: String, presetTip: Int): Double =
        if (customTip.isNotEmpty()) maxOf(0.0, parseLoose(customTip.replace(',', '.')) ?: 0.0)
        else maxOf(0, presetTip).toDouble()

    /**
     * What the custom tip field keeps of what was typed or pasted: digits, one decimal mark (dot or comma) and nothing else, so a minus sign never
     * stays in the box while the sum treats the tip as 0 (Samsung 02/12 showed "-5").
     */
    fun cleanTipInput(text: String): String {
        var seenMark = false
        val sb = StringBuilder()
        for (c in text) {
            if (c in '0'..'9') sb.append(c) // ASCII only: isDigit() also accepts Arabic-Indic and other digits the sum cannot read
            else if ((c == '.' || c == ',') && !seenMark) { seenMark = true; sb.append(c) }
        }
        return sb.toString()
    }

    /** The bill typed by the person: only digits and dots are read (web `replace(/[^0-9.]/g, '')`). */
    fun total(text: String): Double = parseLoose(text.filter { it in '0'..'9' || it == '.' }) ?: 0.0

    /** One person's own amount of the by-item mode. */
    fun amount(text: String): Double = parseLoose(text) ?: 0.0

    fun withTip(amount: Double, tipPercent: Double): Double = amount * (1 + tipPercent / 100)

    /** Whole dong, a half rounded UP, Vietnamese grouping (`1.250.000`). */
    fun dongFormat(): NumberFormat = NumberFormat.getNumberInstance(Locale("vi", "VN")).apply {
        maximumFractionDigits = 0
        roundingMode = RoundingMode.HALF_UP
    }
}
