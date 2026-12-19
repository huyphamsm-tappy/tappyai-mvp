import { describe, it, expect } from 'vitest'
import { readFileSync } from 'node:fs'
import { ownedMediaUrl } from '@/lib/reviews/postMediaFields'

// 2/12/2026 audit: /api/explore/process hands `thumbnail_url` to the AI SDK, which fetches it server-side. A public-host check alone still lets a caller make the server fetch any
// internet address; only our own media (storage, video CDN, a YouTube poster) is fetched now.

const env = { GCS_MEDIA_BUCKET: 'tappyai-media-prod', VIDEO_CDN_HOST: 'media.tappyai.com' } as unknown as NodeJS.ProcessEnv

describe('explore/process thumbnail address', () => {
  it('the route drops a thumbnail that is not our own media before the model call', () => {
    const src = readFileSync('src/app/api/explore/process/route.ts', 'utf8')
    expect(src).toContain('!isSafeHttpsUrl(thumbnail_url) || !ownedMediaUrl(thumbnail_url)')
    expect(src.indexOf('ownedMediaUrl(thumbnail_url)')).toBeLessThan(src.indexOf('processContent({'))
  })
  it('our storage and a YouTube poster pass; any other host does not', () => {
    for (const ok of ['https://storage.googleapis.com/tappyai-media-prod/thumbnails/u/a.jpg', 'https://i.ytimg.com/vi/abcdefghijk/hqdefault.jpg']) expect(ownedMediaUrl(ok, env), ok).toBe(true)
    for (const bad of ['https://attacker.example/a.jpg', 'https://storage.googleapis.com/other-bucket/a.jpg', 'http://i.ytimg.com/vi/a/b.jpg']) expect(ownedMediaUrl(bad, env), bad).toBe(false)
  })
})
