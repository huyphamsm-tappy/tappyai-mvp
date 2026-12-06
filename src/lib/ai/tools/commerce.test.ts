import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest'
import { attachCommerceLinks } from './commerce'
import { COMMERCE_LINKS_KEY, isCommerceLinkRow, setCommerceEventWriter, type CommerceLinkRow } from '@/lib/ccp'
import { splitToolResult } from '@/lib/ai/toolResultSplit'
import { productRecommendations, stayRecommendations, placeRecommendations } from '@/lib/recommendation/fromToolResult'
import { buildPlacesLiveView } from '@/lib/recommendation/liveView'

// ── Phase 6 seam: tool result → CCP → commerce_links → Action → live view ────
//
// Every case runs with `enabled: true` through the test seam; the product flag
// stays false. The search seam stands in for Serper and counts calls, because
// discovery is the only network this seam can cause.

const NOW = new Date('2026-09-13T08:00:00Z')

type SearchRow = { title: string; link: string; snippet: string }
function searchStub(table: Record<string, SearchRow[]>) {
  const calls: string[] = []
  const search = vi.fn(async (q: string) => {
    calls.push(q)
    const hit = Object.entries(table).find(([needle]) => q.includes(needle))
    return hit ? hit[1] : []
  })
  return { search, calls }
}

const links = (row: Record<string, unknown>) => (row[COMMERCE_LINKS_KEY] as CommerceLinkRow[] | undefined) ?? []


beforeEach(() => { setCommerceEventWriter(() => undefined) })
afterEach(() => { setCommerceEventWriter(null) })

describe('attachCommerceLinks — gate and safety', () => {
  it('is an identity with CCP disabled and performs no search (the switch is ON since A3, 2026-09-20; the seam honours `enabled: false`)', async () => {
    const { search, calls } = searchStub({})
    const result = { search_results: [{ title: 'Tủ lạnh', link: 'https://www.dienmayxanh.com/tu-lanh/samsung-rt31' }] }
    const out = await attachCommerceLinks('search_products', result, { search, now: NOW, enabled: false })
    expect(out).toBe(result)
    expect(links(result.search_results[0])).toEqual([])
    expect(calls).toEqual([])
  })

  it('never throws on garbage and returns the input', async () => {
    for (const bad of [null, undefined, 42, 'x', [], { results: 'nope' }, { search_results: [null, 1, 'x'] }]) {
      await expect(attachCommerceLinks('search_places', bad, { enabled: true, search: async () => null })).resolves.toBe(bad)
    }
  })

  it('preserves row identity (the route keys shortlists and picks on it)', async () => {
    const row = { title: 'Tủ lạnh Samsung', link: 'https://www.dienmayxanh.com/tu-lanh/samsung-rt31' }
    const result = { search_results: [row] }
    await attachCommerceLinks('search_products', result, { enabled: true, search: async () => [], now: NOW })
    expect(result.search_results[0]).toBe(row)
    expect(links(row).length).toBeGreaterThan(0)
  })
})

describe('DMX — shopping row with the merchant page already on it (L5 guest)', () => {
  it('attaches a verified product-page link, guest depth 5, no discovery call needed for the owned row', async () => {
    const { search, calls } = searchStub({})
    const row = { title: 'Tủ lạnh Samsung RT31', link: 'https://www.dienmayxanh.com/tu-lanh/samsung-rt31', price_vnd: 8990000 }
    const result = { search_results: [row] }
    await attachCommerceLinks('search_products', result, { enabled: true, search, now: NOW })
    const [l] = links(row)
    expect(isCommerceLinkRow(l)).toBe(true)
    expect(l).toMatchObject({ providerId: 'dmx', intentType: 'buy_product', depth: 3, guestDepth: 5, authRequiredAt: 'at_order', domain: 'shopping' })
    expect(l.destinationUrl).toBe('https://www.dienmayxanh.com/tu-lanh/samsung-rt31')
    // DMX identity is 'near_realtime' in the registry (feed-backed ids); never 'realtime' — CCP holds no price here.
    expect(l.freshness.freshnessType).toBe('near_realtime')
    expect(l.freshness.retrievedAt).toBe(NOW.toISOString())
    // The row already carried a DMX URL → the queries spent look at the OTHER shopping scopes only:
    // each marketplace alone (Shopee, TikTok Shop, Lazada) and the remaining retailer.
    expect(calls).toHaveLength(4)
    expect(calls.some(q => q.includes('site:dienmayxanh.com'))).toBe(false)
    expect(calls.some(q => q.includes('site:shopee.vn'))).toBe(true)
    expect(calls.some(q => q.includes('site:shop.tiktok.com/vn'))).toBe(true)
  })

  it('feed display stays off: no price or feed field is projected onto the row (D7)', async () => {
    const row = { title: 'Tủ lạnh', link: 'https://www.dienmayxanh.com/tu-lanh/samsung-rt31' }
    await attachCommerceLinks('search_products', { search_results: [row] }, { enabled: true, search: async () => [], now: NOW })
    const [l] = links(row)
    expect(Object.keys(l)).not.toContain('price')
    expect(JSON.stringify(l)).not.toMatch(/feed:/)
  })
})

