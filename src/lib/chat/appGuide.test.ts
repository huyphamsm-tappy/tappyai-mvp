import { describe, it, expect } from 'vitest'
import { asksAboutApp, appGuideNoteFor } from './appGuide'
import { smartTools } from '@/lib/tools/registry'
import { vi, en } from '@/lib/i18n/v3/web'

// Owner 29/11/2026: asked what Tappy can do, the model said it had "no guide" for Khám phá and Smart Tools and listed a partial set. The guide is added to the model's context ONLY on a turn
// where the person asks about the app itself, and its tool list comes from the same capability gate the app uses, so a hidden tool is never promised.

describe('asksAboutApp — only questions about the app itself', () => {
  it.each([
    'Tappy có những tính năng gì?',
    'Tappy làm được gì vậy',
    'Hướng dẫn mình dùng Smart Tools với',
    'Khám phá là gì, dùng thế nào?',
    'Cách sử dụng ứng dụng này',
    'What can Tappy do?',
    'How do I use Explore in the app?',
    'what features does this app have',
    'Chia bill nằm ở đâu trong app?',
  ])('yes: %s', (q) => expect(asksAboutApp(q)).toBe(true))

  it.each([
    '',
    'Đà Lạt có gì chơi cuối tuần?',
    'Cách làm phở bò tại nhà',
    'Khám phá những quán cà phê yên tĩnh ở Quận 3',
    'Viết giúp mình email xin nghỉ phép',
    'Tính năng của iPhone 16 là gì?',
    'What can I do in Kyoto for 3 days?',
  ])('no: %s', (q) => expect(asksAboutApp(q)).toBe(false))
})

describe('appGuideNoteFor', () => {
  it('is empty on every turn that is not about the app', () => {
    expect(appGuideNoteFor('Gợi ý quán ăn Đà Nẵng')).toBe('')
    expect(appGuideNoteFor('')).toBe('')
  })

  it('names the areas the owner found missing: Khám phá (Explore) and Smart Tools', () => {
    const note = appGuideNoteFor('Tappy có những tính năng gì?')
    expect(note).toMatch(/Khám phá/)
    expect(note).toMatch(/Smart Tools/)
  })

  it('lists exactly the tools the app offers: every available tool by name, no hidden one', () => {
    const note = appGuideNoteFor('Tappy làm được gì?')
    const available = smartTools().map((t) => t.labelKey)
    expect(available.length).toBeGreaterThan(0)
    for (const key of available) expect(note).toContain(vi[key])
    // all labels of the tools that are switched off (Dịch, Tỷ giá, Quét, Bói, Viết, Gợi ý, Nhạc…) are absent
    const hidden = ['v3.tool.scan', 'v3.tool.translate', 'v3.tool.currency', 'v3.tool.fortune', 'v3.tool.captions', 'v3.tool.suggest', 'v3.tool.music'].filter((k) => !available.includes(k))
    for (const key of hidden) {
      expect(note).not.toContain(vi[key])
      expect(note).not.toContain(en[key])
    }
  })

  it('tells the model to answer in the language of the question and not to invent what is not listed', () => {
    const note = appGuideNoteFor('What can Tappy do?')
    expect(note).toMatch(/language/i)
    expect(note).toMatch(/not listed|do not (?:invent|claim)/i)
  })

  it('stays small: it rides on one turn only', () => {
    expect(appGuideNoteFor('Tappy làm được gì?').length).toBeLessThan(2500)
  })
})
