package com.rcdrive.control

import com.rcdrive.control.protocol.AdvancedEncoder
import com.rcdrive.control.protocol.Checksum
import com.rcdrive.control.protocol.DifferentialMixer
import com.rcdrive.control.protocol.IncomingMessage
import com.rcdrive.control.protocol.IncomingParser
import com.rcdrive.control.protocol.LegacyCommands
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProtocolTest {
    @Test fun checksumXor() {
        assertEquals(0x4D xor 0x2C xor 0x30 xor 0x2C xor 0x30, Checksum.xor("M,0,0"))
        assertEquals("<H*48>", AdvancedEncoder.heartbeat())
    }

    @Test fun moveFrameIsClampedAndValid() {
        val f = AdvancedEncoder.move(150, -300, true, 300)
        assertTrue(f.startsWith("<M,100,-100,1,44*"))
        val body = f.substring(1, f.indexOf('*'))
        assertEquals(Checksum.hex(body), f.substring(f.indexOf('*') + 1, f.length - 1))
    }

    @Test fun framesNeverContainLegacyMotorDigitsOutsideFrame() {
        // El tipo de trama nunca es un comando de una letra (salvo paradas)
        listOf(AdvancedEncoder.move(50, 20, false, 1), AdvancedEncoder.motorTest(1, 1, 50), AdvancedEncoder.param("VM", 120),
            AdvancedEncoder.query(), AdvancedEncoder.rearm(), AdvancedEncoder.heartbeat()).forEach {
            assertTrue(it[1] !in "FBLRD12345678")
        }
    }

    @Test fun legacyMotorTestChars() {
        assertEquals('1', LegacyCommands.motorTest(0, 1))
        assertEquals('4', LegacyCommands.motorTest(3, 1))
        assertEquals('5', LegacyCommands.motorTest(0, -1))
        assertEquals('8', LegacyCommands.motorTest(3, -1))
    }

    private fun line(body: String) = "$$body*${Checksum.hex(body)}"

    @Test fun parseTelemetry() {
        val m = IncomingParser.parse(line("T,23,-1,805,59,59,-59,-59,17"), 1000)
        val t = (m as IncomingMessage.TelemetryMsg).telemetry
        assertEquals(23, t.distFront)
        assertEquals(null, t.distRear)
        assertTrue(t.blockFront && t.latchFront && t.appSession)
        assertEquals(listOf(59, 59, -59, -59), t.motorPct)
        assertEquals(17, t.seq)
    }

    @Test fun parseSensorsDisabled() {
        val t = (IncomingParser.parse(line("T,-2,-2,400,0,0,0,0,0"), 0) as IncomingMessage.TelemetryMsg).telemetry
        assertTrue(t.sensorsDisabled)
    }

    @Test fun rejectCorruptLines() {
        assertTrue(IncomingParser.parse("\$T,23,-1,5,0,0,0,0,1*00", 0) is IncomingMessage.Corrupt)
        assertTrue(IncomingParser.parse("\$T,23", 0) is IncomingMessage.Corrupt)
        assertTrue(IncomingParser.parse("Bloqueado adelante", 0) is IncomingMessage.Text)
    }

    @Test fun parseEventsAndConfirmations() {
        assertEquals("OBD", (IncomingParser.parse(line("V,OBD"), 0) as IncomingMessage.Event).code)
        val c = IncomingParser.parse(line("C,VM,120"), 0) as IncomingMessage.ParamConfirm
        assertEquals("VM" to 120, c.key to c.value)
    }

    @Test fun mixerMatchesFirmware() {
        assertEquals(DifferentialMixer.Sides(100, 100), DifferentialMixer.mix(100, 0))
        assertEquals(DifferentialMixer.Sides(-60, -60), DifferentialMixer.mix(-60, 0))
        assertEquals(DifferentialMixer.Sides(100, 50), DifferentialMixer.mix(100, 50))      // curva derecha
        assertEquals(DifferentialMixer.Sides(0, 80), DifferentialMixer.mix(80, -100))       // izquierda maxima
        // atras con volante a la izquierda: como un auto, la trompa gira a la derecha (lado der. exterior)
        assertEquals(DifferentialMixer.Sides(0, -80), DifferentialMixer.mix(-80, -100))
        assertEquals(DifferentialMixer.Sides(70, -70), DifferentialMixer.mix(0, 70))        // giro en eje
        assertEquals(DifferentialMixer.Sides(100, -100), DifferentialMixer.mix(100, 100, 200)) // factor 200 %
        assertEquals(listOf(50, 50, 100, 100), DifferentialMixer.perMotor(DifferentialMixer.mix(100, 50)))
    }
}
