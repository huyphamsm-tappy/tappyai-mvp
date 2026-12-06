import { describe, it, expect } from 'vitest'
import { readFileSync } from 'node:fs'
import { distanceKm, radiusForNamedArea, withinNamedArea } from './placesAreaGuard'

// Centres and rows are real-world coordinates of varied places (hill town, island, delta town, district),
// none tied to a particular phrasing — the rule is geometric.
const TAM_DAO = { lat: 21.4593, lng: 105.6436 }
const VINH_YEN = { lat: 21.3089, lng: 105.6049 } // ~17 km from Tam Đảo
const MOC_CHAU = { lat: 20.8429, lng: 104.6382 }
const SON_LA = { lat: 21.3256, lng: 103.9188 } // ~120 km from Mộc Châu
const PHU_QUOC_CENTRE = { lat: 10.2899, lng: 103.9840 }
const HA_TIEN = { lat: 10.3829, lng: 104.4903 } // ~55 km from Phú Quốc centre
const Q7 = { lat: 10.7340, lng: 106.7220 }
const Q1 = { lat: 10.7769, lng: 106.7009 } // ~5.5 km from Q7

describe('withinNamedArea', () => {
  it('drops a row from another town when the search was centred on a named town', () => {
    const rows = [{ name: 'a', ...VINH_YEN }, { name: 'b', lat: 21.4571, lng: 105.6401 }]
    expect(withinNamedArea(rows, TAM_DAO, radiusForNamedArea('place', false)).map(r => r.name)).toEqual(['b'])
  })

  it('holds for other places too (Mộc Châu / Sơn La, Phú Quốc / Hà Tiên)', () => {
    expect(withinNamedArea([{ ...SON_LA }], MOC_CHAU, 15)).toEqual([])
    expect(withinNamedArea([{ ...HA_TIEN }], PHU_QUOC_CENTRE, 15)).toEqual([])
    expect(withinNamedArea([{ lat: 20.8500, lng: 104.6300 }], MOC_CHAU, 15)).toHaveLength(1)
  })

  it('a stated district is tighter than a named town', () => {
    expect(distanceKm(Q7, Q1)).toBeGreaterThan(4)
    expect(withinNamedArea([{ ...Q1 }], Q7, radiusForNamedArea('district', false))).toHaveLength(1)
    expect(withinNamedArea([{ lat: 10.9, lng: 106.7 }], Q7, radiusForNamedArea('district', false))).toEqual([])
  })

  it('city-scale searches (attractions, cinemas) get a wider radius', () => {
    expect(radiusForNamedArea('place', true)).toBeGreaterThan(radiusForNamedArea('place', false))
  })

  it('a row without coordinates cannot be judged and stays', () => {
    expect(withinNamedArea([{ name: 'x' } as { lat?: unknown; lng?: unknown; name: string }], TAM_DAO, 15)).toHaveLength(1)
  })
})

describe('the Maps path applies the guard only to a centre the person NAMED', () => {
  const code = readFileSync('src/lib/ai/tools/food.ts', 'utf8')
  it('is wired after the destination check, for area / named centres only', () => {
    expect(code).toContain("withinNamedArea(")
    expect(code).toMatch(/const namedRadius = useArea[\s\S]{0,200}named\s*\?/)
  })
})
