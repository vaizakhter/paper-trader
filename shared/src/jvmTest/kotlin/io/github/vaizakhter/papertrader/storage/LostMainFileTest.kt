package io.github.vaizakhter.papertrader.storage

import kotlinx.coroutines.test.runTest
import java.io.File
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse

internal class LostMainFileTest : OrdersTest() {
    private val waysToLose =
        mapOf<String, (File) -> Unit>(
            "missing" to { it.delete() },
            "empty" to { it.writeBytes(ByteArray(0)) },
        )

    @Test
    fun `F-27 a lost main file with trades in the wal file does not open and nothing changes`() =
        runTest {
            for ((case, lose) in waysToLose) {
                val phone = killedAfterTrades()
                val main = File(phone.folder, DATABASE_NAME)
                val content = main.readBytes()
                val rows = orderRows(phone.killedNow().database)
                lose(main)
                val wal = walOf(phone).readBytes()
                val ledger = testLedger(phone)

                repeat(2) {
                    assertEquals(OpenResult.CannotOpen, ledger.open(), case)
                    assertEquals(null, ledger.wallet.value, case)
                }

                assertEquals(0, main.length(), case)
                assertContentEquals(wal, walOf(phone).readBytes(), case)
                assertFalse(phone.oldData.exists(), case)
                main.writeBytes(content)
                assertEquals(OpenResult.Ready, ledger.open(), case)
                assertEquals(replay(rows), ledger.wallet.value, case)
                assertEquals(rows, orderRows(phone.database), case)
                phone.closeApp()
            }
        }

    @Test
    fun `F-35 Start fresh after a lost main file keeps the wal file`() =
        runTest {
            for ((case, lose) in waysToLose) {
                val phone = killedAfterTrades()
                lose(File(phone.folder, DATABASE_NAME))
                val wal = walOf(phone).readBytes()
                val ledger = testLedger(phone)
                assertEquals(OpenResult.CannotOpen, ledger.open(), case)

                assertEquals(OpenResult.Ready, ledger.startFresh(), case)

                assertEquals(newUser, ledger.wallet.value, case)
                val old = File(oldSet(phone), "$DATABASE_NAME-wal")
                assertContentEquals(wal, old.readBytes(), case)
                phone.closeApp()
            }
        }

    // A -wal file without data holds nothing to lose, so F-27 does not apply and B-3 does.
    @Test
    fun `B-3 an empty main file and an empty wal file start a new user`() =
        runTest {
            val phone = newPhone()
            File(phone.folder, DATABASE_NAME).createNewFile()
            walOf(phone).createNewFile()
            val ledger = testLedger(phone)

            assertEquals(OpenResult.Ready, ledger.open())

            assertEquals(newUser, ledger.wallet.value)
        }

    @Test
    fun `F-35 Start fresh cut off at any move keeps every trade in one folder`() =
        runTest {
            val phone = killedAfterTrades()
            val rows = orderRows(phone.killedNow().database)
            val killed = mutableListOf<TestPhone>()
            phone.beforeEachMove = { killed += phone.killedNow() }
            assertEquals(OpenResult.Ready, testLedger(phone).startFresh())
            killed += phone.killedNow()

            val untouched = testLedger(killed.first())
            assertEquals(OpenResult.Ready, untouched.open())
            assertEquals(replay(rows), untouched.wallet.value)
            // The main, -wal and -shm files, the rename of their folder, and the end.
            assertEquals(5, killed.size)
            killed.drop(1).forEachIndexed { index, image ->
                val case = "Killed after move ${index + 1}"
                val ledger = testLedger(image)
                assertEquals(OpenResult.Ready, ledger.open(), case)
                assertEquals(newUser, ledger.wallet.value, case)
                assertEquals(rows, orderRows(File(oldSet(image), DATABASE_NAME)), case)
                assertEquals(emptyList(), orderRows(image.database), case)
                image.closeApp()
            }
            phone.closeApp()
        }

    // A clean close moves the trades into the main file, so only a killed app leaves them behind.
    private suspend fun killedAfterTrades(): TestPhone {
        val trader = openTrader()
        trader.fill(buy(usd(50_000)), price)
        trader.fill(sell(usd(20_000)), price)
        trader.ledger.save(buy(usd(499)), price)
        return trader.phone.killedNow().also { trader.phone.closeApp() }
    }

    private fun walOf(phone: TestPhone) = File(phone.folder, "$DATABASE_NAME-wal")

    private fun oldSet(phone: TestPhone): File =
        phone.oldData
            .listFiles()
            .orEmpty()
            .single()
}
