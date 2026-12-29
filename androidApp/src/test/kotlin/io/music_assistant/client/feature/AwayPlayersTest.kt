package io.music_assistant.client.feature

import android.content.Context
import android.net.ConnectivityManager
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.music_assistant.client.api.ServiceClient
import io.music_assistant.client.data.MainDataSource
import io.music_assistant.client.discovery.MdnsService
import io.music_assistant.client.settings.SettingsRepository
import io.music_assistant.client.support.FakeCarConnectionMonitor
import io.music_assistant.client.support.FakeMdnsBrowser
import io.music_assistant.client.support.FakeServiceClient
import io.music_assistant.client.support.Qualifiers
import io.music_assistant.client.support.ServerPlayerFixtures
import io.music_assistant.client.support.launchLoggedInApp
import io.music_assistant.client.support.pages.assertPlayer
import io.music_assistant.client.support.rules.createTestRuleChain
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.java.KoinJavaComponent.inject
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowNetwork
import org.robolectric.shadows.ShadowNetworkCapabilities

/** Away from home the app lists and selects the local player only. A car is the away signal here. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = Qualifiers.MEDIUM_PHONE)
class AwayPlayersTest {
    @get:Rule
    val testRuleChain = createTestRuleChain()

    @get:Rule
    val composeTestRule = createComposeRule()

    private val serviceClient: FakeServiceClient by inject(ServiceClient::class.java)
    private val settings: SettingsRepository by inject(SettingsRepository::class.java)
    private val dataSource: MainDataSource by inject(MainDataSource::class.java)
    private val mdnsBrowser: FakeMdnsBrowser by inject(FakeMdnsBrowser::class.java)
    private val car: FakeCarConnectionMonitor by inject(FakeCarConnectionMonitor::class.java)

    @Test
    fun `leaving home selects the local player and coming home keeps it`() {
        val kitchen = ServerPlayerFixtures.player(name = "Kitchen")
        serviceClient.addPlayers(kitchen)
        settings.setSendspinEnabled(true)
        settings.setSendspinEffectivePlayerId(PHONE_ID)
        settings.setLocalOnlyAway(serviceClient.serverId, enabled = true)
        settings.setLastSelectedPlayerId(serviceClient.serverId, kitchen.playerId)
        val home = launchLoggedInApp(composeTestRule, serviceClient).assertPlayer(kitchen.displayName)

        car.connected.value = true
        home.assertPlayer(settings.sendspinPlayerSettings.value.name)
        assertEquals(listOf(PHONE_ID), dataSource.displayedPlayers.value.map { it.playerId })

        assertEquals(2, dataSource.shortcutPlayers.value.size)

        joinHomeWifi()
        car.connected.value = false
        composeTestRule.waitUntil("every player is listed again") { dataSource.displayedPlayers.value.size == 2 }
        home.assertPlayer(settings.sendspinPlayerSettings.value.name)
        assertEquals(PHONE_ID, settings.getLastSelectedPlayerId(serviceClient.serverId))
    }

    private fun joinHomeWifi() {
        mdnsBrowser.services.value = listOf(MdnsService(mapOf("server_id" to serviceClient.serverId)))
        val manager = ApplicationProvider.getApplicationContext<Context>()
            .getSystemService(ConnectivityManager::class.java)
        shadowOf(manager).networkCallbacks.forEach {
            it.onCapabilitiesChanged(ShadowNetwork.newInstance(1), ShadowNetworkCapabilities.newInstance())
        }
    }

    private companion object {
        const val PHONE_ID = "phone"
    }
}
