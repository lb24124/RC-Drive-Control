// Traduccion de android-app/.../sim/SimulatedVehicle.kt
//
// Modelo del vehiculo para el MODO SIMULACION. Reproduce la logica de seguridad de
// firmware_avanzado.ino (y la del original si legacyFirmware = true) sin hardware.
// No modela la electrica real, los retardos escalonados ni la sacudida.
// Todos los datos que produce son SIMULADOS.
import { Checksum, mix, perMotor } from './protocol'

const clamp = (v: number, lo: number, hi: number) => Math.min(hi, Math.max(lo, v))
const toIntOr = (s: string | undefined, d: number) => {
  if (s === undefined || !/^-?\d+$/.test(s)) return d
  return parseInt(s, 10)
}

type Rx = 'FREE' | 'FRAME' | 'RESYNC'

export class SimulatedVehicle {
  // Parametros (mismos nombres que el firmware)
  velMax = 150; velPrueba = 150; distMin = 5; giro = 100
  watchdogMs = 500; telemEvery = 3; sensores = true; legacyFirmware = false

  // Entorno simulado: distancia a obstaculos en cm, null = sin eco
  envFront: number | null = 60
  envRear: number | null = null

  leftPct = 0; rightPct = 0; testMotor = -1; testPct = 0
  braking = false; estop = false; requireNeutral = true
  latchFront = false; latchRear = false; blockFront = false; blockRear = false
  private direction = 0
  private session = false
  private lastFrameMs = 0
  private frameCount = 0
  private seq = 0
  private events: string[] = []
  private nearF = 0; private farF = 0; private noEchoF = 0
  private nearR = 0; private farR = 0; private noEchoR = 0
  private lastSensorMs = 0
  private measureFront = true
  private rx: Rx = 'FREE'
  private buf = ''

  constructor(private emit: (line: string) => void) {}

  reset() {
    this.stopAll(); this.estop = false; this.requireNeutral = true; this.latchFront = false; this.latchRear = false
    this.session = false; this.events = []; this.queue('BOOT')
  }

  motorPct(): number[] {
    if (this.testMotor >= 0) return [0, 1, 2, 3].map((i) => (i === this.testMotor ? this.testPct : 0))
    return perMotor({ left: this.leftPct, right: this.rightPct })
  }

  private stopAll() { this.leftPct = 0; this.rightPct = 0; this.testMotor = -1; this.testPct = 0; this.braking = false; this.direction = 0 }
  private brakeAll() { this.stopAll(); this.braking = true }
  private queue(e: string) { if (this.events.length < 4) this.events.push(e) }
  private safetyStop(e: string) { this.brakeAll(); this.queue(e) }
  private line(body: string) { this.emit(`$${body}*${Checksum.hex(body)}`) }

  receive(data: string, nowMs: number) { for (const ch of data) this.receiveByte(ch, nowMs) }

  private receiveByte(ch: string, nowMs: number) {
    if (!this.legacyFirmware && ch === '<') { this.rx = 'FRAME'; this.buf = ''; return }
    if (this.rx === 'FRAME') {
      if (ch === '>') {
        this.rx = 'FREE'
        const s = this.buf
        const star = s.lastIndexOf('*')
        if (star < 1 || star !== s.length - 3) return
        const csTxt = s.substring(star + 1)
        if (!/^[0-9a-fA-F]{2}$/.test(csTxt)) return
        const body = s.substring(0, star)
        if (Checksum.xor(body) === parseInt(csTxt, 16)) this.frame(body, nowMs)
      } else if (this.buf.length < 39) this.buf += ch
      else this.rx = 'RESYNC'
      return
    }
    const c = ch.toUpperCase()
    if (c === 'S' || c === 'X') { this.lastFrameMs = nowMs; this.legacy(c); return }
    if (this.rx === 'RESYNC') { if (c === '>' || c === '\n') this.rx = 'FREE'; return }
    if (c === '\r' || c === '\n' || c === ' ' || c === 'D') return
    if ('FBLR'.includes(c)) { this.lastFrameMs = nowMs; this.legacy(c); return }
    if (c >= '1' && c <= '8') {
      this.lastFrameMs = nowMs
      if (!this.estop) this.test(c <= '4' ? c.charCodeAt(0) - 49 : c.charCodeAt(0) - 53, c <= '4' ? 1 : -1, 100)
      return
    }
    if (!this.legacyFirmware) this.rx = 'RESYNC'
  }

