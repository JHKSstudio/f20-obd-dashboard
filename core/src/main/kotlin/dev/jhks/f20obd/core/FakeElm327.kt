package dev.jhks.f20obd.core

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * A pretend ELM327 on a pretend B47 diesel, for working on the app without the car.
 * It loops through a drive: idle, a full-throttle pull to about 130 km/h, cruising, braking.
 */
class FakeElm327(private val clock: () -> Long = { System.currentTimeMillis() }) : ObdLink {

    private val startMs = clock()
    private var extendedAddress: String? = null
    private val supported = setOf(0x04, 0x05, 0x0B, 0x0C, 0x0D, 0x0F, 0x10, 0x2F, 0x33, 0x42, 0x46, 0x5C)

    override fun exchange(command: String, timeoutMs: Long): String {
        Thread.sleep(15) // roughly the round trip of a Bluetooth adapter
        val cmd = command.replace(" ", "").uppercase()
        return when {
            cmd == "ATZ" -> "\r\rELM327 v1.5\r\r"
            cmd == "ATI" -> "ELM327 v1.5 (simulator)\r\r"
            cmd.startsWith("ATCEA") -> { extendedAddress = cmd.removePrefix("ATCEA").ifEmpty { null }; "OK\r\r" }
            cmd.startsWith("AT") -> "OK\r\r"
            cmd == "22F186" && extendedAddress == "12" -> "62F18601\r\r"
            cmd.startsWith("01") && cmd.length == 4 -> mode01(cmd.substring(2).toInt(16))
            else -> "NO DATA\r\r"
        }
    }

    private fun mode01(pid: Int): String {
        if (pid == 0x00 || pid == 0x20 || pid == 0x40) {
            var bits = 0L
            for (i in 0 until 32) {
                val p = pid + i + 1
                if (p in supported || (i == 31 && pid < 0x40)) bits = bits or (1L shl (31 - i))
            }
            return "41%02X%08X\r\r".format(pid, bits)
        }
        if (pid !in supported) return "NO DATA\r\r"
        val s = state((clock() - startMs) / 1000.0)
        val bytes: List<Int> = when (pid) {
            0x04 -> listOf((s.load * 255 / 100).roundToInt())
            0x05 -> listOf(88 + 40)
            0x0B -> listOf(s.mapKpa.roundToInt())
            0x0C -> (s.rpm * 4).roundToInt().let { listOf(it shr 8, it and 0xFF) }
            0x0D -> listOf(s.kmh.roundToInt())
            0x0F -> listOf(32 + 40)
            0x10 -> (s.rpm / 40 * 100).roundToInt().let { listOf(it shr 8, it and 0xFF) }
            0x2F -> listOf(150)
            0x33 -> listOf(101)
            0x42 -> 14100.let { listOf(it shr 8, it and 0xFF) }
            0x46 -> listOf(4 + 40)
            0x5C -> listOf(95 + 40)
            else -> return "NO DATA\r\r"
        }
        return "41%02X".format(pid) + bytes.joinToString("") { "%02X".format(it.coerceIn(0, 255)) } + "\r\r"
    }

    private data class State(val kmh: Double, val rpm: Double, val load: Double, val mapKpa: Double)

    private fun state(t: Double): State {
        val phase = t % 60.0
        val kmh = when {
            phase < 8 -> 0.0
            phase < 22 -> min(130.0, 130.0 * (1 - Math.exp(-(phase - 8) / 6.0)) * 1.12)
            phase < 45 -> 130.0
            phase < 55 -> max(0.0, 130.0 - (phase - 45) * 13)
            else -> 0.0
        }
        val pulling = phase in 8.0..22.0
        val rpm = if (kmh < 1) 800.0 else 1200.0 + (kmh % 50) * 50
        val load = if (pulling) 95.0 else if (kmh > 1) 30.0 else 15.0
        val map = if (pulling) 101 + 120.0 else 101 + load * 0.3
        return State(kmh, rpm, load, map)
    }

    override fun close() {}
}
