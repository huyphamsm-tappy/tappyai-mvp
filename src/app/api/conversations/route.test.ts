import { describe, it, expect, vi, beforeEach } from 'vitest'

// /api/conversations keeps the pictures of a chat with Tappy (owner 30/11/2026): a saved message may carry REFERENCES to the caller's own objects (never a link), every read adds fresh signed
// links, and deleting a conversation removes its objects first.
const U1 = '11111111-1111-4111-8111-111111111111'
const U2 = '22222222-2222-4222-8222-222222222222'
const h = vi.hoisted(() => ({
  written: [] as Array<Record<string, unknown>>,
  rows: [] as Array<Record<string, unknown>>,
  deleted: [] as string[],
  removed: [] as string[],
  removeError: null as null | { message: string },
  order: [] as string[],
  signed: new Map<string, string>(),
}))
vi.mock('@/lib/auth/getRequestUser', () => ({ getRequestUser: async () => ({ user: { id: '11111111-1111-4111-8111-111111111111' }, supabase: client() }) }))
vi.mock('@/lib/account/requireEligibleUser', () => ({
  requireEligibleUser: async () => ({ ok: true, user: { id: '11111111-1111-4111-8111-111111111111' }, supabase: client() }),
  productAccessResponse: () => new Response('{}', { status: 401 }),
}))
vi.mock('@/lib/messaging/media', () => ({
  CHAT_MEDIA_BUCKET: 'chat-media',
  signChatMedia: async (paths: string[]) => new Map(paths.filter(p => h.signed.has(p)).map(p => [p, h.signed.get(p)!])),
}))
vi.mock('@/lib/supabase/admin', () => ({
  createAdminClient: () => ({ storage: { from: () => ({ remove: async (paths: string[]) => { h.order.push('remove'); h.removed.push(...paths); return h.removeError ? { data: null, error: h.removeError } : { data: paths.map(name => ({ name })), error: null } } }) } }),
}))
function client() {
  let mode: 'read' | 'write' | 'delete' = 'read'
  let patch: Record<string, unknown> = {}
  const q: Record<string, unknown> = {}
  q.from = () => q
  q.select = () => q
  q.insert = (row: Record<string, unknown>) => { mode = 'write'; patch = row; h.written.push(row); return q }
  q.update = (row: Record<string, unknown>) => { mode = 'write'; patch = row; h.written.push(row); return q }
  q.delete = () => { mode = 'delete'; return q }
  q.eq = (col: string, val: string) => { if (mode === 'delete' && col === 'id') { h.order.push('delete-row'); h.deleted.push(val) } return q }
  q.lt = () => q
  q.order = () => q
  q.limit = async () => ({ data: h.rows, error: null })
  q.maybeSingle = async () => ({ data: h.rows[0] ?? null, error: null })
  q.single = async () => ({ data: { id: 'c1', ...patch }, error: null })
  // the delete chain ends at the second .eq(); make it thenable
  ;(q as { then: unknown }).then = (res: (v: unknown) => unknown) => res({ error: null, data: mode === 'read' ? h.rows : null })
  return q
}
import { GET, POST, PUT, DELETE } from './route'

const ref = (n: string, user = U1) => ({ path: `ai/${user}/${n}`, contentType: 'image/jpeg', name: `${n}`, width: 100, height: 80 })
const json = (method: string, body: unknown) => new Request('https://www.tappyai.com/api/conversations', { method, headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(body) })

beforeEach(() => { h.written = []; h.rows = []; h.deleted = []; h.removed = []; h.removeError = null; h.order = []; h.signed = new Map() })

describe('saving: only the caller\'s own references are stored, and never a link', () => {
  it.each([['POST', POST], ['PUT', PUT]] as const)('%s keeps a reference to an own object and drops a foreign path and a url', async (_m, handler) => {
    const messages = [{ role: 'user', content: 'ảnh', attachments: [{ ...ref('a.jpg'), url: 'https://signed.example/SECRET' }, ref('b.jpg', U2)] }, { role: 'assistant', content: 'ok' }]
    const res = await handler(json(_m, { id: 'c1', messages }))
    expect(res.status).toBe(200)
    const stored = h.written[0]!.messages as Array<{ attachments?: Array<{ path: string }> }>
    expect(stored[0]!.attachments!.map(a => a.path)).toEqual([`ai/${U1}/a.jpg`])
    expect(JSON.stringify(stored)).not.toContain('SECRET')
    expect(JSON.stringify(stored)).not.toContain(U2)
  })
})

describe('reading: fresh links on every read', () => {
  it('GET adds a signed url to each reference, for the whole page of history in one go', async () => {
    h.signed.set(`ai/${U1}/a.jpg`, 'https://signed.example/a')
    h.rows = [{ id: 'c1', title: 't', messages: [{ role: 'user', content: 'x', attachments: [ref('a.jpg')] }] }, { id: 'c2', title: 'u', messages: [{ role: 'user', content: 'plain' }] }]
    const res = await GET(new Request('https://www.tappyai.com/api/conversations'))
    const body = await res.json() as Array<{ messages: Array<{ attachments?: Array<{ url?: string; path: string }> }> }>
    expect(body[0]!.messages[0]!.attachments![0]).toMatchObject({ path: `ai/${U1}/a.jpg`, url: 'https://signed.example/a' })
    expect(body[1]!.messages[0]).toEqual({ role: 'user', content: 'plain' })
  })
})

