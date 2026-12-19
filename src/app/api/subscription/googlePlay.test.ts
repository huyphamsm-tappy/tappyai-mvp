import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

// Android request 29/11/2026: after POST /api/iap/google answers 200, the app reads GET /api/subscription to refresh its plan screen. A plan written by Google Play (source 'google_play') must show as
// isPro / plan / currentPeriodEnd, keep `source: "external"` (the iOS-compatible contract: "apple" only for the App Store), carry the raw grant in `entitlementSource`, and report pipUsed for the 7-day pack.
const h = vi.hoisted(() => ({
  state: {
    user: { id: 'u1', is_anonymous: false } as { id: string; is_anonymous?: boolean } | null,
    subRow: null as Record<string, unknown> | null,
    rpc: { data: false as unknown, error: null as unknown },
  },
}))
vi.mock('@/lib/auth/getRequestUser', () => ({
  getRequestUser: () => Promise.resolve({ user: h.state.user, supabase: { from: () => ({ select: () => ({ eq: () => ({ maybeSingle: async () => ({ data: h.state.subRow, error: null }) }) }) }) } }),
}))
vi.mock('@/lib/supabase/admin', () => ({ createAdminClient: () => ({ rpc: async () => h.state.rpc }) }))
vi.mock('@/lib/ai/quota/aiQuestionQuota', async (importOriginal) => {
  const actual = await importOriginal<typeof import('@/lib/ai/quota/aiQuestionQuota')>()
  return { ...actual, peekAiQuestionQuota: async () => ({ limit: 30, period: 'day', used: 0, remaining: 30 }) }
})
import { GET } from './route'

const FUTURE = new Date(Date.now() + 30 * 86_400_000).toISOString()
const get = async () => (await GET(new Request('https://t.test/api/subscription', { headers: { 'x-forwarded-for': '203.0.113.5' } }))).json()

beforeEach(() => { vi.stubEnv('SUBSCRIPTIONS_ENABLED', '1'); h.state.user = { id: 'u1', is_anonymous: false }; h.state.rpc = { data: false, error: null } })
afterEach(() => { vi.unstubAllEnvs() })

describe('GET /api/subscription reflects a plan Google Play wrote', () => {
  it.each(['pip', 'momo', 'coco', 'promax1m', 'promax3m'])('%s: isPro, the plan, the end, source "external" and the raw grant "google_play"', async (plan) => {
    h.state.subRow = { plan, status: 'active', current_period_end: FUTURE, source: 'google_play' }
    expect(await get()).toMatchObject({ isPro: true, plan, status: 'active', currentPeriodEnd: FUTURE, source: 'external', entitlementSource: 'google_play' })
  })
  it('a Google plan that is on hold, canceled or past its end is not Pro', async () => {
    for (const row of [{ status: 'past_due', current_period_end: FUTURE }, { status: 'canceled', current_period_end: FUTURE }, { status: 'active', current_period_end: new Date(Date.now() - 1000).toISOString() }]) {
      h.state.subRow = { plan: 'promax1m', source: 'google_play', ...row }
      expect(await get()).toMatchObject({ isPro: false, plan: 'free', source: null })
    }
  })
  it('pipUsed is what the database rule says (the ledger holds the Google pack), and an account that holds a Google Pip right now is used even if the rule cannot be read', async () => {
    h.state.rpc = { data: true, error: null }
    h.state.subRow = { plan: 'pip', status: 'active', current_period_end: FUTURE, source: 'google_play' }
    expect((await get()).pipUsed).toBe(true)
    h.state.rpc = { data: null, error: { code: 'x' } }
    expect((await get()).pipUsed).toBe(true)
    h.state.subRow = { plan: 'momo', status: 'active', current_period_end: FUTURE, source: 'google_play' }
    expect((await get()).pipUsed).toBe(false)
  })
})
