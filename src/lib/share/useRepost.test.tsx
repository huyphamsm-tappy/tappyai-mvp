// @vitest-environment jsdom
import { afterEach, describe, expect, it, vi } from 'vitest'
import { act, renderHook } from '@testing-library/react'
import { readFileSync } from 'node:fs'
import { useRepost } from './useRepost'

const realFetch = global.fetch
afterEach(() => { global.fetch = realFetch; vi.restoreAllMocks() })

const json = (ok: boolean, body: unknown) => ({ ok, json: async () => body }) as Response

describe('useRepost', () => {
  it('first tap POSTs channel "profile", the second tap DELETEs it', async () => {
    const calls: Array<[string, RequestInit | undefined]> = []
    global.fetch = vi.fn(async (u: unknown, init?: RequestInit) => { calls.push([String(u), init]); return json(true, { shared: true }) }) as unknown as typeof fetch
    const { result } = renderHook(() => useRepost('abc'))
    await act(async () => { await result.current.toggle() })
    expect(result.current.reposted).toBe(true)
    expect(calls[0][0]).toBe('/api/reviews/abc/share')
    expect(calls[0][1]?.method).toBe('POST')
    expect(JSON.parse(String(calls[0][1]?.body))).toEqual({ channel: 'profile' })
    await act(async () => { await result.current.toggle() })
    expect(result.current.reposted).toBe(false)
    expect(calls[1][1]?.method).toBe('DELETE')
  })
  it('a refusal keeps the state and surfaces the server message', async () => {
    global.fetch = vi.fn(async () => json(false, { message: 'Đây là bài của bạn' })) as unknown as typeof fetch
    const { result } = renderHook(() => useRepost('abc'))
    await act(async () => { await result.current.toggle() })
    expect(result.current.reposted).toBe(false)
    expect(result.current.message).toBe('Đây là bài của bạn')
  })
  it('a network error shows the generic failure (empty message), never throws', async () => {
    global.fetch = vi.fn(async () => { throw new Error('offline') }) as unknown as typeof fetch
    const { result } = renderHook(() => useRepost('abc'))
    await act(async () => { await result.current.toggle() })
    expect(result.current.message).toBe('')
    expect(result.current.busy).toBe(false)
  })
})

describe('repost button on the clip rails (pinned)', () => {
  it('both rails (phone feed Post and desktop ClipStage) carry a one-tap repost, hidden on your own clip', () => {
    const feed = readFileSync('src/app/reviews/feedShared.tsx', 'utf8')
    const stage = readFileSync('src/app/reviews/clipStage.tsx', 'utf8')
    expect(feed).toMatch(/\{!isMe && \(\s*<div[^>]*data-repost-action/)
    expect(feed).toContain('useRepost(r.id)')
    expect(stage).toMatch(/\{!isMe && \(\s*<span className="relative">\s*<button[^>]*data-kind="repost"/)
  })
})

describe('repost server contract (pinned)', () => {
  const share = readFileSync('src/app/api/reviews/[id]/share/route.ts', 'utf8')
  const feed = readFileSync('src/app/api/reviews/feed/route.ts', 'utf8')
  it('share route: profile repost is idempotent, refuses own posts, and DELETE removes only the caller\'s profile rows', () => {
    expect(share).toContain("channel === 'profile'")
    expect(share).toMatch(/own_post/)
    expect(share).toMatch(/export async function DELETE/)
    expect(share).toMatch(/\.eq\('user_id', user\.id\)\s*\.eq\('channel', 'profile'\)/)
  })
  it('feed route: reshared mode never steps past the publication gate and reads only the id list with the service key', () => {
    expect(feed).toMatch(/isOwnProfile = Boolean\(filterUserId && user && filterUserId === user\.id\) && !reshared/)
    expect(feed).toContain(".eq('channel', 'profile')")
    expect(feed).toContain("if (reshared) query = query.in('id', resharedIds)")
  })
})
