package io.github.vaizakhter.papertrader.app

import io.github.vaizakhter.papertrader.app.DatabaseEvent.OpenFailed
import io.github.vaizakhter.papertrader.app.DatabaseEvent.OpenOK
import io.github.vaizakhter.papertrader.app.DatabaseEvent.ReadFailed
import io.github.vaizakhter.papertrader.app.DatabaseEvent.ResetConfirmed
import io.github.vaizakhter.papertrader.app.DatabaseEvent.Retry
import io.github.vaizakhter.papertrader.app.DatabaseState.Failed
import io.github.vaizakhter.papertrader.app.DatabaseState.Opening
import io.github.vaizakhter.papertrader.app.DatabaseState.Ready
import kotlin.test.Test
import kotlin.test.assertEquals

internal class DatabaseStateTest {
    private val cannotOpen = Failed(DataProblem.CannotOpen)
    private val doesNotMatch = Failed(DataProblem.DoesNotMatch)

    private val events =
        listOf(
            OpenOK,
            OpenFailed(DataProblem.CannotOpen),
            OpenFailed(DataProblem.DoesNotMatch),
            ReadFailed,
            Retry,
            ResetConfirmed,
        )

    // The table of SM-1, one column for each event above. An ignored event keeps the state.
    private val table =
        mapOf(
            Opening to listOf(Ready, cannotOpen, doesNotMatch, Opening, Opening, Opening),
            Ready to listOf(Ready, Ready, Ready, cannotOpen, Ready, Ready),
            cannotOpen to
                listOf(cannotOpen, cannotOpen, cannotOpen, cannotOpen, Opening, Opening),
            doesNotMatch to
                listOf(doesNotMatch, doesNotMatch, doesNotMatch, doesNotMatch, Opening, Opening),
        )

    @Test
    fun `SM-1 every event in every state gives the state in the table`() {
        for ((state, row) in table) {
            events.zip(row).forEach { (event, expected) ->
                assertEquals(expected, next(state, event), "$event in $state")
            }
        }
    }
}
