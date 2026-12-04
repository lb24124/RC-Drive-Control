// Enlace real con el HC-05 mediante Web Serial API (Bluetooth Classic SPP/RFCOMM).
// Equivalente web de android-app/.../link/BluetoothLink.kt.
//
// - La comunicacion es directa navegador <-> HC-05 (sin servidor).
// - Bluetooth RFCOMM en Web Serial: Chrome de escritorio 117+ y Chrome Android 138+.
// - Tambien sirve un cable USB al Arduino (el firmware lee tambien el Serial USB).
import type { LinkState, VehicleLink } from '../core/controller'

/** UUID del Serial Port Profile (el que usa el HC-05). Chrome lo permite por defecto. */
export const SPP_UUID = '00001101-0000-1000-8000-00805f9b34fb'
export const BAUD_RATE = 9600

export type SerialSupport = 'ok' | 'no-secure-context' | 'unsupported'

export function serialSupport(): SerialSupport {
  if (typeof window !== 'undefined' && !window.isSecureContext) return 'no-secure-context'
  if (typeof navigator === 'undefined' || !('serial' in navigator) || !navigator.serial) return 'unsupported'
  return 'ok'
}

/** Nombre legible del puerto (Web Serial no expone el nombre Bluetooth del dispositivo). */
export function portLabel(p: SerialPort): string {
  const i = p.getInfo() as SerialPortInfo & { bluetoothServiceClassId?: string | number }
  if (i.bluetoothServiceClassId !== undefined) return 'Bluetooth SPP (HC-05)'
  if (i.usbVendorId !== undefined) {
    const h = (n?: number) => (n ?? 0).toString(16).padStart(4, '0').toUpperCase()
    return `USB ${h(i.usbVendorId)}:${h(i.usbProductId)}`
  }
  return 'Puerto serie'
}

export function portKey(p: SerialPort): string {
  const i = p.getInfo() as SerialPortInfo & { bluetoothServiceClassId?: string | number }
  return JSON.stringify({ bt: i.bluetoothServiceClassId ?? null, v: i.usbVendorId ?? null, p: i.usbProductId ?? null })
}

export class SerialLink implements VehicleLink {
  readonly isSimulated = false
  state: LinkState = { kind: 'disconnected' }
  onState: (s: LinkState) => void = () => {}
  onLine: (line: string) => void = () => {}
  onInfo: (dir: 'INFO' | 'ERROR', text: string) => void = () => {}

  private port: SerialPort | null = null
  private writer: WritableStreamDefaultWriter<Uint8Array> | null = null
  private reader: ReadableStreamDefaultReader<Uint8Array> | null = null
  private priority: string[] = []
  private movement: string | null = null
  private pumping = false
  private closing = false
  private generation = 0
  private liveTimer: ReturnType<typeof setInterval> | null = null
  private enc = new TextEncoder()

  private setState(s: LinkState) { this.state = s; this.onState(s) }

  /** Abre el selector del navegador (requiere un gesto del usuario). */
  static async requestPort(): Promise<SerialPort> {
    return navigator.serial.requestPort({ allowedBluetoothServiceClassIds: [SPP_UUID] } as SerialPortRequestOptions)
  }

  async connect(port: SerialPort): Promise<boolean> {
    if (this.state.kind === 'connected' || this.state.kind === 'connecting') await this.close(false)
    const gen = ++this.generation
    const name = portLabel(port)
    this.closing = false
    this.setState({ kind: 'connecting', name })
    try {
      await port.open({ baudRate: BAUD_RATE, bufferSize: 1024 })
    } catch (e) {
      if (gen !== this.generation) return false
      const msg = e instanceof Error ? e.message : String(e)
      this.setState({ kind: 'error', message: `No se pudo conectar: ${msg}. Verifique que el HC-05 esté encendido, emparejado y que ninguna otra app esté conectada.` })
      return false
    }
    if (gen !== this.generation) { try { await port.close() } catch { /* */ } return false }
    this.port = port
    this.priority = []; this.movement = null
    this.writer = port.writable ? port.writable.getWriter() : null
    if (!this.writer) { await this.fail(gen, 'El puerto no permite escribir'); return false }
    this.setState({ kind: 'connected', name, address: portKey(port) })
    void this.readLoop(gen)
    // Supervision activa: no depender solo del evento "disconnect" del navegador
    this.liveTimer = setInterval(() => {
      const p = this.port as (SerialPort & { connected?: boolean }) | null
      if (gen === this.generation && p && p.connected === false) void this.fail(gen, 'El dispositivo dejó de estar conectado')
    }, 500)
    return true
  }

