// Port de SimulatedVehicleTest.kt
import { beforeEach, describe, expect, it } from 'vitest'
import { AdvancedEncoder } from '../core/protocol'
import { SimulatedVehicle } from '../core/simVehicle'

let out: string[]; let v: SimulatedVehicle; let t = 0
const run = (ms: number) => { for (let i = 0; i < ms / 10; i++) { t += 10; v.step(t, 10) } }
const send = (s: string) => v.receive(s, t)

describe('vehiculo simulado (firmware avanzado)', () => {
  beforeEach(() => { out = []; t = 0; v = new SimulatedVehicle((l) => out.push(l)) })

  it('obstaculo: frena y no reanuda solo', () => {
    v.envFront = 40
    send(AdvancedEncoder.param('DS', 15)); send(AdvancedEncoder.move(0, 0, false, 1))
    for (let i = 0; i < 40; i++) { send(AdvancedEncoder.move(100, 0, false, 2)); run(100) }
    expect(v.blockFront).toBe(true); expect(v.leftPct).toBe(0); expect(v.latchFront).toBe(true)
    v.envFront = 60; run(200)
    send(AdvancedEncoder.move(100, 0, false, 3)); run(50); expect(v.leftPct).toBe(0)
    send(AdvancedEncoder.move(0, 0, false, 4)); send(AdvancedEncoder.move(100, 0, false, 5)); expect(v.leftPct).toBeGreaterThan(0)
  })
  it('watchdog detiene', () => {
    send(AdvancedEncoder.move(0, 0, false, 1)); send(AdvancedEncoder.move(80, 0, false, 2)); expect(v.leftPct).toBeGreaterThan(0)
    run(700); expect(v.leftPct).toBe(0); expect(v.requireNeutral).toBe(true)
  })
  it('emergencia enclavada', () => {
    send(AdvancedEncoder.move(0, 0, false, 1)); send(AdvancedEncoder.emergency()); send(AdvancedEncoder.move(80, 0, false, 2))
    expect(v.leftPct).toBe(0); send('F'); expect(v.leftPct).toBe(0)
    send(AdvancedEncoder.rearm()); send(AdvancedEncoder.move(80, 0, false, 3)); expect(v.leftPct).toBe(0)
    send(AdvancedEncoder.move(0, 0, false, 4)); send(AdvancedEncoder.move(80, 0, false, 5)); expect(v.leftPct).toBeGreaterThan(0)
  })
  it('perder el caracter inicial no dispara una prueba de motor', () => {
    send(AdvancedEncoder.move(0, 0, false, 1)); send(AdvancedEncoder.motorTest(1, 1, 50).slice(1)); expect(v.testMotor).toBe(-1)
  })
  it('telemetria y confirmaciones', () => {
    send(AdvancedEncoder.param('TL', 1)); send(AdvancedEncoder.param('VM', 200))
    expect(out.some((x) => x.startsWith('$C,VM,200*'))).toBe(true)
    send(AdvancedEncoder.heartbeat()); expect(out.some((x) => x.startsWith('$T,'))).toBe(true)
  })
})

describe('vehiculo simulado (firmware original)', () => {
  beforeEach(() => { out = []; t = 0; v = new SimulatedVehicle((l) => out.push(l)); v.legacyFirmware = true })
  it('F/B/L/R/S/X como el original y sin watchdog', () => {
    send('F'); expect(v.leftPct).toBeGreaterThan(0); expect(v.rightPct).toBeGreaterThan(0)
    run(3000); expect(v.leftPct).toBeGreaterThan(0) // el original NO se detiene si se pierde la conexion
    send('L'); expect(v.leftPct).toBeLessThan(0); expect(v.rightPct).toBeGreaterThan(0)
    send('R'); expect(v.leftPct).toBeGreaterThan(0); expect(v.rightPct).toBeLessThan(0)
    send('S'); expect(v.leftPct).toBe(0)
    send('B'); expect(v.leftPct).toBeLessThan(0)
    send('X'); expect(v.leftPct).toBe(0)
  })
})
