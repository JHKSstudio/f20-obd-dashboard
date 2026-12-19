package dev.jhks.f20obd.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AccelTimerTest {
    /** Feeds a constant acceleration of [kmhPerS] from [fromKmh], sampled every [stepMs]. */
    private fun drive(timer: AccelTimer, fromKmh: Double, toKmh: Double, kmhPerS: Double, stepMs: Long, t0: Long = 0) : Long {
        var t = t0
        var v = fromKmh
        while (v <= toKmh) {
            timer.feed(t, v)
            t += stepMs
            v = fromKmh + kmhPerS * (t - t0) / 1000.0
        }
        timer.feed(t, v)
        return t
    }

    @Test
    fun zeroToHundredIsInterpolated() {
        val timer = AccelTimer()
        timer.feed(0, 0.0)
        timer.feed(500, 0.0)
        // 10 km/h per second from t = 500 ms: 0.5 km/h at 550 ms, 100 km/h at 10500 ms.
        drive(timer, 0.0, 105.0, 10.0, 300, t0 = 500)
        val r = timer.states()[0]
        assertEquals(9950L, r.lastMs!!.toDouble().let { Math.round(it) }, "0-100")
    }

    @Test
    fun rollingRunNeedsToStartBelowItsStartSpeed() {
        val timer = AccelTimer()
        // Already at 90 km/h when the app starts: 80-120 must not count.
        drive(timer, 90.0, 125.0, 5.0, 200)
        assertNull(timer.states()[2].lastMs)
        // Slow down below 80, then accelerate through: 8 s for 40 km/h at 5 km/h/s.
        var t = 20_000L
        timer.feed(t, 70.0)
        t += 200
        drive(timer, 70.0, 125.0, 5.0, 200, t0 = t)
        assertEquals(8000L, timer.states()[2].lastMs)
    }

    @Test
    fun standingRunAbortsWhenCarStops() {
        val timer = AccelTimer()
        timer.feed(0, 0.0)
        timer.feed(200, 5.0)
        timer.feed(400, 10.0)
        timer.feed(600, 0.0)
        assertEquals(AccelTimer.Phase.ARMED, timer.states()[0].phase)
        assertNull(timer.states()[0].lastMs)
    }

    @Test
    fun keepsBest() {
        val timer = AccelTimer(listOf(AccelTimer.Run(0, 100)))
        timer.feed(0, 0.0)
        drive(timer, 0.0, 101.0, 10.0, 100, t0 = 0)
        val first = timer.states()[0].lastMs!!
        var t = 60_000L
        timer.feed(t, 0.0); t += 100
        timer.feed(t, 0.0)
        drive(timer, 0.0, 101.0, 5.0, 100, t0 = t)
        val s = timer.states()[0]
        assertEquals(first, s.bestMs)
        assertEquals(true, s.lastMs!! > first)
    }
}
