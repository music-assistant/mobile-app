package io.music_assistant.client.data.model.client

import io.music_assistant.client.data.model.client.PlayerDataFixtures.toQueue
import io.music_assistant.client.data.model.client.PlayerDataFixtures.toQueueTrack
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AutoplayStateTest {
    private val info = listOf(AppMediaItemFixtures.track().toQueueTrack()).toQueue().info

    @Test
    fun `no Autoplay support gives no state`() {
        assertNull(info.copy(autoPlayEnabled = null).autoplayState(repeatLocksAutoplay = true))
    }

    @Test
    fun `an endless mix wins over the repeat lock and the switch`() {
        val mix = info.copy(isDynamicPlaylist = true, autoPlayEnabled = false, repeatMode = RepeatMode.ALL)

        assertEquals(AutoplayState.ENDLESS_MIX, mix.autoplayState(repeatLocksAutoplay = true))
    }

    @Test
    fun `repeat locks Autoplay only where the server masks it`() {
        val repeating = info.copy(autoPlayEnabled = true, repeatMode = RepeatMode.ONE)

        assertEquals(AutoplayState.REPEAT_LOCKED, repeating.autoplayState(repeatLocksAutoplay = true))
        assertEquals(AutoplayState.ON, repeating.autoplayState(repeatLocksAutoplay = false))
    }

    @Test
    fun `the switch gives on and off`() {
        assertEquals(AutoplayState.ON, info.copy(autoPlayEnabled = true).autoplayState(repeatLocksAutoplay = true))
        assertEquals(AutoplayState.OFF, info.copy(autoPlayEnabled = false).autoplayState(repeatLocksAutoplay = true))
    }
}
