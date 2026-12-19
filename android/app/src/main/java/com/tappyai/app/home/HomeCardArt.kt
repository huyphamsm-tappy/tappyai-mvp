package com.tappyai.app.home

import androidx.annotation.DrawableRes
import com.tappyai.app.R

/**
 * Port of the web's `assignCardArt` (`src/app/HomeV3.tsx:128-256`) — iOS `HomeCardArt`: one picture per
 * "Hỏi Tappy thử" card, all different, the same every time for the same input. Art ids are the web's own
 * paths (`/home/inspire/food-2.webp`, `/home/topics/work.webp`, `/tappy/thinking.png`) so the platforms
 * stay comparable; [homeCardArtRes] maps an id to its bundled drawable.
 */
internal object HomeCardArt {
    /** What the picture choice may depend on — never the prompt text or the emoji. */
    data class Card(val category: String, val topic: String? = null)

    /** Web `CATEGORY_ART_VARIANTS` (ts:128-134): three photographs per category. */
    val categoryVariants: Map<String, List<String>> = linkedMapOf(
        "food" to listOf("/home/inspire/food.webp", "/home/inspire/food-2.webp", "/home/inspire/food-3.webp"),
        "travel" to listOf("/home/inspire/travel.webp", "/home/inspire/travel-2.webp", "/home/inspire/travel-3.webp"),
        "shopping" to listOf("/home/inspire/shopping.webp", "/home/inspire/shopping-2.webp", "/home/inspire/shopping-3.webp"),
        "spa" to listOf("/home/inspire/spa.webp", "/home/inspire/spa-2.webp", "/home/inspire/spa-3.webp"),
        "entertainment" to listOf("/home/inspire/entertainment.webp", "/home/inspire/entertainment-2.webp", "/home/inspire/entertainment-3.webp"),
    )

    /** Web `ART_POOL`: the variants flattened — insertion order food, travel, shopping, spa, entertainment. */
    val pool: List<String> = categoryVariants.values.flatten()

    /** Web `TOPIC_ART` (ts:137-146): owner photographs for the any-topic cards; tech and writing have one. */
    val topicArt: Map<String, List<String>> = mapOf(
        "work" to listOf("/home/topics/work.webp", "/home/topics/work-2.webp"),
        "study" to listOf("/home/topics/study.webp", "/home/topics/study-2.webp"),
        "money" to listOf("/home/topics/money.webp", "/home/topics/money-2.webp"),
        "health" to listOf("/home/topics/health.webp", "/home/topics/health-2.webp"),
        "family" to listOf("/home/topics/family.webp", "/home/topics/family-2.webp"),
        "news" to listOf("/home/topics/news.webp", "/home/topics/news-2.webp"),
        "tech" to listOf("/home/topics/tech.webp"),
        "writing" to listOf("/home/topics/writing.webp"),
    )

    /** Web `NEUTRAL_MASCOT_ART` (ts:148): Tappy poses for cards with no photograph of their own. */
    val neutralMascot: List<String> = listOf("/tappy/thinking.png", "/tappy/speaking.png", "/tappy/recommendation.png", "/tappy/aitools.png", "/tappy/welcome.png")

    /** Web `CATEGORY_PREFERRED_ART` (ts:169-175). */
    private val preferred: Map<String, String> = mapOf(
        "food" to "/home/inspire/food.webp",
        "travel" to "/home/inspire/travel.webp",
        "shopping" to "/home/inspire/shopping.webp",
        "spa" to "/home/inspire/spa.webp",
        "entertainment" to "/home/inspire/entertainment.webp",
    )

    fun isMascot(art: String): Boolean = art.startsWith("/tappy/")

