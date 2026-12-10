import { useState } from 'react'
import type { User } from '@supabase/supabase-js'
import { supabase } from '../lib/supabase'
import type { Group, GroupMember } from '../lib/types'
import { formatDate } from '../lib/dates'
import Avatar from './Avatar'

interface Props {
  group: Group
  user: User
  members: GroupMember[]
  isAdmin: boolean
  adminIds: string[]
  onMembersChanged: () => void
}

/** Members (plan §8): member list; admin removes members. */
export default function MembersScreen({ group, user, members, isAdmin, adminIds, onMembersChanged }: Props) {
  const [error, setError] = useState('')
  const [busy, setBusy] = useState<string | null>(null)

  async function removeMember(memberUserId: string, name: string) {
    if (!supabase || !isAdmin) return
    if (!window.confirm(`Remove ${name} from ${group.name}? They will lose access to the group at once.`)) {
      return
    }
    setError('')
    setBusy(memberUserId)
    const { error } = await supabase
      .from('group_members')
      .delete()
      .eq('group_id', group.id)
      .eq('user_id', memberUserId)
    setBusy(null)
    if (error) {
      setError(error.message)
      return
    }
    onMembersChanged()
  }

  return (
    <div className="card">
      <h2>Members ({members.length})</h2>
      {error && <div className="error">{error}</div>}
      {members.length === 0 && <p className="muted">No members yet.</p>}
      {members.map((m) => (
        <div key={m.user_id} className="member-row">
          <Avatar
            name={m.profiles?.display_name ?? 'Member'}
            avatarUrl={m.profiles?.avatar_url ?? null}
            size={36}
          />
          <div style={{ flex: 1, minWidth: 0 }}>
            <div className="name">
              {m.profiles?.display_name ?? 'Member'}
              {m.user_id === user.id ? ' (you)' : ''}
            </div>
            <div className="sub">Joined {formatDate(m.joined_at.slice(0, 10))}</div>
          </div>
          <div style={{ display: 'flex', gap: 8, alignItems: 'center' }}>
            {m.user_id === group.admin_id && <span className="badge accent">Admin</span>}
            {m.user_id !== group.admin_id && adminIds.includes(m.user_id) && (
              <span className="badge accent">Co-admin</span>
            )}
            {/* Admins can't remove other admins — demote them in Settings first. */}
            {isAdmin && m.user_id !== user.id && !adminIds.includes(m.user_id) && (
              <button
                className="link-btn"
                type="button"
                disabled={busy === m.user_id}
                onClick={() =>
                  void removeMember(m.user_id, m.profiles?.display_name ?? 'Member')
                }
              >
                Remove
              </button>
            )}
          </div>
        </div>
      ))}
      {isAdmin && (
        <p className="small muted" style={{ margin: '12px 0 0' }}>
          Share the invite link (in Group Settings) to add members.
        </p>
      )}
    </div>
  )
}
