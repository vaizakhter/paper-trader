package io.github.vaizakhter.papertrader.chart

import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.net.InetAddress
import java.net.ServerSocket
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.seconds

class BinanceCandleSourceTest {
    // The line breaks after 2 of the 100 bytes (64 in hexadecimal) of the first chunk.
    private fun replyTo(head: String): CandleReply =
        ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { server ->
            thread(isDaemon = true) {
                server.accept().use { line ->
                    val request = line.getInputStream().bufferedReader()
                    while (request.readLine().orEmpty().isNotEmpty()) continue
                    val reply = "HTTP/1.1 $head\r\nTransfer-Encoding: chunked\r\n\r\n64\r\n[]"
                    line.getOutputStream().write(reply.encodeToByteArray())
                }
            }
            HttpClient(CIO).use { client ->
                runBlocking {
                    withTimeout(10.seconds) {
                        BinanceCandleSource(client).get("http://127.0.0.1:${server.localPort}/")
                    }
                }
            }
        }

    @Test
    fun `L-20 a 429 whose body breaks off still says how long to wait`() {
        val reply = replyTo("429 Too Many Requests\r\nRetry-After: 120")

        assertEquals<CandleReply>(CandleReply.Refused(429, 120.seconds), reply)
    }

    @Test
    fun `3_6 candles whose body breaks off are a failed fetch`() {
        assertEquals<CandleReply>(CandleReply.Failed, replyTo("200 OK"))
    }
}
