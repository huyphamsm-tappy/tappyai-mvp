import { describe, it, expect, vi } from 'vitest'
import { createPlayClient, playClientFromEnv, GooglePlayError } from './api'

// The Google Play Developer API client (androidpublisher v3). Its credential is the keyless impersonation the other bridges use; here the token source and fetch are injected.
const BASE = 'https://androidpublisher.googleapis.com/androidpublisher/v3/applications/com.tappyai.app'
const json = (status: number, body: unknown = {}) => new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json' } })
const make = (f: (url: string, init: RequestInit) => Promise<Response>) =>
  createPlayClient({ getAccessToken: async () => 'ACCESS', packageName: 'com.tappyai.app', fetchImpl: vi.fn(f) as unknown as typeof fetch })

describe('reads', () => {
  it('subscriptionsv2.get: the package, the token URL-encoded, the bearer access token; the body is returned as Google sent it', async () => {
    const f = vi.fn(async (_u: string, _i: RequestInit) => json(200, { subscriptionState: 'SUBSCRIPTION_STATE_ACTIVE' }))
    const c = createPlayClient({ getAccessToken: async () => 'ACCESS', packageName: 'com.tappyai.app', fetchImpl: f as unknown as typeof fetch })
    expect(await c.getSubscription('a/b+c=')).toEqual({ subscriptionState: 'SUBSCRIPTION_STATE_ACTIVE' })
    const [url, init] = f.mock.calls[0]!
    expect(url).toBe(`${BASE}/purchases/subscriptionsv2/tokens/${encodeURIComponent('a/b+c=')}`)
    expect((init.headers as Record<string, string>).Authorization).toBe('Bearer ACCESS')
    expect(init.method ?? 'GET').toBe('GET')
  })
  it('products.get: the product id is part of the path', async () => {
    const f = vi.fn(async (_u: string, _i: RequestInit) => json(200, { purchaseState: 0 }))
    const c = createPlayClient({ getAccessToken: async () => 'ACCESS', packageName: 'com.tappyai.app', fetchImpl: f as unknown as typeof fetch })
    await c.getProduct('tappy_pip_1w', 'tok')
    expect(f.mock.calls[0]![0]).toBe(`${BASE}/purchases/products/tappy_pip_1w/tokens/tok`)
  })
})

describe('acknowledge', () => {
  it('a subscription and a one-time product each have their own endpoint and are POSTs with an empty body', async () => {
    const f = vi.fn(async (_u: string, _i: RequestInit) => json(200, {}))
    const c = createPlayClient({ getAccessToken: async () => 'ACCESS', packageName: 'com.tappyai.app', fetchImpl: f as unknown as typeof fetch })
    await c.acknowledgeSubscription('tappy_promax_1m', 'tok')
    await c.acknowledgeProduct('tappy_pip_1w', 'tok')
    expect(f.mock.calls[0]![0]).toBe(`${BASE}/purchases/subscriptions/tappy_promax_1m/tokens/tok:acknowledge`)
    expect(f.mock.calls[1]![0]).toBe(`${BASE}/purchases/products/tappy_pip_1w/tokens/tok:acknowledge`)
    for (const call of f.mock.calls) { expect(call[1].method).toBe('POST'); expect(call[1].body).toBe('{}') }
  })
  it('a refused acknowledge throws, so the caller reports acknowledged: false', async () => {
    const c = make(async () => json(400, { error: { message: 'already' } }))
    await expect(c.acknowledgeProduct('tappy_pip_1w', 'tok')).rejects.toBeInstanceOf(GooglePlayError)
  })
})

describe('errors: a token Google does not know is the PURCHASE\'s fault, everything else is ours to retry', () => {
  it.each([400, 404, 410])('%s is invalid (the token is not a valid, live purchase)', async (status) => {
    const c = make(async () => json(status))
    await expect(c.getSubscription('t')).rejects.toMatchObject({ name: 'GooglePlayError', kind: 'invalid', status })
  })
  it.each([401, 403, 429, 500, 503])('%s is unavailable (credentials, quota, outage: retry later, never a verdict on the purchase)', async (status) => {
    const c = make(async () => json(status))
    await expect(c.getSubscription('t')).rejects.toMatchObject({ kind: 'unavailable', status })
  })
  it('a network failure or a timeout is unavailable; a failing token source is unavailable', async () => {
    await expect(make(async () => { throw new TypeError('fetch failed') }).getSubscription('t')).rejects.toMatchObject({ kind: 'unavailable' })
    const c = createPlayClient({ getAccessToken: async () => { throw new Error('wif') }, packageName: 'com.tappyai.app', fetchImpl: (async () => json(200)) as unknown as typeof fetch })
    await expect(c.getSubscription('t')).rejects.toMatchObject({ kind: 'unavailable' })
  })
  it('a body that is not JSON is unavailable, and an error never carries the token or the credential', async () => {
    const c = make(async () => new Response('<html>', { status: 200 }))
    const err = await c.getSubscription('SECRET-TOKEN').catch((e) => e as Error)
    expect(err).toMatchObject({ kind: 'unavailable' })
    expect(String((err as Error).message)).not.toContain('SECRET-TOKEN')
    expect(String((err as Error).message)).not.toContain('ACCESS')
  })
  it('an empty token is refused before any request is made', async () => {
    const f = vi.fn(async () => json(200))
    const c = createPlayClient({ getAccessToken: async () => 'A', packageName: 'com.tappyai.app', fetchImpl: f as unknown as typeof fetch })
    await expect(c.getSubscription('')).rejects.toMatchObject({ kind: 'invalid' })
    expect(f).not.toHaveBeenCalled()
  })
})

describe('playClientFromEnv', () => {
  it('is null when the service account is not configured (the routes then answer 503)', () => {
    expect(playClientFromEnv(null, {})).toBeNull()
  })
  it('is a client when it is configured (no network call is made to build it)', () => {
    const c = playClientFromEnv(null, { GOOGLE_PLAY_SERVICE_ACCOUNT_EMAIL: 'tappyai-play-verifier@aerobic-lock-498409-u7.iam.gserviceaccount.com' }, (async () => json(200)) as unknown as typeof fetch)
    expect(typeof c?.getSubscription).toBe('function')
  })
})
