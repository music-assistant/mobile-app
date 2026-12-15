package io.music_assistant.client.data.model.client

/**
 * The type of a player on the server. A type that does not [playsAudio], such as a light or a
 * screen, only joins the group of a player that does: it is no playback target.
 */
enum class PlayerType(val serverValue: String, val playsAudio: Boolean = true) {
    PLAYER("player"),
    GROUP("group"),
    STEREO_PAIR("stereo_pair"),
    LIGHT("light", playsAudio = false),
    DISPLAY("display", playsAudio = false),
    VISUALIZER("visualizer", playsAudio = false),
    CONTROLLER("controller", playsAudio = false),
    ;

    companion object {
        private val byServerValue = entries.associateBy { it.serverValue }
        fun fromServer(raw: String?): PlayerType? = raw?.let { byServerValue[it] }
    }
}
