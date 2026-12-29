package io.music_assistant.client.utils

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.music_assistant.client.player.PlatformContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowNetwork
import org.robolectric.shadows.ShadowNetworkCapabilities

@RunWith(AndroidJUnit4::class)
class NetworkMonitorTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val monitor = NetworkMonitor(PlatformContext(context))
    private val callbacks
        get() = shadowOf(context.getSystemService(ConnectivityManager::class.java)).networkCallbacks

    private val wifi = ShadowNetwork.newInstance(1)
    private val otherWifi = ShadowNetwork.newInstance(2)
    private val mobile = ShadowNetwork.newInstance(3)

    @Test
    fun `the link follows the Wi-Fi and falls back to mobile data`() {
        assertNull(monitor.link.value)

        report(wifi, NetworkCapabilities.TRANSPORT_WIFI)
        report(mobile, NetworkCapabilities.TRANSPORT_CELLULAR)
        assertEquals(NetworkLink(wifi.networkHandle, isCellular = false), monitor.link.value)

        report(otherWifi, NetworkCapabilities.TRANSPORT_WIFI)
        assertEquals(NetworkLink(otherWifi.networkHandle, isCellular = false), monitor.link.value)

        lose(wifi)
        assertEquals(NetworkLink(otherWifi.networkHandle, isCellular = false), monitor.link.value)

        lose(otherWifi)
        assertEquals(NetworkLink(mobile.networkHandle, isCellular = true), monitor.link.value)

        lose(mobile)
        assertNull(monitor.link.value)
    }

    private fun report(network: Network, transport: Int) {
        val capabilities = ShadowNetworkCapabilities.newInstance()
        shadowOf(capabilities).addTransportType(transport)
        callbacks.forEach { it.onCapabilitiesChanged(network, capabilities) }
    }

    private fun lose(network: Network) = callbacks.forEach { it.onLost(network) }
}
