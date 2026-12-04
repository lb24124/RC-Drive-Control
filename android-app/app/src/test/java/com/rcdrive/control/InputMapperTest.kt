package com.rcdrive.control

import com.rcdrive.control.control.DriveCommand
import com.rcdrive.control.control.Gear
import com.rcdrive.control.control.InputMapper
import com.rcdrive.control.control.SteeringProcessor
import com.rcdrive.control.control.TouchInput
import com.rcdrive.control.settings.KeyAction.BACKWARD
import com.rcdrive.control.settings.KeyAction.BRAKE
import com.rcdrive.control.settings.KeyAction.FORWARD
import com.rcdrive.control.settings.KeyAction.FORWARD_ALT
import com.rcdrive.control.settings.KeyAction.LEFT
import com.rcdrive.control.settings.KeyAction.RIGHT
import com.rcdrive.control.settings.KeyAction.RIGHT_ALT
import org.junit.Assert.assertEquals
import org.junit.Test

class InputMapperTest {
    @Test fun keyboardAdvancedCombinations() {
        assertEquals(DriveCommand(60, 0), InputMapper.keyboardAdvanced(setOf(FORWARD), 60, 100))
        assertEquals(DriveCommand(60, -100), InputMapper.keyboardAdvanced(setOf(FORWARD, LEFT), 60, 100))   // curva
        assertEquals(DriveCommand(-60, 80), InputMapper.keyboardAdvanced(setOf(BACKWARD, RIGHT_ALT), 60, 80))
        assertEquals(DriveCommand(0, 60), InputMapper.keyboardAdvanced(setOf(RIGHT), 60, 100))              // giro en eje
        assertEquals(DriveCommand.NEUTRAL, InputMapper.keyboardAdvanced(setOf(FORWARD, BACKWARD), 60, 100)) // opuestas
        assertEquals(DriveCommand.NEUTRAL, InputMapper.keyboardAdvanced(setOf(LEFT, RIGHT), 60, 100))
        assertEquals(DriveCommand(brake = true), InputMapper.keyboardAdvanced(setOf(FORWARD, BRAKE), 60, 100)) // freno manda
        assertEquals(DriveCommand(60, 0), InputMapper.keyboardAdvanced(setOf(FORWARD, FORWARD_ALT), 60, 100))
    }

    @Test fun keyboardLegacyLastKeyWins() {
        assertEquals('F', InputMapper.keyboardLegacy(listOf(FORWARD)))
        assertEquals('L', InputMapper.keyboardLegacy(listOf(FORWARD, LEFT)))
        assertEquals('F', InputMapper.keyboardLegacy(listOf(LEFT, FORWARD)))
        assertEquals('L', InputMapper.keyboardLegacy(listOf(FORWARD, BACKWARD, LEFT)))
        assertEquals('S', InputMapper.keyboardLegacy(listOf(FORWARD, BACKWARD)))
        assertEquals('X', InputMapper.keyboardLegacy(listOf(FORWARD, BRAKE)))
        assertEquals('S', InputMapper.keyboardLegacy(emptyList()))
    }

    @Test fun touchMapping() {
        assertEquals(DriveCommand.NEUTRAL, InputMapper.touchAdvanced(TouchInput(accel = 0f, steer = 0.8f), 100))
        assertEquals(DriveCommand(50, 40), InputMapper.touchAdvanced(TouchInput(accel = 0.5f, steer = 0.4f), 100))
        assertEquals(DriveCommand(-25, 0), InputMapper.touchAdvanced(TouchInput(accel = 0.5f, gear = Gear.REVERSE), 50))
        assertEquals(DriveCommand(0, -50), InputMapper.touchAdvanced(TouchInput(accel = 0.5f, steer = -1f, gear = Gear.PIVOT), 100))
        assertEquals(DriveCommand(brake = true), InputMapper.touchAdvanced(TouchInput(accel = 1f, brake = true), 100))
        assertEquals('S', InputMapper.touchLegacy(TouchInput(steer = 1f)))
        assertEquals('F', InputMapper.touchLegacy(TouchInput(accel = 1f, steer = 1f)))
        assertEquals('R', InputMapper.touchLegacy(TouchInput(accel = 1f, steer = 0.5f, gear = Gear.PIVOT)))
        assertEquals('X', InputMapper.touchLegacy(TouchInput(accel = 1f, brake = true)))
    }

    @Test fun steeringDeadZoneAndSensitivity() {
        assertEquals(0f, SteeringProcessor.process(5f, 135f, 5, 100), 0.001f)
        assertEquals(1f, SteeringProcessor.process(135f, 135f, 5, 100), 0.001f)
        assertEquals(-0.5f, SteeringProcessor.process(-67.5f, 135f, 0, 100), 0.001f)
        assertEquals(1f, SteeringProcessor.process(90f, 135f, 0, 200), 0.001f)
    }
}
