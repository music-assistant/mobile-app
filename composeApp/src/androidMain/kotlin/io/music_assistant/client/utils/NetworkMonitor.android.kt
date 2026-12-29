@file:Suppress("EXPECT_ACTUAL_CLASSIFIERS_ARE_IN_BETA_WARNING")

package io.music_assistant.client.utils

import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import io.music_assistant.client.player.PlatformContext
import io.music_assistant.sendspin.android.connectivityOnline
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** A Koin single: the callbacks stay registered for the life of the process. */
actual class NetworkMonitor actual constructor(platformContext: PlatformContext) {
    actual val isAvailable: StateFlow<Boolean> =
        connectivityOnline(platformContext.applicationContext, CoroutineScope(Dispatchers.Unconfined))

    private val _link = MutableStateFlow<NetworkLink?>(null)
    actual val link: StateFlow<NetworkLink?> = _link.asStateFlow()

    init {
        // A request leaves VPNs out by default. The default network does not do here: an always-on
        // VPN stays the same network while the Wi-Fi under it changes.
        platformContext.applicationContext.getSystemService(ConnectivityManager::class.java)
            .registerNetworkCallback(
                NetworkRequest.Builder().build(),
                object : ConnectivityManager.NetworkCallback() {
                    /** In the order of arrival. The system calls back on one thread. */
                    private val links = linkedMapOf<Network, NetworkLink>()

                    override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                        links[network] = NetworkLink(
                            id = network.networkHandle,
                            isCellular = capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR),
                        )
                        publish()
                    }

                    override fun onLost(network: Network) {
                        links.remove(network)
                        publish()
                    }

                    /** Mobile data can stay up next to the Wi-Fi, and the old Wi-Fi next to the new one. */
                    private fun publish() {
                        _link.value = links.values.run { lastOrNull { !it.isCellular } ?: lastOrNull() }
                    }
                },
            )
    }
}
