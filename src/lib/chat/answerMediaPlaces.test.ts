import { describe, it, expect } from 'vitest'
import { PLACES_ANNOTATION_KIND, readPlacesLiveView } from '@/lib/recommendation/liveView'
import { sanitizeAnswerMedia, applyMediaBudget, CONVERSATION_PAYLOAD_BYTES } from './answerMedia'
import { persistPlacesAnnotation } from '@/lib/config/product'

// Owner decision (Huy, 1/12/2026): the venue PLACE CARDS (tappy.places.v1) are saved with the assistant message too, so reopening a conversation shows the same cards without searching again. He accepts the
// data-terms risk (Serper / Google) and handles it himself; it is ONE switch (PERSIST_PLACES_ANNOTATION, default ON). The view saved is the one the live renderer reads (readPlacesLiveView), re-validated.
const action = (i: number, kind = 'map') => ({ kind, urlKind: 'direct', url: `https://www.google.com/maps/search/?api=1&query=${'Quan+An+Ngon+So+'}${i}&query_place_id=ChIJ${'x'.repeat(24)}${i}`, labelKey: 'v3.action.viewOn', platform: 'Google Maps' })
const place = (i: number, over: Record<string, unknown> = {}) => ({
  id: `place-${i}`, domain: 'food', kind: 'restaurant', name: `Quán Ăn Ngon Số ${i}`, image: `https://lh3.googleusercontent.com/p/AF1QipN${'a'.repeat(60)}${i}=w408-h306-k-no`,
  address: `${i * 7} Đường Nguyễn Huệ, Phường Bến Nghé, Quận 1, Thành phố Hồ Chí Minh`, rating: 4.4, ratingCount: 1280 + i, openingHours: '10:00 – 22:00', openNow: true, phone: '028 3822 1234',
  priceRangeText: '100.000–200.000 ₫', openingHoursWeek: { 'Thứ hai': '10:00 – 22:00', 'Thứ ba': '10:00 – 22:00', 'Thứ tư': '10:00 – 22:00', 'Thứ năm': '10:00 – 22:00', 'Thứ sáu': '10:00 – 23:00', 'Thứ bảy': '10:00 – 23:00', 'Chủ nhật': '10:00 – 22:00' },
  distanceKm: 1.2, categories: ['Nhà hàng Việt Nam', 'Quán ăn'], flags: ['wifi', 'outdoorSeating'], rank: i + 1, recommended: i === 0 ? true : undefined,
  reasons: i === 0 ? [{ code: 'rating', text: 'Đánh giá cao, nhiều lượt đánh giá' }] : [],
  actions: [action(i, 'map'), action(i, 'delivery'), { kind: 'call', urlKind: 'direct', url: 'tel:02838221234', labelKey: 'v3.action.call' }],
  ...over,
})
const view = (n = 8, over: Record<string, unknown> = {}) => ({ kind: PLACES_ANNOTATION_KIND, v: 1, domain: 'food', ranked: true, items: Array.from({ length: n }, (_, i) => place(i)), mapsSearchUrl: 'https://www.google.com/maps/search/quan+an+quan+1', picked: ['place-0', 'place-1', 'place-2'], shown: 3, ...over })
const doc = { kind: 'tappy.doc_media.v1', v: 1, items: [{ title: 'Phở', src: 'https://upload.wikimedia.org/pho.jpg', source: 'wikipedia' }] }
const places = (out: unknown[]) => out.find(a => (a as { kind: string }).kind === PLACES_ANNOTATION_KIND) as ReturnType<typeof view> | undefined

describe('collecting the place cards of an answer', () => {
  it('the final view is kept, and it is the same view the live renderer reads (round trip)', () => {
    const out = sanitizeAnswerMedia([{ kind: 'tappy.turn_status.v1', v: 1 }, view(8)])
    const stored = places(out)!
    expect(stored).toBeDefined()
    expect(readPlacesLiveView([stored])).toEqual(readPlacesLiveView([view(8)]))
    expect(stored.items).toHaveLength(8)
    expect(stored.picked).toEqual(['place-0', 'place-1', 'place-2'])
  })
  it('the LAST frame wins: a preliminary set followed by the final one saves the final; a preliminary frame alone is never saved', () => {
    const final = view(3)
    expect(places(sanitizeAnswerMedia([view(8, { preliminary: true, picked: undefined, shown: undefined }), final]))!.items).toHaveLength(3)
    expect(places(sanitizeAnswerMedia([view(8, { preliminary: true })]))).toBeUndefined()
  })
  it('a card set the server WITHHELD (a cleared frame after it) is never saved (named-venue lookups, #381)', () => {
    expect(places(sanitizeAnswerMedia([view(8), { kind: PLACES_ANNOTATION_KIND, v: 1, cleared: true }]))).toBeUndefined()
  })
  it('lands after the picture annotations: doc media, subject images, then the place cards', () => {
    const out = sanitizeAnswerMedia([view(2), doc])
    expect(out.map(a => a.kind)).toEqual(['tappy.doc_media.v1', PLACES_ANNOTATION_KIND])
  })
})

