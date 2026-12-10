import { useEffect, useState } from 'react'
import type { User } from '@supabase/supabase-js'
import { supabase } from '../lib/supabase'
import type { UnitPref } from '../lib/types'
import { displayToKg, formatWeight } from '../lib/units'
import { todayIso } from '../lib/solo'

/**
 * Weigh-in box (v1.0.25, FatMasters pattern): the daily action is the
 * first thing on the home screen, above the group list. It logs through
 * the exact same solo weigh-in path as the profile (one per day, same
 * table, same rounding) — there is no second weigh-in store. After
 * logging, the box shows today's logged weight.
 */
export default function WeighInBox({ user }: { user: User }) {
  const [unitPref, setUnitPref] = useState<UnitPref>('lbs')
  const [todayWeightKg, setTodayWeightKg] = useState<number | null>(null)
  const [weight, setWeight] = useState('')
  const [busy, setBusy] = useState(false)
  const [msg, setMsg] = useState('')
  const [loaded, setLoaded] = useState(false)

  async function load() {
    if (!supabase) return
    const { data: prof } = await supabase
      .from('profiles')
      .select('unit_pref')
      .eq('id', user.id)
      .maybeSingle()
    if (prof) setUnitPref((prof as { unit_pref: UnitPref }).unit_pref)
    const { data: w } = await supabase
      .from('solo_weigh_ins')
      .select('weight_kg')
      .eq('user_id', user.id)
      .eq('weighed_on', todayIso())
      .maybeSingle()
    setTodayWeightKg((w as { weight_kg: number } | null)?.weight_kg ?? null)
    setLoaded(true)
  }

  useEffect(() => {
    load()
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [])

  async function logWeight(e: React.FormEvent) {
    e.preventDefault()
    if (!supabase) return
    const n = parseFloat(weight)
    if (!n || n <= 0) {
      setMsg('Enter a weight above 0.')
      return
    }
    setBusy(true)
    setMsg('')
    const { error } = await supabase.from('solo_weigh_ins').insert({
      user_id: user.id,
      weighed_on: todayIso(),
      weight_kg: Math.round(displayToKg(n, unitPref) * 100) / 100,
    })
    setBusy(false)
    if (error) {
      setMsg(
        error.message.includes('duplicate')
          ? 'Already logged today.'
          : error.message,
      )
      return
    }
    setWeight('')
    setMsg('')
    await load()
  }

  if (!loaded) return null

  return (
    <div className="card">
      <h2>Today&apos;s weigh-in</h2>
      {todayWeightKg != null ? (
        <p style={{ margin: 0 }}>
          <strong>{formatWeight(todayWeightKg, unitPref)} ✓</strong>
          <span className="small muted">
            {' '}
            — logged in your solo log, counts in every group you&apos;re in.
          </span>
        </p>
      ) : (
        <form onSubmit={logWeight}>
          <div style={{ display: 'flex', gap: 8 }}>
            <input
              type="number"
              step="0.1"
              min="0"
              placeholder={`Weight (${unitPref})`}
              value={weight}
              onChange={(e) => setWeight(e.target.value)}
              style={{ flex: '1 1 0', minWidth: 130 }}
              aria-label="Today's weight"
            />
            <button className="btn" type="submit" disabled={busy} style={{ flex: '0 0 auto', width: 'auto' }}>
              {busy ? 'Logging…' : 'Log weight'}
            </button>
          </div>
          {msg && <p className="small">{msg}</p>}
        </form>
      )}
    </div>
  )
}
