import { describe, it, expect, vi } from 'vitest'
import { withSavedAttachments, restoredAttachments } from './savedAttachments'
import { attachSavedContext } from './savedContext'
import type { AnswerMediaAnnotation } from './answerMedia'
import { sanitizeSavedMessages } from './aiMedia'
import { DOC_MEDIA_KIND } from '@/lib/answerDoc/media'
import { SUBJECT_IMAGES_KIND } from '@/lib/answerDoc/subjectImages'

vi.mock('@/lib/messaging/media', () => ({ CHAT_MEDIA_BUCKET: 'chat-media', signChatMedia: async () => new Map() }))
vi.mock('@/lib/supabase/admin', () => ({ createAdminClient: () => ({}) }))

// Owner 1/12/2026: the pictures inside an answer persist as REFERENCES in the saved assistant message (`media`), are re-validated by the server, and come back on reopen as the live annotations the
// existing renderers already read. Place cards are never part of it.
const U = '11111111-1111-4111-8111-111111111111'
const doc = { kind: DOC_MEDIA_KIND, v: 1, items: [{ title: 'Phở', src: 'https://upload.wikimedia.org/pho.jpg', source: 'wikipedia' }] }
const subj = { kind: SUBJECT_IMAGES_KIND, v: 1, images: [{ name: 'Hồ Gươm', src: 'https://images.example.com/hg.jpg' }] }
const places = { kind: 'tappy.places.v1', v: 1, items: [{ name: 'Quán X' }] }
const live = (id: string, role: string, content: string, annotations?: unknown[]) => ({ id, role, content, ...(annotations ? { annotations } : {}) })
const deps = { upload: vi.fn(async () => null), toBlob: async () => new Blob() }

describe('saving: withSavedAttachments carries the picture annotations of an assistant message as `media`', () => {
  it('an assistant message with doc media, subject images and a place card saves them as media (pictures first, then the card); the status annotation is left out', async () => {
    const out = await withSavedAttachments([live('a', 'assistant', 'đây', [doc, places, { kind: 'tappy.turn_status.v1', v: 1 }, subj])], new Map(), deps)
    expect(out[0]).toMatchObject({ role: 'assistant', content: 'đây' })
    const media = (out[0] as { media: Array<{ kind: string }> }).media
    expect(media.map(a => a.kind)).toEqual([DOC_MEDIA_KIND, SUBJECT_IMAGES_KIND, 'tappy.places.v1'])
    expect(JSON.stringify(media)).not.toContain('turn_status')
  })
  it('a user message and an assistant message with no picture or card annotation get no media field', async () => {
    const out = await withSavedAttachments([live('u', 'user', 'hi', [doc]), live('a', 'assistant', 'x', [{ kind: 'tappy.turn_status.v1', v: 1 }])], new Map(), deps)
    expect(out).toEqual([{ role: 'user', content: 'hi' }, { role: 'assistant', content: 'x' }])
  })
  it('after the save navigation the annotations are gone, but media remembered by message id is sent again (a save replaces the whole row)', async () => {
    const knownMedia = new Map<string, AnswerMediaAnnotation[]>([['1', [doc as never]]])
    const out = await withSavedAttachments([live('1', 'assistant', 'đây')], new Map(), deps, knownMedia)
    expect(out[0]).toEqual({ role: 'assistant', content: 'đây', media: [doc] })
  })
  it('fresh annotations win over remembered media, and are remembered for the next save', async () => {
    const knownMedia = new Map<string, AnswerMediaAnnotation[]>([['1', [doc as never]]])
    await withSavedAttachments([live('1', 'assistant', 'đây', [subj])], new Map(), deps, knownMedia)
    expect(knownMedia.get('1')).toEqual([subj])
  })
  it('attachSavedContext carries `media` through and puts the clip context only on the first message', () => {
    const out = attachSavedContext([{ role: 'assistant', content: 'a', media: [doc] }, { role: 'assistant', content: 'b' }], { kind: 'explore_clip', reviewId: '11111111-1111-4111-8111-111111111111' })
    expect(out[0]).toMatchObject({ media: [doc], context: { kind: 'explore_clip' } })
    expect('media' in out[1]!).toBe(false)
  })
})

