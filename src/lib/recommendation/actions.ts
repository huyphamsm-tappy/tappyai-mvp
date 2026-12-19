import { buildFoodOrderLinks } from '@/lib/platformLinks/food'
import { buildSpaLinks } from '@/lib/platformLinks/spa'
import { buildEntertainmentLinks } from '@/lib/platformLinks/entertainment'
import { reviewActionsForPlace, type ReviewAction } from '@/lib/ai/consultative/reviewAction'
import { isSafeHttpsUrl } from '@/lib/security/urlGuard'
import { consultativeInAgentEnabled } from '@/lib/ai/consultative/consultativeAgentFlag'
import { actionKindFor, urlKindFor, isCommerceLinkRow, isSearchFallbackRow, requiresMerchantLogin, providerOwning, type CommerceLinkRow } from '@/lib/ccp'
import { linkDepthClass } from '@/lib/commerce/linkDepth'
import { outboundLinkFacts, isDeepEnough, reportOutboundLink } from '@/lib/commerce/outboundLink'

// ── ONE ACTION LIST, ONE AUTHORITY ───────────────────────────────────────────
//
// Three shapes used to describe the same idea — `order_links`, `platform_links`
// and `review_actions` — and a fourth, `[CTA_BUTTONS]`, was written by the model
// from URL templates in the system prompt. Same platforms, same venues, two
// authorities, one of which was a language model typing URLs.
//
// 🔑 THE APPLICATION IS THE ONLY URL AUTHORITY. Every URL below is either a real
// provider URL that arrived in a tool result, or one this file constructed from
// an allow-listed template plus an encoded real name. Construction IS the
// validation: there is no code path here that accepts a URL from the model.
//
// 🚨 The existing builders are WRAPPED, not rewritten. `buildFoodOrderLinks`,
// `buildSpaLinks`, `buildEntertainmentLinks` and `reviewActionsForPlace` stay
// the source of truth for what a link should be; this module only gives their
// output one shape and one ordering.
//
// 🔑 COMMERCE LINKS (CCP, owner decisions P6-A/B, 13 Sep 2026). A row may carry
// `commerce_links` — Commerce Links the Commerce Capability Platform resolved,
// validated and ranked (src/lib/ccp). They enter this list as ordinary Actions:
// same shape, same channels, same dedupe. What makes them different is carried
// as DATA on the action (`commerce`): the merchant, how deep the URL lands, and
// whether the merchant asks for a login before the step can be completed. The
// label resolver reads that data; nothing here writes button copy.

export type ActionKind =
  | 'maps' | 'directions' | 'website' | 'order' | 'delivery' | 'booking'
  | 'reservation' | 'ticket' | 'purchase' | 'review' | 'call' | 'social'

/**
 * 🚨 THE HONESTY FIELD.
 *
 * A Serper product `link` goes to the product. A ShopeeFood order link goes to a
 * SEARCH RESULTS PAGE for the venue's name, and the venue may not be listed
 * there at all. Rendering both as "Order now" makes a promise the second cannot
 * keep, so the difference is carried as data rather than left to whoever writes
 * the button copy to remember.
 */
export type UrlKind = 'direct' | 'search'

export interface Action {
  kind: ActionKind
  urlKind: UrlKind
  url: string
  /** i18n key — never model-written text, and never a pre-translated string. */
  labelKey: string
  /** 'ShopeeFood', 'Booking.com', 'Tiki' — for the label's interpolation and for analytics. */
  platform?: string
  /** Deterministic ordering. Lower sorts first. */
  priority: number
  /** Only meaningful for `review`: true when the URL is attributed content rather than a search. */
  attributed?: boolean
  /**
   * Present only on an action the Commerce Capability Platform resolved. Facts a
   * label or a handoff event needs; never a second URL and never prose.
   */
  commerce?: CommerceActionFacts
}

/** The CCP facts an Action carries. A projection of `CommerceLinkRow`, kept scalar for the wire. */
export interface CommerceActionFacts {
  linkId: string
  requestId: string
  providerId: string
  /** L0–L5 the URL lands at for a guest. */
  depth: number
  guestDepth: number
  authRequiredAt: CommerceLinkRow['authRequiredAt']
  /** True when the merchant asks for a login BEFORE the landed step can be completed (CGV, Klook). */
  loginRequired: boolean
  /** What the user meets after the tap (Completion Pass, native contract §12). Absent on rows persisted before it existed. */
  handoff?: CommerceLinkRow['handoff']
  /** Deepest verified level after a merchant login; null = not verified. */
  authenticatedDepth?: CommerceLinkRow['authenticatedDepth']
  freshnessType: CommerceLinkRow['freshness']['freshnessType']
  /** Session-bound URLs expire (a dated stay, a hold); null = stable. */
  expiresAt: string | null
  tracked: boolean
  /** The capability the link serves — what ranking compared on. */
  capability?: CommerceLinkRow['capability']
  /** Whether that capability is the one the user asked for this turn. */
  primary: boolean
  /** Observed facts (price / availability / schedule) when a source stated them; never inferred. */
  facts?: CommerceLinkRow['facts']
}

