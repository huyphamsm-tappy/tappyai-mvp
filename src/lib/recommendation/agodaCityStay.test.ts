import { describe, it, expect } from 'vitest'
import { agodaCityStayUrl } from './agodaCityStay'
import { buildActions } from './actions'

const OFFER = 'https://www.agoda.com/vi-vn/hotel-a/hotel/da-nang-vn.html?checkIn=2026-12-20&los=2&adults=2&rooms=1&cid=1974819'
const CITY = agodaCityStayUrl({ destination: 'Đà Nẵng', checkIn: '2026-12-20', checkOut: '2026-12-22' })!

describe('agodaCityStayUrl — Agoda results for the city, numeric ids only', () => {
  it('known city, dated: city id + dates + partner id', () => {
    const u = new URL(CITY)
    expect(u.origin + u.pathname).toBe('https://www.agoda.com/search')
    expect(u.searchParams.get('city')).toBe('16440')
    expect(u.searchParams.get('cid')).toBe('1974819')
    expect(u.searchParams.get('checkin')).toBe('2026-12-20')
    expect(u.searchParams.get('los')).toBe('2')
    expect(u.searchParams.get('adults')).toBe('2')
  })
  it('undated: city + partner id only, no invented dates', () => {
    const u = new URL(agodaCityStayUrl({ destination: 'khách sạn ở Phú Quốc' })!)
    expect(u.searchParams.get('city')).toBe('17188')
    expect(u.searchParams.has('checkin')).toBe(false)
  })
  it('unknown city or impossible stay: no id guessed, no bad dates carried', () => {
    expect(agodaCityStayUrl({ destination: 'Thành phố không có thật xyz' })).toBeNull()
    expect(agodaCityStayUrl({})).toBeNull()
    const u = new URL(agodaCityStayUrl({ destination: 'Đà Nẵng', checkIn: '2026-12-22', checkOut: '2026-12-20' })!)
    expect(u.searchParams.has('checkin')).toBe(false)
  })
})

describe('stay card action: own Agoda page leads, city results are the honest fallback', () => {
  it('no own page: one Agoda booking action, urlKind search, with partner id', () => {
    const acts = buildActions({ name: 'Khách sạn B', agoda_city_url: CITY }, 'travel')
    const a = acts.filter(x => x.kind === 'booking' && x.platform === 'Agoda')
    expect(a).toHaveLength(1)
    expect(a[0].urlKind).toBe('search')
    expect(a[0].url).toBe(CITY)
  })
  it('own realtime page present: it stays the only Agoda booking action, direct', () => {
    const acts = buildActions({ name: 'Khách sạn A', agoda_offer_url: OFFER, agoda_city_url: CITY }, 'travel')
    const a = acts.filter(x => x.kind === 'booking' && x.platform === 'Agoda')
    expect(a).toHaveLength(1)
    expect(a[0].urlKind).toBe('direct')
    expect(a[0].url).toBe(OFFER)
  })
  it('a hotel found through search_places (domain "place") gets the same fallback; a non-Agoda host gets nothing', () => {
    expect(buildActions({ name: 'Khách sạn C', agoda_city_url: CITY }, 'place').find(x => x.platform === 'Agoda')).toMatchObject({ kind: 'booking', urlKind: 'search' })
    expect(buildActions({ name: 'Khách sạn D', agoda_city_url: 'https://evil.example/search?city=1' }, 'travel').some(x => x.platform === 'Agoda')).toBe(false)
  })
})
