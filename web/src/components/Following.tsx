import { useEffect, useState } from 'react'
import type { User } from '@supabase/supabase-js'
import { supabase } from '../lib/supabase'
import type {
  CheckInActivity,
  Follow,
  Profile,
  ProfileWeighIn,
  UnitPref,
} from '../lib/types'
import { ACTIVITY_EMOJI, ACTIVITY_LABELS } from '../lib/types'
import { formatDate } from '../lib/dates'
import {
  formatElapsedShort,
  formatWeight,
  isLiveCheckIn,
  timeAgo,
} from '../lib/units'
import Avatar from './Avatar'

/**
 * Following (008): lose weight solo with friends, no group needed.
 * Accept-first — a follow is a request until the followed person
 * accepts. Discovery is by follow code, like group invite codes; there
 * is no public directory of names. An accepted follower reads the
 * followed person's solo weigh-ins, check-ins and fasts (RLS), so the
 * list below is the same leaderboard-style row as a group board.
 *
 * Split across two screens by design: My Groups shows FollowByCode +
 * FollowingList; Profile shows MyFollowCode + FollowRequests +
 * FollowersList.
 */

type FollowedData = {
  profile: Profile
  first: ProfileWeighIn | null
  latest: ProfileWeighIn | null
  lastCheckInActivity: CheckInActivity | null
  lastCheckInAt: string | null
  fastingSince: string | null
}

async function profilesById(ids: string[]): Promise<Profile[]> {
  if (!supabase || ids.length === 0) return []
  const { data } = await supabase.from('profiles').select('*').in('id', ids)
  return (data ?? []) as Profile[]
}

/** Live status badges — same look as the group leaderboard rows. */
function FollowBadges({ d }: { d: FollowedData }) {
  const badges: string[] = []
  if (d.lastCheckInActivity && isLiveCheckIn(d.lastCheckInAt)) {
    badges.push(
      `${ACTIVITY_EMOJI[d.lastCheckInActivity]} ${ACTIVITY_LABELS[d.lastCheckInActivity]} · ${timeAgo(d.lastCheckInAt as string)}`,
    )
  }
  if (d.fastingSince) {
    badges.push(`⏱️ Fasting ${formatElapsedShort(d.fastingSince)}`)
  }
  if (badges.length === 0) return null
  return (
    <div>
      {badges.map((b) => (
        <span key={b} className="badge accent">
          {b}
        </span>
      ))}
    </div>
  )
}

function FollowRow({
  d,
  unitPref,
  onUnfollow,
}: {
  d: FollowedData
  unitPref: UnitPref
  onUnfollow: () => void
}) {
  const p = d.profile
  const percentLost =
    d.first != null && d.latest != null
      ? ((d.first.weight_kg - d.latest.weight_kg) / d.first.weight_kg) * 100
      : null
  const totalLostKg =
    d.first != null && d.latest != null ? d.first.weight_kg - d.latest.weight_kg : null
  const totalLost =
    totalLostKg == null ? null : totalLostKg * (unitPref === 'kg' ? 1 : 2.20462)
  return (
    <div className="leader-row">
      <Avatar name={p.display_name} avatarUrl={p.avatar_url} size={40} />
      <div className="leader-main">
        <div className="leader-name">{p.display_name}</div>
        <div className="leader-sub">
          {percentLost != null && totalLost != null ? (
            <span>
              {percentLost > 0 ? '−' : percentLost < 0 ? '+' : ''}
              {Math.abs(percentLost).toFixed(1)}% ·{' '}
              {totalLost > 0 ? '−' : totalLost < 0 ? '+' : ''}
              {Math.abs(totalLost).toFixed(1)} {unitPref} total
            </span>
          ) : (
            'No weigh-in yet'
          )}
          {d.latest != null && (
            <span> · now {formatWeight(d.latest.weight_kg, unitPref)}</span>
          )}
          {p.goal_weight_kg != null && d.first != null && (
            <span>
              {' '}
              · goal −{(((d.first.weight_kg - p.goal_weight_kg) / d.first.weight_kg) * 100).toFixed(1)}%
            </span>
          )}
        </div>
        <div className="leader-sub">
          {d.first != null ? (
            <span>
              Start {formatWeight(d.first.weight_kg, unitPref)}
              {d.latest ? ` · Last weigh-in ${formatDate(d.latest.weighed_on)}` : ''}
            </span>
          ) : (
            'No weigh-in yet'
          )}
        </div>
        <FollowBadges d={d} />
        <button
          type="button"
          className="link-btn"
          style={{ marginTop: 4 }}
          onClick={onUnfollow}
        >
          Unfollow
        </button>
      </div>
    </div>
  )
}

