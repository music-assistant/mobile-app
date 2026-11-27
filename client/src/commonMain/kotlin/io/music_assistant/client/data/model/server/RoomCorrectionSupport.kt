package io.music_assistant.client.data.model.server

/** First server API schema that can have the `room_correction` commands. */
const val ROOM_CORRECTION_MIN_SCHEMA = 135

fun supportsRoomCorrection(schemaVersion: Int?): Boolean =
    schemaVersion != null && schemaVersion >= ROOM_CORRECTION_MIN_SCHEMA
