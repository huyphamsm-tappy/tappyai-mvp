// A question that LOOKS UP one named venue ("is 5Ku Station still open, where is it?") must not show, above the reply, venue cards for rows that are not that venue (owner 1/12/2026, measured on production:
// the reply gave the right address, and three Hà Nội venue cards from a pre-search sat above it). Pure, decided from the person's own words and the rows the search returned; no model.
//
// "Asked about an unreturned venue" = the question has a lookup phrasing (still open / opening hours / address / where / phone) AND names something (a capitalised word that is not the first word, an area or a city, or a
// digit-led name like "5Ku") AND none of those name words is in the name of any returned row. A recommendation request ("gợi ý quán Hotpot ở Đà Lạt") is never this: its rows are the answer.
import { normalizeVN } from './intent'
import { cityInText } from './tools/vietnamCities'

const LOOKUP = /\b(con hoat dong|con mo|con ban|con khong|mo cua|dong cua|gio mo|mo den may|dia chi|o dau|so dien thoai|hotline|is it open|still open|address|where is|opening hours)\b/
// capitalised words that are an area, a city or a country, never the name of a venue
const NOT_A_NAME = new Set(['quan', 'phuong', 'huyen', 'thanh', 'pho', 'tp', 'tphcm', 'hcm', 'sai', 'gon', 'saigon', 'ha', 'noi', 'hanoi', 'da', 'nang', 'lat', 'hue', 'viet', 'nam', 'vn', 'vietnam', 'tphn', 'khanh', 'hoa', 'nha', 'trang'])
const fold = (s: string) => normalizeVN(String(s ?? '')).toLowerCase().replace(/[^a-z0-9]+/g, ' ').trim()

/** The words of the question that name something: digit-led names ("5Ku") and capitalised words after the first, minus areas and cities. Folded, without accents. */
function nameWords(question: string): string[] {
  const tokens = question.split(/[\s,.;:!?()"“”]+/).filter(Boolean)
  const out: string[] = []
  tokens.forEach((raw, i) => {
    const w = fold(raw)
    if (!w || w.length < 2) return
    const digitLed = /^\d+\p{L}+/u.test(raw)
    const capitalised = i > 0 && /^\p{Lu}/u.test(raw)
    if (!digitLed && !capitalised) return
    if (NOT_A_NAME.has(w) || cityInText(raw)) return
    out.push(w)
  })
  return out
}

export function askedAboutUnreturnedVenue(question: unknown, rows: ReadonlyArray<{ name?: unknown; address?: unknown }> | null | undefined): boolean {
  if (typeof question !== 'string' || !question.trim() || !Array.isArray(rows) || rows.length === 0) return false
  if (!LOOKUP.test(fold(question))) return false
  // A capitalised word that the returned rows' ADDRESSES contain is a district, a street or a landmark the rows are in ("Phú Nhuận", "Phan Xích Long", "Bến Thành"), not the name of a venue:
  // 2/12/2026, "quán cơm tấm ngon ở đâu Phú Nhuận" must keep its cards. No list of places: the rows themselves say what is an area.
  const addressText = rows.map(r => ` ${fold(String(r?.address ?? ''))} `).join('|')
  const names = nameWords(question).filter(w => !addressText.includes(` ${w} `))
  if (names.length === 0) return false
  const rowText = rows.map(r => ` ${fold(String(r?.name ?? ''))} `).join('|')
  return !names.some(w => rowText.includes(` ${w} `))
}
