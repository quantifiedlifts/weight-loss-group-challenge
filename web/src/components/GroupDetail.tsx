import { useEffect, useState } from 'react'
import type { User } from '@supabase/supabase-js'
import { supabase } from '../lib/supabase'
import type { Group, GroupMember, Profile } from '../lib/types'
import { CADENCE_LABELS, RANKING_LABELS } from '../lib/types'
import { formatDate } from '../lib/dates'
import { formatMoney } from '../lib/units'
import GroupHome from './GroupHome'
import WeighIn from './WeighIn'
import ActivityFeed from './ActivityFeed'
import Measurements from './Measurements'
import PotScreen from './PotScreen'
import MembersScreen from './MembersScreen'
import GroupSettings from './GroupSettings'
import Avatar from './Avatar'

interface Props {
  user: User
  groupId: string
  onBack: () => void
}

type Tab = 'home' | 'weighin' | 'feed' | 'measure' | 'pot' | 'members' | 'settings'

const TABS: { id: Tab; label: string }[] = [
  { id: 'home', label: 'Home' },
  { id: 'weighin', label: 'Weigh In' },
  { id: 'feed', label: 'Feed' },
  { id: 'measure', label: 'Measure' },
  { id: 'pot', label: 'Pot' },
  { id: 'members', label: 'Members' },
  { id: 'settings', label: 'Settings' },
]

/**
 * Group detail — tabbed shell. Each tab is its own component and fetches
 * its own data on mount, so switching tabs always shows fresh data.
 * Navigation is by group id; a user can be in many groups.
 */
