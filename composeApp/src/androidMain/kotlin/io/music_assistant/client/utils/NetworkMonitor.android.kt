@file:Suppress("EXPECT_ACTUAL_CLASSIFIERS_ARE_IN_BETA_WARNING")

package io.music_assistant.client.utils

import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import io.music_assistant.client.player.PlatformContext
import io.music_assistant.sendspin.android.connectivityOnline
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** A Koin single: the callbacks stay registered for the life of the process. */
actual class NetworkMonitor actual constructor(platformContext: PlatformContext) {
    actual val isAvailable: StateFlow<Boolean> =
        connectivityOnline(platformContext.applicationContext, CoroutineScope(Dispatchers.Unconfined))

    private val _link = MutableStateFlow<NetworkLink?>(null)
    actual val link: StateFlow<NetworkLink?> = _link.asStateFlow()

    init {
        platformContext.applicationContext.getSystemService(ConnectivityManager::class.java)
            .registerDefaultNetworkCallback(
                object : ConnectivityManager.NetworkCallback() {
                    // A VPN also carries the transport of the network under it.
                    override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                        _link.value = NetworkLink(
                            id = network.networkHandle,
                            isCellular = capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR),
                        )
                    }

                    // A late onLost for the old default can come after the new one.
                    override fun onLost(network: Network) {
                        _link.update { current -> current?.takeIf { it.id != network.networkHandle } }
                    }
                },
            )
    }
}
