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
 */
export const supabase: SupabaseClient | null = isSupabaseConfigured
  ? createClient(url as string, anonKey as string)
  : null
