import { useEffect, useState } from 'react'
import type { User } from '@supabase/supabase-js'
import { supabase } from '../lib/supabase'
import type { Cadence, Group, LeaderboardEntry, RankingMetric } from '../lib/types'
import { CADENCE_LABELS, RANKING_LABELS } from '../lib/types'
import { addDays, formatDate, nextJan2, toISODate } from '../lib/dates'
import { processAvatarFile } from '../lib/avatar'
import Avatar from './Avatar'

interface Props {
  group: Group
  user: User
  isAdmin: boolean
  isPrimaryAdmin: boolean
  adminIds: string[]
  onLeft: () => void
  onGroupChanged: () => void
}

const CADENCES: Cadence[] = ['daily', 'weekly', 'biweekly', 'monthly']
const METRICS: RankingMetric[] = ['percent', 'lbs']

/**
 * Group Settings (admin only, plan §3/§7). Editable within the DB locks:
 * cadence / ranking metric / start date are frozen once the start date
 * has passed, the end date can only be extended, and the buy-in is frozen
 * after the first payment is marked paid. The DB trigger enforces all of
 * this too — the UI just reflects it. Admin can close the competition
 * (keep the group open as a support group, or close it for good) and
 * declare the winner, start a new competition in a finished group, and
 * regenerate the invite link.
 */
