import { describe, it, expect } from 'vitest'
import { HOW_TO_USE_DOC } from './howToUseDoc'
import { en, vi } from '@/lib/i18n/guide'
import { vi as webVi, en as webEn } from '@/lib/i18n/v3/web'
import { smartTools } from '@/lib/tools/registry'
import { SHOW_ASK_ABOUT_CLIP } from '@/lib/config/product'

// Owner 30/11/2026: the guide page still described tools that are switched off (Scan, Translate, Currency) and had no Khám phá (Explore). A guide that lists a tool the app does not show
// sends the reader to something that is not there. These tests tie the page to the SAME capability gate the app uses (tools/registry.smartTools), so a hidden tool can never be listed
// and a tool switched on later is caught here until the guide names it.

const ALL_TOOL_LABEL_KEYS = ['safety', 'scan', 'translate', 'currency', 'split', 'suggest', 'together', 'music', 'fortune', 'captions'].map((id) => `v3.tool.${id}`)
const visibleKeys = smartTools().map((t) => t.labelKey)
const hiddenKeys = ALL_TOOL_LABEL_KEYS.filter((k) => !visibleKeys.includes(k))
const wholeWord = (label: string) => new RegExp(`(?<![\\p{L}\\p{N}])${label.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')}(?![\\p{L}\\p{N}])`, 'u')

const toolsText = (dict: Record<string, string>) => Object.keys(dict).filter((k) => k.startsWith('guide.tools.')).map((k) => dict[k]).join('\n')
const everything = (dict: Record<string, string>) => Object.values(dict).join('\n')

describe('the guide lists exactly the tools the app offers', () => {
  it('names every visible Smart Tool, in both languages, by the label the app shows', () => {
    expect(visibleKeys.length).toBeGreaterThan(0)
    for (const key of visibleKeys) {
      expect(toolsText(vi), `vi ${key}`).toContain(webVi[key]!)
      expect(toolsText(en), `en ${key}`).toContain(webEn[key]!)
    }
  })
  it('never names a tool that is switched off, anywhere on the page, in either language', () => {
    expect(hiddenKeys.length).toBeGreaterThan(0)
    for (const key of hiddenKeys) {
      expect(wholeWord(webVi[key]!).test(everything(vi)), `vi mentions the hidden tool "${webVi[key]}"`).toBe(false)
      expect(wholeWord(webEn[key]!).test(everything(en)), `en mentions the hidden tool "${webEn[key]}"`).toBe(false)
    }
  })
  it('the old wording of the hidden tools is gone too (scan a document, translate, currency)', () => {
    for (const re of [/\bScan\b/, /\bTranslate\b/, /\bCurrency\b/, /\bFortune\b/, /Quét tài liệu/, /\bTiền tệ\b/, /\bDịch —/]) {
      expect(re.test(everything(en)) || re.test(everything(vi)), String(re)).toBe(false)
    }
  })
})

describe('the guide has a Khám phá (Explore) section', () => {
  const ids = HOW_TO_USE_DOC.sections.map((s) => s.id)
  it('sits right after Chat', () => {
    expect(ids.indexOf('explore')).toBe(ids.indexOf('chat') + 1)
  })
  it('says what the feed is and what a person can do in it, in both languages', () => {
    const text = (d: Record<string, string>) => Object.keys(d).filter((k) => k.startsWith('guide.explore.')).map((k) => d[k]).join('\n').toLowerCase()
    for (const word of ['video', 'like', 'comment', 'save', 'share', 'search']) expect(text(en), `en ${word}`).toContain(word)
    for (const word of ['video', 'thích', 'bình luận', 'lưu', 'chia sẻ', 'tìm']) expect(text(vi), `vi ${word}`).toContain(word)
    expect(text(en)).toContain('khám phá')
    expect(text(vi)).toContain('khám phá')
  })
  it('does not promise "Ask Tappy about this video" while the app hides that button (SHOW_ASK_ABOUT_CLIP)', () => {
    expect(SHOW_ASK_ABOUT_CLIP).toBe(false)
    expect(/ask tappy about/i.test(everything(en))).toBe(false)
    expect(/hỏi tappy về (video|clip)/i.test(everything(vi))).toBe(false)
  })
})

describe('the account section matches the product today (everything but chat needs an account)', () => {
  it('does not say a visitor can browse everything', () => {
    expect(en['guide.account.b1']).not.toMatch(/browse/i)
    expect(vi['guide.account.b1']).not.toMatch(/xem được/i)
  })
})
