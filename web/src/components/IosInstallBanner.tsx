import { useEffect, useState } from 'react'
import { isIOS, isSafariOnIOS, isStandalone } from './AddToHomeScreen'

const STORAGE_KEY = 'wlc-ios-install-dismissed'

/**
 * Small dismissible iPhone/iPad install banner. Apple offers no
 * automatic install prompt, so this teaches iOS visitors how to add
 * the site to their Home Screen themselves.
 *
 * Shows only on iOS, only when the site is not already running
 * installed (standalone mode), and only until dismissed — dismissal
 * is remembered in localStorage. Never shows on Android or desktop.
 * Safari gets the Share → Add to Home Screen steps; Chrome/Firefox
 * on iOS can't do that, so they get told to open the site in Safari.
 */
export default function IosInstallBanner() {
  const [visible, setVisible] = useState(false)

  useEffect(() => {
    try {
      if (
        isIOS() &&
        !isStandalone() &&
        localStorage.getItem(STORAGE_KEY) !== '1'
      ) {
        setVisible(true)
      }
    } catch {
      // localStorage unavailable (private mode) — just don't show it.
    }
  }, [])

  if (!visible) return null

  function dismiss() {
    try {
      localStorage.setItem(STORAGE_KEY, '1')
    } catch {
      // ignore
    }
    setVisible(false)
  }

  return (
    <div className="ios-install-banner" role="region" aria-label="Install app">
      <svg
        className="ios-install-banner-icon"
        width="18"
        height="18"
        viewBox="0 0 24 24"
        fill="none"
        stroke="currentColor"
        strokeWidth="2"
        strokeLinecap="round"
        strokeLinejoin="round"
        aria-hidden="true"
      >
        <path d="M12 15V3" />
        <path d="m7 8 5-5 5 5" />
        <path d="M5 12v7a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2v-7" />
      </svg>
      <p>
        {isSafariOnIOS() ? (
          <>
            Install the app: tap <strong>Share</strong>, then{' '}
            <strong>Add to Home Screen</strong>.
          </>
        ) : (
          <>
            Open this site in Safari, then tap <strong>Share</strong> →{' '}
            <strong>Add to Home Screen</strong>.
          </>
        )}
      </p>
      <button
        className="ios-install-banner-dismiss"
        type="button"
        aria-label="Dismiss install banner"
        onClick={dismiss}
      >
        ×
      </button>
    </div>
  )
}
