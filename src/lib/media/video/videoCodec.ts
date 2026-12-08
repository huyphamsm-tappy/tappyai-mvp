// Which codec the picture of an MP4 / MOV is stored with, read from the file's own header (moov > trak > mdia(hdlr 'vide') > minf > stbl > stsd), by ranged reads.
//
// Why it exists: the transcoder behind Explore video (Google Transcoder API) cannot decode AV1 or VP9 pictures - the job fails with "Media frames are missing" - while H.264 and
// HEVC pass. A clip saved from Facebook is often AV1, so it sat in "processing" until the job had failed three times. The clients re-encode such a clip to H.264 BEFORE the upload;
// this is the one rule that says which clips need it, shared by tests and by the web composer.
//
// Fail-open on purpose: a file this cannot read with certainty (no moov, a fragmented file, a moov too large) answers null = "unknown", and the clip then takes the ordinary
// path (the server's own checks decide), exactly as before this existed.

import { topLevelBoxes, type RangeReader } from '../clipMetadata'

const MAX_MOOV_BYTES = 32 * 1024 * 1024

/** Picture codecs (the `stsd` sample-entry fourcc) the transcoder cannot decode: AV1 and VP9. */
export const REENCODE_CODECS: ReadonlySet<string> = new Set(['av01', 'vp09'])

export function needsReencode(codec: string | null): boolean {
  return codec !== null && REENCODE_CODECS.has(codec)
}

/**
 * A closed, privacy-safe label for the codec, for the usage measurement: which kinds of clip people really bring (08/12: is AV1 common enough to justify a server-side
 * converter?). Only this fixed vocabulary is ever sent - never the fourcc as read from the file, never a name or a size.
 */
export type CodecLabel = 'h264' | 'hevc' | 'av1' | 'vp9' | 'other' | 'unknown'

export function codecLabel(fourcc: string | null): CodecLabel {
  if (fourcc === null) return 'unknown'
  switch (fourcc) {
    case 'avc1': case 'avc3': return 'h264'
    case 'hvc1': case 'hev1': return 'hevc'
    case 'av01': return 'av1'
    case 'vp09': return 'vp9'
    default: return 'other'
  }
}

const u32 = (b: Uint8Array, o: number) => ((b[o] << 24) >>> 0) + (b[o + 1] << 16) + (b[o + 2] << 8) + b[o + 3]
const typeAt = (b: Uint8Array, o: number) => String.fromCharCode(b[o], b[o + 1], b[o + 2], b[o + 3])

interface Child { type: string; start: number; end: number }

/** The boxes directly inside [start, end) of `buf`; stops quietly at a box that does not fit. */
function children(buf: Uint8Array, start: number, end: number): Child[] {
  const out: Child[] = []
  let p = start
  while (p + 8 <= end) {
    let size = u32(buf, p)
    const type = typeAt(buf, p + 4)
    let header = 8
    if (size === 1) {
      if (p + 16 > end) break
      size = u32(buf, p + 8) * 2 ** 32 + u32(buf, p + 12)
      header = 16
    } else if (size === 0) size = end - p
    if (size < header || p + size > end) break
    out.push({ type, start: p + header, end: p + size })
    p += size
  }
  return out
}

/** The fourcc of the first video sample entry in the file, lowercase-preserving as stored ('avc1', 'hvc1', 'av01', ...), or null when it cannot be told. */
export async function readVideoCodec(read: RangeReader, total: number): Promise<string | null> {
  let boxes
  try { boxes = await topLevelBoxes(read, total) } catch { return null }
  const moovBox = boxes?.find(b => b.type === 'moov')
  if (!moovBox || moovBox.size > MAX_MOOV_BYTES) return null
  let m: Uint8Array
  try { m = await read(moovBox.offset, moovBox.size) } catch { return null }

  for (const trak of children(m, moovBox.headerLen, m.length).filter(c => c.type === 'trak')) {
    const mdia = children(m, trak.start, trak.end).find(c => c.type === 'mdia')
    if (!mdia) continue
    const parts = children(m, mdia.start, mdia.end)
    const hdlr = parts.find(c => c.type === 'hdlr')
    // hdlr payload: version+flags (4), pre_defined (4), handler_type (4).
    if (!hdlr || hdlr.end - hdlr.start < 12 || typeAt(m, hdlr.start + 8) !== 'vide') continue
    const minf = parts.find(c => c.type === 'minf')
    const stbl = minf && children(m, minf.start, minf.end).find(c => c.type === 'stbl')
    const stsd = stbl && children(m, stbl.start, stbl.end).find(c => c.type === 'stsd')
    // stsd payload: version+flags (4), entry_count (4), then the first entry: size (4), format (4).
    if (!stsd || stsd.end - stsd.start < 16) continue
    return typeAt(m, stsd.start + 12)
  }
  return null
}
