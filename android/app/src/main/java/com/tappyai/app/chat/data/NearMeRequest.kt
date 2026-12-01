package com.tappyai.app.chat.data

import java.text.Normalizer

/**
 * Does a question ask for what is NEAR the person? (iOS `NearMeRequest`, web Round 42.) Such a question goes out with a NEW position fix, never an older
 * one: the kept fix may be hours old and "near me" would then mean somewhere the person no longer is. Any other question keeps the last known one.
 * Matching ignores case and accents ("gan toi" = "gần tôi"); "quanh tôi / xung quanh tôi / quanh mình" are only matched with their accents (their
 * unaccented forms are other words).
 */
object NearMeRequest {
    private val plain = Regex("""(?:^|[^a-z0-9])(?:gan toi|gan minh|gan cho toi|gan cho minh|quanh day|xung quanh day|near me|nearby|around here|gan tui|near here|around me)(?![a-z0-9])""")
    private val marked = Regex("""(?:^|[^\p{L}\p{N}])(?:quanh tôi|xung quanh tôi|quanh mình)(?![\p{L}\p{N}])""")

    fun matches(text: String): Boolean {
        if (text.isEmpty()) return false
        val folded = Normalizer.normalize(text.lowercase().replace('đ', 'd'), Normalizer.Form.NFD).replace(Regex("""\p{Mn}+"""), "")
        if (plain.containsMatchIn(folded)) return true
        return marked.containsMatchIn(Normalizer.normalize(text, Normalizer.Form.NFC).lowercase())
    }
}
