package io.github.vaizakhter.papertrader.app

import io.github.vaizakhter.papertrader.money.Side
import io.github.vaizakhter.papertrader.money.unitedStates
import io.github.vaizakhter.papertrader.orders.PriceFeed
import io.github.vaizakhter.papertrader.storage.TestPhone
import io.github.vaizakhter.papertrader.storage.testLedger
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.TimeSource

@OptIn(ExperimentalCoroutinesApi::class)
class TicketNowTest {
    private val folder: File = Files.createTempDirectory("now").toFile()

    @AfterTest
    fun deleteFolder() {
        folder.deleteRecursively()
    }

    private fun app(
        time: TimeSource.WithComparableMarks,
        dispatcher: CoroutineDispatcher,
    ): PaperTrader {
        val phone = TestPhone(folder)
        phone.dispatcher = dispatcher
        val livePrice = PriceFeed(time, dispatcher).livePrice
        return PaperTrader(testLedger(phone), livePrice, phone.clock, unitedStates, dispatcher) {}
    }

    // F-50: a letter is ignored, so the state stays equal and its flow says nothing.
    @Test
    fun `F-50 the answer has every edit made before it, also an ignored letter`() =
        runTest {
            val app = app(testScheduler.timeSource, StandardTestDispatcher(testScheduler))
            app.openTicket(Side.Buy)
            app.typeAmount("5")
            app.typeAmount("50")
            app.typeAmount("50a")

            val answer = async { app.ticketNow() }
            runCurrent()

            assertEquals(TicketNumber.Exact("50"), answer.await()?.field)
            app.close()
        }

    // This thread is the screen's. The app changes the ticket on another one.
    @Test
    fun `F-50 on real threads the answer is never older than the newest edit`() =
        runBlocking {
            val app = app(TimeSource.Monotonic, Dispatchers.Default)
            app.openTicket(Side.Buy)

            repeat(2_000) { typed ->
                val other = launch(Dispatchers.Default) { app.changeRegion(unitedStates) }
                app.typeAmount("$typed")

                assertEquals(TicketNumber.Exact("$typed"), app.ticketNow()?.field)
                other.join()
            }
            app.close().join()
        }
}
