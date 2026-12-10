/** Display preferences: text size + light/dark theme.
 *  Device-local (localStorage), not account data — the same account can
 *  look different on a phone and a laptop. */

export type FontSizePref = 'normal' | 'large' | 'xl'
export type ThemePref = 'light' | 'dark'

export const FONT_SCALES: Record<FontSizePref, number> = {
  normal: 1,
  large: 1.15,
  xl: 1.3,
}

export function getDisplayPrefs(): { font: FontSizePref; theme: ThemePref } {
  const font = localStorage.getItem('wlc-font')
  const theme = localStorage.getItem('wlc-theme')
  return {
    font: font === 'large' || font === 'xl' ? font : 'normal',
    theme: theme === 'light' ? 'light' : 'dark',
  }
}

/** Apply the saved prefs to <html> so the CSS variables take effect. */
export function applyDisplayPrefs() {
  const { font, theme } = getDisplayPrefs()
  document.documentElement.dataset.theme = theme
  document.documentElement.dataset.font = font
}

export function setFontPref(font: FontSizePref) {
  localStorage.setItem('wlc-font', font)
  applyDisplayPrefs()
}

export function setThemePref(theme: ThemePref) {
  localStorage.setItem('wlc-theme', theme)
  applyDisplayPrefs()
}
