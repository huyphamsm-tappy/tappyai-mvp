// 3/12/2026: casual wording ("Coi phú yên có cái resort nào ngon lành ko") found no cards; the same question written as keywords did. Spoken filler is dropped before the Maps search.
import { describe, it, expect } from 'vitest'
import { stripSpokenFiller, serperMapsQuery, coreMapsQuery } from './serperLocation'

describe('coreMapsQuery', () => {
  it('keeps the head of a descriptive brief (the measured Phú Yên query)', () => {
    expect(coreMapsQuery('resort nghỉ dưỡng tốt ven biển, hồ bơi, cảnh đẹp')).toBe('resort nghỉ dưỡng')
    expect(coreMapsQuery('khách sạn - view biển, giá rẻ')).toBe('khách sạn')
    expect(coreMapsQuery('resort')).toBe('resort')
    expect(coreMapsQuery('')).toBe('')
  })
})

describe('stripSpokenFiller', () => {
  it('drops the spoken words and keeps the thing and the place', () => {
    expect(stripSpokenFiller('Coi phú yên có cái resort nào ngon lành ko')).toBe('phú yên resort')
    expect(stripSpokenFiller('quán cà phê nào đẹp ở Đà Lạt nhỉ')).toBe('quán cà phê đẹp ở Đà Lạt')
    expect(stripSpokenFiller('khách sạn gần biển Quy Nhơn không?')).toBe('khách sạn gần biển Quy Nhơn')
  })
  it('keeps words that are names or part of a request (accent decides)', () => {
    expect(stripSpokenFiller('quán Cô Ba Sài Gòn')).toBe('quán Cô Ba Sài Gòn')
    expect(stripSpokenFiller('xem phim ở Huế')).toBe('xem phim ở Huế')
    expect(stripSpokenFiller('chỗ đi chơi Đà Nẵng')).toBe('chỗ đi chơi Đà Nẵng')
  })
  it('does not eat place or topic words that look like filler (reviewer finding 3/12)', () => {
    expect(stripSpokenFiller('hải sản ngon ở Nha Trang')).toBe('hải sản ngon ở Nha Trang')
    expect(stripSpokenFiller('hải sản ngon ở nha trang')).toBe('hải sản ngon ở nha trang')
    expect(stripSpokenFiller('bệnh viện nhi khoa ở Hà Nội')).toBe('bệnh viện nhi khoa ở Hà Nội')
    expect(stripSpokenFiller('chợ nổi Cái Răng Cần Thơ')).toBe('chợ nổi Cái Răng Cần Thơ')
    expect(stripSpokenFiller('cho vay tiền uy tín')).toBe('cho vay tiền uy tín')
    expect(serperMapsQuery('hải sản ngon ở Nha Trang', 'Nha Trang')).toBe('hải sản ngon Nha Trang')
  })
  it('never empties a query: short ones and ones left under two words come back as written', () => {
    expect(stripSpokenFiller('resort nào')).toBe('resort nào')
    expect(stripSpokenFiller('có nào ko')).toBe('có nào ko')
  })
  it('is applied inside the Maps query, with and without a location', () => {
    expect(serperMapsQuery('resort nào ngon lành ko ở Phú Quốc', 'Phú Quốc')).toBe('resort Phu Quoc')
    expect(serperMapsQuery('có cái resort nào ngon ko', undefined)).toBe('resort ngon')
  })
})
