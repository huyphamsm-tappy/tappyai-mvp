import { describe, it, expect } from 'vitest'
import { makeOauthState, newOauthNonce, verifyOauthState } from './oauthState'

const USER = '11111111-1111-1111-1111-111111111111'

describe('Google Calendar OAuth state', () => {
  it('accepts the state its own initiator made, with the cookie nonce', () => {
    const n = newOauthNonce()
    expect(verifyOauthState(makeOauthState(USER, n), USER, n)).toBe(true)
  })

  it('refuses the old bare-user-id state (what an attacker can build from a public profile)', () => {
    expect(verifyOauthState(USER, USER, newOauthNonce())).toBe(false)
  })

  it('refuses a state with the victim id and a nonce the victim\'s browser never had', () => {
    expect(verifyOauthState(makeOauthState(USER, newOauthNonce()), USER, newOauthNonce())).toBe(false)
  })

  it('refuses when the cookie is missing or empty', () => {
    const n = newOauthNonce()
    expect(verifyOauthState(makeOauthState(USER, n), USER, undefined)).toBe(false)
    expect(verifyOauthState(makeOauthState(USER, n), USER, '')).toBe(false)
  })

  it('refuses another user\'s id even with the right nonce', () => {
    const n = newOauthNonce()
    expect(verifyOauthState(makeOauthState('22222222-2222-2222-2222-222222222222', n), USER, n)).toBe(false)
  })

  it('nonces are not repeated', () => {
    expect(newOauthNonce()).not.toBe(newOauthNonce())
  })
})
