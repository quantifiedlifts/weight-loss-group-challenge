/** DB row types — exact contract from supabase/migrations/001–006. */

export type Cadence = 'daily' | 'weekly' | 'biweekly' | 'monthly'
export type RankingMetric = 'percent' | 'lbs'
export type GroupStatus = 'upcoming' | 'active' | 'finished' | 'closed'
export type GroupKind = 'competition' | 'support'
export type UnitPref = 'lbs' | 'kg'
export type CheckInActivity =
  | 'gym'
  | 'walk'
  | 'run'
  | 'swim'
  | 'bike'
  | 'hike'
  | 'yoga'
  | 'custom'

export interface Group {
  id: string
  name: string
  admin_id: string
  invite_code: string
  invite_token: string
  kind: GroupKind
  status: GroupStatus
  start_date: string // date
  end_date: string | null // date, null for support groups (no end date)
  cadence: Cadence
  ranking_metric: RankingMetric
  buy_in_cents: number
  group_chat_link: string
  pot_account_note: string
  referral_link: string
  avatar_url: string | null
  winner_id: string | null
  created_at: string
}

export interface GroupMember {
  group_id: string
  user_id: string
  joined_at: string
  profiles: { display_name: string; avatar_url: string | null } | null
}

export interface Profile {
  id: string
  display_name: string
  avatar_url: string | null
  height_cm: number | null
  goal_weight_kg: number | null
  unit_pref: UnitPref
  follow_code: string | null
  /** GLP-1 / fat-loss peptide label (011). NULL = not on one. Label only — never a dose. */
  glp1_medication: string | null
  created_at: string
}

/** GLP-1 / fat-loss peptide options (011). Stored value is the label. */
export const GLP1_OPTIONS = [
  'Ozempic',
  'Wegovy',
  'Mounjaro',
  'Zepbound',
  'Rybelsus',
  'Other GLP-1',
  'Other fat-loss peptide',
] as const

/** One follow row (008): accept-first — pending until the followed
 * person accepts. */
export interface Follow {
  id: string
  follower_id: string
  following_id: string
  status: 'pending' | 'accepted'
  created_at: string
}

/** One row of the leaderboard_entries view (003_views.sql, 006_avatar.sql). */
export interface LeaderboardEntry {
  group_id: string
  user_id: string
  display_name: string
  avatar_url: string | null
  glp1_medication: string | null
  start_weight_kg: number | null
  latest_weight_kg: number | null
  lost_kg: number | null
  percent_lost: number | null
  goal_percent: number | null
  progress_to_goal: number | null
  first_weigh_in_at: string | null
  latest_recorded_at: string | null
  rank_percent: number | null
  rank_lbs: number | null
}

/** One row of the member_status view (003_views.sql). */
export interface MemberStatus {
  group_id: string
  user_id: string
  last_check_in_activity: CheckInActivity | null
  last_check_in_at: string | null
  fasting_since: string | null
  last_check_in_custom_label: string | null
}

export interface WeighIn {
  id: string
  group_id: string
  user_id: string
  period_start: string // date
  weight_kg: number
  recorded_at: string
  profiles?: { display_name: string } | null
}

export interface Measurement {
  id: string
  group_id: string
  user_id: string
  recorded_at: string
  waist_cm: number | null
  chest_cm: number | null
  hips_cm: number | null
  arm_cm: number | null
  thigh_cm: number | null
  neck_cm: number | null
}

export interface CheckIn {
  id: string
  group_id: string
  user_id: string
  activity: CheckInActivity
  gym_name: string | null
  checked_in_at: string
  profiles?: { display_name: string } | null
}

/** One profile check-in (007): lives on the profile, shows in every group. */
export interface ProfileCheckIn {
  id: string
  user_id: string
  activity: CheckInActivity
  gym_name: string | null
  custom_label: string | null
  checked_in_at: string
  profiles?: { display_name: string } | null
}

/** One profile weigh-in (solo_weigh_ins, 007): the single source of truth
 * for a member's weight — group leaderboards read it. */
export interface ProfileWeighIn {
  id: string
  user_id: string
  weighed_on: string // date
  weight_kg: number
  recorded_at: string
  profiles?: { display_name: string } | null
}

export interface Fast {
  id: string
  user_id: string
  started_at: string
  ended_at: string | null
  profiles?: { display_name: string } | null
}

export interface PotPayment {
  id: string
  group_id: string
  user_id: string
  amount_cents: number
  status: 'unpaid' | 'paid'
  marked_by: string | null
  marked_at: string | null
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

export const ACTIVITY_LABELS: Record<CheckInActivity, string> = {
  gym: 'At the gym',
  walk: 'Out for a walk',
  run: 'Out for a run',
  swim: 'Out for a swim',
  bike: 'Out for a bike ride',
  hike: 'Out for a hike',
  yoga: 'Did yoga',
  custom: 'Something else',
}

export const ACTIVITY_EMOJI: Record<CheckInActivity, string> = {
  gym: '🏋️',
  walk: '🚶',
  run: '🏃',
  swim: '🏊',
  bike: '🚴',
  hike: '🥾',
  yoga: '🧘',
  custom: '✨',
}
