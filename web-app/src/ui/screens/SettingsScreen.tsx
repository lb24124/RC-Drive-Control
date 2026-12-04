// Traduccion de android-app/.../ui/screens/SettingsScreen.kt
// (Sin los ajustes del volante virtual: el volante se elimino en la v1.1.0.)
import { useEffect, useState } from 'react'
import { DEFAULT_KEYS, firmwareParams, KEY_ACTIONS, THEME_LABEL, type AppSettings, type VisualTheme } from '../../core/settings'
import type { AppModel } from '../../model'
import { Badge, Banner, Panel, RcButton, Slider, Switch } from '../components'
import { keyName, TopBar } from '../common'
import { Safety } from '../theme'

export function SettingsScreen({ m }: { m: AppModel }) {
  const s = m.settings
  const connected = m.linkState.kind === 'connected'
  const adv = s.protocol === 'ADVANCED'
  const fx: FwCtx = { adv, connected, bidirectional: s.bidirectional, conf: m.confirmations, expected: Object.fromEntries(firmwareParams(s)) }
  const upd = (f: (x: AppSettings) => AppSettings) => m.updateSettings(f)

  return (
    <div className="screen">
      <TopBar m={m} title="Configuración" />
      <div className="drive-row">
        {/* ------------------------------------------------ App */}
        <div className="col scroll sector-col" style={{ gap: 8 }}>
          <Panel title="Aplicación (solo local, no modifica el Arduino)">
            <Choice label="Modalidad de conducción predeterminada" options={[['TOUCH', 'Táctil'], ['KEYBOARD', 'Teclado']]} value={s.driveMode} onChange={(v) => upd((x) => ({ ...x, driveMode: v }))} />
            <Choice label="Protocolo de comunicación" options={[['COMPATIBLE', 'Compatible (original)'], ['ADVANCED', 'Avanzado']]} value={s.protocol} onChange={(v) => upd((x) => ({ ...x, protocol: v }))} />
            <SwitchRow fx={fx} label="Comunicación bidireccional" value={s.bidirectional} enabled={adv}
              sub="Activar solo si el pin 13 del Arduino está cableado al RXD del HC-05 (con divisor de tensión). Habilita telemetría y confirmaciones."
              onChange={(v) => upd((x) => ({ ...x, bidirectional: v }))} />
            <SliderRow fx={fx} label="Teclado: paso de potencia (+/-)" value={s.keyboardPowerStep} min={5} max={25} step={5} unit="%" onCommit={(v) => upd((x) => ({ ...x, keyboardPowerStep: v }))} />
            <SwitchRow fx={fx} label="Sonidos" value={s.sounds} onChange={(v) => upd((x) => ({ ...x, sounds: v }))} />
            <SwitchRow fx={fx} label="Vibraciones" value={s.vibration} sub="Solo en navegadores que admiten vibración (Android)." onChange={(v) => upd((x) => ({ ...x, vibration: v }))} />
            <SwitchRow fx={fx} label="Reconexión Bluetooth automática" value={s.autoReconnect} sub="Reintenta 5 veces. Nunca reanuda el movimiento: hay que soltar y volver a ordenar."
              onChange={(v) => upd((x) => ({ ...x, autoReconnect: v }))} />
            <Choice<VisualTheme> label="Tema visual" options={(Object.keys(THEME_LABEL) as VisualTheme[]).map((t) => [t, THEME_LABEL[t]])} value={s.theme} onChange={(v) => upd((x) => ({ ...x, theme: v }))} />
          </Panel>
          <Panel title="Asignación de teclas">
            {KEY_ACTIONS.map(({ action, label }) => (
              <div className="row setting" key={action}>
                <span className="grow" style={{ fontSize: 13 }}>{label}</span>
                <Badge text={keyName(s.keyBindings[action])} color="var(--accent)" />
                <button type="button" className="text-button" onClick={() => { m.keyCapture = action; m.setMessage(null) }}>Reasignar</button>
              </div>
            ))}
            <RcButton text="Restaurar teclas predeterminadas" onClick={() => upd((x) => ({ ...x, keyBindings: { ...DEFAULT_KEYS } }))} />
          </Panel>
        </div>
        {/* ------------------------------------------------ Firmware */}
        <div className="col scroll sector-col" style={{ gap: 8 }}>
          <Panel title="Firmware avanzado (se envía al Arduino)">
            {!adv ? <Banner text="Con el firmware original estos valores están fijos en el código (.ino) y no se pueden cambiar desde la app." color={Safety.Warn} />
              : <Banner text="Los valores no se guardan en el Arduino: la app los reenvía en cada conexión." color={Safety.Info} />}
            <SliderRow fx={fx} label="Potencia máxima de marcha (VM)" value={s.fwMaxPower} min={0} max={255} unit="/255" fwKey="VM" enabled={adv} onCommit={(v) => upd((x) => ({ ...x, fwMaxPower: v }))} />
            <SliderRow fx={fx} label="Potencia de prueba de motores (VP)" value={s.fwTestPower} min={0} max={255} unit="/255" fwKey="VP" enabled={adv} onCommit={(v) => upd((x) => ({ ...x, fwTestPower: v }))} />
            <SwitchRow fx={fx} label="Aceleración progresiva (RA)" value={s.fwProgressive} sub="Desactivada = arranque directo como el original" fwKey="RA" enabled={adv} onChange={(v) => upd((x) => ({ ...x, fwProgressive: v }))} />
            {s.fwProgressive && <SliderRow fx={fx} label="Tiempo de 0 a máximo" value={s.fwRampMs} min={100} max={3000} step={100} unit="ms" enabled={adv} onCommit={(v) => upd((x) => ({ ...x, fwRampMs: v }))} />}
            <SliderRow fx={fx} label="Distancia de seguridad (DS)" value={s.fwSafetyDistance} min={2} max={60} unit="cm" fwKey="DS" enabled={adv} onCommit={(v) => upd((x) => ({ ...x, fwSafetyDistance: v }))} />
            <SwitchRow fx={fx} label="Arranque escalonado A20/B30/C10/D0 ms (ES)" value={s.fwStaggered} fwKey="ES" enabled={adv} onChange={(v) => upd((x) => ({ ...x, fwStaggered: v }))} />
            <SwitchRow fx={fx} label="Sacudida de arranque del motor D (KI)" value={s.fwKick} sub="Verificar primero con ruedas levantadas: aumenta el pico de corriente." fwKey="KI" enabled={adv} onChange={(v) => upd((x) => ({ ...x, fwKick: v }))} />
            {s.fwKick && <SliderRow fx={fx} label="Duración de la sacudida (KM)" value={s.fwKickMs} min={0} max={300} step={10} unit="ms" fwKey="KM" enabled={adv} onCommit={(v) => upd((x) => ({ ...x, fwKickMs: v }))} />}
            <SliderRow fx={fx} label="Factor de giro en curvas (GI)" value={s.fwTurnFactor} min={0} max={200} step={10} unit="%" fwKey="GI" enabled={adv} onCommit={(v) => upd((x) => ({ ...x, fwTurnFactor: v }))} />
            <div className="dim" style={{ fontSize: 11 }}>100 % = la rueda interior se detiene con giro máximo; 200 % = gira en sentido contrario.</div>
            <SliderRow fx={fx} label="Watchdog de comunicación (WD)" value={s.fwWatchdogMs} min={200} max={3000} step={100} unit="ms" fwKey="WD" enabled={adv} onCommit={(v) => upd((x) => ({ ...x, fwWatchdogMs: v }))} />
            <SwitchRow fx={fx} label="Sensores ultrasónicos (SE)" value={s.fwSensors} sub="Desactivarlos elimina el bloqueo por obstáculos." fwKey="SE" enabled={adv} onChange={(v) => upd((x) => ({ ...x, fwSensors: v }))} />
            {s.bidirectional && <SliderRow fx={fx} label="Telemetría cada n tramas (TL)" value={s.fwTelemetryEvery} min={1} max={10} unit="" fwKey="TL" enabled={adv} onCommit={(v) => upd((x) => ({ ...x, fwTelemetryEvery: v }))} />}
          </Panel>
          <RcButton text="Restaurar todos los valores" color={Safety.Warn} onClick={() => m.resetSettings()} />
        </div>
      </div>
      {m.keyCapture !== null && (
        <div className="dialog-scrim" onClick={() => { m.keyCapture = null; m.setMessage(null) }}>
          <Panel title={`Reasignar: ${KEY_ACTIONS.find((k) => k.action === m.keyCapture)?.label ?? ''}`}>
            <div style={{ fontSize: 16 }}>Pulse ahora la tecla en el teclado físico.</div>
            <div className="dim" style={{ fontSize: 13 }}>Si ya estaba asignada a otra acción, se intercambian. Toque fuera para cancelar.</div>
          </Panel>
        </div>
      )}
    </div>
  )
}

