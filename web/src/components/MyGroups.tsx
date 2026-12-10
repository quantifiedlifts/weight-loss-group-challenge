import { useEffect, useState } from 'react'
import type { User } from '@supabase/supabase-js'
import { supabase } from '../lib/supabase'
import type { Group, LeaderboardEntry, UnitPref } from '../lib/types'
import { CADENCE_LABELS, RANKING_LABELS } from '../lib/types'
import { formatDate, nextWeighInDue } from '../lib/dates'
import SoloTracker from './SoloTracker'
import { FollowByCode, FollowingList } from './Following'

interface Props {
  user: User
  onOpenGroup: (groupId: string) => void
  onCreateGroup: () => void
}

/**
 * My Groups — lists EVERY group the user is a member of, each with its
 * own rank and next weigh-in due. One profile, many groups: nothing here
 * assumes a single group, and joining by invite code works repeatedly.
 */
export default function MyGroups({ user, onOpenGroup, onCreateGroup }: Props) {
  const [groups, setGroups] = useState<Group[]>([])
  const [ranks, setRanks] = useState<Record<string, LeaderboardEntry>>({})
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')
  const [code, setCode] = useState('')
  const [joinError, setJoinError] = useState('')
  const [joinNotice, setJoinNotice] = useState('')
  const [joining, setJoining] = useState(false)
  const [unitPref, setUnitPref] = useState<UnitPref>('lbs')

  async function loadGroups() {
    if (!supabase) return
    setLoading(true)
    setError('')
    // Unit preference for the Following rows (weights display in it).
    const { data: prof } = await supabase
      .from('profiles')
      .select('unit_pref')
      .eq('id', user.id)
      .maybeSingle()
    if (prof) setUnitPref((prof as { unit_pref: UnitPref }).unit_pref)
    // RLS ("groups readable by members") returns exactly the groups
    // this user belongs to — all of them, not just one.
    const { data, error } = await supabase
      .from('groups')
      .select('*')
      .order('start_date', { ascending: true })
    if (error) {
      setError(error.message)
      setLoading(false)
      return
    }
    const list = (data ?? []) as Group[]
    setGroups(list)

    // Per-group rank for this user, from the leaderboard view.
    if (list.length > 0) {
      const { data: rows } = await supabase
        .from('leaderboard_entries')
        .select('*')
        .eq('user_id', user.id)
        .in(
          'group_id',
          list.map((g) => g.id),
        )
      const byGroup: Record<string, LeaderboardEntry> = {}
      for (const row of (rows ?? []) as LeaderboardEntry[]) {
        byGroup[row.group_id] = row
      }
      setRanks(byGroup)
    }
    setLoading(false)
  }

  useEffect(() => {
    loadGroups()
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [])

  async function joinByCode(e: React.FormEvent) {
    e.preventDefault()
    if (!supabase) return
    const trimmed = code.trim()
    if (!trimmed) return
    setJoinError('')
    setJoinNotice('')
    setJoining(true)
    const { error } = await supabase.rpc('join_group_by_code', { p_code: trimmed })
    setJoining(false)
    if (error) {
      setJoinError(error.message)
      return
    }
    setCode('')
    setJoinNotice('Joined. The group is in your list below.')
    await loadGroups()
  }

  function rankFor(g: Group): string {
    const entry = ranks[g.id]
    if (!entry) return 'No weigh-in yet'
    // The view's rank() still numbers members with no weigh-in (nulls
    // sort last), so only trust a rank when a loss was actually recorded.
    if (entry.percent_lost == null && entry.lost_kg == null) return 'No weigh-in yet'
    const rank = g.ranking_metric === 'percent' ? entry.rank_percent : entry.rank_lbs
    if (rank == null) return 'No weigh-in yet'
    if (g.ranking_metric === 'percent' && entry.percent_lost != null) {
      return `#${rank} · ${entry.percent_lost.toFixed(1)}% lost`
    }
    if (g.ranking_metric === 'lbs' && entry.lost_kg != null) {
      return `#${rank} · ${(entry.lost_kg * 2.20462).toFixed(1)} lbs lost`
    }
    return `#${rank}`
  }

  return (
    <div>
      <SoloTracker user={user} />
      <div className="card">
        <h2>Join a group</h2>
        <p className="small muted" style={{ margin: '0 0 8px' }}>
          Got an invite code from a friend? Enter it to join their group.
        </p>
        {joinError && <div className="error">{joinError}</div>}
        {joinNotice && <div className="notice">{joinNotice}</div>}
        <form onSubmit={joinByCode}>
          <label htmlFor="invite-code">Invite code</label>
          <input
            id="invite-code"
            type="text"
            value={code}
            onChange={(e) => setCode(e.target.value.toUpperCase())}
            placeholder="e.g. K7X2PQ"
            autoCapitalize="characters"
            autoComplete="off"
          />
          <button className="btn" type="submit" disabled={joining || !code.trim()}>
            {joining ? 'Joining…' : 'Join group'}
          </button>
        </form>
      </div>

      <div className="btn-row" style={{ marginBottom: 16 }}>
        <button className="btn" type="button" onClick={onCreateGroup} style={{ marginTop: 0 }}>
          Create a group
        </button>
      </div>

      <FollowByCode user={user} />
      <FollowingList user={user} unitPref={unitPref} />

      <h2 style={{ fontSize: 18, margin: '4px 0 12px' }}>
        My groups{groups.length > 0 ? ` (${groups.length})` : ''}
      </h2>

      {loading && <p className="muted">Loading your groups…</p>}
      {error && <div className="error">{error}</div>}
      {!loading && !error && groups.length === 0 && (
        <div className="card empty">
          You are not in any group yet.
          <br />
          Create one above, or join with an invite code.
        </div>
      )}

      {groups.map((g) => (
        <button key={g.id} className="list-row" type="button" onClick={() => onOpenGroup(g.id)}>
          <div className="row-title">{g.name}</div>
          <div className="row-meta">
            {g.kind === 'support'
              ? `Started ${formatDate(g.start_date)} · No end date`
              : `${formatDate(g.start_date)} – ${g.end_date ? formatDate(g.end_date) : 'no end date'}`}
          </div>
          <div>
            <span className="badge">{g.status}</span>
            <span className="badge">
              {g.kind === 'support' ? 'Support group' : 'Competition'}
            </span>
            {g.kind === 'competition' && <span className="badge">{CADENCE_LABELS[g.cadence]}</span>}
            <span className="badge">{RANKING_LABELS[g.ranking_metric]}</span>
            {g.kind === 'competition' && g.buy_in_cents > 0 && (
              <span className="badge">${(g.buy_in_cents / 100).toFixed(0)} buy-in</span>
            )}
          </div>
          <div className="row-meta">
            {rankFor(g)}
            {g.status === 'closed'
              ? ' · Closed'
              : g.kind === 'support' || g.status === 'finished'
                ? ' · Support mode — weigh in whenever'
                : ` · Next weigh-in due ${formatDate(nextWeighInDue(g.start_date, g.end_date ?? g.start_date, g.cadence))}`}
          </div>
        </button>
      ))}
    </div>
  )
}
