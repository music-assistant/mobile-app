# room-correction

Room correction for a player: its saved corrections, and measuring a room with the microphone of the phone.

An app binds `RoomCorrectionPlayers`, `CaptureSocket` and a `ServiceClient` in Koin, loads `roomCorrectionModule`, and
shows `roomCorrectionMenuEntry` and `RoomCorrectionScreen`. Refer to `.claude/room-correction.md` for the design.
