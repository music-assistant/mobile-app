package io.music_assistant.client.utils

/**
 * Whether the system can offer the players as outputs for the audio of the whole device. The
 * platform module then binds what gives the session to the system.
 */
expect val supportsSystemAudioOutput: Boolean
