/**
 * security-audit L6 — scheduler routes check CRON_SECRET in constant time, in one place.
 */
import { describe, it, expect, vi } from 'vitest'
import fs from 'node:fs'
import path from 'node:path'
import { isAuthorizedCronRequest } from './cronAuth'

const tse = vi.hoisted(() => ({ calls: [] as Array<[Buffer, Buffer]> }))
vi.mock('node:crypto', async (importOriginal) => {
  const real = await importOriginal<typeof import('node:crypto')>()
  const timingSafeEqual = (a: Buffer, b: Buffer) => {
    tse.calls.push([a, b])
    return real.timingSafeEqual(a, b)
  }
  return { ...real, default: { ...real, timingSafeEqual }, timingSafeEqual }
})

const withAuth = (value: string | null) => ({ headers: { get: (n: string) => (n.toLowerCase() === 'authorization' ? value : null) } })
const ENV = { CRON_SECRET: 's3cr3t-value-for-tests' }

describe('isAuthorizedCronRequest', () => {
  it('accepts exactly "Bearer <CRON_SECRET>"', () => {
    expect(isAuthorizedCronRequest(withAuth(`Bearer ${ENV.CRON_SECRET}`), ENV)).toBe(true)
  })

  it('rejects everything else', () => {
    for (const h of [null, '', ENV.CRON_SECRET, `bearer ${ENV.CRON_SECRET}`, `Bearer ${ENV.CRON_SECRET} `,
      `Bearer ${ENV.CRON_SECRET}x`, `Bearer ${ENV.CRON_SECRET.slice(0, -1)}`, 'Bearer ', `Basic ${ENV.CRON_SECRET}`]) {
      expect(isAuthorizedCronRequest(withAuth(h), ENV), String(h)).toBe(false)
    }
  })

  it('fails closed without a configured secret — "Bearer undefined" included', () => {
    for (const env of [{}, { CRON_SECRET: '' }]) {
      expect(isAuthorizedCronRequest(withAuth('Bearer undefined'), env)).toBe(false)
      expect(isAuthorizedCronRequest(withAuth('Bearer '), env)).toBe(false)
    }
  })

  it('compares in constant time: timingSafeEqual on equal-length digests', () => {
    tse.calls.length = 0
    isAuthorizedCronRequest(withAuth('Bearer short'), ENV)
    isAuthorizedCronRequest(withAuth(`Bearer ${'x'.repeat(500)}`), ENV)
    expect(tse.calls).toHaveLength(2)
    for (const [a, b] of tse.calls) expect(a.length).toBe(b.length)
  })
})

describe('guard — every scheduler route uses it', () => {
  const routes = [
    ...fs.readdirSync('src/app/api/cron').map((d) => path.join('src/app/api/cron', d, 'route.ts')).filter((f) => fs.existsSync(f)),
    'src/app/api/notifications/backfill/route.ts',
  ]

  it('covers all 19 cron routes and the notifications backfill', () => {
    // 15 since the R21 click-attributions-sweep cron (rc, 2026-09-29) — added after L6 was written.
    // 17 since the two moderation crons (moderation-digest, moderation-snapshot-purge; 02/10, flagged, not scheduled)
    // 18 since subscriptions-expire (P7 subscriptions; flagged, not scheduled)
    // 19 since business-order-expiry (Tappy Business e0f48b3, 21/10; not scheduled — owner 30/10: "fix hết", mục D)
    // 20 cron routes since chat-media-retention (Messenger picture retention, 04/11/2026; scheduled in vercel.json). Each one is checked by the it.each below.
    // 21 cron routes since video-source-cleanup (Explore video part 3, 05/11/2026; scheduled in vercel.json).
    // 23 cron routes since video-reconcile (Explore video part 4, 05/11/2026; scheduled in vercel.json).
    // 24 cron routes since video-takedown (Explore video publishing, 05/11/2026; scheduled in vercel.json).
    // 25 with cron/mcp-jobs (MCP Gateway job worker trigger, 12/11/2026): flag-gated, cron-secret guarded, NOT scheduled in vercel.json.
    // 26 with cron/scam-shield-sync (Scam Shield weekly knowledge sync, 18/11/2026): cron-secret guarded (checked by the it.each below), scheduled weekly in vercel.json.
    // 27 with cron/tvi-maintain (TVI promotion + coverage report, 20/11/2026): flag-gated (TVI_MAINTAIN), cron-secret guarded, NOT scheduled in vercel.json.
    // 28 with cron/tvi-ingest (TVI official-content ingestion, 20/11/2026): flag-gated (TVI_INGEST), cron-secret guarded, NOT scheduled in vercel.json, curated list empty.
    // 29 with cron/takedown-clock (watch on the legal clock of authority takedown requests, 25/11/2026): flag-gated (MODERATION_ADMIN_ENABLED), cron-secret guarded (checked by the it.each below), scheduled four times a day in vercel.json.
    // 30 with cron/deal-ingest (Accesstrade promotions for Lazada and Vexere -> partner_deals, 26/11/2026): cron-secret guarded (checked by the it.each below), scheduled daily in vercel.json.
    // 31 with cron/chat-media-orphans (pictures of chats with Tappy uploaded and never saved, 1/12/2026): cron-secret guarded (checked by the it.each below), dry-run unless CHAT_MEDIA_SWEEP_DELETE=true, scheduled daily.
    expect(routes.length).toBe(31)
  })

  it.each(routes)('%s', (file) => {
    const src = fs.readFileSync(file, 'utf8')
    expect(src).toMatch(/import \{ isAuthorizedCronRequest \} from '@\/lib\/security\/cronAuth'/)
    expect(src).toMatch(/if \(!isAuthorizedCronRequest\(req\)\)/)
    expect(src).not.toMatch(/process\.env\.CRON_SECRET/)
    expect(src).not.toMatch(/!==\s*`Bearer/)
  })
})
