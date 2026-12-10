import { useMemo, useState } from 'react'
import { supabase } from '../lib/supabase'
import type { Cadence, GroupKind, RankingMetric } from '../lib/types'
import { CADENCE_LABELS, RANKING_LABELS } from '../lib/types'
import { addDays, formatDate, nextJan2, toISODate } from '../lib/dates'

interface Props {
  onCreated: (groupId: string) => void
  onCancel: () => void
}

const CADENCES: Cadence[] = ['daily', 'weekly', 'biweekly', 'monthly']
const METRICS: RankingMetric[] = ['percent', 'lbs']

/** Create Group — admin-configurable settings per plan §3.
 * Two kinds: competition (dates, pot, winner) or support group
 * (no end date, no pot, no winner — just stay accountable together). */
export default function CreateGroup({ onCreated, onCancel }: Props) {
  const [name, setName] = useState('')
  const [kind, setKind] = useState<GroupKind>('competition')
  const [startDate, setStartDate] = useState(nextJan2())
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
    if (kind === 'competition' && !endDate) {
      setError('Pick a start date and a duration of at least 1 day.')
      return
    }
    setError('')
    setBusy(true)
    try {
      // Create the group server-side (create_group RPC): the admin id
      // always comes from the login token, the creator is added as a
      // member in the same transaction, and the new id + invite code
      // come back — no direct insert, no member insert, no read-back.
      // Support groups have no end date, no cadence, no buy-in.
      const { data, error: rpcError } = await supabase.rpc('create_group', {
        p_name: name.trim(),
        p_kind: kind,
        p_start_date: startDate,
        p_end_date: kind === 'support' ? null : endDate,
        p_cadence: kind === 'support' ? 'weekly' : cadence,
        p_ranking_metric: rankingMetric,
        p_buy_in_cents: kind === 'support' ? 0 : buyInCents,
        p_group_chat_link: groupChatLink.trim(),
        p_pot_account_note: potAccountNote.trim(),
        p_referral_link: referralLink.trim(),
      })
      if (rpcError) throw rpcError
      const row = Array.isArray(data) ? data[0] : data
      if (!row || !row.id) throw new Error('Group was not created.')

      setBusy(false)
      // Hand the new group id back so the app can open it. The detail
      // screen shows the invite code to share with the group.
      onCreated(row.id as string)
    } catch (err) {
      setBusy(false)
      // Show the REAL message: PostgrestError and other non-Error
      // throws carry .message too — only fall back to the generic line
      // when there is no message at all.
      const msg = (err as { message?: unknown } | null)?.message
      setError(typeof msg === 'string' && msg ? msg : 'Could not create the group.')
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

        <label>What kind of group?</label>
        <div className="segmented">
          {(
            [
              ['competition', 'Competition'],
              ['support', 'Support group'],
            ] as [GroupKind, string][]
          ).map(([k, label]) => (
            <button
              key={k}
              type="button"
              className={kind === k ? 'selected' : ''}
              onClick={() => {
                setKind(k)
                setStartDate(k === 'support' ? toISODate(new Date()) : nextJan2())
              }}
            >
              {label}
            </button>
          ))}
        </div>
        <p className="small muted" style={{ margin: '4px 0 0' }}>
          {kind === 'competition'
            ? 'A competition has an end date, a pot, and a winner.'
            : 'A support group has no end date, no pot, and no winner — just friends keeping each other accountable. Weigh in whenever you like.'}
        </p>

        <label htmlFor="start-date">Start date</label>
        <input
          id="start-date"
          type="date"
          value={startDate}
          onChange={(e) => setStartDate(e.target.value)}
          required
        />

        {kind === 'competition' && (
          <>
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
          </>
        )}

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

        {kind === 'competition' && (
          <>
            <label htmlFor="buy-in">Buy-in ($)</label>
            <input
              id="buy-in"
              type="number"
              min={0}
              step="0.01"
              value={buyIn}
              onChange={(e) => setBuyIn(e.target.value)}
            />
          </>
        )}

        <label htmlFor="chat-link">Group chat link (optional)</label>
        <input
          id="chat-link"
          type="url"
          value={groupChatLink}
          onChange={(e) => setGroupChatLink(e.target.value)}
          placeholder="WhatsApp / Messenger group URL — where proof photos go"
        />

        {kind === 'competition' && (
          <>
            <label htmlFor="pot-note">Pot account note (optional)</label>
            <textarea
              id="pot-note"
              value={potAccountNote}
              onChange={(e) => setPotAccountNote(e.target.value)}
              placeholder="Where to send the buy-in, e.g. e-transfer details"
            />

            <label htmlFor="referral-link">Wealthsimple referral link (optional)</label>
            <input
              id="referral-link"
              type="url"
              value={referralLink}
              onChange={(e) => setReferralLink(e.target.value)}
              placeholder="https://…"
            />
          </>
        )}

        <div className="summary">
          <dl>
            <dt>Group</dt>
            <dd>{name.trim() || '—'}</dd>
            <dt>Kind</dt>
            <dd>{kind === 'competition' ? 'Competition' : 'Support group'}</dd>
            <dt>Dates</dt>
            <dd>
              {kind === 'support'
                ? `${startDate ? formatDate(startDate) : '—'} – no end date`
                : `${startDate ? formatDate(startDate) : '—'} – ${endDate ? formatDate(endDate) : '—'} (${durationDays || 0} days)`}
            </dd>
            <dt>Weigh-ins</dt>
            <dd>{kind === 'support' ? 'Whenever you like' : CADENCE_LABELS[cadence]}</dd>
            <dt>Ranked by</dt>
            <dd>{RANKING_LABELS[rankingMetric]}</dd>
            {kind === 'competition' && (
              <>
                <dt>Buy-in</dt>
                <dd>${(buyInCents / 100).toFixed(2)}</dd>
              </>
            )}
            <dt>Chat link</dt>
            <dd>{groupChatLink.trim() || 'Not set'}</dd>
            {kind === 'competition' && (
              <>
                <dt>Pot note</dt>
                <dd>{potAccountNote.trim() || 'Not set'}</dd>
                <dt>Referral link</dt>
                <dd>{referralLink.trim() || 'Not set'}</dd>
              </>
            )}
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
