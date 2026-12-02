package com.tappyai.app.chat.plan

import com.tappyai.app.chat.TappyPlan
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** Plan v2 `traveler` (web `planV2.ts`): who the plan is built for, the pace and what the person enjoys. */
data class PlanTraveler(val party: String?, val pace: String?, val interests: List<String>)

/** "Chỗ ở gợi ý" (web `v206.trip.stays`): a hotel the turn's own lookups returned; the server fixed the price and the booking page. */
data class PlanStay(val name: String, val why: String?, val price: String?, val address: String?, val bookingLink: String?)

/** "Món nên thử" (web `v206.trip.dishes`): a venue, address and price show only for a place the turn searched. */
data class PlanDish(val dish: String, val venue: String?, val address: String?, val price: String?, val note: String?) {
    /** The web's second line of a dish: "venue · note", or the note alone when there is no venue. */
    val line: String? get() = when {
        venue != null && note != null -> "$venue · $note"
        venue != null -> venue
        else -> note
    }
}

data class PlanExtras(
    val traveler: PlanTraveler? = null,
    val assumptions: List<String> = emptyList(),
    val stays: List<PlanStay> = emptyList(),
    val dishes: List<PlanDish> = emptyList(),
) {
    val isEmpty: Boolean get() = traveler == null && assumptions.isEmpty() && stays.isEmpty() && dishes.isEmpty()
}

/**
 * Words the plan card may show: one line, no link, no protocol marker (the server's `planStaysDishes.ts` drops the same; iOS `TappyPlan.cleanLine`).
 * Null for anything else than text, or a text that is empty or carries an address or a marker.
 */
