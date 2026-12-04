package com.rcdrive.control

import com.rcdrive.control.control.DriveCommand
import com.rcdrive.control.control.DriveController
import com.rcdrive.control.control.InputMapper
import com.rcdrive.control.control.InputSource
import com.rcdrive.control.link.CommLog
import com.rcdrive.control.protocol.ProtocolMode
import com.rcdrive.control.settings.KeyAction
import com.rcdrive.control.settings.KeyAction.BACKWARD
import com.rcdrive.control.settings.KeyAction.BRAKE
import com.rcdrive.control.settings.KeyAction.FORWARD
import com.rcdrive.control.settings.KeyAction.FORWARD_ALT
import com.rcdrive.control.settings.KeyAction.LEFT
import com.rcdrive.control.settings.KeyAction.RIGHT
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Cruceta tactil y teclado con el firmware de comandos de una letra (protocolo Compatible). */
class DpadTest {
    private var now = 10_000L
    private lateinit var link: FakeLink
    private lateinit var c: DriveController

    @Before fun setUp() {
        link = FakeLink()
        c = DriveController(CommLog()) { now }
        c.link = link
        c.protocol = ProtocolMode.COMPATIBLE
        c.setSource(InputSource.TOUCH)
        c.onLinkConnected(); advance(300)
        link.movement.clear(); link.priority.clear()
    }

    private fun advance(ms: Long) { repeat((ms / 20).toInt()) { now += 20; c.tick() } }
    private fun sent() = (link.movement + link.priority)
    private fun press(a: KeyAction) { c.onPad(a, true); advance(200) }
    private fun release(a: KeyAction) { c.onPad(a, false); advance(200) }

    @Test fun eachButtonSendsItsCommandAndReleaseSendsS() {
        for ((a, ch) in listOf(FORWARD to "F", BACKWARD to "B", LEFT to "L", RIGHT to "R")) {
            link.movement.clear(); link.priority.clear()
            press(a)
            assertEquals("$a envia $ch una sola vez", listOf(ch), link.movement)
            release(a)
            assertEquals("al soltar $a se envia S", listOf("S", "S", "S"), link.priority)
        }
    }

    @Test fun brakeSendsXWithPriorityAndRequiresNewPress() {
        press(FORWARD)
        press(BRAKE)
        assertEquals("X", link.priority.first())
        assertEquals('X', c.state.value.legacyChar)
        release(BRAKE)                         // F sigue pulsado: NO debe reanudar
        assertEquals('S', c.state.value.legacyChar)
        assertEquals(listOf("F"), link.movement)
        release(FORWARD); link.movement.clear()
        press(FORWARD)                         // nueva pulsacion: vuelve a mover
        assertEquals(listOf("F"), link.movement)
    }

    @Test fun brakeWinsEvenDuringConflict() {
        press(FORWARD); press(LEFT)            // conflicto -> S
        press(BRAKE)
        assertEquals('X', c.state.value.legacyChar)
    }

    @Test fun twoDirectionsStopAndRequireReleasingAll() {
        press(FORWARD)
        press(LEFT)
        assertEquals('S', c.state.value.legacyChar)
        release(LEFT)                          // F sigue pulsado: no reanuda solo
        assertEquals('S', c.state.value.legacyChar)
        assertEquals(listOf("F"), link.movement)
        release(FORWARD); press(LEFT)
        assertEquals(listOf("F", "L"), link.movement)
    }

    @Test fun heldButtonDoesNotRepeatCommand() {
        press(RIGHT); advance(3000)
        assertEquals(listOf("R"), link.movement)
    }

    @Test fun keyboardUsesSameLogic() {
        c.setSource(InputSource.KEYBOARD); advance(300)
        link.movement.clear(); link.priority.clear()
        c.onKey(LEFT, true, false); advance(100)
        c.onKey(LEFT, true, true); advance(100)          // repeticion automatica ignorada
        assertEquals(listOf("L"), link.movement)
        c.onKey(LEFT, false, false); advance(200)
        assertTrue(link.priority.all { it == "S" } && link.priority.isNotEmpty())
        c.onKey(BRAKE, true, false); advance(100)          // Espacio
        assertEquals('X', c.state.value.legacyChar)
        c.onKey(BRAKE, false, false); advance(200)
        c.onKey(KeyAction.EMERGENCY, true, false)          // Esc
        assertEquals("X", link.priority.last())
    }

    @Test fun focusLossWhileHoldingStops() {
        press(FORWARD)
        c.onFocusLost(); advance(200)
        assertEquals("S", link.priority.last())
        assertTrue(c.state.value.keys.isEmpty())
    }

    @Test fun mapperTable() {
        assertEquals('F', InputMapper.dpadLegacy(setOf(FORWARD)))
        assertEquals('F', InputMapper.dpadLegacy(setOf(FORWARD, FORWARD_ALT)))   // W + flecha = misma direccion
        assertEquals('B', InputMapper.dpadLegacy(setOf(BACKWARD)))
        assertEquals('L', InputMapper.dpadLegacy(setOf(LEFT)))
        assertEquals('R', InputMapper.dpadLegacy(setOf(RIGHT)))
        assertEquals('S', InputMapper.dpadLegacy(setOf(FORWARD, LEFT)))
        assertEquals('S', InputMapper.dpadLegacy(emptySet()))
        assertEquals('X', InputMapper.dpadLegacy(setOf(FORWARD, BRAKE)))
        assertEquals(DriveCommand(0, -60), InputMapper.dpadAdvanced(setOf(LEFT), 60))   // giro sobre el eje
        assertEquals(DriveCommand(0, 60), InputMapper.dpadAdvanced(setOf(RIGHT), 60))
        assertEquals(DriveCommand(-60, 0), InputMapper.dpadAdvanced(setOf(BACKWARD), 60))
        assertEquals(DriveCommand.NEUTRAL, InputMapper.dpadAdvanced(setOf(FORWARD, RIGHT), 60))
    }
}
