// Traduccion de android-app/.../ui/screens/TouchDriveScreen.kt (v1.1.0: cruceta + FRENAR)
import type { KeyAction } from '../../core/settings'
import type { AppModel } from '../../model'
import { CarTopView } from '../CarTopView'
import { HoldButton, Panel, Slider } from '../components'
import { EmergencyButton, TopBar, WarningList } from '../common'
import { paletteFor, Safety } from '../theme'
import { buildVehicleView } from '../vehicleView'

export function TouchDriveScreen({ m }: { m: AppModel }) {
  const s = m.settings
  const d = m.controller.state
  const view = buildVehicleView(s, m.linkState, m.telemetry, m.simSnapshot, d, m.lastEvent, m.now)
  const compat = s.protocol === 'COMPATIBLE'
  const c = m.controller
  const en = !d.emergency
  const pad = (a: KeyAction, label: string, color: string, fs: number, id: string) => (
    <HoldButton text={label} onPress={() => { m.feedback.tap(); c.onPad(a, true) }} onRelease={() => c.onPad(a, false)}
      color={color} enabled={en} fontSize={fs} className="pad-btn" testId={id} />
  )

  return (
    <div className="screen">
      <TopBar m={m} title="Conducción táctil" />
      <div className="drive-row">
        {/* ---------------- Sector izquierdo: cruceta direccional (mantener pulsado) */}
        <Panel title="Dirección" className="sector sector-pad">
          <div className="dpad">
            <span />{pad('FORWARD', '▲\nADELANTE', Safety.Ok, 18, 'pad-F')}<span />
            {pad('LEFT', '◀\nIZQUIERDA', Safety.Info, 16, 'pad-L')}
            <div className="pad-center" data-testid="pad-center">{d.legacyChar}</div>
            {pad('RIGHT', '▶\nDERECHA', Safety.Info, 16, 'pad-R')}
            <span />{pad('BACKWARD', '▼\nATRÁS', Safety.Warn, 18, 'pad-B')}<span />
          </div>
          <div className="dim" style={{ fontSize: 11, marginTop: 6 }}>
            Mantener pulsado para mover · soltar = parar (S) · izquierda/derecha = giro sobre el eje · dos a la vez = parada
          </div>
        </Panel>
        {/* ---------------- Sector central: vehiculo e indicadores */}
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
        {/* ---------------- Sector derecho: frenar, potencia, emergencia */}
        <Panel title="Freno y potencia" className="sector sector-brake">
          {compat ? <div className="dim" style={{ fontSize: 12 }}>Potencia: fija en el firmware</div> : (
            <>
              <div style={{ fontSize: 12 }}>Potencia: {d.powerPct}% de la máxima ({s.fwMaxPower}/255)</div>
              <Slider value={d.powerPct} min={10} max={100} step={10} onChange={(v) => c.setPower(v)} />
            </>
          )}
          <HoldButton text={'FRENAR\nX'} onPress={() => { m.feedback.tap(); c.onPad('BRAKE', true) }} onRelease={() => c.onPad('BRAKE', false)}
            color={Safety.Danger} enabled={en} fontSize={26} className="brake-btn" testId="pad-X" />
          <div className="row" style={{ gap: 8 }}>
            <EmergencyButton m={m} emergency={d.emergency} size={72} />
            <span className="dim" style={{ fontSize: 10, whiteSpace: 'pre-line' }}>
              {'Frenar tiene prioridad. Tras frenar, soltar y volver a pulsar para mover.\nEsc = emergencia'}
            </span>
          </div>
        </Panel>
      </div>
    </div>
  )
}
