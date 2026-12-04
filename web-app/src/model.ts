// Equivalente web de android-app/.../MainViewModel.kt
import { CommLog, DriveController, type InputSource, type LinkState, type VehicleLink } from './core/controller'
import { Feedback } from './core/feedback'
import { AdvancedEncoder, parseIncoming, type Telemetry } from './core/protocol'
import {
  actionForKey, DEFAULT_KEYS, DEFAULT_SETTINGS, firmwareParams, loadSettings, saveSettings,
  type AppSettings, type KeyAction,
} from './core/settings'
import { portKey, portLabel, SerialLink, serialSupport, type SerialSupport } from './link/serialLink'
import { SimulatedLink } from './link/simLink'

export type Screen = 'HOME' | 'TOUCH' | 'KEYBOARD' | 'DIAGNOSTICS' | 'SETTINGS'

/** Estado del vehiculo simulado para la vista (datos SIMULADOS). */
export interface SimSnapshot {
  motorPct: number[]; envFront: number | null; envRear: number | null
  blockFront: boolean; blockRear: boolean; latchFront: boolean; latchRear: boolean
  braking: boolean; estop: boolean; requireNeutral: boolean
}

export interface PortItem { port: SerialPort; key: string; label: string }

const LAST_PORT_KEY = 'rcdc.lastPort'
const delay = (ms: number) => new Promise((r) => setTimeout(r, ms))

export class AppModel {
  readonly log = new CommLog()
  readonly controller = new DriveController(this.log)
  readonly feedback = new Feedback()
  readonly serial = new SerialLink()
  readonly simLink = new SimulatedLink(this.log)
  readonly support: SerialSupport = serialSupport()

  settings: AppSettings = loadSettings()
  screen: Screen = 'HOME'
  simulation = false
  ports: PortItem[] = []
  selectedPort: string | null = null
  keyCapture: KeyAction | null = null
  message: string | null = null
  now = Date.now()
  keyboardDetected = false
  telemetry: Telemetry | null = null
  firmwareInfo: { name: string; version: string; timerPwm: boolean } | null = null
  confirmations: Record<string, number> = {}
  lastEvent: [string, number] | null = null
  linkState: LinkState = { kind: 'disconnected' }
  simSnapshot: SimSnapshot | null = null

  private activeLink: VehicleLink = this.serial
  private lastSentParams: Record<string, number> = {}
  private userDisconnected = false
  private lastObstacleBeep = 0
  private reconnecting = false
  private listeners = new Set<() => void>()
  version = 0

  constructor() {
    this.controller.link = this.serial
    this.serial.onState = (s) => { if (this.activeLink === this.serial) this.onLinkStateChanged(s) }
    this.serial.onLine = (l) => { if (this.activeLink === this.serial) this.handleLine(l) }
    this.serial.onInfo = (d, t) => this.log.add(d, t)
    this.simLink.onState = (s) => { if (this.activeLink === this.simLink) this.onLinkStateChanged(s) }
    this.simLink.onLine = (l) => { if (this.activeLink === this.simLink) this.handleLine(l) }
    this.simLink.onStep = () => { this.refreshSim() }
    this.controller.subscribe(() => this.emit())
    this.log.subscribe(() => this.emit())
    this.applySettings(this.settings)
    this.selectedPort = safeGet(LAST_PORT_KEY)
    // Ciclo de envio: 50 Hz de evaluacion, tramas limitadas por el controlador
    setInterval(() => this.controller.tick(), 20)
    setInterval(() => { this.now = Date.now(); this.emit() }, 250)
    if (this.support === 'ok') {
      navigator.serial.addEventListener('disconnect', (e) => {
        this.serial.handlePortDisconnected(e.target as SerialPort)
        void this.refreshPorts()
      })
      navigator.serial.addEventListener('connect', () => void this.refreshPorts())
      void this.refreshPorts()
    }
  }