    fun assign(cards: List<Card>): List<String> {
        val out = arrayOfNulls<String>(cards.size)
        val used = HashSet<String>()

        // 2. Cards whose category has no photography (general): the first free picture of their topic, else the
        //    mascot in a neutral pose rotated by position (never by the card's words).
        var neutral = 0
        val topicUsed = HashSet<String>()
        cards.forEachIndexed { i, card ->
            if (categoryVariants[card.category] != null) return@forEachIndexed
            val own = card.topic?.let { topicArt[it] }.orEmpty()
            val pick = own.firstOrNull { it !in topicUsed }
            if (pick != null) {
                out[i] = pick
                topicUsed += pick
            } else {
                out[i] = neutralMascot[neutral % neutralMascot.size]
                neutral++
            }
        }

        // 3. The first free picture OF THE CARD'S OWN CATEGORY (preferred scene first, then its variants).
        cards.forEachIndexed { i, card ->
            if (out[i] != null) return@forEachIndexed
            val own = listOfNotNull(preferred[card.category]) + categoryVariants[card.category].orEmpty()
            val pick = own.firstOrNull { it !in used }
            if (pick != null) {
                out[i] = pick
                used += pick
            }
        }

        // 4. Next free scene in the pool, walked from the card's own position.
        cards.indices.forEach { i ->
            if (out[i] != null) return@forEach
            var picked = false
            for (step in pool.indices) {
                val candidate = pool[(i + step) % pool.size]
                if (candidate !in used) {
                    out[i] = candidate
                    used += candidate
                    picked = true
                    break
                }
            }
            if (!picked) out[i] = pool[i % pool.size]
        }
        return out.map { it ?: pool[0] }
    }
}

/** The bundled drawable for a web art id, or null for an id Android does not ship. */
@DrawableRes
internal fun homeCardArtRes(art: String): Int? = when (art) {
    "/home/inspire/food.webp" -> R.drawable.home_inspire_food
    "/home/inspire/food-2.webp" -> R.drawable.home_inspire_food_2
    "/home/inspire/food-3.webp" -> R.drawable.home_inspire_food_3
    "/home/inspire/travel.webp" -> R.drawable.home_inspire_travel
    "/home/inspire/travel-2.webp" -> R.drawable.home_inspire_travel_2
    "/home/inspire/travel-3.webp" -> R.drawable.home_inspire_travel_3
    "/home/inspire/shopping.webp" -> R.drawable.home_inspire_shopping
    "/home/inspire/shopping-2.webp" -> R.drawable.home_inspire_shopping_2
    "/home/inspire/shopping-3.webp" -> R.drawable.home_inspire_shopping_3
    "/home/inspire/spa.webp" -> R.drawable.home_inspire_spa
    "/home/inspire/spa-2.webp" -> R.drawable.home_inspire_spa_2
    "/home/inspire/spa-3.webp" -> R.drawable.home_inspire_spa_3
    "/home/inspire/entertainment.webp" -> R.drawable.home_inspire_entertainment
    "/home/inspire/entertainment-2.webp" -> R.drawable.home_inspire_entertainment_2
    "/home/inspire/entertainment-3.webp" -> R.drawable.home_inspire_entertainment_3
    "/home/topics/work.webp" -> R.drawable.home_topic_work
    "/home/topics/work-2.webp" -> R.drawable.home_topic_work_2
    "/home/topics/study.webp" -> R.drawable.home_topic_study
    "/home/topics/study-2.webp" -> R.drawable.home_topic_study_2
    "/home/topics/money.webp" -> R.drawable.home_topic_money
    "/home/topics/money-2.webp" -> R.drawable.home_topic_money_2
    "/home/topics/health.webp" -> R.drawable.home_topic_health
    "/home/topics/health-2.webp" -> R.drawable.home_topic_health_2
    "/home/topics/family.webp" -> R.drawable.home_topic_family
    "/home/topics/family-2.webp" -> R.drawable.home_topic_family_2
    "/home/topics/news.webp" -> R.drawable.home_topic_news
    "/home/topics/news-2.webp" -> R.drawable.home_topic_news_2
    "/home/topics/tech.webp" -> R.drawable.home_topic_tech
    "/home/topics/writing.webp" -> R.drawable.home_topic_writing
    "/tappy/thinking.png" -> R.drawable.tappy_thinking
    "/tappy/speaking.png" -> R.drawable.tappy_speaking
    "/tappy/recommendation.png" -> R.drawable.tappy_recommendation
    "/tappy/aitools.png" -> R.drawable.tappy_aitools
    "/tappy/welcome.png" -> R.drawable.tappy_welcome
    else -> null
}
