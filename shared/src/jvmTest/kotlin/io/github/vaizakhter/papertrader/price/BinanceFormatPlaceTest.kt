package io.github.vaizakhter.papertrader.price

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

class BinanceFormatPlaceTest {
    // Texts of 2.8 that only Binance uses. Comments may name them, so only strings are searched.
    private val binanceText =
        Regex(""""[^"\n]*(aggTrade|kline|serverShutdown|binance\.(vision|com))[^"\n]*"""")

    private val filesWithBinanceText =
        File("src")
            .walkTopDown()
            .filter { it.extension == "kt" && it.path.contains(Regex("""src/\w+Main/""")) }
            .filter { binanceText.containsMatchIn(it.readText()) }
            .toList()

    // L-22, and "Where goes what" in CLAUDE.md: in one message file. The folder `chart/` may have
    // its own for REST candles.
    @Test
    fun `L-22 Binance's format is in one file of the price part`() {
        assertEquals(1, filesWithBinanceText.count { it.parentFile.name == "price" })
    }

    @Test
    fun `L-22 no other part knows Binance's format`() {
        val others = filesWithBinanceText.filter { it.parentFile.name !in setOf("price", "chart") }

        assertEquals(emptyList(), others)
    }
}