  private allowed(dir: number): boolean {
    if (this.legacyFirmware) return !(dir > 0 && this.blockFront) && !(dir < 0 && this.blockRear)
    if (dir > 0) {
      if (this.blockFront) { this.latchFront = true; this.queue('BLD'); return false }
      if (this.latchFront) { this.queue('SOL'); return false }
    } else if (dir < 0) {
      if (this.blockRear) { this.latchRear = true; this.queue('BLT'); return false }
      if (this.latchRear) { this.queue('SOL'); return false }
    }
    return true
  }

  private legacy(c: string) {
    if (c === 'S' || c === 'X') {
      if (c === 'S') this.stopAll(); else this.brakeAll()
      this.latchFront = false; this.latchRear = false; this.requireNeutral = false
      return
    }
    if (this.estop) return
    if (c !== 'F') this.latchFront = false
    if (c !== 'B') this.latchRear = false
    const dir = c === 'F' ? 1 : c === 'B' ? -1 : 0
    if (!this.allowed(dir)) { this.stopAll(); return }
    this.braking = false; this.testMotor = -1; this.direction = dir
    const v = 100
    if (c === 'F') { this.leftPct = v; this.rightPct = v }
    else if (c === 'B') { this.leftPct = -v; this.rightPct = -v }
    else if (c === 'L') { this.leftPct = -v; this.rightPct = v }
    else if (c === 'R') { this.leftPct = v; this.rightPct = -v }
  }

  private test(motor: number, dir: number, pct: number) {
    if (motor < 0 || motor > 3 || this.estop) return
    if (dir === 0 || pct <= 0) { if (this.testMotor >= 0) this.stopAll(); return }
    this.stopAll(); this.testMotor = motor; this.testPct = Math.trunc((clamp(dir, -1, 1) * pct * this.velPrueba) / 255)
  }

  private frame(body: string, nowMs: number) {
    const f = body.split(',')
    if (f[0].length !== 1) return
    this.lastFrameMs = nowMs; this.session = true
    switch (f[0]) {
      case 'M':
        if (f.length >= 3) this.move(toIntOr(f[1], 0), toIntOr(f[2], 0), toIntOr(f[3], 0))
        if (f[4] !== undefined && /^\d+$/.test(f[4])) this.seq = parseInt(f[4], 10)
        this.slot(); break
      case 'T':
        if (f.length >= 4) {
          if (this.requireNeutral || this.estop) this.test(0, 0, 0)
          else this.test(toIntOr(f[1], -1), toIntOr(f[2], 0), toIntOr(f[3], 0))
        }
        this.slot(); break
      case 'E': this.estop = true; this.safetyStop('EST'); this.requireNeutral = true; this.slot(); break
      case 'A': if (this.estop) { this.estop = false; this.queue('ARM') } this.stopAll(); this.requireNeutral = true; this.slot(); break
      case 'H': this.slot(); break
      case 'Q': this.line('F,RCDC-SIM,2.0.0,1'); break
      case 'P': if (f.length >= 3) this.param(f[1], toIntOr(f[2], 0)); break
    }
  }

  private param(k: string, v: number) {
    let real: number
    switch (k) {
      case 'VM': real = this.velMax = clamp(v, 0, 255); break
      case 'VP': real = this.velPrueba = clamp(v, 0, 255); break
      case 'DS': real = this.distMin = clamp(v, 2, 60); break
      case 'GI': real = this.giro = clamp(v, 0, 200); break
      case 'WD': real = this.watchdogMs = clamp(v, 200, 3000); break
      case 'TL': real = this.telemEvery = clamp(v, 0, 20); break
      case 'SE': real = v !== 0 ? 1 : 0; this.sensores = real === 1; if (!this.sensores) { this.blockFront = false; this.blockRear = false } break
      case 'RA': real = clamp(v, 1, 255); break
      case 'ES': case 'KI': real = v !== 0 ? 1 : 0; break
      case 'KM': real = clamp(v, 0, 300); break
      case 'DA': case 'DM': real = clamp(v, 0, 255); break
      default: this.line('C,ERR,0'); return
    }
    this.line(`C,${k},${real}`)
  }

  private move(thr: number, steer: number, flags: number) {
    if (this.estop) { this.brakeAll(); return }
    const neutral = thr === 0 && steer === 0 && (flags & 1) === 0
    if (thr <= 0) this.latchFront = false
    if (thr >= 0) this.latchRear = false
    if (neutral) { this.requireNeutral = false; this.stopAll(); return }
    if ((flags & 1) !== 0) { this.brakeAll(); return }
    if (this.requireNeutral) { this.stopAll(); return }
    const dir = clamp(thr, -1, 1)
    if (!this.allowed(dir)) { this.stopAll(); return }
    const s = mix(thr, steer, this.giro)
    this.braking = false; this.testMotor = -1; this.direction = dir
    this.leftPct = Math.trunc((s.left * this.velMax) / 255); this.rightPct = Math.trunc((s.right * this.velMax) / 255)
  }

