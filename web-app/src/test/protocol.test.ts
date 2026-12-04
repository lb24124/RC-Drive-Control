// Port de ProtocolTest.kt
import { describe, expect, it } from 'vitest'
import { AdvancedEncoder, Checksum, LegacyCommands, mix, parseIncoming, perMotor, Tel } from '../core/protocol'

const line = (body: string) => `$${body}*${Checksum.hex(body)}`

describe('protocolo', () => {
  it('checksum XOR', () => {
    expect(Checksum.xor('M,0,0')).toBe(0x4d ^ 0x2c ^ 0x30 ^ 0x2c ^ 0x30)
    expect(AdvancedEncoder.heartbeat()).toBe('<H*48>')
  })
  it('trama de movimiento acotada y valida', () => {
    const f = AdvancedEncoder.move(150, -300, true, 300)
    expect(f.startsWith('<M,100,-100,1,44*')).toBe(true)
    const body = f.substring(1, f.indexOf('*'))
    expect(f.substring(f.indexOf('*') + 1, f.length - 1)).toBe(Checksum.hex(body))
  })
  it('las tramas nunca empiezan con un comando de una letra', () => {
    for (const f of [AdvancedEncoder.move(50, 20, false, 1), AdvancedEncoder.motorTest(1, 1, 50), AdvancedEncoder.param('VM', 120),
      AdvancedEncoder.query(), AdvancedEncoder.rearm(), AdvancedEncoder.heartbeat()]) expect('FBLRD12345678'.includes(f[1])).toBe(false)
  })
  it('caracteres de prueba de motor del firmware original', () => {
    expect(LegacyCommands.motorTest(0, 1)).toBe('1'); expect(LegacyCommands.motorTest(3, 1)).toBe('4')
    expect(LegacyCommands.motorTest(0, -1)).toBe('5'); expect(LegacyCommands.motorTest(3, -1)).toBe('8')
  })
  it('telemetria', () => {
    const m = parseIncoming(line('T,23,-1,805,59,59,-59,-59,17'), 1000)
    if (m.kind !== 'telemetry') throw new Error(m.kind)
    const t = m.telemetry
    expect(t.distFront).toBe(23); expect(t.distRear).toBeNull()
    expect(Tel.blockFront(t) && Tel.latchFront(t) && Tel.appSession(t)).toBe(true)
    expect(t.motorPct).toEqual([59, 59, -59, -59]); expect(t.seq).toBe(17)
  })
  it('sensores desactivados', () => {
    const m = parseIncoming(line('T,-2,-2,400,0,0,0,0,0'), 0)
    expect(m.kind === 'telemetry' && m.telemetry.sensorsDisabled).toBe(true)
  })
  it('rechaza lineas dañadas', () => {
    expect(parseIncoming('$T,23,-1,5,0,0,0,0,1*00', 0).kind).toBe('corrupt')
    expect(parseIncoming('$T,23', 0).kind).toBe('corrupt')
    expect(parseIncoming('Bloqueado adelante', 0).kind).toBe('text')
  })
  it('eventos y confirmaciones', () => {
    const e = parseIncoming(line('V,OBD'), 0); expect(e.kind === 'event' && e.code).toBe('OBD')
    const c = parseIncoming(line('C,VM,120'), 0); expect(c.kind === 'param' && [c.key, c.value]).toEqual(['VM', 120])
  })
  it('mezcla igual a la del firmware', () => {
    expect(mix(100, 0)).toEqual({ left: 100, right: 100 })
    expect(mix(-60, 0)).toEqual({ left: -60, right: -60 })
    expect(mix(100, 50)).toEqual({ left: 100, right: 50 })
    expect(mix(80, -100)).toEqual({ left: 0, right: 80 })
    expect(mix(-80, -100)).toEqual({ left: -0, right: -80 })
    expect(mix(0, 70)).toEqual({ left: 70, right: -70 })
    expect(mix(100, 100, 200)).toEqual({ left: 100, right: -100 })
    expect(perMotor(mix(100, 50))).toEqual([50, 50, 100, 100])
  })
})
