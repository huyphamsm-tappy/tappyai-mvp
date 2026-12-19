import { describe, it, expect } from 'vitest'
import { hubText } from '@/lib/i18n/discovery'

// Owner, 19/12/2026: a visitor without an account gets chat only (5 questions a day); every other feature needs
// an account. Partners named on the public page: Vexere, Agoda, Lazada (the rest are pending, never named).
const LOCALES = ['vi', 'en'] as const
const KEYS = ['intro', 'heroNote', 'g1Body', 'g2Body', 'g3Body', 'g4Body', 'g5Body', 'stepsNote', 'howSources', 'howHonesty', 'howAffiliate', 'whatShare', 'privacyBody', 'whoBody']

describe('/about copy matches the product rules', () => {
  it('both languages carry every new key', () => {
    for (const loc of LOCALES) for (const k of ['tagline', 'needAccount', 'slogan', 'ctaStart', 'g1Cta', 'g5Cta', 'step1Title', 'step4Body']) expect(hubText(loc, `about.${k}`), `${loc} ${k}`).not.toMatch(/^about\./)
  })

  it('never says Scam Shield (or anything else) works without an account', () => {
    for (const loc of LOCALES) {
      const all = ['whatScam', ...KEYS].map((k) => hubText(loc, `about.${k}`)).join(' ')
      expect(all, loc).not.toMatch(/no sign-in|không cần tài khoản để dùng|miễn phí, không cần/i)
      // The only sign-in-free claim left is the public result page, which is read without an account (whatShare).
      expect(all.replace(hubText(loc, 'about.whatShare'), ''), loc).not.toMatch(/không cần đăng nhập|without signing in/i)
    }
  })

  it('states the guest limit: chat only, 5 questions a day', () => {
    expect(hubText('vi', 'about.heroNote')).toMatch(/5 câu/)
    expect(hubText('en', 'about.heroNote')).toMatch(/5 chat questions a day/)
  })

  it('names only the confirmed partners', () => {
    for (const loc of LOCALES) {
      const g5 = hubText(loc, 'about.g5Body')
      for (const p of ['Vexere', 'Agoda', 'Lazada']) expect(g5).toContain(p)
      expect(g5).not.toMatch(/Shopee|Trip\.com|Klook|Traveloka|CellphoneS|Accesstrade/i)
    }
  })

  it('positions Tappy as a Personal AI Agent in the title, description and footer line', () => {
    for (const loc of LOCALES) {
      expect(hubText(loc, 'about.title')).toMatch(/Personal AI Agent/)
      expect(hubText(loc, 'about.description')).toMatch(/Personal AI Agent/)
      expect(hubText(loc, 'footer.brandTagline')).toMatch(/Personal AI Agent/)
    }
  })
})
