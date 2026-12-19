'use client'

import { Globe } from 'lucide-react'
import { useTranslation } from '@/lib/i18n/useTranslation'

// The language control, moved out of Settings into the header beside the account chip. Same
// behaviour as Settings' LanguageSwitcher: flip the UI at once (localStorage-backed), then persist
// to the profile fire-and-forget so the choice follows the person across devices.
export default function HeaderLanguageToggle() {
  const { t, locale, setLocale } = useTranslation()
  const next = locale === 'vi' ? 'en' : 'vi'

  const change = () => {
    setLocale(next)
    fetch('/api/profile', {
      method: 'PATCH',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ language: next }),
    }).catch(() => {})
  }

  return (
    <button
      type="button"
      onClick={change}
      aria-label={t('settings.language')}
      title={t('settings.language')}
      className="flex h-9 items-center justify-center gap-1 rounded-lg px-2 text-[11.5px] font-semibold transition-colors"
      style={{ background: 'var(--v3-panel-elevated)', color: 'var(--v3-fg-secondary)' }}
    >
      <Globe size={15} aria-hidden="true" />
      {locale.toUpperCase()}
    </button>
  )
}
