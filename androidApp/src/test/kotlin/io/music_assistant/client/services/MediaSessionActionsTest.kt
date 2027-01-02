package io.music_assistant.client.services

import android.support.v4.media.session.PlaybackStateCompat
import android.view.KeyEvent
import io.music_assistant.client.data.model.client.RepeatMode
import io.music_assistant.client.data.model.client.items.LongFormSeekDefaults
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * [sessionActions] publishes every action [MediaNotificationData] supports -- it is not a
 * fixed-size budget that drops whatever doesn't fit. These tests pin that every applicable
 * action survives (switch-player always leads when present), and that a host filtering by
 * [MediaNotificationData.supports] alone -- never a slot count -- is what decides the list.
 * Multi-player order is deliberately different from single-player order (favorite before
 * shuffle vs. shuffle before favorite): the phone's own notification surfaces render only the
 * first two published actions with no overflow, so that order is what a real multi-player phone
 * user sees, while Android Auto (which always reports multiplePlayers=false, so it only ever
 * sees the single-player order) gets the full list via its own overflow menu regardless.
 */
class MediaSessionActionsTest {
    @Test
    fun `switch player leads every multi player layout except long form`() {
        val layouts = listOf(
            data(multiplePlayers = true),
            data(multiplePlayers = true, isDynamic = true),
            data(multiplePlayers = true, isFavoritableTrack = false),
            data(multiplePlayers = true, isDynamic = true, isFavoritableTrack = false),
        )
        layouts.forEach { layout ->
            assertEquals(
                SessionAction.SWITCH_PLAYER,
                sessionActions(layout).first(),
                "switch-player must hold the leading slot for $layout",
            )
        }
        assertEquals(
            listOf(
                SessionAction.SEEK_BACK,
                SessionAction.SEEK_FORWARD,
                SessionAction.SWITCH_PLAYER,
                SessionAction.NEXT,
            ),
            sessionActions(data(multiplePlayers = true, isLongFormContent = true)),
        )
    }

    @Test
    fun `multi player layout includes every supported queue toggle, not just one`() {
        assertEquals(
            listOf(
                SessionAction.SWITCH_PLAYER,
                SessionAction.FAVORITE,
                SessionAction.SHUFFLE,
                SessionAction.REPEAT,
            ),
            sessionActions(data(multiplePlayers = true)),
        )
    }

    @Test
    fun `dynamic playlist drops shuffle and repeat but keeps switch player and favorite`() {
        assertEquals(
            listOf(SessionAction.SWITCH_PLAYER, SessionAction.FAVORITE),
            sessionActions(data(multiplePlayers = true, isDynamic = true)),
        )
    }

    @Test
    fun `unfavoritable multi player layout still surfaces shuffle and repeat`() {
        assertEquals(
            listOf(SessionAction.SWITCH_PLAYER, SessionAction.SHUFFLE, SessionAction.REPEAT),
            sessionActions(data(multiplePlayers = true, isFavoritableTrack = false)),
        )
    }

    @Test
    fun `anchor stands alone when no toggle is available`() {
        assertEquals(
            listOf(SessionAction.SWITCH_PLAYER),
            sessionActions(
                data(multiplePlayers = true, isDynamic = true, isFavoritableTrack = false),
            ),
        )
    }

    @Test
    fun `single player layout includes every supported queue toggle`() {
        assertEquals(
            listOf(SessionAction.SHUFFLE, SessionAction.FAVORITE, SessionAction.REPEAT),
            sessionActions(data()),
        )
        assertEquals(
            listOf(SessionAction.SHUFFLE, SessionAction.REPEAT),
            sessionActions(data(isFavoritableTrack = false)),
        )
        assertEquals(
            listOf(SessionAction.FAVORITE),
            sessionActions(data(isDynamic = true)),
        )
    }

    @Test
    fun `long form publishes seek pair plus track moves, previous dropped for multiple players`() {
        assertEquals(
            listOf(
                SessionAction.SEEK_BACK,
                SessionAction.SEEK_FORWARD,
                SessionAction.NEXT,
                SessionAction.PREVIOUS,
            ),
            sessionActions(data(isLongFormContent = true, isFavoritableTrack = false)),
        )
        assertEquals(
            listOf(
                SessionAction.SEEK_BACK,
                SessionAction.SEEK_FORWARD,
                SessionAction.SWITCH_PLAYER,
                SessionAction.NEXT,
            ),
            sessionActions(
                data(
                    multiplePlayers = true,
                    isLongFormContent = true,
                    isFavoritableTrack = false,
                ),
            ),
        )
        // Android Auto keeps its standard skip behavior: only the seek pair is custom.
        assertEquals(
            listOf(SessionAction.SEEK_BACK, SessionAction.SEEK_FORWARD),
            sessionActions(
                data(isLongFormContent = true),
                surface = MediaSurface.CAR,
            ),
        )
    }

