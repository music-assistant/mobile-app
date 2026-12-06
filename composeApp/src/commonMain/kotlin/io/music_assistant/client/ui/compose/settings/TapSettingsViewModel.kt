package io.music_assistant.client.ui.compose.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.music_assistant.client.data.ClickAction
import io.music_assistant.client.data.ClickActionPreference
import io.music_assistant.client.data.UserPreferences
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** Backs Settings → Tap & play: what a tap on an item does, per media type, saved in the user's preferences. */
class TapSettingsViewModel(private val userPreferences: UserPreferences) : ViewModel() {
    val clickActions: StateFlow<Map<ClickActionPreference, ClickAction>> = userPreferences.clickActions

    fun setClickAction(preference: ClickActionPreference, action: ClickAction) {
        viewModelScope.launch { userPreferences.setClickAction(preference, action) }
    }
}
