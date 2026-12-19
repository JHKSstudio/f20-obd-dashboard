package dev.jhks.f20obd.core

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class Elm327Test {
    private class Scripted(val replies: Map<String, String>) : ObdLink {
        val sent = mutableListOf<String>()
        override fun exchange(command: String, timeoutMs: Long): String {
            sent += command
            return replies[command] ?: "?\r\r"
        }
        override fun close() {}
    }

    @Test
    fun cleanRemovesSpacesAndSearching() {
        assertEquals(listOf("410C1AF8"), Elm327.clean("SEARCHING...\r41 0C 1A F8\r\r"))
        assertEquals(listOf("NODATA"), Elm327.clean("NO DATA\r\r"))
    }

    @Test
    fun readsPidAndIgnoresOtherEcus() {
        val elm = Elm327(Scripted(mapOf("010C" to "7F0112\r410C1AF8\r\r")))
        assertContentEquals(intArrayOf(0x1A, 0xF8), elm.readPid(0x0C))
        assertEquals(1726.0, Pids.RPM.decode(intArrayOf(0x1A, 0xF8)))
    }

    @Test
    fun noDataIsNull() {
        val elm = Elm327(Scripted(mapOf("015C" to "NO DATA\r\r")))
        assertNull(elm.readPid(0x5C))
    }

    @Test
    fun adapterErrorThrows() {
        val elm = Elm327(Scripted(mapOf("010D" to "CAN ERROR\r\r")))
        assertFailsWith<ObdException> { elm.readPid(0x0D) }
    }

    @Test
    fun supportedPidsFromBitmaps() {
        val elm = Elm327(FakeElm327())
        val pids = elm.supportedPids()
        assertTrue(0x0C in pids && 0x0D in pids && 0x42 in pids && 0x5C in pids)
        assertTrue(0x5E !in pids)
    }

    @Test
    fun initializeWithSimulator() {
        val elm = Elm327(FakeElm327())
        elm.initialize()
        assertTrue(elm.version.contains("ELM327"))
    }

    @Test
    fun probeRestoresStandardAddressing() {
        val link = Scripted(
            mapOf(
                "ATSH6F1" to "OK\r", "ATCEA12" to "OK\r", "ATCRA612" to "OK\r",
                "22F186" to "62 F1 86 01\r", "ATCEA" to "OK\r", "ATCRA" to "OK\r", "ATSH7DF" to "OK\r",
            )
        )
        val result = BmwProbe.run(Elm327(link))
        assertTrue(result is BmwProbe.Result.Supported)
        assertEquals(listOf("ATCEA", "ATCRA", "ATSH7DF"), link.sent.takeLast(3))
    }

    @Test
    fun probeReportsCloneWithoutExtendedAddressing() {
        val link = Scripted(mapOf("ATSH6F1" to "OK\r"))
        val result = BmwProbe.run(Elm327(link))
        assertEquals(BmwProbe.Result.AdapterLacksCommand("ATCEA12"), result)
        assertTrue("22F186" !in link.sent)
    }

    @Test
    fun probeReportsRefusal() {
        val link = Scripted(
            mapOf("ATSH6F1" to "OK", "ATCEA12" to "OK", "ATCRA612" to "OK", "22F186" to "7F 22 31\r")
        )
        assertEquals(BmwProbe.Result.Refused(0x31), BmwProbe.run(Elm327(link)))
    }
}
