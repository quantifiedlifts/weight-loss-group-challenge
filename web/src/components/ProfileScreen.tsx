import { useEffect, useState } from 'react'
import type { User } from '@supabase/supabase-js'
import { supabase } from '../lib/supabase'
import type {
  CheckInActivity,
  Fast,
  Group,
  LeaderboardEntry,
  Profile,
  UnitPref,
} from '../lib/types'
import { ACTIVITY_EMOJI, ACTIVITY_LABELS, GLP1_OPTIONS } from '../lib/types'
import { displayToKg, formatElapsedShort, formatWeight, isLiveCheckIn, kgToDisplay, timeAgo } from '../lib/units'
import { formatDate } from '../lib/dates'
import {
  SOLO_MEASURE_FIELDS,
  formatTotal,
  inchesDown,
  type SoloMeasurement,
  type SoloWeighIn,
} from '../lib/solo'
import { processAvatarFile } from '../lib/avatar'
import Avatar from './Avatar'
import FastingClock from './FastingClock'
import SoloTracker from './SoloTracker'
import { FollowRequests, FollowersList, MyFollowCode } from './Following'

/** cm → ft + decimal inches (1 dp), so a stored cm value round-trips. */
function cmToFtIn(cm: number): { ft: number; inches: number } {
  const totalIn = cm / 2.54
  let ft = Math.floor(totalIn / 12)
  let inches = Math.round((totalIn - ft * 12) * 10) / 10
  if (inches >= 12) {
    ft += 1
    inches = 0
  }
  return { ft, inches }
}

/** ft + in → cm, rounded to 1 decimal. 6 ft 3 in = 190.5 cm. */
function ftInToCm(ft: number, inches: number): number {
  return Math.round((ft * 12 + inches) * 2.54 * 10) / 10
}

/**
 * Profile — redesigned: hero card (avatar, name, headline numbers,
 * goal progress), weight journey chart, stat tiles, measurement bars,
 * then the working parts: edit form, follow code/requests/followers,
 * display, change password, goal in each group, fasting clock.
 * Everything on this screen reads data that already exists — solo
 * weigh-ins, solo measurements, profile check-ins, fasts.
 */
