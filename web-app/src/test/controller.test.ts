// Port de DriveControllerTest.kt
import { beforeEach, describe, expect, it } from 'vitest'
import { CommLog, DriveController } from '../core/controller'
import { FakeLink } from './fakeLink'

let now = 10_000
let link: FakeLink
let c: DriveController
const advance = (ms: number) => { for (let i = 0; i < ms / 20; i++) { now += 20; c.tick() } }

describe('DriveController', () => {
  beforeEach(() => { now = 10_000; link = new FakeLink(); c = new DriveController(new CommLog(), () => now); c.link = link })

  it('avanzado: exige neutro tras conectar', () => {
    c.protocol = 'ADVANCED'; c.setSource('TOUCH')
    c.onPad('FORWARD', true); c.onLinkConnected(); advance(200)
    expect(link.movement.every((x) => x.startsWith('<M,0,0,0,'))).toBe(true)
    c.onPad('FORWARD', false); c.onPad('FORWARD', true); advance(100)
    expect(link.movement.at(-1)!.startsWith('<M,60,0,0,')).toBe(true)
  })

  it('avanzado: latido cada 100 ms', () => {
    c.protocol = 'ADVANCED'; c.setSource('KEYBOARD'); c.onLinkConnected(); link.movement = []
    advance(1000); expect(link.movement.length).toBeGreaterThanOrEqual(9); expect(link.movement.length).toBeLessThanOrEqual(11)
  })

  it('limite de 20 Hz con cambios rapidos', () => {
    c.protocol = 'ADVANCED'; c.setSource('TOUCH'); c.onLinkConnected(); advance(100); link.movement = []
    for (let i = 1; i <= 50; i++) { now += 10; c.onPad('FORWARD', i % 2 === 0) }
    expect(link.movement.length).toBeLessThanOrEqual(11)
  })

  it('soltar detiene', () => {
    c.protocol = 'ADVANCED'; c.setSource('KEYBOARD'); c.onLinkConnected(); advance(100)
    c.onKey('FORWARD', true, false); advance(100); expect(link.movement.at(-1)!.startsWith('<M,60,0,0')).toBe(true)
    c.onKey('FORWARD', false, false); advance(60); expect(link.movement.at(-1)!.startsWith('<M,0,0,0')).toBe(true)
  })

  it('emergencia enclavada y no anulada por tecla mantenida', () => {
    c.protocol = 'ADVANCED'; c.setSource('KEYBOARD'); c.onLinkConnected(); advance(100)
    c.onKey('FORWARD', true, false); advance(100)
    c.onKey('EMERGENCY', true, false); expect(link.priority.at(-1)!.startsWith('X<E*')).toBe(true)
    advance(300); expect(link.movement.at(-1)!.startsWith('<M,0,0,0')).toBe(true)
    expect(c.rearm()).not.toBeNull()
    c.onKey('FORWARD', false, false); expect(c.rearm()).toBeNull()
    expect(link.priority.some((x) => x.startsWith('<A*'))).toBe(true)
    c.onKey('FORWARD', true, false); advance(100); expect(link.movement.at(-1)!.startsWith('<M,60,0,0')).toBe(true)
  })

  it('perdida de foco detiene y exige soltar', () => {
    c.protocol = 'ADVANCED'; c.setSource('KEYBOARD'); c.onLinkConnected(); advance(100)
    c.onKey('FORWARD', true, false); advance(100); c.onFocusLost()
    expect(link.priority.at(-1)!.startsWith('<M,0,0,0')).toBe(true); expect(c.state.keys).toEqual([])
    advance(200); expect(link.movement.at(-1)!.startsWith('<M,0,0,0')).toBe(true)
  })

  it('repeticiones de tecla ignoradas', () => {
    c.protocol = 'ADVANCED'; c.setSource('KEYBOARD'); c.onLinkConnected(); advance(100)
    c.onKey('POWER_UP', true, false); c.onKey('POWER_UP', true, true); c.onKey('POWER_UP', true, true)
    expect(c.state.powerPct).toBe(70)
  })

  it('compatible: envia solo al cambiar y repite S', () => {
    c.protocol = 'COMPATIBLE'; c.setSource('KEYBOARD'); c.onLinkConnected(); advance(300); link.movement = []; link.priority = []
    c.onKey('FORWARD', true, false); advance(1000); expect(link.movement).toEqual(['F'])
    c.onKey('FORWARD', false, false); advance(300); expect(link.priority.filter((x) => x === 'S').length).toBe(3)
  })

  it('compatible: la prueba de motor se detiene al soltar', () => {
    c.protocol = 'COMPATIBLE'; c.setSource('DIAGNOSTIC'); c.onLinkConnected(); advance(300); link.priority = []
    c.startMotorTest(2, -1); expect(link.priority.at(-1)).toBe('7')
    c.stopMotorTest(); advance(300); expect(link.priority).toEqual(['7', 'S', 'S', 'S'])
  })

  it('avanzado: la prueba de motor repite tramas', () => {
    c.protocol = 'ADVANCED'; c.setSource('DIAGNOSTIC'); c.onLinkConnected(); advance(100); link.movement = []
    c.startMotorTest(1, 1); advance(500)
    expect(link.movement.filter((x) => x.startsWith('<T,1,1,')).length).toBeGreaterThanOrEqual(4)
    c.stopMotorTest(); expect(link.priority.at(-1)!.startsWith('<T,0,0,0')).toBe(true)
  })

  it('no se envia nada si no hay conexion', () => {
    link.state = { kind: 'disconnected' }; c.protocol = 'ADVANCED'; c.setSource('KEYBOARD')
    c.onKey('FORWARD', true, false); advance(500); expect(link.all).toEqual([])
  })

  it('cambiar de modalidad detiene', () => {
    c.protocol = 'ADVANCED'; c.setSource('KEYBOARD'); c.onLinkConnected(); advance(100)
    c.onKey('FORWARD', true, false); advance(100); c.setSource('TOUCH')
    expect(c.state.keys).toEqual([]); advance(200); expect(link.movement.at(-1)!.startsWith('<M,0,0,0')).toBe(true)
  })

  it('compatible: emergencia envia X y lo mantiene', () => {
    now = 0; c.protocol = 'COMPATIBLE'; c.setSource('KEYBOARD'); c.onLinkConnected(); advance(400)
    c.onKey('FORWARD', true, false); c.emergencyStop(); advance(400)
    expect(link.priority.filter((x) => x === 'X')).toEqual(['X', 'X', 'X'])
    const lastX = link.priority.lastIndexOf('X'); expect(link.priority.slice(lastX + 1)).toEqual([])
    expect(c.state.legacyChar).toBe('X')
  })

  it('al perder el enlace no se reanuda al reconectar con la tecla pulsada', () => {
    c.protocol = 'COMPATIBLE'; c.setSource('KEYBOARD'); c.onLinkConnected(); advance(300)
    c.onKey('FORWARD', true, false); advance(100)
    c.onLinkLost(); link.movement = []; link.priority = []
    c.onLinkConnected(); advance(500)
    expect(link.movement.includes('F')).toBe(false)
  })
})
