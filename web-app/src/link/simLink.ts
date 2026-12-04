// Traduccion de android-app/.../sim/SimulatedLink.kt — NUNCA envia nada al vehiculo real.
import type { CommLog, LinkState, VehicleLink } from '../core/controller'
import { SimulatedVehicle } from '../core/simVehicle'

export class SimulatedLink implements VehicleLink {
  readonly isSimulated = true
  state: LinkState = { kind: 'disconnected' }
  onState: (s: LinkState) => void = () => {}
  onLine: (line: string) => void = () => {}
  /** Se llama en cada paso de simulacion (para refrescar la vista). */
  onStep: () => void = () => {}
  readonly vehicle = new SimulatedVehicle((line) => this.onLine(line))
  private timer: ReturnType<typeof setInterval> | null = null

  constructor(private log: CommLog) {}

  private setState(s: LinkState) { this.state = s; this.onState(s) }

  connect() {
    this.vehicle.reset()
    this.setState({ kind: 'connected', name: 'Vehículo simulado', address: 'SIM' })
    this.log.add('INFO', 'Simulación iniciada (no se envía nada al vehículo real)')
    if (this.timer === null) {
      let last = Date.now()
      this.timer = setInterval(() => {
        const now = Date.now()
        this.vehicle.step(now, now - last)
        last = now
        this.onStep()
      }, 10)
    }
  }

  /** Corta el enlace sin avisar al vehiculo (como una perdida de señal real). */
  simulateDisconnect() {
    if (this.state.kind === 'connected') {
      this.setState({ kind: 'error', message: 'Desconexión simulada' })
      this.log.add('ERROR', 'Desconexión simulada: el vehículo deja de recibir órdenes')
    }
  }

  reconnect() {
    this.setState({ kind: 'connected', name: 'Vehículo simulado', address: 'SIM' })
    this.log.add('INFO', 'Simulación reconectada')
  }

  private deliver(data: string) {
    if (this.state.kind !== 'connected') return
    this.vehicle.receive(data, Date.now())
  }

  sendMovement(data: string) { this.deliver(data) }
  sendPriority(data: string) { this.deliver(data) }
  disconnect() {
    if (this.timer !== null) { clearInterval(this.timer); this.timer = null }
    this.setState({ kind: 'disconnected' })
    this.log.add('INFO', 'Simulación detenida')
  }
}
