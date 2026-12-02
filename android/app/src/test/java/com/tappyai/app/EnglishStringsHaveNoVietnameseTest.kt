package com.tappyai.app

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The English resources (`values/`) carry no Vietnamese text: the voice screen, the prefilled chat questions and the
 * booking name hint were Vietnamese in English mode. Allowed: product names that ARE Vietnamese (the "Khám phá" tab),
 * language names in their own language, and the dong sign.
 */
class EnglishStringsHaveNoVietnameseTest {
    private val vi = Regex("[àáảãạăằắẳẵặâầấẩẫậèéẻẽẹêềếểễệìíỉĩịòóỏõọôồốổỗộơờớởỡợùúủũụưừứửữựỳýỷỹỵđ]", RegexOption.IGNORE_CASE)
    private val allowedKeys = setOf(
        "guide_explore_title", "guide_explore_body", "guide_reviews_body", // the tab is named "Khám phá" in the app
        "translate_lang_vietnamese", "translate_lang_portuguese", "translate_lang_romanian", // a language in its own name
        "split_bill_total_label", "split_includes_tip", // the currency sign (đ)
        "ai_consent_body", // names the Vietnamese-language tab/feature
    )

    @Test
    fun `no English string holds Vietnamese text outside the allow list`() {
        val dirs = listOf(File("src/main/res/values")) +
            File("../features").listFiles().orEmpty().map { File(it, "src/main/res/values") } +
            File("../core").listFiles().orEmpty().map { File(it, "src/main/res/values") }
        val offenders = mutableListOf<String>()
        for (d in dirs.filter { it.isDirectory }) for (f in d.listFiles { x -> x.name.endsWith(".xml") }.orEmpty()) {
            for (m in Regex("""<string name="([^"]+)"[^>]*>([\s\S]*?)</string>""").findAll(f.readText())) {
                if (m.groupValues[1] !in allowedKeys && vi.containsMatchIn(m.groupValues[2].replace("é", "e").replace("É", "E"))) offenders += "${f.name}:${m.groupValues[1]}"
            }
        }
        assertTrue("Vietnamese in English resources: $offenders", offenders.isEmpty())
    }
}
