package io.music_assistant.client.ui.compose.roomcorrection

import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionSession.Issue
import musicassistantclient.room_correction.generated.resources.Res
import musicassistantclient.room_correction.generated.resources.room_correction_issue_level_dependent
import musicassistantclient.room_correction.generated.resources.room_correction_issue_level_dependent_any
import musicassistantclient.room_correction.generated.resources.room_correction_issue_speaker_not_heard
import musicassistantclient.room_correction.generated.resources.room_correction_issue_too_noisy
import musicassistantclient.room_correction.generated.resources.room_correction_issue_too_noisy_quiet_check
import musicassistantclient.room_correction.generated.resources.room_correction_issue_unknown
import musicassistantclient.room_correction.generated.resources.room_correction_tone_bass
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class IssueTextTest {
    @Test
    fun `every issue of the microphone check has a text of its own`() {
        val texts = CHECK_ISSUES.map { issueText(Issue(it, "repeat")).resource }

        assertEquals(CHECK_ISSUES.size, texts.distinct().size)
        assertFalse(Res.string.room_correction_issue_unknown in texts)
    }

    @Test
    fun `an issue this app does not know has the general text`() {
        assertEquals(IssueText(Res.string.room_correction_issue_unknown), issueText(Issue("new_issue", "repeat")))
    }

    @Test
    fun `a speaker that is not heard is named`() {
        assertEquals(
            IssueText(Res.string.room_correction_issue_speaker_not_heard, listOf(IssueArg.Speaker("FR"))),
            issueText(Issue("speaker_not_heard", "refuse", "FR")),
        )
    }

    @Test
    fun `the note of the quiet check does not ask to try again`() {
        assertEquals(
            Res.string.room_correction_issue_too_noisy_quiet_check,
            issueText(Issue("too_noisy", "info")).resource,
        )
        assertEquals(Res.string.room_correction_issue_too_noisy, issueText(Issue("too_noisy", "repeat")).resource)
    }

    @Test
    fun `a tone change names its part of the sound only when it lies in one`() {
        val bass = Issue("level_dependent", "info", "FL", rangesHz = listOf(listOf(40.0, 120.0)))
        val wide = bass.copy(rangesHz = listOf(listOf(40.0, 120.0), listOf(3000.0, 5000.0)))

        assertEquals(
            IssueText(
                Res.string.room_correction_issue_level_dependent,
                listOf(IssueArg.Speaker("FL"), IssueArg.Band(Res.string.room_correction_tone_bass)),
            ),
            issueText(bass),
        )
        assertEquals(Res.string.room_correction_issue_level_dependent_any, issueText(wide).resource)
    }

    private companion object {
        val CHECK_ISSUES =
            listOf("sudden_sound", "too_noisy", "speaker_not_heard", "clipping", "level_dependent", "recording_hiccup")
    }
}
