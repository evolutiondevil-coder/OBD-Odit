package com.odit.obd.ui

import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.odit.obd.bt.TransportException
import com.odit.obd.elm.ElmTimeoutException
import com.odit.obd.obd.LiveReader
import com.odit.obd.obd.ObdSession
import com.odit.obd.obd.PidDef
import com.odit.obd.obd.Pids
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale

class LivePoint(val timeMs: Long, val value: Double)

/** One live value with its recent past. Changed and read on the main thread only. */
class LiveSeries(val def: PidDef) {
    var value by mutableStateOf<Double?>(null)
        private set

    /** The car gave no answer for this value last time. */
    var missing by mutableStateOf(false)
        private set
    var min by mutableStateOf<Double?>(null)
        private set
    var max by mutableStateOf<Double?>(null)
        private set

    /** Grows with every point: a chart that reads it is drawn again. */
    var version by mutableIntStateOf(0)
        private set

    private val past = ArrayDeque<LivePoint>()
    val points: List<LivePoint> get() = past

    fun add(timeMs: Long, v: Double?) {
        missing = v == null
        if (v == null) return
        value = v
        min = minOf(min ?: v, v)
        max = maxOf(max ?: v, v)
        past.addLast(LivePoint(timeMs, v))
        while (past.isNotEmpty() && timeMs - past.first().timeMs > KEEP_MS) past.removeFirst()
        version++
    }

    fun resetRange() {
        min = value
        max = value
    }

    /** "1 234", "88", "3,50" — Bulgarian decimal comma, thousands kept together. */
    fun number(v: Double? = value): String = v?.let { def.number(it) } ?: "—"

    companion object {
        const val KEEP_MS = 5 * 60_000L
    }
}

/** A running recording: one row per round of reading, for a table (CSV). */
class LiveRecording(val columns: List<PidDef>, val startedMs: Long) {
    private val rows = StringBuilder()
    var count by mutableIntStateOf(0)
        private set
    var lengthMs by mutableLongStateOf(0L)
        private set

    fun add(timeMs: Long, values: Map<Int, Double?>) {
        lengthMs = timeMs - startedMs
        rows.append(num(lengthMs / 1000.0, 2))
        for (c in columns) rows.append(';').append(values[c.pid]?.let { num(it, c.decimals.coerceAtLeast(1)) }.orEmpty())
        rows.append("\r\n")
        count++
    }

    /** Semicolons, decimal commas and a byte order mark: opens as a table in a Bulgarian Excel. */
    fun csv(): String = "\uFEFF" + (listOf("Време (с)") + columns.map { d -> d.name + if (d.unit.isBlank()) "" else " (${d.unit})" })
        .joinToString(";") + "\r\n" + rows

    private fun num(v: Double, decimals: Int) = String.format(Locale("bg"), "%.${decimals}f", v).replace("\u00A0", "")
}

