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
  it('🚨 2/12/2026: a district, street or landmark in the question is not a venue name when the rows are in it (the cards of "quán cơm tấm ngon ở đâu Phú Nhuận" stay)', () => {
    const PN = [
      { name: 'Cơm Tấm Ba Ghiền', address: '84 Đặng Văn Ngữ, Phường 14, Phú Nhuận, TP.HCM' },
      { name: 'Cơm Tấm Phúc Lộc Thọ', address: '12 Phan Xích Long, Phường 2, Phú Nhuận, TP.HCM' },
    ]
    expect(askedAboutUnreturnedVenue('Quán cơm tấm ngon ở đâu Phú Nhuận?', PN)).toBe(false)
    expect(askedAboutUnreturnedVenue('Quán cơm tấm ngon ở đâu đường Phan Xích Long?', PN)).toBe(false)
    const BT = [{ name: 'Cơm Tấm Cali', address: '25 Lê Lai, Bến Thành, Quận 1, TP.HCM' }]
    expect(askedAboutUnreturnedVenue('Quán cơm tấm ngon ở đâu gần Bến Thành?', BT)).toBe(false)
    // a venue NAMED in the question and absent from the rows is still caught, with or without an area in the question
    expect(askedAboutUnreturnedVenue('Quán 5Ku Station ở đâu, Phú Nhuận?', PN)).toBe(true)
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
