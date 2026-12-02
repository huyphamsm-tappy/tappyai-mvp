import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { __resetAppleCapabilityCache } from '@/lib/auth/appleCapability'
import { __resetDeletionReadyCache } from '@/lib/account/deletionReady'
import { GET } from './route'

// flags.googlePlayPurchases (Android request 29/11/2026): Android reads exactly this key; absent or false = the buy buttons stay off and nothing is sent. True needs the switch AND the Play service account.
const SA = 'tappyai-play-verifier@aerobic-lock-498409-u7.iam.gserviceaccount.com'
describe('GET /api/config carries flags.googlePlayPurchases', () => {
  beforeEach(() => {
    __resetAppleCapabilityCache(); __resetDeletionReadyCache()
    vi.stubGlobal('fetch', vi.fn(async () => new Response('{}', { status: 500 })))
  })
  afterEach(() => { vi.unstubAllGlobals(); vi.unstubAllEnvs() })
  const flag = async () => ((await (await GET()).json()) as { flags: Record<string, unknown> }).flags.googlePlayPurchases

  it('is false by default (a boolean, never missing)', async () => {
    expect(await flag()).toBe(false)
  })
  it('is false with the switch alone, or the configuration alone', async () => {
    vi.stubEnv('GOOGLE_PLAY_PURCHASES_ENABLED', 'true')
    expect(await flag()).toBe(false)
    vi.stubEnv('GOOGLE_PLAY_PURCHASES_ENABLED', '')
    vi.stubEnv('GOOGLE_PLAY_SERVICE_ACCOUNT_EMAIL', SA)
    expect(await flag()).toBe(false)
  })
  it('is true only with both', async () => {
    vi.stubEnv('GOOGLE_PLAY_PURCHASES_ENABLED', 'true')
    vi.stubEnv('GOOGLE_PLAY_SERVICE_ACCOUNT_EMAIL', SA)
    expect(await flag()).toBe(true)
  })
})
