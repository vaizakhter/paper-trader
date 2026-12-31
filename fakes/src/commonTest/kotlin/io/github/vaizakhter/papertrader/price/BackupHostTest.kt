package io.github.vaizakhter.papertrader.price

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

class BackupHostTest {
    private suspend fun ConnectionSetup.addressesOfFailures(times: Int): List<String> =
        List(times) {
            val connection = nextOpened().connection
            connection.deliver(SocketEvent.Closed)
            connection.address
        }

    // L-21: 3 failures in a row, of any kind that counts.
    @Test
    fun `L-21 case 19 the third failure in a row switches to the backup`() {
        for ((name, failure) in failures) {
            connectionTest {
                livePrice.enterForeground()

                val addresses =
                    List(4) {
                        val connection = nextOpened().connection
                        failure(connection)
                        connection.address
                    }

                assertEquals(listOf(MAIN, MAIN, MAIN, BACKUP), addresses, name)
            }
        }
    }

    @Test
    fun `L-21 cases 20 and 21 the backup stays for an hour and until it fails 3 times`() =
        connectionTest {
            livePrice.enterForeground()
            fail(times = 3)

            val backup = nextOpened().connection
            backup.stayLive(1.hours)
            assertNotNull(livePrice.takePrice())
            assertEquals(BACKUP, backup.address)
            backup.deliver(SocketEvent.Closed)

            assertEquals(listOf(BACKUP, BACKUP, MAIN), addressesOfFailures(times = 3))
        }

    // "How failures are counted": 30 s of `Live` set the count to 0, so the drop is number 1.
    @Test
    fun `L-21 only 30 s of Live set the count to 0`() {
        val cases =
            listOf(
                29_999.milliseconds to listOf(BACKUP),
                30.seconds to listOf(MAIN, MAIN, BACKUP),
            )
        for ((live, addresses) in cases) {
            connectionTest {
                livePrice.enterForeground()
                fail(times = 2)
                val connection = nextOpened().connection
                connection.stayLive(live)
                connection.deliver(SocketEvent.Closed)

                assertEquals(addresses, addressesOfFailures(addresses.size), "$live")
            }
        }
    }

    @Test
    fun `L-21 a bad price starts the 30 s of Live for the count again`() =
        connectionTest {
            livePrice.enterForeground()
            fail(times = 2)
            val connection = nextOpened().connection
            connection.stayLive(20.seconds)
            connection.deliver("abc")
            connection.stayLive(20.seconds)
            connection.deliver(SocketEvent.Closed)

            assertEquals(listOf(BACKUP), addressesOfFailures(times = 1))
        }

    // "How failures are counted", Not counted. The next failure is then the third one.
    @Test
    fun `L-21 no network and background and 429 and 418 are not counted`() {
        val notCounted: Map<String, Failure> =
            mapOf(
                "no network" to {
                    loseNetwork()
                    returnNetwork()
                },
                "background" to {
                    livePrice.enterBackground()
                    livePrice.enterForeground()
                },
                "429" to { it.deliver(SocketEvent.Refused(429, 20.seconds)) },
                "418" to { it.deliver(SocketEvent.Refused(418, 20.seconds)) },
            )
        for ((name, end) in notCounted) {
            connectionTest {
                livePrice.enterForeground()
                fail(times = 2)

                end(nextOpened().connection)

                assertEquals(listOf(MAIN, BACKUP), addressesOfFailures(times = 2), name)
            }
        }
    }

    // The spec does not say whether the app tries without a network, so both are fine here.
    @Test
    fun `L-21 case 23 five minutes without a network do not change the host`() =
        connectionTest {
            livePrice.enterForeground()
            nextOpened().connection.stayLive(1.seconds)

            loseNetwork()
            repeat(5 * 60) {
                pass(1.seconds)
                openedNow()?.connection?.deliver(SocketEvent.Closed)
            }
            returnNetwork()

            assertEquals(listOf(MAIN, MAIN, MAIN, BACKUP), addressesOfFailures(times = 4))
        }
}
