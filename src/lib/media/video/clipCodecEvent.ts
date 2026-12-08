// The usage measurement for clip codecs (08/12): which picture codec the clips people bring really have, and what became of them on THIS device. It exists to answer one
// question with real numbers before anything is built for it: how often does a clip arrive in a codec the server's transcoder cannot decode (AV1, VP9), and how often can the
// device convert it? (A clip saved from Facebook is often AV1; an iPhone older than the 15 Pro cannot decode it.)
//
// Privacy: ONLY a closed vocabulary is sent - a codec label, an outcome, a size bucket and a conversion-time bucket. No file name, no exact size or time, no clip content, no
// account data beyond what the shared tracker envelope already carries for every event. It is sent as the existing `feature_use` event (a known type), so no taxonomy or
// database change is needed.

import { codecLabel, type CodecLabel } from './videoCodec'

export type ClipCodecOutcome =
  /** The clip needs no conversion (H.264, HEVC, unknown): it goes up as it is. */
  | 'as_is'
  /** An AV1 / VP9 clip this device converted to H.264. */
  | 'converted'
  /** An AV1 / VP9 clip this device could not convert: the person was told so. */
  | 'unsupported'

export type SizeBucket = 'lt10mb' | '10to50mb' | '50to150mb' | 'gt150mb'
export type TimeBucket = 'lt10s' | '10to30s' | '30to120s' | 'gt120s'

export const CLIP_CODEC_FEATURE = 'clip_codec'

const MB = 1024 * 1024

export function sizeBucket(bytes: number): SizeBucket {
  if (bytes < 10 * MB) return 'lt10mb'
  if (bytes < 50 * MB) return '10to50mb'
  if (bytes <= 150 * MB) return '50to150mb'
  return 'gt150mb'
}

export function timeBucket(ms: number): TimeBucket {
  if (ms < 10_000) return 'lt10s'
  if (ms < 30_000) return '10to30s'
  if (ms <= 120_000) return '30to120s'
  return 'gt120s'
}

export interface ClipCodecEventInput {
  fourcc: string | null
  outcome: ClipCodecOutcome
  sizeBytes: number
  /** How long the conversion took; only for outcome 'converted'. */
  convertMs?: number
  platform?: 'web' | 'ios' | 'android'
}

export interface ClipCodecEvent {
  feature: typeof CLIP_CODEC_FEATURE
  codec: CodecLabel
  outcome: ClipCodecOutcome
  size: SizeBucket
  convert_time?: TimeBucket
  platform: 'web' | 'ios' | 'android'
}

/** The metadata of the `feature_use` event: a closed vocabulary only. */
export function clipCodecEvent(i: ClipCodecEventInput): ClipCodecEvent {
  return {
    feature: CLIP_CODEC_FEATURE,
    codec: codecLabel(i.fourcc),
    outcome: i.outcome,
    size: sizeBucket(i.sizeBytes),
    ...(i.outcome === 'converted' && typeof i.convertMs === 'number' ? { convert_time: timeBucket(i.convertMs) } : {}),
    platform: i.platform ?? 'web',
  }
}
