import { getRequestUser } from '@/lib/auth/getRequestUser'
import { NextRequest, NextResponse } from 'next/server'
import { searchParam } from '@/lib/http/searchParams'
import { requestLocale } from '@/lib/i18n/requestLocale'
import { serverMessage } from '@/lib/i18n/serverMessages'
import { refuseAnonymousSocialWrite } from '@/lib/auth/socialWriteAccess'
import { publicRateLimit } from '@/lib/security/publicRateLimit'
import { rateLimitedResponse } from '@/lib/security/rateLimitResponse'
import type { ChatMessage } from '@/lib/messaging/types'
import { emitMessageNotification, messageNotificationsEnabled } from '@/lib/messaging/messageNotifications'
import { isOwnChatMediaPath, signChatMedia } from '@/lib/messaging/media'

/** What a message row is read with: the text columns and the picture columns (migration 20261109). */
const MESSAGE_COLUMNS = 'id, thread_id, sender_id, body, created_at, media_path, media_type, media_width, media_height, media_expired_at'

/** Matches the CHECK constraint on `chat_messages.body`; the database is the authority. */
const MAX_BODY = 4000
const PAGE_SIZE = 50
/** What `created_at` looks like on the wire (Postgres `timestamptz` as JSON): digits, `T`, an optional fraction, then `Z` or an offset. */
const ISO_TIMESTAMP = /^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}(?:\.\d{1,6})?(?:Z|[+-]\d{2}:\d{2})$/
const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i

interface MessageRow {
  id: string
  thread_id: string
  sender_id: string | null
  body: string
  created_at: string
  media_path?: string | null
  media_type?: string | null
  media_width?: number | null
  media_height?: number | null
  /** Set by the retention job once the picture's object was removed from storage (migration 20261110). */
  media_expired_at?: string | null
}

/**
 * The rows as messages, each picture with a SHORT-LIVED signed link made now by the server. The rows were read with the CALLER's client (row-level security), so a link is
 * only ever made for a message the caller can read. The storage path is not sent to the client: it has no use for it, and the link is all it needs.
 */
async function toMessages(rows: MessageRow[]): Promise<ChatMessage[]> {
  // An expired picture has no object: no link is asked for, and the message says `expired` so the page can show its own copy (if the device has one) or "expired".
  const paths = rows.flatMap(r => (r.media_path && !r.media_expired_at ? [r.media_path] : []))
  const links = await signChatMedia(paths)
  return rows.map(r => ({
    id: r.id,
    threadId: r.thread_id,
    senderId: r.sender_id,
    body: r.body,
    createdAt: r.created_at,
    media: r.media_path
      ? { type: 'image' as const, url: r.media_expired_at ? null : links.get(r.media_path) ?? null, width: r.media_width ?? null, height: r.media_height ?? null, ...(r.media_expired_at ? { expired: true } : {}) }
      : null,
  }))
}

/**
 * 🚨 THE 404 IS A PRIVACY DECISION, NOT A CONVENIENCE.
 *
 * A non-participant asking for a thread gets "not found", never "forbidden".
 * `403` would confirm the thread exists, which turns this endpoint into an
 * oracle for whether two people are talking — the exact fact private messaging
 * is supposed to hide. The read itself is refused by RLS either way; this only
 * decides what the refusal tells the asker.
 */
async function loadThread(
  supabase: Awaited<ReturnType<typeof getRequestUser>>['supabase'],
  threadId: string,
) {
  const { data } = await supabase.from('chat_threads').select('id, kind').eq('id', threadId).maybeSingle()
  return data as { id: string; kind: string } | null
}

export async function GET(req: NextRequest, props: { params: Promise<{ id: string }> }) {
  const params = await props.params;
  const { user, supabase } = await getRequestUser(req)
  if (!user) {
    return NextResponse.json(
      { error: 'unauthorized', message: serverMessage('auth.required', requestLocale(req)) },
      { status: 401 },
    )
  }

  if (!(await loadThread(supabase, params.id))) {
    return NextResponse.json(
      { error: 'not_found', message: serverMessage('server.notFound', requestLocale(req)) },
      { status: 404 },
    )
  }

  // Newest-first with a cursor, then reversed for display: an infinite history
  // must page from the bottom, and offset paging would shift under every new
  // message that arrives while the reader is scrolling.
  // The order is (created_at, id), both newest-first: two messages can share a timestamp, and a cursor on created_at alone (`lt`)
  // skips the ones that tie with the last row of a page. With `beforeId` the cursor is the exact row. Both values are checked before
  // they go into the filter expression (it is a string PostgREST parses: an unchecked value could add its own conditions).
  const before = searchParam(req, 'before')
  const beforeId = searchParam(req, 'beforeId')
  let query = supabase
    .from('chat_messages')
    .select(MESSAGE_COLUMNS)
    .eq('thread_id', params.id)
    .order('created_at', { ascending: false })
    .order('id', { ascending: false })
    .limit(PAGE_SIZE)
  if (before && beforeId && ISO_TIMESTAMP.test(before) && UUID.test(beforeId)) {
    query = query.or(`created_at.lt.${before},and(created_at.eq.${before},id.lt.${beforeId})`)
  } else if (before) {
    query = query.lt('created_at', before)
  }

  const { data, error } = await query
  if (error) {
    console.error('[messaging] message list:', error.message)
    return NextResponse.json(
      { error: 'server_error', message: serverMessage('server.error', requestLocale(req)) },
      { status: 500 },
    )
  }

  const rows = (data ?? []) as MessageRow[]
  return NextResponse.json({
    messages: (await toMessages(rows)).reverse(),
    hasMore: rows.length === PAGE_SIZE,
  })
}

