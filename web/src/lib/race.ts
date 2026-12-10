/** Shared race math for the leaderboard (v1.0.25): lbs-back, buddy gaps,
 * and weekly result cards. Pure functions — the same formulas are
 * mirrored in Android Race.kt; keep them in sync. */

import type { LeaderboardEntry } from './types'
import { LB_PER_KG } from './units'
import type { UnitPref } from './types'

export function sortLeaderboard(
  entries: LeaderboardEntry[],
  metric: string,
): LeaderboardEntry[] {
  return [...entries].sort((a, b) => {
    const av = metric === 'percent' ? a.percent_lost : a.lost_kg
    const bv = metric === 'percent' ? b.percent_lost : b.lost_kg
    if (av == null && bv == null) return 0
    if (av == null) return 1
    if (bv == null) return -1
    return bv - av
  })
}

function hasWeighIn(e: LeaderboardEntry): boolean {
  return e.percent_lost != null || e.lost_kg != null
}

export function leaderEntry(sorted: LeaderboardEntry[]): LeaderboardEntry | null {
  return sorted.find(hasWeighIn) ?? null
}

/**
 * Kg this member still needs to lose to match the leader's loss.
 * Percent board: match the leader's % lost from your own start weight.
 * Lbs board: match the leader's total lbs lost.
 * Returns null for the leader (they lead) and for members with no
 * weigh-in. Never negative — a member ahead of the leader's pace is
 * the leader.
 */
export function lbsBackKg(
  entry: LeaderboardEntry,
  leader: LeaderboardEntry | null,
  metric: string,
): number | null {
  if (!leader || !hasWeighIn(entry) || entry.user_id === leader.user_id) return null
  if (entry.start_weight_kg == null || entry.latest_weight_kg == null) return null
  let targetKg: number
  if (metric === 'percent') {
    if (leader.percent_lost == null) return null
    targetKg = entry.start_weight_kg * (1 - leader.percent_lost / 100)
  } else {
    if (leader.lost_kg == null) return null
    targetKg = entry.start_weight_kg - leader.lost_kg
  }
  return Math.max(0, entry.latest_weight_kg - targetKg)
}

export function formatLbsBack(
  entry: LeaderboardEntry,
  leader: LeaderboardEntry | null,
  metric: string,
  unitPref: UnitPref,
): string | null {
  if (!hasWeighIn(entry)) return null
  if (leader && entry.user_id === leader.user_id) return 'Leading'
  const backKg = lbsBackKg(entry, leader, metric)
  if (backKg == null) return null
  const back = backKg * (unitPref === 'kg' ? 1 : LB_PER_KG)
  return `${back.toFixed(1)} ${unitPref} back`
}

/**
 * Kg the viewer must lose for their loss to TIE the person ahead.
 * Percent board: viewer must reach the ahead person's % lost.
 * Lbs board: viewer must reach the ahead person's total lost.
 * Returns null when either has no weigh-in.
 */
export function tieKg(
  viewer: LeaderboardEntry,
  ahead: LeaderboardEntry,
  metric: string,
): number | null {
  if (!hasWeighIn(viewer) || !hasWeighIn(ahead)) return null
  if (metric === 'percent') {
    if (
      viewer.start_weight_kg == null ||
      viewer.latest_weight_kg == null ||
      ahead.percent_lost == null
    ) {
      return null
    }
    const targetKg = viewer.start_weight_kg * (1 - ahead.percent_lost / 100)
    return Math.max(0, viewer.latest_weight_kg - targetKg)
  }
  if (viewer.lost_kg == null || ahead.lost_kg == null) return null
  return Math.max(0, ahead.lost_kg - viewer.lost_kg)
}

/** One line of buddy text for the viewer, or null when there is nobody to chase. */
export function buddyText(
  entries: LeaderboardEntry[],
  userId: string,
  metric: string,
  unitPref: UnitPref,
): string | null {
  const sorted = sortLeaderboard(entries, metric).filter(hasWeighIn)
  if (sorted.length < 2) return null
  const viewerIdx = sorted.findIndex((e) => e.user_id === userId)
  if (viewerIdx === -1) return 'Log a weigh-in to see who you’re chasing.'
  const step = unitPref === 'kg' ? 0.1 : 0.1
  const fmt = (kg: number) => (kg * (unitPref === 'kg' ? 1 : LB_PER_KG)).toFixed(1)
  if (viewerIdx === 0) {
    // Viewer leads — name the chaser and their gap to tying the viewer.
    const chaser = sorted[1]
    const gapKg = tieKg(chaser, sorted[0], metric)
    if (gapKg == null) return 'You’re leading the group.'
    return `You’re leading the group — ${chaser.display_name} is ${fmt(gapKg)} ${unitPref} behind you.`
  }
  const ahead = sorted[viewerIdx - 1]
  const gapKg = tieKg(sorted[viewerIdx], ahead, metric)
  if (gapKg == null) return null
  const gap = fmt(gapKg)
  const pass = (parseFloat(gap) + step).toFixed(1)
  return `${gap} ${unitPref} behind ${ahead.display_name} — lose ${pass} ${unitPref} to pass ${ahead.display_name}.`
}