/**
 * Per-domain priority. A table, not a judgement call at render time — and
 * certainly not the model's opinion about which platform matters.
 */
// UAT 2026-09-28 (owner): a way to book / order / buy stands BEFORE Maps whenever the card has one —
// `reservation` (the venue's own booking page) and `ticket` moved ahead of `maps`.
const PRIORITY: Record<string, ActionKind[]> = {
  food: ['order', 'delivery', 'reservation', 'maps', 'review', 'website', 'call', 'directions'],
  shopping: ['purchase', 'website', 'review'],
  travel: ['booking', 'reservation', 'maps', 'website', 'review', 'call', 'directions'],
  entertainment: ['ticket', 'reservation', 'website', 'maps', 'review', 'call', 'directions'],
  spa: ['reservation', 'website', 'maps', 'call', 'review', 'directions'],
  place: ['booking', 'reservation', 'maps', 'website', 'review', 'call', 'directions'],
}

const priorityFor = (domain: string, kind: ActionKind): number => {
  const order = PRIORITY[domain] ?? PRIORITY.place
  const i = order.indexOf(kind)
  // An action with no place in this domain's table sorts after everything that
  // has one, rather than silently jumping to the front on index -1.
  return i === -1 ? order.length : i
}

/** Platforms whose links this module builds are search pages, not destinations. */
const SEARCH_PLATFORMS = new Set(['ShopeeFood', 'GrabFood', 'BeFood', 'Booking.com', 'Agoda', 'Shopee', 'Tiki', 'Lazada', 'Vexere'])

/**
 * Label keys, one per kind. The label is resolved by the client from its own
 * dictionaries, which is what removed the prompt rule requiring the MODEL to
 * translate its own button text into the response language.
 */
/**
 * Does this URL land somewhere that names the venue, or on a front door?
 *
 * 🚨 THE MEASURED DEFECT: `buildFoodOrderLinks` returns BeFood as the bare site
 * root for every restaurant, because BeFood publishes no search page. Shown
 * beside ShopeeFood and GrabFood — both of which carry the venue's name in the
 * query — it looked like a third way to order this meal and was a homepage.
 *
 * 🔑 A SEARCH URL PASSES. This is NOT `isDirectEntityUrl`, which asks the
 * opposite question for ticket provenance: there a search page proves nothing,
 * here a search page carrying the venue's name is exactly what an order button
 * is allowed to be. Same shape, different question — do not merge them.
 *
 * The rule is about the destination, not the brand: BeFood support stays in the
 * builder and the data, and a venue-specific BeFood URL still shows.
 */
function namesTheVenue(url: string): boolean {
  try {
    const u = new URL(url)
    return u.pathname.replace(/\/+$/, '').length > 1 || u.search.length > 1
  } catch { return false }
}

/**
 * CONSULTATIVE_IN_AGENT (flag on only): hosts that resell or aggregate tickets — they are never a venue's OWN website. A card whose provider
 * "website" is one of them showed it under the label "Website" (Nhà hát Lớn → ticket-stations.com, live 2026-10-11): the button is dropped
 * instead (no official site is known; the Maps and directions buttons stay). Flag off: unchanged.
 */
const TICKET_RESELLER_HOST = /(^|\.)(ticket-stations\.com|viagogo\.[a-z.]+|stubhub\.[a-z.]+|seatgeek\.com|vivid-?seats\.com|tickpick\.com)$/i
export function venueSite(uri: string | undefined | null): string | undefined {
  if (!uri) return undefined
  if (!consultativeInAgentEnabled()) return uri
  try { return TICKET_RESELLER_HOST.test(new URL(uri).hostname) ? undefined : uri } catch { return uri }
}

/** OTA hosts whose own deep page IS the booking. */
const OTA_HOST = /(^|\.)(booking\.com|agoda\.[a-z.]+)$/i

/**
 * What the row's own `link` is, given the domain it came from.
 *
 * Shopping is the one place a link really is a product. On travel an OTA's own
 * hotel page is a booking. Everything else — an unknown host, a spa or an
 * entertainment venue's site — is a website, never guessed into either.
 */