describe('server: sanitizeSavedMessages re-validates `media`', () => {
  it('keeps valid media on an assistant message, untouched in shape', () => {
    const out = sanitizeSavedMessages([{ role: 'assistant', content: 'x', media: [doc, subj] }], U) as Array<Record<string, unknown>>
    expect(out[0]!.media).toEqual([doc, subj])
  })
  it('drops everything that is not a valid picture or card annotation: unsafe URLs, extra kinds; a message left with nothing has no media field', () => {
    const bad = { kind: DOC_MEDIA_KIND, v: 1, items: [{ title: 'x', src: 'http://insecure.example/a.jpg' }] }
    const out = sanitizeSavedMessages([{ role: 'assistant', content: 'x', media: [bad, { kind: 'evil', v: 1 }] }, { role: 'assistant', content: 'y', media: 'junk' }], U) as Array<Record<string, unknown>>
    expect('media' in out[0]!).toBe(false)
    expect('media' in out[1]!).toBe(false)
  })
  it('a user message never keeps media (only an answer has pictures)', () => {
    const out = sanitizeSavedMessages([{ role: 'user', content: 'x', media: [doc] }], U) as Array<Record<string, unknown>>
    expect('media' in out[0]!).toBe(false)
  })
  it('enforces the conversation budget: media never makes the row too big (newest kept, text untouched)', () => {
    const fat = () => ({ kind: DOC_MEDIA_KIND, v: 1, items: Array.from({ length: 8 }, (_, i) => ({ title: `F${i}`, src: `https://x.example/${'p'.repeat(1500)}${i}`, source: 'web' })) })
    const msgs = Array.from({ length: 40 }, (_, i) => ({ role: 'assistant', content: `r${i}`, media: [fat()] }))
    const out = sanitizeSavedMessages(msgs, U) as Array<{ content: string; media?: unknown }>
    expect(out[39]!.media).toBeDefined()
    expect(out[0]!.media).toBeUndefined()
    expect(out.map(m => m.content)).toEqual(msgs.map(m => m.content))
    expect(JSON.stringify(out).length).toBeLessThan(512 * 1024)
  })
  it('old rows without media pass through exactly as before', () => {
    const old = [{ role: 'user', content: 'a' }, { role: 'assistant', content: 'b', context: { kind: 'explore_clip', reviewId: 'r' } }]
    expect(sanitizeSavedMessages(old, U)).toEqual(old)
  })
})

describe('reopening: restoredAttachments turns media into the live annotations the renderers read', () => {
  it('an assistant message with media comes back with `annotations`, and its media is remembered by message id', () => {
    const { messages, known, knownMedia } = restoredAttachments([{ role: 'user', content: 'q' }, { role: 'assistant', content: 'a', media: [doc, subj] }] as never)
    expect(messages[1]).toMatchObject({ id: '1', role: 'assistant', annotations: [doc, subj] })
    expect('annotations' in messages[0]!).toBe(false)
    expect(knownMedia.get('1')).toEqual([doc, subj])
    expect(known.size).toBe(0)
  })
  it('invalid media in a saved row is ignored on the way back too (a saved row is data, not trusted)', () => {
    const { messages, knownMedia } = restoredAttachments([{ role: 'assistant', content: 'a', media: [{ kind: DOC_MEDIA_KIND, v: 1, items: [{ title: 'x', src: 'javascript:alert(1)' }] }, { kind: 'evil', v: 1 }] }] as never)
    expect('annotations' in messages[0]!).toBe(false)
    expect(knownMedia.size).toBe(0)
  })
  it('an old conversation (no media anywhere) restores exactly as before', () => {
    const { messages, knownMedia } = restoredAttachments([{ role: 'user', content: 'q' }, { role: 'assistant', content: 'a' }] as never)
    expect(messages).toEqual([{ id: '0', role: 'user', content: 'q' }, { id: '1', role: 'assistant', content: 'a' }])
    expect(knownMedia.size).toBe(0)
  })
})
