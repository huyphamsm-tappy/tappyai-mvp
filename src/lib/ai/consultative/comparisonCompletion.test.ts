// 6/12/2026: whatever the domain, a comparison of N subjects ends with N profile cards and ONE table whose columns are those subjects.
import { describe, it, expect } from 'vitest'
import { completeComparison, compareFromProfiles } from './comparisonCompletion'
import { parsePresentation, type Presentation, type ProfileItem } from '@/lib/presentation/contract'
import type { MediaBlock, MediaEntity } from '@/lib/media/mediaHosts'
import { oneBrainMediaStream } from './oneBrainMedia'
import { readPresentationFrame } from '@/lib/presentation/read'
import type { UnderstandResult } from '@/lib/ai/answerV4/understand'
import type { DocMediaResult } from '@/lib/ai/answerV4/docMedia'

const ent = (name: string, summary: string, slug = name.replace(/ /g, '_')): MediaEntity => ({ name, summary, image: `https://upload.wikimedia.org/${slug}.jpg`, href: `https://vi.wikipedia.org/wiki/${slug}`, source: 'Wikipedia' })
const card = (...es: MediaEntity[]): MediaBlock => ({ v: 1, kind: 'entities', entities: es })

// one fact set per subject: labels differ between domains and between subjects (a subject may lack a fact the other has)
const FACTS: Record<string, Array<{ label: string; value: string }>> = {
  'Nghệ sĩ A': [{ label: 'Sinh', value: '1 tháng 1, 1980' }, { label: 'Quốc tịch', value: 'Hàn Quốc' }],
  'Nghệ sĩ B': [{ label: 'Sinh', value: '2 tháng 2, 1986' }, { label: 'Quốc tịch', value: 'Hàn Quốc' }, { label: 'Chiều cao', value: '1,65 m' }],
  'Điện thoại X': [{ label: 'Ra mắt', value: '2026' }, { label: 'Hãng', value: 'Alpha' }],
  'Điện thoại Y': [{ label: 'Ra mắt', value: '2025' }, { label: 'Hãng', value: 'Beta' }],
  'Công ty M': [{ label: 'Thành lập', value: '1998' }, { label: 'Trụ sở', value: 'Hà Nội' }],
  'Công ty N': [{ label: 'Thành lập', value: '2004' }, { label: 'Trụ sở', value: 'Hồ Chí Minh' }],
  'Quán P': [{ label: 'Mở cửa', value: '2015' }],
  'Quán Q': [{ label: 'Mở cửa', value: '2019' }, { label: 'Khu vực', value: 'Quận 3' }],
  'Điểm đến S': [{ label: 'Diện tích', value: '120 km²' }, { label: 'Dân số', value: '200.000' }],
  'Điểm đến T': [{ label: 'Diện tích', value: '340 km²' }, { label: 'Dân số', value: '90.000' }],
}
const deps = { facts: async (title: string) => { const name = title.replace(/_/g, ' '); const f = FACTS[name]; return f ? { wikidata: 'https://www.wikidata.org/wiki/Q1', facts: f } : null } }
const summary = (n: string) => `${n} là một chủ thể. Đây là phần giới thiệu về ${n}.`

const DOMAINS: Array<[string, string, string]> = [
  ['hai nghệ sĩ', 'Nghệ sĩ A', 'Nghệ sĩ B'],
  ['hai điện thoại', 'Điện thoại X', 'Điện thoại Y'],
  ['hai công ty', 'Công ty M', 'Công ty N'],
  ['hai quán', 'Quán P', 'Quán Q'],
  ['hai điểm đến', 'Điểm đến S', 'Điểm đến T'],
]

const profilesOf = (p: Presentation) => p.blocks.filter(b => b.type === 'profiles') as Array<{ type: 'profiles'; items: ProfileItem[] }>
const comparesOf = (p: Presentation) => p.blocks.filter(b => b.type === 'compare') as Array<{ type: 'compare'; columns: string[]; rows: Array<{ label: string; cells: string[] }> }>