  private slot() {
    if (this.telemEvery <= 0 || this.legacyFirmware) return
    if (++this.frameCount >= this.telemEvery) {
      this.frameCount = 0
      const e = this.events.shift()
      if (e !== undefined) this.line(`V,${e}`)
      this.telemetry()
    }
  }

  private flags(): number {
    let f = 0
    if (this.blockFront) f |= 1; if (this.blockRear) f |= 2
    if (this.latchFront) f |= 4; if (this.latchRear) f |= 8
    if (this.estop) f |= 16; if (this.requireNeutral) f |= 32
    if (this.testMotor >= 0) f |= 64; if (this.braking) f |= 128
    if (this.noEchoF >= 33) f |= 256; if (this.noEchoR >= 33) f |= 512
    if (!this.sensores) f |= 1024; if (this.session) f |= 2048
    return f
  }

  private telemetry() {
    const df = !this.sensores ? -2 : this.envFront !== null ? Math.trunc(this.envFront) : -1
    const dr = !this.sensores ? -2 : this.envRear !== null ? Math.trunc(this.envRear) : -1
    const m = this.motorPct()
    this.line(`T,${df > 68 ? -1 : df},${dr > 68 ? -1 : dr},${this.flags().toString(16).toUpperCase()},${m[0]},${m[1]},${m[2]},${m[3]},${this.seq}`)
  }

  /** Avanza la simulacion (llamar cada ~10 ms). */
  step(nowMs: number, dtMs: number) {
    // Cinematica simple: la distancia al obstaculo cambia con la marcha (0.6 m/s a 100 %)
    const speed = (((this.leftPct + this.rightPct) / 2) * 0.06 * dtMs) / 100
    if (this.testMotor < 0 && Math.abs(this.leftPct + this.rightPct) > 0) {
      if (this.envFront !== null) this.envFront = Math.max(0.5, this.envFront - speed)
      if (this.envRear !== null) this.envRear = Math.max(0.5, this.envRear + speed)
    }
    // Watchdog (solo firmware avanzado)
    if (!this.legacyFirmware && this.session && nowMs - this.lastFrameMs > this.watchdogMs) {
      this.session = false; this.requireNeutral = true
      if (this.leftPct !== 0 || this.rightPct !== 0 || this.testMotor >= 0) this.safetyStop('WDG'); else this.queue('WDG')
    }
    // Sensores alternados cada 30 ms con 2 confirmaciones
    if (this.sensores && nowMs - this.lastSensorMs >= 30) {
      this.lastSensorMs = nowMs
      this.evalSensor(this.measureFront)
      this.measureFront = !this.measureFront
      if (this.testMotor < 0) {
        const moving = this.leftPct !== 0 || this.rightPct !== 0
        if (this.direction > 0 && this.blockFront && moving) {
          if (!this.legacyFirmware) { this.latchFront = true; this.safetyStop('OBD') } else this.stopAll()
        } else if (this.direction < 0 && this.blockRear && moving) {
          if (!this.legacyFirmware) { this.latchRear = true; this.safetyStop('OBT') } else this.stopAll()
        }
      }
    }
  }

  private evalSensor(front: boolean) {
    const raw = front ? this.envFront : this.envRear
    const di = raw === null ? null : Math.trunc(raw)
    const d = di !== null && di >= 1 && di <= 68 ? di : null
    let near = front ? this.nearF : this.nearR
    let far = front ? this.farF : this.farR
    let noEcho = front ? this.noEchoF : this.noEchoR
    let block = front ? this.blockFront : this.blockRear
    if (d === null) {
      noEcho = Math.min(255, noEcho + 1); near = 0
      if (block && noEcho >= 8 && !this.legacyFirmware) { block = false; far = 0 }
      if (this.legacyFirmware) block = false
    } else {
      noEcho = 0
      if (d < this.distMin) { far = 0; near = Math.min(2, near + 1); if (near >= 2) block = true }
      else {
        near = 0
        if (d >= this.distMin + (this.legacyFirmware ? 0 : 2)) { far = Math.min(2, far + 1); if (far >= 2 || this.legacyFirmware) block = false }
      }
    }
    if (front) { this.nearF = near; this.farF = far; this.noEchoF = noEcho; this.blockFront = block }
    else { this.nearR = near; this.farR = far; this.noEchoR = noEcho; this.blockRear = block }
  }
}
