'use client'

import AiDisclaimer from '@/components/AiDisclaimer'
import '@/components/chat/v206.css'
import { V206_LOOK } from '@/lib/chat/v206Look'
import { useChat } from 'ai/react'
import type { Message } from 'ai'
import { useEffect, useMemo, useRef, useState, useCallback } from 'react'
import { flushSync } from 'react-dom'
import { useRouter } from 'next/navigation'
import Link from 'next/link'
import { Send, Sparkles, Mic, Smile, Image as ImageIcon, Heart, X, Square, RotateCcw, Brain, Info, Plus } from 'lucide-react'
import posthog from 'posthog-js'
import { useDeepResearchOffered } from '@/lib/subscription/modeAccess'
import { takeHomeHandoff } from '@/lib/chat/homeHandoff'
import { wikiFromMedia } from '@/lib/chat/entityProfiles'
import { useServerTTS } from '@/hooks/useServerTTS'
import MessageActionBar from '@/components/chat/MessageActionBar'
import { ProUpsellNote } from '@/components/chat/ProUpsellNote'
import { cn, CATEGORIES, type CategoryId } from '@/lib/utils'
import { inlineLinkTap } from '@/lib/recommendation/handoff'
import { isSafeHttpsUrl } from '@/lib/security/urlGuard'
import { NEWS_SOURCE_LABELS } from '@/lib/chat/sourceLabels'
import { parseRecheckHref, runRecheck } from '@/lib/providers/realtime/recheckLink'

// "Kiểm tra giá & tình trạng" (web): a realtime offer Tappy holds carries a recheck link. The tap re-asks the provider through
// POST /api/booking/recheck and writes the answer BESIDE the link; the booking link next to it stays the CTA. The answer is plain text (never HTML),
// and the only link it can add is the https booking page the SERVER returned.
async function showRecheck(a: HTMLAnchorElement) {
  if (a.dataset.rechecking === '1') return
  a.dataset.rechecking = '1'
  const label = a.textContent
  a.textContent = 'Đang kiểm tra…'
  const note = await runRecheck(a.href)
  a.textContent = label
  delete a.dataset.rechecking
  if (!note) return
  a.parentElement?.querySelectorAll('[data-recheck-note]').forEach(n => { if (n.previousElementSibling === a) n.remove() })
  const span = document.createElement('span')
  span.dataset.recheckNote = note.status
  span.setAttribute('role', 'status')
  span.className = note.status === 'unavailable' ? 'text-[13px] text-red-600 dark:text-red-400' : note.status === 'price_changed' ? 'text-[13px] text-amber-600 dark:text-amber-400' : 'text-[13px] text-gray-600 dark:text-gray-300'
  span.textContent = ` ${note.sentence}`
  if (note.bookingUrl && note.status !== 'unavailable') {
    const open = document.createElement('a')
    open.href = note.bookingUrl
    open.target = '_blank'
    open.rel = 'noopener noreferrer'
    open.className = 'underline ml-1'
    open.textContent = 'Mở trang đặt'
    span.append(' ', open)
  }
  a.insertAdjacentElement('afterend', span)
}

// Security audit 04/11 (W-05): a reply photo that fails to load hides itself. That used to be an inline `onerror="..."` attribute in the markup,
// which forced the page policy to allow inline event handlers. It is now ONE capture-phase listener (the `error` event does not bubble) keyed on
// a data attribute, so the policy can say `script-src-attr 'none'` and an injected `onclick=` / `onerror=` can never run.
if (typeof document !== 'undefined' && !(window as unknown as { __tappyImgErr?: boolean }).__tappyImgErr) {
  ;(window as unknown as { __tappyImgErr?: boolean }).__tappyImgErr = true
  document.addEventListener('error', (e) => {
    const el = e.target
    if (el instanceof HTMLImageElement && el.hasAttribute('data-hide-on-error')) el.style.display = 'none'
  }, true)
}

// A tap on a link inside the rendered reply text: a recheck link runs the recheck in place; a tracked affiliate link reports GA4
// `affiliate_click` (src/lib/recommendation/handoff.ts); every other link is untouched.
export function onMessageLinkClick(e: React.MouseEvent<HTMLDivElement>) {
  const a = (e.target as HTMLElement | null)?.closest?.('a')
  if (!(a instanceof HTMLAnchorElement)) return
  if (parseRecheckHref(a.href)) { e.preventDefault(); void showRecheck(a); return }
  inlineLinkTap(a.href)
}
import { getDynamicPrompts } from '@/lib/suggestedPrompts'
import TripPlanCard from '@/components/TripPlanCard'
import { parsePlan } from '@/lib/structuredContent/parsePlan'
import { parseCTA } from '@/lib/structuredContent/parseCta'
import { parseFollowups } from '@/lib/structuredContent/parseFollowups'
import { parseAsk } from '@/lib/structuredContent/parseAsk'
import AskCard from '@/components/chat/AskCard'
import PresentationBlocks from '@/components/chat/PresentationBlocks'
import { readPresentationFrame, rememberPresentation, recallPresentation } from '@/lib/presentation/read'
import ChoiceCard from '@/components/chat/ChoiceCard'
import { parseChoiceTail, isOtherOption, otherPrefill } from '@/lib/structuredContent/parseChoices'
import { parseMediaBlocks, type MediaEntity } from '@/lib/media/mediaHosts'
import { NewsMediaGrid, EntityCard, EntityPanel, OptionCards } from '@/components/chat/MediaBlocks'
import { ArticleAnswer, EntityRow, ImageGrid, SourcesFooter, summaryOpening } from '@/components/chat/ArticleAnswer'
import { readDocMedia, rememberDocMedia, recallDocMedia } from '@/lib/answerDoc/media'
import { readSubjectImages, rememberSubjectImages, recallSubjectImages, subjectImageMap, galleryImageMap, stopImageMap, subjectKey } from '@/lib/answerDoc/subjectImages'
import { StreamedTextKeeper } from '@/lib/chat/streamedText'
import { useLatencyMarks } from '@/lib/chat/useLatencyMarks'
import VoiceOverlay from '@/components/chat/VoiceOverlay'
import { classifyOutboundAction, emitQuery, emitResultAction, hostOf } from '@/lib/analytics/g1Events'
import ShoppingDecision from '@/components/chat/ShoppingDecision'
import ComparisonBlock from '@/components/chat/structured/ComparisonBlock'
import ConfirmationPrompt from '@/components/chat/structured/ConfirmationPrompt'
import { comparisonFromSynthesis } from '@/lib/structuredContent/comparisonFromSynthesis'
import { useOnlineStatus } from '@/hooks/useOnlineStatus'
import { parseShoppingMarker } from '@/lib/ai/consultative/synthesisView'
import { parsePlacesMarker } from '@/lib/recommendation/marker'
import { readPlacesLiveView } from '@/lib/recommendation/liveView'
import { readProgress, readTurnStatus } from '@/lib/recommendation/progressAnnotation'
import { readResearchStatus, readResearchCharts } from '@/lib/ai/research/deepResearch'
import { rememberResearch, recallResearch } from '@/lib/ai/research/researchMemory'
import { roundDongDecimals } from '@/lib/chat/dongDecimals'
import { chartDataUrl } from '@/lib/answerDoc/reportChart'
import { titleKey } from '@/lib/answerDoc/parse'
import ResearchCard from '@/components/chat/ResearchCard'
import ReportCover, { REPORT_LAYOUT_A } from '@/components/chat/ReportCover'
import ReportExportBar from '@/components/chat/ReportExportBar'
import HomeGreeting from '@/components/chat/HomeGreeting'
import { looksLikeReport } from '@/lib/chat/requestHistory'
import { showsExportBar } from '@/lib/chat/fileRequest'
import { composerSizeFor } from '@/lib/chat/composerSize'
import { isTextFile, readTextFile } from '@/lib/chat/textFile'
import CollapsibleUserText from '@/components/chat/CollapsibleUserText'
import { DEEP_RESET_HEADER, displayResetDate } from '@/lib/plans/deepResearchNotice'
import ReportViewBar from '@/components/chat/ReportViewBar'
import { reportViewOf } from '@/lib/chat/reportView'
import ReportInChat from '@/components/chat/ReportInChat'
import { useReadingState } from '@/components/chat/useReadingState'
import { RESPONSE_PRESENTATION } from '@/lib/chat/presentation'
// workspace v206 (NEXT_PUBLIC_WORKSPACE_V206): itinerary timeline, tips / entity drawers built from the answer's own data
import { WORKSPACE_V206, buildEntityProfile, calloutTips, matchPlace } from '@/lib/chat/v206'
import { v206Store } from '@/lib/chat/v206Store'
import TripTimeline, { TipsPublisher } from '@/components/chat/v206/TripTimeline'
import V206DrawerHost, { useEntityLabels } from '@/components/chat/v206/V206Drawers'
import ReaderLinkInterceptor from '@/components/chat/v206/ReaderLinkInterceptor'
import EntityChipsScope, { chipClick, chipKeyDown } from '@/components/chat/v206/EntityChipsScope'
import { rememberPlacesView, recallPlacesView } from '@/lib/recommendation/liveViewCache'
import { rememberTurnStatus, recallTurnStatus } from '@/lib/recommendation/turnStatusCache'
import PlaceDecision from '@/components/chat/PlaceDecision'
import { placeEmbedPlan } from '@/lib/chat/placeAnchoring'
import EmergencyCard from '@/components/chat/EmergencyCard'
import { readSafetyAnnotation } from '@/lib/safety/emergencyResponse'
import { useTranslation, getStoredLocale } from '@/lib/i18n/useTranslation'
import { planItemNames, withoutListed, textHasTable, splitProfilesByPlaces } from '@/lib/chat/cardDedupe'
import TopicBanner from '@/components/chat/TopicBanner'
import ScrollJumpButtons from '@/components/chat/ScrollJumpButtons'
import { validateModelCtaButtons } from '@/lib/recommendation/ctaValidation'
import { requestedProviderOf } from '@/lib/ai/tools/commerceIntent'
import { inputLocaleFor } from '@/lib/voice/config'
import { readMicEnabled } from '@/lib/voice/micSetting'
import { isNearMeRequest, readSessionFix, requestFreshFix } from '@/lib/location/currentLocation'
import { TappyMascot } from '@/components/TappyMascot'
import { getTappyPose } from '@/lib/TappyMascotState'
import { track } from '@/lib/tracking/tracker'
import { ensureAnonymousSession } from '@/lib/auth/ensureAnonymousSession'
import { attachSavedContext, type SavedMessage } from '@/lib/chat/savedContext'
import { restoredAttachments, withSavedAttachments, type SavedRef } from '@/lib/chat/savedAttachments'
import { uploadChatPicture, dataUrlToBlob } from '@/lib/chat/uploadChatPicture'
import { withCompactedHistory } from '@/lib/chat/requestHistory'
import { withCutWatch } from '@/lib/chat/streamCut'
import { stripRemainingFooter } from '@/lib/chat/footerLine'
import { useChatSessionId } from '@/lib/chat/useChatSessionId'
import { useFinishReveal } from '@/lib/chat/useFinishReveal'
import MessageBoundary, { Deferred } from '@/components/chat/MessageBoundary'
import { useStickToBottom } from '@/components/chat/useStickToBottom'
import { balanceBoldPerLine, repairGluedMarkdown } from '@/lib/chat/markdownNormalize'
import { cleanRepeats } from '@/lib/chat/replyRepeat'
import { isAgeGateMessage, redirectToAgeCheck } from '@/lib/account/ageGateClient'
import { checkAttachment, checkAddition, attachableList, shrinkImage, pastedAttachment, dragHasFiles, normalizedType, docIcon, ATTACH_ACCEPT } from '@/components/chat/composerAttachment'
import UserMessageCopy from '@/components/chat/UserMessageCopy'
import { redirectIfAccountRequired } from '@/lib/auth/accountRequiredClient'

// Mood chips — labels and the message each sends are dictionary keys so both
// localize; the analytics id stays stable across languages.
const MOODS = [
  { emoji: '😊', id: 'Vui', labelKey: 'chat.moodHappy', promptKey: 'chat.moodHappyPrompt' },
  { emoji: '😔', id: 'Buồn', labelKey: 'chat.moodSad', promptKey: 'chat.moodSadPrompt' },
  { emoji: '😤', id: 'Stress', labelKey: 'chat.moodStress', promptKey: 'chat.moodStressPrompt' },
  { emoji: '😴', id: 'Mệt', labelKey: 'chat.moodTired', promptKey: 'chat.moodTiredPrompt' },
  { emoji: '🥱', id: 'Chán', labelKey: 'chat.moodBored', promptKey: 'chat.moodBoredPrompt' },
  { emoji: '🤩', id: 'Hứng', labelKey: 'chat.moodExcited', promptKey: 'chat.moodExcitedPrompt' },
]

const EMOJIS = [
  '😀','😄','😂','🤣','😊','😍',
  '🥰','😘','😎','🤩','😋','😅',
  '😳','😬','🙈','🤭','🤔','😏',
  '😢','😭','😞','😤','😡','😱',
  '👍','❤️','🙏','🎉','🔥','💯',
]

const QUICK_PROMPTS: Record<string, string[]> = {
  food: ['Quán bún bò ngon ở TP.HCM?', 'Cafe view đẹp Hà Nội?', 'Nhà hàng hải sản tươi sống?'],
  shopping: ['Trung tâm mua sắm lớn Sài Gòn?', 'Mua đồ hiệu uy tín?', 'Chợ đêm lưu niệm?'],
  entertainment: ['Rạp chiếu phim IMAX?', 'Quán karaoke bao phòng?', 'Bar rooftop view đẹp?'],
  travel: ['Lịch trình Đà Nẵng 3 ngày 2 người budget 5 triệu', 'Lịch trình Phú Quốc 4 ngày 2 người budget 8 triệu', 'Lịch trình Hội An 2 ngày cuối tuần budget 3 triệu'],
  spa: ['Spa massage giá bình dân?', 'Nail salon gel tốt?', 'Trung tâm dưỡng da uy tín?'],
  general: ['Mình đang phân vân giữa hai lời mời làm việc, giúp mình cân nhắc nhé', 'Giải thích giúp mình lãi kép là gì, cho ví dụ dễ hiểu', 'Lịch trình Đà Nẵng 3 ngày 2 người budget 5 triệu'],
}

// English mirror of QUICK_PROMPTS — picked by the active locale. Vietnamese
// dish/place names stay as-is (proper nouns).
const QUICK_PROMPTS_EN: Record<string, string[]> = {
  food: ['Good bún bò spots in TP.HCM?', 'Cafes with a nice view in Hà Nội?', 'Fresh live-seafood restaurants?'],
  shopping: ['Big shopping malls in Sài Gòn?', 'Trusted stores for brand-name goods?', 'Night markets for souvenirs?'],
  entertainment: ['IMAX movie theaters?', 'Karaoke places with private rooms?', 'Rooftop bars with a great view?'],
  travel: ['Đà Nẵng itinerary, 3 days, 2 people, 5M budget', 'Phú Quốc itinerary, 4 days, 2 people, 8M budget', 'Hội An weekend itinerary, 2 days, 3M budget'],
  spa: ['Affordable massage spas?', 'Good gel nail salons?', 'Trusted skincare centers?'],
  general: ["I'm torn between two job offers — help me weigh them", 'Explain compound interest with an easy example', 'Đà Nẵng itinerary, 3 days, 2 people, 5M budget'],
}

type CTAButton = import('@/lib/structuredContent/parseCta').CTAButton

/**
 * Where the opening question came from, when it did not come from the keyboard.
 *
 * Today one kind: Explore's "Ask Tappy about this place" names the review it sits on. It is a
 * REFERENCE — the route reads the place name/address/caption from the `reviews` row itself,
 * under the caller's RLS — so nothing here can dictate a venue fact. Sent with every request of
 * this thread (follow-ups are about the same clip); absent from every thread that did not
 * start on the button, so ordinary chat payloads are byte-identical to before.
 */
export type ChatContext = { kind: 'explore_clip'; reviewId: string }

interface ChatInterfaceProps {
  initialMessage?: string
  initialCategory?: string
  initialContext?: ChatContext
  conversationId?: string
  savedMessages?: Array<{ role: 'user' | 'assistant'; content: string; attachments?: Array<SavedRef & { url?: string }>; media?: unknown }>
  onSave?: (messages: SavedMessage[], title: string) => void | Promise<void>
}

// 🔑 THE CTA PARSER MOVED, THE EXPORT DID NOT. `parseCTA` now lives in
// `@/lib/structuredContent/parseCta` so the G1 shared-result sanitizer can read the same
// persisted buttons on the server (precedent: `parsePlan`). Re-exported here so the render
// path and the existing tests are unchanged. One wire format, one reader.
export { parseCTA }

/**
 * The same parse, with every model-authored button checked against its own URL.
 *
 * 🚨 `parseCTA` RETURNS THE MODEL'S BUTTONS VERBATIM — label, type and url — so
 * a purchase promise pointing at an aggregator homepage reached the user on a
 * turn that had just reported finding no events (measured 2026-09-09). The card
 * layer never had that problem: `actionLabel` renders a search URL as a SEARCH
 * label. A model-authored button simply never went through it.
 *
 * 🔑 THE URL DECIDES THE KIND, THE LABEL DOES NOT. The rule, the measured
 * examples and the tests live in `lib/recommendation/ctaValidation` — kept out
 * of this file because the B07 ratchet scans `src/components` for Vietnamese
 * text and a quoted example in a COMMENT is enough to trip it.
 *
 * Kept as a separate export so `parseCTA`'s own tests still assert the raw parse.
 */
export function parseCTAValidated(
  content: string,
  t: (key: string, vars?: Record<string, string>) => string,
  /** The user turn(s) this reply answers — a NAMED registry merchant keeps other merchants' buttons out. */
  userTurns?: readonly string[],
): { text: string; buttons: CTAButton[] } {
  const { text, buttons } = parseCTA(content)
  return { text, buttons: validateModelCtaButtons(buttons, t, userTurns ? requestedProviderOf(userTurns) : null) as CTAButton[] }
}

// ── [TAPPY_PLAN] ────────────────────────────────────────────────────────────
//
// 🔑 THE PARSER MOVED, THE EXPORT DID NOT. `parsePlan` now lives in
// `@/lib/structuredContent/parsePlan` so the Planner (`/planner`) can read the same
// persisted marker from a SERVER component without importing this 'use client' module.
// It is re-exported here because four test files and the render path below import it
// from this path, and there is no reason to churn them for a file move.
//
// 🚨 DO NOT re-implement it here or anywhere else. One wire format, one reader.
export { parsePlan }

// 🔑 `parseFollowups` moved to `@/lib/structuredContent/parseFollowups` (same reason as
// `parseCTA` above). Re-exported; not re-implemented.
export { parseFollowups }

function parsePlaceFromUrl(url: string) {
  try {
    const u = new URL(url, 'http://localhost')
    return {
      placeId: u.searchParams.get('placeId') || '',
      name: u.searchParams.get('name') || '',
      address: u.searchParams.get('address') || '',
      type: u.searchParams.get('type') || '',
    }
  } catch {
    return { placeId: '', name: '', address: '', type: '' }
  }
}

function detectFirstPlaceName(text: string, buttons: CTAButton[]): string {
  const booking = buttons.find(b => b.type === 'internal_booking')
  if (booking) {
    const match = booking.url.match(/[?&]name=([^&]+)/)
    if (match) return decodeURIComponent(match[1].replace(/\+/g, ' '))
  }
  const boldMatch = text.match(/\*\*([^*]{3,40})\*\*/)
  if (boldMatch) return boldMatch[1]
  return ''
}

/**
 * Does this reply carry a place worth saving? A rendered place card, a maps / booking /
 * internal-booking button, or — with no card — a bold name that reads like a venue (it is
 * followed by a rating, an address or hours in the same paragraph). A bold phrase alone is
 * not a place: "**cần check kỹ**" in a shopping checklist was offering "Lưu địa điểm".
 */
export function replyHasSavablePlace(text: string, buttons: CTAButton[], placeView: { items?: unknown[] } | null | undefined): boolean {
  if (placeView && Array.isArray(placeView.items) && placeView.items.length > 0) return true
  if (buttons.some(b => b.type === 'maps' || b.type === 'booking' || b.type === 'internal_booking')) return true
  // a rating, a review count or a street address beside a bold name. A bare clock time or the word "open" is NOT a sign of a place (final UAT 19/11: the fuel price, the weather,
  // the news and the flight answers offered "save place" because they mention a time of day).
  return /\*\*[^*\n]{3,60}\*\*[^\n]{0,80}(?:⭐|★|đánh giá|reviews?|\d+\s*(?:đường|street|quận|q\.|phường|district))/i.test(text)
}

function SavePlaceButton({ text, buttons }: { text: string; buttons: CTAButton[] }) {
  const { t } = useTranslation()
  const [open, setOpen] = useState(false)
  const [placeName, setPlaceName] = useState('')
  const [saved, setSaved] = useState(false)
  const [saving, setSaving] = useState(false)
  const detected = detectFirstPlaceName(text, buttons)

  const handleSave = async () => {
    if (!placeName.trim()) return
    setSaving(true)
    try {
      const res = await fetch('/api/favorites', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          placeId: `manual_${Date.now()}`,
          placeName: placeName.trim(),
          placeAddress: '',
          placeType: 'saved',
        }),
      })
      // Only confirm on a real success — previously it showed "✓ saved" even
      // on a 401/500, misleading the user into thinking the place was saved.
      if (!res.ok) throw new Error('save failed')
      setSaved(true)
      // Existing Event Catalog domain event (§15 canonical rename target for the
      // legacy `place_save` type) — reused as-is, not an activation-specific event.
      track('search_result_saved', { place_type: 'saved' })
      setTimeout(() => { setOpen(false); setSaved(false) }, 1500)
    } catch {
      /* leave unsaved so the user can retry; no false success state */
    } finally {
      setSaving(false)
    }
  }

  if (open) {
    return (
      <div className="flex items-center gap-2 mt-2">
        <input
          autoFocus
          value={placeName}
          onChange={e => setPlaceName(e.target.value)}
          placeholder={t('chatui.placePrompt')}
          className="flex-1 text-xs px-3 py-1.5 rounded-xl border border-gray-200 dark:border-gray-700 bg-white dark:bg-gray-900 text-gray-900 dark:text-gray-100 placeholder-gray-400 focus:outline-none focus:ring-2 focus:ring-primary-400"
          onKeyDown={e => { if (e.key === 'Enter') handleSave(); if (e.key === 'Escape') setOpen(false) }}
        />
        <button
          onClick={handleSave}
          disabled={saving || !placeName.trim()}
          className="text-xs px-2.5 py-1.5 rounded-xl bg-interactive text-white disabled:opacity-50 hover:bg-interactive-hover transition-colors"
        >
          {saved ? '✓' : saving ? '...' : t('chatui.save')}
        </button>
        <button onClick={() => setOpen(false)} className="text-gray-400 hover:text-gray-600 dark:hover:text-gray-300 p-0.5">
          <X size={14} />
        </button>
      </div>
    )
  }

  return (
    <button
      onClick={() => { setPlaceName(detected); setOpen(true) }}
      className="inline-flex items-center gap-1 text-xs text-gray-400 hover:text-gray-600 dark:hover:text-gray-300 mt-1 px-1.5 py-1 rounded-lg hover:bg-gray-100 dark:hover:bg-gray-800 transition-colors"
      title={t('chatui.savePlace')}
    >
      🔖 {t('chatui.savePlace')}
    </button>
  )
}