/** Live data: which values are shown, the reading loop, their past and the recording. */
class LiveData(
    private val prefs: SharedPreferences,
    private val scope: CoroutineScope,
    /** True while another operation uses the adapter: the loop waits. */
    private val adapterTaken: () -> Boolean,
    private val onLost: (Throwable) -> Unit,
    private val clock: () -> Long,
) {
    var loading by mutableStateOf(false)
        private set
    var supported by mutableStateOf<List<PidDef>>(emptyList())
        private set
    var pinned by mutableStateOf<List<Int>>(emptyList())
        private set
    var error by mutableStateOf<String?>(null)
        private set

    /** The car stopped answering (ignition off): the loop only asks now and then whether it is back. */
    var silent by mutableStateOf(false)
        private set

    /** Values read per second, over the last few seconds. */
    var rate by mutableStateOf<Double?>(null)
        private set
    var recording by mutableStateOf<LiveRecording?>(null)
        private set

    /** The value shown large on its own screen. */
    var focus by mutableStateOf<Int?>(null)

    private val series = LinkedHashMap<Int, LiveSeries>()
    private var job: Job? = null

    fun seriesOf(def: PidDef): LiveSeries = series.getOrPut(def.pid) { LiveSeries(def) }

    val running: Boolean get() = job?.isActive == true

    fun start(s: ObdSession) {
        if (running) return
        job = scope.launch {
            try {
                if (supported.isEmpty() && !load(s)) return@launch
                read(s)
            } catch (e: CancellationException) {
                throw e
            } catch (e: TransportException) {
                onLost(e)
            }
        }
    }

    private suspend fun load(s: ObdSession): Boolean {
        loading = true
        error = null
        try {
            while (adapterTaken()) delay(200)
            val defs = s.supportedPids(1).filter { !Pids.isSupportMask(it) }.mapNotNull { Pids.all[it] }
            val saved = prefs.getString("pinned", null)?.split(',')?.mapNotNull { it.toIntOrNull(16) }
                ?.filter { p -> defs.any { it.pid == p } }
            supported = defs
            pinned = saved?.takeIf { it.isNotEmpty() } ?: Pids.defaultPinned.filter { p -> defs.any { it.pid == p } }.take(8)
            if (defs.isEmpty()) error = "Автомобилът не съобщава поддържани параметри."
            return defs.isNotEmpty()
        } catch (e: CancellationException) {
            throw e
        } catch (e: TransportException) {
            throw e
        } catch (e: Exception) {
            error = e.message
            return false
        } finally {
            loading = false
        }
    }

    private suspend fun read(s: ObdSession) {
        val reader = LiveReader(s)
        val times = ArrayDeque<Long>()
        while (scope.isActive) {
            val pins = pinned
            if (pins.isEmpty() || adapterTaken()) {
                rate = null
                delay(300)
                continue
            }
            val round = HashMap<Int, Double?>()
            var answers = true
            try {
                answers = reader.read(pins) { pid, data ->
                    val def = Pids.all[pid] ?: return@read
                    val v = data?.let { def.decode(it) }
                    round[pid] = v
                    val now = clock()
                    seriesOf(def).add(now, v)
                    if (v != null) times.addLast(now)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: TransportException) {
                throw e
            } catch (_: ElmTimeoutException) {
                answers = reader.awake()
            } catch (_: Exception) {
                // A single failed read is not fatal; keep polling.
            }
            val now = clock()
            if (!answers) {
                for (pid in pins) Pids.all[pid]?.let { seriesOf(it).add(now, null) }
                times.clear()
                waitForCar(s, reader)
                continue
            }
            while (times.isNotEmpty() && now - times.first() > RATE_MS) times.removeFirst()
            rate = if (times.size > 1) times.size * 1000.0 / (now - times.first()).coerceAtLeast(200) else null
            recording?.add(now, round)
            // Nothing answers (ignition off): do not hammer the car.
            delay(if (round.values.any { it != null }) 20 else 700)
        }
    }

    /** The car is silent: one short question now and then until it answers, then the values go on by themselves. */
    private suspend fun waitForCar(s: ObdSession, reader: LiveReader) {
        rate = null
        silent = true
        s.note("данни на живо: колата не отговаря (изключен контакт?) — чакам я")
        try {
            do {
                delay(SILENT_POLL_MS)
                while (adapterTaken()) delay(300)
            } while (!reader.awake())
            s.note("данни на живо: колата отговаря отново")
        } finally {
            silent = false
        }
    }

    fun stop() {
        job?.cancel()
        job = null
        rate = null
    }

    fun reset() {
        stop()
        recording = null
        supported = emptyList()
        pinned = emptyList()
        series.clear()
        error = null
        loading = false
        focus = null
    }

    fun togglePin(pid: Int) {
        pinned = if (pid in pinned) pinned - pid else pinned + pid
        prefs.edit().putString("pinned", pinned.joinToString(",") { "%02X".format(it) }).apply()
    }

    fun startRecording() {
        recording = LiveRecording(pinned.mapNotNull { Pids.all[it] }, clock())
    }

    /** Ends the recording and returns it, or null when nothing was recorded. */
    fun stopRecording(): LiveRecording? = recording.also { recording = null }?.takeIf { it.count > 0 }

    private companion object {
        const val RATE_MS = 4_000L
        const val SILENT_POLL_MS = 1_500L
    }
}
