import { describe, it, expect, vi } from 'vitest'
import { withSavedAttachments, restoredAttachments, type SavedRef } from './savedAttachments'
import { attachSavedContext } from './savedContext'

// The web chat keeps the pictures the person sent (owner 30/11/2026): when a reply finishes, every picture of a user message that is still only a data URL in the browser is uploaded once
// (POST /api/chat-media) and the saved message carries the reference; a reopened conversation turns the references (with the fresh links the server made) back into attachments.
const ref = (n: string): SavedRef => ({ path: `ai/u/${n}.jpg`, contentType: 'image/jpeg', name: `${n}.jpg`, width: 10, height: 8 })
const dataUrl = 'data:image/jpeg;base64,/9j/AAAA'
const msg = (id: string, role: string, content: string, atts?: Array<{ url: string; name?: string; contentType?: string }>) => ({ id, role, content, ...(atts ? { experimental_attachments: atts } : {}) })

describe('withSavedAttachments', () => {
  it('uploads each picture of a user message once and returns the references on that message only', async () => {
    const upload = vi.fn(async (_b: Blob, name: string) => ref(name))
    const known = new Map<string, SavedRef[]>()
    const out = await withSavedAttachments([msg('m1', 'user', 'ảnh', [{ url: dataUrl, name: 'a', contentType: 'image/jpeg' }, { url: dataUrl, name: 'b', contentType: 'image/jpeg' }]), msg('m2', 'assistant', 'ok')], known, { upload, toBlob: async () => new Blob(['x']) })
    expect(upload).toHaveBeenCalledTimes(2)
    expect(out[0]).toMatchObject({ role: 'user', content: 'ảnh', attachments: [ref('a'), ref('b')] })
    expect(out[1]).toEqual({ role: 'assistant', content: 'ok' })
    expect(known.get('m1')).toEqual([ref('a'), ref('b')])
  })
  it('does not upload again on the next save of the same conversation', async () => {
    const upload = vi.fn(async (_b: Blob, name: string) => ref(name))
    const known = new Map<string, SavedRef[]>()
    const deps = { upload, toBlob: async () => new Blob(['x']) }
    const thread = [msg('m1', 'user', 'ảnh', [{ url: dataUrl, name: 'a', contentType: 'image/jpeg' }])]
    await withSavedAttachments(thread, known, deps)
    const again = await withSavedAttachments([...thread, msg('m2', 'assistant', 'ok'), msg('m3', 'user', 'tiếp')], known, deps)
    expect(upload).toHaveBeenCalledTimes(1)
    expect((again[0] as { attachments?: SavedRef[] }).attachments).toEqual([ref('a')])
  })
  it('a reopened conversation: a message whose references are already known keeps them without any upload', async () => {
    const upload = vi.fn()
    const known = new Map<string, SavedRef[]>([['0', [ref('a')]]])
    const out = await withSavedAttachments([msg('0', 'user', 'ảnh cũ', [{ url: 'https://signed.example/a', name: 'a', contentType: 'image/jpeg' }])], known, { upload, toBlob: async () => new Blob() })
    expect(upload).not.toHaveBeenCalled()
    expect((out[0] as { attachments?: SavedRef[] }).attachments).toEqual([ref('a')])
  })
  it('a failed upload saves the text without that picture (as before) and is tried again on the next save', async () => {
    const upload = vi.fn(async () => null)
    const known = new Map<string, SavedRef[]>()
    const out = await withSavedAttachments([msg('m1', 'user', 'ảnh', [{ url: dataUrl, name: 'a', contentType: 'image/jpeg' }])], known, { upload, toBlob: async () => new Blob(['x']) })
    expect(out[0]).toEqual({ role: 'user', content: 'ảnh' })
    expect(known.has('m1')).toBe(false)
    await withSavedAttachments([msg('m1', 'user', 'ảnh', [{ url: dataUrl, name: 'a', contentType: 'image/jpeg' }])], known, { upload, toBlob: async () => new Blob(['x']) })
    expect(upload).toHaveBeenCalledTimes(2)
  })
  it('an upload that throws never breaks the save', async () => {
    const upload = vi.fn(async () => { throw new Error('offline') })
    const out = await withSavedAttachments([msg('m1', 'user', 'ảnh', [{ url: dataUrl, name: 'a', contentType: 'image/jpeg' }])], new Map(), { upload, toBlob: async () => new Blob(['x']) })
    expect(out[0]).toEqual({ role: 'user', content: 'ảnh' })
  })
  it('only pictures are uploaded: a PDF, or a link that is not a data URL, is left out', async () => {
    const upload = vi.fn(async (_b: Blob, name: string) => ref(name))
    const out = await withSavedAttachments([msg('m1', 'user', 'x', [{ url: 'data:application/pdf;base64,AAAA', name: 'd.pdf', contentType: 'application/pdf' }, { url: 'https://elsewhere.example/a.jpg', name: 'e', contentType: 'image/jpeg' }])], new Map(), { upload, toBlob: async () => new Blob(['x']) })
    expect(upload).not.toHaveBeenCalled()
    expect(out[0]).toEqual({ role: 'user', content: 'x' })
  })
  it('a message of the assistant never carries attachments', async () => {
    const upload = vi.fn(async (_b: Blob, name: string) => ref(name))
    const out = await withSavedAttachments([msg('m1', 'assistant', 'x', [{ url: dataUrl, name: 'a', contentType: 'image/jpeg' }])], new Map(), { upload, toBlob: async () => new Blob(['x']) })
    expect(upload).not.toHaveBeenCalled()
    expect(out[0]).toEqual({ role: 'assistant', content: 'x' })
  })
})

describe('the saved list keeps its references and the clip context', () => {
  it('attachSavedContext carries attachments through, context only on the first message', () => {
    const out = attachSavedContext([{ role: 'user', content: 'a', attachments: [ref('a')] }, { role: 'assistant', content: 'b' }], { kind: 'explore_clip', reviewId: '11111111-1111-4111-8111-111111111111' })
    expect(out[0]).toMatchObject({ role: 'user', content: 'a', attachments: [ref('a')], context: { kind: 'explore_clip' } })
    expect(out[1]).toEqual({ role: 'assistant', content: 'b' })
  })
})

describe('restoredAttachments: the other direction', () => {
  it('turns references with a fresh link into attachments for the chat, and remembers the references by message id', () => {
    const saved = [{ role: 'user', content: 'a', attachments: [{ ...ref('a'), url: 'https://signed.example/a' }, { ...ref('gone') }] }, { role: 'assistant', content: 'b' }]
    const { messages, known } = restoredAttachments(saved)
    expect(messages[0]).toMatchObject({ id: '0', role: 'user', content: 'a', experimental_attachments: [{ url: 'https://signed.example/a', name: 'a.jpg', contentType: 'image/jpeg' }] })
    expect('experimental_attachments' in messages[1]!).toBe(false)
    expect(known.get('0')).toEqual([ref('a'), ref('gone')])   // both references stay, so a later save does not lose the picture whose link was missing
  })
})
