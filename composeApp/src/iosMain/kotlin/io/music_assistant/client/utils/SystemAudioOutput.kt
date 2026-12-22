package io.music_assistant.client.utils

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.cValue
import platform.Foundation.NSBundle
import platform.Foundation.NSOperatingSystemVersion
import platform.Foundation.NSProcessInfo

/**
 * The Keychain group that the app shares with the media device extension. Null if the build does
 * not have the extension (`MA_SYSTEM_AUDIO_OUTPUT` in Config.xcconfig).
 */
internal val sharedKeychainGroup: String? =
    (NSBundle.mainBundle.objectForInfoDictionaryKey("MASharedKeychainGroup") as? String)?.takeIf { it.isNotEmpty() }

/** The first iOS version with media device extensions. */
private const val FIRST_IOS_VERSION = 27L

actual val supportsSystemAudioOutput: Boolean = sharedKeychainGroup != null && isNewEnough()

@OptIn(ExperimentalForeignApi::class)
private fun isNewEnough(): Boolean = NSProcessInfo.processInfo.isOperatingSystemAtLeastVersion(
    cValue<NSOperatingSystemVersion> {
        majorVersion = FIRST_IOS_VERSION
        minorVersion = 0
        patchVersion = 0
    },
)
