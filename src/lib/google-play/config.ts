import type { WifConfig } from '@/lib/media/gcpAuth'

// ── Google Play purchases: configuration (Android request 29/11/2026) ───────────────────────────────────────────────────────────────────────────────
//
// KEYLESS, like every other Google bridge of the platform (media, video, FCM): the running Vercel deployment's OIDC token is exchanged at Google STS and IMPERSONATES one dedicated
// service account, which holds the Play Console permissions. No service-account key exists anywhere. This module only reads which account that is; none of it is a secret, and a missing
// piece closes the feature (the route answers 503), it never opens it.
//   GOOGLE_PLAY_SERVICE_ACCOUNT_EMAIL         the impersonated account (tappyai-play-verifier@<project>.iam.gserviceaccount.com)   REQUIRED
//   GOOGLE_PLAY_PACKAGE_NAME                  default com.tappyai.app
//   GCP_PROJECT_NUMBER / GCP_WIF_POOL / GCP_WIF_PROVIDER   the platform's own federation settings, defaults as in the other bridges
//   GOOGLE_PLAY_PURCHASES_ENABLED=true        publishes flags.googlePlayPurchases (only together with the configuration above)
//   GOOGLE_PLAY_RTDN_AUDIENCE / GOOGLE_PLAY_RTDN_SERVICE_ACCOUNT_EMAIL   the Pub/Sub push subscription's OIDC audience and its service account (RTDN route)

export const ANDROIDPUBLISHER_SCOPE = 'https://www.googleapis.com/auth/androidpublisher'
export const DEFAULT_GOOGLE_PLAY_PACKAGE = 'com.tappyai.app'

type Env = Record<string, string | undefined>
const EMAIL = /^[A-Za-z0-9._-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}$/
const PACKAGE = /^[A-Za-z][A-Za-z0-9_]*(\.[A-Za-z][A-Za-z0-9_]*)+$/

export function googlePlayPackageName(env: Env = process.env): string {
  const raw = env.GOOGLE_PLAY_PACKAGE_NAME?.trim()
  return raw && PACKAGE.test(raw) ? raw : DEFAULT_GOOGLE_PLAY_PACKAGE
}

export function googlePlayServiceAccountEmail(env: Env = process.env): string | null {
  const raw = env.GOOGLE_PLAY_SERVICE_ACCOUNT_EMAIL?.trim()
  return raw && EMAIL.test(raw) ? raw : null
}

export function isGooglePlayConfigured(env: Env = process.env): boolean {
  return googlePlayServiceAccountEmail(env) !== null
}

/** What `flags.googlePlayPurchases` publishes: the switch AND the configuration; false by default. */
export function googlePlayPurchasesEnabled(env: Env = process.env): boolean {
  return env.GOOGLE_PLAY_PURCHASES_ENABLED === 'true' && isGooglePlayConfigured(env)
}

/** The federation settings for the Play service account (the same pool and provider as the other bridges), or null when it is not configured. */
export function googlePlayWifConfig(env: Env = process.env): WifConfig | null {
  const serviceAccountEmail = googlePlayServiceAccountEmail(env)
  if (!serviceAccountEmail) return null
  return {
    projectNumber: env.GCP_PROJECT_NUMBER ?? '1023373437508',
    poolId: env.GCP_WIF_POOL ?? 'vercel-oidc',
    providerId: env.GCP_WIF_PROVIDER ?? 'vercel',
    serviceAccountEmail,
  }
}

/** The Pub/Sub push's expected OIDC identity, or null (the RTDN route then refuses everything). */
export function rtdnConfig(env: Env = process.env): { audience: string; email: string } | null {
  const audience = env.GOOGLE_PLAY_RTDN_AUDIENCE?.trim()
  const email = env.GOOGLE_PLAY_RTDN_SERVICE_ACCOUNT_EMAIL?.trim()
  return audience && email && EMAIL.test(email) ? { audience, email } : null
}
