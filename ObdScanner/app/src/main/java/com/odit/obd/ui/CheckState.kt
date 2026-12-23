package com.odit.obd.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.odit.obd.check.BatteryTest
import com.odit.obd.check.CheckStep
import com.odit.obd.check.HealthResult
import com.odit.obd.garage.ScanRecord
import com.odit.obd.obd.PidDef

/** The full check: what runs now, and the last result of this connection. */
data class CheckUi(
    val step: CheckStep? = null,
    /** Progress inside the step (the module scan), 0..1. */
    val stepProgress: Float = 0f,
    val detail: String = "",
    val result: HealthResult? = null,
    /** The check before this one, from the garage. */
    val previous: ScanRecord? = null,
    val error: String? = null,
) {
    val running: Boolean get() = step != null

    /** The module scan takes most of the time. */
    val progress: Float
        get() = when (step) {
            null -> 0f
            CheckStep.BATTERY -> 0.02f
            CheckStep.ENGINE -> 0.08f
            CheckStep.READINESS -> 0.16f
            CheckStep.MODULES -> 0.22f + 0.78f * stepProgress
        }
}

/** The battery test on screen: readings, their past and the verdicts. Used on the main thread only. */
class BatteryRun {
    val series = LiveSeries(PidDef(0, "Напрежение", "V", 1, 1) { it[0].toDouble() })
    private val test = BatteryTest()

    /** Changes with every reading. */
    var readings by mutableIntStateOf(0)
        private set
    var phase by mutableStateOf(BatteryTest.Phase.REST)
        private set
    var results by mutableStateOf<List<BatteryTest.Result>>(emptyList())
        private set

    fun add(timeMs: Long, volts: Double, engineRunning: Boolean? = null) {
        series.add(timeMs, volts)
        test.add(volts, engineRunning)
        phase = test.phase
        results = test.results
        readings++
    }
}
