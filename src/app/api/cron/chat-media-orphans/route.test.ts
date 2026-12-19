import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest'

// GET /api/cron/chat-media-orphans: the nightly sweep of chat pictures that were uploaded and never saved with a message. Cron secret required; DRY RUN unless CHAT_MEDIA_SWEEP_DELETE=true.
const h = vi.hoisted(() => ({ authorized: true, calls: [] as Array<{ dryRun?: boolean }>, throwError: false }))
vi.mock('@/lib/security/cronAuth', () => ({ isAuthorizedCronRequest: () => h.authorized }))
vi.mock('@/lib/supabase/admin', () => ({ createAdminClient: () => ({}) }))
vi.mock('@/lib/chat/aiMediaSweep', () => ({
  sweepOrphanAiMedia: async (_db: unknown, opts: { dryRun?: boolean }) => { h.calls.push(opts); if (h.throwError) throw new Error('boom'); return { checked: 3, orphans: 2, removed: opts.dryRun ? 0 : 2, unreadable: 0, dryRun: !!opts.dryRun } },
}))
import { GET } from './route'
const call = () => GET(new Request('https://www.tappyai.com/api/cron/chat-media-orphans'))

describe('GET /api/cron/chat-media-orphans', () => {
  const prev = process.env.CHAT_MEDIA_SWEEP_DELETE
  beforeEach(() => { h.authorized = true; h.calls = []; h.throwError = false; delete process.env.CHAT_MEDIA_SWEEP_DELETE })
  afterEach(() => { if (prev === undefined) delete process.env.CHAT_MEDIA_SWEEP_DELETE; else process.env.CHAT_MEDIA_SWEEP_DELETE = prev })

  it('401 without the cron secret, and nothing runs', async () => {
    h.authorized = false
    expect((await call()).status).toBe(401)
    expect(h.calls).toEqual([])
  })
  it('is a DRY RUN by default: it reports and removes nothing', async () => {
    const body = await (await call()).json()
    expect(h.calls[0]!.dryRun).toBe(true)
    expect(body).toMatchObject({ ok: true, dryRun: true, orphans: 2, removed: 0 })
  })
  it('deletes only when CHAT_MEDIA_SWEEP_DELETE is exactly "true"', async () => {
    process.env.CHAT_MEDIA_SWEEP_DELETE = '1'
    await call()
    expect(h.calls[0]!.dryRun).toBe(true)
    process.env.CHAT_MEDIA_SWEEP_DELETE = 'true'
    const body = await (await call()).json()
    expect(h.calls[1]!.dryRun).toBe(false)
    expect(body).toMatchObject({ dryRun: false, removed: 2 })
  })
  it('a failure is a 500 with no object names', async () => {
    h.throwError = true
    const res = await call()
    expect(res.status).toBe(500)
    expect(JSON.stringify(await res.json())).not.toContain('ai/')
  })
})
