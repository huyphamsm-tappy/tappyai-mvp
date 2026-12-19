import { randomBytes, timingSafeEqual } from 'node:crypto'

// 4/12/2026 (security audit): the Google Calendar `state` was the bare user id, which anybody can read from a public profile. An attacker could take a Google consent `code` from THEIR OWN
// Google account, put the victim's user id in `state`, and send the victim the callback link: the victim's browser carries the victim's cookie, `user.id === state` held, and the attacker's
// calendar was attached to the victim's account. The state now also carries a random nonce that lives in an httpOnly cookie set by the initiator in the victim's OWN browser; a link built by
// somebody else has no matching cookie.

export const GCAL_NONCE_COOKIE = 'gcal_oauth_nonce'
export const GCAL_NONCE_MAX_AGE_SECONDS = 600

export const newOauthNonce = (): string => randomBytes(24).toString('base64url')

/** `state` for the initiator: the user id (kept for the existing check) and the nonce. */
export const makeOauthState = (userId: string, nonce: string): string => `${userId}.${nonce}`

/** True only when `state` is exactly `<userId>.<nonce>` for the cookie's nonce. Constant-time; a missing cookie never matches. */
export function verifyOauthState(state: string | null | undefined, userId: string, nonce: string | null | undefined): boolean {
  if (!state || !nonce || !userId) return false
  const want = Buffer.from(makeOauthState(userId, nonce))
  const got = Buffer.from(state)
  return want.length === got.length && timingSafeEqual(want, got)
}