describe('Trip.com — hotel rows discovered by a scoped search, dates preserved (param echo)', () => {
  const booking = () => ({ title: 'Mường Thanh Luxury Đà Nẵng - Đà Nẵng - Booking.com', link: 'https://www.booking.com/hotel/vn/muong-thanh-luxury-da-nang.vi.html', snippet: '' })

  it('builds the verified detail grammar with hotelId + checkIn/checkOut + adults, marking adults as assumed', async () => {
    const { search, calls } = searchStub({
      'site:vn.trip.com/hotels': [{ title: 'Mường Thanh Luxury Đà Nẵng', link: 'https://vn.trip.com/hotels/da-nang-hotel-detail-10569789/muong-thanh-luxury/', snippet: '' }],
    })
    const row = booking()
    const result = { search_results: [row], booking_link: 'https://www.booking.com/searchresults.html?ss=Da+Nang' }
    await attachCommerceLinks('get_hotel_prices', result, { enabled: true, search, now: NOW, location: 'Đà Nẵng', checkIn: '2026-10-10', checkOut: '2026-10-12' })
    expect(calls).toHaveLength(1)
    // Phase 8: the OTA title is reduced to the hotel name; the city is appended unquoted.
    expect(calls[0]).toContain('"Mường Thanh Luxury" Đà Nẵng')
    expect(calls[0]).toContain('site:vn.trip.com/hotels')
    const [l] = links(row)
    expect(l).toMatchObject({ providerId: 'tripcom', intentType: 'book_hotel', depth: 4, guestDepth: 5, authRequiredAt: 'none', kind: 'DIRECT_DEEP_LINK' })
    const u = new URL(l.destinationUrl)
    expect(u.hostname).toBe('vn.trip.com')
    expect(u.pathname).toBe('/hotels/detail/')
    expect(u.searchParams.get('hotelId')).toBe('10569789')
    expect(u.searchParams.get('checkIn')).toBe('2026-10-10')
    expect(u.searchParams.get('checkOut')).toBe('2026-10-12')
    expect(u.searchParams.get('adult')).toBe('2')
    expect(l.assumedParams).toEqual(['adults'])
    // Session-bound: the stay expires at check-in.
    expect(l.expiresAt).toBe(new Date('2026-10-10T00:00:00+07:00').toISOString())
  })

  it('without dates lands on the detail page (L3, dates page-only) rather than inventing a stay', async () => {
    const { search } = searchStub({ 'site:vn.trip.com/hotels': [{ title: 'x', link: 'https://vn.trip.com/hotels/detail/?hotelId=10569789&cityId=42599', snippet: '' }] })
    const row = booking()
    await attachCommerceLinks('get_hotel_prices', { search_results: [row] }, { enabled: true, search, now: NOW, location: 'Đà Nẵng' })
    const [l] = links(row)
    expect(l.depth).toBe(3)
    expect(l.assumedParams).toEqual([])
    expect(new URL(l.destinationUrl).searchParams.has('checkIn')).toBe(false)
  })

  it('a look-alike host from the search is refused by the registry allow-list', async () => {
    const { search } = searchStub({ 'site:vn.trip.com/hotels': [{ title: 'x', link: 'https://vn.trip.com.attacker.example/hotels/detail/?hotelId=1', snippet: '' }] })
    const row = booking()
    await attachCommerceLinks('get_hotel_prices', { search_results: [row] }, { enabled: true, search, now: NOW })
    // The look-alike never becomes a Trip.com link; the row's own Booking.com page is its only link (Completion Pass).
    expect(links(row).map(l => l.providerId)).toEqual(['booking'])
  })
})

