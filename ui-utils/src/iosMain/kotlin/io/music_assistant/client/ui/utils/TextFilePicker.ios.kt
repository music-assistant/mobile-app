@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package io.music_assistant.client.ui.utils

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.uikit.LocalUIViewController
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.Foundation.NSData
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileSize
import platform.Foundation.NSNumber
import platform.Foundation.NSURL
import platform.Foundation.dataWithContentsOfURL
import platform.UIKit.UIDocumentPickerDelegateProtocol
import platform.UIKit.UIDocumentPickerViewController
import platform.UniformTypeIdentifiers.UTType
import platform.UniformTypeIdentifiers.UTTypeCommaSeparatedText
import platform.UniformTypeIdentifiers.UTTypeM3UPlaylist
import platform.UniformTypeIdentifiers.UTTypePlainText
import platform.darwin.NSObject
import platform.posix.memcpy

@Composable
actual fun rememberTextFilePicker(kind: TextFileKind, maxBytes: Int, onResult: (PickedTextFile) -> Unit): () -> Unit {
    val viewController = LocalUIViewController.current
    val currentOnResult by rememberUpdatedState(onResult)
    // UIKit holds the delegate weakly.
    val delegate = remember(maxBytes) { TextPickerDelegate(maxBytes) { currentOnResult(it) } }
    return {
        val picker = UIDocumentPickerViewController(forOpeningContentTypes = kind.contentTypes, asCopy = true)
            .apply { this.delegate = delegate }
        viewController.presentViewController(picker, animated = true, completion = null)
    }
}

// The type of a file follows its extension. An extension that no app declares gets a dynamic
// type, which matches the files with that extension too.
private val playlistTypes = listOfNotNull(
    UTTypeM3UPlaylist,
    UTType.typeWithFilenameExtension("m3u"),
    UTType.typeWithFilenameExtension("m3u8"),
).distinct()

private val calibrationTypes = listOfNotNull(
    UTTypePlainText,
    UTTypeCommaSeparatedText,
    UTType.typeWithFilenameExtension("cal"),
    UTType.typeWithFilenameExtension("frd"),
).distinct()

private val TextFileKind.contentTypes: List<UTType>
    get() = when (this) {
        TextFileKind.PLAYLIST -> playlistTypes
        TextFileKind.CALIBRATION -> calibrationTypes
    }

private class TextPickerDelegate(
    private val maxBytes: Int,
    private val onResult: (PickedTextFile) -> Unit,
) : NSObject(), UIDocumentPickerDelegateProtocol {
    override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) {
        (didPickDocumentsAtURLs.firstOrNull() as? NSURL)?.let { onResult(read(it)) }
    }

    private fun read(url: NSURL): PickedTextFile {
        val size = url.path
            ?.let { NSFileManager.defaultManager.attributesOfItemAtPath(it, error = null) }
            ?.get(NSFileSize) as? NSNumber
        return when {
            size == null -> PickedTextFile.Unreadable
            size.longLongValue > maxBytes -> PickedTextFile.TooLarge
            else -> NSData.dataWithContentsOfURL(url)
                ?.let { PickedTextFile.Read(url.lastPathComponent.orEmpty(), it.toByteArray().decodeText()) }
                ?: PickedTextFile.Unreadable
        }
    }
}

private fun NSData.toByteArray(): ByteArray = ByteArray(length.toInt()).also { bytes ->
    if (bytes.isNotEmpty()) bytes.usePinned { memcpy(it.addressOf(0), this.bytes, length) }
}
