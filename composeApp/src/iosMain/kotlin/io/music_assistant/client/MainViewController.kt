@file:OptIn(
    kotlinx.cinterop.ExperimentalForeignApi::class,
    kotlinx.cinterop.BetaInteropApi::class,
    kotlin.experimental.ExperimentalNativeApi::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class,
)

package io.music_assistant.client

import androidx.compose.foundation.ComposeFoundationFlags
import androidx.compose.ui.ComposeUiFlags
import androidx.compose.ui.isDialogAnimationEnabled
import androidx.compose.ui.window.ComposeUIViewController
import io.music_assistant.client.di.initKoin
import io.music_assistant.client.di.iosModule
import io.music_assistant.client.logging.InMemoryLogWriter
import io.music_assistant.client.ui.DeviceChromeBridge
import io.music_assistant.client.ui.compose.App
import kotlinx.cinterop.staticCFunction
import platform.Foundation.NSException
import platform.Foundation.NSFileManager
import platform.Foundation.NSSetUncaughtExceptionHandler
import platform.Foundation.NSString
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.create
import platform.Foundation.writeToFile
import kotlin.native.Platform
import kotlin.native.setUnhandledExceptionHook
import kotlin.native.terminateWithUnhandledException

/**
 * Idempotent KMP/Koin initialization. Called from two places:
 *
 *   1. Swift `iOSApp.init()` — runs before any scene connects, so a
 *      CarPlay-only cold launch (head unit tap, no SwiftUI scene) still
 *      gets Koin set up.
 *   2. `MainViewController()` below — runs when the SwiftUI Compose scene
 *      connects, which on a SwiftUI-only cold launch happens before the
 *      CarPlay scene exists.
 *
 * Idempotency is mandatory because both paths can run on a single launch
 * (CarPlay scene + SwiftUI scene both connecting). Backed by `Unit by lazy`
 * — `startKoin` throws on a second invocation otherwise.
 */
fun bootstrapKmp() {
    kmpBootstrap
}

private val kmpBootstrap: Unit by lazy {
    // The UIKit VelocityTracker reads node-local positions, so a list that moves under the finger
    // (the collapsing top bar in TopBarLayout) needs the drag node's offset compensation. With the
    // "fix" enabled, the first fling across a top bar collapse gets a near-zero velocity (#1093).
    ComposeFoundationFlags.isDragNodeOffsetDoubleCountingFixEnabled = false
    // Animated dialog removal can re-enter Compose's dispatcher through UIKit hover cancellation.
    ComposeUiFlags.isDialogAnimationEnabled = false
    initKoin(iosModule(), verboseLogging = Platform.isDebugBinary)
    cleanupStaleLogFile()
    installCrashHandler()
}

@Suppress(
    "FunctionNaming",
) // iOS factory function intentionally PascalCase; called from Swift as if it were a constructor
fun MainViewController() = ComposeUIViewController(
    configure = { bootstrapKmp() },
) {
    // The probe in ContentView.swift reports the window geometry through the bridge.
    App(deviceChrome = DeviceChromeBridge.deviceChrome)
}

private fun cleanupStaleLogFile() {
    NSFileManager.defaultManager.removeItemAtPath(
        "${NSTemporaryDirectory()}ma_client_logs.txt",
        error = null,
    )
}

private fun installCrashHandler() {
    NSSetUncaughtExceptionHandler(
        staticCFunction { exception: NSException? ->
            val stack = exception?.callStackSymbols.orEmpty().joinToString("\n")
            writeCrashLog((exception?.description ?: "Unknown exception") + "\n" + stack)
        },
    )
    // A Kotlin exception never reaches the handler above. The hook must end the process itself:
    // after a hook that returns, the app survives an uncaught coroutine exception.
    setUnhandledExceptionHook { throwable ->
        try {
            writeCrashLog(throwable.stackTraceToString())
        } finally {
            terminateWithUnhandledException(throwable)
        }
    }
}

private fun writeCrashLog(crash: String) {
    val path = "${NSTemporaryDirectory()}ma_crash_log.txt"
    NSFileManager.defaultManager.removeItemAtPath(path, error = null)
    val text = NSString.create(string = InMemoryLogWriter.getLogText() + "\n\n=== CRASH ===\n" + crash)
    text.writeToFile(path, atomically = true, encoding = NSUTF8StringEncoding, error = null)
}
