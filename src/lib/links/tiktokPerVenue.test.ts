import { describe, expect, it, vi } from 'vitest'
import { enrichWithTikTok, enrichWithYouTube } from './tiktokEnrichment'
import { CLIP_FOUND_TTL_SECONDS, CLIP_MISS_TTL_SECONDS, clipCacheKey, type ClipCache, type ClipLookup } from './venueClipCache'

function memoryCache(seed: Record<string, ClipLookup> = {}) {
  const store = new Map<string, ClipLookup>(Object.entries(seed))
  const sets: Array<[string, string | null]> = []
  const cache: ClipCache = {
    async get(_p, name) { return store.get(name) },
    async set(_p, name, _a, url) { store.set(name, url); sets.push([name, url]) },
  }
  return { cache, sets, store }
}

const ADDR = '12 Lý Thường Kiệt, Phường 7, Quận Gò Vấp, TP. Hồ Chí Minh'
const clip = (id: string, title: string, snippet = '') => ({ title, snippet, link: `https://www.tiktok.com/@u/video/${id}` })

describe('TikTok review per venue, kept in the shared store', () => {
  it('searches each venue on its own and stores the verified clip', async () => {
    const { cache, sets } = memoryCache()
    const search = vi.fn(async (q: string) => (q.includes('Hải Sản Tư Béo') ? [clip('111', 'Review Hải Sản Tư Béo Gò Vấp ngon')] : []))
    const r = await enrichWithTikTok(['Hải Sản Tư Béo', 'Quán Không Có Clip'], 'Gò Vấp TP.HCM', search, { cache, addresses: new Map([['Hải Sản Tư Béo', ADDR]]) })
    expect(search).toHaveBeenCalledTimes(2)
    expect(search.mock.calls.every(([q]) => (q.match(/ OR /g) ?? []).length === 0)).toBe(true)
    expect(r.perPlace.get('Hải Sản Tư Béo')).toBe('https://www.tiktok.com/@u/video/111')
    expect(r.perPlace.has('Quán Không Có Clip')).toBe(false)
    expect(sets).toContainEqual(['Hải Sản Tư Béo', 'https://www.tiktok.com/@u/video/111'])
    expect(sets).toContainEqual(['Quán Không Có Clip', null])
  })

  it('does not search again for a venue the store already knows (a link or a recent "none")', async () => {
    const { cache } = memoryCache({ 'Hải Sản Tư Béo': 'https://www.tiktok.com/@u/video/111', 'Quán Không Có Clip': null })
    const search = vi.fn(async () => [])
    const r = await enrichWithTikTok(['Hải Sản Tư Béo', 'Quán Không Có Clip'], 'Gò Vấp', search, { cache })
    expect(search).not.toHaveBeenCalled()
    expect(r.searched).toBe(false)
    expect(r.perPlace.get('Hải Sản Tư Béo')).toBe('https://www.tiktok.com/@u/video/111')
  })

  it('a stored value that is not a clip link of this platform is ignored and searched again', async () => {
    const { cache } = memoryCache({ 'Hải Sản Tư Béo': 'https://example.com/evil' })
    const search = vi.fn(async () => [])
    await enrichWithTikTok(['Hải Sản Tư Béo'], 'Gò Vấp', search, { cache })
    expect(search).toHaveBeenCalledTimes(1)
  })

  it('stores nothing when the search itself failed', async () => {
    const { cache, sets } = memoryCache()
    const r = await enrichWithTikTok(['Hải Sản Tư Béo'], 'Gò Vấp', async () => null, { cache })
    expect(sets).toEqual([])
    expect(r.perPlace.size).toBe(0)
  })

  it('does not accept a clip about the same name in another city', async () => {
    const { cache } = memoryCache()
    const search = async () => [clip('222', 'Hải Sản Tư Béo Hà Nội review')]
    const r = await enrichWithTikTok(['Hải Sản Tư Béo'], 'Gò Vấp TP.HCM', search, { cache, addresses: new Map([['Hải Sản Tư Béo', ADDR]]) })
    expect(r.perPlace.size).toBe(0)
  })

  it('one clip is never two venues', async () => {
    const { cache } = memoryCache()
    const search = async () => [clip('333', 'Bún Bò Hoàng Anh và Bún Bò Hoàng Ngọc review')]
    const r = await enrichWithTikTok(['Bún Bò Hoàng Anh', 'Bún Bò Hoàng Ngọc'], 'Gò Vấp', search, { cache })
    expect(new Set(r.perPlace.values()).size).toBe(r.perPlace.size)
  })
})

describe('YouTube review per venue (same store, own keys)', () => {
  const yt = (id: string, title: string) => ({ title, snippet: '', link: `https://www.youtube.com/watch?v=${id}abcdef` })
  it('searches site:youtube.com per venue and keeps only a real video', async () => {
    const { cache, sets } = memoryCache()
    const queries: string[] = []
    const search = async (q: string) => {
      queries.push(q)
      return [
        { title: 'Kênh ẩm thực', snippet: '', link: 'https://www.youtube.com/@kenh' },
        { title: 'Review Hải Sản Tư Béo Gò Vấp', snippet: '', link: 'https://www.youtube.com/results?search_query=x' },
        yt('AAA', 'Review Hải Sản Tư Béo Gò Vấp ngon'),
      ]
    }
    const r = await enrichWithYouTube(['Hải Sản Tư Béo'], 'Gò Vấp TP.HCM', search, { cache, addresses: new Map([['Hải Sản Tư Béo', ADDR]]) })
    expect(queries[0]).toContain('site:youtube.com')
    expect(r.perPlace.get('Hải Sản Tư Béo')).toBe('https://www.youtube.com/watch?v=AAAabcdef')
    expect(sets).toEqual([['Hải Sản Tư Béo', 'https://www.youtube.com/watch?v=AAAabcdef']])
  })
  it('a TikTok-only result is not a YouTube clip', async () => {
    const { cache } = memoryCache()
    const r = await enrichWithYouTube(['Hải Sản Tư Béo'], 'Gò Vấp', async () => [clip('9', 'Hải Sản Tư Béo Gò Vấp')], { cache })
    expect(r.perPlace.size).toBe(0)
  })
})

describe('venue clip store keys and lifetimes', () => {
  it('is 30 days when found, 3 days when nothing was verified', () => {
    expect(CLIP_FOUND_TTL_SECONDS).toBe(30 * 86_400)
    expect(CLIP_MISS_TTL_SECONDS).toBe(3 * 86_400)
  })
  it('one venue = one key, whatever the spacing or case; the name is never in the key', () => {
    const a = clipCacheKey('tiktok', 'Hải  Sản Tư Béo', ADDR, { NODE_ENV: 'test' })
    expect(clipCacheKey('tiktok', 'hải sản tư béo', ` ${ADDR} `, { NODE_ENV: 'test' })).toBe(a)
    expect(clipCacheKey('youtube', 'Hải Sản Tư Béo', ADDR, { NODE_ENV: 'test' })).not.toBe(a)
    expect(a.toLowerCase()).not.toContain('tư')
  })
})
