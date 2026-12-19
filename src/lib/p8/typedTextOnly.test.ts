import { describe, expect, it } from 'vitest'
import { readFileSync } from 'node:fs'
import { join } from 'node:path'
import { typedTextOnly } from './costWins'

// 2/12/2026 audit: a PDF / Word / Excel text layer reached the memory-extraction prompt as if the person had typed it, so a document saying "the user lives in X"
// could be saved as a fact; its URLs also counted as "typed by the user". Both readers now take the message as the client sent it, text parts only.

describe('typedTextOnly', () => {
  it('a plain string is the typed text', () => {
    expect(typedTextOnly('tóm tắt giúp mình')).toBe('tóm tắt giúp mình')
  })
  it('keeps only the text parts: a file part (its bytes) and an image part contribute nothing', () => {
    expect(typedTextOnly([
      { type: 'text', text: 'tóm tắt tệp này' },
      { type: 'file', mimeType: 'application/pdf', data: 'data:application/pdf;base64,AAAA' },
      { type: 'image', image: 'data:image/png;base64,BBBB' },
    ])).toBe('tóm tắt tệp này')
  })
  it('anything else is empty', () => {
    expect(typedTextOnly(null)).toBe('')
    expect(typedTextOnly({ type: 'text', text: 'x' })).toBe('')
    expect(typedTextOnly([null, 7, { type: 'text', text: 3 }])).toBe('')
  })
})

describe('the chat route reads the typed message, not the attachment text, for memory and the typed-URL allowance', () => {
  const src = readFileSync(join(process.cwd(), 'src/app/api/chat/route.ts'), 'utf8')
  it('recentUserTexts and the memory extraction input both go through typedOf', () => {
    expect(src).toMatch(/userMessages\.slice\(-3\)\.map\(typedOf\)/)
    expect(src).toMatch(/typedTextOnly\(typedOf\(m as/)
  })
})
