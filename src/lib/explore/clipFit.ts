/**
 * How a clip sits in the full-screen feed page.
 *
 * A portrait phone page is about 9:19. A 9:16 clip fills it with a hair cropped — fine. A square, landscape or
 * pre-framed clip (re-uploaded from TikTok / Facebook / YouTube) must NOT be zoomed to fill: it is shown whole,
 * centred, over a blurred copy of its own cover.
 */

/** Width / height above which a clip is shown whole instead of filling the page (9:16 = 0.5625). */
export const FIT_ASPECT_THRESHOLD = 0.62

/** True when a clip of this pixel size should be fitted (letterboxed over a blur) rather than cropped to fill. */
export function shouldFitClip(width: number, height: number): boolean {
  if (!Number.isFinite(width) || !Number.isFinite(height) || width <= 0 || height <= 0) return false
  return width / height > FIT_ASPECT_THRESHOLD
}

/** YouTube gives no size to the page: a Shorts link is portrait, every other link is the usual 16:9. */
export function youTubeAspect(url: string): number {
  return /\/shorts\//i.test(url) ? 9 / 16 : 16 / 9
}
