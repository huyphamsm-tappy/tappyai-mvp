// Browser-side re-encode of a clip whose picture the server's transcoder cannot decode (AV1, VP9 - see videoCodec.ts) into an H.264 MP4, BEFORE the upload session is opened,
// so the person never waits on a job that is certain to fail. Nothing leaves the device: mediabunny drives the browser's own WebCodecs decoder and encoder.
//
// Loaded lazily (dynamic import) so a page that never meets such a clip pays nothing. A clip that does not need it is returned untouched (the same File object).
// When this device cannot decode the codec or cannot encode H.264 the conversion is not valid and ReencodeUnsupportedError is thrown: the caller says so plainly, and says what to try.

import type { RangeReader } from '../clipMetadata'
import { needsReencode, readVideoCodec } from './videoCodec'

/** The short side of the copy, same as the phone apps (720p). A smaller clip keeps its size. */
export const REENCODE_SHORT_SIDE = 720

export class ReencodeUnsupportedError extends Error {
  constructor() { super('This device cannot re-encode the clip'); this.name = 'ReencodeUnsupportedError' }
}

export interface ReencodeOptions {
  signal?: AbortSignal
  /** Called once, right after the picture codec was read (null = unknown), whether or not a re-encode follows. */
  onCodec?: (codec: string | null) => void
  /** Called once, only when a re-encode really starts (the caller shows its "converting" state then). */
  onStart?: () => void
  /** 0..100 */
  onProgress?: (pct: number) => void
  /** Test seam: the mediabunny module. */
  loadLib?: () => Promise<typeof import('mediabunny')>
}

const even = (v: number) => Math.max(2, Math.round(v) & ~1)

/** The output size for a picture of this DISPLAYED size, or null when it is already at or under 720p on its short side (never upscaled). Both sides are even (H.264). */
export function targetSize(width: number, height: number): { width: number; height: number } | null {
  if (!(width > 0) || !(height > 0)) return null
  const short = Math.min(width, height)
  if (short <= REENCODE_SHORT_SIDE) return null
  const scale = REENCODE_SHORT_SIDE / short
  return { width: even(width * scale), height: even(height * scale) }
}

const mp4Name = (name: string) => `${name.replace(/\.[^./\\]+$/, '') || 'clip'}.mp4`

export async function reencodeIfNeeded(file: File, opts: ReencodeOptions = {}): Promise<File> {
  const read: RangeReader = async (o, n) => new Uint8Array(await file.slice(o, o + n).arrayBuffer())
  const codec = await readVideoCodec(read, file.size)
  opts.onCodec?.(codec)
  if (!needsReencode(codec)) return file

  opts.onStart?.()
  const lib = await (opts.loadLib ?? (() => import('mediabunny')))()
  const input = new lib.Input({ source: new lib.BlobSource(file), formats: lib.ALL_FORMATS })
  const target = new lib.BufferTarget()
  const output = new lib.Output({ format: new lib.Mp4OutputFormat({ fastStart: 'in-memory' }), target })

  let conversion: Awaited<ReturnType<typeof lib.Conversion.init>>
  try {
    conversion = await lib.Conversion.init({
      input,
      output,
      video: track => {
        const size = targetSize(track.displayWidth, track.displayHeight)
        // Medium quality: the server turns every clip into its own 360p / 720p ladder, so a high-rate copy only costs upload time (the default made a 2.9 MB clip 6.8 MB).
        return { codec: 'avc', forceTranscode: true, quality: lib.QUALITY_MEDIUM, ...(size ? { ...size, fit: 'fill' as const } : {}) }
      },
    })
  } catch {
    throw new ReencodeUnsupportedError()
  }
  // No usable video track (the browser cannot decode this codec, or cannot encode H.264) leaves the conversion invalid.
  if (!conversion.isValid || !conversion.utilizedTracks.some(t => t.isVideoTrack())) throw new ReencodeUnsupportedError()

  conversion.onProgress = p => opts.onProgress?.(Math.max(0, Math.min(100, Math.round(p * 100))))
  const onAbort = () => { void conversion.cancel() }
  if (opts.signal?.aborted) { await conversion.cancel(); throw new DOMException('Aborted', 'AbortError') }
  opts.signal?.addEventListener('abort', onAbort, { once: true })
  try {
    await conversion.execute()
  } catch (e) {
    if (e instanceof lib.ConversionCanceledError || opts.signal?.aborted) throw new DOMException('Aborted', 'AbortError')
    throw new ReencodeUnsupportedError()
  } finally {
    opts.signal?.removeEventListener('abort', onAbort)
  }

  const buffer = target.buffer
  if (!buffer || buffer.byteLength === 0) throw new ReencodeUnsupportedError()
  return new File([buffer], mp4Name(file.name), { type: 'video/mp4' })
}
