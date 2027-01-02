package io.music_assistant.client.widget

import android.content.Context
import androidx.core.content.edit

/** What the second button of a 2x2 widget does. */
internal enum class SmallWidgetButton { NEXT, PREVIOUS, SWITCH_PLAYER }

internal class SmallWidgetSettings(context: Context) {
    private val preferences = context.getSharedPreferences("now_playing_widget_settings", Context.MODE_PRIVATE)

    fun button(widgetId: Int): SmallWidgetButton =
        SmallWidgetButton.entries.firstOrNull { it.name == preferences.getString(widgetId.toString(), null) }
            ?: SmallWidgetButton.NEXT

    fun setButton(widgetId: Int, button: SmallWidgetButton) = preferences.edit {
        putString(widgetId.toString(), button.name)
    }

    fun remove(widgetId: Int) = preferences.edit { remove(widgetId.toString()) }
}
