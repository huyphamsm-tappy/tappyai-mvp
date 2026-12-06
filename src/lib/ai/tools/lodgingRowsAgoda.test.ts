import { describe, it, expect, vi } from 'vitest'
import { attachCommerceLinks } from './commerce'
import { buildActions } from '@/lib/recommendation/actions'

const NOW = new Date('2026-12-06T03:00:00Z')
type Row = Record<string, unknown>
const noSearch = vi.fn(async () => [])
const hotelLink = { intentType: 'book_hotel', providerId: 'tripcom' }

describe('06/12: a hotel found through search_places gets the same Agoda city fallback as one from get_hotel_prices', () => {
  it('a lodging row (carries a hotel booking Commerce Link) gets agoda_city_url for the city in ITS address; a non-lodging row gets none', async () => {
    const hotel: Row = { name: 'Khách sạn Mường Thanh', address: '270 Võ Nguyên Giáp, Ngũ Hành Sơn, Đà Nẵng 550000, Việt Nam', commerce_links: [hotelLink] }
    const cafe: Row = { name: 'Cafe X', address: '1 Lê Lợi, Quận 1, Hồ Chí Minh', commerce_links: [] }
    await attachCommerceLinks('search_places', { results: [hotel, cafe] }, { enabled: true, now: NOW, search: noSearch, location: 'Hà Nội' } as never)
    expect(String(hotel.agoda_city_url)).toContain('city=16440') // Đà Nẵng from the row's address, not the turn's "Hà Nội"
    expect(String(hotel.agoda_city_url)).toContain('cid=1974819')
    expect(cafe.agoda_city_url).toBeUndefined()
    const acts = buildActions(hotel as never, 'place')
    expect(acts.find(a => a.platform === 'Agoda')).toMatchObject({ kind: 'booking', urlKind: 'search' })
  })

  it('a lodging SEARCH: rows with no Commerce Link at all get it too (the live cards that had no booking button)', async () => {
    const a: Row = { name: 'Minh Toan SAFI Ocean Hotel', address: '224 Võ Nguyên Giáp, An Hải, Đà Nẵng 550000, Việt Nam' }
    const b: Row = { name: 'NALOD ĐÀ NẴNG', address: '192 Võ Nguyên Giáp, An Hải, Đà Nẵng 550000, Việt Nam' }
    await attachCommerceLinks('search_places', { results: [a, b] }, { enabled: true, now: NOW, search: noSearch, location: 'Đà Nẵng', query: 'khách sạn gần biển Mỹ Khê Đà Nẵng' } as never)
    for (const r of [a, b]) expect(String(r.agoda_city_url)).toContain('city=16440')
  })

  it('a lodging SEARCH also gets the "Tham khảo thêm" partner row (Booking.com, Traveloka, Trip.com) and no generic Agoda landing; a cafe search gets none', async () => {
    const a: Row = { name: 'NALOD ĐÀ NẴNG', address: '192 Võ Nguyên Giáp, An Hải, Đà Nẵng 550000, Việt Nam' }
    const res = await attachCommerceLinks('search_places', { results: [a] }, { enabled: true, now: NOW, search: noSearch, location: 'Đà Nẵng', query: 'khách sạn gần biển Mỹ Khê Đà Nẵng' } as never) as { booking_links?: Array<{ name: string }>; _tappy_commerce?: unknown }
    const names = (res.booking_links ?? []).map(l => l.name)
    expect(names.some(n => /trip\.com/i.test(n))).toBe(true)
    expect(names.some(n => /^agoda.*(trang chủ|home page)/i.test(n))).toBe(false)
    expect(Array.isArray(res._tappy_commerce)).toBe(true)
    const cafe: Row = { name: 'Cafe X', address: '1 Lê Lợi, Quận 1, Hồ Chí Minh' }
    const cres = await attachCommerceLinks('search_places', { results: [cafe] }, { enabled: true, now: NOW, search: noSearch, location: 'Hồ Chí Minh', query: 'cafe quận 1' } as never) as { booking_links?: unknown }
    expect(cres.booking_links).toBeUndefined()
  })

  it('a turn that names another merchant gets no Agoda fallback', async () => {
    const hotel: Row = { name: 'Khách sạn Mường Thanh', address: '270 Võ Nguyên Giáp, Đà Nẵng', commerce_links: [hotelLink] }
    await attachCommerceLinks('search_places', { results: [hotel] }, { enabled: true, now: NOW, search: noSearch, location: 'Đà Nẵng', userText: 'đặt khách sạn Đà Nẵng trên Traveloka' } as never)
    expect(hotel.agoda_city_url).toBeUndefined()
  })
})
