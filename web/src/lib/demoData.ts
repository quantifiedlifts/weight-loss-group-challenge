/**
 * Example data for the public demo group. These are NOT real people and
 * NOT live groups (Supabase has 0 groups) — the numbers come from the
 * group-challenge-sites playbook. Shown on the landing page and in the
 * demo group visitors can click through without an account.
 */

export type DemoMember = {
  rank: number
  name: string
  thisWeek: string
  overall: string
  back: string
  note: string
}

export const DEMO_MEMBERS: DemoMember[] = [
  {
    rank: 1,
    name: 'Alex R.',
    thisWeek: '−0.71%',
    overall: '−7.55%',
    back: '—',
    note: 'Leader',
  },
  {
    rank: 2,
    name: 'Sam K.',
    thisWeek: '−0.95%',
    overall: '−6.86%',
    back: '1.7 lbs back',
    note: 'Buddy target',
  },
  {
    rank: 3,
    name: 'You',
    thisWeek: '—',
    overall: '−5.90%',
    back: '0.96% back',
    note: 'Most consistent this week',
  },
]

/** CSV of the demo board — the same columns a real leaderboard exports. */
export function buildDemoCsv(): string {
  const header = 'Rank,Member,This week,Overall,Lbs back'
  const rows = DEMO_MEMBERS.map(
    (m) => `${m.rank},${m.name},${m.thisWeek},${m.overall},${m.back}`,
  )
  return [header, ...rows].join('\n')
}

export function downloadDemoCsv() {
  const blob = new Blob([buildDemoCsv()], { type: 'text/csv' })
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = 'weight-loss-group-challenge-leaderboard.csv'
  a.click()
  URL.revokeObjectURL(url)
}
