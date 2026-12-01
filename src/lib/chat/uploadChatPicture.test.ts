import { describe, it, expect, vi } from 'vitest'
import { dataUrlToBlob } from './uploadChatPicture'

// 30/11/2026, measured on production: a picture sent from the web chat was NOT kept, and no request to /api/chat-media was ever made. The page's Content-Security-Policy does not allow `fetch()` of a
// data: URL (a csp-report went out instead), so reading the picture with fetch(dataUrl) failed before the upload started. The data URL is now decoded in code, with no network API.
const PNG_B64 = 'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg=='

describe('dataUrlToBlob', () => {
  it('decodes a base64 data URL into a Blob with its type and exact bytes, without fetch', async () => {
    const f = vi.fn(() => { throw new Error('fetch must not be used (CSP blocks data: URLs)') })
    vi.stubGlobal('fetch', f)
    const blob = await dataUrlToBlob(`data:image/png;base64,${PNG_B64}`)
    expect(f).not.toHaveBeenCalled()
    expect(blob.type).toBe('image/png')
    const bytes = new Uint8Array(await blob.arrayBuffer())
    expect(Array.from(bytes.slice(0, 8))).toEqual([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a])   // the PNG signature
    expect(bytes.length).toBe(Buffer.from(PNG_B64, 'base64').length)
    vi.unstubAllGlobals()
  })
  it('keeps the type of a JPEG, and a data URL with extra parameters before base64', async () => {
    const blob = await dataUrlToBlob('data:image/jpeg;name=a.jpg;base64,/9j/AAAA')
    expect(blob.type).toBe('image/jpeg')
    expect(blob.size).toBe(Buffer.from('/9j/AAAA', 'base64').length)
  })
  it('refuses anything that is not a base64 data URL (a link, a non-base64 data URL, garbage)', async () => {
    await expect(dataUrlToBlob('https://example.com/a.png')).rejects.toThrow()
    await expect(dataUrlToBlob('data:text/plain,hello')).rejects.toThrow()
    await expect(dataUrlToBlob('data:image/png;base64,@@@@')).rejects.toThrow()
  })
})
