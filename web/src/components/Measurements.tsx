import { useEffect, useState } from 'react'
import type { User } from '@supabase/supabase-js'
import { supabase } from '../lib/supabase'
import type { Group, Measurement } from '../lib/types'
import { formatDate } from '../lib/dates'

interface Props {
  group: Group
  user: User
}

const FIELDS: { key: keyof Measurement; label: string }[] = [
  { key: 'waist_cm', label: 'Waist (cm)' },
  { key: 'chest_cm', label: 'Chest (cm)' },
  { key: 'hips_cm', label: 'Hips (cm)' },
  { key: 'arm_cm', label: 'Arm (cm)' },
  { key: 'thigh_cm', label: 'Thigh (cm)' },
  { key: 'neck_cm', label: 'Neck (cm)' },
]

/** Measurements (plan §8): log any subset, history list of your entries. */
export default function Measurements({ group, user }: Props) {
  const [values, setValues] = useState<Record<string, string>>({})
  const [history, setHistory] = useState<Measurement[]>([])
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')
  const [notice, setNotice] = useState('')
  const [busy, setBusy] = useState(false)

  async function loadHistory() {
    if (!supabase) return
    const { data, error } = await supabase
      .from('measurements')
      .select('*')
      .eq('group_id', group.id)
      .eq('user_id', user.id)
      .order('recorded_at', { ascending: false })
      .limit(20)
    if (error) setError(error.message)
    else setHistory((data ?? []) as Measurement[])
    setLoading(false)
  }

  useEffect(() => {
    loadHistory()
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [group.id])

  function setField(key: string, value: string) {
    setValues((v) => ({ ...v, [key]: value }))
  }

  async function submit(e: React.FormEvent) {
    e.preventDefault()
    if (!supabase) return
    const row: Record<string, number | null> = {}
    let any = false
    for (const f of FIELDS) {
      const raw = values[f.key]?.trim()
      const n = raw ? parseFloat(raw) : NaN
      if (raw && (!Number.isFinite(n) || n <= 0)) {
        setError(`${f.label} must be a number above zero.`)
        return
      }
      if (Number.isFinite(n)) {
        row[f.key] = Math.round(n * 10) / 10
        any = true
      } else {
        row[f.key] = null
      }
    }
    if (!any) {
      setError('Enter at least one measurement.')
      return
    }
    setError('')
    setNotice('')
    setBusy(true)
    const { error } = await supabase.from('measurements').insert({
      group_id: group.id,
      user_id: user.id,
      ...row,
    })
    setBusy(false)
    if (error) {
      setError(error.message)
      return
    }
    setValues({})
    setNotice('Measurements logged.')
    await loadHistory()
  }

  function formatRow(m: Measurement): string {
    const parts: string[] = []
    for (const f of FIELDS) {
      const v = m[f.key]
      if (v != null) parts.push(`${f.label.split(' ')[0]} ${v} cm`)
    }
    return parts.join(' · ') || 'No values'
  }

  return (
    <div>
      <div className="card">
        <h2>Log measurements</h2>
        <p className="small muted" style={{ margin: '0 0 8px' }}>
          All optional — log only what you measure.
        </p>
        {error && <div className="error">{error}</div>}
        {notice && <div className="notice">{notice}</div>}
        <form onSubmit={submit}>
          {FIELDS.map((f) => (
            <div key={f.key}>
              <label htmlFor={`m-${f.key}`}>{f.label}</label>
              <input
                id={`m-${f.key}`}
                type="number"
                min={0}
                step="0.1"
                inputMode="decimal"
                value={values[f.key] ?? ''}
                onChange={(e) => setField(f.key, e.target.value)}
                placeholder="—"
              />
            </div>
          ))}
          <button className="btn" type="submit" disabled={busy}>
            {busy ? 'Saving…' : 'Log measurements'}
          </button>
        </form>
      </div>

      <div className="card">
        <h2>History</h2>
        {loading && <p className="muted">Loading…</p>}
        {!loading && history.length === 0 && (
          <p className="muted">No measurements logged yet.</p>
        )}
        {history.map((m) => (
          <div key={m.id} className="member-row">
            <div>
              <div className="name">{formatRow(m)}</div>
              <div className="sub">{formatDate(m.recorded_at.slice(0, 10))}</div>
            </div>
          </div>
        ))}
      </div>
    </div>
  )
}
