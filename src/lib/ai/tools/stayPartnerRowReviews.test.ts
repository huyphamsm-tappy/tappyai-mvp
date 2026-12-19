import { describe, it, expect, vi } from 'vitest'
import { attachCommerceLinks } from './commerce'
import { reviewActionsForPlace, isYouTubeVideoUrl } from '@/lib/ai/consultative/reviewAction'
import { buildActions } from '@/lib/recommendation/actions'

const NOW = new Date('2026-12-06T03:00:00Z')
type Row = Record<string, unknown>
const noSearch = vi.fn(async () => [])
const ctx = (extra: Row = {}) => ({ enabled: true, now: NOW, search: noSearch, location: 'Đà Nẵng', ...extra }) as never
const names = (r: Row) => ((r.booking_links ?? []) as Array<{ name: string }>).map(l => l.name)

describe('06/12 owner: no generic "Agoda (trang chủ)" under an answer whose every hotel card has its own Agoda button', () => {
  it('undated stay, every card covered by the city results: the Agoda landing entry steps aside', async () => {
    const r: Row = { search_results: [], hotel_list: [{ name: 'Khách sạn A' }, { name: 'Khách sạn B' }] }
    await attachCommerceLinks('get_hotel_prices', r, ctx())
    for (const h of r.hotel_list as Row[]) expect(String(h.agoda_city_url)).toContain('city=16440')
    expect(names(r).some(n => /Agoda.*(trang chủ|home page)/i.test(n))).toBe(false)
  })

  it('a city Agoda has no id for: the cards have no button, so the landing entry stays as the only door', async () => {
    const r: Row = { search_results: [], hotel_list: [{ name: 'Khách sạn A' }] }
    await attachCommerceLinks('get_hotel_prices', r, ctx({ location: 'Thành phố không có thật xyz' }))
    expect((r.hotel_list as Row[])[0].agoda_city_url).toBeUndefined()
    expect(names(r).some(n => /Agoda/i.test(n))).toBe(true)
  })
})

describe('06/12 owner: a review button is a real clip or it is not shown', () => {
  it('TikTok: only a post URL; a search or section page is refused', () => {
    const base = { name: 'Quán X', has_tiktok_review: true }
    const ok = reviewActionsForPlace({ ...base, tiktok_review_url: 'https://www.tiktok.com/@user/video/7300000000000000001' })
    expect(ok.some(a => a.kind === 'tiktok_verified')).toBe(true)
    for (const bad of ['https://www.tiktok.com/search?q=quan+x', 'https://www.tiktok.com/discover', 'https://www.tiktok.com/tag/quanx']) {
      expect(reviewActionsForPlace({ ...base, tiktok_review_url: bad }).some(a => a.kind === 'tiktok_verified'), bad).toBe(false)
    }
  })

  it('YouTube: only a video link', () => {
    expect(isYouTubeVideoUrl('https://www.youtube.com/watch?v=dQw4w9WgXcQ')).toBe(true)
    expect(isYouTubeVideoUrl('https://youtu.be/dQw4w9WgXcQ')).toBe(true)
    expect(isYouTubeVideoUrl('https://www.youtube.com/shorts/abcdefghijk')).toBe(true)
    for (const bad of ['https://www.youtube.com/results?search_query=x', 'https://www.youtube.com/', 'https://www.youtube.com/@channel', 'http://www.youtube.com/watch?v=dQw4w9WgXcQ', 'https://evil.example/watch?v=dQw4w9WgXcQ', undefined]) {
      expect(isYouTubeVideoUrl(bad), String(bad)).toBe(false)
    }
  })

  it('a card with no real clip has no review action, in any domain', () => {
    for (const domain of ['food', 'travel', 'spa', 'entertainment', 'place']) {
      expect(buildActions({ name: 'Nơi Y', maps_link: 'https://maps.google.com/?cid=1' }, domain).some(a => a.kind === 'review'), domain).toBe(false)
    }
  })
})
