import { useState } from 'react'
import { DEMO_MEMBERS, downloadDemoCsv } from '../lib/demoData'
import Avatar from './Avatar'

type Props = {
  onBack?: () => void
  onCreateAccount: () => void
}

type Tab = 'home' | 'weigh' | 'feed' | 'pot' | 'members'

/**
 * Demo group — the real app screens with example data, so visitors can
 * click around and see what the app offers before creating an account.
 * Nothing here reads or writes Supabase; props are local state only.
 */
export default function DemoGroup({ onBack, onCreateAccount }: Props) {
  const [tab, setTab] = useState<Tab>('home')
  const [propped, setPropped] = useState<Record<string, boolean>>({})

  function toggleProp(id: string) {
    setPropped((p) => ({ ...p, [id]: !p[id] }))
  }

  return (
    <div>
      {onBack && (
        <button className="link-btn" type="button" onClick={onBack}>
          ← Back to home
        </button>
      )}

      <div className="card" style={{ marginTop: 12 }}>
        <div className="notice" style={{ marginBottom: 12 }}>
          Demo group — example data, not real people. Nothing here is saved.
        </div>
        <h2 style={{ margin: '0 0 4px' }}>Your Group</h2>
        <p className="small muted" style={{ margin: 0 }}>
          Week 6 of 13 · Next weigh-in in 2d 14h · Ranked by % lost
        </p>
      </div>

      <div className="tabs" role="tablist" aria-label="Demo group sections">
        {(
          [
            ['home', 'Home'],
            ['weigh', 'Weigh In'],
            ['feed', 'Feed'],
            ['pot', 'Pot'],
            ['members', 'Members'],
          ] as [Tab, string][]
        ).map(([id, label]) => (
          <button
            key={id}
            type="button"
            role="tab"
            className={`tab-btn${tab === id ? ' selected' : ''}`}
            onClick={() => setTab(id)}
          >
            {label}
          </button>
        ))}
      </div>

      {tab === 'home' && (
        <div className="card">
          <h2>Leaderboard</h2>
          {DEMO_MEMBERS.map((m) => (
            <div className="leader-row" key={m.rank}>
              <div className="leader-rank">{m.rank}</div>
              <Avatar name={m.name} size={40} />
              <div className="leader-main">
                <div className="leader-name">
                  {m.name} <span className="badge accent">{m.note}</span>
                </div>
                <div className="leader-sub">
                  {m.thisWeek} this week · {m.overall} overall
                  {m.back !== '—' && ` · ${m.back}`}
                </div>
              </div>
            </div>
          ))}
          <div className="btn-row">
            <button className="btn btn-secondary" type="button" onClick={downloadDemoCsv}>
              Download CSV
            </button>
          </div>
          <p className="small muted" style={{ marginTop: 12 }}>
            Any member can flip the board to % only. Weekly podium, You vs
            leader, and check-ins never affect rank.
          </p>
        </div>
      )}

      {tab === 'weigh' && (
        <div className="card">
          <h2>Weigh In</h2>
          <div className="due-banner">Next weigh-in in 2d 14h — Week 6 of 13.</div>
          <label>Today&apos;s weight</label>
          <input type="number" placeholder="e.g. 235.0" disabled />
          <p className="small muted">
            One weigh-in per period. After you weigh in, post your scale photo
            in the group chat as proof.
          </p>
          <button className="btn" type="button" disabled>
            Log weigh-in
          </button>
          <p className="small muted" style={{ marginTop: 12 }}>
            This is a demo — create an account to log your own weigh-ins.
          </p>
        </div>
      )}

      {tab === 'feed' && (
        <div className="card">
          <h2>Feed</h2>
          {[
            { id: 'f1', text: 'Alex R. weighed in — down 0.71% this week', sub: 'Week 6' },
            { id: 'f2', text: 'Sam K. weighed in — down 0.95% this week', sub: 'Week 6' },
            { id: 'f3', text: 'You earned Most consistent this week', sub: 'Week 6' },
            { id: 'f4', text: 'Alex R. checked in at the gym', sub: 'Today' },
          ].map((row) => (
            <div className="feed-row" key={row.id}>
              <div>
                <div>{row.text}</div>
                <div className="sub">{row.sub}</div>
              </div>
              <button
                type="button"
                className={`prop-btn${propped[row.id] ? ' propped' : ''}`}
                onClick={() => toggleProp(row.id)}
              >
                💪 {propped[row.id] ? '1' : ''}
              </button>
            </div>
          ))}
          <p className="small muted" style={{ marginTop: 12 }}>
            Check-ins and props never affect the ranking.
          </p>
        </div>
      )}

      {tab === 'pot' && (
        <div className="card">
          <h2>Pot</h2>
          <p>
            The admin sets the buy-in and holds the money separately — for
            example in a Wealthsimple account. The app tracks who paid and how
            much is in. It never holds money, and the winner takes it all.
          </p>
          <ul>
            <li>Equal buy-in for every member.</li>
            <li>Winner takes the pot. Zero cut.</li>
            <li>Admin marks who paid.</li>
          </ul>
          <p className="small muted">
            This is a demo — the pot here has no real money in it.
          </p>
        </div>
      )}

      {tab === 'members' && (
        <div className="card">
          <h2>Members</h2>
          <div className="member-row">
            <Avatar name="Alex R." size={36} />
            <div style={{ flex: 1, minWidth: 0 }}>
              <div className="name">Alex R.</div>
              <div className="sub">Admin</div>
            </div>
            <span className="badge accent">Leader</span>
          </div>
          <div className="member-row">
            <Avatar name="Sam K." size={36} />
            <div style={{ flex: 1, minWidth: 0 }}>
              <div className="name">Sam K.</div>
              <div className="sub">Member</div>
            </div>
            <span className="badge">Buddy target</span>
          </div>
          <div className="member-row">
            <Avatar name="You" size={36} />
            <div style={{ flex: 1, minWidth: 0 }}>
              <div className="name">You</div>
              <div className="sub">Member</div>
            </div>
            <span className="badge">Most consistent</span>
          </div>
          <p className="small muted" style={{ marginTop: 12 }}>
            Example members — not real people.
          </p>
        </div>
      )}

      <div className="card">
        <h2>Like what you see?</h2>
        <p>Create an account and start your own group — free.</p>
        <button className="btn" type="button" onClick={onCreateAccount}>
          Create account
        </button>
      </div>
    </div>
  )
}
