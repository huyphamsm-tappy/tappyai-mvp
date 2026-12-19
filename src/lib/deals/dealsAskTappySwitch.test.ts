import { readFileSync } from 'node:fs'
import { join } from 'node:path'
import { describe, expect, it } from 'vitest'
import { SHOW_DEAL_ASK_TAPPY } from '@/lib/config/product'

const view = readFileSync(join(process.cwd(), 'src/app/(app)/deals/DealsView.tsx'), 'utf8')

describe('Deals page: "Hỏi Tappy về chỗ này" is switched off (owner 2/12/2026)', () => {
  it('the switch is off', () => {
    expect(SHOW_DEAL_ASK_TAPPY).toBe(false)
  })

  it('the button is rendered only behind the switch, so it can be turned back on in one place', () => {
    expect(view).toMatch(/SHOW_DEAL_ASK_TAPPY\s*&&\s*\(\s*<AskTappyButton/)
    // no other use of the button on the page
    expect(view.match(/<AskTappyButton/g)?.length).toBe(1)
  })

  it('the discount badge is under the title, not beside it (a long badge squeezed the title to "[Lin S…")', () => {
    expect(view).toContain('flex flex-col items-start gap-1.5')
    expect(view).not.toMatch(/flex-shrink-0 rounded-md px-2 py-0\.5 text-\[11px\] font-bold text-white/)
  })
})