export async function POST(req: NextRequest, props: { params: Promise<{ id: string }> }) {
  const params = await props.params;
  const { user, supabase } = await getRequestUser(req)
  if (!user) {
    return NextResponse.json(
      { error: 'unauthorized', message: serverMessage('auth.required', requestLocale(req)) },
      { status: 401 },
    )
  }
  const anonRefusal = refuseAnonymousSocialWrite(req, user)
  if (anonRefusal) return anonRefusal

  // Per-user, not per-IP: this throttles a runaway client without letting one
  // office network's shared address throttle everyone behind it.
  // SEC4 slice 5: the shared store (in-process only when none is configured), same limit and key as before.
  const rl = await publicRateLimit(`messaging:send:${user.id}`, 60, 60_000)
  if (!rl.ok) return rateLimitedResponse(req, rl, 'messaging_send')

  let payload: unknown
  try {
    payload = await req.json()
  } catch {
    return NextResponse.json(
      { error: 'invalid_input', message: serverMessage('validation.invalid', requestLocale(req)) },
      { status: 400 },
    )
  }

  const raw = (payload as { body?: unknown }).body
  const bodyText = typeof raw === 'string' ? raw.trim() : ''

  // A message is text, a picture, or both. The picture is the PATH the upload route returned: exactly "<this thread>/<the caller>/<file>" (the database CHECK says the
  // same), and the object must really exist (checked below). Width and height are hints for the page's layout: kept only when they are sane integers.
  const rawMedia = (payload as { media?: unknown }).media
  let media: { path: string; width: number | null; height: number | null } | null = null
  if (rawMedia !== undefined && rawMedia !== null) {
    const m = rawMedia as { path?: unknown; width?: unknown; height?: unknown }
    const dim = (n: unknown) => (typeof n === 'number' && Number.isInteger(n) && n >= 1 && n <= 20000 ? n : null)
    if (typeof rawMedia !== 'object' || Array.isArray(rawMedia) || !isOwnChatMediaPath(m.path, params.id, user.id)) {
      return NextResponse.json(
        { error: 'invalid_input', message: serverMessage('validation.invalid', requestLocale(req)) },
        { status: 400 },
      )
    }
    media = { path: m.path, width: dim(m.width), height: dim(m.height) }
  }

  if ((!bodyText && !media) || bodyText.length > MAX_BODY) {
    return NextResponse.json(
      { error: 'invalid_input', message: serverMessage('validation.invalid', requestLocale(req)) },
      { status: 400 },
    )
  }

  // `clientId` (optional): a uuid the client makes once per send attempt and repeats on a retry. A retry after a timeout whose first
  // attempt DID commit then hits the unique index (thread, sender, client_id) and gets the stored row back instead of a second copy.
  const rawClientId = (payload as { clientId?: unknown }).clientId
  if (rawClientId !== undefined && !(typeof rawClientId === 'string' && UUID.test(rawClientId))) {
    return NextResponse.json(
      { error: 'invalid_input', message: serverMessage('validation.invalid', requestLocale(req)) },
      { status: 400 },
    )
  }
  const clientId = typeof rawClientId === 'string' ? rawClientId : null

  if (!(await loadThread(supabase, params.id))) {
    return NextResponse.json(
      { error: 'not_found', message: serverMessage('server.notFound', requestLocale(req)) },
      { status: 404 },
    )
  }

  // The object must really be in storage: a message cannot point at nothing. (A link is made for it; the same link is used in the answer.) A repeat of a send that
  // already committed (clientId) finds its picture here too, because the object is still there.
  if (media && !(await signChatMedia([media.path])).has(media.path)) {
    return NextResponse.json(
      { error: 'invalid_input', message: serverMessage('validation.invalid', requestLocale(req)) },
      { status: 400 },
    )
  }

  // 🔑 `sender_id` is taken from the SESSION, never from the request body, and
  // the INSERT policy asserts it equals `auth.uid()` a second time. A client
  // cannot post as somebody else even if this line were wrong.
  const { data, error } = await supabase
    .from('chat_messages')
    .insert({
      thread_id: params.id, sender_id: user.id, body: bodyText,
      ...(media ? { media_path: media.path, media_type: 'image', media_width: media.width, media_height: media.height } : {}),
      ...(clientId ? { client_id: clientId } : {}),
    })
    .select(MESSAGE_COLUMNS)
    .single()

  if (error && error.code === '23505' && clientId) {
    // The same send already committed (the earlier answer was lost): return that row. No notification again — it went out the first time.
    const { data: existing } = await supabase
      .from('chat_messages')
      .select(MESSAGE_COLUMNS)
      .eq('thread_id', params.id)
      .eq('sender_id', user.id)
      .eq('client_id', clientId)
      .maybeSingle()
    if (existing) return NextResponse.json({ message: (await toMessages([existing as MessageRow]))[0] })
    console.error('[messaging] send: duplicate client id but no stored row')
  }

  // One picture, one message: the unique index on the path refused a picture that another message already carries.
  if (error && error.code === '23505' && media) {
    return NextResponse.json(
      { error: 'invalid_input', message: serverMessage('validation.invalid', requestLocale(req)) },
      { status: 400 },
    )
  }

  if (error) {
    // RLS refusal on a thread that exists but is not the caller's — answered as
    // "not found" for the same reason as above.
    if (error.code === '42501') {
      return NextResponse.json(
        { error: 'not_found', message: serverMessage('server.notFound', requestLocale(req)) },
        { status: 404 },
      )
    }
    // Message requests (migration 20261210): the sender of a waiting request may send 3 text messages until the recipient replies.
    if (error.code === '22023' && error.message.includes('request_limit')) {
      return NextResponse.json(
        { error: 'request_limit', message: serverMessage('messaging.requestLimit', requestLocale(req)) },
        { status: 403 },
      )
    }
    if (error.code === '22023' && error.message.includes('request_text_only')) {
      return NextResponse.json(
        { error: 'request_text_only', message: serverMessage('messaging.requestTextOnly', requestLocale(req)) },
        { status: 403 },
      )
    }
    // The database backstop on sending (trigger chat_messages_send_limit, 120 a minute per sender): answered like the route's own limiter.
    if (error.code === '53400') {
      return NextResponse.json(
        { error: 'rate_limit', message: serverMessage('rate.tooFast', requestLocale(req)) },
        { status: 429 },
      )
    }
    console.error('[messaging] send:', error.message)
    return NextResponse.json(
      { error: 'server_error', message: serverMessage('server.error', requestLocale(req)) },
      { status: 500 },
    )
  }

  // ── MESSENGER → INBOX (Phase 6) ───────────────────────────────────────────
  //
  // The message is stored and the response is owed to the caller; the Inbox
  // notification is an extra. It is awaited only so a failure is logged in the
  // same request, and it cannot throw — `notifyThreadRecipients` swallows its
  // own errors, exactly like every other notification producer.
  //
  // 🚨 OFF BY DEFAULT. `MESSAGE_NOTIFICATIONS_ENABLED` gates the whole path, and
  // while it is off this call reads no rows and emits nothing.
  await notifyThreadRecipients(supabase, params.id, user.id, (data as MessageRow).created_at)

  return NextResponse.json({ message: (await toMessages([data as MessageRow]))[0] })
}

