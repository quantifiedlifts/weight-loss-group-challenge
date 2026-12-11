import { useEffect, useState } from 'react'
import type { User } from '@supabase/supabase-js'
import { supabase } from '../lib/supabase'
import type { CheckInActivity, Fast, Group, GroupMember, ProfileCheckIn, ProfileWeighIn } from '../lib/types'
import { ACTIVITY_EMOJI, ACTIVITY_LABELS } from '../lib/types'
import { formatWeight, timeAgo } from '../lib/units'
import { computeWeekResults, type WeekResult } from '../lib/race'

interface Props {
  group: Group
  user: User
  profileUnitPref: string
}

type FeedItem =
  | {
      kind: 'weigh-in'
      id: string
      at: string
      name: string
      weightKg: number
    }
  | {
      kind: 'check-in'
      id: string
      at: string
      name: string
      activity: CheckInActivity
      gymName: string | null
      customLabel: string | null
      checkInId: string
    }
  | { kind: 'fast-start'; id: string; at: string; name: string }
  | { kind: 'fast-end'; id: string; at: string; name: string }
  | { kind: 'joined'; id: string; at: string; name: string }
  | {
      kind: 'week-result'
      id: string
      at: string
      result: WeekResult
    }

const FEED_LIMIT = 30

/**
 * Group Feed (plan §6/§6b): weigh-ins, check-ins, fasts started/ended,
 * members joining. One-tap 💪 prop on check-ins, one per member per
 * check-in. No chat, no comments — talking happens in the group chat.
 */
