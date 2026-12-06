import { describe, it, expect, vi } from 'vitest'
import { attachCommerceLinks } from './commerce'
import { buildActions } from '@/lib/recommendation/actions'

const NOW = new Date('2026-12-06T03:00:00Z')
type Row = Record<string, unknown>
const PAGE = (slug: string, city: string) => `https://www.agoda.com/${slug}/hotel/${city}-vn.html`

// A hotel with no realtime offer gets ITS OWN Agoda page when a search proves it (name + own area); otherwise the honest city results.
// Hotels / towns are new on purpose (not the ones from the report that prompted this).

const hotels = (): Row[] => [
  { name: 'Sapa Charm Hotel', address: '12 Cầu Mây, Sa Pa, Lào Cai' },
  { name: 'Bamboo Beach Resort', address: 'Ông Lang, Phú Quốc, Kiên Giang' },
]
const search = vi.fn(async (q: string) => {
  if (q.includes('Sapa Charm')) return [{ title: 'Sapa Charm Hotel (Sa Pa, Việt Nam) - Agoda', link: PAGE('sapa-charm-hotel', 'sapa'), snippet: '' }]
  return [] // nothing proven for the second hotel
})
const ctx = (extra: Record<string, unknown> = {}) => ({ enabled: true, now: NOW, search, ...extra }) as never

describe('the hotel card\'s Agoda button', () => {
  it('get_hotel_prices: a proven hotel gets its own page (direct), an unproven one keeps the city results (search)', async () => {
    const rows = hotels()
    await attachCommerceLinks('get_hotel_prices', { hotel_list: rows, search_results: [] }, ctx({ query: 'khách sạn Sa Pa' }))
    expect(String(rows[0].agoda_page_url)).toContain('/sapa-charm-hotel/hotel/sapa-vn.html?cid=1974819')
    expect(rows[1].agoda_page_url).toBeUndefined()

    const direct = buildActions({ ...rows[0], name: String(rows[0].name) } as never, 'travel').find(a => a.platform === 'Agoda')
    expect(direct?.urlKind).toBe('direct')
    expect(direct?.url).toContain('/hotel/sapa-vn.html')
    const city = buildActions({ ...rows[1], name: String(rows[1].name) } as never, 'travel').find(a => a.platform === 'Agoda')
    expect(city?.urlKind).toBe('search')
  })

  it('search_places: the same rule for a lodging row (domain place)', async () => {
    const rows = hotels()
    await attachCommerceLinks('search_places', { results: rows }, ctx({ query: 'resort ở Phú Quốc', location: 'Phú Quốc' }))
    expect(rows[0].agoda_page_url).toBeDefined()
    const a = buildActions({ ...rows[0], name: String(rows[0].name) } as never, 'place').find(x => x.platform === 'Agoda')
    expect(a?.urlKind).toBe('direct')
  })

  it('a turn that named another merchant looks nothing up on Agoda', async () => {
    const calls = vi.fn(async () => [])
    const rows = hotels()
    await attachCommerceLinks('get_hotel_prices', { hotel_list: rows, search_results: [] }, ctx({ query: 'khách sạn Sa Pa', userText: 'tìm khách sạn Sa Pa trên Booking.com', userTexts: ['tìm khách sạn Sa Pa trên Booking.com'], search: calls }))
    expect(rows[0].agoda_page_url).toBeUndefined()
    expect(calls.mock.calls.some(c => String((c as unknown[])[0]).includes('site:agoda.com "'))).toBe(false)
  })
})
