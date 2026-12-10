import { useEffect, useState } from 'react'
import type { User } from '@supabase/supabase-js'
import { supabase } from '../lib/supabase'
import type { Group, LeaderboardEntry, Profile, UnitPref } from '../lib/types'
import { displayToKg, formatWeight, kgToDisplay } from '../lib/units'
import { formatTotal, inchesDown, type SoloMeasurement } from '../lib/solo'
import { processAvatarFile } from '../lib/avatar'
import { getDisplayPrefs, setFontPref, setThemePref, type FontSizePref, type ThemePref } from '../lib/display'
import Avatar from './Avatar'
import FastingClock from './FastingClock'
import { FollowRequests, FollowersList, MyFollowCode } from './Following'

/**
 * Profile (plan §8): display name, height, goal weight, unit preference.
 * Goal % per group is shown once a starting weight exists for that group
 * (from the leaderboard view). Fasting clock lives here too.
 */
export default function ProfileScreen({ user }: { user: User }) {
  const [profile, setProfile] = useState<Profile | null>(null)
  const [displayName, setDisplayName] = useState('')
  const [heightCm, setHeightCm] = useState('')
  const [goalWeight, setGoalWeight] = useState('')
  const [unitPref, setUnitPref] = useState<UnitPref>('lbs')
  const [groupGoals, setGroupGoals] = useState<{ group: Group; entry: LeaderboardEntry }[]>([])
  const [soloFirst, setSoloFirst] = useState<SoloMeasurement | null>(null)
  const [soloLatest, setSoloLatest] = useState<SoloMeasurement | null>(null)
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
  const [fontPref, setFontPrefState] = useState<FontSizePref>(() => getDisplayPrefs().font)
  const [themePref, setThemePrefState] = useState<ThemePref>(() => getDisplayPrefs().theme)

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
    setGoalWeight(p.goal_weight_kg != null ? String(kgToDisplay(p.goal_weight_kg, p.unit_pref)) : '')
    setUnitPref(p.unit_pref)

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
    setLoading(false)
  }

  useEffect(() => {
    load()
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [])

  async function save(e: React.FormEvent) {
    e.preventDefault()
    if (!supabase) return
    if (!displayName.trim()) {
      setError('Display name can’t be empty.')
      return
    }
    const height = heightCm.trim() ? parseFloat(heightCm) : null
    if (height != null && (!Number.isFinite(height) || height <= 0)) {
      setError('Height must be a number above zero.')
      return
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

  return (
    <div>
      <div className="card">
        <h2>Profile</h2>
        {error && <div className="error">{error}</div>}
        {notice && <div className="notice">{notice}</div>}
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
            <p className="small muted" style={{ margin: '8px 0 0' }}>
              Shown on the leaderboard. No photo? Your initials show instead.
            </p>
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

          <label>Units</label>
          <div className="segmented">
            <button
              type="button"
              className={unitPref === 'lbs' ? 'selected' : ''}
              onClick={() => setUnitPref('lbs')}
            >
              lbs
            </button>
            <button
              type="button"
              className={unitPref === 'kg' ? 'selected' : ''}
              onClick={() => setUnitPref('kg')}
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

          <button className="btn" type="submit" disabled={busy}>
            {busy ? 'Saving…' : 'Save profile'}
          </button>
        </form>
      </div>

      <MyFollowCode followCode={profile.follow_code} />
      <FollowRequests user={user} />
      <FollowersList user={user} />

      <div className="card">
        <h2>Display</h2>
        <label>Text size</label>
        <div className="segmented">
          {(['normal', 'large', 'xl'] as FontSizePref[]).map((f) => (
            <button
              key={f}
              type="button"
              className={fontPref === f ? 'selected' : ''}
              onClick={() => {
                setFontPref(f)
                setFontPrefState(f)
              }}
            >
              {f === 'normal' ? 'Normal' : f === 'large' ? 'Large' : 'Extra large'}
            </button>
          ))}
        </div>
        <label>Theme</label>
        <div className="segmented">
          {(['light', 'dark'] as ThemePref[]).map((t) => (
            <button
              key={t}
              type="button"
              className={themePref === t ? 'selected' : ''}
              onClick={() => {
                setThemePref(t)
                setThemePrefState(t)
              }}
            >
              {t === 'light' ? 'Light' : 'Dark'}
            </button>
          ))}
        </div>
        <p className="small muted" style={{ margin: '8px 0 0' }}>
          Saved on this device only — your phone and laptop can look different.
        </p>
      </div>

      <div className="card">
        <h2>Measurements</h2>
        {soloLatest && soloFirst ? (
          <p>
            Total {formatTotal(soloLatest, unitPref)} · down{' '}
            {unitPref === 'kg'
              ? `${(inchesDown(soloFirst, soloLatest) * 2.54).toFixed(1)} cm`
              : `${inchesDown(soloFirst, soloLatest).toFixed(1)} in`}{' '}
            so far
          </p>
        ) : (
          <p className="small muted">
            No measurements logged yet. They&apos;re optional — six standard
            spots (waist, chest, hips, arm, thigh, neck). Log them from My
            Groups → Track solo.
          </p>
        )}
      </div>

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
        <FastingClock user={user} />
      </div>
    </div>
  )
}
