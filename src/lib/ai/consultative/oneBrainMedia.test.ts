import { describe, it, expect } from 'vitest'
import { oneBrainMediaStream, answerShapeCounts } from './oneBrainMedia'
import type { UnderstandResult } from '@/lib/ai/answerV4/understand'
import type { DocMediaResult } from '@/lib/ai/answerV4/docMedia'

const U: UnderstandResult = { u: { reply_language: 'vi', intent: 'knowledge', needs_fresh_data: false, wants_figures: false, sensitivity: 'none', answer_shape: 'explanation', item_kind: 'none', entities: [{ name: 'Chiến dịch X', type: 'event', wiki_title: 'X' }] }, ms: 5, usd: 0.0001 }
const ENTITY = { v: 1 as const, kind: 'entity' as const, entity: { name: 'Chiến dịch X', summary: 'Một sự kiện.', image: 'https://upload.wikimedia.org/a.jpg', href: 'https://vi.wikipedia.org/wiki/X', source: 'Wikipedia' } }
const body = (lines: string[]) => new ReadableStream<Uint8Array>({ start(c) { const e = new TextEncoder(); for (const l of lines) c.enqueue(e.encode(l)); c.close() } })
const read = async (s: ReadableStream<Uint8Array>) => new Response(s).text()
const ANSWER = ['0:"Mở đầu. "\n', '0:"Phần hai."\n', 'e:{"finishReason":"stop"}\n', 'd:{"finishReason":"stop"}\n']

describe('answerShapeCounts', () => {
  it('counts quote lines and markdown tables, never words', () => {
    const text = ['Mở đầu.', '', '| A | B |', '|---|:--:|', '| 1 | 2 |', '', '> Điều đáng nhớ.', '', 'Bình thường > không phải quote', '', '| X | Y |', '| --- | --- |', '| 3 | 4 |'].join('\n')
    expect(answerShapeCounts(text)).toEqual({ chars: text.length, quotes: 1, md_tables: 2 })
    expect(answerShapeCounts('Canberra.')).toEqual({ chars: 9, quotes: 0, md_tables: 0 })
  })
})

