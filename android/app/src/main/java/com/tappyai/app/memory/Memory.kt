package com.tappyai.app.memory

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.tappyai.app.R

/**
 * What Tappy has learned about the user — mirrors the web `Memory` type on `/profile/tappy-knows`.
 * Every field is optional/possibly-empty; the screen renders a card only when its field has data.
 */
data class Memory(
    val locationBase: String?,
    val companions: String?,
    val timing: String?,
    val personality: String?,
    val preferences: MemoryPreferences,
    val budget: List<BudgetItem>,
    val history: List<String>,
    /** The city the person is going to, kept apart from where they live (web `discovery_city`). */
    val discoveryCity: String? = null,
)

data class MemoryPreferences(
    val food: List<String> = emptyList(),
    val spa: List<String> = emptyList(),
    val entertainment: List<String> = emptyList(),
    val shopping: List<String> = emptyList(),
    val avoid: List<String> = emptyList(),
    /**
     * About the person (web CONSULT_PERSON_MODEL, `personFacts.ts`): what they do, what they are building, what they want. NULL = the app does not hold
     * the group, and the PATCH then leaves it out so the server keeps what it stored; an EMPTY list is sent and removes it (the person deleted the last one).
     */
    val work: List<String>? = null,
    val projects: List<String>? = null,
    val goals: List<String>? = null,
)

data class BudgetItem(val category: String, val min: Int, val max: Int)

/** Response-style personalization (web `tappy_response_style`) — user preference, not memory data. */
enum class ResponseTone(@StringRes val labelRes: Int, val wire: String) {
    Friendly(R.string.memory_tone_friendly, "friendly"),
    Neutral(R.string.memory_tone_neutral, "neutral"),
    Formal(R.string.memory_tone_formal, "formal"),
}

enum class ResponseLength(@StringRes val labelRes: Int, val wire: String) {
    Short(R.string.memory_length_short, "short"),
    Detailed(R.string.memory_length_detailed, "detailed"),
}

@Composable
fun ResponseTone.label(): String = stringResource(labelRes)

@Composable
fun ResponseLength.label(): String = stringResource(labelRes)

/** Total remembered facts — mirrors the web `countFacts` (capped per group). */
fun Memory.factCount(): Int {
    var n = 0
    if (!locationBase.isNullOrBlank()) n++
    if (!discoveryCity.isNullOrBlank()) n++
    if (!companions.isNullOrBlank()) n++
    if (!timing.isNullOrBlank()) n++
    if (!personality.isNullOrBlank()) n++
    listOfNotNull(
        preferences.food, preferences.spa, preferences.entertainment, preferences.shopping, preferences.avoid,
        preferences.work, preferences.projects, preferences.goals,
    ).forEach { if (it.isNotEmpty()) n += minOf(it.size, 3) }
    n += budget.size
    n += minOf(history.size, 5)
    return n
}

/** `200k–500k` / `under 500k`, mirroring the web `fmtVND` + `BudgetLabel` (kept as VND — it's data). */
fun formatBudget(item: BudgetItem): String {
    fun amount(n: Int): String {
        if (n >= 1_000_000) {
            val millions = n / 1_000_000.0
            return if (n % 1_000_000 == 0) "${millions.toInt()}M" else "%.1fM".format(millions)
        }
        return "${n / 1000}k"
    }
    return if (item.min > 0) "${amount(item.min)}–${amount(item.max)}" else "under ${amount(item.max)}"
}
