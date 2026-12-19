package dev.jhks.f20obd.core

import java.util.concurrent.ConcurrentHashMap

/** Latest value of each signal with the time it arrived. Old values read as missing. */
class SignalStore {
    data class Sample(val value: Double, val atMs: Long)

    private val samples = ConcurrentHashMap<String, Sample>()

    fun put(key: String, value: Double, atMs: Long) {
        samples[key] = Sample(value, atMs)
    }

    fun clear(key: String) {
        samples.remove(key)
    }

    fun clearAll() = samples.clear()

    /** The value if it is at most [maxAgeMs] old, else null. */
    fun get(key: String, nowMs: Long, maxAgeMs: Long): Double? {
        val s = samples[key] ?: return null
        return if (nowMs - s.atMs in 0..maxAgeMs) s.value else null
    }

    fun sample(key: String): Sample? = samples[key]
}
