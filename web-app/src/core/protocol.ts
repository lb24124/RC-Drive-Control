// Traduccion de android-app/.../protocol/Protocol.kt y DifferentialMixer.kt
//
// COMPATIBLE: comandos de una letra del firmware original (F B L R S X D 1..8).
// AVANZADO:   tramas "<TIPO,campos*CS>" del firmware_avanzado.ino (ver docs/protocolo.md).

export type ProtocolMode = 'COMPATIBLE' | 'ADVANCED'

const clamp = (v: number, lo: number, hi: number) => Math.min(hi, Math.max(lo, v))

export const Checksum = {
  /** XOR de todos los caracteres del cuerpo (entre '<'/'$' y '*'). */
  xor(body: string): number {
    let acc = 0
    for (let i = 0; i < body.length; i++) acc ^= body.charCodeAt(i) & 0xff
    return acc
  },
  hex(body: string): string {
    return Checksum.xor(body).toString(16).toUpperCase().padStart(2, '0')
  },
}

/** Codificador del protocolo avanzado (App -> Arduino). */
export const AdvancedEncoder = {
  frame: (body: string) => `<${body}*${Checksum.hex(body)}>`,
  /** Movimiento: acel y dir en -100..100 (dir > 0 = derecha). */
  move: (throttle: number, steer: number, brake: boolean, seq: number) =>
    AdvancedEncoder.frame(`M,${clamp(throttle, -100, 100)},${clamp(steer, -100, 100)},${brake ? 1 : 0},${seq & 0xff}`),
  /** Prueba individual: motor 0..3 (A..D), sentido -1/0/1, potencia 0..100 %. */
  motorTest: (motor: number, direction: number, powerPct: number) =>
    AdvancedEncoder.frame(`T,${clamp(motor, 0, 3)},${clamp(direction, -1, 1)},${clamp(powerPct, 0, 100)}`),
  emergency: () => AdvancedEncoder.frame('E'),
  rearm: () => AdvancedEncoder.frame('A'),
  heartbeat: () => AdvancedEncoder.frame('H'),
  query: () => AdvancedEncoder.frame('Q'),
  param: (key: string, value: number) => {
    if (key.length !== 2) throw new Error('Clave de parametro de 2 letras')
    return AdvancedEncoder.frame(`P,${key},${value}`)
  },
}

/** Comandos del firmware original (aceptados tambien por el avanzado). */
export const LegacyCommands = {
  FORWARD: 'F', BACKWARD: 'B', LEFT: 'L', RIGHT: 'R', STOP: 'S', BRAKE: 'X', DEBUG_DISTANCES: 'D',
  /** Prueba de motor: motor 0..3 (A..D), sentido +1 adelante / -1 atras. */
  motorTest(motor: number, direction: number): string {
    if (motor < 0 || motor > 3) throw new Error('motor 0..3')
    return String.fromCharCode((direction > 0 ? 49 : 53) + motor) // '1'+m o '5'+m
  },
}

/** Telemetria recibida del firmware avanzado ($T). */
export interface Telemetry {
  distFront: number | null
  distRear: number | null
  sensorsDisabled: boolean
  flags: number
  motorPct: number[]
  seq: number
  receivedAtMs: number
}
const bit = (t: Telemetry, n: number) => (t.flags & (1 << n)) !== 0
export const Tel = {
  blockFront: (t: Telemetry) => bit(t, 0),
  blockRear: (t: Telemetry) => bit(t, 1),
  latchFront: (t: Telemetry) => bit(t, 2),
  latchRear: (t: Telemetry) => bit(t, 3),
  emergency: (t: Telemetry) => bit(t, 4),
  requiresNeutral: (t: Telemetry) => bit(t, 5),
  motorTest: (t: Telemetry) => bit(t, 6),
  braking: (t: Telemetry) => bit(t, 7),
  noEchoFront: (t: Telemetry) => bit(t, 8),
  noEchoRear: (t: Telemetry) => bit(t, 9),
  appSession: (t: Telemetry) => bit(t, 11),
}

