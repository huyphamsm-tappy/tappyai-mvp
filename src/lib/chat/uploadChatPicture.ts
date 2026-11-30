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

/** A data URL read into a Blob (the browser's own fetch of a data: URL; no network). */
export async function dataUrlToBlob(dataUrl: string): Promise<Blob> {
  return (await fetch(dataUrl)).blob()
}