    @Test
    fun `every layout publishes exactly its supported actions, with no duplicates`() {
        val bools = listOf(true, false)
        val layouts = bools.flatMap { multiplePlayers ->
            bools.flatMap { isDynamic ->
                bools.flatMap { isFavoritable ->
                    bools.map { isLongForm ->
                        Quad(multiplePlayers, isDynamic, isFavoritable, isLongForm)
                    }
                }
            }
        }

        layouts.forEach { combo ->
            val layout = data(
                combo.multiplePlayers,
                combo.isDynamic,
                combo.isFavoritable,
                combo.isLongForm,
            )
            val actions = sessionActions(layout)
            assertEquals(actions.distinct(), actions, "duplicate action: $actions")
            assertTrue(
                actions.all { layout.supports(it) },
                "published an unsupported action for $layout: $actions",
            )

            val queueToggles =
                listOf(SessionAction.SHUFFLE, SessionAction.FAVORITE, SessionAction.REPEAT)
            val expectedToggles = if (combo.isLongForm) {
                emptySet()
            } else {
                queueToggles.filter { layout.supports(it) }.toSet()
            }
            assertEquals(
                expectedToggles,
                actions.filter { it in queueToggles }.toSet(),
                "missing a supported queue toggle for $layout: $actions",
            )
        }
    }

    @Test
    fun `stream favorite wins the same slot as track favorite`() {
        assertEquals(
            listOf(SessionAction.SWITCH_PLAYER, SessionAction.FAVORITE, SessionAction.SHUFFLE, SessionAction.REPEAT),
            sessionActions(
                data(
                    multiplePlayers = true,
                    isFavoritableTrack = false,
                    isFavoritableStream = true,
                ),
            ),
        )
        assertEquals(
            listOf(SessionAction.SHUFFLE, SessionAction.FAVORITE, SessionAction.REPEAT),
            sessionActions(data(isFavoritableTrack = false, isFavoritableStream = true)),
        )
    }

    @Test
    fun `no favorite slot when neither track nor stream is favoritable`() {
        assertEquals(
            listOf(SessionAction.SWITCH_PLAYER, SessionAction.SHUFFLE, SessionAction.REPEAT),
            sessionActions(
                data(
                    multiplePlayers = true,
                    isFavoritableTrack = false,
                    isFavoritableStream = false,
                ),
            ),
        )
    }
    private data class Quad(
        val multiplePlayers: Boolean,
        val isDynamic: Boolean,
        val isFavoritable: Boolean,
        val isLongForm: Boolean,
    )

    /**
     * Mirrors the gates in [MediaNotificationData.from]: a dynamic playlist nulls both
     * queue toggles because the server does not accept them there.
     */
    @Test
    fun `notification centers play between both seek actions for one player`() {
        val actions = notificationActions(data(isLongFormContent = true))
        assertEquals(listOf(SessionAction.SEEK_BACK, SessionAction.SEEK_FORWARD), actions)
        val layout = notificationLayout(actions)
        val buttons = listOf("prev", "back", "play", "forward", "next")
        assertEquals(buttons, layout.order("prev", "play", "next", listOf("back", "forward")))
        assertEquals(listOf(1, 2, 3), layout.compactIndices)
    }

    @Test
    fun `multi player notification keeps switcher by dropping previous`() {
        val actions = notificationActions(
            data(multiplePlayers = true, isLongFormContent = true),
        )
        // Only the switcher joins the seek pair on Android 12 and older: the 5-button
        // MediaStyle budget evicts standard Previous (track Next stays as transport).
        assertEquals(3, actions.size)
        assertEquals(SessionAction.SWITCH_PLAYER, actions[1])
        val layout = notificationLayout(actions)
        val buttons = listOf("switch", "back", "play", "forward", "next")
        assertEquals(buttons, layout.order("prev", "play", "next", listOf("back", "switch", "forward")))
        // The collapsed view still reads Seek back, Play, Seek forward; the switcher
        // holds the expanded row's front slot where standard Previous used to be.
        assertEquals(listOf(1, 2, 3), layout.compactIndices)
        assertEquals(listOf("back", "play", "forward"), buttons.filterIndexed { i, _ -> i in 1..3 })
    }

