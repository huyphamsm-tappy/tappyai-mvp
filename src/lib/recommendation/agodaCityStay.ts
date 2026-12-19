import { agodaCityIdFor } from '@/lib/providers/realtime/locations'

// Agoda has no search by hotel name (/search?q= and ?textToSearch= drop the query, verified 14/09/2026): its results grammar takes the NUMERIC city id.
// A hotel card that has no page of its own on Agoda (no realtime offer) therefore gets the honest fallback — Agoda's results for the CITY, with the
// stay's dates when they are known, carrying the owner's partner id. The action is marked `urlKind: 'search'`; it is never presented as that hotel's page.

/** Agoda partner site id (partner portal, approved 29/10/2026) — the same value the CCP provider registry carries. */
const AGODA_CID = '1974819'
const ISO_DAY = /^\d{4}-\d{2}-\d{2}$/

export interface AgodaCityStayInput {
  destination?: string
  checkIn?: string
  checkOut?: string
  adults?: number
}

/** Agoda results page for a destination's city, or null when the city id is unknown (a name is never guessed into an id). */
export function agodaCityStayUrl(i: AgodaCityStayInput): string | null {
  const city = agodaCityIdFor(i.destination)
  if (!city) return null
  const p = new URLSearchParams({ city, cid: AGODA_CID })
  const { checkIn, checkOut } = i
  if (checkIn && checkOut && ISO_DAY.test(checkIn) && ISO_DAY.test(checkOut)) {
    const nights = Math.round((Date.parse(checkOut) - Date.parse(checkIn)) / 86_400_000)
    if (nights >= 1 && nights <= 90) {
      p.set('checkin', checkIn)
      p.set('checkout', checkOut)
      p.set('los', String(nights))
      p.set('adults', String(Number.isInteger(i.adults) && (i.adults as number) >= 1 && (i.adults as number) <= 30 ? i.adults : 2))
      p.set('rooms', '1')
    }
  }
  return `https://www.agoda.com/search?${p}`
}
