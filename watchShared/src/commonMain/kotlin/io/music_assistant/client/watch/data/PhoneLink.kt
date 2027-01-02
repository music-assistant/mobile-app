package io.music_assistant.client.watch.data

/**
 * What the phone app said about the server, through the platform link.
 *
 * On Wear OS the phone writes it to the Wearable Data Layer
 * (`io.music_assistant.client.watchlink.WearDataLayerLink`) and `PhoneLinkStore` reads it.
 */
sealed interface PhoneLink {
    /** Nothing received yet, or the phone app has never sent anything. */
    data object Unknown : PhoneLink

    data class Configured(val config: WatchServerConfig) : PhoneLink

    /** The phone reaches the server through WebRTC only, which the watch cannot use. */
    data object RemoteOnly : PhoneLink

    /** The phone signed out, or the server rejected its token. */
    data object SignedOut : PhoneLink
}
