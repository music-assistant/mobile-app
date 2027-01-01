package io.music_assistant.client.utils

/**
 * Whether the local player can let the server set the device volume. The platform module then
 * binds a [io.music_assistant.sendspin.api.VolumeControl].
 */
expect val supportsServerVolume: Boolean
