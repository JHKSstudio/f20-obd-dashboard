package dev.jhks.f20obd.core

import kotlin.math.sqrt

data class Vec3(val x: Double, val y: Double, val z: Double) {
    operator fun plus(o: Vec3) = Vec3(x + o.x, y + o.y, z + o.z)
    operator fun minus(o: Vec3) = Vec3(x - o.x, y - o.y, z - o.z)
    operator fun times(k: Double) = Vec3(x * k, y * k, z * k)
    infix fun dot(o: Vec3) = x * o.x + y * o.y + z * o.z
    infix fun cross(o: Vec3) = Vec3(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x)
    fun length() = sqrt(this dot this)
    fun normalized(): Vec3 = length().let { if (it == 0.0) this else this * (1.0 / it) }
}

/**
 * Turns accelerometer readings (device axes, m/s², gravity included) into the car's longitudinal and
 * lateral g. Calibrate while the car stands still on level ground: the reading then is pure gravity
 * and gives "up". "Forward" is taken as the direction into the screen (device -Z), as for a screen
 * mounted upright in the dashboard facing the driver; [invertForward] flips it for other mountings.
 */
class GForceMeter(private val smoothing: Double = 0.2) {

    data class Reading(val longitudinalG: Double, val lateralG: Double) {
        /** Longitudinal: positive = accelerating, negative = braking. Lateral: positive = turning right. */
        val magnitude get() = sqrt(longitudinalG * longitudinalG + lateralG * lateralG)
    }

    data class Peaks(val accel: Double = 0.0, val brake: Double = 0.0, val left: Double = 0.0, val right: Double = 0.0)

    private var gravity: Vec3? = null
    private var forward: Vec3 = Vec3(0.0, 0.0, -1.0)
    private var right: Vec3 = Vec3(1.0, 0.0, 0.0)
    private var filtered: Reading = Reading(0.0, 0.0)

    var invertForward: Boolean = false
        @Synchronized set(value) {
            field = value
            gravity?.let { setAxes(it) }
        }

    var peaks: Peaks = Peaks()
        @Synchronized get
        private set

    val isCalibrated: Boolean @Synchronized get() = gravity != null

    /** [samples] are readings taken while standing still; their mean is gravity. */
    @Synchronized
    fun calibrate(samples: List<Vec3>) {
        require(samples.isNotEmpty())
        val mean = samples.reduce { a, b -> a + b } * (1.0 / samples.size)
        gravity = mean
        setAxes(mean)
        filtered = Reading(0.0, 0.0)
    }

    private fun setAxes(g: Vec3) {
        val up = g.normalized()
        val screenIn = if (invertForward) Vec3(0.0, 0.0, 1.0) else Vec3(0.0, 0.0, -1.0)
        // Forward = the screen direction made horizontal.
        val f = (screenIn - up * (screenIn dot up)).normalized()
        forward = f
        right = f cross up
    }

    /** Feeds one accelerometer reading and returns the smoothed result, or null before calibration. */
    @Synchronized
    fun feed(reading: Vec3): Reading? {
        val g = gravity ?: return null
        val linear = reading - g
        val raw = Reading((linear dot forward) / G, (linear dot right) / G)
        filtered = Reading(
            filtered.longitudinalG + smoothing * (raw.longitudinalG - filtered.longitudinalG),
            filtered.lateralG + smoothing * (raw.lateralG - filtered.lateralG),
        )
        val r = filtered
        peaks = peaks.copy(
            accel = maxOf(peaks.accel, r.longitudinalG),
            brake = maxOf(peaks.brake, -r.longitudinalG),
            right = maxOf(peaks.right, r.lateralG),
            left = maxOf(peaks.left, -r.lateralG),
        )
        return r
    }

    @Synchronized
    fun resetPeaks() {
        peaks = Peaks()
    }

    companion object {
        const val G = 9.80665
    }
}
