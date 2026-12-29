package io.music_assistant.client.ui.compose.common

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * The camera QR scanner of the platform. A build without one binds none, and a screen that
 * scans hides its scan action. The F-Droid build of Android binds none, because the scanner
 * library depends on Google Play services.
 */
interface QrScanner {
    /** Shows the camera preview, with the permission request, and reports each scanned text. */
    @Composable
    fun Preview(modifier: Modifier, onScanned: (String) -> Unit)
}
