// 3/12/2026: the blocks the model declares (subject cards, comparison, questions, booking) are saved with the answer, so a reopened conversation (web or iOS) still shows them.
import { describe, it, expect } from 'vitest'
import { sanitizeAnswerMedia, applyMediaBudget, PRESENTATION_MAX_MESSAGE_BYTES } from './answerMedia'
import { sanitizeSavedMessages } from './aiMedia'
import { readPresentationFrame } from '@/lib/presentation/read'

const ASK = { id: 'a1', type: 'ask', questions: [{ text: 'Đi ghế ngồi hay giường nằm?', options: ['Ghế ngồi', 'Giường nằm'] }] }
const BOOK = { id: 'b1', type: 'booking', kind: 'transport', title: 'Tàu SE8', providerId: 'vexere', ref: 'r1' }
const LINK = { url: 'https://vexere.com/vn/x', label: 'Đặt qua đối tác', providerId: 'vexere', handoff: 'guest' }
const frame = (blocks: unknown[], links?: Record<string, unknown>) => ({ kind: 'tappy.presentation.v1', v: 1, presentation: { v: 1, blocks }, ...(links ? { links } : {}) })

describe('presentation frame is saved with the answer', () => {
  it('keeps a valid frame, booking link included, and the live reader reads it back', () => {
    const out = sanitizeAnswerMedia([frame([ASK, BOOK], { b1: LINK })])
    expect(out).toHaveLength(1)
    const back = readPresentationFrame(out)!
    expect(back.presentation.blocks.map(b => b.id)).toEqual(['a1', 'b1'])
    expect(back.links.b1.url).toBe(LINK.url)
  })
  it('is idempotent: re-sanitizing a saved media list gives the same list', () => {
    const once = sanitizeAnswerMedia([frame([ASK, BOOK], { b1: LINK })])
    expect(sanitizeAnswerMedia(once)).toEqual(once)
  })
  it('drops a booking whose link is not https, and a frame with nothing drawable', () => {
    expect(sanitizeAnswerMedia([frame([BOOK], { b1: { ...LINK, url: 'http://x.example' } })])).toEqual([])
    expect(sanitizeAnswerMedia([frame([])])).toEqual([])
  })
  it('a frame over its cap is left out', () => {
    const big = Array.from({ length: 60 }, (_, i) => ({ id: `q${i}`, type: 'ask', questions: [{ text: 'x'.repeat(300), options: ['a', 'b'] }] }))
    const out = sanitizeAnswerMedia([frame(big)])
    expect(JSON.stringify(out).length).toBeLessThanOrEqual(PRESENTATION_MAX_MESSAGE_BYTES + 2)
  })
  it('travels through the conversation save (assistant only) and the row budget', () => {
    const msgs = [
      { role: 'user', content: 'hỏi', media: [frame([ASK])] },
      { role: 'assistant', content: 'đáp', media: [frame([ASK, BOOK], { b1: LINK })] },
    ]
    const saved = sanitizeSavedMessages(msgs, '00000000-0000-0000-0000-000000000000') as Array<Record<string, unknown>>
    expect(saved[0].media).toBeUndefined()
    expect((saved[1].media as unknown[]).length).toBe(1)
    expect(applyMediaBudget(saved)[1].media).toBeDefined()
  })
})
