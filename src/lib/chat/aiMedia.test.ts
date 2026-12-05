import { describe, it, expect, vi, beforeEach } from 'vitest'

// Owner 30/11/2026: pictures sent in a chat with Tappy vanished when the history was reopened (web and iOS): a saved message held only { role, content, context }. The pictures are now kept
// in the PRIVATE chat-media bucket under "ai/<user>/<file>"; a saved message carries only a reference (path, type, name, size), never a link, and the server signs a short-lived link on
// every read. A reference is accepted only for the caller's OWN folder.
const h = vi.hoisted(() => ({
  signed: new Map<string, string>(),
  removed: [] as string[][],
  listed: new Map<string, Array<{ name: string; id: string | null }>>(),
  removeError: null as null | { message: string },
}))
vi.mock('@/lib/messaging/media', () => ({
  CHAT_MEDIA_BUCKET: 'chat-media',
  signChatMedia: async (paths: string[]) => new Map(paths.filter(p => h.signed.has(p)).map(p => [p, h.signed.get(p)!])),
}))
vi.mock('@/lib/supabase/admin', () => ({
  createAdminClient: () => ({
    storage: {
      from: (bucket: string) => ({
        remove: async (paths: string[]) => { h.removed.push(paths); return h.removeError ? { data: null, error: h.removeError } : { data: paths.map(name => ({ name })), error: null } },
        list: async (folder: string) => ({ data: h.listed.get(folder) ?? [], error: null, bucket }),
      }),
    },
  }),
}))

import { aiMediaPath, isOwnAiMediaPath, sanitizeSavedMessages, attachSignedUrls, attachSignedUrlsToRows, aiMediaPathsOf, removeAiMedia, removeAllAiMediaForUser, AI_MEDIA_MAX_PER_MESSAGE } from './aiMedia'

const U1 = '11111111-1111-4111-8111-111111111111'
const U2 = '22222222-2222-4222-8222-222222222222'
const own = (n = 'a.jpg') => `ai/${U1}/${n}`

beforeEach(() => { h.signed = new Map(); h.removed = []; h.listed = new Map(); h.removeError = null })

describe('paths: one private folder per person', () => {
  it('a new path is ai/<user>/<unguessable file> with the real extension', () => {
    const p = aiMediaPath(U1, 'jpeg')
    expect(p).toMatch(new RegExp(`^ai/${U1}/\\d+-[A-Za-z0-9_-]+\\.jpg$`))
    expect(aiMediaPath(U1, 'png')).toMatch(/\.png$/)
    expect(aiMediaPath(U1, 'jpeg')).not.toBe(p)
  })
  it('only the caller\'s own plain file name is accepted', () => {
    expect(isOwnAiMediaPath(own(), U1)).toBe(true)
    expect(isOwnAiMediaPath(`ai/${U2}/a.jpg`, U1)).toBe(false)                // somebody else's folder
    expect(isOwnAiMediaPath(`${U1}/${U1}/a.jpg`, U1)).toBe(false)             // a messenger path (thread/sender/file) is not an AI-chat path
    expect(isOwnAiMediaPath(`ai/${U1}/../${U2}/a.jpg`, U1)).toBe(false)
    expect(isOwnAiMediaPath(`ai/${U1}/sub/a.jpg`, U1)).toBe(false)
    expect(isOwnAiMediaPath(`ai/${U1}/`, U1)).toBe(false)
    expect(isOwnAiMediaPath(42, U1)).toBe(false)
    expect(isOwnAiMediaPath(undefined, U1)).toBe(false)
  })
})

