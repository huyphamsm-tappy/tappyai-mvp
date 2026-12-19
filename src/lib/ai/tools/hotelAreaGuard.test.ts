import { describe, it, expect, vi, beforeEach } from 'vitest'

// get_hotel_prices for a place the city list does not know: the search is centred on the place itself and a hotel from another town is not a row.
// Places and coordinates are varied (an island, a hill town, a known city that must stay untouched).

const placeCoordinates = vi.fn()
const serperPlaces = vi.fn()

vi.mock('./food', async importOriginal => ({ ...(await importOriginal<typeof import('./food')>()), placeCoordinates: (n: string) => placeCoordinates(n) }))
vi.mock('./serperPlaces', async importOriginal => ({ ...(await importOriginal<typeof import('./serperPlaces')>()), serperPlaces: (...a: unknown[]) => serperPlaces(...a) }))
vi.mock('./common', async importOriginal => ({
  ...(await importOriginal<typeof import('./common')>()),
  serperSearch: vi.fn(async () => []),
  webSearch: vi.fn(async () => []),
  fetchPlacePhotosByName: vi.fn(async () => null),
}))

import { getHotelPrices } from './travel'

const rec = (title: string, latitude: number, longitude: number, address: string) => ({ title, latitude, longitude, address, rating: 4.2, ratingCount: 30 })
const hotelsOf = (r: unknown) => ((r as { hotel_list?: Array<{ name: string }> }).hotel_list ?? []).map(h => h.name)

beforeEach(() => { placeCoordinates.mockReset(); serperPlaces.mockReset() })

describe('get_hotel_prices keeps hotels inside the named place', () => {
  it('an island: hotels from the mainland are dropped (Lý Sơn vs Quảng Ngãi city, ~25 km)', async () => {
    placeCoordinates.mockResolvedValue({ lat: 15.3850, lng: 109.1180 })
    serperPlaces.mockResolvedValue([
      rec('Hotel Đảo Lý Sơn', 15.3860, 109.1190, 'Lý Vĩnh, Lý Sơn, Quảng Ngãi'),
      rec('Hotel Thành Phố', 15.1210, 108.8040, 'Lê Lợi, Quảng Ngãi'),
    ])
    expect(hotelsOf(await getHotelPrices('Lý Sơn Test A'))).toEqual(['Hotel Đảo Lý Sơn'])
  })

  it('the search is centred on the place that was looked up', async () => {
    placeCoordinates.mockResolvedValue({ lat: 20.8429, lng: 104.6382 })
    serperPlaces.mockResolvedValue([rec('Hotel Mộc', 20.8430, 104.6380, 'Mộc Châu, Sơn La')])
    await getHotelPrices('Mộc Châu Test B')
    expect(serperPlaces.mock.calls[0][1]).toEqual({ lat: 20.8429, lng: 104.6382 })
  })

  it('no coordinates found ⇒ no filter (as before)', async () => {
    placeCoordinates.mockResolvedValue(null)
    serperPlaces.mockResolvedValue([rec('Hotel X', 10, 106, 'A, B'), rec('Hotel Y', 21, 105, 'C, D')])
    expect(hotelsOf(await getHotelPrices('Nơi Lạ Test C')).sort()).toEqual(['Hotel X', 'Hotel Y'])
  })

  it('a place INSIDE a known city ("Ba Vì, Hà Nội") is looked up: downtown hotels are not shown for it', async () => {
    placeCoordinates.mockResolvedValue({ lat: 21.066, lng: 105.348 })
    serperPlaces.mockResolvedValue([
      rec('Resort Ba Vì', 21.07, 105.35, 'Ba Vì, Hà Nội'),
      rec('Hotel Phố Cổ', 21.034, 105.850, 'Hoàn Kiếm, Hà Nội'),
    ])
    expect(hotelsOf(await getHotelPrices('Ba Vì, Hà Nội'))).toEqual(['Resort Ba Vì'])
    expect(placeCoordinates).toHaveBeenCalledWith('Ba Vì')
  })

  it('"Quận 7, Hồ Chí Minh" style district parts and a bare city are not treated as a named place', async () => {
    serperPlaces.mockResolvedValue([rec('Hotel A', 10.73, 106.72, 'Quận 7, Hồ Chí Minh')])
    await getHotelPrices('Quận 7, Hồ Chí Minh')
    await getHotelPrices('Hà Nội')
    expect(placeCoordinates).not.toHaveBeenCalled()
  })

  it('a city the product knows is not looked up and not filtered', async () => {
    serperPlaces.mockResolvedValue([rec('Hotel Đà Nẵng', 16.06, 108.22, 'Hải Châu, Đà Nẵng'), rec('Hotel Hội An', 15.88, 108.33, 'Hội An')])
    expect(hotelsOf(await getHotelPrices('Đà Nẵng')).length).toBe(2)
    expect(placeCoordinates).not.toHaveBeenCalled()
  })
})
