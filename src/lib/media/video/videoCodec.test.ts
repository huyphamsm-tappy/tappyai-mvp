import { describe, expect, it } from 'vitest'
import { codecLabel, needsReencode, readVideoCodec } from './videoCodec'
import { clipCodecEvent, sizeBucket, timeBucket } from './clipCodecEvent'
import { REENCODE_SHORT_SIDE, targetSize } from './clientReencode'
import { flowReducer, INITIAL_FLOW, mapUploadError } from './composerState'

const u32 = (n: number) => Uint8Array.of((n >>> 24) & 255, (n >>> 16) & 255, (n >>> 8) & 255, n & 255)
const ascii = (s: string) => Uint8Array.from([...s].map(c => c.charCodeAt(0)))
const cat = (...parts: Uint8Array[]) => { const out = new Uint8Array(parts.reduce((n, p) => n + p.length, 0)); let o = 0; for (const p of parts) { out.set(p, o); o += p.length } return out }
const box = (type: string, ...payload: Uint8Array[]) => { const body = cat(...payload); return cat(u32(8 + body.length), ascii(type), body) }

/** hdlr: version+flags, pre_defined, handler type, 12 reserved bytes, a name. */
const hdlr = (handler: string) => box('hdlr', u32(0), u32(0), ascii(handler), new Uint8Array(12), Uint8Array.of(0))
/** stsd: version+flags, one entry, whose box type IS the codec fourcc. */
const stsd = (fourcc: string) => box('stsd', u32(0), u32(1), box(fourcc, new Uint8Array(78)))
const trak = (handler: string, fourcc: string) => box('trak', box('mdia', hdlr(handler), box('minf', box('stbl', stsd(fourcc)))))
const file = (...tracks: Uint8Array[]) => cat(box('ftyp', ascii('isom'), u32(0), ascii('isom')), box('moov', box('mvhd', new Uint8Array(100)), ...tracks), box('mdat', new Uint8Array(32)))

const readerOf = (bytes: Uint8Array) => async (o: number, n: number) => bytes.slice(o, o + n)
const codecOf = (bytes: Uint8Array) => readVideoCodec(readerOf(bytes), bytes.length)

describe('readVideoCodec', () => {
  it.each(['avc1', 'hvc1', 'hev1', 'av01', 'vp09'])('reads %s from the video track', async fourcc => {
    expect(await codecOf(file(trak('vide', fourcc)))).toBe(fourcc)
  })

  it('skips the sound track that comes first and answers the picture codec', async () => {
    expect(await codecOf(file(trak('soun', 'mp4a'), trak('vide', 'av01')))).toBe('av01')
  })

  it('answers null when there is no video track', async () => {
    expect(await codecOf(file(trak('soun', 'mp4a')))).toBeNull()
  })

  it('answers null (unknown, fail-open) for bytes that are not an MP4', async () => {
    expect(await codecOf(ascii('this is not a video file at all, just text'))).toBeNull()
    expect(await codecOf(new Uint8Array(0))).toBeNull()
  })

  it('answers null when the moov box is cut short', async () => {
    const whole = file(trak('vide', 'av01'))
    expect(await codecOf(whole.slice(0, whole.length - 60))).toBeNull()
  })
})

describe('needsReencode', () => {
  it('AV1 and VP9 pictures need it - the transcoder fails them ("Media frames are missing")', () => {
    expect(needsReencode('av01')).toBe(true)
    expect(needsReencode('vp09')).toBe(true)
  })
  it('H.264, HEVC and an unknown codec go as they are', () => {
    for (const c of ['avc1', 'avc3', 'hvc1', 'hev1', null]) expect(needsReencode(c)).toBe(false)
  })
})

