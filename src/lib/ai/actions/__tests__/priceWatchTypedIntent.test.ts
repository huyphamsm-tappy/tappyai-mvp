import { describe, it, expect } from 'vitest'
import { readFileSync } from 'node:fs'
import { join } from 'node:path'
import { typedAskedForPriceWatch } from '../savePriceWatch'

// 2/12/2026 audit: save_price_watch was the one AI write with no confirmation, so text in a picture, a document or a fetched page could make the model save a watch
// (attacker-chosen name, shown later in a notification and in a model prompt). A write the person did not ask for in their own words is not run.

describe('typedAskedForPriceWatch', () => {
  it('true when the person asks for a price watch, in Vietnamese or English, with or without accents', () => {
    for (const t of [
      'Tappy theo dõi giá AirPods Pro khi dưới 4 triệu',
      'báo mình khi giá iPhone 16 xuống dưới 20 triệu',
      'theo doi gia may giat LG giup minh',
      'đặt cảnh báo giá cho tai nghe Sony',
      'nhắc mình khi giá giảm nhé',
      'Notify me when the price drops below 2 million',
      'set a price alert for the Galaxy S25',
      'track the price of AirPods Pro',
    ]) expect(typedAskedForPriceWatch(t), t).toBe(true)
  })
  it('false for an ordinary question, an empty text and a non-string', () => {
    for (const t of ['AirPods Pro giá bao nhiêu?', 'so sánh iPhone 16 và Galaxy S25', 'quán phở ngon ở Quận 3', '', '   ']) expect(typedAskedForPriceWatch(t), t).toBe(false)
    expect(typedAskedForPriceWatch(undefined as never)).toBe(false)
    expect(typedAskedForPriceWatch(null as never)).toBe(false)
  })
  it('the chat route runs the write only after that check (what the person typed, not an attachment)', () => {
    const src = readFileSync(join(process.cwd(), 'src/app/api/chat/route.ts'), 'utf8')
    expect(src).toMatch(/if \(!confirmedByCode && !typedAskedForPriceWatch\(lastText\)\) return \{ error: 'not_asked_by_user'/)
    // ...and the agent path's code-run confirmation (toolCallId "confirmed_<id>") still passes
    expect(src).toMatch(/execOpts\.toolCallId\.startsWith\('confirmed_'\)/)
  })
})
