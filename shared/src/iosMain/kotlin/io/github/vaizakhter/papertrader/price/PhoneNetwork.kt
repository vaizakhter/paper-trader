package io.github.vaizakhter.papertrader.price

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import platform.Network.nw_path_get_status
import platform.Network.nw_path_monitor_cancel
import platform.Network.nw_path_monitor_create
import platform.Network.nw_path_monitor_set_queue
import platform.Network.nw_path_monitor_set_update_handler
import platform.Network.nw_path_monitor_start
import platform.Network.nw_path_monitor_t
import platform.Network.nw_path_status_satisfied
import platform.Network.nw_path_status_t
import platform.darwin.dispatch_queue_create

internal class PhoneNetwork(
    private val monitor: nw_path_monitor_t = nw_path_monitor_create(),
) : Network,
    AutoCloseable {
    private val mutableOnline = MutableStateFlow(true)
    override val online: StateFlow<Boolean> = mutableOnline.asStateFlow()

    init {
        nw_path_monitor_set_queue(monitor, dispatch_queue_create("network", null))
        nw_path_monitor_set_update_handler(monitor) { update(nw_path_get_status(it)) }
        nw_path_monitor_start(monitor)
    }

    fun update(status: nw_path_status_t) {
        mutableOnline.value = status == nw_path_status_satisfied
    }

    override fun close() = nw_path_monitor_cancel(monitor)
}
