import { useEffect, useState } from 'react'
import type { User } from '@supabase/supabase-js'
import { supabase } from '../lib/supabase'
import type { Cadence, Group, LeaderboardEntry, RankingMetric } from '../lib/types'
import { CADENCE_LABELS, RANKING_LABELS } from '../lib/types'
import { formatDate, toISODate } from '../lib/dates'

interface Props {
  group: Group
  user: User
  onGroupChanged: () => void
}

const CADENCES: Cadence[] = ['daily', 'weekly', 'biweekly', 'monthly']
const METRICS: RankingMetric[] = ['percent', 'lbs']

/**
 * Group Settings (admin only, plan §3/§7). Editable within the DB locks:
 * cadence / ranking metric / start date are frozen once the start date
 * has passed, the end date can only be extended, and the buy-in is frozen
 * after the first payment is marked paid. The DB trigger enforces all of
 * this too — the UI just reflects it. Admin can also close the group and
 * declare the winner, and regenerate the invite link.
 */
export default function GroupSettings({ group, onGroupChanged }: Props) {
  const today = toISODate(new Date())
  const started = group.start_date <= today
  const isFinished = group.status === 'finished'

  const [cadence, setCadence] = useState<Cadence>(group.cadence)
  const [rankingMetric, setRankingMetric] = useState<RankingMetric>(group.ranking_metric)
  const [startDate, setStartDate] = useState(group.start_date)
  const [endDate, setEndDate] = useState(group.end_date)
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
    }
    load()
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [group.id])

  async function save(e: React.FormEvent) {
    e.preventDefault()
    if (!supabase) return
    if (endDate < group.end_date) {
      setError('The end date can only be extended, never shortened.')
      return
    }
    if (endDate < today) {
      setError('The end date can’t be in the past.')
      return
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
        end_date: endDate,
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

  async function closeGroup() {
    if (!supabase || !winnerId) return
    const winner = candidates.find((c) => c.user_id === winnerId)
    if (
      !window.confirm(
        `Close ${group.name} and declare ${winner?.display_name ?? 'this member'} the winner? This freezes the leaderboard.`,
      )
    ) {
      return
    }
    setError('')
    setBusy(true)
    const { error } = await supabase
      .from('groups')
      .update({ status: 'finished', winner_id: winnerId })
      .eq('id', group.id)
    setBusy(false)
    if (error) {
      setError(error.message)
      return
    }
    setNotice('Group closed — winner declared.')
    onGroupChanged()
  }

  return (
    <div>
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

      <div className="card">
        <h2>Group settings</h2>
        <form onSubmit={save}>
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

          <label htmlFor="settings-end">End date (can only extend)</label>
          <input
            id="settings-end"
            type="date"
            value={endDate}
            min={group.end_date}
            onChange={(e) => setEndDate(e.target.value)}
            required
          />
          <p className="small muted" style={{ margin: '4px 0 0' }}>
            Currently ends {formatDate(group.end_date)}.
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

          <label htmlFor="settings-chat">Group chat link</label>
          <input
            id="settings-chat"
            type="url"
            value={groupChatLink}
            onChange={(e) => setGroupChatLink(e.target.value)}
            placeholder="WhatsApp / Messenger group URL"
          />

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

          <button className="btn" type="submit" disabled={busy}>
            {busy ? 'Saving…' : 'Save settings'}
          </button>
        </form>
      </div>

      <div className="card">
        <h2>Close group &amp; declare winner</h2>
        {isFinished ? (
          <p style={{ margin: 0 }}>
            This group is finished{winnerName ? ` — winner: ${winnerName}` : '.'}
          </p>
        ) : candidates.length === 0 ? (
          <p className="muted" style={{ margin: 0 }}>
            No one has weighed in yet, so there&apos;s no winner to declare.
          </p>
        ) : (
          <div>
            <p className="small muted" style={{ margin: '0 0 8px' }}>
              Top of the leaderboard is pre-selected. Closing freezes the board;
              the pot payout happens outside the app.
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
            <button
              className="btn"
              type="button"
              disabled={busy || !winnerId}
              onClick={() => void closeGroup()}
            >
              {busy ? 'Closing…' : 'Close group & declare winner'}
            </button>
          </div>
        )}
      </div>
    </div>
  )
}
