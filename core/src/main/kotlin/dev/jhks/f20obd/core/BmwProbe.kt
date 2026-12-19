package dev.jhks.f20obd.core

/**
 * Checks whether the adapter can reach the engine control unit with BMW's extended CAN addressing
 * (tester 0xF1 sends on CAN id 0x6F1 with the target address 0x12 as first byte, the reply comes on
 * 0x612). DPF soot data needs this. The only request sent to the car is UDS ReadDataByIdentifier
 * 0xF186 (active diagnostic session), which changes nothing.
 */
object BmwProbe {

    sealed interface Result {
        data class Supported(val reply: String) : Result
        data class AdapterLacksCommand(val command: String) : Result
        data class NoAnswer(val detail: String) : Result
        data class Refused(val nrc: Int) : Result
    }

    fun run(elm: Elm327, ecuAddress: Int = 0x12): Result {
        try {
            for (cmd in listOf("ATSH6F1", "ATCEA%02X".format(ecuAddress), "ATCRA6%02X".format(ecuAddress))) {
                val reply = elm.command(cmd)
                if (reply.none { it == "OK" }) return Result.AdapterLacksCommand(cmd)
            }
            val lines = try {
                elm.command("22F186", 2000)
            } catch (e: ObdTimeoutException) {
                return Result.NoAnswer("응답 시간 초과")
            }
            val joined = lines.joinToString("")
            val nrcAt = joined.indexOf("7F22")
            return when {
                joined.contains("62F186") -> Result.Supported(lines.joinToString(" "))
                nrcAt >= 0 && joined.length >= nrcAt + 6 ->
                    Result.Refused(joined.substring(nrcAt + 4, nrcAt + 6).toInt(16))
                else -> Result.NoAnswer(lines.joinToString(" ").ifEmpty { "빈 응답" })
            }
        } finally {
            restore(elm)
        }
    }

    /** Puts the adapter back on standard OBD addressing. */
    fun restore(elm: Elm327) {
        for (cmd in listOf("ATCEA", "ATCRA", "ATSH7DF")) {
            try { elm.command(cmd) } catch (_: Exception) {}
        }
    }
}