// ---- Weekly result cards -------------------------------------------------

export interface WeekWeighIn {
  user_id: string
  weighed_on: string
  weight_kg: number
  recorded_at: string
  display_name: string | null
}

export interface WeekResult {
  week: number
  /** Timestamp the card sorts by in the feed: last weigh-in of the week. */
  at: string
  current: boolean
  biggestLine: string | null
  lines: string[]
}

function dayNumber(isoDate: string): number {
  return Math.floor(new Date(`${isoDate}T00:00:00Z`).getTime() / 86400000)
}

/**
 * Weekly result cards, computed from profile weigh-ins — no new tables.
 * Week N is the 7-day block starting at the group start date. A member's
 * weekly change is (last weigh-in of the week − baseline) / baseline,
 * where the baseline is their latest weigh-in before the week (or their
 * first weigh-in of the week, when they have two or more in it). Only
 * weeks with at least one computable change produce a card; "biggest
 * loser" is named only when someone actually lost weight that week.
 */
export function computeWeekResults(
  weighIns: WeekWeighIn[],
  startDate: string,
  unitPref: UnitPref,
): WeekResult[] {
  if (weighIns.length === 0) return []
  // Oldest first — the caller queries asc, but sort here so the math
  // never depends on caller order.
  const sorted = [...weighIns].sort((a, b) => a.weighed_on.localeCompare(b.weighed_on))
  const startDay = dayNumber(startDate)
  const todayDay = dayNumber(new Date().toISOString().slice(0, 10))
  const byUser = new Map<string, WeekWeighIn[]>()
  for (const w of sorted) {
    const list = byUser.get(w.user_id) ?? []
    list.push(w)
    byUser.set(w.user_id, list)
  }
  // Each member's list is now in weighed_on order.
  const weeks = new Map<number, WeekWeighIn[]>()
  for (const w of sorted) {
    const n = Math.floor((dayNumber(w.weighed_on) - startDay) / 7) + 1
    if (n < 1) continue
    const list = weeks.get(n) ?? []
    list.push(w)
    weeks.set(n, list)
  }
  const results: WeekResult[] = []
  for (const [n, rows] of [...weeks.entries()].sort((a, b) => a[0] - b[0])) {
    const weekStartDay = startDay + (n - 1) * 7
    const weekEndDay = weekStartDay + 6
    const lines: { name: string; pct: number; changeKg: number }[] = []
    let lastAt = ''
    for (const w of rows) {
      if (w.recorded_at > lastAt) lastAt = w.recorded_at
    }
    for (const list of byUser.values()) {
      const inWeek = list.filter((w) => {
        const d = dayNumber(w.weighed_on)
        return d >= weekStartDay && d <= weekEndDay
      })
      if (inWeek.length === 0) continue
      const before = list.filter((w) => dayNumber(w.weighed_on) < weekStartDay)
      const baseline = before.length > 0 ? before[before.length - 1] : inWeek.length >= 2 ? inWeek[0] : null
      if (baseline == null) continue
      const end = inWeek[inWeek.length - 1]
      const pct = ((end.weight_kg - baseline.weight_kg) / baseline.weight_kg) * 100
      const name = inWeek[0].display_name ?? 'Member'
      lines.push({ name, pct, changeKg: end.weight_kg - baseline.weight_kg })
    }
    if (lines.length === 0) continue
    const losers = lines.filter((l) => l.pct < 0)
    const biggest = losers.length > 0 ? losers.reduce((a, b) => (b.pct < a.pct ? b : a)) : null
    const fmtChange = (kg: number) => {
      const v = kg * (unitPref === 'kg' ? 1 : LB_PER_KG)
      const sign = v > 0 ? '+' : v < 0 ? '−' : ''
      return `${sign}${Math.abs(v).toFixed(1)} ${unitPref}`
    }
    const fmtPct = (pct: number) => {
      const sign = pct > 0 ? '+' : pct < 0 ? '−' : ''
      return `${sign}${Math.abs(pct).toFixed(1)}%`
    }
    results.push({
      week: n,
      at: lastAt || `${rows[rows.length - 1].weighed_on}T12:00:00`,
      current: todayDay >= weekStartDay && todayDay <= weekEndDay,
      biggestLine:
        biggest != null
          ? `Biggest loser: ${biggest.name}, ${fmtPct(biggest.pct)} this week`
          : null,
      lines: lines.map((l) => `${l.name} ${fmtPct(l.pct)} (${fmtChange(l.changeKg)})`),
    })
  }
  return results
}
