package io.music_assistant.client.ui.compose.roomcorrection

import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionSession
import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionSession.Issue
import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionSession.Spot
import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionState
import io.music_assistant.client.data.model.server.roomcorrection.SpotStatus
import musicassistantclient.room_correction.generated.resources.Res
import musicassistantclient.room_correction.generated.resources.room_correction_spot_again
import musicassistantclient.room_correction.generated.resources.room_correction_spot_done_last
import musicassistantclient.room_correction.generated.resources.room_correction_spot_go_back
import musicassistantclient.room_correction.generated.resources.room_correction_spot_left_out
import musicassistantclient.room_correction.generated.resources.room_correction_spot_left_out_last
import musicassistantclient.room_correction.generated.resources.room_correction_spot_redo
import musicassistantclient.room_correction.generated.resources.room_correction_spot_skipped_last
import musicassistantclient.room_correction.generated.resources.room_correction_where_room_first
import musicassistantclient.room_correction.generated.resources.room_correction_where_seat
import musicassistantclient.room_correction.generated.resources.room_correction_where_unknown
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

class SpotTextTest {
    private fun done(spots: List<Spot>, nextSpot: Int) = RoomCorrectionSession(
        "s1",
        state = RoomCorrectionState.SPOT_DONE,
        spots = spots,
        nextSpot = nextSpot,
        spotsMax = 5,
    )

    @Test
    fun `every spot hint the server sends has a title of its own`() {
        val titles = SEAT_HINTS.map { spotTitle(it, room = false) } + spotTitle("room_other", room = true)

        assertEquals(titles.size, titles.distinct().size)
        assertFalse(Res.string.room_correction_where_unknown in titles)
        assertEquals(Res.string.room_correction_where_unknown, spotTitle("unknown", room = false))
    }

    @Test
    fun `the first spot of the whole room is any place where one listens`() {
        assertEquals(Res.string.room_correction_where_seat, spotTitle("seat", room = false))
        assertEquals(Res.string.room_correction_where_room_first, spotTitle("seat", room = true))
    }

    @Test
    fun `a spot to repeat asks to stay unless a later spot was measured since`() {
        val stay = done(listOf(Spot(0, SpotStatus.OK), Spot(1, SpotStatus.REPEAT)), nextSpot = 1)
        val back = done(listOf(Spot(0, SpotStatus.REPEAT), Spot(1, SpotStatus.ANALYZING)), nextSpot = 0)

        assertEquals(Res.string.room_correction_spot_again, spotOutcome(stay)?.text)
        assertEquals(Res.string.room_correction_spot_go_back, spotOutcome(back)?.text)
    }

    @Test
    fun `a spot left out asks to move on`() {
        val spots = listOf(Spot(0, SpotStatus.OK), Spot(1, SpotStatus.FAILED))

        assertEquals(Res.string.room_correction_spot_left_out, spotOutcome(done(spots, nextSpot = 2))?.text)
    }

    @Test
    fun `the last spot does not ask to move on`() {
        val kept = done(List(5) { Spot(it, SpotStatus.OK) }, nextSpot = 5)
        val leftOut = kept.copy(spots = kept.spots.dropLast(1) + Spot(4, SpotStatus.FAILED))

        assertEquals(Res.string.room_correction_spot_done_last, spotOutcome(kept)?.text)
        assertEquals(Res.string.room_correction_spot_done_last, spotOutcome(kept.copy(mode = "room"))?.text)
        assertEquals(Res.string.room_correction_spot_left_out_last, spotOutcome(leftOut)?.text)
    }

    @Test
    fun `only the last spot tells that it was skipped`() {
        val spots = List(4) { Spot(it, SpotStatus.OK) }

        val last = spotOutcome(done(spots + Spot(4, SpotStatus.DROPPED), nextSpot = 5))
        assertEquals(Res.string.room_correction_spot_skipped_last, last?.text)
        assertEquals(5, last?.spot)
        assertNull(spotOutcome(done(spots.take(1) + Spot(1, SpotStatus.DROPPED), nextSpot = 2)))
    }

    @Test
    fun `the map marks a kept spot that is measured again as the current one`() {
        val spots = listOf(Spot(0, SpotStatus.OK), Spot(1, SpotStatus.OK))

        assertEquals(SpotState.CURRENT, spotStatus(done(spots, nextSpot = 0), 0))
        assertEquals(SpotState.OK, spotStatus(done(spots, nextSpot = 2), 0))
    }

    @Test
    fun `a kept spot that is measured again asks to go back to it`() {
        val spots = listOf(Spot(0, SpotStatus.OK), Spot(1, SpotStatus.OK))

        val again = spotOutcome(done(spots, nextSpot = 0))
        assertEquals(Res.string.room_correction_spot_redo, again?.text)
        assertEquals(1, again?.spot)
        assertEquals(2, spotOutcome(done(spots, nextSpot = 2))?.spot)
    }

    @Test
    fun `measuring again is offered for the spot that the issues are about`() {
        val issues = listOf(Issue("too_noisy", "warn"))
        val spots = listOf(Spot(0, SpotStatus.OK, issues), Spot(1, SpotStatus.OK))
        val session = done(spots, nextSpot = 2)

        assertEquals(0, keptSpotWithIssues(session.copy(issues = issues)))
        assertNull(keptSpotWithIssues(session))
        assertEquals(
            2,
            keptSpotWithIssues(session.copy(issues = issues, spots = spots + Spot(2, SpotStatus.OK, issues))),
        )
        assertNull(
            keptSpotWithIssues(session.copy(issues = issues, spots = spots + Spot(2, SpotStatus.REPEAT))),
        )
    }

    private companion object {
        val SEAT_HINTS = listOf("seat", "left", "right", "forward", "back")
    }
}
