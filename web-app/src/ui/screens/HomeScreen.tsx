// Traduccion de android-app/.../ui/screens/HomeScreen.kt
// La lista de dispositivos usa Web Serial: muestra los puertos que el usuario ya autorizo
// en este navegador; "Buscar" abre el selector del navegador con los dispositivos emparejados.
import { supportText, type AppModel } from '../../model'
import { Badge, Banner, Icon, Led, Panel, RcButton, Switch, type IconName } from '../components'
import { Safety, SIM_COLOR } from '../theme'

export function HomeScreen({ m }: { m: AppModel }) {
  const s = m.settings
  const l = m.linkState
  const connected = l.kind === 'connected'
  const [col, txt] = l.kind === 'connected' ? [Safety.Ok, `Conectado: ${l.name}`]
    : l.kind === 'connecting' ? [Safety.Warn, `Conectando con ${l.name}…`]
      : l.kind === 'error' ? [Safety.Danger, l.message] : [Safety.Danger, 'Desconectado']
  const fw = m.firmwareInfo

  return (
    <div className="home">
      {/* ------------------------------------------------ Conexion */}
      <div className="home-col">
        <div className="brand">
          <Icon name="motorsports" size={40} color="var(--accent)" />
          <div>
            <div className="display">RC Drive Control</div>
            <div className="dim" style={{ fontSize: 13 }}>Control Bluetooth para vehículo de 4 motores · HC-05</div>
          </div>
        </div>
        <Panel title="Conexión Bluetooth" className="grow-panel">
          <div className="row" style={{ gap: 8 }}>
            <Led color={col} size={14} />
            <span className="link-text" style={{ color: col }} data-testid="home-link-status">{txt}</span>
            {l.kind === 'connecting' && <span className="spinner" />}
          </div>
          <div style={{ height: 6 }} />
          {m.simulation ? (
            <Banner text="Modo simulación activo: la conexión Bluetooth real está deshabilitada" color={SIM_COLOR} />
          ) : m.support !== 'ok' ? (
            <>
              <Banner text={supportText(m.support)} color={Safety.Danger} />
              <p className="dim small" style={{ marginTop: 6 }}>Puede usar el modo simulación en cualquier navegador.</p>
            </>
          ) : (
            <>
              <div className="dim small">Dispositivos autorizados en este navegador (empareje antes el HC-05 en el sistema, PIN 1234 o 0000):</div>
              <div className="device-list">
                {m.ports.length === 0 && <div className="dim" style={{ fontSize: 13 }}>No hay dispositivos. Pulse Buscar y elija el HC-05 en la lista del navegador.</div>}
                {m.ports.map((p) => {
                  const sel = p.key === m.selectedPort
                  const bt = p.label.startsWith('Bluetooth')
                  return (
                    <button type="button" key={p.key} className={`device ${sel ? 'selected' : ''}`} onClick={() => m.selectPort(p.key)}>
                      <Icon name="bluetooth" color={sel ? 'var(--accent)' : 'var(--text-dim)'} />
                      <span className="grow device-text">
                        <b>{bt ? 'HC-05 / Bluetooth' : p.label}</b>
                        <small>{bt ? 'Puerto serie Bluetooth (SPP/RFCOMM)' : 'Puerto serie USB'}</small>
                      </span>
                      {bt && <Badge text="HC-05" color={Safety.Ok} />}
                      <Badge text="Autorizado" color={Safety.Info} />
                    </button>
                  )
                })}
              </div>
              <div className="row wrap" style={{ gap: 6 }}>
                <RcButton text="Buscar" icon="bluetoothSearching" onClick={() => void m.choosePort()} enabled={l.kind !== 'connecting'} />
                <RcButton text="Conectar" icon="bluetooth" color={Safety.Ok} onClick={() => void m.connectSelected()}
                  enabled={m.selectedPort !== null && l.kind !== 'connecting' && !connected} />
                <RcButton text="Desconectar" icon="linkOff" onClick={() => m.disconnect()} enabled={connected} />
              </div>
            </>
          )}
        </Panel>
      </div>
      {/* ------------------------------------------------ Modalidades */}
      <div className="home-col scroll">
        <Panel title="Protocolo / firmware">
          <div className="row" style={{ gap: 6 }}>
            {(['COMPATIBLE', 'ADVANCED'] as const).map((p) => (
              <button type="button" key={p} className={`choice ${s.protocol === p ? 'sel' : ''}`}
                onClick={() => m.updateSettings((x) => ({ ...x, protocol: p }))}>
                {p === 'COMPATIBLE' ? 'Compatible (original)' : 'Avanzado (mejorado)'}
              </button>
            ))}
          </div>
          <div style={{ height: 6 }} />
          {s.protocol === 'COMPATIBLE' ? <Banner text="Firmware original: sin parada automática por pérdida de conexión, sin curvas ni potencia variable." color={Safety.Warn} />
            : fw ? <Banner text={`Firmware detectado: ${fw.name} ${fw.version}`} color={Safety.Ok} />
              : connected && s.bidirectional ? <Banner text="Esperando identificación del firmware…" color={Safety.Info} />
                : <Banner text="Requiere cargar firmware_avanzado.ino en el Arduino." color={Safety.Info} />}
        </Panel>
        <div className="row" style={{ gap: 8 }}>
          <ModeCard title="Conducción táctil" subtitle="Cruceta F/B/L/R, freno y parada de emergencia" icon="touchApp" onClick={() => m.navigate('TOUCH')} testId="mode-touch" />
          <ModeCard title="Conducción con teclado" subtitle="Teclado físico (PC, Bluetooth o USB OTG)" icon="keyboard" onClick={() => m.navigate('KEYBOARD')} testId="mode-keyboard" />
        </div>
        <Panel>
          <div className="row">
            <div className="grow">
              <div style={{ fontWeight: 700, fontSize: 16 }}>Modo simulación</div>
              <div className="dim" style={{ fontSize: 12 }}>Probar la app sin Arduino. No se envía nada al vehículo real.</div>
            </div>
            <Switch checked={m.simulation} onChange={(v) => m.setSimulation(v)} testId="sim-switch" />
          </div>
        </Panel>
        <div className="row" style={{ gap: 8 }}>
          <RcButton text="Diagnóstico" icon="build" className="grow" onClick={() => m.navigate('DIAGNOSTICS')} />
          <RcButton text="Prueba de motores" icon="tune" className="grow" onClick={() => m.navigate('DIAGNOSTICS')} />
          <RcButton text="Configuración" icon="settings" className="grow" onClick={() => m.navigate('SETTINGS')} />
        </div>
      </div>
    </div>
  )
}

function ModeCard({ title, subtitle, icon, onClick, testId }: { title: string; subtitle: string; icon: IconName; onClick: () => void; testId: string }) {
  return (
    <button type="button" className="mode-card" onClick={onClick} data-testid={testId}>
      <Icon name={icon} size={38} color="var(--accent)" />
      <span>
        <span className="mode-title">{title}</span>
        <span className="mode-sub">{subtitle}</span>
      </span>
    </button>
  )
}
