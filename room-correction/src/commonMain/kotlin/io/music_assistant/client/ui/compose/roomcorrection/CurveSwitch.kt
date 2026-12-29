package io.music_assistant.client.ui.compose.roomcorrection

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import musicassistantclient.room_correction.generated.resources.Res
import musicassistantclient.room_correction.generated.resources.room_correction_off
import musicassistantclient.room_correction.generated.resources.room_correction_on
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

/**
 * Off and On on a track, with one tile that slides to the selected side and a response curve above each label.
 * While [busy], a short dash runs along the curve of the selected side. [on] is null while neither is selected, and
 * [compact] makes the switch a little less tall.
 */
@Composable
internal fun CurveSwitch(
    on: Boolean?,
    busy: Boolean,
    onSelect: (Boolean) -> Unit,
    compact: Boolean = false,
    enabled: Boolean = true,
) {
    val colors = MaterialTheme.colorScheme
    val dark = colors.surface.luminance() < LUMINANCE_MIDPOINT
    val tilePosition by animateFloatAsState(if (on == true) 1f else 0f, tween(SLIDE_MS, easing = SLIDE_EASING))
    val tileColor by animateColorAsState(
        if (on == true) colors.primary else colors.surfaceBright,
        tween(SLIDE_MS, easing = SLIDE_EASING),
    )
    val tileOutline by animateColorAsState(
        if (on != true && dark) colors.outlineVariant else Color.Transparent,
        tween(SLIDE_MS, easing = SLIDE_EASING),
    )
    Box(
        Modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else DISABLED_ALPHA)
            .clip(RoundedCornerShape(TRACK_RADIUS))
            .background(colors.surfaceContainerHigh)
            .padding(TRACK_GAP),
    ) {
        on?.let {
            val tileShape = RoundedCornerShape(TILE_RADIUS)
            Box(
                Modifier
                    .matchParentSize()
                    .layout { measurable, constraints ->
                        val gap = TRACK_GAP.roundToPx()
                        val width = (constraints.maxWidth - gap) / 2
                        val tile = measurable.measure(Constraints.fixed(width, constraints.maxHeight))
                        layout(constraints.maxWidth, constraints.maxHeight) {
                            tile.placeRelative(((width + gap) * tilePosition).roundToInt(), 0)
                        }
                    }
                    .shadow(TILE_ELEVATION, tileShape)
                    .drawBehind {
                        val radius = CornerRadius(TILE_RADIUS.toPx())
                        drawRoundRect(tileColor, cornerRadius = radius)
                        val outline = TILE_OUTLINE.toPx()
                        drawRoundRect(
                            tileOutline,
                            topLeft = Offset(outline / 2, outline / 2),
                            size = size.copy(size.width - outline, size.height - outline),
                            cornerRadius = radius,
                            style = Stroke(outline),
                        )
                    },
            )
        }
        Row(
            Modifier.fillMaxWidth().selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(TRACK_GAP),
        ) {
            listOf(false, true).forEach { side ->
                CurveOption(side, selected = on == side, busy = busy, compact = compact, enabled = enabled) {
                    onSelect(side)
                }
            }
        }
    }
}

@Composable
private fun RowScope.CurveOption(
    side: Boolean,
    selected: Boolean,
    busy: Boolean,
    compact: Boolean,
    enabled: Boolean,
    onSelect: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val color by animateColorAsState(
        when {
            selected && side -> colors.onPrimary
            selected -> colors.onSurface
            else -> colors.onSurfaceVariant
        },
        tween(SLIDE_MS, easing = SLIDE_EASING),
    )
    Column(
        Modifier
            .weight(1f)
            .clip(RoundedCornerShape(TILE_RADIUS))
            .selectable(
                selected = selected,
                enabled = enabled,
                role = Role.RadioButton,
                onClick = { if (!selected) onSelect() },
            )
            .padding(top = if (compact) 8.dp else 12.dp, bottom = if (compact) 6.dp else 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        ResponseCurve(if (side) SMOOTH else ROUGH, { color }, running = selected && busy)
        Text(
            stringResource(if (side) Res.string.room_correction_on else Res.string.room_correction_off),
            color = color,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** A response curve in [color], dimmed while a short dash runs along it as long as it is [running]. */
@Composable
private fun ResponseCurve(path: Path, color: () -> Color, running: Boolean) {
    // The animation scale of the system, zero while animations are off, so the dash does not run then.
    val motion = rememberCoroutineScope().coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f
    val dim = animateFloatAsState(if (running) 1f else 0f, tween(GLOW_MS, easing = GLOW_EASING))
    val glow = animateFloatAsState(if (running && motion > 0f) 1f else 0f, tween(GLOW_MS, easing = GLOW_EASING))
    val glowing by remember { derivedStateOf { glow.value > 0f } }
    val run = if (glowing) {
        rememberInfiniteTransition()
            .animateFloat(0f, 1f, infiniteRepeatable(tween(RUN_MS, easing = LinearEasing)))
    } else {
        null
    }
    val measure = remember(path) { PathMeasure().apply { setPath(path, false) } }
    val dash = remember { Path() }
    Canvas(Modifier.size(CURVE_WIDTH, CURVE_HEIGHT)) {
        val tint = color()
        scale(size.width / VIEWBOX_WIDTH, pivot = Offset.Zero) {
            drawPath(
                path,
                tint.copy(alpha = tint.alpha * (1f - DIMMED * dim.value)),
                style = Stroke(CURVE_STROKE, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
            run ?: return@scale
            // the dash enters before the start of the curve and leaves past its end
            val head = -DASH + (1f + DASH) * run.value
            val start = head.coerceAtLeast(0f) * measure.length
            val stop = (head + DASH).coerceAtMost(1f) * measure.length
            if (stop <= start) return@scale
            dash.reset()
            measure.getSegment(start, stop, dash, true)
            drawPath(
                dash,
                tint.copy(alpha = tint.alpha * glow.value),
                style = Stroke(DASH_STROKE, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }
    }
}

private val TRACK_RADIUS = 12.dp
private val TRACK_GAP = 4.dp
private val TILE_RADIUS = 9.dp
private val TILE_ELEVATION = 1.dp
private val TILE_OUTLINE = 1.dp
private val CURVE_WIDTH = 104.dp
private val CURVE_HEIGHT = 26.dp
private const val VIEWBOX_WIDTH = 96f
private const val CURVE_STROKE = 2.25f
private const val DASH_STROKE = 3.75f
private const val DASH = 0.09f
private const val DIMMED = 0.5f
internal const val DISABLED_ALPHA = 0.38f
private const val LUMINANCE_MIDPOINT = 0.5f
private const val SLIDE_MS = 320
private const val GLOW_MS = 450
private const val RUN_MS = 1500
private val SLIDE_EASING = CubicBezierEasing(0.4f, 0f, 0.2f, 1f)
private val GLOW_EASING = CubicBezierEasing(0.25f, 0.1f, 0.25f, 1f)

private val ROUGH = PathParser()
    .parsePathString(
        "M4,22 C7,16 9,4 14,3 C18,2 20,16 25,17 C29,18 31,8 36,8 C41,8 43,13 49,12 C54,11 58,9.5 63,11 " +
            "C68,12.5 72,9 77,10 C83,11 88,14 92,20",
    )
    .toPath()
private val SMOOTH = PathParser()
    .parsePathString("M4,22 C7,16 10,11.5 16,11.5 C30,11.5 60,11.5 76,11.5 C83,11.5 88,14 92,20")
    .toPath()
