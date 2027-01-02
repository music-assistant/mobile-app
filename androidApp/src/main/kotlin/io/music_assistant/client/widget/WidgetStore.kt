package io.music_assistant.client.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
import java.util.Properties

/** What the disconnected widget shows. Kept out of backups. */
internal class WidgetStore(context: Context) {
    private val directory = File(context.noBackupFilesDir, "now_playing_widget")
    private val trackFile = File(directory, "track.properties")
    private val coverFile = File(directory, "cover.png")
    private val coverUrlFile = File(directory, "cover.url")

    data class Saved(val serverId: String, val track: WidgetTrack)

    fun read(): Saved? {
        if (!trackFile.exists()) return null
        val values = Properties().apply { trackFile.inputStream().use { load(it) } }
        return Saved(
            serverId = values.getProperty(SERVER_ID) ?: return null,
            track = WidgetTrack(
                playerName = values.getProperty(PLAYER).orEmpty(),
                title = values.getProperty(TITLE).orEmpty(),
                artist = values.getProperty(ARTIST).orEmpty(),
                imageUrl = values.getProperty(IMAGE_URL),
                isPlaying = false,
                isLongForm = values.getProperty(LONG_FORM).toBoolean(),
            ),
        )
    }

    fun cover(): Bitmap? = coverFile.takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path) }

    /** The URL that the stored cover was loaded from. */
    fun coverUrl(): String? = coverUrlFile.takeIf { it.exists() }?.readText()

    fun writeTrack(serverId: String, track: WidgetTrack) {
        directory.mkdirs()
        val values = Properties()
        values.setProperty(SERVER_ID, serverId)
        values.setProperty(PLAYER, track.playerName)
        values.setProperty(TITLE, track.title)
        values.setProperty(ARTIST, track.artist)
        values.setProperty(LONG_FORM, track.isLongForm.toString())
        track.imageUrl?.let { values.setProperty(IMAGE_URL, it) }
        trackFile.outputStream().use { values.store(it, null) }
    }

    // A failed load records no URL, so the next draw tries again.
    fun writeCover(cover: Bitmap?, imageUrl: String?) {
        directory.mkdirs()
        coverUrlFile.delete()
        cover?.let { bitmap ->
            coverFile.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, PNG_QUALITY, it) }
            imageUrl?.let(coverUrlFile::writeText)
        } ?: coverFile.delete()
    }

    fun clear() {
        directory.deleteRecursively()
    }

    private companion object {
        const val SERVER_ID = "serverId"
        const val PLAYER = "player"
        const val TITLE = "title"
        const val ARTIST = "artist"
        const val IMAGE_URL = "imageUrl"
        const val LONG_FORM = "longForm"
        const val PNG_QUALITY = 100
    }
}
