import { afterEach, describe, expect, it, vi } from 'vitest'
import { vexereFlightAreaId, vexereFlightRouteUrl } from './vexereFlightRoute'
import { buildVexereFlightLink } from './travel'

// Grammar read from Vexere's own search on 2/12/2026 (a real SGN-HAN search, then the same URL with a return date and 2 adults was opened:
// the page showed SGN - HAN, Ngày đi T6 11/12/2026, Ngày về T2 14/12/2026, 2 Hành khách, Phổ thông). The reduced form without the airport ids loaded the same way.
const BASE = 'https://vexere.com/vn/ve-may-bay/dat-ve-may-bay.vi'

describe('vexereFlightAreaId: Vexere\'s own area ids, read from its flight route links', () => {
  it('knows the airports the flight landing page lists', () => {
    expect(vexereFlightAreaId('SGN')).toBe(29)
    expect(vexereFlightAreaId('HAN')).toBe(24)
    expect(vexereFlightAreaId('DAD')).toBe(15)
    expect(vexereFlightAreaId('dli')).toBe(457)
  })
  it('is null for an airport Vexere does not list (Cao Bằng has no flights)', () => {
    expect(vexereFlightAreaId('CBG')).toBeNull()
    expect(vexereFlightAreaId('')).toBeNull()
    expect(vexereFlightAreaId('XXX')).toBeNull()
  })
})

describe('vexereFlightRouteUrl', () => {
  it('round trip for two adults: route, both dates and the passenger count are in the URL', () => {
    expect(vexereFlightRouteUrl({ origin: 'SGN', destination: 'HAN', departDate: '2026-12-11', returnDate: '2026-12-14', passengers: 2 }))
      .toBe(`${BASE}?from=29_area&to=24_area&date%5Bdepart%5D=2026-12-11&date%5Breturn%5D=2026-12-14&passenger%5Badt%5D=2&fare_class=PT`)
  })
  it('one way has no return date; no passenger count means one adult', () => {
    expect(vexereFlightRouteUrl({ origin: 'HAN', destination: 'DAD', departDate: '2026-12-20' }))
      .toBe(`${BASE}?from=24_area&to=15_area&date%5Bdepart%5D=2026-12-20&passenger%5Badt%5D=1&fare_class=PT`)
  })
  it('drops a return date that is not after the departure, and clamps passengers to 1..9', () => {
    expect(vexereFlightRouteUrl({ origin: 'SGN', destination: 'HAN', departDate: '2026-12-11', returnDate: '2026-12-10', passengers: 20 }))
      .toBe(`${BASE}?from=29_area&to=24_area&date%5Bdepart%5D=2026-12-11&passenger%5Badt%5D=9&fare_class=PT`)
    expect(vexereFlightRouteUrl({ origin: 'SGN', destination: 'HAN', departDate: '2026-12-11', passengers: 0 })).toContain('passenger%5Badt%5D=1')
  })
  it('is null (so the caller keeps the plain landing page) when it cannot be exact', () => {
    expect(vexereFlightRouteUrl({ origin: 'SGN', destination: 'CBG', departDate: '2026-12-11' })).toBeNull()
    expect(vexereFlightRouteUrl({ origin: 'SGN', destination: 'SGN', departDate: '2026-12-11' })).toBeNull()
    expect(vexereFlightRouteUrl({ origin: 'SGN', destination: 'HAN', departDate: 'next friday' })).toBeNull()
    expect(vexereFlightRouteUrl({ origin: 'SGN', destination: 'HAN', departDate: '2026-02-31' })).toBeNull()
  })
})

describe('buildVexereFlightLink', () => {
  afterEach(() => vi.unstubAllEnvs())

  it('is not offered while the direct programme is OFF, route or not', () => {
    vi.stubEnv('VEXERE_DIRECT_AFFILIATE', '')
    expect(buildVexereFlightLink()).toBeNull()
    expect(buildVexereFlightLink({ origin: 'SGN', destination: 'HAN', departDate: '2026-12-11' })).toBeNull()
  })

  it('with the programme ON and a known route: the route page, with the affiliate parameters added once', () => {
    vi.stubEnv('VEXERE_DIRECT_AFFILIATE', '1')
    const url = buildVexereFlightLink({ origin: 'SGN', destination: 'HAN', departDate: '2026-12-11', returnDate: '2026-12-14', passengers: 2 })!
    const u = new URL(url)
    expect(u.pathname).toBe('/vn/ve-may-bay/dat-ve-may-bay.vi')
    expect(u.searchParams.get('from')).toBe('29_area')
    expect(u.searchParams.get('to')).toBe('24_area')
    expect(u.searchParams.get('date[depart]')).toBe('2026-12-11')
    expect(u.searchParams.get('date[return]')).toBe('2026-12-14')
    expect(u.searchParams.get('passenger[adt]')).toBe('2')
    expect(u.searchParams.get('aid')).toBe('380')
    expect(u.searchParams.getAll('utm_source')).toEqual(['affiliate'])
  })

  it('with the programme ON and no usable route: the plain landing page, as before', () => {
    vi.stubEnv('VEXERE_DIRECT_AFFILIATE', '1')
    expect(new URL(buildVexereFlightLink()!).pathname).toBe('/vn/ve-may-bay.vi')
    expect(new URL(buildVexereFlightLink({ origin: 'SGN', destination: 'CBG', departDate: '2026-12-11' })!).pathname).toBe('/vn/ve-may-bay.vi')
  })
})
