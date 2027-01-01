package io.music_assistant.client.discovery

import android.content.Context
import android.content.ContextWrapper
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadow.api.Shadow

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(shadows = [NsdMdnsBrowserTest.OneResolveNsdManager::class])
class NsdMdnsBrowserTest {
    private val nsdManager = Shadow.newInstanceOf(NsdManager::class.java)
    private val nsd = Shadow.extract<OneResolveNsdManager>(nsdManager)
    private val browser = NsdMdnsBrowser(
        object : ContextWrapper(ApplicationProvider.getApplicationContext<Context>()) {
            override fun getSystemService(name: String): Any? =
                if (name == NSD_SERVICE) nsdManager else super.getSystemService(name)
        },
    )

    @Test
    fun `a second browse waits for the resolve of the first one`() = runTest(UnconfinedTestDispatcher()) {
        val settings = browse()
        val home = browse()
        nsd.browses.forEach { it.onServiceFound(service()) }

        // The wait for the turn is longer than what the timeout of the second resolve has left.
        advanceTimeBy(4_000)
        nsd.finishResolve()
        assertEquals(listOf(0, 1), settings.map { it.size })
        advanceTimeBy(4_000)
        nsd.finishResolve()

        assertEquals(listOf(0, 1), home.map { it.size })
        assertEquals(0, nsd.refused)
    }

    @Test
    fun `a resolve that the system still runs for an ended browse is waited for`() =
        runTest(UnconfinedTestDispatcher()) {
            val ended = backgroundScope.launch { browser.browse(TYPE).collect {} }
            nsd.browses.single().onServiceFound(service())
            ended.cancel()

            val home = browse()
            nsd.browses.last().onServiceFound(service())
            assertEquals(1, nsd.refused)
            nsd.finishResolve()
            advanceTimeBy(1_000)
            nsd.finishResolve()

            assertEquals(listOf(0, 1), home.map { it.size })
        }

    private fun TestScope.browse(): List<List<MdnsService>> = mutableListOf<List<MdnsService>>().also { values ->
        backgroundScope.launch { browser.browse(TYPE).toList(values) }
    }

    private fun service() = NsdServiceInfo().apply {
        serviceName = "server"
        serviceType = TYPE
    }

    /** Runs one resolve at a time and refuses the next, like Android 13 and older. */
    @Suppress("UNUSED_PARAMETER") // A shadow keeps the signatures of the real class.
    @Implements(NsdManager::class)
    class OneResolveNsdManager {
        val browses = mutableListOf<NsdManager.DiscoveryListener>()
        var refused = 0
        private var running: Pair<NsdServiceInfo, NsdManager.ResolveListener>? = null

        @Implementation
        fun discoverServices(type: String, protocol: Int, listener: NsdManager.DiscoveryListener) {
            browses += listener
        }

        @Implementation
        fun stopServiceDiscovery(listener: NsdManager.DiscoveryListener) = Unit

        @Implementation
        fun resolveService(info: NsdServiceInfo, listener: NsdManager.ResolveListener) {
            if (running == null) {
                running = info to listener
            } else {
                refused++
                listener.onResolveFailed(info, NsdManager.FAILURE_ALREADY_ACTIVE)
            }
        }

        fun finishResolve() {
            val (info, listener) = requireNotNull(running) { "no resolve is running" }
            running = null
            listener.onServiceResolved(info)
        }
    }

    private companion object {
        const val TYPE = "_mass._tcp"
    }
}
