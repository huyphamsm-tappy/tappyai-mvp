import { describe, expect, it } from 'vitest'
import { hasNoPassengerRail, routeHasNoTrain } from './vnNoPassengerRail'

// 2/12/2026 (production, Hà Nội → Cao Bằng): the search found a Vexere train page for two places with no railway at all, and a "Vexere vé tàu" tile was shown.
describe('places with no passenger railway', () => {
  it('knows the provinces and cities that have none, with or without diacritics, prefixes or case', () => {
    for (const p of ['Cao Bằng', 'cao bang', 'Thành phố Cao Bằng', 'Hà Giang', 'Cà Mau', 'Cần Thơ', 'Phú Quốc', 'Điện Biên Phủ', 'Sơn La', 'Buôn Ma Thuột', 'Đà Lạt', 'Pleiku']) {
      expect(hasNoPassengerRail(p), p).toBe(true)
    }
  })
  it('leaves places with a station alone, and unknown names too (no guess)', () => {
    for (const p of ['Hà Nội', 'Sài Gòn', 'TP. Hồ Chí Minh', 'Đà Nẵng', 'Huế', 'Vinh', 'Nha Trang', 'Lào Cai', 'Sapa', 'Hải Phòng', 'Lạng Sơn', 'Quy Nhơn', 'Tokyo', '']) {
      expect(hasNoPassengerRail(p), p).toBe(false)
    }
  })
  it('a route has no train when either end has no railway', () => {
    expect(routeHasNoTrain('Hà Nội', 'Cao Bằng')).toBe(true)
    expect(routeHasNoTrain('Cần Thơ', 'Sài Gòn')).toBe(true)
    expect(routeHasNoTrain('Hà Nội', 'Sài Gòn')).toBe(false)
    expect(routeHasNoTrain('Hà Nội', 'Lào Cai')).toBe(false)
  })
})