  // ---------------------------------------------------------------- suscripcion (React)
  subscribe = (l: () => void) => { this.listeners.add(l); return () => { this.listeners.delete(l) } }
  getVersion = () => this.version
  private emit() { this.version++; this.listeners.forEach((l) => l()) }

  // ---------------------------------------------------------------- configuracion
  private applySettings(s: AppSettings) {
    this.controller.settings = s
    this.controller.protocol = s.protocol
    this.feedback.soundEnabled = s.sounds
    this.feedback.vibrationEnabled = s.vibration
    this.simLink.vehicle.legacyFirmware = s.protocol === 'COMPATIBLE'
    if (this.linkState.kind === 'connected' && s.protocol === 'ADVANCED') {
      const changed = firmwareParams(s).filter(([k, v]) => this.lastSentParams[k] !== v)
      if (changed.length > 0) void this.sendParams(changed)
    }
  }

  updateSettings(f: (s: AppSettings) => AppSettings) {
    const n = f(this.settings)
    this.settings = n
    this.applySettings(n)
    saveSettings(n)
    this.emit()
  }

  resetSettings() { this.updateSettings(() => ({ ...DEFAULT_SETTINGS, keyBindings: { ...DEFAULT_KEYS } })) }

  private async sendParams(params: [string, number][]) {
    for (const [k, v] of params) {
      this.controller.sendRaw(AdvancedEncoder.param(k, v))
      this.lastSentParams = { ...this.lastSentParams, [k]: v }
      const c = { ...this.confirmations }; delete c[k]; this.confirmations = c
      this.emit()
      await delay(120)
    }
  }

  private async sendFullConfig() {
    this.lastSentParams = {}; this.confirmations = {}; this.firmwareInfo = null
    await delay(300)
    await this.sendParams(firmwareParams(this.settings))
    await delay(120)
    this.controller.sendRaw(AdvancedEncoder.query())
  }

  // ---------------------------------------------------------------- navegacion / entradas
  navigate(to: Screen) {
    const src: InputSource = to === 'TOUCH' ? 'TOUCH' : to === 'KEYBOARD' ? 'KEYBOARD' : to === 'DIAGNOSTICS' ? 'DIAGNOSTIC' : 'NONE'
    this.controller.setSource(src)
    if (to === 'TOUCH' || to === 'KEYBOARD') this.updateSettings((s) => ({ ...s, driveMode: to === 'TOUCH' ? 'TOUCH' : 'KEYBOARD' }))
    this.screen = to
    this.emit()
  }

  /** Perdida de foco, cambio de pestaña, pantalla bloqueada: parada y exigir soltar. */
  onFocusLost() { this.controller.onFocusLost() }

  /** @returns true si la tecla fue consumida por la app. */
  onKeyEvent(code: string, down: boolean, repeat: boolean): boolean {
    if (down) { this.keyboardDetected = true }
    if (this.keyCapture !== null) {
      if (down && !repeat) { this.assignKey(this.keyCapture, code); this.keyCapture = null; this.emit() }
      return true
    }
    const action = actionForKey(this.settings, code)
    if (action === null) return false
    switch (this.screen) {
      case 'KEYBOARD': return this.controller.onKey(action, down, repeat)
      case 'TOUCH': case 'DIAGNOSTICS':
        if (action === 'EMERGENCY') { if (down && !repeat) this.emergencyStop(); return true }
        return false
      default: return false
    }
  }

  private assignKey(action: KeyAction, code: string) {
    this.updateSettings((s) => {
      const m = { ...s.keyBindings }
      const previous = m[action]
      // Si la tecla ya estaba asignada a otra accion, se intercambian
      for (const k of Object.keys(m) as KeyAction[]) if (m[k] === code && k !== action) m[k] = previous
      m[action] = code
      return { ...s, keyBindings: m }
    })
  }

  emergencyStop() { this.controller.emergencyStop(); this.feedback.signal('EMERGENCY') }
  rearm() { const m = this.controller.rearm(); if (m) this.setMessage(m) }
  setMessage(m: string | null) { this.message = m; this.emit() }

