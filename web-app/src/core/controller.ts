// Traduccion de android-app/.../control/DriveInputs.kt, DriveController.kt y link/CommLog.kt
import { AdvancedEncoder, LegacyCommands, type ProtocolMode } from './protocol'
import { DEFAULT_SETTINGS, type AppSettings, type KeyAction } from './settings'

// ------------------------------------------------------------------ registro

export type LogDir = 'TX' | 'RX' | 'INFO' | 'ERROR'
export interface LogEntry { timeMs: number; dir: LogDir; text: string }

/** Registro de comunicacion (anillo de 300 lineas) para la pantalla de diagnostico. */
export class CommLog {
  entries: LogEntry[] = []
  paused = false
  txCount = 0
  rxCount = 0
  corruptCount = 0
  private lastMoveBody: string | null = null
  private listeners = new Set<() => void>()
  constructor(private capacity = 300) {}

  subscribe(l: () => void) { this.listeners.add(l); return () => { this.listeners.delete(l) } }
  private changed() { this.listeners.forEach((l) => l()) }
  private push(e: LogEntry) {
    const n = this.entries.concat(e)
    this.entries = n.length > this.capacity ? n.slice(n.length - this.capacity) : n
  }

  add(dir: LogDir, text: string) {
    if (dir === 'TX') this.txCount++
    else if (dir === 'RX') this.rxCount++
    if (!this.paused) this.push({ timeMs: Date.now(), dir, text })
    this.changed()
  }

  /** Las tramas M repetidas (cada 100 ms) solo se registran cuando cambia su contenido. */
  addMovement(frame: string) {
    this.txCount++
    const i = frame.lastIndexOf(',')
    const body = i >= 0 ? frame.substring(0, i) : frame
    if (body !== this.lastMoveBody) {
      this.lastMoveBody = body
      if (!this.paused) this.push({ timeMs: Date.now(), dir: 'TX', text: frame })
    }
    this.changed()
  }

  corrupt(raw: string) { this.corruptCount++; this.add('ERROR', `Trama dañada: ${raw}`) }
  clear() { this.entries = []; this.lastMoveBody = null; this.changed() }
  setPaused(p: boolean) { this.paused = p; this.changed() }
}

// ------------------------------------------------------------------ enlace

export type LinkState =
  | { kind: 'disconnected' }
  | { kind: 'connecting'; name: string }
  | { kind: 'connected'; name: string; address: string }
  | { kind: 'error'; message: string }

/**
 * Canal hacia el vehiculo (Bluetooth real por Web Serial o simulacion).
 * - sendMovement: ultima orden de movimiento; si hay una pendiente se reemplaza.
 * - sendPriority: paradas, emergencia y configuracion; antes que cualquier movimiento pendiente.
 */
export interface VehicleLink {
  readonly state: LinkState
  readonly isSimulated: boolean
  sendMovement(data: string): void
  sendPriority(data: string): void
  disconnect(): void
}

// ------------------------------------------------------------------ entradas

export type InputSource = 'NONE' | 'TOUCH' | 'KEYBOARD' | 'DIAGNOSTIC'

/** Orden efectiva: acel y dir en -100..100. */
export interface DriveCommand { throttle: number; steer: number; brake: boolean }
export const NEUTRAL: DriveCommand = { throttle: 0, steer: 0, brake: false }
export const isNeutralCmd = (c: DriveCommand) => c.throttle === 0 && c.steer === 0 && !c.brake
const sameCmd = (a: DriveCommand, b: DriveCommand) => a.throttle === b.throttle && a.steer === b.steer && a.brake === b.brake

const has = (k: Set<KeyAction>, a: KeyAction, b: KeyAction) => k.has(a) || k.has(b)