export const EVENT_TEXT: Record<string, string> = {
  BOOT: 'Arduino reiniciado (motores detenidos)',
  OBD: 'Obstáculo delantero: frenado automático',
  OBT: 'Obstáculo trasero: frenado automático',
  BLD: 'Avance bloqueado por obstáculo delantero',
  BLT: 'Retroceso bloqueado por obstáculo trasero',
  SOL: 'Suelte el control antes de volver a ordenar la marcha',
  WDG: 'Watchdog: comunicación perdida, vehículo detenido',
  EST: 'Parada de emergencia activada',
  ARM: 'Emergencia rearmada',
}

export type IncomingMessage =
  | { kind: 'telemetry'; telemetry: Telemetry }
  | { kind: 'event'; code: string; description: string }
  | { kind: 'param'; key: string; value: number }
  | { kind: 'firmware'; name: string; version: string; timerPwm: boolean }
  | { kind: 'text'; text: string }
  | { kind: 'corrupt'; raw: string }

const toInt = (s: string | undefined, radix = 10): number => {
  if (s === undefined || !/^[-+]?[0-9a-fA-F]+$/.test(s.trim())) throw new Error('nan')
  const v = parseInt(s, radix)
  if (Number.isNaN(v)) throw new Error('nan')
  return v
}

/** Decodifica las lineas que envia el Arduino. */
export function parseIncoming(line: string, nowMs: number): IncomingMessage {
  const l = line.trim()
  if (!l.startsWith('$')) return { kind: 'text', text: l }
  const star = l.lastIndexOf('*')
  if (star < 2 || star + 3 > l.length) return { kind: 'corrupt', raw: l }
  const body = l.substring(1, star)
  const csTxt = l.substring(star + 1, star + 3)
  if (!/^[0-9a-fA-F]{2}$/.test(csTxt)) return { kind: 'corrupt', raw: l }
  if (Checksum.xor(body) !== parseInt(csTxt, 16)) return { kind: 'corrupt', raw: l }
  const f = body.split(',')
  try {
    switch (f[0]) {
      case 'T': {
        const df = toInt(f[1]), dr = toInt(f[2])
        return {
          kind: 'telemetry',
          telemetry: {
            distFront: df >= 0 ? df : null, distRear: dr >= 0 ? dr : null, sensorsDisabled: df === -2,
            flags: toInt(f[3], 16), motorPct: [toInt(f[4]), toInt(f[5]), toInt(f[6]), toInt(f[7])],
            seq: toInt(f[8]), receivedAtMs: nowMs,
          },
        }
      }
      case 'V': {
        if (f[1] === undefined) throw new Error('v')
        return { kind: 'event', code: f[1], description: EVENT_TEXT[f[1]] ?? `Evento ${f[1]}` }
      }
      case 'C': {
        if (f[1] === undefined) throw new Error('c')
        return { kind: 'param', key: f[1], value: toInt(f[2]) }
      }
      case 'F':
        if (f[1] === undefined || f[2] === undefined) throw new Error('f')
        return { kind: 'firmware', name: f[1], version: f[2], timerPwm: f[3] === '1' }
      default:
        return { kind: 'text', text: l }
    }
  } catch {
    return { kind: 'corrupt', raw: l }
  }
}

/**
 * Mezcla diferencial identica a la del firmware avanzado (mezclar()).
 * @returns potencia por lado (izquierdo, derecho) en -100..100
 */
export function mix(throttle: number, steer: number, turnFactor = 100): { left: number; right: number } {
  const t = clamp(throttle, -100, 100)
  const s = clamp(steer, -100, 100)
  if (t === 0) return { left: s, right: -s } // giro sobre el eje
  const outer = Math.abs(t)
  const inner = Math.trunc((outer * (100 - Math.trunc((Math.abs(s) * clamp(turnFactor, 0, 200)) / 100))) / 100)
  let l = s >= 0 ? outer : inner
  let r = s >= 0 ? inner : outer
  if (t < 0) { l = -l; r = -r }
  return { left: l, right: r }
}

/** Potencia por motor A,B (derecha) C,D (izquierda) en % con signo respecto del vehiculo. */
export const perMotor = (s: { left: number; right: number }) => [s.right, s.right, s.left, s.left]
