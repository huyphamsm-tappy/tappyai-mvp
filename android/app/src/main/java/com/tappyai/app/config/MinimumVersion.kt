package com.tappyai.app.config

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive

/**
 * The "minimum app version" flag of `GET /api/config` (`flags.androidMinVersion`), the Android twin
 * of the web's `flags.iosMinVersion` ("1.1.0"-style string, `src/lib/config/product.ts`).
 *
 * 🚨 The web does NOT serve `androidMinVersion` yet (only `iosMinVersion`; requested in
 * `docs/uat/ANDROID-REQUESTS.md`). This reader is the ready frame: it is FAIL-OPEN, so while the
 * field is absent, null, blank or unreadable nobody is ever blocked.
 *
 * Accepted shapes, both common for a minimum-version gate:
 *  - a whole number ("14" or 14): compared with the installed `versionCode`;
 *  - a dotted version ("1.0.2"): compared with the installed `versionName` (a "-debug"/"-uat"
 *    suffix is ignored).
 */
internal object MinimumVersion {

    private val DOTTED = Regex("""^\d+(\.\d+){1,2}$""")
    private val WHOLE = Regex("""^\d{1,9}$""")

    /** The raw flag as the text the comparison needs, or null when it is not a usable value. */
    fun readRaw(element: JsonElement?): String? {
        if (element == null || element is JsonNull) return null
        val text = (element as? JsonPrimitive)?.content?.trim().orEmpty()
        return text.takeIf { WHOLE.matches(it) || DOTTED.matches(it) }
    }

    /** True only when the server asked for a newer build than this one. Anything unclear → false. */
    fun isUpdateRequired(minRaw: String?, versionCode: Int, versionName: String): Boolean {
        val min = minRaw?.trim()?.takeIf { it.isNotEmpty() } ?: return false
        return when {
            WHOLE.matches(min) -> versionCode < min.toLong()
            DOTTED.matches(min) -> compareDotted(installedName(versionName), min) < 0
            else -> false
        }
    }

    private fun installedName(versionName: String): String = versionName.substringBefore('-').trim()

    /** Numeric comparison part by part; missing parts count as 0; an unreadable installed name never blocks. */
    private fun compareDotted(installed: String, min: String): Int {
        if (!DOTTED.matches(installed) && !WHOLE.matches(installed)) return 0
        val a = installed.split('.').map { it.toLongOrNull() ?: 0L }
        val b = min.split('.').map { it.toLongOrNull() ?: 0L }
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0L }
            val y = b.getOrElse(i) { 0L }
            if (x != y) return x.compareTo(y)
        }
        return 0
    }
}
