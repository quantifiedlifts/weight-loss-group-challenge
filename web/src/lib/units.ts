/** Unit conversion + elapsed-time formatting. DB stores kg; display converts at the edge. */

import type { UnitPref } from './types'
import { formatDate } from './dates'

export const LB_PER_KG = 2.20462
export const KG_PER_LB = 0.45359237

export function kgToDisplay(kg: number, unitPref: UnitPref): number {
  return unitPref === 'kg' ? kg : kg * LB_PER_KG
}

export function displayToKg(value: number, unitPref: UnitPref): number {
  return unitPref === 'kg' ? value : value * KG_PER_LB
}

export function formatWeight(kg: number, unitPref: UnitPref): string {
  return `${kgToDisplay(kg, unitPref).toFixed(1)} ${unitPref}`
}

export function formatMoney(cents: number): string {
  return `$${(cents / 100).toFixed(2)}`
}

/** Elapsed time since an ISO timestamp, ticking form: "14h 22m 05s" or "22m 10s". */
export function formatElapsed(startIso: string, nowMs: number = Date.now()): string {
  const secs = Math.max(0, Math.floor((nowMs - new Date(startIso).getTime()) / 1000))
  const h = Math.floor(secs / 3600)
  const m = Math.floor((secs % 3600) / 60)
  const s = secs % 60
  const mm = String(m).padStart(2, '0')
  const ss = String(s).padStart(2, '0')
  if (h > 0) return `${h}h ${mm}m ${ss}s`
  return `${m}m ${ss}s`
}

/** Short elapsed form for badges: "14h 22m" or "45m". */
export function formatElapsedShort(startIso: string, nowMs: number = Date.now()): string {
  const secs = Math.max(0, Math.floor((nowMs - new Date(startIso).getTime()) / 1000))
  const h = Math.floor(secs / 3600)
  const m = Math.floor((secs % 3600) / 60)
  if (h > 0) return `${h}h ${m}m`
  if (m > 0) return `${m}m`
  return `${secs}s`
}

/** "2h ago", "5m ago", "just now", or a date for older timestamps. */
export function timeAgo(iso: string): string {
  const diffMs = Date.now() - new Date(iso).getTime()
  if (diffMs < 0) return 'just now'
  const mins = Math.floor(diffMs / 60000)
  if (mins < 1) return 'just now'
  if (mins < 60) return `${mins}m ago`
  const hours = Math.floor(mins / 60)
  if (hours < 24) return `${hours}h ago`
  const days = Math.floor(hours / 24)
  if (days < 7) return `${days}d ago`
  return formatDate(iso.slice(0, 10))
}

/** A check-in counts as "live" if it happened within the last 4 hours (plan §5). */
export const LIVE_CHECK_IN_MS = 4 * 60 * 60 * 1000

export function isLiveCheckIn(checkedInAt: string | null): boolean {
  if (!checkedInAt) return false
  return Date.now() - new Date(checkedInAt).getTime() <= LIVE_CHECK_IN_MS
}