describe('the pictures inside an answer (`media`, 1/12/2026)', () => {
  const docMedia = { kind: 'tappy.doc_media.v1', v: 1, items: [{ title: 'Phở', src: 'https://upload.wikimedia.org/pho.jpg', source: 'wikipedia' }] }
  const places = { kind: 'tappy.places.v1', v: 1, items: [{ name: 'Quán X' }] }
  it.each([['POST', POST], ['PUT', PUT]] as const)('%s stores the answer\'s picture references and its place card, re-validated: an unsafe URL never reaches the row', async (_m, handler) => {
    const bad = { kind: 'tappy.doc_media.v1', v: 1, items: [{ title: 'x', src: 'http://insecure.example/a.jpg' }] }
    const res = await handler(json(_m, { id: 'c1', messages: [{ role: 'user', content: 'q' }, { role: 'assistant', content: 'a', media: [docMedia, places, bad] }] }))
    expect(res.status).toBe(200)
    const stored = h.written[0]!.messages as Array<{ media?: Array<{ kind: string }> }>
    expect(stored[1]!.media!.map(a => a.kind)).toEqual(['tappy.doc_media.v1', 'tappy.places.v1'])
    expect(JSON.stringify(stored)).not.toContain('insecure.example')
    expect(JSON.stringify(stored)).toContain('Quán X')
  })
  it('PERSIST_PLACES_ANNOTATION=false: a saved place card is not stored and one already stored is not returned (the pictures are unaffected)', async () => {
    vi.stubEnv('PERSIST_PLACES_ANNOTATION', 'false')
    try {
      await PUT(json('PUT', { id: 'c1', messages: [{ role: 'assistant', content: 'a', media: [docMedia, places] }] }))
      expect((h.written[0]!.messages as Array<{ media?: Array<{ kind: string }> }>)[0]!.media!.map(a => a.kind)).toEqual(['tappy.doc_media.v1'])
      h.rows = [{ id: 'c1', title: 't', messages: [{ role: 'assistant', content: 'a', media: [docMedia, { ...places, domain: 'food', ranked: true, items: [{ name: 'Quán X', actions: [] }] }] }] }]
      const body = await (await GET(new Request('https://www.tappyai.com/api/conversations'))).json() as Array<{ messages: Array<{ media?: Array<{ kind: string }> }> }>
      expect(body[0]!.messages[0]!.media!.map(a => a.kind)).toEqual(['tappy.doc_media.v1'])
    } finally { vi.unstubAllEnvs() }
  })
  it('GET returns the saved media as it is, for iOS and Android, and an old row with no media is returned exactly as before', async () => {
    h.rows = [{ id: 'c1', title: 't', messages: [{ role: 'user', content: 'q' }, { role: 'assistant', content: 'a', media: [docMedia] }] }, { id: 'c2', title: 'u', messages: [{ role: 'assistant', content: 'old' }] }]
    const body = await (await GET(new Request('https://www.tappyai.com/api/conversations'))).json() as Array<{ messages: Array<Record<string, unknown>> }>
    expect(body[0]!.messages[1]!.media).toEqual([docMedia])
    expect(body[1]!.messages[0]).toEqual({ role: 'assistant', content: 'old' })
  })
})

describe('DELETE removes the conversation\'s pictures FIRST', () => {
  it('removes the own objects its messages reference, then the row', async () => {
    h.rows = [{ id: 'c1', messages: [{ role: 'user', content: 'x', attachments: [ref('a.jpg'), ref('b.jpg', U2)] }] }]
    const res = await DELETE(new Request('https://www.tappyai.com/api/conversations?id=c1', { method: 'DELETE' }))
    expect(res.status).toBe(200)
    expect(h.removed).toEqual([`ai/${U1}/a.jpg`])      // never somebody else's object, even if a row somehow referenced it
    expect(h.order).toEqual(['remove', 'delete-row'])
    expect(h.deleted).toEqual(['c1'])
  })
  it('a storage failure keeps the row (the person retries; the pictures are never left behind with no way to reach them)', async () => {
    h.rows = [{ id: 'c1', messages: [{ role: 'user', content: 'x', attachments: [ref('a.jpg')] }] }]
    h.removeError = { message: 'down' }
    const res = await DELETE(new Request('https://www.tappyai.com/api/conversations?id=c1', { method: 'DELETE' }))
    expect(res.status).toBe(500)
    expect(h.deleted).toEqual([])
  })
  it('a conversation with no pictures is deleted with no storage call', async () => {
    h.rows = [{ id: 'c1', messages: [{ role: 'user', content: 'x' }] }]
    const res = await DELETE(new Request('https://www.tappyai.com/api/conversations?id=c1', { method: 'DELETE' }))
    expect(res.status).toBe(200)
    expect(h.order).toEqual(['delete-row'])
  })
})
