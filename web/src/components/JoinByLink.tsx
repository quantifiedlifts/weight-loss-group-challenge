import { useEffect, useState } from 'react'
import type { Session } from '@supabase/supabase-js'
import { supabase } from '../lib/supabase'
import AuthForm from './AuthForm'

interface Props {
  token: string
  session: Session | null
  onJoined: (groupId: string) => void
  onBack: () => void
}

/**
 * /join/{token} (plan §6c): preview the group (name + member count) via
 * group_invite_preview, then sign the user in/up if needed and join via
 * join_group_by_token. No public group list — the link grants membership
 * to that one group only.
 */
export default function JoinByLink({ token, session, onJoined, onBack }: Props) {
  const [groupName, setGroupName] = useState('')
  const [memberCount, setMemberCount] = useState(0)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')
  const [joining, setJoining] = useState(false)

  useEffect(() => {
    async function load() {
      if (!supabase) return
      const { data, error } = await supabase.rpc('group_invite_preview', { p_token: token })
      if (error) {
        setError(error.message)
        setLoading(false)
        return
      }
      const rows = (data ?? []) as { group_name: string; member_count: number }[]
      if (rows.length === 0) {
        setError('This invite link is invalid or has been revoked. Ask the admin for a new one.')
        setLoading(false)
        return
      }
      setGroupName(rows[0].group_name)
      setMemberCount(rows[0].member_count)
      setLoading(false)
    }
    load()
  }, [token])

  async function join() {
    if (!supabase) return
    setError('')
    setJoining(true)
    const { data, error } = await supabase.rpc('join_group_by_token', { p_token: token })
    setJoining(false)
    if (error) {
      setError(error.message)
      return
    }
    onJoined(data as string)
  }

  if (loading) return <p className="muted">Loading invite…</p>

  if (error) {
    return (
      <div>
        <div className="error">{error}</div>
        <button className="btn btn-secondary" type="button" onClick={onBack}>
          Back to My Groups
        </button>
      </div>
    )
  }

  return (
    <div>
      <div className="card">
        <h2>You&apos;re invited to join</h2>
        <p style={{ margin: '0 0 4px' }}>
          <strong style={{ fontSize: 20 }}>{groupName}</strong>
        </p>
        <p className="small muted" style={{ margin: 0 }}>
          {memberCount} member{memberCount === 1 ? '' : 's'} in this group
        </p>
      </div>

      {!session ? (
        <div>
          <p className="small muted">
            Sign in or create an account to join <strong>{groupName}</strong>.
          </p>
          <AuthForm />
          <button className="btn btn-secondary" type="button" onClick={onBack}>
            Back to My Groups
          </button>
        </div>
      ) : (
        <div className="card">
          <p className="small" style={{ margin: '0 0 8px' }}>
            Signed in as {session.user.email}. Joining adds you to this group
            only.
          </p>
          <button className="btn" type="button" disabled={joining} onClick={() => void join()}>
            {joining ? 'Joining…' : `Join ${groupName}`}
          </button>
          <button className="btn btn-secondary" type="button" onClick={onBack}>
            Not now
          </button>
        </div>
      )}
    </div>
  )
}
