package io.github.vaizakhter.papertrader.chart

import kotlin.test.Test
import kotlin.test.assertEquals

class ChartStatesTest {
    private val table =
        """
        | State | Shown | Hide | LoadOK | LoadFailed | IntervalChanged | GapFound | Retry | LiveCandle |
        | Hidden | Loading / Refreshing | - | - | - | - | - | - | - |
        | Loading | - | Hidden | Ready | Failed | Loading / Refreshing | - | - | Loading |
        | Refreshing | - | Hidden | Ready | Outdated | Loading / Refreshing | - | - | Refreshing |
        | Ready | - | Hidden | - | - | Loading / Refreshing | Refreshing | - | Ready |
        | Outdated | - | Hidden | - | - | Loading / Refreshing | - | Refreshing | - |
        | Failed | - | Hidden | - | - | Loading / Refreshing | - | Loading | - |
        """.trimIndent().lines().map {
            it.trim('|', ' ').split(" | ")
        }

    private val states =
        mapOf(
            "Hidden" to ChartState.Hidden,
            "Loading" to ChartState.Loading,
            "Refreshing" to ChartState.Refreshing,
            "Ready" to ChartState.Ready,
            "Outdated" to ChartState.Outdated,
            "Failed" to ChartState.Failed,
        )

    private fun events(name: String) =
        when (name) {
            "Shown" -> listOf(false, true).map { ChartEvent.Shown(saved = it) }
            "Hide" -> listOf(ChartEvent.Hide)
            "LoadOK" -> listOf(ChartEvent.LoadOk)
            "LoadFailed" -> listOf(ChartEvent.LoadFailed)
            "IntervalChanged" -> listOf(false, true).map { ChartEvent.IntervalChanged(saved = it) }
            "GapFound" -> listOf(ChartEvent.GapFound)
            "Retry" -> listOf(ChartEvent.Retry)
            "LiveCandle" -> listOf(ChartEvent.LiveCandle)
            else -> error("Unknown event $name")
        }

    private fun expected(
        cell: String,
        event: ChartEvent,
        state: ChartState,
    ): ChartState =
        when {
            cell == "-" -> {
                state
            }

            cell == "Loading / Refreshing" -> {
                val saved =
                    when (event) {
                        is ChartEvent.Shown -> event.saved

                        is ChartEvent.IntervalChanged -> event.saved

                        ChartEvent.Hide,
                        ChartEvent.LoadOk,
                        ChartEvent.LoadFailed,
                        ChartEvent.GapFound,
                        ChartEvent.Retry,
                        ChartEvent.LiveCandle,
                        -> error("The event has no saved candles")
                    }
                if (saved) ChartState.Refreshing else ChartState.Loading
            }

            else -> {
                states.getValue(cell)
            }
        }

    @Test
    fun `3_2 every event in every state gives the next state of the table`() {
        val names = table.first().drop(1)
        for ((row, state) in table.drop(1).zip(table.drop(1).map { states.getValue(it.first()) })) {
            for ((name, cell) in names.zip(row.drop(1))) {
                for (event in events(name)) {
                    assertEquals(
                        expected(cell, event, state),
                        nextChart(state, event),
                        "${row.first()}, $event",
                    )
                }
            }
        }
    }
}
