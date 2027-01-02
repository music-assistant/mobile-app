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
import musicassistantclient.composeapp.generated.resources.media_action_forward
import musicassistantclient.composeapp.generated.resources.media_action_next
import musicassistantclient.composeapp.generated.resources.media_action_next_player
import musicassistantclient.composeapp.generated.resources.media_action_previous
import musicassistantclient.composeapp.generated.resources.media_action_rewind
import musicassistantclient.composeapp.generated.resources.widget_connecting
import musicassistantclient.composeapp.generated.resources.widget_disconnected
import musicassistantclient.composeapp.generated.resources.widget_nothing_playing
import musicassistantclient.composeapp.generated.resources.widget_open_app
import musicassistantclient.composeapp.generated.resources.widget_play_pause
import org.jetbrains.compose.resources.getString

internal enum class WidgetSize(val provider: Class<out NowPlayingWidgetProvider>, val layout: Int) {
    WIDE(NowPlayingWidgetProvider::class.java, R.layout.widget_now_playing),
    SMALL(NowPlayingSmallWidgetProvider::class.java, R.layout.widget_now_playing_small),
}

internal class NowPlayingWidgetRenderer(private val context: Context) {
    fun hasWidgets(): Boolean = WidgetSize.entries.any { placed(it) }

    // Always a complete update: a launcher drops one still being applied when the next arrives.
    suspend fun update(state: WidgetState, cover: Bitmap?, showPlayer: Boolean) {
        val manager = AppWidgetManager.getInstance(context) ?: return
        WidgetSize.entries.filter(::placed).forEach { size ->
            when (size) {
                WidgetSize.WIDE -> manager.updateAppWidget(component(size), views(state, cover, size))
                // Each 2x2 widget has its own settings.
                WidgetSize.SMALL -> manager.getAppWidgetIds(component(size)).forEach { id ->
                    manager.updateAppWidget(id, views(state, cover, size, settings.button(id), showPlayer))
                }
            }
        }
    }

    private fun RemoteViews.setPlayerFlash(shown: Boolean) =
        setInt(R.id.widget_player_flash, "setDisplayedChild", if (shown) 1 else 0)

    private val settings = SmallWidgetSettings(context)

    private fun component(size: WidgetSize) = ComponentName(context, size.provider)

    private fun placed(size: WidgetSize): Boolean =
        AppWidgetManager.getInstance(context)?.getAppWidgetIds(component(size))?.isNotEmpty() == true

    // The small layout lacks some views; RemoteViews skips actions on ids that are absent.
    suspend fun views(
        state: WidgetState,
        cover: Bitmap?,
        size: WidgetSize = WidgetSize.WIDE,
        smallButton: SmallWidgetButton = SmallWidgetButton.NEXT,
        showPlayer: Boolean = false,
    ): RemoteViews {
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
        // The small banner flashes the player on a change, so it does not repeat it here.
        val detail = track?.playerName.takeIf { size == WidgetSize.WIDE }
        views.setTextViewText(
            R.id.widget_artist,
            listOfNotNull(track?.artist, detail).filter { it.isNotBlank() }.joinToString(" • "),
        )
        views.setTextViewText(R.id.widget_player, track?.playerName.orEmpty())
        if (size == WidgetSize.SMALL) views.setPlayerFlash(showPlayer)
        val art = cover.takeIf { track != null }
        views.setImageViewBitmap(R.id.widget_cover, art)
        views.setViewVisibility(R.id.widget_placeholder, art?.let { View.GONE } ?: View.VISIBLE)
        views.setViewVisibility(R.id.widget_controls, track?.let { View.VISIBLE } ?: View.GONE)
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
        views.setContentDescription(
            R.id.widget_previous,
            getString(if (longForm) Res.string.media_action_rewind else Res.string.media_action_previous),
        )
        views.setContentDescription(
            R.id.widget_next,
            getString(if (longForm) Res.string.media_action_forward else Res.string.media_action_next),
        )
        views.setContentDescription(R.id.widget_play_pause, getString(Res.string.widget_play_pause))
        views.setContentDescription(R.id.widget_switch, getString(Res.string.media_action_next_player))
        val switchChosen = size == WidgetSize.WIDE || smallButton == SmallWidgetButton.SWITCH_PLAYER
        // While disconnected the player count is unknown, and a press connects first.
        val canSwitch = switchChosen &&
            (state is WidgetState.Disconnected || (state as? WidgetState.Connected)?.canSwitch == true)
        views.setViewVisibility(R.id.widget_switch, if (canSwitch) View.VISIBLE else View.GONE)
        val nextChosen = size == WidgetSize.WIDE || smallButton == SmallWidgetButton.NEXT
        views.setViewVisibility(R.id.widget_next, if (nextChosen) View.VISIBLE else View.GONE)
        val previousChosen = size == WidgetSize.WIDE || smallButton == SmallWidgetButton.PREVIOUS
        views.setViewVisibility(R.id.widget_previous, if (previousChosen) View.VISIBLE else View.GONE)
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
