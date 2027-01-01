package io.github.vaizakhter.papertrader.storage

import io.github.vaizakhter.papertrader.money.Price
import io.github.vaizakhter.papertrader.money.Satoshis
import io.github.vaizakhter.papertrader.storage.tables.CandlesQueries
import kotlin.time.Instant

internal data class SavedCandle(
    val start: Instant,
    val open: Price,
    val high: Price,
    val low: Price,
    val close: Price,
    val volume: Satoshis,
    val trades: Long,
    val finished: Boolean,
)

internal data class SavedCandleSet(
    val fetchedAt: Instant,
    val candles: List<SavedCandle>,
)

internal class SavedCandles(
    private val queries: CandlesQueries,
) {
    // Each driver throws its own kind of exception (K-6).
    fun read(interval: String): SavedCandleSet? =
        try {
            val rows = queries.byInterval(interval).executeAsList()
            val fetchedAt = rows.firstOrNull()?.fetched_at ?: return null
            if (rows.any { it.fetched_at != fetchedAt }) return null
            val candles = ArrayList<SavedCandle>(rows.size)
            for (row in rows) {
                val finished =
                    when (row.finished) {
                        0L -> false
                        1L -> true
                        else -> return null
                    }
                candles +=
                    SavedCandle(
                        start = Instant.fromEpochMilliseconds(row.start),
                        open = Price(row.open_),
                        high = Price(row.high),
                        low = Price(row.low),
                        close = Price(row.close),
                        volume = Satoshis(row.volume),
                        trades = row.trades,
                        finished = finished,
                    )
            }
            SavedCandleSet(Instant.fromEpochMilliseconds(fetchedAt), candles)
        } catch (_: Exception) {
            null
        }

    // Each driver throws its own kind of exception (K-6).
    fun save(
        interval: String,
        candles: List<SavedCandle>,
        fetchedAt: Instant,
    ): Boolean =
        try {
            val at = fetchedAt.toEpochMilliseconds()
            queries.transaction {
                queries.deleteInterval(interval)
                for (candle in candles) {
                    queries.insert(
                        interval = interval,
                        start = candle.start.toEpochMilliseconds(),
                        `open` = candle.open.cents,
                        high = candle.high.cents,
                        low = candle.low.cents,
                        close = candle.close.cents,
                        volume = candle.volume.value,
                        trades = candle.trades,
                        finished = if (candle.finished) 1L else 0L,
                        fetchedAt = at,
                    )
                }
            }
            true
        } catch (_: Exception) {
            false
        }
}