/** Traduccion de la cruceta (tactil y teclado) a ordenes. */
export const InputMapper = {
  /** Direcciones distintas pulsadas: subconjunto de F, B, L, R. */
  dpadDirections(keys: Set<KeyAction>): string[] {
    const d: string[] = []
    if (has(keys, 'FORWARD', 'FORWARD_ALT')) d.push('F')
    if (has(keys, 'BACKWARD', 'BACKWARD_ALT')) d.push('B')
    if (has(keys, 'LEFT', 'LEFT_ALT')) d.push('L')
    if (has(keys, 'RIGHT', 'RIGHT_ALT')) d.push('R')
    return d
  },
  /** Dos o mas direcciones distintas a la vez: conflicto (se detiene y exige soltar todo). */
  dpadConflict: (keys: Set<KeyAction>) => InputMapper.dpadDirections(keys).length >= 2,
  /** Freno X con prioridad absoluta; una sola direccion -> F/B/L/R; ninguna o varias -> S. */
  dpadLegacy(keys: Set<KeyAction>): string {
    if (keys.has('BRAKE')) return 'X'
    const d = InputMapper.dpadDirections(keys)
    return d.length === 1 ? d[0] : 'S'
  },
  /** Cruceta con protocolo avanzado: mismos movimientos, sin curvas. L/R = giro sobre el eje. */
  dpadAdvanced(keys: Set<KeyAction>, powerPct: number): DriveCommand {
    if (keys.has('BRAKE')) return { ...NEUTRAL, brake: true }
    const d = InputMapper.dpadDirections(keys)
    if (d.length !== 1) return NEUTRAL
    const p = Math.min(100, Math.max(1, powerPct))
    switch (d[0]) {
      case 'F': return { throttle: p, steer: 0, brake: false }
      case 'B': return { throttle: -p, steer: 0, brake: false }
      case 'L': return { throttle: 0, steer: -p, brake: false }
      default: return { throttle: 0, steer: p, brake: false }
    }
  },
  keysNeutral: (keys: Set<KeyAction>) => InputMapper.dpadDirections(keys).length === 0 && !keys.has('BRAKE'),
}

// ------------------------------------------------------------------ controlador

export interface MotorTest { motor: number; direction: number }

export interface DriveState {
  source: InputSource
  keys: KeyAction[]
  powerPct: number
  testPowerPct: number
  /** Orden solicitada efectiva (despues de seguridad). */
  command: DriveCommand
  /** Ultimo comando de una letra enviado (protocolo compatible). */
  legacyChar: string
  emergency: boolean
  requireNeutral: boolean
  motorTest: MotorTest | null
  lastSent: string
}

const initialState = (): DriveState => ({
  source: 'NONE', keys: [], powerPct: 60, testPowerPct: 60, command: NEUTRAL, legacyChar: 'S',
  emergency: false, requireNeutral: true, motorTest: null, lastSent: '',
})

/**
 * Logica de conduccion y seguridad del lado de la app (identica a la app Android).
 *  - Soltar los controles de marcha -> parada.
 *  - Parada de emergencia enclavada: solo se rearma con los controles en neutro.
 *  - Tras conectar, reconectar, cambiar de modalidad o perder el foco: se exige soltar
 *    todos los controles antes de aceptar una nueva orden (sin reanudacion automatica).
 *  - Paradas y emergencias se envian por el canal prioritario.
 *  - Protocolo avanzado: trama M cada 100 ms (heartbeat del watchdog), maximo 20 por s.
 *  - Protocolo compatible: un comando solo cuando cambia; S/X se repiten 3 veces.
 *  - Cruceta (tactil y teclado): F/B/L/R mientras se mantiene; soltar -> S; FRENAR -> X con
 *    prioridad; dos direcciones a la vez o soltar el freno -> se exige soltar todo.
 */
export class DriveController {
  state: DriveState = initialState()
  link: VehicleLink | null = null
  settings: AppSettings = DEFAULT_SETTINGS
  private _protocol: ProtocolMode = 'COMPATIBLE'
  private seq = 0
  private lastMoveSentMs = 0
  private lastMoveFrame = ''
  private stopRepeats = 0
  private lastRepeatMs = 0
  private repeatPayload = ''
  private testFrameMs = 0
  private listeners = new Set<() => void>()

  constructor(private log: CommLog, private clock: () => number = Date.now) {}

  subscribe(l: () => void) { this.listeners.add(l); return () => { this.listeners.delete(l) } }
  private update(f: (s: DriveState) => DriveState) {
    const n = f(this.state)
    if (n !== this.state) { this.state = n; this.listeners.forEach((l) => l()) }
  }

  get protocol() { return this._protocol }
  set protocol(v: ProtocolMode) {
    if (this._protocol !== v) { this._protocol = v; this.stopAndRequireNeutral('Cambio de protocolo') }
  }

  private get connected() { return this.link?.state.kind === 'connected' }

  // ---------------------------------------------------------------- entradas

  setSource(source: InputSource) {
    if (this.state.source === source) return
    this.stopAndRequireNeutral('Cambio de modalidad')
    this.update((s) => ({ ...s, source }))
  }

  /** Boton de la cruceta tactil o boton FRENAR (misma logica que el teclado). */
  onPad(action: KeyAction, down: boolean) { this.onKey(action, down, false) }

