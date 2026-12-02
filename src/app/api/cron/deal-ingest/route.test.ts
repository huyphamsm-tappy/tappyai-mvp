import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest'
import { DEAL_SOURCES } from '@/lib/deals/accesstradeOffers'

const SOURCES = DEAL_SOURCES.length // the importer's own request is sent once per source (Lazada, Vexere, Shopee)

// The daily Accesstrade importer: cron secret required, key required, a bad fetch or an empty result leaves the page as it is, old importer rows go only after the new ones are in.
const h = vi.hoisted(() => ({
  authorized: true,
  calls: [] as string[],
  inserted: [] as unknown[],
  insertError: null as null | { message: string },
  oldRows: [{ id: 'old1', partner_slug: 'lazada-at-gone' }] as Array<{ id: string; partner_slug: string }>,
  likePattern: '' as string,
  upsertOpts: null as null | { onConflict?: string },
  deleted: [] as string[],
  diag: [] as Array<Record<string, unknown>>,
  diagThrows: false,
}))
vi.mock('@/lib/security/cronAuth', () => ({ isAuthorizedCronRequest: () => h.authorized }))
vi.mock('@/lib/supabase/admin', () => ({
  createAdminClient: () => ({
    from: (table: string) => table === 'cron_diagnostics' ? ({
      insert: async (row: Record<string, unknown>) => { if (h.diagThrows) throw new Error('relation "cron_diagnostics" does not exist'); h.diag.push(row); return { error: null } },
      delete: () => ({ lt: async () => ({ error: null }) }),
    }) : ({
      // the table has a UNIQUE index on partner_slug (idx_partner_deals_slug): a plain insert of a slug that exists fails, so the importer must upsert on it
      select: () => ({ like: (_col: string, pattern: string) => ({ eq: async () => { h.calls.push('select-old'); h.likePattern = pattern; return { data: h.oldRows.filter(r => r.partner_slug.startsWith(pattern.replace('%', ''))), error: null } } }) }),
      insert: () => ({ select: async () => { h.calls.push('plain-insert'); return { data: null, error: { message: 'duplicate key value violates unique constraint "idx_partner_deals_slug"' } } } }),
      upsert: (rows: unknown[], opts: { onConflict?: string }) => ({ select: async () => { h.calls.push('insert'); h.upsertOpts = opts; h.inserted.push(...rows); return h.insertError ? { data: null, error: h.insertError } : { data: rows.map((_, i) => ({ id: `n${i}` })), error: null } } }),
      delete: () => ({ in: async (_c: string, ids: string[]) => { h.calls.push('delete-old'); h.deleted.push(...ids); return { error: null } } }),
    }),
  }),
}))
import { GET } from './route'

const goodOffer = { id: 'a1', name: 'Giảm 10%', aff_link: 'https://go.isclix.com/deep_link/1?url=https%3A%2F%2Fwww.lazada.vn%2F', end_time: '2099-01-01', coupons: [{ coupon_code: 'X1', coupon_desc: 'Giảm 10%' }] }
const call = () => GET(new Request('https://www.tappyai.com/api/cron/deal-ingest'))

