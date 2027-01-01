package io.github.vaizakhter.papertrader.storage

import io.github.vaizakhter.papertrader.money.Cents
import io.github.vaizakhter.papertrader.money.Price
import io.github.vaizakhter.papertrader.money.Satoshis
import kotlinx.coroutines.test.runTest
import java.io.File
import java.sql.SQLException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes

// Source: the tables of version 1, as they were before version 2 added the candle table.
private val VERSION_1_TABLES =
    listOf(
        """
        CREATE TABLE sampleOpening (
            id INTEGER PRIMARY KEY AUTOINCREMENT
        )
        """,
        """
        CREATE TABLE orders (
            number INTEGER PRIMARY KEY,
            id TEXT NOT NULL UNIQUE CHECK (id != ''),
            status TEXT NOT NULL,
            reason TEXT,
            side TEXT NOT NULL CHECK (side IN ('buy', 'sell')),
            asked_unit TEXT NOT NULL CHECK (asked_unit IN ('usd', 'btc')),
            asked INTEGER NOT NULL CHECK (asked > 0),
            usd INTEGER,
            btc INTEGER,
            price INTEGER,
            at INTEGER NOT NULL,
            usd_after INTEGER,
            btc_after INTEGER,
            CHECK (
                (
                    status = 'filled' AND reason IS NULL
                    AND usd IS NOT NULL AND usd > 0
                    AND btc IS NOT NULL AND btc > 0
                    AND price IS NOT NULL AND price > 0
                    AND usd_after IS NOT NULL AND usd_after >= 0
                    AND btc_after IS NOT NULL AND btc_after >= 0
                ) OR (
                    status = 'not_filled' AND reason IS NOT NULL
                    AND usd IS NULL AND btc IS NULL AND price IS NULL
                    AND usd_after IS NULL AND btc_after IS NULL
                )
            )
        )
        """,
        """
        CREATE TABLE wallet (
            usd INTEGER NOT NULL CHECK (usd >= 0),
            btc INTEGER NOT NULL CHECK (btc >= 0),
            last_price INTEGER,
            last_price_at INTEGER
        )
        """,
    )

internal class UpgradeDatabaseTest : OrdersTest() {
    private val firstAt = lastPrice.at - 10.minutes

    // $500 buys 0.00978951 BTC at $51,075.05, and 0.005 BTC sells for $255.37 (F-15).
    private val orders =
        listOf(
            filled("first", "buy", "usd", asked = 50_000, minute = 0)
                .copy(usd = 50_000, btc = 978_951, usdAfter = 950_000, btcAfter = 978_951),
            notFilled("second", "under_minimum", asked = 499, minute = 1),
            filled("third", "sell", "btc", asked = 500_000, minute = 2)
                .copy(usd = 25_537, btc = 500_000, usdAfter = 975_537, btcAfter = 478_951),
            notFilled("fourth", "price_lost", asked = 60_000, minute = 3),
            filled("fifth", "buy", "usd", asked = 50_000, minute = 4)
                .copy(usd = 50_000, btc = 978_951, usdAfter = 925_537, btcAfter = 1_457_902),
        )

    private val laterPrice = lastPrice.copy(price = Price(5_110_000))
    private val wallet = Wallet(Cents(925_537), Satoshis(1_457_902), laterPrice)

    @Test
    fun `X-12 a version 1 file with orders is upgraded and keeps every value`() =
        runTest {
            val phone = version1Phone()
            val before = readCells(phone.database)
            assertEquals(orders, orderRows(phone.database))
            assertEquals(wallet, savedWallet(phone.database))

            assertUpgrades(Trader(phone), before, "Without a failure")
        }

    @Test
    fun `X-12 a disk that fails at any step of an upgrade changes no order and a retry works`() =
        runTest {
            val steps = upgradeSteps()
            assertAroundNewTable(steps)

            steps.forEachIndexed { index, failing ->
                val case = "Failed at $index: $failing"
                val phone = version1Phone()
                val before = readCells(phone.database)
                val trader = Trader(phone)
                var seen = 0
                trader.files.onStep = {
                    if (seen++ == index) throw SQLException("The disk fails in this test")
                }

                assertEquals(OpenResult.CannotOpen, trader.ledger.open(), case)

                assertEquals(null, trader.ledger.wallet.value, case)
                assertEquals(before, readCells(phone.database), case)
                trader.files.onStep = {}
                assertUpgrades(trader, before, case)
            }
        }

