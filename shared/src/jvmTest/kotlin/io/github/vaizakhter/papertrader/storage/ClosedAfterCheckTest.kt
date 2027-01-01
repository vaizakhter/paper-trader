package io.github.vaizakhter.papertrader.storage

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

internal class ClosedAfterCheckTest : OrdersTest() {
    @Test
    fun `X-16 a database that does not match is closed`() =
        runTest {
            val phone = openTrader().phone
            phone.closeApp()
            changeWallet(phone.database, "usd = usd + 1")

            assertEquals(OpenResult.DoesNotMatch, testLedger(phone).open())

            assertEquals(true, phone.drivers.single().closedInPlace)
        }
}