function OnboardingModal({ onClose }: { onClose: (prefs: string[]) => void }) {
  const { t } = useTranslation()
  // District names are proper nouns and stay as they are in both languages. The budget and
  // dietary options are labels, so state holds a stable id and the dictionary supplies the text —
  // otherwise the selection would change identity when the user switched language (B07).
  const DISTRICTS = ['Quận 1', 'Quận 3', 'Bình Thạnh', 'Thủ Đức', 'Gò Vấp']
  const BUDGETS = ['under50', '50to100', '100to200', 'over200']
  const DIETARY_OPTS = ['vegetarian', 'noSeafood', 'noSpicy', 'noGluten', 'none']
  const [district, setDistrict] = useState('')
  const [budget, setBudget] = useState('')
  const [dietary, setDietary] = useState<string[]>([])
  const [customDistrict, setCustomDistrict] = useState('')
  const [saving, setSaving] = useState(false)

  const toggleDietary = (item: string) => {
    if (item === 'none') { setDietary(['none']); return }
    setDietary(prev => {
      const without = prev.filter(d => d !== 'none')
      return without.includes(item) ? without.filter(d => d !== item) : [...without, item]
    })
  }

  const handleSubmit = async () => {
    setSaving(true)
    const prefs: string[] = []
    const loc = district || (customDistrict.trim() ? customDistrict.trim() : '')
    // Stored in the language the user answered in. The preference text is shown back to them on
    // /profile/preferences, and the model reads both languages, so writing it in their own
    // language is both truer and no harder for Tappy to use.
    if (loc) prefs.push(t('chatOnboarding.prefLocation', { area: loc }))
    if (budget) prefs.push(t('chatOnboarding.prefBudget', { budget: t(`chatOnboarding.budget.${budget}`) }))
    dietary.filter(d => d !== 'none').forEach(d => prefs.push(t(`chatOnboarding.diet.${d}`)))
    try {
      await fetch('/api/preferences', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ preferences: prefs }),
      })
    } catch {}
    localStorage.setItem('tappy_onboarded', '1')
    setSaving(false)
    onClose(prefs)
  }

  const handleSkip = () => {
    localStorage.setItem('tappy_onboarded', '1')
    onClose([])
  }

  return (
    <div className="fixed inset-0 z-50 flex items-end sm:items-center justify-center">
      <div className="absolute inset-0 bg-black/40 backdrop-blur-sm" onClick={handleSkip} />
      <div className="relative w-full max-w-md mx-auto bg-white dark:bg-gray-900 rounded-t-3xl sm:rounded-3xl shadow-2xl px-5 pt-6 pb-8 space-y-5">
        <div className="text-center mb-1">
          <div className="w-16 h-16 mx-auto mb-2 select-none overflow-hidden rounded-2xl">
            <TappyMascot pose={getTappyPose({ isWelcome: true })} size={64} eager animated />
          </div>
          <h2 className="text-lg font-bold text-gray-900 dark:text-white">{t('chatOnboarding.title')}</h2>
          <p className="text-sm text-content-secondary mt-1">{t('chatOnboarding.subtitle')}</p>
        </div>

        <div>
          <p className="text-sm font-semibold text-gray-800 dark:text-gray-200 mb-2">{t('chatOnboarding.q1')}</p>
          <div className="flex flex-wrap gap-2 mb-2">
            {DISTRICTS.map(d => (
              <button key={d} onClick={() => { setDistrict(prev => prev === d ? '' : d); setCustomDistrict('') }}
                className={`px-3 py-1.5 rounded-full text-sm border transition-all ${district === d ? 'border-primary-500 bg-interactive text-white' : 'border-gray-200 dark:border-gray-700 text-gray-600 dark:text-gray-400 hover:border-primary-300'}`}>
                {d}
              </button>
            ))}
          </div>
          <input
            value={customDistrict}
            onChange={e => { setCustomDistrict(e.target.value); setDistrict('') }}
            placeholder={t('chatOnboarding.districtPlaceholder')}
            className="w-full text-sm px-3 py-2 rounded-xl border border-gray-200 dark:border-gray-700 bg-white dark:bg-gray-800 text-gray-900 dark:text-gray-100 placeholder-gray-400 focus:outline-none focus:ring-2 focus:ring-primary-400"
          />
        </div>

        <div>
          <p className="text-sm font-semibold text-gray-800 dark:text-gray-200 mb-2">{t('chatOnboarding.q2')}</p>
          <div className="flex flex-wrap gap-2">
            {BUDGETS.map(b => (
              <button key={b} onClick={() => setBudget(prev => prev === b ? '' : b)}
                className={`px-3 py-1.5 rounded-full text-sm border transition-all ${budget === b ? 'border-primary-500 bg-interactive text-white' : 'border-gray-200 dark:border-gray-700 text-gray-600 dark:text-gray-400 hover:border-primary-300'}`}>
                {t(`chatOnboarding.budget.${b}`)}
              </button>
            ))}
          </div>
        </div>

        <div>
          <p className="text-sm font-semibold text-gray-800 dark:text-gray-200 mb-2">{t('chatOnboarding.q3')}</p>
          <div className="flex flex-wrap gap-2">
            {DIETARY_OPTS.map(d => (
              <button key={d} onClick={() => toggleDietary(d)}
                className={`px-3 py-1.5 rounded-full text-sm border transition-all ${dietary.includes(d) ? 'border-primary-500 bg-interactive text-white' : 'border-gray-200 dark:border-gray-700 text-gray-600 dark:text-gray-400 hover:border-primary-300'}`}>
                {t(`chatOnboarding.diet.${d}`)}
              </button>
            ))}
          </div>
        </div>

        <button
          onClick={handleSubmit}
          disabled={saving}
          className="w-full py-3.5 rounded-2xl font-bold text-base bg-interactive hover:bg-interactive-hover text-white transition-all disabled:opacity-60"
        >
          {saving ? t('chatOnboarding.saving') : t('chatOnboarding.start')}
        </button>
        <button onClick={handleSkip} className="w-full text-sm text-gray-400 hover:text-gray-600 dark:hover:text-gray-300 py-1">
          {t('chatOnboarding.skip')}
        </button>
      </div>
    </div>
  )
}

export function FavoriteToggle({ placeId, placeName, placeAddress, placeType }: {
  placeId: string; placeName: string; placeAddress: string; placeType: string
}) {
  const { t } = useTranslation()
  const [saved, setSaved] = useState(false)
  const [loading, setLoading] = useState(false)

  const toggle = async (e: React.MouseEvent) => {
    e.preventDefault()
    e.stopPropagation()
    if (loading || !placeId) return
    setLoading(true)
    setSaved(s => !s)
    try {
      const res = await fetch('/api/favorites', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ placeId, placeName, placeAddress, placeType }),
      })
      // The heart flipped before the answer: put it back unless the server accepted the save. A visitor session is refused (owner 28/11/2026: everything except the chat needs
      // an account): take them to sign in and back here instead of leaving a place shown as saved that was not.
      if (!res.ok) {
        setSaved(s => !s)
        await redirectIfAccountRequired(res)
      }
    } catch { setSaved(s => !s) }
    setLoading(false)
  }

  if (!placeId) return null
  return (
    <button
      onClick={toggle}
      disabled={loading}
      className="inline-flex items-center justify-center w-8 h-8 rounded-xl border border-gray-200 dark:border-gray-700 bg-white dark:bg-gray-900 hover:border-red-300 dark:hover:border-red-700 transition-colors flex-shrink-0 disabled:opacity-50"
      aria-label={saved ? t('chatui.savedFav') : t('chatui.saveFav')}
      title={saved ? t('chatui.savedFav') : t('chatui.saveFav')}
    >
      <Heart size={14} className={saved ? 'fill-red-400 text-red-400' : 'text-gray-400 dark:text-gray-500'} />
    </button>
  )
}

function logCTAClick(button: CTAButton) {
  try {
    fetch('/api/cta-click', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ type: button.type, label: button.label, url: button.url, ts: Date.now() }),
    }).catch(() => {})
  } catch {}
}

// Escape HTML metacharacters BEFORE any markdown→HTML transform. This neutralizes
// raw `< > " &` coming from LLM output, tool results (untrusted external data), or the
// user's own message, preventing HTML/attribute injection when the result is rendered
// via dangerouslySetInnerHTML. Markdown syntax chars ([ ] ( ) * # - ! and the https://
// scheme) are NOT escaped, so every transform below still matches. `&`→`&amp;` inside a
// URL is the correct attribute encoding — the browser decodes it back when requesting.
// Quota/limit copy is BACKEND-OWNED: /api/chat's 429/401 bodies carry the
// user-facing `message` (with the current limit number baked in server-side).
// The client renders that message instead of hardcoding numbers, so raising a
// quota never needs a client change. useChat surfaces the raw response body as
// error.message; fall back to a static line only if it isn't parseable JSON.
function serverErrorMessage(raw: string | undefined): string | null {
  if (!raw) return null
  try {
    const body = JSON.parse(raw)
    return typeof body?.message === 'string' && body.message.trim() ? body.message : null
  } catch { return null }
}

function escapeHtml(s: string): string {
  return s
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
}

// Exported for test only — this is the single transform standing between untrusted LLM/tool
// output and dangerouslySetInnerHTML, and it had no coverage at all.
const IMAGE_HOSTS = /(^|\.)(googleusercontent\.com|gstatic\.com|ggpht\.com|fbcdn\.net|cdninstagram\.com|tiktokcdn\.com|ytimg\.com)$/i
/** Does this URL point at an image (a photo CDN, or an image file)? */
export function isImageUrl(url: string): boolean {
  try {
    const u = new URL(url.replace(/&amp;/g, '&'))
    if (/\.(jpe?g|png|webp|gif|avif)$/i.test(u.pathname)) return true
    // encrypted-tbn*.gstatic.com thumbnails and lh*.googleusercontent.com photos — never a page.
    return IMAGE_HOSTS.test(u.hostname) && !/\/maps\b|\/search\b/.test(u.pathname)
  } catch { return false }
}
const looksLikeUrl = (s: string) => /^\s*(https?:\/\/|www\.)/i.test(s)
/** CONSULT_V3 layouts: the answer's first paragraph and the rest (the media block goes between them, as ChatGPT places it). */
export function splitLeadParagraph(text: string): [string, string] {
  const i = text.search(/\n\s*\n/)
  return i < 0 ? [text, ''] : [text.slice(0, i).trimEnd(), text.slice(i).replace(/^\s+/, '')]
}
/** The tapped bold text names the panel's subject (same words, case and accents ignored; "Elon Musk" ⊂ "Elon Reeve Musk" counts). */
export function sameSubjectName(a: string, b: string): boolean {
  const f = (s: string) => s.normalize('NFD').replace(/[̀-ͯ]/g, '').replace(/đ/gi, 'd').toLowerCase().replace(/[^a-z0-9]+/g, ' ').trim()
  const x = f(a), y = f(b)
  return x.length >= 3 && y.length >= 3 && (x === y || y.includes(x) || x.includes(y))
}
/** CONSULT_V3 UAT build only (inlined at build time): closing decision questions render as a choice card, citations group into one chip. */
const CONSULT_V3_CHOICES = process.env.NEXT_PUBLIC_CONSULT_V3 === '1'
/** TAPPY_ANSWER_V4 build flag (owner 19/10): answers laid out as an article (ArticleAnswer) with the server's item pictures and comparison cards. */
const ANSWER_V4 = process.env.NEXT_PUBLIC_TAPPY_ANSWER_V4 === '1'
/** The six shortcut chips above the message box (advice, explain, nearby, tonight, trip, price watch). Hidden on purpose (owner 19/11): they belong to the old design. */
const ACTION_CHIPS_VISIBLE = process.env.NEXT_PUBLIC_ACTION_CHIPS === '1' // off unless a build says so (the nearby-search tests turn it on)
/** NEXT_PUBLIC_PRESENT_BLOCKS (14/11, layout slice 3; off by default): the blocks the model declared (compare table, ask options, booking handoff) are drawn from the server's live frame. Off: nothing is read, nothing is drawn. */
const PRESENT_BLOCKS = process.env.NEXT_PUBLIC_PRESENT_BLOCKS === '1'
/** A source chip whose label is just its own host ("vnexpress.net", the citation step's label) reads better as the outlet's name. */
const labelIsOwnHost = (label: string, url: string) => {
  try { return label.trim().toLowerCase().replace(/^www\./, '') === new URL(url.replace(/&amp;/g, '&')).hostname.toLowerCase().replace(/^www\./, '') } catch { return false }
}
const LINK_LABELS: Array<[RegExp, string]> = [
  [/(^|\.)(google\.[a-z.]+|goo\.gl|maps\.app\.goo\.gl)$/, 'Google Maps'],
  [/(^|\.)(facebook\.com|fb\.com|fb\.me)$/, 'Facebook'],
  [/(^|\.)(instagram\.com)$/, 'Instagram'],
  [/(^|\.)(tiktok\.com)$/, 'TikTok'],
  [/(^|\.)(youtube\.com|youtu\.be)$/, 'YouTube'],
  [/(^|\.)(shopeefood\.vn)$/, 'ShopeeFood'],
  [/(^|\.)(food\.grab\.com|grab\.com)$/, 'GrabFood'],
  [/(^|\.)(shopee\.vn)$/, 'Shopee'],
  [/(^|\.)(lazada\.vn)$/, 'Lazada'],
  [/(^|\.)(tiki\.vn)$/, 'Tiki'],
  [/(^|\.)(booking\.com)$/, 'Booking.com'],
  [/(^|\.)(traveloka\.com)$/, 'Traveloka'],
  [/(^|\.)(trip\.com)$/, 'Trip.com'],
  [/(^|\.)(agoda\.com)$/, 'Agoda'],
  [/(^|\.)(ticketbox\.vn)$/, 'Ticketbox'],
  [/(^|\.)(go\.isclix\.com)$/, 'Mở trang'],
]
/** A readable label for a link target: the platform's name, else the site's short host — never the URL. */
export function linkLabelFor(url: string): string {
  try {
    const host = new URL(url.replace(/&amp;/g, '&')).hostname.toLowerCase().replace(/^www\./, '')
    if (/(^|\.)google\.[a-z.]+$/.test(host) && !/\/maps|maps\.|goo\.gl/.test(url)) return 'Google'
    for (const [re, label] of LINK_LABELS) if (re.test(host)) return label
    return host.length > 28 ? `${host.slice(0, 26)}…` : host
  } catch { return 'Link' }
}
/**
 * Tappy's own signed click redirect (`/go/at`) is built with the deployment's `NEXT_PUBLIC_SITE_URL` (https only) and signed with that
 * environment's secret. Opened on a DIFFERENT origin (UAT / preview / localhost, whose site URL is the production host) it is rejected there and
 * the button lands on a dead page (UAT 2026-10-07, "Xem giá trên Trip.com / Traveloka"). In the web chat it is therefore opened on the origin the
 * person is on — a relative href. Every other link is untouched.
 */
export function sameSiteClickHref(url: string): string {
  try {
    const u = new URL(url.replace(/&amp;/g, '&'))
    if (u.pathname !== '/go/at' || !/(^|\.)tappyai\.com$/i.test(u.hostname)) return url
    return `${u.pathname}${u.search}`
  } catch { return url }
}
/** One link, one chip: never glued to its neighbour, never a raw URL. */
function linkChip(url: string, label: string, title?: string): string {
  return `<a href="${sameSiteClickHref(url)}"${title ? ` title="${title.replace(/"/g, '&quot;').replace(/'/g, '&#39;')}"` : ''} target="_blank" rel="noopener noreferrer" class="inline-flex items-center align-middle mx-0.5 my-0.5 px-2.5 py-0.5 rounded-full border border-primary-500/40 bg-primary-500/10 text-primary-600 dark:text-primary-300 text-[13px] font-medium no-underline hover:bg-primary-500/20 max-w-full truncate">${label}</a>`
}

