// Traduccion de android-app/.../ui/screens/VehicleView.kt
// Reune el estado a mostrar diferenciando datos REALES, SOLICITADOS y SIMULADOS.
import type { DriveState, LinkState } from '../core/controller'
import { mix, perMotor, Tel, type Telemetry } from '../core/protocol'
import type { AppSettings } from '../core/settings'
import type { SimSnapshot } from '../model'
import { Safety, SIM_COLOR } from './theme'

export const TELEMETRY_FRESH_MS = 1500

export type DataSource = 'REAL' | 'REQUESTED' | 'SIMULATED'
export const SOURCE_LABEL: Record<DataSource, [string, string]> = {
  REAL: ['REAL (telemetría)', Safety.Ok],
  REQUESTED: ['SOLICITADO (comando)', Safety.Info],
  SIMULATED: ['SIMULADO', SIM_COLOR],
}

export type ObstacleLevel = 'CLEAR' | 'CAUTION' | 'DANGER' | 'NO_ECHO' | 'UNKNOWN' | 'OFF'
export interface ObstacleView { level: ObstacleLevel; text: string }
export const obstacleColor = (l: ObstacleLevel) =>
  l === 'CLEAR' ? Safety.Ok : l === 'CAUTION' ? Safety.Warn : l === 'DANGER' ? Safety.Danger : l === 'NO_ECHO' ? Safety.Info : Safety.Off

export interface Warning { text: string; color: string }

export interface VehicleView {
  motors: number[] | null
  source: DataSource
  braking: boolean
  front: ObstacleView
  rear: ObstacleView
  warnings: Warning[]
  directionText: string
}

export function buildVehicleView(
  s: AppSettings, link: LinkState, tel: Telemetry | null, sim: SimSnapshot | null,
  d: DriveState, lastEvent: [string, number] | null, nowMs: number,
): VehicleView {
  const connected = link.kind === 'connected'
  const fresh = tel !== null && nowMs - tel.receivedAtMs < TELEMETRY_FRESH_MS
  const warnings: Warning[] = []

  if (!connected) warnings.push({ text: link.kind === 'error' ? link.message : 'Sin conexión con el vehículo', color: Safety.Danger })
  if (d.emergency) warnings.push({ text: 'PARADA DE EMERGENCIA ACTIVA — rearmar para continuar', color: Safety.Danger })
  else if (d.requireNeutral && connected) warnings.push({ text: 'Suelte todos los controles para habilitar la marcha', color: Safety.Warn })
  if (s.protocol === 'COMPATIBLE' && sim === null)
    warnings.push({ text: 'Firmware original: SIN parada automática por pérdida de conexión', color: Safety.Warn })

  const obstacle = (front: boolean): ObstacleView => {
    if (sim !== null) {
      const dist = front ? sim.envFront : sim.envRear
      const blk = front ? sim.blockFront : sim.blockRear
      if (blk) return { level: 'DANGER', text: `BLOQUEO ${dist ?? '--'} cm (sim)` }
      if (dist === null || dist > 68) return { level: 'NO_ECHO', text: 'Sin eco (sim)' }
      if (dist < s.fwSafetyDistance * 3) return { level: 'CAUTION', text: `${dist} cm (sim)` }
      return { level: 'CLEAR', text: `${dist} cm (sim)` }
    }
    if (!fresh) return { level: 'UNKNOWN', text: s.protocol === 'COMPATIBLE' || !s.bidirectional ? 'Sin telemetría' : 'Telemetría sin datos' }
    const t = tel as Telemetry
    if (t.sensorsDisabled) return { level: 'OFF', text: 'Sensores desactivados' }
    const dist = front ? t.distFront : t.distRear
    const blk = front ? Tel.blockFront(t) : Tel.blockRear(t)
    if (blk) return { level: 'DANGER', text: `BLOQUEO ${dist !== null ? `${dist} cm` : ''}` }
    if (dist === null) return { level: 'NO_ECHO', text: 'Sin eco (>~65 cm o falla)' }
    if (dist < s.fwSafetyDistance * 3) return { level: 'CAUTION', text: `${dist} cm` }
    return { level: 'CLEAR', text: `${dist} cm` }
  }

  const front = obstacle(true)
  const rear = obstacle(false)
  if (front.level === 'DANGER') warnings.push({ text: 'Obstáculo delantero: avance bloqueado', color: Safety.Danger })
  if (rear.level === 'DANGER') warnings.push({ text: 'Obstáculo trasero: retroceso bloqueado', color: Safety.Danger })
  const latchF = sim !== null ? sim.latchFront : fresh && Tel.latchFront(tel as Telemetry)
  const latchR = sim !== null ? sim.latchRear : fresh && Tel.latchRear(tel as Telemetry)
  if (latchF || latchR) warnings.push({ text: 'Suelte el control y vuelva a ordenar la marcha', color: Safety.Warn })
  if (fresh && (Tel.noEchoFront(tel as Telemetry) || Tel.noEchoRear(tel as Telemetry)))
    warnings.push({ text: 'Sin eco persistente: la ausencia de eco NO garantiza vía libre', color: Safety.Info })
  if (fresh && Tel.emergency(tel as Telemetry) && !d.emergency) warnings.push({ text: 'El Arduino informa emergencia activa', color: Safety.Danger })
  if (lastEvent !== null && nowMs - lastEvent[1] < 4000) warnings.push({ text: lastEvent[0], color: Safety.Warn })

  let motors: number[]; let source: DataSource
  if (sim !== null) { motors = sim.motorPct; source = 'SIMULATED' }
  else if (fresh) { motors = (tel as Telemetry).motorPct; source = 'REAL' }
  else { motors = requestedMotors(s, d); source = 'REQUESTED' }
  const braking = sim !== null ? sim.braking : fresh ? Tel.braking(tel as Telemetry)
    : d.command.brake || (s.protocol === 'COMPATIBLE' && d.legacyChar === 'X')
  return { motors, source, braking, front, rear, warnings, directionText: directionText(s, d) }
}

