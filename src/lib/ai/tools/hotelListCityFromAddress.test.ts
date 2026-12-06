import { describe, it, expect, vi } from 'vitest'
import { attachCommerceLinks } from './commerce'

const NOW = new Date('2026-12-06T03:00:00Z')
type Row = Record<string, unknown>
const noSearch = vi.fn(async () => [])
const ctx = (extra: Record<string, unknown>) => ({ enabled: true, now: NOW, search: noSearch, ...extra }) as never

// 06/12/2026 (30-question production check): "khách sạn gần sân bay Tân Sơn Nhất" named an AREA, not a city, so no hotel card had a booking button. The city is read from the
// hotels' own addresses when the question names none; a question that names a city keeps that city.

describe('the Agoda city fallback of a hotel card when the question names no city', () => {
  it('uses the city in the hotels\' addresses (the most common one for a row whose address names none)', async () => {
    const a: Row = { name: 'Hotel A', address: '10 Hoàng Văn Thụ, Phường 4, Tân Bình, Hồ Chí Minh, Việt Nam' }
    const b: Row = { name: 'Hotel B', address: '22 Trường Sơn, Tân Bình, TP. Hồ Chí Minh' }
    const c: Row = { name: 'Hotel C', address: 'Sân bay Tân Sơn Nhất' }
    await attachCommerceLinks('get_hotel_prices', { hotel_list: [a, b, c], search_results: [] }, ctx({ query: 'khách sạn gần sân bay Tân Sơn Nhất' }))
    for (const r of [a, b, c]) expect(String(r.agoda_city_url)).toContain('cid=1974819')
    expect(String(a.agoda_city_url)).toBe(String(b.agoda_city_url))
    expect(String(c.agoda_city_url)).toBe(String(a.agoda_city_url))
  })
  it('a question that names a city keeps that city, whatever the addresses say', async () => {
    const a: Row = { name: 'Hotel A', address: '1 Lê Lợi, Hồ Chí Minh' }
    await attachCommerceLinks('get_hotel_prices', { hotel_list: [a], search_results: [] }, ctx({ location: 'Đà Nẵng', query: 'khách sạn Đà Nẵng' }))
    expect(String(a.agoda_city_url)).toContain('city=16440')
  })
  it('hotels found through search_places: an address with no city falls back to the turn, then to the city the other rows are in', async () => {
    const a: Row = { name: 'Hotel A', address: '10 Hoàng Văn Thụ, Tân Bình, Hồ Chí Minh' }
    const b: Row = { name: 'Hotel B', address: 'Sân bay Tân Sơn Nhất' }
    await attachCommerceLinks('search_places', { results: [a, b] }, ctx({ query: 'khách sạn gần sân bay Tân Sơn Nhất' }))
    expect(String(b.agoda_city_url)).toBe(String(a.agoda_city_url))
    expect(String(a.agoda_city_url)).toContain('cid=1974819')
  })
  it('no city anywhere: no button is invented', async () => {
    const a: Row = { name: 'Hotel A', address: 'Một nơi nào đó' }
    await attachCommerceLinks('get_hotel_prices', { hotel_list: [a], search_results: [] }, ctx({ query: 'khách sạn gần ga' }))
    expect(a.agoda_city_url).toBeUndefined()
  })
})
