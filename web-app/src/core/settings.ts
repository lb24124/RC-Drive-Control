// Traduccion de android-app/.../settings/AppSettings.kt (+ persistencia en localStorage)
import type { ProtocolMode } from './protocol'

export type DriveMode = 'TOUCH' | 'KEYBOARD'
export type VisualTheme = 'RACING' | 'NEON' | 'HIGH_CONTRAST'
export const THEME_LABEL: Record<VisualTheme, string> = {
  RACING: 'Deportivo rojo', NEON: 'Carbono cian', HIGH_CONTRAST: 'Alto contraste',
}

/** Acciones del teclado fisico (reasignables). */
export type KeyAction =
  | 'FORWARD' | 'BACKWARD' | 'LEFT' | 'RIGHT'
  | 'FORWARD_ALT' | 'BACKWARD_ALT' | 'LEFT_ALT' | 'RIGHT_ALT'
  | 'BRAKE' | 'EMERGENCY' | 'POWER_UP' | 'POWER_DOWN'

export const KEY_ACTIONS: { action: KeyAction; label: string }[] = [
  { action: 'FORWARD', label: 'Avanzar' }, { action: 'BACKWARD', label: 'Retroceder' },
  { action: 'LEFT', label: 'Girar izquierda' }, { action: 'RIGHT', label: 'Girar derecha' },
  { action: 'FORWARD_ALT', label: 'Avanzar (alternativa)' }, { action: 'BACKWARD_ALT', label: 'Retroceder (alternativa)' },
  { action: 'LEFT_ALT', label: 'Izquierda (alternativa)' }, { action: 'RIGHT_ALT', label: 'Derecha (alternativa)' },
  { action: 'BRAKE', label: 'Frenado activo' }, { action: 'EMERGENCY', label: 'Parada de emergencia' },
  { action: 'POWER_UP', label: 'Aumentar potencia' }, { action: 'POWER_DOWN', label: 'Disminuir potencia' },
]

/** Codigos KeyboardEvent.code (independientes de la distribucion del teclado). */
export const DEFAULT_KEYS: Record<KeyAction, string> = {
  FORWARD: 'KeyW', BACKWARD: 'KeyS', LEFT: 'KeyA', RIGHT: 'KeyD',
  FORWARD_ALT: 'ArrowUp', BACKWARD_ALT: 'ArrowDown', LEFT_ALT: 'ArrowLeft', RIGHT_ALT: 'ArrowRight',
  BRAKE: 'Space', EMERGENCY: 'Escape', POWER_UP: 'NumpadAdd', POWER_DOWN: 'Minus',
}

/** Teclas adicionales equivalentes ('=' sin Shift para '+', teclado numerico). */
export const EXTRA_KEYS: Record<string, KeyAction> = {
  Equal: 'POWER_UP', BracketRight: 'POWER_UP', NumpadSubtract: 'POWER_DOWN',
}

export interface AppSettings {
  // ---- Locales (app) ----
  driveMode: DriveMode
  protocol: ProtocolMode
  /** El TX del Arduino (pin 13) esta cableado al RXD del HC-05 (telemetria). */
  bidirectional: boolean
  keyboardPowerStep: number
  sounds: boolean
  vibration: boolean
  autoReconnect: boolean
  theme: VisualTheme
  keyBindings: Record<KeyAction, string>
  // ---- Firmware avanzado (Arduino) ----
  fwMaxPower: number
  fwTestPower: number
  fwProgressive: boolean
  fwRampMs: number
  fwSafetyDistance: number
  fwStaggered: boolean
  fwKick: boolean
  fwKickMs: number
  fwTurnFactor: number
  fwWatchdogMs: number
  fwSensors: boolean
  fwTelemetryEvery: number
}

export const DEFAULT_SETTINGS: AppSettings = {
  driveMode: 'TOUCH', protocol: 'COMPATIBLE', bidirectional: false, keyboardPowerStep: 10,
  sounds: true, vibration: true, autoReconnect: false, theme: 'RACING', keyBindings: { ...DEFAULT_KEYS },
  fwMaxPower: 150, fwTestPower: 150, fwProgressive: false, fwRampMs: 800, fwSafetyDistance: 5,
  fwStaggered: true, fwKick: false, fwKickMs: 80, fwTurnFactor: 100, fwWatchdogMs: 500,
  fwSensors: true, fwTelemetryEvery: 3,
}

const clamp = (v: number, lo: number, hi: number) => Math.min(hi, Math.max(lo, v))

/** Paso de rampa por cada 10 ms equivalente al tiempo configurado. */
export const fwRampStep = (s: AppSettings) =>
  !s.fwProgressive ? 255 : clamp(Math.trunc((255 * 10) / clamp(s.fwRampMs, 10, 5000)), 1, 255)

/** Parametros a enviar al firmware avanzado, en orden (TL primero habilita las respuestas). */
export function firmwareParams(s: AppSettings): [string, number][] {
  return [
    ['TL', s.bidirectional ? clamp(s.fwTelemetryEvery, 1, 20) : 0],
    ['VM', clamp(s.fwMaxPower, 0, 255)],
    ['VP', clamp(s.fwTestPower, 0, 255)],
    ['RA', fwRampStep(s)],
    ['DS', clamp(s.fwSafetyDistance, 2, 60)],
    ['ES', s.fwStaggered ? 1 : 0],
    ['KI', s.fwKick ? 1 : 0],
    ['KM', clamp(s.fwKickMs, 0, 300)],
    ['GI', clamp(s.fwTurnFactor, 0, 200)],
    ['WD', clamp(s.fwWatchdogMs, 200, 3000)],
    ['SE', s.fwSensors ? 1 : 0],
  ]
}

export function actionForKey(s: AppSettings, code: string): KeyAction | null {
  for (const { action } of KEY_ACTIONS) if (s.keyBindings[action] === code) return action
  return EXTRA_KEYS[code] ?? null
}

const STORAGE_KEY = 'rcdc.settings.v1'

export function loadSettings(): AppSettings {
  try {
    const raw = localStorage.getItem(STORAGE_KEY)
    if (!raw) return { ...DEFAULT_SETTINGS, keyBindings: { ...DEFAULT_KEYS } }
    const p = JSON.parse(raw) as Partial<AppSettings>
    return { ...DEFAULT_SETTINGS, ...p, keyBindings: { ...DEFAULT_KEYS, ...(p.keyBindings ?? {}) } }
  } catch {
    return { ...DEFAULT_SETTINGS, keyBindings: { ...DEFAULT_KEYS } }
  }
}

export function saveSettings(s: AppSettings) {
  try { localStorage.setItem(STORAGE_KEY, JSON.stringify(s)) } catch { /* almacenamiento no disponible */ }
}
