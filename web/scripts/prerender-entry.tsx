import { renderToString } from 'react-dom/server'
import LandingPage from '../src/components/LandingPage'

// Build-time only: renders the public landing view to static HTML.
// Server-render stub: LandingPage reads display prefs (localStorage) in
// useState initializers. No real prefs exist at build time, so the
// defaults apply (normal text, dark theme). Nothing else in the landing
// view touches browser APIs during render — banners only read them
// inside useEffect, which renderToString skips.
;(globalThis as unknown as { localStorage: Storage }).localStorage = {
  getItem: () => null,
  setItem: () => {},
  removeItem: () => {},
  clear: () => {},
  key: () => null,
  length: 0,
} as Storage

process.stdout.write(
  renderToString(<LandingPage onSignIn={() => {}} onCreateAccount={() => {}} />),
)
