package com.odit.obd.check

/** What a voltage reading says. */
enum class BatteryLevel { GOOD, WEAK, BAD }

data class BatteryState(val level: BatteryLevel, val text: String)

/**
 * Judges the voltage the adapter measures at the diagnostic socket. Adapters are off by a few tenths of a
 * volt and the ignition is on while measuring (the user's three cars read 11.6–12.0 V with the engine
 * off), so the limits are milder than for a battery measured at its terminals.
 */
object Battery {
    /** Above this the alternator is charging: the engine runs. */
    const val CHARGING_FROM = 13.0

    fun judge(voltage: Double, engineRunning: Boolean?): BatteryState {
        val running = engineRunning ?: (voltage >= CHARGING_FROM)
        return if (running) {
            when {
                voltage > 15.2 -> BatteryState(BatteryLevel.BAD, "Презареждане: проверете регулатора на алтернатора")
                voltage >= 13.2 -> BatteryState(BatteryLevel.GOOD, "Алтернаторът зарежда")
                voltage >= 12.6 -> BatteryState(BatteryLevel.WEAK, "Слабо зареждане (възможно при нови коли с пестящ алтернатор)")
                else -> BatteryState(BatteryLevel.BAD, "Няма зареждане: проверете ремъка и алтернатора")
            }
        } else {
            when {
                voltage >= 12.1 -> BatteryState(BatteryLevel.GOOD, "Добро напрежение при изгасен двигател")
                voltage >= 11.6 -> BatteryState(BatteryLevel.WEAK, "Ниско напрежение: акумулаторът е частично разреден или стар")
                else -> BatteryState(BatteryLevel.BAD, "Много ниско напрежение: колата може да не запали")
            }
        }
    }
}

/**
 * Battery and charging test: watches the voltage while the user starts the engine and tells three
 * things apart — the battery at rest, the dip while cranking, the charging afterwards.
 * Fed with readings by the caller; keeps no clock of its own.
 */
class BatteryTest {

    enum class Phase { REST, CRANKING, CHARGING }

    data class Result(val title: String, val value: Double, val state: BatteryState, val cranking: Boolean = false)

    var phase = Phase.REST
        private set

    /** Typical voltage before the engine was started. */
    var rest: Double? = null
        private set

    /** Lowest voltage while cranking. */
    var lowest: Double? = null
        private set

    /** Typical voltage with the engine running. */
    var charging: Double? = null
        private set

    private val before = ArrayDeque<Double>()
    private val after = ArrayDeque<Double>()

    /** The last thing the car said about its engine. */
    private var engine: Boolean? = null

    /**
     * One reading. [running]: whether the car says the engine turns, when it was asked just now. Without
     * it an engine whose alternator does not charge would look like one that never started.
     */
    fun add(volts: Double, running: Boolean? = null) {
        if (volts < 4.0 || volts > 20.0) return // not a car battery reading
        if (running != null) engine = running
        when (phase) {
            Phase.REST -> {
                val base = rest
                when {
                    // The starter pulls the voltage down by a volt or more.
                    base != null && before.size >= MIN_SAMPLES && volts < base - 0.8 -> {
                        phase = Phase.CRANKING
                        lowest = volts
                    }
                    // Started between two readings, or the engine was already running.
                    volts >= Battery.CHARGING_FROM || running == true -> startCharging(volts)
                    else -> {
                        before.addLast(volts)
                        if (before.size > 12) before.removeFirst()
                        rest = median(before)
                    }
                }
            }
            Phase.CRANKING -> {
                lowest = minOf(lowest ?: volts, volts)
                if (volts >= Battery.CHARGING_FROM) startCharging(volts)
                // It did not start: back near the rest voltage for a new attempt.
                else if (rest?.let { volts > it - 0.3 } == true) phase = Phase.REST
            }
            Phase.CHARGING -> {
                addAfter(volts)
                // The engine was switched off again.
                if (engine != true && after.size >= MIN_SAMPLES && after.takeLast(4).all { it < Battery.CHARGING_FROM - 0.3 }) {
                    phase = Phase.REST
                    before.clear()
                    rest = null
                    // What was read after the engine stopped says nothing about the charging.
                    if (after.any { it >= Battery.CHARGING_FROM }) while (after.last() < Battery.CHARGING_FROM) after.removeLast()
                    charging = if (after.size >= MIN_SAMPLES) median(after) else null
                }
            }
        }
    }

    private fun startCharging(volts: Double) {
        phase = Phase.CHARGING
        after.clear()
        addAfter(volts)
    }

    private fun addAfter(v: Double) {
        after.addLast(v)
        if (after.size > 12) after.removeFirst()
        charging = median(after)
    }

    val results: List<Result>
        get() = listOfNotNull(
            rest?.takeIf { before.size >= MIN_SAMPLES }?.let { Result("При изгасен двигател", it, Battery.judge(it, false)) },
            lowest?.let { Result("При палене (най-ниско)", it, judgeCranking(it), cranking = true) },
            charging?.takeIf { after.size >= MIN_SAMPLES }?.let { Result("При работещ двигател", it, Battery.judge(it, true)) },
        )

    private fun judgeCranking(v: Double) = when {
        v >= 9.6 -> BatteryState(BatteryLevel.GOOD, "Акумулаторът държи добре при палене")
        v >= 8.5 -> BatteryState(BatteryLevel.WEAK, "Напрежението пада много: акумулаторът отслабва")
        else -> BatteryState(BatteryLevel.BAD, "Много голям спад: акумулаторът или клемите не са наред")
    }

    companion object {
        const val MIN_SAMPLES = 4

        fun median(v: Collection<Double>): Double = v.sorted().let { s ->
            if (s.size % 2 == 1) s[s.size / 2] else (s[s.size / 2 - 1] + s[s.size / 2]) / 2
        }
    }
}
