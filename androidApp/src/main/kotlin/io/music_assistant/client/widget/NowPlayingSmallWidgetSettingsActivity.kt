package io.music_assistant.client.widget

import android.app.AlertDialog
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import musicassistantclient.composeapp.generated.resources.Res
import musicassistantclient.composeapp.generated.resources.widget_setting_next_or_skip
import musicassistantclient.composeapp.generated.resources.widget_setting_previous_or_skip_back
import musicassistantclient.composeapp.generated.resources.widget_setting_switch_player
import musicassistantclient.composeapp.generated.resources.widget_setting_title
import org.jetbrains.compose.resources.getString
import org.koin.android.ext.android.inject

/** Opened by the launcher for one 2x2 widget. */
class NowPlayingSmallWidgetSettingsActivity : ComponentActivity() {
    private val updater: NowPlayingWidgetUpdater by inject()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val widgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        // The activity is exported, so only accept the id of one of our own 2x2 widgets.
        val provider = AppWidgetManager.getInstance(this)?.getAppWidgetInfo(widgetId)?.provider
        if (provider != ComponentName(this, NowPlayingSmallWidgetProvider::class.java)) {
            finish()
            return
        }
        val result = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
        setResult(RESULT_CANCELED, result)
        val settings = SmallWidgetSettings(this)
        lifecycleScope.launch {
            val choices = arrayOf<CharSequence>(
                getString(Res.string.widget_setting_next_or_skip),
                getString(Res.string.widget_setting_previous_or_skip_back),
                getString(Res.string.widget_setting_switch_player),
            )
            AlertDialog.Builder(
                this@NowPlayingSmallWidgetSettingsActivity,
                android.R.style.Theme_DeviceDefault_Dialog_Alert,
            )
                .setTitle(getString(Res.string.widget_setting_title))
                .setSingleChoiceItems(choices, settings.button(widgetId).ordinal) { dialog, which ->
                    settings.setButton(widgetId, SmallWidgetButton.entries[which])
                    setResult(RESULT_OK, result)
                    updater.redraw {}
                    dialog.dismiss()
                }
                .setOnDismissListener { finish() }
                .show()
        }
    }
}
