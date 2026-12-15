'use client'

import { useCallback, useState } from 'react'

/**
 * "Đăng lại lên trang của tôi": repost a review to the caller's own profile (tab "Chia sẻ").
 * One state per post, driven by POST / DELETE /api/reviews/[id]/share (channel 'profile'). The server answers `already` when it was reposted before,
 * so the first tap can never double it; a second tap takes it off.
 *
 * `message` is the server's own localized sentence for a refusal (signed out, own post…), or null.
 */
export interface RepostState {
  reposted: boolean
  busy: boolean
  message: string | null
  toggle: () => Promise<void>
}

export function useRepost(reviewId: string): RepostState {
  const [reposted, setReposted] = useState(false)
  const [busy, setBusy] = useState(false)
  const [message, setMessage] = useState<string | null>(null)

  const toggle = useCallback(async () => {
    if (busy) return
    setBusy(true)
    setMessage(null)
    const url = `/api/reviews/${encodeURIComponent(reviewId)}/share`
    try {
      const res = reposted
        ? await fetch(url, { method: 'DELETE' })
        : await fetch(url, { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ channel: 'profile' }) })
      if (res.ok) setReposted(!reposted)
      else {
        const body = await res.json().catch(() => null) as { message?: string } | null
        setMessage(body?.message ?? '')
      }
    } catch {
      setMessage('')
    } finally {
      setBusy(false)
    }
  }, [busy, reposted, reviewId])

  return { reposted, busy, message, toggle }
}
