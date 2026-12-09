import { useState } from 'react'
import { supabase } from '../lib/supabase'

type Mode = 'signin' | 'signup' | 'forgot'

type Props = {
  initialMode?: Mode
  onBack?: () => void
}

export default function AuthForm({ initialMode, onBack }: Props) {
  const [mode, setMode] = useState<Mode>(initialMode ?? 'signin')
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [displayName, setDisplayName] = useState('')
  const [error, setError] = useState('')
  const [notice, setNotice] = useState('')
  const [busy, setBusy] = useState(false)

  async function submit(e: React.FormEvent) {
    e.preventDefault()
    if (!supabase) return
    setError('')
    setNotice('')
    setBusy(true)
    try {
      if (mode === 'signup') {
        const { error } = await supabase.auth.signUp({
          email: email.trim(),
          password,
          options: { data: { display_name: displayName.trim() } },
        })
        if (error) throw error
        setNotice('Account created. Check your email to confirm, then come back here and sign in. Your email is confirmed even if the confirmation link page does not load.')
      } else if (mode === 'forgot') {
        const { error } = await supabase.auth.resetPasswordForEmail(email.trim(), {
          redirectTo: window.location.origin,
        })
        if (error) throw error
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
      </div>
    </div>
  )
}