describe('targetSize', () => {
  it('leaves a clip at or under 720p on its short side alone', () => {
    expect(targetSize(1280, 720)).toBeNull()
    expect(targetSize(720, 1280)).toBeNull()
    expect(targetSize(480, 854)).toBeNull()
  })
  it('scales to 720 on the short side, aspect kept, both sides even', () => {
    expect(targetSize(1920, 1080)).toEqual({ width: 1280, height: 720 })
    expect(targetSize(1080, 1920)).toEqual({ width: 720, height: 1280 })
    const odd = targetSize(1081, 1921)!
    expect(Math.min(odd.width, odd.height)).toBe(REENCODE_SHORT_SIDE)
    expect(odd.width % 2).toBe(0)
    expect(odd.height % 2).toBe(0)
  })
  it('ignores a size it cannot use', () => {
    expect(targetSize(0, 1080)).toBeNull()
    expect(targetSize(Number.NaN, 1080)).toBeNull()
  })
})

describe('clip codec measurement (closed vocabulary, privacy)', () => {
  it('maps a fourcc to a fixed label, never the raw value', () => {
    expect(codecLabel('avc1')).toBe('h264')
    expect(codecLabel('hvc1')).toBe('hevc')
    expect(codecLabel('hev1')).toBe('hevc')
    expect(codecLabel('av01')).toBe('av1')
    expect(codecLabel('vp09')).toBe('vp9')
    expect(codecLabel('xyzw')).toBe('other')
    expect(codecLabel(null)).toBe('unknown')
  })
  it('buckets size and time, so no exact value leaves the device', () => {
    expect(sizeBucket(2 * 1024 * 1024)).toBe('lt10mb')
    expect(sizeBucket(30 * 1024 * 1024)).toBe('10to50mb')
    expect(sizeBucket(150 * 1024 * 1024)).toBe('50to150mb')
    expect(sizeBucket(150 * 1024 * 1024 + 1)).toBe('gt150mb')
    expect(timeBucket(3000)).toBe('lt10s')
    expect(timeBucket(73_000)).toBe('30to120s')
    expect(timeBucket(200_000)).toBe('gt120s')
  })
  it('the event carries only the closed keys, and convert_time only for a converted clip', () => {
    const converted = clipCodecEvent({ fourcc: 'av01', outcome: 'converted', sizeBytes: 21 * 1024 * 1024, convertMs: 73_000 })
    expect(Object.keys(converted).sort()).toEqual(['codec', 'convert_time', 'feature', 'outcome', 'platform', 'size'])
    expect(Object.keys(clipCodecEvent({ fourcc: 'avc1', outcome: 'as_is', sizeBytes: 1 })).sort()).toEqual(['codec', 'feature', 'outcome', 'platform', 'size'])
    // nothing in it can look like an email or a phone number to the server's PII filter
    expect(JSON.stringify(converted)).not.toMatch(/[\w.+-]+@[\w-]+\.[\w-]{2,}|\+?\d[\d\s().-]{7,}\d/)
  })
})

describe('the converting phase', () => {
  it('goes preparing -> converting, shows progress, and a new session moves on to uploading', () => {
    let s = flowReducer(INITIAL_FLOW, { type: 'start' })
    s = flowReducer(s, { type: 'converting' })
    expect(s.phase).toBe('converting')
    s = flowReducer(s, { type: 'progress', pct: 42.4 })
    expect(s.progress).toBe(42)
    s = flowReducer(s, { type: 'session', assetId: 'a' })
    expect(s.phase).toBe('uploading')
    expect(s.progress).toBe(0)
  })
  it('a late converting event after the flow was reset changes nothing', () => {
    expect(flowReducer(INITIAL_FLOW, { type: 'converting' })).toBe(INITIAL_FLOW)
  })
  it('the codec error key maps from the server code and shows as an error phase', () => {
    expect(mapUploadError(422, 'unsupported_codec')).toBe('codec')
    const s = flowReducer(flowReducer(INITIAL_FLOW, { type: 'start' }), { type: 'error', error: 'codec' })
    expect(s.phase).toBe('error')
    expect(s.error).toBe('codec')
  })
})
