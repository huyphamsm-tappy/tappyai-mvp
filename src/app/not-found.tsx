'use client'

import Link from 'next/link'
import { Home } from 'lucide-react'
import { useTranslation } from '@/lib/i18n/useTranslation'

// Words come from the dictionary so the 404 follows the app language (owner 14/12/2026: English readers saw Vietnamese here).
export default function NotFound() {
  const { t } = useTranslation()
  return (
    <div className="min-h-dvh bg-gray-50 dark:bg-gray-950 flex items-center justify-center px-4">
      <div className="max-w-sm w-full text-center">
        <span className="text-5xl">🔍</span>
        <h2 className="mt-4 text-lg font-bold text-gray-900 dark:text-white">
          {t('notFound.title')}
        </h2>
        <p className="mt-1.5 text-sm text-content-secondary">
          {t('notFound.body')}
        </p>
        <Link
          href="/"
          className="mt-6 inline-flex items-center gap-2 px-5 py-3 min-h-[48px] rounded-xl bg-interactive hover:bg-interactive-hover text-white text-sm font-medium transition-all"
        >
          <Home size={16} /> {t('notFound.home')}
        </Link>
      </div>
    </div>
  )
}
