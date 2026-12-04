// Equivalente web de MainActivity.kt + RcApp(): enrutado de pantallas, teclado, perdida de foco.
import { useEffect, useSyncExternalStore } from 'react'
import type { AppModel } from './model'
import { DiagnosticsScreen } from './ui/screens/DiagnosticsScreen'
import { HomeScreen } from './ui/screens/HomeScreen'
import { KeyboardDriveScreen } from './ui/screens/KeyboardDriveScreen'
import { SettingsScreen } from './ui/screens/SettingsScreen'
import { TouchDriveScreen } from './ui/screens/TouchDriveScreen'
import { applyPaletteVars, paletteFor } from './ui/theme'

export function App({ m }: { m: AppModel }) {
  useSyncExternalStore(m.subscribe, m.getVersion)

  useEffect(() => { applyPaletteVars(paletteFor(m.settings.theme)) }, [m, m.settings.theme])

  useEffect(() => {
    const down = (e: KeyboardEvent) => {
      if (e.ctrlKey || e.metaKey || e.altKey) return
      if (m.onKeyEvent(e.code, true, e.repeat)) e.preventDefault()
    }
    const up = (e: KeyboardEvent) => { if (m.onKeyEvent(e.code, false, false)) e.preventDefault() }
    // Seguridad: cualquier perdida de foco detiene el vehiculo y exige soltar
    const lost = () => m.onFocusLost()
    const vis = () => { if (document.visibilityState !== 'visible') m.onFocusLost() }
    const unlock = () => m.feedback.unlock()
    window.addEventListener('keydown', down)
    window.addEventListener('keyup', up)
    window.addEventListener('blur', lost)
    window.addEventListener('pagehide', lost)
    document.addEventListener('visibilitychange', vis)
    document.addEventListener('freeze', lost)
    window.addEventListener('pointerdown', unlock, { once: true })
    const ctx = (e: Event) => e.preventDefault()
    window.addEventListener('contextmenu', ctx)
    return () => {
      window.removeEventListener('keydown', down)
      window.removeEventListener('keyup', up)
      window.removeEventListener('blur', lost)
      window.removeEventListener('pagehide', lost)
      document.removeEventListener('visibilitychange', vis)
      document.removeEventListener('freeze', lost)
      window.removeEventListener('pointerdown', unlock)
      window.removeEventListener('contextmenu', ctx)
    }
  }, [m])

  // Mensajes temporales (equivalente al Snackbar)
  useEffect(() => {
    if (m.message === null) return
    const t = setTimeout(() => m.setMessage(null), 6000)
    return () => clearTimeout(t)
  }, [m, m.message])

  return (
    <div className="app">
      {m.screen === 'HOME' && <HomeScreen m={m} />}
      {m.screen === 'TOUCH' && <TouchDriveScreen m={m} />}
      {m.screen === 'KEYBOARD' && <KeyboardDriveScreen m={m} />}
      {m.screen === 'DIAGNOSTICS' && <DiagnosticsScreen m={m} />}
      {m.screen === 'SETTINGS' && <SettingsScreen m={m} />}
      {m.message !== null && (
        <div className="snackbar" role="status" data-testid="message">
          <span className="grow">{m.message}</span>
          <button type="button" className="text-button" onClick={() => m.setMessage(null)}>OK</button>
        </div>
      )}
      <div className="rotate-hint">Gire el dispositivo a horizontal para conducir con más comodidad.</div>
    </div>
  )
}
