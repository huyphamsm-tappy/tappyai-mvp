/**
 * A HOTEL CARD'S AGODA BUTTON OPENS THAT HOTEL — NOT THE CITY'S RESULTS.
 *
 * Agoda has no search by name, and its realtime API answers for a city's top rows, so a hotel outside those
 * rows (a card found by Maps) used to get only "results for the city" (`urlKind: 'search'`) — the owner's
 * UAT: "that button is not the right hotel, and it comes and goes".
 *
 * The page IS findable: Agoda's own hotel pages are indexed under the hotel's name. This module asks a web
 * search for `site:agoda.com "<name>"` and accepts a result only when ALL of these hold:
 *   1. the link is a hotel page of Agoda's own host (`/<slug>/hotel/<city>-vn.html`, never a search or a city page),
 *   2. the result's text carries EVERY meaningful word of the hotel's head name in one clause,
 *   3. the same text names a place from the hotel's OWN address (street, ward, district or city) — so the same
 *      brand in another town is not taken for it,
 *   4. the name is not made only of generic words.
 * Nothing is composed from the name: the URL is the one the search returned, carrying only the partner id.
 * No page that passes ⇒ null ⇒ the caller keeps its honest city-results fallback.
 */
import { areaPhrasesOf, isGenericName, textNamesArea, textNamesWholeHeadName } from '@/lib/links/placeAttribution'

/** Agoda partner site id (partner portal, approved 29/10/2026) — the value the CCP provider registry carries. */
export const AGODA_PARTNER_CID = '1974819'

export interface WebRow { title?: string | null; link?: string | null; snippet?: string | null }
export type WebSearch = (query: string) => Promise<ReadonlyArray<WebRow> | null>

const HOTEL_PATH = /^(?:\/[a-z]{2}-[a-z]{2})?\/[^/]+\/hotel\/[a-z0-9-]+\.html$/i

/** The tracked URL of an Agoda hotel page, or null when the link is anything else. */
export function agodaHotelPageUrl(link: string | null | undefined): string | null {
  if (typeof link !== 'string') return null
  try {
    const u = new URL(link)
    if (u.protocol !== 'https:') return null
    const host = u.hostname.toLowerCase()
    if (host !== 'www.agoda.com' && host !== 'agoda.com') return null
    if (!HOTEL_PATH.test(u.pathname)) return null
    return `https://www.agoda.com${u.pathname}?cid=${AGODA_PARTNER_CID}`
  } catch { return null }
}

/** The one Agoda page a search result set proves to be THIS hotel, or null. Pure. */
export function verifiedAgodaPage(
  rows: ReadonlyArray<WebRow> | null | undefined,
  hotel: { name: string; address?: string | null },
): string | null {
  if (!hotel.name.trim() || isGenericName(hotel.name)) return null
  const phrases = areaPhrasesOf(hotel.address, { includeCity: true })
  if (phrases.length === 0) return null
  const found = new Set<string>()
  for (const r of rows ?? []) {
    const url = agodaHotelPageUrl(r?.link)
    if (!url) continue
    const title = r.title ?? ''
    const snippet = r.snippet ?? ''
    if (textNamesWholeHeadName(title, snippet, hotel.name) && textNamesArea(title, snippet, phrases)) found.add(url)
  }
  // Two different pages passing means the text cannot tell them apart (a chain's branches): no guess.
  return found.size === 1 ? [...found][0] : null
}

export function agodaPageQuery(hotel: { name: string; address?: string | null }): string {
  const head = hotel.name.split(/\s[-–|]\s|[,;:()]/)[0]?.trim() || hotel.name.trim()
  return `site:agoda.com "${head}"`
}

/** Resolve a hotel's own Agoda page through `search`; never throws, never waits past `timeoutMs`. */
export async function resolveAgodaHotelPage(
  hotel: { name: string; address?: string | null },
  search: WebSearch,
  timeoutMs = 3000,
): Promise<string | null> {
  try {
    const rows = await Promise.race([
      search(agodaPageQuery(hotel)),
      new Promise<null>(res => setTimeout(() => res(null), timeoutMs)),
    ])
    return verifiedAgodaPage(rows, hotel)
  } catch { return null }
}
