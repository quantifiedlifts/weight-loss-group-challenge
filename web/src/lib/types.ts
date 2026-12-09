/** DB row types — exact contract from supabase/migrations/001_schema.sql. */

export type Cadence = 'daily' | 'weekly' | 'biweekly' | 'monthly'
export type RankingMetric = 'percent' | 'lbs'
export type GroupStatus = 'upcoming' | 'active' | 'finished'

export interface Group {
  id: string
  name: string
  admin_id: string
  invite_code: string
  status: GroupStatus
  start_date: string // date
  end_date: string // date
  cadence: Cadence
  ranking_metric: RankingMetric
  buy_in_cents: number
  group_chat_link: string
  pot_account_note: string
  referral_link: string
  winner_id: string | null
  created_at: string
}

export interface GroupMember {
  group_id: string
  user_id: string
  joined_at: string
  profiles: { display_name: string } | null
}

/** One row of the leaderboard_entries view (003_views.sql). */
export interface LeaderboardEntry {
  group_id: string
  user_id: string
  display_name: string
  rank_percent: number | null
  rank_lbs: number | null
  percent_lost: number | null
  lost_kg: number | null
}

export const CADENCE_LABELS: Record<Cadence, string> = {
  daily: 'Daily',
  weekly: 'Weekly',
  biweekly: 'Bi-weekly',
  monthly: 'Monthly',
}

export const RANKING_LABELS: Record<RankingMetric, string> = {
  percent: '% lost',
  lbs: 'lbs lost',
}
