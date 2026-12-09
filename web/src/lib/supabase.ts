import { createClient, type SupabaseClient } from '@supabase/supabase-js'

const url = import.meta.env.VITE_SUPABASE_URL as string | undefined
const anonKey = import.meta.env.VITE_SUPABASE_ANON_KEY as string | undefined

function looksLikePlaceholder(value: string | undefined): boolean {
  if (!value) return true
  return (
    value.includes('YOUR-') ||
    value.includes('YOUR_') ||
    value.includes('placeholder') ||
    value.includes('example')
  )
}

/** True only when real Supabase credentials are present in .env. */
export const isSupabaseConfigured =
  !!url && !!anonKey && !looksLikePlaceholder(url) && !looksLikePlaceholder(anonKey)

/**
 * Null until a real Supabase project is wired up (see .env.example).
 * Callers must check isSupabaseConfigured / supabase before use so the
 * app shows a "not configured" state instead of crashing.
 *
 * flowType 'pkce': reset/confirm links come back as ?code=, and the client
 * stores the verifier when it requests the email. The default implicit
 * client REJECTS a ?code= callback outright ("Not a valid implicit grant
 * flow url"), which is why reset links silently dropped users on the
 * landing page. detectSessionInUrl is off: App handles the callback
 * itself (code exchange AND #access_token links) so neither flow can
 * silently fail.
 */
export const supabase: SupabaseClient | null = isSupabaseConfigured
  ? createClient(url as string, anonKey as string, {
      auth: { flowType: 'pkce', detectSessionInUrl: false },
    })
  : null
