/** Date helpers for group schedules. All dates are plain YYYY-MM-DD. */

export function toISODate(d: Date): string {
  const y = d.getFullYear()
  const m = String(d.getMonth() + 1).padStart(2, '0')
  const day = String(d.getDate()).padStart(2, '0')
  return `${y}-${m}-${day}`
}

export function parseISODate(s: string): Date {
  const [y, m, d] = s.split('-').map(Number)
  return new Date(y, m - 1, d)
}

export function addDays(iso: string, days: number): string {
  const d = parseISODate(iso)
  d.setDate(d.getDate() + days)
  return toISODate(d)
}

/** Next Jan 1 after today (Jan 1 of next year, unless today is Jan 1). */
/** Default start for a new competition: Jan 2 of next year. */
export function nextJan2(): string {
  const now = new Date()
  const year = now.getMonth() === 0 && now.getDate() <= 2 ? now.getFullYear() : now.getFullYear() + 1
  return `${year}-01-02`
}

export function formatDate(iso: string): string {
  // Pinned to en-US so the web shows "Jan 2, 2027" like Android does,
  // whatever the browser locale is (was: locale-dependent "2 Jan 2027").
  return parseISODate(iso).toLocaleDateString('en-US', {
    year: 'numeric',
    month: 'short',
    day: 'numeric',
  })
}

export function cadenceDays(cadence: string): number {
  switch (cadence) {
    case 'daily':
      return 1
    case 'weekly':
      return 7
    case 'biweekly':
      return 14
    case 'monthly':
      return 30
    default:
      return 7
  }
}

/**
 * End of the current weigh-in period for a group: the last day of the
 * cadence period that contains today. Before the start date, the first
 * period's end. After the end date, the group's end date.
 */
export function nextWeighInDue(startDate: string, endDate: string, cadence: string): string {
  const step = cadenceDays(cadence)
  const today = toISODate(new Date())
  if (today < startDate) return addDays(startDate, step - 1)
  if (today > endDate) return endDate
  let periodStart = startDate
  while (addDays(periodStart, step) <= today) {
    periodStart = addDays(periodStart, step)
  }
  const due = addDays(periodStart, step - 1)
  return due > endDate ? endDate : due
}

/**
 * First day of the cadence period that contains today. Before the start
 * date, the start date itself (the first period). The unique constraint
 * (group_id, user_id, period_start) on weigh_ins makes this the one
 * weigh-in per period.
 */
export function currentPeriodStart(startDate: string, cadence: string): string {
  const step = cadenceDays(cadence)
  const today = toISODate(new Date())
  if (today <= startDate) return startDate
  let periodStart = startDate
  while (addDays(periodStart, step) <= today) {
    periodStart = addDays(periodStart, step)
  }
  return periodStart
}

/** 1-based number of the cadence period that contains today. */
export function periodNumber(startDate: string, cadence: string): number {
  const step = cadenceDays(cadence)
  const today = toISODate(new Date())
  if (today <= startDate) return 1
  const diffDays = Math.floor(
    (parseISODate(today).getTime() - parseISODate(startDate).getTime()) / 86400000,
  )
  return Math.floor(diffDays / step) + 1
}

/** Human label for the current period, e.g. "Week 3". */
export function periodLabel(startDate: string, cadence: string): string {
  const n = periodNumber(startDate, cadence)
  switch (cadence) {
    case 'daily':
      return `Day ${n}`
    case 'weekly':
      return `Week ${n}`
    case 'monthly':
      return `Month ${n}`
    default:
      return `Period ${n}`
  }
}
