package io.github.vaizakhter.papertrader.storage

import io.github.vaizakhter.papertrader.money.Cents
import io.github.vaizakhter.papertrader.money.Price
import io.github.vaizakhter.papertrader.money.Satoshis
import org.junit.Rule
import org.junit.rules.Timeout
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Instant

internal abstract class SavedDataTest {
    // The limit of runTest cannot stop a loop that never suspends.
    @get:Rule
    val timeLimit: Timeout = Timeout.seconds(30)

    // B-3: $10,000.00 and 0 BTC.
    protected val newUser = Wallet(usd = Cents(1_000_000), btc = Satoshis(0), lastPrice = null)
    protected val lastPrice =
        LastPrice(Price(5_107_505), Instant.parse("2026-12-31T14:32:08.123Z"))

    private val parent: File = Files.createTempDirectory("saved-data").toFile()

    @AfterTest
    fun deleteFiles() {
        parent.walk().forEach { it.setWritable(true) }
        parent.deleteRecursively()
    }

    protected fun newPhone(): TestPhone =
        TestPhone(Files.createTempDirectory(parent.toPath(), "phone").toFile())

    protected suspend fun phoneWithLastPrice(): TestPhone {
        val phone = newPhone()
        val ledger = testLedger(phone)
        assertEquals(OpenResult.Ready, ledger.open())
        assertTrue(ledger.saveLastPrice(lastPrice))
        phone.closeApp()
        return phone
    }

    protected suspend fun damagedPhone(): TestPhone =
        phoneWithLastPrice().also { damage(it.database) }

    protected fun damage(database: File) {
        database.writeText("This is not a database. ".repeat(1_000))
    }
}
