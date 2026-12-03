// 3/12/2026: a famous person / company / place gets a structured `profiles` block from the server (Wikipedia words, Wikidata facts), for a client that asks for it.
import { describe, it, expect } from 'vitest'
import { entityProfilesFromCard, wikiTitleOf } from './entityProfilesBlock'
import { oneBrainMediaStream } from './oneBrainMedia'
import { readPresentationFrame } from '@/lib/presentation/read'
import type { UnderstandResult } from '@/lib/ai/answerV4/understand'
import type { DocMediaResult } from '@/lib/ai/answerV4/docMedia'

const MUSK = { v: 1 as const, kind: 'entity' as const, entity: { name: 'Elon Musk', summary: 'Elon Reeve Musk là một doanh nhân. Ông sinh năm 1971 tại Pretoria. Ông sáng lập SpaceX.', image: 'https://upload.wikimedia.org/musk.jpg', href: 'https://vi.wikipedia.org/wiki/Elon_Musk', source: 'Wikipedia' as const } }
const FACTS = { wikidata: 'https://www.wikidata.org/wiki/Q317521', facts: [{ label: 'Quốc tịch', value: 'Hoa Kỳ' }, { label: 'Sinh', value: '28 tháng 6, 1971' }, { label: 'Nghề nghiệp', value: 'Doanh nhân' }] }
const deps = { facts: async () => FACTS }

describe('wikiTitleOf', () => {
  it('reads language and title from an article link only', () => {
    expect(wikiTitleOf('https://vi.wikipedia.org/wiki/Elon_Musk')).toEqual({ wiki: 'vi', title: 'Elon Musk' })
    expect(wikiTitleOf('https://en.wikipedia.org/wiki/SpaceX')).toEqual({ wiki: 'en', title: 'SpaceX' })
    expect(wikiTitleOf('https://evil.example.com/wiki/Elon_Musk')).toBeNull()
    expect(wikiTitleOf('https://vi.wikipedia.org/w/index.php?title=X')).toBeNull()
    expect(wikiTitleOf(undefined)).toBeNull()
  })
})

describe('entityProfilesFromCard', () => {
  it('builds name, one-line description, introduction, timeline facts first, sources and the picture', async () => {
    const out = await entityProfilesFromCard(MUSK, 'vi', deps)
    const block = out!.presentation.blocks[0]
    expect(block.type).toBe('profiles')
    const item = (block as { items: Array<{ name: string; subtitle?: string; points: Array<{ lead?: string; text: string }>; sources?: string[] }> }).items[0]
    expect(item.name).toBe('Elon Musk')
    expect(item.subtitle).toBe('Elon Reeve Musk là một doanh nhân.')
    expect(item.points[0]).toMatchObject({ lead: 'Giới thiệu' })
    // the fact with a year is the timeline: it comes before the others
    expect(item.points.map(p => p.lead)).toEqual(['Giới thiệu', 'Sinh', 'Quốc tịch', 'Nghề nghiệp'])
    expect(item.sources).toEqual(['Wikipedia', 'Wikidata'])
    expect(out!.images).toEqual([{ name: 'Elon Musk', src: 'https://upload.wikimedia.org/musk.jpg' }])
  })
  it('without Wikidata facts the card is still built from Wikipedia alone', async () => {
    const out = await entityProfilesFromCard(MUSK, 'vi', { facts: async () => null })
    const item = (out!.presentation.blocks[0] as { items: Array<{ sources?: string[] }> }).items[0]
    expect(item.sources).toEqual(['Wikipedia'])
  })
  it('a lookup that throws, a non-entity card or no card gives null / no facts, never an error', async () => {
    expect(await entityProfilesFromCard(null, 'vi', deps)).toBeNull()
    expect(await entityProfilesFromCard({ v: 1, kind: 'topic', topic: 'weather' } as never, 'vi', deps)).toBeNull()
    const out = await entityProfilesFromCard(MUSK, 'vi', { facts: async () => { throw new Error('boom') } })
    expect(out).not.toBeNull()
  })
  it('several entities of a comparison give one card each', async () => {
    const two = { v: 1 as const, kind: 'entities' as const, entities: [MUSK.entity, { ...MUSK.entity, name: 'Jeff Bezos', href: 'https://vi.wikipedia.org/wiki/Jeff_Bezos' }] }
    const out = await entityProfilesFromCard(two, 'vi', deps)
    expect((out!.presentation.blocks[0] as { items: unknown[] }).items).toHaveLength(2)
  })
})

describe('the picture step sends it only to a client that asks, and merges instead of replacing', () => {
  const U: UnderstandResult = { u: { reply_language: 'vi', intent: 'knowledge', needs_fresh_data: false, wants_figures: false, sensitivity: 'none', answer_shape: 'explanation', item_kind: 'none', entities: [{ name: 'Elon Musk', type: 'person', wiki_title: 'Elon Musk' }] }, ms: 5, usd: 0 }
  const ANSWER = ['0:"Elon Musk là ai."\n', 'd:{"finishReason":"stop"}\n']
  const body = (lines: string[]) => new ReadableStream<Uint8Array>({ start(c) { const e = new TextEncoder(); for (const l of lines) c.enqueue(e.encode(l)); c.close() } })
  const resolve = async (): Promise<DocMediaResult> => ({ block: MUSK as never, annotation: null, webImages: 0, trace: {} })
  const run = async (o: Record<string, unknown>) => {
    const text = await new Response(oneBrainMediaStream(body(ANSWER), { understanding: Promise.resolve(U), cardTurn: () => false, resolve: resolve as never, profileDeps: deps, ...o } as never)).text()
    return text.trim().split('\n').filter(l => l.startsWith('8:')).map(l => JSON.parse(l.slice(2)) as unknown[])
  }

  it('a client that did not ask gets no profiles frame (the Wikipedia card is its card)', async () => {
    const frames = await run({ serverProfiles: false })
    expect(frames.flat().some(a => (a as { kind?: string }).kind === 'tappy.presentation.v1')).toBe(false)
  })
  it('a client that asked gets a presentation frame with the profiles block and the picture frame', async () => {
    const frames = (await run({ serverProfiles: true })).flat() as Array<{ kind: string }>
    const p = readPresentationFrame(frames)
    expect(p!.presentation.blocks.map(b => b.type)).toEqual(['profiles'])
    expect(frames.some(a => a.kind === 'tappy.subject_images.v1')).toBe(true)
  })
  it('the blocks the turn already sent stay in the last frame (a client reads the last one only)', async () => {
    const sent = { presentation: { v: 1 as const, blocks: [{ id: 'g', type: 'gallery' as const, items: [{ caption: 'Anh', query: 'Elon Musk' }, { caption: 'Anh hai', query: 'Elon Musk 2024' }] }] }, links: {} }
    const frames = (await run({ serverProfiles: true, sentPresentation: () => sent })).flat()
    expect(readPresentationFrame(frames)!.presentation.blocks.map(b => b.type)).toEqual(['gallery', 'profiles'])
  })
  it('a profiles block the model declared itself is not replaced', async () => {
    const frames = (await run({ serverProfiles: true, declared: () => ['profiles'] })).flat() as Array<{ kind: string }>
    expect(frames.some(a => a.kind === 'tappy.presentation.v1')).toBe(false)
  })
})
