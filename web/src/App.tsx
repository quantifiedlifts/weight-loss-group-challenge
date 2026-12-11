import { useEffect, useRef, useState } from 'react'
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
import DemoGroup from './components/DemoGroup'
import AddToHomeScreen from './components/AddToHomeScreen'
import { getDisplayPrefs, setFontPref, setThemePref, type FontSizePref, type ThemePref } from './lib/display'

type View =
  | { name: 'landing' }
  | { name: 'demo' }
  | { name: 'auth'; mode: 'signin' | 'signup' }
  | { name: 'groups' }
  | { name: 'create' }
  | { name: 'group'; groupId: string }
  | { name: 'profile' }
  | { name: 'join'; token: string }

/** Deep link: /join/<invite-token> (plan §6c). Group pages are also
 * addressable: /group/<id> so a refresh restores the group instead of
 * dropping back to the groups list. */
function viewFromPath(pathname: string, session: Session | null): View {
  const m = pathname.match(/^\/join\/([A-Za-z0-9]+)\/?$/)
  if (m) return { name: 'join', token: m[1] }
  const g = pathname.match(/^\/group\/([A-Za-z0-9-]+)\/?$/)
  if (g) return { name: 'group', groupId: g[1] }
  return session ? { name: 'groups' } : { name: 'landing' }
}

function initialView(): View {
  return viewFromPath(window.location.pathname, null)
}