describe('CGV / Klook — the authentication boundary travels with the link', () => {
  it('CGV film page on a row resolves to L3 with authRequiredAt=before_selection; no seat/session URL is fabricated', async () => {
    const row = { name: 'CGV Vincom Đồng Khởi', website_uri: 'https://www.cgv.vn/default/inside-out-2.html' }
    const result = { results: [row], _tappy_place_domain: 'entertainment', source: 'Google Maps' }
    await attachCommerceLinks('search_places', result, { enabled: true, search: async () => [], now: NOW })
    const cgv = links(row).find(l => l.providerId === 'cgv')!
    expect(cgv).toMatchObject({ intentType: 'buy_ticket', depth: 3, guestDepth: 4, authRequiredAt: 'before_selection' })
    expect(cgv.destinationUrl).toBe('https://www.cgv.vn/default/inside-out-2.html')
    expect(cgv.destinationUrl).not.toMatch(/booking\/tickets/)
    expect(cgv.limitations.join(' ')).toMatch(/đăng nhập/)
  })

  it('Klook attraction discovered for an entertainment venue → L3, login before checkout', async () => {
    const { search } = searchStub({ 'site:klook.com/vi/activity': [{ title: 'Sun World Ba Na Hills', link: 'https://www.klook.com/vi/activity/2647-ba-na-hills-da-nang/', snippet: '' }] })
    const row = { name: 'Sun World Ba Na Hills' }
    await attachCommerceLinks('search_places', { results: [row], _tappy_place_domain: 'entertainment' }, { enabled: true, search, now: NOW })
    const klook = links(row).find(l => l.providerId === 'klook')!
    expect(klook).toMatchObject({ intentType: 'book_activity', depth: 3, guestDepth: 4, authRequiredAt: 'before_checkout' })
  })

  it('Klook spa voucher for a spa venue', async () => {
    const { search } = searchStub({ 'site:klook.com/vi/activity': [{ title: 'Ha Spa', link: 'https://www.klook.com/vi/activity/43345-ha-spa/', snippet: '' }] })
    const row = { name: 'Ha Spa' }
    await attachCommerceLinks('search_places', { results: [row], _tappy_place_domain: 'spa' }, { enabled: true, search, now: NOW })
    expect(links(row)[0]).toMatchObject({ providerId: 'klook', intentType: 'buy_spa_voucher', domain: 'spa', authRequiredAt: 'before_checkout' })
  })

  it('a generic place set (no stated domain) gets no commerce request at all', async () => {
    const { search, calls } = searchStub({})
    const row = { name: 'Somewhere' }
    await attachCommerceLinks('search_places', { results: [row] }, { enabled: true, search, now: NOW })
    expect(links(row)).toEqual([])
    expect(calls).toEqual([])
  })
})

describe('discovery budget and shortlist scope', () => {
  it('spends at most 3 searches per tool call: the shortlist first, then the leading rows up to the row cap', async () => {
    const { search, calls } = searchStub({})
    const rows = Array.from({ length: 8 }, (_, i) => ({ title: `Hotel ${i} - Đà Nẵng - Booking.com`, link: `https://www.booking.com/hotel/vn/h${i}.html` }))
    const result = { search_results: rows, _tappy_shortlist: [{ name: 'Hotel 5' }, { name: 'Hotel 2' }] }
    await attachCommerceLinks('get_hotel_prices', result, { enabled: true, search, now: NOW })
    // Completion Pass: the card shows three rows, so the two shortlisted hotels AND the leading row are resolved.
    expect(calls).toHaveLength(3)
    expect(calls.some(q => q.includes('"Hotel 5"'))).toBe(true)
    expect(calls.some(q => q.includes('"Hotel 2"'))).toBe(true)
    expect(calls.some(q => q.includes('"Hotel 0"'))).toBe(true)
    const many = { search_results: rows }
    calls.length = 0
    await attachCommerceLinks('get_hotel_prices', many, { enabled: true, search, now: NOW })
    expect(calls.length).toBeLessThanOrEqual(3)
  })
})

