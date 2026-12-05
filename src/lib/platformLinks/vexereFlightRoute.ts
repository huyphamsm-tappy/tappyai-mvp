// Vexere's flight search URL for a real route, date(s) and passenger count (owner 2/12/2026: "Vexere is our partner, it has flight links for us").
//
// Read from Vexere's own search on 2/12/2026: a SGN-HAN search lands on
//   /vn/ve-may-bay/dat-ve-may-bay.vi?from=29_area&to=24_area&from_airport=…&to_airport=…&from_station=SGO&to_station=HNO&date[depart]=2026-12-02&passenger[adt]=1&passenger[chd]=0&passenger[inf]=0&fare_class=PT
// and the reduced form below (no airport ids) was opened with a return date and two adults: the page showed SGN - HAN, Ngày đi T6 11/12/2026, Ngày về T2 14/12/2026, 2 Hành khách,
// with the fares of the dated list. The brackets travel percent-encoded (the URL guard refuses raw ones), as the rail link does.
//
// The area ids are Vexere's own. They are read from the flight route links on https://vexere.com/vn/ve-may-bay.vi (…/tu-sai-gon-di-ha-noi.29.24.vi: SGN 29, HAN 24) on 2/12/2026,
// never guessed. An airport that is not listed here (Cao Bằng has no flights on Vexere) gives null: the caller keeps the plain landing page, which is what it linked before.
// Pure: no I/O, no affiliate parameters (travel.ts adds them).

import { vexereAreaForIata } from '@/lib/geo/vnAirports'

// 5/12/2026: the table moved to src/lib/geo/vnAirports.ts (every airport Vexere's flight search offers, ids read from its search pages, 21 airports; Vân Đồn = 612 was missing here).
export function vexereFlightAreaId(iata: string): number | null {
  return vexereAreaForIata(iata)
}

const ISO_DAY = /^(\d{4})-(\d{2})-(\d{2})$/
function isRealDay(s: string): boolean {
  const m = ISO_DAY.exec(s)
  if (!m) return false
  const d = new Date(Date.UTC(Number(m[1]), Number(m[2]) - 1, Number(m[3])))
  return d.toISOString().slice(0, 10) === s
}

export interface VexereFlightRoute {
  /** IATA code of the departure airport. */
  origin: string
  /** IATA code of the arrival airport. */
  destination: string
  /** YYYY-MM-DD */
  departDate: string
  /** YYYY-MM-DD, only for a round trip; ignored unless after the departure. */
  returnDate?: string
  /** Adults; 1 when absent, at most 9. */
  passengers?: number
}

const BASE = 'https://vexere.com/vn/ve-may-bay/dat-ve-may-bay.vi'

/** The Vexere flight search URL for the route, or null when it cannot be exact (unknown airport, same airport twice, a date that is not a real day). */
export function vexereFlightRouteUrl(r: VexereFlightRoute): string | null {
  const from = vexereFlightAreaId(r.origin)
  const to = vexereFlightAreaId(r.destination)
  if (from === null || to === null || from === to) return null
  if (!isRealDay(r.departDate)) return null
  const back = r.returnDate && isRealDay(r.returnDate) && r.returnDate > r.departDate ? r.returnDate : null
  const adults = Math.min(9, Math.max(1, Math.floor(r.passengers ?? 1) || 1))
  return `${BASE}?from=${from}_area&to=${to}_area&date%5Bdepart%5D=${r.departDate}${back ? `&date%5Breturn%5D=${back}` : ''}&passenger%5Badt%5D=${adults}&fare_class=PT`
}