function rowLinkKind(link: string | undefined, domain: string): ActionKind {
  if (!link) return 'website'
  if (domain === 'shopping') return 'purchase'
  let host = ''
  try { host = new URL(link).hostname.replace(/^www\./, '') } catch { return 'website' }
  if (domain === 'travel' && OTA_HOST.test(host)) return 'booking'
  return 'website'
}

const LABEL_KEY: Record<ActionKind, string> = {
  maps: 'v3.action.maps',
  directions: 'v3.action.directions',
  website: 'v3.action.website',
  order: 'v3.action.order',
  delivery: 'v3.action.delivery',
  booking: 'v3.action.booking',
  reservation: 'v3.action.reservation',
  ticket: 'v3.action.ticket',
  purchase: 'v3.action.purchase',
  review: 'v3.action.review',
  call: 'v3.action.call',
  social: 'v3.action.social',
}

/**
 * The only way an Action is created.
 *
 * Returns `null` for anything that is not a usable https URL, so a malformed or
 * unsafe value drops out of the list instead of reaching a button. `tel:` is the
 * one non-https scheme allowed, and only for `call`.
 */
function action(
  kind: ActionKind,
  url: string | undefined | null,
  domain: string,
  opts: { urlKind?: UrlKind; platform?: string; attributed?: boolean } = {},
): Action | null {
  const u = (url ?? '').trim()
  if (!u) return null
  if (kind === 'call') {
    if (!u.startsWith('tel:')) return null
  } else if (!isSafeHttpsUrl(u)) {
    return null
  }
  const platform = opts.platform
  return {
    kind,
    urlKind: opts.urlKind ?? (platform && SEARCH_PLATFORMS.has(platform) ? 'search' : 'direct'),
    url: u,
    labelKey: LABEL_KEY[kind],
    ...(platform ? { platform } : {}),
    priority: priorityFor(domain, kind),
    ...(opts.attributed !== undefined ? { attributed: opts.attributed } : {}),
  }
}

/** The row shape this builder reads. Structural — any tool result row satisfying it works. */
export interface ActionSource {
  name?: string
  address?: string
  place_id?: string
  maps_link?: string
  website_uri?: string
  phone?: string
  link?: string
  booking_link?: string
  /**
   * The venue's OWN reservation / order pages, as the maps provider listed them for this place
   * (Serper `/maps` `bookingLinks`, e.g. `hangduongquan.com/dat-ban.html`, a PasGo page). Entity
   * evidence, never a template: the provider attached them to this place.
   */
  booking_links?: readonly string[]
  agoda_link?: string
  /**
   * THIS hotel's own Agoda page, as the realtime layer's offer for the same hotel returned it (set by `attachRealtime`, never composed).
   * The lead booking action of a stay card — Agoda is the hotel affiliate partner; Booking.com is never the lead (owner, 19/11/2026).
   */
  agoda_offer_url?: string
  /**
   * Agoda's results page for the hotel's CITY (partner id, dates when known) — set by the hotel tool for a row that has no page of its own on Agoda.
   * Agoda cannot search by hotel name, so this is a `search` action, never presented as the hotel's own page.
   */
  agoda_city_url?: string
  /** This hotel's own Agoda page, proven by name + address (tools/agodaHotelPage.ts). */
  agoda_page_url?: string
  /** The registry provider the user NAMED this turn (stamped by the CCP seam); other merchants' legacy links step aside. */
  _tappy_requested_provider?: string
  order_links?: { name: string; url: string }[]
  platform_links?: { name: string; url: string }[]
  /**
   * Entity-scoped ordering evidence, moved here from the result envelope by
   * `withEntityScopedEvidence`. Area-scoped items are never attached.
   */
  order_search_results?: readonly { link?: string; title?: string; snippet?: string }[]
  review_actions?: readonly ReviewAction[]
  tiktok_review_url?: string
  has_tiktok_review?: boolean
  /** CCP row attachment — see src/lib/ccp/row.ts. Structural; a persisted row is re-checked. */
  commerce_links?: readonly CommerceLinkRow[]
}

/**
 * 🚨 A COMMERCE LINK OUTRANKS EVERY TABLE ENTRY — by construction, not by table.
 *
 * The per-domain PRIORITY table orders KINDS ("on a food turn, ordering before
 * maps"). A CCP link is not a kind; it is a verified merchant destination that
 * the platform resolved for THIS subject — deeper than any search handoff of the
 * same kind and the one action the turn exists to offer (P6-A: "→ commerce
 * handoff"). It therefore sorts before index 0 rather than being slotted into a
 * table that has no row for "the real one". Two commerce links keep CCP's own
 * ranking order (they arrive ranked; the array index is the tie-break).
 *
 * 🔑 …BUT ONLY FOR THE CAPABILITY THE USER ASKED FOR (owner correction, 13 Sep
 * 2026). A reservation link on a "find me a restaurant" or "deliver to
 * my door" turn is a capability the user did not request: it is still offered,
 * with the domain table's priority for its kind (after order links and maps),
 * never in front of them. "Deeper" is not "more relevant".
 */