  /** @returns true si la tecla fue consumida. */
  onKey(action: KeyAction, down: boolean, repeat: boolean): boolean {
    if (repeat) return true // las repeticiones automaticas no generan nuevas ordenes
    switch (action) {
      case 'EMERGENCY': if (down) this.emergencyStop(); return true
      case 'POWER_UP': if (down) this.changePower(+this.settings.keyboardPowerStep); return true
      case 'POWER_DOWN': if (down) this.changePower(-this.settings.keyboardPowerStep); return true
    }
    this.update((s) => {
      const k = s.keys.filter((x) => x !== action)
      // Al soltar el freno se exige soltar todo y volver a pulsar (sin reanudacion)
      const rn = s.requireNeutral || (action === 'BRAKE' && !down && s.keys.includes(action))
      return { ...s, keys: down ? [...k, action] : k, requireNeutral: rn }
    })
    this.recompute(); this.tick(true)
    return true
  }

  releaseAllKeys() {
    if (this.state.keys.length === 0) return
    this.update((s) => ({ ...s, keys: [] }))
    this.recompute(); this.tick(true)
  }

  setPower(pct: number) { this.update((s) => ({ ...s, powerPct: Math.min(100, Math.max(10, pct)) })); this.recompute() }
  changePower(delta: number) { this.setPower(this.state.powerPct + delta) }
  setTestPower(pct: number) { this.update((s) => ({ ...s, testPowerPct: Math.min(100, Math.max(10, pct)) })) }

  // ---------------------------------------------------------------- seguridad

  emergencyStop() {
    this.update((s) => ({ ...s, emergency: true, motorTest: null, requireNeutral: true, command: NEUTRAL, legacyChar: 'X' }))
    const payload = this._protocol === 'ADVANCED' ? 'X' + AdvancedEncoder.emergency() : 'X'
    this.sendPriorityRepeated(payload)
    this.log.add('INFO', 'PARADA DE EMERGENCIA')
  }

  /** @returns mensaje de error o null si se rearmo. */
  rearm(): string | null {
    if (!this.rawInputsNeutral()) return 'Suelte todos los controles antes de rearmar'
    this.update((s) => ({ ...s, emergency: false, requireNeutral: true }))
    if (this._protocol === 'ADVANCED') this.send(AdvancedEncoder.rearm(), true)
    this.log.add('INFO', 'Emergencia rearmada')
    this.recompute()
    return null
  }

  onFocusLost() { this.stopAndRequireNeutral('Pérdida de foco de la aplicación') }

  onLinkConnected() {
    this.stopRepeats = 0
    this.update((s) => ({ ...s, requireNeutral: true, motorTest: null, legacyChar: 'S', command: NEUTRAL }))
    this.lastMoveFrame = ''
    if (this._protocol === 'COMPATIBLE') this.sendPriorityRepeated('S')
  }

  onLinkLost() {
    this.update((s) => ({ ...s, keys: [], motorTest: null, requireNeutral: true, command: NEUTRAL }))
  }

  /** Detiene el vehiculo, suelta todas las entradas y exige neutro. */
  stopAndRequireNeutral(reason: string) {
    const had = this.state
    this.update((s) => ({ ...s, keys: [], motorTest: null, requireNeutral: true, command: NEUTRAL }))
    if (this.connected) {
      if (this._protocol === 'ADVANCED') {
        this.send(AdvancedEncoder.move(0, 0, false, this.nextSeq()), true)
      } else if (had.legacyChar !== 'S' || had.motorTest !== null) {
        this.sendPriorityRepeated('S')
        this.update((s) => ({ ...s, legacyChar: 'S' }))
      }
    }
    if (!isNeutralCmd(had.command) || had.motorTest !== null)
      this.log.add('INFO', `Vehículo detenido: ${reason}`)
  }

  // ---------------------------------------------------------------- prueba de motores

  startMotorTest(motor: number, direction: number) {
    if (this.state.emergency) return
    this.update((s) => ({ ...s, motorTest: { motor, direction }, requireNeutral: false }))
    if (this._protocol === 'COMPATIBLE') {
      this.stopRepeats = 0
      const ch = LegacyCommands.motorTest(motor, direction)
      this.send(ch, true)
      this.update((s) => ({ ...s, legacyChar: ch }))
    } else this.tick(true)
  }

