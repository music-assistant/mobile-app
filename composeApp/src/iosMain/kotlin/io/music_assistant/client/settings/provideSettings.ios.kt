package io.music_assistant.client.settings

import com.russhwolf.settings.ExperimentalSettingsApi
import com.russhwolf.settings.ExperimentalSettingsImplementation
import com.russhwolf.settings.KeychainSettings
import com.russhwolf.settings.NSUserDefaultsSettings
import com.russhwolf.settings.Settings
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSUserDefaults
import platform.Security.kSecAttrAccessible
import platform.Security.kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
import platform.Security.kSecAttrService

actual fun provideSettings(): Settings =
    NSUserDefaultsSettings(NSUserDefaults.standardUserDefaults)

/**
 * The secrets live in the Keychain, under the service "AppSecrets". The items are readable
 * after the first unlock, so a reconnect during background playback with the screen locked
 * finds the token, and they stay on this device: an iCloud backup and a device transfer do
 * not carry them, like the client identity in `KeychainClientIdentity`.
 *
 * The "AppSecrets" defaults suite is the plain store of the versions before. Its secrets move
 * into the Keychain on the first start, and the suite then holds none.
 */
@OptIn(ExperimentalSettingsApi::class, ExperimentalSettingsImplementation::class, ExperimentalForeignApi::class)
actual fun provideSecretSettings(): Settings {
    val plain = NSUserDefaultsSettings(NSUserDefaults(suiteName = "AppSecrets"))
    // The service name lives for the process, so the retained string is never released.
    val keychain = KeychainSettings(
        kSecAttrService to CFBridgingRetain("AppSecrets"),
        kSecAttrAccessible to kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly,
    )
    moveSecrets(from = plain, to = keychain)
    return keychain
}
