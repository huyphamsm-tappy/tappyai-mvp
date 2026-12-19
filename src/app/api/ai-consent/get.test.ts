import { describe, it, expect, vi, beforeEach } from 'vitest'
import { AI_DATA_CONSENT_VERSION } from '@/lib/ai/consent/aiDataConsent'

// GET /api/ai-consent (30/11/2026, Android request): a signed-in app (iOS or Android) reads the account's own record so Settings shows the SERVER's state, not only the answer stored on the
// device. Own record only; written by POST through the service role; a guest has none. A missing row is "web_only" (nothing recorded), never an error.
const state = vi.hoisted(() => ({
  user: { id: 'user-1' } as { id: string; is_anonymous?: boolean } | null,
  row: null as null | Record<string, unknown>,
  readError: null as null | { message: string; code?: string },
  askedFor: [] as string[],
}))
vi.mock('@/lib/auth/getRequestUser', () => ({ getRequestUser: async () => ({ user: state.user, supabase: {} }) }))
vi.mock('@/lib/supabase/admin', () => ({
  createAdminClient: () => ({
    from: () => ({ select: () => ({ eq: (_c: string, id: string) => ({ maybeSingle: async () => { state.askedFor.push(id); return { data: state.readError ? null : state.row, error: state.readError } } }) }) }),
  }),
}))
const get = async () => (await import('@/app/api/ai-consent/route')).GET(new Request('http://localhost/api/ai-consent'))

beforeEach(() => { state.user = { id: 'user-1' }; state.row = null; state.readError = null; state.askedFor = [] })

describe('GET /api/ai-consent', () => {
  it('401 without a session, and a guest is refused like the write', async () => {
    state.user = null
    expect((await get()).status).toBe(401)
    state.user = { id: 'g1', is_anonymous: true }
    expect((await get()).status).toBe(403)
    expect(state.askedFor).toEqual([])
  })
  it('reads only the caller\'s own record', async () => {
    await get()
    expect(state.askedFor).toEqual(['user-1'])
  })
  it('no record is web_only with nothing decided', async () => {
    const body = await (await get()).json()
    expect(body).toEqual({ state: 'web_only', granted: null, decision: null, version: null, currentVersion: AI_DATA_CONSENT_VERSION })
  })
  it.each([
    [{ ios_used: true, granted: true, decision: 'agreed', version: AI_DATA_CONSENT_VERSION }, 'agreed'],
    [{ ios_used: true, granted: true, decision: 'agreed', version: AI_DATA_CONSENT_VERSION - 1 }, 'stale'],
    [{ ios_used: true, granted: false, decision: 'refused', version: AI_DATA_CONSENT_VERSION }, 'refused'],
    [{ ios_used: true, granted: false, decision: 'withdrawn', version: AI_DATA_CONSENT_VERSION }, 'withdrawn'],
    [{ ios_used: true, granted: null, decision: null, version: null }, 'ios_unasked'],
  ])('reports the state the server enforces: %j -> %s', async (row, expected) => {
    state.row = { user_id: 'user-1', ...row }
    const body = await (await get()).json()
    expect(body.state).toBe(expected)
    expect(body.currentVersion).toBe(AI_DATA_CONSENT_VERSION)
  })
  it('never returns another column or the user id', async () => {
    state.row = { user_id: 'user-1', ios_used: true, granted: true, decision: 'agreed', version: AI_DATA_CONSENT_VERSION, updated_at: 'x', secret: 'y' }
    const text = JSON.stringify(await (await get()).json())
    expect(text).not.toContain('user-1'); expect(text).not.toContain('secret'); expect(text).not.toContain('updated_at')
  })
  it('a missing table is web_only (migration not applied); any other read error is a 500, never a guess', async () => {
    state.readError = { message: 'relation does not exist', code: '42P01' }
    expect((await (await get()).json()).state).toBe('web_only')
    state.readError = { message: 'boom', code: 'XX000' }
    expect((await get()).status).toBe(500)
  })
})
