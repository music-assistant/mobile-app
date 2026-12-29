package io.music_assistant.client.ui.compose.roomcorrection

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionSession
import io.music_assistant.client.data.roomcorrection.CommandError
import musicassistantclient.room_correction.generated.resources.Res
import musicassistantclient.room_correction.generated.resources.room_correction_test_volume
import org.jetbrains.compose.resources.stringResource
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * The volume of the test tones, [volume] until the user moves it. While [live], every change is sent as the slider moves,
 * not only on release.
 */
@Composable
internal fun TestVolumeCard(
    session: RoomCorrectionSession,
    error: CommandError?,
    volume: Int,
    enabled: Boolean,
    onChange: (Int) -> Unit,
    live: Boolean = false,
) {
    // The dragged volume shows until the session reports it, so the thumb never jumps back while it is sent.
    var dragged by remember(session.sessionId) { mutableStateOf<Int?>(null) }
    LaunchedEffect(volume, error) {
        if (error != null || dragged == volume) dragged = null
    }
    val shown = dragged ?: volume
    StepCard {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(Res.string.room_correction_test_volume),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
            )
            Text("$shown", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        }
        // The touch gesture keeps the callbacks it started with, so they read what changes from these states.
        val current by rememberUpdatedState(shown)
        val sendWhileDragging by rememberUpdatedState(live)
        val reported by rememberUpdatedState(volume)
        val drag = { to: Int ->
            if (to != dragged) {
                dragged = to
                if (sendWhileDragging) onChange(to)
            }
        }
        val release = { dragged?.takeIf { it != reported }?.let(onChange) ?: run { dragged = null } }
        val step = { by: Int ->
            val next = (current + by).coerceIn(MIN_TEST_VOLUME, MAX_TEST_VOLUME)
            if (next != current) {
                dragged = next
                onChange(next)
            }
        }
        val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
        Box {
            Slider(
                value = shown.toFloat(),
                onValueChange = { drag(it.roundToInt()) },
                onValueChangeFinished = release,
                valueRange = MIN_TEST_VOLUME.toFloat()..MAX_TEST_VOLUME.toFloat(),
                enabled = enabled,
            )
            // The slider jumps to a touched point, so this layer over it takes every touch and leaves keys and accessibility to it.
            Box(
                Modifier.matchParentSize().pointerInput(enabled, rtl) {
                    if (!enabled) return@pointerInput
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        val start = current
                        var dragging = false
                        while (true) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            val moved = change.position - down.position
                            // A vertical swipe scrolls the page instead.
                            if (!dragging && abs(moved.y) > viewConfiguration.touchSlop && abs(moved.y) > abs(moved.x)) break
                            dragging = dragging || abs(moved.x) > viewConfiguration.touchSlop
                            if (dragging) {
                                change.consume()
                                drag(volumeAfterDrag(start, moved.x, size.width, rtl))
                            }
                            if (!change.pressed) {
                                if (!dragging) {
                                    change.consume()
                                    step(stepAfterTap(start, down.position.x, size.width, rtl))
                                }
                                break
                            }
                        }
                        if (dragging) release()
                    }
                },
            )
        }
    }
}

/** The volume after the thumb moved by [movedX] of the slider's [width]. The quiet end is on the right in [rtl]. */
internal fun volumeAfterDrag(start: Int, movedX: Float, width: Int, rtl: Boolean): Int {
    val louder = if (rtl) -movedX else movedX
    return (start + louder * VOLUME_STEPS / width).roundToInt().coerceIn(MIN_TEST_VOLUME, MAX_TEST_VOLUME)
}

/** One step towards the side of the thumb of [volume] that a tap at [x] hit. */
internal fun stepAfterTap(volume: Int, x: Float, width: Int, rtl: Boolean): Int {
    val fromQuietEnd = if (rtl) width - x else x
    return if (fromQuietEnd < (volume - MIN_TEST_VOLUME) * width.toFloat() / VOLUME_STEPS) -1 else 1
}

private const val MIN_TEST_VOLUME = 1
private const val MAX_TEST_VOLUME = 100
private const val VOLUME_STEPS = MAX_TEST_VOLUME - MIN_TEST_VOLUME
