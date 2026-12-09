import { useEffect, useState } from 'react'
import type { User } from '@supabase/supabase-js'
import { supabase } from '../lib/supabase'
import type { Group, GroupMember, PotPayment } from '../lib/types'
import { formatMoney } from '../lib/units'

interface Props {
  group: Group
  user: User
  members: GroupMember[]
  isAdmin: boolean
}

/**
 * Pot (plan §8): member list with paid/unpaid, pot total, admin marks
 * paid/unpaid. Pot total plus paid/unpaid tracking only — the app never
 * holds money or splits payouts.
 */
export default function PotScreen({ group, user, members, isAdmin }: Props) {
  const [payments, setPayments] = useState<Record<string, PotPayment>>({})
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')
  const [busy, setBusy] = useState<string | null>(null)

  const paidCount = members.filter((m) => payments[m.user_id]?.status === 'paid').length
  const potTotal = group.buy_in_cents * paidCount

  async function load() {
    if (!supabase) return
    setLoading(true)
    const { data, error } = await supabase
      .from('pot_payments')
      .select('*')
      .eq('group_id', group.id)
    if (error) {
      setError(error.message)
    } else {
      const byUser: Record<string, PotPayment> = {}
      for (const p of (data ?? []) as PotPayment[]) byUser[p.user_id] = p
      setPayments(byUser)
    }
    setLoading(false)
  }

  useEffect(() => {
    load()
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [group.id])

  async function mark(memberUserId: string, paid: boolean) {
    if (!supabase || !isAdmin) return
    setError('')
    setBusy(memberUserId)
    const { data, error } = await supabase
      .from('pot_payments')
      .upsert(
        {
          group_id: group.id,
          user_id: memberUserId,
          amount_cents: group.buy_in_cents,
          status: paid ? 'paid' : 'unpaid',
          marked_by: user.id,
          marked_at: new Date().toISOString(),
        },
        { onConflict: 'group_id,user_id' },
      )
      .select('*')
      .single()
    setBusy(null)
    if (error) {
      setError(error.message)
      return
    }
    setPayments((p) => ({ ...p, [memberUserId]: data as PotPayment }))
  }

  if (loading) return <p className="muted">Loading pot…</p>

  return (
    <div>
      <div className="card">
        <h2>Pot</h2>
        {error && <div className="error">{error}</div>}
        <p style={{ margin: '0 0 4px' }}>
          <strong style={{ fontSize: 24 }}>{formatMoney(potTotal)}</strong>
        </p>
        <p className="small muted" style={{ margin: 0 }}>
          {formatMoney(group.buy_in_cents)} buy-in × {paidCount} paid · {members.length - paidCount} unpaid
        </p>
      </div>

      <div className="card">
        <h2>Who paid</h2>
        {members.map((m) => {
          const paid = payments[m.user_id]?.status === 'paid'
          return (
            <div key={m.user_id} className="member-row">
              <div>
                <div className="name">
                  {m.profiles?.display_name ?? 'Member'}
                  {m.user_id === user.id ? ' (you)' : ''}
                </div>
                <div className="sub">{paid ? 'Paid' : 'Not paid yet'}</div>
              </div>
              <div style={{ display: 'flex', gap: 8, alignItems: 'center' }}>
                <span className={`badge${paid ? ' accent' : ''}`}>
                  {paid ? 'Paid' : 'Unpaid'}
                </span>
                {isAdmin && (
                  <button
                    className="link-btn"
                    type="button"
                    disabled={busy === m.user_id}
                    onClick={() => void mark(m.user_id, !paid)}
                  >
                    {paid ? 'Mark unpaid' : 'Mark paid'}
                  </button>
                )}
              </div>
            </div>
          )
        })}
      </div>

      <div className="card">
        <h2>Where the money goes</h2>
        {group.pot_account_note ? (
          <p style={{ margin: 0 }}>{group.pot_account_note}</p>
        ) : (
          <p className="muted" style={{ margin: 0 }}>
            No pot account note set{isAdmin ? ' — add one in Group Settings.' : '.'}
          </p>
        )}
        <p className="small muted" style={{ margin: '12px 0 0' }}>
          Money moves to the admin&apos;s account outside the app. The app
          tracks who paid — it never holds money.
        </p>
      </div>

      {group.referral_link && (
        <div className="card">
          <h2>Wealthsimple referral</h2>
          <p className="small" style={{ margin: '0 0 8px' }}>
            New to Wealthsimple? Sign up with the admin&apos;s referral link.
          </p>
          <a href={group.referral_link} target="_blank" rel="noreferrer">
            Open Wealthsimple referral link
          </a>
        </div>
      )}
    </div>
  )
}