const COMMERCE_PRIORITY = -1
/** The shopping affiliate partner (providerId of the CCP registry) leads a product card; at most this many other platforms follow it. */
const SHOPPING_DOMAIN = 'shopping'
const SHOPPING_LEAD = 'lazada'
const MAX_SECONDARY_SHOPPING_LINKS = 3

/**
 * Normalised destination identity: scheme-insensitive host, path without a
 * trailing slash, sorted query — so a row's own `link` and a Commerce Link's
 * `destinationUrl` to the same page are recognised as one destination even when
 * the commerce URL is a tracking wrapper.
 */
function destinationKey(url: string | undefined): string | null {
  if (!url) return null
  try {
    const u = new URL(url)
    const params = [...u.searchParams.entries()].sort(([a], [b]) => a.localeCompare(b)).map(([k, v]) => `${k}=${v}`).join('&')
    return `${u.hostname.toLowerCase().replace(/^www\./, '')}${u.pathname.replace(/\/+$/, '') || '/'}?${params}`
  } catch { return null }
}

/** Commerce Links → Actions. Invalid or unsafe rows drop out; nothing is repaired. */
function commerceActions(rows: readonly CommerceLinkRow[] | undefined, domain: string): Action[] {
  if (!Array.isArray(rows) || rows.length === 0) return []
  const out: Action[] = []
  // 19/11/2026 (owner): Lazada is the shopping affiliate partner. CCP keeps its depth-first order (a deeper product page beats a search page);
  // among rows of the same depth or deeper a Lazada row steps ahead of the other marketplaces. Pure re-ranking of rows that already exist.
  const rankIndex = (row: CommerceLinkRow, index: number): number => {
    if (domain !== SHOPPING_DOMAIN || row.providerId !== SHOPPING_LEAD || row.primary === false) return index
    const ahead = rows.findIndex(o => isCommerceLinkRow(o) && !isSearchFallbackRow(o) && o.primary !== false && o.providerId !== SHOPPING_LEAD && o.depth <= row.depth)
    return ahead >= 0 && ahead < index ? ahead - 0.5 : index
  }
  rows.forEach((row, index) => {
    if (!isCommerceLinkRow(row)) return
    // A1 (UAT 2026-09-28): the row's ONE search-page fallback (no own page on any platform). It is a
    // search and says so ("Tìm trên GrabFood"): never primary, and `buildActions` drops it when the
    // row has a real buy / order / booking action. Its destination must really be a results page.
    if (isSearchFallbackRow(row)) {
      if (row.depth !== 2 || linkDepthClass(row.destinationUrl) !== 'search') return
      const a = action(actionKindFor(row.intentType), row.url, domain, { urlKind: 'search', platform: row.merchantName })
      if (!a) return
      console.log(JSON.stringify({ type: 'tappyai_commerce_search_fallback', provider: row.providerId, tracked: row.tracked, domain }))
      out.push({ ...a, commerce: commerceFactsOf(row, false) })
      return
    }
    // 06/12/2026 (owner): a stay card's booking button is Agoda's (our hotel partner). Trip.com is not a button on the card; it is one of the
    // "Tham khảo thêm" platform links under the answer (commerce.ts attachHotelPartnerLinks).
    // Whatever tool found the hotel (`get_hotel_prices` → travel, `search_places` → place): the rule follows the Commerce Link, not the card's domain.
    if (row.providerId === 'tripcom' && row.intentType === 'book_hotel') return
    // A3.3: a Commerce Link at search / landing depth is not a CTA. The resolver no longer emits
    // one for a row, but a cached result from before still can — judged here, at the last exit.
    const facts = outboundLinkFacts(row.url, row.kind, { commerceDepth: row.depth, commerceKind: row.kind, tracked: row.tracked, providerId: row.providerId })
    if (!isDeepEnough(facts)) { reportOutboundLink(row.url, facts, { domain }); return }
    reportOutboundLink(row.url, facts, { domain })
    const kind = actionKindFor(row.intentType)
    const a = action(kind, row.url, domain, { urlKind: urlKindFor(row.kind), platform: row.merchantName })
    if (!a) return
    // 19/11/2026 (owner): Booking.com is not an affiliate partner — on a stay its page is a secondary link behind Maps, never the lead.
    const nonPartnerStay = domain === 'travel' && row.providerId === 'booking'
    const primary = row.primary !== false && !nonPartnerStay
    out.push({
      ...a,
      // Ranked order from CCP is preserved; a fraction keeps every PRIMARY commerce action ahead of
      // index 0. A secondary one keeps the table priority of its kind.
      priority: primary ? COMMERCE_PRIORITY + rankIndex(row, index) / 100 : nonPartnerStay ? priorityFor(domain, 'website') : a.priority,
      commerce: commerceFactsOf(row, primary),
    })
  })
  if (domain !== SHOPPING_DOMAIN) return out
  // Lead + at most 3 other platforms. Search fallbacks (urlKind 'search', not primary) are not counted: withoutShadowedFallbacks judges them.
  const isFallback = (a: Action) => a.urlKind === 'search' && a.commerce?.primary === false
  const kept = new Set(out.filter(a => !isFallback(a)).sort((a, b) => a.priority - b.priority).slice(0, 1 + MAX_SECONDARY_SHOPPING_LINKS))
  return out.filter(a => isFallback(a) || kept.has(a))
}

