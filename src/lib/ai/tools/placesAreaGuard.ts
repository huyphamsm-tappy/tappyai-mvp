/**
 * A PLACE SEARCH ANSWERS FOR THE AREA THE PERSON ASKED ABOUT — NOT FOR WHATEVER THE PROVIDER FOUND NEAREST.
 *
 * Maps answers "khách sạn Tam Đảo" with the best-ranked rows it has around the centre; when the named
 * place is small, that includes towns twenty kilometres away (Vĩnh Yên for Tam Đảo). The old guard only
 * existed for cities the product's own list knows (`belongsToDestination`), so a place that list does
 * not know — a hill town, an island, a district — had no boundary at all, and a card for a hotel in
 * another province reached the user next to a model that had itself said "the result is not Tam Đảo".
 *
 * The rule is geometric and carries no place names: when the search was centred on the place the person
 * NAMED (a district they stated, or a place looked up by its name), a row further from that centre than
 * the radius of such a place is not an answer to the question, and is dropped before it can become a card.
 * A row without coordinates cannot be judged and stays (the provider's own ranking decides, as before).
 */

export const NAMED_AREA_RADIUS_KM = 15
/** A named district is smaller than a named town. */
export const STATED_DISTRICT_RADIUS_KM = 10
/** Attraction / cinema searches read city scale (zoom 12) — the radius grows with the question. */
export const CITY_SCALE_RADIUS_KM = 30

const toRad = (d: number) => (d * Math.PI) / 180

export function distanceKm(a: { lat: number; lng: number }, b: { lat: number; lng: number }): number {
  const dLat = toRad(b.lat - a.lat)
  const dLng = toRad(b.lng - a.lng)
  const h = Math.sin(dLat / 2) ** 2 + Math.cos(toRad(a.lat)) * Math.cos(toRad(b.lat)) * Math.sin(dLng / 2) ** 2
  return 2 * 6371 * Math.asin(Math.min(1, Math.sqrt(h)))
}

export function radiusForNamedArea(kind: 'district' | 'place', cityScale: boolean): number {
  if (cityScale) return CITY_SCALE_RADIUS_KM
  return kind === 'district' ? STATED_DISTRICT_RADIUS_KM : NAMED_AREA_RADIUS_KM
}

/** Keep the rows inside `radiusKm` of the centre; rows with no usable coordinates are kept. */
export function withinNamedArea<T extends { lat?: unknown; lng?: unknown }>(
  rows: readonly T[],
  centre: { lat: number; lng: number },
  radiusKm: number,
): T[] {
  return rows.filter(r => {
    if (typeof r.lat !== 'number' || typeof r.lng !== 'number') return true
    return distanceKm(centre, { lat: r.lat, lng: r.lng }) <= radiusKm
  })
}
