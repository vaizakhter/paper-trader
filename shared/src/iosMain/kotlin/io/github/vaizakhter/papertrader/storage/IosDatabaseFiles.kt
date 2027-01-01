package io.github.vaizakhter.papertrader.storage

import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.native.NativeSqliteDriver
import co.touchlab.sqliter.DatabaseConfiguration
import co.touchlab.sqliter.DatabaseConnection
import co.touchlab.sqliter.NO_VERSION_CHECK
import co.touchlab.sqliter.getVersion
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileSize
import platform.Foundation.NSUserDomainMask

@OptIn(ExperimentalForeignApi::class)
internal class IosDatabaseFiles(
    override val databaseName: String = DATABASE_NAME,
    chosenFolder: String? = null,
) : DatabaseFiles {
    private val manager = NSFileManager.defaultManager
    private val folder: String by lazy { chosenFolder ?: applicationSupport() }

    private fun applicationSupport(): String {
        val url =
            manager.URLForDirectory(
                NSApplicationSupportDirectory,
                NSUserDomainMask,
                appropriateForURL = null,
                create = true,
                error = null,
            )
        return checkNotNull(url?.path) { "There is no Application Support folder" }
    }

    override fun openDriver(): SqlDriver =
        NativeSqliteDriver(
            DatabaseConfiguration(
                name = databaseName,
                version = NO_VERSION_CHECK,
                create = {},
                extendedConfig = DatabaseConfiguration.Extended(basePath = folder),
                lifecycleConfig =
                    DatabaseConfiguration.Lifecycle(onCreateConnection = ::prepareConnection),
            ),
        )

    // The library sets journal_mode, which changes the file, before the ledger can read the
    // version (X-12). If that fails, the library leaves the connection open, so it is set here.
    // It also opens a second connection, for reading, that the ledger cannot set. The last one
    // to close writes the wal file into the main file, so each one needs F-39 before any error.
    private fun prepareConnection(connection: DatabaseConnection) {
        try {
            connection.rawExecSql("PRAGMA synchronous = FULL")
            connection.rawExecSql("PRAGMA fullfsync = ON")
            val version = connection.getVersion()
            check(version <= PaperTraderDatabase.Schema.version) { "Version $version is newer" }
            connection.rawExecSql("PRAGMA journal_mode = WAL")
        } catch (error: Exception) {
            // The library leaves the connection open after an error here.
            connection.close()
            throw error
        }
    }

    override fun exists(path: String): Boolean = manager.fileExistsAtPath("$folder/$path")

    override fun size(path: String): Long {
        val attributes = manager.attributesOfItemAtPath("$folder/$path", error = null)
        return (attributes?.get(NSFileSize) as? Number)?.toLong() ?: 0
    }

    override fun move(
        from: String,
        to: String,
    ) {
        val target = "$folder/$to"
        manager.createDirectoryAtPath(
            target.substringBeforeLast('/'),
            withIntermediateDirectories = true,
            attributes = null,
            error = null,
        )
        check(manager.moveItemAtPath("$folder/$from", target, error = null)) {
            "$from did not move to $to"
        }
    }
}
