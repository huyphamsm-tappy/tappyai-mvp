import { describe, it, expect } from 'vitest'
import { DEAL_SOURCES, MAX_DEALS_PER_PARTNER, describeAnswer, describeProbeAnswer, endOfOfferDay, isAllowedLink, offerToRow, offersOf, rejectReason, rowsForSource } from './accesstradeOffers'

const LAZADA = DEAL_SOURCES.find(s => s.partnerId === 'lazada')!
const VEXERE = DEAL_SOURCES.find(s => s.partnerId === 'vexere')!
const NOW = new Date('2026-11-26T05:00:00Z')

const offer = (over: Record<string, unknown> = {}) => ({
  id: 'o1',
  name: 'Giảm 50K đơn đầu',
  content: 'Áp dụng   cho đơn\nđầu tiên',
  aff_link: 'https://go.isclix.com/deep_link/5087153089503673507?url=https%3A%2F%2Fwww.lazada.vn%2F',
  end_time: '2026-12-31',
  coupons: [{ coupon_code: 'LZD50', coupon_desc: 'Giảm 50.000đ' }],
  image: 'https://static.accesstrade.vn/x.png',
  ...over,
})

describe('Accesstrade offers -> partner_deals rows', () => {
  it('maps a coupon offer: title, voucher code, the coupon\'s own description as the label, the tracked link, the end of the day in Vietnam', () => {
    const row = offerToRow(offer(), LAZADA, NOW)!
    expect(row).toMatchObject({
      partner_slug: 'lazada-at-o1', partner_name: 'Lazada', title: 'Giảm 50K đơn đầu', official_url: expect.stringContaining('go.isclix.com'),
      description: 'Áp dụng cho đơn đầu tiên', end_at: '2026-12-31T16:59:59.000Z', is_active: true, country_code: 'VN',
      metadata: { source: 'accesstrade', external_id: 'o1', promotion: { discountLabel: 'Giảm 50.000đ', voucherCode: 'LZD50' } },
    })
  })

  it('reads the older coupon-endpoint spelling too (prod_link, end_date, data.data)', () => {
    const json = { data: { data: [offer({ aff_link: undefined, prod_link: 'https://go.isclix.com/deep_link/1?url=x', end_time: undefined, end_date: 'Thu, 31 Dec 2026 16:00:00 GMT' })] } }
    expect(offersOf(json)).toHaveLength(1)
    expect(rowsForSource(json, LAZADA, NOW)).toHaveLength(1)
  })

  it('🚨 2/12/2026: two offer ids that fold to the SAME slug are one row (Postgres refuses an upsert that hits a row twice, and the whole partner failed)', () => {
    const rows = rowsForSource({ data: [offer({ id: 'A_1' }), offer({ id: 'A-1' }), offer({ id: 'B2' })] }, LAZADA, NOW)
    const slugs = rows.map(r => r.partner_slug)
    expect(new Set(slugs).size).toBe(slugs.length)
    expect(rows).toHaveLength(2)
  })

  it('drops what must not be shown: no link, a link on another host or over http, an ended offer, no id', () => {
    for (const bad of [
      offer({ aff_link: undefined }),
      offer({ aff_link: 'https://evil.example/deep?x=1' }),
      offer({ aff_link: 'http://go.isclix.com/deep_link/1' }),
      offer({ aff_link: 'https://go.isclix.com.evil.example/x' }),
      offer({ end_time: '2026-11-25' }),
      offer({ id: undefined }),
    ]) expect(offerToRow(bad, LAZADA, NOW)).toBeNull()
  })

  it('an offer with no end date is kept for a bounded 3 days, never open-ended', () => {
    const row = offerToRow(offer({ end_time: undefined }), VEXERE, NOW)!
    expect(Date.parse(row.end_at) - NOW.getTime()).toBe(3 * 24 * 3600 * 1000)
  })

  it('an offer without a coupon is shown without a code (no invented discount)', () => {
    const row = offerToRow(offer({ coupons: [] }), VEXERE, NOW)!
    expect(row.metadata.promotion).toEqual({ discountLabel: null, voucherCode: null })
  })

  it('keeps at most 4 per partner, coupons first, then the soonest to end; de-duplicates ids', () => {
    const many = Array.from({ length: 10 }, (_, i) => offer({ id: `o${i}`, coupons: i % 2 ? [] : [{ coupon_code: `C${i}`, coupon_desc: 'x' }], end_time: `2026-12-${String(10 + i).padStart(2, '0')}` }))
    const rows = rowsForSource({ data: [...many, offer({ id: 'o0' })] }, LAZADA, NOW)
    expect(rows).toHaveLength(MAX_DEALS_PER_PARTNER)
    expect(rows.every(r => r.metadata.promotion.voucherCode)).toBe(true)
    expect(rows.map(r => r.metadata.external_id)).toEqual(['o0', 'o2', 'o4', 'o6'])
  })

  it('describeAnswer explains an unexpected answer without leaking codes or links: counts by reason, key names, hosts only', () => {
    const json = { data: [offer({ id: 'a' }), offer({ id: 'b', aff_link: 'https://other.example/x?c=SECRET' }), offer({ id: 'c', end_time: '2026-11-01' }), offer({ id: undefined })], extra: 1 }
    const d = describeAnswer(json, LAZADA, NOW)
    expect(d.offers).toBe(4)
    expect(d.reasons).toEqual({ kept: 1, link_host: 1, ended: 1, no_id: 1 })
    expect(d.topKeys).toEqual(['data', 'extra'])
    expect(d.sample[0].affHost).toBe('go.isclix.com')
    const text = JSON.stringify(d)
    expect(text).not.toContain('SECRET')
    expect(text).not.toContain('LZD50')
    expect(describeAnswer(null, LAZADA, NOW)).toMatchObject({ offers: 0, topKeys: [] })
    expect(rejectReason('x', LAZADA, NOW)).toBe('not_object')
  })

  it('describeAnswer says what `data` is (an empty array, a nested list, an object of other keys), so an empty answer can be told apart from an unknown shape', () => {
    expect(describeAnswer({ data: [] }, LAZADA, NOW)).toMatchObject({ offers: 0, dataKind: 'array', dataLength: 0 })
    expect(describeAnswer({ data: { data: [offer()] } }, LAZADA, NOW)).toMatchObject({ offers: 1, dataKind: 'object', dataKeys: ['data'] })
    const odd = describeAnswer({ data: { offers: [offer()], total: 1 } }, LAZADA, NOW)
    expect(odd).toMatchObject({ offers: 0, dataKind: 'object', dataKeys: ['offers', 'total'] })
    expect(describeAnswer({ data: null }, LAZADA, NOW)).toMatchObject({ dataKind: 'null' })
    expect(describeAnswer({}, LAZADA, NOW)).toMatchObject({ dataKind: 'missing' })
    expect(describeAnswer({ data: 'x' }, LAZADA, NOW)).toMatchObject({ dataKind: 'string' })
  })

  it('describeProbeAnswer counts the offers of a probe answer and lists which merchants and domains it held, without any name, code or link', () => {
    const json = { data: [offer({ id: 'a', merchant: 'lazada', domain: 'lazada.vn', name: 'SECRET NAME' }), offer({ id: 'b', merchant: 'lazadavn', domain: 'lazada.vn' }), offer({ id: 'c', merchant: 'tiki', domain: 'tiki.vn' })] }
    const d = describeProbeAnswer(json)
    expect(d).toMatchObject({ offers: 3, dataKind: 'array', merchants: ['lazada', 'lazadavn', 'tiki'], domains: ['lazada.vn', 'tiki.vn'] })
    const text = JSON.stringify(d)
    for (const leak of ['SECRET NAME', 'LZD50', 'go.isclix.com', 'deep_link']) expect(text).not.toContain(leak)
    // capped: a big answer never makes a big log row
    const many = { data: Array.from({ length: 40 }, (_, i) => ({ id: String(i), merchant: `m${i}`, domain: `d${i}.vn` })) }
    const big = describeProbeAnswer(many)
    expect(big.offers).toBe(40)
    expect(big.merchants.length).toBeLessThanOrEqual(10); expect(big.domains.length).toBeLessThanOrEqual(10)
    expect(describeProbeAnswer(null)).toMatchObject({ offers: 0, dataKind: 'missing', merchants: [], domains: [] })
  })

  it('link and date helpers', () => {
    expect(isAllowedLink('https://go.isclix.com/a', LAZADA.linkHosts)).toBe(true)
    expect(isAllowedLink('https://www.lazada.vn/x', LAZADA.linkHosts)).toBe(true)
    expect(isAllowedLink('https://notlazada.vn/x', LAZADA.linkHosts)).toBe(false)
    expect(endOfOfferDay('nonsense')).toBeNull()
    expect(offersOf(null)).toEqual([])
  })
})
