package dev.jhks.f20obd.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class GForceMeterTest {
    private val g = GForceMeter.G

    private fun settle(m: GForceMeter, v: Vec3): GForceMeter.Reading {
        var r: GForceMeter.Reading? = null
        repeat(200) { r = m.feed(v) }
        return r!!
    }

    @Test
    fun uprightScreenAccelerationAndRightTurn() {
        val m = GForceMeter()
        assertNull(m.feed(Vec3(0.0, g, 0.0)))
        m.calibrate(listOf(Vec3(0.0, g, 0.0)))
        // Accelerating forward at 0.5 g: the reading gains 0.5 g toward the screen's back (-Z).
        val a = settle(m, Vec3(0.0, g, -0.5 * g))
        assertEquals(0.5, a.longitudinalG, 1e-6)
        assertEquals(0.0, a.lateralG, 1e-6)
        // Right turn at 0.3 g: the reading gains 0.3 g toward the right (+X when facing the screen).
        val r = settle(m, Vec3(0.3 * g, g, 0.0))
        assertEquals(0.3, r.lateralG, 1e-6)
        assertEquals(0.5, m.peaks.accel, 1e-6)
        assertEquals(0.3, m.peaks.right, 1e-6)
    }

    @Test
    fun tiltedScreenStillReadsLevelAcceleration() {
        val m = GForceMeter()
        // Screen leaning back by 20 degrees: gravity is partly along +Z.
        val tilt = Math.toRadians(20.0)
        val up = Vec3(0.0, Math.cos(tilt), Math.sin(tilt))
        m.calibrate(listOf(up * g))
        // Braking at 0.8 g pushes the reading toward the front of the car (horizontal "into the screen" is forward).
        val fwd = Vec3(0.0, Math.sin(tilt), -Math.cos(tilt))
        val b = settle(m, up * g - fwd * (0.8 * g))
        assertEquals(-0.8, b.longitudinalG, 1e-6)
        assertEquals(0.8, m.peaks.brake, 1e-6)
    }
}
