type Props = {
  onSignIn: () => void
  onCreateAccount: () => void
}

/**
 * Public landing page. Shown to visitors who are not signed in.
 * Static copy only — it never fetches or lists any groups.
 */
export default function LandingPage({ onSignIn, onCreateAccount }: Props) {
  return (
    <div>
      <div className="card">
        <h2>Lose weight together. Winner takes the pot.</h2>
        <p>
          Weight Loss Group Challenge is a free app for friends who want to
          lose weight together. Form a group, compete over 90 days, and rank
          by percentage of body weight lost — so every size competes fairly.
        </p>
        <ul>
          <li>Weekly weigh-ins, with scale proof in your group chat.</li>
          <li>Ranked by % lost — or lbs, if your group prefers.</li>
          <li>Money in a pot. The winner takes it all. The app takes zero cut.</li>
          <li>Private, invite-only groups. Nobody sees your group unless invited.</li>
          <li>Android and web from day one. iPhone users use the web app.</li>
        </ul>
        <div style={{ display: 'flex', gap: 12, flexWrap: 'wrap', marginTop: 16 }}>
          <button className="btn" type="button" onClick={onCreateAccount}>
            Create account
          </button>
          <button className="btn btn-secondary" type="button" onClick={onSignIn}>
            Sign in
          </button>
        </div>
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
        </ul>
      </div>

      <div className="card">
        <h2>On iPhone?</h2>
        <p className="small" style={{ margin: '0 0 8px' }}>
          Add this app to your Home Screen so it opens like a real app:
        </p>
        <ol className="small">
          <li>Tap the Share button in Safari.</li>
          <li>Scroll down and tap Add to Home Screen.</li>
          <li>Tap Add.</li>
        </ol>
      </div>
    </div>
  )
}