describe('end to end through the canonical recommendation architecture', () => {
  it('a commerce link becomes the FIRST action of the entity and reaches the web live view; the model sees only a capability', async () => {
    const row = { title: 'Tủ lạnh Samsung RT31', link: 'https://www.dienmayxanh.com/tu-lanh/samsung-rt31', price_vnd: 8990000, source: 'Điện Máy Xanh' }
    const result: Record<string, unknown> = { search_results: [row], source: 'Google Shopping (Serper)' }
    await attachCommerceLinks('search_products', result, { enabled: true, search: async () => [], now: NOW })

    // 1. entity → actions: the commerce action leads, carries its facts, and the row's own link is not duplicated.
    const recs = productRecommendations(result)
    expect(recs).toHaveLength(1)
    const actions = recs[0].entity.actions
    expect(actions[0]).toMatchObject({ kind: 'purchase', urlKind: 'direct', platform: 'Điện Máy Xanh' })
    expect(actions[0].commerce).toMatchObject({ providerId: 'dmx', depth: 3, guestDepth: 5, loginRequired: false, freshnessType: 'near_realtime' })
    expect(actions.filter(a => a.url === row.link)).toHaveLength(1)

    // 2. Shopping renders its own card ([TAPPY_SHOPPING], a three-client marker) — the places
    //    live view stays null for a product lead exactly as before CCP. The commerce action is
    //    on the entity for cta.ts (flag-gated) and for the marker once that contract is extended.
    expect(buildPlacesLiveView(recs, {})).toBeNull()

    // 3. the model-facing split never sees the URL; it sees `has_direct_handoff`.
    const { model } = splitToolResult('search_products', result)
    const s = JSON.stringify(model)
    expect(s).not.toContain('commerce_links')
    expect(s).toContain('"has_direct_handoff":true')
  })

  it('hotel and place rows flow the same way (stay + place entities)', async () => {
    const { search } = searchStub({
      'site:vn.trip.com/hotels': [{ title: 'x', link: 'https://vn.trip.com/hotels/detail/?hotelId=10569789', snippet: '' }],
      'site:shopeefood.vn': [{ title: 'Quá Ngon - ShopeeFood', link: 'https://shopeefood.vn/ho-chi-minh/qua-ngon-le-loi', snippet: '' }],
    })
    const hotel = { title: 'Mường Thanh - Đà Nẵng - Booking.com', link: 'https://www.booking.com/hotel/vn/muong-thanh.html' }
    const hotels = { search_results: [hotel], booking_link: 'https://www.booking.com/searchresults.html?ss=x' }
    await attachCommerceLinks('get_hotel_prices', hotels, { enabled: true, search, now: NOW, checkIn: '2026-10-10', checkOut: '2026-10-12' })
    const stay = stayRecommendations(hotels)[0]
    // 06/12 owner: Trip.com's hotel link is still resolved on the row (a Commerce Link), but it is no button on the stay card —
    // it lives in the "Tham khảo thêm" row under the answer.
    expect(links(hotel).some(l => l.providerId === 'tripcom' && l.intentType === 'book_hotel')).toBe(true)
    expect(stay.entity.actions.some(a => a.platform === 'Trip.com')).toBe(false)
    // The live view (the enabled web channel) carries the commerce facts for the label + handoff beacon.
    const view = buildPlacesLiveView([stay], {})
    expect(view?.items[0].actions.some(a => a.platform === 'Trip.com')).toBe(false)
    // Completion Pass (14 Sep 2026): the row's own Booking.com page is now a Commerce Link WITH the
    // stay ("Đặt phòng trên Booking.com"); the legacy Booking.com SEARCH and the bare row link give
    // way to it — one Booking.com action, the property page, never a duplicate.
    const booking = stay.entity.actions.filter(a => a.platform === 'Booking.com')
    expect(booking.map(a => [a.urlKind, a.commerce?.providerId])).toEqual([['direct', 'booking']])
    expect(booking[0].url).toContain('/hotel/vn/muong-thanh.vi.html?checkin=2026-10-10&checkout=2026-10-12')

    const place = { name: 'Quá Ngon', address: '1 Lê Lợi', maps_link: 'https://maps.google.com/?cid=1' }
    const places = { results: [place], _tappy_place_domain: 'food', source: 'Google Maps' }
    // Owner decision 14 Sep 2026: table reservation is not an active capability; the food path CCP serves is delivery.
    await attachCommerceLinks('search_places', places, { enabled: true, search, now: NOW, userText: 'giao tận nhà cho tôi' })
    const rec = placeRecommendations(places, 'Quận 1')[0]
    expect(rec.entity.actions[0]).toMatchObject({ kind: 'delivery', urlKind: 'direct', platform: 'ShopeeFood' })
    expect(rec.entity.actions[0].commerce?.providerId).toBe('shopeefood')
  })
})

