package io.music_assistant.client.di

import org.koin.dsl.module

/**
 * The bindings of the `fdroid` flavor. It binds no [io.music_assistant.client.watchlink.WatchLink]
 * and no [io.music_assistant.client.ui.compose.common.QrScanner], because both need Google Play
 * services: the watch link falls back to a no-op, and the Connect screen hides the scan button.
 */
fun storeModule() = module { }
