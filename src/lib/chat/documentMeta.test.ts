import { describe, it, expect } from 'vitest'
import { documentOf, annotateDocuments } from './documentMeta'

// Owner 30/11/2026 (iOS UAT): a finished report shown as a document while chatting came back as one long text when the history was reopened. The web restores it because the saved message holds the
// whole report and the web recognises it from its text (looksLikeReport). A native client should not have to copy that heuristic: the history now says which messages are DOCUMENTS (a report) and
// which are chat messages, with the title and the number of sources. The saved text is unchanged.
const section = (n: number) => `## Mục ${n}\n${'Nội dung chi tiết của phần này. '.repeat(60)}\n`
const report = (title = 'Báo cáo thị trường xe điện Việt Nam', withSources = true) =>
  `# ${title}\n\nPhạm vi: Việt Nam 2025–2026.\n\n${[1, 2, 3, 4, 5].map(section).join('\n')}\n${withSources ? '## Nguồn\n1. VinFast — https://vinfast.vn\n2. Bộ Công Thương — https://moit.gov.vn\n3. Reuters — https://reuters.com\n' : ''}`

describe('documentOf', () => {
  it('a finished report is a document with its title and its source count', () => {
    const d = documentOf({ role: 'assistant', content: report() })
    expect(d).toEqual({ kind: 'report', title: 'Báo cáo thị trường xe điện Việt Nam', sourceCount: 3 })
  })
  it('a short answer, a user message or a reply with few sections is a plain chat message', () => {
    expect(documentOf({ role: 'assistant', content: 'Chào bạn, mình giúp được gì?' })).toBeNull()
    expect(documentOf({ role: 'user', content: report() })).toBeNull()
    expect(documentOf({ role: 'assistant', content: `## A\n${'x'.repeat(9000)}` })).toBeNull()
    expect(documentOf({ role: 'assistant', content: 42 as never })).toBeNull()
  })
  it('the title is the first heading, without the # marks and markdown; a report with no heading before its sections has the first section title', () => {
    expect(documentOf({ role: 'assistant', content: report('**Giá vàng** 2026') })!.title).toBe('Giá vàng 2026')
    const noTitle = [1, 2, 3, 4, 5].map(section).join('\n')
    expect(documentOf({ role: 'assistant', content: noTitle })!.title).toBe('Mục 1')
  })
  it('the title is clipped, and source count is 0 when the report lists none', () => {
    expect(documentOf({ role: 'assistant', content: report('T'.repeat(500)) })!.title.length).toBeLessThanOrEqual(160)
    expect(documentOf({ role: 'assistant', content: report('Không nguồn', false) })!.sourceCount).toBe(0)
  })
})

describe('annotateDocuments', () => {
  it('adds `document` to the messages that are documents only, and leaves every other field and message as it was', () => {
    const rows = [{ id: 'c1', title: 't', messages: [{ role: 'user', content: 'viết báo cáo' }, { role: 'assistant', content: report(), context: { kind: 'x' } }, { role: 'assistant', content: 'cảm ơn' }] }, { id: 'c2', messages: 'not a list' }]
    const out = annotateDocuments(rows as never) as Array<{ messages: unknown }>
    const m = out[0]!.messages as Array<Record<string, unknown>>
    expect('document' in m[0]!).toBe(false)
    expect(m[1]).toMatchObject({ role: 'assistant', context: { kind: 'x' }, document: { kind: 'report', sourceCount: 3 } })
    expect(m[1]!.content).toBe(report())            // the saved text is never changed
    expect('document' in m[2]!).toBe(false)
    expect(out[1]!.messages).toBe('not a list')
  })
})