describe('idempotence on a memoised tool result', () => {
  it('re-attaching replaces last turn\'s links instead of stacking them', async () => {
    const row = { title: 'Tủ lạnh', link: 'https://www.dienmayxanh.com/tu-lanh/samsung-rt31' }
    const result = { search_results: [row] }
    await attachCommerceLinks('search_products', result, { enabled: true, search: async () => [], now: NOW })
    const first = links(row).length
    await attachCommerceLinks('search_products', result, { enabled: true, search: async () => [], now: NOW })
    // One DMX detail link plus the marketplaces' search fallbacks — the same set on every turn, never stacked.
    expect(links(row)).toHaveLength(first)
    expect(links(row).filter(l => l.providerId === 'dmx')).toHaveLength(1)
    expect(new Set(links(row).map(l => l.providerId)).size).toBe(first)
  })
})

// ── UAT4 P1-g (owner, 2026-09-27): a hotel found by the places tool gets a booking link ────────
describe('UAT4: lodging from search_places is bookable', () => {
  const tripHit = [{ title: 'M Hotel Da Nang - Trip.com', link: 'https://vn.trip.com/hotels/da-nang-hotel-detail-1234567/m-hotel-da-nang/', snippet: '' }]
  it('"khách sạn Đà Nẵng gần biển" → the hotel\'s own Trip.com page as book_hotel (not primary)', async () => {
    const { search, calls } = searchStub({ 'trip.com': tripHit })
    const row = { name: 'M Hotel Da Nang' }
    await attachCommerceLinks('search_places', { results: [row], _tappy_place_domain: 'place' }, { enabled: true, search, now: NOW, query: 'khách sạn Đà Nẵng gần biển', location: 'Đà Nẵng' })
    const l = links(row).find(x => x.providerId === 'tripcom')
    expect(l).toMatchObject({ intentType: 'book_hotel', domain: 'travel' })
    expect(l!.url).toContain('1234567')
    expect(calls.some(q => q.includes('M Hotel') && q.includes('site:vn.trip.com/hotels'))).toBe(true)
  })
  it('a food search in the same city asks nothing of Trip.com', async () => {
    const { search, calls } = searchStub({ 'trip.com': tripHit })
    const row = { name: 'Bún chả cá Bà Lữ' }
    await attachCommerceLinks('search_places', { results: [row], _tappy_place_domain: 'food' }, { enabled: true, search, now: NOW, query: 'bún chả cá Đà Nẵng' })
    expect(links(row).some(x => x.intentType === 'book_hotel')).toBe(false)
    expect(calls.some(q => q.includes('trip.com'))).toBe(false)
  })
})

describe('UAT4: the hotel tool\'s CARD rows (hotel_list) get the booking link too', () => {
  it('get_hotel_prices: a hotel_list row finds its Trip.com page by name', async () => {
    const { search } = searchStub({ 'site:vn.trip.com/hotels': [{ title: 'M Hotel Da Nang', link: 'https://vn.trip.com/hotels/da-nang-hotel-detail-1234567/m-hotel-da-nang/', snippet: '' }] })
    const cardRow = { name: 'M Hotel Da Nang', website_uri: 'https://mhotel.vn' }
    const result = { search_results: [{ title: 'Some OTA snippet', link: 'https://www.agoda.com/x/hotel/da-nang-vn.html' }], hotel_list: [cardRow] }
    await attachCommerceLinks('get_hotel_prices', result, { enabled: true, search, now: NOW, location: 'Đà Nẵng' })
    expect(links(cardRow).find(l => l.providerId === 'tripcom')).toMatchObject({ intentType: 'book_hotel', domain: 'travel' })
  })
})