/** (1) Follow someone — enter their follow code to send a request. */
export function FollowByCode({ user }: { user: User }) {
  const [code, setCode] = useState('')
  const [error, setError] = useState('')
  const [notice, setNotice] = useState('')
  const [busy, setBusy] = useState(false)

  async function send(e: React.FormEvent) {
    e.preventDefault()
    if (!supabase) return
    const trimmed = code.trim().toUpperCase()
    if (!trimmed) return
    setError('')
    setNotice('')
    setBusy(true)
    const { data: target, error: lookupErr } = await supabase
      .from('profiles')
      .select('id, display_name')
      .eq('follow_code', trimmed)
      .maybeSingle()
    if (lookupErr) {
      setError(lookupErr.message)
      setBusy(false)
      return
    }
    if (!target) {
      setError('No one has that follow code. Check it and try again.')
      setBusy(false)
      return
    }
    if (target.id === user.id) {
      setError('That’s your own follow code — share it with a friend instead.')
      setBusy(false)
      return
    }
    const { error: insertErr } = await supabase.from('follows').insert({
      follower_id: user.id,
      following_id: target.id,
      status: 'pending',
    })
    setBusy(false)
    if (insertErr) {
      // Unique (follower_id, following_id): a request or follow already exists.
      if (insertErr.code === '23505') {
        const { data: existing } = await supabase
          .from('follows')
          .select('status')
          .eq('follower_id', user.id)
          .eq('following_id', target.id)
          .maybeSingle()
        setError(
          (existing as { status: string } | null)?.status === 'accepted'
            ? `You’re already following ${target.display_name}.`
            : `Request already sent to ${target.display_name} — waiting for them to accept.`,
        )
        return
      }
      setError(insertErr.message)
      return
    }
    setCode('')
    setNotice(
      `Request sent to ${target.display_name}. They’ll need to accept before you can see their progress.`,
    )
  }

  return (
    <div className="card">
      <h2>Follow someone</h2>
      <p className="small muted" style={{ margin: '0 0 8px' }}>
        Got a friend’s follow code? Enter it to send them a follow request.
        No group needed — you’ll see how they’re doing once they accept.
      </p>
      {error && <div className="error">{error}</div>}
      {notice && <div className="notice">{notice}</div>}
      <form onSubmit={send}>
        <label htmlFor="follow-code">Follow code</label>
        <input
          id="follow-code"
          type="text"
          value={code}
          onChange={(e) => setCode(e.target.value.toUpperCase())}
          placeholder="e.g. K7X2PQ"
          autoCapitalize="characters"
          autoComplete="off"
        />
        <button className="btn" type="submit" disabled={busy || !code.trim()}>
          {busy ? 'Sending…' : 'Send follow request'}
        </button>
      </form>
    </div>
  )
}

