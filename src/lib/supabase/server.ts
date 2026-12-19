import { createServerClient } from '@supabase/ssr'
import { cookies, type UnsafeUnwrappedCookies } from 'next/headers';

export function createClient() {
  // Next 15 still allows reading cookies() synchronously (deprecated, removed in Next 16). `createClient()` is called from ~120 places as a plain function, so making it async is its own change:
  // TODO(next16): make createClient async and `await` it everywhere, then drop this cast.
  const cookieStore = (/* @next-codemod-ignore sync cookies() kept on purpose until createClient() is made async (Next 16 task) */
  cookies() as unknown as UnsafeUnwrappedCookies)
  return createServerClient(
    process.env.NEXT_PUBLIC_SUPABASE_URL!,
    process.env.NEXT_PUBLIC_SUPABASE_ANON_KEY!,
    {
      cookies: {
        getAll() {
          return cookieStore.getAll()
        },
        setAll(cookiesToSet: { name: string; value: string; options?: Record<string, unknown> }[]) {
          try {
            cookiesToSet.forEach(({ name, value, options }) =>
              cookieStore.set(name, value, options as Parameters<typeof cookieStore.set>[2])
            )
          } catch {
            // Server Component
          }
        },
      },
    }
  )
}