  // ---------------------------------------------------------------- conexion (Web Serial)
  async refreshPorts() {
    if (this.support !== 'ok') return
    try {
      const list = await navigator.serial.getPorts()
      this.ports = list.map((p) => ({ port: p, key: portKey(p), label: portLabel(p) }))
      if (this.selectedPort && !this.ports.some((p) => p.key === this.selectedPort)) this.selectedPort = this.ports[0]?.key ?? null
      if (!this.selectedPort && this.ports.length > 0) this.selectedPort = this.ports[0].key
      this.emit()
    } catch { /* */ }
  }

  selectPort(key: string) { this.selectedPort = key; this.emit() }

  /** "Buscar": abre el selector del navegador con los dispositivos emparejados. */
  async choosePort() {
    this.feedback.unlock()
    if (this.support !== 'ok') { this.setMessage(supportText(this.support)); return }
    try {
      const port = await SerialLink.requestPort()
      await this.refreshPorts()
      this.selectedPort = portKey(port)
      this.emit()
      await this.connectPort(port)
    } catch (e) {
      const name = e instanceof Error ? e.name : ''
      if (name === 'NotFoundError') this.setMessage('No se eligió ningún dispositivo. Empareje el HC-05 en la configuración Bluetooth del sistema (PIN 1234 o 0000) y vuelva a intentarlo.')
      else if (name === 'SecurityError') this.setMessage('El navegador bloqueó el acceso al puerto serie (permiso denegado o política del sitio).')
      else this.setMessage(`No se pudo abrir el selector: ${e instanceof Error ? e.message : String(e)}`)
    }
  }

  async connectSelected() {
    this.feedback.unlock()
    const p = this.ports.find((x) => x.key === this.selectedPort)
    if (!p) { await this.choosePort(); return }
    await this.connectPort(p.port)
  }

  private async connectPort(port: SerialPort) {
    if (this.simulation) this.setSimulation(false)
    this.userDisconnected = false
    const ok = await this.serial.connect(port)
    if (ok) { safeSet(LAST_PORT_KEY, portKey(port)); this.selectedPort = portKey(port); this.emit() }
  }

  disconnect() {
    this.userDisconnected = true
    const st = this.controller.state
    this.controller.stopAndRequireNeutral('Desconexión')
    // Firmware original: se envia ademas una S antes de cerrar (salvo emergencia, que mantiene X)
    if (this.linkState.kind === 'connected' && this.settings.protocol === 'COMPATIBLE' && !st.emergency && st.legacyChar === 'S') this.controller.sendRaw('S')
    this.activeLink.disconnect()
  }

  setSimulation(on: boolean) {
    if (this.simulation === on) return
    this.controller.stopAndRequireNeutral('Cambio de modo simulación')
    this.userDisconnected = true
    this.activeLink.disconnect()
    this.simulation = on
    const link: VehicleLink = on ? this.simLink : this.serial
    this.activeLink = link
    this.controller.link = link
    this.linkState = link.state
    if (on) { this.userDisconnected = false; this.simLink.connect() } else this.simSnapshot = null
    this.emit()
  }

  private onLinkStateChanged(st: LinkState) {
    const prev = this.linkState
    this.linkState = st
    if (st.kind === 'connected' && prev.kind !== 'connected') {
      this.telemetry = null
      this.controller.onLinkConnected()
      this.feedback.signal('CONNECTED')
      if (this.settings.protocol === 'ADVANCED') void this.sendFullConfig()
    } else if (prev.kind === 'connected' && st.kind !== 'connected') {
      this.controller.onLinkLost()
      this.telemetry = null
      if (!this.userDisconnected) {
        this.feedback.signal('DISCONNECTED')
        this.message = 'Conexión perdida. ' + (this.settings.protocol === 'COMPATIBLE'
          ? 'ATENCIÓN: el firmware original NO se detiene solo al perder la conexión.'
          : 'El watchdog del firmware avanzado detiene el vehículo.')
        void this.maybeAutoReconnect()
      }
    }
    this.emit()
  }

