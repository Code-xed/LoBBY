export type ThemePref = 'light' | 'dark' | 'system'
const KEY = 'localbridge.theme'

export function getThemePref(): ThemePref {
  try {
    const v = localStorage.getItem(KEY)
    return v === 'light' || v === 'dark' ? v : 'system'
  } catch { return 'system' }
}
export function applyTheme(pref: ThemePref) {
  try { localStorage.setItem(KEY, pref) } catch { /* ignore */ }
  const dark = pref === 'dark' || (pref === 'system' && matchMedia('(prefers-color-scheme: dark)').matches)
  document.documentElement.dataset.theme = dark ? 'dark' : 'light'
  document.querySelector('meta[name="theme-color"]')?.setAttribute('content', dark ? '#0d1521' : '#f4f6f8')
}
export const isDark = () => document.documentElement.dataset.theme === 'dark'