function requestedMotors(s: AppSettings, d: DriveState): number[] {
  const t = d.motorTest
  if (t !== null) {
    const pct = s.protocol === 'ADVANCED' ? d.testPowerPct : 100
    return [0, 1, 2, 3].map((i) => (i === t.motor ? t.direction * pct : 0))
  }
  if (s.protocol === 'COMPATIBLE') {
    switch (d.legacyChar) {
      case 'F': return [100, 100, 100, 100]
      case 'B': return [-100, -100, -100, -100]
      case 'L': return [100, 100, -100, -100]
      case 'R': return [-100, -100, 100, 100]
      default: return [0, 0, 0, 0]
    }
  }
  const c = d.command
  if (c.brake) return [0, 0, 0, 0]
  return perMotor(mix(c.throttle, c.steer, s.fwTurnFactor))
}

function directionText(s: AppSettings, d: DriveState): string {
  if (d.emergency) return 'EMERGENCIA'
  if (s.protocol === 'COMPATIBLE') {
    switch (d.legacyChar) {
      case 'F': return 'ADELANTE (F)'
      case 'B': return 'ATRÁS (B)'
      case 'L': return 'GIRO IZQ. (L)'
      case 'R': return 'GIRO DER. (R)'
      case 'X': return 'FRENO ACTIVO (X)'
      default: return d.legacyChar >= '1' && d.legacyChar <= '8' ? `PRUEBA MOTOR (${d.legacyChar})` : 'DETENIDO (S)'
    }
  }
  const c = d.command
  if (d.motorTest !== null) return `PRUEBA MOTOR ${'ABCD'[d.motorTest.motor]}`
  if (c.brake) return 'FRENO ACTIVO'
  if (c.throttle > 0 && c.steer !== 0) return `ADELANTE + ${c.steer > 0 ? 'DER.' : 'IZQ.'}`
  if (c.throttle < 0 && c.steer !== 0) return `ATRÁS + ${c.steer > 0 ? 'DER.' : 'IZQ.'}`
  if (c.throttle > 0) return 'ADELANTE'
  if (c.throttle < 0) return 'ATRÁS'
  if (c.steer !== 0) return `GIRO EN EJE ${c.steer > 0 ? 'DER.' : 'IZQ.'}`
  return 'DETENIDO'
}
