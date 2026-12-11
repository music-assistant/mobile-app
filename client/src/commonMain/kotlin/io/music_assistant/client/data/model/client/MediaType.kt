package io.music_assistant.client.data.model.client

enum class MediaType(val serverValue: String) {
    ARTIST("artist"),
    ALBUM("album"),
    TRACK("track"),
    PLAYLIST("playlist"),
    RADIO("radio"),
    AUDIOBOOK("audiobook"),
    PODCAST("podcast"),
    PODCAST_EPISODE("podcast_episode"),
    GENRE("genre"),
    FOLDER("folder"),
    COLLECTION("collection"),
    FLOW_STREAM("flow_stream"),
    ANNOUNCEMENT("announcement"),
    SOUND_EFFECT("sound_effect"),
    AUDIO_SOURCE("audio_source"),
    UNKNOWN("unknown"),
    ;

    companion object {
        private val byServerValue = entries.associateBy { it.serverValue }
        fun fromServer(raw: String?): MediaType? = raw?.let { byServerValue[it] }

        /**
         * The `media_type` choices of the Genres list under the music content type: genres
         * that at least one library item of this type uses. The podcast and audiobook
         * taxonomies have no such choice, because the content type already names their items.
         */
        val genreMediaTypeOptions = listOf(ARTIST, ALBUM, TRACK)
    }
}
