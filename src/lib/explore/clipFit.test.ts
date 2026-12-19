import { describe, expect, it } from 'vitest'
import { shouldFitClip, youTubeAspect } from './clipFit'

describe('shouldFitClip', () => {
  it('fills the page for a 9:16 portrait clip', () => {
    expect(shouldFitClip(1080, 1920)).toBe(false)
  })
  it('fits a square clip', () => {
    expect(shouldFitClip(1080, 1080)).toBe(true)
  })
  it('fits a landscape 16:9 clip', () => {
    expect(shouldFitClip(1920, 1080)).toBe(true)
  })
  it('fits a 4:5 pre-framed clip', () => {
    expect(shouldFitClip(1080, 1350)).toBe(true)
  })
  it('keeps filling when the size is not known yet', () => {
    expect(shouldFitClip(0, 0)).toBe(false)
    expect(shouldFitClip(NaN, 100)).toBe(false)
  })
})

describe('youTubeAspect', () => {
  it('treats a Shorts link as portrait', () => {
    expect(youTubeAspect('https://www.youtube.com/shorts/vL4QGiYFw80?t=11&feature=share')).toBeCloseTo(9 / 16)
  })
  it('treats any other link as 16:9', () => {
    expect(youTubeAspect('https://www.youtube.com/watch?v=KP-6oXnEXQ4')).toBeCloseTo(16 / 9)
  })
})
