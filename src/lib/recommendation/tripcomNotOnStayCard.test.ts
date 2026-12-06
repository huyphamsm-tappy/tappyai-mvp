import { describe, it, expect } from 'vitest'
import { buildActions } from './actions'
import type { CommerceLinkRow } from '@/lib/ccp'

const NOW = '2026-12-06T03:00:00.000Z'
function link(over: Partial<CommerceLinkRow> = {}): CommerceLinkRow {
  return {
    linkId: 'b'.repeat(24), requestId: '550e8400-e29b-41d4-a716-446655440000',
    url: 'https://vn.trip.com/hotels/detail/?hotelId=10569789&checkIn=2026-12-20&checkOut=2026-12-22&adult=2',
    destinationUrl: 'https://vn.trip.com/hotels/detail/?hotelId=10569789&checkIn=2026-12-20&checkOut=2026-12-22&adult=2',
    kind: 'DIRECT_DEEP_LINK', providerId: 'tripcom', merchantName: 'Trip.com', domain: 'travel', intentType: 'book_hotel', capability: 'hotel_booking',
    depth: 4, guestDepth: 5, authenticatedDepth: 5, authRequiredAt: 'none', handoff: 'guest', expiresAt: null,
    freshness: { source: 'registry:tripcom', retrievedAt: NOW, expiresAt: null, freshnessType: 'static', confidence: 1 },
    assumedParams: [], limitations: [], tracked: true, ...over,
  } as CommerceLinkRow
}

describe('06/12 owner: Trip.com is not a button on a stay card (it is a "Tham khảo thêm" link under the answer)', () => {
  it('a Trip.com hotel Commerce Link produces no action on a stay card', () => {
    const acts = buildActions({ name: 'Khách sạn A', maps_link: 'https://maps.google.com/?cid=1', commerce_links: [link()] }, 'travel')
    expect(acts.some(a => a.platform === 'Trip.com' || /trip\.com/i.test(a.url))).toBe(false)
    expect(acts.some(a => a.kind === 'maps')).toBe(true)
  })

  it('same for a hotel found through search_places (domain "place")', () => {
    const acts = buildActions({ name: 'Khách sạn A', maps_link: 'https://maps.google.com/?cid=1', commerce_links: [link()] }, 'place')
    expect(acts.some(a => a.platform === 'Trip.com' || /trip\.com/i.test(a.url))).toBe(false)
  })

  it('the Agoda button is untouched beside it, and another hotel merchant still gets its button', () => {
    const agoda = 'https://www.agoda.com/search?city=16440&cid=1974819'
    const acts = buildActions({ name: 'Khách sạn A', agoda_city_url: agoda, commerce_links: [link()] }, 'travel')
    expect(acts.find(a => a.platform === 'Agoda')).toMatchObject({ kind: 'booking', urlKind: 'search', url: agoda })
    const other = buildActions({ name: 'Khách sạn B', commerce_links: [link({ providerId: 'traveloka', merchantName: 'Traveloka', url: 'https://www.traveloka.com/vi-vn/hotel/detail?hotelId=1', destinationUrl: 'https://www.traveloka.com/vi-vn/hotel/detail?hotelId=1' })] }, 'travel')
    expect(other.some(a => a.platform === 'Traveloka' && a.kind === 'booking')).toBe(true)
  })
})
