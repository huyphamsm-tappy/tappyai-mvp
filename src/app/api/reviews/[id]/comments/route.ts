import { createClient } from '@/lib/supabase/server'
import { getRequestUser } from '@/lib/auth/getRequestUser'
import { createAdminClient } from '@/lib/supabase/admin'
import { publicRateLimit } from '@/lib/security/publicRateLimit'
import { rateLimitedResponse } from '@/lib/security/rateLimitResponse'
import { NextRequest, NextResponse } from 'next/server'
import { emitNotification } from '@/lib/notifications/emit'
import { searchParam } from '@/lib/http/searchParams'
import { requestLocale } from '@/lib/i18n/requestLocale'
import { resolveUserLang } from '@/lib/priceWatch/messages'
import { actorShortName, commentNotice, replyNotice } from '@/lib/i18n/socialNotices'
import { serverMessage } from '@/lib/i18n/serverMessages'
import { refuseAnonymousSocialWrite } from '@/lib/auth/socialWriteAccess'
import { refuseUnsafeText } from '@/lib/safety/autoModeration/http'
import { getAccountRestriction, accountRestrictionMessage, accountRestrictionCode, accountRestrictionStatus } from '@/lib/account/accountStatus'

type CommentProfile = { full_name: string | null; avatar_url: string | null }

// review_comments.user_id references auth.users, not public.profiles, so PostgREST has no
// FK path to resolve an implicit profiles(...) embed here (unlike e.g. reviews.user_id).
// Fetch comments and profiles separately and merge in application code instead.
async function attachProfiles<T extends { user_id: string }>(
  supabase: ReturnType<typeof createClient>,
  rows: T[]
): Promise<(T & { profiles: CommentProfile | null })[]> {
  const userIds = Array.from(new Set(rows.map(r => r.user_id)))
  if (userIds.length === 0) return rows.map(r => ({ ...r, profiles: null }))

  const { data: profiles } = await supabase
    .from('profiles')
    .select('id, full_name, avatar_url')
    .in('id', userIds)

  const byId = new Map((profiles || []).map(p => [p.id, { full_name: p.full_name, avatar_url: p.avatar_url }]))
  return rows.map(r => ({ ...r, profiles: byId.get(r.user_id) ?? null }))
}

// reviews.comment_count is a denormalized counter kept in sync by a DB trigger that runs
// AS the requesting user (no SECURITY DEFINER) — with no RLS UPDATE policy on `reviews` for
// ordinary users, that trigger's own update is silently dropped, so the stored column drifts.
// Reads aren't affected by that gap, so compute the true count directly on every request
// instead of trusting the column — this guarantees what's returned always matches reality.
async function getRealCommentCount(supabase: ReturnType<typeof createClient>, reviewId: string): Promise<number> {
  const { count } = await supabase
    .from('review_comments')
    .select('id', { count: 'exact', head: true })
    .eq('review_id', reviewId)
  return count ?? 0
}

// Aggregate each comment's reactions into { reactions: { like: 2, love: 1 }, my_reaction: 'like' }.
// One row per (comment, user) in comment_reactions, so counts are a simple group-by and the
// caller's own reaction (if any) is the single row matching [currentUserId].
async function attachReactions<T extends { id: string }>(
  supabase: ReturnType<typeof createClient>,
  rows: T[],
  currentUserId: string | null,
): Promise<(T & { reactions: Record<string, number>; my_reaction: string | null })[]> {
  const ids = rows.map(r => r.id)
  if (ids.length === 0) return rows.map(r => ({ ...r, reactions: {}, my_reaction: null }))

  const { data } = await supabase
    .from('comment_reactions')
    .select('comment_id, user_id, reaction')
    .in('comment_id', ids)

  const counts = new Map<string, Record<string, number>>()
  const mine = new Map<string, string>()
  for (const r of (data || []) as { comment_id: string; user_id: string; reaction: string }[]) {
    const c = counts.get(r.comment_id) ?? {}
    c[r.reaction] = (c[r.reaction] ?? 0) + 1
    counts.set(r.comment_id, c)
    if (currentUserId && r.user_id === currentUserId) mine.set(r.comment_id, r.reaction)
  }
  return rows.map(r => ({ ...r, reactions: counts.get(r.id) ?? {}, my_reaction: mine.get(r.id) ?? null }))
}

