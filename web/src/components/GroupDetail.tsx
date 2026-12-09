import { useEffect, useState } from 'react'
import type { User } from '@supabase/supabase-js'
import { supabase } from '../lib/supabase'
import type { Group, GroupMember } from '../lib/types'
import { CADENCE_LABELS, RANKING_LABELS } from '../lib/types'
import { formatDate, nextWeighInDue } from '../lib/dates'

interface Props {
  user: User
  groupId: string
  onBack: () => void
}

/**
 * Group detail shell (Week 1): settings summary + member list, read-only.
 * Weigh-ins, leaderboard, pot and check-ins are Week 2.
 */
export default function GroupDetail({ user, groupId, onBack }: Props) {
  const [group, setGroup] = useState<Group | null>(null)
  const [members, setMembers] = useState<GroupMember[]>([])
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')

  useEffect(() => {
    async function load() {
      if (!supabase) return
      setLoading(true)
      setError('')
      const { data: g, error: gError } = await supabase
        .from('groups')
        .select('*')
        .eq('id', groupId)
        .single()
      if (gError || !g) {
        setError(gError?.message ?? 'Group not found.')
        setLoading(false)
        return
      }
      setGroup(g as Group)

      const { data: m, error: mError } = await supabase
        .from('group_members')
        .select('group_id, user_id, joined_at, profiles(display_name)')
        .eq('group_id', groupId)
        .order('joined_at', { ascending: true })
      if (mError) {
        setError(mError.message)
      } else {
        setMembers((m ?? []) as unknown as GroupMember[])
      }
      setLoading(false)
    }
    load()
  }, [groupId])

  if (loading) return <p className="muted">Loading group…</p>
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
  if (!group) return null

  const isAdmin = group.admin_id === user.id

  return (
    <div>
      <button className="link-btn" type="button" onClick={onBack}>
        ← My Groups
      </button>

      <div className="card" style={{ marginTop: 12 }}>
        <h2 style={{ marginBottom: 4 }}>{group.name}</h2>
        <div>
          <span className="badge">{group.status}</span>
          {isAdmin && <span className="badge accent">You are the admin</span>}
        </div>

        <h3>Settings</h3>
        <div className="summary" style={{ marginTop: 0 }}>
          <dl>
            <dt>Dates</dt>
            <dd>
              {formatDate(group.start_date)} – {formatDate(group.end_date)}
            </dd>
            <dt>Weigh-ins</dt>
            <dd>{CADENCE_LABELS[group.cadence]}</dd>
            <dt>Ranked by</dt>
            <dd>{RANKING_LABELS[group.ranking_metric]}</dd>
            <dt>Buy-in</dt>
            <dd>${(group.buy_in_cents / 100).toFixed(2)}</dd>
            <dt>Next weigh-in due</dt>
            <dd>
              {formatDate(
                nextWeighInDue(group.start_date, group.end_date, group.cadence),
              )}
            </dd>
            <dt>Invite code</dt>
            <dd>
              <strong>{group.invite_code}</strong>
            </dd>
            <dt>Group chat</dt>
            <dd>
              {group.group_chat_link ? (
                <a href={group.group_chat_link} target="_blank" rel="noreferrer">
                  Open group chat
                </a>
              ) : (
                'Not set'
              )}
            </dd>
            <dt>Pot note</dt>
            <dd>{group.pot_account_note || 'Not set'}</dd>
            <dt>Referral link</dt>
            <dd>
              {group.referral_link ? (
                <a href={group.referral_link} target="_blank" rel="noreferrer">
                  Wealthsimple referral
                </a>
              ) : (
                'Not set'
              )}
            </dd>
          </dl>
        </div>
        <p className="small muted" style={{ margin: '12px 0 0' }}>
          Share the invite code so friends can join. Weigh-ins, the leaderboard
          and the pot arrive in Week 2.
        </p>
      </div>

      <div className="card">
        <h2>Members ({members.length})</h2>
        {members.length === 0 && <p className="muted">No members yet.</p>}
        {members.map((m) => (
          <div key={m.user_id} className="member-row">
            <div>
              <div className="name">
                {m.profiles?.display_name ?? 'Member'}
                {m.user_id === user.id ? ' (you)' : ''}
              </div>
              <div className="sub">Joined {formatDate(m.joined_at.slice(0, 10))}</div>
            </div>
            {m.user_id === group.admin_id && <span className="badge accent">Admin</span>}
          </div>
        ))}
      </div>
    </div>
  )
}
