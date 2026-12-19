import { describe, it, expect } from 'vitest'
import { checkPostMediaFields } from './postMediaFields'

// 2/12/2026 security audit: POST /api/reviews stored source_url / source_type / media_url / thumbnail / photos exactly as sent, so a
// post could carry `javascript:` in the "Watch" link or a tracking-pixel image on any host. One shared rule now decides every
// URL a post may carry.

const ok = { photos: [], media_url: '', thumbnail: '', source_type: 'upload', source_url: '' }

describe('checkPostMediaFields', () => {
  it('accepts an ordinary upload post, a photo post and a YouTube link post', () => {
    expect(checkPostMediaFields(ok)).toEqual({ ok: true })
    expect(checkPostMediaFields({ ...ok, photos: ['https://abc.public.blob.vercel-storage.com/a.jpg'] })).toEqual({ ok: true })
    expect(checkPostMediaFields({
      ...ok, source_type: 'youtube', source_url: 'https://www.youtube.com/watch?v=abcdefghijk', media_url: 'https://www.youtube.com/watch?v=abcdefghijk',
      thumbnail: 'https://i.ytimg.com/vi/abcdefghijk/hqdefault.jpg',
    })).toEqual({ ok: true })
  })
  it('accepts the self-hosted placeholder poster (a relative path under /placeholders/)', () => {
    expect(checkPostMediaFields({ ...ok, thumbnail: '/placeholders/video.svg' })).toEqual({ ok: true })
  })
  it('refuses javascript:, data: and http: in any URL field', () => {
    for (const bad of ['javascript:alert(1)', 'JaVaScRiPt:alert(1)', 'data:text/html,<script>1</script>', 'http://example.com/a.jpg', '//evil.example/a.jpg', ' javascript:alert(1)']) {
      expect(checkPostMediaFields({ ...ok, thumbnail: bad }).ok).toBe(false)
      expect(checkPostMediaFields({ ...ok, media_url: bad }).ok).toBe(false)
      expect(checkPostMediaFields({ ...ok, photos: [bad] }).ok).toBe(false)
      expect(checkPostMediaFields({ ...ok, source_type: 'youtube', source_url: bad }).ok).toBe(false)
    }
  })
  it('refuses a relative path that is not the placeholder folder, and credentials / private hosts', () => {
    expect(checkPostMediaFields({ ...ok, thumbnail: '/api/anything' }).ok).toBe(false)
    expect(checkPostMediaFields({ ...ok, thumbnail: 'https://user:pw@example.com/a.jpg' }).ok).toBe(false)
    expect(checkPostMediaFields({ ...ok, thumbnail: 'https://127.0.0.1/a.jpg' }).ok).toBe(false)
  })
  it('refuses a source_type that is not "upload" or a supported provider (the attack used "tiktok")', () => {
    expect(checkPostMediaFields({ ...ok, source_type: 'tiktok', source_url: 'https://www.tiktok.com/@a/video/1' }).ok).toBe(false)
    expect(checkPostMediaFields({ ...ok, source_type: '<script>' }).ok).toBe(false)
  })
  it('2/12/2026: a picture or video address must be OUR storage, our video CDN, a YouTube poster or a placeholder — not any public host', () => {
    const env = { GCS_MEDIA_BUCKET: 'tappyai-media-prod', VIDEO_CDN_HOST: 'media.tappyai.com' } as unknown as NodeJS.ProcessEnv
    const own = ['https://storage.googleapis.com/tappyai-media-prod/photos/u/a.jpg', 'https://media.tappyai.com/vdel/u/a/manifest.m3u8', 'https://abc.public.blob.vercel-storage.com/a.jpg']
    for (const u of own) {
      expect(checkPostMediaFields({ ...ok, photos: [u], thumbnail: u, media_url: u }, env)).toEqual({ ok: true })
    }
    for (const bad of ['https://tracker.example.com/pixel.gif', 'https://storage.googleapis.com/someone-elses-bucket/a.jpg', 'https://media.tappyai.com.evil.example/a.jpg']) {
      expect(checkPostMediaFields({ ...ok, photos: [bad] }, env)).toEqual({ ok: false, field: 'photos' })
      expect(checkPostMediaFields({ ...ok, thumbnail: bad }, env)).toEqual({ ok: false, field: 'thumbnail' })
      expect(checkPostMediaFields({ ...ok, media_url: bad }, env)).toEqual({ ok: false, field: 'media_url' })
    }
    // with no CDN configured the CDN host is not special
    expect(checkPostMediaFields({ ...ok, thumbnail: 'https://media.tappyai.com/x.jpg' }, {} as unknown as NodeJS.ProcessEnv).ok).toBe(false)
  })
  it('a link post must carry a source_url that really belongs to its provider', () => {
    expect(checkPostMediaFields({ ...ok, source_type: 'youtube', source_url: '' }).ok).toBe(false)
    expect(checkPostMediaFields({ ...ok, source_type: 'youtube', source_url: 'https://evil.example/watch' }).ok).toBe(false)
    expect(checkPostMediaFields({ ...ok, source_type: 'youtube', source_url: 'https://evil.example/?x=youtube.com' }).ok).toBe(false)
    expect(checkPostMediaFields({ ...ok, source_type: 'youtube', source_url: 'https://youtube.com.evil.example/watch' }).ok).toBe(false)
    expect(checkPostMediaFields({ ...ok, source_type: 'youtube', source_url: 'https://youtu.be/abcdefghijk' }).ok).toBe(true)
  })
})
