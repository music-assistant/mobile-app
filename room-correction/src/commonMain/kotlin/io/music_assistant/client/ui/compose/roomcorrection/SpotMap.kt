package io.music_assistant.client.ui.compose.roomcorrection

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionSession
import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionState
import io.music_assistant.client.data.model.server.roomcorrection.SpotStatus
import musicassistantclient.room_correction.generated.resources.Res
import musicassistantclient.room_correction.generated.resources.room_correction_map_left
import musicassistantclient.room_correction.generated.resources.room_correction_map_right
import musicassistantclient.room_correction.generated.resources.room_correction_map_speakers
import musicassistantclient.room_correction.generated.resources.room_correction_map_you
import musicassistantclient.room_correction.generated.resources.room_correction_spot_analyzing
import musicassistantclient.room_correction.generated.resources.room_correction_spot_current
import musicassistantclient.room_correction.generated.resources.room_correction_spot_dropped
import musicassistantclient.room_correction.generated.resources.room_correction_spot_failed
import musicassistantclient.room_correction.generated.resources.room_correction_spot_ok
import musicassistantclient.room_correction.generated.resources.room_correction_spot_pending
import musicassistantclient.room_correction.generated.resources.room_correction_spot_repeat
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** The speakers and the spots seen from above: around the head of the listener, or in [room] mode in a room plan. */
@Composable
internal fun SpotMap(session: RoomCorrectionSession, room: Boolean, playingChannel: String?) {
    val shown = if (room) {
        minOf(maxOf(session.nextSpot, session.spots.maxOfOrNull { it.index } ?: -1) + 1, session.spotsMax)
    } else {
        session.spotsMax
    }
    val states = List(shown) { spotStatus(session, it) }
    val description = states.mapIndexed { index, state -> stringResource(state.label, index + 1) }
        .joinToString(", ")
    val colors = MaterialTheme.colorScheme
    val measurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = colors.onSurfaceVariant)
    val spotStyle = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    val stereo = session.channels.size > 1
    val speakers = if (stereo) {
        listOf(
            Speaker(LEFT_SPEAKER_X, stringResource(Res.string.room_correction_map_left), playingChannel == LEFT),
            Speaker(RIGHT_SPEAKER_X, stringResource(Res.string.room_correction_map_right), playingChannel == RIGHT),
        )
    } else {
        listOf(Speaker(MAP_WIDTH / 2 - SPEAKER_SIZE.width / 2, "", playingChannel != null))
    }
    val speakersLabel = stringResource(Res.string.room_correction_map_speakers)
    val youLabel = stringResource(Res.string.room_correction_map_you)
    val wave = rememberInfiniteTransition(label = "wave").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(WAVE_MS, easing = LinearEasing), RepeatMode.Restart),
        label = "wave",
    )
    Canvas(
        Modifier
            .widthIn(max = MAP_MAX_WIDTH)
            .fillMaxWidth()
            .aspectRatio(MAP_WIDTH / MAP_HEIGHT)
            .clearAndSetSemantics { contentDescription = description },
    ) {
        val unit = size.width / MAP_WIDTH
        scale(unit, pivot = Offset.Zero) {
            if (room) drawRoomPlan(colors.outlineVariant)
            speakers.forEach { speaker ->
                drawRoundRect(
                    if (speaker.playing) colors.primary else colors.surface,
                    Offset(speaker.x, SPEAKER_Y),
                    SPEAKER_SIZE,
                    CornerRadius(SPEAKER_CORNER),
                )
                drawRoundRect(
                    if (speaker.playing) colors.primary else colors.outline,
                    Offset(speaker.x, SPEAKER_Y),
                    SPEAKER_SIZE,
                    CornerRadius(SPEAKER_CORNER),
                    style = Stroke(LINE),
                )
                if (speaker.playing) drawWaves(speaker.x, wave.value, colors.primary)
            }
            if (!room) drawListener(colors.surface, colors.surfaceContainerHigh, colors.outline, colors.outlineVariant)
            val spots = if (room) ROOM_SPOTS else SEAT_SPOTS
            states.forEachIndexed { index, state ->
                val center = spots.getOrNull(index) ?: return@forEachIndexed
                val (fill, ink, ring) = when (state) {
                    SpotState.CURRENT -> Triple(colors.onSurface, colors.surface, null)
                    SpotState.OK -> Triple(colors.primary, colors.onPrimary, null)
                    SpotState.ANALYZING -> Triple(colors.primaryContainer, colors.onPrimaryContainer, null)
                    SpotState.REPEAT -> Triple(colors.tertiaryContainer, colors.onTertiaryContainer, null)
                    SpotState.DROPPED, SpotState.FAILED -> Triple(colors.surfaceVariant, colors.onSurfaceVariant, null)
                    SpotState.PENDING -> Triple(colors.surface, colors.onSurfaceVariant, colors.outline)
                }
                val radius = if (state == SpotState.CURRENT) CURRENT_SPOT_RADIUS else SPOT_RADIUS
                // The first spot sits on the head, so the head's outline shows around it.
                val alpha = if (index == 0 && !room) FIRST_SPOT_ALPHA else 1f
                drawCircle(fill, radius, center, alpha)
                ring?.let { drawCircle(it, radius, center, style = Stroke(LINE)) }
                if (state == SpotState.OK) {
                    drawPath(
                        Path().apply {
                            CHECK_MARK.forEachIndexed { point, offset ->
                                val (x, y) = center + offset
                                if (point == 0) moveTo(x, y) else lineTo(x, y)
                            }
                        },
                        ink,
                        style = Stroke(LINE, cap = StrokeCap.Round, join = StrokeJoin.Round),
                    )
                } else {
                    val number = measurer.measure("${index + 1}", spotStyle.copy(color = ink))
                    translate(center.x, center.y) {
                        scale(1 / unit, pivot = Offset.Zero) {
                            drawText(number, topLeft = Offset(-number.size.width / 2f, -number.size.height / 2f))
                        }
                    }
                }
            }
        }
        speakers.filter { it.label.isNotEmpty() }.forEach { speaker ->
            val label = measurer.measure(
                speaker.label,
                spotStyle.copy(color = if (speaker.playing) colors.onPrimary else colors.onSurfaceVariant),
            )
            val center = Offset(speaker.x + SPEAKER_SIZE.width / 2, SPEAKER_Y + SPEAKER_SIZE.height / 2) * unit
            drawText(label, topLeft = center - Offset(label.size.width / 2f, label.size.height / 2f))
        }
        if (stereo) {
            val label = measurer.measure(speakersLabel, labelStyle)
            val center = Offset(MAP_WIDTH / 2, SPEAKER_Y + SPEAKER_SIZE.height / 2) * unit
            drawText(label, topLeft = center - Offset(label.size.width / 2f, label.size.height / 2f))
        }
        if (!room) {
            val you = measurer.measure(youLabel, labelStyle)
            drawText(you, topLeft = Offset(MAP_WIDTH / 2 * unit - you.size.width / 2f, YOU_LABEL_Y * unit))
        }
    }
}