describe('oneBrainMediaStream', () => {
  it('passes the answer through and puts the subject card and the item pictures BEFORE the finish frame; the resolver reads the whole answer', async () => {
    let seen = ''
    const resolve = async (_u: unknown, answer: string): Promise<DocMediaResult> => {
      seen = answer
      return { block: ENTITY as never, annotation: { kind: 'tappy.doc_media.v1', v: 1, items: [{ title: 'Món A', src: 'https://upload.wikimedia.org/b.jpg', source: 'wikipedia' }] }, webImages: 0, trace: {} }
    }
    const logs: Array<Record<string, unknown>> = []
    const out = await read(oneBrainMediaStream(body(ANSWER), { understanding: Promise.resolve(U), cardTurn: () => false, resolve: resolve as never, log: l => logs.push(l) }))
    expect(seen).toBe('Mở đầu. Phần hai.')
    const lines = out.trim().split('\n')
    expect(lines.slice(0, 3)).toEqual(['0:"Mở đầu. "', '0:"Phần hai."', 'e:{"finishReason":"stop"}'])
    expect(JSON.parse(lines[3].slice(2))).toContain('[TAPPY_MEDIA]')
    expect(lines[4].startsWith('8:')).toBe(true)
    expect(lines[5]).toBe('d:{"finishReason":"stop"}')
    expect(logs[0]).toMatchObject({ type: 'tappyai_one_brain_media', block: 'entity', item_images: 1 })
  })
  it('a card turn asks for no item pictures', async () => {
    let skipItems: boolean | undefined
    const resolve = async (_u: unknown, _a: string, o: { skipItems?: boolean }): Promise<DocMediaResult> => { skipItems = o.skipItems; return { block: null, annotation: null, webImages: 0, trace: {} } }
    await read(oneBrainMediaStream(body(ANSWER), { understanding: Promise.resolve(U), cardTurn: () => true, resolve: resolve as never }))
    expect(skipItems).toBe(true)
  })
  it('no understanding, an error or the deadline: the answer and the finish frame exactly as they came, no picture', async () => {
    const plain = ANSWER.join('')
    expect(await read(oneBrainMediaStream(body(ANSWER), { understanding: Promise.resolve({ u: null, ms: 1, usd: 0, error: 'x' }), cardTurn: () => false }))).toBe(plain)
    const boom = async (): Promise<DocMediaResult> => { throw new Error('boom') }
    expect(await read(oneBrainMediaStream(body(ANSWER), { understanding: Promise.resolve(U), cardTurn: () => false, resolve: boom as never }))).toBe(plain)
    const slow = () => new Promise<DocMediaResult>(r => setTimeout(() => r({ block: ENTITY as never, annotation: null, webImages: 0, trace: {} }), 200))
    const logs: Array<Record<string, unknown>> = []
    expect(await read(oneBrainMediaStream(body(ANSWER), { understanding: Promise.resolve(U), cardTurn: () => false, resolve: slow as never, deadlineMs: 20, log: l => logs.push(l) }))).toBe(plain)
    expect(logs[0]).toMatchObject({ skipped: 'deadline' })
  })
  it('a line split across chunks is decoded whole; an invalid media block is dropped', async () => {
    const split = ['0:"Mở ', 'đầu."\n', 'd:{"finishReason":"stop"}\n']
    let seen = ''
    const resolve = async (_u: unknown, a: string): Promise<DocMediaResult> => { seen = a; return { block: { v: 1, kind: 'entity', entity: { name: 'x', image: 'javascript:alert(1)' } } as never, annotation: null, webImages: 0, trace: {} } }
    const out = await read(oneBrainMediaStream(body(split), { understanding: Promise.resolve(U), cardTurn: () => false, resolve: resolve as never }))
    expect(seen).toBe('Mở đầu.')
    expect(out).not.toContain('javascript:')
    expect(out).not.toContain('TAPPY_MEDIA')
  })
  it('the declared subject cards get their pictures in one frame before the finish frame; the trace says the shape and the declared blocks', async () => {
    const none = async (): Promise<DocMediaResult> => ({ block: null, annotation: null, webImages: 0, trace: {} })
    const logs: Array<Record<string, unknown>> = []
    const out = await read(oneBrainMediaStream(body(ANSWER), {
      understanding: Promise.resolve(U), cardTurn: () => false, resolve: none as never, log: l => logs.push(l),
      subjects: () => [{ name: 'Be', hint: 'Grab và Be' }, { name: 'Grab' }],
      declared: () => ['profiles'],
      subjectDeps: { verify: async (xs: unknown[]) => xs.map(() => true), wiki: async (s: string) => (s === 'Grab' ? ({ name: 'Grab', summary: 'x', image: 'https://upload.wikimedia.org/g.png', href: 'https://vi.wikipedia.org/wiki/Grab', source: 'Wikipedia' } as never) : null), webImages: async (q: string) => [`https://img.example.com/${encodeURIComponent(q)}.jpg`] },
    }))
    const lines = out.trim().split('\n')
    const frame = lines.find(l => l.startsWith('8:') && l.includes('tappy.subject_images.v1'))
    expect(frame).toBeTruthy()
    // only the subject Wikipedia cannot illustrate gets a web picture; the query carries the comparison's own title
    expect(JSON.parse(frame!.slice(2))[0].images).toEqual([{ name: 'Be', src: 'https://img.example.com/Be%20Grab%20v%C3%A0%20Be.jpg' }])
    expect(lines.indexOf(frame!)).toBeLessThan(lines.indexOf('d:{"finishReason":"stop"}'))
    expect(logs[0]).toMatchObject({ shape: 'explanation', declared: ['profiles'], subject_images: 1 })
  })
  it('6/12: a comparison whose declared table has one column per listing is sent with one column per named subject (any question, nothing named in the code)', async () => {
    const none = async (): Promise<DocMediaResult> => ({ block: null, annotation: null, webImages: 0, trace: {} })
    const sent = { presentation: { v: 1 as const, blocks: [{ id: 'cmp', type: 'compare' as const, columns: ['Case Alpha One', 'Case Alpha Two', 'Case Beta One'], rows: [{ label: 'Giá', cells: ['1', '2', '3'] }] }] }, links: {} }
    const cmp = { ...U, u: { ...U.u!, answer_shape: 'comparison' as const, entities: [{ name: 'Alpha', type: 'organization', wiki_title: null }, { name: 'Beta', type: 'organization', wiki_title: null }] } } as UnderstandResult
    const out = await read(oneBrainMediaStream(body(ANSWER), { understanding: Promise.resolve(cmp), cardTurn: () => false, resolve: none as never, sentPresentation: () => sent as never }))
    const frame = out.trim().split('\n').find(l => l.startsWith('8:') && l.includes('"compare"'))!
    const table = JSON.parse(frame.slice(2))[0].presentation.blocks.find((b: { type: string }) => b.type === 'compare')
    expect(table.columns).toEqual(['Alpha', 'Beta'])
    expect(table.rows[0].cells).toEqual(['1 · 2', '3'])
  })
  describe('06/12: a shopping turn that ends with no product card gets the cards the server holds for the thread', () => {
    const none = async (): Promise<DocMediaResult> => ({ block: null, annotation: null, webImages: 0, trace: {} })
    const shopping = (entities: Array<{ name: string; type: string; wiki_title: string | null }> = []) => ({ ...U, u: { ...U.u!, intent: 'shopping' as const, entities } }) as UnderstandResult
    const MARKER = '[TAPPY_SHOPPING]{"cards":1}[/TAPPY_SHOPPING]'
    it('shopping intent, no card on the turn, no new product named: the cards ride in a text frame before the finish frame', async () => {
      let asked = 0
      const out = await read(oneBrainMediaStream(body(ANSWER), { understanding: Promise.resolve(shopping()), cardTurn: () => false, resolve: none as never, backstopCards: async () => { asked++; return MARKER } }))
      const lines = out.trim().split('\n')
      expect(asked).toBe(1)
      const i = lines.findIndex(l => l.startsWith('0:') && l.includes('TAPPY_SHOPPING'))
      expect(i).toBeGreaterThan(-1)
      expect(JSON.parse(lines[i].slice(2))).toContain(MARKER)
      expect(i).toBeLessThan(lines.indexOf('d:{"finishReason":"stop"}'))
    })
    it('the callback is told whether the message names a new product (a search run by THIS turn is still used, a stored one is not)', async () => {
      const seen: boolean[] = []
      const backstopCards = async (c: { newProductNamed: boolean }) => { seen.push(c.newProductNamed); return null }
      await read(oneBrainMediaStream(body(ANSWER), { understanding: Promise.resolve(shopping([{ name: 'Một món', type: 'product', wiki_title: null }])), cardTurn: () => false, resolve: none as never, backstopCards }))
      await read(oneBrainMediaStream(body(ANSWER), { understanding: Promise.resolve(shopping()), cardTurn: () => false, resolve: none as never, backstopCards }))
      expect(seen).toEqual([true, false])
    })
    it('a turn that already shows cards or has a different intent: nothing is added and nothing is asked', async () => {
      let asked = 0
      const backstopCards = async () => { asked++; return MARKER }
      const withCards = await read(oneBrainMediaStream(body(ANSWER), { understanding: Promise.resolve(shopping()), cardTurn: () => true, resolve: none as never, backstopCards }))
      const advice = await read(oneBrainMediaStream(body(ANSWER), { understanding: Promise.resolve(U), cardTurn: () => false, resolve: none as never, backstopCards }))
      for (const o of [withCards, advice]) expect(o).not.toContain('TAPPY_SHOPPING')
      expect(asked).toBe(0)
    })
    it('nothing held for the thread, or a failure: the answer goes out exactly as it came', async () => {
      const plain = ANSWER.join('')
      expect(await read(oneBrainMediaStream(body(ANSWER), { understanding: Promise.resolve(shopping()), cardTurn: () => false, resolve: none as never, backstopCards: async () => null }))).toBe(plain)
      expect(await read(oneBrainMediaStream(body(ANSWER), { understanding: Promise.resolve(shopping()), cardTurn: () => false, resolve: none as never, backstopCards: async () => { throw new Error('boom') } }))).toBe(plain)
    })
  })
  it('the declared gallery gets its pictures in the same frame, under "gallery", before the finish frame', async () => {
    const none = async (): Promise<DocMediaResult> => ({ block: null, annotation: null, webImages: 0, trace: {} })
    const logs: Array<Record<string, unknown>> = []
    const out = await read(oneBrainMediaStream(body(ANSWER), {
      understanding: Promise.resolve(U), cardTurn: () => false, resolve: none as never, log: l => logs.push(l),
      gallery: () => [{ caption: 'Model S', query: 'Tesla Model S' }, { caption: 'Model 3', query: 'Tesla Model 3' }],
      subjectDeps: { verify: async (xs: unknown[]) => xs.map(() => true), webImages: async (q: string) => [`https://img.example.com/${encodeURIComponent(q)}.jpg`] },
    }))
    const lines = out.trim().split('\n')
    const frame = lines.find(l => l.startsWith('8:') && l.includes('tappy.subject_images.v1'))!
    expect(JSON.parse(frame.slice(2))[0].gallery.map((g: { name: string }) => g.name)).toEqual(['Model S', 'Model 3'])
    expect(lines.indexOf(frame)).toBeLessThan(lines.indexOf('d:{"finishReason":"stop"}'))
    expect(logs[0]).toMatchObject({ gallery_images: 2, subject_images: 0 })
  })
  it('a turn with no declared subject cards sends no subject frame', async () => {
    const none = async (): Promise<DocMediaResult> => ({ block: null, annotation: null, webImages: 0, trace: {} })
    const out = await read(oneBrainMediaStream(body(ANSWER), { understanding: Promise.resolve(U), cardTurn: () => false, resolve: none as never }))
    expect(out).not.toContain('tappy.subject_images.v1')
  })
})
