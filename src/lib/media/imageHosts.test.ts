import { describe, it, expect } from 'vitest'
import { readFileSync } from 'node:fs'
import { OPTIMIZABLE_IMAGE_HOSTS, isOptimizableImageSrc, supabaseImageHost } from './imageHosts'

// F-057: the list SafeImage trusts must be exactly the list next/image optimises. If they drift,
// either an allowed host renders a placeholder, or an unlisted one reaches next/image and throws.
describe('OPTIMIZABLE_IMAGE_HOSTS mirrors next.config.mjs images.remotePatterns', () => {
  it('has the same hostnames, all https', () => {
    const cfg = readFileSync('next.config.mjs', 'utf8')
    const block = cfg.slice(cfg.indexOf('remotePatterns'), cfg.indexOf(']', cfg.indexOf('remotePatterns')))
    // The Supabase entry is written `SUPABASE_IMAGE_HOST ?? '*.supabase.co'` (our own project, the wildcard only as the fallback); every other entry is a plain literal.
    const hosts = [...block.matchAll(/hostname:\s*(?:SUPABASE_IMAGE_HOST\s*\?\?\s*)?'([^']+)'/g)].map((m) => m[1])
    const protocols = [...block.matchAll(/protocol:\s*'([^']+)'/g)].map((m) => m[1])
    expect(hosts.length).toBeGreaterThan(0)
    expect(block).toContain("SUPABASE_IMAGE_HOST ?? '*.supabase.co'")
    const own = supabaseImageHost(process.env.NEXT_PUBLIC_SUPABASE_URL)
    const expected = OPTIMIZABLE_IMAGE_HOSTS.map((h) => (h === own ? '*.supabase.co' : h))
    expect([...hosts].sort()).toEqual([...expected].sort())
    expect(new Set(protocols)).toEqual(new Set(['https']))
  })
})

// 4/12/2026 (security audit): only OUR Supabase project may go through the optimizer; another project's files may not.
describe('supabaseImageHost', () => {
  it('is the host of the configured project URL', () => {
    expect(supabaseImageHost('https://abcdefghij.supabase.co')).toBe('abcdefghij.supabase.co')
  })
  it.each([undefined, '', 'not a url'])('falls back to the wildcard when the URL is %s', (u) => {
    expect(supabaseImageHost(u)).toBe('*.supabase.co')
  })
})

describe('isOptimizableImageSrc', () => {
  it.each([
    ['/branding/otter-logo.png', true],
    ['data:image/png;base64,AAAA', true],
    ['blob:http://localhost:3007/abc', true],
    ['https://storage.googleapis.com/tappyai-media-prod/reviews/u/1.jpg', true],
    ['https://zdaprdfgpbpnxyofagmc.supabase.co/storage/v1/object/sign/x/y.png?token=t', true],
    ['https://lh3.googleusercontent.com/a/abc', true],
    ['https://s120-ava-talk.zadn.vn/a.jpg', true],
    // the F-057 repro host
    ['https://images.unsplash.com/photo-1?w=800', false],
    ['http://storage.googleapis.com/x.jpg', false],
    ['//storage.googleapis.com/x.jpg', false],
    ['https://a.b.supabase.co/x.png', false], // `*.` is exactly one label, as in remotePatterns
    ['https://supabase.co/x.png', false],
    ['https://evilsupabase.co/x.png', false],
    ['not a url', false],
    ['', false],
  ])('%s → %s', (src, ok) => {
    expect(isOptimizableImageSrc(src)).toBe(ok)
  })

  it('null / undefined → false', () => {
    expect(isOptimizableImageSrc(null)).toBe(false)
    expect(isOptimizableImageSrc(undefined)).toBe(false)
  })
})
