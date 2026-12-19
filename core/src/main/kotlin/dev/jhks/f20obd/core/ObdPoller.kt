package dev.jhks.f20obd.core

/** Runs one scheduling step at a time: picks a due PID, reads it, stores the decoded value. */
class ObdPoller(
    private val elm: Elm327,
    val scheduler: PollScheduler,
    val store: SignalStore,
    private val clock: () -> Long = { System.currentTimeMillis() },
) {
    /** Returns true if a request was sent. Adapter errors propagate to the caller. */
    fun step(): Boolean {
        val now = clock()
        val pid = scheduler.next(now) ?: return false
        val def = Pids.of(pid)
        val data = elm.readPid(pid)
        val done = clock()
        if (data == null || def == null || data.size < def.bytes) {
            scheduler.onPolled(pid, done, answered = false)
            def?.let { store.clear(it.key) }
        } else {
            scheduler.onPolled(pid, done, answered = true)
            store.put(def.key, def.decode(data), done)
        }
        return true
    }
}
