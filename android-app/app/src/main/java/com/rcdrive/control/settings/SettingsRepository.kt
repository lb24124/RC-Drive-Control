package com.rcdrive.control.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.rcdrive.control.protocol.ProtocolMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "rc_drive_settings")

/** Persistencia de la configuracion con Jetpack DataStore. */
class SettingsRepository(private val context: Context) {
    private object K {
        val driveMode = stringPreferencesKey("drive_mode")
        val protocol = stringPreferencesKey("protocol")
        val bidirectional = booleanPreferencesKey("bidirectional")
        val sens = intPreferencesKey("steer_sens")
        val dead = intPreferencesKey("steer_dead")
        val maxAngle = intPreferencesKey("steer_max_angle")
        val kbStep = intPreferencesKey("kb_step")
        val kbTurn = intPreferencesKey("kb_turn")
        val sounds = booleanPreferencesKey("sounds")
        val vibration = booleanPreferencesKey("vibration")
        val autoReconnect = booleanPreferencesKey("auto_reconnect")
        val theme = stringPreferencesKey("theme")
        val keys = stringPreferencesKey("key_bindings")
        val lastAddr = stringPreferencesKey("last_addr")
        val lastName = stringPreferencesKey("last_name")
        val vm = intPreferencesKey("fw_vm")
        val vp = intPreferencesKey("fw_vp")
        val prog = booleanPreferencesKey("fw_prog")
        val rampMs = intPreferencesKey("fw_ramp_ms")
        val ds = intPreferencesKey("fw_ds")
        val es = booleanPreferencesKey("fw_es")
        val ki = booleanPreferencesKey("fw_ki")
        val km = intPreferencesKey("fw_km")
        val gi = intPreferencesKey("fw_gi")
        val wd = intPreferencesKey("fw_wd")
        val se = booleanPreferencesKey("fw_se")
        val tl = intPreferencesKey("fw_tl")
    }

    val settings: Flow<AppSettings> = context.dataStore.data.map { p ->
        val d = AppSettings()
        AppSettings(
            driveMode = p[K.driveMode]?.let { runCatching { DriveMode.valueOf(it) }.getOrNull() } ?: d.driveMode,
            protocol = p[K.protocol]?.let { runCatching { ProtocolMode.valueOf(it) }.getOrNull() } ?: d.protocol,
            bidirectional = p[K.bidirectional] ?: d.bidirectional,
            steeringSensitivity = p[K.sens] ?: d.steeringSensitivity,
            steeringDeadZone = p[K.dead] ?: d.steeringDeadZone,
            steeringMaxAngle = p[K.maxAngle] ?: d.steeringMaxAngle,
            keyboardPowerStep = p[K.kbStep] ?: d.keyboardPowerStep,
            keyboardTurnPct = p[K.kbTurn] ?: d.keyboardTurnPct,
            sounds = p[K.sounds] ?: d.sounds,
            vibration = p[K.vibration] ?: d.vibration,
            autoReconnect = p[K.autoReconnect] ?: d.autoReconnect,
            theme = p[K.theme]?.let { runCatching { VisualTheme.valueOf(it) }.getOrNull() } ?: d.theme,
            keyBindings = p[K.keys]?.let { decodeKeys(it) } ?: d.keyBindings,
            lastDeviceAddress = p[K.lastAddr],
            lastDeviceName = p[K.lastName],
            fwMaxPower = p[K.vm] ?: d.fwMaxPower,
            fwTestPower = p[K.vp] ?: d.fwTestPower,
            fwProgressive = p[K.prog] ?: d.fwProgressive,
            fwRampMs = p[K.rampMs] ?: d.fwRampMs,
            fwSafetyDistance = p[K.ds] ?: d.fwSafetyDistance,
            fwStaggered = p[K.es] ?: d.fwStaggered,
            fwKick = p[K.ki] ?: d.fwKick,
            fwKickMs = p[K.km] ?: d.fwKickMs,
            fwTurnFactor = p[K.gi] ?: d.fwTurnFactor,
            fwWatchdogMs = p[K.wd] ?: d.fwWatchdogMs,
            fwSensors = p[K.se] ?: d.fwSensors,
            fwTelemetryEvery = p[K.tl] ?: d.fwTelemetryEvery,
        )
    }

    suspend fun save(s: AppSettings) {
        context.dataStore.edit { p ->
            p[K.driveMode] = s.driveMode.name
            p[K.protocol] = s.protocol.name
            p[K.bidirectional] = s.bidirectional
            p[K.sens] = s.steeringSensitivity
            p[K.dead] = s.steeringDeadZone
            p[K.maxAngle] = s.steeringMaxAngle
            p[K.kbStep] = s.keyboardPowerStep
            p[K.kbTurn] = s.keyboardTurnPct
            p[K.sounds] = s.sounds
            p[K.vibration] = s.vibration
            p[K.autoReconnect] = s.autoReconnect
            p[K.theme] = s.theme.name
            p[K.keys] = encodeKeys(s.keyBindings)
            if (s.lastDeviceAddress != null) p[K.lastAddr] = s.lastDeviceAddress else p.remove(K.lastAddr)
            if (s.lastDeviceName != null) p[K.lastName] = s.lastDeviceName else p.remove(K.lastName)
            p[K.vm] = s.fwMaxPower
            p[K.vp] = s.fwTestPower
            p[K.prog] = s.fwProgressive
            p[K.rampMs] = s.fwRampMs
            p[K.ds] = s.fwSafetyDistance
            p[K.es] = s.fwStaggered
            p[K.ki] = s.fwKick
            p[K.km] = s.fwKickMs
            p[K.gi] = s.fwTurnFactor
            p[K.wd] = s.fwWatchdogMs
            p[K.se] = s.fwSensors
            p[K.tl] = s.fwTelemetryEvery
        }
    }

    companion object {
        fun encodeKeys(m: Map<KeyAction, Int>): String = m.entries.joinToString(";") { "${it.key.name}=${it.value}" }
        fun decodeKeys(s: String): Map<KeyAction, Int> {
            val out = DEFAULT_KEYS.toMutableMap()
            s.split(';').forEach { e ->
                val (k, v) = e.split('=').takeIf { it.size == 2 } ?: return@forEach
                val a = runCatching { KeyAction.valueOf(k) }.getOrNull() ?: return@forEach
                v.toIntOrNull()?.let { out[a] = it }
            }
            return out
        }
    }
}
