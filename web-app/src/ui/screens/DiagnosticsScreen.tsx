// Traduccion de android-app/.../ui/screens/DiagnosticsScreen.kt
import { useEffect, useRef } from 'react'
import { Tel } from '../../core/protocol'
import type { AppModel } from '../../model'
import { Banner, HoldButton, Led, Panel, RcButton, Slider } from '../components'
import { TopBar } from '../common'
import { ORANGE, Safety, SIM_COLOR } from '../theme'
import { TELEMETRY_FRESH_MS } from '../vehicleView'

export function DiagnosticsScreen({ m }: { m: AppModel }) {
  const s = m.settings
  const d = m.controller.state
  const l = m.linkState
  const tel = m.telemetry
  const fw = m.firmwareInfo
  const sim = m.simSnapshot
  const compat = s.protocol === 'COMPATIBLE'
  const connected = l.kind === 'connected'
  const c = m.controller
  const fresh = tel !== null && m.now - tel.receivedAtMs < TELEMETRY_FRESH_MS
  const logRef = useRef<HTMLDivElement>(null)
  useEffect(() => { const el = logRef.current; if (el) el.scrollTop = el.scrollHeight }, [m.log.entries.length])

  const linkTxt = l.kind === 'connected' ? `Conectado (${l.name})` : l.kind === 'connecting' ? 'Conectando' : l.kind === 'error' ? l.message : 'Desconectado'
  const fmt = (t: number) => { const x = new Date(t); const p = (n: number, k = 2) => String(n).padStart(k, '0'); return `${p(x.getHours())}:${p(x.getMinutes())}:${p(x.getSeconds())}.${p(x.getMilliseconds(), 3)}` }

  return (
    <div className="screen">
      <TopBar m={m} title="Diagnóstico del vehículo" />
      <div className="drive-row">
        {/* ------------------------------------------- Prueba de motores */}
        <Panel title="Prueba individual de motores" className="sector" style={{ flex: 1.1 }}>
          <Banner text="Realice las pruebas con las RUEDAS LEVANTADAS del suelo" color={Safety.Danger} />
          <div style={{ height: 6 }} />
          <div className="row grow" style={{ gap: 8, alignItems: 'stretch' }}>
            <div className="col grow" style={{ gap: 6 }}>
              <span className="dim" style={{ fontSize: 11 }}>LADO IZQUIERDO</span>
              <MotorBox m={m} motor={2} name="C" /><MotorBox m={m} motor={3} name="D" />
            </div>
            <div className="chassis">▲<br />FRENTE</div>
            <div className="col grow" style={{ gap: 6 }}>
              <span className="dim" style={{ fontSize: 11 }}>LADO DERECHO</span>
              <MotorBox m={m} motor={0} name="A" /><MotorBox m={m} motor={1} name="B" />
            </div>
          </div>
          {compat ? <div className="dim" style={{ fontSize: 11 }}>Firmware original: potencia de prueba fija (VEL_PRUEBA = 255). El motor se detiene al soltar (se envía S).</div> : (
            <>
              <div className="dim" style={{ fontSize: 11 }}>Potencia de prueba: {d.testPowerPct}% de {s.fwTestPower}/255 · el watchdog corta la prueba si se pierde la conexión</div>
              <Slider value={d.testPowerPct} min={10} max={100} step={10} onChange={(v) => c.setTestPower(v)} />
            </>
          )}
          <div className="row wrap" style={{ gap: 6 }}>
            {!d.emergency ? <RcButton text="Probar emergencia" color={Safety.Danger} onClick={() => m.emergencyStop()} />
              : <RcButton text="Rearmar" color={Safety.Warn} onClick={() => m.rearm()} />}
            <RcButton text="S parar" onClick={() => c.sendRaw('S')} enabled={connected} />
            <RcButton text="X freno" onClick={() => c.sendRaw('X')} enabled={connected} />
            <RcButton text="D distancias" onClick={() => c.sendRaw('D')} enabled={connected} />
          </div>
        </Panel>
        {/* ------------------------------------------- Estado */}
        <Panel title="Estado" className="sector" style={{ flex: 0.9 }}>
          <div className="scroll col" style={{ gap: 3 }}>
            <Line label="Conexión" value={linkTxt} color={connected ? Safety.Ok : Safety.Danger} />
            <Line label="Modo" value={sim ? 'SIMULACIÓN' : 'Vehículo real'} color={sim ? SIM_COLOR : 'var(--text)'} />
            <Line label="Protocolo" value={compat ? 'Compatible (comandos originales)' : 'Avanzado (tramas con checksum)'} />
            <Line label="Firmware" value={fw ? `${fw.name} ${fw.version} · PWM ${fw.timerPwm ? 'Timer2' : 'loop'}` : compat ? 'Original (no informa)' : 'Sin identificar'} color={fw ? Safety.Ok : 'var(--text-dim)'} />
            <Line label="Telemetría" color={fresh ? Safety.Ok : Safety.Warn} value={
              compat ? 'No disponible con el firmware original' : !s.bidirectional ? 'Desactivada (TX del Arduino sin cablear)'
                : tel === null ? 'Sin datos recibidos' : `Última hace ${m.now - tel.receivedAtMs} ms`} />
            <Line label="Tramas TX / RX" value={`${m.log.txCount} / ${m.log.rxCount}`} />
            <Line label="Tramas dañadas" value={`${m.log.corruptCount}`} color={m.log.corruptCount > 0 ? Safety.Warn : 'var(--text)'} />
            <Line label="Último envío" value={d.lastSent || '-'} color={Safety.Info} testId="last-sent" />
            <div style={{ height: 6 }} />
            <b className="dim" style={{ fontSize: 11 }}>SENSORES Y BLOQUEOS</b>
            {sim ? (
              <>
                <Line label="Delantero (sim)" value={sim.envFront !== null ? `${sim.envFront} cm` : 'sin eco'} />
                <Line label="Trasero (sim)" value={sim.envRear !== null ? `${sim.envRear} cm` : 'sin eco'} />
                <Flag label="Bloqueo delantero" on={sim.blockFront} /><Flag label="Bloqueo trasero" on={sim.blockRear} />
                <Flag label="Enclavamiento avance" on={sim.latchFront} /><Flag label="Enclavamiento retroceso" on={sim.latchRear} />
                <Flag label="Emergencia" on={sim.estop} /><Flag label="Requiere neutro" on={sim.requireNeutral} color={Safety.Warn} />
              </>
            ) : fresh && tel ? (
              <>
                <Line label="Delantero (real)" value={tel.sensorsDisabled ? 'desactivado' : tel.distFront !== null ? `${tel.distFront} cm` : 'sin eco'} />
                <Line label="Trasero (real)" value={tel.sensorsDisabled ? 'desactivado' : tel.distRear !== null ? `${tel.distRear} cm` : 'sin eco'} />
                <Flag label="Bloqueo delantero" on={Tel.blockFront(tel)} /><Flag label="Bloqueo trasero" on={Tel.blockRear(tel)} />
                <Flag label="Enclavamiento avance" on={Tel.latchFront(tel)} /><Flag label="Enclavamiento retroceso" on={Tel.latchRear(tel)} />
                <Flag label="Emergencia" on={Tel.emergency(tel)} /><Flag label="Requiere neutro" on={Tel.requiresNeutral(tel)} color={Safety.Warn} />
                <Flag label="Frenado activo" on={Tel.braking(tel)} color={Safety.Warn} />
                <Flag label="Sin eco persistente (del./tras.)" on={Tel.noEchoFront(tel) || Tel.noEchoRear(tel)} color={Safety.Info} />
                <Line label="Motores A/B/C/D" value={tel.motorPct.map((x) => `${x}%`).join(' / ')} />
              </>
            ) : (
              <div className="dim" style={{ fontSize: 12 }}>Sin telemetría: los sensores siguen funcionando de forma autónoma en el Arduino, pero la app no recibe distancias.</div>
            )}
            <Flag label="Emergencia (app)" on={d.emergency} />
          </div>
        </Panel>
        {/* ------------------------------------------- Registro */}
        <Panel title="Comandos enviados y recibidos" className="sector">
          <div className="row" style={{ gap: 6 }}>
            <RcButton text={m.log.paused ? 'Reanudar' : 'Pausar'} onClick={() => m.log.setPaused(!m.log.paused)} />
            <RcButton text="Limpiar" onClick={() => m.log.clear()} />
          </div>
          <div className="log" ref={logRef} data-testid="log">
            {m.log.entries.map((e, i) => {
              const col = e.dir === 'TX' ? Safety.Info : e.dir === 'RX' ? Safety.Ok : e.dir === 'INFO' ? 'var(--text-dim)' : Safety.Danger
              return <div key={i} style={{ color: col }}>{`${fmt(e.timeMs)} ${e.dir.padEnd(5, ' ')} ${e.text}`}</div>
            })}
          </div>
        </Panel>
      </div>
    </div>
  )
}