describe('GET /api/cron/deal-ingest', () => {
  const prevKey = process.env.ACCESSTRADE_API_KEY
  beforeEach(() => { h.authorized = true; h.calls = []; h.inserted = []; h.insertError = null; h.oldRows = [{ id: 'old1', partner_slug: 'lazada-at-gone' }]; h.deleted = []; h.likePattern = ''; h.upsertOpts = null; process.env.ACCESSTRADE_API_KEY = 'test-key' })
  afterEach(() => { vi.unstubAllGlobals(); if (prevKey === undefined) delete process.env.ACCESSTRADE_API_KEY; else process.env.ACCESSTRADE_API_KEY = prevKey })

  it('401 without the cron secret, 503 without the key; nothing is fetched or written', async () => {
    const f = vi.fn(); vi.stubGlobal('fetch', f)
    h.authorized = false
    expect((await call()).status).toBe(401)
    h.authorized = true; delete process.env.ACCESSTRADE_API_KEY
    expect((await call()).status).toBe(503)
    expect(f).not.toHaveBeenCalled(); expect(h.calls).toEqual([])
  })

  it('sends the token header, writes the valid offers, and deletes the previous importer rows only AFTER inserting the new ones', async () => {
    const f = vi.fn(async () => new Response(JSON.stringify({ data: [goodOffer] }), { status: 200 })); vi.stubGlobal('fetch', f)
    const body = await (await call()).json()
    expect(body.ok).toBe(true)
    const [url, init] = f.mock.calls[0] as unknown as [string, RequestInit]
    expect(url).toContain('offers_informations')
    expect(url).toContain('domain=lazada.vn')
    expect((init.headers as Record<string, string>).Authorization).toBe('Token test-key')
    expect(h.inserted.length).toBeGreaterThan(0)
    expect(h.calls.indexOf('insert')).toBeLessThan(h.calls.indexOf('delete-old'))
    expect(JSON.stringify(body)).not.toContain('test-key')
  })

  it('every row has its OWN slug (partner_slug is unique in the table: 29/11/2026 Shopee kept 4 offers and wrote 0 on a duplicate key), upserts on it, and keeps old rows whose slug was written again', async () => {
    h.oldRows = [{ id: 'o-same', partner_slug: 'lazada-at-a1' }, { id: 'o-gone', partner_slug: 'lazada-at-zzz' }]
    vi.stubGlobal('fetch', vi.fn(async () => new Response(JSON.stringify({ data: [goodOffer, { ...goodOffer, id: 'B 2/x' }] }), { status: 200 })))
    await call()
    const lazada = (h.inserted as Array<{ partner_slug: string; partner_name: string }>).filter(r => r.partner_name === 'Lazada')
    expect(lazada.map(r => r.partner_slug).sort()).toEqual(['lazada-at-a1', 'lazada-at-b-2-x'])
    for (const r of lazada) expect(r.partner_slug).toMatch(/^[a-z0-9][a-z0-9-]*$/)
    expect(h.upsertOpts).toEqual({ onConflict: 'partner_slug' })
    expect(h.likePattern).toMatch(/^(lazada|vexere|shopee)-at-%$/)
    expect(h.deleted).toContain('o-gone')
    expect(h.deleted).not.toContain('o-same')
    expect(h.calls).not.toContain('plain-insert')
  })

  it('a failed fetch or an answer with no valid offer leaves the page as it is (nothing inserted, nothing deleted)', async () => {
    vi.stubGlobal('fetch', vi.fn(async () => new Response('nope', { status: 500 })))
    expect((await (await call()).json()).outcomes.every((o: { skipped?: string }) => o.skipped === 'fetch_failed')).toBe(true)
    vi.stubGlobal('fetch', vi.fn(async () => new Response(JSON.stringify({ data: [{ id: 'z', aff_link: 'https://evil.example/x' }] }), { status: 200 })))
    expect((await (await call()).json()).outcomes.every((o: { skipped?: string }) => o.skipped === 'no_valid_offers')).toBe(true)
    expect(h.calls).toEqual([])
  })

  it('a 429 is retried once and then used (Accesstrade rate-limits quick successive calls); an empty answer logs its shape', async () => {
    let n = 0
    const f = vi.fn(async () => (++n === 1 ? new Response('slow down', { status: 429 }) : new Response(JSON.stringify({ data: [goodOffer] }), { status: 200 })))
    vi.stubGlobal('fetch', f)
    const body = await (await call()).json()
    expect(f.mock.calls.length).toBeGreaterThanOrEqual(2)
    expect(body.outcomes[0]).toMatchObject({ partner: 'lazada', written: 1 })

    const warn = vi.spyOn(console, 'warn').mockImplementation(() => {})
    vi.stubGlobal('fetch', vi.fn(async () => new Response(JSON.stringify({ data: [] }), { status: 200 })))
    await call()
    expect(warn.mock.calls.some(c => String(c[0]).includes('tappyai_deal_ingest_empty'))).toBe(true)
  })

  it('keeps the shape of an empty answer in cron_diagnostics (the Vercel log lives about an hour), without the key, a code or a full link', async () => {
    h.diag = []; h.diagThrows = false
    vi.spyOn(console, 'warn').mockImplementation(() => {})
    const odd = { id: 'q1', name: 'Voucher', aff_link: 'https://pub.example-affiliate.vn/deep/1?secret=ZZZ', coupons: [{ coupon_code: 'SECRETCODE' }], end_time: '2099-01-01' }
    vi.stubGlobal('fetch', vi.fn(async () => new Response(JSON.stringify({ data: [odd] }), { status: 200 })))
    await call()
    const row = h.diag.find(r => r.partner === 'lazada')
    expect(row).toMatchObject({ job: 'deal-ingest', kind: 'no_valid_offers' })
    const text = JSON.stringify(row)
    expect(text).toContain('link_host')
    expect(text).toContain('pub.example-affiliate.vn')
    expect(text).not.toContain('test-key'); expect(text).not.toContain('SECRETCODE'); expect(text).not.toContain('ZZZ')
    // the answer held an offer (only a refused one): the reasons already explain it, so nothing is probed
    expect(h.diag.some(r => r.kind === 'empty_probe')).toBe(false)
  })

  it('records the HTTP status of a failed fetch', async () => {
    h.diag = []; h.diagThrows = false
    vi.spyOn(console, 'warn').mockImplementation(() => {})
    vi.stubGlobal('fetch', vi.fn(async () => new Response('forbidden', { status: 403 })))
    await call()
    expect(h.diag.find(r => r.partner === 'lazada')).toMatchObject({ kind: 'fetch_failed', detail: { status: 403 } })
  })

  it('a missing diagnostics table never breaks the import', async () => {
    h.diag = []; h.diagThrows = true
    vi.spyOn(console, 'warn').mockImplementation(() => {})
    vi.stubGlobal('fetch', vi.fn(async () => new Response(JSON.stringify({ data: [goodOffer] }), { status: 200 })))
    const res = await call()
    expect(res.status).toBe(200)
    expect(h.inserted.length).toBeGreaterThan(0)
    vi.stubGlobal('fetch', vi.fn(async () => new Response(JSON.stringify({ data: [] }), { status: 200 })))
    expect((await call()).status).toBe(200)
    h.diagThrows = false
  })

  describe('an EMPTY answer is explained by probes (diagnostics only)', () => {
    const merchantRow = { id: 'm1', merchant: 'lazada', domain: 'lazada.vn', name: 'SECRET NAME', aff_link: 'https://go.isclix.com/deep_link/1?c=SECRETLINK', coupons: [{ coupon_code: 'SECRETCODE' }], end_time: '2099-01-01' }
    const byUrl = (url: string): unknown => {
      const q = new URL(url).searchParams
      if (q.get('domain') && q.get('status') === '1') return { data: [] }                       // the importer's own request: empty
      if (q.get('merchant') === 'lazada') return { data: [merchantRow] }                         // the same merchant by name: found
      if (!q.get('domain') && !q.get('merchant') && q.get('status') === '1') return { data: [merchantRow, { id: 'x', merchant: 'tiki', domain: 'tiki.vn' }] }
      return { data: [] }
    }

    it('records, per partner and once for the whole run, which variant of the request finds offers: shapes, merchants and domains only', async () => {
      h.diag = []; h.diagThrows = false
      vi.spyOn(console, 'warn').mockImplementation(() => {})
      const f = vi.fn(async (url: string) => new Response(JSON.stringify(byUrl(url)), { status: 200 })); vi.stubGlobal('fetch', f)
      await call()
      const lazada = h.diag.find(r => r.partner === 'lazada' && r.kind === 'empty_probe') as { detail: { variants: Array<Record<string, unknown>> } } | undefined
      expect(lazada).toBeDefined()
      expect(lazada!.detail.variants.map(v => v.variant)).toEqual(['domain_any_status', 'merchant_active'])
      expect(lazada!.detail.variants[1]).toMatchObject({ http: 200, offers: 1, merchants: ['lazada'], domains: ['lazada.vn'] })
      const all = h.diag.find(r => r.partner === 'all' && r.kind === 'empty_probe') as { detail: { variants: Array<Record<string, unknown>> } } | undefined
      expect(all!.detail.variants[0]).toMatchObject({ variant: 'all_active', offers: 2, merchants: ['lazada', 'tiki'] })
      const text = JSON.stringify(h.diag)
      for (const leak of ['test-key', 'SECRET NAME', 'SECRETLINK', 'SECRETCODE']) expect(text).not.toContain(leak)
      // the importer's own request per source + two probes per partner + one all-active probe
      expect(f.mock.calls.length).toBe(SOURCES + 2 * SOURCES + 1)
    })

    it('a probe NEVER changes the page: offers a probe finds are not written, and nothing is deleted', async () => {
      h.diag = []; h.diagThrows = false; h.calls = []; h.inserted = []
      vi.spyOn(console, 'warn').mockImplementation(() => {})
      vi.stubGlobal('fetch', vi.fn(async (url: string) => new Response(JSON.stringify(byUrl(url)), { status: 200 })))
      const body = await (await call()).json()
      expect(h.inserted).toEqual([]); expect(h.calls).toEqual([])
      expect(body.outcomes.every((o: { skipped?: string; written: number }) => o.skipped === 'no_valid_offers' && o.written === 0)).toBe(true)
    })

    it('no probe at all when the importer found valid offers', async () => {
      h.diag = []; h.diagThrows = false
      const f = vi.fn(async () => new Response(JSON.stringify({ data: [goodOffer] }), { status: 200 })); vi.stubGlobal('fetch', f)
      await call()
      expect(f.mock.calls.length).toBe(SOURCES)
      expect(h.diag.some(r => r.kind === 'empty_probe')).toBe(false)
    })

    it('a probe that fails (HTTP 500, or a network error) is recorded and never breaks the import', async () => {
      h.diag = []; h.diagThrows = false
      vi.spyOn(console, 'warn').mockImplementation(() => {})
      const f = vi.fn(async (url: string) => {
        const q = new URL(url).searchParams
        if (q.get('domain') && q.get('status') === '1') return new Response(JSON.stringify({ data: [] }), { status: 200 })
        if (q.get('merchant')) throw new Error('network down')
        return new Response('boom', { status: 500 })
      }); vi.stubGlobal('fetch', f)
      const res = await call()
      expect(res.status).toBe(200)
      const lazada = h.diag.find(r => r.partner === 'lazada' && r.kind === 'empty_probe') as { detail: { variants: Array<Record<string, unknown>> } }
      expect(lazada.detail.variants[0]).toMatchObject({ variant: 'domain_any_status', http: 500 })
      expect(lazada.detail.variants[1]).toMatchObject({ variant: 'merchant_active', error: 'Error' })
    })
  })

  it('a failed insert deletes nothing', async () => {
    h.insertError = { message: 'boom' }
    vi.stubGlobal('fetch', vi.fn(async () => new Response(JSON.stringify({ data: [goodOffer] }), { status: 200 })))
    vi.spyOn(console, 'error').mockImplementation(() => {})
    await call()
    expect(h.calls).not.toContain('delete-old')
  })
})
