package dev.jhks.f20obd.core

/**
 * Times speed runs such as 0-100, 100-200 and 80-120 km/h from speed samples.
 * Start and finish times are interpolated between samples, because OBD speed comes only a few
 * times a second in whole km/h.
 */
class AccelTimer(val runs: List<Run> = DEFAULT_RUNS) {

    data class Run(val fromKmh: Int, val toKmh: Int) {
        val label get() = "$fromKmh–$toKmh km/h"
    }

    enum class Phase { WAITING, ARMED, RUNNING }

    data class RunState(
        val run: Run,
        val phase: Phase = Phase.WAITING,
        val startMs: Double = 0.0,
        val lastMs: Long? = null,
        val bestMs: Long? = null,
    )

    private var prevT: Long? = null
    private var prevV: Double? = null
    private val states = runs.map { RunState(it) }.toMutableList()

    @Synchronized
    fun states(): List<RunState> = states.toList()

    /** Elapsed time of a running run at [nowMs], or null. */
    @Synchronized
    fun elapsed(index: Int, nowMs: Long): Long? {
        val s = states[index]
        return if (s.phase == Phase.RUNNING) (nowMs - s.startMs).toLong().coerceAtLeast(0) else null
    }

    @Synchronized
    fun feed(tMs: Long, kmh: Double) {
        val t0 = prevT
        val v0 = prevV
        prevT = tMs
        prevV = kmh
        for (i in states.indices) states[i] = step(states[i], t0, v0, tMs, kmh)
    }

    @Synchronized
    fun resetBest() {
        for (i in states.indices) states[i] = RunState(states[i].run)
    }

    private fun step(s: RunState, t0: Long?, v0: Double?, t1: Long, v1: Double): RunState {
        val run = s.run
        val standingStart = run.fromKmh == 0
        val startLevel = if (standingStart) STANDSTILL_KMH else run.fromKmh.toDouble()

        return when (s.phase) {
            Phase.WAITING, Phase.ARMED -> {
                // A run is armed below its start speed and starts when the speed crosses it upwards.
                val armed = if (standingStart) v1 <= STANDSTILL_KMH else v1 < startLevel
                when {
                    armed -> s.copy(phase = Phase.ARMED)
                    // Armed on the previous sample, past the start level now: the run has started.
                    s.phase == Phase.ARMED && t0 != null && v0 != null -> {
                        val start = cross(t0, v0, t1, v1, startLevel)
                        // A sample can already be past the finish (very slow sampling): finish at once.
                        if (v1 >= run.toKmh) finish(s, start, cross(t0, v0, t1, v1, run.toKmh.toDouble()))
                        else s.copy(phase = Phase.RUNNING, startMs = start)
                    }
                    else -> s.copy(phase = Phase.WAITING)
                }
            }
            Phase.RUNNING -> {
                val abortBelow = if (standingStart) STANDSTILL_KMH else (run.fromKmh - ABORT_MARGIN_KMH).toDouble()
                when {
                    t0 != null && v0 != null && v1 >= run.toKmh ->
                        finish(s, s.startMs, cross(t0, v0, t1, v1, run.toKmh.toDouble()))
                    v1 <= abortBelow -> s.copy(phase = if (standingStart) Phase.ARMED else Phase.WAITING)
                    t1 - s.startMs > TIMEOUT_MS -> s.copy(phase = Phase.WAITING)
                    else -> s
                }
            }
        }
    }

    private fun finish(s: RunState, start: Double, end: Double): RunState {
        val ms = (end - start).toLong().coerceAtLeast(0)
        val best = s.bestMs?.let { minOf(it, ms) } ?: ms
        return s.copy(phase = Phase.WAITING, lastMs = ms, bestMs = best)
    }

    companion object {
        val DEFAULT_RUNS = listOf(Run(0, 100), Run(100, 200), Run(80, 120))
        const val STANDSTILL_KMH = 0.5
        const val ABORT_MARGIN_KMH = 5
        const val TIMEOUT_MS = 60_000L

        /** Time at which speed crossed [level] between two samples, by linear interpolation. */
        fun cross(t0: Long, v0: Double, t1: Long, v1: Double, level: Double): Double {
            if (v1 == v0) return t1.toDouble()
            val f = ((level - v0) / (v1 - v0)).coerceIn(0.0, 1.0)
            return t0 + f * (t1 - t0)
        }
    }
}