describe('sanitizeSavedMessages: what a client may store', () => {
  it('keeps role, content and context untouched, and a valid reference as { path, contentType, name, width, height } only', () => {
    const msgs = [
      { role: 'user', content: 'ảnh này', attachments: [{ path: own(), contentType: 'image/jpeg', name: 'IMG_1.jpg', width: 1200, height: 800, url: 'https://signed.example/x?token=SECRET', extra: 'nope' }] },
      { role: 'assistant', content: 'đây là...', context: { kind: 'explore_clip', reviewId: 'r' } },
    ]
    const out = sanitizeSavedMessages(msgs, U1) as Array<Record<string, unknown>>
    expect(out[0]).toEqual({ role: 'user', content: 'ảnh này', attachments: [{ path: own(), contentType: 'image/jpeg', name: 'IMG_1.jpg', width: 1200, height: 800 }] })
    expect(out[1]).toEqual(msgs[1])
    expect(JSON.stringify(out)).not.toContain('SECRET')   // a link is never stored: it is made on every read
  })
  it('drops a reference to somebody else\'s object, to a type that is not a picture, or with no path', () => {
    const out = sanitizeSavedMessages([{ role: 'user', content: 'x', attachments: [
      { path: `ai/${U2}/a.jpg`, contentType: 'image/jpeg' },
      { path: own('b.pdf'), contentType: 'application/pdf' },
      { contentType: 'image/png' },
      { path: own('ok.png'), contentType: 'image/png' },
    ] }], U1) as Array<{ attachments?: Array<{ path: string }> }>
    expect(out[0]!.attachments!.map(a => a.path)).toEqual([own('ok.png')])
  })
  it('a message left with no valid reference has no attachments field at all', () => {
    const out = sanitizeSavedMessages([{ role: 'user', content: 'x', attachments: [{ path: `ai/${U2}/a.jpg`, contentType: 'image/jpeg' }] }, { role: 'user', content: 'y', attachments: 'junk' }], U1) as Array<Record<string, unknown>>
    expect('attachments' in out[0]!).toBe(false)
    expect('attachments' in out[1]!).toBe(false)
  })
  it('at most 4 pictures per message; sizes must be sane numbers or are left out; the name is clipped', () => {
    const many = Array.from({ length: 9 }, (_, i) => ({ path: own(`${i}.jpg`), contentType: 'image/jpeg', width: -5, height: 'x', name: 'n'.repeat(500) }))
    const out = sanitizeSavedMessages([{ role: 'user', content: 'x', attachments: many }], U1) as Array<{ attachments: Array<Record<string, unknown>> }>
    expect(out[0]!.attachments).toHaveLength(AI_MEDIA_MAX_PER_MESSAGE)
    expect(out[0]!.attachments[0]).not.toHaveProperty('width')
    expect(out[0]!.attachments[0]).not.toHaveProperty('height')
    expect(String(out[0]!.attachments[0]!.name).length).toBeLessThanOrEqual(120)
  })
  it('a value that is not a list of objects passes through unchanged (the route has its own checks)', () => {
    expect(sanitizeSavedMessages('nope', U1)).toBe('nope')
    expect(sanitizeSavedMessages([null, 7, 'x'], U1)).toEqual([null, 7, 'x'])
  })
})

describe('attachSignedUrls: every read makes fresh links', () => {
  it('adds url to each reference whose object exists; an object that is gone has no url (never a made-up link)', async () => {
    h.signed.set(own('a.jpg'), 'https://signed.example/a')
    const msgs = [{ role: 'user', content: 'x', attachments: [{ path: own('a.jpg'), contentType: 'image/jpeg' }, { path: own('gone.jpg'), contentType: 'image/jpeg' }] }, { role: 'assistant', content: 'y' }]
    const out = await attachSignedUrls(msgs)
    expect(out[0]!.attachments![0]).toMatchObject({ path: own('a.jpg'), url: 'https://signed.example/a' })
    expect(out[0]!.attachments![1]).not.toHaveProperty('url')
    expect(out[1]).toEqual({ role: 'assistant', content: 'y' })
  })
  it('does not mutate its input, and makes no storage call when no message has a reference', async () => {
    const msgs = [{ role: 'user', content: 'x', attachments: [{ path: own('a.jpg'), contentType: 'image/jpeg' }] }]
    h.signed.set(own('a.jpg'), 'https://signed.example/a')
    await attachSignedUrls(msgs)
    expect(msgs[0]!.attachments[0]).not.toHaveProperty('url')
    expect(await attachSignedUrls([{ role: 'user', content: 'plain' }])).toEqual([{ role: 'user', content: 'plain' }])
  })
})

