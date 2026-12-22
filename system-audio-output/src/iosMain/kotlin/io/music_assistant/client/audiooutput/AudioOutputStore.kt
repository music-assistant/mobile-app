package io.music_assistant.client.audiooutput

import com.russhwolf.settings.ExperimentalSettingsApi
import com.russhwolf.settings.ExperimentalSettingsImplementation
import com.russhwolf.settings.KeychainSettings
import com.russhwolf.settings.Settings
import io.music_assistant.client.utils.myJson
import io.music_assistant.sendspin.api.SendspinKeyStore
import io.music_assistant.sendspin.api.WireVersion
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import platform.Foundation.CFBridgingRetain
import platform.Security.kSecAttrAccessGroup
import platform.Security.kSecAttrAccessible
import platform.Security.kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
import platform.Security.kSecAttrService
import kotlin.io.encoding.Base64

/** The server that the extension uses: the direct session of the app, with its token. */
@Serializable
data class AudioOutputServer(
    val serverId: String,
    val host: String,
    val port: Int,
    /** `http(s)://host:port/path`, without a slash at the end. */
    val webUrl: String,
    /** `ws(s)://host:port/path`, without a slash at the end. */
    val wsUrl: String,
    val token: String,
    val wire: WireVersion,
    /** The local player of the app. */
    val ownPlayerId: String?,
    val deviceName: String,
    val appVersion: String,
)

/**
 * What the app and the extension share. The sandbox of the extension refuses writes to an App
 * Group container, so the store is the Keychain, in an access group that only the two have.
 */
class AudioOutputStore(private val settings: Settings) {
    /** Null while the user has the feature off, or while the app has no session that the extension can use. */
    var server: AudioOutputServer?
        get() = read(KEY_SERVER, AudioOutputServer.serializer())
        set(value) {
            if (value?.serverId != server?.serverId) settings.remove(KEY_PLAYERS)
            write(KEY_SERVER, AudioOutputServer.serializer(), value)
        }

    /** True if a tap on a second player adds it. iOS then never switches to it. */
    var allowsGrouping: Boolean
        get() = settings.getBoolean(KEY_GROUPING, false)
        set(value) = settings.putBoolean(KEY_GROUPING, value)

    /** The last known players, so the AirPlay menu lists them at once. */
    internal var players: List<OutputPlayer>
        get() = read(KEY_PLAYERS, ListSerializer(OutputPlayer.serializer())).orEmpty()
        set(value) = write(KEY_PLAYERS, ListSerializer(OutputPlayer.serializer()), value)

    /**
     * The Sendspin identity of the extension. It is not the identity of the local player: the two
     * connect at the same time, and the server keeps one connection for each identity.
     */
    internal val sendspinKeys: SendspinKeyStore = object : SendspinKeyStore {
        override fun read(key: String): ByteArray? =
            settings.getStringOrNull(KEY_SENDSPIN + key)?.let { runCatching { Base64.decode(it) }.getOrNull() }

        override fun write(key: String, value: ByteArray) =
            settings.putString(KEY_SENDSPIN + key, Base64.encode(value))

        override fun delete(key: String) = settings.remove(KEY_SENDSPIN + key)
    }

    private fun <T> read(key: String, serializer: KSerializer<T>): T? = settings.getStringOrNull(key)?.let {
        try {
            myJson.decodeFromString(serializer, it)
        } catch (_: SerializationException) {
            null // Another version of the app wrote it.
        }
    }

    private fun <T> write(key: String, serializer: KSerializer<T>, value: T?) =
        value?.let { settings.putString(key, myJson.encodeToString(serializer, it)) } ?: settings.remove(key)

    companion object {
        private const val KEY_SERVER = "server"
        private const val KEY_PLAYERS = "players"
        private const val KEY_GROUPING = "grouping"
        private const val KEY_SENDSPIN = "sendspin."

        /**
         * The store in the Keychain group [accessGroup]. The items are readable after the first
         * unlock, because the user can start the output while the phone is locked.
         */
        @OptIn(ExperimentalSettingsApi::class, ExperimentalSettingsImplementation::class, ExperimentalForeignApi::class)
        fun keychain(accessGroup: String) = AudioOutputStore(
            // The strings live for the process, so they are never released.
            KeychainSettings(
                kSecAttrService to CFBridgingRetain("SystemAudioOutput"),
                kSecAttrAccessGroup to CFBridgingRetain(accessGroup),
                kSecAttrAccessible to kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly,
            ),
        )
    }
}