private class Speaker(val x: Float, val label: String, val playing: Boolean)

/** Two arcs below a speaker at [x] that move away from it as [phase] goes from 0 to 1. */
private fun DrawScope.drawWaves(x: Float, phase: Float, color: Color) {
    listOf(phase, (phase + 1 - WAVE_DELAY) % 1).forEachIndexed { index, wavePhase ->
        val alpha = if (wavePhase < WAVE_PEAK) wavePhase / WAVE_PEAK else (1 - wavePhase) / (1 - WAVE_PEAK)
        val y = WAVE_Y + index * WAVE_GAP + WAVE_TRAVEL_FROM + (WAVE_TRAVEL_TO - WAVE_TRAVEL_FROM) * wavePhase
        val inset = if (index == 0) WAVE_INSET else 0f
        val path = Path().apply {
            moveTo(x + inset, y)
            quadraticTo(
                x + SPEAKER_SIZE.width / 2,
                y + if (index == 0) WAVE_DEPTH else OUTER_WAVE_DEPTH,
                x + SPEAKER_SIZE.width - inset,
                y,
            )
        }
        drawPath(path, color, alpha = alpha, style = Stroke(WAVE_LINE, cap = StrokeCap.Round))
    }
}

/** A head with ears and nose over the shoulders, seen from above and facing the speakers. */
private fun DrawScope.drawListener(face: Color, body: Color, line: Color, bodyLine: Color) {
    val center = SEAT_SPOTS.first()
    val shoulders = Offset(center.x - SHOULDERS.width / 2, center.y - 12f)
    drawRoundRect(body, shoulders, SHOULDERS, CornerRadius(SHOULDERS.height / 2))
    drawRoundRect(bodyLine, shoulders, SHOULDERS, CornerRadius(SHOULDERS.height / 2), style = Stroke(LINE))
    listOf(-EAR_OFFSET, EAR_OFFSET).forEach { dx ->
        val ear = Offset(center.x + dx - EAR.width / 2, center.y - EAR.height / 2)
        drawOval(face, ear, EAR)
        drawOval(line, ear, EAR, style = Stroke(LINE))
    }
    val nose = Path().apply {
        moveTo(center.x - 5f, center.y - 26f)
        quadraticTo(center.x, center.y - 35f, center.x + 5f, center.y - 26f)
    }
    drawPath(nose, face)
    drawPath(nose, line, style = Stroke(LINE, cap = StrokeCap.Round))
    val head = Offset(center.x - HEAD.width / 2, center.y - HEAD.height / 2)
    drawOval(face, head, HEAD)
    drawOval(line, head, HEAD, style = Stroke(LINE))
}

