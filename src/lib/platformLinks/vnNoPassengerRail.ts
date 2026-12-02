// Places in Vietnam with no passenger railway (owner's production check 2/12/2026: Hà Nội → Cao Bằng carried a "Vexere vé tàu" tile).
// The rail page is DISCOVERED by a search, and a search finds a page for any two places, so a route that cannot have a train has to be refused by what we know.
// A deny list on purpose: a place that is not listed (or not Vietnamese) is left alone, never refused by a guess. Pure.

import { normalizeVN } from '@/lib/ai/intent'

const NO_RAIL: readonly string[] = [
  'cao bang', 'bac kan', 'ha giang', 'tuyen quang', 'son la', 'dien bien', 'lai chau', 'hoa binh', 'quang ninh', 'ha long', 'cam pha', 'mong cai',
  'ca mau', 'can tho', 'hau giang', 'soc trang', 'bac lieu', 'kien giang', 'rach gia', 'ha tien', 'phu quoc', 'an giang', 'long xuyen', 'chau doc',
  'dong thap', 'cao lanh', 'vinh long', 'tra vinh', 'ben tre', 'tien giang', 'long an', 'tay ninh', 'binh phuoc', 'vung tau', 'con dao',
  'dak lak', 'buon ma thuot', 'dak nong', 'gia lai', 'pleiku', 'kon tum', 'lam dong', 'da lat', 'con cuong', 'ly son', 'cat ba',
]

const fold = (s: string) => normalizeVN(s.toLowerCase()).replace(/\b(thanh pho|tp|tinh|thi xa|tx)\b/g, ' ').replace(/[^a-z0-9]+/g, ' ').trim()

export function hasNoPassengerRail(place: string | undefined): boolean {
  const f = fold(place ?? '')
  if (!f) return false
  return NO_RAIL.some(p => f === p || f.startsWith(`${p} `) || f.endsWith(` ${p}`))
}

/** True when either end has no passenger railway: no train page can exist for the route. */
export function routeHasNoTrain(origin: string | undefined, destination: string | undefined): boolean {
  return hasNoPassengerRail(origin) || hasNoPassengerRail(destination)
}
