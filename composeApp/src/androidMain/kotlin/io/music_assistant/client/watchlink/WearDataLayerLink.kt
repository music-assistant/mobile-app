package io.music_assistant.client.watchlink

import android.content.Context
import co.touchlab.kermit.Logger
import com.google.android.gms.wearable.CapabilityClient
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable

/**
 * Puts the [WatchLinkState] in a Wearable Data Layer item that the Wear OS app reads.
 *
 * The Data Layer keeps the item and syncs it when the watch connects, so a watch that is off
 * or out of range gets the last state later. It delivers the item only to an app with the same
 * application id and the same signing key, and it encrypts the link between phone and watch.
 * A phone without Google Play services or without a paired watch fails the task, and nothing
 * else happens.
 *
 * The item holds the phone's token, so a [WatchLinkState.Configured] goes out only while a
 * reachable node declares the [WatchLinkContract.WEAR_CAPABILITY] capability, that is, has the
 * watch app installed. Otherwise the phone would leave the token in the Data Layer for a watch
 * that cannot read it. The link keeps the last state in [pending] and publishes it again from
 * the [OnCapabilityChangedListener] when the watch app appears, the way [WatchConnectivityLink]
 * resends on `sessionWatchStateDidChange`. Without that, a watch app installed after sign-in
 * gets nothing until the next session change, because [WatchConfigPublisher] drops a repeat
 * state with `distinctUntilChanged`. The token-free [WatchLinkState.RemoteOnly] and
 * [WatchLinkState.SignedOut] go out at once, so a sign-out reaches the watch whether or not the
 * app is reachable now.
 */
class WearDataLayerLink(context: Context) : WatchLink {
    private val appContext = context.applicationContext
    private val dataClient = Wearable.getDataClient(appContext)
    private val capabilityClient = Wearable.getCapabilityClient(appContext)

    /** The last state, published again when the watch app becomes reachable. */
    private var pending: WatchLinkState? = null

    private val capabilityListener = CapabilityClient.OnCapabilityChangedListener { info ->
        if (info.nodes.isNotEmpty()) sendPending()
    }

    init {
        capabilityClient.addListener(capabilityListener, WatchLinkContract.WEAR_CAPABILITY)
    }

    override fun publish(state: WatchLinkState) {
        pending = state
        sendPending()
    }

    private fun sendPending() {
        when (val state = pending) {
            null -> Unit
            is WatchLinkState.Configured -> sendWhenWatchAppInstalled(state)
            is WatchLinkState.RemoteOnly, is WatchLinkState.SignedOut -> putState(state)
        }
    }

    private fun sendWhenWatchAppInstalled(state: WatchLinkState) {
        capabilityClient.getCapability(WatchLinkContract.WEAR_CAPABILITY, CapabilityClient.FILTER_REACHABLE)
            .addOnSuccessListener { info ->
                when {
                    pending != state -> Unit // superseded while the query ran
                    info.nodes.isNotEmpty() -> putState(state)
                    else -> log.i { "No watch app installed; holding the watch config" }
                }
            }
            .addOnFailureListener { log.w(it) { "Could not query the watch capability" } }
    }

    private fun putState(state: WatchLinkState) {
        val request = PutDataMapRequest.create(WatchLinkContract.DATA_PATH).apply {
            WatchLinkContract.toMap(state).forEach { (key, value) ->
                when (value) {
                    is String -> dataMap.putString(key, value)
                    is Int -> dataMap.putInt(key, value)
                    is Boolean -> dataMap.putBoolean(key, value)
                }
            }
        }.asPutDataRequest().setUrgent()
        dataClient.putDataItem(request)
            .addOnFailureListener { log.w(it) { "Could not put the watch config" } }
    }

    private companion object {
        val log = Logger.withTag("WatchLink")
    }
}
