package dev.jhks.f20obd.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PollSchedulerTest {
    @Test
    fun picksMostOverdueAndRespectsPeriods() {
        val s = PollScheduler()
        s.setWanted(listOf(PollScheduler.Want(0x0C, 100), PollScheduler.Want(0x05, 1000)))
        val first = s.next(0)!!
        s.onPolled(first, 0, true)
        val second = s.next(0)!!
        s.onPolled(second, 0, true)
        assertEquals(setOf(0x0C, 0x05), setOf(first, second))
        assertNull(s.next(50))
        assertEquals(0x0C, s.next(100))
        s.onPolled(0x0C, 100, true)
        // At 1000 ms both are due; the fast one is further past its period, then the slow one follows.
        assertEquals(0x0C, s.next(1000))
        s.onPolled(0x0C, 1000, true)
        assertEquals(0x05, s.next(1000))
    }

    @Test
    fun dropsPidAfterThreeMisses() {
        val s = PollScheduler()
        s.setWanted(listOf(PollScheduler.Want(0x5C, 0)))
        repeat(3) { s.onPolled(0x5C, it.toLong(), false) }
        assertNull(s.next(10))
        assertEquals(setOf(0x5C), s.dropped())
    }

    @Test
    fun skipsUnsupported() {
        val s = PollScheduler()
        s.setSupported(setOf(0x0D))
        s.setWanted(listOf(PollScheduler.Want(0x5E, 0), PollScheduler.Want(0x0D, 0)))
        assertEquals(0x0D, s.next(0))
    }

    @Test
    fun pollerStoresDecodedValues() {
        var now = 0L
        val poller = ObdPoller(Elm327(FakeElm327 { now }), PollScheduler(), SignalStore()) { now }
        poller.scheduler.setWanted(listOf(PollScheduler.Want(0x42, 1000)))
        poller.step()
        assertEquals(14.1, poller.store.get("voltage", now, 100))
    }
}
