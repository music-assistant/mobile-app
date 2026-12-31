package io.music_assistant.client.widget

import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import co.touchlab.kermit.Logger
import io.music_assistant.client.data.MainDataSource
import io.music_assistant.client.services.isAnythingPlaying
import org.koin.android.ext.android.inject

/**
 * Reports the last moments at which the widget can still be drawn: a swipe from recents, and
 * Android stopping the idle app. A killed process runs no code.
 */
class AppExitWatcherService : Service() {
    private val dataSource: MainDataSource by inject()
    private val updater: NowPlayingWidgetUpdater by inject()
    private val logger = Logger.withTag("NowPlayingWidget")

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_NOT_STICKY

    override fun onTaskRemoved(rootIntent: Intent?) {
        logger.d { "Task removed" }
        AppPresence.hasTask.value = false
        // Playback keeps the process and the media service, so the widget stays live.
        if (!dataSource.isAnythingPlaying.value) {
            AppPresence.mediaServiceRunning.value = false
            updater.drawClosed()
        }
        stopSelf()
    }

    override fun onDestroy() {
        logger.d { "Exit watcher stopped" }
        AppPresence.hasTask.value = false
        if (!AppPresence.mediaServiceRunning.value) updater.drawClosed()
        super.onDestroy()
    }

    companion object {
        // Android refuses while it still counts the app as background, as behind a lock screen.
        fun start(context: Context) {
            try {
                context.startService(Intent(context, AppExitWatcherService::class.java))
            } catch (e: IllegalStateException) {
                Logger.withTag("NowPlayingWidget").w(e) { "Cannot start the exit watcher yet" }
            }
        }
    }
}