/** (2) Follow requests — people who want to follow me. Accept / decline. */
export function FollowRequests({ user }: { user: User }) {
  const [requests, setRequests] = useState<Follow[]>([])
  const [names, setNames] = useState<Record<string, Profile>>({})
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')

  async function load() {
    if (!supabase) return
    setLoading(true)
    setError('')
    const { data, error } = await supabase
      .from('follows')
      .select('*')
      .eq('following_id', user.id)
      .eq('status', 'pending')
      .order('created_at', { ascending: false })
    if (error) {
      setError(error.message)
      setLoading(false)
      return
    }
    const rows = (data ?? []) as Follow[]
    setRequests(rows)
    const profs = await profilesById(rows.map((r) => r.follower_id))
    setNames(Object.fromEntries(profs.map((p) => [p.id, p])))
    setLoading(false)
  }

  useEffect(() => {
    load()
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [])

  async function accept(f: Follow) {
    if (!supabase) return
    const { error } = await supabase
      .from('follows')
      .update({ status: 'accepted' })
      .eq('id', f.id)
      .eq('following_id', user.id)
    if (error) setError(error.message)
    else await load()
  }

  async function decline(f: Follow) {
    if (!supabase) return
    const { error } = await supabase
      .from('follows')
      .delete()
      .eq('id', f.id)
      .eq('following_id', user.id)
    if (error) setError(error.message)
    else await load()
  }

  return (
    <div className="card">
      <h2>Follow requests</h2>
      {error && <div className="error">{error}</div>}
      {loading && <p className="muted">Loading requests…</p>}
      {!loading && requests.length === 0 && (
        <p className="small muted">No follow requests right now.</p>
      )}
      {requests.map((f) => {
        const p = names[f.follower_id]
        return (
          <div key={f.id} className="member-row">
            <div>
              <div className="name">{p?.display_name ?? 'Someone'}</div>
              <div className="sub">Wants to follow you</div>
            </div>
            <div style={{ display: 'flex', gap: 8 }}>
              <button type="button" className="btn btn-secondary" style={{ marginTop: 0, width: 'auto', padding: '8px 14px' }} onClick={() => void decline(f)}>
                Decline
              </button>
              <button type="button" className="btn" style={{ marginTop: 0, width: 'auto', padding: '8px 14px' }} onClick={() => void accept(f)}>
                Accept
              </button>
            </div>
          </div>
        )
      })}
    </div>
  )
}

/** (3) People I follow — leaderboard-style rows, no group needed. */
export function FollowingList({ user, unitPref }: { user: User; unitPref: UnitPref }) {
  const [rows, setRows] = useState<FollowedData[]>([])
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')

  async function load() {
    if (!supabase) return
    setLoading(true)
    setError('')
    const { data, error } = await supabase
      .from('follows')
      .select('*')
      .eq('follower_id', user.id)
      .eq('status', 'accepted')
      .order('created_at', { ascending: true })
    if (error) {
      setError(error.message)
      setLoading(false)
      return
    }
    const follows = (data ?? []) as Follow[]
    const ids = follows.map((f) => f.following_id)
    if (ids.length === 0) {
      setRows([])
      setLoading(false)
      return
    }
    const profs = await profilesById(ids)
    const byId = new Map(profs.map((p) => [p.id, p]))
    // All solo weigh-ins for the followed people, oldest first — first
    // row per person is their start weight, last row is their latest.
    const { data: weighIns } = await supabase
      .from('solo_weigh_ins')
      .select('*')
      .in('user_id', ids)
      .order('weighed_on', { ascending: true })
      .limit(500)
    const byUser = new Map<string, ProfileWeighIn[]>()
    for (const w of (weighIns ?? []) as ProfileWeighIn[]) {
      const list = byUser.get(w.user_id) ?? []
      list.push(w)
      byUser.set(w.user_id, list)
    }
    const { data: checkIns } = await supabase
      .from('profile_check_ins')
      .select('*')
      .in('user_id', ids)
      .order('checked_in_at', { ascending: false })
      .limit(100)
    const lastCheckIn = new Map<string, { activity: CheckInActivity; at: string }>()
    for (const c of (checkIns ?? []) as { user_id: string; activity: CheckInActivity; checked_in_at: string }[]) {
      if (!lastCheckIn.has(c.user_id)) {
        lastCheckIn.set(c.user_id, { activity: c.activity, at: c.checked_in_at })
      }
    }
    const { data: fasts } = await supabase
      .from('fasts')
      .select('*')
      .in('user_id', ids)
      .is('ended_at', null)
    const fasting = new Map<string, string>()
    for (const f of (fasts ?? []) as { user_id: string; started_at: string }[]) {
      fasting.set(f.user_id, f.started_at)
    }
    setRows(
      follows
        .map((f) => byId.get(f.following_id))
        .filter((p): p is Profile => p != null)
        .map((p) => {
          const ws = byUser.get(p.id) ?? []
          const ci = lastCheckIn.get(p.id)
          return {
            profile: p,
            first: ws.length > 0 ? ws[0] : null,
            latest: ws.length > 0 ? ws[ws.length - 1] : null,
            lastCheckInActivity: ci?.activity ?? null,
            lastCheckInAt: ci?.at ?? null,
            fastingSince: fasting.get(p.id) ?? null,
          }
        }),
    )
    setLoading(false)
  }

  useEffect(() => {
    load()
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [])

  async function unfollow(userId: string) {
    if (!supabase) return
    const { error } = await supabase
      .from('follows')
      .delete()
      .eq('follower_id', user.id)
      .eq('following_id', userId)
    if (error) setError(error.message)
    else await load()
  }

  return (
    <div className="card">
      <h2>People I follow</h2>
      {error && <div className="error">{error}</div>}
      {loading && <p className="muted">Loading people you follow…</p>}
      {!loading && rows.length === 0 && (
        <p className="small muted">
          You’re not following anyone yet. Ask a friend for their follow code
          above.
        </p>
      )}
      {rows.map((d) => (
        <FollowRow
          key={d.profile.id}
          d={d}
          unitPref={unitPref}
          onUnfollow={() => void unfollow(d.profile.id)}
        />
      ))}
    </div>
  )
}

/** (4a) My follow code — share it so friends can send a request. */
export function MyFollowCode({ followCode }: { followCode: string | null }) {
  const [copied, setCopied] = useState(false)

  async function copy() {
    if (!followCode) return
    try {
      await navigator.clipboard.writeText(followCode)
    } catch {
      // Clipboard unavailable — the code is still visible to copy by hand.
    }
    setCopied(true)
    window.setTimeout(() => setCopied(false), 2000)
  }

  return (
    <div className="card">
      <h2>My follow code</h2>
      <p className="small muted" style={{ margin: '0 0 8px' }}>
        Share this code with friends so they can follow you — no group
        needed. Every follow is a request until you accept it, so nobody
        sees your progress unless you say yes.
      </p>
      {followCode ? (
        <div style={{ display: 'flex', gap: 12, alignItems: 'center' }}>
          <strong style={{ fontSize: 24, letterSpacing: 2 }}>{followCode}</strong>
          <button
            className="btn btn-secondary"
            type="button"
            onClick={() => void copy()}
            style={{ marginTop: 0, width: 'auto', padding: '8px 14px' }}
          >
            {copied ? 'Copied' : 'Copy code'}
          </button>
        </div>
      ) : (
        <p className="small muted">No follow code yet — it appears here once your profile is set up.</p>
      )}
    </div>
  )
}

/** (4b) My followers — people who follow me, with a remove option. */
export function FollowersList({ user }: { user: User }) {
  const [followers, setFollowers] = useState<Follow[]>([])
  const [names, setNames] = useState<Record<string, Profile>>({})
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')

  async function load() {
    if (!supabase) return
    setLoading(true)
    setError('')
    const { data, error } = await supabase
      .from('follows')
      .select('*')
      .eq('following_id', user.id)
      .eq('status', 'accepted')
      .order('created_at', { ascending: false })
    if (error) {
      setError(error.message)
      setLoading(false)
      return
    }
    const rows = (data ?? []) as Follow[]
    setFollowers(rows)
    const profs = await profilesById(rows.map((r) => r.follower_id))
    setNames(Object.fromEntries(profs.map((p) => [p.id, p])))
    setLoading(false)
  }

  useEffect(() => {
    load()
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [])

  async function remove(f: Follow) {
    if (!supabase) return
    const { error } = await supabase
      .from('follows')
      .delete()
      .eq('id', f.id)
      .eq('following_id', user.id)
    if (error) setError(error.message)
    else await load()
  }

  return (
    <div className="card">
      <h2>My followers</h2>
      {error && <div className="error">{error}</div>}
      {loading && <p className="muted">Loading followers…</p>}
      {!loading && followers.length === 0 && (
        <p className="small muted">Nobody follows you yet.</p>
      )}
      {followers.map((f) => {
        const p = names[f.follower_id]
        return (
          <div key={f.id} className="member-row">
            <div>
              <div className="name">{p?.display_name ?? 'Someone'}</div>
              <div className="sub">Follows you</div>
            </div>
            <button type="button" className="link-btn" onClick={() => void remove(f)}>
              Remove
            </button>
          </div>
        )
      })}
    </div>
  )
}
