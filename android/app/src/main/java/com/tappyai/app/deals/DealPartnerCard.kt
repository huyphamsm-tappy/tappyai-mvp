package com.tappyai.app.deals

import com.tappyai.app.R

/**
 * A booking partner the server really has a tracked affiliate link for (`GET /api/deals/partners`,
 * iOS `DealPartnerCard`, web `PartnerCard`). The Deals page shows these as "open the partner's site"
 * cards, so it is never an empty shell. No price, discount or availability is claimed: they are
 * front doors.
 *
 * [descriptionKey] is the server's string key (`deals.partner.<provider>`); the words come from this
 * app's own string resources ([partnerDescriptionRes]) so they follow the app language.
 * [url] is already resolved and checked by [com.tappyai.app.deals.data.resolvePartnerLink]: an
 * absolute `https` link, or null when the server's value was unusable (the card then opens nothing).
 */
data class DealPartnerCard(
    val providerId: String,
    val partnerName: String,
    val descriptionKey: String,
    val url: String?,
)

/**
 * The string key the server sends -> this app's string resource. Null for a key this build does not
 * know: the card then simply has no description line (a raw key is never shown).
 */
fun partnerDescriptionRes(descriptionKey: String): Int? = when (descriptionKey) {
    "deals.partner.traveloka" -> R.string.deals_partner_traveloka
    "deals.partner.vexere" -> R.string.deals_partner_vexere
    "deals.partner.agoda" -> R.string.deals_partner_agoda
    "deals.partner.lazada" -> R.string.deals_partner_lazada
    else -> null
}
