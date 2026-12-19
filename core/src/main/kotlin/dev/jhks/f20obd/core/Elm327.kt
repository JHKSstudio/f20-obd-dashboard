package dev.jhks.f20obd.core

import java.io.IOException

class ObdException(message: String) : IOException(message)

/**
 * Talks to an ELM327-compatible adapter. Sends read-only requests only: AT setup commands,
 * mode 01 (current data) and, in [BmwProbe], one UDS ReadDataByIdentifier.
 */
class Elm327(private val link: ObdLink) {

    var version: String = ""
        private set

    /** Resets the adapter and sets it up for the F20's diagnostic CAN (ISO 15765-4, 11 bit, 500 kbit/s). */
    fun initialize() {
        link.exchange("ATZ", 4000)
        version = clean(link.exchange("ATI", 1000)).joinToString(" ")
        for (cmd in listOf("ATE0", "ATL0", "ATS0", "ATH0", "ATAT1", "ATSP6")) {
            val reply = clean(link.exchange(cmd, 1000))
            if (reply.none { it == "OK" }) throw ObdException("$cmd 응답 이상: ${reply.joinToString(" ")}")
        }
    }

    /** Sends a raw command and returns the cleaned reply lines. */
    fun command(cmd: String, timeoutMs: Long = 1000): List<String> = clean(link.exchange(cmd, timeoutMs))

    /**
     * Reads one mode 01 PID. Returns its data bytes, or null when no control unit answered.
     * Throws [ObdException] on adapter or bus errors.
     */
    fun readPid(pid: Int, timeoutMs: Long = 1000): IntArray? {
        val lines = clean(link.exchange("01%02X".format(pid), timeoutMs))
        checkErrors(lines)
        if (lines.any { it == "NODATA" }) return null
        val prefix = "41%02X".format(pid)
        val line = lines.firstOrNull { it.startsWith(prefix) } ?: return null
        return hexBytes(line.substring(prefix.length))
    }

    /** PIDs 0x01..0x60 the engine says it supports (mode 01 PIDs 0x00, 0x20, 0x40). */
    fun supportedPids(): Set<Int> {
        val result = mutableSetOf<Int>()
        var base = 0x00
        while (base <= 0x40) {
            val data = readPid(base, 3000) ?: break
            if (data.size < 4) break
            for (i in 0 until 32) {
                val byte = data[i / 8]
                if (byte and (0x80 shr (i % 8)) != 0) result += base + i + 1
            }
            if (base + 0x20 !in result) break
            base += 0x20
        }
        return result
    }

    companion object {
        /** Splits a reply into lines without spaces, echo or status noise. */
        fun clean(raw: String): List<String> =
            raw.split('\r', '\n')
                .map { it.replace(" ", "").trim().uppercase() }
                .map { it.removePrefix("SEARCHING...") }
                .filter { it.isNotEmpty() && it != ">" }

        private val ERRORS = listOf("?", "ERROR", "UNABLETOCONNECT", "CANERROR", "BUSERROR", "BUSINIT", "STOPPED", "BUFFERFULL")

        fun checkErrors(lines: List<String>) {
            val bad = lines.firstOrNull { line -> ERRORS.any { line.startsWith(it) || line == it } }
            if (bad != null) throw ObdException("어댑터 오류: $bad")
        }

        fun hexBytes(hex: String): IntArray {
            val clean = hex.filter { it.isLetterOrDigit() }
            require(clean.length % 2 == 0) { "odd hex length: $hex" }
            return IntArray(clean.length / 2) { clean.substring(it * 2, it * 2 + 2).toInt(16) }
        }
    }
}
