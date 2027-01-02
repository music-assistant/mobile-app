package io.music_assistant.client.services

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Bundle
import android.support.v4.media.MediaBrowserCompat
import android.support.v4.media.session.MediaControllerCompat
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.media.MediaBrowserServiceCompat
import co.touchlab.kermit.Logger
import io.music_assistant.client.data.MainDataSource
import io.music_assistant.client.ui.compose.common.action.PlayerAction
import io.music_assistant.client.widget.AppPresence
import io.music_assistant.client.widget.NowPlayingWidgetUpdater
import io.music_assistant.client.widget.WidgetCommand
import io.music_assistant.client.widget.WidgetPress
import io.music_assistant.client.widget.asPressControls
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import musicassistantclient.composeapp.generated.resources.Res
import musicassistantclient.composeapp.generated.resources.media_toast_playing_players
import org.jetbrains.compose.resources.getString
import org.koin.android.ext.android.inject

class MainMediaPlaybackService : MediaBrowserServiceCompat() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val logger = Logger.withTag("MainMediaPlaybackService")

    private lateinit var mediaNotificationManager: MediaNotificationManager
    private lateinit var transportControls: MediaControllerCompat.TransportControls
    private lateinit var audioManager: AudioManager
    private var wifiLock: WifiManager.WifiLock? = null
    private var fullyInitialized = false

    // Android forbids startForeground from the background. After stopService, the repost
    // collector can still emit until onDestroy cancels the scope; it must not promote again.
    private val foregroundLock = Any()
    private var foregroundStopped = false

    private val dataSource: MainDataSource by inject()
    private val sharedSession: SharedMediaSessionManager by inject()
    private val widgetPress: WidgetPress by inject()
    private val widgetUpdater: NowPlayingWidgetUpdater by inject()

    private var pendingPress: Job? = null

    // The start intent arrives after onCreate, so the idle stop waits for it.
    private val firstPress = CompletableDeferred<Job?>()

    // Debounce job to prevent double-pause when multiple BT devices are removed simultaneously
    // (e.g., wireless Android Auto disconnects both TYPE_BLUETOOTH_A2DP and TYPE_BLUETOOTH_SCO)
    private var audioRoutingPauseJob: Job? = null

    // Audio routing callback - pauses playback when external audio output disconnects
    // (Android Auto, Bluetooth headphones, wired headphones, USB audio, etc.)
    private val audioDeviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
            val hasExternalOutputRemoved = removedDevices?.any { device ->
                device.isSink && when (device.type) {
                    AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,      // Bluetooth audio (includes Android Auto)
                    AudioDeviceInfo.TYPE_BLUETOOTH_SCO,       // Bluetooth phone audio
                    AudioDeviceInfo.TYPE_WIRED_HEADPHONES,    // 3.5mm headphones
                    AudioDeviceInfo.TYPE_WIRED_HEADSET,       // 3.5mm headset
                    AudioDeviceInfo.TYPE_USB_DEVICE,          // USB audio
                    AudioDeviceInfo.TYPE_USB_HEADSET,         // USB headset
                    AudioDeviceInfo.TYPE_USB_ACCESSORY,
                    -> true

                    else -> false
                }
            } == true

            if (hasExternalOutputRemoved) {
                val names = removedDevices.filter { it.isSink }.map { it.productName }
                logger.w { "External audio output(s) disconnected: $names" }

                // Debounce: cancel pending job and reschedule, so multiple simultaneous
                // device removals (e.g., BT A2DP + SCO at once) only trigger ONE pause
                audioRoutingPauseJob?.cancel()
                audioRoutingPauseJob = scope.launch {
                    delay(300)
                    dataSource.localPlayer.value
                        ?.takeIf { it.player.isPlaying }
                        ?.let { localPlayer ->
                            dataSource.playerAction(localPlayer, PlayerAction.Pause)
                        }
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // A second press while one is still connecting is dropped.
        WidgetCommand.from(intent)
            ?.takeUnless { pendingPress?.isActive == true }
            ?.let { pendingPress = scope.launch { widgetPress.run(it, transportControls.asPressControls()) } }
        firstPress.complete(pendingPress)
        return START_STICKY
    }

    override fun onCreate() {
        super.onCreate()
        val token = sharedSession.acquire()
        sessionToken = token
        mediaNotificationManager = MediaNotificationManager(this, token)
        // Notification taps go through the session callback, the same path as every other host.
        transportControls = MediaControllerCompat(this, token).transportControls
        audioManager = getSystemService(AUDIO_SERVICE) as AudioManager
        try {
            startForeground(
                MediaNotificationManager.NOTIFICATION_ID,
                mediaNotificationManager.createNotification(null, null),
            )
        } catch (e: IllegalStateException) {
            logger.w(e) { "Cannot start foreground service from background, stopping" }
            stopSelf()
            return
        }
        // The car is connected with no local player: the session presents nothing, so there
        // is no notification to show either. startForeground above is not skipped — the
        // startForegroundService contract demands it before we may stop.
        if (sharedSession.sessionBlocked.value) {
            logger.i { "Session blocked (car connected, no local player) — no notification" }
            stopService()
            return
        }

        audioManager.registerAudioDeviceCallback(audioDeviceCallback, null)
        logger.i { "Registered audio device callback for routing change detection" }

        // Repost the notification on every now-playing change. A repost is what refreshes
        // the visible title, artist, play/pause action and largeIcon. The first (null)
        // emission re-posts the initial placeholder.
        scope.launch {
            val strings = MediaSessionStrings.load()
            sharedSession.notificationContent.collect { postNotification(it, strings) }
        }
        scope.launch {
            // Block until everything is stopped, then bail
            firstPress.await()?.join()
            dataSource.doesAnythingHavePlayableItem.first { !it }
            stopService()
        }
        scope.launch {
            // Same, for the car-connected-without-local-player window.
            sharedSession.sessionBlocked.filter { it }.first()
            logger.i { "Session became blocked — removing notification" }
            stopService()
        }
        // Hold the Wi-Fi radio only while audio is actually playing, not for the whole service
        // lifetime — a paused-in-background player keeps the service (for the notification) but
        // doesn't need the radio awake.
        scope.launch {
            dataSource.isAnythingPlaying.collect { playing ->
                if (playing) acquireWifiLock() else releaseWifiLock()
            }
        }
        dataSource.apiClient.onPlaybackActive()
        registerNotificationReceivers()
        fullyInitialized = true
        AppPresence.setMediaServiceRunning(true)
    }

    @Suppress("DEPRECATION")
    private fun acquireWifiLock() {
        if (wifiLock?.isHeld == true) return
        val wifiManager = applicationContext.getSystemService(WIFI_SERVICE) as WifiManager
        wifiLock = wifiManager.createWifiLock(
            WifiManager.WIFI_MODE_FULL_HIGH_PERF,
            "MusicAssistant:Playback",
        ).apply { acquire() }
        logger.i { "Wi-Fi lock acquired for Sendspin streaming" }
    }

    private fun releaseWifiLock() {
        wifiLock?.takeIf { it.isHeld }?.let {
            it.release()
            logger.i { "Wi-Fi lock released" }
        }
        wifiLock = null
    }

    private val notificationDismissReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (dataSource.focusPlayingSessionPlayer()) {
                scope.launch {
                    val msg = getString(Res.string.media_toast_playing_players)
                    withContext(Dispatchers.Main) {
                        Toast.makeText(
                            this@MainMediaPlaybackService,
                            msg,
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                }
            } else {
                stopService()
            }
        }
    }

    private val transportReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                ACTION_TRANSPORT_PLAY -> transportControls.play()
                ACTION_TRANSPORT_PAUSE -> transportControls.pause()
                ACTION_TRANSPORT_NEXT -> transportControls.skipToNext()
                ACTION_TRANSPORT_PREVIOUS -> transportControls.skipToPrevious()
                ACTION_TRANSPORT_CUSTOM -> intent.getStringExtra(EXTRA_CUSTOM_ACTION_ID)
                    ?.let { transportControls.sendCustomAction(it, null) }
            }
        }
    }

    private fun registerNotificationReceivers() {
        registerNotExported(notificationDismissReceiver, IntentFilter(ACTION_NOTIFICATION_DISMISSED))
        registerNotExported(
            transportReceiver,
            IntentFilter().apply {
                addAction(ACTION_TRANSPORT_PLAY)
                addAction(ACTION_TRANSPORT_PAUSE)
                addAction(ACTION_TRANSPORT_NEXT)
                addAction(ACTION_TRANSPORT_PREVIOUS)
                addAction(ACTION_TRANSPORT_CUSTOM)
            },
        )
    }

    // Below API 33 a plain registerReceiver is exported. ContextCompat guards it with a
    // signature permission there, so other apps cannot fire transport actions.
    private fun registerNotExported(receiver: BroadcastReceiver, filter: IntentFilter) {
        ContextCompat.registerReceiver(this, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    override fun onGetRoot(p0: String, p1: Int, p2: Bundle?): BrowserRoot? = null

    override fun onLoadChildren(
        parentId: String,
        result: Result<MutableList<MediaBrowserCompat.MediaItem>>,
    ) = Unit

    private fun postNotification(
        content: SharedMediaSessionManager.NotificationContent?,
        strings: MediaSessionStrings,
    ) {
        val notification = mediaNotificationManager.createNotification(content, strings)
        synchronized(foregroundLock) {
            if (foregroundStopped) return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    MediaNotificationManager.NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
                )
            } else {
                startForeground(MediaNotificationManager.NOTIFICATION_ID, notification)
            }
        }
    }

    private fun stopService() {
        synchronized(foregroundLock) {
            foregroundStopped = true
            stopForeground(STOP_FOREGROUND_REMOVE)
        }
        stopSelf()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        // If nothing is actively playing, stop this service when the user closes the app from
        // recents. Playing state is left running so background audio continues uninterrupted.
        // onDestroy releases the local audio stack.
        if (!dataSource.isAnythingPlaying.value) {
            stopService()
        }
    }

    override fun onDestroy() {
        AppPresence.setMediaServiceRunning(false)
        // With no task left, nothing keeps this process for a later redraw.
        if (!AppPresence.hasTask.value) widgetUpdater.drawClosed()
        if (fullyInitialized) {
            releaseWifiLock()
            unregisterReceiver(notificationDismissReceiver)
            unregisterReceiver(transportReceiver)
            audioManager.unregisterAudioDeviceCallback(audioDeviceCallback)
            logger.i { "Unregistered audio device callback" }
            dataSource.apiClient.onPlaybackInactive()
            // Stopping this foreground service unpins the process so the OS can reclaim a
            // backgrounded, idle app. We deliberately do NOT tear down the app-scoped Sendspin
            // transport here: the connection lives as long as the process does. Only explicit
            // user action (Sendspin disabled) or OS process death severs it — never a mere
            // notification swipe / service stop.
        }
        sharedSession.release()
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_NOTIFICATION_DISMISSED =
            "io.music_assistant.client.ACTION_NOTIFICATION_DISMISSED"
        const val ACTION_TRANSPORT_PLAY = "io.music_assistant.client.ACTION_TRANSPORT_PLAY"
        const val ACTION_TRANSPORT_PAUSE = "io.music_assistant.client.ACTION_TRANSPORT_PAUSE"
        const val ACTION_TRANSPORT_NEXT = "io.music_assistant.client.ACTION_TRANSPORT_NEXT"
        const val ACTION_TRANSPORT_PREVIOUS = "io.music_assistant.client.ACTION_TRANSPORT_PREVIOUS"
        const val ACTION_TRANSPORT_CUSTOM = "io.music_assistant.client.ACTION_TRANSPORT_CUSTOM"
        const val EXTRA_CUSTOM_ACTION_ID = "custom_action_id"
    }
}
