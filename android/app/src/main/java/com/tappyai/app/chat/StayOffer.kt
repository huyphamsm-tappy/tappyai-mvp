package com.tappyai.app.chat

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * A stay card's reference-price line (web `src/lib/recommendation/stayOffer.ts`, iOS `StayOffer.swift`): the price the
 * provider's realtime check returned for THIS hotel, with the platform and the time of the check. Only the provider's
 * structured fields; nothing here computes or guesses a price.
 */
data class StayOffer(
    val platform: String,
    val amount: Double,
    /** `VND` or `USD`. */
    val currency: String,
    /** `per_night` or `total`. */
    val unit: String,
    val nights: Int?,
    val guests: Int?,
    /** ISO-8601 time of the check. */
    val checkedAt: String,
    /** The booking page of THIS hotel on that platform, when the server sent one (https only): the card's own «Đặt phòng» button (iOS 79b5485). */
    val url: String? = null,
)

/** The largest price the line will state (a trillion): an offer above it is no offer. */
private const val MAX_AMOUNT = 1e12

/**
 * Reads the annotation's `stayOffer` like the web's `readStayOffer`: every field the line needs must be a real value, otherwise
 * there is no offer. Never throws, so a malformed offer cannot make the place (and its card) disappear.
 */
fun readStayOffer(raw: JsonElement?): StayOffer? {
    val o = raw as? JsonObject ?: return null
    fun prim(k: String) = o[k] as? JsonPrimitive
    val amountP = prim("amount")
    if (amountP == null || amountP.isString) return null
    val amount = amountP.doubleOrNull ?: return null
    if (!amount.isFinite() || amount <= 0 || amount > MAX_AMOUNT) return null
    val currency = prim("currency")?.takeIf { it.isString }?.contentOrNull
    if (currency != "VND" && currency != "USD") return null
    val unit = prim("unit")?.takeIf { it.isString }?.contentOrNull
    if (unit != "per_night" && unit != "total") return null
    val platform = prim("platform")?.takeIf { it.isString }?.contentOrNull?.trim()
    if (platform.isNullOrEmpty()) return null
    val checkedAt = prim("checkedAt")?.takeIf { it.isString }?.contentOrNull
    if (checkedAt == null || parseCheck(checkedAt) == null) return null
    fun whole(k: String): Int? = prim(k)?.takeIf { !it.isString }?.intOrNull?.takeIf { it in 1..30 }
    val url = prim("url")?.takeIf { it.isString }?.contentOrNull?.trim()?.takeIf { it.lowercase().startsWith("https://") }
    return StayOffer(platform, amount, currency, unit, whole("nights"), whole("guests"), checkedAt, url)
}

private fun parseCheck(iso: String): OffsetDateTime? = runCatching { OffsetDateTime.parse(iso) }.getOrNull()

/** "1.200.000đ" (vi) or "1,200,000 VND" (en); a USD price is "120 USD". Never a computed figure: the amount is the provider's. */
fun stayMoney(o: StayOffer, vi: Boolean): String {
    if (o.currency == "USD") return (if (o.amount == Math.rint(o.amount)) o.amount.toLong().toString() else o.amount.toString()) + " USD"
    val n = Math.round(o.amount)
    val sep = if (vi) '.' else ','
    val digits = n.toString()
    val grouped = buildString {
        digits.forEachIndexed { i, c ->
            if (i > 0 && (digits.length - i) % 3 == 0) append(sep)
            append(c)
        }
    }
    return if (vi) grouped + "đ" else "$grouped VND"
}

/**
 * The one line, or null when the time of the check cannot be read. The templates carry {price} {guests} {platform} {time} {date};
 * the check time is shown in Vietnam time (the stay's own clock).
 */
fun stayOfferLine(o: StayOffer, vi: Boolean, nightTemplate: String, totalTemplate: String, guestsTemplate: String): String? {
    val at = parseCheck(o.checkedAt) ?: return null
    val zone = ZoneId.of("Asia/Ho_Chi_Minh")
    val time = at.atZoneSameInstant(zone).format(DateTimeFormatter.ofPattern("HH:mm", Locale.US))
    val date = at.atZoneSameInstant(zone).format(DateTimeFormatter.ofPattern("dd/MM/yyyy", Locale.US))
    val guests = o.guests?.let { guestsTemplate.replace("{n}", it.toString()) } ?: ""
    return (if (o.unit == "per_night") nightTemplate else totalTemplate)
        .replace("{price}", stayMoney(o, vi))
        .replace("{guests}", guests)
        .replace("{platform}", o.platform)
        .replace("{time}", time)
        .replace("{date}", date)
}
