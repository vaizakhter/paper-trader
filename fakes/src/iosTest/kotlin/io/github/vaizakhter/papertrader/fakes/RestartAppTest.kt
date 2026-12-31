package io.github.vaizakhter.papertrader.fakes

import io.github.vaizakhter.papertrader.app.PaperTrader
import io.github.vaizakhter.papertrader.app.SampleState
import io.github.vaizakhter.papertrader.app.createPaperTrader
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import platform.Foundation.NSFileManager
import platform.Foundation.NSHomeDirectory
import kotlin.concurrent.Volatile
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RestartAppTest {
    private val folder = NSHomeDirectory() + "/Library/Application Support/databases/"

    @Volatile
    private var oldOpened = false

    @Test
    fun `K-7 a restart closes the old logic`() =
        runTest {
            val old =
                createPaperTrader {
                    oldOpened = true
                    error("No database in this test")
                }

            val new = restartApp(old, DatabaseChoice.DOES_NOT_OPEN)
            old.open()
            new.openAndWait()

            assertFalse(oldOpened)
        }

    @Test
    fun `F-92 a scenario saves in debug sqlite`() =
        runTest {
            deleteScenarioFile()

            val app = restartApp(createPaperTrader(), DatabaseChoice.OPENS)

            assertEquals(SampleState.Opened(times = 1), app.openAndWait())
            assertTrue(NSFileManager.defaultManager.fileExistsAtPath(folder + "debug.sqlite"))
            deleteScenarioFile()
        }

    private suspend fun PaperTrader.openAndWait(): SampleState {
        open()
        return state.first { it != SampleState.Loading }.also { close() }
    }

    @OptIn(ExperimentalForeignApi::class)
    private fun deleteScenarioFile() {
        for (end in listOf("", "-wal", "-shm")) {
            NSFileManager.defaultManager.removeItemAtPath(folder + "debug.sqlite" + end, null)
        }
    }
}