export default function ActivityFeed({ group, user, profileUnitPref }: Props) {
  const [items, setItems] = useState<FeedItem[]>([])
  const [propCounts, setPropCounts] = useState<Record<string, number>>({})
  const [myProps, setMyProps] = useState<Set<string>>(new Set())
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')
  const [busyProp, setBusyProp] = useState<string | null>(null)

  async function load() {
    if (!supabase) return
    setLoading(true)
    setError('')
    const merged: FeedItem[] = []

    // Members first — weigh-ins and check-ins both live on the profile
    // (007), so the feed shows profile activity of this group's members.
    // Feed rule (v1.0.31): an entry only shows if it happened at or after
    // that member joined THIS group — a new group's feed starts fresh, and
    // a late joiner's old history never floods the feed. Joined entries
    // stay: their timestamp IS joined_at.
    const { data: memberRows } = await supabase
      .from('group_members')
      .select('user_id, joined_at')
      .eq('group_id', group.id)
    const joinedAt: Record<string, string> = {}
    for (const r of ((memberRows ?? []) as { user_id: string; joined_at: string }[])) {
      joinedAt[r.user_id] = r.joined_at
    }
    const memberIds = Object.keys(joinedAt)
    const inGroup = (userId: string, at: string) => {
      const j = joinedAt[userId]
      return !j || Date.parse(at) >= Date.parse(j)
    }

    const { data: weighIns, error: wError } = await supabase
      .from('solo_weigh_ins')
      .select('id, user_id, recorded_at, weighed_on, weight_kg, profiles(display_name)')
      .in('user_id', memberIds)
      .gte('weighed_on', group.start_date)
      .order('weighed_on', { ascending: false })
      .limit(FEED_LIMIT)
    if (wError) {
      setError(wError.message)
      setLoading(false)
      return
    }
    for (const w of (weighIns ?? []) as unknown as (ProfileWeighIn & {
      profiles: { display_name: string } | null
    })[]) {
      if (!inGroup(w.user_id, w.recorded_at)) continue
      merged.push({
        kind: 'weigh-in',
        id: `w-${w.id}`,
        at: w.recorded_at,
        name: w.profiles?.display_name ?? 'Member',
        weightKg: w.weight_kg,
      })
    }

    const { data: checkIns } = await supabase
      .from('profile_check_ins')
      .select('id, user_id, checked_in_at, activity, gym_name, custom_label, profiles!profile_check_ins_user_id_fkey(display_name)')
      .in('user_id', memberIds)
      .order('checked_in_at', { ascending: false })
      .limit(FEED_LIMIT)
    const checkInList = (checkIns ?? []) as unknown as (ProfileCheckIn & {
      profiles: { display_name: string } | null
    })[]
    for (const c of checkInList) {
      if (!inGroup(c.user_id, c.checked_in_at)) continue
      merged.push({
        kind: 'check-in',
        id: `c-${c.id}`,
        at: c.checked_in_at,
        name: c.profiles?.display_name ?? 'Member',
        activity: c.activity,
        gymName: c.gym_name,
        customLabel: c.custom_label,
        checkInId: c.id,
      })
    }

    // Fasts have no group_id — include fasts of people in this group.
    if (memberIds.length > 0) {
      const { data: fasts } = await supabase
        .from('fasts')
        .select('id, user_id, started_at, ended_at, profiles(display_name)')
        .in('user_id', memberIds)
        .order('started_at', { ascending: false })
        .limit(FEED_LIMIT)
      for (const f of (fasts ?? []) as unknown as (Fast & {
        profiles: { display_name: string } | null
      })[]) {
        const name = f.profiles?.display_name ?? 'Member'
        if (inGroup(f.user_id, f.started_at)) {
          merged.push({ kind: 'fast-start', id: `fs-${f.id}`, at: f.started_at, name })
        }
        if (f.ended_at && inGroup(f.user_id, f.ended_at)) {
          merged.push({ kind: 'fast-end', id: `fe-${f.id}`, at: f.ended_at, name })
        }
      }
    }

    const { data: joins } = await supabase
      .from('group_members')
      .select('user_id, joined_at, profiles(display_name)')
      .eq('group_id', group.id)
      .order('joined_at', { ascending: false })
      .limit(FEED_LIMIT)
    for (const j of (joins ?? []) as unknown as (GroupMember & {
      profiles: { display_name: string } | null
    })[]) {
      merged.push({
        kind: 'joined',
        id: `j-${j.user_id}`,
        at: j.joined_at,
        name: j.profiles?.display_name ?? 'Member',
      })
    }

    // Weekly result cards (v1.0.25, Competish pattern): computed from
    // profile weigh-ins on render — no new tables, no migration. Only
    // weeks with actual weigh-ins (and a computable change) get a card.
    if (memberIds.length > 0) {
      const { data: allWeighIns } = await supabase
        .from('solo_weigh_ins')
        .select('id, user_id, weighed_on, weight_kg, recorded_at, profiles(display_name)')
        .in('user_id', memberIds)
        .gte('weighed_on', group.start_date)
        .order('weighed_on', { ascending: true })
        .limit(500)
      const weekRows = ((allWeighIns ?? []) as unknown as (ProfileWeighIn & {
        profiles: { display_name: string } | null
      })[]).map((w) => ({
        user_id: w.user_id,
        weighed_on: w.weighed_on,
        weight_kg: w.weight_kg,
        recorded_at: w.recorded_at,
        display_name: w.profiles?.display_name ?? null,
      })).filter((w) => inGroup(w.user_id, w.recorded_at))
      const unit: 'lbs' | 'kg' = profileUnitPref === 'kg' ? 'kg' : 'lbs'
      for (const result of computeWeekResults(weekRows, group.start_date, unit)) {
        merged.push({
          kind: 'week-result',
          id: `wr-${result.week}`,
          at: result.at,
          result,
        })
      }
    }

    merged.sort((a, b) => (a.at < b.at ? 1 : a.at > b.at ? -1 : 0))
    const top = merged.slice(0, FEED_LIMIT)
    setItems(top)

    // Prop counts + which check-ins I already propped.
    const checkInIds = top.filter((i) => i.kind === 'check-in').map((i) => (i as { checkInId: string }).checkInId)
    if (checkInIds.length > 0) {
      const { data: props } = await supabase
        .from('check_in_props')
        .select('check_in_id, user_id')
        .in('check_in_id', checkInIds)
      const counts: Record<string, number> = {}
      const mine = new Set<string>()
      for (const p of (props ?? []) as { check_in_id: string; user_id: string }[]) {
        counts[p.check_in_id] = (counts[p.check_in_id] ?? 0) + 1
        if (p.user_id === user.id) mine.add(p.check_in_id)
      }
      setPropCounts(counts)
      setMyProps(mine)
    } else {
      setPropCounts({})
      setMyProps(new Set())
    }
    setLoading(false)
  }

  useEffect(() => {
    load()
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [group.id])

  async function toggleProp(checkInId: string) {
    if (!supabase || busyProp) return
    setBusyProp(checkInId)
    if (myProps.has(checkInId)) {
      const { error } = await supabase
        .from('check_in_props')
        .delete()
        .eq('check_in_id', checkInId)
        .eq('user_id', user.id)
      if (!error) {
        setMyProps((s) => {
          const next = new Set(s)
          next.delete(checkInId)
          return next
        })
        setPropCounts((c) => ({ ...c, [checkInId]: Math.max(0, (c[checkInId] ?? 1) - 1) }))
      }
    } else {
      const { error } = await supabase
        .from('check_in_props')
        .insert({ check_in_id: checkInId, user_id: user.id })
      if (!error) {
        setMyProps((s) => new Set(s).add(checkInId))
        setPropCounts((c) => ({ ...c, [checkInId]: (c[checkInId] ?? 0) + 1 }))
      }
    }
    setBusyProp(null)
  }

  function renderItem(item: FeedItem) {
    switch (item.kind) {
      case 'weigh-in':
        return (
          <>
            ⚖️ <strong>{item.name}</strong> weighed in —{' '}
            {formatWeight(item.weightKg, profileUnitPref === 'kg' ? 'kg' : 'lbs')}
          </>
        )
      case 'check-in':
        // Custom check-ins show the user's own words, exactly as typed.
        if (item.activity === 'custom') {
          return (
            <>
              {ACTIVITY_EMOJI[item.activity]} <strong>{item.name}</strong>{' '}
              {item.customLabel ?? 'did something else'}
            </>
          )
        }
        return (
          <>
            {ACTIVITY_EMOJI[item.activity]} <strong>{item.name}</strong>{' '}
            {ACTIVITY_LABELS[item.activity].toLowerCase()}
            {item.gymName ? ` at ${item.gymName}` : ''}
          </>
        )
      case 'fast-start':
        return (
          <>
            ⏱️ <strong>{item.name}</strong> started a fast
          </>
        )
      case 'fast-end':
        return (
          <>
            ⏱️ <strong>{item.name}</strong> ended a fast
          </>
        )
      case 'joined':
        return (
          <>
            👋 <strong>{item.name}</strong> joined the group
          </>
        )
      case 'week-result': {
        const r = item.result
        return (
          <>
            <strong>
              🏆 Week {r.week} results{r.current ? ' so far' : ''}
            </strong>
            {r.biggestLine && <div>{r.biggestLine}</div>}
            {r.lines.map((line) => (
              <div key={line} className="sub">
                {line}
              </div>
            ))}
          </>
        )
      }
    }
  }

  if (loading) return <p className="muted">Loading feed…</p>
  if (error) return <div className="error">{error}</div>

  return (
    <div className="card">
      <h2>Activity</h2>
      {items.length === 0 && <p className="muted">Nothing yet — be the first to check in or weigh in.</p>}
      {items.map((item) => (
        <div key={item.id} className="feed-row">
          <div>
            <div>{renderItem(item)}</div>
            <div className="sub">{timeAgo(item.at)}</div>
          </div>
          {item.kind === 'check-in' && (
            <button
              className={`prop-btn${myProps.has(item.checkInId) ? ' propped' : ''}`}
              type="button"
              disabled={busyProp === item.checkInId}
              onClick={() => void toggleProp(item.checkInId)}
              aria-label="Give a prop"
            >
              💪 {propCounts[item.checkInId] ?? 0}
            </button>
          )}
        </div>
      ))}
    </div>
  )
}
