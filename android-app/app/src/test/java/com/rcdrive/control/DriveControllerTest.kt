package com.rcdrive.control

import com.rcdrive.control.control.DriveController
import com.rcdrive.control.control.InputSource
import com.rcdrive.control.link.CommLog
import com.rcdrive.control.link.LinkState
import com.rcdrive.control.link.VehicleLink
import com.rcdrive.control.protocol.ProtocolMode
import com.rcdrive.control.settings.KeyAction
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class FakeLink : VehicleLink {
    override val state = MutableStateFlow<LinkState>(LinkState.Connected("HC-05", "00:00"))
    override val incomingLines = MutableSharedFlow<String>()
    override val isSimulated = false
    val movement = mutableListOf<String>()
    val priority = mutableListOf<String>()
    val all get() = (movement + priority)
    override fun sendMovement(data: String) { movement += data }
    override fun sendPriority(data: String) { priority += data }
    override fun disconnect() { state.value = LinkState.Disconnected }
}

class DriveControllerTest {
    private var now = 10_000L
    private lateinit var link: FakeLink
    private lateinit var c: DriveController

    @Before fun setUp() {
        link = FakeLink()
        c = DriveController(CommLog()) { now }
        c.link = link
    }

    private fun advance(ms: Long) { repeat((ms / 20).toInt()) { now += 20; c.tick() } }

    @Test fun advancedRequiresNeutralAfterConnect() {
        c.protocol = ProtocolMode.ADVANCED
        c.setSource(InputSource.TOUCH)
        c.onPad(KeyAction.FORWARD, true)          // boton ya pulsado al conectar
        c.onLinkConnected()
        advance(200)
        assertTrue(link.movement.all { it.startsWith("<M,0,0,0,") })
        c.onPad(KeyAction.FORWARD, false)         // suelta
        c.onPad(KeyAction.FORWARD, true)          // nueva orden
        advance(100)
        assertTrue(link.movement.last().startsWith("<M,60,0,0,"))
    }

    @Test fun advancedSendsHeartbeatEvery100ms() {
        c.protocol = ProtocolMode.ADVANCED
        c.setSource(InputSource.KEYBOARD)
        c.onLinkConnected()
        link.movement.clear()
        advance(1000)
        assertTrue(link.movement.size in 9..11)
    }

    @Test fun rateLimitedTo20HzOnFastChanges() {
        c.protocol = ProtocolMode.ADVANCED
        c.setSource(InputSource.TOUCH)
        c.onLinkConnected(); advance(100)
        link.movement.clear()
        for (i in 1..50) { now += 10; c.onPad(KeyAction.FORWARD, i % 2 == 0) }  // 500 ms
        assertTrue("enviadas ${link.movement.size}", link.movement.size <= 11)
    }

    @Test fun releaseStopsVehicle() {
        c.protocol = ProtocolMode.ADVANCED
        c.setSource(InputSource.KEYBOARD)
        c.onLinkConnected(); advance(100)
        c.onKey(KeyAction.FORWARD, true, false); advance(100)
        assertTrue(link.movement.last().startsWith("<M,60,0,0"))
        c.onKey(KeyAction.FORWARD, false, false); advance(60)
        assertTrue(link.movement.last().startsWith("<M,0,0,0"))
    }

    @Test fun emergencyIsLatchedAndNotCancelledByHeldKey() {
        c.protocol = ProtocolMode.ADVANCED
        c.setSource(InputSource.KEYBOARD)
        c.onLinkConnected(); advance(100)
        c.onKey(KeyAction.FORWARD, true, false); advance(100)
        c.onKey(KeyAction.EMERGENCY, true, false)
        assertTrue(link.priority.last().startsWith("X<E*"))
        advance(300)
        assertTrue(link.movement.last().startsWith("<M,0,0,0"))
        assertNotNull("no rearma con la tecla pulsada", c.rearm())
        c.onKey(KeyAction.FORWARD, false, false)
        assertEquals(null, c.rearm())
        assertTrue(link.priority.any { it.startsWith("<A*") })
        c.onKey(KeyAction.FORWARD, true, false); advance(100)
        assertTrue(link.movement.last().startsWith("<M,60,0,0"))
    }