function commerceFactsOf(row: CommerceLinkRow, primary: boolean): CommerceActionFacts {
  return {
    linkId: row.linkId,
    requestId: row.requestId,
    providerId: row.providerId,
    depth: row.depth,
    guestDepth: row.guestDepth,
    authRequiredAt: row.authRequiredAt,
    loginRequired: requiresMerchantLogin(row.authRequiredAt),
    ...(row.handoff ? { handoff: row.handoff } : {}),
    ...(row.authenticatedDepth !== undefined ? { authenticatedDepth: row.authenticatedDepth } : {}),
    freshnessType: row.freshness.freshnessType,
    expiresAt: row.expiresAt,
    tracked: row.tracked,
    ...(row.capability ? { capability: row.capability } : {}),
    primary,
    ...(row.facts ? { facts: row.facts } : {}),
  }
}

/** Kinds that DO the thing (web PlaceDecision / Android PlaceCard `BOOK_KINDS`). */
const TRANSACT_KINDS: ReadonlySet<ActionKind> = new Set(['order', 'delivery', 'booking', 'reservation', 'ticket', 'purchase'])

/**
 * A1: a real action always wins over the search fallback. The fallback leaves the list when the
 * row has any direct buy / order / booking / ticket action (the venue's own page, a product page),
 * or any other action on the SAME platform — never two buttons to one merchant.
 */
function withoutShadowedFallbacks(actions: Action[], fallbackLinkIds: ReadonlySet<string>): Action[] {
  if (fallbackLinkIds.size === 0) return actions
  const isFallback = (a: Action) => !!a.commerce && fallbackLinkIds.has(a.commerce.linkId)
  const rest = actions.filter(a => !isFallback(a))
  if (rest.some(a => TRANSACT_KINDS.has(a.kind) && a.urlKind === 'direct')) return rest
  const platforms = new Set(rest.map(a => a.commerce?.providerId ?? (a.url.startsWith('http') ? providerOwning(a.url) : null)).filter((p): p is string => !!p))
  const out: Action[] = []
  let kept = false
  for (const a of actions) {
    if (!isFallback(a)) { out.push(a); continue }
    if (kept || platforms.has(a.commerce!.providerId)) continue
    kept = true
    out.push(a)
  }
  return out
}

/**
 * The Google Maps "directions" URL of a verified row (Maps URLs API, no key): destination = the row's own `name, address` text; the
 * `destination_place_id` is added only when the row carries a Google-style place id. A row with neither an address nor a place id gives
 * null — a bare name could land on a different place of the same name, so no button is better than a wrong one.
 */
export function directionsUrl(name: string, address?: string, placeId?: string): string | null {
  const n = name.trim()
  const a = (address ?? '').trim()
  const pid = (placeId ?? '').trim()
  const googleId = /^ChIJ[A-Za-z0-9_-]{16,}$/.test(pid) ? pid : ''
  if (!n || (!a && !googleId)) return null
  const dest = [n, a].filter(Boolean).join(', ').slice(0, 300)
  return `https://www.google.com/maps/dir/?api=1&destination=${encodeURIComponent(dest)}${googleId ? `&destination_place_id=${encodeURIComponent(googleId)}` : ''}`
}

/** Maps a `ReviewAction.kind` onto whether the URL is content or a place to look. */
const REVIEW_IS_SEARCH = new Set(['youtube_search_fallback'])

/**
 * Build the deterministic action list for one result row.
 *
 * `location` is the user's stated area, passed through to the order-link builder
 * exactly as `searchPlaces` passes it today — it is what makes "Highlands Quận 1"
 * search for the right branch.
 */
