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
export function nextJan1(): string {
  const now = new Date()
  const year = now.getMonth() === 0 && now.getDate() === 1 ? now.getFullYear() : now.getFullYear() + 1
  return `${year}-01-01`
}

export function formatDate(iso: string): string {
  return parseISODate(iso).toLocaleDateString(undefined, {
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
