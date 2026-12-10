import { useEffect, useState } from 'react'

const STORAGE_KEY = 'qfl-a2hs-dismissed'

function isMobileBrowser(): boolean {
  if (typeof navigator === 'undefined') return false
  return /iphone|ipad|ipod|android/i.test(navigator.userAgent)
}

export function isStandalone(): boolean {
  if (typeof window === 'undefined') return false
  return (
    window.matchMedia('(display-mode: standalone)').matches ||
    (navigator as Navigator & { standalone?: boolean }).standalone === true
  )
}

/**
 * iOS detection, robust for iPadOS 13+: iPads report as Mac
 * (platform MacIntel) but still have touch points.
 */
export function isIOS(): boolean {
  if (typeof navigator === 'undefined') return false
  return (
    /iphone|ipad|ipod/i.test(navigator.userAgent) ||
    (navigator.platform === 'MacIntel' && navigator.maxTouchPoints > 1)
  )
}

/**
 * True when the iOS browser is Safari itself. Chrome (CriOS) and
 * Firefox (FxiOS) on iOS cannot Add to Home Screen.
 */
export function isSafariOnIOS(): boolean {
  if (typeof navigator === 'undefined') return false
  return (
    !/crios|fxios/i.test(navigator.userAgent) &&
    typeof navigator.vendor === 'string' &&
    navigator.vendor.includes('Apple')
  )
}

/**
 * First-visit Add to Home Screen help card. Shows once on a mobile
 * browser; dismissal is remembered in localStorage.
 */
export default function AddToHomeScreen() {
  const [visible, setVisible] = useState(false)

  useEffect(() => {
    try {
      if (
        isMobileBrowser() &&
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
    <div className="card a2hs">
      <h2>Add to Home Screen</h2>
      <p className="small" style={{ margin: '0 0 8px' }}>
        Install this app on your phone for quick access:
      </p>
      {isIOS() ? (
        <ol className="small">
          <li>Tap the Share button in Safari.</li>
          <li>Scroll down and tap Add to Home Screen.</li>
          <li>Tap Add.</li>
        </ol>
      ) : (
        <ol className="small">
          <li>Tap the menu (⋮) in Chrome.</li>
          <li>Tap Add to Home screen.</li>
          <li>Tap Add.</li>
        </ol>
      )}
      <button className="btn btn-secondary" type="button" onClick={dismiss}>
        Got it
      </button>
    </div>
  )
}
