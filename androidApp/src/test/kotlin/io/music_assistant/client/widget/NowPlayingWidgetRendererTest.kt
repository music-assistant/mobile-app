package io.music_assistant.client.widget

import android.content.Context
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.music_assistant.client.R
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals

/** Applies the RemoteViews as a launcher does, which rejects view types that widgets do not allow. */
@RunWith(AndroidJUnit4::class)
class NowPlayingWidgetRendererTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val renderer = NowPlayingWidgetRenderer(context)
    private val track = WidgetTrack("Bathroom", "Title", "Artist", imageUrl = null, isPlaying = false)

    private fun inflate(state: WidgetState): View =
        runBlocking { renderer.views(state, cover = null) }.apply(context, FrameLayout(context))

    @Test
    fun `disconnected shows the last track under the scrim`() {
        val view = inflate(WidgetState.Disconnected(track, connecting = false))

        assertEquals("Title", view.findViewById<TextView>(R.id.widget_title).text.toString())
        assertEquals(View.VISIBLE, view.findViewById<View>(R.id.widget_scrim).visibility)
        assertEquals(View.VISIBLE, view.findViewById<View>(R.id.widget_controls).visibility)
    }

    @Test
    fun `connecting swaps the icon for a spinner and keeps the player name`() {
        val view = inflate(WidgetState.Disconnected(track, connecting = true))

        assertEquals(View.VISIBLE, view.findViewById<View>(R.id.widget_connecting).visibility)
        assertEquals(View.GONE, view.findViewById<View>(R.id.widget_disconnected_icon).visibility)
        assertEquals("Artist • Bathroom", view.findViewById<TextView>(R.id.widget_artist).text.toString())
    }

    @Test
    fun `the small layout inflates with the same actions`() {
        val views = runBlocking {
            renderer.views(WidgetState.Disconnected(track, connecting = false), cover = null, WidgetSize.SMALL)
        }
        val view = views.apply(context, FrameLayout(context))

        assertEquals(View.VISIBLE, view.findViewById<View>(R.id.widget_scrim).visibility)
        assertEquals(View.VISIBLE, view.findViewById<View>(R.id.widget_controls).visibility)
    }

    @Test
    fun `no track hides the controls and the scrim`() {
        val view = inflate(WidgetState.NotSetUp)

        assertEquals(View.GONE, view.findViewById<View>(R.id.widget_scrim).visibility)
        assertEquals(View.GONE, view.findViewById<View>(R.id.widget_controls).visibility)
    }
}