export default function GroupDetail({ user, groupId, onBack }: Props) {
  const [group, setGroup] = useState<Group | null>(null)
  const [members, setMembers] = useState<GroupMember[]>([])
  const [adminIds, setAdminIds] = useState<string[]>([])
  const [profile, setProfile] = useState<Profile | null>(null)
  const [tab, setTab] = useState<Tab>('home')
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')

  async function loadGroup() {
    if (!supabase) return
    const { data: g, error: gError } = await supabase
      .from('groups')
      .select('*')
      .eq('id', groupId)
      .single()
    if (gError || !g) {
      setError(gError?.message ?? 'Group not found.')
      return
    }
    setGroup(g as Group)
  }

  async function loadMembers() {
    if (!supabase) return
    const { data: m, error: mError } = await supabase
      .from('group_members')
      .select('group_id, user_id, joined_at, profiles(display_name, avatar_url)')
      .eq('group_id', groupId)
      .order('joined_at', { ascending: true })
    if (mError) setError(mError.message)
    else setMembers((m ?? []) as unknown as GroupMember[])
  }

  // Admins (015): group_admins holds every admin — primary + co-admins.
  // groups.admin_id is only the primary admin now.
  async function loadAdmins() {
    if (!supabase) return
    const { data } = await supabase
      .from('group_admins')
      .select('user_id')
      .eq('group_id', groupId)
    setAdminIds(((data ?? []) as { user_id: string }[]).map((r) => r.user_id))
  }

  useEffect(() => {
    async function load() {
      if (!supabase) return
      setLoading(true)
      setError('')
      await loadGroup()
      await loadMembers()
      await loadAdmins()
      const { data: p } = await supabase
        .from('profiles')
        .select('*')
        .eq('id', user.id)
        .single()
      setProfile((p ?? null) as Profile | null)
      setLoading(false)
    }
    load()
    // eslint-disable-next-line react-hooks/exhaustive-deps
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

  // Admin = in group_admins (primary or co-admin). Primary admin is
  // groups.admin_id; co-admins are the other rows in group_admins.
  const isAdmin = adminIds.includes(user.id)
  const isPrimaryAdmin = group.admin_id === user.id
  const unitPref = profile?.unit_pref ?? 'lbs'
  const isSupport = group.kind === 'support'
  const isClosed = group.status === 'closed'
  // Closed groups are read-only: leaderboard + members only.
  // Support groups have no pot. Settings is admin-only (015).
  const visibleTabs = TABS.filter((t) => {
    if (isClosed && t.id !== 'home' && t.id !== 'members') return false
    if (isSupport && t.id === 'pot') return false
    if (!isAdmin && t.id === 'settings') return false
    return true
  })

  return (
    <div>
      <button className="link-btn" type="button" onClick={onBack}>
        ← My Groups
      </button>

      <div style={{ marginTop: 12 }}>
        <div style={{ display: 'flex', alignItems: 'flex-start', gap: 12 }}>
          <Avatar name={group.name} avatarUrl={group.avatar_url} size={56} />
          <div style={{ flex: 1, minWidth: 0 }}>
            <h2 style={{ margin: '0 0 4px', fontSize: 28 }}>{group.name}</h2>
            <div>
              <span className="badge">{group.status}</span>
              <span className="badge">{isSupport ? 'Support group' : 'Competition'}</span>
              {isPrimaryAdmin && <span className="badge accent">You are the admin</span>}
              {isAdmin && !isPrimaryAdmin && <span className="badge accent">You are a co-admin</span>}
              {group.winner_id && <span className="badge accent">Finished</span>}
            </div>
          </div>
          {isAdmin && (
          <button
            className="btn btn-secondary"
            type="button"
            aria-label="Group settings"
            title="Group settings"
            style={{ flex: '0 0 auto', width: 'auto', marginTop: 0, padding: '8px 12px', fontSize: 20 }}
            onClick={() => setTab('settings')}
          >
            ⚙️
          </button>
          )}
        </div>
        <p className="small muted" style={{ margin: '8px 0 0' }}>
          {isSupport ? (
            <>
              Started {formatDate(group.start_date)} · No end date · Weigh in
              whenever · Ranked by {RANKING_LABELS[group.ranking_metric]}
            </>
          ) : (
            <>
              {formatDate(group.start_date)} –{' '}
              {group.end_date ? formatDate(group.end_date) : 'no end date'} ·{' '}
              {CADENCE_LABELS[group.cadence]} · Ranked by{' '}
              {RANKING_LABELS[group.ranking_metric]} · Buy-in{' '}
              {formatMoney(group.buy_in_cents)}
            </>
          )}
          {group.group_chat_link && (
            <>
              {' · '}
              <a href={group.group_chat_link} target="_blank" rel="noreferrer">
                Group chat
              </a>
            </>
          )}
        </p>
        {isClosed && (
          <p className="small" style={{ margin: '8px 0 0' }}>
            This group is closed. Members keep their profiles and history, but
            nothing new can be added.
          </p>
        )}
      </div>

      <div className="tabs" role="tablist">
        {visibleTabs.map((t) => (
          <button
            key={t.id}
            type="button"
            role="tab"
            className={tab === t.id ? 'tab-btn selected' : 'tab-btn'}
            onClick={() => setTab(t.id)}
          >
            {t.label}
          </button>
        ))}
      </div>

      {tab === 'home' && (
        <GroupHome group={group} user={user} profile={profile} isAdmin={isAdmin} onLeft={onBack} onGoToPot={() => setTab('pot')} />
      )}
      {tab === 'weighin' && (
        <WeighIn key="weighin" group={group} user={user} profile={profile} />
      )}
      {tab === 'feed' && (
        <ActivityFeed key="feed" group={group} user={user} profileUnitPref={unitPref} />
      )}
      {tab === 'measure' && <Measurements key="measure" group={group} user={user} />}
      {tab === 'pot' && (
        <PotScreen
          key="pot"
          group={group}
          user={user}
          members={members}
          isAdmin={isAdmin}
        />
      )}
      {tab === 'members' && (
        <MembersScreen
          key="members"
          group={group}
          user={user}
          members={members}
          isAdmin={isAdmin}
          adminIds={adminIds}
          onMembersChanged={() => void loadMembers()}
        />
      )}
      {tab === 'settings' && (
        <GroupSettings
          key="settings"
          group={group}
          user={user}
          isAdmin={isAdmin}
          isPrimaryAdmin={isPrimaryAdmin}
          adminIds={adminIds}
          onLeft={onBack}
          onGroupChanged={() => {
            void loadGroup()
            void loadMembers()
            void loadAdmins()
          }}
        />
      )}
    </div>
  )
}
