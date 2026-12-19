import { describe, expect, it, vi } from 'vitest'
import { clipTextFromHtml, pageTextVerifies } from './clipPageVerify'
import { enrichWithTikTok } from './tiktokEnrichment'
import type { ClipCache, ClipLookup } from './venueClipCache'

const HCM_Q3 = '45 Kỳ Đồng, Phường 9, Quận 3, TP. Hồ Chí Minh'

describe('the clip page text must name the venue and its own area', () => {
  it('a clip about the same name in California is refused (a hashtag is not a place named)', () => {
    expect(pageTextVerifies('Thạch Chè Hiển Khánh ở Westminster, California #thachchehienkhanh #littlesaigon', 'Chè Hiển Khánh', HCM_Q3)).toBe(false)
  })
  it('a clip that names the venue and its district passes', () => {
    expect(pageTextVerifies('Chè Kỳ Đồng q3 #tomtomtop', 'Chè Kỳ Đồng', HCM_Q3)).toBe(true)
  })
  it('a clip that names the venue and its street passes', () => {
    expect(pageTextVerifies('Chè Hiển Khánh - 45 Kỳ Đồng, ngon nhất Sài Gòn', 'Chè Hiển Khánh', HCM_Q3)).toBe(true)
  })
  it('a strong name with its own city written in words passes', () => {
    expect(pageTextVerifies('Chè Hiển Khánh hơn 60 năm ở Sài Gòn - hương xưa còn giữ', 'Chè Hiển Khánh', HCM_Q3)).toBe(true)
  })
  it('a clip about another place in the same district is refused (the venue is not named)', () => {
    expect(pageTextVerifies('Quán ngon giấu tầng 7 chung cư ở Quận 3, ăn cơm tấm trong nhà dì', 'Cơm tấm 701', '35 Nguyễn Văn Tráng, Quận 3, TP.HCM')).toBe(false)
  })
  it('a clip that names the home city AND another city is a branch elsewhere: refused (real Sinh Từ description)', () => {
    expect(pageTextVerifies('Bún chả Sinh Từ, một thương hiệu bún chả nổi tiếng ở Hà Nội đã có mặt tại Vinh #bunchasinhtu #bunchahanoi #nghean', 'Bún chả Sinh Từ', '52 Lê Văn Hưu, Hai Bà Trưng, Hà Nội')).toBe(false)
  })
  it('a clip that names the street passes even when it also mentions another city', () => {
    expect(pageTextVerifies('Phở Sướng - 24B Trung Yên, Hoàn Kiếm, Hà Nội. Từ Sài Gòn ra là phải ăn', 'Phở Sướng', '24B Ngõ Trung Yên, Hoàn Kiếm, Hà Nội')).toBe(true)
  })
  it('a branch in another province is refused', () => {
    expect(pageTextVerifies('Bún chả Sinh Từ đã có mặt tại Vinh #nghean', 'Bún chả Sinh Từ', '12 Hàng Trống, Hoàn Kiếm, Hà Nội')).toBe(false)
  })
})

describe('reading the page text out of the HTML', () => {
  it('takes the TikTok desc and decodes it', () => {
    expect(clipTextFromHtml('..."desc":"Chè Kỳ Đồng q3 \\u0023tomtomtop","x":1')).toContain('Chè Kỳ Đồng q3')
  })
  it('takes the YouTube og:title and og:description', () => {
    const html = '<meta property="og:title" content="CH&Egrave; K&#7922; &#272;&#7890;NG"><meta property="og:description" content="Ch&#232; K&#7923; &#272;&#7891;ng Qu&#7853;n 3">'
    const t = clipTextFromHtml(html)
    expect(t).toContain('Quận 3')
  })
  it('a page with nothing readable gives null', () => {
    expect(clipTextFromHtml('<html></html>')).toBeNull()
  })
})

