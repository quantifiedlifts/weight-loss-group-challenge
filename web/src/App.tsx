import { useEffect, useState } from 'react'
import type { Session } from '@supabase/supabase-js'
import { isSupabaseConfigured, supabase } from './lib/supabase'
import AuthForm from './components/AuthForm'
import ResetPassword from './components/ResetPassword'
import MyGroups from './components/MyGroups'
import CreateGroup from './components/CreateGroup'
import GroupDetail from './components/GroupDetail'
import ProfileScreen from './components/ProfileScreen'
import JoinByLink from './components/JoinByLink'
import LandingPage from './components/LandingPage'
import AddToHomeScreen from './components/AddToHomeScreen'

type View =
  | { name: 'landing' }
  | { name: 'auth'; mode: 'signin' | 'signup' }
  | { name: 'groups' }
  | { name: 'create' }
  | { name: 'group'; groupId: string }
  | { name: 'profile' }
  | { name: 'join'; token: string }

/** Deep link: /join/<invite-token> (plan §6c). */
function initialView(): View {
  const m = window.location.pathname.match(/^\/join\/([A-Za-z0-9]+)\/?$/)
  if (m) return { name: 'join', token: m[1] }
  return { name: 'landing' }
}

/**
 * Navigation is by group id, passed to the detail screen — never a single
 * stored "current group". A user can be in many groups and move between
 * them freely.
 */
export default function App() {
  const [session, setSession] = useState<Session | null>(null)
  const [checking, setChecking] = useState(true)
  const [view, setView] = useState<View>(() => initialView())
  // True while the session came from a password-reset link: show the
  // set-a-new-password screen instead of the groups list.
  const [recovery, setRecovery] = useState(false)

  useEffect(() => {
    if (!supabase) {
      setChecking(false)
      return
    }
    supabase.auth.getSession().then(({ data }) => {
      setSession(data.session)
      setChecking(false)
    })
    const { data: listener } = supabase.auth.onAuthStateChange((event, s) => {
      setSession(s)
      if (event === 'PASSWORD_RECOVERY') setRecovery(true)
      // On sign-out, go back to the landing page — unless on an invite link,
      // where the join screen itself handles sign-in.
      if (!s) {
        setRecovery(false)
        setView((v) => (v.name === 'join' ? v : { name: 'landing' }))
      }
    })
    return () => listener.subscription.unsubscribe()
  }, [])

  async function signOut() {
    if (supabase) await supabase.auth.signOut()
  }

  function goGroups() {
    window.history.replaceState(null, '', '/')
    setView({ name: 'groups' })
  }

  return (
    <div className="app">
      <header className="app-header">
        <h1>
          Weight Loss <span>Group Challenge</span>
        </h1>
        {session && (
          <span style={{ display: 'flex', gap: 12 }}>
            <button className="link-btn" type="button" onClick={() => setView({ name: 'profile' })}>
              Profile
            </button>
            <button className="link-btn" type="button" onClick={signOut}>
              Sign out
            </button>
          </span>
        )}
      </header>

      <AddToHomeScreen />

      {!isSupabaseConfigured || !supabase ? (
        <div className="card">
          <h2>Supabase not configured</h2>
          <p>
            Add the project URL and anon key to get started. Copy{' '}
            <code>.env.example</code> to <code>.env</code> and fill in{' '}
            <code>VITE_SUPABASE_URL</code> and <code>VITE_SUPABASE_ANON_KEY</code>{' '}
            from the Supabase project dashboard, then restart the dev server.
          </p>
          <p className="small muted">
            No live Supabase project exists yet — this app is built against
            config placeholders until one is created.
          </p>
        </div>
      ) : checking ? (
        <p className="muted">Loading…</p>
      ) : session && recovery ? (
        <ResetPassword
          onDone={() => {
            setRecovery(false)
            setView({ name: 'groups' })
          }}
        />
      ) : view.name === 'join' ? (
        <JoinByLink
          token={view.token}
          session={session}
          onJoined={(groupId) => {
            window.history.replaceState(null, '', '/')
            setView({ name: 'group', groupId })
          }}
          onBack={goGroups}
        />
      ) : !session ? (
        view.name === 'auth' ? (
          <AuthForm
            initialMode={view.mode}
            onBack={() => setView({ name: 'landing' })}
          />
        ) : (
          <LandingPage
            onSignIn={() => setView({ name: 'auth', mode: 'signin' })}
            onCreateAccount={() => setView({ name: 'auth', mode: 'signup' })}
          />
        )
      ) : view.name === 'create' ? (
        <CreateGroup
          user={session.user}
          onCreated={(groupId) => setView({ name: 'group', groupId })}
          onCancel={() => setView({ name: 'groups' })}
        />
      ) : view.name === 'group' ? (
        <GroupDetail
          user={session.user}
          groupId={view.groupId}
          onBack={() => setView({ name: 'groups' })}
        />
      ) : view.name === 'profile' ? (
        <div>
          <button className="link-btn" type="button" onClick={() => setView({ name: 'groups' })}>
            ← My Groups
          </button>
          <div style={{ marginTop: 12 }}>
            <ProfileScreen user={session.user} />
          </div>
        </div>
      ) : (
        <MyGroups
          user={session.user}
          onOpenGroup={(groupId) => setView({ name: 'group', groupId })}
          onCreateGroup={() => setView({ name: 'create' })}
        />
      )}
    </div>
  )
}
