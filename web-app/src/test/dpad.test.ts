// Port de DpadTest.kt: cruceta y teclado con el firmware original (protocolo Compatible)
import { beforeEach, describe, expect, it } from 'vitest'
import { CommLog, DriveController, InputMapper, NEUTRAL } from '../core/controller'
import type { KeyAction } from '../core/settings'
import { FakeLink } from './fakeLink'

let now = 10_000
let link: FakeLink
let c: DriveController
const advance = (ms: number) => { for (let i = 0; i < ms / 20; i++) { now += 20; c.tick() } }
const press = (a: KeyAction) => { c.onPad(a, true); advance(200) }
const release = (a: KeyAction) => { c.onPad(a, false); advance(200) }
const S = (...k: KeyAction[]) => new Set<KeyAction>(k)

describe('cruceta (Compatible)', () => {
  beforeEach(() => {
    now = 10_000; link = new FakeLink(); c = new DriveController(new CommLog(), () => now)
    c.link = link; c.protocol = 'COMPATIBLE'; c.setSource('TOUCH')
    c.onLinkConnected(); advance(300); link.movement = []; link.priority = []
  })

  it('cada boton envia su letra una vez y al soltar se envia S', () => {
    for (const [a, ch] of [['FORWARD', 'F'], ['BACKWARD', 'B'], ['LEFT', 'L'], ['RIGHT', 'R']] as [KeyAction, string][]) {
      link.movement = []; link.priority = []
      press(a); expect(link.movement).toEqual([ch])
      release(a); expect(link.priority).toEqual(['S', 'S', 'S'])
    }
  })

  it('FRENAR envia X con prioridad y exige nueva pulsacion', () => {
    press('FORWARD'); press('BRAKE')
    expect(link.priority[0]).toBe('X'); expect(c.state.legacyChar).toBe('X')
    release('BRAKE'); expect(c.state.legacyChar).toBe('S'); expect(link.movement).toEqual(['F'])
    release('FORWARD'); link.movement = []
    press('FORWARD'); expect(link.movement).toEqual(['F'])
  })

  it('el freno gana aun con conflicto', () => {
    press('FORWARD'); press('LEFT'); press('BRAKE'); expect(c.state.legacyChar).toBe('X')
  })

  it('dos direcciones = parada y hay que soltar todo', () => {
    press('FORWARD'); press('LEFT'); expect(c.state.legacyChar).toBe('S')
    release('LEFT'); expect(c.state.legacyChar).toBe('S'); expect(link.movement).toEqual(['F'])
    release('FORWARD'); press('LEFT'); expect(link.movement).toEqual(['F', 'L'])
  })

  it('mantener pulsado no repite el comando', () => { press('RIGHT'); advance(3000); expect(link.movement).toEqual(['R']) })

  it('el teclado usa la misma logica (W/S/A/D, Espacio, Esc)', () => {
    c.setSource('KEYBOARD'); advance(300); link.movement = []; link.priority = []
    c.onKey('LEFT', true, false); advance(100); c.onKey('LEFT', true, true); advance(100)
    expect(link.movement).toEqual(['L'])
    c.onKey('LEFT', false, false); advance(200)
    expect(link.priority.length > 0 && link.priority.every((x) => x === 'S')).toBe(true)
    c.onKey('BRAKE', true, false); advance(100); expect(c.state.legacyChar).toBe('X')
    c.onKey('BRAKE', false, false); advance(200)
    c.onKey('EMERGENCY', true, false); expect(link.priority.at(-1)).toBe('X')
  })

  it('perder el foco con un boton pulsado detiene', () => {
    press('FORWARD'); c.onFocusLost(); advance(200)
    expect(link.priority.at(-1)).toBe('S'); expect(c.state.keys).toEqual([])
  })

  it('tabla de la cruceta', () => {
    expect(InputMapper.dpadLegacy(S('FORWARD'))).toBe('F')
    expect(InputMapper.dpadLegacy(S('FORWARD', 'FORWARD_ALT'))).toBe('F')
    expect(InputMapper.dpadLegacy(S('BACKWARD'))).toBe('B')
    expect(InputMapper.dpadLegacy(S('LEFT'))).toBe('L')
    expect(InputMapper.dpadLegacy(S('RIGHT'))).toBe('R')
    expect(InputMapper.dpadLegacy(S('FORWARD', 'LEFT'))).toBe('S')
    expect(InputMapper.dpadLegacy(S())).toBe('S')
    expect(InputMapper.dpadLegacy(S('FORWARD', 'BRAKE'))).toBe('X')
    expect(InputMapper.dpadAdvanced(S('LEFT'), 60)).toEqual({ throttle: 0, steer: -60, brake: false })
    expect(InputMapper.dpadAdvanced(S('RIGHT'), 60)).toEqual({ throttle: 0, steer: 60, brake: false })
    expect(InputMapper.dpadAdvanced(S('BACKWARD'), 60)).toEqual({ throttle: -60, steer: 0, brake: false })
    expect(InputMapper.dpadAdvanced(S('FORWARD', 'RIGHT'), 60)).toEqual(NEUTRAL)
  })
})