export function buildActions(
  src: ActionSource,
  domain: string,
  location?: string,
): Action[] {
  const out: (Action | null)[] = []
  const name = (src.name || '').trim()

  // ── Commerce Links — first, so they claim their destination in the dedupe ──
  // A row whose own `link` IS the merchant page the Commerce Link resolves to
  // (a DMX product found by Google Shopping) would otherwise show twice: once
  // as the platform's verified handoff and once as a bare "view product".
  const commerce = commerceActions(src.commerce_links, domain)
  out.push(...commerce)
  const commerceDestinations = new Set(
    (src.commerce_links ?? []).filter(isCommerceLinkRow).filter(r => !isSearchFallbackRow(r)).map(r => destinationKey(r.destinationUrl)).filter((k): k is string => !!k),
  )
  // Completion Pass live UAT (14 Sep 2026): the hotel tool's row link is the OTA property page
  // WITHOUT the stay (or in another locale); the Commerce Link is the same page with the stay
  // applied. Same merchant, same subject → the row link is the duplicate, by provider.
  const commerceProviders = new Set((src.commerce_links ?? []).filter(isCommerceLinkRow).filter(r => !isSearchFallbackRow(r)).map(r => r.providerId))
  const rowOwner = src.link ? providerOwning(src.link) : null
  // Live UAT 14 Sep 2026: "… trên Agoda" must not render a Booking.com row link or a Booking.com
  // search beside the Agoda handoff. A legacy link on ANOTHER registry merchant steps aside when
  // the user named one; links on no registry merchant (Maps, a website) are untouched.
  const requestedProvider = typeof src._tappy_requested_provider === 'string' ? src._tappy_requested_provider : null
  const otherMerchant = (url: string | undefined): boolean => { const o = url ? providerOwning(url) : null; return !!requestedProvider && !!o && o !== requestedProvider }
  const rowLink = commerceDestinations.has(destinationKey(src.link) ?? '') || (rowOwner && commerceProviders.has(rowOwner)) || otherMerchant(src.link) ? undefined : src.link

  // ── Ordering / delivery — food only, and only from the shipped builder ─────
  // Recomputed here when the row did not carry them, so an entity built outside
  // the food enrichment path still gets the same links the same way. Never
  // hand-assembled: one builder, one set of templates.
  /**
   * 🔑 A REAL ORDER PAGE FOR *THIS* VENUE OUTRANKS A SEARCH FOR IT.
   *
   * `order_search_results` is a Serper search whose every item was scored by
   * `placeNamedBy`; only items whose own text names exactly ONE place from the
   * result set are tagged `evidence_scope: 'entity'`, and only those are attached
   * to a row (see `withEntityScopedEvidence`). Such an item IS this venue's page
   * on ShopeeFood/GrabFood/Baemin, so it is a DIRECT destination.
   *
   * 🚨 An `area` item never reaches here. A listicle saying "ShopeeFood has lots
   * of bún bò places" is not evidence that THIS restaurant delivers, and turning
   * one into an order button is the claim `isOrderingClaim` exists to stop in
   * prose. Same rule, same evidence, different surface.
   */
  for (const ev of src.order_search_results ?? []) {
    if (!ev?.link || !namesTheVenue(ev.link)) continue
    const facts = outboundLinkFacts(ev.link, 'order')
    reportOutboundLink(ev.link, facts, { domain })
    if (!isDeepEnough(facts)) continue
    out.push(action('order', ev.link, domain, { urlKind: 'direct', attributed: true }))
  }
  /**
   * A3.3 / A3.6 (owner, 2026-09-20): GrabFood and ShopeeFood are Tier 2 CTAs on the CARD — and a
   * CTA is the venue's OWN page on the platform (the entity-scoped evidence above, or a Commerce
   * Link), never the platform's search for its name and never a front door. The legacy
   * `order_links` (GrabFood search + BeFood homepage) were exactly those and are not emitted;
   * `buildFoodOrderLinks` stays for the prose injector's legacy surfaces only.
   */
  void buildFoodOrderLinks

  /**
   * 🔑 THE VENUE'S OWN BOOKING / ORDER PAGE, AS THE MAPS PROVIDER LISTED IT (UAT 2026-09-28).
   *
   * Measured live: "Hàng Dương Quán Quận 1" arrived with
   * `booking_links: ["https://hangduongquan.com/dat-ban.html"]` and "Quán Bụi Central" with its
   * `quan-bui.com/eforms/reservation-form/6/` — and both cards showed Maps / Review / Call only,
   * because nothing here read the field. They are entity evidence (the provider attached them to
   * THIS place), deep by construction; a front door (bare host) is still refused. A page on a
   * delivery platform is an order action, anything else a reservation.
   */
  if (domain !== 'shopping' && domain !== 'travel') {
    for (const url of (src.booking_links ?? []).slice(0, 3)) {
      if (typeof url !== 'string' || !namesTheVenue(url)) continue
      const owner = providerOwning(url)
      // 17/11: "reservation" says WHAT the page does, and that is known only when the search was for a kind of venue that takes
      // reservations (food, spa, entertainment). On a plain place search (a historic site, a museum, a park: domain 'place') the same
      // provider link is kept, as the venue's page: a "Đặt chỗ" button on a monument claimed something no data said.
      const kind: ActionKind = owner === 'shopeefood' || owner === 'grabfood' || owner === 'befood' ? 'order' : domain === 'place' ? 'website' : 'reservation'
      out.push(action(kind, url, domain, { urlKind: 'direct', attributed: true }))
    }
  }

  // ── Platform links — spa and entertainment: website + maps, nothing more ───
  const platformLinks = src.platform_links ?? (
    name && domain === 'spa' ? buildSpaLinks(name, venueSite(src.website_uri), src.maps_link)
      : name && domain === 'entertainment' ? buildEntertainmentLinks(name, venueSite(src.website_uri), src.maps_link)
        : []
  )
  for (const l of platformLinks) {
    const kind: ActionKind = /maps/i.test(l.name) ? 'maps' : 'website'
    out.push(action(kind, l.url, domain, { platform: l.name }))
  }

  // ── Travel ────────────────────────────────────────────────────────────────
  // The legacy OTA search actions are skipped for a merchant that already has a Commerce Link on
  // the row (its property page beats its results page), and Agoda's link only when it is a real
  // search — Agoda's search URL drops the query (verified 14 Sep 2026), so the tool now hands a
  // front door, which is never a "Tìm phòng trên Agoda" on a hotel.
  // A3.3 (2026-09-20): Booking.com's results page and Agoda's front door are search / homepage
  // depth — never a CTA. A hotel's booking action is its OWN page on the OTA (the row link below,
  // or a Commerce Link with the stay applied).
  void otherMerchant

  // 19/11/2026 (owner): the hotel card's lead booking action is THIS hotel's own Agoda page (the realtime offer's URL, which came from a
  // tool result), never a Booking.com search. Only a deep page passes (a front door / search page is refused, A3.3); a Commerce Link to
  // Agoda already on the row owns the slot; a turn that named another merchant keeps that merchant's links instead.
  if (domain === 'travel' && src.agoda_offer_url && !commerceProviders.has('agoda') && !otherMerchant(src.agoda_offer_url) && providerOwning(src.agoda_offer_url) === 'agoda') {
    const facts = outboundLinkFacts(src.agoda_offer_url, 'booking')
    reportOutboundLink(src.agoda_offer_url, facts, { domain })
    if (isDeepEnough(facts)) out.push(action('booking', src.agoda_offer_url, domain, { urlKind: 'direct', platform: 'Agoda' }))
  }
  // 06/12/2026 (owner): THIS hotel's own Agoda page, found by name and proven by its text (tools/agodaHotelPage.ts) — a direct page, so the button
  // opens the right hotel. A row without one keeps the city-results fallback below, labelled as a search.
  if (src.agoda_page_url && !commerceProviders.has('agoda') && !out.some(a => a?.kind === 'booking' && a.platform === 'Agoda') && providerOwning(src.agoda_page_url) === 'agoda') {
    const facts = outboundLinkFacts(src.agoda_page_url, 'booking')
    reportOutboundLink(src.agoda_page_url, facts, { domain })
    if (isDeepEnough(facts)) {
      const a = action('booking', src.agoda_page_url, domain, { urlKind: 'direct', platform: 'Agoda' })
      if (a) out.push(a)
    }
  }
  // 06/12/2026 (owner): every stay card has an Agoda booking button. A row with no page of its own on Agoda (no realtime offer, no Commerce Link)
  // gets Agoda's results for its city — honest `urlKind: 'search'` (Agoda cannot search by name), partner id on the URL, never "direct".
  // (`agoda_city_url` is only ever set on a hotel row by the tool layer, so no domain check: a hotel found through `search_places` has domain 'place'.)
  if (src.agoda_city_url && !commerceProviders.has('agoda') && !out.some(a => a?.kind === 'booking' && a.platform === 'Agoda') && providerOwning(src.agoda_city_url) === 'agoda') {
    const a = action('booking', src.agoda_city_url, domain, { urlKind: 'search', platform: 'Agoda' })
    if (a) out.push(a)
  }

  // ── The row's own link — and it is not a "product" outside shopping ───────
  //
  // 🚨 MEASURED ON A TRAVEL TURN: every hotel carried a `purchase` action
  // rendering as "Xem sản phẩm" whose URL was
  // `booking.com/hotel/vn/<hotel>.vi.html` — that hotel's OWN page on Booking.
  // A room is not a product, and the label said the wrong thing about a
  // perfectly good destination.
  //
  // The link's HOST decides what it is, because that is the only honest source:
  // an OTA's own hotel page is a booking, anything else is just the venue's
  // website. Nothing is guessed from the domain alone.
  const rowKind = rowLinkKind(rowLink, domain)
  if (rowLink && (rowKind === 'purchase' || rowKind === 'booking')) {
    // A3.3: a purchase / booking CTA is the product's or the hotel's OWN page. A Google Shopping
    // row link (`google.com/…ibp=oshop…`), an OTA results page or a front door is reported and
    // dropped — the card shows no CTA rather than a wrong one.
    const facts = outboundLinkFacts(rowLink, rowKind)
    reportOutboundLink(rowLink, facts, { domain })
    if (isDeepEnough(facts)) {
      const a = action(rowKind, rowLink, domain, { urlKind: 'direct' })
      // Booking.com is not an affiliate partner (owner, 19/11/2026): on a stay its page stays as a secondary link, behind Maps — never the lead.
      // Lazada is the shopping affiliate partner (owner, 19/11/2026): a deep Lazada product page that came with the row leads the other marketplaces' pages (same kind).
      const lazadaLead = a && domain === SHOPPING_DOMAIN && rowKind === 'purchase' && providerOwning(rowLink) === SHOPPING_LEAD
      out.push(a && domain === 'travel' && providerOwning(rowLink) === 'booking' ? { ...a, priority: priorityFor(domain, 'website') } : a && lazadaLead ? { ...a, priority: COMMERCE_PRIORITY - 0.5 } : a)
    }
  } else {
    out.push(action(rowKind, rowKind === 'website' ? venueSite(rowLink) : rowLink, domain, { urlKind: 'direct' }))
  }

  // ── Universal ─────────────────────────────────────────────────────────────
  out.push(action('maps', src.maps_link, domain, { urlKind: 'direct' }))
  // CONSULTATIVE_IN_AGENT (flag on only): a "Directions" button — the Google Maps URLs API (https://www.google.com/maps/dir/?api=1&destination=…),
  // built HERE from the row's own name + address (+ place_id when it is a real Google place id). No model text, no new provider, no key.
  if (consultativeInAgentEnabled()) out.push(action('directions', directionsUrl(name, src.address, src.place_id), domain, { urlKind: 'direct' }))
  out.push(action('website', venueSite(src.website_uri), domain, { urlKind: 'direct' }))
  if (src.phone) out.push(action('call', `tel:${src.phone.replace(/[^\d+]/g, '')}`, domain, { urlKind: 'direct' }))

  // ── Reviews — the ladder, with its `attributed` flag intact ────────────────
  const reviews = src.review_actions ?? (name || src.place_id ? reviewActionsForPlace({
    name,
    place_id: src.place_id,
    maps_link: src.maps_link,
    website_uri: src.website_uri,
    tiktok_review_url: src.tiktok_review_url,
    has_tiktok_review: src.has_tiktok_review,
  }) : [])
  for (const r of reviews) {
    // Maps and website already have their own entries above; re-adding them as
    // "review" would show the same URL twice under two different promises.
    if (r.kind === 'google_maps' || r.kind === 'official_website') continue
    // 06/12/2026 (owner): a review button is a real clip (a TikTok post, a YouTube video) or it is not shown. A search page is not a review, so
    // the ladder's `youtube_search_fallback` never reaches a card; no real clip → no review button.
    if (REVIEW_IS_SEARCH.has(r.kind)) continue
    out.push(action('review', r.url, domain, {
      urlKind: 'direct',
      attributed: r.attributed,
    }))
  }

  const fallbackLinkIds = new Set((src.commerce_links ?? []).filter(isCommerceLinkRow).filter(isSearchFallbackRow).map(r => r.linkId))
  return withoutShadowedFallbacks(dedupe(out.filter((a): a is Action => a !== null)), fallbackLinkIds).sort((a, b) => a.priority - b.priority)
}

/**
 * One URL, one button.
 *
 * The same address legitimately arrives from two builders — `platform_links`
 * carries a Google Maps URL and so does `maps_link` — and showing it twice reads
 * as two different destinations. First claimant wins, which preserves the
 * kind the higher-priority producer chose.
 */
function dedupe(actions: Action[]): Action[] {
  const seen = new Set<string>()
  const out: Action[] = []
  for (const a of actions) {
    const key = `${a.kind}|${a.url}`
    if (seen.has(key)) continue
    // A URL already claimed by ANOTHER kind is also a duplicate destination.
    if ([...seen].some(k => k.endsWith(`|${a.url}`))) continue
    seen.add(key)
    out.push(a)
  }
  return out
}