export default function ProfileScreen({ user }: { user: User }) {
  const [profile, setProfile] = useState<Profile | null>(null)
  const [displayName, setDisplayName] = useState('')
  const [heightCm, setHeightCm] = useState('')
  const [heightFt, setHeightFt] = useState('')
  const [heightIn, setHeightIn] = useState('')
  const [goalWeight, setGoalWeight] = useState('')
  const [unitPref, setUnitPref] = useState<UnitPref>('lbs')
  const [glp1, setGlp1] = useState('')
  const [groupGoals, setGroupGoals] = useState<{ group: Group; entry: LeaderboardEntry }[]>([])
  const [soloFirst, setSoloFirst] = useState<SoloMeasurement | null>(null)
  const [soloLatest, setSoloLatest] = useState<SoloMeasurement | null>(null)
  const [weighIns, setWeighIns] = useState<SoloWeighIn[]>([])
  const [checkInCount, setCheckInCount] = useState(0)
  const [lastCheckIn, setLastCheckIn] = useState<{
    activity: CheckInActivity
    checked_in_at: string
  } | null>(null)
  const [openFast, setOpenFast] = useState<Fast | null>(null)
  const [nowMs, setNowMs] = useState(Date.now())
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')
  const [notice, setNotice] = useState('')
  const [busy, setBusy] = useState(false)
  const [newPw, setNewPw] = useState('')
  const [confirmPw, setConfirmPw] = useState('')
  const [pwError, setPwError] = useState('')
  const [pwNotice, setPwNotice] = useState('')
  const [pwBusy, setPwBusy] = useState(false)
  const [avatarBusy, setAvatarBusy] = useState(false)

  async function onAvatarFile(file: File) {
    if (!supabase) return
    setError('')
    setNotice('')
    setAvatarBusy(true)
    try {
      const blob = await processAvatarFile(file)
      const path = `${user.id}/avatar.jpg`
      const { error: upErr } = await supabase.storage
        .from('avatars')
        .upload(path, blob, { upsert: true, contentType: 'image/jpeg' })
      if (upErr) throw new Error(upErr.message)
      const { data } = supabase.storage.from('avatars').getPublicUrl(path)
      // Cache-bust so a replaced photo shows at once instead of the old one.
      const url = `${data.publicUrl}?v=${Date.now()}`
      const { error: dbErr } = await supabase
        .from('profiles')
        .update({ avatar_url: url })
        .eq('id', user.id)
      if (dbErr) throw new Error(dbErr.message)
      setNotice('Photo updated.')
      await load()
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not upload that photo.')
    }
    setAvatarBusy(false)
  }

  async function removeAvatar() {
    if (!supabase) return
    setError('')
    setNotice('')
    setAvatarBusy(true)
    await supabase.storage.from('avatars').remove([`${user.id}/avatar.jpg`])
    const { error } = await supabase
      .from('profiles')
      .update({ avatar_url: null })
      .eq('id', user.id)
    setAvatarBusy(false)
    if (error) {
      setError(error.message)
      return
    }
    setNotice('Photo removed.')
    await load()
  }

  async function load() {
    if (!supabase) return
    setLoading(true)
    const { data, error } = await supabase
      .from('profiles')
      .select('*')
      .eq('id', user.id)
      .single()
    if (error) {
      setError(error.message)
      setLoading(false)
      return
    }
    const p = data as Profile
    setProfile(p)
    setDisplayName(p.display_name)
    setHeightCm(p.height_cm != null ? String(p.height_cm) : '')
    if (p.height_cm != null) {
      const { ft, inches } = cmToFtIn(p.height_cm)
      setHeightFt(String(ft))
      setHeightIn(String(inches))
    } else {
      setHeightFt('')
      setHeightIn('')
    }
    setGoalWeight(p.goal_weight_kg != null ? kgToDisplay(p.goal_weight_kg, p.unit_pref).toFixed(1) : '')
    setUnitPref(p.unit_pref)
    setGlp1(p.glp1_medication ?? '')

    const { data: groups } = await supabase.from('groups').select('*').order('start_date')
    const { data: entries } = await supabase
      .from('leaderboard_entries')
      .select('*')
      .eq('user_id', user.id)
    const byGroup = new Map(((entries ?? []) as LeaderboardEntry[]).map((e) => [e.group_id, e]))
    setGroupGoals(
      ((groups ?? []) as Group[])
        .filter((g) => byGroup.has(g.id))
        .map((g) => ({ group: g, entry: byGroup.get(g.id) as LeaderboardEntry })),
    )

    // Solo measurements: first set is the starting point, latest is now.
    const { data: solo } = await supabase
      .from('solo_measurements')
      .select('*')
      .eq('user_id', user.id)
      .order('measured_on', { ascending: true })
    const rows = (solo ?? []) as SoloMeasurement[]
    if (rows.length > 0) {
      setSoloFirst(rows[0])
      setSoloLatest(rows[rows.length - 1])
    }

    // Weight journey: every solo weigh-in, oldest first.
    const { data: w } = await supabase
      .from('solo_weigh_ins')
      .select('*')
      .eq('user_id', user.id)
      .order('weighed_on', { ascending: true })
      .limit(200)
    setWeighIns((w ?? []) as SoloWeighIn[])

    // Live status: latest check-in + open fast, and check-in count.
    const { data: ci } = await supabase
      .from('profile_check_ins')
      .select('activity, checked_in_at')
      .eq('user_id', user.id)
      .order('checked_in_at', { ascending: false })
      .limit(1)
      .maybeSingle()
    setLastCheckIn(
      (ci ?? null) as { activity: CheckInActivity; checked_in_at: string } | null,
    )
    const { count } = await supabase
      .from('profile_check_ins')
      .select('*', { count: 'exact', head: true })
      .eq('user_id', user.id)
    setCheckInCount(count ?? 0)
    const { data: fast } = await supabase
      .from('fasts')
      .select('*')
      .eq('user_id', user.id)
      .is('ended_at', null)
      .order('started_at', { ascending: false })
      .limit(1)
      .maybeSingle()
    setOpenFast((fast ?? null) as Fast | null)
    setLoading(false)
  }

  useEffect(() => {
    load()
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [])

  // Re-read just the open fast (no loading flash) so the hero fasting
  // badge updates immediately after Start/Stop in the clock below.
  async function reloadFast() {
    if (!supabase) return
    const { data: fast } = await supabase
      .from('fasts')
      .select('*')
      .eq('user_id', user.id)
      .is('ended_at', null)
      .order('started_at', { ascending: false })
      .limit(1)
      .maybeSingle()
    setOpenFast((fast ?? null) as Fast | null)
    setNowMs(Date.now())
  }

  // Keep the fasting badge elapsed time ticking while a fast is open.
  useEffect(() => {
    if (!openFast) return
    const t = setInterval(() => setNowMs(Date.now()), 30000)
    return () => clearInterval(t)
  }, [openFast])

  // Switching units converts the entered height instead of clearing it.
  function switchUnits(next: UnitPref) {
    if (next === unitPref) return
    if (next === 'lbs') {
      const cm = heightCm.trim() ? parseFloat(heightCm) : null
      if (cm != null && Number.isFinite(cm) && cm > 0) {
        const { ft, inches } = cmToFtIn(cm)
        setHeightFt(String(ft))
        setHeightIn(String(inches))
      } else if (cm == null) {
        setHeightFt('')
        setHeightIn('')
      }
    } else {
      const ft = heightFt.trim() ? parseFloat(heightFt) : 0
      const inches = heightIn.trim() ? parseFloat(heightIn) : 0
      if (heightFt.trim() === '' && heightIn.trim() === '') {
        setHeightCm('')
      } else if (Number.isFinite(ft) && Number.isFinite(inches) && ft >= 0 && inches >= 0 && inches < 12 && ft * 12 + inches > 0) {
        setHeightCm(String(ftInToCm(ft, inches)))
      }
    }
    setUnitPref(next)
  }

  async function save(e: React.FormEvent) {
    e.preventDefault()
    if (!supabase) return
    if (!displayName.trim()) {
      setError('Display name can’t be empty.')
      return
    }
    let height: number | null
    if (unitPref === 'lbs') {
      const ftEmpty = heightFt.trim() === ''
      const inEmpty = heightIn.trim() === ''
      if (ftEmpty && inEmpty) {
        height = null
      } else {
        const ft = ftEmpty ? 0 : parseFloat(heightFt)
        const inches = inEmpty ? 0 : parseFloat(heightIn)
        if (
          !Number.isFinite(ft) ||
          !Number.isFinite(inches) ||
          ft < 0 ||
          inches < 0 ||
          inches >= 12 ||
          ft * 12 + inches <= 0
        ) {
          setError('Height must be a number above zero.')
          return
        }
        height = ftInToCm(ft, inches)
      }
    } else {
      height = heightCm.trim() ? parseFloat(heightCm) : null
      if (height != null && (!Number.isFinite(height) || height <= 0)) {
        setError('Height must be a number above zero.')
        return
      }
    }
    const goal = goalWeight.trim() ? parseFloat(goalWeight) : null
    if (goal != null && (!Number.isFinite(goal) || goal <= 0)) {
      setError('Goal weight must be a number above zero.')
      return
    }
    setError('')
    setNotice('')
    setBusy(true)
    const { error } = await supabase
      .from('profiles')
      .update({
        display_name: displayName.trim(),
        height_cm: height,
        goal_weight_kg:
          goal == null ? null : Math.round(displayToKg(goal, unitPref) * 100) / 100,
        unit_pref: unitPref,
        glp1_medication: glp1 || null,
      })
      .eq('id', user.id)
    setBusy(false)
    if (error) {
      setError(error.message)
      return
    }
    setNotice('Profile saved.')
    await load()
  }

  async function changePassword(e: React.FormEvent) {
    e.preventDefault()
    if (!supabase) return
    if (newPw.length < 6) {
      setPwError('Password must be at least 6 characters.')
      return
    }
    if (newPw !== confirmPw) {
      setPwError('Passwords do not match.')
      return
    }
    setPwError('')
    setPwNotice('')
    setPwBusy(true)
    const { error } = await supabase.auth.updateUser({ password: newPw })
    setPwBusy(false)
    if (error) {
      setPwError(error.message)
      return
    }
    setNewPw('')
    setConfirmPw('')
    setPwNotice('Password changed.')
  }

  if (loading) return <p className="muted">Loading profile…</p>
  if (!profile) return <div className="error">{error || 'Profile not found.'}</div>

  const firstW = weighIns.length > 0 ? weighIns[0] : null
  const latestW = weighIns.length > 0 ? weighIns[weighIns.length - 1] : null
  const pctLost =
    firstW && latestW && firstW.weight_kg > 0
      ? ((firstW.weight_kg - latestW.weight_kg) / firstW.weight_kg) * 100
      : null
  const totalLostKg =
    firstW && latestW ? firstW.weight_kg - latestW.weight_kg : null
  const totalLost =
    totalLostKg == null ? null : totalLostKg * (unitPref === 'kg' ? 1 : 2.20462)
  // Goal progress: from first weigh-in to goal weight.
  const goalPct =
    firstW && profile.goal_weight_kg != null && firstW.weight_kg > 0
      ? ((firstW.weight_kg - profile.goal_weight_kg) / firstW.weight_kg) * 100
      : null
  const goalProgress =
    firstW && latestW && profile.goal_weight_kg != null && firstW.weight_kg > profile.goal_weight_kg
      ? Math.min(
          1,
          Math.max(
            0,
            (firstW.weight_kg - latestW.weight_kg) /
              (firstW.weight_kg - profile.goal_weight_kg),
          ),
        )
      : null
  const daysIn = (() => {
    const start = profile.created_at
      ? new Date(profile.created_at)
      : firstW
        ? new Date(firstW.weighed_on)
        : null
    if (!start) return null
    return Math.max(0, Math.floor((Date.now() - start.getTime()) / 86400000))
  })()
  const liveCheckIn = lastCheckIn && isLiveCheckIn(lastCheckIn.checked_in_at)

  // Measurement bars: current size per spot + change since the first set.
  // A row shows for every spot in the latest set, so sizes are visible
  // even after a single log; the change is null when the first set never
  // logged that spot, and 0.0 when first == latest.
  const measureBars =
    soloLatest
      ? SOLO_MEASURE_FIELDS.map((f) => {
          const b = soloLatest[f.key]
          if (typeof b !== 'number') return null
          const a = soloFirst?.[f.key]
          const toDisplay = (cm: number) =>
            unitPref === 'kg' ? cm : cm / 2.54
          return {
            label: f.label,
            current: toDisplay(b),
            down: typeof a === 'number' ? toDisplay(a - b) : null,
          }
        }).filter(
          (b): b is { label: string; current: number; down: number | null } =>
            b != null,
        )
      : []
  // Bar fill is proportional to the CURRENT size relative to the largest
  // spot in the latest set, so a visible bar exists from the very first
  // log. Fill is green when the spot is at or below its first-log size
  // (or there is no first log to compare), red when it grew.
  const maxCurrent = Math.max(0, ...measureBars.map((b) => b.current))

  return (
    <div>
      {/* Hero: avatar, name, live status, headline numbers, goal progress. */}
      <div className="card">
        {error && <div className="error">{error}</div>}
        {notice && <div className="notice">{notice}</div>}
        <div className="profile-hero-top">
          <Avatar
            name={displayName || profile.display_name}
            avatarUrl={profile.avatar_url}
            size={96}
          />
          <div style={{ minWidth: 0 }}>
            <h2 className="profile-name">{displayName || profile.display_name}</h2>
            {profile.glp1_medication && (
              <div style={{ marginTop: 4 }}>
                <span className="badge">On {profile.glp1_medication}</span>
              </div>
            )}
            {(liveCheckIn || openFast) && (
              <div className="live-strip">
                {liveCheckIn && lastCheckIn && (
                  <span className="badge accent">
                    {ACTIVITY_EMOJI[lastCheckIn.activity]}{' '}
                    {ACTIVITY_LABELS[lastCheckIn.activity]} ·{' '}
                    {timeAgo(lastCheckIn.checked_in_at)}
                  </span>
                )}
                {openFast && (
                  <span className="badge accent">
                    ⏱️ Fasting {formatElapsedShort(openFast.started_at, nowMs)}
                  </span>
                )}
              </div>
            )}
          </div>
        </div>
        {firstW && latestW && pctLost != null && totalLost != null ? (
          <div className="hero-stats">
            <div className="hero-stat accent">
              <strong>
                {pctLost > 0 ? '−' : pctLost < 0 ? '+' : ''}
                {Math.abs(pctLost).toFixed(1)}%
              </strong>
              <span>lost</span>
            </div>
            <div className="hero-stat">
              <strong>
                {totalLost > 0 ? '−' : totalLost < 0 ? '+' : ''}
                {Math.abs(totalLost).toFixed(1)} {unitPref}
              </strong>
              <span>total lost</span>
            </div>
            <div className="hero-stat">
              <strong>{formatWeight(latestW.weight_kg, unitPref)}</strong>
              <span>current</span>
            </div>
          </div>
        ) : (
          <p className="muted" style={{ margin: '16px 0 0' }}>
            No weigh-ins yet — log your first below.
          </p>
        )}
        {goalProgress != null && goalPct != null && (
          <div className="goal-progress">
            <div className="goal-label">
              <span>
                −{Math.abs(pctLost ?? 0).toFixed(1)}% of your −{goalPct.toFixed(1)}% goal
              </span>
              <span>{Math.round(goalProgress * 100)}% there</span>
            </div>
            <div className="progress-track">
              <div
                className="progress-fill"
                style={{ width: `${Math.round(goalProgress * 100)}%` }}
              />
            </div>
          </div>
        )}
      </div>

      {/* Weight journey: line chart from solo weigh-ins. */}
      <div className="card">
        <h2>Weight journey</h2>
        {weighIns.length >= 2 ? (
          <WeightChart weighIns={weighIns} unitPref={unitPref} />
        ) : weighIns.length === 1 && latestW ? (
          <p>
            <strong>{formatWeight(latestW.weight_kg, unitPref)}</strong> ·{' '}
            {formatDate(latestW.weighed_on)} — one weigh-in so far. Log more
            and the chart fills in.
          </p>
        ) : (
          <p className="small muted">
            No weigh-ins yet. Log your weight below and your journey
            shows up here.
          </p>
        )}
      </div>

      {/* Stat tiles. */}
      <div className="card">
        <h2>Stats</h2>
        <div className="stat-grid">
          <div className="stat-tile">
            <strong>
              {totalLost != null
                ? `${totalLost > 0 ? '−' : totalLost < 0 ? '+' : ''}${Math.abs(totalLost).toFixed(1)} ${unitPref}`
                : '—'}
            </strong>
            <span>total lost</span>
          </div>
          <div className="stat-tile">
            <strong>
              {latestW ? formatWeight(latestW.weight_kg, unitPref) : '—'}
            </strong>
            <span>current weight</span>
          </div>
          <div className="stat-tile">
            <strong>{daysIn != null ? `${daysIn}d` : '—'}</strong>
            <span>days in</span>
          </div>
          <div className="stat-tile">
            <strong>{checkInCount}</strong>
            <span>check-ins</span>
          </div>
        </div>
      </div>

      {/* Solo logging lives here now — Profile IS the solo tracker. */}
      <SoloTracker user={user} />

      {/* Measurements as bars: inches/cm down per spot. */}
      <div className="card">
        <h2>Measurements</h2>
        {soloLatest && soloFirst ? (
          <div>
            <p style={{ margin: '0 0 10px' }}>
              Total {formatTotal(soloLatest, unitPref)} · down{' '}
              {unitPref === 'kg'
                ? `${(inchesDown(soloFirst, soloLatest) * 2.54).toFixed(1)} cm`
                : `${inchesDown(soloFirst, soloLatest).toFixed(1)} in`}{' '}
              so far
            </p>
            {measureBars.length > 0 ? (
              measureBars.map((b) => (
                <div key={b.label} className="measure-bar-row">
                  <div className="measure-bar-head">
                    <span>
                      {b.label} ·{' '}
                      <strong>
                        {b.current.toFixed(1)}{' '}
                        {unitPref === 'kg' ? 'cm' : 'in'}
                      </strong>
                    </span>
                    <strong
                      className={
                        b.down == null
                          ? 'measure-change flat'
                          : b.down > 0
                            ? 'measure-change loss'
                            : b.down < 0
                              ? 'measure-change gain'
                              : 'measure-change flat'
                      }
                    >
                      {b.down == null
                        ? '—'
                        : `${b.down > 0 ? '−' : b.down < 0 ? '+' : ''}${Math.abs(b.down).toFixed(1)} ${unitPref === 'kg' ? 'cm' : 'in'}`}
                    </strong>
                  </div>
                  <div className="measure-track">
                    <div
                      className={
                        b.down != null && b.down < 0
                          ? 'measure-fill gain'
                          : 'measure-fill'
                      }
                      style={{
                        width: `${maxCurrent > 0 ? Math.max(4, Math.round((b.current / maxCurrent) * 100)) : 0}%`,
                      }}
                    />
                  </div>
                </div>
              ))
            ) : (
              <p className="small muted">
                No measurements in your latest set yet.
              </p>
            )}
          </div>
        ) : (
          <p className="small muted">
            No measurements logged yet. They&apos;re optional — six standard
            spots (waist, chest, hips, arm, thigh, neck). Log them in the
            section above.
          </p>
        )}
      </div>

      <div className="card">
        <h2>Edit profile</h2>
        <div style={{ display: 'flex', gap: 16, alignItems: 'center', marginBottom: 16 }}>
          <Avatar
            name={displayName || profile.display_name}
            avatarUrl={profile.avatar_url}
            size={72}
          />
          <div>
            <label className="btn-secondary" htmlFor="profile-avatar">
              {avatarBusy ? 'Uploading…' : 'Choose photo'}
            </label>
            <input
              id="profile-avatar"
              type="file"
              accept="image/*"
              hidden
              disabled={avatarBusy}
              onChange={(e) => {
                const f = e.target.files?.[0]
                if (f) void onAvatarFile(f)
                e.target.value = ''
              }}
            />
            {profile.avatar_url && (
              <button
                type="button"
                className="link-btn"
                style={{ marginLeft: 12 }}
                disabled={avatarBusy}
                onClick={() => void removeAvatar()}
              >
                Remove photo
              </button>
            )}
          </div>
        </div>
        <form onSubmit={save}>
          <label htmlFor="profile-name">Display name</label>
          <input
            id="profile-name"
            type="text"
            value={displayName}
            onChange={(e) => setDisplayName(e.target.value)}
            required
          />

          {unitPref === 'lbs' ? (
            <>
              <div style={{ fontSize: 14, color: 'var(--muted)', margin: '12px 0 4px' }}>Height</div>
              <div style={{ display: 'flex', gap: 12 }}>
                <div style={{ flex: 1 }}>
                  <label htmlFor="profile-height-ft" className="small muted" style={{ margin: '0 0 4px' }}>ft</label>
                  <input
                    id="profile-height-ft"
                    type="number"
                    min={0}
                    step="1"
                    inputMode="numeric"
                    value={heightFt}
                    onChange={(e) => setHeightFt(e.target.value)}
                    placeholder="6"
                  />
                </div>
                <div style={{ flex: 1 }}>
                  <label htmlFor="profile-height-in" className="small muted" style={{ margin: '0 0 4px' }}>in</label>
                  <input
                    id="profile-height-in"
                    type="number"
                    min={0}
                    step="0.1"
                    inputMode="decimal"
                    value={heightIn}
                    onChange={(e) => setHeightIn(e.target.value)}
                    placeholder="3"
                  />
                </div>
              </div>
            </>
          ) : (
            <>
              <label htmlFor="profile-height">Height (cm)</label>
              <input
                id="profile-height"
                type="number"
                min={0}
                step="0.1"
                inputMode="decimal"
                value={heightCm}
                onChange={(e) => setHeightCm(e.target.value)}
                placeholder="e.g. 190"
              />
            </>
          )}

          <label>Units</label>
          <div className="segmented">
            <button
              type="button"
              className={unitPref === 'lbs' ? 'selected' : ''}
              onClick={() => switchUnits('lbs')}
            >
              lbs
            </button>
            <button
              type="button"
              className={unitPref === 'kg' ? 'selected' : ''}
              onClick={() => switchUnits('kg')}
            >
              kg
            </button>
          </div>

          <label htmlFor="profile-goal">Goal weight ({unitPref})</label>
          <input
            id="profile-goal"
            type="number"
            min={0}
            step="0.1"
            inputMode="decimal"
            value={goalWeight}
            onChange={(e) => setGoalWeight(e.target.value)}
            placeholder="Leave empty if you haven’t set one"
          />

          <label htmlFor="profile-glp1">GLP-1 / fat-loss peptide (optional)</label>
          <select
            id="profile-glp1"
            value={glp1}
            onChange={(e) => setGlp1(e.target.value)}
          >
            <option value="">None — not on one</option>
            {GLP1_OPTIONS.map((o) => (
              <option key={o} value={o}>
                {o}
              </option>
            ))}
          </select>

          <button className="btn" type="submit" disabled={busy}>
            {busy ? 'Saving…' : 'Save profile'}
          </button>
        </form>
      </div>

      <MyFollowCode followCode={profile.follow_code} />
      <FollowRequests user={user} />
      <FollowersList user={user} />

      <div className="card">
        <h2>Change password</h2>
        {pwError && <div className="error">{pwError}</div>}
        {pwNotice && <div className="notice">{pwNotice}</div>}
        <form onSubmit={changePassword}>
          <label htmlFor="profile-new-password">New password</label>
          <input
            id="profile-new-password"
            type="password"
            value={newPw}
            onChange={(e) => setNewPw(e.target.value)}
            required
            minLength={6}
            autoComplete="new-password"
            placeholder="At least 6 characters"
          />
          <label htmlFor="profile-confirm-password">Confirm new password</label>
          <input
            id="profile-confirm-password"
            type="password"
            value={confirmPw}
            onChange={(e) => setConfirmPw(e.target.value)}
            required
            minLength={6}
            autoComplete="new-password"
            placeholder="Repeat the new password"
          />
          <button className="btn" type="submit" disabled={pwBusy}>
            {pwBusy ? 'Saving…' : 'Change password'}
          </button>
        </form>
      </div>

      {groupGoals.length > 0 && (
        <div className="card">
          <h2>Your goal in each group</h2>
          {groupGoals.map(({ group, entry }) => (
            <div key={group.id} className="member-row">
              <div>
                <div className="name">{group.name}</div>
                <div className="sub">
                  {entry.goal_percent != null && entry.start_weight_kg != null
                    ? `Goal −${entry.goal_percent.toFixed(1)}% (from ${formatWeight(entry.start_weight_kg, unitPref)} to ${profile.goal_weight_kg != null ? formatWeight(profile.goal_weight_kg, unitPref) : '—'})`
                    : 'Set a goal weight above to see your goal % here.'}
                </div>
              </div>
              {entry.goal_percent != null && entry.progress_to_goal != null && (
                <span className="badge accent">
                  {Math.round(entry.progress_to_goal * 100)}% there
                </span>
              )}
            </div>
          ))}
        </div>
      )}

      <div className="card">
        <h2>Fasting clock</h2>
        <FastingClock user={user} onFastChange={() => void reloadFast()} />
      </div>
    </div>
  )
}

/** Weight-over-time line chart (SVG, no library) from solo weigh-ins. */
function WeightChart({
  weighIns,
  unitPref,
}: {
  weighIns: SoloWeighIn[]
  unitPref: UnitPref
}) {
  const W = 560
  const H = 180
  const PAD_X = 8
  const PAD_TOP = 16
  const PAD_BOTTOM = 28
  const values = weighIns.map((w) =>
    unitPref === 'kg' ? w.weight_kg : w.weight_kg * 2.20462,
  )
  const min = Math.min(...values)
  const max = Math.max(...values)
  const span = max - min > 0 ? max - min : 1
  const lo = min - span * 0.15
  const hi = max + span * 0.15
  const x = (i: number) =>
    PAD_X + (i * (W - PAD_X * 2)) / Math.max(1, values.length - 1)
  const y = (v: number) =>
    PAD_TOP + ((hi - v) / (hi - lo)) * (H - PAD_TOP - PAD_BOTTOM)
  const line = values.map((v, i) => `${i === 0 ? 'M' : 'L'}${x(i).toFixed(1)},${y(v).toFixed(1)}`).join(' ')
  const area = `${line} L${x(values.length - 1).toFixed(1)},${H - PAD_BOTTOM} L${x(0).toFixed(1)},${H - PAD_BOTTOM} Z`
  return (
    <div>
      <svg
        className="weight-chart"
        viewBox={`0 0 ${W} ${H}`}
        role="img"
        aria-label="Weight over time"
      >
        <path className="chart-area" d={area} />
        <path className="chart-line" d={line} />
        {values.map((v, i) => (
          <circle
            key={i}
            className="chart-dot"
            cx={x(i)}
            cy={y(v)}
            r={values.length > 40 ? 2 : 3.5}
          />
        ))}
        <text className="chart-label" x={PAD_X} y={y(max) - 6}>
          {max.toFixed(1)} {unitPref}
        </text>
        <text className="chart-label" x={PAD_X} y={H - 12}>
          {formatDate(weighIns[0].weighed_on)}
        </text>
        <text
          className="chart-label"
          x={W - PAD_X}
          y={H - 12}
          textAnchor="end"
        >
          {formatDate(weighIns[weighIns.length - 1].weighed_on)}
        </text>
      </svg>
      <p className="small muted" style={{ margin: '8px 0 0' }}>
        {formatWeight(weighIns[0].weight_kg, unitPref)} →{' '}
        {formatWeight(weighIns[weighIns.length - 1].weight_kg, unitPref)} ·{' '}
        {weighIns.length} weigh-ins
      </p>
    </div>
  )
}
