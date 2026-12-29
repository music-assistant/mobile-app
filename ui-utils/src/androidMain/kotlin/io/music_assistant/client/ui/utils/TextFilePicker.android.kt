package io.music_assistant.client.ui.utils

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import co.touchlab.kermit.Logger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream

// The picker filters by MIME type only, and providers report an M3U file with different types.
// A provider that does not know the extension reports text or binary, so these stay too.
private val playlistMimeTypes = arrayOf(
    "audio/x-mpegurl",
    "audio/mpegurl",
    "application/x-mpegurl",
    "application/vnd.apple.mpegurl",
    "text/plain",
    "application/octet-stream",
)

// Microphone makers ship calibration files as .txt, .cal, .frd or .csv, which providers report as text or binary.
private val calibrationMimeTypes = arrayOf("text/*", "application/octet-stream")

private val TextFileKind.mimeTypes: Array<String>
    get() = when (this) {
        TextFileKind.PLAYLIST -> playlistMimeTypes
        TextFileKind.CALIBRATION -> calibrationMimeTypes
    }

@Composable
actual fun rememberTextFilePicker(kind: TextFileKind, maxBytes: Int, onResult: (PickedTextFile) -> Unit): () -> Unit {
    val resolver = LocalContext.current.contentResolver
    val scope = rememberCoroutineScope()
    val currentOnResult by rememberUpdatedState(onResult)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch { currentOnResult(withContext(Dispatchers.IO) { resolver.readTextFile(uri, maxBytes) }) }
    }
    return { launcher.launch(kind.mimeTypes) }
}

private fun ContentResolver.readTextFile(uri: Uri, maxBytes: Int): PickedTextFile = try {
    val bytes = openInputStream(uri)?.use { it.readAtMost(maxBytes) }
    when {
        bytes == null -> PickedTextFile.Unreadable
        bytes.size > maxBytes -> PickedTextFile.TooLarge
        else -> PickedTextFile.Read(displayName(uri) ?: uri.lastPathSegment.orEmpty(), bytes.decodeText())
    }
} catch (e: IOException) {
    Logger.withTag("TextFilePicker").w(e) { "Cannot read $uri" }
    PickedTextFile.Unreadable
} catch (e: SecurityException) {
    Logger.withTag("TextFilePicker").w(e) { "No access to $uri" }
    PickedTextFile.Unreadable
}

/** Stops after the first buffer past [limit], so a result larger than [limit] means a larger file. */
private fun InputStream.readAtMost(limit: Int): ByteArray {
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
    while (out.size() <= limit) {
        val count = read(buffer).takeIf { it >= 0 } ?: break
        out.write(buffer, 0, count)
    }
    return out.toByteArray()
}

private fun ContentResolver.displayName(uri: Uri): String? =
    query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
        cursor.takeIf { it.moveToFirst() }?.getString(0)
    }
