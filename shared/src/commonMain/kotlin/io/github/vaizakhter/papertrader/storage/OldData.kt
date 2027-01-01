package io.github.vaizakhter.papertrader.storage

import kotlin.time.Clock
import kotlin.time.Instant

private const val OLD_DATA = "old-data"
private const val UNFINISHED = "$OLD_DATA/unfinished"

internal class OldData(
    private val files: DatabaseFiles,
    private val clock: Clock,
) {
    fun moveDatabase() {
        val main = files.databaseName
        for (file in listOf(main, "$main-wal", "$main-shm")) {
            if (files.exists(file)) files.move(file, "$UNFINISHED/$file")
        }
    }

    fun finishMove() {
        if (!files.exists(UNFINISHED)) return
        moveDatabase()
        files.move(UNFINISHED, unusedFolder())
    }

    private fun unusedFolder(): String {
        val second = Instant.fromEpochSeconds(clock.now().epochSeconds)
        val first = "$OLD_DATA/${second.toString().replace(':', '-')}"
        val others = generateSequence(2) { it + 1 }.map { "$first-$it" }
        return (sequenceOf(first) + others).first { !files.exists(it) }
    }
}
