// Traduccion de android-app/.../ui/screens/KeyboardDriveScreen.kt
import type { AppSettings, KeyAction } from '../../core/settings'
import type { AppModel } from '../../model'
import { CarTopView } from '../CarTopView'
import { Badge, Panel } from '../components'
import { EmergencyButton, keyName, TopBar, WarningList } from '../common'
import { paletteFor, Safety } from '../theme'
import { buildVehicleView } from '../vehicleView'

export function KeyboardDriveScreen({ m }: { m: AppModel }) {
  const s = m.settings
  const d = m.controller.state
  const view = buildVehicleView(s, m.linkState, m.telemetry, m.simSnapshot, d, m.lastEvent, m.now)
  const compat = s.protocol === 'COMPATIBLE'
  const pressed = new Set(d.keys)

  return (
    <div className="screen">
      <TopBar m={m} title="Conducción con teclado" />
      <div className="drive-row">
        <Panel title="Teclas activas" className="sector">
          <div className="row"><Badge text={m.keyboardDetected ? 'Teclado físico detectado' : 'Pulse una tecla para detectar el teclado'} color={m.keyboardDetected ? Safety.Ok : Safety.Warn} /></div>
          <div style={{ height: 10 }} />
          <div className="row" style={{ gap: 18, alignItems: 'flex-start' }}>
            <div className="kbd-cluster">
              <Key s={s} pressed={pressed} action="FORWARD" />
              <div className="row" style={{ gap: 4 }}><Key s={s} pressed={pressed} action="LEFT" /><Key s={s} pressed={pressed} action="BACKWARD" /><Key s={s} pressed={pressed} action="RIGHT" /></div>
            </div>
            <div className="kbd-cluster">
              <Key s={s} pressed={pressed} action="FORWARD_ALT" />
              <div className="row" style={{ gap: 4 }}><Key s={s} pressed={pressed} action="LEFT_ALT" /><Key s={s} pressed={pressed} action="BACKWARD_ALT" /><Key s={s} pressed={pressed} action="RIGHT_ALT" /></div>
            </div>
          </div>
          <div style={{ height: 8 }} />
          <div className="row wrap" style={{ gap: 6 }}>
            <Key s={s} pressed={pressed} action="EMERGENCY" color={Safety.Danger} active={d.emergency} />
            <Key s={s} pressed={pressed} action="BRAKE" w={150} color={Safety.Danger} />
            <Key s={s} pressed={pressed} action="POWER_DOWN" active={false} /><Key s={s} pressed={pressed} action="POWER_UP" active={false} />
          </div>
          <div style={{ height: 10 }} />
          <div className="dim" style={{ fontSize: 12 }}>
            {'Misma lógica que la cruceta: W/↑ = F, S/↓ = B, A/← = L, D/→ = R (giro sobre el eje), Espacio = X (frenar, prioridad), Esc = emergencia. ' +
              'Dos direcciones a la vez = parada: soltar todo y volver a pulsar.' + (compat ? ' Potencia fija en el firmware.' : '')}
          </div>
          <div className="dim" style={{ fontSize: 12 }}>
            Al soltar las teclas de movimiento el vehículo se detiene. Si la ventana pierde el foco o cambia de pestaña, se detiene.
          </div>
        </Panel>
        <Panel className="sector sector-car" padding={8}>
          <div className="row space">
            <b style={{ fontSize: 15, fontWeight: 900 }} data-testid="direction">{view.directionText}</b>
            <span style={{ color: Safety.Info, fontSize: 12 }} data-testid="command">
              {compat ? `Comando: ${d.legacyChar}` : `Solicitado: acel ${d.command.throttle}% · dir ${d.command.steer}%`}
            </span>
          </div>
          <CarTopView motors={view.motors} source={view.source} braking={view.braking} front={view.front} rear={view.rear} palette={paletteFor(s.theme)} />
          <WarningList warnings={view.warnings} max={3} />
        </Panel>
        <Panel title="Potencia" className="sector sector-power">
          {compat ? <div className="dim" style={{ fontSize: 14 }}>Fija (firmware original)</div> : (
            <>
              <div style={{ fontSize: 46, fontWeight: 900 }}>{d.powerPct}%</div>
              <div className="progress"><div style={{ width: `${d.powerPct}%` }} /></div>
              <div className="dim" style={{ fontSize: 12 }}>{keyName(s.keyBindings.POWER_UP)} / {keyName(s.keyBindings.POWER_DOWN)}: ±{s.keyboardPowerStep}%</div>
              <div className="dim" style={{ fontSize: 12 }}>Máxima en el Arduino: {s.fwMaxPower}/255</div>
            </>
          )}
          <div className="grow" />
          <div className="center"><EmergencyButton m={m} emergency={d.emergency} size={110} /></div>
          <div className="dim center" style={{ fontSize: 11 }}>También puede detener el vehículo con el mouse o el dedo en este botón.</div>
        </Panel>
      </div>
    </div>
  )
}

function Key({ s, pressed, action, w = 56, active, color = 'var(--accent)' }:
  { s: AppSettings; pressed: Set<KeyAction>; action: KeyAction; w?: number; active?: boolean; color?: string }) {
  const on = active ?? pressed.has(action)
  const name = keyName(s.keyBindings[action])
  return (
    <div className={`kbd-key ${on ? 'on' : ''}`} data-testid={`key-${action}`}
      style={{ width: w, ...(on ? { background: `linear-gradient(${color}, ${color}b3)` } : {}) }}>
      <span style={{ fontSize: name.length > 3 ? 11 : 18 }}>{name}</span>
    </div>
  )
}
