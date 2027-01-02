package io.github.vaizakhter.papertrader.app

import io.github.vaizakhter.papertrader.money.Price
import io.github.vaizakhter.papertrader.storage.LastPrice
import io.github.vaizakhter.papertrader.storage.Ledger
import io.github.vaizakhter.papertrader.storage.OrderRequest
import io.github.vaizakhter.papertrader.storage.Reason
import io.github.vaizakhter.papertrader.storage.SaveResult
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.seconds

enum class SaveBehavior {
    Real,
    Takes4Seconds,
    Fails,
    Unknown,
}

// Scenario edge only: real saving with a delay, a refusal or an unclear result (F-91, F-92).
internal class ScenarioLedger(
    private val ledger: Ledger,
    private val behavior: SaveBehavior,
) : Ledger {
    override val wallet get() = ledger.wallet

    override suspend fun open() = ledger.open()

    override suspend fun startFresh() = ledger.startFresh()

    override suspend fun find(id: String) = ledger.find(id)

    override suspend fun saveLastPrice(last: LastPrice) = ledger.saveLastPrice(last)

    override fun close() = ledger.close()

    override suspend fun save(
        order: OrderRequest,
        price: Price?,
    ): SaveResult =
        when (behavior) {
            SaveBehavior.Real -> {
                ledger.save(order, price)
            }

            SaveBehavior.Takes4Seconds -> {
                delay(4.seconds)
                ledger.save(order, price)
            }

            SaveBehavior.Fails -> {
                SaveResult.NotFilled(Reason.SaveFailed)
            }

            SaveBehavior.Unknown -> {
                SaveResult.Unknown
            }
        }
}
