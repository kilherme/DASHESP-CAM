package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.ReportProblem
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.EventType
import com.example.data.storage.StorageManager
import com.example.ui.StorageStats
import com.example.ui.theme.LocalDashcamAccents

@Composable
fun RecordingDot(
    isRecording: Boolean,
    isProtected: Boolean,
    modifier: Modifier = Modifier,
) {
    val accents = LocalDashcamAccents.current
    val transition = rememberInfiniteTransition(label = "rec_pulse")
    val pulseAlpha by transition.animateFloat(
        initialValue = 1f,
        targetValue = 0.28f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 650, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "rec_alpha"
    )

    val dotColor = when {
        !isRecording -> MaterialTheme.colorScheme.onSurfaceVariant
        isProtected -> accents.amber
        else -> accents.recRed
    }

    Box(
        modifier = modifier
            .size(10.dp)
            .alpha(if (isRecording) pulseAlpha else 0.7f)
            .clip(CircleShape)
            .background(dotColor)
    )
}

@Composable
fun GForceWaveformCanvas(
    waveform: List<Float>,
    impactThresholdG: Float,
    modifier: Modifier = Modifier,
    lineColor: Color = LocalDashcamAccents.current.cyan,
    thresholdColor: Color = LocalDashcamAccents.current.amber.copy(alpha = 0.55f),
    backgroundColor: Color = Color.Transparent,
) {
    val maxScaleG = maxOf(impactThresholdG * 1.25f, 3.0f)

    Canvas(
        modifier = modifier
            .background(backgroundColor, RoundedCornerShape(10.dp))
    ) {
        if (waveform.size < 2) return@Canvas
        val w = size.width
        val h = size.height
        val padY = h * 0.14f
        val usableH = (h - padY * 2f).coerceAtLeast(1f)

        // Baseline
        drawLine(
            color = Color.White.copy(alpha = 0.10f),
            start = Offset(0f, h - padY),
            end = Offset(w, h - padY),
            strokeWidth = 1.dp.toPx()
        )

        // Threshold dashed-style guide
        val thresholdY = h - padY - ((impactThresholdG / maxScaleG).coerceIn(0f, 1f) * usableH)
        val dash = 8.dp.toPx()
        val gap = 6.dp.toPx()
        var xPos = 0f
        while (xPos < w) {
            drawLine(
                color = thresholdColor,
                start = Offset(xPos, thresholdY),
                end = Offset((xPos + dash).coerceAtMost(w), thresholdY),
                strokeWidth = 1.2.dp.toPx()
            )
            xPos += dash + gap
        }

        // Telemetry path
        val path = Path()
        val fillPath = Path()
        val stepX = w / (waveform.size - 1).coerceAtLeast(1)

        waveform.forEachIndexed { idx, valueG ->
            val x = idx * stepX
            val normalized = (valueG / maxScaleG).coerceIn(0f, 1f)
            val y = h - padY - normalized * usableH
            if (idx == 0) {
                path.moveTo(x, y)
                fillPath.moveTo(x, h - padY)
                fillPath.lineTo(x, y)
            } else {
                path.lineTo(x, y)
                fillPath.lineTo(x, y)
            }
        }
        fillPath.lineTo(w, h - padY)
        fillPath.close()

        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                colors = listOf(lineColor.copy(alpha = 0.28f), Color.Transparent),
                startY = 0f,
                endY = h
            )
        )

        drawPath(
            path = path,
            color = lineColor,
            style = Stroke(
                width = 2.dp.toPx(),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
        )
    }
}

@Composable
fun StorageUsageBar(
    stats: StorageStats,
    modifier: Modifier = Modifier,
) {
    val accents = LocalDashcamAccents.current
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(
                    R.string.storage_summary_label,
                    StorageManager.formatBytes(stats.totalUsedBytes),
                    StorageManager.formatBytes(stats.limitBytes)
                ),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "${(stats.usageFraction * 100).toInt()}%",
                style = MaterialTheme.typography.labelMedium,
                color = if (stats.isProtectedNearLimit) accents.amber else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(8.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
        ) {
            // Total usage (loop + protected) in cyan
            Box(
                modifier = Modifier
                    .fillMaxWidth(stats.usageFraction)
                    .height(8.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(accents.cyan)
            )
            // Protected segment overlay in amber
            if (stats.protectedFraction > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(stats.protectedFraction)
                        .height(8.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(accents.amber)
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(accents.amber)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = stringResource(
                        R.string.storage_protected_label,
                        StorageManager.formatBytes(stats.protectedBytes)
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(accents.cyan)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = stringResource(
                        R.string.storage_loop_label,
                        StorageManager.formatBytes(stats.loopBytes)
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
fun EventBadgeChip(
    eventType: EventType,
    modifier: Modifier = Modifier,
) {
    val accents = LocalDashcamAccents.current
    val (bg, fg, icon, labelRes) = when (eventType) {
        EventType.IMPACT -> Quad(accents.recRedContainer, accents.recRed, Icons.Rounded.ReportProblem, R.string.event_type_impact)
        EventType.HARD_BRAKE -> Quad(accents.amberContainer, accents.amber, Icons.Rounded.Speed, R.string.event_type_hard_brake)
        EventType.MANUAL -> Quad(accents.amberContainer, accents.amber, Icons.Rounded.Lock, R.string.event_type_manual)
        EventType.LOOP -> Quad(accents.cyanContainer, accents.cyan, null, R.string.event_type_loop)
    }

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(6.dp),
        color = bg,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = fg,
                    modifier = Modifier.size(12.dp)
                )
            }
            Text(
                text = stringResource(labelRes),
                style = MaterialTheme.typography.labelSmall,
                color = fg,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

private data class Quad(
    val bg: Color,
    val fg: Color,
    val icon: ImageVector?,
    val labelRes: Int,
)

@Composable
fun HudPill(
    modifier: Modifier = Modifier,
    backgroundColor: Color = LocalDashcamAccents.current.hudScrim,
    content: @Composable () -> Unit,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = backgroundColor,
        tonalElevation = 0.dp,
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            contentAlignment = Alignment.Center
        ) {
            content()
        }
    }
}