describe('a comparison of two subjects, in any domain', () => {
  for (const [domain, a, b] of DOMAINS) {
    const c = card(ent(a, summary(a)), ent(b, summary(b)))

    it(`${domain}: nothing declared, client asked for the server's blocks → 2 cards + 1 table with the two subjects as columns`, async () => {
      const out = await completeComparison({ shape: 'comparison', sent: null, card: c, ui: 'vi', serverProfiles: true, deps })
      expect(out).not.toBeNull()
      const profiles = profilesOf(out!.presentation), compares = comparesOf(out!.presentation)
      expect(profiles).toHaveLength(1)
      expect(profiles[0].items.map(i => i.name)).toEqual([a, b])
      expect(compares).toHaveLength(1)
      expect(compares[0].columns).toEqual([a, b])
      expect(compares[0].rows.length).toBeGreaterThan(0)
      for (const r of compares[0].rows) expect(r.cells).toHaveLength(2)
      expect(out!.images.map(i => i.name).sort()).toEqual([a, b].sort())
    })

    it(`${domain}: the model declared ONE card and no table (the fact check thinned it) → the missing subject and the table are added`, async () => {
      const declared = parsePresentation({ v: 1, blocks: [{ id: 'prof1', type: 'profiles', items: [{ name: b, points: [{ lead: 'Điểm chính', text: 'Do mô hình viết' }] }] }] })!
      const out = await completeComparison({ shape: 'comparison', sent: declared, card: c, ui: 'vi', serverProfiles: false, deps })
      expect(out).not.toBeNull()
      const items = profilesOf(out!.presentation)[0].items
      expect(items.map(i => i.name)).toEqual([a, b])
      // the model's own item is kept, not replaced by the server's
      expect(items[1].points).toEqual([{ lead: 'Điểm chính', text: 'Do mô hình viết' }])
      expect(profilesOf(out!.presentation)[0]).toMatchObject({ type: 'profiles' })
      expect(comparesOf(out!.presentation)).toHaveLength(1)
      expect(comparesOf(out!.presentation)[0].columns).toEqual([a, b])
    })

    it(`${domain}: a table the model already declared is left as the model wrote it`, async () => {
      const declared = parsePresentation({ v: 1, blocks: [
        { id: 'prof1', type: 'profiles', items: [{ name: a, points: [{ text: 'x' }] }] },
        { id: 'cmp1', type: 'compare', columns: [a, b], rows: [{ label: 'Tiêu chí', cells: ['1', '2'] }] },
      ] })!
      const out = await completeComparison({ shape: 'comparison', sent: declared, card: c, ui: 'vi', serverProfiles: false, deps })
      const compares = comparesOf(out!.presentation)
      expect(compares).toHaveLength(1)
      expect(compares[0].rows).toEqual([{ label: 'Tiêu chí', cells: ['1', '2'] }])
      expect(profilesOf(out!.presentation)[0].items.map(i => i.name)).toEqual([a, b])
    })
  }

  it('three subjects: three cards and a table with three columns; a fact one subject lacks is "—"', async () => {
    const c = card(ent('Nghệ sĩ A', summary('Nghệ sĩ A')), ent('Nghệ sĩ B', summary('Nghệ sĩ B')), ent('Công ty M', summary('Công ty M')))
    const out = await completeComparison({ shape: 'comparison', sent: null, card: c, ui: 'vi', serverProfiles: true, deps })
    expect(profilesOf(out!.presentation)[0].items).toHaveLength(3)
    const t = comparesOf(out!.presentation)[0]
    expect(t.columns).toHaveLength(3)
    const height = t.rows.find(r => r.label === 'Chiều cao')!
    expect(height.cells).toEqual(['—', '1,65 m', '—'])
  })

  it('is not a comparison, or has fewer than two subjects, or the client asked for nothing and the model declared nothing: nothing is added', async () => {
    const two = card(ent('Nghệ sĩ A', summary('Nghệ sĩ A')), ent('Nghệ sĩ B', summary('Nghệ sĩ B')))
    expect(await completeComparison({ shape: 'explanation', sent: null, card: two, ui: 'vi', serverProfiles: true, deps })).toBeNull()
    expect(await completeComparison({ shape: undefined, sent: null, card: two, ui: 'vi', serverProfiles: true, deps })).toBeNull()
    expect(await completeComparison({ shape: 'comparison', sent: null, card: card(ent('Nghệ sĩ A', summary('Nghệ sĩ A'))), ui: 'vi', serverProfiles: true, deps })).toBeNull()
    expect(await completeComparison({ shape: 'comparison', sent: null, card: { v: 1, kind: 'entity', entity: ent('Nghệ sĩ A', summary('Nghệ sĩ A')) }, ui: 'vi', serverProfiles: true, deps })).toBeNull()
    expect(await completeComparison({ shape: 'comparison', sent: null, card: two, ui: 'vi', serverProfiles: false, deps })).toBeNull()
    expect(await completeComparison({ shape: 'comparison', sent: null, card: null, ui: 'vi', serverProfiles: true, deps })).toBeNull()
  })

  it('a subject the lookups cannot describe is skipped; with fewer than two left nothing is added', async () => {
    const c = card(ent('Nghệ sĩ A', summary('Nghệ sĩ A')), { name: 'Không rõ', summary: '', href: 'https://vi.wikipedia.org/wiki/Khong_ro', source: 'Wikipedia' })
    expect(await completeComparison({ shape: 'comparison', sent: null, card: c, ui: 'vi', serverProfiles: true, deps })).toBeNull()
  })
})

