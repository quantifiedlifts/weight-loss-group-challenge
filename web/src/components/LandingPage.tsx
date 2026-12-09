import { useState } from 'react'
import { DEMO_MEMBERS, downloadDemoCsv } from '../lib/demoData'
import { getDisplayPrefs, setFontPref, setThemePref, type FontSizePref, type ThemePref } from '../lib/display'

type Props = {
  onSignIn: () => void
  onCreateAccount: () => void
  onExploreDemo: () => void
}

const INVITE_TEXT =
  'Starting a Weight Loss Group Challenge — weekly weigh-ins, ranked by percent lost, winner takes the pot. Free to join. Jump in at weightlossgroupchallenge.com — first weigh-in Day 1.'

/**
 * Public landing page (v2, from the group-challenge-sites playbook).
 * Explains everything — how it works, scoring, pot, pricing, FAQ —
 * without an account. Static copy plus the example leaderboard only;
 * it never fetches or lists any real groups.
 */
export default function LandingPage({ onSignIn, onCreateAccount, onExploreDemo }: Props) {
  const [copied, setCopied] = useState(false)
  const [fontPref, setFontPrefState] = useState<FontSizePref>(() => getDisplayPrefs().font)
  const [themePref, setThemePrefState] = useState<ThemePref>(() => getDisplayPrefs().theme)

  async function copyInvite() {
    try {
      await navigator.clipboard.writeText(INVITE_TEXT)
    } catch {
      // Clipboard unavailable — the text is still visible to copy by hand.
    }
    setCopied(true)
    window.setTimeout(() => setCopied(false), 2000)
  }

  return (
    <div>
      <nav className="landing-nav" aria-label="Page sections">
        <a href="#how">How it works</a>
        <a href="#leaderboard">Leaderboard</a>
        <a href="#public">Public groups</a>
        <a href="#pricing">Pricing</a>
        <a href="#display">Display</a>
        <a href="#donate">Donate</a>
        <a href="#faq">FAQ</a>
        <button className="landing-nav-cta" type="button" onClick={onCreateAccount}>
          Start free
        </button>
      </nav>

      <div className="card hero">
        <h2>Lose weight together. Winner takes the pot.</h2>
        <p>
          Grab your friends, set a buy-in, and compete. Everyone weighs in
          weekly, the leaderboard ranks by percentage of body weight lost, and
          the person with the biggest percent loss at the end takes the pot.
          Pick your length — 90 days is the usual. No house cut. No
          subscription.
        </p>
        <div style={{ display: 'flex', gap: 12, flexWrap: 'wrap', marginTop: 16 }}>
          <button className="btn" type="button" onClick={onCreateAccount} style={{ flex: 1, minWidth: 160 }}>
            Start a group
          </button>
          <a className="btn btn-secondary" href="#leaderboard" style={{ flex: 1, minWidth: 160, textAlign: 'center', textDecoration: 'none', lineHeight: '24px' }}>
            See a live leaderboard
          </a>
        </div>
        <p className="small muted" style={{ marginTop: 12 }}>
          Ranked by % lost · Private or public · Phone + web
        </p>
        <p className="small">
          Going solo? Track your own weight weekly without a group — same %
          math, just you vs you.
        </p>
      </div>

      <div className="card" id="leaderboard">
        <h2>Example leaderboard</h2>
        <p className="small muted" style={{ marginTop: -6 }}>
          Your Group — Week 6 of 13 · Next weigh-in in 2d 14h · Example data,
          not real people.
        </p>
        {DEMO_MEMBERS.map((m) => (
          <div className="leader-row" key={m.rank}>
            <div className="leader-rank">{m.rank}</div>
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
          <button className="btn" type="button" onClick={onExploreDemo}>
            Explore the demo group
          </button>
          <button className="btn btn-secondary" type="button" onClick={downloadDemoCsv}>
            Download CSV
          </button>
        </div>
        <p className="small muted" style={{ marginTop: 12 }}>
          No account needed to look around — the demo group is the real app
          with example data. Weigh-ins, check-ins, the pot and the members
          list are all in there.
        </p>
      </div>

      <div className="card" id="how">
        <h2>How it works</h2>
        <ol className="steps">
          <li>
            <strong>Create &amp; invite</strong>
            <br />
            Set your rules — any length you want, 90 days is the usual — and
            send the invite link to your friends.
          </li>
          <li>
            <strong>Weigh in weekly</strong>
            <br />
            Step on the scale once a week and post your scale photo in the
            group chat as proof.
          </li>
          <li>
            <strong>Climb &amp; win</strong>
            <br />
            On the last day, the highest % lost takes the pot. The app never
            holds the money and takes zero cut.
          </li>
        </ol>
      </div>

      <div className="card">
        <h2>Why % beats lbs</h2>
        <p>
          A 250 lb person losing 10 lb is <strong>4.0%</strong>. A 180 lb
          person losing 7 lb is <strong>3.9%</strong>. The 250 lb person wins
          — even though 10 lb is more than 7 lb. Percentage, not pounds, so
          every size competes fairly. Your group can still rank by lbs if it
          prefers.
        </p>
      </div>

      <div className="card">
        <h2>What you get</h2>
        <ul>
          <li>
            <strong>Leaderboard</strong> — live ranking by % or lbs lost, with
            each member&apos;s goal % on show.
          </li>
          <li>
            <strong>Weigh-ins</strong> — one per period, with a prompt to post
            your scale photo in the group chat.
          </li>
          <li>
            <strong>Gym, walk and run check-ins</strong> — one tap, and the
            whole group sees it. Hand out 💪 props.
          </li>
          <li>
            <strong>Fasting clock</strong> — start a fast and watch the timer
            run. Your groups see you fasting live.
          </li>
          <li>
            <strong>Pot tracking</strong> — who paid, how much is in, and the
            admin marks payments. The app never holds money.
          </li>
          <li>
            <strong>Measurements</strong> — six standard spots (waist, chest,
            hips, arm, thigh, neck), with your total inches and inches down
            on your profile.
          </li>
          <li>
            <strong>Solo tracking</strong> — log your weight weekly without a
            group. Same % math, just you vs you.
          </li>
        </ul>
      </div>

      <div className="card" id="public">
        <h2>Public groups</h2>
        <p className="small muted" style={{ marginTop: -6 }}>
          Examples — not real groups. Today every group is private and
          invite-only; public groups you can browse and join are coming.
        </p>
        <div className="list-row" style={{ cursor: 'default' }}>
          <div className="row-title">New Year Crew 2027</div>
          <div className="row-meta">8 members · 4 spots left</div>
        </div>
        <div className="list-row" style={{ cursor: 'default' }}>
          <div className="row-title">Office Biggest Loser</div>
          <div className="row-meta">14 members · 6 spots left</div>
        </div>
        <div className="list-row" style={{ cursor: 'default' }}>
          <div className="row-title">Family Fresh Start</div>
          <div className="row-meta">6 members · 6 spots left</div>
        </div>
      </div>

      <div className="card" id="pricing">
        <h2>Free</h2>
        <p>
          The app is free. No subscription, no cut. The admin holds the buy-in
          separately — for example in a Wealthsimple account — and the app
          never holds money. Donations are welcome and help keep it free, but
          never required.
        </p>
        <ul>
          <li>Free. No subscription, no account beyond this one.</li>
          <li>Android and web from day one. iPhone users use the web app.</li>
        </ul>
      </div>

      <div className="card" id="display">
        <h2>Display</h2>
        <p className="small muted" style={{ marginTop: -6 }}>
          Text size and light or dark mode, saved on this device only — no
          account needed. The same settings are on your Profile once you sign
          in.
        </p>
        <label>Text size</label>
        <div className="segmented">
          {(['normal', 'large', 'xl'] as FontSizePref[]).map((f) => (
            <button
              key={f}
              type="button"
              className={fontPref === f ? 'selected' : ''}
              onClick={() => {
                setFontPref(f)
                setFontPrefState(f)
              }}
            >
              {f === 'normal' ? 'Normal' : f === 'large' ? 'Large' : 'Extra large'}
            </button>
          ))}
        </div>
        <label>Theme</label>
        <div className="segmented">
          {(['light', 'dark'] as ThemePref[]).map((t) => (
            <button
              key={t}
              type="button"
              className={themePref === t ? 'selected' : ''}
              onClick={() => {
                setThemePref(t)
                setThemePrefState(t)
              }}
            >
              {t === 'light' ? 'Light' : 'Dark'}
            </button>
          ))}
        </div>
      </div>

      <div className="card" id="donate">
        <h2>Donate</h2>
        <p>
          The app is free and always will be — no subscription, no cut of the
          pot. If you like it, feel free to donate. Donations are welcome and
          accepted, and they help keep the app free.
        </p>
      </div>

      <div className="card" id="faq">
        <h2>Questions</h2>
        <details>
          <summary>How is the winner decided?</summary>
          <p>
            By percentage of body weight lost: (starting weight − current
            weight) ÷ starting weight × 100. A 250 lb person losing 10 lb is
            4.0% — that beats a 180 lb person losing 7 lb at 3.9%.
          </p>
        </details>
        <details>
          <summary>Can I use it without a group?</summary>
          <p>
            Yes. Make a profile and track solo — log your weight weekly and
            your measurements when you want. Starting weight is the only
            required bit; measurements are optional. You can join or start a
            group any time later.
          </p>
        </details>
        <details>
          <summary>Is it really free?</summary>
          <p>
            Yes. The app is free and takes zero cut. The admin holds the buy-in
            separately — for example in a Wealthsimple account. The app never
            holds money. If you like it, feel free to donate — donations are
            welcome and accepted, and they help keep the app free. See Donate
            in the menu.
          </p>
        </details>
        <details>
          <summary>Private or public?</summary>
          <p>
            Your choice. Groups are private and invite-only by default. Public
            groups you can browse and join are coming.
          </p>
        </details>
        <details>
          <summary>Can I get my data out?</summary>
          <p>
            Spreadsheet export is coming — every leaderboard will have a
            Download CSV button. The example leaderboard above already exports
            its table, so you can see the format now.
          </p>
        </details>
        <details>
          <summary>I&apos;m on iPhone?</summary>
          <p>
            Yes — use the web app and add it to your Home Screen: tap Share in
            Safari, then Add to Home Screen, then Add. Android has a native app
            too.
          </p>
        </details>
      </div>

      <div className="card">
        <h2>Invite your friends</h2>
        <p className="small">{INVITE_TEXT}</p>
        <button className="btn btn-secondary" type="button" onClick={copyInvite}>
          {copied ? 'Copied' : 'Copy invite text'}
        </button>
      </div>

      <div className="card">
        <h2>Start your group</h2>
        <p>
          Free. No subscription. Set your rules, invite your friends, first
          weigh-in Day 1.
        </p>
        <div style={{ display: 'flex', gap: 12, flexWrap: 'wrap' }}>
          <button className="btn" type="button" onClick={onCreateAccount} style={{ flex: 1, minWidth: 160 }}>
            Create account
          </button>
          <button className="btn btn-secondary" type="button" onClick={onSignIn} style={{ flex: 1, minWidth: 160 }}>
            Sign in
          </button>
        </div>
      </div>
    </div>
  )
}