  /** Lo invoca el modelo al recibir el evento "disconnect" de navigator.serial. */
  handlePortDisconnected(port: SerialPort) {
    if (port === this.port) void this.fail(this.generation, 'Bluetooth desconectado')
  }

  private async readLoop(gen: number) {
    const dec = new TextDecoder()
    let pending = ''
    while (gen === this.generation && this.port?.readable) {
      try {
        this.reader = this.port.readable.getReader()
        for (;;) {
          const { value, done } = await this.reader.read()
          if (done) break
          pending += dec.decode(value, { stream: true })
          let i: number
          while ((i = pending.indexOf('\n')) >= 0) {
            const l = pending.substring(0, i).replace(/\r$/, '')
            pending = pending.substring(i + 1)
            if (l.trim().length > 0) this.onLine(l)
          }
          if (pending.length > 512) pending = pending.slice(-512)
        }
      } catch (e) {
        if (gen === this.generation && !this.closing) {
          await this.fail(gen, `Error de lectura: ${e instanceof Error ? e.message : String(e)}`)
          return
        }
      } finally {
        try { this.reader?.releaseLock() } catch { /* */ }
        this.reader = null
      }
      if (this.closing) return
      // readable terminado sin error: en Bluetooth suele significar enlace perdido
      if (gen === this.generation) { await this.fail(gen, 'Conexión perdida'); return }
    }
  }

  sendMovement(data: string) { this.movement = data; void this.pump() }
  sendPriority(data: string) { this.priority.push(data); void this.pump() }

  private async pump() {
    if (this.pumping) return
    this.pumping = true
    const gen = this.generation
    try {
      while (gen === this.generation && this.writer) {
        let next: string | undefined = this.priority.shift()
        if (next === undefined && this.movement !== null) { next = this.movement; this.movement = null }
        if (next === undefined) break
        await this.writer.write(this.enc.encode(next))
      }
    } catch (e) {
      // Error de comunicacion: se informa y se cierra (no se puede seguir transmitiendo)
      await this.fail(gen, `Error de envío: ${e instanceof Error ? e.message : String(e)}`)
    } finally {
      this.pumping = false
    }
  }

  private async fail(gen: number, message: string) {
    if (gen !== this.generation || this.state.kind !== 'connected') return
    this.onInfo('ERROR', message)
    // Si todavia se puede transmitir, se intenta una parada (S) antes de cerrar (max. 250 ms)
    const w = this.writer
    if (w) {
      try {
        await Promise.race([w.write(this.enc.encode('S')), new Promise((_, rej) => setTimeout(() => rej(new Error('t')), 250))])
        this.onInfo('INFO', 'Parada S enviada tras el error')
      } catch { /* el enlace ya no transmite */ }
    }
    await this.close(true)
    this.setState({ kind: 'error', message })
  }

  /** Espera a que salgan las ordenes prioritarias pendientes (p. ej. la S final). */
  private async drain(maxMs: number) {
    const t0 = Date.now()
    while ((this.priority.length > 0 || this.pumping) && Date.now() - t0 < maxMs) await new Promise((r) => setTimeout(r, 15))
  }

  private async close(lost: boolean) {
    this.closing = true
    if (this.liveTimer) { clearInterval(this.liveTimer); this.liveTimer = null }
    if (!lost) await this.drain(400)
    this.generation++
    const port = this.port
    this.port = null
    this.priority = []; this.movement = null
    try { await this.reader?.cancel() } catch { /* */ }
    try { this.writer?.releaseLock() } catch { /* */ }
    this.writer = null
    try { await port?.close() } catch { /* */ }
  }

  /** Desconexion segura: el controlador ya envio S; se espera a que salga y se cierra. */
  disconnect() {
    if (this.state.kind === 'disconnected') return
    void this.close(false).then(() => {
      this.setState({ kind: 'disconnected' })
      this.onInfo('INFO', 'Desconectado por el usuario')
    })
  }
}
