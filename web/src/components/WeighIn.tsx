import { useEffect, useState } from 'react'
import type { User } from '@supabase/supabase-js'
import { supabase } from '../lib/supabase'
import type { Group, Profile, UnitPref } from '../lib/types'
import type { SoloWeighIn } from '../lib/solo'
import { currentPeriodStart, formatDate, nextWeighInDue, periodLabel, toISODate } from '../lib/dates'
import { displayToKg, formatWeight } from '../lib/units'

interface Props {
  group: Group
  user: User
  profile: Profile | null
}

/**
 * Weigh In (007): weight lives on the profile (solo_weigh_ins, one per
 * day) — one weigh-in counts in every group the member is in.
 * Competition groups: one weigh-in per cadence period, as before.
 * Support groups and finished competitions: weigh in whenever, one
 * per day max. Closed groups: read-only.
 */
export default function WeighIn({ group, user, profile }: Props) {
  const unitPref: UnitPref = profile?.unit_pref ?? 'lbs'
  const today = toISODate(new Date())
  const isSupportMode = group.kind === 'support' || group.status === 'finished'
  const isClosed = group.status === 'closed'
  const periodStart = currentPeriodStart(group.start_date, group.cadence)
  const due = group.end_date
    ? nextWeighInDue(group.start_date, group.end_date, group.cadence)
    : today

  const [weight, setWeight] = useState('')
  const [submitted, setSubmitted] = useState<SoloWeighIn | null>(null)
  const [last, setLast] = useState<SoloWeighIn | null>(null)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)

  async function load() {
    if (!supabase) return
    setLoading(true)
    // Already weighed in for this period? In support mode the period
    // is just today; in a competition it is the cadence period.
    let q = supabase
      .from('solo_weigh_ins')
      .select('*')
      .eq('user_id', user.id)
      .gte('weighed_on', isSupportMode ? today : periodStart)
    if (!isSupportMode) q = q.lte('weighed_on', due)
    const { data: mine } = await q
      .order('weighed_on', { ascending: false })
      .limit(1)
      .maybeSingle()
    setSubmitted((mine ?? null) as SoloWeighIn | null)
    // Most recent weigh-in overall, for "last weight".
    const { data: recent } = await supabase
      .from('solo_weigh_ins')
      .select('*')
      .eq('user_id', user.id)
      .order('weighed_on', { ascending: false })
      .limit(1)
      .maybeSingle()
    setLast((recent ?? null) as SoloWeighIn | null)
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
    if (!isSupportMode && today < group.start_date) {
      setError(`This group starts ${formatDate(group.start_date)}.`)
      return
    }
    setError('')
    setBusy(true)
    const { data, error } = await supabase
      .from('solo_weigh_ins')
      .insert({
        user_id: user.id,
        weighed_on: today,
        weight_kg: Math.round(displayToKg(value, unitPref) * 100) / 100,
      })
      .select('*')
      .single()
    setBusy(false)
    if (error) {
      // Unique-violation means a weigh-in for today already exists
      // (e.g. logged from another group or the solo tracker) — reload.
      if (error.code === '23505') {
        await load()
        return
      }
      setError(error.message)
      return
    }
    setSubmitted(data as SoloWeighIn)
  }

  if (loading) return <p className="muted">Loading weigh-in…</p>

  if (isClosed) {
    return (
      <div className="card">
        <h2>Weigh in</h2>
        <p className="muted" style={{ margin: 0 }}>
          This group is closed.
        </p>
      </div>
    )
  }

  return (
    <div className="card">
      <h2>Weigh in</h2>
      <p className="small muted" style={{ margin: '0 0 8px' }}>
        {isSupportMode
          ? 'Support mode — weigh in whenever you like, once a day.'
          : `${periodLabel(group.start_date, group.cadence)} · due by ${formatDate(due)}`}
      </p>
      {last && (
        <p className="small muted" style={{ margin: '0 0 8px' }}>
          Last weight: {formatWeight(last.weight_kg, unitPref)} (
          {formatDate(last.weighed_on)})
        </p>
      )}

      {submitted ? (
        <div>
          <div className="notice">
            Weighed in: <strong>{formatWeight(submitted.weight_kg, unitPref)}</strong>.
            {isSupportMode
              ? ' You can weigh in again tomorrow.'
              : ' You can weigh in again next period.'}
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
            One weigh-in a day, on your profile — it counts in every group
            you&apos;re in. After submitting, post your scale photo in the
            group chat as proof.
          </p>
        </form>
      )}
    </div>
  )
}
