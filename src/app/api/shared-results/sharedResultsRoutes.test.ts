import { describe, it, expect, vi, beforeEach } from 'vitest'
import { NextRequest } from 'next/server'

// Route-level contract for the share API: auth is required for every write,
// slugs are validated before any read, a withdrawn/unknown share is a 404, and
// the public GET returns ONLY the frozen payload + public columns.

const store = {
  getPublicSharedResult: vi.fn(),
  withdrawSharedResult: vi.fn(),
  createSharedResult: vi.fn(),
}
vi.mock('@/lib/share/sharedResultStore', () => ({
  getPublicSharedResult: (...a: unknown[]) => store.getPublicSharedResult(...a),
  withdrawSharedResult: (...a: unknown[]) => store.withdrawSharedResult(...a),
  createSharedResult: (...a: unknown[]) => store.createSharedResult(...a),
  SharedResultError: class extends Error { constructor(public code: string, m?: string) { super(m ?? code) } },
}))
const auth = { user: null as null | { id: string; is_anonymous?: boolean } }
vi.mock('@/lib/auth/getRequestUser', () => ({ getRequestUser: async () => ({ user: auth.user, supabase: {} }) }))
vi.mock('@/lib/security/publicRateLimit', () => ({
  publicDailyRateLimit: async () => ({ ok: true, retryAfter: 0, scope: 'instance' }),
  publicRateLimit: async () => ({ ok: true, retryAfter: 0, scope: 'instance' }), // M4: burst caps are distributed too
}))
vi.mock('@/lib/share/shareRequest', async (orig) => {
  const real = await orig<typeof import('@/lib/share/shareRequest')>()
  return { ...real, resolveShareSource: async () => ({ ok: true, payload: { v: 1, title: 'T', query: 'q', domain: 'food', locale: 'vi', body: 'b', buttons: [], images: [], suggestedQuestions: [], createdAt: '2026-09-13T00:00:00.000Z' }, domain: 'food' }) }
})

const moderation = { refusal: null as null | Response }
vi.mock('@/lib/safety/autoModeration/http', () => ({ refuseUnsafeText: vi.fn(async () => moderation.refusal) }))

import { GET, DELETE } from './[slug]/route'
import { POST as CREATE } from './route'

const req = (url: string, init?: RequestInit & { ip?: string }) => new NextRequest(new Request(`https://www.tappyai.com${url}`, init), {})
const row = { id: 'id1', slug: 'AbCdEfGh12', query: 'q', payload: { v: 1, title: 'T' }, domain: 'food', locale: 'vi', og_version: 1, view_count: 3, ask_count: 0, created_at: '2026-09-13T00:00:00.000Z', parent_id: null, owner_is_anonymous: false }

beforeEach(() => { vi.clearAllMocks(); auth.user = null; moderation.refusal = null })

describe('GET /api/shared-results/[slug]', () => {
  it('404s an invalid slug without touching the store', async () => {
    const res = await GET(req('/api/shared-results/bad'), { params: Promise.resolve({ slug: 'bad' }) })
    expect(res.status).toBe(404)
    expect(store.getPublicSharedResult).not.toHaveBeenCalled()
  })
  it('404s a missing or withdrawn share', async () => {
    store.getPublicSharedResult.mockResolvedValueOnce(null)
    expect((await GET(req('/api/shared-results/AbCdEfGh12'), { params: Promise.resolve({ slug: 'AbCdEfGh12' }) })).status).toBe(404)
  })
  it('returns the frozen payload with public columns only, cacheable, no auth needed', async () => {
    store.getPublicSharedResult.mockResolvedValueOnce({ ...row, owner_id: 'LEAK' })
    const res = await GET(req('/api/shared-results/AbCdEfGh12'), { params: Promise.resolve({ slug: 'AbCdEfGh12' }) })
    expect(res.status).toBe(200)
    const body = await res.json()
    expect(Object.keys(body).sort()).toEqual(['created_at', 'og_version', 'payload', 'slug'])
    expect(JSON.stringify(body)).not.toContain('LEAK')
    expect(res.headers.get('cache-control')).toMatch(/s-maxage=3600/)
  })
})

