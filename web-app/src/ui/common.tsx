// Traduccion de android-app/.../ui/screens/DriveCommon.kt
import { useState } from 'react'
import type { AppModel } from '../model'
import { Badge, Banner, Icon, Led, RcButton, Slider, Switch } from './components'
import { Safety, SIM_COLOR } from './theme'
import type { Warning } from './vehicleView'

/** Nombre legible de un codigo de tecla (KeyboardEvent.code). */
export function keyName(code: string | undefined): string {
  if (!code) return '?'
  const map: Record<string, string> = {
    ArrowUp: '↑', ArrowDown: '↓', ArrowLeft: '←', ArrowRight: '→', Space: 'ESPACIO', Escape: 'ESC',
    NumpadAdd: '+', Minus: '-', Equal: '=', NumpadSubtract: '-', Enter: 'ENTER', ShiftLeft: 'SHIFT', ShiftRight: 'SHIFT',
  }
  if (map[code]) return map[code]
  if (code.startsWith('Key')) return code.substring(3)
  if (code.startsWith('Digit')) return code.substring(5)
  if (code.startsWith('Numpad')) return 'NUM ' + code.substring(6)
  return code.toUpperCase()
}

/** Barra superior comun de las pantallas de conduccion y tecnicas. */
export function TopBar({ m, title }: { m: AppModel; title: string }) {
  const [showSim, setShowSim] = useState(false)
  const l = m.linkState
  const [col, txt] = l.kind === 'connected' ? [Safety.Ok, l.name] : l.kind === 'connecting' ? [Safety.Warn, 'Conectando…']
    : l.kind === 'error' ? [Safety.Danger, 'Desconectado'] : [Safety.Danger, 'Sin conexión']
  const adv = m.settings.protocol === 'ADVANCED'
  return (
    <>
      <div className="top-bar">
        <button type="button" className="icon-button" aria-label="Volver al inicio" onClick={() => m.navigate('HOME')}>
          <Icon name="arrowBack" color="var(--text)" />
        </button>
        <span className="top-title">{title.toUpperCase()}</span>
        <span className="spacer" />
        {m.simulation && (
          <>
            <Badge text="MODO SIMULACIÓN" color={SIM_COLOR} filled />
            <button type="button" className="sim-link" onClick={() => setShowSim(true)}>
              <Icon name="science" color={SIM_COLOR} /> <span>Panel sim.</span>
            </button>
          </>
        )}
        <Badge text={adv ? 'AVANZADO' : 'COMPATIBLE'} color={adv ? Safety.Ok : Safety.Warn} />
        <span className="top-link"><Led color={col} /><span style={{ color: col }} data-testid="link-status">{txt}</span></span>
      </div>
      {showSim && <SimPanelDialog m={m} onClose={() => setShowSim(false)} />}
    </>
  )
}

/** Boton grande de parada de emergencia; enclavado muestra REARMAR. */
export function EmergencyButton({ m, emergency, size = 96 }: { m: AppModel; emergency: boolean; size?: number }) {
  if (!emergency) {
    return (
      <button type="button" className="estop" data-testid="estop" style={{ width: size, height: size, fontSize: size / 9 }}
        onClick={() => m.emergencyStop()}>PARADA<br />EMERGENCIA</button>
    )
  }
  return (
    <button type="button" className="estop rearm" data-testid="rearm" style={{ width: size, height: size, fontSize: size / 8 }}
      onClick={() => m.rearm()}>REARMAR</button>
  )
}

export function WarningList({ warnings, max = 3 }: { warnings: Warning[]; max?: number }) {
  return (
    <div className="warning-list" data-testid="warnings">
      {warnings.slice(0, max).map((w, i) => <Banner key={i} text={w.text} color={w.color} />)}
    </div>
  )
}

/** Controles del modo simulacion: obstaculos, ausencia de eco y desconexion. */
export function SimPanelDialog({ m, onClose }: { m: AppModel; onClose: () => void }) {
  const snap = m.simSnapshot
  const [front, setFront] = useState(snap?.envFront ?? 60)
  const [rear, setRear] = useState(snap?.envRear ?? 60)
  const [frontEcho, setFrontEcho] = useState(snap?.envFront !== null && snap?.envFront !== undefined)
  const [rearEcho, setRearEcho] = useState(snap?.envRear !== null && snap?.envRear !== undefined)
  return (
    <div className="dialog-scrim" onClick={onClose}>
      <div className="dialog" role="dialog" aria-label="Panel de simulación" onClick={(e) => e.stopPropagation()}>
        <h2>Panel de simulación</h2>
        <p className="dim">Los datos son SIMULADOS. No se envía nada al vehículo real. La distancia simulada disminuye al avanzar hacia el obstáculo.</p>
        <div className="row">
          <span className="grow">Obstáculo delantero: {frontEcho ? `${front} cm` : 'sin eco'}</span>
          <span className="small">Eco</span>
          <Switch checked={frontEcho} onChange={(v) => { setFrontEcho(v); m.simSetObstacle(true, v ? front : null) }} />
        </div>
        <Slider value={front} min={1} max={100} enabled={frontEcho} onChange={(v) => { setFront(v); if (frontEcho) m.simSetObstacle(true, v) }} />
        <div className="row">
          <span className="grow">Obstáculo trasero: {rearEcho ? `${rear} cm` : 'sin eco'}</span>
          <span className="small">Eco</span>
          <Switch checked={rearEcho} onChange={(v) => { setRearEcho(v); m.simSetObstacle(false, v ? rear : null) }} />
        </div>
        <Slider value={rear} min={1} max={100} enabled={rearEcho} onChange={(v) => { setRear(v); if (rearEcho) m.simSetObstacle(false, v) }} />
        <div className="row">
          {m.linkState.kind === 'connected'
            ? <RcButton text="Simular desconexión" color={Safety.Danger} onClick={() => m.simDisconnect()} />
            : <RcButton text="Reconectar simulación" color={Safety.Ok} onClick={() => m.simReconnect()} />}
        </div>
        <div className="dialog-actions"><button type="button" className="text-button" onClick={onClose}>Cerrar</button></div>
      </div>
    </div>
  )
}
