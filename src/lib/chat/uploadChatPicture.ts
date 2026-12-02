// The browser side of POST /api/chat-media (see lib/chat/savedAttachments.ts): one picture up, the reference back, or null when the server refused it or could not be reached.
import type { SavedRef } from './savedAttachments'

export async function uploadChatPicture(blob: Blob, name: string): Promise<SavedRef | null> {
  try {
    const form = new FormData()
    form.set('file', blob, name)
    const res = await fetch('/api/chat-media', { method: 'POST', body: form })
    if (!res.ok) return null
    const media = (await res.json())?.media as { path?: unknown; contentType?: unknown; width?: unknown; height?: unknown } | undefined
    if (!media || typeof media.path !== 'string' || typeof media.contentType !== 'string') return null
    return {
      path: media.path,
      contentType: media.contentType,
      name,
      ...(typeof media.width === 'number' ? { width: media.width } : {}),
      ...(typeof media.height === 'number' ? { height: media.height } : {}),
    }
  } catch {
    return null
  }
}

/**
 * A base64 data URL decoded into a Blob, in code. NOT with `fetch(dataUrl)`: the page's Content-Security-Policy (connect-src) does not allow fetching a data: URL, so that call failed before the
 * upload started and no picture was ever kept (measured on production 30/11/2026: a csp-report, and no request to /api/chat-media). Throws on anything that is not `data:<type>[;params];base64,<data>`.
 */
export async function dataUrlToBlob(dataUrl: string): Promise<Blob> {
  const m = /^data:([^,;]+)((?:;[^,;]*)*);base64,([A-Za-z0-9+/_-]*={0,2})$/.exec(dataUrl)
  if (!m) throw new Error('not a base64 data URL')
  const bin = atob(m[3]!.replace(/-/g, '+').replace(/_/g, '/'))
  const bytes = new Uint8Array(bin.length)
  for (let i = 0; i < bin.length; i++) bytes[i] = bin.charCodeAt(i)
  return new Blob([bytes], { type: m[1]! })
}
