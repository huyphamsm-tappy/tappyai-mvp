// @vitest-environment node
import { describe, it, expect, vi, beforeEach } from 'vitest'

// 4/12/2026 (security audit, owner go-ahead): read-aloud is billed per character. A guest session costs nothing to create, so a guest is refused; a signed-in account has a per-day ceiling (100 calls)
// on top of the 30-per-minute window. The synthesis provider is a counting stub; nothing leaves the process.
const h = vi.hoisted(() => ({ user: null as Record<string, unknown> | null, synthesized: 0 }))
vi.mock('@/lib/auth/getRequestUser', () => ({ getRequestUser: async () => ({ user: h.user, supabase: {} }) }))
vi.mock('@/lib/observability', () => ({ flushPending: async () => {}, recordEvent: () => {}, recordTtsMetricsDelta: () => {} }))
vi.mock('@/lib/voice/tts/service', () => ({
  ttsMetricsSnapshot: () => ({}),
  getTtsProvider: () => ({ synthesize: async () => { h.synthesized++; return { audioBase64: 'AA==', mimeType: 'audio/mpeg', voiceName: 'v', cacheHit: false } } }),
}))
// The per-minute window is not what is under test here: it always admits.
vi.mock('@/lib/security/publicRateLimit', async (orig) => ({ ...(await orig<typeof import('@/lib/security/publicRateLimit')>()), publicRateLimit: async () => ({ ok: true, retryAfter: 0, scope: 'instance' }) }))

import { POST } from './route'

const req = () => new Request('http://localhost/api/voice/tts', { method: 'POST', headers: { 'content-type': 'application/json' }, body: JSON.stringify({ text: 'xin chào các bạn', language: 'vi' }) })

beforeEach(() => { h.synthesized = 0 })

describe('POST /api/voice/tts — guests and the daily ceiling', () => {
  it('refuses a guest (anonymous session) with 403 and synthesizes nothing', async () => {
    h.user = { id: 'guest-1', is_anonymous: true }
    const res = await POST(req() as never)
    expect(res.status).toBe(403)
    expect((await res.json()).error).toBe('account_required')
    expect(h.synthesized).toBe(0)
  })
  it('still 401 with no session at all', async () => {
    h.user = null
    expect((await POST(req() as never)).status).toBe(401)
  })
  it('a signed-in account gets 100 calls a day, the 101st is refused with 429 and synthesizes nothing', async () => {
    h.user = { id: 'account-daily-1', is_anonymous: false }
    for (let i = 0; i < 100; i++) expect((await POST(req() as never)).status).toBe(200)
    expect(h.synthesized).toBe(100)
    expect((await POST(req() as never)).status).toBe(429)
    expect(h.synthesized).toBe(100)
  })
  it('the ceiling is per account: another account is not affected', async () => {
    h.user = { id: 'account-daily-2', is_anonymous: false }
    expect((await POST(req() as never)).status).toBe(200)
  })
})