describe('DELETE /api/shared-results/[slug]', () => {
  it('requires auth', async () => {
    expect((await DELETE(req('/api/shared-results/AbCdEfGh12', { method: 'DELETE' }), { params: Promise.resolve({ slug: 'AbCdEfGh12' }) })).status).toBe(401)
  })
  it('withdraws only the caller-owned share (store answers false → 404)', async () => {
    auth.user = { id: 'u1' }
    store.withdrawSharedResult.mockResolvedValueOnce(false)
    expect((await DELETE(req('/api/shared-results/AbCdEfGh12', { method: 'DELETE' }), { params: Promise.resolve({ slug: 'AbCdEfGh12' }) })).status).toBe(404)
    expect(store.withdrawSharedResult).toHaveBeenCalledWith('AbCdEfGh12', 'u1')
    store.withdrawSharedResult.mockResolvedValueOnce(true)
    expect((await DELETE(req('/api/shared-results/AbCdEfGh12', { method: 'DELETE' }), { params: Promise.resolve({ slug: 'AbCdEfGh12' }) })).status).toBe(200)
  })
})

describe('POST /api/shared-results', () => {
  const body = JSON.stringify({ conversationId: '11111111-1111-4111-8111-111111111111', messageIndex: 1 })
  it('requires auth — sharing is never anonymous-by-accident', async () => {
    expect((await CREATE(req('/api/shared-results', { method: 'POST', body }))).status).toBe(401)
  })
  it('rejects a malformed body before any resolution', async () => {
    auth.user = { id: 'u1' }
    expect((await CREATE(req('/api/shared-results', { method: 'POST', body: '{"conversationId":"x"}' }))).status).toBe(400)
    expect(store.createSharedResult).not.toHaveBeenCalled()
  })
  it('refuses an anonymous session publishing from scratch (403 account_required)', async () => {
    auth.user = { id: 'a1', is_anonymous: true }
    const res = await CREATE(req('/api/shared-results', { method: 'POST', body }))
    expect(res.status).toBe(403)
    expect((await res.json()).error).toBe('account_required')
    expect(store.createSharedResult).not.toHaveBeenCalled()
  })
  it('lets an anonymous session share a CHILD of an existing public share — unlisted, with ancestry', async () => {
    auth.user = { id: 'a1', is_anonymous: true }
    store.getPublicSharedResult.mockResolvedValueOnce(row) // the parent resolves
    store.createSharedResult.mockResolvedValueOnce({ ...row, id: 'child', slug: 'ZzZzZzZzZ2', parent_id: 'id1', owner_is_anonymous: true })
    const res = await CREATE(req('/api/shared-results', { method: 'POST', body: JSON.stringify({ conversationId: '11111111-1111-4111-8111-111111111111', messageIndex: 1, parentSlug: 'AbCdEfGh12' }) }))
    expect(res.status).toBe(201)
    const out = await res.json()
    expect(out).toMatchObject({ slug: 'ZzZzZzZzZ2', parent_id: 'id1', listed: false })
    expect(store.createSharedResult).toHaveBeenCalledWith(expect.objectContaining({ ownerId: 'a1', ownerIsAnonymous: true, parentId: 'id1' }))
  })
  it('404s a child share whose parent does not resolve — for accounts too', async () => {
    auth.user = { id: 'u1' }
    store.getPublicSharedResult.mockResolvedValueOnce(null)
    const res = await CREATE(req('/api/shared-results', { method: 'POST', body: JSON.stringify({ conversationId: '11111111-1111-4111-8111-111111111111', messageIndex: 1, parentSlug: 'ZzZzZzZzZ9' }) }))
    expect(res.status).toBe(404)
    expect((await res.json()).error).toBe('parent_not_found')
  })
  it('2/12/2026: content the automatic moderation refuses is never published (the refusal is returned, nothing is stored)', async () => {
    auth.user = { id: 'u1' }
    moderation.refusal = new Response(JSON.stringify({ error: 'content_blocked' }), { status: 422 })
    const res = await CREATE(req('/api/shared-results', { method: 'POST', body }))
    expect(res.status).toBe(422)
    expect(store.createSharedResult).not.toHaveBeenCalled()
  })
  it('creates and returns the public URL + slug, owner attached server-side', async () => {
    auth.user = { id: 'u1' }
    store.createSharedResult.mockResolvedValueOnce(row)
    const res = await CREATE(req('/api/shared-results', { method: 'POST', body }))
    expect(res.status).toBe(201)
    const out = await res.json()
    expect(out.slug).toBe('AbCdEfGh12')
    expect(out.url).toMatch(/^https:\/\/.+\/r\/AbCdEfGh12$/)
    expect(store.createSharedResult).toHaveBeenCalledWith(expect.objectContaining({ ownerId: 'u1' }))
    expect(JSON.stringify(out)).not.toContain('u1')
  })
})
