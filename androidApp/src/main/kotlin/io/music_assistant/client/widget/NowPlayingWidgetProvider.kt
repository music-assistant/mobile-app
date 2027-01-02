package io.music_assistant.client.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

open class NowPlayingWidgetProvider : AppWidgetProvider(), KoinComponent {
    private val updater: NowPlayingWidgetUpdater by inject()

    // Also sent after boot and after an app update, when no one else redraws.
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val pending = goAsync()
        updater.redraw { pending?.finish() }
    }
}