// 4/12/2026 (security audit): when the reader is known, a path outside THEIR folder (another person's, a messenger path, a traversal) is never signed, even if it somehow sits in a stored row.
describe('attachSignedUrls with an owner: only the owner\'s own folder is signed', () => {
  const theirs = `ai/${U2}/b.jpg`
  const messenger = `thread-1/${U2}/c.jpg`
  const rows = () => [{ id: 'c1', messages: [{ role: 'user', content: 'x', attachments: [
    { path: own('a.jpg'), contentType: 'image/jpeg' }, { path: theirs, contentType: 'image/jpeg' }, { path: messenger, contentType: 'image/jpeg' }, { path: `ai/${U1}/../${U2}/b.jpg`, contentType: 'image/jpeg' },
  ] }] }]
  beforeEach(() => { h.signed.set(own('a.jpg'), 'https://signed.example/a'); h.signed.set(theirs, 'https://signed.example/theirs'); h.signed.set(messenger, 'https://signed.example/m') })
  it('a history page: the owner\'s picture has a link, the others have none', async () => {
    const out = await attachSignedUrlsToRows(rows(), U1)
    const att = (out[0]!.messages[0] as unknown as { attachments: Array<{ url?: string }> }).attachments
    expect(att[0]!.url).toBe('https://signed.example/a')
    expect(att[1]).not.toHaveProperty('url'); expect(att[2]).not.toHaveProperty('url'); expect(att[3]).not.toHaveProperty('url')
  })
  it('a message list: same rule', async () => {
    const out = await attachSignedUrls(rows()[0]!.messages, U1)
    const att = out[0]!.attachments as Array<{ url?: string }>
    expect(att[0]!.url).toBe('https://signed.example/a')
    expect(att[1]).not.toHaveProperty('url')
  })
  it('only foreign paths in the row → no storage call at all', async () => {
    const calls: number[] = []
    const spy = vi.spyOn(await import('@/lib/messaging/media'), 'signChatMedia').mockImplementation(async (p: readonly string[]) => { calls.push(p.length); return new Map() })
    await attachSignedUrlsToRows([{ id: 'c', messages: [{ role: 'user', content: 'x', attachments: [{ path: theirs, contentType: 'image/jpeg' }] }] }], U1)
    expect(calls).toEqual([])
    spy.mockRestore()
  })
})

describe('attachSignedUrlsToRows: a page of history', () => {
  it('signs every picture of every row in ONE call and leaves rows without pictures as they are', async () => {
    h.signed.set(own('a.jpg'), 'https://signed.example/a'); h.signed.set(own('b.jpg'), 'https://signed.example/b')
    const calls: number[] = []
    const spy = vi.spyOn(await import('@/lib/messaging/media'), 'signChatMedia').mockImplementation(async (paths: readonly string[]) => { calls.push(paths.length); return new Map(paths.filter(p => h.signed.has(p)).map(p => [p, h.signed.get(p)!])) })
    const rows = [
      { id: 'c1', messages: [{ role: 'user', content: 'x', attachments: [{ path: own('a.jpg'), contentType: 'image/jpeg' }] }] },
      { id: 'c2', messages: [{ role: 'user', content: 'plain' }] },
      { id: 'c3', messages: [{ role: 'user', content: 'y', attachments: [{ path: own('b.jpg'), contentType: 'image/jpeg' }] }] },
    ]
    const out = await attachSignedUrlsToRows(rows)
    expect(calls).toEqual([2])
    expect((out[0]!.messages[0] as unknown as { attachments: Array<{ url: string }> }).attachments[0]!.url).toBe('https://signed.example/a')
    expect(out[1]).toEqual(rows[1])
    expect((out[2]!.messages[0] as unknown as { attachments: Array<{ url: string }> }).attachments[0]!.url).toBe('https://signed.example/b')
    spy.mockRestore()
  })
})

describe('removing the objects', () => {
  it('aiMediaPathsOf lists every reference of a message list, once', () => {
    expect(aiMediaPathsOf([{ role: 'user', content: 'x', attachments: [{ path: own('a.jpg') }, { path: own('a.jpg') }] }, { role: 'user', content: 'y', attachments: [{ path: own('b.jpg') }] }, 5, null]).sort()).toEqual([own('a.jpg'), own('b.jpg')])
  })
  it('removeAiMedia removes only the caller\'s own paths, in chunks, and throws on a storage error', async () => {
    await removeAiMedia(U1, [own('a.jpg'), `ai/${U2}/x.jpg`, own('b.jpg')])
    expect(h.removed.flat().sort()).toEqual([own('a.jpg'), own('b.jpg')])
    h.removeError = { message: 'boom' }
    await expect(removeAiMedia(U1, [own('c.jpg')])).rejects.toThrow()
  })
  it('removeAllAiMediaForUser lists the person\'s folder and removes every object, and counts them', async () => {
    h.listed.set(`ai/${U1}`, [{ name: 'a.jpg', id: 'x' }, { name: 'b.png', id: 'y' }])
    expect(await removeAllAiMediaForUser(U1)).toBe(2)
    expect(h.removed.flat().sort()).toEqual([own('a.jpg'), own('b.png')])
    await expect(removeAllAiMediaForUser('not-a-uuid')).rejects.toThrow()
  })
})