    @Test fun focusLossStopsAndRequiresRelease() {
        c.protocol = ProtocolMode.ADVANCED
        c.setSource(InputSource.KEYBOARD)
        c.onLinkConnected(); advance(100)
        c.onKey(KeyAction.FORWARD, true, false); advance(100)
        c.onFocusLost()
        assertTrue(link.priority.last().startsWith("<M,0,0,0"))
        assertTrue(c.state.value.keys.isEmpty())
        advance(200)
        assertTrue(link.movement.last().startsWith("<M,0,0,0"))
    }

    @Test fun keyRepeatsAreIgnored() {
        c.protocol = ProtocolMode.ADVANCED
        c.setSource(InputSource.KEYBOARD)
        c.onLinkConnected(); advance(100)
        c.onKey(KeyAction.POWER_UP, true, false)
        c.onKey(KeyAction.POWER_UP, true, true)
        c.onKey(KeyAction.POWER_UP, true, true)
        assertEquals(70, c.state.value.powerPct)
    }

    @Test fun legacySendsOnlyOnChangeAndRepeatsStop() {
        c.protocol = ProtocolMode.COMPATIBLE
        c.setSource(InputSource.KEYBOARD)
        c.onLinkConnected(); advance(300)
        link.movement.clear(); link.priority.clear()
        c.onKey(KeyAction.FORWARD, true, false)
        advance(1000)
        assertEquals(listOf("F"), link.movement)       // nunca se repite F
        c.onKey(KeyAction.FORWARD, false, false)
        advance(300)
        assertEquals(3, link.priority.count { it == "S" }) // S se repite 3 veces
    }

    @Test fun legacyMotorTestStopsOnRelease() {
        c.protocol = ProtocolMode.COMPATIBLE
        c.setSource(InputSource.DIAGNOSTIC)
        c.onLinkConnected(); advance(300); link.priority.clear()
        c.startMotorTest(2, -1)
        assertEquals("7", link.priority.last())
        c.stopMotorTest(); advance(300)
        assertEquals(listOf("7", "S", "S", "S"), link.priority)
    }

    @Test fun advancedMotorTestRepeatsFrames() {
        c.protocol = ProtocolMode.ADVANCED
        c.setSource(InputSource.DIAGNOSTIC)
        c.onLinkConnected(); advance(100); link.movement.clear()
        c.startMotorTest(1, 1); advance(500)
        assertTrue(link.movement.count { it.startsWith("<T,1,1,") } >= 4)
        c.stopMotorTest()
        assertTrue(link.priority.last().startsWith("<T,0,0,0"))
    }

    @Test fun nothingSentWhenDisconnected() {
        link.state.value = LinkState.Disconnected
        c.protocol = ProtocolMode.ADVANCED
        c.setSource(InputSource.KEYBOARD)
        c.onKey(KeyAction.FORWARD, true, false); advance(500)
        assertTrue(link.all.isEmpty())
    }

    @Test fun sourceChangeStops() {
        c.protocol = ProtocolMode.ADVANCED
        c.setSource(InputSource.KEYBOARD)
        c.onLinkConnected(); advance(100)
        c.onKey(KeyAction.FORWARD, true, false); advance(100)
        c.setSource(InputSource.TOUCH)
        assertFalse(c.state.value.keys.isNotEmpty())
        advance(200)
        assertTrue(link.movement.last().startsWith("<M,0,0,0"))
    }
}

class DriveControllerLegacyEmergencyTest {
    @Test fun legacyEmergencySendsBrakeAndHoldsIt() {
        var now = 0L
        val link = FakeLink()
        val c = DriveController(CommLog()) { now }
        c.link = link
        c.protocol = ProtocolMode.COMPATIBLE
        c.setSource(InputSource.KEYBOARD)
        c.onLinkConnected(); repeat(20) { now += 20; c.tick() }
        c.onKey(KeyAction.FORWARD, true, false)
        c.emergencyStop()
        repeat(20) { now += 20; c.tick() }
        assertEquals(listOf("X", "X", "X"), link.priority.filter { it == "X" })
        assertTrue(link.priority.takeLastWhile { it != "X" }.isEmpty())   // no se envia S ni F despues
        assertEquals('X', c.state.value.legacyChar)
    }
}