    @Test
    fun `music notification retains transport and queue action order`() {
        val actions = notificationActions(data())
        assertEquals(listOf(SessionAction.SHUFFLE, SessionAction.FAVORITE), actions)
        val layout = notificationLayout(actions)
        val buttons = listOf("prev", "play", "next", "shuffle", "favorite")
        assertEquals(
            listOf("prev", "play", "next", "shuffle", "favorite"),
            layout.order("prev", "play", "next", listOf("shuffle", "favorite")),
        )
        assertEquals(listOf(0, 1, 2), layout.compactIndices)
    }

    @Test
    fun `phone card swaps standard skip keys for seek pair on long form`() {
        val actions = sessionTransportActions(
            data(isLongFormContent = true),
            surface = MediaSurface.PHONE,
        )
        assertEquals(0L, actions and PlaybackStateCompat.ACTION_SKIP_TO_NEXT)
        assertEquals(0L, actions and PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS)
    }

    @Test
    fun `car card keeps standard skip keys on long form`() {
        val actions = sessionTransportActions(
            data(isLongFormContent = true),
            surface = MediaSurface.CAR,
        )
        assertEquals(
            PlaybackStateCompat.ACTION_SKIP_TO_NEXT,
            actions and PlaybackStateCompat.ACTION_SKIP_TO_NEXT,
        )
        assertEquals(
            PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS,
            actions and PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS,
        )
    }

    @Test
    fun `headset next and previous seek long form content outside the car`() {
        assertEquals(
            LongFormSeekDefaults.FORWARD_SECONDS,
            mediaButtonSeek(
                KeyEvent.KEYCODE_MEDIA_NEXT,
                longFormContent = true,
            )?.offsetSeconds,
        )
        assertEquals(
            -LongFormSeekDefaults.BACK_SECONDS,
            mediaButtonSeek(
                KeyEvent.KEYCODE_MEDIA_PREVIOUS,
                longFormContent = true,
            )?.offsetSeconds,
        )
        // Music keeps the item-switch behavior, and unmapped keys keep the default handling.
        assertEquals(null, mediaButtonSeek(KeyEvent.KEYCODE_MEDIA_NEXT, longFormContent = false))
        assertEquals(null, mediaButtonSeek(KeyEvent.KEYCODE_MEDIA_STOP, longFormContent = true))
    }

    @Test
    fun `headset hook and play pause double presses are the gesture the app detects`() {
        // With ACTION_SKIP_TO_NEXT absent on the phone's long-form layout, Android never
        // turns this gesture into Next — the app does (see onMediaButtonEvent).
        assertTrue(headsetDoublePress(KeyEvent.KEYCODE_HEADSETHOOK, 200))
        assertTrue(headsetDoublePress(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, 399))
        // Slower than a double press, the very first press, and neighbor keys stay single.
        assertFalse(headsetDoublePress(KeyEvent.KEYCODE_HEADSETHOOK, HEADSET_DOUBLE_PRESS_MS + 1))
        assertFalse(headsetDoublePress(KeyEvent.KEYCODE_HEADSETHOOK, 0))
        assertFalse(headsetHookKey(KeyEvent.KEYCODE_MEDIA_NEXT))
        assertFalse(headsetHookKey(KeyEvent.KEYCODE_MEDIA_STOP))
        assertFalse(headsetDoublePress(KeyEvent.KEYCODE_MEDIA_STOP, 200))
    }

    private fun data(
        multiplePlayers: Boolean = false,
        isDynamic: Boolean = false,
        isFavoritableTrack: Boolean = true,
        isLongFormContent: Boolean = false,
        isFavoritableStream: Boolean = false,
    ) = MediaNotificationData(
        multiplePlayers = multiplePlayers,
        longItemId = null,
        activeQueueItemId = null,
        name = null,
        artist = null,
        album = null,
        repeatMode = RepeatMode.OFF.takeIf { !isDynamic },
        shuffleEnabled = false.takeIf { !isDynamic },
        isLongFormContent = isLongFormContent,
        isFavoritableTrack = isFavoritableTrack,
        isFavoritableStream = isFavoritableStream,
        isFavorite = false,
        isPlaying = true,
        imageUrl = null,
        chapterName = null,
        elapsedTime = null,
        elapsedUpdateTimeMs = null,
        playerName = null,
        duration = null,
    )
}
