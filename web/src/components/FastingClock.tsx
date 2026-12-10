import { useEffect, useState } from 'react'
import type { User } from '@supabase/supabase-js'
import { supabase } from '../lib/supabase'
import type { Fast } from '../lib/types'
import { formatElapsed } from '../lib/units'

/**
 * Fasting clock (plan §6b): one open fast per user at a time, live
 * elapsed timer ticking on screen. The open fast also drives the
 * leaderboard fasting badge via the member_status view.
 */
export default function FastingClock({ user, onFastChange }: { user: User; onFastChange?: () => void }) {
  const [openFast, setOpenFast] = useState<Fast | null>(null)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)
  const [nowMs, setNowMs] = useState(Date.now())

  async function load() {
    if (!supabase) return
    const { data, error } = await supabase
      .from('fasts')
      .select('*')
      .eq('user_id', user.id)
      .is('ended_at', null)
      .order('started_at', { ascending: false })
      .limit(1)
      .maybeSingle()
    if (error) setError(error.message)
    else setOpenFast((data ?? null) as Fast | null)
    setLoading(false)
  }

  useEffect(() => {
    load()
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [])

  // Tick the live timer once a second while a fast is open.
  useEffect(() => {
    if (!openFast) return
    const t = setInterval(() => setNowMs(Date.now()), 1000)
    return () => clearInterval(t)
  }, [openFast])

  async function startFast() {
    if (!supabase) return
    setError('')
    setBusy(true)
    const { data, error } = await supabase
      .from('fasts')
      .insert({ user_id: user.id })
      .select('*')
      .single()
    setBusy(false)
    if (error) {
      setError(error.message)
      return
    }
    setOpenFast(data as Fast)
    setNowMs(Date.now())
    onFastChange?.()
  }

  async function stopFast() {
    if (!supabase || !openFast) return
    setError('')
    setBusy(true)
    const { error } = await supabase
      .from('fasts')
      .update({ ended_at: new Date().toISOString() })
      .eq('id', openFast.id)
      .eq('user_id', user.id)
    setBusy(false)
    if (error) {
      setError(error.message)
      return
    }
    setOpenFast(null)
    onFastChange?.()
  }

  if (loading) return <p className="muted">Loading fast…</p>

  return (
    <div>
      {error && <div className="error">{error}</div>}
      {openFast ? (
        <div>
          <div className="timer">{formatElapsed(openFast.started_at, nowMs)}</div>
          <p className="small muted" style={{ margin: '4px 0 0' }}>
            Fasting since{' '}
            {new Date(openFast.started_at).toLocaleString(undefined, {
              weekday: 'short',
              hour: 'numeric',
              minute: '2-digit',
            })}
            . Your groups can see you&apos;re fasting.
          </p>
          <button className="btn" type="button" onClick={stopFast} disabled={busy}>
            {busy ? 'Stopping…' : 'Stop fast'}
          </button>
        </div>
      ) : (
        <div>
          <p className="small muted" style={{ margin: '0 0 4px' }}>
            No fast running. Start one and the timer runs until you stop it.
          </p>
          <button className="btn" type="button" onClick={startFast} disabled={busy}>
            {busy ? 'Starting…' : 'Start a fast'}
          </button>
        </div>
      )}
    </div>
  )
}