interface FwCtx { adv: boolean; connected: boolean; bidirectional: boolean; conf: Record<string, number>; expected: Record<string, number> }

function FwStatus({ fx, k }: { fx: FwCtx; k: string }) {
  const c = fx.conf[k]
  const [txt, col] = !fx.adv ? ['Solo firmware avanzado', 'var(--text-dim)']
    : !fx.connected ? ['Se enviará al conectar', 'var(--text-dim)']
      : !fx.bidirectional ? ['Enviado · sin confirmación (sin telemetría)', Safety.Warn]
        : c === undefined ? ['Esperando confirmación…', Safety.Warn]
          : c === fx.expected[k] ? ['✔ Confirmado por el Arduino', Safety.Ok] : [`El Arduino aplicó ${c}`, Safety.Warn]
  return <div style={{ color: col, fontSize: 11 }}>{txt}</div>
}

function SliderRow({ fx, label, value, min, max, unit, step = 1, fwKey, enabled = true, onCommit }:
  { fx: FwCtx; label: string; value: number; min: number; max: number; unit: string; step?: number; fwKey?: string; enabled?: boolean; onCommit: (v: number) => void }) {
  const [v, setV] = useState(value)
  useEffect(() => setV(value), [value])
  return (
    <div className="setting">
      <div className="row"><span className="grow" style={{ color: enabled ? 'var(--text)' : 'var(--text-dim)' }}>{label}</span>
        <b style={{ color: 'var(--accent)' }}>{v} {unit}</b></div>
      <Slider value={v} min={min} max={max} step={step} enabled={enabled} onChange={setV} onCommit={onCommit} />
      {fwKey && <FwStatus fx={fx} k={fwKey} />}
    </div>
  )
}

function SwitchRow({ fx, label, value, sub, fwKey, enabled = true, onChange }:
  { fx: FwCtx; label: string; value: boolean; sub?: string; fwKey?: string; enabled?: boolean; onChange: (v: boolean) => void }) {
  return (
    <div className="setting row">
      <div className="grow">
        <div style={{ color: enabled ? 'var(--text)' : 'var(--text-dim)' }}>{label}</div>
        {sub && <div className="dim" style={{ fontSize: 11 }}>{sub}</div>}
        {fwKey && <FwStatus fx={fx} k={fwKey} />}
      </div>
      <Switch checked={value} onChange={onChange} enabled={enabled} />
    </div>
  )
}

function Choice<T extends string>({ label, options, value, onChange }: { label: string; options: [T, string][]; value: T; onChange: (v: T) => void }) {
  return (
    <div className="setting">
      <div>{label}</div>
      <div className="row wrap" style={{ gap: 6, marginTop: 4 }}>
        {options.map(([o, t]) => <button type="button" key={o} className={`choice small ${o === value ? 'sel' : ''}`} onClick={() => onChange(o)}>{t}</button>)}
      </div>
    </div>
  )
}
