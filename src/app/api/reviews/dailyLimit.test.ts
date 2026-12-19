// @vitest-environment node
import { describe, it, expect, vi } from 'vitest'

// 4/12/2026 (security audit): POST /api/reviews counts a caller's daily posts in the SHARED store (publicDailyRateLimit), not in a per-instance counter. Over the limit it answers 429 BEFORE any
// sign-in or database work, so a refused flood costs nothing.
const h = vi.hoisted(() => ({ ok: true, keys: [] as string[], limits: [] as number[], authCalls: 0 }))
vi.mock('@/lib/security/publicRateLimit', () => ({
  publicDailyRateLimit: async (key: string, limit: number) => { h.keys.push(key); h.limits.push(limit); return { ok: h.ok, retryAfter: 0, scope: 'distributed' } },
}))
vi.mock('@/lib/auth/getRequestUser', () => ({ getRequestUser: async () => { h.authCalls++; return { user: null, supabase: {} } } }))
vi.mock('@/lib/supabase/server', () => ({ createClient: () => ({}) }))
vi.mock('@/lib/supabase/admin', () => ({ createAdminClient: () => ({}) }))

import { POST } from './route'

const req = () => new Request('http://localhost/api/reviews', { method: 'POST', headers: { 'content-type': 'application/json', 'x-forwarded-for': '203.0.113.9' }, body: '{}' })

describe('POST /api/reviews daily limit', () => {
  it('over the limit → 429 rate_limit, and nothing else runs (no sign-in lookup)', async () => {
    h.ok = false; h.authCalls = 0
    const res = await POST(req() as never)
    expect(res.status).toBe(429)
    expect((await res.json()).error).toBe('rate_limit')
    expect(h.authCalls).toBe(0)
  })
  it('under the limit → the request goes on to the sign-in check (401 for no session)', async () => {
    h.ok = true; h.authCalls = 0
    const res = await POST(req() as never)
    expect(res.status).toBe(401)
    expect(h.authCalls).toBe(1)
    expect(h.keys.every(k => k.startsWith('reviews:'))).toBe(true)
    expect(h.limits.every(n => n > 0)).toBe(true)
  })
})
