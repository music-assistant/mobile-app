package io.music_assistant.client.settings

import io.music_assistant.client.data.model.client.ItemKind
import io.music_assistant.client.data.model.client.QueueOption
import io.music_assistant.client.ui.compose.common.items.ItemAction
import io.music_assistant.client.ui.compose.common.items.toItemAction
import kotlin.test.Test
import kotlin.test.assertEquals

class DefaultClickOptionTest {
    @Test
    fun `start endless mix applies only to capable kinds`() {
        val mixCapable = setOf(ItemKind.TRACK, ItemKind.ALBUM, ItemKind.ARTIST, ItemKind.PLAYLIST)
        ItemKind.entries.forEach { kind ->
            assertEquals(
                kind in mixCapable,
                DefaultClickOption.START_ENDLESS_MIX.appliesTo(kind),
                "START_ENDLESS_MIX.appliesTo($kind)",
            )
        }
    }

    @Test
    fun `play shuffled applies only to ordered containers`() {
        val shuffleable = setOf(ItemKind.ALBUM, ItemKind.ARTIST, ItemKind.PLAYLIST)
        ItemKind.entries.forEach { kind ->
            assertEquals(
                kind in shuffleable,
                DefaultClickOption.PLAY_SHUFFLED.appliesTo(kind),
                "PLAY_SHUFFLED.appliesTo($kind)",
            )
        }
    }

    @Test
    fun `queue actions apply to every kind`() {
        val queueActions = DefaultClickOption.entries -
            setOf(DefaultClickOption.START_ENDLESS_MIX, DefaultClickOption.PLAY_SHUFFLED)
        queueActions.forEach { action ->
            ItemKind.entries.forEach { kind ->
                assertEquals(true, action.appliesTo(kind), "$action.appliesTo($kind)")
            }
        }
    }

    @Test
    fun `toItemAction maps to the matching ItemAction`() {
        assertEquals(
            ItemAction.Play(QueueOption.REPLACE),
            DefaultClickOption.PLAY_NOW.toItemAction(),
        )
        assertEquals(
            ItemAction.Play(QueueOption.PLAY),
            DefaultClickOption.INSERT_NEXT_AND_PLAY.toItemAction(),
        )
        assertEquals(
            ItemAction.Play(QueueOption.NEXT),
            DefaultClickOption.INSERT_NEXT.toItemAction(),
        )
        assertEquals(
            ItemAction.Play(QueueOption.ADD),
            DefaultClickOption.ADD_TO_QUEUE.toItemAction(),
        )
        assertEquals(ItemAction.StartEndlessMix, DefaultClickOption.START_ENDLESS_MIX.toItemAction())
        assertEquals(ItemAction.PlayShuffled, DefaultClickOption.PLAY_SHUFFLED.toItemAction())
    }
}
