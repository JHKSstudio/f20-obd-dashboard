package dev.jhks.f20obd.core

/**
 * Decides which PID to ask for next. One request at a time; only what the visible screen wants;
 * PIDs the car does not answer are dropped until [reset].
 */
class PollScheduler {
    data class Want(val pid: Int, val periodMs: Long)

    private var wanted: List<Want> = emptyList()
    private val lastPolled = mutableMapOf<Int, Long>()
    private val misses = mutableMapOf<Int, Int>()
    private val dropped = mutableSetOf<Int>()
    private var supported: Set<Int>? = null

    @Synchronized
    fun setWanted(wants: List<Want>) {
        wanted = wants
    }

    @Synchronized
    fun setSupported(pids: Set<Int>?) {
        supported = pids
    }

    @Synchronized
    fun dropped(): Set<Int> = dropped.toSet()

    @Synchronized
    fun reset() {
        lastPolled.clear(); misses.clear(); dropped.clear()
    }

    /** The PID most overdue at [nowMs], or null when nothing is due yet. */
    @Synchronized
    fun next(nowMs: Long): Int? {
        var best: Int? = null
        var bestOverdue = Long.MIN_VALUE
        for (w in wanted) {
            if (w.pid in dropped) continue
            if (supported?.let { w.pid !in it } == true) continue
            val last = lastPolled[w.pid]
            val overdue = if (last == null) Long.MAX_VALUE else nowMs - last - w.periodMs
            if (overdue >= 0 && overdue > bestOverdue) {
                best = w.pid
                bestOverdue = overdue
            }
        }
        return best
    }

    /** Records a request. [answered] false counts a miss; three misses in a row drop the PID. */
    @Synchronized
    fun onPolled(pid: Int, nowMs: Long, answered: Boolean) {
        lastPolled[pid] = nowMs
        if (answered) {
            misses.remove(pid)
        } else {
            val n = (misses[pid] ?: 0) + 1
            misses[pid] = n
            if (n >= 3) dropped += pid
        }
    }
}
