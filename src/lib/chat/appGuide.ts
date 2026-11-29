// "What can Tappy do / how do I use X in the app" (owner 29/11/2026: asked this, the model answered that it had no guide for Khám phá and Smart Tools and listed a partial set).
// On a turn where the person asks about the app itself, ONE short block describes the app to the model; on every other turn nothing is added (same shape as fileExportNoteFor).
// The Smart Tools list is read from the capability gate the app itself uses (tools/registry.smartTools), so a tool that is switched off (SHOW_* flags) is never promised, and a tool
// switched on later appears here by itself. Pure; decided from the person's own words.
import { normalizeVietnamese } from '@/lib/chat/workspace/historyModel'
import { smartTools } from '@/lib/tools/registry'
import { vi, en } from '@/lib/i18n/v3/web'

// the app, a part of it, or one of its tools is named ...
const APP = /\b(?:tappy|tappyai|app|ung dung|smart ?tools?|cong cu|kham pha|explore|chia bill|nhom an|canh bao lua dao)\b/
// ... and the person asks what it is, what it does, where it is or how to use it
const ASK = /\b(?:tinh nang|chuc nang|lam duoc gi|giup duoc gi|co gi|huong dan|cach (?:dung|su dung)|dung (?:the nao|ra sao)|su dung (?:the nao|ra sao)|o dau|la gi|features?|what can|what does|how do i|how to use|where (?:is|do i)|guide)\b/

/** Did the person ask about the app itself (its features, where something is, how to use it)? */
export function asksAboutApp(userText: string): boolean {
  const t = normalizeVietnamese(userText ?? '').toLowerCase()
  return t.length > 0 && APP.test(t) && ASK.test(t)
}

/** The block for this turn: empty unless the person asked about the app. */
export function appGuideNoteFor(userText: string): string {
  if (!asksAboutApp(userText)) return ''
  const tools = smartTools()
    .map((t) => `- ${vi[t.labelKey]} (${en[t.labelKey]}): ${vi[t.descKey]}${t.auth ? ' [needs sign-in]' : ''}`)
    .join('\n')
  return [
    'ABOUT THE TAPPY APP (the person is asking about the app itself; answer from this, not from memory):',
    '- Home / Chat: ask Tappy anything in the chat bar (food and places, trips and plans, shopping, research, everyday questions); past chats are kept in History.',
    '- Khám phá (Explore): a feed of short videos and posts from the community, with search and category tabs; the person can like, comment, save, share, post their own, and ask Tappy about a video.',
    '- Ưu đãi (Deals): current offers from partner merchants.',
    '- Smart Tools: small tools next to the chat. Available now:',
    tools,
    '- Profile: account, saved items, own reviews, settings.',
    'Reply in the language of the question. Describe only what is listed here; if the person asks about something not listed, say it is not available in this version rather than claiming it exists or describing how it works.',
  ].join('\n')
}
