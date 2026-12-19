/**
 * Owner decision 14/12/2026: a link post (YouTube etc.) is judged on its TEXT only, like a pipeline clip.
 * Its video is hosted and moderated by the other platform; the old engine cannot examine it, so every such
 * post was parked for good. Upload posts without a pipeline id keep the full media check.
 */
import { readFileSync } from 'node:fs'

import { describe, expect, it } from 'vitest'

const SRC = readFileSync('src/app/api/reviews/route.ts', 'utf8')

describe('link posts reach the gate as text only', () => {
  it('computes textOnlyGate from the pipeline id OR a non-upload link with a source url', () => {
    expect(SRC).toMatch(/isLinkPost\s*=[^\n]*source_type[^\n]*!==\s*'upload'[^\n]*source_url/)
    expect(SRC).toMatch(/textOnlyGate\s*=\s*!!videoReviewId\s*\|\|\s*isLinkPost/)
  })

  it('drops every media field from the gate input when textOnlyGate is set', () => {
    for (const f of ['content_type', 'source_type', 'media_url', 'thumbnail'])
      expect(SRC, f).toContain(`${f}: textOnlyGate ? undefined : reviewData.${f}`)
  })

  it('still sends the text the gate judges', () => {
    expect(SRC).toContain('body: reviewData.body')
    expect(SRC).toContain('hashtags: reviewData.hashtags')
  })
})