fun cleanPlanLine(raw: JsonElement?, max: Int): String? {
    val s = (raw as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull ?: return null
    val t = s.map { if (it.code < 0x20 || it.code == 0x7f) ' ' else it }.joinToString("").split(' ').filter { it.isNotEmpty() }.joinToString(" ")
    val lower = t.lowercase()
    if (t.isEmpty()) return null
    if (listOf("http://", "https://", "www.", "[tappy_", "[/tappy_", "[cta_", "[followups").any { lower.contains(it) }) return null
    return t.take(max)
}

private fun JsonObject.line(key: String, max: Int) = cleanPlanLine(this[key], max)

/**
 * The v2 sections of [plan], read leniently from the model's own fields (web `planV2.ts` fold + `planStaysDishes.ts`, iOS `TappyPlan`): a wrong-typed
 * field is absent, one odd entry costs only itself, a stay or a dish without a name is dropped, at most 3 stays, 6 dishes, 5 interests, 4 assumptions.
 * Nothing here is written by the app.
 */
fun planExtrasOf(plan: TappyPlan): PlanExtras {
    val t = plan.traveler as? JsonObject
    val interests = ((t?.get("interests") as? JsonArray) ?: JsonArray(emptyList())).mapNotNull { cleanPlanLine(it, 40) }.take(5)
    val party = t?.line("party", 80)
    val pace = t?.line("pace", 80)
    val traveler = if (party == null && pace == null && interests.isEmpty()) null else PlanTraveler(party, pace, interests)
    val assumptions = ((plan.assumptions as? JsonArray) ?: JsonArray(emptyList())).mapNotNull { cleanPlanLine(it, 100) }.take(4)
    val stays = ((plan.stays as? JsonArray) ?: JsonArray(emptyList())).mapNotNull { e ->
        val o = e as? JsonObject ?: return@mapNotNull null
        val name = o.line("name", 80) ?: return@mapNotNull null
        val link = (o["booking_link"] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull?.trim()
        PlanStay(name, o.line("why", 160), o.line("price", 40), o.line("address", 120), link?.takeIf { it.lowercase().startsWith("https://") && it.length <= 1500 })
    }.take(3)
    val dishes = ((plan.dishes as? JsonArray) ?: JsonArray(emptyList())).mapNotNull { e ->
        val o = e as? JsonObject ?: return@mapNotNull null
        val dish = o.line("dish", 60) ?: return@mapNotNull null
        PlanDish(dish, o.line("venue", 80), o.line("address", 120), o.line("price", 40), o.line("note", 120))
    }.take(6)
    return PlanExtras(traveler, assumptions, stays, dishes)
}

/** The headings and words the plan's PDF text needs (web `PlanMarkdownLabels`); [stays] and [dishes] are the section headings. */
data class PlanMarkdownLabels(
    val facts: String, val budget: String, val item: String, val cost: String, val tips: String, val total: String,
    val stays: String? = null, val dishes: String? = null,
)

private fun clean(s: String?): String = s?.replace(Regex("""\s+"""), " ")?.replace("|", "/")?.trim().orEmpty()

/**
 * A trip plan as the report text the designed PDF page already lays out (web `planMarkdown`): a title, the facts line, one "##" section per day, the
 * stays and dishes, the budget as a table and the tips. Only what the plan itself states is written; nothing is added or summed. Pure.
 */
fun planMarkdown(plan: TappyPlan, labels: PlanMarkdownLabels): String {
    val out = mutableListOf("# ${clean(plan.title)}", "")
    if (labels.facts.isNotEmpty()) { out += labels.facts; out += "" }
    for (d in plan.days) {
        out += "## ${clean(d.label)}"; out += ""
        for (it in d.items) {
            val head = listOf(clean(it.time), clean(it.name)).filter { s -> s.isNotEmpty() }.joinToString(" - ")
            val tail = listOf(clean(it.description), clean(it.price), clean(it.address)).filter { s -> s.isNotEmpty() }.joinToString(" ")
            out += "- **$head**${if (tail.isNotEmpty()) " - $tail" else ""}"
        }
        out += ""
    }
    val extras = planExtrasOf(plan)
    if (labels.stays != null && extras.stays.isNotEmpty()) {
        out += "## ${labels.stays}"; out += ""
        extras.stays.forEach { s ->
            val tail = listOf(clean(s.why), clean(s.price), clean(s.address)).filter { it.isNotEmpty() }.joinToString(" ")
            out += "- **${clean(s.name)}**${if (tail.isNotEmpty()) " - $tail" else ""}"
        }
        out += ""
    }
    if (labels.dishes != null && extras.dishes.isNotEmpty()) {
        out += "## ${labels.dishes}"; out += ""
        extras.dishes.forEach { d ->
            val tail = listOf(clean(d.venue), clean(d.address), clean(d.price), clean(d.note)).filter { it.isNotEmpty() }.joinToString(" ")
            out += "- **${clean(d.dish)}**${if (tail.isNotEmpty()) " - $tail" else ""}"
        }
        out += ""
    }
    val rows = plan.costBreakdown.orEmpty().map { (k, v) -> clean(k) to clean(v) }.filter { (k, v) -> k.isNotEmpty() && v.isNotEmpty() }
    if (rows.isNotEmpty() || !plan.budgetTotal.isNullOrBlank()) {
        out += "## ${labels.budget}"; out += ""; out += "| ${labels.item} | ${labels.cost} |"; out += "| --- | --- |"
        rows.forEach { (k, v) -> out += "| $k | $v |" }
        if (!plan.budgetTotal.isNullOrBlank()) out += "| ${labels.total} | ${clean(plan.budgetTotal)} |"
        out += ""
    }
    val tips = plan.localTips.orEmpty().map { clean(it.text) }.filter { it.isNotEmpty() }
    if (tips.isNotEmpty()) { out += "## ${labels.tips}"; out += ""; tips.forEach { out += "- $it" }; out += "" }
    return out.joinToString("\n")
}

/** The facts line of the plan's PDF cover: "N days · M stops · P people · budget" (web `tripFacts`), only what the plan carries. */
fun planFactsLine(plan: TappyPlan, days: (Int) -> String, stops: (Int) -> String, people: (Int) -> String): String {
    val d = plan.days.size
    val s = plan.days.sumOf { it.items.size }
    val p = plan.people?.takeIf { it > 1 }
    return listOfNotNull(
        days(d).takeIf { d > 0 }, stops(s).takeIf { s > 0 }, p?.let(people), plan.budgetTotal?.trim()?.takeIf { it.isNotEmpty() },
    ).joinToString(" · ")
}
