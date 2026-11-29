import { describe, it, expect, afterEach } from 'vitest'
import { accesstradeOffersRequest, accesstradeOffersProbeRequests, accesstradeAllActiveProbe } from './accesstradeOffersApi'

// The importer's request is unchanged; the probes exist only to explain an EMPTY answer (diagnostics), and they carry the same key only in the Authorization header.
describe('Accesstrade offers requests', () => {
  const prevKey = process.env.ACCESSTRADE_API_KEY
  afterEach(() => { if (prevKey === undefined) delete process.env.ACCESSTRADE_API_KEY; else process.env.ACCESSTRADE_API_KEY = prevKey })

  it('the importer request still filters by domain and active status', () => {
    process.env.ACCESSTRADE_API_KEY = 'k-test'
    const url = new URL(accesstradeOffersRequest('lazada')!.url)
    expect(url.searchParams.get('domain')).toBe('lazada.vn')
    expect(url.searchParams.get('status')).toBe('1')
  })

  it('probes drop one filter at a time: any status, and by merchant; the key stays in the header only', () => {
    process.env.ACCESSTRADE_API_KEY = 'k-test'
    const probes = accesstradeOffersProbeRequests('lazada')
    expect(probes.map(p => p.label)).toEqual(['domain_any_status', 'merchant_active'])
    const [anyStatus, byMerchant] = probes.map(p => new URL(p.url))
    expect(anyStatus.searchParams.get('domain')).toBe('lazada.vn'); expect(anyStatus.searchParams.has('status')).toBe(false)
    expect(byMerchant.searchParams.get('merchant')).toBe('lazada'); expect(byMerchant.searchParams.get('status')).toBe('1'); expect(byMerchant.searchParams.has('domain')).toBe(false)
    for (const p of probes) { expect(p.url).not.toContain('k-test'); expect(p.headers.Authorization).toBe('Token k-test') }
    expect(accesstradeOffersProbeRequests('vexere').map(p => new URL(p.url).searchParams.get('merchant') ?? new URL(p.url).searchParams.get('domain'))).toEqual(['vexere.com', 'vexere'])
  })

  it('the all-active probe has no merchant or domain filter (which merchants does this account receive at all)', () => {
    process.env.ACCESSTRADE_API_KEY = 'k-test'
    const p = accesstradeAllActiveProbe()!
    const u = new URL(p.url)
    expect(p.label).toBe('all_active')
    expect(u.searchParams.get('status')).toBe('1'); expect(u.searchParams.has('domain')).toBe(false); expect(u.searchParams.has('merchant')).toBe(false)
  })

  it('without a key there is nothing to send', () => {
    delete process.env.ACCESSTRADE_API_KEY
    expect(accesstradeOffersProbeRequests('lazada')).toEqual([])
    expect(accesstradeAllActiveProbe()).toBeNull()
  })
})
