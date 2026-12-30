package io.music_assistant.client.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.view.View
import android.widget.RemoteViews
import io.music_assistant.client.MainActivity
import io.music_assistant.client.R
import io.music_assistant.client.services.MainMediaPlaybackService
import musicassistantclient.composeapp.generated.resources.Res
import musicassistantclient.composeapp.generated.resources.widget_connecting
import musicassistantclient.composeapp.generated.resources.widget_disconnected
import musicassistantclient.composeapp.generated.resources.widget_nothing_playing
import musicassistantclient.composeapp.generated.resources.widget_open_app
import org.jetbrains.compose.resources.getString

internal enum class WidgetSize(val provider: Class<out NowPlayingWidgetProvider>, val layout: Int) {
    WIDE(NowPlayingWidgetProvider::class.java, R.layout.widget_now_playing),
    SMALL(NowPlayingSmallWidgetProvider::class.java, R.layout.widget_now_playing_small),
}

internal class NowPlayingWidgetRenderer(private val context: Context) {
    fun hasWidgets(): Boolean = WidgetSize.entries.any { placed(it) }

    suspend fun update(state: WidgetState, cover: Bitmap?) {
        WidgetSize.entries.filter(::placed).forEach {
            AppWidgetManager.getInstance(context).updateAppWidget(component(it), views(state, cover, it))
        }
    }

    private fun component(size: WidgetSize) = ComponentName(context, size.provider)

    private fun placed(size: WidgetSize): Boolean =
        AppWidgetManager.getInstance(context)?.getAppWidgetIds(component(size))?.isNotEmpty() == true

    // The small layout lacks some views; RemoteViews skips actions on ids that are absent.
    suspend fun views(state: WidgetState, cover: Bitmap?, size: WidgetSize = WidgetSize.WIDE): RemoteViews {
        val views = RemoteViews(context.packageName, size.layout)
        val track = when (state) {
            is WidgetState.Connected -> state.track
            is WidgetState.Disconnected -> state.track
            WidgetState.NothingPlaying, WidgetState.NotSetUp -> null
        }
        val title = track?.title ?: when (state) {
            WidgetState.NothingPlaying -> getString(Res.string.widget_nothing_playing)
            else -> getString(Res.string.widget_open_app)
        }
        views.setTextViewText(R.id.widget_title, title)
        views.setTextViewText(
            R.id.widget_artist,
            listOfNotNull(track?.artist, track?.playerName).filter { it.isNotBlank() }.joinToString(" • "),
        )
        val art = cover.takeIf { track != null }
        views.setImageViewBitmap(R.id.widget_cover, art)
        views.setViewVisibility(R.id.widget_placeholder, if (art == null) View.VISIBLE else View.GONE)
        views.setViewVisibility(R.id.widget_controls, if (track == null) View.GONE else View.VISIBLE)
        views.setImageViewResource(
            R.id.widget_play_pause,
            if (track?.isPlaying == true) R.drawable.baseline_pause_24 else R.drawable.baseline_play_arrow_24,
        )
        val longForm = track?.isLongForm == true
        views.setImageViewResource(
            R.id.widget_previous,
            if (longForm) R.drawable.baseline_replay_10_24 else R.drawable.baseline_skip_previous_24,
        )
        views.setImageViewResource(
            R.id.widget_next,
            if (longForm) R.drawable.baseline_forward_30_24 else R.drawable.baseline_skip_next_24,
        )
        val canSwitch = (state as? WidgetState.Connected)?.canSwitch == true
        views.setViewVisibility(R.id.widget_switch, if (canSwitch) View.VISIBLE else View.GONE)
        val disconnected = state is WidgetState.Disconnected
        views.setViewVisibility(R.id.widget_scrim, if (disconnected) View.VISIBLE else View.GONE)
        views.setContentDescription(R.id.widget_disconnected_icon, getString(Res.string.widget_disconnected))
        val connecting = (state as? WidgetState.Disconnected)?.connecting == true
        views.setViewVisibility(R.id.widget_disconnected_icon, if (connecting) View.GONE else View.VISIBLE)
        views.setViewVisibility(R.id.widget_connecting, if (connecting) View.VISIBLE else View.GONE)
        views.setContentDescription(R.id.widget_connecting, getString(Res.string.widget_connecting))

        views.setOnClickPendingIntent(R.id.widget_root, openApp())
        views.setOnClickPendingIntent(
            R.id.widget_previous,
            press(if (longForm) WidgetCommand.SEEK_BACK else WidgetCommand.PREVIOUS),
        )
        views.setOnClickPendingIntent(R.id.widget_play_pause, press(WidgetCommand.PLAY_PAUSE))
        views.setOnClickPendingIntent(
            R.id.widget_next,
            press(if (longForm) WidgetCommand.SEEK_FORWARD else WidgetCommand.NEXT),
        )
        views.setOnClickPendingIntent(R.id.widget_switch, press(WidgetCommand.SWITCH_PLAYER))
        return views
    }

    // A widget tap is one of the cases where Android lets an app start a foreground service.
    private fun press(command: WidgetCommand): PendingIntent = PendingIntent.getForegroundService(
        context,
        0,
        Intent(context, MainMediaPlaybackService::class.java).setAction(command.action),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun openApp(): PendingIntent = PendingIntent.getActivity(
        context,
        0,
        Intent(context, MainActivity::class.java)
            .setAction(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
}
