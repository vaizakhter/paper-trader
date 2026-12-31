package io.github.vaizakhter.papertrader.app

import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import io.github.vaizakhter.papertrader.storage.PaperTraderDatabase
import io.github.vaizakhter.papertrader.storage.SampleOpenings
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import java.io.File
import java.util.Properties
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PaperTraderTest {
    private val file = File.createTempFile("sample", ".db").apply { delete() }

    @AfterTest
    fun deleteFile() {
        file.delete()
    }

    @Test
    fun `K-15 the saved row is still there when the app opens again`() =
        runTest {
            assertEquals(SampleState.Opened(times = 1), openApp())
            assertEquals(SampleState.Opened(times = 2), openApp())
        }

    @Test
    fun `K-6 a damaged database gives a failed state and does not crash`() =
        runTest {
            file.writeText("This is not a database. ".repeat(100))

            assertEquals(SampleState.Failed, openApp())
        }

    @Test
    fun `K-7 closing the app closes the network`() =
        runTest {
            var closed = false
            val app =
                PaperTrader({ closed = true }, StandardTestDispatcher(testScheduler)) {
                    error("The database is not opened in this test")
                }

            app.close()

            assertTrue(closed)
        }

    private suspend fun TestScope.openApp(): SampleState {
        var driver: SqlDriver? = null
        val app =
            PaperTrader({}, StandardTestDispatcher(testScheduler)) {
                val opened =
                    JdbcSqliteDriver(
                        "jdbc:sqlite:${file.path}",
                        Properties(),
                        PaperTraderDatabase.Schema,
                    )
                driver = opened
                SampleOpenings(opened)
            }
        app.open()
        val state = app.state.first { it != SampleState.Loading }
        app.close()
        driver?.close()
        return state
    }
}
