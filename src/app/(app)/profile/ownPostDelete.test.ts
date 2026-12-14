/**
 * A post held for review used to have no way out of the owner's Profile: no delete anywhere. The owner tabs
 * (source 'mine': Published / Held / Hidden) now offer a delete on every card, grid and list.
 */
import { readFileSync } from 'node:fs'

import { describe, expect, it } from 'vitest'

const SRC = readFileSync('src/app/(app)/profile/ProfileView.tsx', 'utf8')

describe('owner posts can be deleted from the profile', () => {
  it('offers delete only on the owner (mine) tabs, in both views', () => {
    expect(SRC).toContain("<ReviewGrid reviews={rows as ReviewCard[]} onDelete={current.source === 'mine' ? deleteOwn : undefined} />")
    expect(SRC).toContain("<ReviewList reviews={rows as ReviewCard[]} onDelete={current.source === 'mine' ? deleteOwn : undefined} />")
  })

  it('confirms, calls DELETE on the post and drops it from the held rows', () => {
    expect(SRC).toContain("window.confirm(t('reviews.deleteConfirm'))")
    expect(SRC).toContain("fetch(`/api/reviews/${id}`, { method: 'DELETE' })")
    expect(SRC).toMatch(/mine:\s*\(\(prev\.mine \?\? \[\]\) as ReviewCard\[\]\)\.filter\(\(r\) => r\.id !== id\)/)
  })
})
