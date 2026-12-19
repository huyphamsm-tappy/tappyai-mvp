import { describe, it, expect } from 'vitest'
import { oneBrainDynamic, LOCATION_USE_RULE } from './oneBrain'

// Owner 30/11/2026: a desktop browser placed the owner in Đồng Nai; asked "quán 5Ku còn không, địa chỉ ở đâu" Tappy searched around the device location, found nothing and asked the owner for an address,
// although 5Ku Station is a well-known place in Sài Gòn. The device location is an estimate, used for "near me" and for area-less generic searches, never for a place the person NAMES.
const now = new Date('2026-11-30T05:00:00Z')

describe('the device location is an estimate, and not what a named place is searched around', () => {
  it('is in the prompt whenever a device location was sent, with or without an address', () => {
    expect(oneBrainDynamic({ lang: 'vi', now, address: 'Biên Hòa, Đồng Nai', hasLocation: true, blocks: [] })).toContain(LOCATION_USE_RULE)
    expect(oneBrainDynamic({ lang: 'vi', now, address: null, hasLocation: true, blocks: [] })).toContain(LOCATION_USE_RULE)
  })

  it('is not added when no location was shared (that turn already says to ask or use the named area)', () => {
    expect(oneBrainDynamic({ lang: 'vi', now, address: null, hasLocation: false, blocks: [] })).not.toContain(LOCATION_USE_RULE)
  })

  it('says it can be wrong, and that a computer especially may be far off', () => {
    expect(LOCATION_USE_RULE).toMatch(/estimate/i)
    expect(LOCATION_USE_RULE).toMatch(/can be wrong/i)
    expect(LOCATION_USE_RULE).toMatch(/computer/i)
  })

  it('a place the person names is searched by name, with the city it is in as `location`, never around the device, and the person is not asked where they are', () => {
    expect(LOCATION_USE_RULE).toMatch(/names a specific place/i)
    expect(LOCATION_USE_RULE).toMatch(/by name/i)
    expect(LOCATION_USE_RULE).toMatch(/city it is in/i)
    expect(LOCATION_USE_RULE).toMatch(/never the device location/i)
    expect(LOCATION_USE_RULE).toMatch(/do not ask where they are/i)
  })

  it('a hotel stay is searched for the destination the person names, not where the device is', () => {
    expect(LOCATION_USE_RULE).toMatch(/hotel/i)
    expect(LOCATION_USE_RULE).toMatch(/destination the person names/i)
  })

  it('near me is the only reason to search around the device, and the answer says which area it used; a generic request with no area and no "near me" gets one short question', () => {
    expect(LOCATION_USE_RULE).toMatch(/near them|near me/i)
    expect(LOCATION_USE_RULE).toMatch(/which area/i)
    expect(LOCATION_USE_RULE).toMatch(/one short question/i)
  })

  it('is small', () => {
    expect(LOCATION_USE_RULE.length).toBeLessThan(1100)
  })
})