// GET /api/reviews/[id]/comments?limit=30
export async function GET(req: NextRequest, props: { params: Promise<{ id: string }> }) {
  const params = await props.params;
  const limit = Math.min(50, parseInt(searchParam(req, 'limit') || '30'))
  const supabase = createClient()
  const { data: { user } } = await supabase.auth.getUser()

  const { data, error } = await supabase
    .from('review_comments')
    .select('id, body, created_at, user_id, parent_comment_id, hidden_at, hidden_by')
    .eq('review_id', params.id)
    .order('created_at', { ascending: true })
    .limit(limit)

  if (error) return NextResponse.json({ error: 'load_failed', message: serverMessage('comment.loadFailed', requestLocale(req)) }, { status: 500 })

  const withProfiles = await attachProfiles(supabase, data || [])
  const [comments, count] = await Promise.all([
    attachReactions(supabase, withProfiles, user?.id ?? null),
    getRealCommentCount(supabase, params.id),
  ])
  return NextResponse.json({ comments, count })
}

// POST /api/reviews/[id]/comments
export async function POST(req: NextRequest, props: { params: Promise<{ id: string }> }) {
  const params = await props.params;
  const { user, supabase } = await getRequestUser(req)
  if (!user) return NextResponse.json({ error: 'unauthorized', message: serverMessage('auth.required', requestLocale(req)) }, { status: 401 })
  // B17 — an anonymous session is authenticated but is not an account; social writes need one.
  const anonRefusal = refuseAnonymousSocialWrite(req, user)
  if (anonRefusal) return anonRefusal

  // Burst cap: each comment inserts a row AND fires a push to the review owner,
  // so an uncapped POST is a spam vector against that owner.
  // SEC4 slice 5b: the shared limiter, same limit (10 per minute), same key and same copy as before.
  const rl = await publicRateLimit(`comment:${user.id}`, 10, 60_000)
  if (!rl.ok) return rateLimitedResponse(req, rl, 'review_comment', serverMessage('comment.tooFast', requestLocale(req)))

  // Module 08 §4 — a suspended account cannot comment.
  const restriction = await getAccountRestriction(supabase, user.id)
  if (restriction.blocked) {
    return NextResponse.json(
      { error: accountRestrictionMessage(restriction), code: accountRestrictionCode(restriction.reason!) },
      // 503 when the status could not be READ (R-4) — retryable, and not a verdict on the user.
      { status: accountRestrictionStatus(restriction.reason!) }
    )
  }

  let body: string
  let parentId: string | null = null
  try {
    const b = await req.json()
    body = b.body?.trim()
    // Optional: replying to another comment. A one-level thread — a reply's own parentId is
    // ignored by the UI's nesting, matching typical social-app comment threads.
    parentId = typeof b.parentId === 'string' && b.parentId.trim() ? b.parentId.trim() : null
    if (!body || body.length < 1 || body.length > 300) throw new Error('invalid')
  } catch {
    return NextResponse.json({ error: 'invalid_length', message: serverMessage('comment.length', requestLocale(req)) }, { status: 400 })
  }

  // Automatic moderation (Vietnam-law rules): the comment is checked BEFORE it is stored.
  const moderationRefusal = await refuseUnsafeText(req, user.id, 'comment', [body])
  if (moderationRefusal) return moderationRefusal

  const { data: insertedComment, error } = await supabase
    .from('review_comments')
    .insert({ review_id: params.id, user_id: user.id, body, parent_comment_id: parentId })
    .select('id, body, created_at, user_id, parent_comment_id')
    .single()

  // 42501 = refused by row-level security (a block between the commenter and the post's author): 403, not a server error.
  if (error?.code === '42501') return NextResponse.json({ error: 'comment_forbidden', message: serverMessage('comment.postFailed', requestLocale(req)) }, { status: 403 })
  if (error) return NextResponse.json({ error: 'comment_failed', message: serverMessage('comment.postFailed', requestLocale(req)) }, { status: 500 })

  const [withProfile] = await attachProfiles(supabase, [insertedComment])
  const comment = { ...withProfile, reactions: {} as Record<string, number>, my_reaction: null as string | null }

  // Notify (fire-and-forget; a notification never breaks the comment):
  //  - the review owner gets a "comment" row (skipped for a self-comment);
  //  - a REPLY also notifies the author of the PARENT comment with a "reply" row (skipped for a self-reply). When the parent's
  //    author is also the review owner they get ONE row (the reply), not a comment row plus a reply row.
  // Each row is written in the recipient's stored language. The review page has no comment anchor, so the link is the review.
  try {
    const adminSb = createAdminClient()
    const { data: review } = await adminSb
      .from('reviews')
      .select('user_id, place_name')
      .eq('id', params.id)
      .single()

    let parentAuthorId: string | null = null
    if (parentId) {
      const { data: parent } = await adminSb
        .from('review_comments')
        .select('user_id, review_id')
        .eq('id', parentId)
        .maybeSingle()
      // Only a parent that really belongs to THIS review counts (the client sends the id).
      if (parent && parent.review_id === params.id) parentAuthorId = parent.user_id as string
    }

    const ownerId = (review?.user_id as string | undefined) ?? null
    const entityUrl = '/reviews/' + params.id
    const send = async (recipientId: string, kind: 'comment' | 'reply') => {
      const lang = await resolveUserLang(adminSb, recipientId)
      const name = actorShortName(comment.profiles?.full_name, lang)
      const copy = kind === 'reply' ? replyNotice(lang, name, body) : commentNotice(lang, name, body)
      await emitNotification({
        userId: recipientId,
        type: kind,
        category: 'social',
        title: copy.title,
        body: copy.body,
        actorId: user.id,
        entityUrl,
      })
    }

    if (parentAuthorId && parentAuthorId !== user.id) {
      send(parentAuthorId, 'reply').catch(() => {})
    }
    if (ownerId && ownerId !== user.id && ownerId !== parentAuthorId) {
      send(ownerId, 'comment').catch(() => {})
    }
  } catch { /* the comment is saved; the notification is best-effort */ }

  const count = await getRealCommentCount(supabase, params.id)
  return NextResponse.json({ comment, count })
}

