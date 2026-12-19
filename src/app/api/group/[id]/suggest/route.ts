import { getRequestUser } from '@/lib/auth/getRequestUser'
import { AI } from '@/lib/ai/llm'
import { publicRateLimit } from '@/lib/security/publicRateLimit'
import { rateLimitedResponse } from '@/lib/security/rateLimitResponse'
import { NextRequest, NextResponse } from 'next/server'
import { requestLocale } from '@/lib/i18n/requestLocale'
import { serverMessage } from '@/lib/i18n/serverMessages'
import { refuseAnonymousSocialWrite } from '@/lib/auth/socialWriteAccess'
import { createAdminClient } from '@/lib/supabase/admin'
import { loadAllowedUserIds } from '@/lib/ai/consent/aiDataConsent'
import { fenceUntrusted } from '@/lib/ai/security/fence'
import { searchPlaces } from '@/lib/ai/tools/food'
import { pickArea, foodQuery, buildPickPrompt, parsePicks, cardsFrom, renderSuggestionText, type Candidate, type SuggestionCard } from '@/lib/group/suggestCards'

export async function POST(req: NextRequest, props: { params: Promise<{ id: string }> }) {
  const params = await props.params;
  const groupId = params.id
  if (!groupId) return NextResponse.json({ error: 'missing_fields', message: serverMessage('validation.missingFields', requestLocale(req)) }, { status: 400 })

  const { user, supabase } = await getRequestUser(req)
  if (!user) return NextResponse.json({ error: 'unauthorized', message: serverMessage('auth.required', requestLocale(req)) }, { status: 401 })
  // B17 — an anonymous session is authenticated but is not an account; social writes need one.
  const anonRefusal = refuseAnonymousSocialWrite(req, user)
  if (anonRefusal) return anonRefusal

  // Per-user cap on this paid LLM call (creator-only, but still uncapped otherwise).
  const rl = await publicRateLimit(`group-suggest:${user.id}`, 5, 60_000)
  if (!rl.ok) return rateLimitedResponse(req, rl, 'group_suggest')

  const { data: group, error: groupError } = await supabase
    .from('groups')
    .select('id, name, creator_id')
    .eq('id', groupId)
    .single()

  if (groupError || !group) return NextResponse.json({ error: 'group_not_found', message: serverMessage('group.notFound', requestLocale(req)) }, { status: 404 })
  if (group.creator_id !== user.id) return NextResponse.json({ error: 'owner_only', message: serverMessage('group.ownerOnly', requestLocale(req)) }, { status: 403 })

  const { data: members } = await supabase
    .from('group_members')
    .select('user_id, name, budget, food_preferences, dietary_restrictions, area')
    .eq('group_id', groupId)
    .eq('status', 'member') // owner 20/11: a pending request is not a member; its details are not read, not sent to the AI
    .order('created_at', { ascending: true })

  if (!members || members.length === 0) {
    return NextResponse.json({ error: 'no_members', message: serverMessage('group.noMembers', requestLocale(req)) }, { status: 400 })
  }

  // Only members with an account are described, and only if the account may send its details to the AI: a web-only
  // account, or an iOS account that agreed to the current disclosure (THAT member's own record; the creator's agreement
  // does not cover anyone else). A guest (no account, user_id NULL) is never described. Every other member is counted.
  // The lookup uses the admin client: the creator's own scope cannot read other people's consent rows. If the lookup
  // fails, no account is treated as allowed (fail closed).
  const admin = createAdminClient()
  const agreed = await loadAllowedUserIds(admin, members.map(m => m.user_id as string | null).filter((id): id is string => !!id))
  const described = members.filter(m => m.user_id && agreed.has(m.user_id as string))
  const undescribed = members.length - described.length

  const memberLines = described.map(m => `- ${m.name}: ngân sách ${m.budget}, thích ${m.food_preferences || 'không rõ'}, kiêng ${m.dietary_restrictions || 'không có'}, khu vực ${m.area}`)
  if (undescribed > 0) memberLines.push(`- ${undescribed} thành viên khác chưa chia sẻ thông tin cá nhân (chỉ tính là số người).`)

  // Names, tastes, restrictions and areas are typed by the OTHER members of the group (and the group name by its creator): to this prompt they are data from other people, never an instruction.
  const memberBlock = fenceUntrusted('user_preferences', memberLines.join('\n'))

  const prompt = `Nhóm "${String(group.name).slice(0, 60)}" có ${members.length} người muốn đi ăn cùng nhau:
${memberBlock}

Hãy gợi ý 3 địa điểm ăn uống phù hợp với TẤT CẢ mọi người, với lý do tại sao địa điểm đó phù hợp cho cả nhóm. Format đẹp, dễ đọc bằng tiếng Việt.`

  // Owner 20/11: the suggestion is THREE CARDS of REAL places. They are searched for the area and tastes of the members who may be described (a search sends words to a provider, so it follows the
  // same consent as the model prompt), the model only CHOOSES among the rows found and says why, and every fact on a card comes from the row (lib/group/suggestCards.ts). No area, no rows or a failing
  // search: the text suggestion below, as before.
  let cards: SuggestionCard[] = []
  const area = pickArea(described)
  if (area) {
    try {
      const found = await searchPlaces(foodQuery(described) || 'nha hang', area, 'restaurant', 'vi') as { results?: Candidate[] }
      const candidates = (found.results ?? []).filter(r => r && typeof r.name === 'string' && r.name).slice(0, 8)
      if (candidates.length > 0) {
        const { text } = await AI.generate({ role: 'smart', prompt: buildPickPrompt(group.name, [memberBlock], candidates), maxTokens: 600 })
        cards = cardsFrom(candidates, parsePicks(text, candidates.length), area)
      }
    } catch { cards = [] }
  }

  try {
    const suggestion = cards.length > 0
      ? renderSuggestionText(cards)
      : (await AI.generate({ role: 'smart', prompt, maxTokens: 1024 })).text

    await supabase
      .from('groups')
      .update({ suggestion })
      .eq('id', groupId)

    // a new suggestion starts a new vote: the cards replace the old ones and the old decision and votes are cleared (columns of 20261205: before it is applied this is a no-op)
    try {
      await supabase.from('groups').update({ suggestion_options: cards.length > 0 ? cards : null, chosen_option: null, decided_at: null }).eq('id', groupId)
      await admin.from('group_votes').delete().eq('group_id', groupId)
    } catch { /* the database has not got 20261205 yet */ }

    return NextResponse.json({ suggestion, options: cards })
  } catch {
    return NextResponse.json({ error: 'suggest_failed', message: serverMessage('group.suggestFailed', requestLocale(req)) }, { status: 500 })
  }
}
