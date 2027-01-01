package io.github.vaizakhter.papertrader.price

import java.io.File
import java.util.zip.GZIPInputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

private const val TEN_MINUTES = 600_000L

class DataUseTest {
    private val recording =
        GZIPInputStream(File("../testdata/binance-messages-2026-12-31.txt.gz").inputStream())
            .bufferedReader()
            .readLines()

    private fun textOf(
        line: String,
        field: String,
    ) = assertNotNull(Regex(""""$field":"?([^",}]*)""").find(line), line).groupValues[1]

    // RFC 6455, 5.2: a server's frame has 2 bytes before a text, and 4 from 126 bytes on.
    private fun bytesOf(line: String): Long {
        val size = line.encodeToByteArray().size
        return size + if (size < 126) 2L else 4L
    }

    // With another stream in the address, the recording no longer shows what the app uses.
    @Test
    fun `N-12 the app asks for the recorded streams and no other`() {
        val streams = streamAddress(SYMBOL, "1m", onBackup = false).substringAfter("streams=")

        assertEquals(
            recording.map { textOf(it, "stream") }.toSet(),
            streams.split("/").toSet(),
        )
    }

    // 1 MB is 1,000,000 bytes. What the phone adds below the WebSocket is not in the recording.
    @Test
    fun `N-12 the messages of any 10 recorded minutes are under 1 MB a minute`() {
        val messages =
            recording
                .map { textOf(it, "E").toLong() to bytesOf(it) }
                .sortedBy { it.first }
        assertTrue(messages.last().first - messages.first().first > TEN_MINUTES)
        var first = 0
        var bytes = 0L
        var most = 0L

        for ((time, size) in messages) {
            bytes += size
            while (messages[first].first <= time - TEN_MINUTES) bytes -= messages[first++].second
            most = maxOf(most, bytes)
        }

        assertTrue(most < 10 * 1_000_000, "$most bytes in 10 minutes")
    }
}