export default function GroupSettings({ group, user, isAdmin, isPrimaryAdmin, adminIds, onLeft, onGroupChanged }: Props) {
  const today = toISODate(new Date())
  const started = group.start_date <= today
  const isFinished = group.status === 'finished'
  const isClosed = group.status === 'closed'
  const isSupport = group.kind === 'support'

  const [cadence, setCadence] = useState<Cadence>(group.cadence)
  const [rankingMetric, setRankingMetric] = useState<RankingMetric>(group.ranking_metric)
  const [startDate, setStartDate] = useState(group.start_date)
  const [endDate, setEndDate] = useState(group.end_date ?? '')
  const [buyIn, setBuyIn] = useState((group.buy_in_cents / 100).toFixed(2))
  const [groupChatLink, setGroupChatLink] = useState(group.group_chat_link)
  const [potAccountNote, setPotAccountNote] = useState(group.pot_account_note)
  const [referralLink, setReferralLink] = useState(group.referral_link)
  const [paidCount, setPaidCount] = useState(0)
  const [winnerId, setWinnerId] = useState('')
  const [candidates, setCandidates] = useState<LeaderboardEntry[]>([])
  const [winnerName, setWinnerName] = useState('')
  const [error, setError] = useState('')
  const [notice, setNotice] = useState('')
  const [busy, setBusy] = useState(false)
  const [inviteToken, setInviteToken] = useState(group.invite_token)
  const [copied, setCopied] = useState(false)
  const [avatarBusy, setAvatarBusy] = useState(false)
  // New competition (finished groups only).
  const [newStart, setNewStart] = useState(nextJan2())
  const [newDuration, setNewDuration] = useState(90)
  const [newCadence, setNewCadence] = useState<Cadence>('weekly')
  const [newRanking, setNewRanking] = useState<RankingMetric>('percent')
  const [newBuyIn, setNewBuyIn] = useState('0')
  // Leave group + pass admin (010). Members are joined_at order, so the
  // first remaining member is the longest-standing one.
  const [members, setMembers] = useState<
    { user_id: string; joined_at: string; display_name: string }[]
  >([])
  const [leaveTo, setLeaveTo] = useState('')
  const [passTo, setPassTo] = useState('')
  const [leaveError, setLeaveError] = useState('')
  const [passError, setPassError] = useState('')
  const [passNotice, setPassNotice] = useState('')
  // Co-admins (015): promote / demote members.
  const [coAdminError, setCoAdminError] = useState('')
  const [coAdminNotice, setCoAdminNotice] = useState('')
  const [coAdminBusy, setCoAdminBusy] = useState('')
  const others = members.filter((m) => m.user_id !== user.id)

  const buyInLocked = paidCount > 0
  const inviteLink = `https://weightlossgroupchallenge.com/join/${inviteToken}`

  useEffect(() => {
    async function load() {
      if (!supabase) return
      const { data: potRows } = await supabase
        .from('pot_payments')
        .select('status')
        .eq('group_id', group.id)
        .eq('status', 'paid')
      setPaidCount(((potRows ?? []) as { status: string }[]).length)

      const { data: rows } = await supabase
        .from('leaderboard_entries')
        .select('*')
        .eq('group_id', group.id)
      const withWeighIn = ((rows ?? []) as LeaderboardEntry[]).filter(
        (r) => r.percent_lost != null || r.lost_kg != null,
      )
      withWeighIn.sort((a, b) => {
        const av = group.ranking_metric === 'percent' ? a.percent_lost : a.lost_kg
        const bv = group.ranking_metric === 'percent' ? b.percent_lost : b.lost_kg
        return (bv ?? -Infinity) - (av ?? -Infinity)
      })
      setCandidates(withWeighIn)
      if (withWeighIn.length > 0) setWinnerId(group.winner_id ?? withWeighIn[0].user_id)
      if (group.winner_id) {
        const w = ((rows ?? []) as LeaderboardEntry[]).find((r) => r.user_id === group.winner_id)
        if (w) setWinnerName(w.display_name)
      }

      // Members for the leave / pass-admin pickers, longest-standing first.
      const { data: memberRows } = await supabase
        .from('group_members')
        .select('user_id, joined_at, profiles(display_name)')
        .eq('group_id', group.id)
        .order('joined_at', { ascending: true })
      const ms = (
        (memberRows ?? []) as unknown as {
          user_id: string
          joined_at: string
          profiles: { display_name: string } | null
        }[]
      ).map((m) => ({
        user_id: m.user_id,
        joined_at: m.joined_at,
        display_name: m.profiles?.display_name ?? 'Member',
      }))
      setMembers(ms)
      const rest = ms.filter((m) => m.user_id !== user.id)
      if (rest.length > 0) {
        setLeaveTo(rest[0].user_id)
        setPassTo(rest[0].user_id)
      }
    }
    load()
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [group.id])

  async function save(e: React.FormEvent) {
    e.preventDefault()
    if (!supabase) return
    if (!isSupport) {
      if (!endDate) {
        setError('Pick an end date.')
        return
      }
      if (group.end_date && endDate < group.end_date) {
        setError('The end date can only be extended, never shortened.')
        return
      }
      if (endDate < today) {
        setError('The end date can’t be in the past.')
        return
      }
    }
    const buyInCents = Math.max(0, Math.round((parseFloat(buyIn) || 0) * 100))
    setError('')
    setNotice('')
    setBusy(true)
    const { error } = await supabase
      .from('groups')
      .update({
        cadence,
        ranking_metric: rankingMetric,
        start_date: startDate,
        ...(isSupport ? {} : { end_date: endDate }),
        buy_in_cents: buyInCents,
        group_chat_link: groupChatLink.trim(),
        pot_account_note: potAccountNote.trim(),
        referral_link: referralLink.trim(),
      })
      .eq('id', group.id)
    setBusy(false)
    if (error) {
      setError(error.message)
      return
    }
    setNotice('Settings saved.')
    onGroupChanged()
  }

  async function regenerate() {
    if (!supabase) return
    if (
      !window.confirm(
        'Regenerate the invite link? The old link stops working immediately.',
      )
    ) {
      return
    }
    setError('')
    const { data, error } = await supabase.rpc('regenerate_group_invite_token', {
      p_group_id: group.id,
    })
    if (error) {
      setError(error.message)
      return
    }
    setInviteToken(data as string)
    setNotice('Invite link regenerated. The old link no longer works.')
    onGroupChanged()
  }

  async function copyLink() {
    try {
      await navigator.clipboard.writeText(inviteLink)
      setCopied(true)
      setTimeout(() => setCopied(false), 2000)
    } catch {
      setError('Could not copy — copy the link manually.')
    }
  }

  // Group picture (013): same flow as the profile photo — downscale to
  // 256px JPEG, same 'avatars' bucket under groups/<id>/avatar.jpg.
  // Storage policy + groups RLS both require the admin.
  async function uploadGroupPicture(file: File) {
    if (!supabase) return
    setError('')
    setNotice('')
    setAvatarBusy(true)
    try {
      const blob = await processAvatarFile(file)
      const path = `groups/${group.id}/avatar.jpg`
      const { error: upErr } = await supabase.storage
        .from('avatars')
        .upload(path, blob, { upsert: true, contentType: 'image/jpeg' })
      if (upErr) throw new Error(upErr.message)
      const { data } = supabase.storage.from('avatars').getPublicUrl(path)
      // Cache-bust so a replaced photo shows at once instead of the old one.
      const url = `${data.publicUrl}?v=${Date.now()}`
      const { error: dbErr } = await supabase
        .from('groups')
        .update({ avatar_url: url })
        .eq('id', group.id)
      if (dbErr) throw new Error(dbErr.message)
      setNotice('Group picture updated.')
      onGroupChanged()
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not upload that photo.')
    }
    setAvatarBusy(false)
  }

  async function removeGroupPicture() {
    if (!supabase) return
    setError('')
    setNotice('')
    setAvatarBusy(true)
    try {
      await supabase.storage.from('avatars').remove([`groups/${group.id}/avatar.jpg`])
      const { error: dbErr } = await supabase
        .from('groups')
        .update({ avatar_url: null })
        .eq('id', group.id)
      if (dbErr) throw new Error(dbErr.message)
      setNotice('Group picture removed.')
      onGroupChanged()
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not remove that photo.')
    }
    setAvatarBusy(false)
  }

  async function closeGroup(keepOpen: boolean) {
    if (!supabase || !winnerId) return
    const winner = candidates.find((c) => c.user_id === winnerId)
    const name = winner?.display_name ?? 'this member'
    if (
      !window.confirm(
        keepOpen
          ? `Close ${group.name} and declare ${name} the winner? The competition ends, but the group stays open — members can keep weighing in and checking in.`
          : `Close ${group.name} for good and declare ${name} the winner? Members keep their profiles and history, but nothing new can be added.`,
      )
    ) {
      return
    }
    setError('')
    setBusy(true)
    const { error } = await supabase
      .from('groups')
      .update({
        status: keepOpen ? 'finished' : 'closed',
        winner_id: winnerId,
      })
      .eq('id', group.id)
    setBusy(false)
    if (error) {
      setError(error.message)
      return
    }
    setNotice(
      keepOpen
        ? 'Competition closed — winner declared. The group stays open as a support group.'
        : 'Group closed for good — winner declared.',
    )
    onGroupChanged()
  }

  async function closeSupportGroup() {
    if (!supabase) return
    if (
      !window.confirm(
        `Close ${group.name} for good? Members keep their profiles and history, but nothing new can be added.`,
      )
    ) {
      return
    }
    setError('')
    setBusy(true)
    const { error } = await supabase
      .from('groups')
      .update({ status: 'closed' })
      .eq('id', group.id)
    setBusy(false)
    if (error) {
      setError(error.message)
      return
    }
    setNotice('Group closed for good.')
    onGroupChanged()
  }

  async function startNewCompetition() {
    if (!supabase) return
    const start = newStart
    const end = newDuration >= 1 ? addDays(newStart, newDuration) : ''
    if (!start || !end || end <= start) {
      setError('Pick a start date and a duration of at least 1 day.')
      return
    }
    const newBuyInCents = Math.max(0, Math.round((parseFloat(newBuyIn) || 0) * 100))
    if (
      !window.confirm(
        `Start a new competition from ${formatDate(start)} to ${formatDate(end)}? The leaderboard restarts — everyone's starting weight becomes their first weigh-in of the new competition. The pot resets to unpaid.`,
      )
    ) {
      return
    }
    setError('')
    setNotice('')
    setBusy(true)
    const { error } = await supabase
      .from('groups')
      .update({
        status: 'active',
        winner_id: null,
        start_date: start,
        end_date: end,
        cadence: newCadence,
        ranking_metric: newRanking,
        buy_in_cents: newBuyInCents,
      })
      .eq('id', group.id)
    if (error) {
      setError(error.message)
      setBusy(false)
      return
    }
    // Pot resets: everyone unpaid for the new competition.
    const { error: potError } = await supabase
      .from('pot_payments')
      .update({ status: 'unpaid', marked_by: null, marked_at: null })
      .eq('group_id', group.id)
    setBusy(false)
    if (potError) {
      setError(potError.message)
      return
    }
    setNotice('New competition started.')
    onGroupChanged()
  }

        async function leaveGroup() {
    if (!supabase) return
    setLeaveError('')
    if (isPrimaryAdmin && others.length > 0) {
      // Primary admin leaves: pass admin first (longest-standing member is
      // pre-selected), then remove the old admin's membership.
      const next = others.find((m) => m.user_id === leaveTo) ?? others[0]
      if (
        !window.confirm(
          `Leave ${group.name} and pass admin to ${next.display_name}? You’ll stop appearing in this group. Your profile, weigh-ins and check-ins stay on your profile.`,
        )
      ) {
        return
      }
      setBusy(true)
      const { error: tError } = await supabase.rpc('transfer_admin', {
        p_group_id: group.id,
        p_new_admin_id: next.user_id,
      })
      if (tError) {
        setLeaveError(tError.message)
        setBusy(false)
        return
      }
    } else if (isPrimaryAdmin) {
      // Sole member: leaving closes the group for good instead.
      if (
        !window.confirm(
          `You’re the only member. Leaving closes ${group.name} for good — members keep their profiles and history, but nothing new can be added. Leave?`,
        )
      ) {
        return
      }
      setBusy(true)
      const { error: cError } = await supabase
        .from('groups')
        .update({ status: 'closed' })
        .eq('id', group.id)
      if (cError) {
        setLeaveError(cError.message)
        setBusy(false)
        return
      }
    } else {
      // Co-admin leaving: other admins remain, so no transfer is
      // needed — the last admin can never get here, because the
      // primary admin must pass admin on first (branch above).
      if (
        !window.confirm(
          `Leave ${group.name}? You’ll stop appearing in this group. Your profile, weigh-ins and check-ins stay on your profile.`,
        )
      ) {
        return
      }
      setBusy(true)
    }
    // Self-delete is allowed by the "members deletable by self or admin"
    // policy — no migration needed.
    const { error: dError } = await supabase
      .from('group_members')
      .delete()
      .eq('group_id', group.id)
      .eq('user_id', user.id)
    setBusy(false)
    if (dError) {
      setLeaveError(dError.message)
      return
    }
    onLeft()
  }

  async function passAdmin() {
    if (!supabase || !isPrimaryAdmin || others.length === 0) return
    const next = others.find((m) => m.user_id === passTo) ?? others[0]
    if (
      !window.confirm(
        `Pass admin of ${group.name} to ${next.display_name}? You’ll stay a member, but ${next.display_name} will run the group.`,
      )
    ) {
      return
    }
    setPassError('')
    setPassNotice('')
    setBusy(true)
    const { error } = await supabase.rpc('transfer_admin', {
      p_group_id: group.id,
      p_new_admin_id: next.user_id,
    })
    setBusy(false)
    if (error) {
      setPassError(error.message)
      return
    }
    setPassNotice(`Admin passed to ${next.display_name}.`)
    onGroupChanged()
  }

  // Co-admins (015): any admin can promote a member or demote a
  // co-admin. The primary admin can never be demoted (pass admin on
  // first) and the last admin can never be demoted — the server
  // enforces both.
  async function promoteAdmin(memberUserId: string, name: string) {
    if (!supabase || !isAdmin) return
    setCoAdminError('')
    setCoAdminNotice('')
    setCoAdminBusy(memberUserId)
    const { error } = await supabase.rpc('promote_admin', {
      p_group_id: group.id,
      p_user_id: memberUserId,
    })
    setCoAdminBusy('')
    if (error) {
      setCoAdminError(error.message)
      return
    }
    setCoAdminNotice(`${name} is now a co-admin.`)
    onGroupChanged()
  }

  async function demoteAdmin(memberUserId: string, name: string) {
    if (!supabase || !isAdmin) return
    if (!window.confirm(`Remove ${name} as a co-admin? They stay a member.`)) {
      return
    }
    setCoAdminError('')
    setCoAdminNotice('')
    setCoAdminBusy(memberUserId)
    const { error } = await supabase.rpc('demote_admin', {
      p_group_id: group.id,
      p_user_id: memberUserId,
    })
    setCoAdminBusy('')
    if (error) {
      setCoAdminError(error.message)
      return
    }
    setCoAdminNotice(`${name} is no longer a co-admin.`)
    onGroupChanged()
  }

  return (
    <div>
      {isAdmin && (
      <div className="card">
        <h2>Group picture</h2>
        <div style={{ display: 'flex', alignItems: 'center', gap: 12 }}>
          <Avatar name={group.name} avatarUrl={group.avatar_url} size={72} />
          <div>
            <label className="btn btn-secondary" style={{ display: 'inline-block', cursor: avatarBusy ? 'default' : 'pointer' }}>
              {avatarBusy ? 'Uploading…' : 'Choose photo'}
              <input
                type="file"
                accept="image/*"
                disabled={avatarBusy}
                style={{ display: 'none' }}
                onChange={(e) => {
                  const f = e.target.files?.[0]
                  e.target.value = ''
                  if (f) void uploadGroupPicture(f)
                }}
              />
            </label>
            {group.avatar_url && (
              <button
                className="link-btn"
                type="button"
                disabled={avatarBusy}
                style={{ marginLeft: 12 }}
                onClick={() => void removeGroupPicture()}
              >
                Remove photo
              </button>
            )}
          </div>
        </div>
      </div>
      )}

      {isAdmin && (
      <div className="card">
        <h2>Invite link</h2>
        <p className="small muted" style={{ margin: '0 0 8px' }}>
          Anyone with this link can join. Regenerating it kills the old link
          immediately.
        </p>
        {error && <div className="error">{error}</div>}
        {notice && <div className="notice">{notice}</div>}
        <label htmlFor="invite-link">Invite link</label>
        <input id="invite-link" type="text" value={inviteLink} readOnly onFocus={(e) => e.target.select()} />
        <div className="btn-row">
          <button className="btn btn-secondary" type="button" onClick={() => void copyLink()}>
            {copied ? 'Copied ✓' : 'Copy link'}
          </button>
          <button className="btn btn-secondary" type="button" onClick={() => void regenerate()}>
            Regenerate link
          </button>
        </div>
        <p className="small muted" style={{ margin: '12px 0 0' }}>
          Invite code (for manual entry): <strong>{group.invite_code}</strong>
        </p>
      </div>
      )}

      {isAdmin && (
      <div className="card">
        <h2>Group settings</h2>
        <form onSubmit={save}>
          {!isSupport && (
            <>
              <label>Weigh-in cadence</label>
              <div className="segmented">
                {CADENCES.map((c) => (
                  <button
                    key={c}
                    type="button"
                    className={cadence === c ? 'selected' : ''}
                    disabled={started}
                    onClick={() => setCadence(c)}
                  >
                    {CADENCE_LABELS[c]}
                  </button>
                ))}
              </div>
              {started && (
                <p className="small muted" style={{ margin: '4px 0 0' }}>
                  Locked — the start date has passed.
                </p>
              )}
            </>
          )}

          <label>Ranking metric</label>
          <div className="segmented">
            {METRICS.map((m) => (
              <button
                key={m}
                type="button"
                className={rankingMetric === m ? 'selected' : ''}
                disabled={started}
                onClick={() => setRankingMetric(m)}
              >
                {RANKING_LABELS[m]}
              </button>
            ))}
          </div>
          {started && (
            <p className="small muted" style={{ margin: '4px 0 0' }}>
              Locked — the start date has passed.
            </p>
          )}

          <label htmlFor="settings-start">Start date</label>
          <input
            id="settings-start"
            type="date"
            value={startDate}
            disabled={started}
            onChange={(e) => setStartDate(e.target.value)}
            required
          />
          {started && (
            <p className="small muted" style={{ margin: '4px 0 0' }}>
              Locked — the start date has passed.
            </p>
          )}

          {!isSupport && (
            <>
              <label htmlFor="settings-end">End date (can only extend)</label>
              <input
                id="settings-end"
                type="date"
                value={endDate}
                min={group.end_date ?? undefined}
                onChange={(e) => setEndDate(e.target.value)}
                required
              />
              <p className="small muted" style={{ margin: '4px 0 0' }}>
                Currently ends {group.end_date ? formatDate(group.end_date) : '—'}.
              </p>

              <label htmlFor="settings-buyin">Buy-in ($)</label>
              <input
                id="settings-buyin"
                type="number"
                min={0}
                step="0.01"
                value={buyIn}
                disabled={buyInLocked}
                onChange={(e) => setBuyIn(e.target.value)}
              />
              {buyInLocked && (
                <p className="small muted" style={{ margin: '4px 0 0' }}>
                  Locked — the first payment has been marked paid.
                </p>
              )}
            </>
          )}

          <label htmlFor="settings-chat">Group chat link</label>
          <input
            id="settings-chat"
            type="url"
            value={groupChatLink}
            onChange={(e) => setGroupChatLink(e.target.value)}
            placeholder="WhatsApp / Messenger group URL"
          />

          {!isSupport && (
            <>
              <label htmlFor="settings-pot">Pot account note</label>
              <textarea
                id="settings-pot"
                value={potAccountNote}
                onChange={(e) => setPotAccountNote(e.target.value)}
                placeholder="Where to send the buy-in"
              />

              <label htmlFor="settings-referral">Wealthsimple referral link</label>
              <input
                id="settings-referral"
                type="url"
                value={referralLink}
                onChange={(e) => setReferralLink(e.target.value)}
                placeholder="https://…"
              />
            </>
          )}

          <button className="btn" type="submit" disabled={busy}>
            {busy ? 'Saving…' : 'Save settings'}
          </button>
        </form>
      </div>
      )}

      {isAdmin && (isClosed ? (
        <div className="card">
          <h2>Group closed</h2>
          <p style={{ margin: 0 }}>
            This group is closed
            {winnerName ? ` — winner: ${winnerName}` : '.'} Members keep their
            profiles and history, but nothing new can be added.
          </p>
        </div>
      ) : isSupport ? (
        <div className="card">
          <h2>Close group for good</h2>
          <p className="small muted" style={{ margin: '0 0 8px' }}>
            Support groups have no winner and no end date. Closing is final:
            members keep their profiles and history, but nothing new can be
            added.
          </p>
          <button
            className="btn"
            type="button"
            disabled={busy}
            onClick={() => void closeSupportGroup()}
          >
            {busy ? 'Closing…' : 'Close group for good'}
          </button>
        </div>
      ) : isFinished ? (
        <div className="card">
          <h2>Start a new competition</h2>
          <p className="small muted" style={{ margin: '0 0 8px' }}>
            Competition finished
            {winnerName ? ` — winner: ${winnerName}` : '.'} The group is open
            as a support group. Start another competition in the same group:
            same members, leaderboard restarts, everyone&apos;s starting
            weight becomes their first weigh-in of the new competition, and
            the pot resets to unpaid.
          </p>
          <label htmlFor="new-start">Start date</label>
          <input
            id="new-start"
            type="date"
            value={newStart}
            onChange={(e) => setNewStart(e.target.value)}
            required
          />
          <label htmlFor="new-duration">Duration (days)</label>
          <input
            id="new-duration"
            type="number"
            min={1}
            max={365}
            value={newDuration}
            onChange={(e) => setNewDuration(parseInt(e.target.value, 10) || 0)}
            required
          />
          <p className="small muted" style={{ margin: '4px 0 0' }}>
            Ends {newDuration >= 1 ? formatDate(addDays(newStart, newDuration)) : '—'}
          </p>
          <label>Weigh-in cadence</label>
          <div className="segmented">
            {CADENCES.map((c) => (
              <button
                key={c}
                type="button"
                className={newCadence === c ? 'selected' : ''}
                onClick={() => setNewCadence(c)}
              >
                {CADENCE_LABELS[c]}
              </button>
            ))}
          </div>
          <label>Ranking metric</label>
          <div className="segmented">
            {METRICS.map((m) => (
              <button
                key={m}
                type="button"
                className={newRanking === m ? 'selected' : ''}
                onClick={() => setNewRanking(m)}
              >
                {RANKING_LABELS[m]}
              </button>
            ))}
          </div>
          <label htmlFor="new-buyin">Buy-in ($)</label>
          <input
            id="new-buyin"
            type="number"
            min={0}
            step="0.01"
            value={newBuyIn}
            onChange={(e) => setNewBuyIn(e.target.value)}
          />
          <button
            className="btn"
            type="button"
            disabled={busy}
            onClick={() => void startNewCompetition()}
          >
            {busy ? 'Starting…' : 'Start new competition'}
          </button>
        </div>
      ) : candidates.length === 0 ? (
        <div className="card">
          <h2>Close competition &amp; declare winner</h2>
          <p className="muted" style={{ margin: 0 }}>
            No one has weighed in yet, so there&apos;s no winner to declare.
          </p>
        </div>
      ) : (
        <div className="card">
          <h2>Close competition &amp; declare winner</h2>
          <p className="small muted" style={{ margin: '0 0 8px' }}>
            Top of the leaderboard is pre-selected. The pot payout happens
            outside the app.
          </p>
          <label htmlFor="winner">Winner</label>
          <select
            id="winner"
            value={winnerId}
            onChange={(e) => setWinnerId(e.target.value)}
          >
            {candidates.map((c) => (
              <option key={c.user_id} value={c.user_id}>
                {c.display_name}
              </option>
            ))}
          </select>
          <div className="btn-row">
            <button
              className="btn"
              type="button"
              disabled={busy || !winnerId}
              onClick={() => void closeGroup(true)}
            >
              {busy ? 'Closing…' : 'Close & keep group open'}
            </button>
            <button
              className="btn btn-secondary"
              type="button"
              disabled={busy || !winnerId}
              onClick={() => void closeGroup(false)}
            >
              Close group for good
            </button>
          </div>
          <p className="small muted" style={{ margin: '12px 0 0' }}>
            Keep group open: the competition ends and the group carries on as
            a support group — weigh in whenever, check in, keep the weight
            off. Close for good: nothing new can be added.
          </p>
        </div>
      ))}

      {isPrimaryAdmin && others.length > 0 && (
        <div className="card">
          <h2>Pass admin to…</h2>
          <p className="small muted" style={{ margin: '0 0 8px' }}>
            Hand the group to another member. You stay a member — they run
            the group from then on.
          </p>
          {passError && <div className="error">{passError}</div>}
          {passNotice && <div className="notice">{passNotice}</div>}
          <label htmlFor="pass-admin">New admin</label>
          <select
            id="pass-admin"
            value={passTo}
            onChange={(e) => setPassTo(e.target.value)}
          >
            {others.map((m) => (
              <option key={m.user_id} value={m.user_id}>
                {m.display_name}
              </option>
            ))}
          </select>
          <button
            className="btn btn-secondary"
            type="button"
            disabled={busy}
            onClick={() => void passAdmin()}
          >
            {busy ? 'Passing…' : 'Pass admin'}
          </button>
        </div>
      )}

      {isAdmin && (
        <div className="card">
          <h2>Co-admins</h2>
          <p className="small muted" style={{ margin: '0 0 8px' }}>
            Co-admins can do everything the admin can: settings, invite
            link, group picture, pot, closing the group, removing members.
            At least one admin must always remain.
          </p>
          {coAdminError && <div className="error">{coAdminError}</div>}
          {coAdminNotice && <div className="notice">{coAdminNotice}</div>}
          {members.map((m) => {
            const isPrimary = m.user_id === group.admin_id
            const isCoAdmin = !isPrimary && adminIds.includes(m.user_id)
            const isSelf = m.user_id === user.id
            return (
              <div key={m.user_id} className="member-row">
                <div>
                  <div className="name">
                    {m.display_name}
                    {isSelf ? ' (you)' : ''}
                  </div>
                  <div className="sub">
                    {isPrimary ? 'Admin' : isCoAdmin ? 'Co-admin' : 'Member'}
                  </div>
                </div>
                {isPrimary ? null : isCoAdmin ? (
                  <button
                    type="button"
                    className="link-btn"
                    disabled={coAdminBusy === m.user_id}
                    onClick={() => void demoteAdmin(m.user_id, m.display_name)}
                  >
                    Remove as co-admin
                  </button>
                ) : (
                  <button
                    type="button"
                    className="link-btn"
                    disabled={coAdminBusy === m.user_id}
                    onClick={() => void promoteAdmin(m.user_id, m.display_name)}
                  >
                    Make co-admin
                  </button>
                )}
              </div>
            )
          })}
        </div>
      )}

      <div className="card">
        <h2>Leave group</h2>
        <p className="small muted" style={{ margin: '0 0 8px' }}>
          {isPrimaryAdmin
            ? others.length > 0
              ? 'Leaving passes admin on first — the longest-standing member is pre-selected, but you can pick anyone.'
              : 'You’re the only member — leaving closes the group for good.'
            : 'You’ll stop appearing in this group. Your profile, weigh-ins and check-ins stay on your profile.'}
        </p>
        {leaveError && <div className="error">{leaveError}</div>}
        {isPrimaryAdmin && others.length > 0 && (
          <>
            <label htmlFor="leave-to">New admin</label>
            <select
              id="leave-to"
              value={leaveTo}
              onChange={(e) => setLeaveTo(e.target.value)}
            >
              {others.map((m) => (
                <option key={m.user_id} value={m.user_id}>
                  {m.display_name}
                </option>
              ))}
            </select>
          </>
        )}
        <button
          className="btn btn-secondary"
          type="button"
          disabled={busy}
          onClick={() => void leaveGroup()}
        >
          {busy ? 'Leaving…' : 'Leave group'}
        </button>
      </div>
    </div>
  )
}
