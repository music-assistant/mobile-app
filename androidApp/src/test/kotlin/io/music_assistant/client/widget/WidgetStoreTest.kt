package io.music_assistant.client.widget

import android.content.Context
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(AndroidJUnit4::class)
class WidgetStoreTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val store = WidgetStore(context)
    private val track = WidgetTrack("Bathroom", "Title", "Artist", imageUrl = "cover", isPlaying = true)

    @Before
    fun clean() = store.clear()

    @Test
    fun `clear removes the saved track and cover`() {
        store.writeTrack("server", track)
        store.writeCover(Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888), "cover")
        assertNotNull(store.read())
        assertNotNull(store.cover())

        store.clear()

        assertNull(store.read())
        assertNull(store.cover())
        assertNull(store.coverUrl())
    }

    @Test
    fun `the saved track keeps its text and is not marked as playing`() {
        store.writeTrack("server", track)

        val saved = assertNotNull(store.read())
        assertEquals("server", saved.serverId)
        assertEquals(track.copy(isPlaying = false), saved.track)
    }

    @Test
    fun `a logout clears the saved data`() {
        assertTrue(mustClearSaved(WidgetLink.SIGNED_OUT, serverId = null, savedServerId = "server"))
        assertTrue(mustClearSaved(WidgetLink.SIGNED_OUT, serverId = "server", savedServerId = "server"))
    }

    @Test
    fun `a change of server clears the saved data`() {
        assertTrue(mustClearSaved(WidgetLink.UP, serverId = "other", savedServerId = "server"))
        assertTrue(mustClearSaved(WidgetLink.DOWN, serverId = "other", savedServerId = "server"))
    }

    @Test
    fun `the same server or an unknown one keeps the saved data`() {
        assertFalse(mustClearSaved(WidgetLink.UP, serverId = "server", savedServerId = "server"))
        assertFalse(mustClearSaved(WidgetLink.DOWN, serverId = null, savedServerId = "server"))
        assertFalse(mustClearSaved(WidgetLink.UP, serverId = "server", savedServerId = null))
    }
}
