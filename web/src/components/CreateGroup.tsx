import { useMemo, useState } from 'react'
import type { User } from '@supabase/supabase-js'
import { supabase } from '../lib/supabase'
import type { Cadence, RankingMetric } from '../lib/types'
import { CADENCE_LABELS, RANKING_LABELS } from '../lib/types'
import { addDays, formatDate, nextJan1 } from '../lib/dates'

interface Props {
  user: User
  onCreated: (groupId: string) => void
  onCancel: () => void
}

const CADENCES: Cadence[] = ['daily', 'weekly', 'biweekly', 'monthly']
const METRICS: RankingMetric[] = ['percent', 'lbs']

/** Create Group — admin-configurable settings per plan §3. */
export default function CreateGroup({ user, onCreated, onCancel }: Props) {
  const [name, setName] = useState('')
  const [startDate, setStartDate] = useState(nextJan1())
  const [durationDays, setDurationDays] = useState(90)
  const [cadence, setCadence] = useState<Cadence>('weekly')
  const [rankingMetric, setRankingMetric] = useState<RankingMetric>('percent')
  const [buyIn, setBuyIn] = useState('0')
  const [groupChatLink, setGroupChatLink] = useState('')
  const [potAccountNote, setPotAccountNote] = useState('')
  const [referralLink, setReferralLink] = useState('')
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)

  const endDate = useMemo(() => {
    if (!startDate || !durationDays || durationDays < 1) return ''
    return addDays(startDate, durationDays)
  }, [startDate, durationDays])

  const buyInCents = useMemo(() => {
    const n = Math.round((parseFloat(buyIn) || 0) * 100)
    return Math.max(0, n)
  }, [buyIn])

  async function create(e: React.FormEvent) {
    e.preventDefault()
    if (!supabase) return
    if (!name.trim()) {
      setError('Give the group a name.')
      return
    }
    if (!endDate) {
      setError('Pick a start date and a duration of at least 1 day.')
      return
    }
    setError('')
    setBusy(true)
    try {
      // Insert the group. invite_code comes from the DB default
      // (generate_invite_code) — never set it client-side.
      const { data: group, error: groupError } = await supabase
        .from('groups')
        .insert({
          name: name.trim(),
          admin_id: user.id,
          start_date: startDate,
          end_date: endDate,
          cadence,
          ranking_metric: rankingMetric,
          buy_in_cents: buyInCents,
          group_chat_link: groupChatLink.trim(),
          pot_account_note: potAccountNote.trim(),
          referral_link: referralLink.trim(),
        })
        .select('id, invite_code')
        .single()
      if (groupError) throw groupError
      if (!group) throw new Error('Group was not created.')

      // Creator joins as a member of their own group.
      const { error: memberError } = await supabase
        .from('group_members')
        .insert({ group_id: group.id, user_id: user.id })
      if (memberError) throw memberError

      setBusy(false)
      // Hand the new group id back so the app can open it. The detail
      // screen shows the invite code to share with the group.
      onCreated(group.id as string)
    } catch (err) {
      setBusy(false)
      setError(err instanceof Error ? err.message : 'Could not create the group.')
    }
  }

  return (
    <div className="card">
      <h2>Create a group</h2>
      {error && <div className="error">{error}</div>}

      <form onSubmit={create}>
        <label htmlFor="group-name">Group name</label>
        <input
          id="group-name"
          type="text"
          value={name}
          onChange={(e) => setName(e.target.value)}
          required
          placeholder="e.g. New Year Shred 2027"
        />

        <label htmlFor="start-date">Start date</label>
        <input
          id="start-date"
          type="date"
          value={startDate}
          onChange={(e) => setStartDate(e.target.value)}
          required
        />

        <label htmlFor="duration">Duration (days)</label>
        <input
          id="duration"
          type="number"
          min={1}
          max={365}
          value={durationDays}
          onChange={(e) => setDurationDays(parseInt(e.target.value, 10) || 0)}
          required
        />
        {endDate && (
          <p className="small muted" style={{ margin: '4px 0 0' }}>
            Ends {formatDate(endDate)}
          </p>
        )}

        <label>Weigh-in cadence</label>
        <div className="segmented">
          {CADENCES.map((c) => (
            <button
              key={c}
              type="button"
              className={cadence === c ? 'selected' : ''}
              onClick={() => setCadence(c)}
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
              className={rankingMetric === m ? 'selected' : ''}
              onClick={() => setRankingMetric(m)}
            >
              {RANKING_LABELS[m]}
            </button>
          ))}
        </div>

        <label htmlFor="buy-in">Buy-in ($)</label>
        <input
          id="buy-in"
          type="number"
          min={0}
          step="0.01"
          value={buyIn}
          onChange={(e) => setBuyIn(e.target.value)}
        />

        <label htmlFor="chat-link">Group chat link (optional)</label>
        <input
          id="chat-link"
          type="url"
          value={groupChatLink}
          onChange={(e) => setGroupChatLink(e.target.value)}
          placeholder="WhatsApp / Messenger group URL — where proof photos go"
        />

        <label htmlFor="pot-note">Pot account note (optional)</label>
        <textarea
          id="pot-note"
          value={potAccountNote}
          onChange={(e) => setPotAccountNote(e.target.value)}
          placeholder="Where to send the buy-in, e.g. Wealthsimple account details"
        />

        <label htmlFor="referral-link">Wealthsimple referral link (optional)</label>
        <input
          id="referral-link"
          type="url"
          value={referralLink}
          onChange={(e) => setReferralLink(e.target.value)}
          placeholder="https://…"
        />

        <div className="summary">
          <dl>
            <dt>Group</dt>
            <dd>{name.trim() || '—'}</dd>
            <dt>Dates</dt>
            <dd>
              {startDate ? formatDate(startDate) : '—'} – {endDate ? formatDate(endDate) : '—'} (
              {durationDays || 0} days)
            </dd>
            <dt>Weigh-ins</dt>
            <dd>{CADENCE_LABELS[cadence]}</dd>
            <dt>Ranked by</dt>
            <dd>{RANKING_LABELS[rankingMetric]}</dd>
            <dt>Buy-in</dt>
            <dd>${(buyInCents / 100).toFixed(2)}</dd>
            <dt>Chat link</dt>
            <dd>{groupChatLink.trim() || 'Not set'}</dd>
            <dt>Pot note</dt>
            <dd>{potAccountNote.trim() || 'Not set'}</dd>
            <dt>Referral link</dt>
            <dd>{referralLink.trim() || 'Not set'}</dd>
          </dl>
        </div>

        <div className="btn-row">
          <button className="btn btn-secondary" type="button" onClick={onCancel}>
            Cancel
          </button>
          <button className="btn" type="submit" disabled={busy}>
            {busy ? 'Creating…' : 'Create group'}
          </button>
        </div>
      </form>
    </div>
  )
}
