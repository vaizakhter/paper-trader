package io.github.vaizakhter.papertrader.price

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertIs
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class ShortNetworkLossTest {
    private val network =
        object : Network {
            override val online = MutableStateFlow(true)
        }

    // The flow skips a change that is undone before the app looks at it.
    private val socket =
        object : Socket {
            override fun connect(
                address: String,
                send: Flow<String>,
            ) = flow {
                network.online.value = false
                emit(SocketEvent.Refused(status = 429, retryAfter = 1.minutes))
                network.online.value = true
                awaitCancellation()
            }
        }

    @Test
    fun `2_3 a network that is back at once does not leave Offline on the screen`() =
        runTest {
            val livePrice =
                LivePrice(
                    socket = socket,
                    network = network,
                    time = testScheduler.timeSource,
                    dispatcher = StandardTestDispatcher(testScheduler),
                    random = Random(1),
                    symbol = "BTCUSDT",
                )

            livePrice.enterForeground()
            advanceTimeBy(5.seconds)
            val shown = livePrice.shown.value
            livePrice.enterBackground()

            assertIs<PriceStatus.Busy>(shown.status)
        }
}
