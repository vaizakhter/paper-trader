package io.github.vaizakhter.papertrader.app

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals

class VersionsTest {
    @Serializable
    private data class Trade(
        val p: String,
        val t: Long,
    )

    @Test
    fun `K-15 the serialization plugin fits the Kotlin version`() {
        val trade = Json.decodeFromString<Trade>("""{"p":"51075.05","t":101}""")

        assertEquals(Trade(p = "51075.05", t = 101), trade)
    }
}
