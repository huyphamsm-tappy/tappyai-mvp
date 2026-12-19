package com.tappyai.app.chat.data

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull

/** One hotline of the emergency card: a short number the person can dial with one tap (never dialled by the app itself). */
data class EmergencyCardItem(
    val displayName: String,
    /** 2 to 4 ASCII digits (111, 113, 115, 1900...), as the web's `readSafetyAnnotation` and iOS `EmergencyFrames` require. */
    val phoneNumber: String,
    val operatingHours: String?,
    val freeOfCharge: Boolean,
) {
    /** The dial address: only digits ever reach it, so nothing a model or a page wrote can become a dial string. */
    val telUri: String get() = "tel:$phoneNumber"
}

/**
 * The web's emergency card (`tappy.safety.v1`, src/lib/safety/emergencyResponse.ts; iOS `EmergencyFrames`): the verified hotlines of a dangerous
 * situation. The reply's text already lists the same numbers; this card makes them one tap. The server never asks a model for these numbers.
 */
object EmergencyFrames {
    const val KIND = "tappy.safety.v1"

    /** The most hotlines one card shows (the web's longest set is three). */
    const val MAX_CARDS = 6

    /** `^\d{2,4}$`, ASCII digits only. */
    fun isShortNumber(s: String): Boolean = s.length in 2..4 && s.all { it in '0'..'9' }

    /**
     * The cards of one annotation, re-checked: a card without a 2-4 digit number or a name is dropped; an annotation with nothing usable gives
     * an empty list (no frame).
     */
    fun cards(o: JsonObject): List<EmergencyCardItem> {
        if (o.str("kind") != KIND) return emptyList()
        val raw = o["cards"] as? JsonArray ?: return emptyList()
        val out = ArrayList<EmergencyCardItem>()
        for (element in raw) {
            val card = element as? JsonObject ?: continue
            val number = card.str("phoneNumber")?.takeIf(::isShortNumber) ?: continue
            val name = card.str("displayName")?.trim()?.takeIf { it.isNotEmpty() } ?: continue
            val hours = card.str("operatingHours")?.trim()?.takeIf { it.isNotEmpty() }
            val free = (card["freeOfCharge"] as? JsonPrimitive)?.booleanOrNull == true
            out += EmergencyCardItem(name.take(120), number, hours?.take(80), free)
            if (out.size == MAX_CARDS) break
        }
        return out
    }

    private fun JsonObject.str(k: String): String? = (this[k] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
}
