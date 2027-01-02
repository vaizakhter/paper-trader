package io.github.vaizakhter.papertrader.app

import io.github.vaizakhter.papertrader.chart.CandleStore
import io.github.vaizakhter.papertrader.chart.SavedCandles
import io.github.vaizakhter.papertrader.price.CandleUpdate
import io.github.vaizakhter.papertrader.storage.Ledger
import io.github.vaizakhter.papertrader.storage.SavedCandle
import kotlin.time.Instant

internal class LedgerCandles(
    private val ledger: Ledger,
) : CandleStore {
    override suspend fun read(interval: String): SavedCandles? =
        ledger.readCandles(interval)?.let { saved ->
            SavedCandles(saved.fetchedAt, saved.candles.map { it.toUpdate(interval) })
        }

    override suspend fun save(
        interval: String,
        candles: List<CandleUpdate>,
        fetchedAt: Instant,
    ): Boolean = ledger.saveCandles(interval, candles.map { it.toSaved() }, fetchedAt)
}

private fun SavedCandle.toUpdate(interval: String) =
    CandleUpdate(
        interval = interval,
        start = start,
        open = open,
        high = high,
        low = low,
        close = close,
        volume = volume,
        trades = trades,
        finished = finished,
    )

private fun CandleUpdate.toSaved() =
    SavedCandle(
        start = start,
        open = open,
        high = high,
        low = low,
        close = close,
        volume = volume,
        trades = trades,
        finished = finished,
    )
