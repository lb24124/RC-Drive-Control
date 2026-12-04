package com.rcdrive.control.link

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

enum class LogDir { TX, RX, INFO, ERROR }
data class LogEntry(val timeMs: Long, val dir: LogDir, val text: String)

/** Registro de comunicacion (anillo de 300 lineas) para la pantalla de diagnostico. */
class CommLog(private val capacity: Int = 300) {
    private val _entries = MutableStateFlow<List<LogEntry>>(emptyList())
    val entries: StateFlow<List<LogEntry>> = _entries
    @Volatile var paused = false
    private var lastMoveBody: String? = null

    var txCount = 0L; private set
    var rxCount = 0L; private set
    var corruptCount = 0L; private set

    @Synchronized
    fun add(dir: LogDir, text: String) {
        when (dir) {
            LogDir.TX -> txCount++
            LogDir.RX -> rxCount++
            else -> {}
        }
        if (paused) return
        _entries.value = (_entries.value + LogEntry(System.currentTimeMillis(), dir, text)).takeLast(capacity)
    }

    /** Las tramas M repetidas (cada 100 ms) solo se registran cuando cambia su contenido. */
    @Synchronized
    fun addMovement(frame: String) {
        txCount++
        val body = frame.substringBeforeLast(',', frame)
        if (body == lastMoveBody) return
        lastMoveBody = body
        if (!paused) _entries.value = (_entries.value + LogEntry(System.currentTimeMillis(), LogDir.TX, frame)).takeLast(capacity)
    }

    @Synchronized fun corrupt(raw: String) { corruptCount++; add(LogDir.ERROR, "Trama dañada: $raw") }
    @Synchronized fun clear() { _entries.value = emptyList(); lastMoveBody = null }
}
