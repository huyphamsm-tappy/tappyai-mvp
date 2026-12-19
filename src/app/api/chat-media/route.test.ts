import { describe, it, expect, vi, beforeEach } from 'vitest'

// POST /api/chat-media — upload ONE picture that belongs to a message of the person's chat with Tappy, so the history keeps it (owner 30/11/2026). Same guarantees as the Messenger picture
// upload: an account (not a guest, 18+), a rate limit, the size, the REAL type by magic bytes (JPEG, PNG, WebP), metadata (EXIF, GPS) removed BEFORE anything is stored, then the object
// goes to the private bucket under "ai/<caller>/<random file>"; the answer is the reference the saved message will carry.
const h = vi.hoisted(() => {
  const state = {
    access: { ok: true, user: { id: '11111111-1111-4111-8111-111111111111' } } as Record<string, unknown>,
    rateOk: true,
    stripThrows: false,
    uploadError: null as { message: string } | null,
    uploads: [] as Array<{ bucket: string; path: string; bytes: Buffer; opts: Record<string, unknown> }>,
    order: [] as string[],
    size: { width: 800, height: 600 },
  }
  const admin = {
    storage: { from: (bucket: string) => ({ upload: async (path: string, bytes: Buffer, opts: Record<string, unknown>) => { state.order.push('upload'); state.uploads.push({ bucket, path, bytes, opts }); return { data: state.uploadError ? null : { path }, error: state.uploadError } } }) },
  }
  return { state, admin }
})
vi.mock('@/lib/account/requireEligibleUser', () => ({
  requireEligibleUser: async () => h.state.access,
  productAccessResponse: () => new Response(JSON.stringify({ error: 'login_required' }), { status: 401 }),
}))
vi.mock('@/lib/supabase/admin', () => ({ createAdminClient: () => h.admin }))
vi.mock('@/lib/security/publicRateLimit', () => ({ publicRateLimit: async () => ({ ok: h.state.rateOk }) }))
vi.mock('@/lib/media/stripImageMetadata', () => ({
  stripImageMetadata: async (input: Uint8Array) => { if (h.state.stripThrows) throw new Error('cannot decode'); h.state.order.push('strip'); return { bytes: Buffer.concat([Buffer.from('STRIPPED:'), Buffer.from(input)]), reencoded: true } },
}))
vi.mock('sharp', () => ({ default: () => ({ metadata: async () => ({ width: h.state.size.width, height: h.state.size.height }) }) }))

import { POST } from './route'

const JPEG = Uint8Array.from([0xff, 0xd8, 0xff, 0xe0, 0, 0x10, 0x4a, 0x46, 0x49, 0x46])
const GIF = Uint8Array.from([0x47, 0x49, 0x46, 0x38, 0x39, 0x61, 0, 0])
const SVG = new TextEncoder().encode('<svg xmlns="http://www.w3.org/2000/svg"></svg>')
const U1 = '11111111-1111-4111-8111-111111111111'

function req(bytes: Uint8Array | null, name = 'a.jpg', type = 'image/jpeg') {
  const form = new FormData()
  if (bytes) form.set('file', new File([new Uint8Array(bytes)], name, { type }))
  return new Request('https://www.tappyai.com/api/chat-media', { method: 'POST', body: form })
}

beforeEach(() => {
  h.state.access = { ok: true, user: { id: U1 } }; h.state.rateOk = true; h.state.stripThrows = false; h.state.uploadError = null
  h.state.uploads = []; h.state.order = []; h.state.size = { width: 800, height: 600 }
})

describe('POST /api/chat-media', () => {
  it('refuses without an eligible account (a guest, a signed-out visitor, an under-age account) and stores nothing', async () => {
    h.state.access = { ok: false }
    expect((await POST(req(JPEG) as never)).status).toBe(401)
    expect(h.state.uploads).toEqual([])
  })
  it('429 over the rate limit', async () => {
    h.state.rateOk = false
    expect((await POST(req(JPEG) as never)).status).toBe(429)
    expect(h.state.uploads).toEqual([])
  })
  it('400 without a file', async () => {
    const res = await POST(req(null) as never)
    expect(res.status).toBe(400)
    expect((await res.json()).error).toBe('file_not_found')
  })
  it('judges the REAL type by the bytes: a GIF, an SVG or a file that only claims to be an image is refused', async () => {
    for (const bytes of [GIF, SVG]) {
      const res = await POST(req(bytes, 'x.jpg', 'image/jpeg') as never)
      expect(res.status).toBe(400)
      expect((await res.json()).error).toBe('bad_image_type')
    }
    expect(h.state.uploads).toEqual([])
  })
  it('400 image_too_large over 5 MB', async () => {
    const big = new Uint8Array(5 * 1024 * 1024 + 1); big.set(JPEG)
    const res = await POST(req(big) as never)
    expect(res.status).toBe(400)
    expect((await res.json()).error).toBe('image_too_large')
  })
  it('removes the metadata BEFORE storing, stores the CLEAN bytes in the private bucket under ai/<caller>/..., and answers with the reference', async () => {
    const res = await POST(req(JPEG) as never)
    expect(res.status).toBe(200)
    expect(h.state.order).toEqual(['strip', 'upload'])
    const up = h.state.uploads[0]!
    expect(up.bucket).toBe('chat-media')
    expect(up.path).toMatch(new RegExp(`^ai/${U1}/\\d+-[A-Za-z0-9_-]+\\.jpg$`))
    expect(up.bytes.toString().startsWith('STRIPPED:')).toBe(true)
    expect(up.opts).toMatchObject({ contentType: 'image/jpeg', upsert: false })
    expect(await res.json()).toEqual({ media: { path: up.path, type: 'image', contentType: 'image/jpeg', width: 800, height: 600 } })
  })
  it('a file that passes the signature but cannot be re-encoded is refused, never stored untouched', async () => {
    h.state.stripThrows = true
    expect((await POST(req(JPEG) as never)).status).toBe(400)
    expect(h.state.uploads).toEqual([])
  })
  it('a storage failure is a 500 with no path', async () => {
    h.state.uploadError = { message: 'down' }
    const res = await POST(req(JPEG) as never)
    expect(res.status).toBe(500)
    expect(JSON.stringify(await res.json())).not.toContain('ai/')
  })
})
