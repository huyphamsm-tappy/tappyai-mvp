import { describe, it, expect } from 'vitest'
import { agodaHotelPageUrl, resolveAgodaHotelPage, verifiedAgodaPage, AGODA_PARTNER_CID } from './agodaHotelPage'
import { outboundLinkFacts, isDeepEnough } from '@/lib/commerce/outboundLink'

// Hotels, towns and result shapes below are varied on purpose; the rule is name + own area, never a place list.

const PAGE = (slug: string, city: string) => `https://www.agoda.com/${slug}/hotel/${city}-vn.html`

describe('agodaHotelPageUrl', () => {
  it('accepts a hotel page and adds only the partner id', () => {
    expect(agodaHotelPageUrl(PAGE('muong-thanh-luxury', 'nha-trang'))).toBe(`https://www.agoda.com/muong-thanh-luxury/hotel/nha-trang-vn.html?cid=${AGODA_PARTNER_CID}`)
    expect(agodaHotelPageUrl('https://www.agoda.com/vi-vn/can-tho-riverside/hotel/can-tho-vn.html?checkIn=2026-12-20')).toContain('/vi-vn/can-tho-riverside/hotel/can-tho-vn.html?cid=')
  })
  it('refuses search, city, other hosts, http and look-alike hosts', () => {
    for (const bad of [
      'https://www.agoda.com/search?city=17190',
      'https://www.agoda.com/city/da-lat-vn.html',
      'https://www.agoda.com/vi-vn/country/vietnam.html',
      'https://www.booking.com/hotel/vn/x.html',
      'http://www.agoda.com/x/hotel/y-vn.html',
      'https://agoda.com.evil.example/x/hotel/y-vn.html',
    ]) expect(agodaHotelPageUrl(bad)).toBeNull()
  })
  it('a hotel page is deep enough to be a CTA', () => {
    const u = agodaHotelPageUrl(PAGE('sala-saigon', 'ho-chi-minh-city')) as string
    expect(isDeepEnough(outboundLinkFacts(u, 'booking'))).toBe(true)
  })
})

describe('verifiedAgodaPage — name AND own area', () => {
  const hotel = { name: 'Khách sạn Hoàng Sơn', address: '25 Trần Phú, Phường Lộc Thọ, Nha Trang, Khánh Hòa' }

  it('accepts a page whose text names the whole hotel and its town', () => {
    const rows = [{ title: 'Khách sạn Hoàng Sơn (Nha Trang, Việt Nam) - Đặt phòng', link: PAGE('hoang-son-hotel', 'nha-trang'), snippet: '' }]
    expect(verifiedAgodaPage(rows, hotel)).toContain('/hoang-son-hotel/hotel/nha-trang-vn.html')
  })
  it('refuses the same name in another town', () => {
    const rows = [{ title: 'Khách sạn Hoàng Sơn (Hà Giang, Việt Nam)', link: PAGE('hoang-son-hotel', 'ha-giang'), snippet: '' }]
    expect(verifiedAgodaPage(rows, hotel)).toBeNull()
  })
  it('refuses a page that names the town but only part of the hotel', () => {
    const rows = [{ title: 'Khách sạn Sơn (Nha Trang, Việt Nam)', link: PAGE('son-hotel', 'nha-trang'), snippet: '' }]
    expect(verifiedAgodaPage(rows, hotel)).toBeNull()
  })
  it('refuses when two different pages pass (a chain\'s branches are not told apart)', () => {
    const rows = [
      { title: 'Khách sạn Hoàng Sơn Nha Trang A', link: PAGE('hoang-son-a', 'nha-trang'), snippet: '' },
      { title: 'Khách sạn Hoàng Sơn Nha Trang B', link: PAGE('hoang-son-b', 'nha-trang'), snippet: '' },
    ]
    expect(verifiedAgodaPage(rows, hotel)).toBeNull()
  })
  it('refuses a generic name and a hotel with no address to check against', () => {
    const rows = [{ title: 'Khách sạn Nha Trang', link: PAGE('khach-san', 'nha-trang'), snippet: '' }]
    expect(verifiedAgodaPage(rows, { name: 'Khách sạn', address: hotel.address })).toBeNull()
    expect(verifiedAgodaPage([{ title: 'Khách sạn Hoàng Sơn Nha Trang', link: PAGE('hoang-son-hotel', 'nha-trang'), snippet: '' }], { name: hotel.name })).toBeNull()
  })
  it('works for other towns and names (Tam Đảo hill town, Phú Quốc island)', () => {
    const a = { name: 'Tam Dao Wind Hotel', address: 'Thị trấn Tam Đảo, Tam Đảo, Vĩnh Phúc' }
    const b = { name: 'Sunset Sanato Resort', address: 'Bãi Trường, Dương Đông, Phú Quốc, Kiên Giang' }
    expect(verifiedAgodaPage([{ title: 'Tam Dao Wind Hotel (Tam Đảo)', link: PAGE('tam-dao-wind', 'tam-dao'), snippet: '' }], a)).not.toBeNull()
    expect(verifiedAgodaPage([{ title: 'Sunset Sanato Resort, Phú Quốc', link: PAGE('sunset-sanato', 'phu-quoc-island'), snippet: '' }], b)).not.toBeNull()
    expect(verifiedAgodaPage([{ title: 'Sunset Sanato Resort, Vũng Tàu', link: PAGE('sunset-sanato-vt', 'vung-tau'), snippet: '' }], b)).toBeNull()
  })
})

describe('resolveAgodaHotelPage', () => {
  const hotel = { name: 'Muong Thanh Grand', address: '60 Lê Duẩn, Hải Châu, Đà Nẵng' }
  it('searches the site by the head name and returns the proven page', async () => {
    let q = ''
    const url = await resolveAgodaHotelPage(hotel, async query => { q = query; return [{ title: 'Muong Thanh Grand Da Nang Hotel (Hải Châu, Đà Nẵng)', link: PAGE('muong-thanh-grand', 'da-nang'), snippet: '' }] })
    expect(q).toBe('site:agoda.com "Muong Thanh Grand"')
    expect(url).toContain('/muong-thanh-grand/hotel/da-nang-vn.html')
  })
  it('a failing or slow search is null, never an error', async () => {
    expect(await resolveAgodaHotelPage(hotel, async () => { throw new Error('boom') })).toBeNull()
    expect(await resolveAgodaHotelPage(hotel, () => new Promise(() => {}), 30)).toBeNull()
    expect(await resolveAgodaHotelPage(hotel, async () => null)).toBeNull()
  })
})
