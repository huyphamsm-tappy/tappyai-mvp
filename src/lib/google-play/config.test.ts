import { describe, it, expect } from 'vitest'
import {
  ANDROIDPUBLISHER_SCOPE, googlePlayPackageName, googlePlayServiceAccountEmail, isGooglePlayConfigured,
  googlePlayPurchasesEnabled, googlePlayWifConfig, rtdnConfig,
} from './config'

// Google Play purchases (Android request 29/11/2026). Keyless like every other Google bridge of the platform: Vercel OIDC -> STS -> impersonation of ONE dedicated service account,
// scope androidpublisher only. Nothing here is a secret, and a missing piece closes the feature (503), never opens it.
const SA = 'tappyai-play-verifier@aerobic-lock-498409-u7.iam.gserviceaccount.com'

describe('config', () => {
  it('the package name defaults to the Android app id and can be overridden', () => {
    expect(googlePlayPackageName({})).toBe('com.tappyai.app')
    expect(googlePlayPackageName({ GOOGLE_PLAY_PACKAGE_NAME: ' com.example.x ' })).toBe('com.example.x')
    expect(googlePlayPackageName({ GOOGLE_PLAY_PACKAGE_NAME: 'not a package!' })).toBe('com.tappyai.app')
  })
  it('the service account is the impersonation target: an email, or nothing', () => {
    expect(googlePlayServiceAccountEmail({ GOOGLE_PLAY_SERVICE_ACCOUNT_EMAIL: ` ${SA} ` })).toBe(SA)
    for (const bad of [undefined, '', 'nope', 'a@b', '-----BEGIN PRIVATE KEY-----']) expect(googlePlayServiceAccountEmail({ GOOGLE_PLAY_SERVICE_ACCOUNT_EMAIL: bad })).toBeNull() // secret-scan:allow a header line alone as a value that must be refused, no key material
  })
  it('configured only when the service account is set (the pool/provider/project defaults are the platform\'s own)', () => {
    expect(isGooglePlayConfigured({})).toBe(false)
    expect(isGooglePlayConfigured({ GOOGLE_PLAY_SERVICE_ACCOUNT_EMAIL: SA })).toBe(true)
  })
  it('the federation settings are the ones the other bridges use, with Play\'s own service account and the androidpublisher scope', () => {
    expect(googlePlayWifConfig({})).toBeNull()
    expect(googlePlayWifConfig({ GOOGLE_PLAY_SERVICE_ACCOUNT_EMAIL: SA })).toEqual({ projectNumber: '1023373437508', poolId: 'vercel-oidc', providerId: 'vercel', serviceAccountEmail: SA })
    expect(googlePlayWifConfig({ GOOGLE_PLAY_SERVICE_ACCOUNT_EMAIL: SA, GCP_PROJECT_NUMBER: '99', GCP_WIF_POOL: 'p', GCP_WIF_PROVIDER: 'v' })).toMatchObject({ projectNumber: '99', poolId: 'p', providerId: 'v' })
    expect(ANDROIDPUBLISHER_SCOPE).toBe('https://www.googleapis.com/auth/androidpublisher')
  })
  it('the purchase flag needs BOTH the switch and the configuration, and is off by default', () => {
    expect(googlePlayPurchasesEnabled({})).toBe(false)
    expect(googlePlayPurchasesEnabled({ GOOGLE_PLAY_PURCHASES_ENABLED: 'true' })).toBe(false)
    expect(googlePlayPurchasesEnabled({ GOOGLE_PLAY_SERVICE_ACCOUNT_EMAIL: SA })).toBe(false)
    expect(googlePlayPurchasesEnabled({ GOOGLE_PLAY_PURCHASES_ENABLED: '1', GOOGLE_PLAY_SERVICE_ACCOUNT_EMAIL: SA })).toBe(false)
    expect(googlePlayPurchasesEnabled({ GOOGLE_PLAY_PURCHASES_ENABLED: 'true', GOOGLE_PLAY_SERVICE_ACCOUNT_EMAIL: SA })).toBe(true)
  })
  it('the RTDN push needs its audience AND the push subscription\'s service account, else null (fail closed)', () => {
    expect(rtdnConfig({})).toBeNull()
    expect(rtdnConfig({ GOOGLE_PLAY_RTDN_AUDIENCE: 'https://www.tappyai.com/api/iap/google/notifications' })).toBeNull()
    expect(rtdnConfig({ GOOGLE_PLAY_RTDN_SERVICE_ACCOUNT_EMAIL: SA })).toBeNull()
    expect(rtdnConfig({ GOOGLE_PLAY_RTDN_AUDIENCE: ' https://www.tappyai.com/api/iap/google/notifications ', GOOGLE_PLAY_RTDN_SERVICE_ACCOUNT_EMAIL: ` ${SA} ` })).toEqual({ audience: 'https://www.tappyai.com/api/iap/google/notifications', email: SA })
  })
})
