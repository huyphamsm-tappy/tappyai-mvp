import { describe, it, expect, afterEach } from 'vitest'
import { DEAL_SOURCES, offerToRow, rowsForSource } from './accesstradeOffers'
import { accesstradeOffersRequest } from '@/lib/ccp/tracking/accesstradeOffersApi'
import { DEAL_FALLBACK_TITLE } from '@/lib/i18n/dealsIngest'

// Owner 29/11/2026: the Accesstrade account receives no Lazada or Vexere offer (an empty list even with no filter) but 50 active Shopee offers, so Shopee becomes the third source.
const SHOPEE = DEAL_SOURCES.find(s => s.partnerId === 'shopee')
const NOW = new Date('2026-11-29T05:00:00Z')
const offer = (over: Record<string, unknown> = {}) => ({
  id: 's1', name: 'Giảm 30K đơn từ 199K', aff_link: 'https://go.isclix.com/deep_link/123?url=https%3A%2F%2Fshopee.vn%2F', end_time: '2026-12-31',
  coupons: [{ coupon_code: 'SP30', coupon_desc: 'Giảm 30.000đ' }], merchant: 'shopee', domain: 'shopee.vn', ...over,
})

describe('Shopee as a deal source', () => {
  const prevKey = process.env.ACCESSTRADE_API_KEY
  afterEach(() => { if (prevKey === undefined) delete process.env.ACCESSTRADE_API_KEY; else process.env.ACCESSTRADE_API_KEY = prevKey })

  it('is a shopping source after Lazada and Vexere', () => {
    expect(DEAL_SOURCES.map(s => s.partnerId)).toEqual(['lazada', 'vexere', 'shopee'])
    expect(SHOPEE).toMatchObject({ partnerName: 'Shopee', partnerType: 'ecommerce', category: 'Mua sắm' })
  })

  it('asks Accesstrade for the shopee.vn domain, active offers only', () => {
    process.env.ACCESSTRADE_API_KEY = 'k-test'
    const url = new URL(accesstradeOffersRequest('shopee')!.url)
    expect(url.searchParams.get('domain')).toBe('shopee.vn')
    expect(url.searchParams.get('status')).toBe('1')
  })

  it('turns an offer into a row: its own name, code and tracked link; nothing invented', () => {
    const row = offerToRow(offer(), SHOPEE!, NOW)!
    expect(row).toMatchObject({ partner_slug: 'shopee-at-s1', partner_name: 'Shopee', title: 'Giảm 30K đơn từ 199K', official_url: offer().aff_link })
    expect(row.metadata.promotion).toEqual({ discountLabel: 'Giảm 30.000đ', voucherCode: 'SP30' })
  })

  it('accepts a link on the Accesstrade host or on Shopee itself, refuses any other host or http', () => {
    expect(offerToRow(offer({ aff_link: 'https://shopee.vn/m/khuyen-mai' }), SHOPEE!, NOW)).not.toBeNull()
    expect(offerToRow(offer({ aff_link: 'https://evil.example.com/shopee.vn' }), SHOPEE!, NOW)).toBeNull()
    expect(offerToRow(offer({ aff_link: 'http://shopee.vn/x' }), SHOPEE!, NOW)).toBeNull()
  })

  it('keeps at most 4 and has its own fallback headline', () => {
    const rows = rowsForSource({ data: Array.from({ length: 9 }, (_, i) => offer({ id: `s${i}` })) }, SHOPEE!, NOW)
    expect(rows).toHaveLength(4)
    expect(DEAL_FALLBACK_TITLE.shopee).toBe('Ưu đãi Shopee')
  })
})
