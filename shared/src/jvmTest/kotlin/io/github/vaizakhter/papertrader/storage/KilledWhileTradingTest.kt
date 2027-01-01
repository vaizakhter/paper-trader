package io.github.vaizakhter.papertrader.storage

import io.github.vaizakhter.papertrader.money.Price
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.rules.Timeout
import java.io.File
import java.nio.file.Files
import java.util.concurrent.Callable
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.random.Random
import kotlin.random.nextInt
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private val long = System.getenv("LONG_TESTS") == "true"
private const val APPS_AT_ONCE = 4

/** MT-6. */
internal class KilledWhileTradingTest {
    @get:Rule
    val timeLimit: Timeout = Timeout.seconds(if (long) 600 else 60)

    private val parent = Files.createTempDirectory("killed-while-trading").toFile()
    private val processes = ConcurrentLinkedQueue<Process>()

    @AfterTest
    fun cleanUp() {
        processes.forEach { it.destroyForcibly().waitFor() }
        parent.deleteRecursively()
    }

    @Test
    fun `M-8 every trade reported as saved is there after the process is killed`() {
        val kills = (if (long) 200 else 8) / APPS_AT_ONCE
        val seed = Random.nextLong()
        println("Seed of the kills: $seed")
        val threads = Executors.newFixedThreadPool(APPS_AT_ONCE)
        try {
            val apps =
                List(APPS_AT_ONCE) { app ->
                    Callable { runBlocking { killAgainAndAgain(app, kills, Random(seed + app)) } }
                }
            assertEquals(APPS_AT_ONCE * kills, threads.invokeAll(apps).sumOf { it.get() })
        } finally {
            threads.shutdownNow()
        }
    }

    private suspend fun killAgainAndAgain(
        app: Int,
        kills: Int,
        random: Random,
    ): Int {
        val folder = File(parent, "app$app").apply { mkdirs() }
        var known = emptyList<OrderRow>()
        repeat(kills) { kill ->
            val case = "App $app, kill $kill"
            val reported = tradeUntilKilled(folder, random)

            val phone = TestPhone(folder)
            val ledger = testLedger(phone)
            assertEquals(OpenResult.Ready, ledger.open(), case)
            val rows = orderRows(phone.database)
            assertEquals(known, rows.take(known.size), case)
            val new = rows.drop(known.size)
            // The kill can come after a save and before its report.
            assertTrue(new.size - reported.size in 0..1, "$case: ${new.size}, $reported")
            assertEquals(reported, new.take(reported.size).map(::report), case)
            assertReplays(rows, ledger.wallet.value, case)
            phone.closeApp()
            known = rows
        }
        return kills
    }

    private fun tradeUntilKilled(
        folder: File,
        random: Random,
    ): List<String> {
        val java = File(System.getProperty("java.home"), "bin/java").path
        val classes = System.getProperty("java.class.path")
        val errors = File(parent, "${folder.name}-errors")
        val process =
            ProcessBuilder(java, "-cp", classes, NonStopTrader::class.java.name, folder.path)
                .redirectError(errors)
                .start()
        processes += process
        val lines = process.inputStream.bufferedReader()
        val reported =
            MutableList(
                random.nextInt(1..8),
            ) { checkNotNull(lines.readLine()) { errors.readText() } }
        // One save takes about 5 ms, so this reaches every moment of it.
        assertFalse(process.waitFor(random.nextLong(8_000), TimeUnit.MICROSECONDS))
        // Process.destroyForcibly also closes the output, and the last reports are still in it.
        process.toHandle().destroyForcibly()
        reported += lines.readLines()
        assertTrue(process.waitFor() != 0)
        return reported
    }

    private fun assertReplays(
        rows: List<OrderRow>,
        wallet: Wallet?,
        case: String,
    ) {
        val model = OrderModel()
        for (row in rows) {
            model.add(row)
            if (row.status == "filled") {
                assertEquals(model.wallet.usd.value, row.usdAfter, case)
                assertEquals(model.wallet.btc.value, row.btcAfter, case)
            }
        }
        assertEquals(model.wallet, wallet, case)
    }
}

private fun report(row: OrderRow) = "${row.id} ${row.status} ${row.side} ${row.asked}"

internal object NonStopTrader {
    @JvmStatic
    fun main(folder: Array<String>) {
        val phone = TestPhone(File(folder.single()))
        val ledger = testLedger(phone)
        runBlocking {
            check(ledger.open() == OpenResult.Ready)
            // An end, for when the test that kills this process is gone.
            repeat(20_000) {
                val amount = usd(Random.nextLong(400, 60_000))
                val order = if (Random.nextBoolean()) buy(amount) else sell(amount)
                val status =
                    when (ledger.save(order, Price(Random.nextLong(5_000_000, 5_200_000)))) {
                        is SaveResult.Filled -> "filled"
                        is SaveResult.NotFilled -> "not_filled"
                        SaveResult.Unknown -> error("The result is unknown")
                    }
                val (_, asked) = askedFor(amount)
                println("${order.id} $status ${sideText(order.side)} $asked")
            }
        }
    }
}
