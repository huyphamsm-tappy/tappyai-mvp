package com.tappyai.app.deals.data

import com.tappyai.app.deals.DealPartnerCard
import kotlinx.serialization.Serializable
import java.net.URI

/** Wire shape of `GET /api/deals/partners` — `{ success, partners: [{ providerId, partnerName, descriptionKey, url }] }`. */
@Serializable
data class DealPartnersResponseDto(val partners: List<DealPartnerDto> = emptyList())

@Serializable
data class DealPartnerDto(
    val providerId: String = "",
    val partnerName: String = "",
    val descriptionKey: String = "",
    val url: String = "",
)

/**
 * The partner cards the page draws, in the server's order: only the allowlisted partners (web
 * `onlyAllowedPartners(body.partners)`, iOS `fetchPartnerCards`), one card per provider, none without
 * an id or a name. The link is resolved against [baseUrl] (a tracked link may be a path on the
 * server's own origin, `/go/at?...`).
 */
internal fun partnerCardsFrom(dtos: List<DealPartnerDto>, baseUrl: String): List<DealPartnerCard> =
    dtos.asSequence()
        .filter { it.providerId.isNotBlank() && it.partnerName.isNotBlank() }
        .filter { isAllowedDealPartner(it.partnerName) }
        .distinctBy { it.providerId }
        .map {
            DealPartnerCard(
                providerId = it.providerId,
                partnerName = it.partnerName.trim(),
                descriptionKey = it.descriptionKey,
                url = resolvePartnerLink(it.url, baseUrl),
            )
        }
        .toList()

/**
 * The address a card opens: an absolute `https` link with a host, or a path (`/go/at...`) resolved on
 * the server's own origin and then held to the same rule. Anything else (blank, `http:`,
 * `javascript:`, `tel:`, a custom scheme, whitespace or control characters) opens nothing — iOS
 * `DealPartnerCardLink` / `DealLink`.
 */
internal fun resolvePartnerLink(raw: String?, baseUrl: String): String? {
    val t = raw?.trim().orEmpty()
    if (t.startsWith("/") && !t.startsWith("//")) {
        if (hasControlOrSpace(t)) return null
        val origin = originOf(baseUrl) ?: return null
        return httpsLinkOrNull(origin + t)
    }
    return httpsLinkOrNull(t)
}

internal fun httpsLinkOrNull(raw: String): String? {
    val t = raw.trim()
    if (t.isEmpty() || hasControlOrSpace(t)) return null
    val uri = runCatching { URI(t) }.getOrNull() ?: return null
    if (!uri.scheme.equals("https", ignoreCase = true)) return null
    if (uri.host.isNullOrEmpty()) return null
    return t
}

private fun hasControlOrSpace(s: String): Boolean = s.any { it.code < 0x21 || it.code == 0x7f }

private fun originOf(base: String): String? {
    val u = runCatching { URI(base.trim()) }.getOrNull() ?: return null
    val scheme = u.scheme ?: return null
    val host = u.host ?: return null
    val port = if (u.port >= 0) ":${u.port}" else ""
    return "$scheme://$host$port"
}
