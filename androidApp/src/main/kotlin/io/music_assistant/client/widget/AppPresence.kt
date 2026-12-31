package io.music_assistant.client.widget

import android.app.Activity
import android.app.Application
import android.os.Bundle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Whether the app has a screen, a task in recents, or a running media service. */
internal object AppPresence {
    private var startedActivities = 0
    private val _onScreen = MutableStateFlow(false)
    val onScreen: StateFlow<Boolean> = _onScreen.asStateFlow()

    // False in a process that the launcher or a boot started, and after a swipe from recents.
    private val _hasTask = MutableStateFlow(false)
    val hasTask: StateFlow<Boolean> = _hasTask.asStateFlow()

    private val _mediaServiceRunning = MutableStateFlow(false)
    val mediaServiceRunning: StateFlow<Boolean> = _mediaServiceRunning.asStateFlow()

    fun onTaskGone() {
        _hasTask.value = false
    }

    fun setMediaServiceRunning(running: Boolean) {
        _mediaServiceRunning.value = running
    }

    // The widget's settings dialog is not the app being open.
    private fun Activity.isWidgetSettings() = this is NowPlayingSmallWidgetSettingsActivity

    fun track(application: Application) {
        application.registerActivityLifecycleCallbacks(
            object : Application.ActivityLifecycleCallbacks {
                override fun onActivityStarted(activity: Activity) {
                    if (activity.isWidgetSettings()) return
                    _onScreen.value = ++startedActivities > 0
                    _hasTask.value = true
                }

                override fun onActivityStopped(activity: Activity) {
                    if (activity.isWidgetSettings()) return
                    startedActivities = (startedActivities - 1).coerceAtLeast(0)
                    _onScreen.value = startedActivities > 0
                }

                // Also called after an unlock, when a start refused earlier can succeed.
                override fun onActivityResumed(activity: Activity) {
                    if (!activity.isWidgetSettings()) AppExitWatcherService.start(activity)
                }

                override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
                override fun onActivityPaused(activity: Activity) = Unit
                override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
                override fun onActivityDestroyed(activity: Activity) = Unit
            },
        )
    }
}
