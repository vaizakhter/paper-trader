package io.github.vaizakhter.papertrader.app

import io.github.vaizakhter.papertrader.money.Amount
import io.github.vaizakhter.papertrader.money.Cents
import io.github.vaizakhter.papertrader.money.Price
import io.github.vaizakhter.papertrader.money.Side
import io.github.vaizakhter.papertrader.storage.LastPrice
import io.github.vaizakhter.papertrader.storage.Ledger
import io.github.vaizakhter.papertrader.storage.OpenResult
import io.github.vaizakhter.papertrader.storage.OrderRequest
import io.github.vaizakhter.papertrader.storage.Reason
import io.github.vaizakhter.papertrader.storage.SaveResult
import io.github.vaizakhter.papertrader.storage.SavedOrder
import io.github.vaizakhter.papertrader.storage.Wallet
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ScenarioLedgerTest {
    private val order =
        OrderRequest("id", Side.Buy, Amount.Usd(Cents(50_000)), wholeBalance = false)

    @Test
    fun `F-60 F-91 a four second save waits before the real save and then saves`() =
        runTest {
            val real = RecordingLedger()
            val ledger = ScenarioLedger(real, SaveBehavior.Takes4Seconds)
            val saving = async { ledger.save(order, Price(5_107_505)) }

            advanceTimeBy(3_999)
            runCurrent()

            assertEquals(0, real.saves)
            assertFalse(saving.isCompleted)
            advanceTimeBy(1)
            runCurrent()
            assertTrue(saving.isCompleted)
            assertEquals(1, real.saves)
        }

    @Test
    fun `F-91 a real save returns its own result without a wait`() =
        runTest {
            val real = RecordingLedger()

            val result = ScenarioLedger(real, SaveBehavior.Real).save(order, Price(5_107_505))

            assertEquals(SaveResult.NotFilled(Reason.PriceLost), result)
            assertEquals(1, real.saves)
        }

    @Test
    fun `F-91 fails returns the save-failed result and never saves`() =
        runTest {
            val real = RecordingLedger()

            val result = ScenarioLedger(real, SaveBehavior.Fails).save(order, Price(5_107_505))

            assertEquals(SaveResult.NotFilled(Reason.SaveFailed), result)
            assertEquals(0, real.saves)
        }

    @Test
    fun `F-91 result unknown returns unknown and never saves`() =
        runTest {
            val real = RecordingLedger()

            val result = ScenarioLedger(real, SaveBehavior.Unknown).save(order, Price(5_107_505))

            assertEquals(SaveResult.Unknown, result)
            assertEquals(0, real.saves)
        }
}

private class RecordingLedger : Ledger {
    var saves = 0
    override val wallet: StateFlow<Wallet?> = MutableStateFlow(null)

    override suspend fun open(): OpenResult = OpenResult.Ready

    override suspend fun startFresh(): OpenResult = OpenResult.Ready

    override suspend fun save(
        order: OrderRequest,
        price: Price?,
    ): SaveResult {
        saves++
        return SaveResult.NotFilled(Reason.PriceLost)
    }

    override suspend fun find(id: String): SavedOrder? = null

    override suspend fun saveLastPrice(last: LastPrice): Boolean = true

    override fun close(): Job = Job()
}
