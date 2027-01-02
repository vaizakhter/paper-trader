package io.github.vaizakhter.papertrader.chart

import io.github.vaizakhter.papertrader.money.germany
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.time.Instant

class InformationLineTest {
    private val size = ChartSize(width = 100.0, height = 400.0, pixel = 0.5)
    private val view = newestView((0..99).map { candleAt(it) })
    private val held = view.after(TouchEvent.Held(50.0))

    // 14:32 in Germany.
    private val updatedAt = Instant.parse("2026-12-31T13:32:08Z")
    private val states =
        listOf(
            ChartState.Hidden,
            ChartState.Loading,
            ChartState.Refreshing,
            ChartState.Ready,
            ChartState.Outdated,
            ChartState.Failed,
        )

    private fun ChartView.after(event: TouchEvent) = nextView(this, event, size)

    private fun line(
        view: ChartView,
        state: ChartState,
        at: Instant? = updatedAt,
    ) = view.informationLine(state, at, size, germany)

    @Test
    fun `C-38 only refreshing and outdated show when the candles were updated`() {
        val lines = states.associateWith { line(view, it) }.filterValues { it != null }

        assertEquals(
            mapOf(
                ChartState.Refreshing to InformationLine.Refreshing("14:32"),
                ChartState.Outdated to InformationLine.CouldNotRefresh("14:32"),
            ),
            lines,
        )
    }

    @Test
    fun `C-38 the crosshair wins in every state`() {
        for (state in states) {
            val shown = assertIs<InformationLine.Candle>(line(held, state))
            assertEquals(held.crosshairTexts(size, germany), shown.texts)
        }
    }

    @Test
    fun `C-38 without a known time there is no line`() {
        assertNull(line(view, ChartState.Refreshing, at = null))
    }
}
