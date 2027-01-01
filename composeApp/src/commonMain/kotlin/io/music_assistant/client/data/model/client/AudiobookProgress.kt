package io.music_assistant.client.data.model.client

import io.music_assistant.client.data.model.client.items.Audiobook

/** How far the user listened to an audiobook, from the stored library data (no player state). */
sealed interface AudiobookProgress {
    data class Left(val seconds: Double) : AudiobookProgress

    data object Finished : AudiobookProgress
}

/** Null before the first listen, and for a book without a duration. */
fun Audiobook.listeningProgress(): AudiobookProgress? = when {
    fullyPlayed == true -> AudiobookProgress.Finished
    else -> resumePositionMs?.takeIf { it > 0 }?.let { resumeMs ->
        duration?.takeIf { it > 0 }
            ?.let { AudiobookProgress.Left((it - resumeMs / MS_PER_SECOND).coerceAtLeast(0.0)) }
    }
}

private const val MS_PER_SECOND = 1000.0
