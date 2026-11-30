package com.tappyai.app.deals.data

import com.tappyai.app.deals.Deal

/**
 * The Deals page shows only the deals of four partners (owner decision 2026-11-20): Accesstrade,
 * Lazada, Agoda and Vexere. Mirror of the web's `src/lib/deals/partnerAllowlist.ts`. The feed
 * itself (`GET /api/deals`) is shared with every client and is not changed; each client filters
 * what it draws.
 *
 * A partner name matches when its letters and digits (lower-cased, everything else removed) BEGIN
 * with one of the four, so "Lazada", "lazada.vn" and "Accesstrade VN" match but "notagoda" does not.
 */
// 30/11/2026: "shopee" joins the list, in step with the web (`partnerAllowlist.ts`, owner 29/11/2026: the
// Accesstrade account receives Shopee's offers). Traveloka is NOT on the list on the web either, so its
// partner card (which the server still returns) is dropped here exactly as it is there.
internal val ALLOWED_DEAL_PARTNERS: List<String> = listOf("accesstrade", "lazada", "agoda", "vexere", "shopee")

internal fun isAllowedDealPartner(name: String?): Boolean {
    val n = name?.trim()?.lowercase()?.replace(Regex("[^a-z0-9]+"), "").orEmpty()
    return n.isNotEmpty() && ALLOWED_DEAL_PARTNERS.any { n == it || n.startsWith(it) }
}

internal fun onlyAllowedPartners(deals: List<Deal>): List<Deal> = deals.filter { isAllowedDealPartner(it.partnerName) }
