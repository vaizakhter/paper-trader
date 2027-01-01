package io.github.vaizakhter.papertrader.price

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import platform.Network.nw_interface_type_cellular
import platform.Network.nw_interface_type_loopback
import platform.Network.nw_path_monitor_create_with_type
import platform.Network.nw_path_monitor_set_cancel_handler
import platform.Network.nw_path_status_satisfied
import platform.Network.nw_path_status_unsatisfied
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

class PhoneNetworkTest {
    private val satisfied = nw_path_status_satisfied
    private val unsatisfied = nw_path_status_unsatisfied

    // Design, decision 3: a wrong "offline" must not stop the first try.
    @Test
    fun `L-19 the network counts as online until iOS says otherwise`() =
        PhoneNetwork(nw_path_monitor_create_with_type(nw_interface_type_loopback)).use {
            assertTrue(it.online.value)
        }

    // A simulator has no mobile network, so iOS itself reports it as missing.
    @Test
    fun `L-19 iOS reports a missing network`() =
        PhoneNetwork(nw_path_monitor_create_with_type(nw_interface_type_cellular)).use { network ->
            runBlocking { withTimeout(5.seconds) { network.online.first { !it } } }
            Unit
        }

    // On Wi-Fi and on a mobile network the status is the same: satisfied.
    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `L-19 only a real change between offline and online is reported`() =
        runTest(UnconfinedTestDispatcher()) {
            val network = closedNetwork()
            network.update(satisfied)
            val seen = mutableListOf<Boolean>()
            backgroundScope.launch { network.online.toList(seen) }

            listOf(satisfied, satisfied, unsatisfied, unsatisfied, satisfied, satisfied)
                .forEach(network::update)

            assertEquals(listOf(true, false, true), seen)
        }

    @Test
    fun `K-7 the monitor stops with its owner`() {
        closedNetwork()
    }

    // iOS can still report a status after close, until it says that the monitor has stopped.
    private fun closedNetwork(): PhoneNetwork =
        runBlocking {
            val stopped = CompletableDeferred<Unit>()
            val monitor = nw_path_monitor_create_with_type(nw_interface_type_cellular)
            nw_path_monitor_set_cancel_handler(monitor) { stopped.complete(Unit) }
            val network = PhoneNetwork(monitor)

            network.close()

            withTimeout(5.seconds) { stopped.await() }
            network
        }
}
