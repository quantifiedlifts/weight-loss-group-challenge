import { useEffect, useState } from 'react'
import type { User } from '@supabase/supabase-js'
import { supabase } from '../lib/supabase'
import type {
  Group,
  LeaderboardEntry,
  MemberStatus,
  Profile,
  UnitPref,
} from '../lib/types'
import { currentPeriodStart, formatDate, nextWeighInDue, periodLabel, toISODate } from '../lib/dates'
import { formatMoney } from '../lib/units'
import { buddyText } from '../lib/race'
import Leaderboard from './Leaderboard'
import CheckInButtons from './CheckInButtons'

interface Props {
  group: Group
  user: User
  profile: Profile | null
  isAdmin: boolean
  onLeft: () => void
  onGoToPot: () => void
}

/** Group Home (plan §8): due banner, your rank, pot summary, check-ins, leaderboard. */
export default function GroupHome({ group, user, profile, isAdmin, onLeft, onGoToPot }: Props) {
  const [entries, setEntries] = useState<LeaderboardEntry[]>([])
  const [statusByUser, setStatusByUser] = useState<Record<string, MemberStatus>>({})
  const [weighedIn, setWeighedIn] = useState<Set<string>>(new Set())
  const [paidCount, setPaidCount] = useState(0)
  const [memberCount, setMemberCount] = useState(0)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')
  const [refreshKey, setRefreshKey] = useState(0)
  const [leaveError, setLeaveError] = useState('')
  const [leaving, setLeaving] = useState(false)

  // Leave group (015): Settings is admin-only, so non-admins leave
  // from here, at the bottom of the Home tab. Same confirm flow.
  async function leaveGroup() {
    if (!supabase) return
    if (
      !window.confirm(
        `Leave ${group.name}? You’ll stop appearing in this group. Your profile, weigh-ins and check-ins stay on your profile.`,
      )
    ) {
      return
    }
    setLeaveError('')
    setLeaving(true)
    const { error: dError } = await supabase
      .from('group_members')
      .delete()
      .eq('group_id', group.id)
      .eq('user_id', user.id)
    setLeaving(false)
    if (dError) {
      setLeaveError(dError.message)
      return
    }
    onLeft()
  }

  const unitPref: UnitPref = profile?.unit_pref ?? 'lbs'
  // Support groups and finished competitions: weigh in whenever, one
  // a day. Competition groups: one weigh-in per cadence period.
  const isSupportMode = group.kind === 'support' || group.status === 'finished'
  const today = toISODate(new Date())
  const periodStart = currentPeriodStart(group.start_date, group.cadence)
  const due = group.end_date
    ? nextWeighInDue(group.start_date, group.end_date, group.cadence)
    : today
  const myEntry = entries.find((e) => e.user_id === user.id)
  const myRank =
    myEntry == null
      ? null
      : group.ranking_metric === 'percent'
        ? myEntry.rank_percent
        : myEntry.rank_lbs
  const iWeighedIn = weighedIn.has(user.id)
  const potTotal = group.buy_in_cents * paidCount

  useEffect(() => {
    async function load() {
      if (!supabase) return
      setLoading(true)
      setError('')
      const { data: rows, error: rowsError } = await supabase
        .from('leaderboard_entries')
        .select('*')
        .eq('group_id', group.id)
      if (rowsError) {
        setError(rowsError.message)
        setLoading(false)
        return
      }
      const list = (rows ?? []) as LeaderboardEntry[]
      setEntries(list)
      setMemberCount(list.length)

      const { data: statusRows } = await supabase
        .from('member_status')
        .select('*')
        .eq('group_id', group.id)
      const byUser: Record<string, MemberStatus> = {}
      for (const s of (statusRows ?? []) as MemberStatus[]) byUser[s.user_id] = s
      setStatusByUser(byUser)

      // Weighed in this period? Profile weigh-ins (solo_weigh_ins) —
      // one per day in support mode, one per cadence period otherwise.
      // Only members of this group count.
      const memberIds = list.map((e) => e.user_id)
      let wq = supabase
        .from('solo_weigh_ins')
        .select('user_id')
        .in('user_id', memberIds)
        .gte('weighed_on', isSupportMode ? today : periodStart)
      if (!isSupportMode) wq = wq.lte('weighed_on', due)
      const { data: periodRows } = await wq
      setWeighedIn(new Set(((periodRows ?? []) as { user_id: string }[]).map((r) => r.user_id)))

      // Pot total is buy-in x paid count, among current members only.
      const memberIdSet = new Set(memberIds)
      const { data: potRows } = await supabase
        .from('pot_payments')
        .select('user_id, status')
        .eq('group_id', group.id)
      setPaidCount(
        ((potRows ?? []) as { user_id: string; status: string }[]).filter(
          (p) => p.status === 'paid' && memberIdSet.has(p.user_id),
        ).length,
      )
      setLoading(false)
    }
    load()
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [group.id, refreshKey])

  return (
    <div>
      {isSupportMode ? (
        <div className="notice">
          Support mode — weigh in whenever you like, once a day.
          {iWeighedIn ? ' You weighed in today ✓' : ''}
        </div>
      ) : (
        <div className={iWeighedIn ? 'notice' : 'due-banner'}>
          {periodLabel(group.start_date, group.cadence)} · next weigh-in due{' '}
          {formatDate(due)}
          {iWeighedIn
            ? ' — you weighed in this period ✓'
            : ' — you haven’t weighed in yet this period'}
        </div>
      )}

      {myEntry && myRank != null && (myEntry.percent_lost != null || myEntry.lost_kg != null) && (
        <div className="card">
          <h2>Your rank</h2>
          <div className="rank-hero">
            <strong>#{myRank}</strong>
            <span>
              of {entries.length}
              {group.ranking_metric === 'percent' && myEntry.percent_lost != null && (
                <span> · −{myEntry.percent_lost.toFixed(1)}% lost</span>
              )}
              {group.ranking_metric === 'lbs' && myEntry.lost_kg != null && (
                <span>
                  {' '}
                  · −{(myEntry.lost_kg * (unitPref === 'kg' ? 1 : 2.20462)).toFixed(1)}{' '}
                  {unitPref} lost
                </span>
              )}
              {myEntry.goal_percent != null && myEntry.progress_to_goal != null && (
                <span>
                  {' '}
                  · {Math.round(myEntry.progress_to_goal * 100)}% of your −
                  {myEntry.goal_percent.toFixed(1)}% goal
                </span>
              )}
            </span>
          </div>
        </div>
      )}

      {(() => {
        const buddy = buddyText(entries, user.id, group.ranking_metric, unitPref)
        return buddy != null ? (
          <div className="card">
            <h2>Your buddy</h2>
            <p style={{ margin: 0 }}>{buddy}</p>
          </div>
        ) : null
      })()}

      <div className="card">
        <h2>Leaderboard</h2>
        {loading && <p className="muted">Loading leaderboard…</p>}
        {error && <div className="error">{error}</div>}
        {!loading && !error && (
          <Leaderboard
            group={group}
            entries={entries}
            statusByUser={statusByUser}
            weighedInThisPeriod={weighedIn}
            unitPref={unitPref}
            userId={user.id}
          />
        )}
      </div>

      {group.kind !== 'support' && (
        <div className="card">
          <h2>Pot</h2>
          <p style={{ margin: 0 }}>
            <strong>{formatMoney(potTotal)}</strong> in the pot · {paidCount} of{' '}
            {memberCount} paid
          </p>
          {/* v1.0.29: admin shortcut to the Mark paid list. The Pot tab sits
              off the right edge of the tab row, and this card itself had no
              way to reach it. Direct child of the vertical card — same
              pattern as the Leave group button below — so it cannot
              squeeze the total. */}
          {isAdmin && (
            <button
              className="btn btn-secondary"
              type="button"
              onClick={onGoToPot}
            >
              Mark who paid
            </button>
          )}
          <p className="small muted" style={{ margin: '8px 0 0' }}>
            The app only tracks who paid — money moves to the admin&apos;s account
            outside the app.
          </p>
        </div>
      )}

      <div className="card">
        <h2>Check in</h2>
        <CheckInButtons
          user={user}
          onCheckedIn={() => setRefreshKey((k) => k + 1)}
        />
      </div>

      {!isAdmin && (
        <div className="card">
          <h2>Leave group</h2>
          <p className="small muted" style={{ margin: '0 0 8px' }}>
            You’ll stop appearing in this group. Your profile, weigh-ins and
            check-ins stay on your profile.
          </p>
          {leaveError && <div className="error">{leaveError}</div>}
          <button
            className="btn btn-secondary"
            type="button"
            disabled={leaving}
            onClick={() => void leaveGroup()}
          >
            {leaving ? 'Leaving…' : 'Leave group'}
          </button>
        </div>
      )}
    </div>
  )
}
