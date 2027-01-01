package io.github.vaizakhter.papertrader.orders

import io.github.vaizakhter.papertrader.storage.SavedDataTest
import kotlin.random.Random
import kotlin.test.Test

private const val EVENTS = 100_000
private const val EVENTS_FOR_EACH_USER = 2_000

/** MT-4. `SEED=<number>` runs the events of a printed seed again. */
internal class OrderStatesFuzzTest : SavedDataTest() {
    @Test
    fun `MT-4 random events follow SM-5, and no order trades twice`() {
        val seed = System.getenv("SEED")?.toLong() ?: Random.nextLong()
        val random = Random(seed)
        val seen = mutableSetOf<String>()
        repeat(EVENTS / EVENTS_FOR_EACH_USER) { user ->
            val phone = newPhone()
            val player = RandomPlayer(OrderSetup(phone), phone, random)
            try {
                repeat(EVENTS_FOR_EACH_USER) { player.playOne() }
                player.checkRows()
            } catch (error: Throwable) {
                val last = player.events.takeLast(15).joinToString("\n")
                throw AssertionError("SEED=$seed, user $user, after:\n$last", error)
            }
            seen += player.seen
            phone.closeApp()
            phone.folder.deleteRecursively()
        }
        val all = sampleStates.map { nameOf(it) } + Ending.entries.map { it.name }
        val missing = all.toSet() - seen
        check(missing.isEmpty()) { "SEED=$seed never reached $missing" }
    }
}
