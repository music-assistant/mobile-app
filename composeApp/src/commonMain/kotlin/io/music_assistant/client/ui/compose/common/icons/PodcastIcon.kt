package io.music_assistant.client.ui.compose.common.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

// Lucide "podcast" (lucide-static 1.73.0), the icon of the web frontend.
val PodcastIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "Podcast",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        path(
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 2f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round
        ) {
            // Stand and base
            moveTo(12f, 17f)
            verticalLineToRelative(4f)
            moveTo(9f, 21f)
            horizontalLineToRelative(6f)
            // Inner arcs
            moveTo(18f, 11f)
            arcToRelative(6f, 6f, 0f, false, false, -3f, -5.197f)
            moveTo(6f, 11f)
            arcToRelative(6f, 6f, 0f, false, true, 3f, -5.197f)
            // Outer arcs
            moveTo(2f, 11f)
            arcToRelative(10f, 10f, 0f, false, true, 5f, -8.662f)
            moveTo(22f, 11f)
            arcToRelative(10f, 10f, 0f, false, false, -5f, -8.662f)
            // Microphone capsule
            moveTo(12f, 9f)
            arcToRelative(2f, 2f, 0f, false, true, 2f, 2f)
            verticalLineToRelative(4f)
            arcToRelative(2f, 2f, 0f, false, true, -4f, 0f)
            verticalLineToRelative(-4f)
            arcToRelative(2f, 2f, 0f, false, true, 2f, -2f)
            close()
        }
    }.build()
}
