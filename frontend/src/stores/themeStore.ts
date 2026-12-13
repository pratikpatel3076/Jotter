import { create } from 'zustand'
import { persist } from 'zustand/middleware'

export type Theme = 'dark' | 'light' | 'system'
export type AccentColor = 'indigo' | 'violet' | 'emerald' | 'amber' | 'rose'

// Each accent needs its own shade per theme so text on it and in it stays readable.
const ACCENTS: Record<AccentColor, Record<'dark' | 'light', { color: string; on: string }>> = {
  indigo: { dark: { color: '#9BA1FF', on: '#14153A' }, light: { color: '#4F46E5', on: '#FFFFFF' } },
  violet: { dark: { color: '#B69CFB', on: '#1D1238' }, light: { color: '#6D28D9', on: '#FFFFFF' } },
  emerald: { dark: { color: '#34D399', on: '#04231A' }, light: { color: '#047857', on: '#FFFFFF' } },
  amber: { dark: { color: '#E2B04A', on: '#1D1705' }, light: { color: '#8A6314', on: '#FFFFFF' } },
  rose: { dark: { color: '#FB8A9B', on: '#2A060D' }, light: { color: '#BE123C', on: '#FFFFFF' } },
}

export const ACCENT_COLORS = Object.fromEntries(
  Object.entries(ACCENTS).map(([name, shades]) => [name, shades.dark.color]),
) as Record<AccentColor, string>

interface ThemeStore {
  theme: Theme
  accent: AccentColor
  setTheme: (t: Theme) => void
  setAccent: (accent: AccentColor) => void
}

export const useThemeStore = create<ThemeStore>()(
  persist(
    (set) => ({
      theme: 'dark',
      accent: 'amber',
      setTheme: (theme) => {
        set({ theme })
        applyTheme(theme)
      },
      setAccent: (accent) => {
        set({ accent })
        applyAccent(accent)
      },
    }),
    {
      name: 'jotter-theme',
      version: 1,
      // Indigo used to be the default, so people still on it move to amber once.
      migrate: (stored) => {
        const state = stored as ThemeStore
        return state.accent === 'indigo' ? { ...state, accent: 'amber' as const } : state
      },
    },
  ),
)

export function applyTheme(theme: Theme) {
  const root = document.documentElement
  const dark = theme === 'system'
    ? window.matchMedia('(prefers-color-scheme: dark)').matches
    : theme === 'dark'
  root.setAttribute('data-theme', dark ? 'dark' : 'light')
  // The store is still being created if this runs during hydration.
  applyAccent(useThemeStore?.getState().accent ?? 'amber')
}

export function applyAccent(accent: AccentColor) {
  const root = document.documentElement
  const mode = root.getAttribute('data-theme') === 'light' ? 'light' : 'dark'
  const shade = (ACCENTS[accent] ?? ACCENTS.amber)[mode]
  root.style.setProperty('--color-primary', shade.color)
  root.style.setProperty('--color-primary-foreground', shade.on)
}

export function initTheme() {
  applyTheme(useThemeStore.getState().theme)

  // Watch system preference changes
  window.matchMedia('(prefers-color-scheme: dark)').addEventListener('change', () => {
    if (useThemeStore.getState().theme === 'system') applyTheme('system')
  })
}