/** The walls of a room with a door gap, from the same plan as the room mode's icon. */
private fun DrawScope.drawRoomPlan(line: Color) {
    val walls = Stroke(LINE / ROOM_PLAN_SCALE, cap = StrokeCap.Round, join = StrokeJoin.Round)
    translate(ROOM_PLAN_OFFSET.x, ROOM_PLAN_OFFSET.y) {
        scale(ROOM_PLAN_SCALE, pivot = Offset.Zero) { drawPath(ROOM_WALLS, line, style = walls) }
    }
}

internal enum class SpotState(val label: StringResource) {
    OK(Res.string.room_correction_spot_ok),
    ANALYZING(Res.string.room_correction_spot_analyzing),
    CURRENT(Res.string.room_correction_spot_current),
    REPEAT(Res.string.room_correction_spot_repeat),
    DROPPED(Res.string.room_correction_spot_dropped),
    FAILED(Res.string.room_correction_spot_failed),
    PENDING(Res.string.room_correction_spot_pending),
}

private fun spotStatus(session: RoomCorrectionSession, index: Int): SpotState {
    val latest = session.spots.firstOrNull { it.index == index }
    val sweeping = session.state == RoomCorrectionState.MEASURING
    return when {
        index == session.nextSpot && (sweeping || latest == null) -> SpotState.CURRENT
        latest?.status == SpotStatus.OK -> SpotState.OK
        latest?.status == SpotStatus.ANALYZING -> SpotState.ANALYZING
        latest?.status == SpotStatus.DROPPED -> SpotState.DROPPED
        latest?.status == SpotStatus.REPEAT -> SpotState.REPEAT
        latest?.status == SpotStatus.FAILED -> SpotState.FAILED
        else -> SpotState.PENDING
    }
}

private const val LEFT = "FL"
private const val RIGHT = "FR"
private const val MAP_WIDTH = 288f
private const val MAP_HEIGHT = 230f
private val MAP_MAX_WIDTH = 360.dp
private const val LINE = 2f
private const val LEFT_SPEAKER_X = 80f
private const val RIGHT_SPEAKER_X = 178f
private const val SPEAKER_Y = 4f
private val SPEAKER_SIZE = Size(30f, 20f)
private const val SPEAKER_CORNER = 4f
private const val WAVE_MS = 900
private const val WAVE_DELAY = 0.28f
private const val WAVE_PEAK = 0.4f
private const val WAVE_Y = 30f
private const val WAVE_GAP = 5f
private const val WAVE_TRAVEL_FROM = -4f
private const val WAVE_TRAVEL_TO = 5f
private const val WAVE_INSET = 6f
private const val WAVE_DEPTH = 7f
private const val OUTER_WAVE_DEPTH = 12f
private const val WAVE_LINE = 2.5f
private val SHOULDERS = Size(96f, 34f)
private val HEAD = Size(44f, 54f)
private val EAR = Size(8f, 14f)
private const val EAR_OFFSET = 23f
private const val SPOT_RADIUS = 10f
private const val CURRENT_SPOT_RADIUS = 13f
private const val FIRST_SPOT_ALPHA = 0.92f
private const val YOU_LABEL_Y = 166f
private val CHECK_MARK = listOf(Offset(-4.5f, 0f), Offset(-1.5f, 3f), Offset(4.5f, -3.5f))
private val SEAT_SPOTS = listOf(
    Offset(144f, 130f),
    Offset(84f, 130f),
    Offset(204f, 130f),
    Offset(144f, 70f),
    Offset(144f, 206f),
)
private const val ROOM_PLAN_SCALE = 6.6f
private const val ROOM_SPOT_COUNT = 8
private const val ROOM_ROW_X = 39f
private const val ROOM_ROW_STEP = 30f
private const val ROOM_ROW_Y = 195f
private val ROOM_PLAN_OFFSET = Offset(-14.4f, -43.2f)
private val ROOM_WALLS = PathParser()
    .parsePathString("M16,41 h-9 a3,3 0 0 1 -3,-3 v-28 a3,3 0 0 1 3,-3 h34 a3,3 0 0 1 3,3 v28 a3,3 0 0 1 -3,3 h-17")
    .toPath()

// A row that counts the spots: the user chooses the places, so the plan shows none.
private val ROOM_SPOTS = List(ROOM_SPOT_COUNT) { Offset(ROOM_ROW_X + it * ROOM_ROW_STEP, ROOM_ROW_Y) }
