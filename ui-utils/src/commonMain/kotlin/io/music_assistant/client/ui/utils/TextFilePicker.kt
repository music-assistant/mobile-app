package io.music_assistant.client.ui.utils

import androidx.compose.runtime.Composable

/** The files a [rememberTextFilePicker] offers. */
enum class TextFileKind {
    PLAYLIST,

    /** A measurement microphone's calibration file, a frequency and its dB on each line. */
    CALIBRATION,
}

/** The result of [rememberTextFilePicker]. A cancelled picker gives none. */
sealed interface PickedTextFile {
    data class Read(val name: String, val text: String) : PickedTextFile

    /** The file is larger than the picker reads. */
    data object TooLarge : PickedTextFile

    /** The platform could not read the file. */
    data object Unreadable : PickedTextFile
}

/**
 * Remembers a launcher for the system file picker, filtered to files of [kind]. It reads [maxBytes] at most. [onResult] gets the
 * picked file on the main thread. Android filters by MIME type only, so its filter also lets
 * text and binary files through. The caller checks the content.
 */
@Composable
expect fun rememberTextFilePicker(kind: TextFileKind, maxBytes: Int, onResult: (PickedTextFile) -> Unit): () -> Unit