describe('what is kept of a card is re-validated', () => {
  it('only the fields the card renders survive: an unknown key is dropped; a non-https picture and a non-http link are dropped', () => {
    const dirty = view(2)
    ;(dirty.items[0] as Record<string, unknown>).evil = { script: '<img onerror=alert(1)>' }
    ;(dirty.items[0] as Record<string, unknown>).image = 'http://insecure.example/a.jpg'
    ;(dirty.items[1] as Record<string, unknown>).actions = [{ kind: 'map', urlKind: 'direct', url: 'javascript:alert(1)', labelKey: 'x' }, action(1)]
    const stored = places(sanitizeAnswerMedia([dirty]))!
    expect(JSON.stringify(stored)).not.toContain('evil')
    expect(JSON.stringify(stored)).not.toContain('insecure.example')
    expect(JSON.stringify(stored)).not.toContain('javascript:')
    expect(stored.items[1]!.actions).toHaveLength(1)
  })
  it('an item with no name is dropped; a view with no valid item is not saved; a malformed value is ignored', () => {
    expect(places(sanitizeAnswerMedia([view(0)]))).toBeUndefined()
    const noName = view(2); (noName.items[0] as Record<string, unknown>).name = ''
    expect(places(sanitizeAnswerMedia([noName]))!.items).toHaveLength(1)
    expect(sanitizeAnswerMedia([{ kind: PLACES_ANNOTATION_KIND, v: 2, items: [place(1)] }, 'x', null])).toEqual([])
  })
})

describe('size', () => {
  it('a real-shaped set of 8 cards measured: well under the per-message cap', () => {
    const n = JSON.stringify(places(sanitizeAnswerMedia([view(8)]))).length
    console.log(`places payload, 8 cards, realistic: ${n} bytes`)
    expect(n).toBeLessThan(32 * 1024)
  })
  it('a view over the per-message cap loses its LAST cards (the hidden "Xem thêm" ones) until it fits, picks and shown follow', () => {
    const fat = view(8)
    fat.items = fat.items.map((it, i) => ({ ...it, address: 'Đ'.repeat(280) + i, reasons: Array.from({ length: 6 }, (_, k) => ({ code: 'c', text: 'R'.repeat(480) + k })), actions: Array.from({ length: 6 }, (_, k) => action(i * 10 + k)) })) as never
    const stored = places(sanitizeAnswerMedia([fat]))
    expect(JSON.stringify(stored).length).toBeLessThanOrEqual(32 * 1024)
    if (stored) {
      const ids = new Set(stored.items.map(i => i.id))
      expect(stored.picked!.every(id => ids.has(id))).toBe(true)
      expect(stored.items.length).toBeLessThan(8)
      expect(stored.shown ?? 0).toBeLessThanOrEqual(stored.items.length)
    }
  })
  it('the conversation budget counts places: 40 answers with 8 cards each never push the row over 512 KB, newest kept, oldest dropped, text untouched', () => {
    const msgs = Array.from({ length: 40 }, (_, i) => ({ role: 'assistant', content: `r${i}`, media: sanitizeAnswerMedia([view(8)]) }))
    const out = applyMediaBudget(msgs) as Array<{ content: string; media?: unknown[] }>
    expect(JSON.stringify(out).length).toBeLessThan(CONVERSATION_PAYLOAD_BYTES)
    expect(out[39]!.media).toBeDefined()
    expect(out[0]!.media).toBeUndefined()
    expect(out.map(m => m.content)).toEqual(msgs.map(m => m.content))
  })
})

describe('the single switch: PERSIST_PLACES_ANNOTATION (default ON)', () => {
  it('is on by default and off only for false / 0', () => {
    expect(persistPlacesAnnotation({})).toBe(true)
    expect(persistPlacesAnnotation({ PERSIST_PLACES_ANNOTATION: 'true' })).toBe(true)
    expect(persistPlacesAnnotation({ PERSIST_PLACES_ANNOTATION: 'false' })).toBe(false)
    expect(persistPlacesAnnotation({ PERSIST_PLACES_ANNOTATION: '0' })).toBe(false)
  })
  it('off: no place card is kept (the other pictures still are)', () => {
    const out = sanitizeAnswerMedia([doc, view(4)], { places: false })
    expect(out.map(a => a.kind)).toEqual(['tappy.doc_media.v1'])
  })
})
