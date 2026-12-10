import { Fragment, useState } from 'react'
import type { User } from '@supabase/supabase-js'
import { supabase } from '../lib/supabase'
import type { CheckInActivity } from '../lib/types'
import { ACTIVITY_EMOJI, ACTIVITY_LABELS } from '../lib/types'

interface Props {
  user: User
  onCheckedIn: () => void
}

const ACTIVITIES: CheckInActivity[] = [
  'gym',
  'walk',
  'run',
  'swim',
  'bike',
  'hike',
  'yoga',
  'custom',
]

/**
 * Big one-tap check-in buttons (plan §6b). One tap inserts a
 * profile_check_ins row — it shows in every group the member is in.
 * Check-ins never affect ranking.
 */
export default function CheckInButtons({ user, onCheckedIn }: Props) {
  const [gymName, setGymName] = useState('')
  const [showGymName, setShowGymName] = useState(false)
  const [customLabel, setCustomLabel] = useState('')
  const [showCustom, setShowCustom] = useState(false)
  const [busy, setBusy] = useState<CheckInActivity | null>(null)
  const [error, setError] = useState('')
  const [notice, setNotice] = useState('')

  async function checkIn(activity: CheckInActivity) {
    if (!supabase) return
    setError('')
    setNotice('')
    setBusy(activity)
    const label = activity === 'custom' ? customLabel.trim() : ''
    const { error } = await supabase.from('profile_check_ins').insert({
      user_id: user.id,
      activity,
      gym_name: activity === 'gym' ? gymName.trim() || null : null,
      custom_label: activity === 'custom' ? label || null : null,
    })
    setBusy(null)
    if (error) {
      setError(error.message)
      return
    }
    setNotice(
      activity === 'custom'
        ? `Checked in — ${label}.`
        : `Checked in — ${ACTIVITY_LABELS[activity].toLowerCase()}.`,
    )
    setShowGymName(false)
    setGymName('')
    setShowCustom(false)
    setCustomLabel('')
    onCheckedIn()
  }

  return (
    <div>
      {error && <div className="error">{error}</div>}
      {notice && <div className="notice">{notice}</div>}
      <div className="checkin-grid">
        {ACTIVITIES.map((a) => (
          <Fragment key={a}>
            <button
              className="checkin-btn"
              type="button"
              disabled={busy !== null}
              onClick={() => {
                if (a === 'gym' && !showGymName) {
                  setShowGymName(true)
                  return
                }
                if (a === 'custom' && !showCustom) {
                  setShowCustom(true)
                  return
                }
                void checkIn(a)
              }}
            >
              <span className="checkin-emoji">{ACTIVITY_EMOJI[a]}</span>
              <span>{ACTIVITY_LABELS[a]}</span>
              {busy === a && <span className="small muted">…</span>}
            </button>
            {a === 'gym' && showGymName && (
              <div style={{ gridColumn: '1 / -1' }}>
                <label htmlFor="gym-name">Gym name (optional)</label>
                <input
                  id="gym-name"
                  type="text"
                  value={gymName}
                  onChange={(e) => setGymName(e.target.value)}
                  placeholder="e.g. Planet Fitness Maple Ridge"
                  autoComplete="off"
                />
                <p className="small muted">
                  Type the gym, then tap Check in at the gym.
                </p>
                <div className="btn-row">
                  <button
                    className="btn btn-secondary"
                    type="button"
                    onClick={() => {
                      setShowGymName(false)
                      setGymName('')
                    }}
                  >
                    Cancel
                  </button>
                  <button
                    className="btn"
                    type="button"
                    disabled={busy !== null}
                    onClick={() => void checkIn('gym')}
                  >
                    Check in at the gym
                  </button>
                </div>
              </div>
            )}
            {a === 'custom' && showCustom && (
              <div style={{ gridColumn: '1 / -1' }}>
                <label htmlFor="custom-activity">What did you do?</label>
                <input
                  id="custom-activity"
                  type="text"
                  value={customLabel}
                  onChange={(e) => setCustomLabel(e.target.value)}
                  placeholder="e.g. playing water polo"
                  autoComplete="off"
                />
                <p className="small muted">
                  Type what you did, then tap Log activity.
                </p>
                <div className="btn-row">
                  <button
                    className="btn btn-secondary"
                    type="button"
                    onClick={() => {
                      setShowCustom(false)
                      setCustomLabel('')
                    }}
                  >
                    Cancel
                  </button>
                  <button
                    className="btn"
                    type="button"
                    disabled={busy !== null || customLabel.trim() === ''}
                    onClick={() => void checkIn('custom')}
                  >
                    Log activity
                  </button>
                </div>
              </div>
            )}
          </Fragment>
        ))}
      </div>
    </div>
  )
}
