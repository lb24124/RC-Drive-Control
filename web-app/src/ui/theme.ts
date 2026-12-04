// Traduccion de android-app/.../ui/theme/Theme.kt
import type { VisualTheme } from '../core/settings'

/** Colores de estado de seguridad (rojo / amarillo / verde). */
export const Safety = {
  Ok: '#2ECC71', Warn: '#FFC107', Danger: '#E53935', Off: '#5B636E', Info: '#4FC3F7',
}
export const SIM_COLOR = '#BA68C8'
export const ORANGE = '#FF9800'

export interface RcPalette {
  background: string; panel: string; panelBorder: string; accent: string
  text: string; textDim: string; metalLight: string; metalDark: string
}

export function paletteFor(t: VisualTheme): RcPalette {
  switch (t) {
    case 'NEON': return { background: '#070B10', panel: '#111820', panelBorder: '#1F3240', accent: '#00E5FF', text: '#E0F7FA', textDim: '#8FA9B5', metalLight: '#5E7380', metalDark: '#1B252D' }
    case 'HIGH_CONTRAST': return { background: '#000000', panel: '#111111', panelBorder: '#FFFFFF', accent: '#FFEB3B', text: '#FFFFFF', textDim: '#DDDDDD', metalLight: '#BDBDBD', metalDark: '#303030' }
    default: return { background: '#0B0D10', panel: '#161A20', panelBorder: '#2C333C', accent: '#E53935', text: '#ECEFF1', textDim: '#9AA4AF', metalLight: '#6E7781', metalDark: '#262B31' }
  }
}

/** Color con transparencia (equivalente a Color.copy(alpha)). */
export function alpha(hex: string, a: number): string {
  const h = hex.replace('#', '')
  const r = parseInt(h.substring(0, 2), 16), g = parseInt(h.substring(2, 4), 16), b = parseInt(h.substring(4, 6), 16)
  return `rgba(${r},${g},${b},${a})`
}

export function applyPaletteVars(p: RcPalette) {
  const s = document.documentElement.style
  s.setProperty('--bg', p.background); s.setProperty('--panel', p.panel); s.setProperty('--panel-border', p.panelBorder)
  s.setProperty('--accent', p.accent); s.setProperty('--text', p.text); s.setProperty('--text-dim', p.textDim)
  s.setProperty('--metal-light', p.metalLight); s.setProperty('--metal-dark', p.metalDark)
  s.setProperty('--accent-18', alpha(p.accent, 0.18))
  s.setProperty('--metal-light-70', alpha(p.metalLight, 0.7))
  s.setProperty('--panel-98', alpha(p.panel, 0.98))
  document.querySelector('meta[name="theme-color"]')?.setAttribute('content', p.background)
}