  private async maybeAutoReconnect() {
    if (!this.settings.autoReconnect || this.simulation || this.reconnecting || this.support !== 'ok') return
    this.reconnecting = true
    try {
      for (let attempt = 0; attempt < 5; attempt++) {
        await delay(3000)
        if (this.userDisconnected || this.linkState.kind === 'connected') return
        await this.refreshPorts()
        const p = this.ports.find((x) => x.key === this.selectedPort)
        if (!p) continue
        this.log.add('INFO', `Reconexión automática, intento ${attempt + 1}/5`)
        // La reconexion nunca reanuda el movimiento: onLinkConnected exige soltar los controles
        if (await this.serial.connect(p.port)) return
      }
    } finally { this.reconnecting = false }
  }

  // ---------------------------------------------------------------- recepcion
  private handleLine(line: string) {
    const t = Date.now()
    const m = parseIncoming(line, t)
    switch (m.kind) {
      case 'telemetry': {
        const old = this.telemetry
        this.telemetry = m.telemetry
        const fl = m.telemetry.flags
        const nowBlocked = (fl & 3) !== 0
        const wasBlocked = old !== null && (old.flags & 3) !== 0
        if (nowBlocked && !wasBlocked && t - this.lastObstacleBeep > 1500) { this.lastObstacleBeep = t; this.feedback.signal('OBSTACLE') }
        this.log.add('RX', line)
        break
      }
      case 'event':
        this.lastEvent = [m.description, t]
        this.log.add('RX', `${line}  (${m.description})`)
        if (['OBD', 'OBT', 'BLD', 'BLT'].includes(m.code)) { if (t - this.lastObstacleBeep > 800) { this.lastObstacleBeep = t; this.feedback.signal('OBSTACLE') } }
        else if (['WDG', 'SOL', 'BOOT'].includes(m.code)) this.feedback.signal('WARNING')
        else if (m.code === 'EST') this.feedback.signal('EMERGENCY')
        break
      case 'param': this.confirmations = { ...this.confirmations, [m.key]: m.value }; this.log.add('RX', line); break
      case 'firmware': this.firmwareInfo = { name: m.name, version: m.version, timerPwm: m.timerPwm }; this.log.add('RX', line); break
      case 'corrupt': this.log.corrupt(line); break
      case 'text': this.log.add('RX', line); break
    }
    this.emit()
  }

  // ---------------------------------------------------------------- simulacion
  private lastSimEmit = 0
  private refreshSim() {
    if (!this.simulation) return
    const v = this.simLink.vehicle
    this.simSnapshot = {
      motorPct: v.motorPct(), envFront: v.envFront === null ? null : Math.trunc(v.envFront), envRear: v.envRear === null ? null : Math.trunc(v.envRear),
      blockFront: v.blockFront, blockRear: v.blockRear, latchFront: v.latchFront, latchRear: v.latchRear,
      braking: v.braking, estop: v.estop, requireNeutral: v.requireNeutral,
    }
    const t = Date.now()
    if (t - this.lastSimEmit >= 33) { this.lastSimEmit = t; this.emit() } // ~30 fps
  }

  simSetObstacle(front: boolean, cm: number | null) {
    if (front) this.simLink.vehicle.envFront = cm; else this.simLink.vehicle.envRear = cm
    this.refreshSim()
  }
  simDisconnect() { this.simLink.simulateDisconnect() }
  simReconnect() { this.simLink.reconnect() }
}

export function supportText(s: SerialSupport): string {
  if (s === 'no-secure-context') return 'Web Serial requiere HTTPS (contexto seguro).'
  return 'Este navegador no admite Web Serial. Use Google Chrome actualizado (Windows 117+ / Android 138+) o Edge en Windows.'
}

function safeGet(k: string): string | null { try { return localStorage.getItem(k) } catch { return null } }
function safeSet(k: string, v: string) { try { localStorage.setItem(k, v) } catch { /* */ } }
