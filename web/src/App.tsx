import { useEffect, useState } from 'react'
import type { Session } from '@supabase/supabase-js'
import { isSupabaseConfigured, supabase } from './lib/supabase'
import AuthForm from './components/AuthForm'
import MyGroups from './components/MyGroups'
import CreateGroup from './components/CreateGroup'
import GroupDetail from './components/GroupDetail'
import AddToHomeScreen from './components/AddToHomeScreen'

type View =
  | { name: 'groups' }
  | { name: 'create' }
  | { name: 'group'; groupId: string }

/**
 * Navigation is by group id, passed to the detail screen — never a single
 * stored "current group". A user can be in many groups and move between
 * them freely.
 */
export default function App() {
  const [session, setSession] = useState<Session | null>(null)
  const [checking, setChecking] = useState(true)
  const [view, setView] = useState<View>({ name: 'groups' })

  useEffect(() => {
    if (!supabase) {
      setChecking(false)
      return
    }
    supabase.auth.getSession().then(({ data }) => {
      setSession(data.session)
      setChecking(false)
    })
    const { data: listener } = supabase.auth.onAuthStateChange((_event, s) => {
      setSession(s)
      if (!s) setView({ name: 'groups' })
    })
    return () => listener.subscription.unsubscribe()
  }, [])

  async function signOut() {
    if (supabase) await supabase.auth.signOut()
  }

  return (
    <div className="app">
      <header className="app-header">
        <h1>
          Weight Loss <span>Group Challenge</span>
        </h1>
        {session && (
          <button className="link-btn" type="button" onClick={signOut}>
            Sign out
          </button>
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
      ) : !session ? (
        <AuthForm />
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
