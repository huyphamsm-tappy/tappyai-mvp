import { describe, it, expect } from 'vitest'
import { DOC_MEDIA_KIND } from '@/lib/answerDoc/media'
import { SUBJECT_IMAGES_KIND } from '@/lib/answerDoc/subjectImages'
import { sanitizeAnswerMedia, applyMediaBudget, ANSWER_MEDIA_MAX_TOTAL_BYTES, CONVERSATION_PAYLOAD_BYTES } from './answerMedia'

// Owner 1/12/2026: the pictures INSIDE an answer (item pictures, subject cards, gallery, itinerary stops) vanished when a conversation was reopened: they travelled only as live annotations. The saved
// assistant message now carries `media`: the SAME sanitized annotations, as REFERENCES (https URLs and the names they belong to), never bytes. Place cards are NOT included (Google Places storage terms:
// the place annotation is deliberately never stored, see EMIT_PLACES_ANNOTATION).
const doc = (n = 2) => ({ kind: DOC_MEDIA_KIND, v: 1, items: Array.from({ length: n }, (_, i) => ({ title: `Món ${i}`, src: `https://upload.wikimedia.org/a${i}.jpg`, source: 'wikipedia' })) })
const subj = () => ({ kind: SUBJECT_IMAGES_KIND, v: 1, images: [{ name: 'Phở Thìn', src: 'https://images.example.com/pho.jpg' }], gallery: [{ name: 'Chợ', src: 'https://images.example.com/cho.jpg' }], stops: [{ name: 'Hồ Gươm', src: 'https://images.example.com/hg.jpg' }] })
const places = { kind: 'tappy.places.v1', v: 1, items: [{ name: 'Quán X', photos: ['https://photo.example/x.jpg'] }] }
const status = { kind: 'tappy.turn_status.v1', v: 1 }

describe('sanitizeAnswerMedia', () => {
  it('keeps the picture annotations and the place card among a message\'s annotations, re-validated; status and anything else are never kept; the place card is reduced to the fields the card renders', () => {
    const out = sanitizeAnswerMedia([status, doc(), places, subj(), 'x', null, 7])
    expect(out.map(a => a.kind)).toEqual([DOC_MEDIA_KIND, SUBJECT_IMAGES_KIND, 'tappy.places.v1'])
    expect(JSON.stringify(out)).not.toContain('photo.example')   // `photos` is not a field of a card
    expect(JSON.stringify(out)).toContain('Quán X')
    expect(JSON.stringify(out)).not.toContain('turn_status')
  })
  it('with the place switch off the same input keeps only the pictures', () => {
    expect(sanitizeAnswerMedia([status, doc(), places, subj()], { places: false }).map(a => a.kind)).toEqual([DOC_MEDIA_KIND, SUBJECT_IMAGES_KIND])
  })
  it('an unsafe or invalid picture URL is dropped by the existing validators (http, javascript:, data:, too long); a message left with nothing has no media', () => {
    const bad = { kind: DOC_MEDIA_KIND, v: 1, items: [{ title: 'a', src: 'http://insecure.example/a.jpg' }, { title: 'b', src: 'javascript:alert(1)' }, { title: 'c', src: 'data:image/png;base64,AAAA' }, { title: 'd', src: `https://x.example/${'a'.repeat(3000)}` }] }
    expect(sanitizeAnswerMedia([bad])).toEqual([])
    expect(sanitizeAnswerMedia('not a list')).toEqual([])
    expect(sanitizeAnswerMedia(undefined)).toEqual([])
  })
  it('at most one annotation per kind (the last valid one wins, like the live reader) and the order is stable: doc media then subject images', () => {
    const out = sanitizeAnswerMedia([subj(), doc(1), doc(3)])
    expect(out.map(a => a.kind)).toEqual([DOC_MEDIA_KIND, SUBJECT_IMAGES_KIND])
    expect((out[0] as { items: unknown[] }).items).toHaveLength(3)
  })
  it('is idempotent: sanitizing what was already sanitized changes nothing (server re-validates what the client sent)', () => {
    const once = sanitizeAnswerMedia([doc(), subj()])
    expect(sanitizeAnswerMedia(once)).toEqual(once)
  })
  it('stays small: a single message never carries more than 24 KB of media', () => {
    const fat = { kind: DOC_MEDIA_KIND, v: 1, items: Array.from({ length: 8 }, (_, i) => ({ title: `T${i}`, src: `https://x.example/${'p'.repeat(1900)}${i}`, source: 'web', href: `https://en.wikipedia.org/wiki/${'q'.repeat(1900)}` })) }
    const out = sanitizeAnswerMedia([fat, subj()])
    expect(JSON.stringify(out).length).toBeLessThanOrEqual(24 * 1024)
  })
})

describe('applyMediaBudget: saving media must never make a conversation too big to save', () => {
  const msg = (role: string, content: string, media?: unknown[]) => ({ role, content, ...(media ? { media } : {}) })
  const big = (n: number) => 'x'.repeat(n)
  it('keeps every message\'s media when the conversation is small', () => {
    const ms = [msg('user', 'hi'), msg('assistant', 'a', sanitizeAnswerMedia([doc()])), msg('assistant', 'b', sanitizeAnswerMedia([subj()]))]
    expect(applyMediaBudget(ms)).toEqual(ms)
  })
  it('drops the OLDEST media first when the total is over its own cap, never the newest, and leaves the text untouched', () => {
    const docFat = () => ({ kind: DOC_MEDIA_KIND, v: 1, items: Array.from({ length: 8 }, (_, i) => ({ title: `F${i}`, src: `https://x.example/${'p'.repeat(1500)}${i}`, source: 'web' })) })
    const many = Array.from({ length: 30 }, (_, i) => msg('assistant', `r${i}`, sanitizeAnswerMedia([docFat()])))
    const out = applyMediaBudget(many) as Array<{ content: string; media?: unknown[] }>
    const size = JSON.stringify(out.map(m => m.media ?? [])).length
    expect(size).toBeLessThanOrEqual(ANSWER_MEDIA_MAX_TOTAL_BYTES + 200)
    expect(out[29]!.media).toBeDefined()           // the newest keeps its pictures
    expect(out[0]!.media).toBeUndefined()          // the oldest lost them
    expect(out.map(m => m.content)).toEqual(many.map(m => m.content))
  })
  it('a conversation already close to the 512 KB cap keeps no media at all, so the pictures can never turn a save into a 413', () => {
    const nearly = [msg('user', big(CONVERSATION_PAYLOAD_BYTES - 3000)), msg('assistant', 'a', sanitizeAnswerMedia([doc(8)]))]
    const out = applyMediaBudget(nearly) as Array<{ media?: unknown }>
    expect(out[1]!.media).toBeUndefined()
    expect(JSON.stringify(out).length).toBeLessThanOrEqual(CONVERSATION_PAYLOAD_BYTES)
  })
  it('passes a value that is not a list through, and never mutates its input', () => {
    expect(applyMediaBudget('nope' as never)).toBe('nope')
    const ms = [msg('assistant', 'a', sanitizeAnswerMedia([doc()]))]
    const copy = JSON.stringify(ms)
    applyMediaBudget(ms)
    expect(JSON.stringify(ms)).toBe(copy)
  })
})
