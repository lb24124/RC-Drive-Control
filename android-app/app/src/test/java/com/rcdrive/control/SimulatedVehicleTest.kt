package com.rcdrive.control

import com.rcdrive.control.protocol.AdvancedEncoder
import com.rcdrive.control.sim.SimulatedVehicle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SimulatedVehicleTest {
    private val out = mutableListOf<String>()
    private val v = SimulatedVehicle { out += it }
    private var t = 0L
    private fun run(ms: Long) { repeat((ms / 10).toInt()) { t += 10; v.step(t, 10) } }
    private fun send(s: String) = v.receive(s, t)

    @Test fun obstacleBrakesAndDoesNotResume() {
        v.envFront = 40.0
        send(AdvancedEncoder.param("DS", 15))   // 5 cm (original) es menor que el recorrido de frenado
        send(AdvancedEncoder.move(0, 0, false, 1))
        repeat(40) { send(AdvancedEncoder.move(100, 0, false, 2)); run(100) }  // avanza hacia el obstaculo
        assertTrue(v.blockFront)
        assertEquals(0, v.leftPct)
        assertTrue(v.latchFront)   // tras frenar, el acelerador mantenido queda enclavado (IN1=IN2=LOW)
        v.envFront = 60.0; run(200)
        send(AdvancedEncoder.move(100, 0, false, 3)); run(50)
        assertEquals("no reanuda con el acelerador mantenido", 0, v.leftPct)
        send(AdvancedEncoder.move(0, 0, false, 4)); send(AdvancedEncoder.move(100, 0, false, 5))
        assertTrue(v.leftPct > 0)
    }

    @Test fun watchdogStops() {
        send(AdvancedEncoder.move(0, 0, false, 1)); send(AdvancedEncoder.move(80, 0, false, 2))
        assertTrue(v.leftPct > 0)
        run(700)
        assertEquals(0, v.leftPct)
        assertTrue(v.requireNeutral)
    }

    @Test fun emergencyLatched() {
        send(AdvancedEncoder.move(0, 0, false, 1)); send(AdvancedEncoder.emergency())
        send(AdvancedEncoder.move(80, 0, false, 2))
        assertEquals(0, v.leftPct)
        send("F"); assertEquals(0, v.leftPct)
        send(AdvancedEncoder.rearm()); send(AdvancedEncoder.move(80, 0, false, 3))
        assertEquals(0, v.leftPct)
        send(AdvancedEncoder.move(0, 0, false, 4)); send(AdvancedEncoder.move(80, 0, false, 5))
        assertTrue(v.leftPct > 0)
    }

    @Test fun lostStartCharDoesNotTriggerMotorTest() {
        send(AdvancedEncoder.move(0, 0, false, 1))
        send(AdvancedEncoder.motorTest(1, 1, 50).drop(1))
        assertEquals(-1, v.testMotor)
    }

    @Test fun telemetryAndConfirmations() {
        send(AdvancedEncoder.param("TL", 1)); send(AdvancedEncoder.param("VM", 200))
        assertTrue(out.any { it.startsWith("\$C,VM,200*") })
        send(AdvancedEncoder.heartbeat())
        assertTrue(out.any { it.startsWith("\$T,") })
    }
}
