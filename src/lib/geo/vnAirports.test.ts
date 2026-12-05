import { describe, expect, it } from 'vitest'
import { VN_AIRPORTS, airportForPlace, normPlace, placeHasNoVexereAirport, vexereAreaForIata } from './vnAirports'
import { VN_PLACE_AREAS, VN_PLACES_WITHOUT_AIRPORT } from './vnPlaceAirports.generated'
import { vexereFlightRouteUrl } from '@/lib/platformLinks/vexereFlightRoute'
import { cityToIATA } from '@/lib/ai/tools/travel'

describe('national airport / place table (read from Vexere, 5/12/2026)', () => {
  it('every airport has its own Vexere area, and no two airports share one', () => {
    const areas = VN_AIRPORTS.map(a => a.vexereArea)
    expect(new Set(areas).size).toBe(areas.length)
    expect(new Set(VN_AIRPORTS.map(a => a.iata)).size).toBe(VN_AIRPORTS.length)
    for (const a of VN_AIRPORTS) expect(vexereAreaForIata(a.iata)).toBe(a.vexereArea)
  })

  it('every place in the table names an airport on the list and resolves back to it (all of them, not a sample)', () => {
    expect(VN_PLACE_AREAS.length).toBeGreaterThan(500)
    const known = new Set(VN_AIRPORTS.map(a => a.iata))
    for (const [key, area, iata] of VN_PLACE_AREAS) {
      expect(known.has(iata), `${key} → ${iata} is not a listed airport`).toBe(true)
      expect(Number.isInteger(area) && area > 0, key).toBe(true)
      expect(airportForPlace(key), key).toBe(iata)
    }
  })

  it('every place has a dated Vexere link from Hà Nội or Sài Gòn (no place falls back to nothing)', () => {
    for (const [key, , iata] of VN_PLACE_AREAS) {
      const from = iata === 'HAN' ? 'SGN' : 'HAN'
      const url = vexereFlightRouteUrl({ origin: from, destination: iata, departDate: '2026-12-12' })
      expect(url, key).not.toBeNull()
    }
  })

  it('the case that failed: Sài Gòn → Vân Đồn on 12/12/2026', () => {
    expect(cityToIATA('Vân Đồn')).toBe('VDO')
    expect(cityToIATA('Sân bay Vân Đồn')).toBe('VDO')
    expect(cityToIATA('Hạ Long')).toBe('VDO')
    expect(cityToIATA('Quảng Ninh')).toBe('VDO')
    expect(cityToIATA('Sài Gòn')).toBe('SGN')
    const url = vexereFlightRouteUrl({ origin: cityToIATA('Sài Gòn')!, destination: cityToIATA('Vân Đồn')!, departDate: '2026-12-12' })
    expect(url).toContain('from=29_area&to=612_area&date%5Bdepart%5D=2026-12-12')
  })

  it('places on the old list and the foreign cities still resolve as before', () => {
    expect(cityToIATA('Hà Nội')).toBe('HAN')
    expect(cityToIATA('TP.HCM')).toBe('SGN')
    expect(cityToIATA('Đà Lạt')).toBe('DLI')
    expect(cityToIATA('Phú Quốc')).toBe('PQC')
    expect(cityToIATA('Bangkok')).toBe('BKK')
    expect(cityToIATA('Tokyo')).toBe('NRT')
    expect(cityToIATA('SGN')).toBe('SGN')
    expect(cityToIATA('Nơi không có thật')).toBeNull()
  })

  it('a province or a tourist town reaches the airport Vexere itself offers; Côn Đảo is the only place that uses Côn Đảo airport', () => {
    expect(airportForPlace('Hội An')).toBe('VCL')
    expect(airportForPlace('Côn Đảo')).toBe('VCS')
    expect(airportForPlace('Vũng Tàu')).toBeNull()
    expect(VN_PLACE_AREAS.filter(([, , iata]) => iata === 'VCS').map(([k]) => k).every(k => k.startsWith('con dao'))).toBe(true)
  })

  it('places without an airport on Vexere are said to have none, and are not also in the airport table', () => {
    expect(placeHasNoVexereAirport('Sa Pa')).toBe(true)
    expect(placeHasNoVexereAirport('Lào Cai')).toBe(true)
    expect(placeHasNoVexereAirport('Hà Nội')).toBe(false)
    expect(placeHasNoVexereAirport('Vân Đồn')).toBe(false)
    const withAirport = new Set(VN_PLACE_AREAS.map(([k]) => k))
    for (const k of VN_PLACES_WITHOUT_AIRPORT) expect(withAirport.has(k), k).toBe(false)
  })

  it('normalises Vietnamese spelling', () => {
    expect(normPlace('Vân Đồn')).toBe('van don')
    expect(normPlace('  Hồ  Chí-Minh ')).toBe('ho chi minh')
  })
})
