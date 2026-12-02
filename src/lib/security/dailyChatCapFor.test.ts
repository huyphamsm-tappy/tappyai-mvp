import { describe, it, expect } from 'vitest'
import { readFileSync } from 'node:fs'
import { join } from 'node:path'
import { dailyChatCapFor, PRO_DAILY_CHAT_CAP, PROMAX_DAILY_CHAT_CAP } from './chatCaps'

// 2/12/2026 review: Tappy (Promax) had no daily ceiling at all, so with the cost gate off one account could run the model and Serper without a bound
// beyond 20 turns a minute. It shows no count (owner 25/11) but keeps a hidden ceiling far above any person's day.

describe('dailyChatCapFor', () => {
  it('promax has its own, higher hidden ceiling; every other paid tier keeps the Pro one', () => {
    expect(PROMAX_DAILY_CHAT_CAP).toBe(5000)
    expect(PROMAX_DAILY_CHAT_CAP).toBeGreaterThan(PRO_DAILY_CHAT_CAP)
    expect(dailyChatCapFor('promax')).toBe(PROMAX_DAILY_CHAT_CAP)
    for (const t of ['pip', 'pro', 'free', '']) expect(dailyChatCapFor(t)).toBe(PRO_DAILY_CHAT_CAP)
  })
  it('the chat route meters a promax account against it (it no longer skips the daily count)', () => {
    const src = readFileSync(join(process.cwd(), 'src/app/api/chat/route.ts'), 'utf8')
    expect(src).toMatch(/isPro && \(!quotaExempt \|\| tierOf\(quotaPlan\) === 'promax'\)/)
    expect(src).not.toMatch(/isPro && !quotaExempt && tierOf\(quotaPlan\) !== 'promax'/)
  })
})
