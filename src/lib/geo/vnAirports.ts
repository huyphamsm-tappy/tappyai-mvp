// One source for "which airport serves this place, and which Vexere area is it" across the country (owner 5/12/2026: not one airport at a time).
//
// Two data sets, both read from Vexere's own flight search pages on 5/12/2026, never guessed:
//   · AIRPORTS below: every airport Vexere's flight search offers in Vietnam, with the Vexere area id of the airport's own city.
//   · vnPlaceAirports.generated.ts: ~640 place names (provinces, cities, districts) with the area id and the airport Vexere itself offers for them,
//     plus the place names for which Vexere's search answers "no airport" (Sa Pa, Lào Cai, Phan Thiết ...).
// Pure: no I/O. The flight tool maps a name to an IATA code here; the Vexere link maps an IATA code to its area id here.

import { VN_PLACE_AREAS, VN_PLACES_WITHOUT_AIRPORT } from './vnPlaceAirports.generated'

export interface VnAirport {
  iata: string
  name: string
  /** Vexere area id of the airport's own city (the id its flight search takes as `from=…_area` / `to=…_area`). */
  vexereArea: number
}

export const VN_AIRPORTS: readonly VnAirport[] = [
  { iata: 'HAN', name: 'Nội Bài (Hà Nội)', vexereArea: 24 },
  { iata: 'SGN', name: 'Tân Sơn Nhất (Hồ Chí Minh)', vexereArea: 29 },
  { iata: 'DAD', name: 'Đà Nẵng', vexereArea: 15 },
  { iata: 'HPH', name: 'Cát Bi (Hải Phòng)', vexereArea: 27 },
  { iata: 'VII', name: 'Vinh', vexereArea: 528 },
  { iata: 'HUI', name: 'Phú Bài (Huế)', vexereArea: 705 },
  { iata: 'THD', name: 'Thọ Xuân (Thanh Hóa)', vexereArea: 56 },
  { iata: 'DLI', name: 'Liên Khương (Đà Lạt)', vexereArea: 457 },
  { iata: 'UIH', name: 'Phù Cát (Quy Nhơn)', vexereArea: 131 },
  { iata: 'CXR', name: 'Cam Ranh (Nha Trang)', vexereArea: 417 },
  { iata: 'VDH', name: 'Đồng Hới', vexereArea: 568 },
  { iata: 'VCA', name: 'Cần Thơ', vexereArea: 13 },
  { iata: 'PQC', name: 'Phú Quốc', vexereArea: 431 },
  { iata: 'BMV', name: 'Buôn Ma Thuột', vexereArea: 204 },
  { iata: 'DIN', name: 'Điện Biên Phủ', vexereArea: 18 },
  { iata: 'PXU', name: 'Pleiku', vexereArea: 274 },
  { iata: 'VDO', name: 'Vân Đồn (Hạ Long, Quảng Ninh)', vexereArea: 612 },
  { iata: 'VCS', name: 'Côn Đảo', vexereArea: 80 },
  { iata: 'CAH', name: 'Cà Mau', vexereArea: 12 },
  { iata: 'TBB', name: 'Tuy Hòa (Phú Yên)', vexereArea: 45 },
  { iata: 'VCL', name: 'Chu Lai (Quảng Nam)', vexereArea: 47 },
]

const AREA_BY_IATA = new Map(VN_AIRPORTS.map((a) => [a.iata, a.vexereArea]))

/** Vexere area id for an airport code, or null when Vexere's flight search does not list that airport. */
export function vexereAreaForIata(iata: string): number | null {
  return AREA_BY_IATA.get(iata.trim().toUpperCase()) ?? null
}

/** Lower case, no diacritics, only letters and digits separated by single spaces ("Vân Đồn" → "van don"). */
export function normPlace(s: string): string {
  return (s || '').toLowerCase().normalize('NFD').replace(/[̀-ͯ]/g, '').replace(/đ/g, 'd').replace(/[^a-z0-9]+/g, ' ').trim()
}

// Spellings people use that Vexere's own names do not carry.
const ALIASES: ReadonlyArray<readonly [string, string]> = [
  ['sai gon', 'SGN'], ['saigon', 'SGN'], ['tphcm', 'SGN'], ['tp hcm', 'SGN'], ['hcm', 'SGN'], ['tan son nhat', 'SGN'],
  ['hanoi', 'HAN'], ['noi bai', 'HAN'],
  ['danang', 'DAD'], ['dalat', 'DLI'], ['lien khuong', 'DLI'], ['cam ranh', 'CXR'], ['phu cat', 'UIH'], ['qui nhon', 'UIH'],
  ['phu bai', 'HUI'], ['cat bi', 'HPH'], ['tho xuan', 'THD'], ['chu lai', 'VCL'], ['tuy hoa', 'TBB'], ['dien bien phu', 'DIN'],
  ['hon gai', 'VDO'], ['quang ninh', 'VDO'], ['ha long', 'VDO'],
]

const PLACE_TABLE: ReadonlyArray<readonly [string, string]> = [
  ...VN_PLACE_AREAS.map(([k, , iata]) => [k, iata] as const),
  ...ALIASES,
].sort((a, b) => b[0].length - a[0].length)

const EXACT = new Map<string, string>(PLACE_TABLE.map(([k, iata]) => [k, iata]))

/**
 * The airport for a place name the user typed ("Vân Đồn", "Hạ Long", "Quảng Ninh", "sân bay Cam Ranh", "SGN"), or null.
 * An IATA code of an airport on the list passes through; otherwise an exact name, then the longest known place whose words appear in the text.
 */
export function airportForPlace(name: string): string | null {
  const n = normPlace(name)
  if (!n) return null
  if (/^[a-z]{3}$/.test(n) && AREA_BY_IATA.has(n.toUpperCase())) return n.toUpperCase()
  const exact = EXACT.get(n)
  if (exact) return exact
  const padded = ` ${n} `
  for (const [key, iata] of PLACE_TABLE) if (key.length >= 3 && padded.includes(` ${key} `)) return iata
  return null
}

/** True when Vexere's own flight search has no airport for this place (Sa Pa, Lào Cai, Phan Thiết ...): the answer says so instead of linking a search that cannot work. */
export function placeHasNoVexereAirport(name: string): boolean {
  const n = normPlace(name)
  if (!n) return false
  if (VN_PLACES_WITHOUT_AIRPORT.has(n)) return true
  const padded = ` ${n} `
  for (const k of VN_PLACES_WITHOUT_AIRPORT) if (padded.includes(` ${k} `)) return airportForPlace(name) === null
  return false
}
