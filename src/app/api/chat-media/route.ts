import { NextRequest, NextResponse } from 'next/server'
import sharp from 'sharp'
import { requireEligibleUser, productAccessResponse } from '@/lib/account/requireEligibleUser'
import { createAdminClient } from '@/lib/supabase/admin'
import { publicRateLimit } from '@/lib/security/publicRateLimit'
import { sniffImageType, imageMime } from '@/lib/security/imageType'
import { stripImageMetadata } from '@/lib/media/stripImageMetadata'
import { requestLocale } from '@/lib/i18n/requestLocale'
import { serverMessage } from '@/lib/i18n/serverMessages'
import { CHAT_MEDIA_BUCKET, CHAT_MEDIA_KINDS, CHAT_MEDIA_MAX_BYTES } from '@/lib/messaging/media'
import { aiMediaPath } from '@/lib/chat/aiMedia'

/**
 * POST /api/chat-media — upload ONE picture that belongs to a message of the person's chat with Tappy, so the saved history keeps it (owner 30/11/2026; lib/chat/aiMedia.ts).
 *
 * Same guarantees as the Messenger picture upload (api/messaging/threads/[id]/media): the server is the only writer of the private `chat-media` bucket; an account that may use the product
 * (not a guest, 18+); a per-minute limit; the size; the REAL type by magic bytes (JPEG, PNG, WebP: a GIF cannot be re-encoded without risk, SVG/HTML are never pictures); the metadata
 * (EXIF, GPS) removed by re-encoding BEFORE anything is stored. The object goes under "ai/<caller>/<random file>". The answer is the reference a saved message carries
 * ({ path, type, contentType, width, height }); the picture is attached to a conversation only by the PUT /api/conversations that carries that path (which refuses any path outside
 * the caller's folder). Pictures uploaded and never saved stay until the account or the conversation is deleted; the picture has already been sent to the model by /api/chat, so
 * no scan is run here.
 */
export async function POST(req: NextRequest) {
  const locale = requestLocale(req)
  const access = await requireEligibleUser(req)
  if (!access.ok) return productAccessResponse(access)
  const { user } = access

  // 4/12/2026 (security audit): the shared store, not a per-instance counter (the upload costs a re-encode, and many instances multiplied the allowance).
  if (!(await publicRateLimit(`chat:media:${user.id}`, 20, 60_000)).ok) {
    return NextResponse.json({ error: 'rate_limit', message: serverMessage('rate.tooFast', locale) }, { status: 429 })
  }

  let form: FormData
  try {
    form = await req.formData()
  } catch {
    return NextResponse.json({ error: 'invalid_input', message: serverMessage('validation.invalid', locale) }, { status: 400 })
  }
  const file = form.get('file')
  if (!(file instanceof File)) return NextResponse.json({ error: 'file_not_found', message: serverMessage('media.fileNotFound', locale) }, { status: 400 })
  if (file.size > CHAT_MEDIA_MAX_BYTES) {
    return NextResponse.json({ error: 'image_too_large', message: serverMessage('media.imageTooLarge', locale, { n: '5' }) }, { status: 400 })
  }

  // The REAL type, by the leading bytes — not the client's File.type or file name.
  const bytes = new Uint8Array(await file.arrayBuffer())
  const kind = sniffImageType(bytes)
  if (!kind || !CHAT_MEDIA_KINDS.includes(kind)) {
    return NextResponse.json({ error: 'bad_image_type', message: serverMessage('media.imageType', locale) }, { status: 400 })
  }

  // Re-encode without EXIF/XMP (GPS) BEFORE anything is stored; a file that passed the signature but cannot be decoded is refused, never stored untouched.
  let clean: Buffer
  try {
    clean = (await stripImageMetadata(bytes, kind)).bytes
  } catch (e) {
    console.error('[chat-media] metadata strip failed, refusing the upload:', e instanceof Error ? e.message : e)
    return NextResponse.json({ error: 'bad_image_type', message: serverMessage('media.imageType', locale) }, { status: 400 })
  }

  // The picture's size, from the clean bytes. Not essential: without it the picture is still stored (the page then reserves no space).
  let width: number | null = null
  let height: number | null = null
  try {
    const meta = await sharp(clean).metadata()
    width = typeof meta.width === 'number' && meta.width > 0 ? meta.width : null
    height = typeof meta.height === 'number' && meta.height > 0 ? meta.height : null
  } catch { /* stored without a size */ }

  const path = aiMediaPath(user.id, kind)
  const { error } = await createAdminClient().storage.from(CHAT_MEDIA_BUCKET).upload(path, clean, { contentType: imageMime(kind), upsert: false })
  if (error) {
    console.error('[chat-media] upload failed:', error.message)
    return NextResponse.json({ error: 'upload_failed', message: serverMessage('media.uploadFailed', locale) }, { status: 500 })
  }

  return NextResponse.json({ media: { path, type: 'image', contentType: imageMime(kind), width, height } })
}
