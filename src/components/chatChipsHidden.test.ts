// 2/12/2026 (owner: "delete the preset-question feature on the Tappy bar; the user types in the bar and presses send, Tappy answers, that is all"): the six shortcut chips above the
// message box, the mood buttons and the suggested-question lists are removed from the chat screen, not hidden behind a flag.
import { describe, it, expect } from 'vitest'
import { readFileSync } from 'node:fs'

const src = readFileSync('src/components/ChatInterface.tsx', 'utf8')

describe('no preset questions on the chat bar', () => {
  it('the chips row, its flag and its handlers are gone', () => {
    for (const gone of ['ACTION_CHIPS_VISIBLE', 'NEXT_PUBLIC_ACTION_CHIPS', 'handleNearbySearch', 'chat.chipAdvice', 'chat.chipExplain', 'chat.chipNearby', 'chat.chipTonight', 'chat.chipTrip', "t('chat.chipPriceWatch')"]) expect(src, gone).not.toContain(gone)
  })
  it('the mood buttons and the suggested-question lists are gone', () => {
    for (const gone of ['const MOODS', 'QUICK_PROMPTS', 'quickPrompts', 'getDynamicPrompts']) expect(src, gone).not.toContain(gone)
  })
  it('typing and sending still work (the composer is still there)', () => {
    expect(src).toContain('handleSubmit')
    expect(src).toContain('submitWithCurrentLocation')
  })
})