    @Test
    fun `X-12 the app killed at any step of an upgrade keeps every order`() =
        runTest {
            val phone = version1Phone()
            val before = readCells(phone.database)
            val trader = Trader(phone)
            val killed = mutableListOf<Pair<Step, TestPhone>>()
            trader.files.onStep = { killed += it to phone.killedNow() }

            assertEquals(OpenResult.Ready, trader.ledger.open())

            assertAroundNewTable(killed.map { (step, _) -> step })
            killed.forEachIndexed { index, (step, image) ->
                assertUpgrades(Trader(image), before, "Killed at $index: $step")
            }
        }

    @Test
    fun `C-3 the candle table of an upgraded file is the same as in a new file`() =
        runTest {
            val upgraded = version1Phone()
            val new = newPhone()
            for (phone in listOf(upgraded, new)) {
                assertEquals(OpenResult.Ready, testLedger(phone).open())
                phone.closeApp()
            }

            val expected = candleDefinitions(new.database)
            assertTrue(expected.isNotEmpty())
            assertEquals(expected, candleDefinitions(upgraded.database))
        }

    private fun version1Phone(): TestPhone {
        val phone = newPhone()
        val database = File(phone.folder, DATABASE_NAME)
        withDatabase(database) {
            it.execute("PRAGMA journal_mode = WAL")
            VERSION_1_TABLES.forEach { table -> it.execute(table.trimIndent()) }
            it.execute(
                "INSERT INTO wallet VALUES (1000000, 0, ${laterPrice.price.cents}, " +
                    "${laterPrice.at.toEpochMilliseconds()})",
            )
            it.execute("PRAGMA user_version = 1")
        }
        saveRows(database, orders.asSequence(), wallet.usd.value, wallet.btc.value)
        return phone
    }

    private suspend fun upgradeSteps(): List<Step> {
        val phone = version1Phone()
        val trader = Trader(phone)
        val steps = mutableListOf<Step>()
        trader.files.onStep = { steps += it }
        assertEquals(OpenResult.Ready, trader.ledger.open())
        phone.closeApp()
        return steps
    }

    private fun assertAroundNewTable(steps: List<Step>) {
        val made = steps.indexOfFirst { it.done && it.sql.startsWith("CREATE TABLE candle") }
        assertTrue(made > 1, "No step before the candle table: $steps")
        assertTrue(steps.drop(made).any { it.isSaved }, "No save after the candle table: $steps")
    }

    private suspend fun assertUpgrades(
        trader: Trader,
        before: List<Cell>,
        case: String,
    ) {
        assertEquals(OpenResult.Ready, trader.ledger.open(), case)
        trader.assertWallet(wallet, case)
        trader.phone.closeApp()
        val database = trader.phone.database
        val version = withDatabase(database) { it.executeQuery("PRAGMA user_version").getInt(1) }
        assertEquals(2, version, case)
        assertEquals(before, readCells(database), case)
        assertTrue(candleDefinitions(database).isNotEmpty(), "No candle table. $case")
    }

    private fun candleDefinitions(database: File): List<List<String?>> =
        withDatabase(database) {
            val rows =
                it.executeQuery(
                    "SELECT type, name, sql FROM sqlite_master WHERE tbl_name = 'candle' " +
                        "ORDER BY type, name",
                )
            buildList {
                while (rows.next()) add((1..3).map { column -> rows.getString(column) })
            }
        }

    private fun filled(
        id: String,
        side: String,
        unit: String,
        asked: Long,
        minute: Int,
    ) = OrderRow(
        id = id,
        status = "filled",
        reason = null,
        side = side,
        unit = unit,
        asked = asked,
        price = price.cents,
        at = (firstAt + minute.minutes).toEpochMilliseconds(),
    )

    private fun notFilled(
        id: String,
        reason: String,
        asked: Long,
        minute: Int,
    ) = OrderRow(
        id = id,
        status = "not_filled",
        reason = reason,
        side = "buy",
        unit = "usd",
        asked = asked,
        at = (firstAt + minute.minutes).toEpochMilliseconds(),
    )
}
