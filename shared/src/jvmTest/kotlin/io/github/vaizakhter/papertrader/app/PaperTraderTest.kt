package io.github.vaizakhter.papertrader.app

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import io.github.vaizakhter.papertrader.storage.PaperTraderDatabase
import io.github.vaizakhter.papertrader.storage.SampleOpenings
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import java.io.File
import java.util.Properties
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

class PaperTraderTest {
    private val file = File.createTempFile("sample", ".db").apply { delete() }

    @AfterTest
    fun deleteFile() {
        file.delete()
    }

    @Test
    fun `K-15 the saved row is still there when the app opens again`() =
        runTest {
            val databaseDispatcher = StandardTestDispatcher(testScheduler)

            suspend fun openApp(): SampleState {
                val driver =
                    JdbcSqliteDriver(
                        "jdbc:sqlite:${file.path}",
                        Properties(),
                        PaperTraderDatabase.Schema,
                    )
                val app =
                    PaperTrader(AutoCloseable {}, databaseDispatcher) { SampleOpenings(driver) }
                app.open()
                val opened = app.state.first { it is SampleState.Opened }
                app.close()
                driver.close()
                return opened
            }

            assertEquals(SampleState.Opened(times = 1), openApp())
            assertEquals(SampleState.Opened(times = 2), openApp())
        }
}