// ── POST-UAT B1 (UAT-01 raw ``` fences, UAT-08 raw table pipes, 2026-10-09): code blocks, inline code and GFM tables ──────────
// Code is lifted out FIRST (before bold balancing, link chips, images) into private-use placeholders and put back LAST, escaped:
// nothing inside a code block is ever turned into a link, bold or an image, and no raw HTML from the model is ever interpreted.
// A fence still open at the end of the text (mid-stream) renders as code until it closes — never as a stray "```".
const CODE_MARK = (n: number) => `${n}`
const CODE_MARK_RE = /(\d+)/g
function liftCode(content: string): { text: string; blocks: string[] } {
  const blocks: string[] = []
  const put = (html: string) => { blocks.push(html); return CODE_MARK(blocks.length - 1) }
  let text = content.replace(/(^|\n)[ \t]*```[ \t]*([\w#+.-]{0,20})[^\n]*\n([\s\S]*?)(?:\n[ \t]*```[ \t]*(?=\n|$)|$(?![\s\S]))/g, (_m, pre: string, lang: string, body: string) => {
    const label = lang ? `<div class="text-[11px] uppercase tracking-wide text-gray-400 dark:text-gray-500 px-3 pt-2">${escapeHtml(lang)}</div>` : ''
    return `${pre}${put(`<div class="my-2 rounded-xl bg-gray-100 dark:bg-gray-800/80 border border-gray-200 dark:border-gray-700 overflow-hidden" data-md="code">${label}<pre class="m-0 px-3 py-2 overflow-x-auto text-[13px] leading-relaxed whitespace-pre"><code${lang ? ` data-lang="${escapeHtml(lang)}"` : ''}>${escapeHtml(body.replace(/\n$/, ''))}</code></pre></div>`)}`
  })
  // inline `code` (single backticks, one line)
  text = text.replace(/`([^`\n]{1,200})`/g, (_m, c: string) => put(`<code class="px-1 py-0.5 rounded bg-gray-100 dark:bg-gray-800 text-[0.92em]">${escapeHtml(c)}</code>`))
  return { text, blocks }
}
const TABLE_SEP = /^\s*\|?\s*:?-{2,}:?\s*(?:\|\s*:?-{2,}:?\s*)+\|?\s*$/
const cellsOf = (row: string) => row.trim().replace(/^\|/, '').replace(/\|$/, '').split('|').map(c => c.trim())
/** GFM tables → a scrollable <table> on ONE line (the message body is pre-wrap: newlines inside the markup would render). */
function renderTables(escaped: string): string {
  const lines = escaped.split('\n')
  const out: string[] = []
  for (let i = 0; i < lines.length; i++) {
    if (i + 1 < lines.length && /\|/.test(lines[i]) && TABLE_SEP.test(lines[i + 1])) {
      const head = cellsOf(lines[i])
      const align = cellsOf(lines[i + 1]).map(c => /^:-+:$/.test(c) ? 'center' : /-:$/.test(c) ? 'right' : 'left')
      const rows: string[][] = []
      let j = i + 2
      while (j < lines.length && /\|/.test(lines[j]) && lines[j].trim()) { rows.push(cellsOf(lines[j])); j++ }
      const td = (c: string, k: number, tag: 'th' | 'td') => `<${tag} class="px-3 py-1.5 border-b border-gray-200 dark:border-gray-700${tag === 'th' ? ' font-semibold bg-gray-50 dark:bg-gray-800/60' : ''}" style="text-align:${align[k] ?? 'left'}">${c}</${tag}>`
      out.push(`<div class="my-2 overflow-x-auto max-w-full" data-md="table"><table class="text-[13px] border-collapse min-w-full"><thead><tr>${head.map((c, k) => td(c, k, 'th')).join('')}</tr></thead><tbody>${rows.map(r => `<tr>${head.map((_, k) => td(r[k] ?? '', k, 'td')).join('')}</tr>`).join('')}</tbody></table></div>`)
      i = j - 1
      continue
    }
    out.push(lines[i])
  }
  return out.join('\n')
}

export function formatMessage(content: string) {
  const lifted = liftCode(roundDongDecimals(content))
  // Security audit 04/11 (W-07): a code block is put back only in the text BETWEEN tags. A marker that a URL / label / alt pattern swallowed
  // sits INSIDE a tag (an href, an alt, a title); restoring the block's HTML there let its quotes close the attribute and the rest of the code
  // text parse as attributes (`onclick=`). Inside a tag the marker is simply dropped.
  return formatMessageBody(lifted.text)
    .replace(new RegExp(`(<[^>]*>)|${CODE_MARK_RE.source}`, 'g'), (_m, tag: string | undefined, n: string) => (tag ? tag.replace(CODE_MARK_RE, '') : lifted.blocks[Number(n)] ?? ''))
    // The body is pre-wrap: a newline next to a BLOCK (code / table) would paint an empty line above and below it.
    .replace(/\n+(<div class="my-2[^"]*"[^>]*data-md="(?:code|table)")/g, '$1')
    .replace(/(<\/(?:pre|table)><\/div>)\n+/g, '$1')
}

function formatMessageBody(content: string) {
  // Images first — render before link processing to avoid conflicts. Group any run of
  // consecutive image lines (a place's photo gallery) into one horizontally-scrollable
  // strip instead of stacking them vertically, so 3 photos swipe left/right like a carousel.
  // Bold is balanced per line FIRST: a matched pair renders bold, an unmatched `**` (model slip,
  // guard cut, a pair split by a line break) is dropped — never painted, never an empty <em>.
  // UAT 2026-09-28 (owner P1c/P1d): the answer showed raw googleusercontent / facebook URLs, links
  // glued together ("Official WebsiteGoogle Maps"), a broken "Ảnh địa điểm" photo link and big blank
  // gaps. Normalised here, for every vertical: blank-line runs a guard left behind collapse to one
  // paragraph break; a link whose target IS an image renders as the image; every other link is a
  // separate chip with a readable label — a URL is never printed as text.
  // 18/11: the items of a list or the rows of a table the model wrote with no line break are drawn one per line (the text a stream already sent cannot be rewritten by the server)
  const normalized = balanceBoldPerLine(repairGluedMarkdown(content))
    .replace(/[ \t]+\n/g, '\n')
    .replace(/\n{3,}/g, '\n\n')
    // [Ảnh địa điểm](https://…googleusercontent…) — a photo, written as a link.
    .replace(/(^|[^!])\[([^\]\n]*)\]\((https?:\/\/[^\s)]+)\)/g, (m, pre: string, label: string, url: string) => isImageUrl(url) ? `${pre}![${label}](${url})` : m)
    // A bare image URL on its own is a photo too.
    .replace(/(^|\s)(https?:\/\/[^\s<)\]]+)/g, (m, pre: string, url: string) => isImageUrl(url) ? `${pre}![](${url})` : m)
  const withImages = renderTables(escapeHtml(normalized)).replace(
    /(?:!\[[^\]]*\]\(https?:\/\/[^\s)]+\)[ \t]*\n?)+/g,
    (block) => {
      const imgs = [...block.matchAll(/!\[([^\]]*)\]\((https?:\/\/[^\s)]+)\)/g)]
      if (imgs.length === 0) return block
      // Gate 2 N1/N2 (D-N3): the browser loads an image only from a safe https URL (no http:, internal host, private IP or userinfo) — covers
      // stored messages written before the server-side checks. An unsafe one is dropped, never shown as a link. `src` is HTML-escaped here.
      const safe = imgs.filter(([, , src]) => isSafeHttpsUrl(src.replace(/&amp;/g, '&')))
      if (safe.length === 0) return '\n'
      const imgTags = safe.map(([, alt, src]) =>
        `<img src="${src}" alt="${alt}" data-zoomable="true" style="width:200px;height:160px;object-fit:cover;border-radius:12px;flex-shrink:0;scroll-snap-align:start;cursor:zoom-in" loading="lazy" data-hide-on-error="1"/>`
      ).join('')
      return `\n<div style="display:flex;gap:8px;overflow-x:auto;margin:8px 0;padding-bottom:2px;-webkit-overflow-scrolling:touch;scroll-snap-type:x mandatory">${imgTags}</div>\n`
    }
  )
  // CONSULT_V3 layouts: the citation step's " ([a](u1), [b](u2))" becomes ONE source chip "a +1" (title lists every source); a single cited
  // source loses its brackets. Off the build flag: unchanged.
  // A news host reads as its outlet's name (sourceLabels.ts); the grouped path only, so the default chips are unchanged.
  const newsName = (url: string): string | null => {
    try {
      const host = new URL(url.replace(/&amp;/g, '&')).hostname.toLowerCase().replace(/^www\./, '')
      return NEWS_SOURCE_LABELS.find(([re]) => re.test(host))?.[1] ?? null
    } catch { return null }
  }
  const nice = (label: string, url: string) => newsName(url) ?? (looksLikeUrl(label) || labelIsOwnHost(label, url) ? linkLabelFor(url) : label)
  const grouped = CONSULT_V3_CHOICES
    ? withImages.replace(/\s?\((\[[^\]\n]+\]\(https?:\/\/[^\s)]+\)(?:\s*,\s*\[[^\]\n]+\]\(https?:\/\/[^\s)]+\))*)\)/g, (_m, inner: string) => {
      const links = [...inner.matchAll(/\[([^\]\n]+)\]\((https?:\/\/[^\s)]+)\)/g)].map(m => ({ label: nice(m[1], m[2]), url: m[2] }))
      const names = [...new Set(links.map(l => l.label))]
      return ` ${linkChip(links[0].url, links.length > 1 ? `${links[0].label} +${links.length - 1}` : links[0].label, names.join(', '))}`
    })
    : withImages
  return grouped
    .replace(/\[([^\]]+)\]\((https?:\/\/[^\s)]+)\)/g, (_m, label: string, url: string) => linkChip(url, looksLikeUrl(label) ? linkLabelFor(url) : label))
    // A bare URL is never printed: it becomes a chip named for where it goes ("Facebook", "Google Maps").
    // Only in TEXT, never inside a tag: a URL inside an attribute value (a photo's alt) became a nested <a> whose quote closed the attribute,
    // and the rest of the URL parsed as attributes — an `on…=` handler. Tags pass through untouched.
    .replace(/(<[^>]*>)|(^|[^"'>=])(https?:\/\/[^\s<]+)/g, (_m, tag: string | undefined, pre: string, url: string) => tag ?? `${pre}${linkChip(url, linkLabelFor(url))}`)
    .replace(/^### (.+)$\n?/gm, '<div class="font-semibold mt-3 mb-1">$1</div>')
    .replace(/^## (.+)$\n?/gm, '<div class="font-semibold text-base mt-3 mb-1">$1</div>')
    .replace(/\*\*(.*?)\*\*/g, '<strong>$1</strong>')
    .replace(/\*(.*?)\*/g, '<em>$1</em>')
    // Underscore italic (_text_). Boundary-guarded so it never matches
    // underscores inside URLs/hrefs (which are flanked by url chars, not spaces).
    .replace(/(^|[\s(>])_(?!_)([^_\n]+?)_(?=[\s.,;:!?)<]|$)/g, '$1<em>$2</em>')
    .replace(/^(\d+)\.\s+(.+)$\n?/gm, '<div class="flex gap-2 my-1"><span class="text-gray-400 dark:text-gray-500 tabular-nums flex-shrink-0">$1.</span><span>$2</span></div>')
    .replace(/^- (.+)$\n?/gm, '<li>$1</li>')
    .replace(/(?:<li>.*?<\/li>)+/g, (m) => `<ul class="list-disc pl-5 my-2 space-y-1">${m}</ul>`)
}

// When a shopping decision is rendered, the raw listing photos the stream filter
// injected become a 9-image flood the decision replaces. Strip the image
// markdown (never the order/platform LINKS — those have no `!`) and keep the
// first image as the decision's representative hero. Only ever called for a
// message that HAS a synthesis view, so place/food photo galleries are untouched.
// Exported for test.
export function stripProductImages(text: string): { text: string; firstImage: string | null } {
  const re = /!\[[^\]]*\]\((https?:\/\/[^\s)]+)\)/g
  let firstImage: string | null = null
  let m: RegExpExecArray | null
  while ((m = re.exec(text))) { if (!firstImage) firstImage = m[1] }
  const stripped = text
    // Drop the trailing app-injected media block ("📸 Hình ảnh & link review" /
    // "📸 Images & review links") whole — header, listing names and links: the
    // decision card presents the offers, so this raw list is pure duplication.
    .replace(/\n*📸 _(?:Hình ảnh & link review|Images & review links):_[\s\S]*$/u, '')
    // …and any inline product image markdown left in the prose.
    .replace(/!\[[^\]]*\]\((https?:\/\/[^\s)]+)\)/g, '')
    .replace(/\n{3,}/g, '\n\n').trim()
  return { text: stripped, firstImage }
}

// Smooth typewriter reveal for the streaming reply.
// The server/network delivers tokens in big bursts (measured: a 398-char reply
// arrived in just 3 chunks of 71/147/116 chars), which reads as text "jumping"
// in rigid blocks. This decouples what's shown from how the bytes arrive: we
// keep the full streamed text as the target and reveal it a few chars per frame
// (ease-out: bigger gap → faster catch-up) so it always reads like fluid typing,
// regardless of burst size. When streaming ends we snap to the full text so the
// final render is never truncated.
// A markdown link/image is ATOMIC to the typewriter: never stop the reveal inside one.
//
// The reveal slices `target` at an arbitrary character. formatMessage() only recognises a
// COMPLETE `![alt](https://…)` — so while the closing `)` is still unrevealed, the prefix falls
// through every transform and the raw URL is painted as visible text. Order links clear that
// window in a frame or two because they are short; a ~120-char Google thumbnail URL does not,
// which is why production showed working ShopeeFood links beside a giant raw
// `![Ảnh địa điểm](https://encrypted-tbn0…` on the very same injected block.
//
// Only a real token is withheld. The full `target` is consulted to confirm the shape, so
// ordinary prose containing `[` or `(` — "giá (khoảng 50k)", `[CTA_BUTTONS]`, `[FOLLOWUPS]` —
// is never delayed waiting for a `)` that is not coming.
const MD_TOKEN = /^!?\[[^\]\n]*\]\([^\s)]*\)/
export function markdownSafeRevealEnd(target: string, end: number): number {
  if (end <= 0 || end >= target.length) return end
  const shown = target.slice(0, end)
  let open = shown.lastIndexOf('[')
  if (open === -1) return end
  if (open > 0 && shown[open - 1] === '!') open -= 1
  const m = MD_TOKEN.exec(target.slice(open))
  // Not a markdown token, or it is already fully revealed — reveal as proposed.
  if (!m || open + m[0].length <= end) return end
  // Token is mid-reveal: hold the whole thing back until its closing ')' arrives.
  return open
}

function useSmoothText(target: string, active: boolean): string {
  const [shown, setShown] = useState(target)
  const targetRef = useRef(target)
  const shownRef = useRef(target)
  targetRef.current = target

  useEffect(() => {
    // Not streaming (idle, or a completed message): show the full text at once.
    if (!active) {
      shownRef.current = target
      setShown(target)
      return
    }
    // A brand-new stream starts near-empty; if the current shown text is longer
    // than the new target (message switched/reset), snap back before revealing.
    if (shownRef.current.length > target.length) {
      shownRef.current = target.slice(0, 0)
    }
    let raf = 0
    let alive = true
    const tick = () => {
      if (!alive) return
      const tgt = targetRef.current
      const cur = shownRef.current
      if (cur.length < tgt.length) {
        const gap = tgt.length - cur.length
        const reveal = Math.max(2, Math.ceil(gap / 8)) // ease-out catch-up
        const next = tgt.slice(0, markdownSafeRevealEnd(tgt, cur.length + reveal))
        shownRef.current = next
        setShown(next)
      } else if (cur.length > tgt.length) {
        shownRef.current = tgt
        setShown(tgt)
      }
      raf = requestAnimationFrame(tick)
    }
    raf = requestAnimationFrame(tick)
    return () => { alive = false; cancelAnimationFrame(raf) }
    // Re-run when the target grows so a running loop always sees fresh bytes via
    // the ref; `active` toggles start/stop.
  }, [active, target])

  return active ? shown : target
}

function TappyAvatar({ category, active, searching, error: isError, listening }: {
  category?: string; active?: boolean; searching?: boolean; error?: boolean; listening?: boolean
}) {
  const pose = getTappyPose({
    category,
    hasError: isError,
    isListening: listening,
    isSearching: active && searching,
    isStreaming: active && !searching,
    isWelcome: false,
  })
  return (
    <div className="w-8 h-8 rounded-xl flex-shrink-0 mt-0.5 select-none overflow-hidden">
      <TappyMascot pose={pose} size={32} eager animated />
    </div>
  )
}

/** owner 20/11/2026: the note "the Deep Research reports are used up" belongs to the question it answered; it survives the rebuild of this component when a new chat moves to /chat/<id> (module state lives as long as the page). */
let deepResetMemo: { date: string; userText: string } | null = null

/** owner 20/11/2026: the typing box grows to a cap and then SCROLLS (it was capped with overflow hidden: a long question could not be scrolled). */
function fitComposer(el: HTMLTextAreaElement): void {
  el.style.height = 'auto'
  const s = composerSizeFor(el.scrollHeight)
  el.style.height = s.heightPx + 'px'
  el.style.overflowY = s.scrollable ? 'auto' : 'hidden'
}

