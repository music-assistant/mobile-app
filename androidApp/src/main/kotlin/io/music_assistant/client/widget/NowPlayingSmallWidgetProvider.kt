package io.music_assistant.client.widget

import android.content.Context

/** A second entry in the widget picker; the updater draws both sizes from the same state. */
class NowPlayingSmallWidgetProvider : NowPlayingWidgetProvider() {
    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        val settings = SmallWidgetSettings(context)
        appWidgetIds.forEach(settings::remove)
    }
}