describe('the page reader says why a page was unreadable (host and outcome only)', () => {
  const run = async (res: unknown) => {
    const logs: string[] = []
    vi.spyOn(console, 'log').mockImplementation((s: string) => { logs.push(String(s)) })
    vi.stubGlobal('fetch', vi.fn(async () => { if (res instanceof Error) throw res; return res }))
    const { fetchClipPageText } = await import('./clipPageVerify')
    const out = await fetchClipPageText('https://www.tiktok.com/@u/video/1234567890123456789')
    vi.unstubAllGlobals(); vi.restoreAllMocks()
    return { out, log: logs.map(l => JSON.parse(l)).find(l => l.type === 'tappyai_clip_page') }
  }
  it('http error', async () => {
    const r = await run({ ok: false, status: 403, url: 'https://www.tiktok.com/x' })
    expect(r.out).toBeNull()
    expect(r.log).toMatchObject({ host: 'tiktok.com', outcome: 'http_error', status: 403 })
  })
  it('a page that loads but carries no description', async () => {
    const r = await run({ ok: true, status: 200, url: 'https://www.tiktok.com/x', arrayBuffer: async () => new TextEncoder().encode('<html>verify</html>').buffer })
    expect(r.log).toMatchObject({ outcome: 'no_text_in_page', status: 200 })
  })
  it('a redirect to another host is refused BEFORE any request is sent there', async () => {
    const logs: string[] = []
    vi.spyOn(console, 'log').mockImplementation((s: string) => { logs.push(String(s)) })
    const f = vi.fn(async () => ({ ok: false, status: 302, headers: new Headers({ location: 'http://169.254.169.254/latest' }) }))
    vi.stubGlobal('fetch', f)
    const { fetchClipPageText } = await import('./clipPageVerify')
    const out = await fetchClipPageText('https://www.tiktok.com/@u/video/1234567890123456789')
    vi.unstubAllGlobals(); vi.restoreAllMocks()
    expect(out).toBeNull()
    expect(f).toHaveBeenCalledTimes(1)
    expect(logs.join('')).toContain('redirected_away')
  })
  it('a redirect inside tiktok/youtube is followed', async () => {
    const f = vi.fn()
      .mockResolvedValueOnce({ ok: false, status: 301, headers: new Headers({ location: 'https://www.tiktok.com/@u/video/1234567890123456789' }) })
      .mockResolvedValueOnce({ ok: true, status: 200, headers: new Headers(), arrayBuffer: async () => new TextEncoder().encode('"desc":"Chè Kỳ Đồng q3"').buffer })
    vi.spyOn(console, 'log').mockImplementation(() => undefined)
    vi.stubGlobal('fetch', f)
    const { fetchClipPageText } = await import('./clipPageVerify')
    const out = await fetchClipPageText('https://vm.tiktok.com/abc')
    vi.unstubAllGlobals(); vi.restoreAllMocks()
    expect(out).toContain('Chè Kỳ Đồng')
    expect(f).toHaveBeenCalledTimes(2)
  })
  it('timeout', async () => {
    const e = new Error('t'); e.name = 'TimeoutError'
    expect((await run(e)).log).toMatchObject({ outcome: 'timeout' })
  })
  it('reads a title that sits far into a big page (YouTube: ~0.87 MB in)', async () => {
    const big = `${'x'.repeat(900_000)}<meta property="og:title" content="Phở SƯỚNG Phố Cổ Hà Nội">`
    const r = await run({ ok: true, status: 200, url: 'https://www.youtube.com/watch?v=abc', arrayBuffer: async () => new TextEncoder().encode(big).buffer })
    expect(r.out).toContain('Phố Cổ Hà Nội')
  })
  it('a read page logs no link and no text', async () => {
    const r = await run({ ok: true, status: 200, url: 'https://www.tiktok.com/x', arrayBuffer: async () => new TextEncoder().encode('"desc":"Chè Kỳ Đồng q3"').buffer })
    expect(r.out).toContain('Chè Kỳ Đồng')
    expect(JSON.stringify(r.log)).not.toContain('Kỳ Đồng')
    expect(JSON.stringify(r.log)).not.toContain('video/')
  })
})

describe('wired into the per-venue lookup', () => {
  const mem = () => {
    const store = new Map<string, ClipLookup>()
    const sets: Array<[string, string | null]> = []
    const cache: ClipCache = { async get(_p, n) { return store.get(n) }, async set(_p, n, _a, u) { sets.push([n, u]) } }
    return { cache, sets }
  }
  const clip = { title: 'Chè Hiển Khánh Kỳ Đồng review', snippet: '', link: 'https://www.tiktok.com/@u/video/1234567890123456789' }
  const addresses = new Map([['Chè Hiển Khánh', HCM_Q3]])

  it('refuses a candidate whose own page says it is elsewhere, and remembers the refusal', async () => {
    const { cache, sets } = mem()
    const r = await enrichWithTikTok(['Chè Hiển Khánh'], 'Quận 3 TP.HCM', async () => [clip], {
      cache, addresses, fetchText: async () => 'Thạch Chè Hiển Khánh ở Westminster, California',
    })
    expect(r.perPlace.size).toBe(0)
    expect(sets).toEqual([['Chè Hiển Khánh', null]])
  })
  it('keeps a candidate whose page text confirms it', async () => {
    const { cache } = mem()
    const r = await enrichWithTikTok(['Chè Hiển Khánh'], 'Quận 3 TP.HCM', async () => [clip], {
      cache, addresses, fetchText: async () => 'Chè Hiển Khánh - Kỳ Đồng Quận 3',
    })
    expect(r.perPlace.get('Chè Hiển Khánh')).toBe(clip.link)
  })
  it('an unreadable page keeps the snippet verdict', async () => {
    const { cache } = mem()
    const fetchText = vi.fn(async () => null)
    const r = await enrichWithTikTok(['Chè Hiển Khánh'], 'Quận 3 TP.HCM', async () => [clip], { cache, addresses, fetchText })
    expect(fetchText).toHaveBeenCalledTimes(1)
    expect(r.perPlace.get('Chè Hiển Khánh')).toBe(clip.link)
  })
  it('does not read any page when the venue has no address', async () => {
    const { cache } = mem()
    const fetchText = vi.fn(async () => 'anything')
    await enrichWithTikTok(['Chè Hiển Khánh'], 'Quận 3 TP.HCM', async () => [clip], { cache, fetchText })
    expect(fetchText).not.toHaveBeenCalled()
  })
})