function MotorBox({ m, motor, name }: { m: AppModel; motor: number; name: string }) {
  const d = m.controller.state
  const c = m.controller
  const active = d.motorTest?.motor === motor
  return (
    <div className="motor-box" style={{ borderColor: active ? Safety.Ok : 'var(--panel-border)' }}>
      <div className="row"><Led color={active ? Safety.Ok : Safety.Off} /><b style={{ fontWeight: 900 }}>&nbsp; Motor {name}</b></div>
      <div className="row grow" style={{ gap: 6 }}>
        <HoldButton text="▲ Adelante" onPress={() => c.startMotorTest(motor, 1)} onRelease={() => c.stopMotorTest()} color={Safety.Ok} enabled={!d.emergency} className="grow" testId={`test-${name}-fwd`} />
        <HoldButton text="▼ Atrás" onPress={() => c.startMotorTest(motor, -1)} onRelease={() => c.stopMotorTest()} color={ORANGE} enabled={!d.emergency} className="grow" testId={`test-${name}-back`} />
      </div>
    </div>
  )
}

function Line({ label, value, color = 'var(--text)', testId }: { label: string; value: string; color?: string; testId?: string }) {
  return (
    <div className="row line">
      <span className="dim" style={{ flex: 0.45 }}>{label}</span>
      <span style={{ flex: 0.55, color, fontWeight: 600 }} data-testid={testId}>{value}</span>
    </div>
  )
}

function Flag({ label, on, color = Safety.Danger }: { label: string; on: boolean; color?: string }) {
  return (
    <div className="row" style={{ fontSize: 12 }}>
      <Led color={on ? color : Safety.Off} on={on} size={10} />
      <span style={{ color: on ? color : 'var(--text-dim)' }}>&nbsp; {label}</span>
    </div>
  )
}