/** Guard for views read back out of history.state on popstate. */
function isView(v: unknown): v is View {
  if (!v || typeof v !== 'object') return false
  const o = v as Record<string, unknown>
  switch (o.name) {
    case 'landing':
    case 'demo':
    case 'groups':
    case 'profile':
    case 'create':
      return true
    case 'auth':
      return o.mode === 'signin' || o.mode === 'signup'
    case 'group':
      return typeof o.groupId === 'string'
    case 'join':
      return typeof o.token === 'string'
    default:
      return false
  }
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
  // Display settings live in the header gear menu (device-local prefs).
  const [displayOpen, setDisplayOpen] = useState(false)
  const [fontPref, setFontPrefState] = useState<FontSizePref>(() => getDisplayPrefs().font)
  const [themePref, setThemePrefState] = useState<ThemePref>(() => getDisplayPrefs().theme)
  // True while the session came from a password-reset link: show the
  // set-a-new-password screen instead of the groups list.
  const [recovery, setRecovery] = useState(false)
  // Shown on the landing page when a reset link could not be used.
  const [recoveryError, setRecoveryError] = useState('')

  /**
   * Handle auth links landing on the site (password reset, email confirm).
   * The Supabase client rejects a callback whose flow doesn't match its
   * own, so the app exchanges the code / sets the session itself instead
   * of silently dropping the user on the landing page. Returns true if a
   * callback was handled.
   */
  async function handleAuthCallback(): Promise<boolean> {
    if (!supabase) return false
    const url = new URL(window.location.href)
    const code = url.searchParams.get('code')
    if (code) {
      const { error } = await supabase.auth.exchangeCodeForSession(code)
      // Strip the one-time code so a reload doesn't re-exchange it.
      window.history.replaceState(null, '', url.pathname)
      if (error) {
        // e.g. the link was opened in a different browser than the one
        // that requested it, so the PKCE verifier isn't here.
        setRecoveryError(
          'That reset link could not be used — open it in the same browser you requested it from, or request a new reset email.',
        )
        return false
      }
      return true
    }
    const hash = new URLSearchParams(url.hash.slice(1))
    const accessToken = hash.get('access_token')
    if (accessToken) {
      const { error } = await supabase.auth.setSession({
        access_token: accessToken,
        refresh_token: hash.get('refresh_token') ?? '',
      })
      window.history.replaceState(null, '', url.pathname)
      if (error) return false
      if (hash.get('type') === 'recovery') setRecovery(true)
      return true
    }
    return false
  }

  useEffect(() => {
    if (!supabase) {
      setChecking(false)
      return
    }
    // Subscribe first: the callback exchange below fires PASSWORD_RECOVERY.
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
    ;(async () => {
      await handleAuthCallback()
      const { data } = await supabase.auth.getSession()
      setSession(data.session)
      setChecking(false)
    })()
    return () => listener.subscription.unsubscribe()
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [])

  async function signOut() {
    if (supabase) await supabase.auth.signOut()
  }

  /**
   * Screen-level navigation. Every screen change pushes a history entry
   * (back actions replace instead) carrying the view in state, so the
   * browser/PWA back button walks back through the app: back from a group
   * returns to My Groups, back from My Groups exits to the previous site.
   * Tab switches inside a group never call this — they are in-screen state.
   */
  function navigate(v: View, replace = false) {
    const url =
      v.name === 'group'
        ? `/group/${v.groupId}`
        : v.name === 'join'
          ? `/join/${v.token}`
          : '/'
    if (replace) window.history.replaceState({ view: v }, '', url)
    else window.history.pushState({ view: v }, '', url)
    setView(v)
  }

  function goGroups() {
    navigate({ name: 'groups' }, true)
  }

  // Browser/PWA back button: restore the view from the history entry.
  // Entries made before this change carry no state, so fall back to the URL.
  useEffect(() => {
    const onPop = (e: PopStateEvent) => {
      const st = (e.state ?? {}) as { view?: unknown }
      setView(isView(st.view) ? st.view : viewFromPath(window.location.pathname, session))
    }
    window.addEventListener('popstate', onPop)
    return () => window.removeEventListener('popstate', onPop)
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [session])

  // Fresh sign-in (or first load with a saved session): make My Groups the
  // current history entry, so browser back from it exits the site instead
  // of reopening the sign-in screen.
  const prevSession = useRef<Session | null>(null)
  useEffect(() => {
    if (session && !prevSession.current) {
      if (view.name === 'auth' || view.name === 'demo' || view.name === 'landing') {
        navigate({ name: 'groups' }, true)
      }
    }
    prevSession.current = session
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [session])

  return (
    <div className="app">
      {displayOpen && <div className="menu-overlay" onClick={() => setDisplayOpen(false)} />}
      <header className="app-header">
        <div
          className="app-brand app-brand-link"
          onClick={goGroups}
          role="button"
          tabIndex={0}
          onKeyDown={(e) => {
            if (e.key === 'Enter') goGroups()
          }}
          title="Go to My Groups"
        >
          <img className="app-logo" src="/logo.png" alt="Weight Loss Group Challenge logo" />
          <h1>
            Weight Loss <span>Group Challenge</span>
          </h1>
        </div>
        <span className="header-actions">
          <button
            className="gear-btn"
            type="button"
            aria-label="Display settings"
            onClick={() => {
              // Re-read in case prefs changed from the landing page card.
              setFontPrefState(getDisplayPrefs().font)
              setThemePrefState(getDisplayPrefs().theme)
              setDisplayOpen((o) => !o)
            }}
          >
            ⚙️
          </button>
          {session && (
            <>
              <button className="link-btn" type="button" onClick={() => { if (view.name !== 'profile') navigate({ name: 'profile' }) }}>
                Profile
              </button>
              <button className="link-btn" type="button" onClick={signOut}>
                Sign out
              </button>
            </>
          )}
          {!session && view.name !== 'auth' && (
            <button className="link-btn" type="button" onClick={() => navigate({ name: 'auth', mode: 'signin' })}>
              Sign in
            </button>
          )}
          {displayOpen && (
            <div className="display-menu">
              <h2>Display</h2>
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
          )}
        </span>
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
            navigate({ name: 'groups' }, true)
          }}
        />
      ) : view.name === 'join' ? (
        <JoinByLink
          token={view.token}
          session={session}
          onJoined={(groupId) => {
            navigate({ name: 'group', groupId })
          }}
          onBack={goGroups}
        />
      ) : !session ? (
        view.name === 'auth' ? (
          <AuthForm
            initialMode={view.mode}
            onBack={() => navigate({ name: 'landing' }, true)}
            onDemo={() => navigate({ name: 'demo' })}
          />
        ) : view.name === 'demo' ? (
          <DemoGroup
            onBack={() => navigate({ name: 'landing' }, true)}
            onCreateAccount={() => navigate({ name: 'auth', mode: 'signup' })}
          />
        ) : (
          <>
            {recoveryError && (
              <div className="card">
                <div className="error">{recoveryError}</div>
              </div>
            )}
            <LandingPage
              onSignIn={() => navigate({ name: 'auth', mode: 'signin' })}
              onCreateAccount={() => navigate({ name: 'auth', mode: 'signup' })}
            />
          </>
        )
      ) : view.name === 'create' ? (
        <CreateGroup
          onCreated={(groupId) => {
            navigate({ name: 'group', groupId })
          }}
          onCancel={() => navigate({ name: 'groups' }, true)}
        />
      ) : view.name === 'group' ? (
        <GroupDetail
          user={session.user}
          groupId={view.groupId}
          onBack={goGroups}
        />
      ) : view.name === 'profile' ? (
        <div>
          <button className="link-btn" type="button" style={{ fontWeight: 600 }} onClick={goGroups}>
            ← My Groups
          </button>
          <div style={{ marginTop: 12 }}>
            <ProfileScreen user={session.user} />
          </div>
        </div>
      ) : (
        <MyGroups
          user={session.user}
          onOpenGroup={(groupId) => {
            navigate({ name: 'group', groupId })
          }}
          onCreateGroup={() => navigate({ name: 'create' })}
          onJoinByLink={(token) => {
            navigate({ name: 'join', token })
          }}
        />
      )}
    </div>
  )
}
