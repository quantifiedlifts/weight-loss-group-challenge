import { useEffect, useState } from 'react'
import type { User } from '@supabase/supabase-js'
import { supabase } from '../lib/supabase'
import type { Group, Profile, UnitPref, WeighIn } from '../lib/types'
import { currentPeriodStart, formatDate, nextWeighInDue, periodLabel } from '../lib/dates'
import { displayToKg, formatWeight } from '../lib/units'

interface Props {
  group: Group
  user: User
  profile: Profile | null
}

/**
 * Weigh In (plan §6): enter weight in your unit preference, stored as kg.
 * One weigh-in per cadence period, enforced by the DB unique constraint
 * (group_id, user_id, period_start). After submitting for the current
 * period, re-entry is disabled and the app prompts for scale proof in
 * the group chat.
 */
export default function WeighIn({ group, user, profile }: Props) {
  const unitPref: UnitPref = profile?.unit_pref ?? 'lbs'
  const periodStart = currentPeriodStart(group.start_date, group.cadence)
  const due = nextWeighInDue(group.start_date, group.end_date, group.cadence)

  const [weight, setWeight] = useState('')
  const [submitted, setSubmitted] = useState<WeighIn | null>(null)
  const [last, setLast] = useState<WeighIn | null>(null)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)

  async function load() {
    if (!supabase) return
    setLoading(true)
    // Weigh-in already recorded for this period?
    const { data: mine } = await supabase
      .from('weigh_ins')
      .select('*')
      .eq('group_id', group.id)
      .eq('user_id', user.id)
      .eq('period_start', periodStart)
      .maybeSingle()
    setSubmitted((mine ?? null) as WeighIn | null)
    // Most recent weigh-in overall, for "last weight".
    const { data: recent } = await supabase
      .from('weigh_ins')
      .select('*')
      .eq('group_id', group.id)
      .eq('user_id', user.id)
      .order('recorded_at', { ascending: false })
      .limit(1)
      .maybeSingle()
    setLast((recent ?? null) as WeighIn | null)
    setLoading(false)
  }

  useEffect(() => {
    load()
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [group.id])

  async function submit(e: React.FormEvent) {
    e.preventDefault()
    if (!supabase) return
    const value = parseFloat(weight)
    if (!value || value <= 0) {
      setError('Enter a weight above zero.')
      return
    }
    setError('')
    setBusy(true)
    const { data, error } = await supabase
      .from('weigh_ins')
      .insert({
        group_id: group.id,
        user_id: user.id,
        period_start: periodStart,
        weight_kg: Math.round(displayToKg(value, unitPref) * 100) / 100,
      })
      .select('*')
      .single()
    setBusy(false)
    if (error) {
      // Unique-violation means a weigh-in for this period already exists
      // (e.g. submitted from another device) — reload to show it.
      if (error.code === '23505') {
        await load()
        return
      }
      setError(error.message)
      return
    }
    setSubmitted(data as WeighIn)
  }

  if (loading) return <p className="muted">Loading weigh-in…</p>

  return (
    <div className="card">
      <h2>Weigh in</h2>
      <p className="small muted" style={{ margin: '0 0 8px' }}>
        {periodLabel(group.start_date, group.cadence)} · due by {formatDate(due)}
      </p>
      {last && (
        <p className="small muted" style={{ margin: '0 0 8px' }}>
          Last weight: {formatWeight(last.weight_kg, unitPref)} (
          {formatDate(last.recorded_at.slice(0, 10))})
        </p>
      )}

      {submitted ? (
        <div>
          <div className="notice">
            Weighed in for this period: <strong>{formatWeight(submitted.weight_kg, unitPref)}</strong>.
            You can weigh in again next period.
          </div>
          <h3>Post your proof</h3>
          <p className="small" style={{ margin: '0 0 8px' }}>
            Post a photo of the scale — or a video of you stepping on it — in
            the group chat so everyone can see it.
          </p>
          {group.group_chat_link ? (
            <a
              className="btn"
              href={group.group_chat_link}
              target="_blank"
              rel="noreferrer"
              style={{ textAlign: 'center', textDecoration: 'none' }}
            >
              Open group chat to post proof
            </a>
          ) : (
            <p className="small muted">
              No group chat link set yet — ask the admin to add one in Group
              Settings.
            </p>
          )}
        </div>
      ) : (
        <form onSubmit={submit}>
          {error && <div className="error">{error}</div>}
          <label htmlFor="weigh-in-weight">Your weight ({unitPref})</label>
          <input
            id="weigh-in-weight"
            type="number"
            min={0}
            step="0.1"
            inputMode="decimal"
            value={weight}
            onChange={(e) => setWeight(e.target.value)}
            placeholder={last ? formatWeight(last.weight_kg, unitPref) : `e.g. ${unitPref === 'lbs' ? '210' : '95'}`}
            required
            autoFocus
          />
          <button className="btn" type="submit" disabled={busy}>
            {busy ? 'Saving…' : 'Submit weigh-in'}
          </button>
          <p className="small muted" style={{ margin: '12px 0 0' }}>
            One weigh-in per period. After submitting, post your scale photo
            in the group chat as proof.
          </p>
        </form>
      )}
    </div>
  )
}