  stopMotorTest() {
    if (this.state.motorTest === null) return
    this.update((s) => ({ ...s, motorTest: null }))
    if (this._protocol === 'COMPATIBLE') { this.sendPriorityRepeated('S'); this.update((s) => ({ ...s, legacyChar: 'S' })) }
    else this.send(AdvancedEncoder.motorTest(0, 0, 0), true)
  }

  sendRaw(text: string) { this.send(text, true) }

  // ---------------------------------------------------------------- calculo

  private rawInputsNeutral() {
    const s = this.state
    return InputMapper.keysNeutral(new Set(s.keys)) && s.motorTest === null
  }

  private brakeHeld(s: DriveState) {
    return (s.source === 'TOUCH' || s.source === 'KEYBOARD') && s.keys.includes('BRAKE')
  }

  private rawCommand(s: DriveState): DriveCommand {
    return s.source === 'TOUCH' || s.source === 'KEYBOARD' ? InputMapper.dpadAdvanced(new Set(s.keys), s.powerPct) : NEUTRAL
  }

  private rawLegacy(s: DriveState): string {
    return s.source === 'TOUCH' || s.source === 'KEYBOARD' ? InputMapper.dpadLegacy(new Set(s.keys)) : 'S'
  }

  private recompute() {
    const neutralNow = this.rawInputsNeutral()
    this.update((s) => {
      let requireNeutral = s.requireNeutral
      if (requireNeutral && neutralNow) requireNeutral = false
      // Dos direcciones a la vez: parada y hay que soltar todo (sin movimiento involuntario)
      if (InputMapper.dpadConflict(new Set(s.keys))) requireNeutral = true
      let cmd: DriveCommand
      if (s.emergency) cmd = NEUTRAL
      else if (this.brakeHeld(s)) cmd = { ...NEUTRAL, brake: true } // el freno tiene prioridad absoluta
      else if (requireNeutral) cmd = NEUTRAL
      else cmd = this.rawCommand(s)
      if (sameCmd(cmd, s.command) && requireNeutral === s.requireNeutral) return s
      return { ...s, command: cmd, requireNeutral }
    })
  }

  private nextSeq() { this.seq = (this.seq + 1) & 0xff; return this.seq }

  /**
   * Llamar periodicamente (cada ~20 ms) y tras cada cambio de entrada.
   * @param force intenta enviar ya si la orden cambio (respetando 50 ms minimos).
   */
  tick(force = false) {
    void force
    const now = this.clock()
    this.recompute()
    // Repeticion de paradas/emergencias (cada 60 ms, 3 veces en total)
    if (this.stopRepeats > 0 && now - this.lastRepeatMs >= 60) {
      this.stopRepeats--; this.lastRepeatMs = now
      this.send(this.repeatPayload, true)
    }
    if (!this.connected) return
    const s = this.state
    if (this._protocol === 'ADVANCED') {
      const test = s.motorTest
      if (test !== null && !s.emergency) {
        if (now - this.testFrameMs >= 100) {
          this.testFrameMs = now
          this.send(AdvancedEncoder.motorTest(test.motor, test.direction, s.testPowerPct), false)
        }
        return
      }
      const c = s.command
      const body = `${c.throttle},${c.steer},${c.brake}`
      const changed = body !== this.lastMoveFrame
      const since = now - this.lastMoveSentMs
      if ((changed && since >= 50) || since >= 100) {
        this.lastMoveFrame = body; this.lastMoveSentMs = now
        const frame = AdvancedEncoder.move(c.throttle, c.steer, c.brake, this.nextSeq())
        this.link?.sendMovement(frame); this.log.addMovement(frame)
        this.update((x) => ({ ...x, lastSent: frame }))
      }
    } else {
      if (s.motorTest !== null) return
      const ch = s.emergency ? 'X' : this.brakeHeld(s) ? 'X' : s.requireNeutral ? 'S' : this.rawLegacy(s)
      if (ch !== s.legacyChar) {
        this.update((x) => ({ ...x, legacyChar: ch }))
        if (ch === 'S' || ch === 'X') this.sendPriorityRepeated(ch)
        else this.send(ch, false)
      }
    }
  }

  private sendPriorityRepeated(payload: string) {
    this.send(payload, true)
    this.repeatPayload = payload; this.stopRepeats = 2; this.lastRepeatMs = this.clock()
  }

  private send(payload: string, priority: boolean) {
    const l = this.link
    if (!l || l.state.kind !== 'connected') return
    if (priority) l.sendPriority(payload)
    else l.sendMovement(payload)
    this.log.add('TX', payload)
    this.update((s) => ({ ...s, lastSent: payload }))
  }
}
