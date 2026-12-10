import { useState } from 'react'
import { supabase } from '../lib/supabase'

type Mode = 'signin' | 'signup' | 'forgot'

type Props = {
  initialMode?: Mode
  onBack?: () => void
  onDemo?: () => void
}

export default function AuthForm({ initialMode, onBack, onDemo }: Props) {
  const [mode, setMode] = useState<Mode>(initialMode ?? 'signin')
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [displayName, setDisplayName] = useState('')
  const [error, setError] = useState('')
  const [notice, setNotice] = useState('')
  const [busy, setBusy] = useState(false)

  // Try signing in with the given credentials. True = signed in (the app
  // navigates via onAuthStateChange). Used when sign-up reveals the email
  // already has an account, so the user goes straight in with zero extra taps.
  async function trySignIn(emailAddr: string, pw: string): Promise<boolean> {
    if (!supabase) return false
    const { error } = await supabase.auth.signInWithPassword({ email: emailAddr, password: pw })
    return !error
  }

  async function submit(e: React.FormEvent) {
    e.preventDefault()
    if (!supabase) return
    setError('')
    setNotice('')
    setBusy(true)
    try {
      if (mode === 'signup') {
        const { data, error } = await supabase.auth.signUp({
          email: email.trim(),
          password,
          options: { data: { display_name: displayName.trim() } },
        })
        if (error) {
          // Some setups return "User already registered" as an error.
          if (/already registered/i.test(error.message)) {
            if (await trySignIn(email.trim(), password)) return
            setMode('signin')
            setPassword('')
            setError('That email already has an account — sign in below.')
            return
          }
          throw error
        }
        if (data.session) return // signed straight in; onAuthStateChange picks it up.
        const identities = data.user?.identities
        if (data.user && Array.isArray(identities) && identities.length === 0) {
          // Existing account: with confirm-email on, Supabase returns
          // "success" with no identities and no session for an email that
          // already has an account. Don't strand the user on this form —
          // try signing in with the password they just typed.
          if (await trySignIn(email.trim(), password)) return
          setMode('signin')
          setPassword('')
          setError('That email already has an account — sign in below.')
          return
        }
        // Genuinely new account: flip to sign-in so the user isn't left
        // staring at the create form. Email stays filled in.
        setMode('signin')
        setPassword('')
        setNotice('Account created. Check your email to confirm, then sign in below. Your email is confirmed even if the confirmation link page does not load.')
      } else if (mode === 'forgot') {
        const { error } = await supabase.auth.resetPasswordForEmail(email.trim(), {
          redirectTo: window.location.origin,
        })
        if (error) {
          // Supabase's built-in sender only allows a couple of emails an
          // hour, so say that plainly instead of the raw error.
          if (/rate limit/i.test(error.message)) {
            setError(
              'Supabase can only send a couple of reset emails per hour — wait about 30 minutes and try again.',
            )
            return
          }
          throw error
        }
        setNotice('Check your email for a password reset link.')
      } else {
        const { error } = await supabase.auth.signInWithPassword({
          email: email.trim(),
          password,
        })
        if (error) throw error
        // onAuthStateChange in App picks up the session.
      }
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Something went wrong.')
    } finally {
      setBusy(false)
    }
  }

  return (
    <div>
      {onBack && (
        <button className="link-btn" type="button" onClick={onBack}>
          ← Back
        </button>
      )}
      <div className="card" style={{ marginTop: onBack ? 12 : 0 }}>
      <h2>
        {mode === 'signin' && 'Sign in'}
        {mode === 'signup' && 'Create account'}
        {mode === 'forgot' && 'Reset password'}
      </h2>
      <p className="small muted" style={{ marginTop: -6 }}>
        Free. No subscription, no account beyond this one.
      </p>

      {error && <div className="error">{error}</div>}
      {notice && <div className="notice">{notice}</div>}

      <form onSubmit={submit}>
        {mode === 'signup' && (
          <>
            <label htmlFor="display-name">Display name</label>
            <input
              id="display-name"
              type="text"
              value={displayName}
              onChange={(e) => setDisplayName(e.target.value)}
              required
              autoComplete="name"
              placeholder="How the group sees you"
            />
          </>
        )}

        <label htmlFor="email">Email</label>
        <input
          id="email"
          type="email"
          value={email}
          onChange={(e) => setEmail(e.target.value)}
          required
          autoComplete="email"
          placeholder="you@example.com"
        />

        {mode !== 'forgot' && (
          <>
            <label htmlFor="password">Password</label>
            <input
              id="password"
              type="password"
              value={password}
              onChange={(e) => setPassword(e.target.value)}
              required
              minLength={6}
              autoComplete={mode === 'signup' ? 'new-password' : 'current-password'}
              placeholder="At least 6 characters"
            />
          </>
        )}

        <button className="btn" type="submit" disabled={busy}>
          {busy
            ? 'Please wait…'
            : mode === 'signin'
              ? 'Sign in'
              : mode === 'signup'
                ? 'Create account'
                : 'Send reset email'}
        </button>
      </form>

      <div style={{ marginTop: 16, fontSize: 15 }}>
        {mode === 'signin' && (
          <>
            <button className="link-btn" type="button" onClick={() => setMode('signup')}>
              Create an account
            </button>
            {' · '}
            <button className="link-btn" type="button" onClick={() => setMode('forgot')}>
              Forgot password?
            </button>
          </>
        )}
        {mode === 'signup' && (
          <button className="link-btn" type="button" onClick={() => setMode('signin')}>
            Already have an account? Sign in
          </button>
        )}
        {mode === 'forgot' && (
          <button className="link-btn" type="button" onClick={() => setMode('signin')}>
            Back to sign in
          </button>
        )}
      </div>
      {onDemo && (
        <button
          className="btn btn-secondary"
          type="button"
          style={{ marginTop: 16 }}
          onClick={onDemo}
        >
          Look around first — try the demo
        </button>
      )}
      </div>
    </div>
  )
}