// DELETE /api/reviews/[id]/comments?commentId=xxx
export async function DELETE(req: NextRequest, props: { params: Promise<{ id: string }> }) {
  const params = await props.params;
  const commentId = searchParam(req, 'commentId')
  if (!commentId) return NextResponse.json({ error: 'missing_fields', message: serverMessage('validation.missingFields', requestLocale(req)) }, { status: 400 })

  const { user, supabase } = await getRequestUser(req)
  if (!user) return NextResponse.json({ error: 'unauthorized', message: serverMessage('auth.required', requestLocale(req)) }, { status: 401 })
  // B17 — an anonymous session is authenticated but is not an account; social writes need one.
  const anonRefusal = refuseAnonymousSocialWrite(req, user)
  if (anonRefusal) return anonRefusal

  const { error } = await supabase
    .from('review_comments')
    .delete()
    .eq('id', commentId)
  // No `.eq('user_id', …)` here (owner 01/10): RLS decides — the comment's AUTHOR, or the creator of the post it is on
  // (20261001_user_blocks.sql). A comment that is not the caller's to delete matches no row and nothing is deleted.

  if (error) return NextResponse.json({ error: 'delete_failed', message: serverMessage('server.deleteFailed', requestLocale(req)) }, { status: 500 })

  const count = await getRealCommentCount(supabase, params.id)
  return NextResponse.json({ ok: true, count })
}