// UAT4 P1-g on the emulator (27 Sep 2026, "khách sạn ở vũng tàu cuối tuần này"): the ranked card showed
// Melissa / Fusion Suites / Aloha with no booking button. Trip.com files all three under
// `ho-chi-minh-city-hotel-detail` since the 2025 merger (real Serper hits below), so the city check
// dropped them; and Melissa was the 4th hotel_list row, outside the 3 rows that were resolved.
describe('UAT4: Vũng Tàu hotels filed under Hồ Chí Minh City on Trip.com', () => {
  const HITS: Record<string, SearchRow[]> = {
    '"Fusion Suites"': [
      { title: 'Fusion Suites Vũng Tàu - Giá cả và Ưu đãi 2026, TP. Hồ ...', link: 'https://vn.trip.com/hotels/ho-chi-minh-city-hotel-detail-56443834/fusion-suites-vung-tau/', snippet: '' },
      { title: 'Fusion Suites Saigon - Giá cả và Ưu đãi 2026, TP. Hồ Chí ...', link: 'https://vn.trip.com/hotels/ho-chi-minh-city-hotel-detail-5483003/fusion-suites-saigon/', snippet: '' },
    ],
    '"Aloha Hotel"': [{ title: 'Khách sạn Aloha Vũng Tàu - Giá cả và Ưu đãi 2026, TP. ...', link: 'https://vn.trip.com/hotels/ho-chi-minh-city-hotel-detail-94138867/aloha-hotel-vung-tau/', snippet: '' }],
    '"Vias Hotel"': [{ title: 'Khách sạn Vias Vũng Tàu - Giá cả và Ưu đãi 2026', link: 'https://vn.trip.com/hotels/vung-tau-hotel-detail-23780170/vias-hotel-vung-tau/', snippet: '' }],
    '"Melissa': [{ title: 'Melissa - Vung Tau | Khách Sạn Bãi Sau Vũng Tàu', link: 'https://vn.trip.com/hotels/ho-chi-minh-city-hotel-detail-105061137/melissa-hotel/', snippet: '' }],
  }
  const hotelList = () => [
    { name: 'Fusion Suites Vũng Tàu' }, { name: 'Aloha Hotel Vũng Tàu' }, { name: 'Vias Hotel Vung Tau' },
    { name: 'Melissa - Vung Tau | Khách Sạn Bãi Sau Vũng Tàu' },
  ]
  const tripUrl = (row: Record<string, unknown>) => links(row).find(l => l.providerId === 'tripcom')?.url ?? null

  it('every hotel of the four gets its own Trip.com page — the 4th row included', async () => {
    const { search } = searchStub(HITS)
    const rows = hotelList()
    await attachCommerceLinks('get_hotel_prices', { search_results: [], hotel_list: rows }, { enabled: true, search, now: NOW, location: 'Vũng Tàu', checkIn: '2026-10-03', checkOut: '2026-10-04' })
    expect(rows.map(tripUrl).map(u => u && decodeURIComponent(u).match(/hotelId=(\d+)|detail-(\d+)/)?.slice(1).find(Boolean))).toEqual(['56443834', '94138867', '23780170', '105061137'])
  })

  it('a page under the merged city that names neither Vũng Tàu nor its slug stays out ("Fusion Suites Saigon")', async () => {
    const { search } = searchStub({ '"Fusion Suites"': [HITS['"Fusion Suites"'][1]] })
    const row = { name: 'Fusion Suites Vũng Tàu' }
    await attachCommerceLinks('get_hotel_prices', { search_results: [], hotel_list: [row] }, { enabled: true, search, now: NOW, location: 'Vũng Tàu' })
    expect(tripUrl(row)).toBeNull()
  })

  it('never the other way round: a Hồ Chí Minh request refuses a page filed under Vũng Tàu', async () => {
    const { search } = searchStub({ '"Vias Hotel"': HITS['"Vias Hotel"'] })
    const row = { name: 'Vias Hotel' }
    await attachCommerceLinks('get_hotel_prices', { search_results: [], hotel_list: [row] }, { enabled: true, search, now: NOW, location: 'Hồ Chí Minh' })
    expect(tripUrl(row)).toBeNull()
  })
})
