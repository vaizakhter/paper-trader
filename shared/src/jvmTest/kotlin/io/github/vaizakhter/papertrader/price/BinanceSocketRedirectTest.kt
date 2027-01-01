package io.github.vaizakhter.papertrader.price

import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.response.header
import io.ktor.server.response.respond
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BinanceSocketRedirectTest {
    // `SocketEvent` in the design: a redirect is not followed.
    @Test
    fun `L-17 a redirect is Refused and not followed`() =
        socketTest {
            val connection = connect()

            binance.requests.receive().answer.complete { call ->
                call.response.header(HttpHeaders.Location, "http://${binance.host}/other")
                call.respond(HttpStatusCode.Found, "")
            }

            assertEquals(
                listOf<SocketEvent>(SocketEvent.Refused(302, retryAfter = null)),
                connection.rest(),
            )
            assertTrue(binance.requests.tryReceive().isFailure)
        }
}
