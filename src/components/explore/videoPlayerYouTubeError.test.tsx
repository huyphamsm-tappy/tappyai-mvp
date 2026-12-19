// @vitest-environment jsdom
import { describe, it, expect, vi, afterEach } from 'vitest'
import { render, cleanup, act, screen } from '@testing-library/react'
import VideoPlayer from './VideoPlayer'

// The HLS hook is irrelevant to a YouTube card (and pulls in hls.js): stub it.
vi.mock('./useVideoPlayback', () => ({ useVideoPlayback: () => ({ status: 'idle', retry: () => {} }) }))

// A YouTube video that cannot be embedded must never leave YouTube's own grey error box on the card:
// the IFrame API reports it (onError 101/150/153…), the player is dropped and the cover + "watch" link stay.
const WATCH = 'https://www.youtube.com/watch?v=dQw4w9WgXcQ'

function stubVisible() {
  class IO {
    constructor(private cb: IntersectionObserverCallback) {}
    observe(el: Element) { this.cb([{ isIntersecting: true, intersectionRatio: 1, target: el } as IntersectionObserverEntry], this as unknown as IntersectionObserver) }
    disconnect() {}
    unobserve() {}
    takeRecords() { return [] }
  }
  vi.stubGlobal('IntersectionObserver', IO)
}
afterEach(() => { cleanup(); vi.unstubAllGlobals() })

function renderYt() {
  stubVisible()
  return render(<VideoPlayer url={WATCH} sourceType="youtube" sourceUrl={WATCH} active />)
}
function sendFromFrame(container: HTMLElement, data: unknown) {
  const frame = container.querySelector('iframe') as HTMLIFrameElement
  act(() => {
    window.dispatchEvent(new MessageEvent('message', { data: JSON.stringify(data), source: frame.contentWindow }))
  })
}

describe('YouTube clip that cannot play in an embed', () => {
  it('shows the player first', () => {
    const { container } = renderYt()
    expect(container.querySelector('iframe')?.getAttribute('src')).toContain('/embed/dQw4w9WgXcQ')
  })

  it('embedding switched off (onError 150): the iframe goes away and a "watch" link to YouTube stays', () => {
    const { container } = renderYt()
    sendFromFrame(container, { event: 'onError', info: 150 })
    expect(container.querySelector('iframe')).toBeNull()
    const link = screen.getByRole('link')
    expect(link.getAttribute('href')).toBe(WATCH)
  })

  it('the player configuration error (153) is treated the same', () => {
    const { container } = renderYt()
    sendFromFrame(container, { event: 'onError', info: 153 })
    expect(container.querySelector('iframe')).toBeNull()
  })

  it('an ordinary player message does not drop the player', () => {
    const { container } = renderYt()
    sendFromFrame(container, { event: 'infoDelivery', info: { currentTime: 1 } })
    expect(container.querySelector('iframe')).not.toBeNull()
  })

  it('a frame that never starts (YouTube\'s own "152 - 4" box, no error code) is dropped after 12 s', () => {
    vi.useFakeTimers()
    try {
      const { container } = renderYt()
      expect(container.querySelector('iframe')).not.toBeNull()
      act(() => { vi.advanceTimersByTime(12100) })
      expect(container.querySelector('iframe')).toBeNull()
      expect(screen.getByRole('link').getAttribute('href')).toBe(WATCH)
    } finally { vi.useRealTimers() }
  })

  it('a frame that reports "playing" is kept past 12 s', () => {
    vi.useFakeTimers()
    try {
      const { container } = renderYt()
      sendFromFrame(container, { event: 'onStateChange', info: 1 })
      act(() => { vi.advanceTimersByTime(20000) })
      expect(container.querySelector('iframe')).not.toBeNull()
    } finally { vi.useRealTimers() }
  })

  it('a message from another window is ignored', () => {
    const { container } = renderYt()
    act(() => { window.dispatchEvent(new MessageEvent('message', { data: JSON.stringify({ event: 'onError', info: 150 }), source: window })) })
    expect(container.querySelector('iframe')).not.toBeNull()
  })
})
