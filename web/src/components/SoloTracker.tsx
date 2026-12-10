import { useEffect, useState } from 'react'
import type { User } from '@supabase/supabase-js'
import { supabase } from '../lib/supabase'
import type { UnitPref } from '../lib/types'
import { displayToKg, formatWeight } from '../lib/units'
import { formatDate } from '../lib/dates'
import {
  SOLO_MEASURE_FIELDS,
  formatTotal,
  inchesDown,
  soloPctLost,
  todayIso,
  type SoloMeasurement,
  type SoloWeighIn,
} from '../lib/solo'

/**
 * Solo tracking — log weight weekly + measurements without being in a
 * group. Same % math as the groups, just you vs you. Starting weight is
 * the only required bit; measurements are optional, any subset.
 */
export default function SoloTracker({ user }: { user: User }) {
  const [unitPref, setUnitPref] = useState<UnitPref>('lbs')
  const [weighIns, setWeighIns] = useState<SoloWeighIn[]>([])
  const [measures, setMeasures] = useState<SoloMeasurement[]>([])
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')
  const [weight, setWeight] = useState('')
  const [wDate, setWDate] = useState(todayIso())
  const [wBusy, setWBusy] = useState(false)
  const [wMsg, setWMsg] = useState('')
  const [mValues, setMValues] = useState<Record<string, string>>({})
  const [mDate, setMDate] = useState(todayIso())
  const [mBusy, setMBusy] = useState(false)
  const [mMsg, setMMsg] = useState('')

  async function load() {
    if (!supabase) return
    const { data: prof } = await supabase
      .from('profiles')
      .select('unit_pref')
      .eq('id', user.id)
      .single()
    if (prof) setUnitPref((prof as { unit_pref: UnitPref }).unit_pref)
    const { data: w, error: wErr } = await supabase
      .from('solo_weigh_ins')
      .select('*')
      .eq('user_id', user.id)
      .order('weighed_on', { ascending: false })
      .limit(20)
    if (wErr) setError(wErr.message)
    else setWeighIns((w ?? []) as SoloWeighIn[])
    const { data: m, error: mErr } = await supabase
      .from('solo_measurements')
      .select('*')
      .eq('user_id', user.id)
      .order('measured_on', { ascending: false })
      .limit(20)
    if (mErr) setError(mErr.message)
    else setMeasures((m ?? []) as SoloMeasurement[])
    setLoading(false)
  }

  useEffect(() => {
    load()
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [])

  const firstW = weighIns.length > 0 ? weighIns[weighIns.length - 1] : null
  const latestW = weighIns.length > 0 ? weighIns[0] : null
  const firstM = measures.length > 0 ? measures[measures.length - 1] : null
  const latestM = measures.length > 0 ? measures[0] : null

  async function logWeight(e: React.FormEvent) {
    e.preventDefault()
    if (!supabase) return
    const n = parseFloat(weight)
    if (!n || n <= 0) {
      setWMsg('Enter a weight above 0.')
      return
    }
    setWBusy(true)
    setWMsg('')
    const { error } = await supabase.from('solo_weigh_ins').insert({
      user_id: user.id,
      weighed_on: wDate,
      weight_kg: Math.round(displayToKg(n, unitPref) * 100) / 100,
    })
    setWBusy(false)
    if (error) {
      setWMsg(
        error.message.includes('duplicate')
          ? 'Already logged that day — delete it below to re-log.'
          : error.message,
      )
      return
    }
    setWeight('')
    setWMsg('Logged.')
    load()
  }

  async function logMeasures(e: React.FormEvent) {
    e.preventDefault()
    if (!supabase) return
    const row: Record<string, number | null> = {}
    let any = false
    for (const f of SOLO_MEASURE_FIELDS) {
      const raw = mValues[f.key]?.trim()
      const n = raw ? parseFloat(raw) : NaN
      if (!Number.isNaN(n) && n > 0) {
        // Entered in inches when lbs, cm when kg; DB stores cm.
        row[f.key] = unitPref === 'kg' ? n : Math.round(n * 2.54 * 10) / 10
        any = true
      } else {
        row[f.key] = null
      }
    }
    if (!any) {
      setMMsg('Enter at least one measurement.')
      return
    }
    setMBusy(true)
    setMMsg('')
    const { error } = await supabase.from('solo_measurements').insert({
      user_id: user.id,
      measured_on: mDate,
      ...row,
    })
    setMBusy(false)
    if (error) {
      setMMsg(
        error.message.includes('duplicate')
          ? 'Already logged that day — delete it below to re-log.'
          : error.message,
      )
      return
    }
    setMValues({})
    setMMsg('Logged.')
    load()
  }

  async function removeWeighIn(id: string) {
    if (!supabase) return
    await supabase.from('solo_weigh_ins').delete().eq('id', id)
    load()
  }

  async function removeMeasure(id: string) {
    if (!supabase) return
    await supabase.from('solo_measurements').delete().eq('id', id)
    load()
  }

  function measureDisplay(m: SoloMeasurement, key: keyof SoloMeasurement): string {
    const v = m[key]
    if (typeof v !== 'number') return '—'
    return unitPref === 'kg' ? `${v.toFixed(1)}` : `${(v / 2.54).toFixed(1)}`
  }

  return (
    <div className="card">
      <h2>Log weight & measurements</h2>
      <p className="small muted" style={{ marginTop: -6 }}>
        Log your weight weekly and your measurements when you want. Same %
        math as the groups, just you vs you. Starting weight is the only
        required bit — measurements are optional. Your weigh-ins here also
        count in every group you&apos;re in.
      </p>
      {loading && <p className="muted">Loading your solo log…</p>}
      {error && <div className="error">{error}</div>}

      {!loading && latestW && firstW && (
        <p>
          <strong>
            {formatWeight(latestW.weight_kg, unitPref)} ·{' '}
            {soloPctLost(firstW, latestW) >= 0 ? '−' : '+'}
            {Math.abs(soloPctLost(firstW, latestW)).toFixed(2)}% from your
            first solo weigh-in
          </strong>
        </p>
      )}
      {!loading && latestM && firstM && (
        <p>
          <strong>
            Total {formatTotal(latestM, unitPref)} · down{' '}
            {inchesDown(firstM, latestM).toFixed(1)}{' '}
            {unitPref === 'kg' ? 'cm' : 'in'} so far
          </strong>
        </p>
      )}

      <form onSubmit={logWeight}>
        <label>Log weight</label>
        <div style={{ display: 'flex', gap: 8 }}>
          <input
            type="number"
            step="0.1"
            min="0"
            placeholder={`Weight (${unitPref})`}
            value={weight}
            onChange={(e) => setWeight(e.target.value)}
            style={{ flex: '1 1 0', minWidth: 130 }}
          />
          <input
            type="date"
            value={wDate}
            onChange={(e) => setWDate(e.target.value)}
            style={{ flex: '0 0 150px', width: 150 }}
          />
        </div>
        <button className="btn btn-primary" type="submit" disabled={wBusy}>
          {wBusy ? 'Logging…' : 'Log weight'}
        </button>
        {wMsg && <p className="small">{wMsg}</p>}
      </form>

      <form onSubmit={logMeasures} style={{ marginTop: 16 }}>
        <label>
          Log measurements (optional — {unitPref === 'kg' ? 'cm' : 'in'})
        </label>
        <div style={{ display: 'flex', flexWrap: 'wrap', gap: 8 }}>
          {SOLO_MEASURE_FIELDS.map((f) => (
            <input
              key={f.key}
              type="number"
              step="0.1"
              min="0"
              placeholder={f.label}
              value={mValues[f.key] ?? ''}
              onChange={(e) =>
                setMValues((v) => ({ ...v, [f.key]: e.target.value }))
              }
              style={{ flex: '1 1 30%' }}
            />
          ))}
          <input
            type="date"
            value={mDate}
            onChange={(e) => setMDate(e.target.value)}
            style={{ flex: '0 0 150px', width: 150 }}
          />
        </div>
        <button className="btn" type="submit" disabled={mBusy}>
          {mBusy ? 'Logging…' : 'Log measurements'}
        </button>
        {mMsg && <p className="small">{mMsg}</p>}
      </form>

      {weighIns.length > 0 && (
        <>
          <h3 style={{ marginTop: 16 }}>Solo weigh-ins</h3>
          {weighIns.map((w) => (
            <div className="list-row" key={w.id}>
              <div>
                <div className="row-title">{formatDate(w.weighed_on)}</div>
                <div className="row-meta">
                  {formatWeight(w.weight_kg, unitPref)}
                  {firstW &&
                    w.id !== firstW.id &&
                    ` · ${(((firstW.weight_kg - w.weight_kg) / firstW.weight_kg) * 100).toFixed(2)}% from start`}
                </div>
              </div>
              <button
                className="link-btn"
                type="button"
                onClick={() => removeWeighIn(w.id)}
              >
                Delete
              </button>
            </div>
          ))}
        </>
      )}

      {measures.length > 0 && (
        <>
          <h3 style={{ marginTop: 16 }}>Solo measurements</h3>
          {measures.map((m) => (
            <div className="list-row" key={m.id} style={{ display: 'block' }}>
              <div className="row-title">{formatDate(m.measured_on)}</div>
              <div className="row-meta">
                {SOLO_MEASURE_FIELDS.map((f) => (
                  <span key={f.key} style={{ marginRight: 8 }}>
                    {f.label} {measureDisplay(m, f.key)}
                  </span>
                ))}
              </div>
              <div className="row-meta">
                Total {formatTotal(m, unitPref)}
                <button
                  className="link-btn"
                  type="button"
                  style={{ marginLeft: 8 }}
                  onClick={() => removeMeasure(m.id)}
                >
                  Delete
                </button>
              </div>
            </div>
          ))}
        </>
      )}
    </div>
  )
}
