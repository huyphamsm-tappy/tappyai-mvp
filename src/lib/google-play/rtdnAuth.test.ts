import { describe, it, expect, vi } from 'vitest'
import { verifyPubSubPush } from './rtdnAuth'

// A Pub/Sub push to /api/iap/google/notifications carries `Authorization: Bearer <Google-signed OIDC token>`. It is accepted only when the token's audience is the one we configured and its email is the push
// subscription's service account. Anything else, or any missing configuration, is refused: the notification route moves entitlements and must never answer a stranger.
const AUD = 'https://www.tappyai.com/api/iap/google/notifications'
const SA = 'pubsub-push@aerobic-lock-498409-u7.iam.gserviceaccount.com'
const ENV = { GOOGLE_PLAY_RTDN_AUDIENCE: AUD, GOOGLE_PLAY_RTDN_SERVICE_ACCOUNT_EMAIL: SA }
const req = (auth?: string) => new Request('https://www.tappyai.com/api/iap/google/notifications', { method: 'POST', headers: auth ? { authorization: auth } : {} })

describe('verifyPubSubPush', () => {
  it('not configured is refused as such (the route answers 503, it never opens)', async () => {
    const verify = vi.fn()
    expect(await verifyPubSubPush(req('Bearer x'), { env: {}, verifyJwt: verify })).toBe('not_configured')
    expect(verify).not.toHaveBeenCalled()
  })
  it('no bearer token is unauthorized, and the token is not verified at all', async () => {
    const verify = vi.fn()
    for (const h of [undefined, 'Basic abc', 'Bearer ', 'bearer']) expect(await verifyPubSubPush(req(h), { env: ENV, verifyJwt: verify })).toBe('unauthorized')
    expect(verify).not.toHaveBeenCalled()
  })
  it('a valid token for our audience from the configured service account is accepted; the audience is passed to the verifier', async () => {
    const verify = vi.fn(async () => ({ email: SA, email_verified: true }))
    expect(await verifyPubSubPush(req('Bearer tok'), { env: ENV, verifyJwt: verify })).toBe('ok')
    expect(verify).toHaveBeenCalledWith('tok', AUD)
  })
  it('🚨 a token from ANOTHER service account, an unverified email or no email is refused', async () => {
    for (const claims of [{ email: 'other@evil.iam.gserviceaccount.com', email_verified: true }, { email: SA, email_verified: false }, { email: SA }, {}]) {
      expect(await verifyPubSubPush(req('Bearer tok'), { env: ENV, verifyJwt: async () => claims })).toBe('unauthorized')
    }
  })
  it('🚨 a token the verifier rejects (bad signature, wrong audience, expired) is refused, whatever it says', async () => {
    expect(await verifyPubSubPush(req('Bearer tok'), { env: ENV, verifyJwt: async () => { throw new Error('JWTClaimValidationFailed') } })).toBe('unauthorized')
  })
  it('the email is compared exactly, not by prefix or case games', async () => {
    expect(await verifyPubSubPush(req('Bearer t'), { env: ENV, verifyJwt: async () => ({ email: SA.toUpperCase(), email_verified: true }) })).toBe('unauthorized')
    expect(await verifyPubSubPush(req('Bearer t'), { env: ENV, verifyJwt: async () => ({ email: `x${SA}`, email_verified: true }) })).toBe('unauthorized')
  })
})
