import { describe, it, expect } from 'vitest'
import { askedAboutUnreturnedVenue } from './placeLookupGuard'

// Owner 1/12/2026, measured on production: "Quán 5Ku Station còn hoạt động không, địa chỉ ở đâu?" -> the reply was right (17 Thái Văn Lung, Quận 1) but three venue cards of a pre-search sat above it
// (Pezzi Coffee & Grills, Sushi Tiger, Nhà Hàng Highway 4, all in Hà Nội): not one of them is 5Ku Station. A question that LOOKS UP one named venue ("is it still open", "where is it") whose name is in none of
// the returned rows must not show those rows as venue cards: they answer a different question.
const rows = (names: string[]) => names.map(name => ({ name, address: '10 Phố Liễu Giai, Ba Đình, Hà Nội' }))
const HANOI = rows(['Pezzi Coffee & Grills', 'Sushi Tiger', 'Nhà Hàng Highway 4', 'Quán Cơm Văn Miếu'])

describe('askedAboutUnreturnedVenue', () => {
  it('🚨 the 5Ku question: a status/address lookup naming a venue that is in none of the rows', () => {
    expect(askedAboutUnreturnedVenue('Quán 5Ku Station còn hoạt động không, địa chỉ ở đâu?', HANOI)).toBe(true)
    expect(askedAboutUnreturnedVenue('quán 5ku hiện còn không, và địa chỉ hiện tại ở đâu', HANOI)).toBe(true)
    expect(askedAboutUnreturnedVenue('Nhà hàng Hoa Sứ ở Quận 1 mấy giờ mở cửa?', HANOI)).toBe(true)
  })
  it('the named venue IS among the rows: the cards stay', () => {
    expect(askedAboutUnreturnedVenue('Quán 5Ku Station còn hoạt động không, địa chỉ ở đâu?', rows(['5Ku Station', 'Pezzi Coffee']))).toBe(false)
    expect(askedAboutUnreturnedVenue('Highway 4 còn mở không?', HANOI)).toBe(false)
  })
  it('a recommendation request is not a lookup: its rows are the answer, whatever the capitalised words', () => {
    expect(askedAboutUnreturnedVenue('Gợi ý quán Hotpot ngon ở Đà Lạt', HANOI)).toBe(false)
    expect(askedAboutUnreturnedVenue('Có quán cà phê nào yên tĩnh ở Quận 3 không?', HANOI)).toBe(false)
    expect(askedAboutUnreturnedVenue('Tìm quán phở ngon gần đây', HANOI)).toBe(false)
  })
  it('a lookup with no venue name (only a category, an area and a city) is not about an unreturned venue', () => {
    expect(askedAboutUnreturnedVenue('Quán cà phê nào còn mở cửa ở Sài Gòn lúc này?', HANOI)).toBe(false)
    expect(askedAboutUnreturnedVenue('Còn quán nào mở đến khuya ở Quận 1 không, địa chỉ ở đâu?', HANOI)).toBe(false)
  })
  it('no rows, no question and a non-string are never "asked about an unreturned venue" (nothing to retract)', () => {
    expect(askedAboutUnreturnedVenue('Quán 5Ku Station còn hoạt động không?', [])).toBe(false)
    expect(askedAboutUnreturnedVenue('', HANOI)).toBe(false)
    expect(askedAboutUnreturnedVenue(undefined as never, HANOI)).toBe(false)
    expect(askedAboutUnreturnedVenue('5Ku còn mở không', undefined as never)).toBe(false)
  })
  it('accents do not decide it (a question typed without them still works)', () => {
    expect(askedAboutUnreturnedVenue('Quan 5Ku Station con hoat dong khong, dia chi o dau?', HANOI)).toBe(true)
    expect(askedAboutUnreturnedVenue('Quán Pezzi Coffee còn mở không', HANOI)).toBe(false)
  })
})