describe('through the picture step (the frame a client reads last)', () => {
  const a = 'Nghệ sĩ A', b = 'Nghệ sĩ B'
  const U = (shape: string): UnderstandResult => ({ u: { reply_language: 'vi', intent: 'comparison', needs_fresh_data: false, wants_figures: false, sensitivity: 'none', answer_shape: shape, item_kind: 'person', entities: [{ name: a, type: 'person', wiki_title: a }, { name: b, type: 'person', wiki_title: b }] } as never, ms: 5, usd: 0 })
  const body = () => new ReadableStream<Uint8Array>({ start(c) { const e = new TextEncoder(); for (const l of ['0:"So sánh hai người."\n', 'd:{"finishReason":"stop"}\n']) c.enqueue(e.encode(l)); c.close() } })
  const resolve = async (): Promise<DocMediaResult> => ({ block: card(ent(a, summary(a)), ent(b, summary(b))) as never, annotation: null, webImages: 0, trace: {} })
  const frames = async (shape: string, o: Record<string, unknown>) => {
    const text = await new Response(oneBrainMediaStream(body(), { understanding: Promise.resolve(U(shape)), cardTurn: () => false, resolve: resolve as never, profileDeps: deps, ...o } as never)).text()
    return text.trim().split('\n').filter(l => l.startsWith('8:')).flatMap(l => JSON.parse(l.slice(2)) as unknown[])
  }
  it('a comparison whose declared blocks came out thin (one card, no table) is completed in the last frame, the declared id and link kept', async () => {
    const sent = { presentation: parsePresentation({ v: 1, blocks: [{ id: 'prof1', type: 'profiles', items: [{ name: a, points: [{ lead: 'Điểm', text: 'Do mô hình viết' }] }] }] })!, links: {} }
    const p = readPresentationFrame(await frames('comparison', { serverProfiles: false, declared: () => ['profiles'], sentPresentation: () => sent }))!.presentation
    expect(p.blocks.map(x => x.type)).toEqual(['profiles', 'compare'])
    expect(profilesOf(p)[0].items.map(i => i.name)).toEqual([a, b])
    expect(comparesOf(p)[0].columns).toEqual([a, b])
  })
  it('the same turn that is not a comparison is left alone', async () => {
    const sent = { presentation: parsePresentation({ v: 1, blocks: [{ id: 'prof1', type: 'profiles', items: [{ name: a, points: [{ text: 'x' }] }] }] })!, links: {} }
    expect(await frames('explanation', { serverProfiles: false, declared: () => ['profiles'], sentPresentation: () => sent })).toEqual([])
  })
})

describe('compareFromProfiles', () => {
  const item = (name: string, ...pts: Array<[string, string]>): ProfileItem => ({ name, points: pts.map(([lead, text]) => ({ lead, text })) })
  it('rows are the facts the cards carry, the most shared first; prose leads are not compared', () => {
    const t = compareFromProfiles([item('A', ['Giới thiệu', 'văn xuôi'], ['Sinh', '1980'], ['Nghề', 'ca sĩ']), item('B', ['Giới thiệu', 'văn xuôi'], ['Sinh', '1986'])])!
    expect(t.columns).toEqual(['A', 'B'])
    expect(t.rows.map(r => r.label)).toEqual(['Sinh', 'Nghề'])
    expect(t.rows[1].cells).toEqual(['ca sĩ', '—'])
  })
  it('no shared fact to show, or fewer than two subjects: no table', () => {
    expect(compareFromProfiles([item('A', ['Giới thiệu', 'x']), item('B', ['Giới thiệu', 'y'])])).toBeNull()
    expect(compareFromProfiles([item('A', ['Sinh', '1980'])])).toBeNull()
  })
})