/**
 * Emit one Inbox notification per OTHER participant of the thread.
 *
 * 🚨 The message body is not passed in, and there is no parameter for it. What
 * the notification carries is the sender's name, the thread id and a deep link.
 *
 * The roster is read with the caller's own client, so RLS confirms the caller is
 * in the thread before anyone is notified — a forged thread id yields an empty
 * roster rather than a notification storm aimed at strangers.
 */
async function notifyThreadRecipients(
  supabase: Awaited<ReturnType<typeof getRequestUser>>['supabase'],
  threadId: string,
  senderId: string,
  messageCreatedAt: string,
): Promise<void> {
  // Checked before any query: "off" must mean nothing happens at all.
  if (!messageNotificationsEnabled()) return

  try {
    const { data: roster } = await supabase
      .from('chat_participants')
      .select('user_id')
      .eq('thread_id', threadId)
    const recipients = ((roster ?? []) as { user_id: string }[])
      .map(r => r.user_id)
      .filter(id => id !== senderId)
    if (!recipients.length) return

    const { data: me } = await supabase
      .from('profiles')
      .select('full_name, avatar_url')
      .eq('id', senderId)
      .maybeSingle()
    const sender = me as { full_name: string | null; avatar_url: string | null } | null

    await Promise.all(recipients.map(recipientId => emitMessageNotification({
      recipientId,
      senderId,
      senderName: sender?.full_name?.trim() || 'TappyAI',
      senderAvatarUrl: sender?.avatar_url ?? null,
      threadId,
      messageCreatedAt,
    })))
  } catch (e) {
    // A notification must never fail the send that triggered it.
    console.error('[messaging] message notification:', e)
  }
}
