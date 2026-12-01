import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { androidMinVersion } from '@/lib/config/product'
import { __resetAppleCapabilityCache } from '@/lib/auth/appleCapability'
import { __resetDeletionReadyCache } from '@/lib/account/deletionReady'
import { GET } from './route'

// 30/11/2026 (Android request): the app compares its own version with flags.androidMinVersion and nudges an update when older; it also reads flags.exploreVideoPipeline so it need not probe a route
// for a 404. An empty string means "no nudge" (the default); nothing server-side refuses an older app.
describe('androidMinVersion (flags.androidMinVersion in /api/config)', () => {
  it('is empty by default: no nudge', () => {
    expect(androidMinVersion({})).toBe('')
  })
  it('takes a versionCode (digits) or major.minor[.patch] from ANDROID_MIN_VERSION', () => {
    expect(androidMinVersion({ ANDROID_MIN_VERSION: '14' })).toBe('14')
    expect(androidMinVersion({ ANDROID_MIN_VERSION: ' 1.1.0 ' })).toBe('1.1.0')
    expect(androidMinVersion({ ANDROID_MIN_VERSION: '2.0' })).toBe('2.0')
  })
  it('ignores anything else, so a typo never publishes a string the app cannot compare', () => {
    for (const bad of ['', 'v1.2.0', '1.2.3.4', '1.x.0', '1.2.0-beta', '1,2,0', 'latest', '-3', '12345678901']) {
      expect(androidMinVersion({ ANDROID_MIN_VERSION: bad })).toBe('')
    }
  })
})

describe('GET /api/config carries flags.androidMinVersion and flags.exploreVideoPipeline', () => {
  beforeEach(() => {
    __resetAppleCapabilityCache()
    __resetDeletionReadyCache()
    vi.stubGlobal('fetch', vi.fn(async () => new Response('{}', { status: 500 })))
  })
  afterEach(() => {
    vi.unstubAllGlobals()
    vi.unstubAllEnvs()
  })
  it('publishes the version as a string, empty when unset', async () => {
    const a = (await (await GET()).json()) as { flags: Record<string, unknown> }
    expect(a.flags.androidMinVersion).toBe('')
    vi.stubEnv('ANDROID_MIN_VERSION', '14')
    const b = (await (await GET()).json()) as { flags: Record<string, unknown> }
    expect(b.flags.androidMinVersion).toBe('14')
  })
  it('publishes whether the Explore video pipeline is on (the same switch the routes use), a boolean, false by default', async () => {
    const a = (await (await GET()).json()) as { flags: Record<string, unknown> }
    expect(a.flags.exploreVideoPipeline).toBe(false)
    vi.stubEnv('EXPLORE_VIDEO_PIPELINE_ENABLED', 'true')
    const b = (await (await GET()).json()) as { flags: Record<string, unknown> }
    expect(b.flags.exploreVideoPipeline).toBe(true)
  })
  it('subscriptions is always present as a boolean (a client never has to guess)', async () => {
    const a = (await (await GET()).json()) as { flags: Record<string, unknown> }
    expect(typeof a.flags.subscriptions).toBe('boolean')
  })
})