export default function ChatInterface({
  initialMessage,
  initialCategory = 'general',
  initialContext,
  conversationId,
  savedMessages,
  onSave,
}: ChatInterfaceProps) {
  const router = useRouter()
  const { t, locale } = useTranslation()
  // A1 (2026-10-02): the thread stays pinned to its end while it grows (see useStickToBottom).
  const { scrollRef, contentRef, pin, pinned } = useStickToBottom<HTMLDivElement, HTMLDivElement>()
  // A reply stream that closed without its finish frame (streamCut.ts): the UI offers «answer again».
  const [streamCut, setStreamCut] = useState(false)
  const cutAwareFetch = useMemo(() => withCutWatch(withCompactedHistory, () => setStreamCut(true)), [])
  const inputRef = useRef<HTMLTextAreaElement>(null)
  // Tracks the in-flight save so internal_booking clicks can await it before
  // navigating — prevents the race where the user clicks before router.replace
  // fires, which would leave /chat (not /chat/{id}) as the Back target.
  const savePromiseRef = useRef<Promise<void> | null>(null)
  // Set to true from the moment onFinish starts until the save completes.
  // Allows the CTA click handler to block even when savePromiseRef.current is
  // momentarily null (between onFinish being queued and it actually running).
  const savePendingRef = useRef(false)
  // Pictures the person sent (owner 30/11/2026): a reopened conversation shows them again (the server made fresh links) and the references of every message already saved are remembered, so a
  // later save uploads nothing twice and never loses one (lib/chat/savedAttachments.ts).
  const restoredRef = useRef<ReturnType<typeof restoredAttachments> | null>(null)
  if (restoredRef.current === null) restoredRef.current = restoredAttachments(savedMessages ?? [])
  // Always-current mirror of `messages`. onFinish's own `messages` closure is
  // captured at submit time (the running request holds the submit-time onFinish,
  // per @ai-sdk/react's useCallback triggerRequest) and does NOT include the
  // user's just-sent message — persisting from it dropped the last user turn.
  const messagesRef = useRef<Message[]>([])
  const category = initialCategory as CategoryId
  const catInfo = CATEGORIES.find(c => c.id === category)
  const [hasMemory, setHasMemory] = useState(false)
  const [isListening, setIsListening] = useState(false)
  // Voice status message (unsupported / permission / error) shown near the input.
  const [voiceError, setVoiceError] = useState<string | null>(null)
  // After dictation ends, auto-send with a short grace window the user can cancel.
  const [pendingSend, setPendingSend] = useState(false)
  // P4-15 — used only to disable the send control and say why. Never to decide that a
  // request failed: the normal error path already preserves the user's message.
  const isOnline = useOnlineStatus()
  // ── The action boundary (DD-006) ──────────────────────────────────────────
  //
  // `internal_booking` is the one CTA where Tappy acts on the user's behalf rather than handing
  // them off to somebody else's site, so it is the one that must not happen on a single implicit
  // tap. Holding the pending action in state means the navigation below cannot run until the user
  // explicitly confirms; navigating away or cancelling simply drops it, so an abandoned prompt
  // FAILS CLOSED.
  //
  // Deliberately NOT every CTA. Maps, search, call and external booking links hand off to a
  // destination the user can see and back out of, and confirming all of them would be exactly the
  // confirmation fatigue the UX spec rejects — which destroys the signal for the action that
  // genuinely needs it.
  const [pendingBooking, setPendingBooking] = useState<{ url: string; name: string; address: string } | null>(null)
  const [showEmojiPanel, setShowEmojiPanel] = useState(false)
  const [userPreferences, setUserPreferences] = useState<string[]>([])
  const [showOnboarding, setShowOnboarding] = useState(false)
  // 15/11: several files per message (composerAttachment.ts limits); a picture has a preview address, a PDF none
  const [attached, setAttached] = useState<Array<{ file: File; previewUrl: string | null }>>([])
  const attachedRef = useRef(attached)
  attachedRef.current = attached
  const imageFile = attached.length > 0 ? attached[0].file : null // "is anything attached" for the send button and the placeholder
  const [zoomedImage, setZoomedImage] = useState<string | null>(null)
  // CONSULT_V3 layouts: the subject panel (Wikipedia summary) open over the chat, or none.
  const [entityPanel, setEntityPanel] = useState<MediaEntity | null>(null)
  // 15/11 (owner's mockup): a subject's profile opens in the workspace's panel beside the chat (the same drawer for a card, a name in the text and an entity chip); without the workspace layout, the older panel
  const openEntity = useCallback((e: MediaEntity) => { if (WORKSPACE_V206) v206Store.openWiki(wikiFromMedia(e)); else setEntityPanel(e) }, [])
  // NEXT_PUBLIC_REPORT_SUMMARY_VIEW: the research reports (by message id) whose full text the person has opened; the others show the key points and the source count
  const [expandedReports, setExpandedReports] = useState<ReadonlySet<string>>(() => new Set())
  const fileInputRef = useRef<HTMLInputElement>(null)
  // 31/10 (owner, ChatGPT's composer): the mode the person picks - web search, thinking, deep research. Sent with every request of this chat
  // until turned off; the server decides what each mode may do (clientInput.readChatMode, route.ts).
  // 01/11 (owner chose "C", like ChatGPT Go): the default is Auto (Tappy decides when to think); "Trả lời nhanh" is Chat.
  const [chatMode, setChatMode] = useState<'auto' | 'chat' | 'web' | 'think' | 'deep'>('auto')
  const [plusOpen, setPlusOpen] = useState(false)
  // The "+" menu closes on any press outside it and on Escape. The full-screen backdrop inside it is not enough on its own: `position: fixed` stops covering the
  // screen when an ancestor has a transform/filter (the glow layout does), which left the menu open until "+" was pressed again (owner, 26/11/2026).
  const plusWrapRef = useRef<HTMLDivElement | null>(null)
  useEffect(() => {
    if (!plusOpen) return
    const onDown = (e: Event) => { if (!plusWrapRef.current?.contains(e.target as Node)) setPlusOpen(false) }
    const onKey = (e: KeyboardEvent) => { if (e.key === 'Escape') setPlusOpen(false) }
    document.addEventListener('pointerdown', onDown, true)
    document.addEventListener('keydown', onKey)
    return () => { document.removeEventListener('pointerdown', onDown, true); document.removeEventListener('keydown', onKey) }
  }, [plusOpen])
  // the plan decides whether Deep Research is offered (Free: no); whole menu until the plan is known
  const deepOffered = useDeepResearchOffered()
  useEffect(() => { if (!deepOffered) setChatMode(m => (m === 'deep' ? 'auto' : m)) }, [deepOffered])
  const recognitionRef = useRef<SpeechRecognition | null>(null)
  // The input text captured when dictation starts, so interim results append to
  // (not clobber) whatever the user already typed.
  const voiceBaseRef = useRef('')
  const autoSendTimerRef = useRef<ReturnType<typeof setTimeout> | null>(null)
  const voiceSpokeRef = useRef(false)

  interface UserLocation { lat: number; lng: number; address: string; ts?: number }
  // A1 (2026-10-02): NOT read from localStorage during render. The server renders no location chip, so a client whose first render had one
  // failed hydration on every reload of /chat/<id> (React #418/#423 on UAT: the server HTML is thrown away and the page re-rendered from scratch).
  // The stored location is applied right after mount instead; nothing sends before then.
  const [userLocation, setUserLocation] = useState<UserLocation | null>(null)
  // Round 42: only a fix taken in THIS tab session is the current location; one stored by an earlier session stays stored, unsent.
  useEffect(() => {
    const loc = readSessionFix()
    if (loc) setUserLocation(loc)
  }, [])

  // User-chosen response style (Personalization — MFS 2.6). Set on /profile/tappy-knows,
  // stored in localStorage, sent with each chat request. Empty = adaptive default.
  const [responseStyle] = useState<{ tone?: string; length?: string }>(() => {
    if (typeof window === 'undefined') return {}
    try { return JSON.parse(localStorage.getItem('tappy_response_style') || '{}') } catch { return {} }
  })

  // ── ADR-024: the decision-evidence key ────────────────────────────────────
  //
  // The server mints a key on EVERY reply and returns it as a header; the next
  // turn sends it back so the exact listing facts of the previous turn are
  // reloaded server-side instead of remembered by the model. Held in state (not
  // a ref) so the change re-renders and `useChat` picks it up: the SDK reads the
  // static `body` option through `extraMetadataRef`, refreshed each render.
  // Added to `body` rather than via experimental_prepareRequestBody, because
  // that hook receives only the per-call body — using it would silently drop
  // userLocation / userPreferences / responseStyle from every request.
  //
  // NOTE: deliberately NOT `conversationId` — that prop is the Supabase row id
  // this chat is saved as. Different lifetime, different owner. Reusing it would
  // key server state on a client-supplied row id.
  //
  // 🚨 LATEST id wins, not first. The server re-saves the evidence under each new
  // turn's key, so the newest key is always the live one; keeping the first would
  // pin the chat to a key whose row is pruned after three turns.
  //
  // Survives ONE remount on purpose: after the first reply the page saves the
  // chat and `router.replace`s /chat -> /chat/{rowId}, which unmounts this
  // component. Plain useState was reset by that, so turn 2 arrived with no key
  // and the evidence was orphaned. Keyed by the history row id, falling back to
  // the pre-save 'new' entry so the key carries across exactly that navigation.
  //
  // sessionStorage, and only the KEY — never the facts, which stay server-owned.
  // The key is not a capability: `decision_evidence_load()` refuses it unless the
  // caller's auth.uid() owns the row.
  //
  // 🚨 The 'new' slot is shared, so adopting it unconditionally leaks evidence
  // BETWEEN conversations: finish a chat about MacBooks, click "new chat", and
  // the fresh conversation would present the MacBook chat's key and be handed
  // its listing facts. A chat is a CONTINUATION only if it already has a row id
  // or restored messages — the same predicate this component already uses to
  // decide whether a chat is untouched. A genuinely fresh chat adopts nothing.
  const consultKey = `tappy_evidence:${conversationId ?? 'new'}`
  const isContinuation = !!conversationId || !!(savedMessages && savedMessages.length)
  const [evidenceKey, setEvidenceKeyState] = useState<string | null>(() => {
    if (typeof window === 'undefined' || !isContinuation) return null
    try {
      return sessionStorage.getItem(consultKey) ?? sessionStorage.getItem('tappy_evidence:new')
    } catch { return null }
  })
  const setEvidenceKey = useCallback((id: string) => {
    setEvidenceKeyState(prev => {
      if (prev === id) return prev
      try { sessionStorage.setItem(consultKey, id); sessionStorage.setItem('tappy_evidence:new', id) } catch { /* private mode */ }
      return id
    })
  }, [consultKey])

  // R14 / Q7 (owner 29/09): ONE mechanism for web and Android — `chatSessionId`, a UUID made when a chat
  // opens and sent on every turn; the server keeps the consultation state under (owner, id). It replaces
  // the decisionEvidenceId key above in the request (the server still honours that key from older tabs).
  // The remount after the first reply (/chat → /chat/{id}) is the SAME chat, so it adopts the pending id;
  // reopening a chat from history reuses the id stored for its row. A chat from before this has none →
  // a new id, and the server rebuilds from the history.
  const chatSessionId = useChatSessionId(conversationId, isContinuation)

  // A signed-out visitor has no identity, and the server (correctly) refuses to
  // scope evidence to nobody — so without this, grounded follow-ups would be off
  // for most web users. Mint on mount rather than on first send: the session has
  // to exist BEFORE the first request, and awaiting it inside submit would put a
  // network round-trip in front of the user's first message.
  // Fail-open by design; see ensureAnonymousSession.
  // Guards chat_opened against React StrictMode's double effect invocation in dev
  // (same mount, so the ref persists and the second run is skipped). A genuinely
  // new chat open is a new mount with a fresh ref, so it fires again as intended.
  const chatOpenedFiredRef = useRef(false)
  useEffect(() => {
    void ensureAnonymousSession()
    // chat_opened (RUNBOOK §3.19). Fires exactly once per genuinely fresh main-chat
    // open. The component also remounts once after the first reply (router.replace
    // /chat → /chat/{id}); that remount is a CONTINUATION (conversationId is now
    // set), so it is excluded here and the event does not double-fire per session.
    if (!isContinuation && !chatOpenedFiredRef.current) {
      chatOpenedFiredRef.current = true
      track('chat_opened')
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [])

  // G1: the per-turn result id (see onResponse/onFinish). Map keyed by the
  // assistant message id, so the action bar and the CTA clicks under a turn
  // can name the result they act on.
  const pendingResultIdRef = useRef<string | null>(null)
  const resultIdsRef = useRef<Map<string, string>>(new Map())
  // CONSULTATIVE_IN_AGENT: the server asked (x-tappy-reveal) for the settled reply to be revealed progressively — display only (lib/chat/useFinishReveal).
  const [revealMode, setRevealMode] = useState(false)
  // owner 20/11/2026: the date the monthly Deep Research reports come back, sent by the server (x-tappy-deep-reset) when the last question asked for a report with none left and ran as Thinking
  const [deepResetOn, setDeepResetOn] = useState<string | null>(null)
  // C2 P2 6.2 (lib/chat/streamedText, NEXT_PUBLIC_C2_KEEP_STREAMED_TEXT): when the reply being received first showed text, and — once per reply,
  // at its finish — whether it is kept exactly as streamed. Flag off: keep() is always false (the default path is unchanged).
  const streamKeeperRef = useRef<StreamedTextKeeper | null>(null)
  if (!streamKeeperRef.current) streamKeeperRef.current = new StreamedTextKeeper()
  // C2: browser-side latency marks (observation only, off unless NEXT_PUBLIC_C2_LATENCY_MARKS=1 / localStorage.tappy_latency=1). Set after useChat returns.
  const latencyOnResponseRef = useRef<() => void>(() => {})
  const { messages, input, handleInputChange, handleSubmit, isLoading, setInput, append, reload, stop, error, setMessages } = useChat({
    api: '/api/chat',
    /**
     * Which surface is asking.
     *
     * 🚨 THE PROMPT IS SHARED WITH ANDROID AND iOS, AND THEY HAVE NO CARD. Web
     * renders the place decision as structured UI, so its reply should spend prose
     * on interpretation instead of re-listing the rating and the opening hours the
     * card already shows. Telling the model that unconditionally would strip those
     * facts from the native clients, where the prose is the only place they appear.
     * The header is how the route tells the two apart; a client that sends nothing
     * keeps exactly today's behaviour.
     */
    headers: { 'x-tappy-surface': 'web' },
    // UAT3 P0: the request's history is compacted (older assistant turns lose their machine
    // blocks; over budget, the oldest turns go) so a long thread never hits the server's input
    // budget and 413s on every turn. Only the request body changes — see lib/chat/requestHistory.
    // Done in `fetch` rather than experimental_prepareRequestBody, which would drop `body` below.
    fetch: cutAwareFetch,
    body: {
      ...(userLocation ? { userLocation: { lat: userLocation.lat, lng: userLocation.lng, address: userLocation.address } } : {}),
      ...(userPreferences.length > 0 ? { userPreferences } : {}),
      ...((responseStyle.tone || responseStyle.length) ? { responseStyle } : {}),
      chatSessionId,
      ...(initialContext ? { context: initialContext } : {}),
      mode: chatMode,
    },
    onResponse: (response) => {
      latencyOnResponseRef.current()
      // 31/10: a deep research is one question (as ChatGPT's); the composer goes back to Chat once the request is accepted
      setChatMode(m => (m === 'deep' ? 'auto' : m))
      setRevealMode(response.headers.get('x-tappy-reveal') === '1')
      const deepReset = response.headers.get(DEEP_RESET_HEADER)
      setDeepResetOn(deepReset)
      // the first message of a new chat moves the page to /chat/<id> and rebuilds this component: remember which question the note belongs to so the rebuilt page can draw it again
      const askedLast = [...messagesRef.current].reverse().find(m => m.role === 'user')
      deepResetMemo = deepReset && askedLast ? { date: deepReset, userText: String(askedLast.content) } : null
      // Latest key wins — see the note on setEvidenceKey.
      const eid = response.headers.get('X-Decision-Evidence-Id')
      if (eid) setEvidenceKey(eid)
      // G1 canonical `query` — one per accepted request, with a fresh result id
      // that the finished assistant turn adopts below so `result_action` can
      // point back at it. Not tied to any UI entry point: every path that sends
      // a message (form, Enter, chips, follow-ups, initial prompt) lands here.
      const rid = (typeof crypto !== 'undefined' && crypto.randomUUID) ? crypto.randomUUID() : String(Date.now())
      pendingResultIdRef.current = rid
      emitQuery({ domain: category, result_id: rid })
    },
    // a reopened conversation: the answers' pictures come back as the live annotations the renderers already read (lib/chat/answerMedia.ts)
    initialMessages: savedMessages ? (restoredRef.current!.messages as unknown as NonNullable<Parameters<typeof useChat>[0]>['initialMessages']) : undefined,
    onFinish: async (finished) => {
      // UAT3: one reply, not two. A reply that streamed the same answer twice (lib/chat/replyRepeat)
      // is collapsed to its last version — on screen and in what is saved. The server guard
      // (stepRepeatGuard) catches the multi-step shape; this catches a repeat inside one step.
      // C2 P2 6.2 (F-3 b): text the user already read while it streamed is kept exactly as received (flag on; off → cleaned as before).
      const keepAsStreamed = streamKeeperRef.current!.keep(finished.id, Date.now())
      const collapsed = typeof finished.content === 'string' && !keepAsStreamed ? cleanRepeats(finished.content) : finished.content
      const message = collapsed === finished.content ? finished : { ...finished, content: collapsed }
      if (message !== finished) setMessages(prev => prev.map(m => (m.id === finished.id ? message : m)))
      if (pendingResultIdRef.current) {
        resultIdsRef.current.set(message.id, pendingResultIdRef.current)
        pendingResultIdRef.current = null
      }
      // Latest committed messages (includes the user's turn) + the authoritative
      // final assistant message, deduped by id — never the stale `messages` closure.
      const all = [...messagesRef.current.filter(m => m.id !== message.id), message]
      // Existing Event Catalog domain event (§5 Chat/AI Events) — reused as-is,
      // not an activation-specific event. The Activation Engine (a later step)
      // will consume this, not emit its own signal event.
      track('chat_response_received', { feature: category })
      if (onSave) {
        savePendingRef.current = true
        // The clip reference rides on the first saved message so `/chat/<id>` can hand it back
        // as `initialContext` — see `lib/chat/savedContext.ts`. Threads without one save exactly
        // the `{ role, content }` list they always did.
        // the pictures the person sent are uploaded once and saved as references (a failed upload saves the text alone, as before)
        const p = withSavedAttachments(all as Parameters<typeof withSavedAttachments>[0], restoredRef.current!.known, { upload: uploadChatPicture, toBlob: dataUrlToBlob }, restoredRef.current!.knownMedia)
          .catch(() => all.map(m => ({ role: m.role as string, content: typeof m.content === 'string' ? m.content : '' })))
          .then(saved => onSave(attachSavedContext(saved, initialContext), all[0]?.content?.slice(0, 50) || 'Chat'))
        savePromiseRef.current = p
        // try/finally so a rejected save can't leave savePendingRef stuck true
        // (which would strand the CTA-click await path).
        try {
          await p
        } finally {
          savePromiseRef.current = null
          savePendingRef.current = false
        }
      }
      // Memory extraction is performed server-side in /api/chat's onFinish — the
      // previous duplicate client POST to /api/memory ran a second identical LLM
      // extraction per reply and is removed. Flag memory optimistically for the UI.
      setHasMemory(true)
    },
  })

  // Keep messagesRef current so onFinish persists the full transcript
  // (see the messagesRef declaration above for why the closure is unsafe).
  useEffect(() => { messagesRef.current = messages }, [messages])
  // a text set from outside the box (a chip, the voice, a text file) is fitted too, not only what is typed
  // (typing already fitted the box in onChange: skip that pass, so a keystroke does not pay for a second layout)
  const composerFitted = useRef<string | null>(null)
  useEffect(() => { if (composerFitted.current === input) return; composerFitted.current = input; if (inputRef.current) fitComposer(inputRef.current) }, [input])

  // Rotating "thinking" hint shown while we wait for the first token — gives the
  // sense Tappy is working (searching / synthesising) rather than frozen.
  const THINK_HINTS = locale === 'en'
    ? ['Tappy is thinking…', 'Looking things up…', 'Putting it together…']
    : ['Tappy đang suy nghĩ…', 'Đang tìm thông tin…', 'Đang tổng hợp câu trả lời…']
  const [thinkHintIdx, setThinkHintIdx] = useState(0)
  useEffect(() => {
    if (!isLoading) { setThinkHintIdx(0); return }
    const id = setInterval(() => setThinkHintIdx(i => i + 1), 1800)
    return () => clearInterval(id)
  }, [isLoading])
  // "Thinking" dots show only until the first token arrives; once the assistant
  // message starts filling in, the reply streams with a cursor instead.
  const lastMsg = messages[messages.length - 1]
  const waitingForReply = isLoading && (!lastMsg || lastMsg.role === 'user' ||
    !(typeof lastMsg.content === 'string' ? lastMsg.content : '').trim())
  // When Tappy calls a tool mid-turn, say WHICH one — a concrete "đang tìm quán
  // ăn…" reads far better than a generic spinner. Names match the tools defined
  // in /api/chat; anything unmapped falls back to the rotating THINK_HINTS.
  const TOOL_HINTS: Record<string, [string, string]> = {
    // [vi, en]
    search_places:        ['🔎 Đang tìm địa điểm…', '🔎 Searching places…'],
    search_products:      ['🛍️ Đang tìm sản phẩm…', '🛍️ Searching products…'],
    get_weather:          ['⛅ Đang xem thời tiết…', '⛅ Checking the weather…'],
    get_gold_price:       ['🪙 Đang tra giá vàng…', '🪙 Checking gold prices…'],
    get_flight_prices:    ['✈️ Đang tìm vé máy bay…', '✈️ Finding flights…'],
    get_hotel_prices:     ['🏨 Đang tìm khách sạn…', '🏨 Finding hotels…'],
    get_transport_options:['🚗 Đang tìm cách di chuyển…', '🚗 Finding transport…'],
    get_news:             ['📰 Đang đọc tin tức…', '📰 Reading the news…'],
    web_search:           ['🌐 Đang tìm trên web…', '🌐 Searching the web…'],
    save_price_watch:     ['🔔 Đang đặt theo dõi giá…', '🔔 Setting up price watch…'],
  }
  const activeTool = (() => {
    if (!isLoading || !lastMsg || lastMsg.role !== 'assistant') return null
    const inv = lastMsg.toolInvocations
    if (!inv || inv.length === 0) return null
    // Prefer the most recent invocation still awaiting a result; else the last.
    const running = [...inv].reverse().find(i => i.state !== 'result') ?? inv[inv.length - 1]
    return running?.toolName ?? null
  })()
  const toolHint = activeTool ? TOOL_HINTS[activeTool] : undefined
  // A1(b): the pipeline's own word on what it is doing ("Đã có 10 chỗ phù hợp — đang chọn…",
  // "Đang kiểm tra thông tin và lấy ảnh…") — an `8:` annotation on the streaming message. When
  // present it beats both the tool hint and the rotating generic one, because it is true.
  const progress = isLoading && lastMsg?.role === 'assistant' ? readProgress(lastMsg.annotations as unknown[] | undefined) : null
  // Target visible text of the last assistant reply (same parse chain as the
  // render below), fed through the smoothing hook so the streaming message types
  // out fluidly instead of jumping in bursts. Called unconditionally at the top
  // level (hooks rule); only the last streaming message uses the smoothed value.
  const lastAssistantRaw = lastMsg && lastMsg.role === 'assistant' && typeof lastMsg.content === 'string'
    ? parseMediaBlocks(parsePlacesMarker(parseShoppingMarker(parseFollowups(parseCTA(parsePlan(lastMsg.content).text).text).text).text).text).text
    : ''
  const smoothedLastText = useSmoothText(lastAssistantRaw, isLoading && lastMsg?.role === 'assistant')
  // RFC-001 section 6.2 (NEXT_PUBLIC_RESPONSE_PRESENTATION): the reading position and the half-typed message of a conversation come back when the person returns to it
  useReadingState({ enabled: RESPONSE_PRESENTATION, conversationId, scrollRef, contentRef, pinned, input, setInput })
  // workspace v206: the drawers and tips of one conversation never carry over to the next (a constant flag: the hook order never changes)
  const v206Labels = useEntityLabels()
  // The reset runs when the conversation is LEFT, not when it is entered: an effect of this component runs after those of its children, so a reset on entry wiped the tips the
  // itinerary had just published (an opened conversation showed no "Mẹo" button). Found by the dev test harness; tipsAfterOpen.test.tsx.
  useEffect(() => () => { if (WORKSPACE_V206) v206Store.reset() }, [conversationId])
  // C2 P2 6.2: note when the reply being received first shows text (once per reply), and — flag on — never re-reveal a reply the user already
  // read while it streamed (the finish reveal restarts from 0: it would hide what is on screen and type it again). Decided once, at the finish.
  if (isLoading && lastMsg?.role === 'assistant' && lastAssistantRaw) streamKeeperRef.current.noteShown(lastMsg.id, Date.now())
  const revealAllowed = revealMode && !(!isLoading && lastMsg?.role === 'assistant' && streamKeeperRef.current.keep(lastMsg.id, Date.now()))
  const finishReveal = useFinishReveal(lastAssistantRaw, isLoading, revealAllowed, markdownSafeRevealEnd)
  // C2: what the user can actually read now = the reveal's prefix while it runs, else the (smoothed) streamed text.
  latencyOnResponseRef.current = useLatencyMarks(finishReveal.revealing ? finishReveal.text : (isLoading ? smoothedLastText : lastAssistantRaw), isLoading, finishReveal.revealing).onResponse

  // Cancel a queued voice auto-send (grace window): used when the user edits the
  // text, taps "sửa", starts a new dictation, sends manually, or unmounts.
  const cancelAutoSend = useCallback(() => {
    if (autoSendTimerRef.current) {
      clearTimeout(autoSendTimerRef.current)
      autoSendTimerRef.current = null
    }
    setPendingSend(false)
  }, [])

  // Voice input (Web Speech API) — the voice SCREEN (owner 01/10, mockup 03). Recognition fills `voiceText`, NEVER the input box,
  // and nothing is sent until the user taps «Gửi». The mic is a privacy surface: it opens only on a tap, and EVERY way out
  // (Hủy, Gửi, back/route change, tab or app in the background, an error, 60 s without a result, unmount) detaches the
  // handlers and aborts the session, so the browser's mic indicator goes away (iPhone Safari kept the orange dot after the
  // user had stopped talking — owner 01/10, h).
  const VOICE_IDLE_MS = 60_000 // no recognised text for this long → the mic is switched off and the screen closes
  const [voiceOpen, setVoiceOpen] = useState(false)
  const [voiceText, setVoiceText] = useState('')
  const voiceIdleRef = useRef<ReturnType<typeof setTimeout> | null>(null)
  const voiceBaseTextRef = useRef('')
  const [voiceFirstUse, setVoiceFirstUse] = useState(false)
  const [micAllowed, setMicAllowed] = useState(true)
  useEffect(() => { setMicAllowed(readMicEnabled()) }, [])
  useEffect(() => {
    if (!voiceOpen) return
    try { if (!localStorage.getItem('tappy_mic_asked')) { setVoiceFirstUse(true); localStorage.setItem('tappy_mic_asked', '1') } } catch { /* storage blocked */ }
  }, [voiceOpen])

  const releaseRecognition = useCallback(() => {
    if (voiceIdleRef.current) { clearTimeout(voiceIdleRef.current); voiceIdleRef.current = null }
    const r = recognitionRef.current
    recognitionRef.current = null
    if (r) {
      r.onstart = null; r.onend = null; r.onerror = null; r.onresult = null
      try { r.abort() } catch { /* already stopped */ }
    }
    setIsListening(false)
  }, [])

  const closeVoice = useCallback(() => {
    releaseRecognition()
    setVoiceOpen(false)
    setVoiceText('')
    voiceBaseTextRef.current = ''
    setVoiceError(null)
  }, [releaseRecognition])

  const armVoiceIdle = useCallback(() => {
    if (voiceIdleRef.current) clearTimeout(voiceIdleRef.current)
    voiceIdleRef.current = setTimeout(() => {
      releaseRecognition()
      setVoiceError(t('voice.overlay.timeout'))
    }, VOICE_IDLE_MS)
  }, [releaseRecognition, t])

  const startVoice = useCallback(() => {
    const SpeechRecognitionCtor = window.SpeechRecognition || window.webkitSpeechRecognition
    if (!SpeechRecognitionCtor) {
      setVoiceError(t('voice.unsupportedBrowser'))
      return
    }
    // Dictation listens in the language the user chose to work in. Never a literal: the shared
    // table is what keeps web, iOS and Android hearing the same language.
    const inputLocale = inputLocaleFor(locale)
    if (!inputLocale) {
      setVoiceError(t('voice.languageUnsupported'))
      return
    }
    setVoiceError(null)
    cancelAutoSend()
    releaseRecognition()
    voiceSpokeRef.current = false
    posthog.capture('mic_used')
    const recognition = new SpeechRecognitionCtor()
    recognition.lang = inputLocale
    recognition.interimResults = true // the recognised text appears live on the voice screen
    recognition.continuous = false
    recognition.maxAlternatives = 1
    recognitionRef.current = recognition
    // Resuming after a pause keeps what was already recognised.
    voiceBaseTextRef.current = voiceText ? voiceText.replace(/\s+$/, '') + ' ' : ''
    setVoiceOpen(true)

    recognition.onstart = () => { setIsListening(true); setVoiceError(null) }
    recognition.onend = () => {
      // The session is over: drop it completely so the browser can release the microphone.
      if (recognitionRef.current === recognition) releaseRecognition()
    }
    recognition.onerror = (event: SpeechRecognitionErrorEvent) => {
      switch (event.error) {
        case 'not-allowed':
        case 'service-not-allowed':
          setVoiceError(t('voice.permissionDenied'))
          break
        case 'no-speech':
          setVoiceError(t('voice.noSpeech'))
          break
        case 'audio-capture':
          setVoiceError(t('voice.audioCapture'))
          break
        case 'aborted':
          break // we stopped it — no message needed
        default:
          setVoiceError(t('voice.recognitionError'))
      }
      if (recognitionRef.current === recognition) releaseRecognition()
    }
    recognition.onresult = (event: SpeechRecognitionEvent) => {
      let transcript = ''
      for (let i = 0; i < event.results.length; i++) transcript += event.results[i][0].transcript
      if (transcript.trim()) voiceSpokeRef.current = true
      setVoiceText(voiceBaseTextRef.current + transcript)
      armVoiceIdle()
    }
    // Optimistic instant feedback before the permission prompt resolves (onstart confirms; onerror/onend reset).
    setIsListening(true)
    armVoiceIdle()
    try {
      recognition.start()
    } catch {
      // start() throws if called while already running or blocked — never fail silently.
      releaseRecognition()
      setVoiceError(t('voice.startFailed'))
    }
  }, [cancelAutoSend, releaseRecognition, armVoiceIdle, t, locale, voiceText])

  // The centre button: stop listening (the text stays) — and while stopped, listen again.
  const toggleVoice = useCallback(() => {
    if (recognitionRef.current) {
      const r = recognitionRef.current
      try { r.stop() } catch { /* already stopped */ }
      // stop() lets the last result land; if the engine never reports the end (seen on iOS), abort it ourselves.
      setTimeout(() => { if (recognitionRef.current === r) releaseRecognition() }, 1500)
      setIsListening(false)
    } else {
      startVoice()
    }
  }, [releaseRecognition, startVoice])

  const sendVoice = useCallback(() => {
    const text = voiceText.trim()
    if (!text) return
    closeVoice()
    append({ role: 'user', content: text })
  }, [voiceText, closeVoice, append])

  // Kept for the composer button's pressed state.
  const stopVoice = useCallback(() => { closeVoice() }, [closeVoice])

  // The mic must not stay on behind the user's back: background tab / app switch / navigation away.
  useEffect(() => {
    if (!voiceOpen) return
    const hide = () => { if (document.visibilityState === 'hidden') closeVoice() }
    const leave = () => closeVoice()
    document.addEventListener('visibilitychange', hide)
    window.addEventListener('pagehide', leave)
    return () => { document.removeEventListener('visibilitychange', hide); window.removeEventListener('pagehide', leave) }
  }, [voiceOpen, closeVoice])

  // Kill any live/dangling recognition on unmount so it can't fire callbacks
  // (or keep the mic open) after the component is gone.
  useEffect(() => {
    return () => {
      const r = recognitionRef.current
      if (r) {
        r.onstart = null; r.onend = null; r.onerror = null; r.onresult = null
        try { r.abort() } catch { /* already stopped */ }
        recognitionRef.current = null
      }
      if (voiceIdleRef.current) clearTimeout(voiceIdleRef.current)
      if (autoSendTimerRef.current) clearTimeout(autoSendTimerRef.current)
    }
  }, [])

  const handleNearbySearch = useCallback(() => {
    const send = () => {
      posthog.capture('nearby_search_clicked')
      // The "📍 Nearby" chip is a place-search TOOL button — what it asks for is the place search, not a statement of Tappy's scope.
      // In the session's language (29/10: an English session sent the Vietnamese sentence as the user's message).
      append({ role: 'user', content: t('chat.chipNearbyAsk') })
    }

    // Round 42: always a NEW device fix (maximumAge 0). Refused / timed out → send WITHOUT a location (never an older fix); the server asks.
    if (!navigator.geolocation) { send(); return }
    void requestFreshFix().then((loc) => {
      flushSync(() => setUserLocation(loc))
      send()
    })
  }, [append, t])

  // Round 42 (D2): a typed "gần tôi / quanh đây …" message asks for a fresh fix before it is sent, like the 📍 chip. Other messages send at once.
  const freshFixPendingRef = useRef(false)
  const submitWithCurrentLocation = useCallback((submit: () => void) => {
    if (!isNearMeRequest(input) || !navigator.geolocation) { submit(); return }
    if (freshFixPendingRef.current) return
    freshFixPendingRef.current = true
    void requestFreshFix().then((loc) => {
      freshFixPendingRef.current = false
      flushSync(() => setUserLocation(loc))
      submit()
    })
  }, [input])

  // Read Aloud — audio synthesized server-side, so every platform hears the same Tappy voice.
  // The language of each reply is decided by the backend, not here.
  const tts = useServerTTS()
  // Read-aloud produced no audio → show a notice (reusing the voice-status line) rather than
  // reading the reply with another language's voice.
  //
  // The sentence comes from the SERVER, which is the only party that knows why: an unconfigured
  // voice provider and a language we cannot speak are different facts and read differently. This
  // used to build its own sentence out of the language code alone — "This device has no Vietnamese
  // voice" — which named the wrong culprit entirely, since the browser's voice list is not consulted
  // anywhere on this path. The local string is only a fallback for a response that carried none.
  useEffect(() => {
    if (!tts.unavailableLang && !tts.unavailableMessage) return
    setVoiceError(tts.unavailableMessage ?? t('voice.voiceUnavailable'))
    tts.clearUnavailableLang()
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [tts.unavailableLang, tts.unavailableMessage, locale])
  // Synthesis failed for a retryable reason — distinct from "no voice available", and it gets a
  // different sentence: one says try again, the other says do not bother.
  useEffect(() => {
    if (!tts.failed) return
    setVoiceError(tts.failedMessage ?? t('voice.readAloudFailed'))
    tts.clearFailed()
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [tts.failed, tts.failedMessage])

  // The first-run «Tappy muốn hiểu bạn hơn» modal must never stack over the language picker or cover a quick-ask card
  // (owner 2026-10-01 item 2). It waits: language chosen, no ask card on screen, no reply streaming — then it shows once.
  const [langChosen, setLangChosen] = useState(true)
  useEffect(() => {
    if (!showOnboarding) return
    const check = () => setLangChosen(getStoredLocale() !== null)
    check()
    const id = setInterval(check, 400)
    return () => clearInterval(id)
  }, [showOnboarding])
  const lastTurnMsg = messages[messages.length - 1]
  const askOnScreen = !!lastTurnMsg && lastTurnMsg.role === 'assistant' && typeof lastTurnMsg.content === 'string' && parseAsk(lastTurnMsg.content).questions.length > 0
  const onboardingReady = showOnboarding && langChosen && !askOnScreen && !isLoading

  useEffect(() => {
    fetch('/api/memory')
      .then(r => r.json())
      .then(d => { if (d.memory) setHasMemory(true) })
      .catch(() => {})
  }, [])

  useEffect(() => {
    fetch('/api/preferences')
      .then(r => r.ok ? r.json() : null)
      .then(d => {
        if (!d) return
        if (Array.isArray(d.preferences)) setUserPreferences(d.preferences)
        if (!localStorage.getItem('tappy_onboarded')) setShowOnboarding(true)
      })
      .catch(() => {})
  }, [])

  useEffect(() => {
    // If we're about to restore a stashed transcript (post-login), don't also
    // auto-send the initialMessage from a lingering ?q= — that would duplicate it.
    if (typeof window !== 'undefined' && sessionStorage.getItem('tappy_pending_chat')) return
    // 15/11 (owner): the home page's "+" - what it left (files, Deep Research) is taken ONCE here; the files are checked and shrunk like a pick in this box, then the question is sent with them
    const handoff = messages.length === 0 ? takeHomeHandoff() : null
    if (handoff) {
      if (handoff.mode === 'deep') setChatMode('deep')
      if (initialMessage || handoff.files.length) {
        void (async () => {
          if (handoff.files.length) await acceptAttachments(handoff.files)
          setInput(initialMessage ?? '')
          setTimeout(() => { (document.getElementById('chat-form') as HTMLFormElement | null)?.requestSubmit() }, 250)
        })()
      }
      return
    }
    if (initialMessage && messages.length === 0) {
      setInput(initialMessage)
      setTimeout(() => {
        const form = document.getElementById('chat-form') as HTMLFormElement
        form?.requestSubmit()
      }, 100)
    }
  }, [])

  // Continuity across the login redirect: an anonymous chat lives only in this
  // component's state (anon turns aren't persisted server-side), so stashPendingChat()
  // saves the transcript before we send the user to /login, and this restores it on
  // return — only into a fresh chat, never over an existing saved conversation.
  useEffect(() => {
    if (conversationId || (savedMessages && savedMessages.length) || messages.length > 0) return
    try {
      const raw = sessionStorage.getItem('tappy_pending_chat')
      if (!raw) return
      sessionStorage.removeItem('tappy_pending_chat')
      const stashed = JSON.parse(raw) as Array<{ role: 'user' | 'assistant'; content: string }>
      if (Array.isArray(stashed) && stashed.length) {
        setMessages(stashed.map((m, i) => ({ id: String(i), role: m.role, content: m.content })))
      }
    } catch { sessionStorage.removeItem('tappy_pending_chat') }
  }, [])

  // Save the current (anonymous) transcript so it survives the /login round-trip.
  /**
   * Performs the booking navigation the user just confirmed (DD-006).
   *
   * This is the ORIGINAL `internal_booking` handler, moved behind the confirmation rather than
   * rewritten: it still waits for any in-flight place save so the booking page opens with the saved
   * record present, then refreshes and navigates. Nothing about the action changed — only that the
   * user now has to say yes first.
   */
  const runPendingBooking = async () => {
    const target = pendingBooking
    if (!target) return
    if (savePendingRef.current || savePromiseRef.current) {
      const deadline = Date.now() + 2000
      while (savePendingRef.current && !savePromiseRef.current && Date.now() < deadline) {
        await new Promise(r => setTimeout(r, 20))
      }
      if (savePromiseRef.current) await savePromiseRef.current
    }
    router.refresh()
    router.push(target.url)
  }

  const stashPendingChat = () => {
    try {
      const msgs = messagesRef.current
      if (msgs.length) sessionStorage.setItem('tappy_pending_chat', JSON.stringify(msgs.map(m => ({ role: m.role, content: m.content }))))
    } catch { /* storage unavailable — nothing to restore */ }
  }

  // A message the user just sent always brings the view to the end; the growth of the thread afterwards is followed by
  // useStickToBottom's observer (not by a one-off smooth scroll aimed before the content had finished growing).
  useEffect(() => {
    if (messages[messages.length - 1]?.role === 'user') pin()
  }, [messages, pin])
  useEffect(() => { if (isLoading) setStreamCut(false) }, [isLoading])

  // Auto-focus input on mount and when conversationId changes
  useEffect(() => {
    inputRef.current?.focus()
  }, [conversationId])

  const insertEmoji = (emoji: string) => {
    const ta = inputRef.current
    if (!ta) {
      setInput(prev => prev + emoji)
      setShowEmojiPanel(false)
      return
    }
    const start = ta.selectionStart ?? input.length
    const end = ta.selectionEnd ?? input.length
    const newVal = input.slice(0, start) + emoji + input.slice(end)
    setInput(newVal)
    setShowEmojiPanel(false)
    requestAnimationFrame(() => {
      ta.focus()
      const pos = start + emoji.length
      ta.selectionStart = pos
      ta.selectionEnd = pos
      fitComposer(ta)
    })
  }

  // 31/10: an image or a PDF (the server reads the PDF's text: pdfAttachments.ts). The same limits as the server, said before sending.
  const [attachError, setAttachError] = useState<string | null>(null)
  // 01/11: the attach button, a file dropped on the chat and a picture pasted into the box all end here (composerAttachment.ts rules).
  const acceptAttachments = useCallback(async (files: File[]) => {
    let error: string | null = null
    let textAdded = 0
    for (const original of files) {
      // 20/11/2026 (owner): a plain text file (.txt, .md, .csv, .json, .log) is read here and its text goes into the message; nothing is uploaded
      if (isTextFile(original)) {
        // the message limit (24.000 characters on the server) counts what is already in the box: the file is cut to what still fits
        const r = await readTextFile(original, 24_000 - 300 - (inputRef.current?.value.length ?? 0) - textAdded)
        if (!r.ok) { error = t(r.error); continue }
        textAdded += r.block.length // the box's state is not updated yet inside this loop: count what this call already put in
        setInput(prev => prev + r.block)
        if (r.truncated) error = t('chatui.textTruncated')
        continue
      }
      const first = checkAttachment(original)
      if (!first.ok) { error = t(first.error); continue }
      const type = normalizedType(original)
      // a document keeps its bytes (the server reads its text); a file the system gave no type gets the one its extension names; photos are shrunk before they are counted
      const file = first.isPdf ? (original.type === type ? original : new File([original], original.name, { type })) : await shrinkImage(original)
      const room = checkAddition(attachedRef.current.map(a => a.file), file)
      if (!room.ok) { error = t(room.error); continue }
      const entry = { file, previewUrl: first.isPdf ? null : URL.createObjectURL(file) }
      attachedRef.current = [...attachedRef.current, entry]
      setAttached(attachedRef.current)
    }
    setAttachError(error)
  }, [t])
  const acceptAttachment = useCallback((file: File) => { void acceptAttachments([file]) }, [acceptAttachments])
  const handleImageSelect = useCallback((e: React.ChangeEvent<HTMLInputElement>) => {
    const files = attachableList(e.target.files)
    // Reset so same file can be re-selected
    e.target.value = ''
    if (files.length) void acceptAttachments(files)
  }, [acceptAttachments])
  // A file dragged over the chat: the hint shows while it is over any part of the chat. enter / leave are counted (a child element fires its own pair;
  // Safari gives no relatedTarget), so the hint does not flicker. While Tappy is answering the box is disabled: the drop is still taken over (the
  // browser would otherwise open the file) but nothing is attached and no hint shows.
  const [dragOver, setDragOver] = useState(false)
  const dragDepth = useRef(0)
  const onChatDragEnter = useCallback((e: React.DragEvent) => {
    if (!dragHasFiles(e.dataTransfer)) return
    dragDepth.current += 1
    if (!isLoading) setDragOver(true)
  }, [isLoading])
  const onChatDragOver = useCallback((e: React.DragEvent) => {
    if (!dragHasFiles(e.dataTransfer)) return
    e.preventDefault()
  }, [])
  const onChatDragLeave = useCallback((e: React.DragEvent) => {
    if (!dragHasFiles(e.dataTransfer)) return
    dragDepth.current = Math.max(0, dragDepth.current - 1)
    if (dragDepth.current === 0) setDragOver(false)
  }, [])
  const onChatDrop = useCallback((e: React.DragEvent) => {
    if (!dragHasFiles(e.dataTransfer)) return
    e.preventDefault()
    dragDepth.current = 0
    setDragOver(false)
    if (isLoading) return
    const files = attachableList(e.dataTransfer.files)
    if (files.length) void acceptAttachments(files)
  }, [acceptAttachments, isLoading])
  const onComposerPaste = useCallback((e: React.ClipboardEvent) => {
    const file = pastedAttachment(e.clipboardData)
    if (!file) return // pasted text (and anything Tappy cannot read) goes into the box as before
    e.preventDefault()
    acceptAttachment(file)
  }, [acceptAttachment])

  const clearImage = useCallback(() => {
    attachedRef.current.forEach(a => { if (a.previewUrl) URL.revokeObjectURL(a.previewUrl) })
    attachedRef.current = []
    setAttached([])
    setAttachError(null)
  }, [])
  const removeAttachment = useCallback((index: number) => {
    const gone = attachedRef.current[index]
    if (gone?.previewUrl) URL.revokeObjectURL(gone.previewUrl)
    attachedRef.current = attachedRef.current.filter((_, i) => i !== index)
    setAttached(attachedRef.current)
    setAttachError(null)
  }, [])
  // Every chosen file's address is revoked on unmount, so a selected-but-not-sent picture can never leak.
  useEffect(() => () => { attachedRef.current.forEach(a => { if (a.previewUrl) URL.revokeObjectURL(a.previewUrl) }) }, [])

  const handleFormSubmit = useCallback((e: React.FormEvent<HTMLFormElement>) => {
    e.preventDefault()
    cancelAutoSend() // a manual send supersedes any queued voice auto-send
    if (!input.trim() && !imageFile) return
    posthog.capture('chat_message_sent', { input_method: 'button', has_image: !!imageFile })
    submitWithCurrentLocation(() => {
      if (imageFile) {
        const dt = new DataTransfer()
        attached.forEach(a => dt.items.add(a.file))
        handleSubmit(e, { experimental_attachments: dt.files })
        clearImage()
      } else {
        handleSubmit(e)
      }
    })
  }, [input, imageFile, attached, handleSubmit, clearImage, cancelAutoSend, submitWithCurrentLocation])

  const handleKeyDown = (e: React.KeyboardEvent<HTMLTextAreaElement>) => {
    if (e.key === 'Enter' && !e.shiftKey) {
      e.preventDefault()
      cancelAutoSend() // pressing Enter is a manual send — supersede any queued voice auto-send so it can't fire a second (duplicate) submit
      if ((input.trim() || imageFile) && !isLoading) {
        posthog.capture('chat_message_sent', { input_method: 'keyboard', has_image: !!imageFile })
        const fakeForm = { preventDefault: () => {} } as React.FormEvent<HTMLFormElement>
        submitWithCurrentLocation(() => {
          if (imageFile) {
            const dt = new DataTransfer()
            attached.forEach(a => dt.items.add(a.file))
            handleSubmit(fakeForm, { experimental_attachments: dt.files })
            clearImage()
          } else {
            handleSubmit(fakeForm)
          }
        })
      }
    }
  }

  // Dynamic prompts cho 'general' (theo giờ VN), static cho các category cụ thể.
  // Khởi tạo bằng dữ liệu tĩnh (không phụ thuộc Date/Math.random) để khớp chính xác
  // giữa SSR và lần hydrate đầu tiên trên client, tránh hydration mismatch. Giá trị
  // "thật" (theo giờ VN, có random) chỉ được tính trong useEffect — chạy sau khi
  // hydrate xong, hoàn toàn ở client.
  const [quickPrompts, setQuickPrompts] = useState<string[]>(
    () => QUICK_PROMPTS[category] ?? QUICK_PROMPTS.general
  )

  useEffect(() => {
    const bank = locale === 'en' ? QUICK_PROMPTS_EN : QUICK_PROMPTS
    if ((category as string) === 'general' || !bank[category]) {
      const vnHour = (new Date().getUTCHours() + 7) % 24
      const vnDay = new Date().getUTCDay()
      setQuickPrompts(getDynamicPrompts(vnHour, vnDay, null, null, 3).map(p => (locale === 'en' ? p.textEn : p.text)))
    } else {
      setQuickPrompts(bank[category])
    }
  }, [category, locale])

  return (
    <div className="relative flex flex-col h-full" onDragEnter={onChatDragEnter} onDragOver={onChatDragOver} onDragLeave={onChatDragLeave} onDrop={onChatDrop} data-chat-dropzone>
      {dragOver && (
        <div className="pointer-events-none absolute inset-2 z-50 flex items-center justify-center rounded-3xl border-2 border-dashed border-primary-500 bg-primary-500/10 text-sm font-medium text-primary-600 dark:text-primary-300" data-print-hide data-chat-drop-hint>
          {t('attach.drop')}
        </div>
      )}
      {voiceOpen && (
        <VoiceOverlay listening={isListening} text={voiceText} error={voiceError} firstUse={voiceFirstUse} onToggle={toggleVoice} onCancel={closeVoice} onSend={sendVoice} />
      )}
      {onboardingReady && (
        <OnboardingModal
          onClose={(prefs) => {
            setShowOnboarding(false)
            if (prefs.length > 0) setUserPreferences(prefs)
          }}
        />
      )}
      {/* owner 02/11: the pane and its jump buttons (to the top / to the end, with the typing dots while Tappy answers below) */}
      <div className="relative flex min-h-0 flex-1 flex-col">
      <div ref={scrollRef} data-chat-scroll style={{ overflowAnchor: "none" }} className="flex-1 overflow-y-auto">
        <div ref={contentRef} className="max-w-container-content mx-auto w-full px-4 py-5">
          {messages.length === 0 && (
            // owner 20/11: the empty chat is the mascot and ONE greeting by the time of day; no mood buttons, no suggested questions, no memory chip
            <HomeGreeting />
          )}
          {/* Memory / data transparency indicator — visible while chatting, links to review & control (MUXS 23) */}
          {hasMemory && messages.length > 0 && (
            <Link
              href="/profile/tappy-knows"
              className="flex items-center gap-1.5 mb-4 text-xs text-gray-400 dark:text-gray-500 hover:text-link dark:hover:text-primary-400 transition-colors w-fit"
            >
              <Brain size={12} /> {t('chat.memoryUsing')}
            </Link>
          )}
          <div
            className="space-y-6"
            onClick={(e) => {
              const target = e.target as HTMLElement
              if (target.tagName === 'IMG' && target.dataset.zoomable === 'true') {
                setZoomedImage((target as HTMLImageElement).src)
              }
            }}
            // G1 `result_action`: one delegated listener covers the CTA row, the
            // decision cards' offer/maps/review links and any link in the prose.
            // Classification is by CTA type (data attribute) then by host; a
            // click that G1 does not count returns null and emits nothing.
            onClickCapture={(e) => {
              const a = (e.target as HTMLElement).closest?.('a[href]') as HTMLAnchorElement | null
              if (!a) return
              const href = a.getAttribute('href') ?? ''
              const action = classifyOutboundAction(a.dataset.ctaType, href)
              if (!action) return
              const msgId = (a.closest('[data-msg-id]') as HTMLElement | null)?.dataset.msgId
              emitResultAction({ action_type: action, result_id: msgId ? resultIdsRef.current.get(msgId) : undefined, target_host: hostOf(href) })
            }}
          >
            {messages.map((msg, msgIdx) => {
              if (msg.role === 'assistant') {
                // A1 (2026-10-02): every assistant message renders inside its OWN error boundary, parsing included
                // (Deferred runs the callback inside the boundary), so one broken message can never blank the chat frame.
                return (
                  <MessageBoundary
                    key={msg.id}
                    resetKey={typeof msg.content === 'string' ? msg.content.length : 0}
                    rawText={typeof msg.content === 'string' ? msg.content : ''}
                    labels={{ title: t('chat.messageBroken'), retry: t('chat.messageRetry'), copy: t('chat.messageCopy'), copied: t('chat.messageCopied') }}
                    onError={(e) => { console.error('chat message render failed:', e); try { posthog.capture('chat_message_render_failed', { message: String(e?.message).slice(0, 120) }) } catch { /* analytics only */ } }}
                  >
                    <Deferred render={() => {
                const { text: textAfterPlan, plan } = parsePlan(msg.content)
                // Validated, not raw: a model-authored purchase promise backed by a
                // homepage or a search page is downgraded to the honest search label.
                const { text: textAfterCta, buttons: modelButtons } = parseCTAValidated(textAfterPlan, t, messages.slice(0, msgIdx).filter(m => m.role === 'user').slice(-3).map(m => m.content))
                const { text: textAfterFollowups, followups } = parseFollowups(textAfterCta)
                // Phase 9 — the shopping DECISION arrives as a persistent text
                // marker (like [TAPPY_PLAN]), so it survives reload. Parse it out
                // of the message content; the card renders from the parsed view.
                const { text: textAfterShopping, view: shopView } = parseShoppingMarker(textAfterFollowups)
                // The unified recommendation block. Parsed and STRIPPED here so a
                // marker can never reach the reader as raw JSON; nothing renders
                // from it yet — the card layer is a separate, later task. Strip
                // is unconditional and independent of decode (fixture rule 1).
                const { text: textAfterPlaces } = parsePlacesMarker(textAfterShopping)
                // Consult ASK turn (owner 2026-09-29): questions with their own chips; stripped always.
                // CONSULT_V3 layouts: the server's media block (news pictures / subject card); stripped always, rendered when valid.
                const { text: textAfterMedia, blocks: mediaBlocks } = parseMediaBlocks(textAfterPlaces)
                const newsMedia = mediaBlocks.find(b => b.kind === 'news')
                const entityMedia = mediaBlocks.find(b => b.kind === 'entity')
                const entitiesMedia = mediaBlocks.find(b => b.kind === 'entities')
                const optionsMedia = mediaBlocks.find(b => b.kind === 'options')
                const topicMedia = mediaBlocks.find(b => b.kind === 'topic')
                const { text, questions: askQuestions } = parseAsk(textAfterMedia)
                // TAPPY_ANSWER_V4: the item pictures arrive as an ANNOTATION (never stored text — web images are live-only); kept for the tab's life
                // across the save navigation, like the place card. Flag off: nothing is read.
                const liveDocMedia = ANSWER_V4 ? readDocMedia(msg.annotations as unknown[] | undefined) : null
                if (liveDocMedia) rememberDocMedia(msg.content, liveDocMedia)
                const docImages = ANSWER_V4 ? (liveDocMedia ?? recallDocMedia(msg.content))?.items ?? [] : []
                /**
                 * The place decision, from this message's ANNOTATIONS.
                 *
                 * 🚨 NOT FROM THE TEXT, DELIBERATELY. The durable marker above is
                 * still gated off for Android/iOS and for Google Places storage terms
                 * (see `EMIT_PLACES_ANNOTATION`), so the card is fed by a frame that
                 * never enters the message body and is never saved. The consequence is
                 * visible and intended: a reloaded conversation shows the prose without
                 * the card, because nothing about the place was stored.
                 */
                const annotated = readPlacesLiveView(msg.annotations as unknown[] | undefined)
                /**
                 * 🚨 THE SAVE NAVIGATES AWAY, AND THE ANNOTATION DOES NOT SURVIVE IT.
                 * A completed turn is persisted and `router.replace`d to `/chat/<id>`,
                 * where ChatInterface remounts from `savedMessages` - `{role, content}`
                 * only. Measured on localhost: the card rendered, then vanished about a
                 * second later. The in-memory hand-off keeps it for the session without
                 * writing anything anywhere; see `liveViewCache`.
                 */
                // Only the decision is remembered — a preliminary frame under an empty body must not be recalled for a later turn.
                if (annotated && !annotated.preliminary) rememberPlacesView(msg.content, annotated)
                const placeView = annotated ?? recallPlacesView(msg.content)
                /**
                 * 🚨 THE SAME BUTTON TWICE IS STILL DUPLICATION. The model authors its
                 * own `[CTA_BUTTONS]` for clients that have no card, and it writes the ones
                 * the card already owns: a "see all of these on the map" button sat directly under
                 * a card block whose last row is exactly that link. With a card rendering, a
                 * model button survives only when the card does not already offer that
                 * destination - matched on URL, so a genuinely different action is kept.
                 */
                const cardUrls = placeView
                  ? new Set([
                    ...placeView.items.flatMap(i => i.actions.map(a => a.url)),
                    ...(placeView.mapsSearchUrl ? [placeView.mapsSearchUrl] : []),
                  ].map(u => u.split('?')[0]))
                  : null
                const buttons = cardUrls
                  ? modelButtons.filter(b => !cardUrls.has((b.url || '').split('?')[0]))
                  : modelButtons
                const isLastMessage = msgIdx === messages.length - 1
                // Display body: while streaming use the smoothed text. Always strip
                // the marker from what's shown; when this is a shopping decision,
                // also strip the injected product-image flood (keeping the first as
                // the hero) so the decision replaces the raw grid.
                const rawBody = isLoading && isLastMessage ? parsePlacesMarker(parseShoppingMarker(smoothedLastText).text).text
                  : isLastMessage && finishReveal.revealing ? parsePlacesMarker(parseShoppingMarker(finishReveal.text).text).text : text
                const { text: bodyTextRaw, firstImage: heroImage } = shopView
                  ? stripProductImages(rawBody)
                  : { text: rawBody, firstImage: null }
                // A3: «Còn N lựa chọn nữa» is shown only under a place card (the cards behind «Xem thêm N chỗ»). No card (a reloaded thread, whose card
                // annotation is not stored) or a shopping decision (every product is already a card): the line would offer options that are not there.
                const bodyText = placeView && !shopView ? bodyTextRaw : stripRemainingFooter(bodyTextRaw)
                // CONSULT_V3 (build flag NEXT_PUBLIC_CONSULT_V3): the latest reply's closing decision question(s) with numbered options become a
                // choice card (parseChoices.ts) — view only; older replies and streaming text stay prose.
                const choice = CONSULT_V3_CHOICES && isLastMessage && !isLoading && !finishReveal.revealing && askQuestions.length === 0 ? parseChoiceTail(bodyText) : null
                // C2 P2 layer 5: the server's END state of this turn (tappy.turn_status.v1: incomplete / interrupted), from the ANNOTATIONS — never
                // from or into the text, so copy / TTS / the saved message never carry it. Kept across the save navigation like the card above.
                const liveTurnStatus = readTurnStatus(msg.annotations as unknown[] | undefined)
                if (liveTurnStatus) rememberTurnStatus(msg.content, liveTurnStatus)
                const turnStatus = liveTurnStatus ?? recallTurnStatus(msg.content)
                // 31/10: a deep research's plan and progress (tappy.research.v1), above its report; live-only like the cards above
                // 16/11: kept across the save navigation like the other live annotations, so the finished report keeps its clickable sources (researchMemory.ts)
                const liveResearch = readResearchStatus(msg.annotations as unknown[] | undefined)
                const liveCharts = liveResearch ? readResearchCharts(msg.annotations as unknown[] | undefined) : []
                if (liveResearch) rememberResearch(msg.content, { status: liveResearch, charts: liveCharts })
                const recalledResearch = liveResearch ? null : recallResearch(msg.content)
                const research = liveResearch ?? recalledResearch?.status ?? null
                // owner 31/10: a deep research section's chart (figures checked against their sources) right under its heading
                const researchCharts = liveResearch ? liveCharts : recalledResearch?.charts ?? []
                const underHeading = researchCharts.length ? (title: string) => {
                  const c = researchCharts.find(x => titleKey(x.section) === titleKey(title))
                  return c ? <figure className="my-3" data-research-chart><img src={chartDataUrl(c, locale)} alt={c.title} className="w-full max-w-2xl rounded-xl border border-gray-200 dark:border-gray-700" /></figure> : null
                } : undefined
                // NEXT_PUBLIC_REPORT_SUMMARY_VIEW: a research report shows its key points and the source count; the full report (and its sources list) opens on a button. Off: the text as it is.
                // RFC-001 4.2 (NEXT_PUBLIC_RESPONSE_PRESENTATION): a research report is drawn as a document (ResearchCanvas), everything else as an editorial answer.
                // 16/11 (owner): the conversation shows a research report as its key points only (bullets) and the source count; the whole report lives in the report panel, which opens on a button.
                // Always, whether the report was written in front of the reader or loaded.
                const isDoc = RESPONSE_PRESENTATION && (!!research || looksLikeReport(msg.content))
                const reportView = reportViewOf({ text: bodyText, research: !!research, expanded: expandedReports.has(msg.id), links: research?.links?.length ?? 0 })
                // RFC-001 4.1: the cards of an ordinary answer are placed between its paragraphs (the answer text's own layout decides where); kept as nodes so the former layout still renders them below the text
                const streamingMsg = isLoading && isLastMessage
                // 16/11: one place, one card on the page. The plan card keeps its stops, the place cards keep the places the plan does not name, the option cards keep what neither shows (cardDedupe.ts)
                const planNames = planItemNames(plan)
                const optionsShown = optionsMedia?.kind === 'options' ? withoutListed(optionsMedia.options, [...planNames, ...(placeView?.items ?? []).map(p => p.name)]) : []
                const optionsNode = optionsMedia?.kind === 'options' && optionsShown.length > 0 && !streamingMsg ? <OptionCards title={optionsMedia.title} options={optionsShown} /> : null
                // 20/11 (owner): under a plan card the leftover place cards ("Tất cả (8)", "Xem thêm 5 chỗ") are not shown: the stops already carry their photos and details, and a long ugly list under the plan helps nobody.
                // Only a place the answer's own words name (a resort it recommends beside the plan) keeps its card.
                const plain = (s: string) => s.normalize('NFD').replace(/[̀-ͯ]/g, '').toLowerCase()
                const placeViewShown = placeView && planNames.length
                  ? (rest => (rest.length ? { ...placeView, items: rest, picked: placeView.picked?.filter(id => rest.some(r => r.id === id)) } : null))(withoutListed(placeView.items, planNames).filter(p => p.name.length >= 4 && plain(bodyTextRaw).includes(plain(p.name))))
                  : placeView
                // 16/11: the fixed picture of a live-information topic, under the answer's opening (TopicBanner.tsx)
                const topicNode = topicMedia?.kind === 'topic' && !streamingMsg && !isDoc ? <TopicBanner topic={topicMedia.topic} variant={topicMedia.variant ?? 0} label={t(`v206.topic.${topicMedia.topic}`)} /> : null
                // 16/11: the pictures found after the answer (subject cards, gallery, the itinerary's stops), live-only and kept for the tab
                const liveSubjectImages = readSubjectImages(msg.annotations as unknown[] | undefined)
                if (liveSubjectImages) rememberSubjectImages(msg.content, liveSubjectImages)
                const subjectAnn = liveSubjectImages ?? recallSubjectImages(msg.content)
                const subjectImages = subjectImageMap(subjectAnn)
                const galleryImages = galleryImageMap(subjectAnn)
                const planNode = plan
                  ? (WORKSPACE_V206 && !streamingMsg && plan.days.length > 0
                    ? <TripTimeline msgId={msg.id} plan={plan} places={placeView?.items} stopImages={stopImageMap(subjectAnn)} />
                    : <TripPlanCard plan={plan} placePhotos={placeView?.items} />)
                  : null
                const shopNode = shopView ? (
                  <ShoppingDecision
                    view={shopView}
                    heroImage={heroImage}
                    /**
                     * Price watch, from the product that is already on screen.
                     *
                     * It prefills the SAME phrasing the composer chip prefills, so the
                     * request goes through the shipped `save_price_watch` tool - the one
                     * with the permission, argument and audit steps in
                     * `runAiWriteAction`. No second write path, and the user still sends
                     * the message: nothing is saved by pressing a button on a card.
                     */
                    onPriceWatch={(name) => {
                      posthog.capture('chat_message_sent', { input_method: 'price_watch_card' })
                      setInput(t('chat.chipPriceWatchPrefill') + name)
                    }}
                  />
                ) : null
                // NEXT_PUBLIC_PRESENT_BLOCKS: the blocks the model declared, from this message's live frame; kept for the tab's life across the save navigation, like the place card. Flag off: nothing is read.
                const liveFrame = PRESENT_BLOCKS ? readPresentationFrame(msg.annotations as unknown[] | undefined) : null
                if (liveFrame) rememberPresentation(msg.content, liveFrame)
                const declaredFrame = PRESENT_BLOCKS ? (liveFrame ?? recallPresentation(msg.content)) : null
                // 15/11 (owner): the subject cards of a comparison / list sit in the answer, right after its opening paragraph (an embed, like the place cards); the other declared blocks (table, questions, booking) stay under it
                const declaredBlocks = declaredFrame?.presentation.blocks ?? []
                // 16/11 (owner's mockup, tab 3): a subject card the model declared for a place the lookup also returned as a VENUE card is not drawn twice: its points become the venue card's "highlights" box
                const venueSplit = WORKSPACE_V206 && RESPONSE_PRESENTATION && !isDoc && placeViewShown && !shopView
                  ? splitProfilesByPlaces(declaredBlocks.flatMap(b => (b.type === 'profiles' ? b.items : [])), placeViewShown.items)
                  : null
                const placeNotes = venueSplit && venueSplit.notes.size > 0 ? venueSplit.notes : undefined
                // 18/11 (owner: "a product has its own layout, a restaurant and a hotel have theirs"): a turn that shows venue cards (restaurants, cafes, hotels, attractions) or product cards is laid out by
                // those cards. The model's own subject cards and comparison table are not drawn beside them whatever the model declared: a venue's points already ride on its card (above), and a name
                // that has no card is told in the text, never given an avatar card. The layout follows what the answer is about, not what the model happened to declare this time.
                const ownLayout = !isDoc && !!(placeViewShown || shopView)
                const profileBlocks = ownLayout ? [] : declaredBlocks
                  .filter(b => b.type === 'profiles')
                  .map(b => (b.type === 'profiles' && placeNotes && venueSplit ? { ...b, items: b.items.filter(i => venueSplit.rest.includes(i)) } : b))
                  .filter(b => b.type !== 'profiles' || b.items.length > 0)
                // workspace v206: a place the answer's own text names stands alone right under that text (placeAnchoring: the TEXT and the place NAMES decide, never the question or the kind of
                // venue); the places it does not name stay together in the group, as before. Only once the answer is complete (while it streams the cards must not jump as paragraphs arrive).
                const placeSplit = WORKSPACE_V206 && RESPONSE_PRESENTATION && !isDoc && placeViewShown && !shopView && !streamingMsg ? placeEmbedPlan(bodyText, placeViewShown.items) : null
                const soloPlaces = placeSplit?.solo ?? []
                const groupView = placeViewShown && soloPlaces.length && placeSplit
                  ? (placeSplit.rest.length ? { ...placeViewShown, items: placeSplit.rest, picked: placeViewShown.picked?.filter(id => placeSplit.rest.some(r => r.id === id)) } : null)
                  : placeViewShown
                const placeNode = placeViewShown && !shopView && (!streamingMsg || !!annotated) && groupView ? <PlaceDecision view={groupView} notes={placeNotes} noteSources={venueSplit?.noteSources} collapsed={soloPlaces.length > 0} /> : null
                const soloNodes = placeViewShown ? soloPlaces.map(p => <PlaceDecision key={p.id} view={placeViewShown} layout="solo" soloId={p.id} notes={placeNotes} noteSources={venueSplit?.noteSources} />) : []
                // Comparison (DD-005). Derived from the SAME payload the decision above renders - no extra request, nothing inferred. Offered only once the reply
                // is complete, like every other structured action, and only when there are at least two options to compare.
                // (the guard stays in the JSX form chatStructuredWiring.test.tsx reads: a comparison never appears while the reply is still streaming)
                const cmpBlock = (
                  <>
                    {shopView && !(isLoading && isLastMessage) && (() => {
                      const cmp = comparisonFromSynthesis(shopView, t, locale)
                      return cmp ? (
                        <ComparisonBlock
                          entities={cmp.entities}
                          attributes={cmp.attributes}
                          recommendedKey={cmp.recommendedKey}
                          reason={cmp.reason}
                        />
                      ) : null
                    })()}
                  </>
                )
                const cmpNode = shopView && !streamingMsg && comparisonFromSynthesis(shopView, t, locale) ? cmpBlock : null
                // (the declared blocks - declaredFrame, declaredBlocks, profileBlocks - are read above, ahead of the place cards: a venue's points go onto its card)
                // 16/11 (owner's mockup): the table that goes with the subject cards comes straight after them, before the closing verdict; questions and bookings stay under the answer
                // 19/11 (layout S5c): a turn that shows venue or product cards keeps its OWN comparison table. The model's declared table was hidden whenever cards were shown (0e5e19e), so the text said "the price in
                // the table" over a page with no table (iPhone 16 vs Galaxy S25: no table in 3 of 5 runs). It is hidden only when the page already draws a comparison from the tool's data (cmpNode): one table, never two.
                const compareBlocks = ownLayout && cmpNode ? [] : declaredBlocks.filter(b => b.type === 'compare')
                const galleryBlocks = declaredBlocks.filter(b => b.type === 'gallery')
                const otherBlocks = declaredBlocks.filter(b => b.type !== 'profiles' && b.type !== 'compare' && b.type !== 'gallery')
                const onOpenProfile = WORKSPACE_V206 ? ((profile: Parameters<typeof v206Store.openWiki>[0]) => v206Store.openWiki(profile)) : undefined
                // 16/11 (owner's mockup): the group's heading as a mono caps eyebrow, numbered when the cards and the table both have one; web pictures only for subjects Wikipedia cannot illustrate
                const titled = profileBlocks.some(b => 'title' in b && b.title) && compareBlocks.some(b => 'title' in b && b.title)
                const profilesNode = declaredFrame && profileBlocks.length
                  ? <PresentationBlocks frame={{ presentation: { v: declaredFrame.presentation.v, blocks: profileBlocks }, links: {} }} lang={locale} disabled onSend={() => {}} onOpenProfile={onOpenProfile} look={WORKSPACE_V206} eyebrow={titled ? '1.' : undefined} subjectImages={subjectImages} profilesNote={placeViewShown && !shopView ? t('v206.profile.unlisted') : undefined} />
                  : null
                // one table on the page: when the text already has its own markdown table, the declared comparison block (the same table again) is not drawn
                const compareNode = declaredFrame && compareBlocks.length && !textHasTable(bodyText)
                  ? <PresentationBlocks frame={{ presentation: { v: declaredFrame.presentation.v, blocks: compareBlocks }, links: {} }} lang={locale} disabled onSend={() => {}} look={WORKSPACE_V206} eyebrow={titled ? '2.' : undefined} />
                  : null
                // 16/11 (owner's mockup, tab 2): the gallery of what the answer is about stands first, right after the opening, once the server found at least one confirmed picture of it
                const galleryNode = declaredFrame && galleryBlocks.some(b => b.type === 'gallery' && b.items.some(i => galleryImages.has(subjectKey(i.caption))))
                  ? <PresentationBlocks frame={{ presentation: { v: declaredFrame.presentation.v, blocks: galleryBlocks }, links: {} }} lang={locale} disabled onSend={() => {}} galleryImages={galleryImages} />
                  : null
                const subjectsNode = galleryNode || profilesNode || compareNode ? <>{galleryNode}{profilesNode}{compareNode}</> : null
                const declaredNode = declaredFrame && otherBlocks.length
                  ? <PresentationBlocks frame={{ presentation: { v: declaredFrame.presentation.v, blocks: otherBlocks }, links: declaredFrame.links }} lang={locale} disabled={!isLastMessage || isLoading} onSend={answer => { posthog.capture('present_blocks_option_clicked'); append({ role: 'user', content: answer }) }} />
                  : null
                const embedItems: Array<{ node: React.ReactNode; name?: string }> = [
                  // 16/11: what the model declared about the SUBJECT (its pictures, its cards, their table) opens the answer, ahead of every card the tools produced
                  { node: subjectsNode }, { node: topicNode }, { node: optionsNode }, { node: planNode }, { node: shopNode },
                  ...soloNodes.map((node, i) => ({ node, name: soloPlaces[i].name })),
                  { node: placeNode }, { node: cmpNode },
                ].filter(e => !!e.node)
                const embedList = RESPONSE_PRESENTATION && !isDoc ? embedItems.map(e => e.node) : []
                const embedNames = RESPONSE_PRESENTATION && !isDoc ? embedItems.map(e => e.name) : []
                const inlineEmbeds = embedList.length > 0
                return (
                  <div key={msg.id} data-msg-id={msg.id} className="animate-slide-up flex gap-3">
                    <TappyAvatar category={category} active={isLoading && isLastMessage} searching={!!(isLoading && isLastMessage && activeTool)} />
                    <div className="flex-1 min-w-0">
                      {research && <ResearchCard status={research} report={msg.content} images={docImages} charts={researchCharts} format={formatMessage} compact={isDoc} />}
                      {research && REPORT_LAYOUT_A && !isDoc && <ReportCover status={research} />}
                      {/* 20/11 (owner, after a real run): a person who ASKS for a file ("xuất ra file", "tải về PDF") gets the download bar under the answer whatever its length (lib/chat/fileRequest.ts) */}
                      {!research && !isDoc && showsExportBar({ answer: msg.content, previousUserText: typeof messages[msgIdx - 1]?.content === 'string' && messages[msgIdx - 1]?.role === 'user' ? (messages[msgIdx - 1].content as string) : '', streaming: isLoading && isLastMessage }) && <ReportExportBar report={msg.content} format={formatMessage} />}
                      <div className={`text-base leading-[1.6] text-gray-800 dark:text-gray-100 pt-0.5${research && REPORT_LAYOUT_A && !isDoc && research.phase === 'done' ? ' tappy-report' : ''}`}>
                        {(() => {
                          // CONSULT_V3 layouts: the news grid / subject card sit right after the answer's first paragraph (as ChatGPT places them);
                          // tapping the subject's bold name opens the side panel. Without a media block: exactly the former single body.
                          const shown = reportView.collapsed ? reportView.shown : choice?.groups.length ? choice.text : bodyText
                          const settled = !(isLoading && isLastMessage)
                          const entity = settled && entityMedia?.kind === 'entity' ? entityMedia.entity : null
                          const news = settled && newsMedia?.kind === 'news' ? newsMedia.items : null
                          const entities = settled && entitiesMedia?.kind === 'entities' ? entitiesMedia.entities : null
                          const [lead, rest] = entity || news || entities ? splitLeadParagraph(shown) : [shown, '']
                          const onBodyClick = (e: React.MouseEvent<HTMLDivElement>) => {
                            const el = e.target as HTMLElement
                            // workspace v206: the bold name of a place the turn's own place cards carry opens that place's profile (real fields only); no match, no profile: the click is the usual one
                            if (WORKSPACE_V206 && el.tagName === 'STRONG' && placeView?.items?.length) {
                              const pl = matchPlace(placeView.items, el.textContent ?? '')
                              const prof = pl ? buildEntityProfile(pl, null, v206Labels) : null
                              if (prof) { v206Store.openEntity(prof); return }
                            }
                            if (entity && el.tagName === 'STRONG' && sameSubjectName(el.textContent ?? '', entity.name)) { openEntity(entity); return }
                            const tapped = el.tagName === 'STRONG' ? entities?.find(x => sameSubjectName(el.textContent ?? '', x.name)) : undefined
                            if (tapped) { openEntity(tapped); return }
                            onMessageLinkClick(e)
                          }
                          // RFC-001 4.2/4.3 (NEXT_PUBLIC_RESPONSE_PRESENTATION): a research report is a document - cover, toolbar, contents, footnotes, sections that appear whole.
                          // While it is arriving the canvas reads the message text itself (not the typewriter's partial text): a section is drawn only when it is complete.
                          if (isDoc) {
                            return (
                              // owner 11/11 + 12/11: the chat holds a progress line, then a summary card (key points, source COUNT, one button); the full report opens over the chat
                              <ReportInChat msgId={msg.id} text={streamingMsg ? text : bodyText} streaming={streamingMsg} collapsed={false} research={research}
                                format={formatMessage} images={docImages} charts={researchCharts} under={underHeading} onClick={onMessageLinkClick}
                                onShare={() => { document.querySelector<HTMLElement>(`[data-msg-id="${msg.id}"] [data-testid="message-share"]`)?.click() }} />
                            )
                          }
                          // RFC-001 4.1: an ordinary answer is editorial - lead paragraph, reading line height, callouts, and its cards between the paragraphs
                          const edit = RESPONSE_PRESENTATION
                          // TAPPY_ANSWER_V4 (build flag, off by default): the article layout — same text, same formatter, block typography and the
                          // server's item pictures (an annotation, live-only).
                          if (ANSWER_V4 || edit) {
                            // Owner 28/10 (ChatGPT layout): the item pictures also open the answer as a grid under its first paragraph; the pages it used end it ("Nguồn").
                            // a deep research report shows its pictures under their own sections only (no opening grid of the same pictures)
                            const [gLead, gRest] = !entity && !news && !entities && !research && settled && docImages.length >= 3 ? splitLeadParagraph(shown) : [lead, rest]
                            return (
                              // workspace v206 entity chips: a bold name Wikipedia resolves becomes a chip that opens the right-hand profile; only once the answer is complete, never for a place card's own name
                              <EntityChipsScope text={shown} enabled={WORKSPACE_V206 && edit && settled} exclude={placeView?.items?.map(p => p.name)}>
                                {chips => (
                                  <>
                                    <ArticleAnswer text={gLead} images={docImages} format={formatMessage} onClick={chipClick(chips, onBodyClick)} onKeyDown={chipKeyDown(chips)} under={underHeading}
                                      presentation={edit ? { variant: 'editorial', embeds: gRest ? undefined : embedList, embedNames: gRest ? undefined : embedNames, decorate: chips.decorate, look: WORKSPACE_V206 } : undefined}
                                      className={cn(isLoading && isLastMessage && 'streaming-cursor', (entity || entities) && '[&_strong]:cursor-pointer')} />
                                    {gLead !== lead && <ImageGrid images={docImages} />}
                                    {news && <NewsMediaGrid items={news} />}
                                    {entity && !profilesNode && !galleryNode && <EntityCard entity={{ ...entity, summary: summaryOpening(entity.summary, 300) }} onOpen={() => openEntity(entity)} />}
                                    {/* 16/11 (owner's mockup): the subject cards (and their table) stand right after the opening, whatever else splits the text */}
                                    {gRest && subjectsNode && inlineEmbeds && <div className={`tappy-embed${WORKSPACE_V206 ? ' v206-ed' : ''}`} data-embed>{subjectsNode}</div>}
                                    {/* the cards the model declared (profiles) replace the server's subject row: one look, never both */}
                                    {entities && !profilesNode && <EntityRow entities={entities} onOpen={openEntity} onOpenProfile={onOpenProfile} label={{ open: t('v206.profile.open'), sources: t('v206.profile.sources') }} />}
                                    {gRest && <ArticleAnswer text={gRest} images={docImages} format={formatMessage} onClick={chipClick(chips, onBodyClick)} onKeyDown={chipKeyDown(chips)} className="mt-3" under={underHeading}
                                      presentation={edit ? { variant: 'editorial', lead: false, embeds: subjectsNode && inlineEmbeds ? embedItems.filter(e => e.node !== subjectsNode).map(e => e.node) : embedList, embedNames: subjectsNode && inlineEmbeds ? embedItems.filter(e => e.node !== subjectsNode).map(e => e.name) : embedNames, decorate: chips.decorate, look: WORKSPACE_V206 } : undefined} />}
                                    {settled && <SourcesFooter text={shown} lang={locale === 'en' ? 'en' : 'vi'} />}
                                    {WORKSPACE_V206 && settled && <TipsPublisher msgId={`${msg.id}:c`} tips={calloutTips(shown)} />}
                                  </>
                                )}
                              </EntityChipsScope>
                            )
                          }
                          if (!entity && !news) return <div className={cn('message-content whitespace-pre-wrap', isLoading && isLastMessage && 'streaming-cursor')} onClick={onMessageLinkClick} dangerouslySetInnerHTML={{ __html: formatMessage(shown) }} />
                          return (
                            <>
                              <div className={cn('message-content whitespace-pre-wrap', isLoading && isLastMessage && 'streaming-cursor', entity && '[&_strong]:cursor-pointer')} onClick={onBodyClick} dangerouslySetInnerHTML={{ __html: formatMessage(lead) }} />
                              {news && <NewsMediaGrid items={news} />}
                              {entity && <EntityCard entity={entity} onOpen={() => openEntity(entity)} />}
                              {rest && <div className="message-content whitespace-pre-wrap" onClick={onBodyClick} dangerouslySetInnerHTML={{ __html: formatMessage(rest) }} />}
                            </>
                          )
                        })()}
                      </div>
                      {reportView.bar && !isDoc && !(isLoading && isLastMessage) && (
                        <ReportViewBar sources={reportView.bar.sources} expanded={reportView.bar.expanded}
                          onToggle={() => setExpandedReports(prev => { const next = new Set(prev); if (next.has(msg.id)) next.delete(msg.id); else next.add(msg.id); return next })} />
                      )}
                      {!inlineEmbeds && topicNode}
                      {!inlineEmbeds && optionsNode}
                      {!inlineEmbeds && planNode}
                      {!inlineEmbeds && shopNode}
                      {/* One card per turn. While the reply is still arriving the card renders
                          only from a frame the SERVER sent for this turn (A1(a): the engine's
                          preliminary set at the tool result, then the decision after the prose —
                          the reader takes the last), never from the recall cache. Shopping
                          owns its own decision surface, so the two are mutually
                          exclusive by construction (the projection returns null for a
                          product). */}
                      {(() => { const safetyView = readSafetyAnnotation(msg.annotations as unknown[] | undefined); return safetyView ? <EmergencyCard view={safetyView} /> : null })()}
                      {!inlineEmbeds && placeNode}
                      {/* Comparison (DD-005): see cmpNode above. */}
                      {!inlineEmbeds && cmpNode}
                      {/* NEXT_PUBLIC_PRESENT_BLOCKS: what the model declared, under the answer (see declaredNode above). */}
                      {!inlineEmbeds && subjectsNode}
                      {declaredNode}
                      {/* C2 P2 layer 5: one fixed status line under a turn the server marked incomplete / interrupted — shown once the reply is
                          done (and its reveal finished), client copy only (never the server's reason), never part of the answer text. */}
                      {turnStatus && !(isLoading && isLastMessage) && !(isLastMessage && finishReveal.revealing) && (
                        <p role="note" data-testid="turn-status" data-status={turnStatus.status} className="mt-2 flex items-start gap-1.5 text-xs leading-relaxed text-amber-700 dark:text-amber-300 animate-fade-in">
                          <Info size={13} className="mt-0.5 shrink-0" aria-hidden="true" />
                          <span>{t(turnStatus.status === 'incomplete' ? 'chat.turnIncomplete' : 'chat.turnInterrupted')}</span>
                        </p>
                      )}
                      {/* Action bar (copy/share/like/dislike/TTS/regenerate) — only
                          once the reply is done, fading in for a polished finish. */}
                      {!(isLoading && isLastMessage) && (
                        <div className="animate-fade-in">
                          {/* 17/11: under every finished answer of the Free plan, when the plans are on sale (ProUpsellNote.tsx) */}
                          <ProUpsellNote />
                          <MessageActionBar
                            msgId={msg.id}
                            messageIndex={msgIdx}
                            conversationId={conversationId}
                            text={bodyText}
                            isThisSpeaking={tts.speakingId === msg.id}
                            isPaused={tts.isPaused}
                            ttsElapsed={tts.elapsed}
                            ttsTotal={tts.totalSecs}
                            ttsSpeed={tts.speed}
                            onSpeak={() => tts.speak(msg.id, bodyText)}
                            onTTSPause={tts.togglePause}
                            onTTSSkipBack={tts.skipBack}
                            onTTSSkipForward={tts.skipForward}
                            onTTSSpeedChange={tts.changeSpeed}
                            onTTSStop={tts.stop}
                            onRegenerate={isLastMessage ? reload : undefined}
                            // The recommendation itself — card and/or plan — is what Share
                            // shares. The subject is the user's own question for this turn,
                            // so the brochure header reads "TappyAI gợi ý: <what they asked>".
                            share={{
                              placeView,
                              plan,
                              subject: (() => {
                                const prev = messages[msgIdx - 1]
                                return prev && prev.role === 'user' && typeof prev.content === 'string'
                                  ? prev.content.trim().slice(0, 80)
                                  : undefined
                              })(),
                            }}
                            resultId={resultIdsRef.current.get(msg.id)}
                            domain={category}
                          />
                        </div>
                      )}
                      {/* A1: the bubble now exists from the first progress frame, so this is gated
                          like the action bar — it used to be hidden only because the bubble was. */}
                      {/* Phase 7 small item: only a reply that actually carries a place (a card, a
                          maps/booking button, or a place-shaped bold name) offers to save one —
                          it used to sit under a shopping checklist and under "hello". */}
                      {!(isLoading && isLastMessage) && replyHasSavablePlace(text, buttons, placeView) && <SavePlaceButton text={text} buttons={buttons} />}
                      {buttons.length > 0 && (
                        <div className="flex flex-wrap gap-2 mt-3 animate-fade-in">
                          {buttons.map((btn, i) => {
                            const place = btn.type === 'internal_booking' ? parsePlaceFromUrl(btn.url) : null
                            return (
                              <div key={i} className="inline-flex items-center gap-1">
                                <a
                                  href={sameSiteClickHref(btn.url)}
                                  data-cta-type={btn.type}
                                  target={btn.type === 'internal_booking' ? undefined : '_blank'}
                                  rel={btn.type === 'internal_booking' ? undefined : 'noopener noreferrer'}
                                  onClick={(e) => {
                                    logCTAClick(btn)
                                    if (btn.type === 'internal_booking') {
                                      // Ask before acting (DD-006). The navigation itself is
                                      // unchanged — it now runs from `runPendingBooking` only
                                      // after an explicit confirm.
                                      e.preventDefault()
                                      setPendingBooking({
                                        url: btn.url,
                                        name: place?.name || detectFirstPlaceName(text, buttons),
                                        address: place?.address || '',
                                      })
                                    }
                                  }}
                                  className={cn(
                                    'inline-flex items-center gap-1.5 px-4 py-2 rounded-xl text-sm font-medium transition-all',
                                    btn.primary
                                      ? 'bg-interactive hover:bg-interactive-hover text-white shadow-sm shadow-primary-200 dark:shadow-primary-900/30'
                                      : 'border border-primary-300 dark:border-primary-700 text-primary-600 dark:text-primary-400 hover:bg-primary-50 dark:hover:bg-primary-900/20'
                                  )}
                                >
                                  {btn.label}
                                </a>
                                {place?.placeId && (
                                  <FavoriteToggle
                                    placeId={place.placeId}
                                    placeName={place.name}
                                    placeAddress={place.address}
                                    placeType={place.type}
                                  />
                                )}
                              </div>
                            )
                          })}
                        </div>
                      )}
                      {/* Optional follow-up suggestions — only on the latest reply, never a push (MFS 2.7).
                          The heading is the approved composition's "a few more ideas": the same
                          model-authored chips, now introduced so they read as offered refinements
                          rather than as loose buttons under the answer. Shown only alongside a
                          decision, because that is the turn where refining means something. */}
                      {choice && choice.groups.length > 0 && (
                        <ChoiceCard groups={choice.groups} onSend={answer => append({ role: 'user', content: answer })} />
                      )}
                      {askQuestions.length > 0 && isLastMessage && !isLoading && (
                        <AskCard questions={askQuestions} lang={locale} onSend={answer => append({ role: 'user', content: answer })} />
                      )}
                      {followups.length > 0 && isLastMessage && !isLoading && (
                        <div className="mt-3">
                          {placeView && (
                            <p className="mb-1.5 text-xs font-medium text-gray-600 dark:text-gray-400">
                              {t('placeDecision.moreIdeas')}
                            </p>
                          )}
                        <div className="flex flex-wrap gap-2">
                          {followups.map((f, i) => (
                            <button
                              key={i}
                              type="button"
                              onClick={() => {
                                // CONSULT_V3 (UAT 17/10): an "other" chip ("Nơi khác") is the start of the user's own answer, not an answer — it fills
                                // the composer ("Nơi khác: ") and focuses it instead of sending a message the model can only ask about again.
                                if (CONSULT_V3_CHOICES && isOtherOption(f)) { setInput(otherPrefill(f)); inputRef.current?.focus(); return }
                                posthog.capture('followup_clicked'); emitResultAction({ action_type: 'follow_up_query', result_id: resultIdsRef.current.get(msg.id) }); append({ role: 'user', content: f })
                              }}
                              style={{ animationDelay: `${i * 70}ms` }}
                              className={V206_LOOK
                                // the first layout's follow-up chips: the SAME suggestions the model declared (nothing hard-coded per question), drawn as round ghost pills with one uniform icon; the first one is the lead suggestion
                                ? cn('v206-followup animate-pop-in inline-flex items-center gap-2 rounded-full border px-4 py-2 text-[13.5px] font-medium transition-colors', i === 0 ? 'v206-followup-lead' : 'border-white/15 bg-white/[0.04] text-slate-100 hover:bg-white/10')
                                : 'animate-pop-in inline-flex items-center gap-1 px-3 py-1.5 rounded-full text-xs font-medium bg-gray-100 dark:bg-gray-800 text-gray-600 dark:text-gray-300 border border-gray-200 dark:border-gray-700 hover:bg-gray-200 dark:hover:bg-gray-700 transition-colors'}
                            >
                              {V206_LOOK && <Sparkles size={15} aria-hidden="true" className={i === 0 ? 'text-violet-300' : 'text-sky-300'} />}
                              {f}
                            </button>
                          ))}
                        </div>
                        </div>
                      )}
                    </div>
                  </div>
                )
                    }} />
                  </MessageBoundary>
                )
              }
              const msgAttachments = (msg as any).experimental_attachments as Array<{ url: string; name?: string; contentType?: string }> | undefined
              return (
                <div key={msg.id} className="animate-slide-up flex justify-end">
                  <div className="max-w-[85%] md:max-w-[75%] flex flex-col items-end gap-1.5">
                    {msgAttachments?.filter(a => a.contentType?.startsWith('image/')).map((att, i) => (
                      <img
                        key={i}
                        src={att.url}
                        alt={att.name || t('chatui.attachedImage')}
                        data-zoomable="true"
                        className="rounded-2xl rounded-br-md max-w-[240px] max-h-[280px] object-cover border border-white/20 shadow cursor-zoom-in"
                      />
                    ))}
                    {msgAttachments?.filter(a => a.contentType && !a.contentType.startsWith('image/')).map((att, i) => (
                      <div key={`pdf-${i}`} className="inline-flex items-center gap-2 rounded-2xl rounded-br-md border border-gray-200 bg-white px-3 py-2 text-sm text-gray-700 dark:border-gray-700 dark:bg-gray-800 dark:text-gray-200">
                        <span aria-hidden="true">{docIcon(att.contentType ?? '')}</span>
                        <span className="max-w-[220px] truncate">{att.name || 'PDF'}</span>
                      </div>
                    ))}
                    {(typeof msg.content === 'string' ? msg.content : '').trim() && (
                      <div className="bg-interactive text-white rounded-2xl rounded-br-md px-4 py-2.5 text-base leading-[1.6]">
                        <CollapsibleUserText text={typeof msg.content === 'string' ? msg.content : ''} onClick={onMessageLinkClick} html={formatMessage(typeof msg.content === 'string' ? msg.content : '')} />
                      </div>
                    )}
                    {/* look flag: when the person sent it, under their bubble (the message's own time; no delivery tick is drawn, the app has no read receipt to show) */}
                    {V206_LOOK && msg.createdAt && !Number.isNaN(new Date(msg.createdAt).getTime()) && (
                      <span data-testid="user-msg-time" className="text-[11px] text-slate-400">
                        {new Date(msg.createdAt).toLocaleTimeString(locale === 'en' ? 'en-GB' : 'vi-VN', { hour: '2-digit', minute: '2-digit', hour12: false })}
                      </span>
                    )}
                    <UserMessageCopy text={typeof msg.content === 'string' ? msg.content : ''} />
                  </div>
                </div>
              )
            })}
            {/* The action boundary, made visible (DD-006). Rendered in the thread rather than as a
                floating dialog so the user can still read the recommendation they are acting on.
                Cancel — and navigating away — simply drop the pending action. */}
            {pendingBooking && (
              <ConfirmationPrompt
                consequence={t('confirm.bookingConsequence', { place: pendingBooking.name || t('confirm.thisPlace') })}
                changes={[pendingBooking.address].filter(Boolean)}
                confirmLabel={t('confirm.bookingConfirm')}
                onConfirm={runPendingBooking}
                onCancel={() => setPendingBooking(null)}
              />
            )}
            {waitingForReply && (
              <div className="flex gap-3 animate-fade-in">
                <TappyAvatar category={category} active searching={!!activeTool} />
                <div className="flex items-center h-7 gap-2">
                  <div className="flex items-center gap-1">
                    <span className="typing-dot text-gray-400" />
                    <span className="typing-dot text-gray-400" />
                    <span className="typing-dot text-gray-400" />
                  </div>
                  <span key={progress ? `p:${progress.stage}` : toolHint ? activeTool : thinkHintIdx} className="text-xs text-gray-400 dark:text-gray-500 animate-fade-in" data-testid="turn-progress" data-stage={progress?.stage}>
                    {progress ? progress.text : toolHint ? toolHint[locale === 'en' ? 1 : 0] : THINK_HINTS[thinkHintIdx % THINK_HINTS.length]}
                  </span>
                </div>
              </div>
            )}
            {/* A reply whose stream closed without its finish frame is half an answer: say so and offer to answer again. */}
            {streamCut && !error && !isLoading && (
              <div role="status" data-testid="stream-cut" className="flex gap-3 animate-fade-in">
                <TappyAvatar category={category} error />
                <div className="flex-1 min-w-0 rounded-2xl bg-amber-50 dark:bg-amber-950/30 border border-amber-200 dark:border-amber-800/40 px-4 py-3 text-sm text-amber-800 dark:text-amber-200">
                  <p className="leading-relaxed">{t('chat.streamCut')}</p>
                  <button
                    type="button"
                    onClick={() => { setStreamCut(false); reload() }}
                    className="mt-2 inline-flex items-center gap-1.5 px-3 py-1.5 rounded-xl bg-amber-500 hover:bg-amber-600 text-white text-xs font-medium transition-colors"
                  >
                    <RotateCcw size={13} /> {t('chat.streamCutRetry')}
                  </button>
                </div>
              </div>
            )}
            {/* owner 20/11/2026: a report asked for with none left this month ran as Thinking: say so, and when the reports come back (fixed text, never the model's) */}
            {(() => {
              const lastMsg = messages[messages.length - 1]
              const lastAsked = [...messages].reverse().find(m => m.role === 'user')
              const date = deepResetOn ?? (deepResetMemo && lastMsg?.role === 'assistant' && lastAsked && String(lastAsked.content) === deepResetMemo.userText ? deepResetMemo.date : null)
              return date && !isLoading && !error
                ? <p role="status" data-testid="deep-exhausted-note" className="ml-11 text-xs text-gray-500 dark:text-gray-400">{t('chat.deepExhausted', { date: displayResetDate(date) })}</p>
                : null
            })()}
            {/* Error recovery — explain plainly, preserve the user's message, offer a way forward (MUXS 8) */}
            {error && !isLoading && (
              <div className="flex gap-3 animate-fade-in">
                <TappyAvatar category={category} error />
                <div className="flex-1 min-w-0">
                  {isAgeGateMessage(error.message) ? (
                    // ── V3 User Data Foundation: the 18+ gate (main #251, re-applied by hand
                    // in the origin/main → V3 merge; V3 had rewritten this file) ──────────
                    //
                    // 🚨 THIS BRANCH IS WHAT THE EXISTING USER BASE ACTUALLY HITS.
                    //    The auth-callback redirect to /age-check only fires on a
                    //    LOGIN transition. Everyone already signed in when this
                    //    ships never passes through it — their first contact with
                    //    the gate is a 403 here. Without this branch they fall to
                    //    the generic "something went wrong, try again" message and
                    //    can retry forever, because retrying is not what fixes it.
                    //
                    // Message text comes from the server, which owns the wording
                    // for both states and knows which one applies; this side only
                    // decides where the button goes.
                    <div className="rounded-2xl bg-primary-50 dark:bg-primary-950/30 border border-primary-100 dark:border-primary-900/40 px-4 py-3 text-sm text-primary-800 dark:text-primary-200">
                      <p className="leading-relaxed font-medium">{serverErrorMessage(error.message) ?? t('age.ask.desc')}</p>
                      <button
                        type="button"
                        onClick={() => {
                          stashPendingChat() // keep the transcript across the age flow
                          // The same redirect every other gated surface uses.
                          redirectToAgeCheck()
                        }}
                        className="mt-2 inline-flex items-center gap-1.5 px-3 py-1.5 rounded-xl bg-interactive hover:bg-interactive-hover text-white text-xs font-medium transition-colors"
                      >
                        {t('age.submit')}
                      </button>
                    </div>
                  ) : /auth_required|Unauthorized/i.test(error.message || '') ? (
                    <div className="rounded-2xl bg-primary-50 dark:bg-primary-950/30 border border-primary-100 dark:border-primary-900/40 px-4 py-3 text-sm text-primary-800 dark:text-primary-200">
                      <p className="leading-relaxed">{t('chat.loginPrompt')}</p>
                      <button
                        type="button"
                        onClick={() => {
                          stashPendingChat() // keep the transcript across login
                          const rt = encodeURIComponent(window.location.pathname + window.location.search)
                          window.location.href = `/login?returnTo=${rt}`
                        }}
                        className="mt-2 inline-flex items-center gap-1.5 px-3 py-1.5 rounded-xl bg-interactive hover:bg-interactive-hover text-white text-xs font-medium transition-colors"
                      >
                        {t('chatui.signInContinue')}
                      </button>
                    </div>
                  ) : /anon_limit_reached/i.test(error.message || '') ? (
                    // Anonymous visitor used up their free questions → prompt login.
                    // Message text comes from the server (backend owns quota copy).
                    <div className="rounded-2xl bg-primary-50 dark:bg-primary-950/30 border border-primary-100 dark:border-primary-900/40 px-4 py-3 text-sm text-primary-800 dark:text-primary-200">
                      <p className="leading-relaxed font-medium">{serverErrorMessage(error.message) ?? t('chatui.trialUsedUp')}</p>
                      <p className="leading-relaxed mt-1 text-primary-600 dark:text-primary-400">{t('chatui.signInUnlock')}</p>
                      <button
                        type="button"
                        onClick={() => {
                          stashPendingChat() // keep the transcript across login
                          const rt = encodeURIComponent(window.location.pathname + window.location.search)
                          window.location.href = `/login?returnTo=${rt}`
                        }}
                        className="mt-2 inline-flex items-center gap-1.5 px-3 py-1.5 rounded-xl bg-interactive hover:bg-interactive-hover text-white text-xs font-medium transition-colors"
                      >
                        {t('chatui.signInContinue')}
                      </button>
                    </div>
                  ) : /free_limit_reached/i.test(error.message || '') ? (
                    // Message text comes from the server (backend owns quota copy).
                    <div className="rounded-2xl bg-amber-50 dark:bg-amber-950/30 border border-amber-200 dark:border-amber-800/40 px-4 py-3 text-sm text-amber-800 dark:text-amber-200">
                      <p className="leading-relaxed font-medium">{(serverErrorMessage(error.message) ?? 'Bạn đã dùng hết số tin nhắn miễn phí hôm nay. Hẹn gặp lại bạn vào ngày mai nhé!') + ' 🌅'}</p>
                    </div>
                  ) : (
                    <div className="rounded-2xl bg-red-50 dark:bg-red-950/30 border border-red-100 dark:border-red-900/40 px-4 py-3 text-sm text-red-700 dark:text-red-300">
                      <p className="leading-relaxed">Mình gặp trục trặc khi trả lời — tin nhắn của bạn vẫn được giữ nguyên. Bạn thử lại nhé?</p>
                      <button
                        type="button"
                        onClick={() => reload()}
                        className="mt-2 inline-flex items-center gap-1.5 px-3 py-1.5 rounded-xl bg-red-500 hover:bg-red-600 text-white text-xs font-medium transition-colors"
                      >
                        <RotateCcw size={13} /> Thử lại
                      </button>
                    </div>
                  )}
                </div>
              </div>
            )}
          </div>
        </div>
      </div>
      <ScrollJumpButtons
        scrollRef={scrollRef}
        answering={isLoading}
        onTop={() => { pinned.current = false; scrollRef.current?.scrollTo({ top: 0, behavior: 'smooth' }) }}
        onEnd={pin}
      />
      </div>
      {/* look flag: the bar and its chips are part of the conversation's one surface, no bar of their own and no line above them */}
      <div data-print-hide className={V206_LOOK ? 'flex-shrink-0 px-4 pb-4 pt-2' : 'flex-shrink-0 px-4 pb-4 pt-2 border-t border-gray-100 dark:border-gray-800 bg-white dark:bg-gray-950'}>
        {/* Emoji panel overlay — click outside to close */}
        {showEmojiPanel && (
          <div className="fixed inset-0 z-10" onClick={() => setShowEmojiPanel(false)} />
        )}
        {/* Action chips: hidden (owner 19/11: these six old-design shortcuts open flows of the old architecture; the person just types) */}
        {ACTION_CHIPS_VISIBLE && <div className="max-w-container-content mx-auto w-full flex gap-2 mb-2 overflow-x-auto scrollbar-none">
          {/* Not a scope: Tappy answers any topic. These two lead the bar so the place/trip tools below are not the whole story. */}
          <button
            type="button"
            disabled={isLoading}
            onClick={() => { posthog.capture('chat_message_sent', { input_method: 'advice_chip' }); setInput(t('chat.chipAdvicePrefill')) }}
            className="flex-shrink-0 inline-flex items-center gap-1.5 px-3 py-1.5 rounded-full text-xs font-medium bg-purple-50 dark:bg-purple-900/30 text-purple-600 dark:text-purple-400 border border-purple-200 dark:border-purple-800 hover:bg-purple-100 dark:hover:bg-purple-900/50 transition-all disabled:opacity-40"
          >
            {t('chat.chipAdvice')}
          </button>
          <button
            type="button"
            disabled={isLoading}
            onClick={() => { posthog.capture('chat_message_sent', { input_method: 'explain_chip' }); setInput(t('chat.chipExplainPrefill')) }}
            className="flex-shrink-0 inline-flex items-center gap-1.5 px-3 py-1.5 rounded-full text-xs font-medium bg-amber-50 dark:bg-amber-900/30 text-amber-700 dark:text-amber-400 border border-amber-200 dark:border-amber-800 hover:bg-amber-100 dark:hover:bg-amber-900/50 transition-all disabled:opacity-40"
          >
            {t('chat.chipExplain')}
          </button>
          <button
            type="button"
            onClick={handleNearbySearch}
            disabled={isLoading}
            className="flex-shrink-0 inline-flex items-center gap-1.5 px-3 py-1.5 rounded-full text-xs font-medium bg-primary-50 dark:bg-primary-900/30 text-primary-600 dark:text-primary-400 border border-primary-200 dark:border-primary-800 hover:bg-primary-100 dark:hover:bg-primary-900/50 transition-all disabled:opacity-40"
          >
            {t('chat.chipNearby')}
          </button>
          <button
            type="button"
            disabled={isLoading}
            onClick={() => { posthog.capture('chat_message_sent', { input_method: 'plan_chip' }); append({ role: 'user', content: t('chat.chipTonightPrompt') }) }}
            className="flex-shrink-0 inline-flex items-center gap-1.5 px-3 py-1.5 rounded-full text-xs font-medium bg-accent-50 dark:bg-accent-900/30 text-accent-600 dark:text-accent-400 border border-accent-200 dark:border-accent-800 hover:bg-accent-100 dark:hover:bg-accent-900/50 transition-all disabled:opacity-40"
          >
            {t('chat.chipTonight')}
          </button>
          <button
            type="button"
            disabled={isLoading}
            onClick={() => { posthog.capture('chat_message_sent', { input_method: 'plan_chip' }); setInput(t('chat.chipTripPrefill')) }}
            className="flex-shrink-0 inline-flex items-center gap-1.5 px-3 py-1.5 rounded-full text-xs font-medium bg-blue-50 dark:bg-blue-900/30 text-blue-600 dark:text-blue-400 border border-blue-200 dark:border-blue-800 hover:bg-blue-100 dark:hover:bg-blue-900/50 transition-all disabled:opacity-40"
          >
            {t('chat.chipTrip')}
          </button>
          <button
            type="button"
            disabled={isLoading}
            onClick={() => { posthog.capture('chat_message_sent', { input_method: 'price_watch_chip' }); setInput(t('chat.chipPriceWatchPrefill')) }}
            className="flex-shrink-0 inline-flex items-center gap-1.5 px-3 py-1.5 rounded-full text-xs font-medium bg-green-50 dark:bg-green-900/30 text-green-600 dark:text-green-400 border border-green-200 dark:border-green-800 hover:bg-green-100 dark:hover:bg-green-900/50 transition-all disabled:opacity-40"
          >
            {t('chat.chipPriceWatch')}
          </button>
        </div>}
        {/* Hidden file input */}
        <input
          ref={fileInputRef}
          type="file"
          accept={ATTACH_ACCEPT}
          multiple
          className="hidden"
          onChange={handleImageSelect}
        />
        <form id="chat-form" onSubmit={handleFormSubmit} className="max-w-container-content mx-auto w-full flex flex-col gap-2">
          {/* P4-15 — offline. The thread stays readable and whatever the user typed stays in the
              box; only sending is withheld, with a plain reason. No stack trace, no status code,
              and no auto-retry — the moment the connection returns the send button re-enables and
              the draft is still there. */}
          {!isOnline && (
            <div
              role="status"
              aria-live="polite"
              data-testid="offline-notice"
              className="self-start rounded-xl bg-gray-100 px-3 py-1.5 text-xs text-gray-600 dark:bg-gray-800 dark:text-gray-300"
            >
              {t('offline.composer')}
            </div>
          )}
          {/* ── Device context, visible and revocable (DD-011) ──────────────────
              The user's location was already being attached to every request, and the user could
              not see that anywhere. Silent context is a trust problem twice over: the person
              cannot tell why an answer came out the way it did, and cannot correct it without
              guessing. So the chip states what Tappy is using, and the × removes it from every
              subsequent request.
              This asks for nothing and grants nothing — the permission model is untouched; it only
              makes an existing input legible and refusable. */}
          {userLocation && (
            <div className="inline-flex items-center gap-1.5 self-start rounded-full border border-gray-200 bg-gray-50 px-3 py-1 text-xs text-gray-600 dark:border-gray-700 dark:bg-gray-800 dark:text-gray-300">
              <span aria-hidden="true">📍</span>
              <span data-testid="location-context">{userLocation.address || t('context.nearYou')}</span>
              <button
                type="button"
                onClick={() => {
                  setUserLocation(null)
                  try { localStorage.removeItem('tappy_location') } catch { /* private mode */ }
                }}
                aria-label={t('context.removeLocation')}
                data-testid="location-context-remove"
                className="ml-0.5 inline-flex h-6 w-6 items-center justify-center rounded-full hover:bg-gray-200 dark:hover:bg-gray-700"
              >
                <X size={11} />
              </button>
            </div>
          )}
          {/* PDF chosen: its name (no preview of a document's pages); a refused file says why */}
          {attached.length > 0 && (
            <div className="flex flex-wrap items-center gap-2 self-start ml-1" data-testid="attachment-tray">
              {attached.map((a, i) => a.previewUrl ? (
                <div key={`${a.file.name}-${i}`} className="relative inline-flex">
                  <img src={a.previewUrl} alt="Preview" className="h-20 w-20 rounded-xl object-cover border border-gray-200 dark:border-gray-700 shadow" />
                  <button type="button" onClick={() => removeAttachment(i)} className="absolute -top-1.5 -right-1.5 w-5 h-5 rounded-full bg-gray-800 dark:bg-gray-600 text-white flex items-center justify-center hover:bg-red-500 transition-colors" aria-label="Xóa ảnh">
                    <X size={10} />
                  </button>
                </div>
              ) : (
                <div key={`${a.file.name}-${i}`} className="inline-flex items-center gap-2 rounded-xl border border-gray-200 bg-gray-50 px-3 py-2 text-sm text-gray-700 dark:border-gray-700 dark:bg-gray-800 dark:text-gray-200" data-testid="pdf-attachment">
                  <span aria-hidden="true">{docIcon(a.file.type)}</span>
                  <span className="max-w-[220px] truncate">{a.file.name}</span>
                  <button type="button" onClick={() => removeAttachment(i)} className="ml-1 rounded-full p-0.5 hover:bg-gray-200 dark:hover:bg-gray-700" aria-label={t('attach.remove')}>
                    <X size={12} />
                  </button>
                </div>
              ))}
            </div>
          )}
          {attachError && <div role="status" className="self-start ml-1 text-xs text-red-600 dark:text-red-400">{attachError}</div>}
          {/* Voice status — user always knows the state (listening / auto-sending / error) */}
          {!isListening && pendingSend && (
            <button
              type="button"
              onClick={() => { cancelAutoSend(); inputRef.current?.focus() }}
              className="flex items-center gap-2 px-3 py-1.5 rounded-xl text-xs self-start max-w-full bg-orange-50 dark:bg-orange-900/20 text-[#FF9500] hover:bg-orange-100 dark:hover:bg-orange-900/30 transition-colors"
            >
              <span className="w-2 h-2 rounded-full bg-[#FF9500] animate-pulse flex-shrink-0" />
              <span>Đang gửi trong giây lát… chạm để sửa trước khi gửi.</span>
            </button>
          )}
          {!voiceOpen && !isListening && !pendingSend && voiceError && (
            <div role="status" aria-live="polite" className="flex items-center gap-2 px-3 py-1.5 rounded-xl text-xs self-start max-w-full bg-red-50 dark:bg-red-950/30 text-red-600 dark:text-red-400">
              <span>{voiceError}</span>
            </div>
          )}
          {/* 31/10: the mode in use, removable (01/11: Auto is the default and shows nothing) */}
          {chatMode !== 'auto' && (
            <div className="inline-flex items-center gap-1.5 self-start rounded-full border border-primary-500/40 bg-primary-500/10 px-3 py-1 text-xs font-medium text-primary-700 dark:text-primary-300" data-testid="chat-mode-chip">
              <span aria-hidden="true">{chatMode === 'web' ? '🌐' : chatMode === 'deep' ? '🔎' : chatMode === 'chat' ? '⚡' : '💡'}</span>
              <span>{t(`mode.${chatMode}`)}</span>
              <button type="button" onClick={() => setChatMode('auto')} className="ml-0.5 rounded-full p-0.5 hover:bg-primary-500/20" aria-label={t('mode.off')}>
                <X size={11} />
              </button>
            </div>
          )}
          {/* look flag (the owner's reference bar, 14/11): a round "+" on the left, ONE pill with the text and the picture / mic icons inside it, a round glowing send on the right */}
          <div className={V206_LOOK ? 'v206-composer flex gap-3 items-center' : 'flex gap-2 items-end'} data-v206-composer={V206_LOOK ? 'true' : undefined}>
          {/* 31/10: "+" - attach a picture or a PDF, or pick a mode (ChatGPT's composer menu) */}
          <div ref={plusWrapRef} className="relative flex-shrink-0">
            <button
              type="button"
              onClick={() => setPlusOpen(v => !v)}
              aria-expanded={plusOpen}
              aria-label={t('composer.plus')}
              className={cn('w-11 h-11 rounded-2xl flex items-center justify-center transition-all leading-none', plusOpen ? 'bg-primary-500/15 text-primary-600' : 'bg-gray-100 dark:bg-gray-800 text-content-secondary hover:bg-gray-200 dark:hover:bg-gray-700')}
            >
              {/* an icon, not the "+" character: the glyph sits off-centre inside its line box (owner: "not dead centre") */}
              <Plus size={22} strokeWidth={2.2} aria-hidden="true" />
            </button>
            {plusOpen && (
              <>
                <button type="button" aria-hidden="true" tabIndex={-1} className="fixed inset-0 z-10 cursor-default" onClick={() => setPlusOpen(false)} />
                <div role="menu" data-testid="composer-plus-menu" className="absolute bottom-14 left-0 z-20 w-72 rounded-2xl border border-gray-100 bg-white p-1.5 shadow-xl dark:border-gray-800 dark:bg-gray-900">
                  {([
                    { key: 'attach', icon: '📎', label: t('composer.attach'), hint: t('composer.attachHint'), on: false, act: () => fileInputRef.current?.click() },
                    // 01/11 (owner): people just type - Auto picks a quick answer, a web lookup or thinking by itself, so the menu keeps
                    // only attaching and Deep Research.
                    { key: 'deep', icon: '🔎', label: t('mode.deep'), hint: t('mode.deepHint'), on: chatMode === 'deep', act: () => setChatMode(m => (m === 'deep' ? 'auto' : 'deep')) },
                  ] as const).filter(item => item.key !== 'deep' || deepOffered).map(item => (
                    <button
                      key={item.key}
                      type="button"
                      role="menuitem"
                      data-testid={`composer-${item.key}`}
                      onClick={() => { item.act(); setPlusOpen(false) }}
                      className={cn('flex w-full items-start gap-3 rounded-xl px-3 py-2 text-left hover:bg-gray-100 dark:hover:bg-gray-800', item.on && 'bg-primary-500/10')}
                    >
                      <span aria-hidden="true" className="text-lg leading-6">{item.icon}</span>
                      <span className="min-w-0">
                        <span className="block text-sm font-medium text-gray-900 dark:text-gray-100">{item.label}{item.on ? ' ✓' : ''}</span>
                        <span className="block text-xs text-gray-500 dark:text-gray-400">{item.hint}</span>
                      </span>
                    </button>
                  ))}
                </div>
              </>
            )}
          </div>
          <div className={V206_LOOK ? 'v206-pill' : 'contents'}>
          <textarea
              ref={inputRef}
              value={input}
              onChange={(e) => {
                if (voiceError) setVoiceError(null)
                if (pendingSend) cancelAutoSend()
                handleInputChange(e)
                fitComposer(e.target)
                composerFitted.current = e.target.value
              }}
              onKeyDown={handleKeyDown}
              onPaste={onComposerPaste}
              placeholder={imageFile ? t('chat.inputImagePlaceholder') : t('chat.inputPlaceholder')}
              disabled={isLoading}
              rows={1}
              className="flex-1 bg-gray-100 dark:bg-gray-800 rounded-2xl px-4 py-3 text-sm text-gray-900 dark:text-gray-100 placeholder-gray-400 focus:outline-none focus:ring-2 focus:ring-primary-500/50 resize-none transition-all overflow-hidden"
              data-v206-input={V206_LOOK ? 'true' : undefined}
            />
          {/* Camera button hidden for MVP */}
          {/* Nút emoji */}
          <div className="relative flex-shrink-0">
            <button
              type="button"
              onClick={() => { if (!showEmojiPanel) posthog.capture('emoji_panel_opened'); setShowEmojiPanel(v => !v) }}
              className={cn(
                'w-11 h-11 rounded-2xl flex items-center justify-center transition-all',
                showEmojiPanel
                  ? 'bg-accent-100 dark:bg-accent-900/30 text-accent-500'
                  : 'bg-gray-100 dark:bg-gray-800 text-content-secondary hover:bg-accent-50 dark:hover:bg-accent-900/20 hover:text-accent-500'
              )}
              aria-label={t('chat.a11y.pickEmoji')}
            >
              <Smile size={20} />
            </button>
            {/* Emoji panel */}
            {showEmojiPanel && (
              <div className="absolute bottom-14 right-0 z-20 w-64 rounded-2xl bg-white dark:bg-gray-900 border border-gray-100 dark:border-gray-800 shadow-xl shadow-gray-200/60 dark:shadow-black/40 p-3">
                <p className="text-xs font-semibold text-gray-400 dark:text-gray-500 uppercase tracking-wide mb-2 px-0.5">Chọn biểu cảm</p>
                <div className="grid grid-cols-6 gap-1">
                  {EMOJIS.map((emoji) => (
                    <button
                      key={emoji}
                      type="button"
                      onClick={() => insertEmoji(emoji)}
                      className="w-9 h-9 flex items-center justify-center text-xl rounded-xl hover:bg-gray-100 dark:hover:bg-gray-800 transition-colors active:scale-90"
                    >
                      {emoji}
                    </button>
                  ))}
                </div>
              </div>
            )}
          </div>
          {/* look flag: the picture icon inside the pill (the same file picker as the "+" menu's attach) */}
          {V206_LOOK && (
            <button type="button" onClick={() => fileInputRef.current?.click()} disabled={isLoading} aria-label={t('composer.attach')} data-testid="composer-image" className="v206-pill-icon">
              <ImageIcon size={18} />
            </button>
          )}
          {/* Nút microphone màu cam #FF9500 — hidden when the user switched the microphone off in Settings */}
          {micAllowed && <button
            type="button"
            onClick={isListening ? stopVoice : startVoice}
            disabled={isLoading}
            aria-label={isListening ? 'Dừng nghe' : 'Nói để nhập văn bản'}
            aria-pressed={isListening}
            title={isListening ? 'Đang nghe — bấm để dừng' : 'Nói để nhập'}
            className={cn(
              'w-11 h-11 rounded-2xl flex items-center justify-center transition-all flex-shrink-0 disabled:opacity-40',
              isListening
                ? 'bg-[#FF9500] animate-pulse shadow-lg shadow-orange-300/50'
                : 'bg-gray-100 dark:bg-gray-800 hover:bg-orange-50 dark:hover:bg-orange-900/20'
            )}
          >
            {/* Listening = white mic on a pulsing orange button (clearly "recording,
               tap to stop"). Previously used MicOff (a slashed mic), which reads as
               "mic disabled" and confused users about the on/off state. */}
            <Mic size={18} className={isListening ? 'text-white' : 'text-[#FF9500]'} />
          </button>}
          </div>
          {isLoading ? (
            <button type="button" onClick={() => stop()} aria-label="Dừng trả lời" className="w-11 h-11 rounded-2xl bg-gray-200 dark:bg-gray-700 hover:bg-gray-300 dark:hover:bg-gray-600 flex items-center justify-center transition-all flex-shrink-0">
              <Square size={15} className="text-gray-700 dark:text-gray-200 fill-current" />
            </button>
          ) : (
            <button type="submit" disabled={(!input.trim() && !imageFile) || !isOnline} aria-label={t('chat.send')} className="w-11 h-11 rounded-2xl bg-interactive hover:bg-interactive-hover disabled:opacity-40 disabled:cursor-not-allowed flex items-center justify-center transition-all flex-shrink-0">
              <Send size={18} className="text-white" />
            </button>
          )}
          </div>
        </form>
        <AiDisclaimer className="mt-1.5" />
      </div>
      {entityPanel && <EntityPanel entity={entityPanel} onClose={() => setEntityPanel(null)} />}
      {WORKSPACE_V206 && <V206DrawerHost />}
      {/* 15/11 (owner): a tap on an ordinary link of an answer reads it beside the chat, for every answer */}
      {WORKSPACE_V206 && <ReaderLinkInterceptor />}
      {/* Image zoom lightbox — opens on click for any place photo or uploaded attachment */}
      {zoomedImage && (
        <div
          className="fixed inset-0 z-[60] flex items-center justify-center bg-black/80 backdrop-blur-sm animate-fade-in"
          onClick={() => setZoomedImage(null)}
        >
          <button
            type="button"
            onClick={() => setZoomedImage(null)}
            className="absolute top-4 right-4 w-10 h-10 rounded-full bg-white/10 hover:bg-white/20 flex items-center justify-center text-white transition-colors"
            aria-label="Đóng"
          >
            <X size={22} />
          </button>
          <img
            src={zoomedImage}
            alt="Ảnh phóng to"
            className="max-w-[92vw] max-h-[85vh] object-contain rounded-lg shadow-2xl"
            onClick={(e) => e.stopPropagation()}
          />
        </div>
      )}
    </div>
  )
}
