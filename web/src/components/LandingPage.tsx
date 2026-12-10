import { useState } from 'react'
import { getDisplayPrefs, setFontPref, setThemePref, type FontSizePref, type ThemePref } from '../lib/display'
import DemoGroup from './DemoGroup'
import Avatar from './Avatar'
import IosInstallBanner from './IosInstallBanner'

type Props = {
  onSignIn: () => void
  onCreateAccount: () => void
}

const INVITE_TEXT =
  'Starting a Weight Loss Group Challenge — weekly weigh-ins, ranked by percent lost, winner takes the pot. Free to join. Jump in at weightlossgroupchallenge.com — first weigh-in Day 1.'

/**
 * Public landing page (v2, from the group-challenge-sites playbook).
 * Explains everything — how it works, scoring, pot, pricing, FAQ —
 * without an account. Static copy plus the example leaderboard only;
 * it never fetches or lists any real groups.
 */
export default function LandingPage({ onSignIn, onCreateAccount }: Props) {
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
      <IosInstallBanner />
      <nav className="landing-nav" aria-label="Page sections">
        <a href="#how">How it works</a>
        <a href="#leaderboard">Leaderboard</a>
        <a href="#features">Features</a>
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
        <img className="hero-logo" src="/logo.png" alt="Weight Loss Group Challenge logo" />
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
        <div className="stat-row stat-band" aria-label="Example group">
          <div className="stat">
            <strong>3</strong>
            <span>members</span>
          </div>
          <div className="stat">
            <strong>2 of 3</strong>
            <span>weighed in this week</span>
          </div>
          <div className="stat">
            <strong>Week 6</strong>
            <span>of 13</span>
          </div>
        </div>
        <p className="small muted" style={{ marginTop: 8 }}>
          Example group — not real people.
        </p>
        <p className="small">
          Going solo? Track your own weight weekly without a group — same %
          math, just you vs you.
        </p>
      </div>

      <div id="leaderboard">
        <DemoGroup onCreateAccount={onCreateAccount} />
      </div>

      <div className="card" id="weekly">
        <h2>Every week</h2>
        <p className="small muted" style={{ marginTop: -6 }}>
          Example week — Week 6 of 13 · Next weigh-in in 2d 14h
        </p>
        <div style={{ display: 'flex', gap: 8, alignItems: 'center' }}>
          <Avatar name="Alex R." size={36} />
          <Avatar name="Sam K." size={36} />
          <div>
            <div>
              <strong>2 of 3 weighed in</strong>
            </div>
            <div className="small muted">Alex R. −0.71% · Sam K. −0.95% this week</div>
          </div>
        </div>
        <p className="small" style={{ marginTop: 12 }}>
          One weigh-in per week. Post your scale photo in the group chat as
          proof.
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

      <div className="card card-accent" id="wealthsimple">
        <h2>Where the pot money goes</h2>
        <p>
          The app never holds the money — the admin holds the buy-ins
          separately. Wealthsimple is super easy to use: you can open a
          separate chequing account in minutes to hold the pot.
        </p>
        <p>
          <a
            className="btn btn-secondary"
            href="https://www.wealthsimple.com/invite/J49ROQ"
            target="_blank"
            rel="noreferrer"
          >
            Join Wealthsimple — get $25
          </a>
        </p>
        <p className="small muted">
          $25 for you and $25 for them when they fund $100 within 30 days.
          Canada only — Wealthsimple is for Canadian residents.
        </p>
      </div>

      <div className="card">
        <h2>After the competition</h2>
        <p>
          When the competition ends, the group doesn&apos;t have to. Stay in
          the group, weigh in whenever you want, and keep each other
          accountable to keep the weight off. The competition turns into a
          support group — no winner, no pot, no deadline, just the group.
        </p>
      </div>

      <div className="card">
        <h2>Follow people — no group needed</h2>
        <p>
          Losing weight solo with friends? Follow their profile and see how
          they&apos;re doing — current weight, total lost, last weigh-in, and
          whether they&apos;re at the gym or fasting. It works like a
          leaderboard of just the people you follow. Every follow is a
          request until they accept it, and you find people by sharing a
          follow code — there&apos;s no public list of names.
        </p>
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

      <div className="card" id="features">
        <h2>What&apos;s included</h2>
        <p>
          Lose the most %, take the pot.
        </p>
        <ul className="feature-list">
          <li>
            <strong>Weekly weigh-in</strong> — one per week, with a scale
            photo in the group chat as proof.
          </li>
          <li>
            <strong>% leaderboard</strong> — ranked by percentage lost, with
            each member&apos;s goal % on show.
          </li>
          <li>
            <strong>Pot tracking</strong> — who paid, how much is in, winner
            takes all. Zero cut.
          </li>
          <li>
            <strong>
              Gym, walk, run, swim, bike, hike and yoga check-ins — plus any
              custom activity you type in
            </strong>{' '}
            — one tap, and the whole group sees it. Hand out 💪 props.
          </li>
          <li>
            <strong>Fasting clock</strong> — start a fast and the timer runs
            until you stop it. Your groups and followers can see
            you&apos;re fasting.
          </li>
          <li>
            <strong>Follow people</strong> — follow a friend&apos;s profile
            with their follow code and see how they&apos;re doing, no group
            needed. They accept before you can see anything.
          </li>
          <li>
            <strong>Join a group</strong> — enter a friend&apos;s invite code
            or open their invite link.
          </li>
          <li>
            <strong>Create a group</strong> — a competition with an end date,
            pot and winner, or a support group with no end date, no pot, no
            winner — just friends keeping each other accountable. Weigh in
            whenever you want.
          </li>
          <li>
            <strong>Your Profile is your solo tracker</strong> — no group at
            all. Log your weight weekly and your measurements when you want;
            starting weight is the only required bit.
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
          separately and the app never holds money. Donations are welcome and help keep it free, but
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
          account needed. The same settings are in the gear menu in the
          header once you sign in.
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
          <summary>Can I follow someone without joining their group?</summary>
          <p>
            Yes. Every profile has a follow code — share it with a friend and
            they can send you a follow request. You accept before they can
            see anything, and then they see your current weight, total lost,
            last weigh-in, and gym or fasting status, like a leaderboard of
            just the people they follow. You can unfollow or remove a follower
            any time.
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
            separately. The app never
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

      <footer className="small" style={{ textAlign: 'center', padding: '24px 0 8px' }}>
        <a href="/privacy.html">Privacy policy</a>
      </footer>
    </div>
  )
}
