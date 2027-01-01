package io.github.vaizakhter.papertrader.fakes

import io.github.vaizakhter.papertrader.app.DataProblem
import io.github.vaizakhter.papertrader.app.HomeState
import io.github.vaizakhter.papertrader.app.PaperTrader
import io.github.vaizakhter.papertrader.app.Portfolio
import io.github.vaizakhter.papertrader.app.createPaperTrader
import io.github.vaizakhter.papertrader.price.PriceStatus
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import platform.Foundation.NSFileManager
import platform.Foundation.NSHomeDirectory
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalForeignApi::class)
class RestartAppTest {
    private val files = NSFileManager.defaultManager
    private val support = NSHomeDirectory() + "/Library/Application Support/"

    @BeforeTest
    @AfterTest
    fun deleteFiles() {
        for (path in listOf("scenarios", "old-data", "paper-trader.db")) {
            for (end in listOf("", "-wal", "-shm")) {
                files.removeItemAtPath("$support$path$end", null)
            }
        }
    }

    @Test
    fun `K-7 a restart closes the old logic`() =
        runBlocking {
            val old = createPaperTrader()

            val new = restartApp(old, DatabaseChoice.OPENS)
            old.enterForeground()
            new.openAndWait()

            assertEquals(Portfolio.Loading, old.home.value.portfolio)
            assertFalse(files.fileExistsAtPath(support + "paper-trader.db"))
        }

    // F-73: a new user. The price is from "Worked money examples".
    @Test
    fun `F-92 a scenario opens only debug sqlite and its price is live without Binance`() =
        runBlocking {
            val app = restartApp(createPaperTrader(), DatabaseChoice.OPENS)

            app.enterForeground()
            val home =
                inTime { app.home.first { it.card.status == PriceStatus.Live && it.isOpened() } }
            app.close().join()

            assertEquals("$10,000.00", assertIs<Portfolio.Ready>(home.portfolio).total)
            assertEquals(
                5_107_505,
                home.card.price
                    ?.filter { it.isDigit() }
                    ?.toInt(),
            )
            assertTrue(files.fileExistsAtPath(support + "scenarios/debug.sqlite"))
            assertFalse(files.fileExistsAtPath(support + "paper-trader.db"))
        }

    @Test
    fun `F-91 each database problem comes from the file and Try again finds it again`() =
        runBlocking {
            val expected =
                mapOf(
                    DatabaseChoice.DOES_NOT_OPEN to DataProblem.CannotOpen,
                    DatabaseChoice.DOES_NOT_MATCH to DataProblem.DoesNotMatch,
                )
            for ((choice, problem) in expected) {
                val app = restartApp(createPaperTrader(), choice)
                val first = app.openAndWait()
                app.tryAgain()
                inTime { app.home.first { it.portfolio == Portfolio.Loading } }
                val second = inTime { app.home.first { it.isOpened() } }.portfolio
                app.close().join()

                assertEquals(List(2) { Portfolio.Failed(problem) }, listOf(first, second))
            }
        }

    // The real app finishes any move it finds in its own old-data, so a scenario may not use that.
    @Test
    fun `F-92 F-35 Start fresh in a scenario keeps its old files away from the real ones`() =
        runBlocking {
            val app = restartApp(createPaperTrader(), DatabaseChoice.DOES_NOT_MATCH)
            app.openAndWait()

            app.startFresh()
            val fresh = inTime { app.home.first { it.portfolio is Portfolio.Ready } }.portfolio
            app.close().join()

            assertEquals("$10,000.00", assertIs<Portfolio.Ready>(fresh).usd)
            assertTrue(files.fileExistsAtPath(support + "scenarios/old-data"))
            assertFalse(files.fileExistsAtPath(support + "old-data"))
        }

    private fun HomeState.isOpened() = portfolio != Portfolio.Loading

    private suspend fun PaperTrader.openAndWait(): Portfolio {
        enterForeground()
        return inTime { home.first { it.isOpened() } }.portfolio
    }

    private suspend fun <T> inTime(action: suspend () -> T): T =
        withContext(Dispatchers.Default) { withTimeout(10.seconds) { action() } }
}
