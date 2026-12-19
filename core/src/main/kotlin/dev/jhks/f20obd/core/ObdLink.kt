package dev.jhks.f20obd.core

import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/** One ELM327-style command/response channel (Bluetooth SPP, Wi-Fi socket or the simulator). */
interface ObdLink : AutoCloseable {
    /** Sends one command line (without CR) and returns the raw reply up to, not including, the '>' prompt. */
    fun exchange(command: String, timeoutMs: Long): String
}

class ObdTimeoutException(message: String) : IOException(message)

/** [ObdLink] over a pair of byte streams, such as a Bluetooth RFCOMM socket. */
class StreamObdLink(
    private val input: InputStream,
    private val output: OutputStream,
    private val onClose: () -> Unit = {},
    private val clock: () -> Long = { System.currentTimeMillis() },
) : ObdLink {

    override fun exchange(command: String, timeoutMs: Long): String {
        // Drop anything left over from an earlier, timed-out reply.
        while (input.available() > 0) input.read()
        output.write("$command\r".toByteArray(Charsets.US_ASCII))
        output.flush()

        val reply = StringBuilder()
        val deadline = clock() + timeoutMs
        while (true) {
            if (input.available() > 0) {
                val b = input.read()
                if (b < 0) throw IOException("link closed")
                if (b.toChar() == '>') return reply.toString()
                reply.append(b.toChar())
            } else {
                if (clock() > deadline) throw ObdTimeoutException("no reply to '$command' in $timeoutMs ms")
                Thread.sleep(2)
            }
        }
    }

    override fun close() {
        try { input.close() } catch (_: IOException) {}
        try { output.close() } catch (_: IOException) {}
        onClose()
    }
}
